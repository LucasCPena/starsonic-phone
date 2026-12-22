// As regras da localizacao do iPhone (Localizacao.h; spec das telas novas do iPhone, 4.5): as funcoes puras do envio
// (a porta do Envios.kt do Android), o texto do expediente (a do ExpedienteFormat.kt), a leitura do GET
// /api/v1/localizacao e os corpos do PUT /api/v1/localizacao/posicao. Os casos e os valores sao os dos testes do
// Android (EnviosTest.kt e ExpedienteFormatTest.kt).
#include <array>
#include <cmath>
#include <optional>
#include <string>

#include "Localizacao.h"
#include "nlohmann/json.hpp"
#include "test_support.h"

using namespace starsonic;
using nlohmann::json;

namespace {

const double kLat = -23.5505;
const double kLon = -46.6333;
const double kPi = 3.14159265358979323846;

// Um deslocamento para o norte de metros metros, em graus de latitude (a Terra de raio 6.371.000 m).
double North(double meters) { return kLat + meters / 6371000.0 * 180.0 / kPi; }

// Tudo junto: ligada, no expediente, mandando e sem pausa.
LocationState Everything() {
    LocationState state;
    state.on = true;
    state.inside = true;
    state.sends = true;
    state.paused = false;
    return state;
}

bool Same(const LocationState& a, const LocationState& b) {
    return a.on == b.on && a.inside == b.inside && a.sends == b.sends && a.paused == b.paused &&
           a.changesAt == b.changesAt && a.hours.has_value() == b.hours.has_value();
}

// Uma semana pelo indice do servidor (0 e o domingo), com o mesmo turno nos dias dados.
WorkHours Week(std::initializer_list<int> days, const WorkShift& shift) {
    WorkHours hours;
    hours.zone = "America/Sao_Paulo";
    for (int day : days) hours.days[day] = shift;
    return hours;
}

const WorkShift kBusiness{"08:00", "18:00"};

}  // namespace

TEST_CASE("location: locates only with everything") {
    CHECK(Locates(Everything(), true));
    CHECK_FALSE(Locates(Everything(), false));
    LocationState state = Everything();
    state.on = false;
    CHECK_FALSE(Locates(state, true));
    state = Everything();
    state.inside = false;
    CHECK_FALSE(Locates(state, true));
    state = Everything();
    state.sends = false;
    CHECK_FALSE(Locates(state, true));
    state = Everything();
    state.paused = true;
    CHECK_FALSE(Locates(state, true));
    CHECK_FALSE(Locates(std::nullopt, true));
    CHECK_FALSE(Locates(std::nullopt, false));
}

TEST_CASE("location: when a position goes") {
    // A primeira vai sempre.
    CHECK(ShouldSend(std::nullopt, kLat, kLon, 1000));
    const SentPosition last{1000000, kLat, kLon};
    // 50 metros.
    CHECK_FALSE(ShouldSend(last, North(49.0), kLon, 1030000));
    CHECK(ShouldSend(last, North(51.0), kLon, 1030000));
    // 2 minutos parado.
    CHECK_FALSE(ShouldSend(last, kLat, kLon, 1000000 + 119999));
    CHECK(ShouldSend(last, kLat, kLon, 1000000 + 120000));
    // O relogio que voltou manda; no mesmo instante, parado, ainda nao.
    CHECK(ShouldSend(last, kLat, kLon, 999999));
    CHECK(ShouldSend(last, kLat, kLon, 0));
    CHECK_FALSE(ShouldSend(last, kLat, kLon, 1000000));
    // A distancia: 51 m ao norte, 51 m a leste (o caso do Android) e um ponto a ele mesmo.
    CHECK(std::fabs(DistanceMeters(kLat, kLon, North(51.0), kLon) - 51.0) <= 1.0);
    CHECK(std::fabs(DistanceMeters(-23.5505, -46.6333, -23.5505, -46.6328) - 51.0) <= 1.0);
    CHECK(DistanceMeters(kLat, kLon, kLat, kLon) == 0.0);
}

TEST_CASE("location: the next consult") {
    const int64_t now = 1000000;
    CHECK(NextConsult(now, now + 600000) == now + 605000);
    CHECK(NextConsult(now, now + 3 * 3600000LL) == now + 3600000);
    CHECK(NextConsult(now, std::nullopt) == now + 3600000);
    // Um muda que ja passou (ou e agora) nao vale.
    CHECK(NextConsult(now, now) == now + 3600000);
    CHECK(NextConsult(now, now - 1) == now + 3600000);
}

