// Testes do modo iPhone do nucleo (docs/ponte-windows.md, "O modo iPhone"; spec do iPhone, 4.2, 6.1, 6.4, 7.1 e 7.7 a
// 7.9): o estado com a plataforma e os campos do PC neutros, a conta unica, o Sair, os comandos do PC recusados no
// iPhone e os do iPhone recusados no Windows, a abertura sem as partes do PC, o openExternal do iPhone, a agenda (a
// mensagem, os nomes nas ligacoes, a permissao, os ganchos e o diagnostico sem os contatos), os bipes (o bipeTecla, o
// keyTone e o bipe do fim), a rota de audio, a perdida, o abrir dos Recentes, o ready sem toque nem atualizacao, o chat
// no iPhone (os seis comandos, o chatClearNotices, a acao do chatDownload, a janela e o abrir do chat) e as reunioes
// recusadas.
#include <algorithm>
#include <map>
#include <string>
#include <utility>
#include <vector>

#include "desktop_fixture.h"

using namespace starsonic;
using nlohmann::json;

namespace {

const char* const kReady = R"({"v":1,"cmd":"ready"})";
const char* const kContactsOpened = R"({"v":1,"cmd":"contactsOpened"})";
const char* const kAllowContacts = R"({"v":1,"cmd":"allowContacts"})";
const char* const kCompanyLink = "https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit";
const char* const kMissedAna = "Liga\xc3\xa7\xc3\xa3o perdida de Ana Souza";

// A agenda de exemplo (inventada), como o hospedeiro a entrega: a Ana com o celular (com o +55 e o DDD) e o ramal, um
// contato sem nome, o Elcio (com acento) com o fixo, e um contato sem numero (fica de fora).
std::vector<AgendaContact> SampleAgenda() {
    return {AgendaContact{"Ana Souza", {"+55 11 98888-7777", "2003"}},
            AgendaContact{"", {"(21) 97777-6666"}},
            AgendaContact{"\xc3\x89lcio Matos", {"(11) 3333-4040"}},
            AgendaContact{"Sem Numero", {}}};
}

// A mensagem agenda da agenda de exemplo, com a vez, no texto exato do contrato (a ordem das chaves), sem o contato sem
// numero.
std::string SampleAgendaMessage(int vez) {
    return R"({"v":1,"type":"agenda","vez":)" + std::to_string(vez) +
           R"(,"contatos":[{"nome":"Ana Souza","numeros":["+55 11 98888-7777","2003"]},)"
           R"({"nome":"","numeros":["(21) 97777-6666"]},{"nome":")" + "\xc3\x89lcio Matos" +
           R"(","numeros":["(11) 3333-4040"]}]})";
}

// O resumo da agenda de exemplo no estado, com a permissao concedida.
json GrantedSummary(int vez) { return json({{"permissao", "concedida"}, {"vez", vez}, {"quantos", 3}}); }

// O ultimo aviso de 2 s (o teste falha sem nenhum).
std::string LastToast(const Harness& h) {
    const std::vector<std::string> toasts = h.Toasts();
    REQUIRE_FALSE(toasts.empty());
    return toasts.back();
}

// A ultima mensagem agenda (o teste falha sem nenhuma).
json LastAgenda(const Harness& h) {
    const std::vector<json> messages = h.Messages("agenda");
    REQUIRE_FALSE(messages.empty());
    return messages.back();
}

// As chaves do estado de hoje (o do Windows), na ordem do docs/ponte-windows.md.
std::vector<std::string> PcKeys() {
    return {"tela",     "entrar",   "conta",    "contas",  "naoPerturbe",       "atenderAutomatico", "ligacao",
            "recentes", "perdidas", "contatos", "audio",   "iniciarComWindows", "versao",            "teclado",
            "tecladoVez", "atalhos", "admin",   "entrarAdmin", "config",        "empresa",
            "video"};   // (0.3.0) o video, tambem no iPhone (com o ligado false)
}

const json& NeutralAdmin() {
    static const json admin = {{"aberto", false}, {"naoPerturbe", true}, {"atenderAuto", true}, {"blf", false},
                               {"puxa", false}};
    return admin;
}

// O texto da ultima mensagem state: a ordem das chaves (o json lido as poe em ordem alfabetica).
std::string LastStateText(const Harness& h) {
    for (auto it = h.posts.rbegin(); it != h.posts.rend(); ++it) {
        if (json::parse(*it)["type"] == "state") return *it;
    }
    FAIL("nenhuma mensagem state");
    return std::string();
}

// Tudo o que um comando pode mudar fora do diagnostico, num texto so: as mensagens para a interface, o disco, os
// ganchos do executavel, o registro, o motor e o agendador. Um comando recusado deixa o texto igual.
std::string Effects(const Harness& h) {
    std::string out = "mensagens " + std::to_string(h.posts.size());
    for (const auto& file : h.files.files) out += " | " + file.first + " = " + file.second;
    for (const std::string& call : h.host) out += " | gancho " + call;
    for (const std::string& url : h.opened) out += " | abriu " + url;
    for (const std::string& channel : h.channels) out += " | canal " + channel;
    out += " | janelas " + std::to_string(h.importPicks.size()) + " " + std::to_string(h.exportPicks.size());
    out += " | leituras " + std::to_string(h.fetches.size());
    out += " | registro " + std::to_string(h.port.accounts.size()) + " " + std::to_string(h.port.removes) + " " +
           std::to_string(h.port.audioCalls.size()) + " " + std::to_string(h.port.watches.size()) + " " +
           std::to_string(h.port.network.size());
    out += " | motor " + std::to_string(h.engine.made.size()) + " " + std::to_string(h.engine.answers.size()) + " " +
           std::to_string(h.engine.rejects.size()) + " " + std::to_string(h.engine.hangups.size()) + " " +
           std::to_string(h.engine.holds.size()) + " " + std::to_string(h.engine.mutes.size()) + " " +
           std::to_string(h.engine.dtmfs.size()) + " " + std::to_string(h.engine.transfers.size());
    out += " | tarefas " + std::to_string(h.time.Pending());
    return out;
}

std::string OpenExternal(const std::string& url) { return R"({"v":1,"cmd":"openExternal","url":")" + url + "\"}"; }

// Um comando e o nome dele no diagnostico (no setSetting, com a chave).
struct Named {
    const char* name;
    std::string command;
};

}  // namespace

TEST_CASE("the iPhone state carries the platform and the neutral PC fields") {
    Harness h(Platform::IPhone);
    // O que no Windows iria ao estado: os dispositivos de som que o motor ve.
    h.port.devices = {AudioDevice{0, "Microfone (Realtek)", true, false},
                      AudioDevice{1, "Alto-falantes (Realtek)", false, true}};
    const std::string id = h.StartRegistered();
    json state = h.State();   // sem const: uma chave que falta vale null (o CHECK falha, sem derrubar o teste)

    CHECK(state["plataforma"] == "ios");
    CHECK(state["agenda"] == json({{"permissao", "pendente"}, {"vez", 0}, {"quantos", 0}}));
    CHECK(state["rotaAudio"] == "");
    CHECK(state["config"] == json({{"bipeFim", true}, {"bipeTecla", true}}));
    // (0.3.0) o motor do iPhone nao tem video: o bloco existe, neutro.
    CHECK(state["video"] == json({{"ligado", false},
                                  {"soVoz", false},
                                  {"cameras", json::array()},
                                  {"camera", ""},
                                  {"cameraDesconectada", false},
                                  {"teste", false},
                                  {"h264", json({{"cartao", false}, {"pessoa", false}, {"situacao", "desligado"}})},
                                  {"janela", "normal"}}));
    // Os campos do PC, todos presentes, com o valor neutro (docs/ponte-windows.md, "O estado no iPhone").
    CHECK(state["atalhos"] == json::array());
    CHECK(state["contatos"] == json::array());
    CHECK(state["iniciarComWindows"] == false);
    CHECK(state["admin"] == NeutralAdmin());
    CHECK(state["entrarAdmin"] == json({{"erro", ""}, {"esperaAte", 0}, {"vez", 0}}));
    CHECK(state["empresa"] == json({{"link", ""},
                                    {"situacao", "nenhuma"},
                                    {"erro", ""},
                                    {"atualizadaEm", 0},
                                    {"quantos", 0},
                                    {"vez", 0},
                                    {"versao", ""}}));   // o versao: a lista do servidor do chat, so no iPhone
    CHECK(state["audio"] == json({{"microfones", json::array()},
                                  {"altoFalantes", json::array()},
                                  {"microfone", ""},
                                  {"altoFalante", ""},
                                  {"toque", ""},
                                  {"desconectados", json::array()}}));
    // A conta em uso, como no Windows.
    CHECK(state["tela"] == "principal");
    CHECK(state["conta"]["id"] == id);
    CHECK(state["conta"]["status"] == "conectado");
    REQUIRE(state["contas"].size() == 1);
    CHECK(state["contas"][0]["emUso"] == true);

    // Todas as chaves de sempre e, no fim, as do iPhone, na ordem do contrato.
    for (const std::string& key : PcKeys()) {
        INFO(key);
        CHECK(state.contains(key));
    }
    CHECK(state["chat"]["computador"] == "iPhone");   // o chat, tambem no iPhone (antes dos campos dele)
    // De uma copia nova: no state acima, ler uma chave que falta a cria.
    CHECK(h.State().size() == PcKeys().size() + 5);
    const std::string text = LastStateText(h);
    CHECK(text.find(R"("config":{"bipeFim":true,"bipeTecla":true},"empresa":)") != std::string::npos);
    const std::string end =
        R"(,"plataforma":"ios","agenda":{"permissao":"pendente","vez":0,"quantos":0},"rotaAudio":"",)"
        R"("localizacao":{"ligada":false,"manda":false,"pausada":false,"expediente":"","localizando":false,)"
        R"("faltaPrecisa":false,"faltaSempre":false,"desligadaNoIphone":false,"explicada":false}}})";
    REQUIRE(text.size() > end.size());
    CHECK(text.substr(text.size() - end.size()) == end);

    // O ready repete o mesmo estado.
    h.posts.clear();
    h.Send(kReady);
    CHECK(h.State() == state);
}

TEST_CASE("the iPhone fields serialize with the names and values of the contract") {
    BridgeState state;
    IPhoneView iphone;
    iphone.permission = AgendaPermission::Granted;
    iphone.agendaSeq = 2;
    iphone.agendaCount = 312;
    iphone.audioRoute = "Viva-voz";
    iphone.keyBeep = false;
    iphone.location.on = true;
    iphone.location.sends = true;
    iphone.location.hours = "de segunda a sexta, das 8:00 \xc3\xa0s 18:00";
    iphone.location.locating = true;
    iphone.location.missingAlways = true;
    iphone.location.explained = true;
    state.iphone = iphone;
    const std::string text = StateMessage(state);
    CHECK(text.find(R"("config":{"bipeFim":true,"bipeTecla":false},"empresa":)") != std::string::npos);
    const std::string end =
        R"(,"plataforma":"ios","agenda":{"permissao":"concedida","vez":2,"quantos":312},"rotaAudio":"Viva-voz",)"
        R"("localizacao":{"ligada":true,"manda":true,"pausada":false,)"
        "\"expediente\":\"de segunda a sexta, das 8:00 \xc3\xa0s 18:00\","
        R"("localizando":true,"faltaPrecisa":false,"faltaSempre":true,"desligadaNoIphone":false,"explicada":true}}})";
    REQUIRE(text.size() > end.size());
    CHECK(text.substr(text.size() - end.size()) == end);
    state.iphone->permission = AgendaPermission::Denied;
    CHECK(json::parse(StateMessage(state))["state"]["agenda"]["permissao"] == "negada");
    state.iphone->permission = AgendaPermission::Pending;
    CHECK(json::parse(StateMessage(state))["state"]["agenda"]["permissao"] == "pendente");
    // Sem o iPhone, o estado de sempre.
    state.iphone.reset();
    const json windows = json::parse(StateMessage(state))["state"];
    CHECK(windows.size() == PcKeys().size());
    CHECK(windows["config"] == json({{"bipeFim", true}}));
}

TEST_CASE("the Windows state has none of the iPhone fields") {
    Harness h;   // o Windows: o padrao do DesktopConfig
    h.StartRegistered();
    const json state = h.State();
    for (const char* key : {"plataforma", "agenda", "rotaAudio"}) {
        INFO(key);
        CHECK_FALSE(state.contains(key));
    }
    CHECK(state["config"] == json({{"bipeFim", true}}));
    for (const std::string& key : PcKeys()) {
        INFO(key);
        CHECK(state.contains(key));
    }
    CHECK(state.contains("chat"));   // (0.2.0) o chat, so do Windows
    CHECK(state.size() == PcKeys().size() + 1);
    for (const std::string& post : h.posts) {
        CHECK(post.find("bipeTecla") == std::string::npos);
        CHECK(post.find("plataforma") == std::string::npos);
    }
    // Os campos do PC com o que o PC tem (o de fabrica do Iniciar com o Windows), sem os neutros do iPhone.
    CHECK(state["iniciarComWindows"] == true);
}

TEST_CASE("a new login on the iPhone keeps only that account") {
    Harness h(Platform::IPhone);
    h.Start();
    h.Send(Login("pbx.example.com", "2001", "segredo"));
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    REQUIRE(h.File("dados/contas.json")["contas"].size() == 1);
    const std::string first = h.State()["conta"]["id"];

    // Entrar com outra conta (sem contaId): enquanto ela registra, a de antes continua (e volta se o Entrar falhar).
    h.Send(Login("outro.example.com", "3001", "outra"));
    CHECK(h.File("dados/contas.json")["contas"].size() == 1);
    CHECK(h.State()["conta"]["id"] == first);
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    // Registrou: so ela fica, no contas.json e no estado.
    const json saved = h.File("dados/contas.json")["contas"];
    REQUIRE(saved.size() == 1);
    CHECK(saved[0]["servidor"] == "outro.example.com");
    CHECK(saved[0]["ramal"] == "3001");
    CHECK(saved[0]["em_uso"] == true);
    const json state = h.State();
    REQUIRE(state["contas"].size() == 1);
    const std::string second = state["contas"][0]["id"];
    CHECK(second != first);
    CHECK(state["conta"]["id"] == second);
    CHECK(state["conta"]["status"] == "conectado");
    CHECK(state["tela"] == "principal");

    // O Editar (o contaId da em uso) e o de hoje: a mesma conta, com a senha gravada e o nome novo.
    h.Send(R"({"v":1,"cmd":"login","servidor":"outro.example.com","protocolo":"udp","ramal":"3001","senha":"",)"
           R"("nome":"Filial","contaId":")" +
           second + R"("})");
    REQUIRE(h.port.accounts.size() == 3);
    CHECK(h.port.accounts.back().senha == L"outra");
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    REQUIRE(h.File("dados/contas.json")["contas"].size() == 1);
    CHECK(h.State()["conta"]["id"] == second);
    CHECK(h.State()["conta"]["nome"] == "Filial");

    // Um Entrar novo que falha deixa a conta de antes, que volta a registrar.
    h.Send(Login("terceiro.example.com", "4001", "errada"));
    h.app->OnRegistration(403, false, h.port.LastId());
    h.Run();
    CHECK(h.State()["entrar"]["erro"] == "Ramal ou senha incorretos.");
    CHECK(h.File("dados/contas.json")["contas"].size() == 1);
    CHECK(h.State()["conta"]["id"] == second);
    CHECK(h.port.accounts.back().address == L"outro.example.com");

    // A proxima abertura entra na conta que ficou, ainda no modo iPhone.
    h.Restart();
    CHECK(h.State()["plataforma"] == "ios");
    CHECK(h.State()["contas"].size() == 1);
    CHECK(h.port.accounts.back().address == L"outro.example.com");

    // No Windows, o mesmo Entrar inclui a conta: as duas ficam (como hoje).
    Harness pc;
    pc.Start();
    pc.Send(Login("pbx.example.com", "2001", "segredo"));
    pc.app->OnRegistration(200, true, pc.port.LastId());
    pc.Run();
    pc.Send(Login("outro.example.com", "3001", "outra"));
    pc.app->OnRegistration(200, true, pc.port.LastId());
    pc.Run();
    CHECK(pc.File("dados/contas.json")["contas"].size() == 2);
    CHECK(pc.State()["contas"].size() == 2);
}

