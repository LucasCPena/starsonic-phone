// O motor da localizacao do iPhone (LocationEngine, Localizacao.h; spec das telas novas do iPhone, 4.5): as consultas,
// o expediente e as posicoes, com o relogio, o servidor do chat e o GPS falsos (location_rig.h). As regras sao as do
// LocationController do Android 0.2.1, com o GPS do iPhone (as posicoes chegam sozinhas enquanto ele esta ligado) e os
// pedidos que respondem depois. Os casos seguem os do LocationControllerTest.kt.
#include <cmath>
#include <limits>
#include <memory>
#include <optional>
#include <string>
#include <vector>

#include "Localizacao.h"
#include "location_rig.h"
#include "nlohmann/json.hpp"
#include "test_support.h"

using namespace starsonic;
using namespace location_test;
using nlohmann::json;

namespace {

const char* const kPaused = R"({"erro":"pausada"})";
const char* const kOutOfShift = R"({"erro":"foraDoExpediente"})";

// Uma posicao parada no ponto de sempre, com a idade dada.
LocationFix At(int64_t ageMs) { return LocationFix{kLat, kLon, 8.0, ageMs}; }

// As posicoes dadas, uma por vez, e depois nenhuma.
LocationRig::Next Each(std::vector<LocationFix> fixes) {
    auto index = std::make_shared<size_t>(0);
    return [fixes, index]() -> std::optional<LocationFix> {
        if (*index >= fixes.size()) return std::nullopt;
        return fixes[(*index)++];
    };
}

}  // namespace

TEST_CASE("engine: consults on start") {
    LocationRig r;
    r.Link();
    r.engine.ConsultNow();   // antes do Start: nada
    r.time.Advance(0);
    CHECK(r.server.calls.empty());
    r.Start();
    CHECK(r.server.First(2) == std::vector<std::string>{"entrar:2001", "localizacao"});
    CHECK(r.engine.View().on);
    CHECK(r.engine.View().sends);
    CHECK_FALSE(r.engine.View().paused);
    CHECK(r.engine.View().hours == "de segunda a sexta, das 8:00 \xc3\xa0s 18:00");
    // Os pedidos: o endereco do servidor do chat, a chave e os corpos.
    REQUIRE(r.server.requests.size() == 2);
    const ChatHttpRequest& enter = r.server.requests[0];
    CHECK(enter.method == "POST");
    CHECK(enter.url == "https://chat.starcloud-starsonic.com.br:8443/api/v1/pessoas/eu");
    CHECK(enter.key == kKey);
    CHECK(json::parse(enter.body) == json{{"ramal", "2001"}, {"nome", "Bruno Lima"}});
    const ChatHttpRequest& consult = r.server.requests[1];
    CHECK(consult.method == "GET");
    CHECK(consult.url == "https://chat.starcloud-starsonic.com.br:8443/api/v1/localizacao");
    CHECK(consult.key == kKey);
    CHECK(consult.body.empty());
}

TEST_CASE("engine: locates during the shift") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.Start();
    CHECK(r.gps == std::vector<bool>{true});
    CHECK(r.Positions().size() == 1);   // a primeira vai logo
    r.Minutes(5);
    CHECK(r.Positions().size() == 6);   // andando 100 m por minuto, todas vao
    CHECK(r.engine.View().locating);
    CHECK(r.HasLog("localizacao: ligada no expediente"));
    // O envio: o endereco, a chave e a posicao como chegou.
    const ChatHttpRequest& sent = r.server.requests[2];
    CHECK(sent.method == "PUT");
    CHECK(sent.url == "https://chat.starcloud-starsonic.com.br:8443/api/v1/localizacao/posicao");
    CHECK(sent.key == kKey);
    CHECK(r.Positions()[0].lat == r.delivered[0].lat);
    CHECK(r.Positions()[0].lon == kLon);
    CHECK(r.Positions()[0].precision == 8.0);
    CHECK(r.Positions()[0].ageMs == 0);
}

TEST_CASE("engine: still sends every two minutes") {
    LocationRig r;
    r.Link();
    r.next = r.Still();
    r.Start();
    r.Minutes(6);
    CHECK(r.Positions().size() == 4);   // 0, 2, 4 e 6 min
    // Abrir o app consulta, e o ritmo das posicoes segue o mesmo: nada vai a mais.
    r.engine.ConsultNow();
    r.time.Advance(0);
    CHECK(r.Count("localizacao") == 2);
    CHECK(r.Positions().size() == 4);
}

TEST_CASE("engine: slow answers keep the two minute rhythm") {
    LocationRig r;
    r.Link();
    r.next = r.Still();
    r.server.sendDelayMs = 5 * kSecond;
    r.Start();
    r.Minutes(4);
    CHECK(r.Positions().size() == 3);   // 0, 2 e 4 min: os 2 min contam das voltas, e nao das respostas
}

TEST_CASE("engine: no mark, no location") {
    LocationRig r;
    r.Link();
    ServerState state;
    state.manda = false;
    r.server.estado.body = state.Body();
    r.next = r.Walking();
    r.Start();
    r.Minutes(10);
    CHECK(r.gps.empty());
    CHECK(r.Positions().empty());
    CHECK(r.server.calls == std::vector<std::string>{"entrar:2001", "localizacao"});
    CHECK(r.engine.View().on);
    CHECK_FALSE(r.engine.View().sends);
    CHECK_FALSE(r.engine.View().locating);
    CHECK(r.HasLog("localizacao: parada (sem a marca)"));
}

TEST_CASE("engine: a pause turns the gps off at once") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.Start();
    r.server.aoMandar = ChatHttpResponse{409, kPaused};
    r.Minutes(1);
    CHECK(r.gps == std::vector<bool>{true, false});
    CHECK(r.engine.View().paused);
    CHECK_FALSE(r.engine.View().locating);
    const size_t sent = r.Positions().size();
    r.Minutes(30);
    CHECK(r.Positions().size() == sent);
    CHECK(r.gps == std::vector<bool>{true, false});
    CHECK(r.HasLog("localizacao: parada (pausada)"));
}

TEST_CASE("engine: resumes on the next consult") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.Start();
    r.server.aoMandar = ChatHttpResponse{409, kPaused};
    r.Minutes(1);
    REQUIRE(r.engine.View().paused);
    r.server.aoMandar = ChatHttpResponse{204, ""};
    const size_t before = r.Positions().size();
    r.time.Advance(kHour - 61 * kSecond);   // a consulta da hora diz que a pausa acabou
    CHECK_FALSE(r.engine.View().paused);
    CHECK(r.engine.View().locating);
    CHECK(r.gps == std::vector<bool>{true, false, true});
    r.time.Advance(kSecond);
    r.Deliver();   // a primeira depois do Retomar vai logo
    CHECK(r.Positions().size() == before + 1);
    CHECK(std::vector<std::string>(r.server.calls.end() - 2, r.server.calls.end()) ==
          std::vector<std::string>{"localizacao", "posicao"});
}

TEST_CASE("engine: stops at the change without an answer") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.server.estado.body = Inside(kStart + 10 * kMinute + 30 * kSecond);
    r.Start();
    r.Offline();
    r.Minutes(10);   // ate 10 min 1 s
    CHECK(r.engine.View().locating);
    r.time.Advance(29 * kSecond);   // o muda: para, mesmo sem resposta do servidor
    CHECK_FALSE(r.engine.View().locating);
    CHECK(r.gps == std::vector<bool>{true, false});
    const size_t tries = r.Positions().size();
    r.Minutes(60);
    CHECK(r.Positions().size() == tries);
    CHECK(r.HasLog("localizacao: parada (fora do expediente)"));
}