TEST_CASE("location: reactions") {
    for (int status : {200, 201, 204, 299}) {
        INFO(status);
        CHECK(ReactionTo(status, "") == LocationReaction::Proceed);
    }
    CHECK(ReactionTo(0, "") == LocationReaction::Wait);
    for (const char* error : {"desligada", "naoManda", "pausada", "foraDoExpediente"}) {
        INFO(error);
        CHECK(ReactionTo(409, error) == LocationReaction::Stop);
    }
    CHECK(ReactionTo(409, "pessoa") == LocationReaction::ReEnter);
    CHECK(ReactionTo(401, "chave") == LocationReaction::Removed);
    CHECK(ReactionTo(400, "") == LocationReaction::Discard);
    CHECK(ReactionTo(400, "posicao") == LocationReaction::Discard);
    CHECK(ReactionTo(429, "") == LocationReaction::Wait);
    CHECK(ReactionTo(429, "tentativas") == LocationReaction::Wait);
    // O que a regra nao lista espera.
    struct Case {
        int status;
        const char* error;
    };
    for (const Case& item : {Case{500, ""}, Case{503, "qualquer"}, Case{302, ""}, Case{403, ""}, Case{404, ""},
                             Case{413, ""}, Case{409, "outraCoisa"}, Case{409, ""}, Case{401, ""},
                             Case{401, "outra"}}) {
        INFO(item.status << " " << item.error);
        CHECK(ReactionTo(item.status, item.error) == LocationReaction::Wait);
    }
}

TEST_CASE("location: the state after a refusal") {
    LocationState expected = Everything();
    expected.paused = true;
    CHECK(Same(StateAfter(Everything(), 409, "pausada"), expected));
    expected = Everything();
    expected.inside = false;
    CHECK(Same(StateAfter(Everything(), 409, "foraDoExpediente"), expected));
    expected = Everything();
    expected.sends = false;
    CHECK(Same(StateAfter(Everything(), 409, "naoManda"), expected));
    expected = Everything();
    expected.on = false;
    CHECK(Same(StateAfter(Everything(), 409, "desligada"), expected));
    // O resto nao muda o estado.
    struct Case {
        int status;
        const char* error;
    };
    for (const Case& item : {Case{409, "pessoa"}, Case{409, "outraCoisa"}, Case{500, ""}, Case{200, ""},
                             Case{302, ""}, Case{401, ""}, Case{401, "chave"}, Case{400, "pausada"}, Case{0, ""}}) {
        INFO(item.status << " " << item.error);
        CHECK(Same(StateAfter(Everything(), item.status, item.error), Everything()));
    }
}

TEST_CASE("location: the work hours text") {
    CHECK(WorkHoursText(Week({1, 2, 3, 4, 5}, kBusiness)) == "de segunda a sexta, das 8:00 \xc3\xa0s 18:00");
    // Um dia.
    CHECK(WorkHoursText(Week({6}, WorkShift{"08:00", "12:00"})) ==
          "no s\xc3\xa1" "bado, das 8:00 \xc3\xa0s 12:00");
    CHECK(WorkHoursText(Week({1}, kBusiness)) == "na segunda, das 8:00 \xc3\xa0s 18:00");
    CHECK(WorkHoursText(Week({0}, kBusiness)) == "no domingo, das 8:00 \xc3\xa0s 18:00");
    // Dois dias.
    CHECK(WorkHoursText(Week({1, 2}, kBusiness)) == "na segunda e na ter\xc3\xa7" "a, das 8:00 \xc3\xa0s 18:00");
    CHECK(WorkHoursText(Week({6, 0}, kBusiness)) == "no s\xc3\xa1" "bado e no domingo, das 8:00 \xc3\xa0s 18:00");
    // Depois da meia-noite, e o artigo que concorda com a hora.
    CHECK(WorkHoursText(Week({1}, WorkShift{"22:00", "06:00"})) == "na segunda, das 22:00 \xc3\xa0s 6:00");
    CHECK(WorkHoursText(Week({1}, WorkShift{"22:00", "01:00"})) == "na segunda, das 22:00 \xc3\xa0 1:00");
    CHECK(WorkHoursText(Week({1}, WorkShift{"01:00", "18:00"})) == "na segunda, da 1:00 \xc3\xa0s 18:00");
    CHECK(WorkHoursText(Week({1}, WorkShift{"00:00", "00:30"})) == "na segunda, da 0:00 \xc3\xa0 0:30");
    CHECK(WorkHoursText(Week({1}, WorkShift{"08:30", "12:45"})) == "na segunda, das 8:30 \xc3\xa0s 12:45");
    CHECK(WorkHoursText(Week({1}, WorkShift{"00:00", "24:00"})) == "na segunda, da 0:00 \xc3\xa0s 24:00");
    // Dois grupos; dias separados nao viram grupo; o domingo vem por ultimo.
    WorkHours two = Week({1, 2, 3, 4, 5}, kBusiness);
    two.days[6] = WorkShift{"08:00", "12:00"};
    CHECK(WorkHoursText(two) ==
          "de segunda a sexta, das 8:00 \xc3\xa0s 18:00; no s\xc3\xa1" "bado, das 8:00 \xc3\xa0s 12:00");
    CHECK(WorkHoursText(Week({1, 3}, kBusiness)) ==
          "na segunda, das 8:00 \xc3\xa0s 18:00; na quarta, das 8:00 \xc3\xa0s 18:00");
    WorkHours sunday = Week({0}, kBusiness);
    sunday.days[1] = WorkShift{"09:00", "17:00"};
    CHECK(WorkHoursText(sunday) == "na segunda, das 9:00 \xc3\xa0s 17:00; no domingo, das 8:00 \xc3\xa0s 18:00");
    // Todos os dias, e nenhum.
    CHECK(WorkHoursText(Week({0, 1, 2, 3, 4, 5, 6}, kBusiness)) == "todos os dias, das 8:00 \xc3\xa0s 18:00");
    CHECK(WorkHoursText(WorkHours{}).empty());
}