TEST_CASE("Sair on the iPhone is removeAccount: refused during a call, otherwise back to Entrar keeping the recents") {
    Harness h(Platform::IPhone);
    const std::string id = h.StartRegistered();
    const std::string sair = R"({"v":1,"cmd":"removeAccount","contaId":")" + id + R"("})";

    // Com uma ligacao, recusado: nada muda.
    h.Send(R"({"v":1,"cmd":"dial","numero":"2002"})");
    h.app->OnCallState(10, CallState::Confirmed, 200);
    h.Run();
    h.Send(sair);
    CHECK(h.Logged("removeAccount recusado: a conta em uso tem uma ligacao"));
    CHECK(h.port.removes == 0);
    CHECK(h.State()["tela"] == "principal");
    CHECK(h.State()["conta"]["id"] == id);
    CHECK(h.File("dados/contas.json")["contas"].size() == 1);

    // Sem ligacao: a conta desregistra e sai, e a tela volta ao Entrar.
    h.app->OnCallState(10, CallState::Disconnected, 200);
    h.Run();
    h.Send(sair);
    CHECK(h.port.removes == 1);
    const json state = h.State();
    CHECK(state["tela"] == "entrar");
    CHECK(state["conta"].is_null());
    CHECK(state["contas"] == json::array());
    CHECK(state["entrar"]["contaId"] == "");
    CHECK(h.File("dados/contas.json")["contas"] == json::array());
    // Os Recentes ficam (spec do iPhone, 7.1), tambem na proxima abertura.
    REQUIRE(state["recentes"].size() == 1);
    CHECK(state["recentes"][0]["numero"] == "2002");
    CHECK(h.File("dados/recentes.json")["recentes"].size() == 1);
    h.Restart();
    CHECK(h.State()["tela"] == "entrar");
    CHECK(h.State()["recentes"].size() == 1);
    CHECK(h.port.accounts.size() == 1);   // nenhuma conta registrou na abertura
}

TEST_CASE("the iPhone start leaves only the account in use in contas.json") {
    // Um contas.json com outra conta (a limpeza de um Entrar que o disco recusou): a abertura a tira, sem registra-la,
    // e o diagnostico ganha uma linha so com a quantidade.
    Harness h(Platform::IPhone);
    h.SeedAccount(L"outro.example.com", L"3001", L"outra", false);
    const std::string id = h.StartRegistered();
    const json saved = h.File("dados/contas.json")["contas"];
    REQUIRE(saved.size() == 1);
    CHECK(saved[0]["id"] == id);
    CHECK(h.port.accounts.size() == 1);   // so a em uso registrou
    CHECK(h.Logged("contas.json: contas fora de uso tiradas na abertura: 1"));
    for (const std::string& line : h.logs) {
        INFO(line);
        CHECK(line.find("outro.example.com") == std::string::npos);
        CHECK(line.find("3001") == std::string::npos);
    }
    // Sem conta em uso, nenhuma fica (o Entrar e a tela).
    Harness none(Platform::IPhone);
    none.SeedAccount(L"pbx.example.com", L"2001", L"segredo", false);
    none.SeedAccount(L"outro.example.com", L"3001", L"outra", false);
    none.Start();
    CHECK(none.File("dados/contas.json")["contas"] == json::array());
    CHECK(none.State()["tela"] == "entrar");
    CHECK(none.port.accounts.empty());
    CHECK(none.Logged("contas.json: contas fora de uso tiradas na abertura: 2"));

    // No Windows, as duas ficam (a lista de contas, como hoje).
    Harness pc;
    pc.SeedAccount(L"outro.example.com", L"3001", L"outra", false);
    pc.StartRegistered();
    CHECK(pc.File("dados/contas.json")["contas"].size() == 2);
    CHECK(pc.State()["contas"].size() == 2);
    CHECK_FALSE(pc.Logged("fora de uso"));
}

TEST_CASE("Sair on the iPhone goes back to Entrar even with another account left in contas.json") {
    // A outra conta ficou no contas.json: o disco recusou a limpeza da abertura (o mesmo que deixa a de um Entrar).
    Harness h(Platform::IPhone);
    h.SeedAccount(L"outro.example.com", L"3001", L"outra", false);
    const std::string id = h.SeedAccount(L"pbx.example.com", L"2001", L"segredo", true);
    h.files.failWrites = true;
    h.Start();
    h.files.failWrites = false;
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    REQUIRE(h.File("dados/contas.json")["contas"].size() == 2);
    REQUIRE(h.State()["conta"]["id"] == id);
    REQUIRE(h.port.accounts.size() == 1);

    // O Sair da em uso: ela desregistra e sai, e a tela volta ao Entrar vazio; a outra nao registra.
    h.Send(R"({"v":1,"cmd":"removeAccount","contaId":")" + id + R"("})");
    CHECK(h.port.removes == 1);
    CHECK(h.port.accounts.size() == 1);
    const json state = h.State();
    CHECK(state["tela"] == "entrar");
    CHECK(state["conta"].is_null());
    CHECK(state["contas"] == json::array());
    CHECK(state["entrar"]["contaId"] == "");
    CHECK(state["entrar"]["servidor"] == "");
    CHECK(state["entrar"]["ramal"] == "");
    // A proxima abertura tira a outra, e nada registra.
    h.Restart();
    CHECK(h.File("dados/contas.json")["contas"] == json::array());
    CHECK(h.State()["tela"] == "entrar");
    CHECK(h.port.accounts.size() == 1);

    // No Windows, o mesmo Sair troca para a outra conta, como hoje.
    Harness pc;
    const std::string other = pc.SeedAccount(L"outro.example.com", L"3001", L"outra", false);
    const std::string pcId = pc.StartRegistered();
    pc.Send(R"({"v":1,"cmd":"removeAccount","contaId":")" + pcId + R"("})");
    CHECK(pc.State()["tela"] == "principal");
    CHECK(pc.State()["conta"]["id"] == other);
    REQUIRE(pc.port.accounts.size() == 2);
    CHECK(pc.port.accounts.back().address == L"outro.example.com");
}

TEST_CASE("every PC command is refused on the iPhone without changing anything") {
    Harness h(Platform::IPhone);
    // Uma segunda conta no disco, para o selectAccount ter para onde trocar (ela fica porque o disco recusou a limpeza
    // da abertura): o estado do iPhone so mostra a em uso.
    const std::string other = h.SeedAccount(L"outro.example.com", L"3001", L"outra", false);
    const std::string id = h.SeedAccount(L"pbx.example.com", L"2001", L"segredo", true);
    h.files.failWrites = true;
    h.Start();
    h.files.failWrites = false;
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    REQUIRE(h.File("dados/contas.json")["contas"].size() == 2);
    REQUIRE(h.State()["contas"].size() == 1);
    CHECK(h.State()["contas"][0]["id"] == id);
    // A lista do docs/ponte-windows.md ("Os comandos do PC, recusados no iPhone"), com campos que valem.
    const std::vector<Named> commands = {
        // a janela
        {"minimize", R"({"v":1,"cmd":"minimize"})"},
        {"closeToTray", R"({"v":1,"cmd":"closeToTray"})"},
        {"resize", R"({"v":1,"cmd":"resize","borda":"cima"})"},
        {"quit", R"({"v":1,"cmd":"quit"})"},
        // as contas e o som
        {"selectAccount", R"({"v":1,"cmd":"selectAccount","contaId":")" + other + R"("})"},
        {"setAudio", R"({"v":1,"cmd":"setAudio","microfone":"Headset USB","altoFalante":"Headset USB","toque":"x"})"},
        {"setSetting iniciarComWindows", R"({"v":1,"cmd":"setSetting","chave":"iniciarComWindows","valor":false})"},
        // os meus contatos
        {"saveContact", R"({"v":1,"cmd":"saveContact","nome":"Ana","numero":"2002"})"},
        {"removeContact", R"({"v":1,"cmd":"removeContact","id":"c1d2e3f4a5b60718"})"},
        // os atalhos
        {"saveShortcut", R"({"v":1,"cmd":"saveShortcut","nome":"Ana","numero":"2002","acao":"ligar","blf":true})"},
        {"removeShortcut", R"({"v":1,"cmd":"removeShortcut","id":"5a1c0e9b2f3d4c67"})"},
        {"useShortcut", R"({"v":1,"cmd":"useShortcut","id":"5a1c0e9b2f3d4c67"})"},
        // a area do administrador (com a senha dos testes, que no Windows abre a area)
        {"adminLogin", R"({"v":1,"cmd":"adminLogin","senha":"senha-de-teste"})"},
        {"adminLogout", R"({"v":1,"cmd":"adminLogout"})"},
        {"adminSet", R"({"v":1,"cmd":"adminSet","naoPerturbe":false,"blf":true})"},
        // as planilhas e a lista da empresa
        {"importContacts", R"({"v":1,"cmd":"importContacts"})"},
        {"exportContacts", R"({"v":1,"cmd":"exportContacts"})"},
        {"setCompanyList", std::string(R"({"v":1,"cmd":"setCompanyList","link":")") + kCompanyLink + R"("})"},
        {"refreshCompanyList", R"({"v":1,"cmd":"refreshCompanyList"})"},
        // a atualizacao
        {"updateNow", R"({"v":1,"cmd":"updateNow"})"},
        {"updateLater", R"({"v":1,"cmd":"updateLater"})"},
    };
    for (const Named& command : commands) {
        INFO(command.name);
        const std::string before = Effects(h);
        h.logs.clear();
        h.Send(command.command);
        CHECK(Effects(h) == before);   // o mesmo estado (nenhuma mensagem), o mesmo disco, nenhum gancho
        CHECK(h.logs == std::vector<std::string>{std::string("comando recusado no modo iPhone: ") + command.name});
    }
    // A area do administrador continua fechada, e o quit recusado nao parou o app: o proximo comando roda.
    CHECK(h.State()["admin"] == NeutralAdmin());
    h.Send(R"({"v":1,"cmd":"dial","numero":"2003"})");
    CHECK(h.engine.made == std::vector<std::string>{"2003"});
}

TEST_CASE("the iPhone commands are refused on Windows") {
    Harness h;
    h.StartRegistered();
    const std::vector<Named> commands = {
        {"contactsOpened", R"({"v":1,"cmd":"contactsOpened"})"},
        {"allowContacts", R"({"v":1,"cmd":"allowContacts"})"},
        {"audioRoute", R"({"v":1,"cmd":"audioRoute"})"},
        {"keyTone", R"({"v":1,"cmd":"keyTone","tecla":"5"})"},
        {"setSetting bipeTecla", R"({"v":1,"cmd":"setSetting","chave":"bipeTecla","valor":false})"},
    };
    for (const Named& command : commands) {
        INFO(command.name);
        const std::string before = Effects(h);
        h.logs.clear();
        h.Send(command.command);
        CHECK(Effects(h) == before);
        CHECK(h.logs == std::vector<std::string>{std::string("comando recusado no modo Windows: ") + command.name});
    }
    CHECK(h.State()["config"] == json({{"bipeFim", true}}));

    // Com a area do administrador aberta, um comando do iPhone nao recomeca os 10 min: ele nao vale no Windows.
    h.Send(R"({"v":1,"cmd":"adminLogin","senha":"senha-de-teste"})");
    REQUIRE(h.State()["admin"]["aberto"] == true);
    h.time.Advance(DesktopApp::kAdminIdleMs - 1000);
    h.Run();
    h.Send(R"({"v":1,"cmd":"contactsOpened"})");
    h.time.Advance(1000);
    h.Run();
    CHECK(h.State()["admin"]["aberto"] == false);
}

TEST_CASE("the iPhone start does not migrate, read the company list or watch BLF") {
    Harness h(Platform::IPhone);
    // O que o disco de um PC teria: a rc.7, os meus contatos, os atalhos com o BLF, a area do administrador (o Nao
    // perturbe escondido, o BLF ligado, outra porta e o canal de teste) e a lista da empresa, com o link.
    h.files.files["rc7/StarsonicPhone.ini"] =
        "[Settings]\r\naccountId=1\r\n"
        "[Account1]\r\nlabel=1001\r\nserver=pbx.example.com:5060\r\nusername=1001\r\npassword=cifrada:segredo\r\n"
        "transport=udp\r\n";
    h.files.files["rc7/Contacts.xml"] =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n<contacts>\r\n"
        "<contact name=\"Bia\" number=\"2005\" comment=\"\" />\r\n</contacts>\r\n";
    {
        ContactsStore contacts(h.files, Paths().contacts);
        Contact contact;
        contact.name = L"Ana";
        contact.number = "2002";
        REQUIRE(contacts.Save(contact));
        AtalhosStore atalhos(h.files, Paths().atalhos);
        Atalho atalho;
        atalho.nome = "Ana";
        atalho.numero = "2007";
        atalho.blf = true;
        std::string error;
        REQUIRE_FALSE(atalhos.Save(atalho, &error).empty());
        Profile profile;
        profile.account.serverPorts = {ServerPort{L"starcloud1-starsonic.com.br", 35060}};
        AdminStore admin(h.files, h.cipher, Paths().admin, profile);
        AdminConfig config = admin.Get();
        config.mostrarNaoPerturbe = false;
        config.blf = true;
        config.servidores = {ServerPort{L"pbx.example.com", 7000}};
        config.canal = "teste";
        REQUIRE(admin.Save(config, &error));
        SettingsStore settings(h.files, Paths().settings);
        Settings saved = settings.Get();
        saved.doNotDisturb = true;
        saved.bipeFim = false;
        saved.companyListLink = kCompanyLink;
        REQUIRE(settings.Save(saved));
    }
    h.SeedCompanyList({SheetContact{L"Empresa Teste", "3001", L""}}, 1761062400000LL);
    std::map<std::string, std::string> disk = h.files.files;
    h.Start();

    // Nada no disco muda, fora a lista da empresa: sem a migracao (a rc.7 fica como estava) e sem o admin.json. A lista
    // do PC (sem a dona: nao e de uma ligacao do chat deste iPhone) sai na abertura.
    CHECK(h.Logged("lista da empresa: apagada (outra ligacao)"));
    CHECK(h.File("dados/contatos-empresa.json")["contatos"] == json::array());
    disk.erase("dados/contatos-empresa.json");
    std::map<std::string, std::string> now = h.files.files;
    now.erase("dados/contatos-empresa.json");
    CHECK(now == disk);
    CHECK_FALSE(h.Logged("migracao"));
    CHECK(h.port.accounts.empty());   // nenhuma conta da rc.7
    // Sem a lista da empresa: nenhuma leitura, nem a de 15 min; e sem o canal de atualizacao do admin.json.
    CHECK(h.fetches.empty());
    CHECK(h.time.Pending() == 0);
    h.time.Advance(DesktopApp::kCompanyListRefreshMs);
    h.Run();
    CHECK(h.fetches.empty());
    CHECK(h.channels.empty());
    const json state = h.State();
    CHECK(state["tela"] == "entrar");
    CHECK(state["contas"] == json::array());
    CHECK(state["contatos"] == json::array());
    CHECK(state["atalhos"] == json::array());
    CHECK(state["admin"] == NeutralAdmin());
    CHECK(state["empresa"]["situacao"] == "nenhuma");
    CHECK(state["empresa"]["link"] == "");
    // O config.json vale como no Windows: o Nao perturbe (que o admin.json do PC desligaria) e o bipe do fim.
    CHECK(state["naoPerturbe"] == true);
    CHECK(state["config"]["bipeFim"] == false);

    // O Entrar registra com os servidores do perfil (nao os do admin.json), e o BLF nao e pedido.
    h.Send(Login("pbx.example.com", "2001", "segredo"));
    REQUIRE(h.port.accounts.size() == 1);
    REQUIRE(h.port.accounts[0].serverPorts.has_value());
    REQUIRE(h.port.accounts[0].serverPorts->size() == 1);
    CHECK((*h.port.accounts[0].serverPorts)[0].address == L"starcloud1-starsonic.com.br");
    CHECK((*h.port.accounts[0].serverPorts)[0].port == 35060);
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    CHECK(h.State()["conta"]["status"] == "conectado");
    CHECK(h.port.watches.empty());

    // Os nomes nao vem dos meus contatos nem da lista da empresa do PC: so o que a central mandou.
    h.Send(R"({"v":1,"cmd":"setDnd","on":false})");
    h.app->OnIncomingCall(4, "2002", "Central");
    h.Run();
    CHECK(h.State()["ligacao"]["top"]["name"] == "Central");
    h.app->OnCallState(4, CallState::Disconnected, 487);
    h.Run();
    h.time.Advance(1000);
    h.app->OnIncomingCall(5, "3001", "");
    h.Run();
    CHECK(h.State()["ligacao"]["top"]["name"] == "");
    h.app->OnCallState(5, CallState::Disconnected, 487);
    h.Run();
    const json recentes = h.State()["recentes"];
    REQUIRE(recentes.size() == 2);
    CHECK(recentes[0]["numero"] == "3001");
    CHECK(recentes[0]["nome"] == "");
    CHECK(recentes[1]["nome"] == "Central");
    CHECK(recentes[1]["contatoId"] == "");
}

TEST_CASE("openExternal on the iPhone opens the support number and refuses the source code") {
    Harness h(Platform::IPhone);
    h.Start();
    const std::vector<std::string> allowed = {"https://starsonic.com.br", "https://starsonic.com.br/",
                                              "https://wa.me/551150603000", "tel:+551150603000"};
    for (const std::string& url : allowed) h.Send(OpenExternal(url));
    CHECK(h.opened == allowed);

    // O codigo-fonte (o Sobre do iPhone nao tem a linha), outro tel: e o resto: recusados, com a linha de sempre.
    h.opened.clear();
    h.logs.clear();
    const std::vector<std::string> refused = {"https://github.com/LucasCPena/starsonic-phone",
                                              "tel:2003",
                                              "tel:+5511999999999",
                                              "tel:+55 11 5060-3000",
                                              "tel:+551150603000 ",
                                              "TEL:+551150603000",
                                              "sip:2003",
                                              "https://example.com"};
    for (const std::string& url : refused) h.Send(OpenExternal(url));
    CHECK(h.opened.empty());
    CHECK(h.logs.size() == refused.size());
    for (const std::string& line : h.logs) CHECK(line.find("openExternal recusado") == 0);

    // No Windows, nada muda: o tel: do suporte continua recusado e o codigo-fonte abre.
    Harness pc;
    pc.Start();
    pc.Send(OpenExternal("tel:+551150603000"));
    pc.Send(OpenExternal("https://github.com/LucasCPena/starsonic-phone"));
    CHECK(pc.opened == std::vector<std::string>{"https://github.com/LucasCPena/starsonic-phone"});
}

TEST_CASE("SetAgenda sends the agenda message and the summary, and ready repeats it") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    // Sem nenhuma lista desde a abertura (vez 0): o ready nao manda a agenda, e a interface comeca vazia.
    h.posts.clear();
    h.Send(kReady);
    CHECK(h.Messages("agenda").empty());
    CHECK(h.State()["agenda"] == json({{"permissao", "pendente"}, {"vez", 0}, {"quantos", 0}}));

    // A lista do hospedeiro so vai para a fila. Nela: a mensagem agenda com a vez nova e o estado com o resumo, nessa
    // ordem, e a linha do diagnostico so com a contagem e a permissao.
    h.posts.clear();
    h.logs.clear();
    h.app->SetAgenda(AgendaPermission::Granted, SampleAgenda());
    CHECK(h.posts.empty());
    h.Run();
    REQUIRE(h.posts.size() == 2);
    CHECK(h.posts[0] == SampleAgendaMessage(1));
    CHECK(json::parse(h.posts[1])["type"] == "state");
    CHECK(h.State()["agenda"] == GrantedSummary(1));
    CHECK(h.logs == std::vector<std::string>{"agenda: 3 contatos, permissao concedida"});

    // O ready (a pagina que recarregou): o estado e, logo depois dele (antes do resto), a mesma agenda.
    h.posts.clear();
    h.Send(kReady);
    REQUIRE(h.posts.size() >= 2);
    CHECK(json::parse(h.posts[0])["type"] == "state");
    CHECK(h.posts[1] == SampleAgendaMessage(1));
    CHECK(h.Messages("agenda").size() == 1);
    CHECK(h.State()["agenda"] == GrantedSummary(1));

    // Cada lista nova sobe a vez, tambem com os mesmos contatos (a aba Contatos que abre le a agenda de novo).
    h.posts.clear();
    h.app->SetAgenda(AgendaPermission::Granted, SampleAgenda());
    h.Run();
    REQUIRE(h.posts.size() == 2);
    CHECK(h.posts[0] == SampleAgendaMessage(2));
    CHECK(h.State()["agenda"] == GrantedSummary(2));

    // No Windows, nada: nenhuma mensagem, o estado de sempre (sem a agenda, tambem nos nomes) e a linha no diagnostico.
    Harness pc;
    pc.StartRegistered();
    pc.posts.clear();
    pc.logs.clear();
    pc.app->SetAgenda(AgendaPermission::Granted, SampleAgenda());
    pc.Run();
    CHECK(pc.posts.empty());
    CHECK(pc.logs == std::vector<std::string>{"agenda: recusada no modo Windows"});
    pc.Send(kReady);
    CHECK(pc.Messages("agenda").empty());
    CHECK_FALSE(pc.State().contains("agenda"));
    pc.app->OnIncomingCall(4, "011988887777", "Central");
    pc.Run();
    CHECK(pc.State()["ligacao"]["top"]["name"] == "Central");
}

