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

namespace {

bool Answered2xx(int status) { return status >= 200 && status <= 299; }

std::string ChatUrl(const char* route) { return std::string(kChatServer) + route; }

}  // namespace

LocationEngine::LocationEngine(LocationDeps deps) : deps_(std::move(deps)) {}

LocationEngine::~LocationEngine() {
    Disarm(consultTimer_);
    Disarm(changeTimer_);
    Disarm(turnTimer_);
}

void LocationEngine::Start() {
    if (running_) return;
    running_ = true;
    noLocationDue_ = true;
    Consult();
}

void LocationEngine::Stop() {
    if (!running_) return;
    running_ = false;
    lastNoLocationMs_.reset();   // o limite de 2 min e da pessoa: a do Entrar seguinte comeca sem ele
    StopAll();
    ClearView();
    Note("localizacao: parada (sem conta)");   // o Sair tira a conta
}

void LocationEngine::ConsultNow() {
    if (running_) Consult();
}

void LocationEngine::Foreground() { OnEvent(); }

void LocationEngine::Wake() { OnEvent(); }

// O acesso a localizacao: as faltas vao a View, e o ciclo liga ou desliga na hora (o muda que passou com o app
// suspenso para antes: o acesso pode ser o primeiro acontecimento depois de acordar).
void LocationEngine::SetAccess(const LocationAccess& access) {
    access_ = access;
    LocationView view = view_;
    view.missingPrecise = !access.precise;
    view.missingAlways = !access.always;
    view.servicesOff = !access.servicesOn;
    Show(view);
    if (!running_) return;
    ChangeHasPassed(deps_.clock.NowMs());
    Reevaluate();
}

// Um acontecimento (o app na frente, o iPhone que acordou o app): o muda que passou com o app suspenso para ja, a
// consulta vai se a ultima comecou ha um minuto ou mais, e o semLocalizacao pode ir.
void LocationEngine::OnEvent() {
    if (!running_) return;
    noLocationDue_ = true;
    const int64_t now = deps_.clock.NowMs();
    ChangeHasPassed(now);
    if (!lastConsultMs_ || now < *lastConsultMs_ || now - *lastConsultMs_ >= kLocationPeriodMs) {
        Consult();
        return;
    }
    MaybeSendNoLocation();
}

void LocationEngine::OnFix(const LocationFix& fix) {
    if (!running_ || !gpsOn_) return;   // a posicao que chega com o GPS desligado nao vale
    const int64_t now = deps_.clock.NowMs();
    if (ChangeHasPassed(now)) return;
    if (!std::isfinite(fix.lat) || !std::isfinite(fix.lon) || !std::isfinite(fix.precision)) return;
    if (fix.ageMs > kLocationOldestMs) return;
    const int64_t age = std::max<int64_t>(fix.ageMs, 0);
    // Tirada antes de o ciclo comecar (o iPhone pode dar a que ja tinha, de antes do expediente ou da pausa). Com a
    // chegada antes do comeco (o relogio voltou), o tempo desde ele e desconhecido, e a posicao vale.
    if (now >= cycleStartMs_ && now - age < cycleStartMs_) return;
    newest_ = Kept{fix.lat, fix.lon, fix.precision, age, now};
    if (!triedInCycle_) Turn();   // a primeira valida do ciclo vai na hora
}

// As tarefas marcadas: cada Arm troca a geracao, e a tarefa de outra geracao sai sem fazer nada.
void LocationEngine::Arm(Timer& timer, int64_t delayMs, void (LocationEngine::*task)()) {
    Disarm(timer);
    Timer* const which = &timer;
    const uint64_t generation = timer.generation;
    timer.id = deps_.scheduler.Schedule(std::max<int64_t>(delayMs, 0), [this, which, generation, task] {
        if (which->generation != generation) return;
        which->id = 0;
        (this->*task)();
    });
}

void LocationEngine::Disarm(Timer& timer) {
    ++timer.generation;
    if (timer.id != 0) deps_.scheduler.Cancel(timer.id);
    timer.id = 0;
}