TEST_CASE("engine: stops at the change even asleep") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.server.estado.body = Inside(kStart + 10 * kMinute + 30 * kSecond);
    r.Start();
    r.Offline();
    r.Minutes(5);
    CHECK(r.engine.View().locating);
    const size_t tries = r.Positions().size();
    r.time.Sleep(kHour);   // suspenso: a hora da parede passa do muda, e nada roda
    r.time.Advance(0);     // o primeiro acontecimento depois de acordar: a volta atrasada ve o muda que passou
    CHECK(r.Positions().size() == tries);
    CHECK_FALSE(r.engine.View().locating);
    CHECK(r.gps == std::vector<bool>{true, false});
    CHECK(r.HasLog("localizacao: parada (fora do expediente)"));
}

TEST_CASE("engine: a position that arrives after the change does not go") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.server.estado.body = Inside(kStart + 10 * kMinute + 30 * kSecond);
    r.Start();
    r.Minutes(9);                  // as posicoes vao
    r.time.Advance(59 * kSecond);  // 10 min
    r.time.Sleep(kMinute);         // suspenso, passa do muda (10 min 30 s) sem a tarefa dele
    const size_t sent = r.Positions().size();
    r.engine.OnFix(*r.next());     // a posicao chega depois do muda: nao vai
    r.time.Advance(0);
    CHECK(r.Positions().size() == sent);
    CHECK_FALSE(r.engine.View().locating);
    CHECK(r.gps == std::vector<bool>{true, false});
}

TEST_CASE("engine: an out of shift refusal stops") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.Start();
    // O expediente acabou no servidor: a recusa e a consulta dizem o mesmo.
    r.server.aoMandar = ChatHttpResponse{409, kOutOfShift};
    ServerState out;
    out.dentro = false;
    out.muda = kStart + 16 * kHour;
    r.server.estado.body = out.Body();
    r.Minutes(1);   // a recusa para na hora
    CHECK_FALSE(r.engine.View().locating);
    CHECK(r.gps == std::vector<bool>{true, false});
    r.Minutes(30);
    CHECK(r.gps == std::vector<bool>{true, false});
    CHECK(r.HasLog("localizacao: parada (fora do expediente)"));
}

TEST_CASE("engine: offline it keeps only the newest") {
    LocationRig r;
    r.Link();
    std::vector<LocationFix> taken;
    for (int i = 1; i <= 5; ++i) taken.push_back(LocationFix{North(100.0 * i), kLon, 8.0, 1000LL * (i - 1)});
    r.next = Each(taken);   // 5 posicoes, e depois nenhuma
    r.server.aoMandar = ChatHttpResponse{0, ""};
    r.Start();      // 0 min: a primeira nao vai
    r.Minutes(4);   // 1 a 4 min: cada nova toma o lugar da anterior
    std::vector<SentFix> sent = r.Positions();
    REQUIRE(sent.size() == 5);
    for (size_t i = 0; i < 5; ++i) CHECK(sent[i].lat == taken[i].lat);
    r.server.aoMandar = ChatHttpResponse{204, ""};
    r.Minutes(1);   // 5 min: a internet voltou, sem posicao nova: a guardada vai, uma vez
    sent = r.Positions();
    REQUIRE(sent.size() == 6);
    CHECK(sent[5].lat == taken[4].lat);
    // A idade na hora de mandar: a que ela tinha ao chegar mais o tempo desde a chegada (o segundo ate a volta em que
    // ela falhou e o minuto que esperou).
    CHECK(sent[5].ageMs == taken[4].ageMs + 61 * kSecond);
    r.time.Advance(5 * kMinute);
    CHECK(r.Positions().size() == 6);
}

TEST_CASE("engine: a position too old does not go") {
    LocationRig r;
    r.Link();
    // A posicao vem na segunda entrega (a de 1 min), tirada 3 s antes; antes e depois, nenhuma. A primeira valida do
    // ciclo vai na hora, e as voltas seguem dela.
    auto count = std::make_shared<int>(0);
    r.next = [count]() -> std::optional<LocationFix> {
        if (++*count == 2) return At(3 * kSecond);
        return std::nullopt;
    };
    r.server.aoMandar = ChatHttpResponse{0, ""};
    r.Start();
    r.Minutes(10);   // 1 a 10 min: a guardada vai de novo a cada minuto, um minuto mais velha
    std::vector<int64_t> ages;
    for (const SentFix& fix : r.Positions()) ages.push_back(fix.ageMs);
    std::vector<int64_t> expected;
    for (int k = 0; k < 10; ++k) expected.push_back(3 * kSecond + k * kMinute);
    CHECK(ages == expected);
    r.server.aoMandar = ChatHttpResponse{204, ""};
    r.Minutes(1);    // 11 min: teria 603 s ao ir; sai sem ir
    CHECK(r.Positions().size() == 10);
    r.Minutes(5);
    CHECK(r.Positions().size() == 10);

    // Uma que ja chega mais velha que o limite vale como nenhuma; a do limite vai (a primeira do ciclo, na hora).
    LocationRig s;
    s.Link();
    s.Start();
    s.Minutes(10);
    s.engine.OnFix(At(kLocationOldestMs + 1));
    s.time.Advance(0);
    CHECK(s.Positions().empty());
    s.engine.OnFix(At(kLocationOldestMs));
    s.time.Advance(0);
    REQUIRE(s.Positions().size() == 1);
    CHECK(s.Positions()[0].ageMs == kLocationOldestMs);
}

TEST_CASE("engine: only finite numbers") {
    LocationRig r;
    r.Link();
    const double nan = std::numeric_limits<double>::quiet_NaN();
    const double inf = std::numeric_limits<double>::infinity();
    const std::vector<LocationFix> bad = {LocationFix{nan, kLon, 8.0, 1000}, LocationFix{kLat, inf, 8.0, 1000},
                                          LocationFix{kLat, kLon, nan, 1000}, LocationFix{-inf, kLon, 8.0, 1000}};
    auto index = std::make_shared<size_t>(0);
    r.next = [bad, index]() -> std::optional<LocationFix> {
        if (*index < bad.size()) return bad[(*index)++];
        return At(0);
    };
    r.Start();       // a primeira ruim
    r.Minutes(3);    // as outras tres ruins: nenhuma vai
    CHECK(r.Positions().empty());
    r.Minutes(1);    // uma boa: a primeira valida do ciclo vai na hora
    CHECK(r.Positions().size() == 1);
    // A que nao e finita vale como nenhuma posicao: a guardada vai no lugar dela.
    r.next = nullptr;
    r.server.aoMandar = ChatHttpResponse{0, ""};
    r.time.Advance(30 * kSecond);
    r.engine.OnFix(LocationFix{North(100.0), kLon, 8.0, 0});
    r.time.Advance(kMinute);   // a volta: nao vai, e fica guardada
    REQUIRE(r.Positions().size() == 2);
    r.server.aoMandar = ChatHttpResponse{204, ""};
    r.engine.OnFix(LocationFix{nan, nan, nan, 0});
    r.time.Advance(kMinute);   // a volta seguinte: a guardada vai
    const std::vector<SentFix> sent = r.Positions();
    REQUIRE(sent.size() == 3);
    CHECK(sent[2].lat == sent[1].lat);
    for (const SentFix& fix : sent) {
        CHECK(std::isfinite(fix.lat));
        CHECK(std::isfinite(fix.lon));
        CHECK(std::isfinite(fix.precision));
    }
}