TEST_CASE("the agenda names the incoming call, the recents and the missed call") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.engine.nextCallId = 100;   // a feita, longe dos ids das recebidas
    // Uma perdida antes da agenda: o nome da central nos Recentes, e o numero no aviso.
    h.app->OnIncomingCall(4, "011988887777", "Central");
    h.Run();
    CHECK(h.State()["ligacao"]["top"]["name"] == "Central");
    h.time.Advance(1000);
    h.app->OnCallState(4, CallState::Disconnected, 487);
    h.Run();
    CHECK(LastToast(h) == "Liga\xc3\xa7\xc3\xa3o perdida de 011988887777");
    CHECK(h.State()["recentes"][0]["nome"] == "Central");

    // A agenda chega: os Recentes de antes ja mostram o nome dela (procurado a cada estado), com o contatoId "".
    h.app->SetAgenda(AgendaPermission::Granted, SampleAgenda());
    h.Run();
    CHECK(h.State()["recentes"][0]["nome"] == "Ana Souza");
    CHECK(h.State()["recentes"][0]["contatoId"] == "");

    // A recebida em cada formato que a central manda (o celular gravado "+55 11 98888-7777"): o nome da agenda na tela,
    // no aviso da perdida e nos Recentes.
    int id = 5;
    for (const char* sent : {"011988887777", "11988887777", "988887777", "+5511988887777"}) {
        INFO(sent);
        h.time.Advance(1000);
        h.app->OnIncomingCall(id, sent, "Central");
        h.Run();
        CHECK(h.State()["ligacao"]["top"]["name"] == "Ana Souza");
        h.time.Advance(1000);
        h.app->OnCallState(id, CallState::Disconnected, 487);
        h.Run();
        CHECK(LastToast(h) == kMissedAna);
        const json recent = h.State()["recentes"][0];
        CHECK(recent["numero"] == sent);
        CHECK(recent["nome"] == "Ana Souza");
        CHECK(recent["tipo"] == "perdida");
        CHECK(recent["contatoId"] == "");
        ++id;
    }

    // O ramal curto so bate com o mesmo numero: o 2003 da Ana sim (aqui atendida); um fixo terminado em 2003, nao.
    h.time.Advance(1000);
    h.app->OnIncomingCall(id, "2003", "Central");
    h.Run();
    CHECK(h.State()["ligacao"]["top"]["name"] == "Ana Souza");
    h.Send(R"({"v":1,"cmd":"answer"})");
    h.app->OnCallState(id, CallState::Confirmed, 200);
    h.time.Advance(1000);
    h.app->OnCallState(id, CallState::Disconnected, 200);
    h.Run();
    CHECK(h.State()["recentes"][0]["tipo"] == "recebida");
    CHECK(h.State()["recentes"][0]["nome"] == "Ana Souza");
    ++id;
    h.time.Advance(1000);
    h.app->OnIncomingCall(id, "1133332003", "Central");
    h.Run();
    CHECK(h.State()["ligacao"]["top"]["name"] == "Central");
    h.app->OnCallState(id, CallState::Disconnected, 487);
    h.Run();
    CHECK(h.State()["recentes"][0]["nome"] == "Central");
    ++id;

    // O contato sem nome nao da nome: vale o da central (e o numero no aviso).
    h.time.Advance(1000);
    h.app->OnIncomingCall(id, "21977776666", "Central");
    h.Run();
    CHECK(h.State()["ligacao"]["top"]["name"] == "Central");
    h.app->OnCallState(id, CallState::Disconnected, 487);
    h.Run();
    CHECK(LastToast(h) == "Liga\xc3\xa7\xc3\xa3o perdida de 21977776666");

    // A feita para um numero da agenda, como a aba Contatos manda (contato: true): o nome na tela e nos Recentes.
    h.time.Advance(1000);
    h.Send(R"({"v":1,"cmd":"dial","numero":"(11) 3333-4040","contato":true})");
    CHECK(h.State()["ligacao"]["top"]["name"] == "\xc3\x89lcio Matos");
    h.app->OnCallState(100, CallState::Disconnected, 486);
    h.Run();
    CHECK(h.State()["recentes"][0]["tipo"] == "feita");
    CHECK(h.State()["recentes"][0]["nome"] == "\xc3\x89lcio Matos");
}

TEST_CASE("transfer and consult with contato reach the engine with the text of dial with contato") {
    // O Transferir e o Consultar de uma sugestao (a da agenda no iPhone; no Windows, desde a rc.5, a dos meus contatos):
    // o numero passa pela mesma regra do dial com contato: true. Sem o contato, como hoje.
    for (const Platform platform : {Platform::IPhone, Platform::Windows}) {
        const char* const mode = platform == Platform::IPhone ? "iPhone" : "Windows";
        INFO(mode);
        Harness h(platform);
        h.StartRegistered();
        // O dial com contato: true do celular da agenda: o +55 sai (o perfil dos testes nao tem o prefixo de saida).
        h.Send(R"({"v":1,"cmd":"dial","numero":"+55 11 98888-7777","contato":true})");
        REQUIRE(h.engine.made.size() == 1);
        const std::string viaDial = h.engine.made[0];
        CHECK(viaDial == "11988887777");
        h.app->OnCallState(10, CallState::Confirmed, 200);
        h.Run();

        // O Consultar: o celular com o contato, o ramal com o contato e o celular sem ele (cada colega cancelado antes
        // do proximo; o cliente volta sozinho).
        int colleague = 11;
        for (const char* consult : {R"({"v":1,"cmd":"consult","numero":"+55 11 98888-7777","contato":true})",
                                    R"({"v":1,"cmd":"consult","numero":"2001","contato":true})",
                                    R"({"v":1,"cmd":"consult","numero":"+55 11 98888-7777"})"}) {
            INFO(consult);
            h.Send(consult);
            REQUIRE(h.State()["ligacao"]["consulting"] == true);
            h.Send(R"({"v":1,"cmd":"cancelConsult"})");
            h.app->OnCallState(colleague++, CallState::Disconnected, 487);
            h.Run();
        }
        CHECK(h.engine.made == std::vector<std::string>{viaDial, viaDial, "2001", "+5511988887777"});

        // O Transferir agora, do mesmo jeito (a central recusa cada um: a ligacao continua para o proximo).
        for (const char* transfer : {R"({"v":1,"cmd":"transfer","numero":"+55 11 98888-7777","contato":true})",
                                     R"({"v":1,"cmd":"transfer","numero":"2001","contato":true})",
                                     R"({"v":1,"cmd":"transfer","numero":"+55 11 98888-7777"})"}) {
            h.Send(transfer);
            h.app->OnTransfer(10, 486);
            h.Run();
        }
        std::vector<std::string> transfers;   // "<id> <numero>"
        for (const auto& asked : h.engine.transfers) {
            transfers.push_back(std::to_string(asked.first) + " " + asked.second);
        }
        CHECK(transfers == std::vector<std::string>{"10 " + viaDial, "10 2001", "10 +5511988887777"});
    }
}

