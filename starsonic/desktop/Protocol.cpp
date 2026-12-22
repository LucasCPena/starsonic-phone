#include "Protocol.h"

#include <cstdint>

#include "Reunioes.h"   // as conferencias do codigo, do passe e do id de um pedido
#include "Chat.h"   // 0.2.0: as conferencias da chave, da empresa e do id de um arquivo do chat
#include "Text.h"   // WideToUtf8: os nomes da planilha (SheetContact)
#include "nlohmann/json.hpp"

namespace starsonic {

namespace {

using Json = nlohmann::json;
using Out = nlohmann::ordered_json;   // as chaves saem na ordem do docs/ponte-windows.md

struct Name {
    CommandKind kind;
    const char* name;
};

const Name kNames[] = {
    {CommandKind::Ready, "ready"},
    {CommandKind::Login, "login"},
    {CommandKind::SelectAccount, "selectAccount"},
    {CommandKind::RemoveAccount, "removeAccount"},
    {CommandKind::Dial, "dial"},
    {CommandKind::Answer, "answer"},
    {CommandKind::Reject, "reject"},
    {CommandKind::Hangup, "hangup"},
    {CommandKind::Hold, "hold"},
    {CommandKind::Mute, "mute"},
    {CommandKind::Dtmf, "dtmf"},
    {CommandKind::Transfer, "transfer"},
    {CommandKind::Consult, "consult"},
    {CommandKind::CompleteTransfer, "completeTransfer"},
    {CommandKind::CancelConsult, "cancelConsult"},
    {CommandKind::Swap, "swap"},
    {CommandKind::Join, "join"},
    {CommandKind::Split, "split"},
    {CommandKind::SetDnd, "setDnd"},
    {CommandKind::SetAutoAnswer, "setAutoAnswer"},
    {CommandKind::SaveContact, "saveContact"},
    {CommandKind::RemoveContact, "removeContact"},
    {CommandKind::SetAudio, "setAudio"},
    {CommandKind::SetSetting, "setSetting"},
    {CommandKind::OpenExternal, "openExternal"},
    {CommandKind::SendDiagnostics, "sendDiagnostics"},
    {CommandKind::Minimize, "minimize"},
    {CommandKind::CloseToTray, "closeToTray"},
    {CommandKind::Quit, "quit"},
    {CommandKind::ViewRecents, "viewRecents"},
    {CommandKind::UpdateNow, "updateNow"},
    {CommandKind::UpdateLater, "updateLater"},
    {CommandKind::CancelLogin, "cancelLogin"},
    {CommandKind::Resize, "resize"},
    {CommandKind::SaveShortcut, "saveShortcut"},
    {CommandKind::RemoveShortcut, "removeShortcut"},
    {CommandKind::UseShortcut, "useShortcut"},
    {CommandKind::AdminLogin, "adminLogin"},
    {CommandKind::AdminLogout, "adminLogout"},
    {CommandKind::AdminSet, "adminSet"},
    {CommandKind::ImportContacts, "importContacts"},
    {CommandKind::ExportContacts, "exportContacts"},
    {CommandKind::SetCompanyList, "setCompanyList"},
    {CommandKind::RefreshCompanyList, "refreshCompanyList"},
    {CommandKind::ContactsOpened, "contactsOpened"},
    {CommandKind::AllowContacts, "allowContacts"},
    {CommandKind::AudioRoute, "audioRoute"},
    {CommandKind::KeyTone, "keyTone"},
    {CommandKind::ChatKey, "chatKey"},
    {CommandKind::ChatLink, "chatLink"},
    {CommandKind::ChatUnlink, "chatUnlink"},
    {CommandKind::ChatNotify, "chatNotify"},
    {CommandKind::ChatBadge, "chatBadge"},
    {CommandKind::ChatDownload, "chatDownload"},
    {CommandKind::ChatClearNotices, "chatClearNotices"},
    {CommandKind::CompanyList, "companyList"},
    {CommandKind::LocationExplained, "locationExplained"},
    {CommandKind::LocationSettings, "locationSettings"},
    {CommandKind::SetVideo, "setVideo"},
    {CommandKind::CameraTest, "cameraTest"},
    {CommandKind::VideoViews, "videoViews"},
    {CommandKind::VideoWindow, "videoWindow"},
    {CommandKind::NoticeHeight, "noticeHeight"},
    {CommandKind::H264Retry, "h264Retry"},
    {CommandKind::Camera, "camera"},
    {CommandKind::RoomAdd, "salaAdicionar"},
    {CommandKind::RoomRemove, "salaTirar"},
    {CommandKind::RoomEnd, "salaEncerrar"},
    {CommandKind::RoomReturn, "salaVoltar"},
    {CommandKind::MeetingBrowser, "reuniaoNavegador"},
    {CommandKind::MeetingRequest, "reuniaoPedido"},
    {CommandKind::MeetingAnswer, "reuniaoResposta"},
    {CommandKind::MeetingShow, "reuniaoMostrar"},
    {CommandKind::MeetingLink, "reuniaoLink"},
    {CommandKind::VoiceOnly, "soVoz"},
};

// Os limites dos textos do chat (docs/ponte-windows.md, "Os comandos do chat"), em caracteres.
constexpr size_t kMaxChatTitle = 200;
constexpr size_t kMaxChatText = 500;
constexpr size_t kMaxChatFileName = 255;
// Os limites do nome e do assunto do pedido de uma reuniao, em caracteres.
constexpr size_t kMaxMeetingName = 120;
constexpr size_t kMaxMeetingSubject = 120;
// Os limites dos campos do video (0.3.0), em caracteres: o nome da camera (o do dispositivo do Windows) e as vistas
// (uma lista curta de nomes curtos: remoto, local, porteiro).
constexpr size_t kMaxCameraName = 200;
constexpr size_t kMaxVideoViews = 8;
constexpr size_t kMaxVideoViewName = 32;

// Quantos caracteres (pontos de codigo) tem o texto UTF-8 (o JSON lido ja e UTF-8 valido).
size_t CountCharacters(const std::string& utf8) {
    size_t count = 0;
    for (char ch : utf8) {
        if ((static_cast<unsigned char>(ch) & 0xC0) != 0x80) ++count;
    }
    return count;
}

bool CharactersBetween(const std::string& text, size_t least, size_t most) {
    const size_t count = CountCharacters(text);
    return count >= least && count <= most;
}

// O texto tem algum caractere de controle (U+0000 a U+001F, U+007F a U+009F)? O JSON lido ja e UTF-8 valido; o C1
// (U+0080 a U+009F) tem dois bytes, 0xC2 e depois 0x80 a 0x9F.
bool HasControlCharacter(const std::string& utf8) {
    for (size_t i = 0; i < utf8.size(); ++i) {
        const unsigned char ch = static_cast<unsigned char>(utf8[i]);
        if (ch < 0x20 || ch == 0x7F) return true;
        if (ch == 0xC2 && i + 1 < utf8.size()) {
            const unsigned char next = static_cast<unsigned char>(utf8[i + 1]);
            if (next >= 0x80 && next <= 0x9F) return true;
        }
    }
    return false;
}

// Le os campos de um comando, anotando o primeiro problema (um campo obrigatorio que falta ou um tipo errado).
class Fields {
public:
    explicit Fields(const Json& object) : object_(object) {}