// Um pedido por vez: o de agora e o asking_, e a resposta de um pedido que nao e mais o de agora sai sem fazer nada.
// A resposta a um pedido feito com outra chave (a ligacao mudou no caminho) tambem nao vale: a consulta seguinte vai
// com a ligacao de agora. Antes da resposta, o muda que passou com o app suspenso para (ela pode ser o primeiro
// acontecimento depois de acordar). Depois da resposta, a consulta que esperava vai.
void LocationEngine::Ask(const ChatHttpRequest& request, Part part,
                         std::function<void(const ChatHttpResponse&)> then) {
    const uint64_t generation = ++askGeneration_;
    asking_ = Asking{part, generation};
    const std::string key = request.key;
    deps_.request(request, [this, generation, key, then](const ChatHttpResponse& response) {
        if (asking_.part == Part::None || asking_.generation != generation) return;
        asking_ = Asking{};
        const std::optional<ChatLink> link = deps_.link();
        if (!link || link->chave != key) {
            consultPending_ = false;
            if (running_) Arm(consultTimer_, 0, &LocationEngine::Consult);
            return;
        }
        ChangeHasPassed(deps_.clock.NowMs());
        then(response);
        if (!running_ || asking_.part != Part::None) return;
        if (consultPending_) {
            consultPending_ = false;
            Arm(consultTimer_, 0, &LocationEngine::Consult);
            return;
        }
        MaybeSendNoLocation();
    });
}

// O envio a caminho (ou a entrada dele) deixa de valer; a consulta que esperava por ele vai.
void LocationEngine::DropSend() {
    if (asking_.part != Part::Send) return;
    asking_ = Asking{};
    if (consultPending_ && running_) {
        consultPending_ = false;
        Arm(consultTimer_, 0, &LocationEngine::Consult);
    }
}

void LocationEngine::Enter(const ChatLink& link, const LocationAccount& account, Part part,
                           std::function<void(bool)> then) {
    nlohmann::ordered_json body;
    body["ramal"] = account.ramal;
    body["nome"] = account.name;
    const std::string text = body.dump(-1, ' ', false, nlohmann::json::error_handler_t::replace);
    Ask(ChatHttpRequest{"POST", ChatUrl("/api/v1/pessoas/eu"), link.chave, text}, part,
        [this, link, account, then](const ChatHttpResponse& response) {
            if (ReactionTo(response.status, ErrorCodeOf(response.body)) == LocationReaction::Removed) {
                Removed();
                return;
            }
            const bool entered = Answered2xx(response.status);
            if (entered) {
                entered_ = Entered{link.chave, account.ramal, account.name};
                mustReenter_ = false;
            }
            then(entered);
        });
}

bool LocationEngine::EnteredAs(const ChatLink& link, const LocationAccount& account) const {
    return !mustReenter_ && entered_ && entered_->key == link.chave && entered_->ramal == account.ramal &&
           entered_->name == account.name;
}

// Outra pessoa no iPhone: a ultima entrada que deu certo foi com outra chave ou com outro ramal (o mesmo ramal com
// outro nome e a mesma pessoa no servidor).
bool LocationEngine::AnotherPerson(const ChatLink& link, const LocationAccount& account) const {
    return entered_ && (entered_->key != link.chave || entered_->ramal != account.ramal);
}

// Outra pessoa, no comeco de uma consulta: o estado, as marcas, o limite do semLocalizacao e os pedidos a caminho sao
// da pessoa de antes e saem ja, antes da entrada da nova, que pode demorar. Sem estado, o ciclo para: o GPS fica
// desligado ate a entrada dar certo.
void LocationEngine::ForgetPerson() {
    asking_ = Asking{};
    consultPending_ = false;
    state_.reset();
    lastNoLocationMs_.reset();
    LocationView view = view_;
    view.sends = false;
    view.paused = false;
    Show(view);
    Reevaluate();
}

// A entrada como outra pessoa deu certo num envio: o estado, as marcas, o ultimo envio, o limite do semLocalizacao e a
// posicao guardada eram da pessoa de antes. A consulta que vem logo decide se a nova localiza.
void LocationEngine::NewPerson() {
    state_.reset();
    last_.reset();
    kept_.reset();
    lastNoLocationMs_.reset();
    LocationView view = view_;
    view.sends = false;
    view.paused = false;
    Show(view);
}