TEST_CASE("denied then granted shows the list without restarting") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    // A aba Contatos abre: o hospedeiro le a agenda e pede a permissao; a pessoa nega. Fora da concedida, a lista e
    // vazia, tambem se o hospedeiro mandar os contatos.
    h.Send(kContactsOpened);
    CHECK(h.host == std::vector<std::string>{"readAgenda"});
    h.app->SetAgenda(AgendaPermission::Denied, SampleAgenda());
    h.Run();
    CHECK(h.State()["agenda"] == json({{"permissao", "negada"}, {"vez", 1}, {"quantos", 0}}));
    CHECK(LastAgenda(h) == json({{"v", 1}, {"type", "agenda"}, {"vez", 1}, {"contatos", json::array()}}));
    // Sem a permissao, nenhum nome vem da agenda.
    h.app->OnIncomingCall(4, "011988887777", "Central");
    h.Run();
    CHECK(h.State()["ligacao"]["top"]["name"] == "Central");
    h.time.Advance(1000);
    h.app->OnCallState(4, CallState::Disconnected, 487);
    h.Run();
    CHECK(h.State()["recentes"][0]["nome"] == "Central");

    // O Permitir: o hospedeiro abre os Ajustes do iPhone. A pessoa da a permissao e volta ao app, e o hospedeiro manda
    // a lista: a aba mostra a lista e os nomes valem, no mesmo app (sem abrir de novo). (A perdida de antes tambem foi
    // ao hospedeiro, no aviso do iPhone: com o numero, sem a permissao.)
    h.Send(kAllowContacts);
    CHECK(h.host == std::vector<std::string>{"readAgenda", "missedCall Liga\xc3\xa7\xc3\xa3o perdida de 011988887777",
                                             "allowContacts"});
    h.posts.clear();
    h.app->SetAgenda(AgendaPermission::Granted, SampleAgenda());
    h.Run();
    REQUIRE(h.posts.size() == 2);
    CHECK(h.posts[0] == SampleAgendaMessage(2));
    CHECK(h.State()["agenda"] == GrantedSummary(2));
    CHECK(h.State()["recentes"][0]["nome"] == "Ana Souza");
    h.time.Advance(1000);
    h.app->OnIncomingCall(5, "011988887777", "Central");
    h.Run();
    CHECK(h.State()["ligacao"]["top"]["name"] == "Ana Souza");
    h.app->OnCallState(5, CallState::Disconnected, 487);
    h.Run();
    // A pagina que recarrega recebe a lista de agora; nada recomecou (a conta registrou uma vez so).
    h.posts.clear();
    h.Send(kReady);
    REQUIRE(h.posts.size() >= 2);
    CHECK(h.posts[1] == SampleAgendaMessage(2));
    CHECK(h.port.accounts.size() == 1);

    // A permissao tirada de novo nos Ajustes: a lista sai, e os nomes voltam a ser os da central.
    h.app->SetAgenda(AgendaPermission::Denied, {});
    h.Run();
    CHECK(h.State()["agenda"] == json({{"permissao", "negada"}, {"vez", 3}, {"quantos", 0}}));
    CHECK(h.State()["recentes"][0]["nome"] == "Central");
}

TEST_CASE("contactsOpened and allowContacts call the host hooks") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    const size_t posts = h.posts.size();
    const std::map<std::string, std::string> disk = h.files.files;
    h.logs.clear();
    // A cada vez que a aba Contatos abre, o hospedeiro le a agenda; o Permitir pede a permissao (ou abre os Ajustes).
    h.Send(kContactsOpened);
    CHECK(h.host == std::vector<std::string>{"readAgenda"});
    h.Send(kContactsOpened);
    h.Send(kAllowContacts);
    CHECK(h.host == std::vector<std::string>{"readAgenda", "readAgenda", "allowContacts"});
    // So os ganchos (a resposta vem pelo SetAgenda): o estado e o disco ficam como estavam, e o diagnostico sem linha.
    CHECK(h.posts.size() == posts);
    CHECK(h.files.files == disk);
    CHECK(h.logs.empty());

    // No Windows, recusados: nenhum gancho.
    Harness pc;
    pc.StartRegistered();
    pc.Send(kContactsOpened);
    pc.Send(kAllowContacts);
    CHECK(pc.host.empty());
    CHECK(pc.Logged("comando recusado no modo Windows: contactsOpened"));
    CHECK(pc.Logged("comando recusado no modo Windows: allowContacts"));
}

TEST_CASE("the diagnostics never carry agenda names or numbers") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.engine.nextCallId = 100;
    // Tudo o que passa pela agenda: as tres permissoes, os dois comandos, o ready, os nomes numa perdida, numa atendida
    // e numa feita, e os Recentes.
    for (const AgendaPermission permission :
         {AgendaPermission::Pending, AgendaPermission::Denied, AgendaPermission::Granted}) {
        h.app->SetAgenda(permission, SampleAgenda());
    }
    h.Run();
    h.Send(kContactsOpened);
    h.Send(kAllowContacts);
    h.Send(kReady);
    h.app->OnIncomingCall(4, "011988887777", "Central");
    h.Run();
    h.time.Advance(1000);
    h.app->OnCallState(4, CallState::Disconnected, 487);
    h.Run();
    h.app->OnIncomingCall(5, "2003", "Central");
    h.Run();
    h.Send(R"({"v":1,"cmd":"answer"})");
    h.app->OnCallState(5, CallState::Confirmed, 200);
    h.app->OnCallState(5, CallState::Disconnected, 200);
    h.Run();
    h.Send(R"({"v":1,"cmd":"dial","numero":"(11) 3333-4040","contato":true})");
    h.app->OnCallState(100, CallState::Disconnected, 486);
    h.Run();
    h.Send(R"({"v":1,"cmd":"viewRecents"})");
    const json recentes = h.State()["recentes"];
    REQUIRE(recentes.size() == 3);
    CHECK(recentes[2]["nome"] == "Ana Souza");   // os nomes foram a interface

    // O diagnostico so com a contagem e a permissao.
    CHECK(h.Logged("agenda: 0 contatos, permissao pendente"));
    CHECK(h.Logged("agenda: 0 contatos, permissao negada"));
    CHECK(h.Logged("agenda: 3 contatos, permissao concedida"));
    const std::vector<std::string> agenda = {"Ana",  "Souza", "\xc3\x89lcio", "Matos", "Sem Numero", "98888",
                                             "7777", "2003",  "97777",        "6666",  "3333",       "4040"};
    for (const std::string& line : h.logs) {
        INFO(line);
        for (const std::string& part : agenda) CHECK(line.find(part) == std::string::npos);
    }
    // E os nomes da agenda nao vao ao disco (spec do iPhone, 6.4: so na memoria): os Recentes guardam o da central.
    for (const auto& file : h.files.files) {
        INFO(file.first);
        for (const char* name : {"Ana", "\xc3\x89lcio", "Matos", "Sem Numero"}) {
            CHECK(file.second.find(name) == std::string::npos);
        }
    }
}

// Os bipes, a rota de audio, a perdida e o abrir dos Recentes (spec do iPhone, 7.7 a 7.9).
namespace {

// A mensagem abrir do toque no aviso da perdida, no texto exato do contrato.
std::string OpenRecentsText() { return R"({"v":1,"type":"abrir","tela":"recentes"})"; }

std::string KeyTone(const std::string& key) { return R"({"v":1,"cmd":"keyTone","tecla":")" + key + R"("})"; }

std::string SetBipeTecla(bool on) {
    return std::string(R"({"v":1,"cmd":"setSetting","chave":"bipeTecla","valor":)") + (on ? "true" : "false") + "}";
}

// "Ligacao perdida de <quem>": o texto do aviso de 2 s, que o controlador monta.
std::string Missed(const std::string& who) { return "Liga\xc3\xa7\xc3\xa3o perdida de " + who; }

// Quantas vezes o gancho foi chamado (o registro dele no h.host).
size_t Calls(const Harness& h, const std::string& call) {
    return static_cast<size_t>(std::count(h.host.begin(), h.host.end(), call));
}

// Os textos do aviso da perdida do iPhone (o gancho missedCall), na ordem.
std::vector<std::string> MissedCalls(const Harness& h) {
    const std::string prefix = "missedCall ";
    std::vector<std::string> out;
    for (const std::string& call : h.host) {
        if (call.compare(0, prefix.size(), prefix) == 0) out.push_back(call.substr(prefix.size()));
    }
    return out;
}

// Os tipos das mensagens para a interface, a partir da de indice from, na ordem.
std::vector<std::string> TypesSince(const Harness& h, size_t from) {
    std::vector<std::string> out;
    for (size_t i = from; i < h.posts.size(); ++i) out.push_back(json::parse(h.posts[i])["type"]);
    return out;
}

}  // namespace

TEST_CASE("bipeTecla is on by default, survives a restart and setSetting changes it") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    CHECK(h.State()["config"] == json({{"bipeFim", true}, {"bipeTecla", true}}));   // de fabrica, ligado

    // O setSetting o desliga: o estado e o config.json (bipe_tecla), sem mexer no bipe do fim, sem gancho e sem linha
    // no diagnostico.
    h.logs.clear();
    h.Send(SetBipeTecla(false));
    CHECK(h.State()["config"] == json({{"bipeFim", true}, {"bipeTecla", false}}));
    CHECK(h.File("dados/config.json")["bipe_tecla"] == false);
    CHECK(h.File("dados/config.json")["bipe_fim"] == true);
    CHECK(h.host.empty());
    CHECK(h.logs.empty());

    // A proxima abertura le o config.json: continua desligado. O bipeFim e outra chave.
    h.Restart();
    CHECK(h.State()["config"] == json({{"bipeFim", true}, {"bipeTecla", false}}));
    h.Send(R"({"v":1,"cmd":"setSetting","chave":"bipeFim","valor":false})");
    CHECK(h.State()["config"] == json({{"bipeFim", false}, {"bipeTecla", false}}));
    CHECK(h.File("dados/config.json")["bipe_tecla"] == false);

    // Ligado de novo, tambem na abertura seguinte.
    h.Send(SetBipeTecla(true));
    CHECK(h.File("dados/config.json")["bipe_tecla"] == true);
    h.Restart();
    CHECK(h.State()["config"] == json({{"bipeFim", false}, {"bipeTecla", true}}));

    // Desligado, e depois o config.json sem a chave (o de antes desta versao) ou com um valor que nao e booleano:
    // ligado.
    h.Send(SetBipeTecla(false));
    json config = h.File("dados/config.json");
    REQUIRE(config["bipe_tecla"] == false);
    config.erase("bipe_tecla");
    h.files.files["dados/config.json"] = config.dump();
    h.Restart();
    CHECK(h.State()["config"]["bipeTecla"] == true);
    config["bipe_tecla"] = "desligado";
    h.files.files["dados/config.json"] = config.dump();
    h.Restart();
    CHECK(h.State()["config"]["bipeTecla"] == true);
}

TEST_CASE("keyTone calls the host only with bipeTecla, with inCall during a call") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    // Sem ligacao: cada tecla vai ao hospedeiro (inCall false), e so isso: nenhuma mensagem, nada no disco, nenhum dtmf
    // e nenhuma linha no diagnostico (as teclas sao o numero que a pessoa digita).
    const std::string before = Effects(h);
    h.logs.clear();
    std::vector<std::string> beeps;
    for (const char key : std::string("0123456789*#")) {
        h.Send(KeyTone(std::string(1, key)));
        beeps.push_back(std::string("keyTone ") + key);
    }
    CHECK(h.host == beeps);
    h.host.clear();
    CHECK(Effects(h) == before);
    CHECK(h.logs.empty());

    // Com uma ligacao (a feita chamando, e depois em andamento), inCall true. O dtmf e o comando de sempre: o bipe nao
    // manda nada ao motor.
    h.Send(R"({"v":1,"cmd":"dial","numero":"2002"})");
    h.Send(KeyTone("1"));
    h.app->OnCallState(10, CallState::Confirmed, 200);
    h.Run();
    h.Send(R"({"v":1,"cmd":"dtmf","digitos":"5"})");
    h.Send(KeyTone("5"));
    CHECK(h.host == std::vector<std::string>{"keyTone 1 na ligacao", "keyTone 5 na ligacao"});
    CHECK(h.engine.dtmfs == std::vector<std::pair<int, std::string>>{{10, "5"}});
    // A ligacao acabou: fora dela de novo.
    h.app->OnCallState(10, CallState::Disconnected, 200);
    h.Run();
    h.host.clear();
    h.Send(KeyTone("2"));
    CHECK(h.host == std::vector<std::string>{"keyTone 2"});

    // Com o bipeTecla desligado, nenhum bipe (a interface que ainda nao viu o estado novo), tambem na ligacao.
    h.Send(SetBipeTecla(false));
    h.host.clear();
    h.logs.clear();
    h.Send(KeyTone("3"));
    h.Send(R"({"v":1,"cmd":"dial","numero":"2003"})");
    h.Send(KeyTone("4"));
    CHECK(h.host.empty());
    CHECK(h.logs.empty());
    h.app->OnCallState(11, CallState::Disconnected, 486);
    h.Run();
    // Ligado de novo, volta.
    h.Send(SetBipeTecla(true));
    h.host.clear();
    h.Send(KeyTone("#"));
    CHECK(h.host == std::vector<std::string>{"keyTone #"});

    // Outra tecla, ou sem ela: recusada na leitura do comando, com a linha de sempre (sem a tecla) e sem o bipe.
    const std::string badKey = "comando ignorado: keyTone: a tecla precisa ser de 0 a 9, * ou #";
    const std::vector<std::pair<std::string, std::string>> refused = {
        {KeyTone("+"), badKey},
        {KeyTone("55"), badKey},
        {KeyTone("a"), badKey},
        {KeyTone(""), badKey},
        {KeyTone("5 "), badKey},
        {R"({"v":1,"cmd":"keyTone","tecla":5})", "comando ignorado: keyTone: o campo tecla precisa ser texto"},
        {R"({"v":1,"cmd":"keyTone"})", "comando ignorado: keyTone: falta o campo tecla"},
    };
    h.host.clear();
    for (const auto& command : refused) {
        INFO(command.first);
        h.logs.clear();
        h.Send(command.first);
        CHECK(h.logs == std::vector<std::string>{command.second});
    }
    CHECK(h.host.empty());
}