    bool ok() const { return error_.empty(); }
    const std::string& error() const { return error_; }

    void Text(const char* key, std::string* out, bool required) {
        const Json* value = Find(key, required);
        if (!value) return;
        if (!value->is_string()) return Wrong(key, "texto");
        *out = value->get<std::string>();
    }
    void OptionalText(const char* key, std::optional<std::string>* out) {
        std::string text;
        if (!Find(key, false)) return;
        Text(key, &text, true);
        if (ok()) *out = text;
    }
    void Flag(const char* key, bool* out, bool required) {
        const Json* value = Find(key, required);
        if (!value) return;
        if (!value->is_boolean()) return Wrong(key, "booleano");
        *out = value->get<bool>();
    }
    void OptionalFlag(const char* key, std::optional<bool>* out, bool required) {
        bool flag = false;
        if (!Find(key, required)) return;
        Flag(key, &flag, true);
        if (ok()) *out = flag;
    }
    // Um inteiro de 0 a INT_MAX (sem fracao).
    void Count(const char* key, std::optional<int>* out) {
        const Json* value = Find(key, false);
        if (!value) return;
        if (!value->is_number_integer() || value->get<int64_t>() < 0 || value->get<int64_t>() > INT32_MAX) {
            return Wrong(key, "inteiro de 0 para cima");
        }
        *out = static_cast<int>(value->get<int64_t>());
    }
    // Um inteiro obrigatorio de 0 a most (sem fracao).
    void Whole(const char* key, int64_t most, int64_t* out) {
        const Json* value = Find(key, true);
        if (!value) return;
        // O JSON le um inteiro sem sinal como unsigned: acima do int64 ele nao cabe (e nao vira negativo aqui).
        const bool whole =
            value->is_number_unsigned()
                ? value->get<uint64_t>() <= static_cast<uint64_t>(most)
                : value->is_number_integer() && value->get<int64_t>() >= 0 && value->get<int64_t>() <= most;
        if (!whole) return Wrong(key, "inteiro de 0 para cima");
        *out = value->get<int64_t>();
    }
    // Uma lista de {endereco: texto, porta: inteiro} (a porta como veio, no intervalo de um int: a loja a confere).
    void Servers(const char* key, std::optional<std::vector<ServerView>>* out) {
        const Json* value = Find(key, false);
        if (!value) return;
        if (!value->is_array()) return Wrong(key, "lista");
        std::vector<ServerView> servers;
        for (const Json& item : *value) {
            if (!item.is_object()) return Wrong(key, "lista de {endereco, porta}");
            const auto address = item.find("endereco");
            const auto port = item.find("porta");
            if (address == item.end() || !address->is_string()) return Wrong(key, "lista com endereco (texto)");
            if (port == item.end() || !port->is_number_integer() || port->get<int64_t>() < INT32_MIN ||
                port->get<int64_t>() > INT32_MAX) {
                return Wrong(key, "lista com porta (inteiro)");
            }
            servers.push_back(ServerView{address->get<std::string>(), static_cast<int>(port->get<int64_t>())});
        }
        *out = servers;
    }
    // Uma lista de textos (obrigatoria se required).
    void TextList(const char* key, std::vector<std::string>* out, bool required) {
        const Json* value = Find(key, required);
        if (!value) return;
        if (!value->is_array()) return Wrong(key, "lista");
        std::vector<std::string> items;
        for (const Json& item : *value) {
            if (!item.is_string()) return Wrong(key, "lista de textos");
            items.push_back(item.get<std::string>());
        }
        *out = std::move(items);
    }
    void OptionalTextList(const char* key, std::optional<std::vector<std::string>>* out) {
        std::vector<std::string> items;
        if (!Find(key, false)) return;
        TextList(key, &items, true);
        if (ok()) *out = std::move(items);
    }
    void Fail(const std::string& message) {
        if (ok()) error_ = message;
    }
    // Um texto obrigatorio: se falta ou nao e texto, a recusa e a mesma, sem o valor.
    void RequiredText(const char* key, std::string* out, const char* reason) {
        if (!ok()) return;
        const auto found = object_.find(key);
        if (found == object_.end() || !found->is_string()) return Fail(reason);
        *out = found->get<std::string>();
    }
    // Um objeto opcional (o pedido de uma reuniao): nullptr se faltar; o que nao e objeto e recusado com o nome do
    // campo, sem o valor.
    const Json* OptionalObject(const char* key, const char* reason) {
        const Json* value = Find(key, false);
        if (!value) return nullptr;
        if (!value->is_object()) {
            Fail(reason);
            return nullptr;
        }
        return value;
    }

private:
    const Json* Find(const char* key, bool required) {
        if (!ok()) return nullptr;
        const auto found = object_.find(key);
        if (found == object_.end()) {
            if (required) error_ = std::string("falta o campo ") + key;
            return nullptr;
        }
        return &*found;
    }
    void Wrong(const char* key, const char* type) {
        if (ok()) error_ = std::string("o campo ") + key + " precisa ser " + type;
    }

