#include "Localizacao.h"

#include <algorithm>
#include <cmath>
#include <utility>
#include <vector>

#include "nlohmann/json.hpp"

namespace starsonic {

namespace {

using Json = nlohmann::json;

constexpr double kEarthRadiusM = 6371000.0;
constexpr double kPi = 3.14159265358979323846;

// Os dias pelo indice do servidor (0: domingo), em UTF-8 (o escape partido: o "a" e o "b" seguintes tambem seriam
// digitos do \x).
const char* const kDayNames[7] = {"domingo", "segunda", "ter\xc3\xa7" "a", "quarta",
                                  "quinta",  "sexta",   "s\xc3\xa1" "bado"};

// O dia antes de day, com o domingo (0) depois do sabado (6) e a segunda (1) depois do domingo.
int Previous(int day) { return (day + 6) % 7; }

// "na segunda", "no sabado".
std::string OnDay(int day) { return std::string(day == 0 || day == 6 ? "no " : "na ") + kDayNames[day]; }

std::string GroupName(const std::vector<int>& group) {
    if (group.size() == 7) return "todos os dias";
    if (group.size() >= 3) return std::string("de ") + kDayNames[group.front()] + " a " + kDayNames[group.back()];
    std::string out;
    for (size_t i = 0; i < group.size(); ++i) {
        if (i > 0) out += " e ";
        out += OnDay(group[i]);
    }
    return out;
}

// A hora sem o zero da frente: "08:00" vira "8:00", "00:30" vira "0:30" (o trim e o trimStart('0') do Android).
std::string Hour(const std::string& text) {
    const char* const blanks = " \t\r\n";
    const size_t first = text.find_first_not_of(blanks);
    if (first == std::string::npos) return std::string();
    const size_t last = text.find_last_not_of(blanks);
    std::string hour = text.substr(first, last - first + 1);
    const size_t digit = hour.find_first_not_of('0');
    hour = digit == std::string::npos ? std::string() : hour.substr(digit);
    if (!hour.empty() && hour[0] == ':') hour = "0" + hour;
    return hour;
}

// O artigo no singular para 0:xx e 1:xx ("da 1:00", "\u00e0 0:00").
bool Singular(const std::string& hour) {
    const std::string before = hour.substr(0, hour.find(':'));
    return before == "0" || before == "1";
}

std::string Hours(const WorkShift& shift) {
    const std::string start = Hour(shift.start);
    const std::string end = Hour(shift.end);
    return std::string(Singular(start) ? "da " : "das ") + start + (Singular(end) ? " \xc3\xa0 " : " \xc3\xa0s ") + end;
}

}  // namespace

std::optional<LocationState> ParseLocationState(const std::string& body) {
    const Json root = Json::parse(body, nullptr, /*allow_exceptions=*/false);
    if (root.is_discarded() || !root.is_object()) return std::nullopt;
    const auto flag = [&root](const char* key, bool* out) {
        const auto found = root.find(key);
        if (found == root.end() || !found->is_boolean()) return false;
        *out = found->get<bool>();
        return true;
    };
    LocationState state;
    if (!flag("ligada", &state.on) || !flag("dentro", &state.inside) || !flag("manda", &state.sends) ||
        !flag("pausada", &state.paused)) {
        return std::nullopt;
    }
    const auto changes = root.find("muda");
    if (changes != root.end() && !changes->is_null()) {
        if (!changes->is_number_integer()) return std::nullopt;
        state.changesAt = changes->get<int64_t>();
    }
    const auto hours = root.find("expediente");
    if (hours != root.end() && hours->is_object()) {
        WorkHours work;
        const auto zone = hours->find("fuso");
        if (zone != hours->end() && zone->is_string()) work.zone = zone->get<std::string>();
        const auto days = hours->find("dias");
        if (days != hours->end() && days->is_array()) {
            for (size_t day = 0; day < days->size() && day < work.days.size(); ++day) {
                const Json& item = (*days)[day];
                if (!item.is_object()) continue;
                const auto start = item.find("inicio");
                const auto end = item.find("fim");
                if (start == item.end() || end == item.end() || !start->is_string() || !end->is_string()) continue;
                work.days[day] = WorkShift{start->get<std::string>(), end->get<std::string>()};
            }
        }
        state.hours = std::move(work);
    }
    return state;
}

std::string WorkHoursText(const WorkHours& hours) {
    // Da segunda (1) ao domingo (0).
    std::vector<std::pair<std::vector<int>, WorkShift>> groups;
    for (int index = 1; index <= 7; ++index) {
        const int day = index % 7;
        const std::optional<WorkShift>& shift = hours.days[day];
        if (!shift) continue;
        if (!groups.empty() && groups.back().second.start == shift->start && groups.back().second.end == shift->end &&
            groups.back().first.back() == Previous(day)) {
            groups.back().first.push_back(day);
        } else {
            groups.push_back({std::vector<int>{day}, *shift});
        }
    }
    std::string out;
    for (const auto& group : groups) {
        if (!out.empty()) out += "; ";
        out += GroupName(group.first) + ", " + Hours(group.second);
    }
    return out;
}

bool Locates(const std::optional<LocationState>& state, bool linked) {
    return linked && state && state->on && state->inside && state->sends && !state->paused;
}

double DistanceMeters(double lat1, double lon1, double lat2, double lon2) {
    const double p1 = lat1 * kPi / 180.0;
    const double p2 = lat2 * kPi / 180.0;
    const double dp = p2 - p1;
    const double dl = (lon2 - lon1) * kPi / 180.0;
    const double a =
        std::sin(dp / 2) * std::sin(dp / 2) + std::cos(p1) * std::cos(p2) * std::sin(dl / 2) * std::sin(dl / 2);
    return 2 * kEarthRadiusM * std::asin(std::min(1.0, std::sqrt(a)));
}

bool ShouldSend(const std::optional<SentPosition>& last, double lat, double lon, int64_t nowMs) {
    if (!last || nowMs < last->atMs) return true;
    if (nowMs - last->atMs >= kLocationStillMs) return true;
    return DistanceMeters(last->lat, last->lon, lat, lon) >= kLocationDistanceM;
}

int64_t NextConsult(int64_t nowMs, std::optional<int64_t> changesAt) {
    const int64_t hour = nowMs + kLocationConsultMs;
    if (!changesAt || *changesAt <= nowMs) return hour;
    return std::min(hour, *changesAt + kLocationChangeMarginMs);
}

LocationReaction ReactionTo(int status, const std::string& error) {
    if (status >= 200 && status <= 299) return LocationReaction::Proceed;
    if (status == 409) {
        if (error == "desligada" || error == "naoManda" || error == "pausada" || error == "foraDoExpediente") {
            return LocationReaction::Stop;
        }
        if (error == "pessoa") return LocationReaction::ReEnter;
        return LocationReaction::Wait;
    }
    if (status == 401) return error == "chave" ? LocationReaction::Removed : LocationReaction::Wait;
    if (status == 400) return LocationReaction::Discard;
    return LocationReaction::Wait;   // 0 (sem resposta), 429, 5xx e o que a regra nao lista
}

LocationState StateAfter(LocationState state, int status, const std::string& error) {
    if (status != 409) return state;
    if (error == "pausada") state.paused = true;
    if (error == "foraDoExpediente") state.inside = false;
    if (error == "naoManda") state.sends = false;
    if (error == "desligada") state.on = false;
    return state;
}

std::string ErrorCodeOf(const std::string& body) {
    const Json root = Json::parse(body, nullptr, /*allow_exceptions=*/false);
    if (root.is_discarded() || !root.is_object()) return std::string();
    const auto error = root.find("erro");
    if (error == root.end() || !error->is_string()) return std::string();
    return error->get<std::string>();
}

std::string PositionBody(double lat, double lon, double precision, int64_t ageMs) {
    nlohmann::ordered_json body;
    body["lat"] = lat;
    body["lon"] = lon;
    body["precisao"] = precision;
    body["idadeMs"] = ageMs;
    return body.dump();
}

std::string NoLocationBody() { return R"({"semLocalizacao":true})"; }

}  // namespace starsonic
