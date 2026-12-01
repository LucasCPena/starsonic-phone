#include "CallController.h"

#include <algorithm>
#include <utility>

#include "CallMessages.h"
#include "Text.h"

namespace starsonic {

namespace {

// Quanto tempo o aviso de fim fica na tela.
constexpr int64_t kEndMessageMs = 2000;

// O maior tempo do Atender automático (spec da W1, 7.3: de 0 a 30 s).
constexpr int64_t kAutoAnswerMaxMs = 30000;

// Os códigos SIP com que a outra ponta recusa o vídeo da oferta: 488 (Not Acceptable Here) e 415 (Unsupported Media
// Type). A feita com vídeo que acaba assim, antes de confirmada, é discada de novo só com a voz.
bool IsVideoRefusalCode(int sipCode) { return sipCode == 488 || sipCode == 415; }

// O aviso de discar sem registro.
std::string NoConnectionText() {
    return WideToUtf8(L"Sem conex\u00e3o com o servidor. Tente de novo em instantes.");
}

// O aviso da transferência que o servidor recusou.
std::string TransferRefusedText() { return WideToUtf8(L"O servidor n\u00e3o aceitou a transfer\u00eancia."); }

// "Ligação perdida de <nome do contato, ou o número (ou, sem número, o nome da central)>".
std::string MissedText(const std::string& number, const std::string& name, const std::optional<std::string>& contact) {
    return WideToUtf8(L"Liga\u00e7\u00e3o perdida de ") + (contact ? *contact : (number.empty() ? name : number));
}

// O número a discar, sem os separadores (núcleo).
std::string Normalize(const std::string& raw) { return WideToUtf8(NormalizeDialString(Utf8ToWide(raw))); }

bool IsBlank(const std::string& text) {
    return std::all_of(text.begin(), text.end(), [](char ch) {
        return ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == '\v' || ch == '\f';
    });
}

Recent MakeRecent(const std::string& number, const std::string& name, Recent::Kind kind, int64_t startMs,
                  int64_t durationMs) {
    Recent recent;
    recent.number = number;
    recent.name = name;
    recent.kind = kind;
    recent.startMs = startMs;
    recent.durationMs = durationMs;
    return recent;
}

}  // namespace

bool operator==(const CallView& a, const CallView& b) {
    return a.id == b.id && a.number == b.number && a.name == b.name && a.incoming == b.incoming &&
           a.phase == b.phase && a.activeSinceMs == b.activeSinceMs && a.held == b.held && a.video == b.video;
}

bool operator==(const RoomMemberView& a, const RoomMemberView& b) {
    return a.id == b.id && a.number == b.number && a.name == b.name && a.state == b.state && a.image == b.image &&
           a.tile == b.tile;
}

bool operator==(const RoomView& a, const RoomView& b) {
    return a.id == b.id && a.members == b.members && a.out == b.out && a.full == b.full;
}

bool operator==(const CallSnapshot& a, const CallSnapshot& b) {
    return a.top == b.top && a.second == b.second && a.secondKind == b.secondKind && a.muted == b.muted &&
           a.conference == b.conference && a.conferenceSinceMs == b.conferenceSinceMs &&
           a.consulting == b.consulting && a.colleagueActive == b.colleagueActive && a.endMessage == b.endMessage &&
           a.room == b.room;
}

bool operator==(const Recent& a, const Recent& b) {
    return a.number == b.number && a.name == b.name && a.kind == b.kind && a.startMs == b.startMs &&
           a.durationMs == b.durationMs;
}

// A sala dentro da linha dela (Call::room): os convidados, cada um com a sua ligação (o Call dele), na ordem em que
// entraram, e o out e o full do último OnRoom. Só com a trava.
struct CallController::Room {
    std::vector<CallPtr> guests;
    bool out = false;
    bool full = false;
};

// Uma das ligações de agora: name é o nome que a central mandou (o dos Recentes), e contact, o do contato
// com o número dela (procurado uma vez, quando ela começou). Um convidado da sala também é um Call, dentro da linha
// dela. Só com a trava.
struct CallController::Call {
    enum class Phase {
        Dialing,      // feita, chamando (até o outro lado atender)
        Ringing,      // recebida, tocando
        Connecting,   // recebida, atendida aqui, esperando o motor confirmar
        Active,       // em andamento (os dois lados atenderam)
    };

    Call(bool incoming, std::string number, std::string name, int64_t startMs, std::optional<std::string> contact)
        : incoming(incoming),
          number(std::move(number)),
          name(std::move(name)),
          startMs(startMs),
          contact(std::move(contact)),
          phase(incoming ? Phase::Ringing : Phase::Dialing) {}

    // O nome mostrado (tela e avisos): o do contato, se há; senão, o da central.
    const std::string& DisplayName() const { return contact ? *contact : name; }
    // O "<nome ou número>" dos avisos: o nome mostrado, ou o número sem ele.
    const std::string& Label() const { return DisplayName().empty() ? number : DisplayName(); }

    const bool incoming;
    const std::string number;
    const std::string name;
    const int64_t startMs;
    const std::optional<std::string> contact;

    int id = kNoId;                 // o id no motor (a feita só o ganha com o MakeCall ou o primeiro evento)
    Phase phase;
    bool hangupWhenDialed = false;   // feita desligada antes de ter o id: desliga quando ele chegar
    bool answered = false;           // recebida: atendida aqui
    bool rejected = false;           // recebida: recusada aqui
    bool localHangup = false;        // desligada aqui
    bool ending = false;             // pedida a saída: a tela já não a mostra
    bool abandoned = false;          // a conta saiu (Sair) com ela de pé
    bool videoDialed = false;        // feita com vídeo e ainda não discada de novo só com a voz (488 ou 415)
    CallVideo video;                 // o último vídeo avisado pelo motor (sem o refused)
    int64_t activeSince = 0;         // quando os dois lados atenderam (0: ainda não)
    bool held = false;               // em espera: pela pessoa, ou a outra de duas
    TransferKind transferPending = TransferKind::None;   // a transferência pedida nela, até o resultado
    int transferRequest = 0;         // conta os pedidos de transferência (a recusa na hora desfaz só o dela)
    std::optional<Room> room;        // a linha da sala: a sala, com os convidados (nada: uma ligação)
    RoomMember member;               // um convidado: o estado, a imagem e o quadro dele no último OnRoom
};

CallController::CallController(CallEngine& engine, CallControllerListener& listener, Clock& clock,
                               Scheduler& scheduler, ContactNames& contacts,
                               std::function<std::string(std::string)> dialRule, std::function<bool()> registered)
    : engine_(engine),
      listener_(listener),
      clock_(clock),
      scheduler_(scheduler),
      contacts_(contacts),
      dialRule_(std::move(dialRule)),
      registered_(std::move(registered)) {}

CallController::~CallController() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (endTimer_ != 0) scheduler_.Cancel(endTimer_);
    if (autoTimer_ != 0) scheduler_.Cancel(autoTimer_);
}

// Decide com a trava e faz o resto (o motor) depois de soltá-la, na ordem; por último, entrega as
// publicações. Uma decisão que deixa o controlador sem ligação põe os callbacks do WhenIdle na fila, depois
// das publicações dela.
template <typename Decide>
void CallController::Act(Decide&& decide) {
    Effects effects;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        decide(effects);
        QueueIdleCallbacks();
    }
    try {
        for (const auto& effect : effects) effect();
    } catch (...) {
        Deliver();
        throw;
    }
    Deliver();
}