TEST_CASE("engine: a position from before the cycle does not go") {
    LocationRig r;
    r.Link();
    // A primeira foi tirada 4 s antes de o ciclo comecar (a idade de 5 s, um segundo depois dele); depois, as de agora.
    auto count = std::make_shared<int>(0);
    r.next = [count]() -> std::optional<LocationFix> { return ++*count == 1 ? At(5 * kSecond) : At(0); };
    r.Start();
    CHECK(r.delivered.size() == 1);
    CHECK(r.Positions().empty());
    r.Minutes(1);   // a seguinte, tirada depois do comeco, vai
    REQUIRE(r.Positions().size() == 1);
    CHECK(r.Positions()[0].ageMs == 0);
}

TEST_CASE("engine: a clock that went back does not stop the positions") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.Start();
    r.Minutes(2);
    REQUIRE(r.Positions().size() == 3);
    // O iPhone acerta o relogio, que estava uma hora adiantado: a hora da parede fica antes do comeco do ciclo e do
    // ultimo envio. O tempo desde eles e desconhecido, e as posicoes continuam a ir.
    r.time.SetNow(r.time.NowMs() - kHour);
    r.Minutes(3);
    CHECK(r.Positions().size() == 6);
}

TEST_CASE("engine: a position taken during the pause does not go after resuming") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.Start();
    r.server.aoMandar = ChatHttpResponse{409, kPaused};
    r.Minutes(1);   // a pausa
    REQUIRE_FALSE(r.engine.View().locating);
    r.server.aoMandar = ChatHttpResponse{204, ""};
    const size_t before = r.Positions().size();
    r.time.Advance(kHour - 61 * kSecond);   // o Retomar chega na consulta da hora
    REQUIRE(r.engine.View().locating);
    r.time.Advance(kSecond);
    r.engine.OnFix(LocationFix{North(1000.0), kLon, 8.0, 5 * kMinute});   // de 5 min atras, tirada na pausa
    r.time.Advance(0);
    CHECK(r.Positions().size() == before);
    r.Minutes(1);   // a seguinte, tirada depois do Retomar, vai
    CHECK(r.Positions().size() == before + 1);
}

TEST_CASE("engine: an out of shift refusal before the change consults in one minute") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.Start();   // a consulta: no expediente, ate daqui a 10 h
    // A recusa diz que a posicao e de fora do expediente, e o muda da consulta ainda nao chegou: o servidor e o iPhone
    // discordam. Uma hora parado custaria caro.
    r.server.aoMandar = ChatHttpResponse{409, kOutOfShift};
    r.Minutes(1);
    CHECK_FALSE(r.engine.View().locating);
    CHECK(r.Count("localizacao") == 1);
    r.server.aoMandar = ChatHttpResponse{204, ""};
    r.Minutes(1);   // a consulta vem um minuto depois, e nao na da hora
    CHECK(r.Count("localizacao") == 2);
    CHECK(r.engine.View().locating);
}

TEST_CASE("engine: a change passed asleep consults in one minute") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.server.estado.body = Inside(kStart + 10 * kMinute + 30 * kSecond);
    r.Start();
    r.Minutes(5);
    // Suspenso, o iPhone passa do muda: a tarefa dele e a consulta marcada para logo depois dele atrasam.
    r.time.Sleep(kHour);
    ServerState out;
    out.dentro = false;
    out.muda = kStart + 24 * kHour;
    r.server.estado.body = out.Body();
    const size_t consults = r.Count("localizacao");
    r.time.Advance(0);   // a volta atrasada ve que a hora da parede passou do muda, e para
    CHECK_FALSE(r.engine.View().locating);
    CHECK(r.Count("localizacao") == consults);
    r.time.Advance(kMinute - 1);
    CHECK(r.Count("localizacao") == consults);
    r.time.Advance(1);   // a consulta vem um minuto depois, e nao na tarefa atrasada
    CHECK(r.Count("localizacao") == consults + 1);
    CHECK_FALSE(r.engine.View().locating);
}

TEST_CASE("engine: a change already past consults soon") {
    LocationRig r;
    r.Link();
    // O relogio do iPhone a frente do do servidor: a resposta traz um muda que, para o iPhone, ja passou.
    ServerState out;
    out.dentro = false;
    out.muda = kStart - 10 * kSecond;
    r.server.estado.body = out.Body();
    r.Start();
    CHECK(r.Count("localizacao") == 1);
    CHECK_FALSE(r.engine.View().locating);
    r.server.estado.body = Inside();
    r.Minutes(1);   // de novo daqui a um minuto, e nao daqui a uma hora
    CHECK(r.Count("localizacao") == 2);
    CHECK(r.engine.View().locating);
}

TEST_CASE("engine: a consult without an answer tries again") {
    LocationRig r;
    r.Link();
    r.server.estado = ChatHttpResponse{0, ""};
    r.Start();
    CHECK(r.Count("localizacao") == 1);
    CHECK(r.gps.empty());
    r.Minutes(1);
    CHECK(r.Count("localizacao") == 2);
    r.server.estado = ChatHttpResponse{503, ""};   // uma recusa que espera vale como sem resposta
    r.Minutes(1);
    CHECK(r.Count("localizacao") == 3);
    r.server.estado = ChatHttpResponse{200, "isto nao e json"};   // e uma resposta que nao se le tambem
    r.Minutes(1);
    CHECK(r.Count("localizacao") == 4);
    r.server.estado = ChatHttpResponse{200, Inside()};
    r.Minutes(1);
    CHECK(r.Count("localizacao") == 5);
    CHECK(r.engine.View().locating);
    r.Minutes(59);   // respondida: a proxima e a da hora
    CHECK(r.Count("localizacao") == 5);
    // A da hora sem resposta: o estado respondido vale ate o muda, e ela e tentada de novo a cada minuto.
    r.server.estado = ChatHttpResponse{0, ""};
    r.Minutes(1);
    CHECK(r.Count("localizacao") == 6);
    CHECK(r.engine.View().locating);
    r.Minutes(1);
    CHECK(r.Count("localizacao") == 7);
    CHECK(r.engine.View().locating);
}

TEST_CASE("engine: stopping drops the unsent position") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.server.aoMandar = ChatHttpResponse{0, ""};
    r.Start();   // a primeira nao vai e fica guardada
    r.server.segurar = true;
    r.Minutes(1);   // a segunda a caminho
    REQUIRE(r.server.held.size() == 1);
    r.engine.Stop();   // o GPS desliga na hora
    CHECK(r.gps == std::vector<bool>{true, false});
    CHECK_FALSE(r.engine.View().locating);
    r.server.Answer(0, 0, "");   // a resposta de antes do Stop: nao muda nada
    r.time.Advance(0);
    CHECK(r.gps == std::vector<bool>{true, false});
    r.server.segurar = false;
    r.server.aoMandar = ChatHttpResponse{204, ""};
    r.engine.Start();
    r.time.Advance(0);
    REQUIRE(r.gps == std::vector<bool>{true, false, true});
    const size_t tries = r.Positions().size();
    CHECK(tries == 2);
    r.time.Advance(2 * kMinute);   // sem posicao nova: nenhuma das de antes do Stop vai
    CHECK(r.Positions().size() == tries);
    r.Deliver();   // uma nova vai na hora
    REQUIRE(r.Positions().size() == tries + 1);
    CHECK(r.Positions().back().lat == r.delivered.back().lat);
}