// O 409 "pessoa": o servidor nao sabe quem esta neste iPhone. Entra de novo agora, tambem com a mesma conta; a posicao
// vai na volta seguinte. Com outra pessoa no iPhone, a consulta entra e decide.
void LocationEngine::ReEnter() {
    const std::optional<ChatLink> link = deps_.link();
    const std::optional<LocationAccount> account = deps_.account();
    if (!link) {
        OutOfChat("fora do chat");
        return;
    }
    if (!account) {
        OutOfChat("sem conta");
        return;
    }
    if (AnotherPerson(*link, *account)) {
        Arm(consultTimer_, 0, &LocationEngine::Consult);
        return;
    }
    Enter(*link, *account, Part::Send, [](bool) {});
}

// Sem a ligacao ou sem a conta: para tudo, e a View fica so com o que falta no iPhone. O ConsultNow de depois de ligar
// de novo (ou de entrar com uma conta) recomeca.
void LocationEngine::OutOfChat(const char* why) {
    StopAll();
    ClearView();
    Note(std::string("localizacao: parada (") + why + ")");
}

// O 401 "chave" com a chave de agora: o iPhone foi tirado do chat. Para tudo, e quem chama esquece a ligacao e a lista.
void LocationEngine::Removed() {
    StopAll();
    ClearView();
    Note("localizacao: parada (iPhone tirado do chat)");
    if (deps_.removed) deps_.removed();
}

// A consulta: entra como a conta de agora, se ainda nao entrou, e pergunta ao servidor o estado deste iPhone.
void LocationEngine::Consult() {
    if (!running_) return;
    Disarm(consultTimer_);
    const std::optional<ChatLink> link = deps_.link();
    const std::optional<LocationAccount> account = deps_.account();
    if (!link) {
        OutOfChat("fora do chat");
        return;
    }
    if (!account) {
        OutOfChat("sem conta");
        return;
    }
    if (AnotherPerson(*link, *account)) ForgetPerson();
    if (asking_.part != Part::None) {
        consultPending_ = true;
        return;
    }
    consultPending_ = false;
    linked_ = true;
    lastConsultMs_ = deps_.clock.NowMs();
    if (!EnteredAs(*link, *account)) {
        const std::string key = link->chave;
        Enter(*link, *account, Part::Consult, [this, key](bool entered) {
            if (entered) {
                AskState(key);
            } else {
                NoAnswer();
            }
        });
        return;
    }
    AskState(link->chave);
}

// O GET do estado; after roda depois da resposta (nao com o 401 "chave", que para tudo).
void LocationEngine::AskState(const std::string& key, std::function<void()> after) {
    Ask(ChatHttpRequest{"GET", ChatUrl("/api/v1/localizacao"), key, std::string()}, Part::Consult,
        [this, after](const ChatHttpResponse& response) {
            if (Answered2xx(response.status)) {
                if (const std::optional<LocationState> state = ParseLocationState(response.body)) {
                    Answered(*state);
                    if (after) after();
                    return;
                }
            } else if (ReactionTo(response.status, ErrorCodeOf(response.body)) == LocationReaction::Removed) {
                Removed();
                return;
            }
            NoAnswer();
            if (after) after();
        });
}

// A resposta da consulta: o estado vale ate o muda, e marca a tarefa do muda e a consulta seguinte. A resposta com um
// muda ate o que ja passou aqui e de antes dele: fora do expediente ate a consulta seguinte (num minuto). Com o relogio
// voltado para antes desse muda, o que passou nao se sabe, e a resposta vale.
void LocationEngine::Answered(const LocationState& answer) {
    LocationState state = answer;
    const int64_t now = deps_.clock.NowMs();
    if (passedChangeMs_ && now >= *passedChangeMs_ && state.changesAt && *state.changesAt <= *passedChangeMs_) {
        state.inside = false;
    }
    state_ = state;
    Disarm(changeTimer_);
    changesAt_.reset();
    if (state.changesAt && *state.changesAt > now) {
        changesAt_ = state.changesAt;
        Arm(changeTimer_, *state.changesAt - now, &LocationEngine::ChangePassed);
    }
    // Um muda que o relogio do iPhone ja passou: a mudanca esta para chegar ao servidor, e a consulta volta logo.
    const bool passed = state.changesAt && *state.changesAt <= now;
    const int64_t next = passed ? now + kLocationPeriodMs : NextConsult(now, state.changesAt);
    Arm(consultTimer_, next - now, &LocationEngine::Consult);
    Reevaluate();
    MaybeSendNoLocation();
}