void CallController::OnIncomingCall(int callId, const std::string& remoteUser, const std::string& remoteName) {
    std::optional<std::string> contact;
    if (!loggedOut_) contact = contacts_.NameFor(remoteUser);   // sem a trava: pode ler o disco
    Act([&](Effects& effects) {
        // Antes de olhar o loggedOut_: o fim de uma ligação ignorada depois de Sair nunca é tomado por uma feita.
        maxSeenId_ = std::max(maxSeenId_, callId);
        if (loggedOut_) return;
        // Não perturbe: ocupado, e a ligação entra como perdida, sem tocar e sem o aviso.
        if (doNotDisturb_) {
            effects.push_back([this, callId] { engine_.Reject(callId); });
            Record(MakeRecent(remoteUser, remoteName, Recent::Missed, clock_.NowMs(), 0));
            return;
        }
        // Até duas, e a segunda só com a outra em andamento (como no motor).
        const CallPtr other = calls_.size() == 1 ? calls_.front() : nullptr;
        const bool fits = calls_.empty() || (other && other->phase == Call::Phase::Active && !other->ending);
        if (!fits) {
            // Ocupado, e a ligação entra como perdida.
            effects.push_back([this, callId] { engine_.Reject(callId); });
            RecordMissed(MakeRecent(remoteUser, remoteName, Recent::Missed, clock_.NowMs(), 0), contact);
            return;
        }
        const bool alone = calls_.empty();
        auto incoming = std::make_shared<Call>(true, remoteUser, remoteName, clock_.NowMs(), contact);
        incoming->id = callId;
        calls_.push_back(incoming);
        if (!active_) active_ = incoming;
        Publish();
        // O Atender automático, só sem nenhuma outra ligação.
        if (alone && autoAnswer_) StartAutoAnswer(incoming);
    });
}

void CallController::OnRejectedBusy(const std::string& remoteUser, const std::string& remoteName) {
    std::optional<std::string> contact;
    if (!loggedOut_) contact = contacts_.NameFor(remoteUser);
    Act([&](Effects&) {
        if (loggedOut_) return;
        const Recent missed = MakeRecent(remoteUser, remoteName, Recent::Missed, clock_.NowMs(), 0);
        // No Não perturbe, sem o aviso.
        if (doNotDisturb_) {
            Record(missed);
        } else {
            RecordMissed(missed, contact);
        }
    });
}

void CallController::OnCallState(int callId, CallState state, int sipCode) {
    Act([&](Effects& effects) {
        const CallPtr current = loggedOut_ ? nullptr : OwnerOf(callId);
        if (!current) {
            maxSeenId_ = std::max(maxSeenId_, callId);   // de outra ligação (ou depois de Sair): fica lembrado
            return;
        }
        // Um convidado da sala não é uma linha: os eventos dele ficam na sala.
        if (current == GuestOf(callId)) {
            OnGuestState(current, state, sipCode);
            return;
        }
        if (current->id != callId) Adopt(current, callId, effects);
        if (state == CallState::Confirmed) {
            if (current->activeSince == 0) {
                current->activeSince = clock_.NowMs();
                current->phase = Call::Phase::Active;
            }
        } else if (state == CallState::Disconnected) {
            if (!RedialAsVoice(current, sipCode, effects)) End(current, sipCode, effects);
        }
        Publish();
    });
}

void CallController::OnCallVideo(int callId, const CallVideo& video) {
    Act([&](Effects&) {
        // Só pelo id: o vídeo de uma ligação nunca vem antes do primeiro estado dela (que já deu o id à feita).
        const auto it = std::find_if(calls_.begin(), calls_.end(), [callId](const CallPtr& c) { return c->id == callId; });
        if (loggedOut_) return;
        CallVideo shown = video;
        shown.refused = false;
        if (it == calls_.end()) {
            // O de um convidado da sala fica com ele (para quando ele volta a ser uma linha), sem o aviso da recusa.
            if (const CallPtr guest = GuestOf(callId)) guest->video = shown;
            return;
        }
        (*it)->video = shown;
        if (video.refused) publications_.push_back([this] { listener_.OnVideoRefused(); });
        Publish();
    });
}

void CallController::OnTransfer(int callId, int sipCode) {
    Act([&](Effects&) {
        if (loggedOut_) return;
        const auto it = std::find_if(calls_.begin(), calls_.end(),
                                     [callId](const CallPtr& c) { return c->id == callId && !c->ending; });
        if (it == calls_.end() || (*it)->transferPending == TransferKind::None) return;
        const CallPtr current = *it;
        const TransferKind pending = current->transferPending;
        current->transferPending = TransferKind::None;
        // Só o resultado do Concluir é da consulta (um 2xx da direta pedida antes não é).
        const bool ofConsult = pending == TransferKind::Attended && current == client_;
        if (sipCode < 200 || sipCode > 299) {
            ShowEndMessage(TransferRefusedText());
        } else if (ofConsult) {
            // O motor desliga as duas logo depois (os fins chegam por ele): elas saem já, como desligadas
            // aqui (a tela fecha), sem o aviso "desligou" e sem a volta sozinha do cliente.
            for (const CallPtr& call : {client_, colleague_}) {
                call->localHangup = true;
                call->ending = true;
            }
            Publish();
        }
        // 2xx da direta: o motor desliga a ligação logo depois, e o fim chega por ele.
    });
}

bool CallController::Dial(const std::string& raw, bool video) { return Place(raw, /*consult=*/false, video); }

bool CallController::Consult(const std::string& raw) { return Place(raw, /*consult=*/true, /*video=*/false); }

// A feita do Dial e do Consult (com consult, só com uma ligação em andamento, que vira o cliente; a consulta é só de
// voz).
bool CallController::Place(const std::string& raw, bool consult, bool video) {
    if (IsBlank(raw)) return false;
    if (registered_ && !registered_()) {
        Act([this](Effects&) { ShowEndMessage(NoConnectionText()); });
        return false;
    }
    const std::string number = Normalize(raw);
    if (number.empty()) return false;
    std::optional<std::string> contact;
    if (!loggedOut_) contact = contacts_.NameFor(number);   // sem a trava: pode ler o disco
    bool placed = false;
    Act([&](Effects& effects) {
        if (loggedOut_) return;
        // Sem ligação, ou com uma só em andamento (a Nova ligação).
        const CallPtr other = calls_.size() == 1 ? calls_.front() : nullptr;
        if (!calls_.empty() && (!other || other->phase != Call::Phase::Active || other->ending)) return;
        // O Consultar: só com o cliente em andamento, sem uma transferência dele esperando o resultado, e fora da sala.
        if (consult && (!other || other->room || other->transferPending != TransferKind::None)) return;
        // Com a sala de pé, a feita é a ligação de fora: só com a voz.
        const bool withVideo = video && !RoomLine();
        ClearEndMessage();
        auto dialed = std::make_shared<Call>(false, number, std::string(), clock_.NowMs(), contact);
        dialed->videoDialed = withVideo;
        calls_.push_back(dialed);
        active_ = dialed;
        if (other) other->held = true;   // o motor a põe em espera no MakeCall
        if (consult) {
            client_ = other;
            colleague_ = dialed;
        }
        Publish();
        // Depois da trava: o motor liga, e os eventos da ligação podem chegar antes de o MakeCall voltar. A
        // tela recebe a feita antes (o MakeCall pode demorar, e o Desligar dela já vale: hangupWhenDialed).
        effects.push_back([this, dialed, number, withVideo] {
            Deliver();
            const int id = engine_.MakeCall(number, withVideo);
            Act([&](Effects& more) { OnDialed(dialed, id, more); });
        });
        placed = true;
    });
    return placed;
}

bool CallController::DialContact(const std::string& number, bool video) {
    const std::string dialed = ContactNumber(number);
    return !dialed.empty() && Dial(dialed, video);
}

bool CallController::TransferContact(const std::string& number) {
    const std::string dialed = ContactNumber(number);
    return !dialed.empty() && Transfer(dialed);
}