    const Json& object_;
    std::string error_;
};

std::optional<Command> Refuse(std::string* error, const std::string& message) {
    if (error) *error = message;
    return std::nullopt;
}

const char* StatusName(AccountStatus status) {
    switch (status) {
        case AccountStatus::Connected:
            return "conectado";
        case AccountStatus::Connecting:
            return "conectando";
        case AccountStatus::NoConnection:
            return "sem_conexao";
        case AccountStatus::Error:
            break;
    }
    return "erro";
}

const char* KindName(Recent::Kind kind) {
    switch (kind) {
        case Recent::Outgoing:
            return "feita";
        case Recent::Incoming:
            return "recebida";
        case Recent::Missed:
            break;
    }
    return "perdida";
}

// A tecla do keyTone: uma so, de 0 a 9, * ou # (as do teclado; o + vai como 0, pela interface).
bool KeypadKey(const std::string& key) {
    return key.size() == 1 && ((key[0] >= '0' && key[0] <= '9') || key[0] == '*' || key[0] == '#');
}

const char* CompanyStatusName(CompanyListStatus status) {
    switch (status) {
        case CompanyListStatus::Reading:
            return "lendo";
        case CompanyListStatus::Ok:
            return "ok";
        case CompanyListStatus::Error:
            return "erro";
        case CompanyListStatus::None:
            break;
    }
    return "nenhuma";
}

const char* PhaseName(CallView::Phase phase) {
    switch (phase) {
        case CallView::Ringing:
            return "ringing";
        case CallView::Dialing:
            return "dialing";
        case CallView::Active:
            break;
    }
    return "active";
}

Out CallJson(const CallView& view) {
    Out out;
    out["id"] = view.id;
    out["number"] = view.number;
    out["name"] = view.name;
    out["incoming"] = view.incoming;
    out["phase"] = PhaseName(view.phase);
    out["activeSinceMs"] = view.activeSinceMs;
    out["held"] = view.held;
    out["video"] = Out{{"oferece", view.video.offered},
                       {"ativo", view.video.active},
                       {"imagem", view.video.remote},
                       {"camera", view.video.camera},
                       {"cedo", view.video.early},
                       {"porteiro", view.video.doorphone}};
    return out;
}

const char* MemberStateName(RoomMember::State state) {
    switch (state) {
        case RoomMember::State::In:
            return "naSala";
        case RoomMember::State::Held:
            return "emEspera";
        case RoomMember::State::Calling:
            break;
    }
    return "chamando";
}

// 0.4.0: a sala de video em grupo (o RoomView do controlador), com os nomes da ponte: cada convidado com o nome ja
// resolvido (como nos cartoes) e o quadro dele no mosaico de quem montou, de 0 a 1.
Out RoomJson(const RoomView& room) {
    Out members = Out::array();
    for (const RoomMemberView& member : room.members) {
        members.push_back(Out{{"id", member.id},
                              {"numero", member.number},
                              {"nome", member.name},
                              {"estado", MemberStateName(member.state)},
                              {"imagem", member.image},
                              {"quadro", Out{{"x", member.tile.x},
                                             {"y", member.tile.y},
                                             {"largura", member.tile.width},
                                             {"altura", member.tile.height}}}});
    }
    return Out{{"id", room.id}, {"fora", room.out}, {"cheia", room.full}, {"participantes", members}};
}

// O CallSnapshot com os nomes dos campos do C++ (menos a sala, 0.4.0, com os da ponte). Na conferencia o controlador
// deixa a segunda como Held (com held false): aqui ela sai como "active", e a interface olha o conference antes do
// secondKind. O endMessage vai como toast (DesktopApp), nao no estado.
Out SnapshotJson(const CallSnapshot& call) {
    if (!call.top) return Out();
    Out out;
    out["top"] = CallJson(*call.top);
    out["second"] = call.second ? CallJson(*call.second) : Out();
    const char* kind = "none";
    if (call.second) {
        if (call.secondKind == CallSnapshot::Ringing) {
            kind = "ringing";
        } else if (call.conference) {
            kind = "active";
        } else if (call.secondKind == CallSnapshot::Held) {
            kind = "held";
        }
    }
    out["secondKind"] = kind;
    out["muted"] = call.muted;
    out["conference"] = call.conference;
    out["conferenceSinceMs"] = call.conferenceSinceMs;
    out["consulting"] = call.consulting;
    out["colleagueActive"] = call.colleagueActive;
    out["sala"] = call.room ? RoomJson(*call.room) : Out();   // null sem sala, como o second
    return out;
}

Out AccountJson(const AccountView& account, bool current) {
    Out out;
    out["id"] = account.id;
    out["nome"] = account.name;
    out["ramal"] = account.ramal;
    out["servidor"] = account.server;
    out["protocolo"] = account.transport;
    if (current) {
        out["status"] = StatusName(account.status);
        out["texto"] = account.text;
        out["internet"] = account.internet;
    } else {
        out["emUso"] = account.inUse;
    }
    return out;
}

const char* H264StateName(H264State state) {
    switch (state) {
        case H264State::Downloading:
            return "baixando";
        case H264State::Installed:
            return "instalado";
        case H264State::Failed:
            return "falhou";
        case H264State::Off:
            break;
    }
    return "desligado";
}

// Fechada, a area do administrador mostra so o que a interface precisa para esconder os botoes (spec 9) e para a ajuda
// do puxar (puxa: sem o codigo, que so vai com a area aberta).
Out AdminJson(const AdminView& admin) {
    Out out{{"aberto", admin.open},
            {"naoPerturbe", admin.showDoNotDisturb},
            {"atenderAuto", admin.showAutoAnswer},
            {"blf", admin.blf},
            {"puxa", admin.picksUp}};
    if (!admin.open) return out;
    out["puxar"] = admin.pickup;
    out["codigoPuxar"] = admin.pickupCode;
    Out servers = Out::array();
    for (const ServerView& server : admin.servers) {
        servers.push_back(Out{{"endereco", server.address}, {"porta", server.port}});
    }
    out["servidores"] = servers;
    out["canal"] = admin.channel;
    out["videoH264"] = admin.videoH264;
    out["videoVp8"] = admin.videoVp8;
    out["videoVp9"] = admin.videoVp9;
    out["videoPrimeiro"] = CodecKey(admin.videoFirst);
    out["videoQualidade"] = QualityKey(admin.videoQuality);
    Out doorphones = Out::array();
    for (const std::string& doorphone : admin.doorphones) doorphones.push_back(doorphone);
    out["porteiros"] = doorphones;
    return out;
}

Out Options(const std::vector<AudioOption>& options) {
    Out out = Out::array();
    for (const AudioOption& option : options) out.push_back(Out{{"id", option.id}, {"nome", option.name}});
    return out;
}

std::string Dump(const Out& message) {
    // Um nome da central com bytes que nao sao UTF-8 vira U+FFFD em vez de impedir a mensagem.
    return message.dump(-1, ' ', false, Out::error_handler_t::replace);
}

}  // namespace

const char* CommandName(CommandKind kind) {
    for (const Name& name : kNames) {
        if (name.kind == kind) return name.name;
    }
    return "";
}

std::optional<Command> ParseCommand(const std::string& text, std::string* error) {
    const Json message = Json::parse(text, nullptr, /*allow_exceptions=*/false);
    if (message.is_discarded()) return Refuse(error, "nao e JSON");
    if (!message.is_object()) return Refuse(error, "nao e um objeto");
    const auto version = message.find("v");
    if (version == message.end() || !version->is_number_integer() || version->get<int64_t>() != kBridgeVersion) {
        return Refuse(error, "versao diferente de 1");
    }
    const auto name = message.find("cmd");
    if (name == message.end() || !name->is_string()) return Refuse(error, "sem cmd");
    const std::string cmd = name->get<std::string>();
    Command command;
    bool known = false;
    for (const Name& entry : kNames) {
        if (cmd == entry.name) {
            command.kind = entry.kind;
            known = true;
            break;
        }
    }
    if (!known) return Refuse(error, "comando desconhecido: " + cmd.substr(0, 40));

    Fields f(message);
    std::optional<std::string> firstCodec;   // adminSet: videoPrimeiro e videoQualidade, antes de conferidos
    std::optional<std::string> quality;
    switch (command.kind) {
        case CommandKind::Login:
            f.Text("servidor", &command.server, true);
            f.Text("protocolo", &command.transport, true);
            f.Text("ramal", &command.ramal, true);
            f.Text("senha", &command.password, true);
            f.Text("nome", &command.name, false);
            f.Text("contaId", &command.accountId, false);
            if (f.ok() && command.transport != "udp" && command.transport != "tcp") {
                f.Fail("o protocolo precisa ser udp ou tcp");
            }
            break;
        case CommandKind::SelectAccount:
        case CommandKind::RemoveAccount:
            f.Text("contaId", &command.accountId, true);
            break;
        case CommandKind::Dial:
        case CommandKind::Transfer:
        case CommandKind::Consult:
        case CommandKind::RoomAdd:   // 0.4.0: o salaAdicionar, como o dial (sem o video: a sala ja e de video)
            f.Text("numero", &command.number, true);
            f.Flag("contato", &command.contact, false);
            if (command.kind == CommandKind::Dial) f.Flag("video", &command.video, false);   // 0.3.0
            break;
        // 0.4.0: o salaTirar leva o id do convidado (o id da ligacao dele no motor, de 1 para cima).
        case CommandKind::RoomRemove: {
            int64_t id = 0;
            f.Whole("id", INT32_MAX, &id);
            if (f.ok() && id < 1) f.Fail("id invalido");
            command.callId = static_cast<int>(id);
            break;
        }
        case CommandKind::Hangup:
            f.Count("id", &command.callId);
            break;
        case CommandKind::Hold:
        case CommandKind::Mute:
            f.OptionalFlag("on", &command.on, false);
            break;
        case CommandKind::Dtmf:
            f.Text("digitos", &command.digits, true);
            break;
        case CommandKind::SetDnd:
            f.OptionalFlag("on", &command.on, true);
            break;
        case CommandKind::SetAutoAnswer:
            f.OptionalFlag("on", &command.on, true);
            f.Count("segundos", &command.seconds);
            break;
        case CommandKind::SaveContact:
            f.Text("id", &command.contactId, false);
            f.Text("nome", &command.name, true);
            f.Text("numero", &command.number, true);
            f.Text("observacao", &command.note, false);
            break;
        case CommandKind::RemoveContact:
            f.Text("id", &command.contactId, true);
            break;
        case CommandKind::SetAudio:
            f.OptionalText("microfone", &command.capture);
            f.OptionalText("altoFalante", &command.playback);
            f.OptionalText("toque", &command.ring);
            break;
        case CommandKind::SetSetting:
            f.Text("chave", &command.key, true);
            if (f.ok() && command.key != "iniciarComWindows" && command.key != "bipeFim" &&
                command.key != "bipeTecla") {
                f.Fail("chave desconhecida: " + command.key.substr(0, 40));
            }
            f.Flag("valor", &command.value, true);
            break;
        case CommandKind::KeyTone:
            // A tecla que nao serve fica fora do diagnostico (sao as teclas do numero que a pessoa digita).
            f.Text("tecla", &command.key, true);
            if (f.ok() && !KeypadKey(command.key)) f.Fail("a tecla precisa ser de 0 a 9, * ou #");
            break;
        case CommandKind::OpenExternal:
            f.Text("url", &command.url, true);
            break;
        case CommandKind::Resize:
            f.Text("borda", &command.edge, true);
            if (f.ok() && command.edge != "cima" && command.edge != "cima-esquerda" && command.edge != "cima-direita" &&
                command.edge != "baixo-direita") {
                f.Fail("borda desconhecida: " + command.edge.substr(0, 40));
            }
            break;
        case CommandKind::SaveShortcut:
            f.Text("id", &command.shortcutId, false);
            f.Text("nome", &command.name, true);
            f.Text("numero", &command.number, true);
            f.Text("acao", &command.action, true);
            f.Flag("blf", &command.blf, true);
            if (f.ok() && command.action != "ligar" && command.action != "transferir" && command.action != "consulta" &&
                command.action != "teclas") {
                f.Fail("acao desconhecida: " + command.action.substr(0, 40));
            }
            break;
        case CommandKind::RemoveShortcut:
        case CommandKind::UseShortcut:
            f.Text("id", &command.shortcutId, true);
            break;
        case CommandKind::AdminLogin:
            f.Text("senha", &command.password, true);
            break;
        case CommandKind::AdminSet:
            f.OptionalFlag("naoPerturbe", &command.admin.showDoNotDisturb, false);
            f.OptionalFlag("atenderAuto", &command.admin.showAutoAnswer, false);
            f.OptionalFlag("blf", &command.admin.blf, false);
            f.OptionalFlag("puxar", &command.admin.pickup, false);
            f.OptionalText("codigoPuxar", &command.admin.pickupCode);
            f.Servers("servidores", &command.admin.servers);
            f.OptionalText("canal", &command.admin.channel);
            f.OptionalFlag("videoH264", &command.admin.videoH264, false);
            f.OptionalFlag("videoVp8", &command.admin.videoVp8, false);
            f.OptionalFlag("videoVp9", &command.admin.videoVp9, false);
            f.OptionalText("videoPrimeiro", &firstCodec);
            f.OptionalText("videoQualidade", &quality);
            f.OptionalTextList("porteiros", &command.admin.doorphones);
            if (f.ok() && firstCodec) {
                const std::optional<VideoCodec> codec = ParseCodecKey(*firstCodec);
                if (codec) {
                    command.admin.videoFirst = codec;
                } else {
                    f.Fail("codec desconhecido: " + firstCodec->substr(0, 40));
                }
            }
            if (f.ok() && quality) {
                const std::optional<VideoQuality> parsed = ParseQualityKey(*quality);
                if (parsed) {
                    command.admin.videoQuality = parsed;
                } else {
                    f.Fail("qualidade desconhecida: " + quality->substr(0, 40));
                }
            }
            break;
        // 0.3.0: o video. O nome da camera nunca vai ao diagnostico (so o nome do campo, quando recusado).
        case CommandKind::SetVideo:
            f.OptionalText("camera", &command.cameraName);
            f.OptionalFlag("h264", &command.h264, false);
            if (f.ok() && command.cameraName && !CharactersBetween(*command.cameraName, 0, kMaxCameraName)) {
                f.Fail("camera invalida");
            }
            break;
        case CommandKind::CameraTest:
        case CommandKind::Camera:
            f.OptionalFlag("on", &command.on, true);
            break;
        case CommandKind::VideoViews:
            f.Text("pagina", &command.page, true);
            f.TextList("vistas", &command.views, true);
            if (f.ok() && command.page != "principal" && command.page != "aviso") {
                f.Fail("pagina desconhecida: " + command.page.substr(0, 40));
            }
            if (f.ok() && command.views.size() > kMaxVideoViews) f.Fail("vistas invalidas");
            for (const std::string& view : command.views) {
                if (f.ok() && !CharactersBetween(view, 0, kMaxVideoViewName)) f.Fail("vistas invalidas");
            }
            break;
        case CommandKind::VideoWindow:
            f.Text("modo", &command.mode, true);
            f.Flag("fixo", &command.fixed, false);   // opcional; um que nao e booleano recusa o comando
            break;
        case CommandKind::VoiceOnly:
            f.OptionalFlag("ligado", &command.on, true);
            break;
        case CommandKind::NoticeHeight: {
            int64_t height = 0;
            f.Whole("altura", kMaxNoticeHeight, &height);
            if (f.ok() && height < kMinNoticeHeight) f.Fail("altura invalida");
            command.noticeHeight = static_cast<int>(height);
            break;
        }
        case CommandKind::SetCompanyList:
            f.Text("link", &command.link, true);   // obrigatorio, e pode ser vazio (tira a lista)
            break;
        // 0.2.0: o chat. O campo fora da regra e recusado com o nome dele, nunca com o valor: a chave e o segredo do
        // computador, e a empresa, o titulo, o texto e o nome do arquivo sao da conversa (nada disso vai ao
        // diagnostico).
        case CommandKind::ChatLink:
            f.Text("chave", &command.chat.key, true);
            f.Text("empresa", &command.chat.company, true);
            if (f.ok() && !ValidChatKey(command.chat.key)) f.Fail("chave invalida");
            if (f.ok() && !ValidChatCompany(command.chat.company)) f.Fail("empresa invalida");
            break;
        case CommandKind::ChatNotify:
            f.Whole("conversa", INT64_MAX, &command.chat.conversation);
            f.Text("titulo", &command.chat.title, true);
            f.Text("texto", &command.chat.text, true);
            if (f.ok() && !CharactersBetween(command.chat.title, 1, kMaxChatTitle)) f.Fail("titulo invalido");
            if (f.ok() && !CharactersBetween(command.chat.text, 0, kMaxChatText)) f.Fail("texto invalido");
            break;
        case CommandKind::ChatBadge: {
            int64_t n = 0;
            f.Whole("n", INT32_MAX, &n);
            command.chat.badge = static_cast<int>(n);
            break;
        }
        case CommandKind::ChatDownload: {
            f.Text("arquivo", &command.chat.fileId, true);
            f.Text("nome", &command.chat.fileName, true);
            if (f.ok() && !ValidFileId(command.chat.fileId)) f.Fail("arquivo invalido");
            if (f.ok() && !CharactersBetween(command.chat.fileName, 1, kMaxChatFileName)) f.Fail("nome invalido");
            // A acao (o iPhone: a pre-visualizacao, salvar nas Fotos ou compartilhar); sem ela, abrir. O Windows so
            // aceita o abrir (o DesktopApp confere, porque a leitura nao sabe a plataforma).
            std::optional<std::string> action;
            f.OptionalText("acao", &action);
            if (f.ok() && action) {
                if (*action == "abrir" || *action == "salvarNasFotos" || *action == "compartilhar") {
                    command.chat.action = *action;
                } else {
                    f.Fail("acao invalida");
                }
            }
            break;
        }
        case CommandKind::ChatClearNotices:
            f.Whole("conversa", INT64_MAX, &command.chat.conversation);
            break;
        // O companyList (iPhone): o campo fora da regra recusa o comando inteiro, com o nome do campo, nunca com o
        // valor (os contatos sao da empresa: nada deles vai ao diagnostico).
        case CommandKind::CompanyList: {
            const auto version = message.find("versao");
            if (version == message.end() || !version->is_string() ||
                (!version->get<std::string>().empty() && !ValidFileId(version->get<std::string>()))) {
                f.Fail("versao invalido");
                break;
            }
            command.companyList.version = version->get<std::string>();
            const auto readAt = message.find("lidaEm");
            if (readAt == message.end() || !readAt->is_number_integer() ||
                (!readAt->is_number_unsigned() && readAt->get<int64_t>() < 0) ||
                (readAt->is_number_unsigned() && readAt->get<uint64_t>() > static_cast<uint64_t>(INT64_MAX))) {
                f.Fail("lidaEm invalido");
                break;
            }
            command.companyList.readAtMs = readAt->get<int64_t>();
            const auto list = message.find("contatos");
            if (list == message.end() || !list->is_array() || list->size() > kSheetMaxContacts) {
                f.Fail("contatos invalido");
                break;
            }
            command.companyList.contacts.reserve(list->size());
            for (const Json& item : *list) {
                const auto nome = item.is_object() ? item.find("nome") : item.end();
                const auto numero = item.is_object() ? item.find("numero") : item.end();
                const auto obs = item.is_object() ? item.find("obs") : item.end();
                if (!item.is_object() || nome == item.end() || !nome->is_string() || numero == item.end() ||
                    !numero->is_string() || (obs != item.end() && !obs->is_string())) {
                    f.Fail("contatos invalido");
                    break;
                }
                command.companyList.contacts.push_back(
                    SheetContact{Utf8ToWide(nome->get<std::string>()), numero->get<std::string>(),
                                 obs != item.end() ? Utf8ToWide(obs->get<std::string>()) : std::wstring()});
            }
            if (!f.ok()) {
                command.companyList.contacts.clear();
                break;
            }
            // A chave com que a lista foi baixada: a lista de outra ligacao nao vale (o DesktopApp compara).
            const auto key = message.find("chave");
            if (key == message.end() || !key->is_string() || !ValidChatKey(key->get<std::string>())) {
                command.companyList.contacts.clear();
                f.Fail("chave invalido");
                break;
            }
            command.companyList.key = key->get<std::string>();
            break;
        }
        // As reunioes (so no Windows). Como no chat: o campo fora da regra e recusado com o nome dele, nunca com o
        // valor (o codigo, o passe, o id, o nome e o assunto nao vao ao diagnostico).
        case CommandKind::MeetingBrowser:
            f.Text("codigo", &command.meeting.code, true);
            f.Text("passe", &command.meeting.pass, false);
            if (f.ok() && !ValidMeetingCode(command.meeting.code)) f.Fail("codigo invalido");
            if (f.ok() && !command.meeting.pass.empty() && !ValidMeetingPass(command.meeting.pass)) {
                f.Fail("passe invalido");
            }
            break;
        case CommandKind::MeetingLink:
            // O endereco nunca vai na recusa (nem ao diagnostico): so o nome do comando e o motivo.
            f.RequiredText("url", &command.url, "endereco invalido");
            if (f.ok() && !ValidMeetingLinkUrl(command.url)) f.Fail("endereco invalido");
            break;
        case CommandKind::MeetingRequest: {
            // O pedido e opcional: sem ele, nenhum pedido para mostrar. Com ele, o escondida e obrigatorio.
            const Json* request = f.OptionalObject("pedido", "pedido invalido");
            if (!request) break;
            command.meeting.hasRequest = true;
            const auto id = request->find("id");
            const auto name = request->find("nome");
            const auto subject = request->find("assunto");
            const bool shaped = id != request->end() && id->is_string() && name != request->end() &&
                                name->is_string() && subject != request->end() &&
                                (subject->is_string() || subject->is_null());
            if (!shaped) {
                f.Fail("pedido invalido");
                break;
            }
            command.meeting.requestId = id->get<std::string>();
            command.meeting.requestName = name->get<std::string>();
            if (subject->is_string()) command.meeting.requestSubject = subject->get<std::string>();
            const bool valid =
                ValidMeetingRequestId(command.meeting.requestId) &&
                CharactersBetween(command.meeting.requestName, 1, kMaxMeetingName) &&
                !HasControlCharacter(command.meeting.requestName) &&
                (!command.meeting.requestSubject ||
                 (CharactersBetween(*command.meeting.requestSubject, 0, kMaxMeetingSubject) &&
                  !HasControlCharacter(*command.meeting.requestSubject)));
            if (!valid) {
                f.Fail("pedido invalido");
                break;
            }
            f.Flag("escondida", &command.meeting.hidden, true);
            break;
        }
        case CommandKind::MeetingAnswer:
            f.Text("pedido", &command.meeting.requestId, true);
            f.Text("resposta", &command.meeting.answer, true);
            if (f.ok() && !ValidMeetingRequestId(command.meeting.requestId)) f.Fail("pedido invalido");
            if (f.ok() && command.meeting.answer != "aceitar" && command.meeting.answer != "recusar" &&
                command.meeting.answer != "fechar") {
                f.Fail("resposta invalida");
            }
            break;
        case CommandKind::Answer:
            f.Flag("video", &command.video, false);   // 0.3.0
            break;
        case CommandKind::Ready:
        case CommandKind::AdminLogout:
        case CommandKind::Reject:
        case CommandKind::CompleteTransfer:
        case CommandKind::CancelConsult:
        case CommandKind::Swap:
        case CommandKind::Join:
        case CommandKind::Split:
        case CommandKind::SendDiagnostics:
        case CommandKind::Minimize:
        case CommandKind::CloseToTray:
        case CommandKind::Quit:
        case CommandKind::ViewRecents:
        case CommandKind::UpdateNow:
        case CommandKind::UpdateLater:
        case CommandKind::CancelLogin:
        case CommandKind::ImportContacts:
        case CommandKind::ExportContacts:
        case CommandKind::RefreshCompanyList:
        case CommandKind::ContactsOpened:
        case CommandKind::AllowContacts:
        case CommandKind::AudioRoute:
        case CommandKind::ChatKey:
        case CommandKind::ChatUnlink:
        case CommandKind::H264Retry:
        case CommandKind::RoomEnd:
        case CommandKind::RoomReturn:
        case CommandKind::MeetingShow:
        case CommandKind::LocationExplained:
        case CommandKind::LocationSettings:
            break;
    }
    if (!f.ok()) return Refuse(error, cmd + ": " + f.error());
    return command;
}

std::string StateMessage(const BridgeState& state) {
    Out s;
    s["tela"] = state.mainScreen ? "principal" : "entrar";
    s["entrar"] = Out{{"servidor", state.login.server},     {"protocolo", state.login.transport},
                      {"ramal", state.login.ramal},         {"nome", state.login.name},
                      {"erro", state.login.error},          {"ocupado", state.login.busy},
                      {"pedeSenha", state.login.needsPassword}, {"podeCancelar", state.login.canCancel},
                      {"contaId", state.login.accountId}};
    s["conta"] = state.account ? AccountJson(*state.account, /*current=*/true) : Out();
    Out accounts = Out::array();
    for (const AccountView& account : state.accounts) accounts.push_back(AccountJson(account, /*current=*/false));
    s["contas"] = accounts;
    s["naoPerturbe"] = state.doNotDisturb;
    s["atenderAutomatico"] = Out{{"on", state.autoAnswer}, {"segundos", state.autoAnswerSeconds}};
    s["ligacao"] = SnapshotJson(state.call);
    Out recents = Out::array();
    for (const RecentView& recent : state.recents) {
        recents.push_back(Out{{"numero", recent.number},
                              {"nome", recent.name},
                              {"tipo", KindName(recent.kind)},
                              {"inicio", recent.startMs},
                              {"duracao", recent.durationMs},
                              {"contatoId", recent.contactId}});
    }
    s["recentes"] = recents;
    s["perdidas"] = state.missed;
    Out contacts = Out::array();
    for (const ContactView& contact : state.contacts) {
        contacts.push_back(Out{
            {"id", contact.id}, {"nome", contact.name}, {"numero", contact.number}, {"observacao", contact.note}});
    }
    s["contatos"] = contacts;
    Out disconnected = Out::array();
    for (const std::string& name : state.audio.disconnected) disconnected.push_back(name);
    s["audio"] = Out{{"microfones", Options(state.audio.captures)},
                     {"altoFalantes", Options(state.audio.playbacks)},
                     {"microfone", state.audio.capture},
                     {"altoFalante", state.audio.playback},
                     {"toque", state.audio.ring},
                     {"desconectados", disconnected}};
    s["iniciarComWindows"] = state.startWithWindows;
    s["versao"] = state.version;
    s["teclado"] = state.keypad;
    s["tecladoVez"] = state.keypadSeq;
    Out shortcuts = Out::array();
    for (const ShortcutView& shortcut : state.shortcuts) {
        shortcuts.push_back(Out{{"id", shortcut.id},
                                {"nome", shortcut.name},
                                {"numero", shortcut.number},
                                {"acao", shortcut.action},
                                {"blf", shortcut.blf},
                                {"estado", shortcut.state ? Out(*shortcut.state) : Out()}});
    }
    s["atalhos"] = shortcuts;
    s["admin"] = AdminJson(state.admin);
    s["entrarAdmin"] = Out{
        {"erro", state.adminLogin.error}, {"esperaAte", state.adminLogin.waitUntilMs}, {"vez", state.adminLogin.seq}};
    s["config"] = Out{{"bipeFim", state.endBeep}};
    if (state.iphone) s["config"]["bipeTecla"] = state.iphone->keyBeep;
    s["empresa"] = Out{{"link", state.company.link},
                       {"situacao", CompanyStatusName(state.company.status)},
                       {"erro", state.company.error},
                       {"atualizadaEm", state.company.updatedMs},
                       {"quantos", state.company.count},
                       {"vez", state.company.seq}};
    if (state.company.version) s["empresa"]["versao"] = *state.company.version;   // so no iPhone
    // O video (0.3.0), depois da empresa e antes do chat.
    {
        Out cameras = Out::array();
        for (const std::string& camera : state.video.cameras) cameras.push_back(camera);
        s["video"] = Out{{"ligado", state.video.on},
                         {"soVoz", state.video.voiceOnly},
                         {"cameras", cameras},
                         {"camera", state.video.camera},
                         {"cameraDesconectada", state.video.cameraDisconnected},
                         {"teste", state.video.test},
                         {"h264", Out{{"cartao", state.video.h264Card},
                                      {"pessoa", state.video.h264Person},
                                      {"situacao", H264StateName(state.video.h264State)}}},
                         {"janela", state.video.window}};
    }
    // O chat (0.2.0; no iPhone tambem), depois do video.
    if (state.chat) {
        s["chat"] = Out{{"ligado", state.chat->linked},
                        {"empresa", state.chat->company},
                        {"computador", state.chat->computer},
                        {"contaConectada", state.chat->accountConnected}};
    }
    // As reunioes (so no Windows), so com um pedido guardado: o assunto null continua null.
    if (state.meeting) {
        s["reuniao"] = Out{{"pedido", Out{{"id", state.meeting->id},
                                          {"nome", state.meeting->name},
                                          {"assunto", state.meeting->subject ? Out(*state.meeting->subject) : Out()}}},
                           {"escondida", state.meeting->hidden}};
    }
    // O modo iPhone: os campos dele no fim, na ordem do docs/ponte-windows.md ("O estado no iPhone").
    if (state.iphone) {
        s["plataforma"] = "ios";
        s["agenda"] = Out{{"permissao", AgendaPermissionName(state.iphone->permission)},
                          {"vez", state.iphone->agendaSeq},
                          {"quantos", state.iphone->agendaCount}};
        s["rotaAudio"] = state.iphone->audioRoute;
        const LocationStateView& location = state.iphone->location;
        s["localizacao"] = Out{{"ligada", location.on},
                               {"manda", location.sends},
                               {"pausada", location.paused},
                               {"expediente", location.hours},
                               {"localizando", location.locating},
                               {"faltaPrecisa", location.missingPrecise},
                               {"faltaSempre", location.missingAlways},
                               {"desligadaNoIphone", location.servicesOff},
                               {"explicada", location.explained}};
    }
    return Dump(Out{{"v", kBridgeVersion}, {"type", "state"}, {"state", s}});
}

std::string ToastMessage(const std::string& text) {
    return Dump(Out{{"v", kBridgeVersion}, {"type", "toast"}, {"texto", text}});
}

std::string UpdateMessage(const std::string& version, const std::string& notes) {
    return Dump(Out{{"v", kBridgeVersion}, {"type", "update"}, {"versao", version}, {"notas", notes}});
}

std::string EndBeepMessage() { return Dump(Out{{"v", kBridgeVersion}, {"type", "ring"}, {"tipo", "fim"}}); }

std::string CompanyContactsMessage(int seq, const std::vector<SheetContact>& contacts) {
    Out list = Out::array();
    for (const SheetContact& contact : contacts) {
        list.push_back(Out{{"nome", WideToUtf8(contact.name)},
                           {"numero", contact.number},
                           {"observacao", WideToUtf8(contact.note)}});
    }
    return Dump(Out{{"v", kBridgeVersion}, {"type", "contatosEmpresa"}, {"vez", seq}, {"contatos", list}});
}

std::string AgendaMessage(int seq, const std::vector<AgendaContact>& contacts) {
    Out list = Out::array();
    for (const AgendaContact& contact : contacts) {
        Out numbers = Out::array();
        for (const std::string& number : contact.numbers) numbers.push_back(number);
        list.push_back(Out{{"nome", contact.name}, {"numeros", numbers}});
    }
    return Dump(Out{{"v", kBridgeVersion}, {"type", "agenda"}, {"vez", seq}, {"contatos", list}});
}

std::string OpenRecentsMessage() { return Dump(Out{{"v", kBridgeVersion}, {"type", "abrir"}, {"tela", "recentes"}}); }

std::string ChatKeyMessage(const std::string& key, const std::string& company) {
    return Dump(Out{{"v", kBridgeVersion}, {"type", "chatChave"}, {"chave", key}, {"empresa", company}});
}

std::string WindowMessage(bool inFront) {
    return Dump(Out{{"v", kBridgeVersion}, {"type", "janela"}, {"frente", inFront}});
}

std::string MeetingAnswerMessage(const std::string& requestId, const std::string& answer) {
    return Dump(Out{{"v", kBridgeVersion}, {"type", "reuniaoResposta"}, {"pedido", requestId}, {"resposta", answer}});
}

std::string OpenMeetingsMessage() {
    return Dump(Out{{"v", kBridgeVersion}, {"type", "abrir"}, {"tela", "reunioes"}});
}

std::string OpenChatMessage(int64_t conversation) {
    return Dump(Out{{"v", kBridgeVersion}, {"type", "abrir"}, {"tela", "chat"}, {"conversa", conversation}});
}

std::string RingMessage(RingKind kind) {
    const char* name = "parar";
    if (kind == RingKind::Full) name = "completo";
    if (kind == RingKind::Waiting) name = "espera";
    return Dump(Out{{"v", kBridgeVersion}, {"type", "ring"}, {"tipo", name}});
}

}  // namespace starsonic