TEST_CASE("engine: the age counts from the arrival") {
    LocationRig r;
    r.Link();
    r.server.aoMandar = ChatHttpResponse{0, ""};
    r.Start();
    r.time.Advance(10 * kSecond);
    r.engine.OnFix(At(3 * kSecond));   // a primeira do ciclo: tenta na hora, e fica guardada
    r.time.Advance(kMinute);           // tenta de novo, e fica guardada
    r.server.aoMandar = ChatHttpResponse{204, ""};
    r.time.Advance(kMinute);           // vai, 2 min depois de chegar
    const std::vector<SentFix> sent = r.Positions();
    REQUIRE(sent.size() == 3);
    CHECK(sent[0].ageMs == 3 * kSecond);
    CHECK(sent[1].ageMs == 63 * kSecond);
    CHECK(sent[2].ageMs == 123 * kSecond);
}

TEST_CASE("engine: late timers do nothing after a stop") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.time.lateCancel = true;   // as tarefas tiradas rodam assim mesmo
    r.Start();
    r.Minutes(2);
    CHECK(r.Positions().size() == 3);   // as tarefas trocadas no caminho tambem nao mandam a mais
    const size_t calls = r.server.calls.size();
    r.engine.Stop();
    r.time.Advance(11 * kHour);   // as voltas, a consulta e o muda marcados antes do Stop rodam agora
    CHECK(r.server.calls.size() == calls);
    CHECK(r.gps == std::vector<bool>{true, false});
    CHECK_FALSE(r.engine.View().locating);
    CHECK(r.time.Pending() == 0);   // e nenhuma marca outra: parado, nada fica rodando
}

TEST_CASE("engine: late answers after a stop do nothing") {
    LocationRig r;
    r.Link();
    r.server.segurar = true;
    r.engine.Start();
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 1);   // a entrada
    r.server.Answer(0, 200, kPersonBody);
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 2);   // a consulta a caminho
    r.engine.Stop();
    const int changes = r.changed;
    r.server.Answer(1, 200, Inside());
    r.time.Advance(0);
    CHECK(r.gps.empty());
    CHECK_FALSE(r.engine.View().on);
    CHECK_FALSE(r.engine.View().sends);
    CHECK(r.engine.View().hours.empty());
    CHECK(r.changed == changes);
    CHECK(r.server.calls.size() == 2);

    // A entrada respondida depois do Stop tambem nao consulta.
    LocationRig s;
    s.Link();
    s.server.segurar = true;
    s.engine.Start();
    s.time.Advance(0);
    s.engine.Stop();
    s.server.Answer(0, 200, kPersonBody);
    s.time.Advance(0);
    CHECK(s.server.calls == std::vector<std::string>{"entrar:2001"});
}

TEST_CASE("engine: one request at a time") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.Start();
    r.server.segurar = true;
    r.Minutes(1);   // um envio a caminho
    REQUIRE(r.server.held.size() == 1);
    r.engine.ConsultNow();   // a consulta espera por ele
    r.time.Advance(0);
    CHECK(r.server.calls.back() == "posicao");
    r.Minutes(1);   // a volta com um pedido a caminho nao manda: a posicao fica guardada
    CHECK(r.server.held.size() == 1);
    r.server.segurar = false;
    r.server.Answer(0, 204, "");
    r.time.Advance(0);   // depois dele, a consulta
    CHECK(r.server.calls.back() == "localizacao");
    r.Minutes(1);   // e a volta seguinte manda a mais nova
    const std::vector<SentFix> sent = r.Positions();
    REQUIRE(sent.size() == 3);
    CHECK(sent[2].lat == r.delivered.back().lat);
}

TEST_CASE("engine: a late failure keeps the newer position") {
    LocationRig r;
    r.Link();
    r.next = Each({LocationFix{North(100.0), kLon, 8.0, 0}, LocationFix{North(200.0), kLon, 8.0, 0}});
    r.server.aoMandar = ChatHttpResponse{0, ""};
    r.server.sendDelayMs = 70 * kSecond;   // a resposta do primeiro envio vem depois da volta seguinte
    r.Start();      // 1 s: a primeira a caminho
    r.Minutes(1);   // 61 s: a segunda espera (um pedido por vez); 71 s: a primeira falha
    CHECK(r.Positions().size() == 1);
    r.server.aoMandar = ChatHttpResponse{204, ""};
    r.server.sendDelayMs = 0;
    r.Minutes(1);   // 121 s: vai a mais nova, e nao a que falhou
    const std::vector<SentFix> sent = r.Positions();
    REQUIRE(sent.size() == 2);
    CHECK(sent[1].lat == North(200.0));
}

TEST_CASE("engine: a send answered after the change does not count") {
    LocationRig r;
    r.Link();
    r.next = r.Still();
    r.server.estado.body = Inside(kStart + 10 * kMinute + 30 * kSecond);
    r.Start();
    r.Minutes(9);
    r.time.Advance(59 * kSecond);
    r.Deliver();
    r.server.segurar = true;
    r.time.Advance(kSecond);   // a volta de 10 min 1 s: o envio a caminho
    REQUIRE(r.server.held.size() == 1);
    r.time.Advance(29 * kSecond);   // o muda: o GPS desliga, e o envio a caminho deixa de valer
    CHECK(r.gps == std::vector<bool>{true, false});
    // A consulta de logo depois do muda vai sem esperar por ele, e diz que esta no expediente de novo (so para ver o
    // que a resposta de antes faria no ciclo novo).
    r.server.segurar = false;
    r.server.estado.body = Inside(kStart + 20 * kHour);
    r.time.Advance(5 * kSecond);
    REQUIRE(r.gps == std::vector<bool>{true, false, true});
    r.server.Answer(0, 204, "");   // a resposta do envio de antes do muda: nao conta
    r.time.Advance(kSecond);
    const size_t before = r.Positions().size();
    r.Deliver();   // parado no mesmo lugar, a primeira do ciclo novo vai na hora
    CHECK(r.Positions().size() == before + 1);
}

namespace {

const char* const kOtherKey = "Outra_chave-inventada-0123456789-ABCDEFGHIJ";
const char* const kKeyRefused = R"({"erro":"chave"})";
const char* const kNoPerson = R"({"erro":"pessoa"})";

// A pessoa de antes (o 2001) localizando, andando.
void Locating(LocationRig& r) {
    r.Link();
    r.next = r.Walking();
    r.Start();
    REQUIRE(r.engine.View().locating);
}

// Os ultimos n pedidos, resumidos.
std::vector<std::string> Last(const LocationRig& r, size_t n) {
    const auto& calls = r.server.calls;
    const auto begin = calls.end() - static_cast<std::ptrdiff_t>(std::min(n, calls.size()));
    return std::vector<std::string>(begin, calls.end());
}

}  // namespace

TEST_CASE("engine: an account change enters again") {
    LocationRig r;
    Locating(r);
    const size_t before = r.server.calls.size();
    r.account = LocationAccount{"2003", "Bruno Lima"};
    r.Minutes(1);   // antes do envio, entra como a pessoa nova e consulta as marcas dela
    REQUIRE(r.server.calls.size() == before + 3);
    CHECK(Last(r, 3) == std::vector<std::string>{"entrar:2003", "localizacao", "posicao"});
    CHECK(r.engine.View().locating);
}