bool CallController::ConsultContact(const std::string& number) {
    const std::string dialed = ContactNumber(number);
    return !dialed.empty() && Consult(dialed);
}

// O número de um contato depois da regra dos contatos (sem a regra, como veio). Sem a trava.
std::string CallController::ContactNumber(const std::string& number) const {
    return dialRule_ ? dialRule_(number) : number;
}

void CallController::Answer(bool video) {
    Act([this, video](Effects& effects) {
        const CallPtr ringing = RingingCall();
        // Com a sala de pé, a recebida é a ligação de fora: só com a voz.
        if (ringing) AnswerRinging(ringing, effects, video && !RoomLine());
    });
}

void CallController::Camera(bool on) {
    Act([this, on](Effects& effects) {
        const CallPtr top = Shown();
        if (!top || top->id == kNoId) return;
        const int id = top->id;
        effects.push_back([this, id, on] { engine_.SetCamera(id, on); });
    });
}

void CallController::Reject() {
    Act([this](Effects& effects) {
        const CallPtr ringing = RingingCall();
        if (!ringing) return;
        RejectCall(ringing, effects);
        Publish();
    });
}

void CallController::Hangup() {
    Act([this](Effects& effects) {
        if (conference_) {
            HangupConference(effects);
            return;
        }
        if (!active_ || active_->ending) return;
        HangupCall(active_, effects);
        Publish();
    });
}

void CallController::Hangup(int callId) {
    Act([&](Effects& effects) {
        CallPtr current;
        if (callId == kNoId) {
            // A feita mais nova (o cartão dela ainda pode estar sem o id do motor; a linha da sala não é uma feita).
            for (const CallPtr& call : calls_) {
                if (!call->incoming && !call->room) current = call;
            }
        } else {
            const auto it = std::find_if(calls_.begin(), calls_.end(),
                                         [callId](const CallPtr& c) { return c->id == callId; });
            if (it != calls_.end()) current = *it;
        }
        if (!current || current->ending) return;
        // Na conferência, o Desligar de qualquer uma é o Desligar para todos (a tela não separa as duas).
        if (conference_) {
            HangupConference(effects);
            return;
        }
        HangupCall(current, effects);
        Publish();
    });
}

void CallController::Swap() {
    Act([this](Effects& effects) {
        if (conference_ || !active_) return;
        const CallPtr other = OtherThan(active_);
        if (other) SwapCalls(active_, other, effects);
    });
}

void CallController::Hold(std::optional<bool> on) {
    Act([&](Effects& effects) {
        if (conference_) return;
        const CallPtr current = Talking();
        if (!current || current->room) return;   // a sala em cima não vai para a espera (a volta é o RoomReturn)
        const bool target = on ? *on : !current->held;
        if (target == current->held) return;
        // Com a outra em andamento, a espera da ativa é o Alternar (a outra volta).
        const CallPtr other = OtherThan(current);
        if (target && other && other->phase == Call::Phase::Active) {
            SwapCalls(current, other, effects);
            return;
        }
        current->held = target;
        Publish();
        const int id = current->id;
        effects.push_back([this, id, target] { engine_.SetHold(id, target); });
    });
}

void CallController::Mute(std::optional<bool> on) {
    Act([&](Effects& effects) {
        const CallPtr current = Shown();
        if (!current || current->phase == Call::Phase::Ringing) return;
        const bool target = on ? *on : !muted_;
        if (target == muted_) return;
        muted_ = target;
        Publish();
        effects.push_back([this, target] { engine_.SetMute(target); });
    });
}

void CallController::Dtmf(const std::string& digits) {
    Act([&](Effects& effects) {
        const CallPtr current = Talking();
        if (!current || current->room || digits.empty()) return;   // os dígitos não têm para quem ir na sala
        const int id = current->id;
        effects.push_back([this, id, digits] { engine_.SendDtmf(id, digits); });
    });
}

bool CallController::Transfer(const std::string& raw) {
    const std::string number = Normalize(raw);
    if (number.empty()) return false;
    bool asked = false;
    Act([&](Effects& effects) {
        const CallPtr current = Talking();
        if (!current || current->room || client_ || conference_ || current->transferPending != TransferKind::None) {
            return;
        }
        current->transferPending = TransferKind::Direct;
        const int request = ++current->transferRequest;
        const int id = current->id;
        // Roda antes de o Transfer voltar (os efeitos rodam dentro do Act): o asked ainda existe.
        effects.push_back([this, current, id, number, request, &asked] {
            if (engine_.Transfer(id, number)) return;
            asked = false;
            Act([&](Effects&) { OnTransferRefusedAtOnce(current, request); });
        });
        asked = true;
    });
    return asked;
}

void CallController::CompleteTransfer() {
    Act([this](Effects& effects) {
        if (!client_) return;
        const CallPtr client = client_;
        const CallPtr colleague = colleague_;
        const bool confirmed = client->phase == Call::Phase::Active && colleague->phase == Call::Phase::Active;
        if (client->transferPending != TransferKind::None || !confirmed || client->ending || colleague->ending) return;
        client->transferPending = TransferKind::Attended;
        const int request = ++client->transferRequest;
        const int clientId = client->id;
        const int colleagueId = colleague->id;
        effects.push_back([this, client, clientId, colleagueId, request] {
            if (engine_.TransferAttended(clientId, colleagueId)) return;
            Act([&](Effects&) { OnTransferRefusedAtOnce(client, request); });
        });
    });
}

void CallController::CancelConsult() {
    Act([this](Effects& effects) {
        if (!colleague_ || colleague_->ending) return;
        HangupCall(colleague_, effects);
        Publish();
    });
}

void CallController::Join() {
    Act([this](Effects& effects) {
        if (conference_ || client_ || RoomLine()) return;   // os convidados da sala já se ouvem
        const CallPtr current = Talking();
        if (!current) return;
        const CallPtr other = OtherThan(current);
        if (!other || other->phase != Call::Phase::Active) return;
        if (current->transferPending != TransferKind::None || other->transferPending != TransferKind::None) return;
        conference_ = true;
        conferenceSince_ = clock_.NowMs();
        current->held = false;   // o motor retoma a em espera no Join
        other->held = false;
        Publish();
        const int id = current->id;
        const int otherId = other->id;
        effects.push_back([this, id, otherId] { engine_.Join(id, otherId); });
    });
}

void CallController::Split() {
    Act([this](Effects& effects) {
        CallPtr first;
        CallPtr last;
        if (!RoomLine() && Members(first, last)) Separate(first, last, effects);
    });
}

void CallController::OnLogout() {
    Act([this](Effects& effects) {
        loggedOut_ = true;
        ClearEndMessage();
        CancelAutoAnswer();
        const std::vector<CallPtr> current = calls_;
        bool roomEnded = false;
        for (const CallPtr& call : current) {
            call->abandoned = true;
            const int id = call->id;
            if (id != kNoId) effects.push_back([this, id] { engine_.Hangup(id); });
            if (call->room) {
                // A sala acaba com o Hangup do id dela: os Recentes são dos convidados, sem avisos, e o Ended sai (o
                // par do Started: os fins que o motor manda depois são ignorados).
                for (const CallPtr& guest : call->room->guests) Record(GuestRecent(*guest));
                EndRoomLine(call, effects);
                roomEnded = true;
            } else {
                End(call, 0, effects, /*quiet=*/true);
            }
        }
        // O convidado que o RoomAdd ainda chama, fora da sala: sai também (sem o id ainda, quando o RoomAdd voltar).
        if (pendingGuest_) {
            const CallPtr guest = pendingGuest_;
            pendingGuest_ = nullptr;
            guest->abandoned = true;
            const int id = guest->id;
            if (id != kNoId) effects.push_back([this, id] { engine_.Hangup(id); });
            Record(GuestRecent(*guest));
        }
        Publish();
        if (roomEnded) PublishRoomEvent(RoomEvent::Ended, 0);
    });
}

