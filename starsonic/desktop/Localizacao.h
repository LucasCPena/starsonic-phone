#pragma once

// A localizacao no iPhone (spec das telas novas do iPhone, 4.5; docs/ponte-windows.md, "A localizacao no iPhone"):
// as regras do celular do Android 0.2.1, portateis, para o nucleo do iPhone. Primeiro, as funcoes puras: quando a
// posicao vai (a porta do Envios.kt), o texto do expediente (a do ExpedienteFormat.kt), a leitura do
// GET /api/v1/localizacao e os corpos do PUT /api/v1/localizacao/posicao (docs/chat-protocolo.md, secao 13); elas nao
// leem o relogio, nao guardam estado e nao escrevem no diagnostico. Depois, o LocationEngine (a porta do
// LocationController.kt), que so conversa por funcoes injetadas (LocationDeps).

#include <array>
#include <cstdint>
#include <functional>
#include <optional>
#include <string>

#include "CallController.h"   // Clock, Scheduler
#include "Chat.h"             // ChatLink, kChatServer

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

// Um pedido ao servidor do chat: o metodo, o endereco inteiro (kChatServer e a rota), a chave do Authorization e o
// corpo em JSON ("" sem corpo).
struct ChatHttpRequest {
    std::string method;
    std::string url;
    std::string key;
    std::string body;
};

// A resposta: o status HTTP (0: sem resposta, a rede ou o tempo) e o corpo.
struct ChatHttpResponse {
    int status = 0;
    std::string body;
};

// A conta de agora como ela entra no chat: o ramal e o nome (o ChatPersonName).
struct LocationAccount {
    std::string ramal;
    std::string name;
};

// O acesso a localizacao no iPhone: a localizacao precisa, a permissao "Sempre" e os servicos de localizacao ligados.
struct LocationAccess {
    bool precise = true;
    bool always = true;
    bool servicesOn = true;
};

// Uma posicao do GPS: o lugar, a precisao (metros) e a idade ao chegar (ms).
struct LocationFix {
    double lat = 0;
    double lon = 0;
    double precision = 0;
    int64_t ageMs = 0;
};

// O que as telas leem da localizacao.
struct LocationView {
    bool on = false;          // as marcas da ultima resposta do servidor (e das recusas): ligada,
    bool sends = false;       // manda
    bool paused = false;      // e pausada
    std::string hours;        // o WorkHoursText do expediente ("" sem ele)
    bool locating = false;    // o GPS ligado agora
    bool missingPrecise = false;   // o ultimo SetAccess: sem a localizacao precisa,
    bool missingAlways = false;    // sem o "Sempre"
    bool servicesOff = false;      // e com os servicos de localizacao desligados
};

// O que o motor usa de fora. Tudo e chamado na thread do motor (no DesktopApp, a fila de comandos).
struct LocationDeps {
    Clock& clock;           // a hora da parede
    Scheduler& scheduler;   // as tarefas rodam na thread do motor
    std::function<std::optional<ChatLink>()> link;                // a ligacao ao chat (nada: fora do chat)
    std::function<std::optional<LocationAccount>()> account;      // a conta de agora (nada: sem conta)
    // Um pedido ao servidor. A resposta vem uma vez, na thread do motor, mais tarde (nunca dentro da chamada).
    std::function<void(const ChatHttpRequest&, std::function<void(const ChatHttpResponse&)>)> request;
    std::function<void(bool on)> gps;      // liga e desliga o GPS; so quando muda
    std::function<void(bool on)> watch;    // a vigia das mudancas grandes de lugar; so quando muda
    std::function<void()> removed;         // o 401 "chave": quem chama esquece a ligacao e a lista
    std::function<void()> changed;         // a View mudou
    std::function<void(const std::string&)> log;   // as linhas do diagnostico
};