TEST_CASE("engine: a new person without the mark does not send") {
    LocationRig r;
    Locating(r);
    const size_t sent = r.Positions().size();
    r.account = LocationAccount{"2003", "Bruno Lima"};
    ServerState state;
    state.manda = false;
    r.server.estado.body = state.Body();
    r.Minutes(1);
    CHECK(Last(r, 2) == std::vector<std::string>{"entrar:2003", "localizacao"});
    CHECK_FALSE(r.engine.View().locating);
    CHECK_FALSE(r.engine.View().sends);
    CHECK(r.gps == std::vector<bool>{true, false});
    r.Minutes(30);
    CHECK(r.Positions().size() == sent);
}

TEST_CASE("engine: no network on entering keeps the position") {
    LocationRig r;
    Locating(r);
    r.account = LocationAccount{"2003", "Bruno Lima"};
    r.server.aoEntrar = ChatHttpResponse{0, ""};
    r.Minutes(2);   // nao deu para entrar como a pessoa nova: nada vai, e a mais nova fica guardada
    CHECK(r.Positions().size() == 1);
    CHECK(r.Count("entrar:2003") == 2);
    const LocationFix newest = r.delivered.back();
    r.server.aoEntrar = ChatHttpResponse{200, kPersonBody};
    r.next = nullptr;
    r.Minutes(1);   // entra, consulta, e a guardada vai
    CHECK(Last(r, 3) == std::vector<std::string>{"entrar:2003", "localizacao", "posicao"});
    REQUIRE(r.Positions().size() == 2);
    CHECK(r.Positions().back().lat == newest.lat);
}

TEST_CASE("engine: an account that leaves stops everything") {
    LocationRig r;
    Locating(r);
    r.account.reset();
    r.engine.ConsultNow();   // a consulta seguinte: sem conta, para tudo
    r.time.Advance(0);
    CHECK(r.gps == std::vector<bool>{true, false});
    const LocationView& view = r.engine.View();
    CHECK_FALSE(view.on);
    CHECK_FALSE(view.sends);
    CHECK_FALSE(view.paused);
    CHECK(view.hours.empty());
    CHECK_FALSE(view.locating);
    CHECK(r.HasLog("localizacao: parada (sem conta)"));
    const size_t calls = r.server.calls.size();
    r.Minutes(180);
    CHECK(r.server.calls.size() == calls);

    // A volta tambem: a conta que sai no meio do ciclo para tudo no envio seguinte.
    LocationRig s;
    Locating(s);
    s.account.reset();
    s.Minutes(1);
    CHECK(s.gps == std::vector<bool>{true, false});
    CHECK(s.HasLog("localizacao: parada (sem conta)"));
    CHECK(s.Positions().size() == 1);
}

TEST_CASE("engine: removed on entering, consulting or sending") {
    // Ao entrar como a pessoa nova.
    LocationRig enter;
    Locating(enter);
    enter.account = LocationAccount{"2003", "Bruno Lima"};
    enter.server.aoEntrar = ChatHttpResponse{401, kKeyRefused};
    enter.Minutes(1);
    CHECK(enter.removed == 1);
    CHECK(enter.gps == std::vector<bool>{true, false});
    CHECK(enter.HasLog("localizacao: parada (iPhone tirado do chat)"));
    CHECK_FALSE(enter.engine.View().sends);
    const size_t calls = enter.server.calls.size();
    enter.time.Advance(3 * kHour);
    CHECK(enter.server.calls.size() == calls);
    CHECK(enter.removed == 1);

    // Na consulta.
    LocationRig consult;
    consult.Link();
    consult.server.estado = ChatHttpResponse{401, kKeyRefused};
    consult.Start();
    CHECK(consult.removed == 1);
    CHECK(consult.gps.empty());
    CHECK(consult.HasLog("localizacao: parada (iPhone tirado do chat)"));
    consult.time.Advance(3 * kHour);
    CHECK(consult.server.calls == std::vector<std::string>{"entrar:2001", "localizacao"});

    // No envio.
    LocationRig send;
    Locating(send);
    send.server.aoMandar = ChatHttpResponse{401, kKeyRefused};
    send.Minutes(1);
    CHECK(send.removed == 1);
    CHECK(send.gps == std::vector<bool>{true, false});
    CHECK(send.HasLog("localizacao: parada (iPhone tirado do chat)"));

    // O 401 sem o "chave" nao tira: espera.
    LocationRig other;
    Locating(other);
    other.server.aoMandar = ChatHttpResponse{401, ""};
    other.Minutes(2);
    CHECK(other.removed == 0);
    CHECK(other.gps == std::vector<bool>{true});
}

TEST_CASE("engine: the person enters again on 409 pessoa") {
    LocationRig r;
    r.Link();
    r.next = r.Still();
    r.Start();   // 0 min: vai
    r.server.aoMandar = ChatHttpResponse{409, kNoPerson};
    r.Minutes(2);   // 2 min: o servidor nao sabe quem esta no iPhone: entra de novo na hora
    CHECK(Last(r, 2) == std::vector<std::string>{"posicao", "entrar:2001"});
    r.server.aoMandar = ChatHttpResponse{204, ""};
    r.Minutes(1);   // 3 min: a posicao vai na volta seguinte, sem esperar os 2 min
    CHECK(Last(r, 1) == std::vector<std::string>{"posicao"});
    CHECK(r.Positions().size() == 3);
    CHECK(r.Count("entrar:2001") == 2);
}

TEST_CASE("engine: an edit that does not enter turns the gps off") {
    LocationRig r;
    Locating(r);
    CHECK(r.engine.View().sends);
    // O Editar troca o ramal e consulta, e a entrada como a conta nova falha: o estado e as marcas eram da pessoa de
    // antes.
    r.account = LocationAccount{"2003", "Ana Prado"};
    r.server.aoEntrar = ChatHttpResponse{0, ""};
    r.engine.ConsultNow();
    r.time.Advance(0);
    CHECK(r.gps == std::vector<bool>{true, false});
    CHECK_FALSE(r.engine.View().locating);
    CHECK_FALSE(r.engine.View().sends);
    r.Minutes(10);   // a entrada e tentada de novo a cada minuto, sem o GPS
    CHECK(r.gps == std::vector<bool>{true, false});
    CHECK(r.Positions().size() == 1);
    CHECK(r.Count("entrar:2003") == 11);
    // A entrada da certo: a consulta diz as marcas da pessoa nova, e ela localiza.
    r.server.aoEntrar = ChatHttpResponse{200, kPersonBody};
    r.Minutes(1);
    CHECK(r.engine.View().locating);
    CHECK(r.gps == std::vector<bool>{true, false, true});
}

TEST_CASE("engine: an edit to another ramal shows nothing of the previous person") {
    LocationRig r;
    r.Link();
    ServerState paused;
    paused.pausada = true;
    r.server.estado.body = paused.Body();
    r.Start();
    REQUIRE(r.engine.View().sends);
    REQUIRE(r.engine.View().paused);
    // O Editar para o 2003 consulta, e a entrada demora: antes dela, as marcas da pessoa de antes ja sairam.
    r.account = LocationAccount{"2003", "Ana Prado"};
    r.server.segurar = true;
    r.engine.ConsultNow();
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 1);
    CHECK(r.server.calls.back() == "entrar:2003");
    CHECK_FALSE(r.engine.View().sends);
    CHECK_FALSE(r.engine.View().paused);
    // Depois da entrada, a resposta da pessoa nova decide.
    r.server.Answer(0, 200, kPersonBody);
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 2);
    r.server.Answer(1, 200, Inside());
    r.time.Advance(0);
    CHECK(r.engine.View().sends);
    CHECK_FALSE(r.engine.View().paused);
    CHECK(r.engine.View().locating);
}