void CallController::OnLogin() {
    std::lock_guard<std::mutex> lock(mutex_);
    loggedOut_ = false;
}

void CallController::SetDoNotDisturb(bool on) {
    Act([this, on](Effects&) {
        doNotDisturb_ = on;
        if (on) CancelAutoAnswer();   // vale mais que o Atender automático
    });
}

void CallController::SetAutoAnswer(bool enabled, int delayMs) {
    Act([this, enabled, delayMs](Effects&) {
        autoAnswer_ = enabled;
        autoAnswerMs_ = std::min<int64_t>(std::max<int64_t>(delayMs, 0), kAutoAnswerMaxMs);
        if (!enabled) CancelAutoAnswer();
    });
}

bool CallController::HasCalls() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return !calls_.empty();
}

void CallController::WhenIdle(std::function<void()> callback) {
    if (!callback) return;
    // O Act põe os callbacks na fila das publicações, se não há ligação.
    Act([this, &callback](Effects&) { idleCallbacks_.push_back(std::move(callback)); });
}

void CallController::Deliver() {
    for (;;) {
        std::function<void()> next;
        {
            std::lock_guard<std::mutex> lock(mutex_);
            if (delivering_ || publications_.empty()) return;
            delivering_ = true;
            next = std::move(publications_.front());
            publications_.pop_front();
        }
        try {
            next();
        } catch (...) {
            std::lock_guard<std::mutex> lock(mutex_);
            delivering_ = false;
            throw;
        }
        std::lock_guard<std::mutex> lock(mutex_);
        delivering_ = false;
    }
}

// Com a trava: o MakeCall da feita dialed voltou com id (-1: não ligou). O id do MakeCall vale mais que
// o de um evento tomado antes dele (de outra ligação, que então sai).
void CallController::OnDialed(const CallPtr& dialed, int id, Effects& effects) {
    if (std::find(calls_.begin(), calls_.end(), dialed) == calls_.end()) {
        // Ela já acabou: a conta saiu, ou um fim chegou antes de o MakeCall voltar. Se o fim era de outra
        // ligação (o id tomado não é o do MakeCall), a do motor ficou sem dono: sai também.
        if (id > 0 && (dialed->abandoned || dialed->id != id)) effects.push_back([this, id] { engine_.Hangup(id); });
        return;
    }
    if (id <= 0) {
        End(dialed, 0, effects);
    } else if (dialed->id == kNoId) {
        Adopt(dialed, id, effects);
    } else if (dialed->id != id) {
        const int other = dialed->id;
        dialed->id = kNoId;
        dialed->phase = Call::Phase::Dialing;   // o que veio da outra não vale
        dialed->activeSince = 0;
        // Desligada enquanto tinha o id da outra: o pedido vale para esta (o Adopt a desliga).
        if (dialed->localHangup) dialed->hangupWhenDialed = true;
        Adopt(dialed, id, effects);
        effects.push_back([this, other] { engine_.Hangup(other); });
    }
    Publish();
}

// Com a trava: o motor recusou na hora (Transfer ou TransferAttended devolveu false, e nenhum OnTransfer
// vem) o pedido request da ligação call: ele deixa de esperar, com o aviso, e vale de novo. Nada se ela
// já acabou ou se o pedido já saiu (o colega acabou antes).
void CallController::OnTransferRefusedAtOnce(const CallPtr& call, int request) {
    if (std::find(calls_.begin(), calls_.end(), call) == calls_.end() || call->ending) return;
    if (call->transferRequest != request || call->transferPending == TransferKind::None) return;
    call->transferPending = TransferKind::None;
    ShowEndMessage(TransferRefusedText());
}

// Com a trava: a ligação do evento de callId: a que tem o id, um convidado da sala com ele, ou a feita sem id (o
// MakeCall ainda não voltou), se o id é de uma ligação nova; nullptr: de outra ligação.
CallController::CallPtr CallController::OwnerOf(int callId) const {
    for (const CallPtr& call : calls_) {
        if (call->id == callId) return call;
    }
    if (const CallPtr guest = GuestOf(callId)) return guest;
    if (callId <= maxSeenId_) return nullptr;
    for (const CallPtr& call : calls_) {
        if (!call->incoming && call->id == kNoId) return call;
    }
    return nullptr;
}

// Com a trava: a feita call ganha o id do motor.
void CallController::Adopt(const CallPtr& call, int id, Effects& effects) {
    call->id = id;
    maxSeenId_ = std::max(maxSeenId_, id);
    if (call->hangupWhenDialed) {
        call->hangupWhenDialed = false;
        effects.push_back([this, id] { engine_.Hangup(id); });
    }
}

// Com a trava: a feita com vídeo que acabou antes de confirmada com 488 ou 415 (e não foi desligada aqui): a mesma
// ligação segue, sem o id (como uma feita antes do MakeCall) e sem vídeo, o motor liga de novo só com a voz e o ouvinte
// é avisado da recusa. Sem aviso de fim e sem Recentes da primeira tentativa. true se discou de novo; false: a
// ligação acaba como sempre (inclusive a nova, que não tem mais o videoDialed).
bool CallController::RedialAsVoice(const CallPtr& call, int sipCode, Effects& effects) {
    if (call->incoming || !call->videoDialed || call->activeSince != 0 || !IsVideoRefusalCode(sipCode)) return false;
    if (call->localHangup || call->ending || call->abandoned) return false;
    call->videoDialed = false;
    call->id = kNoId;
    call->phase = Call::Phase::Dialing;
    call->video = CallVideo();
    publications_.push_back([this] { listener_.OnVideoRefused(); });
    effects.push_back([this, call] {
        Deliver();
        const int id = engine_.MakeCall(call->number, false);
        Act([&](Effects& more) { OnDialed(call, id, more); });
    });
    return true;
}

// Com a trava: a recebida call recebe ocupado (486); o fim dela chega pelo motor.
void CallController::RejectCall(const CallPtr& call, Effects& effects) {
    if (call == autoCall_) CancelAutoAnswer();
    call->rejected = true;
    call->ending = true;
    const int id = call->id;
    effects.push_back([this, id] { engine_.Reject(id); });
}

// Com a trava: desliga call. A recebida que toca é recusada; a feita sem id é desligada quando o id chegar. A linha da
// sala: o motor desliga todos os convidados (o Hangup do id dela), que saem daqui (o fim deles não dá aviso), também o
// que o RoomAdd ainda chama.
void CallController::HangupCall(const CallPtr& call, Effects& effects) {
    if (call->incoming && call->phase == Call::Phase::Ringing) {
        RejectCall(call, effects);
        return;
    }
    call->localHangup = true;
    call->ending = true;
    if (call->room) {
        for (const CallPtr& guest : call->room->guests) guest->localHangup = true;
        if (pendingGuest_) pendingGuest_->localHangup = true;
    }
    const int id = call->id;
    if (id != kNoId) {
        effects.push_back([this, id] { engine_.Hangup(id); });
    } else {
        call->hangupWhenDialed = true;
    }
}

// Com a trava: o Desligar da conferência (o da tela, ou o Hangup com o id de qualquer uma): as que ainda não
// estão saindo saem, e nenhuma volta sozinha.
void CallController::HangupConference(Effects& effects) {
    std::vector<CallPtr> members;
    for (const CallPtr& call : calls_) {
        if (!call->ending) members.push_back(call);
    }
    if (members.empty()) return;
    for (const CallPtr& member : members) HangupCall(member, effects);
    Publish();
}