TEST_CASE("the end beep goes to the host hook, not to a ring message") {
    // A regra do ring fim do Windows ("the end beep plays only for answered calls with no other call left"), com o
    // gancho no lugar da mensagem.
    Harness h(Platform::IPhone);
    h.StartRegistered();
    // A feita que nao completou, a recebida perdida e a recusada: nada.
    h.Send(R"({"v":1,"cmd":"dial","numero":"2002"})");
    h.app->OnCallState(10, CallState::Disconnected, 486);
    h.app->OnIncomingCall(20, "2003", "");
    h.app->OnCallState(20, CallState::Disconnected, 487);
    h.app->OnIncomingCall(21, "2003", "");
    h.Run();
    h.Send(R"({"v":1,"cmd":"reject"})");
    h.app->OnCallState(21, CallState::Disconnected, 486);
    h.Run();
    CHECK(Calls(h, "endBeep") == 0);

    // A atendida acaba com a segunda tocando: nada; a segunda e perdida: nada.
    h.Send(R"({"v":1,"cmd":"dial","numero":"2002"})");
    h.app->OnCallState(11, CallState::Confirmed, 200);
    h.app->OnIncomingCall(22, "2004", "");
    h.Run();
    h.Send(R"({"v":1,"cmd":"hangup","id":11})");
    h.app->OnCallState(11, CallState::Disconnected, 200);
    h.Run();
    CHECK(Calls(h, "endBeep") == 0);
    h.app->OnCallState(22, CallState::Disconnected, 487);
    h.Run();
    CHECK(Calls(h, "endBeep") == 0);

    // A atendida que acaba sem outra: o bipe vai ao hospedeiro, pela fila de comandos (nunca na thread do motor).
    h.Send(R"({"v":1,"cmd":"dial","numero":"2002"})");
    h.app->OnCallState(12, CallState::Confirmed, 200);
    h.Run();
    h.app->OnCallState(12, CallState::Disconnected, 200);
    CHECK(Calls(h, "endBeep") == 0);
    h.Run();
    CHECK(Calls(h, "endBeep") == 1);

    // Duas atendidas: a primeira que acaba nao bipa (a outra continua); a ultima, sim.
    h.Send(R"({"v":1,"cmd":"dial","numero":"2002"})");
    h.app->OnCallState(13, CallState::Confirmed, 200);
    h.Run();
    h.Send(R"({"v":1,"cmd":"dial","numero":"2005"})");
    h.app->OnCallState(14, CallState::Confirmed, 200);
    h.Run();
    h.app->OnCallState(14, CallState::Disconnected, 200);   // o outro lado desligou
    h.Run();
    CHECK(Calls(h, "endBeep") == 1);
    h.Send(R"({"v":1,"cmd":"hangup","id":13})");          // a propria pessoa desligou
    h.app->OnCallState(13, CallState::Disconnected, 200);
    h.Run();
    CHECK(Calls(h, "endBeep") == 2);

    // A conferencia: as duas acabam juntas, um bipe so.
    h.Send(R"({"v":1,"cmd":"dial","numero":"2002"})");
    h.app->OnCallState(15, CallState::Confirmed, 200);
    h.Run();
    h.Send(R"({"v":1,"cmd":"dial","numero":"2005"})");
    h.app->OnCallState(16, CallState::Confirmed, 200);
    h.Run();
    h.Send(R"({"v":1,"cmd":"join"})");
    h.Send(R"({"v":1,"cmd":"hangup"})");
    h.app->OnCallState(15, CallState::Disconnected, 200);
    h.app->OnCallState(16, CallState::Disconnected, 200);
    h.Run();
    CHECK(Calls(h, "endBeep") == 3);

    // A recebida atendida tambem bipa; o bipe nao volta no ready.
    h.app->OnIncomingCall(23, "2006", "");
    h.Run();
    h.Send(R"({"v":1,"cmd":"answer"})");
    h.app->OnCallState(23, CallState::Confirmed, 200);
    h.app->OnCallState(23, CallState::Disconnected, 200);
    h.Run();
    CHECK(Calls(h, "endBeep") == 4);
    h.Send(kReady);
    CHECK(Calls(h, "endBeep") == 4);

    // O bipeTecla nao cala o bipe do fim; o bipeFim desligado, sim.
    h.Send(SetBipeTecla(false));
    h.Send(R"({"v":1,"cmd":"dial","numero":"2002"})");
    h.app->OnCallState(17, CallState::Confirmed, 200);
    h.app->OnCallState(17, CallState::Disconnected, 200);
    h.Run();
    CHECK(Calls(h, "endBeep") == 5);
    h.Send(R"({"v":1,"cmd":"setSetting","chave":"bipeFim","valor":false})");
    h.Send(R"({"v":1,"cmd":"dial","numero":"2002"})");
    h.app->OnCallState(18, CallState::Confirmed, 200);
    h.app->OnCallState(18, CallState::Disconnected, 200);
    h.Run();
    CHECK(Calls(h, "endBeep") == 5);

    // Nenhuma mensagem ring chegou a interface, nem a do fim.
    CHECK(h.Messages("ring").empty());
}

TEST_CASE("no ring message reaches the interface on the iPhone") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.app->SetAgenda(AgendaPermission::Granted, SampleAgenda());
    h.Run();
    // A recebida toca (no Windows, o ring completo): quem toca e a tela de chamada do iPhone.
    h.app->OnIncomingCall(4, "2002", "Fulano");
    h.Run();
    REQUIRE(h.State()["ligacao"]["top"]["phase"] == "ringing");
    // O ready com ela tocando: o estado e a agenda, nada de toque.
    size_t from = h.posts.size();
    h.Send(kReady);
    CHECK(TypesSince(h, from) == std::vector<std::string>{"state", "agenda", "janela"});
    CHECK(h.State()["ligacao"]["top"]["phase"] == "ringing");

    // Atendida, e uma segunda toca (no Windows, o ring espera); o ready de novo.
    h.Send(R"({"v":1,"cmd":"answer"})");
    h.app->OnCallState(4, CallState::Confirmed, 200);
    h.app->OnIncomingCall(5, "2003", "");
    h.Run();
    REQUIRE(h.State()["ligacao"]["secondKind"] == "ringing");
    from = h.posts.size();
    h.Send(kReady);
    CHECK(TypesSince(h, from) == std::vector<std::string>{"state", "agenda", "janela"});

    // A segunda recusada e a primeira desligada (no Windows, o ring parar), e o ready sem ligacao.
    h.Send(R"({"v":1,"cmd":"reject"})");
    h.app->OnCallState(5, CallState::Disconnected, 486);
    h.Send(R"({"v":1,"cmd":"hangup"})");
    h.app->OnCallState(4, CallState::Disconnected, 200);
    h.Run();
    CHECK(h.State()["ligacao"].is_null());
    from = h.posts.size();
    h.Send(kReady);
    CHECK(TypesSince(h, from) == std::vector<std::string>{"state", "agenda", "janela"});

    // Em nenhum momento um ring: nem o completo, nem o espera, nem o parar.
    CHECK(h.Messages("ring").empty());
}

TEST_CASE("SetAudioRoute changes rotaAudio and audioRoute asks the host") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    CHECK(h.State()["rotaAudio"] == "");   // sem saber
    // O botao Audio da ligacao: o hospedeiro mostra a escolha do iPhone, e so (a saida escolhida volta pelo
    // SetAudioRoute): nenhuma mensagem.
    h.Send(R"({"v":1,"cmd":"dial","numero":"2002"})");
    h.app->OnCallState(10, CallState::Confirmed, 200);
    h.Run();
    const size_t posts = h.posts.size();
    h.logs.clear();
    h.Send(R"({"v":1,"cmd":"audioRoute"})");
    CHECK(h.host == std::vector<std::string>{"chooseAudioRoute"});
    CHECK(h.posts.size() == posts);

    // A saida que a pessoa escolheu (ou a trocada fora do app) so vai para a fila; nela, o estado com a rotaAudio.
    h.app->SetAudioRoute("Viva-voz");
    CHECK(h.posts.size() == posts);
    h.Run();
    REQUIRE(h.posts.size() == posts + 1);
    CHECK(h.State()["rotaAudio"] == "Viva-voz");
    // A mesma de novo: nada sai.
    h.app->SetAudioRoute("Viva-voz");
    h.Run();
    CHECK(h.posts.size() == posts + 1);
    // Um fone que liga, o alto-falante do ouvido e "" (sem saber).
    for (const char* route : {"Fone de Teste", "iPhone", ""}) {
        h.app->SetAudioRoute(route);
        h.Run();
        CHECK(h.State()["rotaAudio"] == route);
    }
    // Nenhuma linha no diagnostico: nem a do botao, nem a da saida (o nome de um fone pode levar o nome de uma pessoa).
    CHECK(h.logs.empty());

    // Sem ligacao tambem; a rota so fica na memoria: nada no disco, e a proxima abertura nao sabe a saida ate o
    // hospedeiro mandar.
    h.app->OnCallState(10, CallState::Disconnected, 200);
    h.Run();
    h.app->SetAudioRoute("Fone de Teste");
    h.Run();
    CHECK(h.State()["rotaAudio"] == "Fone de Teste");
    for (const auto& file : h.files.files) {
        INFO(file.first);
        CHECK(file.second.find("Fone de Teste") == std::string::npos);
        CHECK(file.second.find("Viva-voz") == std::string::npos);
    }
    h.Restart();
    CHECK(h.State()["rotaAudio"] == "");

    // No Windows, nada: nenhuma mensagem, o estado sem a rotaAudio, e a linha no diagnostico.
    Harness pc;
    pc.StartRegistered();
    const std::string before = Effects(pc);
    pc.logs.clear();
    pc.app->SetAudioRoute("Viva-voz");
    pc.Run();
    CHECK(Effects(pc) == before);
    CHECK(pc.logs == std::vector<std::string>{"rota de audio: recusada no modo Windows"});
    CHECK_FALSE(pc.State().contains("rotaAudio"));
}

TEST_CASE("a missed call calls missedCall with the text, but not with do not disturb") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.engine.nextCallId = 100;   // a feita, longe dos ids das recebidas
    h.app->SetAgenda(AgendaPermission::Granted, SampleAgenda());
    h.Run();
    // Quem ligou desistiu: o aviso de 2 s, como hoje, e o aviso do iPhone com o mesmo texto (com o nome da agenda),
    // pela fila de comandos (nunca na thread do motor).
    h.app->OnIncomingCall(4, "011988887777", "Central");
    h.Run();
    h.time.Advance(1000);
    h.app->OnCallState(4, CallState::Disconnected, 487);
    CHECK(MissedCalls(h).empty());
    h.Run();
    CHECK(LastToast(h) == kMissedAna);
    CHECK(MissedCalls(h) == std::vector<std::string>{kMissedAna});

    // Sem o nome da agenda, o numero: o mesmo texto do aviso de 2 s.
    h.time.Advance(1000);
    h.app->OnIncomingCall(5, "3001", "Central");
    h.Run();
    h.app->OnCallState(5, CallState::Disconnected, 487);
    h.Run();
    CHECK(LastToast(h) == Missed("3001"));
    CHECK(MissedCalls(h) == std::vector<std::string>{kMissedAna, Missed("3001")});

    // Ocupado com outra ligacao: a que chega com a feita ainda chamando, e a que o motor recusou sozinho.
    h.time.Advance(1000);
    h.Send(R"({"v":1,"cmd":"dial","numero":"2002"})");
    h.app->OnIncomingCall(6, "2003", "Central");
    h.Run();
    CHECK(h.engine.rejects == std::vector<int>{6});
    h.app->OnRejectedBusy("21977776666", "Central");
    h.Run();
    CHECK(MissedCalls(h) == std::vector<std::string>{kMissedAna, Missed("3001"), kMissedAna, Missed("21977776666")});
    h.app->OnCallState(100, CallState::Disconnected, 486);
    h.Run();

    // A atendida e a recusada pela pessoa: nenhum aviso.
    h.time.Advance(1000);
    h.app->OnIncomingCall(7, "2003", "Central");
    h.Run();
    h.Send(R"({"v":1,"cmd":"answer"})");
    h.app->OnCallState(7, CallState::Confirmed, 200);
    h.app->OnCallState(7, CallState::Disconnected, 200);
    h.app->OnIncomingCall(8, "2003", "Central");
    h.Run();
    h.Send(R"({"v":1,"cmd":"reject"})");
    h.app->OnCallState(8, CallState::Disconnected, 486);
    h.Run();
    CHECK(MissedCalls(h).size() == 4);

    // Com o Nao perturbe: ocupado, e a perdida nos Recentes, sem tocar e sem aviso (nem o de 2 s, nem o do iPhone),
    // tambem a que o motor recusou sozinho.
    h.Send(R"({"v":1,"cmd":"setDnd","on":true})");
    const size_t toasts = h.Toasts().size();
    const size_t recents = h.State()["recentes"].size();
    h.time.Advance(1000);
    h.app->OnIncomingCall(9, "011988887777", "Central");
    h.Run();
    CHECK(h.engine.rejects == std::vector<int>{6, 8, 9});   // o ocupado, a recusada pela pessoa e o Nao perturbe
    CHECK(h.State()["ligacao"].is_null());
    h.app->OnRejectedBusy("011988887777", "Central");
    h.Run();
    const json state = h.State();
    REQUIRE(state["recentes"].size() == recents + 2);
    CHECK(state["recentes"][0]["tipo"] == "perdida");
    CHECK(state["recentes"][1]["tipo"] == "perdida");
    CHECK(h.Toasts().size() == toasts);
    CHECK(MissedCalls(h).size() == 4);

    // A que ja tocava quando o Nao perturbe ligou continua tocando: quem ligou desistiu, e ela tem os dois avisos
    // (tocou).
    h.Send(R"({"v":1,"cmd":"setDnd","on":false})");
    h.time.Advance(1000);
    h.app->OnIncomingCall(12, "2003", "Central");
    h.Run();
    h.Send(R"({"v":1,"cmd":"setDnd","on":true})");
    h.app->OnCallState(12, CallState::Disconnected, 487);
    h.Run();
    CHECK(LastToast(h) == kMissedAna);
    CHECK(MissedCalls(h) ==
          std::vector<std::string>{kMissedAna, Missed("3001"), kMissedAna, Missed("21977776666"), kMissedAna});

    // No Windows, so o aviso de 2 s.
    Harness pc;
    pc.StartRegistered();
    pc.app->OnIncomingCall(4, "2002", "Central");
    pc.Run();
    pc.app->OnCallState(4, CallState::Disconnected, 487);
    pc.Run();
    CHECK(pc.Toasts() == std::vector<std::string>{Missed("2002")});
    CHECK(pc.host.empty());
}

TEST_CASE("OpenRecents sends the abrir message on the iPhone and nothing on Windows") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.Send(kReady);
    // O toque no aviso da perdida so vai para a fila; nela, a mensagem abrir, sozinha (o estado nao muda), sem linha no
    // diagnostico.
    const size_t posts = h.posts.size();
    h.logs.clear();
    h.app->OpenRecents();
    CHECK(h.posts.size() == posts);
    h.Run();
    REQUIRE(h.posts.size() == posts + 1);
    CHECK(h.posts.back() == OpenRecentsText());
    CHECK(h.logs.empty());
    // A cada toque, uma; o ready seguinte nao a repete.
    h.app->OpenRecents();
    h.Run();
    CHECK(h.Messages("abrir").size() == 2);
    const size_t from = h.posts.size();
    h.Send(kReady);
    CHECK(TypesSince(h, from) == std::vector<std::string>{"state", "janela"});

    // No Windows, nada, tambem antes do ready (que entao nao leva nenhum abrir): so a linha no diagnostico.
    Harness pc;
    pc.StartRegistered();
    const std::string before = Effects(pc);
    pc.logs.clear();
    pc.app->OpenRecents();
    pc.Run();
    CHECK(Effects(pc) == before);
    CHECK(pc.logs == std::vector<std::string>{"abrir os recentes: recusado no modo Windows"});
    pc.Send(kReady);
    pc.app->OpenRecents();
    pc.Run();
    CHECK(pc.Messages("abrir").empty());
}