TEST_CASE("engine: an edit in the middle of a send shows nothing of the previous person") {
    LocationRig r;
    Locating(r);
    r.server.segurar = true;
    r.Minutes(1);   // o envio da pessoa de antes a caminho
    REQUIRE(r.server.held.size() == 1);
    r.account = LocationAccount{"2003", "Ana Prado"};
    r.engine.ConsultNow();   // o Editar
    r.time.Advance(0);
    CHECK_FALSE(r.engine.View().sends);
    CHECK_FALSE(r.engine.View().locating);
    // A resposta do envio de antes chega depois: nao volta as marcas da pessoa de antes.
    r.server.Answer(0, 409, kPaused);
    r.time.Advance(0);
    CHECK_FALSE(r.engine.View().sends);
    CHECK_FALSE(r.engine.View().paused);
    CHECK(r.gps == std::vector<bool>{true, false});
    // A entrada da pessoa nova (ja a caminho) e a consulta dela decidem.
    REQUIRE(r.server.held.size() == 2);
    CHECK(r.server.calls.back() == "entrar:2003");
    r.server.Answer(1, 200, kPersonBody);
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 3);
    r.server.Answer(2, 200, Inside());
    r.time.Advance(0);
    CHECK(r.engine.View().sends);
    CHECK_FALSE(r.engine.View().paused);
}

TEST_CASE("engine: not linked stops") {
    LocationRig r;
    r.Start();   // sem a ligacao
    CHECK(r.server.calls.empty());
    CHECK(r.gps.empty());
    CHECK(r.HasLog("localizacao: parada (fora do chat)"));
    r.Minutes(120);
    CHECK(r.server.calls.empty());
    // Ligado de novo (o chatLink chama o ConsultNow): recomeca.
    r.Link();
    r.engine.ConsultNow();
    r.time.Advance(0);
    CHECK(r.server.calls == std::vector<std::string>{"entrar:2001", "localizacao"});
    CHECK(r.engine.View().locating);

    // O chatUnlink no meio do ciclo: o GPS desliga, e nada mais vai.
    LocationRig s;
    Locating(s);
    s.link.reset();
    s.engine.ConsultNow();
    s.time.Advance(0);
    CHECK(s.gps == std::vector<bool>{true, false});
    CHECK_FALSE(s.engine.View().on);
    CHECK(s.HasLog("localizacao: parada (fora do chat)"));
    const size_t calls = s.server.calls.size();
    s.Minutes(120);
    CHECK(s.server.calls.size() == calls);
}

TEST_CASE("engine: a late answer for the previous person is ignored") {
    LocationRig r;
    r.Link();
    r.server.segurar = true;
    r.engine.Start();
    r.time.Advance(0);
    r.server.Answer(0, 200, kPersonBody);   // entrou como o 2001
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 2);     // a consulta do 2001 a caminho
    r.account = LocationAccount{"2003", "Ana Prado"};
    r.engine.ConsultNow();
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 3);     // a entrada do 2003
    const int changes = r.changed;
    r.server.Answer(1, 200, Inside());      // a resposta do 2001, tarde
    r.time.Advance(0);
    CHECK(r.gps.empty());
    CHECK_FALSE(r.engine.View().sends);
    CHECK(r.engine.View().hours.empty());
    CHECK(r.changed == changes);
    CHECK(r.server.held.size() == 3);       // e nao manda nada pela pessoa de antes
}

TEST_CASE("engine: a key change drops the old answers") {
    LocationRig r;
    r.Link();
    r.server.segurar = true;
    r.engine.Start();
    r.time.Advance(0);
    r.server.Answer(0, 200, kPersonBody);
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 2);   // a consulta com a chave de antes a caminho
    r.link = ChatLink{kOtherKey, "Outra Empresa"};
    r.server.Answer(1, 401, kKeyRefused);   // a resposta de antes (mesmo a que tiraria o iPhone) nao vale
    r.time.Advance(0);
    CHECK(r.removed == 0);
    CHECK(r.gps.empty());
    // A consulta seguinte vai com a chave nova (entrando antes).
    REQUIRE(r.server.held.size() == 3);
    CHECK(r.server.calls.back() == "entrar:2001");
    CHECK(r.server.requests.back().key == kOtherKey);
    r.server.Answer(2, 200, kPersonBody);
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 4);
    CHECK(r.server.calls.back() == "localizacao");
    CHECK(r.server.requests.back().key == kOtherKey);
    r.server.Answer(3, 200, Inside());
    r.time.Advance(0);
    CHECK(r.engine.View().locating);

    // Com o ConsultNow do chatLink: a consulta de antes tambem nao vale.
    LocationRig s;
    s.Link();
    s.server.segurar = true;
    s.engine.Start();
    s.time.Advance(0);
    s.server.Answer(0, 200, kPersonBody);
    s.time.Advance(0);
    s.link = ChatLink{kOtherKey, "Outra Empresa"};
    s.engine.ConsultNow();
    s.time.Advance(0);
    REQUIRE(s.server.held.size() == 3);
    CHECK(s.server.requests.back().key == kOtherKey);
    s.server.Answer(1, 200, Inside());   // a resposta com a chave de antes
    s.time.Advance(0);
    CHECK(s.gps.empty());
    CHECK_FALSE(s.engine.View().sends);
}

TEST_CASE("engine: a position of a stopped cycle does not go with the new person") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.server.estado.body = Inside(kStart + 2 * kMinute + 30 * kSecond);
    r.Start();
    r.Minutes(1);   // localizando como o 2001
    r.account = LocationAccount{"2003", "Ana Prado"};
    r.server.segurar = true;
    r.Minutes(1);   // 2 min: o envio entra como a pessoa nova (a caminho)
    REQUIRE(r.server.held.size() == 1);
    r.server.Answer(0, 200, kPersonBody);   // entrou: a consulta da pessoa nova a caminho
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 2);
    r.time.Advance(30 * kSecond);   // o muda (2 min 30 s): o ciclo para
    CHECK(r.gps == std::vector<bool>{true, false});
    r.server.Answer(1, 200, Inside(kStart + 10 * kHour));   // a nova localiza: um ciclo novo
    r.time.Advance(0);
    CHECK(r.gps == std::vector<bool>{true, false, true});
    CHECK(r.server.calls.back() == "localizacao");   // a posicao do ciclo que parou nao vai
}

namespace {

LocationAccess Missing(bool precise, bool always, bool servicesOn) {
    LocationAccess access;
    access.precise = precise;
    access.always = always;
    access.servicesOn = servicesOn;
    return access;
}

}  // namespace