// Com a trava: o Alternar, de from (a ativa) para to (a outra), só com as duas em andamento. O motor troca
// (Activate: a ativa vai para a espera e a outra é retomada).
void CallController::SwapCalls(const CallPtr& from, const CallPtr& to, Effects& effects) {
    if (from->ending || from->phase != Call::Phase::Active || to->phase != Call::Phase::Active) return;
    from->held = true;
    to->held = false;
    active_ = to;
    Publish();
    const int id = to->id;
    effects.push_back([this, id] { engine_.Activate(id); });
}

// Com a trava: a ativa acabou (e não estava em espera): a outra, a ativa agora, se está em andamento, volta
// sozinha (o motor a retoma). Nada depois de Sair, nem com ela tocando ou saindo.
void CallController::ResumeNext(Effects& effects) {
    const CallPtr next = active_;
    if (!next || loggedOut_ || next->phase != Call::Phase::Active || next->ending) return;
    next->held = false;
    const int id = next->id;
    effects.push_back([this, id] { engine_.Activate(id); });
}

// Com a trava: a outra da conferência que acabou (a ativa agora) segue como uma ligação normal: o motor já a
// deixa com o som (nada de Activate). Não se ela também está saindo (Desligar), nem depois de Sair.
void CallController::StayAfterConference() {
    const CallPtr next = active_;
    if (!next || loggedOut_ || next->phase != Call::Phase::Active || next->ending) return;
    next->held = false;
}

// Com a trava: o Separar das duas da conferência: ela acaba, last (a última que entrou) vai para a espera e
// first fica a ativa, em cima. O motor desfaz as ligações entre as duas e põe last em espera (Split).
void CallController::Separate(const CallPtr& first, const CallPtr& last, Effects& effects) {
    conference_ = false;
    conferenceSince_ = 0;
    active_ = first;
    first->held = false;
    last->held = true;
    Publish();
    const int firstId = first->id;
    const int lastId = last->id;
    effects.push_back([this, firstId, lastId] { engine_.Split(firstId, lastId); });
}

// Com a trava: as duas da conferência, na ordem em que entraram (first e last), com as duas de pé; false
// fora da conferência ou com uma delas saindo.
bool CallController::Members(CallPtr& first, CallPtr& last) const {
    if (!conference_ || calls_.size() != 2) return false;
    if (calls_[0]->ending || calls_[1]->ending) return false;
    first = calls_[0];
    last = calls_[1];
    return true;
}

// Com a trava: call acabou; se era da consulta, ela acaba aí (o cliente volta pela volta sozinha do End, e o
// colega que fica é uma ligação normal). true se call era o colega: o aviso de fim dele leva o nome ou o
// número na frente. O colega que acaba com o Concluir esperando o resultado leva o pedido do cliente junto:
// o motor recusa o REFER sem o colega, o resultado (OnTransfer) nunca chega, e o cliente pode ser
// transferido de novo.
bool CallController::LeaveConsult(const CallPtr& call) {
    if (!client_ || (call != client_ && call != colleague_)) return false;
    const bool wasColleague = call == colleague_;
    if (wasColleague && client_->transferPending == TransferKind::Attended) {
        client_->transferPending = TransferKind::None;
    }
    client_ = nullptr;
    colleague_ = nullptr;
    return wasColleague;
}

// Com a trava: uma ligação da conferência acabou (do outro lado, desligada aqui ou com Sair): a conferência
// acaba aí. true se havia conferência.
bool CallController::LeaveConference() {
    if (!conference_) return false;
    conference_ = false;
    conferenceSince_ = 0;
    return true;
}

// Com a trava: a ligação call acabou com o código sipCode: Recentes, o aviso de perdida e o aviso de fim.
// quiet (Sair): sem avisos. Se era a ativa, a outra (se há) passa a ser, e volta sozinha (ResumeNext). A
// outra que cai do outro lado, já em andamento e com a ativa continuando, deixa o aviso "<nome ou número>
// desligou", como qualquer uma das duas da conferência. Com ela, a consulta (LeaveConsult) e a
// conferência (LeaveConference) acabam; a outra da conferência fica como uma ligação normal
// (StayAfterConference).
void CallController::End(const CallPtr& call, int sipCode, Effects& effects, bool quiet) {
    if (call == autoCall_) CancelAutoAnswer();
    const bool wasActive = call == active_;
    const bool colleague = LeaveConsult(call);
    const bool fromConference = LeaveConference();
    calls_.erase(std::remove(calls_.begin(), calls_.end(), call), calls_.end());
    if (wasActive) active_ = calls_.empty() ? nullptr : calls_.front();
    const bool received = call->activeSince > 0;
    const int64_t durationMs = received ? clock_.NowMs() - call->activeSince : 0;
    Recent::Kind kind;
    if (call->incoming) {
        kind = received ? Recent::Incoming : Recent::Missed;
        // A perdida que a pessoa não viu (quem ligou desistiu) ganha o aviso.
        const bool unseen = !call->answered && !call->rejected;
        if (!received && unseen && !quiet) {
            const std::string text = MissedText(call->number, call->name, call->contact);
            publications_.push_back([this, text] { listener_.OnMissed(text); });
        }
    } else {
        kind = Recent::Outgoing;
        // O aviso é só da feita que não completou: o código de uma desligada aqui é a resposta daqui, e uma
        // atendida que caiu (ex.: 408 depois de uma troca de rede) completou.
        if (!call->localHangup && !quiet && !received) {
            const std::string message = WideToUtf8(CallEndMessage(sipCode));
            // O colega da consulta que não atendeu: "<nome ou número>: <motivo>" (o cliente já volta, abaixo).
            if (!message.empty()) ShowEndMessage(colleague ? call->Label() + ": " + message : message);
        }
    }
    const bool othersStay =
        std::any_of(calls_.begin(), calls_.end(), [](const CallPtr& c) { return !c->ending; });
    if ((!wasActive || fromConference) && received && !call->localHangup && !quiet && othersStay) {
        ShowEndMessage(call->Label() + " desligou");
    }
    if (muted_ && calls_.empty()) {
        muted_ = false;
        effects.push_back([this] { engine_.SetMute(false); });
    }
    Record(MakeRecent(call->number, call->name, kind, call->startMs, durationMs));
    if (fromConference) {
        StayAfterConference();
    } else if (wasActive && !call->held) {
        ResumeNext(effects);
    }
}

// Com a trava: uma perdida que a pessoa não viu (ocupado): Recentes e o aviso.
void CallController::RecordMissed(const Recent& recent, const std::optional<std::string>& contact) {
    Record(recent);
    const std::string text = MissedText(recent.number, recent.name, contact);
    publications_.push_back([this, text] { listener_.OnMissed(text); });
}

// Com a trava.
void CallController::Record(const Recent& recent) {
    publications_.push_back([this, recent] { listener_.OnRecent(recent); });
}

// Com a trava: text por 2 s.
void CallController::ShowEndMessage(const std::string& text) {
    if (endTimer_ != 0) scheduler_.Cancel(endTimer_);
    const int token = ++endToken_;
    endMessage_ = text;
    Publish();
    endTimer_ = scheduler_.Schedule(kEndMessageMs, [this, token] {
        Act([this, token](Effects&) {
            if (endToken_ != token) return;
            endTimer_ = 0;
            endMessage_.clear();
            Publish();
        });
    });
}

// Com a trava.
void CallController::ClearEndMessage() {
    if (endTimer_ != 0) scheduler_.Cancel(endTimer_);
    endTimer_ = 0;
    ++endToken_;
    endMessage_.clear();
    Publish();
}