TEST_CASE("an abrir asked before the ready goes in the ready, after the state and the agenda") {
    // O app que o iOS tinha fechado abre pelo toque no aviso: o OpenRecents chega antes de a pagina carregar (antes do
    // primeiro ready).
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.app->SetAgenda(AgendaPermission::Granted, SampleAgenda());
    h.app->OpenRecents();
    h.app->OpenRecents();   // dois toques: um abrir so
    h.Run();
    CHECK(h.Messages("abrir").empty());
    // O ready: o estado, a agenda, a janela e o abrir, nessa ordem (docs/ponte-windows.md, "O modo iPhone").
    h.posts.clear();
    h.Send(kReady);
    REQUIRE(h.posts.size() == 4);
    CHECK(json::parse(h.posts[0])["type"] == "state");
    CHECK(h.posts[1] == SampleAgendaMessage(1));
    CHECK(h.posts[2] == R"({"v":1,"type":"janela","frente":false})");
    CHECK(h.posts[3] == OpenRecentsText());
    // Uma vez so: a pagina que recarrega depois nao volta aos Recentes.
    h.posts.clear();
    h.Send(kReady);
    CHECK(TypesSince(h, 0) == std::vector<std::string>{"state", "agenda", "janela"});

    // Sem nenhuma agenda desde a abertura (vez 0): o estado e o abrir. O toque aqui chega ate antes da abertura.
    Harness cold(Platform::IPhone);
    cold.app->OpenRecents();
    cold.StartRegistered();
    cold.posts.clear();
    cold.Send(kReady);
    REQUIRE(cold.posts.size() == 3);
    CHECK(json::parse(cold.posts[0])["type"] == "state");
    CHECK(json::parse(cold.posts[1])["type"] == "janela");
    CHECK(cold.posts[2] == OpenRecentsText());
}

TEST_CASE("no update message reaches the interface on the iPhone") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.Send(kReady);
    // Uma oferta (o hospedeiro do iPhone nao tem atualizador: a atualizacao e a da App Store) nao vai a interface nem
    // fica guardada: so a linha no diagnostico.
    const std::string before = Effects(h);
    h.logs.clear();
    h.app->OfferUpdate("1.0.1", "Notas da vers\xc3\xa3o");
    h.Run();
    CHECK(Effects(h) == before);
    CHECK(h.logs == std::vector<std::string>{"atualizacao: recusada no modo iPhone"});
    // O ready nao a repete: so o estado.
    const size_t from = h.posts.size();
    h.Send(kReady);
    CHECK(TypesSince(h, from) == std::vector<std::string>{"state", "janela"});
    // As respostas sao comandos do PC (recusados), e o gancho da resposta nunca e chamado.
    h.Send(R"({"v":1,"cmd":"updateNow"})");
    h.Send(R"({"v":1,"cmd":"updateLater"})");
    CHECK(h.host.empty());
    CHECK(h.Messages("update").empty());
}

namespace {

// O chat no iPhone (docs/ponte-windows.md, "O chat no iPhone"): a chave inventada (43 de [A-Za-z0-9_-]), a empresa e o
// id de um arquivo (32 de [0-9a-f]), nunca de verdade.
const char* const kChatKey = "Chave_de-teste-inventada-0123456789-ABCDxyz";
const char* const kChatCompany = "ACME Com\xc3\xa9rcio Ltda";
const char* const kChatFile = "0123456789abcdef0123456789abcdef";
const char* const kChatFileName = "Pedido 123.pdf";

std::string ChatLinkCommand() {
    return json({{"v", 1}, {"cmd", "chatLink"}, {"chave", kChatKey}, {"empresa", kChatCompany}}).dump();
}
std::string ChatDownloadCommand(const char* acao) {
    json command = {{"v", 1}, {"cmd", "chatDownload"}, {"arquivo", kChatFile}, {"nome", kChatFileName}};
    if (acao) command["acao"] = acao;
    return command.dump();
}
// O ultimo gancho chamado (o teste falha sem nenhum).
std::string LastHost(const Harness& h) {
    REQUIRE_FALSE(h.host.empty());
    return h.host.back();
}
std::string ChatFileCall(const std::string& acao) {
    return std::string("chatFile ") + kChatFile + " | " + kChatFileName + " | " + kChatKey + " | " + acao;
}

}  // namespace

TEST_CASE("the iPhone state has the chat with the iPhone name") {
    Harness h(Platform::IPhone);
    h.SeedAccount(L"pbx.example.com", L"2001", L"segredo", true);
    h.Start();
    // Antes do registro: fora do chat, com o nome que o hospedeiro deu ao aparelho.
    CHECK(h.State()["chat"] == json({{"ligado", false},
                                     {"empresa", ""},
                                     {"computador", "iPhone"},
                                     {"contaConectada", false}}));
    // O registro da conta poe o par servidor|ramal no chat.json (pelo cifrador), como no Windows.
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    CHECK(h.State()["chat"]["contaConectada"] == true);
    CHECK(h.files.files.count("dados/chat.json") == 1);
}

TEST_CASE("the six chat commands work on the iPhone") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    // O chatKey fora do chat: a chave e a empresa vazias.
    h.Send(R"({"v":1,"cmd":"chatKey"})");
    CHECK(h.posts.back() == R"({"v":1,"type":"chatChave","chave":"","empresa":""})");
    // O chatLink liga, e a chave vai ao chat.json pelo cifrador (nunca as claras).
    h.Send(ChatLinkCommand());
    CHECK(h.State()["chat"]["ligado"] == true);
    CHECK(h.State()["chat"]["empresa"] == kChatCompany);
    REQUIRE(h.files.files.count("dados/chat.json") == 1);
    CHECK(h.files.files["dados/chat.json"].find(kChatKey) == std::string::npos);
    h.Send(R"({"v":1,"cmd":"chatKey"})");
    CHECK(json::parse(h.posts.back()) == json({{"v", 1}, {"type", "chatChave"}, {"chave", kChatKey},
                                                {"empresa", kChatCompany}}));
    // O aviso vai ao hospedeiro; com o Nao perturbe, nada, e a linha do aviso calado.
    h.Send(json({{"v", 1}, {"cmd", "chatNotify"}, {"conversa", 7}, {"titulo", "Ana Souza"}, {"texto", "Bom dia"}})
               .dump());
    CHECK(LastHost(h) == "chatNotice 7 Ana Souza | Bom dia");
    h.Send(R"({"v":1,"cmd":"setDnd","on":true})");
    const size_t calls = h.host.size();
    h.logs.clear();
    h.Send(json({{"v", 1}, {"cmd", "chatNotify"}, {"conversa", 7}, {"titulo", "Ana Souza"}, {"texto", "Oi"}}).dump());
    CHECK(h.host.size() == calls);
    CHECK(h.logs == std::vector<std::string>{"chat: aviso calado (nao perturbe)"});
    // O numero no icone: so quando muda.
    h.Send(R"({"v":1,"cmd":"chatBadge","n":3})");
    CHECK(LastHost(h) == "chatBadge 3");
    h.Send(R"({"v":1,"cmd":"chatBadge","n":3})");
    CHECK(LastHost(h) == "chatBadge 3");
    CHECK(std::count(h.host.begin(), h.host.end(), "chatBadge 3") == 1);
    // O arquivo vai ao chatFile do iPhone, com a acao de fabrica (o chatDownload e do Windows).
    h.Send(ChatDownloadCommand(nullptr));
    CHECK(LastHost(h) == ChatFileCall("abrir"));
    for (const std::string& call : h.host) CHECK(call.rfind("chatDownload", 0) != 0);
    // Fora do chat, o arquivo nao vai.
    h.Send(R"({"v":1,"cmd":"chatUnlink"})");
    CHECK(h.State()["chat"]["ligado"] == false);
    const size_t before = h.host.size();
    h.logs.clear();
    h.Send(ChatDownloadCommand(nullptr));
    CHECK(h.host.size() == before);
    CHECK(h.logs == std::vector<std::string>{"chat: chatDownload ignorado (sem a chave)"});
}

TEST_CASE("a chatLink that cannot be saved on the iPhone shows the iPhone text") {
    // O texto do Android ("este computador" nao vale no iPhone; spec das telas novas, 16).
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.files.failWrites = true;
    h.Send(ChatLinkCommand());
    h.files.failWrites = false;
    CHECK(h.Toasts() == std::vector<std::string>{"N\xc3\xa3o deu para ligar ao chat. Tente de novo."});
    CHECK(h.State()["chat"]["ligado"] == false);
    CHECK(h.Logged("chat.json: a chave do chat nao foi gravada"));
}

TEST_CASE("chatDownload acao on the iPhone and on Windows") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.Send(ChatLinkCommand());
    h.Send(ChatDownloadCommand("salvarNasFotos"));
    CHECK(LastHost(h) == ChatFileCall("salvarNasFotos"));
    h.Send(ChatDownloadCommand("compartilhar"));
    CHECK(LastHost(h) == ChatFileCall("compartilhar"));
    const size_t calls = h.host.size();
    h.logs.clear();
    h.Send(ChatDownloadCommand("imprimir"));
    CHECK(h.host.size() == calls);
    CHECK(h.logs == std::vector<std::string>{"comando ignorado: chatDownload: acao invalida"});
    h.logs.clear();
    h.Send(json({{"v", 1}, {"cmd", "chatDownload"}, {"arquivo", kChatFile}, {"nome", kChatFileName}, {"acao", 1}})
               .dump());
    CHECK(h.host.size() == calls);
    CHECK(h.logs == std::vector<std::string>{"comando ignorado: chatDownload: o campo acao precisa ser texto"});

    // No Windows, so o abrir vale, pelo chatDownload de sempre.
    Harness pc;
    pc.StartRegistered();
    pc.Send(ChatLinkCommand());
    pc.Send(ChatDownloadCommand("abrir"));
    CHECK(LastHost(pc) == std::string("chatDownload ") + kChatFile + " | " + kChatFileName + " | " + kChatKey);
    const size_t pcCalls = pc.host.size();
    pc.logs.clear();
    pc.Send(ChatDownloadCommand("compartilhar"));
    CHECK(pc.host.size() == pcCalls);
    CHECK(pc.logs == std::vector<std::string>{"comando ignorado: chatDownload: acao invalida"});
}

TEST_CASE("chatClearNotices reaches the host on the iPhone and is refused on Windows") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.Send(R"({"v":1,"cmd":"chatClearNotices","conversa":7})");
    CHECK(LastHost(h) == "chatClearNotices 7");
    h.Send(R"({"v":1,"cmd":"chatClearNotices","conversa":0})");
    CHECK(LastHost(h) == "chatClearNotices 0");
    for (const char* bad : {R"({"v":1,"cmd":"chatClearNotices","conversa":-1})",
                            R"({"v":1,"cmd":"chatClearNotices","conversa":"7"})"}) {
        INFO(bad);
        const size_t calls = h.host.size();
        h.logs.clear();
        h.Send(bad);
        CHECK(h.host.size() == calls);
        CHECK(h.logs == std::vector<std::string>{
                            "comando ignorado: chatClearNotices: o campo conversa precisa ser inteiro de 0 para cima"});
    }
    Harness pc;
    pc.StartRegistered();
    const std::string before = Effects(pc);
    pc.logs.clear();
    pc.Send(R"({"v":1,"cmd":"chatClearNotices","conversa":7})");
    CHECK(Effects(pc) == before);
    CHECK(pc.logs == std::vector<std::string>{"comando recusado no modo Windows: chatClearNotices"});
}

TEST_CASE("the window in front and the chat abrir work on the iPhone") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.logs.clear();
    // Antes do primeiro ready (o app aberto pelo toque num aviso): a frente e um abrir so, o do ultimo toque.
    h.app->SetWindowInFront(true);
    h.app->OpenRecents();
    h.app->OpenChat(7);
    h.Run();
    CHECK(h.Messages("abrir").empty());   // a janela vai na hora, como no Windows; o abrir espera o ready
    h.posts.clear();
    h.Send(kReady);
    REQUIRE(h.posts.size() == 3);
    CHECK(json::parse(h.posts[0])["type"] == "state");
    CHECK(h.posts[1] == R"({"v":1,"type":"janela","frente":true})");
    CHECK(h.posts[2] == R"({"v":1,"type":"abrir","tela":"chat","conversa":7})");
    // Depois do ready, na hora.
    h.app->OpenChat(9);
    h.app->SetWindowInFront(false);
    h.Run();
    CHECK(h.posts[h.posts.size() - 2] == R"({"v":1,"type":"abrir","tela":"chat","conversa":9})");
    CHECK(h.posts.back() == R"({"v":1,"type":"janela","frente":false})");
    for (const std::string& line : h.logs) CHECK(line.find("recusad") == std::string::npos);
}

TEST_CASE("the iPhone diagnostics never carry the chat key or the company") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    h.logs.clear();
    h.Send(ChatLinkCommand());
    h.Send(R"({"v":1,"cmd":"chatKey"})");
    h.Send(ChatDownloadCommand("compartilhar"));
    REQUIRE_FALSE(h.logs.empty());
    for (const std::string& line : h.logs) {
        INFO(line);
        CHECK(line.find(kChatKey) == std::string::npos);
        CHECK(line.find("ACME") == std::string::npos);
        CHECK(line.find(kChatFileName) == std::string::npos);
    }
}

TEST_CASE("the meeting commands are refused on the iPhone") {
    Harness h(Platform::IPhone);
    h.StartRegistered();
    // As quatro das reunioes (a etapa 2) e o soVoz, com campos que valem: recusados como os do PC, sem os campos.
    const std::vector<Named> meetingCommands = {
        {"reuniaoNavegador", R"({"v":1,"cmd":"reuniaoNavegador","codigo":"k7q49xwpht",)"
                             R"("passe":"Passe_de-teste-inventado-0123456789-ABCDxyz"})"},
        {"reuniaoPedido", R"({"v":1,"cmd":"reuniaoPedido","pedido":{"id":"8899aabbccddeeff","nome":"Maria Lima",)"
                          R"("assunto":"Planejamento de dezembro"},"escondida":true})"},
        {"reuniaoResposta", R"({"v":1,"cmd":"reuniaoResposta","pedido":"8899aabbccddeeff","resposta":"aceitar"})"},
        {"reuniaoMostrar", R"({"v":1,"cmd":"reuniaoMostrar"})"},
        {"soVoz", R"({"v":1,"cmd":"soVoz","ligado":true})"},
    };
    for (const Named& command : meetingCommands) {
        INFO(command.name);
        const std::string before = Effects(h);
        h.logs.clear();
        h.Send(command.command);
        CHECK(Effects(h) == before);
        CHECK(h.logs == std::vector<std::string>{std::string("comando recusado no modo iPhone: ") + command.name});
    }
    CHECK_FALSE(h.State().contains("reuniao"));
}