// Sem resposta: de novo daqui a um minuto. O ultimo estado respondido vale ate o muda.
void LocationEngine::NoAnswer() {
    Arm(consultTimer_, kLocationPeriodMs, &LocationEngine::Consult);
    Reevaluate();
    MaybeSendNoLocation();
}

// O muda: o expediente mudou, e so a resposta seguinte diz como ele ficou. Ate la, o iPhone nao localiza.
void LocationEngine::ChangePassed() {
    Disarm(changeTimer_);
    if (changesAt_) passedChangeMs_ = changesAt_;
    changesAt_.reset();
    if (state_) {
        state_->inside = false;
        state_->changesAt.reset();
    }
    Reevaluate();
}

// O muda que a tarefa ainda nao trouxe (suspenso, o iPhone atrasa as tarefas, e a hora da parede, nao): se a hora ja
// passou dele, para na hora, e a consulta vem daqui a um minuto. True se parou.
bool LocationEngine::ChangeHasPassed(int64_t nowMs) {
    if (!changesAt_ || nowMs < *changesAt_) return false;
    ChangePassed();
    Arm(consultTimer_, kLocationPeriodMs, &LocationEngine::Consult);
    return true;
}

// O estado na View, e o ciclo das posicoes ligado ou desligado conforme ele.
void LocationEngine::Reevaluate() {
    if (state_) {
        LocationView view = view_;
        view.on = state_->on;
        view.sends = state_->sends;
        view.paused = state_->paused;
        view.hours = state_->hours ? WorkHoursText(*state_->hours) : std::string();
        Show(view);
    }
    UpdateWatch();
    if (Locates(state_, linked_) && FullAccess()) {
        if (!cycling_) StartCycle();
        return;
    }
    StopCycle();
    if (const char* why = WhyStopped()) Note(std::string("localizacao: parada (") + why + ")");
}

void LocationEngine::StartCycle() {
    cycling_ = true;
    ++cycleGeneration_;
    sentNotedMs_.reset();
    cycleStartMs_ = deps_.clock.NowMs();
    triedInCycle_ = false;
    newest_.reset();
    kept_.reset();
    last_.reset();
    SetGps(true);
    LocationView view = view_;
    view.locating = true;
    Show(view);
    Note("localizacao: ligada no expediente");
    Arm(turnTimer_, kLocationPeriodMs, &LocationEngine::Turn);
}

// Desliga o GPS: a posicao guardada, a mais nova e o ultimo envio saem, e o envio a caminho deixa de valer. O ciclo
// seguinte comeca do zero: so as posicoes tiradas depois valem, e a primeira vai na hora.
void LocationEngine::StopCycle() {
    Disarm(turnTimer_);
    cycling_ = false;
    SetGps(false);
    newest_.reset();
    kept_.reset();
    last_.reset();
    DropSend();
    LocationView view = view_;
    view.locating = false;
    Show(view);
}

// Para tudo: o ciclo, as consultas, o muda, o estado e os pedidos a caminho.
void LocationEngine::StopAll() {
    consultPending_ = false;
    asking_ = Asking{};
    StopCycle();
    Disarm(consultTimer_);
    Disarm(changeTimer_);
    changesAt_.reset();
    state_.reset();
    linked_ = false;
    noLocationDue_ = false;
    UpdateWatch();
}

// Uma volta do ciclo, a cada minuto: manda a mais nova que chegou desde a volta anterior, ou a guardada.
void LocationEngine::Turn() {
    const int64_t now = deps_.clock.NowMs();
    if (ChangeHasPassed(now)) return;
    Arm(turnTimer_, kLocationPeriodMs, &LocationEngine::Turn);
    const std::optional<Kept> position = newest_ ? newest_ : kept_;
    newest_.reset();
    kept_.reset();
    if (!position) return;
    triedInCycle_ = true;
    if (asking_.part != Part::None) {   // um pedido por vez: ela espera a volta seguinte
        kept_ = position;
        return;
    }
    Send(*position, now);
}