// Com a trava: a pessoa (ou o Atender automático) atende a recebida ringing, que toca; a outra ligação, se
// há, vai para a espera (o motor a põe no Answer).
void CallController::AnswerRinging(const CallPtr& ringing, Effects& effects, bool video) {
    if (ringing == autoCall_) CancelAutoAnswer();
    ringing->answered = true;
    ringing->phase = Call::Phase::Connecting;
    const CallPtr other = OtherThan(ringing);
    const CallPtr activeBefore = active_;
    const bool otherHeldBefore = other && other->held;
    active_ = ringing;
    if (other) other->held = true;   // o motor a põe em espera no Answer
    const int id = ringing->id;
    effects.push_back([this, id, video, ringing, other, activeBefore, otherHeldBefore] {
        if (engine_.Answer(id, video)) return;
        UndoAnswer(ringing, other, activeBefore, otherHeldBefore);
    });
    Publish();
}

// O motor não atendeu (nenhum microfone abriu): nada foi ao ar e ele não pôs a outra em espera (o Answer só a põe
// depois de atender). A ligação volta a tocar, a ativa e a espera da outra voltam ao que eram, e a pessoa vê a
// recebida de novo (para recusar, ou atender outra vez com o microfone de volta).
void CallController::UndoAnswer(const CallPtr& ringing, const CallPtr& other, const CallPtr& activeBefore,
                                bool otherHeldBefore) {
    Act([&](Effects&) {
        const auto present = [this](const CallPtr& call) {
            return call && std::find(calls_.begin(), calls_.end(), call) != calls_.end();
        };
        // Um evento do motor que chegou no meio (a outra parte desistiu) já mudou a ligação: nada a desfazer.
        if (!present(ringing) || ringing->ending || !ringing->answered || ringing->phase != Call::Phase::Connecting) {
            return;
        }
        ringing->answered = false;
        ringing->phase = Call::Phase::Ringing;
        if (active_ == ringing) active_ = present(activeBefore) ? activeBefore : nullptr;
        if (present(other)) other->held = otherHeldBefore;
        Publish();
    });
}

// Com a trava: o Atender automático da recebida call, que chegou sem outra ligação: daqui a autoAnswerMs_, se
// ela ainda toca sozinha. Cada cancelamento muda o autoToken_: uma tarefa que o Cancel não alcançou não atende.
void CallController::StartAutoAnswer(const CallPtr& call) {
    CancelAutoAnswer();
    const int token = autoToken_;
    autoCall_ = call;
    autoTimer_ = scheduler_.Schedule(autoAnswerMs_, [this, token] {
        Act([this, token](Effects& effects) {
            if (autoToken_ != token) return;
            const CallPtr call = autoCall_;
            autoTimer_ = 0;
            autoCall_ = nullptr;
            if (loggedOut_ || doNotDisturb_ || !autoAnswer_ || !call || call != RingingCall() || OtherThan(call)) {
                return;
            }
            AnswerRinging(call, effects);
        });
    });
}

// Com a trava: o Atender automático agendado (se há) não atende mais.
void CallController::CancelAutoAnswer() {
    if (autoTimer_ != 0) scheduler_.Cancel(autoTimer_);
    autoTimer_ = 0;
    autoCall_ = nullptr;
    ++autoToken_;
}

// Com a trava: sem ligação, os callbacks do WhenIdle saem como uma publicação, depois das que já estão na
// fila (uma entrega por vez: idleQueued_).
void CallController::QueueIdleCallbacks() {
    if (!calls_.empty() || idleCallbacks_.empty() || idleQueued_) return;
    idleQueued_ = true;
    publications_.push_back([this] { RunIdleCallbacks(); });
}

// Sem a trava (uma publicação): os callbacks do WhenIdle, um por vez, na ordem, cada um só sem ligação.
// Um que liga deixa os seguintes na fila, até o fim dessa ligação (o Act os põe de novo nas publicações).
void CallController::RunIdleCallbacks() {
    for (;;) {
        std::function<void()> next;
        {
            std::lock_guard<std::mutex> lock(mutex_);
            if (!calls_.empty() || idleCallbacks_.empty()) {
                idleQueued_ = false;
                return;
            }
            next = std::move(idleCallbacks_.front());
            idleCallbacks_.pop_front();
        }
        try {
            next();
        } catch (...) {
            // Os que ficaram saem na próxima vez sem ligação (o fim de uma, ou outro WhenIdle sem ligação).
            std::lock_guard<std::mutex> lock(mutex_);
            idleQueued_ = false;
            throw;
        }
    }
}

// Com a trava: o estado de agora e o toque vão à fila das publicações, se mudaram: a ligação da tela e,
// com duas, a outra, a consulta e a conferência (só com as duas de pé: com uma saindo, a tela já mostra a
// outra sozinha), e a sala, com a linha dela de pé e fora da saída.
void CallController::Publish() {
    CallSnapshot snapshot;
    const CallPtr main = Shown();
    if (main) {
        snapshot.top = ViewOf(*main);
        const CallPtr other = OtherThan(main);
        if (other) {
            snapshot.second = ViewOf(*other);
            snapshot.secondKind = other->phase == Call::Phase::Ringing ? CallSnapshot::Ringing : CallSnapshot::Held;
            if (conference_) {
                snapshot.conference = true;
                snapshot.conferenceSinceMs = conferenceSince_;
            }
        }
        if (client_ && !client_->ending && !colleague_->ending) {
            snapshot.consulting = true;
            snapshot.colleagueActive = colleague_ == active_;
        }
        snapshot.muted = muted_;
    }
    const CallPtr line = RoomLine();
    if (line && !line->ending) snapshot.room = RoomViewOf(*line);
    snapshot.endMessage = endMessage_;
    if (snapshot != published_) {
        published_ = snapshot;
        publications_.push_back([this, snapshot] { listener_.OnSnapshot(snapshot); });
    }
    RingKind ring = RingKind::Stop;
    const CallPtr ringing = RingingCall();
    if (ringing) ring = OtherThan(ringing) ? RingKind::Waiting : RingKind::Full;
    if (ring != ring_) {
        ring_ = ring;
        publications_.push_back([this, ring] { listener_.OnRing(ring); });
    }
}

// Com a trava: a ligação da tela: a ativa, ou a outra enquanto a ativa sai (nullptr: nenhuma).
CallController::CallPtr CallController::Shown() const {
    if (active_ && !active_->ending) return active_;
    for (const CallPtr& call : calls_) {
        if (!call->ending) return call;
    }
    return nullptr;
}

// Com a trava: a ativa, se está em andamento (os dois lados atenderam) e não está saindo.
CallController::CallPtr CallController::Talking() const {
    if (active_ && active_->phase == Call::Phase::Active && !active_->ending) return active_;
    return nullptr;
}

// Com a trava: a outra ligação que não call (nullptr: não há, ou ela está saindo).
CallController::CallPtr CallController::OtherThan(const CallPtr& call) const {
    for (const CallPtr& other : calls_) {
        if (other != call && !other->ending) return other;
    }
    return nullptr;
}

// Com a trava: a recebida que toca (só uma toca por vez).
CallController::CallPtr CallController::RingingCall() const {
    for (const CallPtr& call : calls_) {
        if (call->incoming && call->phase == Call::Phase::Ringing && !call->ending) return call;
    }
    return nullptr;
}

CallView CallController::ViewOf(const Call& call) const {
    CallView view;
    view.id = call.id;
    view.number = call.number;
    view.name = call.DisplayName();
    view.incoming = call.incoming;
    switch (call.phase) {
        case Call::Phase::Ringing:
            view.phase = CallView::Ringing;
            break;
        case Call::Phase::Dialing:
            view.phase = CallView::Dialing;
            break;
        case Call::Phase::Connecting:
        case Call::Phase::Active:
            view.phase = CallView::Active;
            break;
    }
    view.activeSinceMs = call.activeSince;
    view.held = call.held;
    view.video = call.video;
    return view;
}