TEST_CASE("engine: without permission it sends no location only on events") {
    LocationRig r;
    r.Link();
    r.next = r.Still();
    r.engine.SetAccess(Missing(false, true, true));
    CHECK(r.engine.View().missingPrecise);
    CHECK_FALSE(r.engine.View().missingAlways);
    CHECK_FALSE(r.engine.View().servicesOff);
    r.Start();   // o Start manda um, e o GPS nao liga
    CHECK(r.Count("semLocalizacao") == 1);
    CHECK(r.gps.empty());
    CHECK(json::parse(r.server.requests.back().body) == json{{"semLocalizacao", true}});
    r.time.Advance(10 * kMinute);   // sem voltas: nenhum a mais
    CHECK(r.Count("semLocalizacao") == 1);
    CHECK(r.Count("localizacao") == 1);
    r.engine.Foreground();   // 10 min depois do ultimo: manda
    r.time.Advance(0);
    CHECK(r.Count("semLocalizacao") == 2);
    r.time.Advance(kMinute);
    r.engine.Foreground();   // 1 min depois do ultimo: nao manda
    r.time.Advance(0);
    CHECK(r.Count("semLocalizacao") == 2);
    r.time.Advance(2 * kMinute);
    r.engine.Foreground();   // 3 min depois do ultimo: manda
    r.time.Advance(0);
    CHECK(r.Count("semLocalizacao") == 3);
    r.time.Advance(3 * kMinute);
    r.engine.Wake();   // 3 min depois desse: manda outro
    r.time.Advance(0);
    CHECK(r.Count("semLocalizacao") == 4);
    CHECK(r.gps.empty());
    CHECK(r.Positions().empty());
    CHECK(r.HasLog("localizacao: parada (sem permissao)"));

    // Sem o Locates (fora do expediente), nem no Start.
    LocationRig out;
    out.Link();
    ServerState state;
    state.dentro = false;
    out.server.estado.body = state.Body();
    out.engine.SetAccess(Missing(true, false, true));
    out.Start();
    out.engine.Foreground();
    out.time.Advance(3 * kMinute);
    out.engine.Wake();
    out.time.Advance(0);
    CHECK(out.Count("semLocalizacao") == 0);
}

TEST_CASE("engine: a permission that goes away turns the gps off at once") {
    LocationRig r;
    Locating(r);
    r.engine.SetAccess(Missing(true, false, true));
    CHECK(r.gps == std::vector<bool>{true, false});
    CHECK_FALSE(r.engine.View().locating);
    CHECK(r.engine.View().missingAlways);
    CHECK(r.HasLog("localizacao: parada (sem permissao)"));
    const size_t sent = r.Positions().size();
    r.Minutes(10);
    CHECK(r.Positions().size() == sent);
    CHECK(r.Count("semLocalizacao") == 0);   // a falta no meio do ciclo nao e um acontecimento
}

TEST_CASE("engine: a permission that comes back turns the gps on") {
    LocationRig r;
    Locating(r);
    r.engine.SetAccess(Missing(false, true, true));
    REQUIRE(r.gps == std::vector<bool>{true, false});
    r.Minutes(1);   // parado no mesmo lugar e sem o GPS
    const size_t sent = r.Positions().size();
    r.engine.SetAccess(LocationAccess{});
    CHECK(r.gps == std::vector<bool>{true, false, true});
    CHECK(r.engine.View().locating);
    CHECK_FALSE(r.engine.View().missingPrecise);
    r.time.Advance(kSecond);
    r.Deliver();   // a primeira vai logo
    CHECK(r.Positions().size() == sent + 1);
    CHECK(r.HasLog("localizacao: ligada no expediente"));
}

TEST_CASE("engine: location services off") {
    LocationRig r;
    r.Link();
    r.engine.SetAccess(Missing(true, true, false));
    r.Start();
    CHECK(r.gps.empty());
    CHECK(r.engine.View().servicesOff);
    CHECK(r.HasLog("localizacao: parada (localizacao desligada no iPhone)"));
    CHECK(r.Count("semLocalizacao") == 1);
    // Sem a permissao e com os servicos desligados: a permissao vem antes.
    LocationRig both;
    both.Link();
    both.engine.SetAccess(Missing(true, false, false));
    both.Start();
    CHECK(both.HasLog("localizacao: parada (sem permissao)"));
    CHECK_FALSE(both.HasLog("localizacao: parada (localizacao desligada no iPhone)"));
}

TEST_CASE("engine: foreground consults at most once a minute") {
    LocationRig r;
    r.Link();
    r.Start();
    CHECK(r.Count("localizacao") == 1);
    r.time.Advance(2 * kMinute);
    r.engine.Foreground();
    r.time.Advance(0);
    CHECK(r.Count("localizacao") == 2);
    r.time.Advance(30 * kSecond);
    r.engine.Foreground();   // 30 s depois: nao consulta
    r.time.Advance(0);
    CHECK(r.Count("localizacao") == 2);
    r.time.Advance(30 * kSecond);
    r.engine.Foreground();   // 60 s depois da primeira: consulta
    r.time.Advance(0);
    CHECK(r.Count("localizacao") == 3);
}

TEST_CASE("engine: wake consults") {
    LocationRig r;
    r.Link();
    r.Start();
    r.time.Advance(2 * kMinute);
    r.engine.Wake();
    r.time.Advance(0);
    CHECK(r.Count("localizacao") == 2);
    // Acordado depois do muda, com as tarefas atrasadas: o GPS desliga no primeiro acontecimento, e a consulta vai.
    LocationRig s;
    s.Link();
    s.next = s.Walking();
    s.server.estado.body = Inside(kStart + 10 * kMinute + 30 * kSecond);
    s.Start();
    s.Minutes(5);
    s.time.Sleep(kHour);
    ServerState out;
    out.dentro = false;
    out.muda = kStart + 24 * kHour;
    s.server.estado.body = out.Body();
    const size_t sent = s.Positions().size();
    s.engine.Wake();
    CHECK(s.gps == std::vector<bool>{true, false});
    s.time.Advance(0);
    CHECK(s.Positions().size() == sent);
    CHECK_FALSE(s.engine.View().locating);
}

TEST_CASE("engine: the watch follows the marks") {
    LocationRig r;
    r.Link();
    r.Start();
    CHECK(r.watch == std::vector<bool>{true});
    const auto consultWith = [&r](const ServerState& state) {
        r.server.estado.body = state.Body();
        r.engine.ConsultNow();
        r.time.Advance(0);
    };
    ServerState out;
    out.dentro = false;
    consultWith(out);   // fora do expediente: fica ligada (e ela que acorda o app no comeco)
    ServerState paused;
    paused.pausada = true;
    consultWith(paused);   // com a pausa: fica ligada (acorda depois do Retomar)
    CHECK(r.watch == std::vector<bool>{true});
    ServerState noMark;
    noMark.manda = false;
    consultWith(noMark);
    CHECK(r.watch == std::vector<bool>{true, false});
    consultWith(ServerState{});
    ServerState off;
    off.ligada = false;
    consultWith(off);
    CHECK(r.watch == std::vector<bool>{true, false, true, false});
    consultWith(ServerState{});
    r.link.reset();
    r.engine.ConsultNow();   // sem a ligacao
    r.time.Advance(0);
    CHECK(r.watch == std::vector<bool>{true, false, true, false, true, false});
    r.Link();
    consultWith(ServerState{});
    r.engine.Stop();
    CHECK(r.watch == std::vector<bool>{true, false, true, false, true, false, true, false});
}

TEST_CASE("engine: the diagnostics never carry the position or the key") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.Start();
    r.Minutes(12 * 60);   // um dia de posicoes (e o fim do expediente no meio)
    REQUIRE(r.Positions().size() > 100);
    for (const std::string& line : r.logs) {
        INFO(line);
        CHECK(line.find_first_of("0123456789") == std::string::npos);
        CHECK(line.find(kKey) == std::string::npos);
        CHECK(line.find(kCompany) == std::string::npos);
        CHECK(line.find("Bruno") == std::string::npos);
    }
}