TEST_CASE("location: reading the server state") {
    // O exemplo do protocolo (docs/chat-protocolo.md, secao 13), com o expediente de segunda a sexta.
    const std::string inside =
        R"({"ligada":true,"expediente":{"fuso":"America/Sao_Paulo","dias":[null,{"inicio":"08:00","fim":"18:00"},)"
        R"({"inicio":"08:00","fim":"18:00"},{"inicio":"08:00","fim":"18:00"},{"inicio":"08:00","fim":"18:00"},)"
        R"({"inicio":"08:00","fim":"18:00"},null]},"dentro":true,"muda":1793790000000,"manda":true,)"
        R"("pausada":false,"mostraMapa":false,"creditoMapa":"\u00a9 OpenStreetMap"})";
    const std::optional<LocationState> state = ParseLocationState(inside);
    REQUIRE(state.has_value());
    CHECK(state->on);
    CHECK(state->inside);
    CHECK(state->sends);
    CHECK_FALSE(state->paused);
    CHECK(state->changesAt == std::optional<int64_t>(1793790000000LL));
    REQUIRE(state->hours.has_value());
    CHECK(state->hours->zone == "America/Sao_Paulo");
    CHECK(WorkHoursText(*state->hours) == "de segunda a sexta, das 8:00 \xc3\xa0s 18:00");
    // A localizacao desligada: sem expediente e sem muda.
    const std::optional<LocationState> off = ParseLocationState(
        R"({"ligada":false,"expediente":null,"dentro":false,"muda":null,"manda":true,"pausada":false,)"
        R"("mostraMapa":false,"creditoMapa":""})");
    REQUIRE(off.has_value());
    CHECK_FALSE(off->on);
    CHECK_FALSE(off->hours.has_value());
    CHECK_FALSE(off->changesAt.has_value());
    CHECK(off->sends);
    // O que nao se le.
    CHECK_FALSE(ParseLocationState(R"({"ligada":true,"expediente":null,"dentro":true,"muda":null,"pausada":false})")
                    .has_value());
    CHECK_FALSE(ParseLocationState(
                    R"({"ligada":true,"expediente":null,"dentro":"sim","muda":null,"manda":true,"pausada":false})")
                    .has_value());
    // O muda que nao e inteiro nem null (o getLong do Android falha com ele).
    CHECK_FALSE(ParseLocationState(
                    R"({"ligada":true,"expediente":null,"dentro":true,"muda":"amanha","manda":true,"pausada":false})")
                    .has_value());
    CHECK_FALSE(ParseLocationState("{ isto nao e json").has_value());
    CHECK_FALSE(ParseLocationState("[]").has_value());
    // Os dias com menos de 7 itens valem: os que faltam sao dias sem expediente.
    const std::optional<LocationState> short_ = ParseLocationState(
        R"({"ligada":true,"expediente":{"fuso":"America/Sao_Paulo","dias":[null,{"inicio":"08:00","fim":"18:00"}]},)"
        R"("dentro":true,"muda":1793790000000,"manda":true,"pausada":false})");
    REQUIRE(short_.has_value());
    REQUIRE(short_->hours.has_value());
    CHECK(WorkHoursText(*short_->hours) == "na segunda, das 8:00 \xc3\xa0s 18:00");
}

TEST_CASE("location: the error code and the request bodies") {
    CHECK(ErrorCodeOf(R"({"erro":"pausada"})") == "pausada");
    CHECK(ErrorCodeOf(R"({"campo":"lat"})").empty());
    CHECK(ErrorCodeOf("nao e json").empty());
    CHECK(ErrorCodeOf("").empty());
    const json body = json::parse(PositionBody(-23.55, -46.63, 12, 3000));
    CHECK(body["lat"] == -23.55);
    CHECK(body["lon"] == -46.63);
    CHECK(body["precisao"] == 12);
    CHECK(body["idadeMs"] == 3000);
    CHECK(body.size() == 4);
    CHECK(NoLocationBody() == R"({"semLocalizacao":true})");
}
