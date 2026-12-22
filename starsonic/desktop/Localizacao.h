#pragma once

// A localizacao no iPhone (spec das telas novas do iPhone, 4.5; docs/ponte-windows.md, "A localizacao no iPhone"):
// as regras do celular do Android 0.2.1, portateis, para o nucleo do iPhone. Aqui ficam as funcoes puras: quando a
// posicao vai (a porta do Envios.kt), o texto do expediente (a do ExpedienteFormat.kt), a leitura do
// GET /api/v1/localizacao e os corpos do PUT /api/v1/localizacao/posicao (docs/chat-protocolo.md, secao 13). Nada
// aqui le o relogio, guarda estado ou escreve no diagnostico.

#include <array>
#include <cstdint>
#include <optional>
#include <string>

namespace starsonic {

// Os numeros do envio (os do Envios.kt).
constexpr int64_t kLocationPeriodMs = 60000;        // uma volta por minuto
constexpr double kLocationDistanceM = 50.0;         // manda ao andar 50 m
constexpr int64_t kLocationStillMs = 120000;        // manda parado a cada 2 min
constexpr int64_t kLocationConsultMs = 3600000;     // a consulta de cada hora
constexpr int64_t kLocationChangeMarginMs = 5000;   // consulta 5 s depois do muda
constexpr int64_t kLocationOldestMs = 600000;       // o limite do idadeMs no servidor
constexpr int64_t kLocationNoteMs = 600000;         // a linha da posicao mandada, no maximo a cada 10 min

// Um turno do expediente, como o servidor manda ("08:00", "18:00"; o fim pode ser antes do inicio, depois da
// meia-noite, ou "24:00").
struct WorkShift {
    std::string start;
    std::string end;
};

// O expediente da empresa: o fuso e um turno (ou nenhum) por dia, com days[0] o domingo.
struct WorkHours {
    std::string zone;
    std::array<std::optional<WorkShift>, 7> days;
};

// O GET /api/v1/localizacao: as marcas da pessoa da vez neste aparelho e o expediente. Quem diz se e expediente agora
// e o servidor (inside), e changesAt e o instante em que isso muda.
struct LocationState {
    bool on = false;                           // ligada
    bool inside = false;                       // dentro
    bool sends = false;                        // manda
    bool paused = false;                       // pausada
    std::optional<int64_t> changesAt;          // muda (ms desde 1970)
    std::optional<WorkHours> hours;            // expediente
};

// O ultimo envio que o servidor aceitou: a hora (a da volta, ms do relogio do aparelho) e o lugar.
struct SentPosition {
    int64_t atMs = 0;
    double lat = 0;
    double lon = 0;
};

// O que o celular faz com uma resposta do servidor (a Reacao do Android): Proceed, deu certo; Stop, nao e para mandar
// agora (para ate a proxima consulta); ReEnter, a pessoa da vez mudou (entra de novo); Removed, a chave nao vale mais
// (o aparelho foi tirado); Wait, nao deu agora (guarda e tenta depois); Discard, o servidor nao aceita esta posicao
// (repetir nao adianta).
enum class LocationReaction { Proceed, Stop, ReEnter, Removed, Wait, Discard };

// A resposta 200 do GET /api/v1/localizacao; nada quando ela nao se le (nao e JSON, ou falta uma das quatro marcas, ou
// uma delas nao e booleano, ou o muda nao e inteiro nem null). O expediente que nao se le vale como nenhum; os dias
// que faltam (menos de 7) sao dias sem expediente.
std::optional<LocationState> ParseLocationState(const std::string& body);
// O expediente em portugues, como a pessoa le: "de segunda a sexta, das 8:00 \u00e0s 18:00" (em UTF-8). Os dias vao da
// segunda ao domingo; os dias seguidos com o mesmo turno viram um grupo ("de segunda a sexta" com tres ou mais, "na
// segunda e na terca" com dois, "no sabado" com um, "todos os dias" com os sete), e os grupos vem juntos por "; ".
// Sem nenhum dia, "".
std::string WorkHoursText(const WorkHours& hours);
// Localiza so com a ligacao ao chat e o estado ligado, no expediente, mandando e sem pausa.
bool Locates(const std::optional<LocationState>& state, bool linked);
// A distancia pela formula de haversine, com a Terra de raio 6.371.000 m.
double DistanceMeters(double lat1, double lon1, double lat2, double lon2);
// Se esta posicao vai agora: a primeira sempre; depois, ao andar 50 m ou ao passar 2 min. Com nowMs antes do ultimo
// (o relogio voltou), o tempo desde o ultimo e desconhecido, e vai.
bool ShouldSend(const std::optional<SentPosition>& last, double lat, double lon, int64_t nowMs);
// A proxima consulta: o menor entre nowMs mais uma hora e o muda mais 5 s (o muda so vale no futuro).
int64_t NextConsult(int64_t nowMs, std::optional<int64_t> changesAt);
// A reacao a uma resposta: status 0 e sem resposta (a rede, o tempo); error e o "erro" do corpo (ErrorCodeOf).
LocationReaction ReactionTo(int status, const std::string& error);
// O estado depois de uma recusa 409 que diz o que mudou (pausada, foraDoExpediente, naoManda, desligada); o resto
// deixa o estado igual.
LocationState StateAfter(LocationState state, int status, const std::string& error);
// O "erro" do corpo de uma resposta de erro do servidor ({"erro":"pausada"}); "" sem ele ou sem JSON.
std::string ErrorCodeOf(const std::string& body);
// Os corpos do PUT /api/v1/localizacao/posicao.
std::string PositionBody(double lat, double lon, double precision, int64_t ageMs);
std::string NoLocationBody();   // {"semLocalizacao":true}

}  // namespace starsonic