// A lista da empresa no iPhone (docs/ponte-windows.md, "A lista da empresa no iPhone"): a que a interface baixa do
// servidor do chat e manda no companyList, guardada com a dona (a ligacao de agora).
namespace {

const char* const kListVersion = "0123456789abcdef0123456789abcdef";
const int64_t kListReadAt = 1793790000000LL;
const char* const kOtherChatKey = "Outra_chave-inventada-0123456789-ABCDEFGHIJ";   // 43 de [A-Za-z0-9_-]
const char* const kSampleListMessage =
    R"({"v":1,"type":"contatosEmpresa","vez":1,"contatos":[{"nome":"Helena Costa","numero":"11911112222",)"
    R"("observacao":"Financeiro"},{"nome":"Igor Mendes","numero":"11933334444","observacao":""}]})";

// O companyList, com a chave com que a interface baixou a lista (a da ligacao de agora, de fabrica).
std::string ListCommand(const json& versao, const json& contatos, const json& lidaEm = kListReadAt,
                        const json& chave = kChatKey) {
    return json({{"v", 1},
                 {"cmd", "companyList"},
                 {"chave", chave},
                 {"versao", versao},
                 {"lidaEm", lidaEm},
                 {"contatos", contatos}})
        .dump();
}
// A lista de exemplo (inventada): a Helena com a observacao e o Igor sem.
json SampleList() {
    return json::array({json({{"nome", "Helena Costa"}, {"numero", "11911112222"}, {"obs", "Financeiro"}}),
                        json({{"nome", "Igor Mendes"}, {"numero", "11933334444"}})});
}
// A lista dos nomes: a Ana tambem na agenda (vale a agenda) e a recepcao (com acento) so na lista.
json NamesList() {
    return json::array({json({{"nome", "Ana da Lista"}, {"numero", "2003"}}),
                        json({{"nome", "Recep\xc3\xa7\xc3\xa3o"}, {"numero", "3001"}})});
}
json ListSummary(int quantos, int vez) {
    return json({{"link", ""}, {"situacao", "ok"}, {"erro", ""}, {"atualizadaEm", kListReadAt}, {"quantos", quantos},
                 {"vez", vez}, {"versao", kListVersion}});
}
json NoListSummary(int vez) {
    return json({{"link", ""}, {"situacao", "nenhuma"}, {"erro", ""}, {"atualizadaEm", 0}, {"quantos", 0},
                 {"vez", vez}, {"versao", ""}});
}
// A ultima contatosEmpresa (o teste falha sem nenhuma).
json LastList(const Harness& h) {
    const std::vector<json> lists = h.Messages("contatosEmpresa");
    REQUIRE_FALSE(lists.empty());
    return lists.back();
}
// Um iPhone com a conta 2001, ligado ao chat com a chave dada.
void LinkedIPhone(Harness& h, const char* key = kChatKey) {
    h.StartRegistered();
    h.Send(json({{"v", 1}, {"cmd", "chatLink"}, {"chave", key}, {"empresa", kChatCompany}}).dump());
}
// Uma recebida do numero, com o nome que a central mandou, que acaba sem atender (uma perdida). O nome da tela.
std::string MissedFrom(Harness& h, int id, const std::string& number, const std::string& central) {
    h.time.Advance(1000);
    h.app->OnIncomingCall(id, number, central);
    h.Run();
    const std::string name = h.State()["ligacao"]["top"]["name"];
    h.time.Advance(1000);
    h.app->OnCallState(id, CallState::Disconnected, 487);
    h.Run();
    return name;
}

}  // namespace

TEST_CASE("companyList stores the list, sends contatosEmpresa and the summary") {
    Harness h(Platform::IPhone);
    LinkedIPhone(h);
    h.logs.clear();
    h.Send(ListCommand(kListVersion, SampleList()));
    CHECK(LastList(h) == json::parse(kSampleListMessage));
    for (const std::string& post : h.posts) {
        if (json::parse(post)["type"] == "contatosEmpresa") CHECK(post == kSampleListMessage);
    }
    CHECK(h.State()["empresa"] == ListSummary(2, 1));
    CHECK(h.logs == std::vector<std::string>{"lista da empresa: 2 contatos (chat)"});
    // O ready a manda de novo, depois da agenda e antes da janela.
    h.app->SetAgenda(AgendaPermission::Granted, SampleAgenda());
    h.Run();
    h.posts.clear();
    h.Send(kReady);
    CHECK(TypesSince(h, 0) == std::vector<std::string>{"state", "agenda", "contatosEmpresa", "janela"});
    CHECK(h.posts[2] == kSampleListMessage);
}

TEST_CASE("the company list names calls after the agenda and before the central name") {
    Harness h(Platform::IPhone);
    LinkedIPhone(h);
    h.app->SetAgenda(AgendaPermission::Granted, SampleAgenda());
    h.Send(ListCommand(kListVersion, NamesList()));
    CHECK(MissedFrom(h, 4, "2003", "Central") == "Ana Souza");
    CHECK(LastToast(h) == kMissedAna);
    CHECK(h.State()["recentes"][0]["nome"] == "Ana Souza");
    CHECK(MissedFrom(h, 5, "3001", "Central") == "Recep\xc3\xa7\xc3\xa3o");
    CHECK(LastToast(h) == "Liga\xc3\xa7\xc3\xa3o perdida de Recep\xc3\xa7\xc3\xa3o");
    CHECK(h.State()["recentes"][0]["nome"] == "Recep\xc3\xa7\xc3\xa3o");
    CHECK(MissedFrom(h, 6, "4000", "Fulano") == "Fulano");
    CHECK(LastToast(h) == "Liga\xc3\xa7\xc3\xa3o perdida de 4000");
    CHECK(h.State()["recentes"][0]["nome"] == "Fulano");
}

TEST_CASE("the stored list names calls after a restart, before any ready") {
    Harness h(Platform::IPhone);
    LinkedIPhone(h);
    h.Send(ListCommand(kListVersion, NamesList()));
    h.Restart();   // o Restart ja abre o app de novo
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    // Sem ready (o app acordado so pela ligacao): o nome da lista guardada.
    h.app->OnIncomingCall(4, "3001", "Central");
    h.Run();
    CHECK(h.State()["ligacao"]["top"]["name"] == "Recep\xc3\xa7\xc3\xa3o");
    h.app->OnCallState(4, CallState::Disconnected, 487);
    h.Run();
    CHECK(h.State()["empresa"] == ListSummary(2, 1));
    h.posts.clear();
    h.Send(kReady);
    REQUIRE(h.Messages("contatosEmpresa").size() == 1);
    CHECK(h.Messages("contatosEmpresa")[0]["vez"] == 1);
    CHECK(h.Messages("contatosEmpresa")[0]["contatos"].size() == 2);
}

TEST_CASE("the list goes away with chatUnlink and with another link") {
    Harness h(Platform::IPhone);
    LinkedIPhone(h);
    h.Send(ListCommand(kListVersion, NamesList()));
    h.logs.clear();
    h.Send(R"({"v":1,"cmd":"chatUnlink"})");
    CHECK(LastList(h) == json::parse(R"({"v":1,"type":"contatosEmpresa","vez":2,"contatos":[]})"));
    CHECK(h.State()["empresa"] == NoListSummary(2));
    CHECK(h.Logged("lista da empresa: apagada (fora do chat)"));
    CHECK(MissedFrom(h, 4, "3001", "Central") == "Central");

    // O chatLink com outra chave tira a lista da ligacao de antes.
    h.Send(json({{"v", 1}, {"cmd", "chatLink"}, {"chave", kChatKey}, {"empresa", kChatCompany}}).dump());
    h.Send(ListCommand(kListVersion, NamesList()));
    h.logs.clear();
    h.Send(json({{"v", 1}, {"cmd", "chatLink"}, {"chave", kOtherChatKey}, {"empresa", kChatCompany}}).dump());
    CHECK(LastList(h)["contatos"] == json::array());
    CHECK(h.State()["empresa"]["situacao"] == "nenhuma");
    CHECK(h.Logged("lista da empresa: apagada (outra ligacao)"));
    CHECK(MissedFrom(h, 5, "3001", "Central") == "Central");

    // O arquivo de outra dona sai na abertura, e o ready nao manda lista.
    h.Send(ListCommand(kListVersion, NamesList(), kListReadAt, kOtherChatKey));   // a dona: a outra chave, a de agora
    {
        json file = h.File("dados/contatos-empresa.json");
        file["dona"] = std::string(64, 'f');
        h.files.files["dados/contatos-empresa.json"] = file.dump();
    }
    h.logs.clear();
    h.Restart();   // o Restart ja abre o app de novo
    CHECK(h.Logged("lista da empresa: apagada (outra ligacao)"));
    h.posts.clear();
    h.Send(kReady);
    CHECK(h.Messages("contatosEmpresa").empty());
    CHECK(h.State()["empresa"]["situacao"] == "nenhuma");
}

TEST_CASE("an empty versao clears the list") {
    Harness h(Platform::IPhone);
    LinkedIPhone(h);
    // Sem lista: nada muda, e nenhuma mensagem vai.
    size_t posts = h.posts.size();
    h.Send(ListCommand("", json::array()));
    CHECK(h.posts.size() == posts);
    CHECK(h.State()["empresa"] == NoListSummary(0));
    // Com lista: sai, como no chatUnlink.
    h.Send(ListCommand(kListVersion, SampleList()));
    h.logs.clear();
    h.Send(ListCommand("", json::array()));
    CHECK(LastList(h) == json::parse(R"({"v":1,"type":"contatosEmpresa","vez":2,"contatos":[]})"));
    CHECK(h.State()["empresa"] == NoListSummary(2));
    CHECK(h.Logged("lista da empresa: apagada (a empresa sem lista)"));
}

TEST_CASE("invalid companyList commands are refused whole") {
    Harness h(Platform::IPhone);
    LinkedIPhone(h);
    h.Send(ListCommand(kListVersion, SampleList()));
    json many = json::array();
    for (int i = 0; i < 10001; ++i) {
        many.push_back(json({{"nome", "Contato " + std::to_string(i)}, {"numero", std::to_string(30000000 + i)}}));
    }
    struct Bad {
        const char* field;
        std::string command;
    };
    const std::vector<Bad> bad = {
        {"versao", ListCommand("0123456789ABCDEF0123456789abcdef", SampleList())},
        {"versao", ListCommand("0123456789abcdef0123456789abcde", SampleList())},
        {"versao", ListCommand(7, SampleList())},
        {"lidaEm", ListCommand(kListVersion, SampleList(), -1)},
        {"lidaEm", ListCommand(kListVersion, SampleList(), "1")},
        {"contatos", ListCommand(kListVersion, json::object())},
        {"contatos", ListCommand(kListVersion, many)},
        {"contatos", ListCommand(kListVersion, json::array({json({{"nome", "Ana"}, {"numero", 2003}})}))},
        {"chave", ListCommand(kListVersion, SampleList(), kListReadAt, "curta")},
        {"chave", ListCommand(kListVersion, SampleList(), kListReadAt, 7)},
        {"chave", json({{"v", 1}, {"cmd", "companyList"}, {"versao", kListVersion}, {"lidaEm", kListReadAt},
                        {"contatos", SampleList()}}).dump()},
    };
    for (const Bad& item : bad) {
        INFO(item.command.substr(0, 120));
        const std::string before = Effects(h);
        h.logs.clear();
        h.Send(item.command);
        CHECK(Effects(h) == before);
        CHECK(h.logs == std::vector<std::string>{std::string("comando ignorado: companyList: ") + item.field +
                                                 " invalido"});
    }
    // Fora do chat: nada muda.
    Harness out(Platform::IPhone);
    out.StartRegistered();
    const std::string before = Effects(out);
    out.logs.clear();
    out.Send(ListCommand(kListVersion, SampleList()));
    CHECK(Effects(out) == before);
    CHECK(out.logs == std::vector<std::string>{"comando ignorado: companyList: sem a ligacao"});
}