TEST_CASE("engine: the diagnostics say why it stopped") {
    LocationRig r;
    r.Link();
    r.Start();
    const auto consultWith = [&r](const ServerState& state) {
        r.server.estado.body = state.Body();
        r.engine.ConsultNow();
        r.time.Advance(0);
    };
    ServerState off;
    off.ligada = false;
    consultWith(off);
    consultWith(off);   // a mesma situacao duas vezes: uma linha
    ServerState noMark;
    noMark.manda = false;
    consultWith(noMark);
    ServerState paused;
    paused.pausada = true;
    consultWith(paused);
    ServerState out;
    out.dentro = false;
    consultWith(out);
    consultWith(ServerState{});
    r.engine.SetAccess(Missing(false, true, true));
    r.engine.SetAccess(Missing(true, false, true));   // ainda sem permissao: nada novo
    r.engine.SetAccess(Missing(true, true, false));
    r.engine.SetAccess(LocationAccess{});
    r.link.reset();
    r.engine.ConsultNow();
    r.time.Advance(0);
    r.Link();
    consultWith(ServerState{});
    r.account.reset();
    r.engine.ConsultNow();
    r.time.Advance(0);
    r.account = LocationAccount{"2001", "Bruno Lima"};
    consultWith(ServerState{});
    r.server.estado = ChatHttpResponse{401, kKeyRefused};
    r.engine.ConsultNow();
    r.time.Advance(0);
    CHECK(r.logs == std::vector<std::string>{
                        "localizacao: ligada no expediente",
                        "localizacao: parada (desligada na empresa)",
                        "localizacao: parada (sem a marca)",
                        "localizacao: parada (pausada)",
                        "localizacao: parada (fora do expediente)",
                        "localizacao: ligada no expediente",
                        "localizacao: parada (sem permissao)",
                        "localizacao: parada (localizacao desligada no iPhone)",
                        "localizacao: ligada no expediente",
                        "localizacao: parada (fora do chat)",
                        "localizacao: ligada no expediente",
                        "localizacao: parada (sem conta)",
                        "localizacao: ligada no expediente",
                        "localizacao: parada (iPhone tirado do chat)",
                    });
}

TEST_CASE("engine: the sent position line at most every ten minutes") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    const auto lines = [&r] {
        return std::count(r.logs.begin(), r.logs.end(), std::string("localizacao: posicao mandada"));
    };
    r.Start();
    CHECK(lines() == 1);   // 0 min
    r.Minutes(9);
    CHECK(lines() == 1);
    r.Minutes(1);
    CHECK(lines() == 2);   // 10 min
    r.Minutes(10);
    CHECK(lines() == 3);   // 20 min
    r.Minutes(10);
    CHECK(lines() == 4);   // 30 min
    // O GPS desliga e liga de novo: a primeira posicao deixa a linha de novo.
    r.engine.SetAccess(Missing(true, false, true));
    r.engine.SetAccess(LocationAccess{});
    r.time.Advance(kSecond);
    r.Deliver();
    CHECK(lines() == 5);
}

TEST_CASE("engine: stop clears the view except what is missing") {
    LocationRig r;
    Locating(r);
    r.engine.SetAccess(Missing(false, false, false));
    r.engine.SetAccess(Missing(false, true, true));
    r.engine.Stop();
    const LocationView& view = r.engine.View();
    CHECK_FALSE(view.on);
    CHECK_FALSE(view.sends);
    CHECK_FALSE(view.paused);
    CHECK(view.hours.empty());
    CHECK_FALSE(view.locating);
    CHECK(view.missingPrecise);
    CHECK_FALSE(view.missingAlways);
    CHECK_FALSE(view.servicesOff);
}

// A revisao final (Review Focus 1 e 2): a resposta que chega depois do muda, e o acesso que chega primeiro depois de
// acordar, nao ligam o GPS fora do expediente.
TEST_CASE("engine: a consult answered after the change it straddles does not turn the gps on") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    const int64_t muda = kStart + 10 * kMinute + 30 * kSecond;
    r.server.estado.body = Inside(muda);
    r.Start();
    r.Minutes(9);
    r.time.Advance(88 * kSecond);   // 10 min 29 s
    r.server.segurar = true;
    r.engine.Foreground();   // a consulta sai antes do muda
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 1);
    r.time.Advance(2 * kSecond);   // 10 min 31 s: o muda passou, e o GPS desligou
    REQUIRE(r.gps == std::vector<bool>{true, false});
    const size_t sent = r.Positions().size();
    r.server.segurar = false;
    r.server.Answer(0, 200, Inside(muda));   // o estado de antes do muda
    r.time.Advance(0);
    CHECK(r.gps == std::vector<bool>{true, false});
    CHECK_FALSE(r.engine.View().locating);
    r.Minutes(2);
    CHECK(r.Positions().size() == sent);
}

TEST_CASE("engine: a late answer after sleeping past the change does not turn the gps on") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    const int64_t muda = kStart + 10 * kMinute + 30 * kSecond;
    r.server.estado.body = Inside(muda);
    r.Start();
    r.Minutes(5);
    r.server.segurar = true;
    r.engine.Foreground();   // uma consulta a caminho
    r.time.Advance(0);
    REQUIRE(r.server.held.size() == 1);
    r.time.Sleep(kHour);   // suspenso, passa do muda
    const size_t sent = r.Positions().size();
    r.server.segurar = false;
    r.server.Answer(0, 200, Inside(muda));   // o primeiro acontecimento depois de acordar
    CHECK(r.gps == std::vector<bool>{true, false});
    r.time.Advance(0);   // as tarefas atrasadas
    r.Minutes(2);
    CHECK(r.Positions().size() == sent);
    CHECK_FALSE(r.engine.View().locating);
}

TEST_CASE("engine: access granted while suspended past the change does not turn the gps on") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.server.estado.body = Inside(kStart + 10 * kMinute + 30 * kSecond);
    r.engine.SetAccess(Missing(true, false, true));   // sem o "Sempre": sem o ciclo
    r.Start();
    r.Minutes(5);
    r.time.Sleep(kHour);
    r.engine.SetAccess(LocationAccess{});   // o primeiro acontecimento depois de acordar: o acesso completo
    CHECK(r.gps.empty());
    r.time.Advance(0);
    CHECK(r.gps.empty());
}

TEST_CASE("engine: the no location limit is the person's") {
    // O Sair e outro Entrar 30 s depois: o primeiro semLocalizacao da pessoa nova vai.
    LocationRig r;
    r.Link();
    r.engine.SetAccess(Missing(false, true, true));
    r.Start();
    REQUIRE(r.Count("semLocalizacao") == 1);
    r.time.Advance(30 * kSecond);
    r.engine.Stop();
    r.account = LocationAccount{"2003", "Ana Prado"};
    r.engine.Start();
    r.time.Advance(0);
    CHECK(r.Count("entrar:2003") == 1);
    CHECK(r.Count("semLocalizacao") == 2);

    // O Editar para outro ramal, e o app na frente 70 s depois.
    LocationRig s;
    s.Link();
    s.engine.SetAccess(Missing(false, true, true));
    s.Start();
    REQUIRE(s.Count("semLocalizacao") == 1);
    s.account = LocationAccount{"2003", "Ana Prado"};
    s.engine.ConsultNow();
    s.time.Advance(70 * kSecond);
    s.engine.Foreground();
    s.time.Advance(0);
    CHECK(s.Count("semLocalizacao") == 2);
}