// A localizacao do iPhone (spec das telas novas do iPhone, 4.5; a porta do LocationController do Android 0.2.1):
// consulta o servidor do chat, liga e desliga o GPS e manda a posicao.
// - As consultas (GET /api/v1/localizacao) vem no Start, no ConsultNow e na NextConsult da ultima resposta. Uma sem
//   resposta volta a cada minuto ate uma responder, e o ultimo estado respondido vale ate o muda. No muda, o motor para
//   antes de consultar (o estado fica fora do expediente) e so a resposta seguinte diz como ficou. Suspenso, o iPhone
//   atrasa as tarefas, e a hora da parede, nao: a volta e a posicao que chega conferem a hora e param tambem, e a
//   consulta vem um minuto depois. Um muda que ja passou na resposta, e o 409 "foraDoExpediente" antes do muda
//   conhecido, trazem a consulta em um minuto.
// - Localiza com tudo junto (Locates e o acesso completo): liga o GPS e marca uma volta por minuto. A primeira
//   posicao valida do ciclo vai na hora (e as voltas seguem dela); cada volta manda a mais nova que chegou desde a
//   anterior (ou a guardada), quando o ShouldSend deixa, com a hora da volta. A idade que vai e a da chegada mais o
//   tempo desde ela, e a que passaria do limite do servidor sai sem ir. Uma posicao com um numero que nao e finito,
//   mais velha que o limite, tirada antes de o ciclo comecar ou que chega com o GPS desligado, nao vale.
// - Um pedido por vez: uma volta com um pedido a caminho guarda a posicao (so a mais nova), e uma consulta espera o
//   pedido a caminho. Sem resposta, a posicao fica guardada para uma volta seguinte.
// - Toda parada desliga o GPS na hora e joga fora a posicao guardada e o ultimo envio, e o envio a caminho deixa de
//   valer (a resposta dele nao muda nada). O Stop para tudo: as consultas, as tarefas e os pedidos a caminho.
// - Antes da primeira consulta e de cada envio, entra no chat como a conta de agora (POST /api/v1/pessoas/eu), uma vez
//   por ligacao e conta (so na memoria). Outro ramal (ou outra chave) e outra pessoa: no comeco de uma consulta, o
//   estado, as marcas e os pedidos a caminho da pessoa de antes saem antes de entrar, e o GPS fica desligado ate a
//   entrada dar certo; num envio, a entrada que da certo consulta antes de mandar. O 409 "pessoa" entra de novo, e a
//   posicao vai na volta seguinte. O 401 "chave" (so o da chave de agora) chama o removed e para tudo; sem a ligacao
//   ou sem a conta, tambem para tudo. A resposta a um pedido feito com outra chave nao vale.
// - O iPhone (spec, 4.5): sem o acesso completo, o GPS fica desligado e nao ha voltas (o iPhone nao deixa o app
//   acordado); o semLocalizacao vai so no Start, no Foreground e no Wake, com o Locates e no maximo a cada 2 min. A
//   falta que aparece no meio do ciclo desliga o GPS na hora, e o acesso que volta o liga. O Foreground e o Wake
//   consultam se a ultima consulta comecou ha um minuto ou mais. A vigia das mudancas grandes de lugar fica ligada com
//   a ligacao, a conta e a ultima resposta com as marcas ligada e manda (tambem fora do expediente e com a pausa): e
//   ela que acorda o app.
// - O diagnostico recebe so as linhas fixas (cada situacao quando muda, e a da posicao mandada na primeira depois de o
//   GPS ligar e no maximo a cada 10 min): nunca a posicao, a chave ou o corpo de uma resposta.
class LocationEngine {
public:
    explicit LocationEngine(LocationDeps deps);
    ~LocationEngine();   // tira as tarefas dele do agendador
    LocationEngine(const LocationEngine&) = delete;
    LocationEngine& operator=(const LocationEngine&) = delete;

    void Start();        // a abertura do app (com ou sem a interface), e o Entrar depois do Sair
    void Stop();         // o Sair: para tudo
    void ConsultNow();   // depois do chatLink e do chatUnlink; so entre o Start e o Stop
    void Foreground();   // o app veio para a frente
    void Wake();         // o iPhone acordou o app (uma mudanca grande de lugar, uma ligacao)
    void SetAccess(const LocationAccess& access);
    void OnFix(const LocationFix& fix);
    const LocationView& View() const { return view_; }

private:
    // Uma posicao a espera do envio: a idade que ela tinha ao chegar e a hora (da parede) em que chegou.
    struct Kept {
        double lat = 0;
        double lon = 0;
        double precision = 0;
        int64_t ageMs = 0;
        int64_t arrivedMs = 0;
    };
    // Uma tarefa marcada: o id no agendador e a geracao. A tarefa de outra geracao sai sem fazer nada (o agendador do
    // DesktopApp nao tira a tarefa que ja saiu dele).
    struct Timer {
        int id = 0;
        uint64_t generation = 0;
    };
    // O pedido a caminho: de que ele e parte (a consulta, com a entrada dela; o envio de uma posicao, com a entrada
    // dele; ou o semLocalizacao) e a geracao dele (a resposta de outra geracao sai sem fazer nada).
    enum class Part { None, Consult, Send, NoLocation };
    struct Asking {
        Part part = Part::None;
        uint64_t generation = 0;
    };
    // Com quem o motor entrou no chat: a chave da ligacao, o ramal e o nome.
    struct Entered {
        std::string key;
        std::string ramal;
        std::string name;
    };