// A sala de vídeo em grupo (ver o CallController.h): os comandos, o OnRoom do motor e as regras dela, juntos aqui. Os
// ganchos nos métodos de sempre (o OwnerOf, o OnCallState, o OnCallVideo, o HangupCall, o Publish, o OnLogout e os
// comandos que não valem com a sala) chamam estas.

bool CallController::RoomAdd(const std::string& raw) {
    if (IsBlank(raw)) return false;
    if (registered_ && !registered_()) {
        Act([this](Effects&) { ShowEndMessage(NoConnectionText()); });
        return false;
    }
    const std::string number = Normalize(raw);
    if (number.empty()) return false;
    std::optional<std::string> contact;
    if (!loggedOut_) contact = contacts_.NameFor(number);   // sem a trava: pode ler o disco
    bool asked = false;
    Act([&](Effects& effects) {
        // Um convidado pendente por vez: é ele quem adota o primeiro id desconhecido de um OnRoom.
        if (loggedOut_ || pendingGuest_ || !RoomCanGrow()) return;
        const auto guest = std::make_shared<Call>(false, number, std::string(), clock_.NowMs(), contact);
        pendingGuest_ = guest;
        // Depois da trava: o motor liga, e o OnRoom que traz o convidado (e até os eventos da ligação dele) pode chegar
        // antes de o RoomAdd voltar.
        effects.push_back([this, guest, number] {
            const int id = engine_.RoomAdd(number);
            Act([&](Effects& more) { OnRoomAdded(guest, id, more); });
        });
        asked = true;
    });
    return asked;
}

bool CallController::RoomAddContact(const std::string& number) {
    const std::string dialed = ContactNumber(number);
    return !dialed.empty() && RoomAdd(dialed);
}

void CallController::RoomRemove(int callId) {
    Act([&](Effects& effects) {
        const CallPtr guest = GuestOf(callId);
        if (!guest || guest->localHangup) return;
        guest->localHangup = true;
        guest->ending = true;   // o fim dele foi pedido: se a sala o devolve como uma linha, ele já está saindo
        effects.push_back([this, callId] { engine_.Hangup(callId); });
    });
}

void CallController::RoomEnd() {
    Act([this](Effects& effects) {
        const CallPtr line = RoomLine();
        if (!line || line->ending) return;
        HangupCall(line, effects);
        Publish();
    });
}

void CallController::RoomReturn() {
    Act([this](Effects& effects) {
        const CallPtr line = RoomLine();
        // Com a sala fora: em espera aqui (a ligação de fora), ou ainda fora no motor (o out do último OnRoom).
        if (!line || line->ending || !(line->held || line->room->out)) return;
        const CallPtr outside = OtherThan(line);
        // A feita de fora que ainda chama não vai para a espera (o motor a ligaria depois, sem o som): ela sai, como no
        // Desligar dela (o Recente de uma feita que não completou, sem aviso), e a sala volta.
        const bool dialing = outside && !outside->incoming && outside->phase == Call::Phase::Dialing;
        if (outside && !dialing) {
            SwapCalls(outside, line, effects);
            return;
        }
        if (dialing) HangupCall(outside, effects);
        line->held = false;
        active_ = line;
        Publish();
        const int id = line->id;
        effects.push_back([this, id] { engine_.Activate(id); });
    });
}

void CallController::OnRoom(const RoomInfo& room) {
    Act([&](Effects& effects) {
        // Antes de olhar o loggedOut_, como no OnIncomingCall: os ids da sala e dos convidados ficam lembrados.
        maxSeenId_ = std::max(maxSeenId_, room.id);
        for (const RoomMember& member : room.members) maxSeenId_ = std::max(maxSeenId_, member.callId);
        if (loggedOut_ || room.id == kNoId) return;
        CallPtr line = RoomLine();
        const bool born = !line;
        if (born) {
            if (room.ended) return;   // o fim de uma sala que não nasceu aqui
            line = BearRoom(room);
            if (!line) return;
        } else if (line->id != room.id) {
            return;
        }
        // Os estados, as imagens e os quadros; o convidado pendente entra com o id dele.
        for (const RoomMember& member : room.members) {
            CallPtr guest = GuestOf(member.callId);
            if (!guest) guest = TakePending(*line, member.callId);
            if (guest) guest->member = member;
        }
        const bool wasOut = line->room->out;
        line->room->out = room.out;
        line->room->full = room.full;
        if (room.ended) {
            EndRoom(line, room, effects);
            Publish();
            PublishRoomEvent(RoomEvent::Ended, 0);
            return;
        }
        Publish();
        if (born) PublishRoomEvent(RoomEvent::Started, 0);
        if (room.out != wasOut) PublishRoomEvent(room.out ? RoomEvent::Out : RoomEvent::Back, 0);
    });
}

// Com a trava: o RoomAdd do convidado guest voltou com id (-1: não ligou), como o OnDialed. Sem um OnRoom que o tenha
// trazido, ele adota o id e espera o OnRoom com ele; o id do RoomAdd vale mais que o tomado de um OnRoom antes dele (o
// de outra ligação, que então sai). O -1 dá o Recente de uma feita e o Failed com 0, sem aviso.
void CallController::OnRoomAdded(const CallPtr& guest, int id, Effects& effects) {
    const bool pending = guest == pendingGuest_;
    if (!pending && GuestOf(guest->id) != guest) {
        // Ele já acabou: a conta saiu, ou o fim dele chegou antes de o RoomAdd voltar. Se o id tomado não é o do
        // RoomAdd, a ligação do motor ficou sem dono: sai também.
        if (id > 0 && (guest->abandoned || guest->id != id)) effects.push_back([this, id] { engine_.Hangup(id); });
        return;
    }
    if (id <= 0) {
        if (pending) {
            pendingGuest_ = nullptr;
        } else {
            std::vector<CallPtr>& guests = RoomLine()->room->guests;
            guests.erase(std::remove(guests.begin(), guests.end(), guest), guests.end());
        }
        Record(GuestRecent(*guest));
        Publish();
        PublishRoomEvent(RoomEvent::Failed, 0);
        return;
    }
    if (guest->id != kNoId && guest->id != id) {
        const int other = guest->id;
        effects.push_back([this, other] { engine_.Hangup(other); });
    }
    guest->id = id;
    maxSeenId_ = std::max(maxSeenId_, id);
    Publish();
}

// Com a trava: o RoomAdd pode chamar o motor. Sem sala, a ligação de agora é a única, em andamento, fora da espera e da
// saída, sem consulta, conferência ou transferência esperando o resultado, e com o vídeo ativo; com sala, a linha dela
// está em cima, fora da espera, com você na sala também para o motor (sem o out do último OnRoom: fora dela, o motor dá
// -1, e o convidado entraria nos Recentes sem ter tocado) e sem o full.
bool CallController::RoomCanGrow() const {
    if (const CallPtr line = RoomLine()) {
        return line == Shown() && !line->held && !line->room->out && !line->room->full;
    }
    if (calls_.size() != 1) return false;
    const CallPtr call = calls_.front();
    return call->phase == Call::Phase::Active && !call->held && !call->ending && !client_ && !conference_ &&
           call->transferPending == TransferKind::None && call->video.active;
}