// Manda a posicao, depois de entrar no chat como a conta de agora. Os 2 min contam da hora da volta. Com outra pessoa
// no iPhone, o ultimo envio era da de antes (a posicao vai), e a entrada que da certo consulta antes de mandar: so
// manda se a nova localiza, no mesmo ciclo.
void LocationEngine::Send(const Kept& position, int64_t turnMs) {
    const std::optional<ChatLink> link = deps_.link();
    const std::optional<LocationAccount> account = deps_.account();
    if (!link) {
        OutOfChat("fora do chat");
        return;
    }
    if (!account) {
        OutOfChat("sem conta");
        return;
    }
    const bool another = AnotherPerson(*link, *account);
    if (!another && !ShouldSend(last_, position.lat, position.lon, turnMs)) return;
    if (!EnteredAs(*link, *account)) {
        const std::string key = link->chave;
        const uint64_t cycle = cycleGeneration_;
        Enter(*link, *account, Part::Send, [this, key, position, turnMs, another, cycle](bool entered) {
            if (!entered) {
                Keep(position);
                return;
            }
            if (!another) {
                PutPosition(key, position, turnMs);
                return;
            }
            NewPerson();
            AskState(key, [this, key, position, turnMs, cycle] {
                if (cycling_ && cycleGeneration_ == cycle) PutPosition(key, position, turnMs);
            });
        });
        return;
    }
    PutPosition(link->chave, position, turnMs);
}

// A idade que vai e a da chegada mais o tempo desde ela; a que passaria do limite do servidor sai sem ir.
void LocationEngine::PutPosition(const std::string& key, const Kept& position, int64_t turnMs) {
    const int64_t now = deps_.clock.NowMs();
    const int64_t age = position.ageMs + std::max<int64_t>(now - position.arrivedMs, 0);
    if (age > kLocationOldestMs) return;
    const std::string body = PositionBody(position.lat, position.lon, position.precision, age);
    Ask(ChatHttpRequest{"PUT", ChatUrl("/api/v1/localizacao/posicao"), key, body}, Part::Send,
        [this, position, turnMs](const ChatHttpResponse& response) { Sent(response, position, turnMs); });
}

// A resposta ao envio feito na volta da turnMs.
void LocationEngine::Sent(const ChatHttpResponse& response, const Kept& position, int64_t turnMs) {
    const std::string error = ErrorCodeOf(response.body);
    switch (ReactionTo(response.status, error)) {
    case LocationReaction::Proceed:
        last_ = SentPosition{turnMs, position.lat, position.lon};
        NoteSent();
        return;
    case LocationReaction::Discard:
        return;
    case LocationReaction::Stop:
        Refused(response.status, error);
        return;
    case LocationReaction::ReEnter:
        // O servidor nao sabe quem esta neste iPhone: entra de novo agora, e a posicao vai na volta seguinte (logo: o
        // ultimo envio sai).
        Keep(position);
        last_.reset();
        mustReenter_ = true;
        ReEnter();
        return;
    case LocationReaction::Removed:
        Removed();
        return;
    case LocationReaction::Wait:
        Keep(position);
        return;
    }
}

// A recusa que para (409): o estado muda como ela diz. O fim do expediente antes do muda da consulta desmente o que o
// iPhone sabia: parado, ele consulta daqui a um minuto, e nao numa hora.
void LocationEngine::Refused(int status, const std::string& error) {
    const int64_t now = deps_.clock.NowMs();
    const bool contradicts = error == "foraDoExpediente" && changesAt_ && now < *changesAt_;
    if (state_) state_ = StateAfter(*state_, status, error);
    Reevaluate();
    if (contradicts) Arm(consultTimer_, kLocationPeriodMs, &LocationEngine::Consult);
}

// O semLocalizacao que um acontecimento deixou: vai sem pedido a caminho, com o Locates e sem o acesso completo, no
// maximo a cada 2 min. O acontecimento vale uma vez (para a primeira decisao, com o estado de agora).
void LocationEngine::MaybeSendNoLocation() {
    if (!noLocationDue_ || asking_.part != Part::None) return;
    noLocationDue_ = false;
    if (!Locates(state_, linked_) || FullAccess()) return;
    const int64_t now = deps_.clock.NowMs();
    if (lastNoLocationMs_ && now >= *lastNoLocationMs_ && now - *lastNoLocationMs_ < kLocationStillMs) return;
    SendNoLocation(now);
}