    void Arm(Timer& timer, int64_t delayMs, void (LocationEngine::*task)());
    void Disarm(Timer& timer);
    void Ask(const ChatHttpRequest& request, Part part, std::function<void(const ChatHttpResponse&)> then);
    void DropSend();
    void Enter(const ChatLink& link, const LocationAccount& account, Part part, std::function<void(bool)> then);
    bool EnteredAs(const ChatLink& link, const LocationAccount& account) const;
    bool AnotherPerson(const ChatLink& link, const LocationAccount& account) const;
    void ForgetPerson();
    void NewPerson();
    void ReEnter();
    void OutOfChat(const char* why);
    void Removed();

    void OnEvent();
    void Consult();
    void AskState(const std::string& key, std::function<void()> after = nullptr);
    void Answered(const LocationState& answer);
    void NoAnswer();
    void ChangePassed();
    bool ChangeHasPassed(int64_t nowMs);
    void Reevaluate();
    void StartCycle();
    void StopCycle();
    void StopAll();
    void Turn();
    void Send(const Kept& position, int64_t turnMs);
    void PutPosition(const std::string& key, const Kept& position, int64_t turnMs);
    void Sent(const ChatHttpResponse& response, const Kept& position, int64_t turnMs);
    void Refused(int status, const std::string& error);
    void Keep(const Kept& position);
    void MaybeSendNoLocation();
    void SendNoLocation(int64_t nowMs);
    void PutNoLocation(const std::string& key);
    void UpdateWatch();
    void NoteSent();
    bool FullAccess() const;
    const char* WhyStopped() const;
    void SetGps(bool on);
    void Show(const LocationView& view);
    void ClearView();
    void Note(const std::string& line);

    LocationDeps deps_;
    LocationView view_;
    LocationAccess access_;
    bool running_ = false;
    bool linked_ = false;
    std::optional<LocationState> state_;
    std::optional<int64_t> changesAt_;   // a hora (da parede) do muda que vale; a tarefa dele e o changeTimer_
    // O ultimo muda que passou aqui: uma resposta com um muda ate ele diz o estado de antes dele (a consulta saiu antes
    // do muda, ou o relogio do servidor esta atras) e nao liga o ciclo.
    std::optional<int64_t> passedChangeMs_;
    std::optional<Entered> entered_;
    bool mustReenter_ = false;   // o 409 "pessoa": o servidor esqueceu quem esta neste iPhone
    Timer consultTimer_;
    Timer changeTimer_;
    Timer turnTimer_;
    Asking asking_;
    uint64_t askGeneration_ = 0;
    bool consultPending_ = false;   // uma consulta esperando o pedido a caminho
    std::optional<int64_t> lastConsultMs_;   // a hora (da parede) em que a ultima consulta comecou
    bool watchOn_ = false;

    // O semLocalizacao (sem o acesso completo): so num acontecimento (o Start, o Foreground e o Wake), com o Locates e
    // no maximo a cada 2 min.
    bool noLocationDue_ = false;
    std::optional<int64_t> lastNoLocationMs_;

    // O ciclo das posicoes: ligado, a hora (da parede) em que comecou, se uma posicao ja foi tentada nele, a mais nova
    // que chegou desde a volta anterior, a guardada e o ultimo envio aceito.
    bool cycling_ = false;
    uint64_t cycleGeneration_ = 0;   // muda a cada ciclo que comeca
    bool gpsOn_ = false;
    int64_t cycleStartMs_ = 0;
    bool triedInCycle_ = false;
    std::optional<Kept> newest_;
    std::optional<Kept> kept_;
    std::optional<SentPosition> last_;

    std::string situation_;   // a ultima linha de situacao no diagnostico
    std::optional<int64_t> sentNotedMs_;   // a ultima linha da posicao mandada (desde que o GPS ligou)
};

}  // namespace starsonic