TEST_CASE("companyList is refused on Windows and the spreadsheet commands stay refused on the iPhone") {
    Harness pc;
    pc.StartRegistered();
    const std::string before = Effects(pc);
    pc.logs.clear();
    pc.Send(ListCommand(kListVersion, SampleList()));
    CHECK(Effects(pc) == before);
    CHECK(pc.logs == std::vector<std::string>{"comando recusado no modo Windows: companyList"});
    Harness h(Platform::IPhone);
    LinkedIPhone(h);
    h.logs.clear();
    h.Send(std::string(R"({"v":1,"cmd":"setCompanyList","link":")") + kCompanyLink + R"("})");
    h.Send(R"({"v":1,"cmd":"refreshCompanyList"})");
    CHECK(h.logs == std::vector<std::string>{"comando recusado no modo iPhone: setCompanyList",
                                             "comando recusado no modo iPhone: refreshCompanyList"});
}

TEST_CASE("the diagnostics never carry the names or numbers of the company list") {
    Harness h(Platform::IPhone);
    LinkedIPhone(h);
    h.logs.clear();
    h.Send(ListCommand(kListVersion, NamesList()));
    MissedFrom(h, 4, "3001", "Central");
    h.Send(R"({"v":1,"cmd":"chatUnlink"})");
    REQUIRE_FALSE(h.logs.empty());
    for (const std::string& line : h.logs) {
        INFO(line);
        CHECK(line.find("Recep") == std::string::npos);
        CHECK(line.find("3001") == std::string::npos);
        CHECK(line.find("Ana da Lista") == std::string::npos);
        CHECK(line.find("2003") == std::string::npos);
        CHECK(line.find(kListVersion) == std::string::npos);
    }
}

TEST_CASE("a list of 10000 contacts is stored once and names a call") {
    Harness h(Platform::IPhone);
    LinkedIPhone(h);
    json many = json::array();
    for (int i = 0; i < 10000; ++i) {
        many.push_back(json({{"nome", "Contato " + std::to_string(i)}, {"numero", std::to_string(30000000 + i)}}));
    }
    const int writes = h.files.writeCount;
    h.Send(ListCommand(kListVersion, many));
    CHECK(h.files.writeCount == writes + 1);
    CHECK(h.State()["empresa"]["quantos"] == 10000);
    CHECK(MissedFrom(h, 4, "30009999", "Central") == "Contato 9999");
}

TEST_CASE("the list stays with another account") {
    Harness h(Platform::IPhone);
    LinkedIPhone(h);
    h.Send(ListCommand(kListVersion, NamesList()));
    const size_t lists = h.Messages("contatosEmpresa").size();
    h.Send(Login("pbx.example.com", "2003", "segredo"));
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    REQUIRE(h.State()["conta"]["ramal"] == "2003");
    CHECK(h.Messages("contatosEmpresa").size() == lists);
    CHECK(h.State()["empresa"] == ListSummary(2, 1));
    CHECK(MissedFrom(h, 4, "3001", "Central") == "Recep\xc3\xa7\xc3\xa3o");
}

// A localizacao no iPhone (docs/ponte-windows.md, "A localizacao no iPhone"): o motor no nucleo, os pedidos ao servidor
// do chat pelo gancho chatRequest e o GPS e a vigia pelos ganchos do hospedeiro.
namespace {

const char* const kChatServerUrl = "https://chat.starcloud-starsonic.com.br:8443";
const char* const kPersonAnswer = R"({"pessoa":{"id":12,"ramal":"2001","nome":"Bruno Lima"}})";

// O GET /api/v1/localizacao no expediente de segunda a sexta, das 08:00 as 18:00, com o muda daqui a 10 h.
std::string InsideBody(Harness& h) {
    json dias = json::array();
    for (int dia = 0; dia < 7; ++dia) {
        if (dia == 0 || dia == 6) {
            dias.push_back(nullptr);
        } else {
            dias.push_back({{"inicio", "08:00"}, {"fim", "18:00"}});
        }
    }
    return json({{"ligada", true},
                 {"expediente", {{"fuso", "America/Sao_Paulo"}, {"dias", dias}}},
                 {"dentro", true},
                 {"muda", h.time.NowMs() + 10 * 3600000LL},
                 {"manda", true},
                 {"pausada", false},
                 {"mostraMapa", false},
                 {"creditoMapa", ""}})
        .dump();
}

// A ligacao ao chat gravada no chat.json antes da abertura.
void SeedChatLink(Harness& h) {
    ChatStore store(h.files, h.cipher, Paths().chat);
    store.Load();
    REQUIRE(store.SetLink(ChatLink{kChatKey, kChatCompany}));
}

// A abertura ligada ao chat, com a conta 2001 ("Bruno Lima") registrada. Devolve o id da conta.
std::string StartLinked(Harness& h) {
    const std::string id = h.SeedAccount(L"pbx.example.com", L"2001", L"segredo", true, L"Bruno Lima");
    SeedChatLink(h);
    h.Start();
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    return id;
}

// Responde o pedido i ao servidor do chat.
void AnswerChat(Harness& h, size_t i, int status, const std::string& body) {
    REQUIRE(i < h.chatCalls.size());
    h.chatCalls[i].answer(ChatHttpResponse{status, body});
    h.Run();
}

// A abertura ligada ao chat e localizando: a entrada e a consulta respondidas, com o GPS ligado.
std::string LocatingIPhone(Harness& h) {
    const std::string id = StartLinked(h);
    AnswerChat(h, 0, 200, kPersonAnswer);
    AnswerChat(h, 1, 200, InsideBody(h));
    REQUIRE(Calls(h, "locationGps on") == 1);
    return id;
}

// Anda ms no relogio, e roda o que as tarefas puseram na fila.
void Pass(Harness& h, int64_t ms) {
    h.time.Advance(ms);
    h.Run();
}

}  // namespace

TEST_CASE("the iPhone state carries localizacao") {
    Harness h(Platform::IPhone);
    h.Start();
    const json neutral = {{"ligada", false},     {"manda", false},          {"pausada", false},
                          {"expediente", ""},    {"localizando", false},    {"faltaPrecisa", false},
                          {"faltaSempre", false}, {"desligadaNoIphone", false}, {"explicada", false}};
    CHECK(h.State()["localizacao"] == neutral);
    // As faltas do acesso que o hospedeiro manda.
    h.app->SetLocationAccess(LocationAccess{false, false, false});
    h.Run();
    const json location = h.State()["localizacao"];
    CHECK(location["faltaPrecisa"] == true);
    CHECK(location["faltaSempre"] == true);
    CHECK(location["desligadaNoIphone"] == true);
    // No fim do estado, depois da rotaAudio.
    const std::string text = LastStateText(h);
    CHECK(text.find("\"rotaAudio\"") < text.find("\"localizacao\""));

    Harness w;
    w.Start();
    CHECK_FALSE(w.State().contains("localizacao"));
}

TEST_CASE("the core enters, consults and turns the gps on through the host") {
    Harness h(Platform::IPhone);
    StartLinked(h);
    REQUIRE(h.chatCalls.size() == 1);
    const ChatHttpRequest enter = h.chatCalls[0].request;
    CHECK(enter.method == "POST");
    CHECK(enter.url == std::string(kChatServerUrl) + "/api/v1/pessoas/eu");
    CHECK(enter.key == kChatKey);
    CHECK(json::parse(enter.body) == json{{"ramal", "2001"}, {"nome", "Bruno Lima"}});
    AnswerChat(h, 0, 200, kPersonAnswer);
    REQUIRE(h.chatCalls.size() == 2);
    const ChatHttpRequest consult = h.chatCalls[1].request;
    CHECK(consult.method == "GET");
    CHECK(consult.url == std::string(kChatServerUrl) + "/api/v1/localizacao");
    CHECK(consult.key == kChatKey);
    CHECK(consult.body.empty());
    AnswerChat(h, 1, 200, InsideBody(h));
    CHECK(Calls(h, "locationGps on") == 1);
    CHECK(Calls(h, "locationWatch on") == 1);
    const json location = h.State()["localizacao"];
    CHECK(location["ligada"] == true);
    CHECK(location["manda"] == true);
    CHECK(location["pausada"] == false);
    CHECK(location["localizando"] == true);
    CHECK(location["expediente"] == "de segunda a sexta, das 8:00 \xc3\xa0s 18:00");
    // A posicao que o hospedeiro entrega vai ao servidor.
    h.time.Advance(1000);
    h.app->LocationFixArrived(LocationFix{-23.5505, -46.6333, 8.0, 0});
    h.Run();
    REQUIRE(h.chatCalls.size() == 3);
    const ChatHttpRequest sent = h.chatCalls[2].request;
    CHECK(sent.method == "PUT");
    CHECK(sent.url == std::string(kChatServerUrl) + "/api/v1/localizacao/posicao");
    CHECK(sent.key == kChatKey);
    const json body = json::parse(sent.body);
    CHECK(body["lat"] == -23.5505);
    CHECK(body["lon"] == -46.6333);
    CHECK(body["precisao"] == 8.0);
    CHECK(body["idadeMs"] == 0);
}

TEST_CASE("the window in front and the wake reach the engine") {
    Harness h(Platform::IPhone);
    LocatingIPhone(h);
    Pass(h, 2 * 60000);
    const size_t before = h.chatCalls.size();
    h.app->SetWindowInFront(true);
    h.Run();
    REQUIRE(h.chatCalls.size() == before + 1);
    CHECK(h.chatCalls.back().request.method == "GET");
    AnswerChat(h, before, 200, InsideBody(h));
    Pass(h, 2 * 60000);
    h.app->LocationWake();
    h.Run();
    REQUIRE(h.chatCalls.size() == before + 2);
    CHECK(h.chatCalls.back().request.method == "GET");
}

TEST_CASE("locationExplained marks the ramal and asks the host") {
    Harness h(Platform::IPhone);
    StartLinked(h);
    CHECK(h.State()["localizacao"]["explicada"] == false);
    h.Send(R"({"v":1,"cmd":"locationExplained"})");
    CHECK(h.File(Paths().settings)["localizacao_explicada"] == ChatKeyOwner(kChatKey) + "|2001");
    CHECK(LastHost(h) == "locationAsk");
    CHECK(h.State()["localizacao"]["explicada"] == true);
    // A marca e do ramal: o Entrar como o 2003 nao a tem, e a volta ao 2001 a tem de novo.
    h.Send(Login("pbx.example.com", "2003", "segredo"));
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    REQUIRE(h.State()["conta"]["ramal"] == "2003");
    CHECK(h.State()["localizacao"]["explicada"] == false);
    h.Send(Login("pbx.example.com", "2001", "segredo"));
    h.app->OnRegistration(200, true, h.port.LastId());
    h.Run();
    REQUIRE(h.State()["conta"]["ramal"] == "2001");
    CHECK(h.State()["localizacao"]["explicada"] == true);
}

TEST_CASE("locationSettings opens the app settings") {
    Harness h(Platform::IPhone);
    h.Start();
    h.Send(R"({"v":1,"cmd":"locationSettings"})");
    CHECK(LastHost(h) == "openAppSettings");
}

TEST_CASE("the location 401 forgets the link and the list") {
    Harness h(Platform::IPhone);
    LocatingIPhone(h);
    h.Send(ListCommand(kListVersion, SampleList()));
    REQUIRE(LastList(h)["contatos"].size() == 2);
    Pass(h, 2 * 60000);
    h.app->LocationWake();   // uma consulta
    h.Run();
    AnswerChat(h, h.chatCalls.size() - 1, 401, R"({"erro":"chave"})");
    CHECK(h.State()["chat"]["ligado"] == false);
    ChatStore store(h.files, h.cipher, Paths().chat);
    REQUIRE(store.Load());
    CHECK_FALSE(store.Link().has_value());
    CHECK(LastList(h)["contatos"].empty());
    CHECK(h.State()["empresa"]["situacao"] == "nenhuma");
    CHECK(Calls(h, "locationGps off") == 1);
    CHECK(Calls(h, "locationWatch off") == 1);
    CHECK(h.State()["localizacao"]["localizando"] == false);
    CHECK(h.Logged("localizacao: parada (iPhone tirado do chat)"));
}

TEST_CASE("chatUnlink and Sair stop the location") {
    // O chatUnlink, com uma consulta a caminho que responde depois.
    Harness h(Platform::IPhone);
    LocatingIPhone(h);
    Pass(h, 2 * 60000);
    h.app->LocationWake();
    h.Run();
    const size_t late = h.chatCalls.size() - 1;
    h.Send(R"({"v":1,"cmd":"chatUnlink"})");
    CHECK(Calls(h, "locationGps off") == 1);
    CHECK(Calls(h, "locationWatch off") == 1);
    AnswerChat(h, late, 200, InsideBody(h));
    CHECK(Calls(h, "locationGps on") == 1);
    CHECK(h.State()["localizacao"]["localizando"] == false);
    const size_t calls = h.chatCalls.size();
    Pass(h, 2 * 3600000LL);
    CHECK(h.chatCalls.size() == calls);

    // O Sair (o removeAccount da conta em uso), com um envio a caminho.
    Harness s(Platform::IPhone);
    const std::string id = LocatingIPhone(s);
    s.time.Advance(1000);
    s.app->LocationFixArrived(LocationFix{-23.5505, -46.6333, 8.0, 0});
    s.Run();
    const size_t sending = s.chatCalls.size() - 1;
    REQUIRE(s.chatCalls[sending].request.method == "PUT");
    s.Send(R"({"v":1,"cmd":"removeAccount","contaId":")" + id + R"("})");
    CHECK(Calls(s, "locationGps off") == 1);
    CHECK(Calls(s, "locationWatch off") == 1);
    AnswerChat(s, sending, 409, R"({"erro":"pausada"})");
    CHECK(s.State()["localizacao"]["pausada"] == false);
    CHECK(s.State()["localizacao"]["ligada"] == false);
    const size_t sent = s.chatCalls.size();
    Pass(s, 2 * 3600000LL);
    CHECK(s.chatCalls.size() == sent);
    CHECK(s.time.Pending() == 0);
    // O Entrar depois do Sair recomeca.
    s.Send(Login("pbx.example.com", "2001", "segredo"));
    s.app->OnRegistration(200, true, s.port.LastId());
    s.Run();
    CHECK(s.chatCalls.size() > sent);
}

TEST_CASE("the location commands are refused on Windows") {
    Harness h;
    h.Start();
    h.logs.clear();
    h.Send(R"({"v":1,"cmd":"locationExplained"})");
    h.Send(R"({"v":1,"cmd":"locationSettings"})");
    CHECK(h.logs == std::vector<std::string>{"comando recusado no modo Windows: locationExplained",
                                             "comando recusado no modo Windows: locationSettings"});
    CHECK(h.host.empty());
    // As entradas do hospedeiro tambem nao fazem nada no Windows.
    h.logs.clear();
    h.app->SetLocationAccess(LocationAccess{});
    h.app->LocationFixArrived(LocationFix{-23.5505, -46.6333, 8.0, 0});
    h.app->LocationWake();
    h.Run();
    CHECK(h.logs == std::vector<std::string>(3, "localizacao: recusada no modo Windows"));
    CHECK(h.chatCalls.empty());
    CHECK(h.host.empty());
}

TEST_CASE("the app diagnostics never carry the key or the position") {
    Harness h(Platform::IPhone);
    LocatingIPhone(h);
    for (int i = 1; i <= 30; ++i) {
        h.time.Advance(60000);
        h.Run();
        h.app->LocationFixArrived(LocationFix{-23.5505 - 0.001 * i, -46.6333, 7.5, 1200});
        h.Run();
        if (h.chatCalls.back().request.method == "PUT") AnswerChat(h, h.chatCalls.size() - 1, 204, "");
    }
    REQUIRE(h.chatCalls.size() > 20);
    for (const std::string& line : h.logs) {
        INFO(line);
        CHECK(line.find("23.5") == std::string::npos);
        CHECK(line.find("46.63") == std::string::npos);
        CHECK(line.find("7.5") == std::string::npos);
        CHECK(line.find(kChatKey) == std::string::npos);
        CHECK(line.find("ACME") == std::string::npos);
        CHECK(line.find("Bruno") == std::string::npos);
    }
    CHECK(h.Logged("localizacao: ligada no expediente"));
    CHECK(h.Logged("localizacao: posicao mandada"));
}

TEST_CASE("closing the app leaves no location task in the scheduler") {
    Harness h(Platform::IPhone);
    LocatingIPhone(h);   // a consulta da hora, o muda e a volta marcados
    REQUIRE(h.time.Pending() > 0);
    h.app->Shutdown();
    h.app.reset();
    CHECK(h.time.Pending() == 0);
}

TEST_CASE("the explanation mark belongs to the link") {
    Harness h(Platform::IPhone);
    StartLinked(h);
    h.Send(R"({"v":1,"cmd":"locationExplained"})");
    REQUIRE(h.State()["localizacao"]["explicada"] == true);
    // Fora do chat, e ligado a outra empresa: a explicacao vem de novo (ela diz quem ve a posicao).
    h.Send(R"({"v":1,"cmd":"chatUnlink"})");
    CHECK(h.State()["localizacao"]["explicada"] == false);
    h.Send(json({{"v", 1}, {"cmd", "chatLink"}, {"chave", kOtherChatKey}, {"empresa", "Outra Empresa"}}).dump());
    CHECK(h.State()["localizacao"]["explicada"] == false);
    h.Send(R"({"v":1,"cmd":"locationExplained"})");
    CHECK(h.State()["localizacao"]["explicada"] == true);
    // O 401 da localizacao tira o iPhone do chat: a marca sai com a ligacao.
    REQUIRE_FALSE(h.chatCalls.empty());
    REQUIRE(h.chatCalls.back().request.key == kOtherChatKey);
    AnswerChat(h, h.chatCalls.size() - 1, 401, R"({"erro":"chave"})");
    CHECK(h.State()["chat"]["ligado"] == false);
    CHECK(h.State()["localizacao"]["explicada"] == false);
    // Ligado de novo com a chave de antes: a marca agora e da outra ligacao.
    h.Send(ChatLinkCommand());
    CHECK(h.State()["localizacao"]["explicada"] == false);
}

TEST_CASE("companyList downloaded with another key is ignored") {
    // A lista baixada com a chave de antes (o chatUnlink e o chatLink de outra empresa no meio do download) nao vale.
    Harness h(Platform::IPhone);
    LinkedIPhone(h);
    h.Send(R"({"v":1,"cmd":"chatUnlink"})");
    h.Send(json({{"v", 1}, {"cmd", "chatLink"}, {"chave", kOtherChatKey}, {"empresa", "Outra Empresa"}}).dump());
    const std::string before = Effects(h);
    h.logs.clear();
    h.Send(ListCommand(kListVersion, SampleList(), kListReadAt, kChatKey));
    CHECK(Effects(h) == before);
    CHECK(h.logs == std::vector<std::string>{"comando ignorado: companyList: outra ligacao"});
    CHECK(h.State()["empresa"]["situacao"] == "nenhuma");
    // A da chave de agora vale.
    h.Send(ListCommand(kListVersion, SampleList(), kListReadAt, kOtherChatKey));
    CHECK(h.State()["empresa"]["quantos"] == 2);
}