void LocationEngine::SendNoLocation(int64_t nowMs) {
    const std::optional<ChatLink> link = deps_.link();
    const std::optional<LocationAccount> account = deps_.account();
    if (!link || !account || AnotherPerson(*link, *account)) return;   // a consulta trata
    lastNoLocationMs_ = nowMs;
    if (!EnteredAs(*link, *account)) {
        const std::string key = link->chave;
        Enter(*link, *account, Part::NoLocation, [this, key](bool entered) {
            if (entered) PutNoLocation(key);
        });
        return;
    }
    PutNoLocation(link->chave);
}

void LocationEngine::PutNoLocation(const std::string& key) {
    Ask(ChatHttpRequest{"PUT", ChatUrl("/api/v1/localizacao/posicao"), key, NoLocationBody()}, Part::NoLocation,
        [this](const ChatHttpResponse& response) {
            const std::string error = ErrorCodeOf(response.body);
            switch (ReactionTo(response.status, error)) {
            case LocationReaction::Removed:
                Removed();
                return;
            case LocationReaction::ReEnter:
                mustReenter_ = true;
                lastNoLocationMs_.reset();
                ReEnter();
                return;
            case LocationReaction::Stop:
                Refused(response.status, error);
                return;
            case LocationReaction::Proceed:
            case LocationReaction::Wait:
            case LocationReaction::Discard:
                return;
            }
        });
}

// A vigia das mudancas grandes de lugar: ligada com a ligacao, a conta e a ultima resposta com as marcas ligada e
// manda, tambem fora do expediente e com a pausa.
void LocationEngine::UpdateWatch() {
    const bool on = running_ && linked_ && state_ && state_->on && state_->sends;
    if (on == watchOn_) return;
    watchOn_ = on;
    if (deps_.watch) deps_.watch(on);
}

// A linha da posicao mandada: na primeira depois de o GPS ligar e, depois, no maximo a cada 10 min (o ritmo das linhas
// diria quando o iPhone andava). O relogio que voltou tambem anota.
void LocationEngine::NoteSent() {
    const int64_t now = deps_.clock.NowMs();
    if (sentNotedMs_ && now >= *sentNotedMs_ && now - *sentNotedMs_ < kLocationNoteMs) return;
    sentNotedMs_ = now;
    if (deps_.log) deps_.log("localizacao: posicao mandada");
}

// Guarda a posicao para uma volta seguinte, se ela e a mais nova.
void LocationEngine::Keep(const Kept& position) {
    if (!kept_ || kept_->arrivedMs <= position.arrivedMs) kept_ = position;
}

bool LocationEngine::FullAccess() const { return access_.precise && access_.always && access_.servicesOn; }

// Por que nao localiza: o estado e, com ele localizando, o acesso (a permissao antes dos servicos). Sem estado, ainda
// nao se sabe.
const char* LocationEngine::WhyStopped() const {
    if (!state_) return nullptr;
    if (!state_->on) return "desligada na empresa";
    if (!state_->sends) return "sem a marca";
    if (state_->paused) return "pausada";
    if (!state_->inside) return "fora do expediente";
    if (!access_.precise || !access_.always) return "sem permissao";
    if (!access_.servicesOn) return "localizacao desligada no iPhone";
    return nullptr;
}

void LocationEngine::SetGps(bool on) {
    if (gpsOn_ == on) return;
    gpsOn_ = on;
    if (deps_.gps) deps_.gps(on);
}

void LocationEngine::Show(const LocationView& view) {
    if (view.on == view_.on && view.sends == view_.sends && view.paused == view_.paused && view.hours == view_.hours &&
        view.locating == view_.locating && view.missingPrecise == view_.missingPrecise &&
        view.missingAlways == view_.missingAlways && view.servicesOff == view_.servicesOff) {
        return;
    }
    view_ = view;
    if (deps_.changed) deps_.changed();
}

// A View sem as marcas, o expediente e o GPS: so o que falta no iPhone fica.
void LocationEngine::ClearView() {
    LocationView view;
    view.missingPrecise = view_.missingPrecise;
    view.missingAlways = view_.missingAlways;
    view.servicesOff = view_.servicesOff;
    Show(view);
}

void LocationEngine::Note(const std::string& line) {
    if (line == situation_) return;
    situation_ = line;
    if (deps_.log) deps_.log(line);
}

}  // namespace starsonic