// Com a trava: o nascimento da sala room. A linha cujo id está nos members vira a linha da sala, no mesmo lugar, com o
// mesmo active_ e a mesma espera, a fase ativa e o activeSince e o startMs dela, e o vídeo da sala ativo; o Call dela
// vai para dentro, como o primeiro convidado. nullptr: nenhuma linha está nos members.
CallController::CallPtr CallController::BearRoom(const RoomInfo& room) {
    const auto place = std::find_if(calls_.begin(), calls_.end(), [&room](const CallPtr& call) {
        return std::any_of(room.members.begin(), room.members.end(),
                           [&call](const RoomMember& member) { return member.callId == call->id; });
    });
    if (place == calls_.end()) return nullptr;
    const CallPtr first = *place;
    const auto line = std::make_shared<Call>(false, std::string(), std::string(), first->startMs, std::nullopt);
    line->id = room.id;
    line->phase = Call::Phase::Active;
    line->activeSince = first->activeSince;
    line->held = first->held;
    // O vídeo da sala está ativo com ela de pé, e o OnCallVideo do id dela só chega atrás deste OnRoom: o primeiro
    // estado com a sala já o mostra.
    line->video.active = true;
    line->room.emplace();
    line->room->guests.push_back(first);
    *place = line;
    if (active_ == first) active_ = line;
    return line;
}

// Com a trava: o convidado pendente entra na sala de line com o id de um convidado do OnRoom, se o id é o dele (o
// RoomAdd já voltou) ou, sem id ainda, se é o primeiro desconhecido (como a feita adota o id do primeiro evento de uma
// ligação nova). nullptr: nenhum pendente, ou o id não é dele.
CallController::CallPtr CallController::TakePending(Call& line, int id) {
    if (!pendingGuest_ || (pendingGuest_->id != kNoId && pendingGuest_->id != id)) return nullptr;
    const CallPtr guest = pendingGuest_;
    pendingGuest_ = nullptr;
    guest->id = id;
    line.room->guests.push_back(guest);
    return guest;
}

// Com a trava: o OnRoom com o ended. Quem ficou volta a ser a linha, no lugar da sala, com a espera dela e a fase pelo
// activeSince dele (os convidados que nunca atenderam são feitas: a ligação de onde a sala nasceu já tinha atendido); o
// motor o deixa a ativa só se a sala era a ativa. Sem ninguém, a linha da sala sai (EndRoomLine).
void CallController::EndRoom(const CallPtr& line, const RoomInfo& room, Effects& effects) {
    const CallPtr stayed = room.members.size() == 1 ? GuestOf(room.members.front().callId) : nullptr;
    if (!stayed) {
        EndRoomLine(line, effects);
        return;
    }
    stayed->held = line->held;
    stayed->phase = stayed->activeSince > 0 ? Call::Phase::Active : Call::Phase::Dialing;
    std::replace(calls_.begin(), calls_.end(), line, stayed);
    if (active_ == line) active_ = stayed;
    // A sala encerrada daqui (RoomEnd) que o motor acabou sozinho antes do Hangup do id dela: esse Hangup não a acha
    // mais, e quem ficou seguiria de pé. Ele sai pelo id dele.
    if (line->ending && !stayed->ending) HangupCall(stayed, effects);
}

// Com a trava: a linha da sala sai (o fim da sala sem ninguém, ou o Sair), sem Recente próprio e sem o aviso
// "desligou": o rótulo dela é vazio, e os Recentes são dos convidados. Se ela era a ativa, a outra (se há) passa a ser,
// e volta sozinha (ResumeNext). O mudo sai com a última, como no End.
void CallController::EndRoomLine(const CallPtr& line, Effects& effects) {
    const bool wasActive = line == active_;
    calls_.erase(std::remove(calls_.begin(), calls_.end(), line), calls_.end());
    if (wasActive) active_ = calls_.empty() ? nullptr : calls_.front();
    if (muted_ && calls_.empty()) {
        muted_ = false;
        effects.push_back([this] { engine_.SetMute(false); });
    }
    if (wasActive && !line->held) ResumeNext(effects);
}

// Com a trava: um evento da ligação do convidado guest: o Confirmed (a primeira vez) põe o activeSince e dá o Entered;
// o Disconnected é o fim dele (EndGuest).
void CallController::OnGuestState(const CallPtr& guest, CallState state, int sipCode) {
    if (state == CallState::Confirmed && guest->activeSince == 0) {
        guest->activeSince = clock_.NowMs();
        guest->phase = Call::Phase::Active;
        PublishRoomEvent(RoomEvent::Entered, AnsweredGuests());
    } else if (state == CallState::Disconnected) {
        EndGuest(guest, sipCode);
    }
}

// Com a trava: o convidado guest acabou com o código sipCode e sai da sala, com os Recentes dele. O que nunca atendeu e
// não foi tirado daqui mostra "<nome ou número>: <motivo>" por 2 s, como o colega da consulta (se o núcleo tem um
// motivo para o código), e dá o Failed com o código; os outros dão o Left.
void CallController::EndGuest(const CallPtr& guest, int sipCode) {
    std::vector<CallPtr>& guests = RoomLine()->room->guests;
    guests.erase(std::remove(guests.begin(), guests.end(), guest), guests.end());
    const bool failed = guest->activeSince == 0 && !guest->localHangup;
    if (failed) {
        const std::string message = WideToUtf8(CallEndMessage(sipCode));
        if (!message.empty()) ShowEndMessage(guest->Label() + ": " + message);
    }
    Record(GuestRecent(*guest));
    Publish();
    if (failed) {
        PublishRoomEvent(RoomEvent::Failed, sipCode);
    } else {
        PublishRoomEvent(RoomEvent::Left, AnsweredGuests());
    }
}

// Com a trava: o Recente do convidado guest no fim dele: a feita, ou a recebida de onde a sala nasceu, com a duração
// desde que os dois lados atenderam (0 sem isso).
Recent CallController::GuestRecent(const Call& guest) {
    const int64_t durationMs = guest.activeSince > 0 ? clock_.NowMs() - guest.activeSince : 0;
    return MakeRecent(guest.number, guest.name, guest.incoming ? Recent::Incoming : Recent::Outgoing, guest.startMs,
                      durationMs);
}

// Com a trava: os convidados que atenderam e seguem na sala (o value do Entered e do Left).
int CallController::AnsweredGuests() const {
    const CallPtr line = RoomLine();
    if (!line) return 0;
    return static_cast<int>(std::count_if(line->room->guests.begin(), line->room->guests.end(),
                                          [](const CallPtr& guest) { return guest->activeSince > 0; }));
}

// Com a trava: um aviso da sala vai à fila das publicações.
void CallController::PublishRoomEvent(RoomEvent event, int value) {
    publications_.push_back([this, event, value] { listener_.OnRoomEvent(event, value); });
}

// Com a trava: a linha da sala (nullptr: sem sala).
CallController::CallPtr CallController::RoomLine() const {
    for (const CallPtr& call : calls_) {
        if (call->room) return call;
    }
    return nullptr;
}

// Com a trava: o convidado da sala com o id (nullptr: nenhum).
CallController::CallPtr CallController::GuestOf(int callId) const {
    const CallPtr line = RoomLine();
    if (!line || callId == kNoId) return nullptr;
    for (const CallPtr& guest : line->room->guests) {
        if (guest->id == callId) return guest;
    }
    return nullptr;
}

// Com a trava: a sala da linha dela, para a tela: cada convidado com o número, o nome do contato (senão o da central) e
// o estado, a imagem e o quadro do último OnRoom.
RoomView CallController::RoomViewOf(const Call& line) const {
    RoomView view;
    view.id = line.id;
    for (const CallPtr& guest : line.room->guests) {
        RoomMemberView member;
        member.id = guest->id;
        member.number = guest->number;
        member.name = guest->DisplayName();
        member.state = guest->member.state;
        member.image = guest->member.image;
        member.tile = guest->member.tile;
        view.members.push_back(member);
    }
    view.out = line.room->out;
    view.full = line.room->full;
    return view;
}

}  // namespace starsonic
