// Testes do protocolo da ponte (starsonic/desktop/Protocol.h; o contrato e o docs/ponte-windows.md).
#include <string>
#include <utility>
#include <vector>

#include "Protocol.h"
#include "Reunioes.h"
#include "nlohmann/json.hpp"
#include "test_support.h"

using namespace starsonic;
using nlohmann::json;

namespace {

Command Parsed(const std::string& text) {
    std::string error;
    const std::optional<Command> command = ParseCommand(text, &error);
    INFO(text << " -> " << error);
    REQUIRE(command.has_value());
    return *command;
}

bool Refused(const std::string& text) {
    std::string error;
    const bool refused = !ParseCommand(text, &error).has_value();
    if (refused) CHECK_FALSE(error.empty());
    return refused;
}

json Parse(const std::string& message) { return json::parse(message); }

}  // namespace

TEST_CASE("every command of the protocol parses into its command") {
    struct Simple {
        const char* name;
        CommandKind kind;
    };
    const std::vector<Simple> simple = {
        {"ready", CommandKind::Ready},
        {"answer", CommandKind::Answer},
        {"reject", CommandKind::Reject},
        {"completeTransfer", CommandKind::CompleteTransfer},
        {"cancelConsult", CommandKind::CancelConsult},
        {"swap", CommandKind::Swap},
        {"join", CommandKind::Join},
        {"split", CommandKind::Split},
        {"sendDiagnostics", CommandKind::SendDiagnostics},
        {"minimize", CommandKind::Minimize},
        {"closeToTray", CommandKind::CloseToTray},
        {"quit", CommandKind::Quit},
        {"viewRecents", CommandKind::ViewRecents},
        {"updateNow", CommandKind::UpdateNow},
        {"updateLater", CommandKind::UpdateLater},
        {"cancelLogin", CommandKind::CancelLogin},
        {"importContacts", CommandKind::ImportContacts},           // rc.4
        {"exportContacts", CommandKind::ExportContacts},
        {"refreshCompanyList", CommandKind::RefreshCompanyList},
    };
    for (const Simple& s : simple) {
        const Command command = Parsed(std::string(R"({"v":1,"cmd":")") + s.name + "\"}");
        CHECK(command.kind == s.kind);
        CHECK(std::string(CommandName(command.kind)) == s.name);
    }

    SUBCASE("login") {
        Command c = Parsed(
            R"({"v":1,"cmd":"login","servidor":"pbx.example.com","protocolo":"tcp","ramal":"2001",)"
            R"("senha":"segredo","nome":"Recep\u00e7\u00e3o","contaId":"abc"})");
        CHECK(c.kind == CommandKind::Login);
        CHECK(c.server == "pbx.example.com");
        CHECK(c.transport == "tcp");
        CHECK(c.ramal == "2001");
        CHECK(c.password == "segredo");
        CHECK(c.name == "Recep\xc3\xa7\xc3\xa3o");
        CHECK(c.accountId == "abc");
        c = Parsed(R"({"v":1,"cmd":"login","servidor":"a","protocolo":"udp","ramal":"1","senha":""})");
        CHECK(c.name.empty());
        CHECK(c.accountId.empty());
        CHECK(c.transport == "udp");
    }
    SUBCASE("accounts") {
        Command c = Parsed(R"({"v":1,"cmd":"selectAccount","contaId":"a1"})");
        CHECK(c.kind == CommandKind::SelectAccount);
        CHECK(c.accountId == "a1");
        c = Parsed(R"({"v":1,"cmd":"removeAccount","contaId":"a2"})");
        CHECK(c.kind == CommandKind::RemoveAccount);
        CHECK(c.accountId == "a2");
    }
    SUBCASE("dial, transfer and consult") {
        Command c = Parsed(R"({"v":1,"cmd":"dial","numero":"2003"})");
        CHECK(c.kind == CommandKind::Dial);
        CHECK(c.number == "2003");
        CHECK_FALSE(c.contact);
        c = Parsed(R"({"v":1,"cmd":"dial","numero":"+55 11 5060-3000","contato":true})");
        CHECK(c.contact);
        c = Parsed(R"({"v":1,"cmd":"transfer","numero":"2004"})");
        CHECK(c.kind == CommandKind::Transfer);
        CHECK(c.number == "2004");
        CHECK_FALSE(c.contact);
        c = Parsed(R"({"v":1,"cmd":"consult","numero":"2005"})");
        CHECK(c.kind == CommandKind::Consult);
        CHECK(c.number == "2005");
        CHECK_FALSE(c.contact);
        // O transfer e o consult com um numero de um contato (o Transferir de uma sugestao da agenda), como o dial.
        c = Parsed(R"({"v":1,"cmd":"transfer","numero":"+55 11 98888-7777","contato":true})");
        CHECK(c.kind == CommandKind::Transfer);
        CHECK(c.contact);
        c = Parsed(R"({"v":1,"cmd":"consult","numero":"+55 11 98888-7777","contato":true})");
        CHECK(c.kind == CommandKind::Consult);
        CHECK(c.contact);
        c = Parsed(R"({"v":1,"cmd":"transfer","numero":"2004","contato":false})");
        CHECK_FALSE(c.contact);
    }
    SUBCASE("hangup, hold and mute") {
        Command c = Parsed(R"({"v":1,"cmd":"hangup"})");
        CHECK(c.kind == CommandKind::Hangup);
        CHECK_FALSE(c.callId.has_value());
        c = Parsed(R"({"v":1,"cmd":"hangup","id":7})");
        CHECK(c.callId == 7);
        c = Parsed(R"({"v":1,"cmd":"hangup","id":0})");
        CHECK(c.callId == 0);
        c = Parsed(R"({"v":1,"cmd":"hold"})");
        CHECK(c.kind == CommandKind::Hold);
        CHECK_FALSE(c.on.has_value());
        c = Parsed(R"({"v":1,"cmd":"hold","on":true})");
        CHECK(c.on == true);
        c = Parsed(R"({"v":1,"cmd":"mute","on":false})");
        CHECK(c.kind == CommandKind::Mute);
        CHECK(c.on == false);
    }
    SUBCASE("dtmf") {
        const Command c = Parsed(R"({"v":1,"cmd":"dtmf","digitos":"12#"})");
        CHECK(c.kind == CommandKind::Dtmf);
        CHECK(c.digits == "12#");
    }
    SUBCASE("do not disturb and auto answer") {
        Command c = Parsed(R"({"v":1,"cmd":"setDnd","on":true})");
        CHECK(c.kind == CommandKind::SetDnd);
        CHECK(c.on == true);
        c = Parsed(R"({"v":1,"cmd":"setAutoAnswer","on":true,"segundos":5})");
        CHECK(c.kind == CommandKind::SetAutoAnswer);
        CHECK(c.on == true);
        CHECK(c.seconds == 5);
        c = Parsed(R"({"v":1,"cmd":"setAutoAnswer","on":false})");
        CHECK(c.on == false);
        CHECK_FALSE(c.seconds.has_value());
    }
    SUBCASE("contacts") {
        Command c = Parsed(R"({"v":1,"cmd":"saveContact","id":"c1","nome":"Ana","numero":"2005","observacao":"x"})");
        CHECK(c.kind == CommandKind::SaveContact);
        CHECK(c.contactId == "c1");
        CHECK(c.name == "Ana");
        CHECK(c.number == "2005");
        CHECK(c.note == "x");
        c = Parsed(R"({"v":1,"cmd":"saveContact","nome":"Bia","numero":"2006"})");
        CHECK(c.contactId.empty());
        CHECK(c.note.empty());
        c = Parsed(R"({"v":1,"cmd":"removeContact","id":"c2"})");
        CHECK(c.kind == CommandKind::RemoveContact);
        CHECK(c.contactId == "c2");
    }
    SUBCASE("audio") {
        Command c = Parsed(R"({"v":1,"cmd":"setAudio","microfone":"Headset","altoFalante":"","toque":"sink-1"})");
        CHECK(c.kind == CommandKind::SetAudio);
        CHECK(c.capture == std::string("Headset"));
        CHECK(c.playback == std::string(""));
        CHECK(c.ring == std::string("sink-1"));
        c = Parsed(R"({"v":1,"cmd":"setAudio","toque":""})");
        CHECK_FALSE(c.capture.has_value());
        CHECK_FALSE(c.playback.has_value());
        CHECK(c.ring == std::string(""));
    }
    SUBCASE("settings and links") {
        Command c = Parsed(R"({"v":1,"cmd":"setSetting","chave":"iniciarComWindows","valor":false})");
        CHECK(c.kind == CommandKind::SetSetting);
        CHECK(c.key == "iniciarComWindows");
        CHECK_FALSE(c.value);
        c = Parsed(R"({"v":1,"cmd":"openExternal","url":"https://starsonic.com.br"})");
        CHECK(c.kind == CommandKind::OpenExternal);
        CHECK(c.url == "https://starsonic.com.br");
    }
    SUBCASE("shortcuts (rc.3)") {
        Command c = Parsed(R"({"v":1,"cmd":"saveShortcut","nome":"Recep\u00e7\u00e3o","numero":"2007","acao":"consulta",)"
                           R"("blf":true})");
        CHECK(c.kind == CommandKind::SaveShortcut);
        CHECK(std::string(CommandName(c.kind)) == "saveShortcut");
        CHECK(c.shortcutId.empty());
        CHECK(c.name == "Recep\xc3\xa7\xc3\xa3o");
        CHECK(c.number == "2007");
        CHECK(c.action == "consulta");
        CHECK(c.blf);
        for (const char* action : {"ligar", "transferir", "consulta", "teclas"}) {
            c = Parsed(std::string(R"({"v":1,"cmd":"saveShortcut","id":"s1","nome":"A","numero":"1","acao":")") + action +
                       R"(","blf":false})");
            CHECK(c.shortcutId == "s1");
            CHECK(c.action == action);
            CHECK_FALSE(c.blf);
        }
        c = Parsed(R"({"v":1,"cmd":"removeShortcut","id":"s2"})");
        CHECK(c.kind == CommandKind::RemoveShortcut);
        CHECK(std::string(CommandName(c.kind)) == "removeShortcut");
        CHECK(c.shortcutId == "s2");
        c = Parsed(R"({"v":1,"cmd":"useShortcut","id":"s3"})");
        CHECK(c.kind == CommandKind::UseShortcut);
        CHECK(std::string(CommandName(c.kind)) == "useShortcut");
        CHECK(c.shortcutId == "s3");
    }
    SUBCASE("admin (rc.3)") {
        Command c = Parsed(R"({"v":1,"cmd":"adminLogin","senha":"x y"})");
        CHECK(c.kind == CommandKind::AdminLogin);
        CHECK(std::string(CommandName(c.kind)) == "adminLogin");
        CHECK(c.password == "x y");
        c = Parsed(R"({"v":1,"cmd":"adminLogout"})");
        CHECK(c.kind == CommandKind::AdminLogout);
        CHECK(std::string(CommandName(c.kind)) == "adminLogout");
        c = Parsed(R"({"v":1,"cmd":"adminSet","naoPerturbe":false,"atenderAuto":true,"blf":true,"puxar":false,)"
                   R"("codigoPuxar":"**{ramal}","servidores":[{"endereco":"pbx.example.com","porta":5070},)"
                   R"({"endereco":"Starcloud1-starsonic.com.br","porta":0}],"canal":"teste"})");
        CHECK(c.kind == CommandKind::AdminSet);
        CHECK(std::string(CommandName(c.kind)) == "adminSet");
        CHECK(c.admin.showDoNotDisturb == false);
        CHECK(c.admin.showAutoAnswer == true);
        CHECK(c.admin.blf == true);
        CHECK(c.admin.pickup == false);
        CHECK(c.admin.pickupCode == std::string("**{ramal}"));
        CHECK(c.admin.channel == std::string("teste"));
        REQUIRE(c.admin.servers.has_value());
        REQUIRE(c.admin.servers->size() == 2);
        CHECK(c.admin.servers->at(0).address == "pbx.example.com");
        CHECK(c.admin.servers->at(0).port == 5070);
        CHECK(c.admin.servers->at(1).address == "Starcloud1-starsonic.com.br");   // a loja normaliza e valida
        CHECK(c.admin.servers->at(1).port == 0);
        // So o que veio muda.
        c = Parsed(R"({"v":1,"cmd":"adminSet","blf":true})");
        CHECK(c.admin.blf == true);
        CHECK_FALSE(c.admin.showDoNotDisturb.has_value());
        CHECK_FALSE(c.admin.showAutoAnswer.has_value());
        CHECK_FALSE(c.admin.pickup.has_value());
        CHECK_FALSE(c.admin.pickupCode.has_value());
        CHECK_FALSE(c.admin.servers.has_value());
        CHECK_FALSE(c.admin.channel.has_value());
        c = Parsed(R"({"v":1,"cmd":"adminSet","servidores":[],"canal":""})");
        REQUIRE(c.admin.servers.has_value());
        CHECK(c.admin.servers->empty());
        CHECK(c.admin.channel == std::string(""));
    }
    SUBCASE("the end beep setting (rc.3)") {
        Command c = Parsed(R"({"v":1,"cmd":"setSetting","chave":"bipeFim","valor":true})");
        CHECK(c.kind == CommandKind::SetSetting);
        CHECK(c.key == "bipeFim");
        CHECK(c.value);
    }
    SUBCASE("the company list (rc.4)") {
        Command c = Parsed(R"({"v":1,"cmd":"setCompanyList","link":"\\\\servidor\\pasta\\Lista S\u00e3o Paulo.xlsx"})");
        CHECK(c.kind == CommandKind::SetCompanyList);
        CHECK(std::string(CommandName(c.kind)) == "setCompanyList");
        CHECK(c.link == "\\\\servidor\\pasta\\Lista S\xc3\xa3o Paulo.xlsx");
        // Vazio tira a lista.
        c = Parsed(R"({"v":1,"cmd":"setCompanyList","link":""})");
        CHECK(c.kind == CommandKind::SetCompanyList);
        CHECK(c.link.empty());
    }
    SUBCASE("resize: the edge the interface grabbed (rc.2)") {
        for (const char* edge : {"cima", "cima-esquerda", "cima-direita", "baixo-direita"}) {
            const Command c = Parsed(std::string(R"({"v":1,"cmd":"resize","borda":")") + edge + "\"}");
            CHECK(c.kind == CommandKind::Resize);
            CHECK(c.edge == edge);
            CHECK(std::string(CommandName(c.kind)) == "resize");
        }
    }
}

TEST_CASE("version 2, an unknown command and a field of the wrong type parse into nothing") {
    CHECK(Refused(R"({"v":2,"cmd":"ready"})"));
    CHECK(Refused(R"({"cmd":"ready"})"));
    CHECK(Refused(R"({"v":"1","cmd":"ready"})"));
    CHECK(Refused(R"({"v":1.5,"cmd":"ready"})"));
    CHECK(Refused(R"({"v":1,"cmd":"format"})"));
    CHECK(Refused(R"({"v":1})"));
    CHECK(Refused(R"({"v":1,"cmd":7})"));
    CHECK(Refused("not json"));
    CHECK(Refused("[1,2]"));
    CHECK(Refused(""));
    // Campo com o tipo errado, ou obrigatorio que falta.
    CHECK(Refused(R"({"v":1,"cmd":"dial","numero":2003})"));
    CHECK(Refused(R"({"v":1,"cmd":"dial"})"));
    CHECK(Refused(R"({"v":1,"cmd":"dial","numero":"2003","contato":"sim"})"));
    CHECK(Refused(R"({"v":1,"cmd":"transfer","numero":"2003","contato":"sim"})"));
    CHECK(Refused(R"({"v":1,"cmd":"consult","numero":"2003","contato":1})"));
    CHECK(Refused(R"({"v":1,"cmd":"hangup","id":"7"})"));
    CHECK(Refused(R"({"v":1,"cmd":"hangup","id":1.5})"));
    CHECK(Refused(R"({"v":1,"cmd":"hangup","id":-1})"));
    CHECK(Refused(R"({"v":1,"cmd":"hold","on":1})"));
    CHECK(Refused(R"({"v":1,"cmd":"mute","on":"true"})"));
    CHECK(Refused(R"({"v":1,"cmd":"setDnd"})"));
    CHECK(Refused(R"({"v":1,"cmd":"setDnd","on":null})"));
    CHECK(Refused(R"({"v":1,"cmd":"setAutoAnswer","on":true,"segundos":"3"})"));
    CHECK(Refused(R"({"v":1,"cmd":"dtmf","digitos":5})"));
    CHECK(Refused(R"({"v":1,"cmd":"login","servidor":"a","protocolo":"tls","ramal":"1","senha":"x"})"));
    CHECK(Refused(R"({"v":1,"cmd":"login","servidor":"a","protocolo":"udp","ramal":1,"senha":"x"})"));
    CHECK(Refused(R"({"v":1,"cmd":"login","servidor":"a","protocolo":"udp","ramal":"1"})"));
    CHECK(Refused(R"({"v":1,"cmd":"login","servidor":"a","protocolo":"udp","ramal":"1","senha":"x","nome":3})"));
    CHECK(Refused(R"({"v":1,"cmd":"selectAccount"})"));
    CHECK(Refused(R"({"v":1,"cmd":"removeAccount","contaId":5})"));
    CHECK(Refused(R"({"v":1,"cmd":"saveContact","nome":"Ana"})"));
    CHECK(Refused(R"({"v":1,"cmd":"saveContact","nome":"Ana","numero":"1","observacao":false})"));
    CHECK(Refused(R"({"v":1,"cmd":"removeContact"})"));
    CHECK(Refused(R"({"v":1,"cmd":"setAudio","microfone":0})"));
    CHECK(Refused(R"({"v":1,"cmd":"setSetting","chave":"iniciarComWindows","valor":"sim"})"));
    CHECK(Refused(R"({"v":1,"cmd":"setSetting","chave":"naoPerturbe","valor":true})"));
    CHECK(Refused(R"({"v":1,"cmd":"openExternal"})"));
    CHECK(Refused(R"({"v":1,"cmd":"openExternal","url":["x"]})"));
    CHECK(Refused(R"({"v":1,"cmd":"resize"})"));
    CHECK(Refused(R"({"v":1,"cmd":"resize","borda":1})"));
    CHECK(Refused(R"({"v":1,"cmd":"resize","borda":"esquerda"})"));
    CHECK(Refused(R"({"v":1,"cmd":"resize","borda":"baixo-esquerda"})"));
    // rc.3
    CHECK(Refused(R"({"v":1,"cmd":"saveShortcut","nome":"A","numero":"1","acao":"ligar"})"));
    CHECK(Refused(R"({"v":1,"cmd":"saveShortcut","nome":"A","numero":"1","acao":"ligar","blf":"sim"})"));
    CHECK(Refused(R"({"v":1,"cmd":"saveShortcut","nome":"A","numero":"1","acao":"discar","blf":false})"));
    CHECK(Refused(R"({"v":1,"cmd":"saveShortcut","numero":"1","acao":"ligar","blf":false})"));
    CHECK(Refused(R"({"v":1,"cmd":"saveShortcut","nome":"A","acao":"ligar","blf":false})"));
    CHECK(Refused(R"({"v":1,"cmd":"saveShortcut","id":3,"nome":"A","numero":"1","acao":"ligar","blf":false})"));
    CHECK(Refused(R"({"v":1,"cmd":"removeShortcut"})"));
    CHECK(Refused(R"({"v":1,"cmd":"useShortcut","id":1})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminLogin"})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminLogin","senha":123})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminSet","blf":"sim"})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminSet","codigoPuxar":8})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminSet","canal":null})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminSet","servidores":{"endereco":"a","porta":1}})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminSet","servidores":["a"]})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminSet","servidores":[{"endereco":"a"}]})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminSet","servidores":[{"porta":5060}]})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminSet","servidores":[{"endereco":"a","porta":"5060"}]})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminSet","servidores":[{"endereco":"a","porta":50.5}]})"));
    CHECK(Refused(R"({"v":1,"cmd":"adminSet","servidores":[{"endereco":"a","porta":99999999999}]})"));
    CHECK(Refused(R"({"v":1,"cmd":"setSetting","chave":"bipeFim","valor":1})"));
    // rc.4
    CHECK(Refused(R"({"v":1,"cmd":"setCompanyList"})"));
    CHECK(Refused(R"({"v":1,"cmd":"setCompanyList","link":5})"));
    CHECK(Refused(R"({"v":1,"cmd":"setCompanyList","link":null})"));
    CHECK(Refused(R"({"v":1,"cmd":"setCompanyList","link":["https://x"]})"));
    // Campos a mais nao atrapalham.
    CHECK_FALSE(Refused(R"({"v":1,"cmd":"answer","extra":true})"));
}

TEST_CASE("the empty state serializes with every key") {
    const json message = Parse(StateMessage(BridgeState()));
    CHECK(message["v"] == 1);
    CHECK(message["type"] == "state");
    const json& s = message["state"];
    const std::vector<std::string> keys = {"tela",      "entrar",     "conta",    "contas",
                                           "naoPerturbe", "atenderAutomatico", "ligacao", "recentes",
                                           "perdidas",  "contatos",   "audio",    "iniciarComWindows",
                                           "versao",    "teclado",    "tecladoVez", "atalhos",
                                           "admin",     "entrarAdmin", "config",  "empresa",
                                           "video"};
    for (const std::string& key : keys) {
        INFO(key);
        CHECK(s.contains(key));
    }
    CHECK(s.size() == keys.size());
    CHECK(s["tela"] == "entrar");
    for (const char* key :
         {"servidor", "protocolo", "ramal", "nome", "erro", "ocupado", "pedeSenha", "podeCancelar", "contaId"}) {
        INFO(key);
        CHECK(s["entrar"].contains(key));
    }
    CHECK(s["entrar"]["protocolo"] == "udp");
    CHECK(s["entrar"]["ocupado"] == false);
    CHECK(s["conta"].is_null());
    CHECK(s["contas"] == json::array());
    CHECK(s["naoPerturbe"] == false);
    CHECK(s["atenderAutomatico"] == json({{"on", false}, {"segundos", 3}}));
    CHECK(s["ligacao"].is_null());
    CHECK(s["recentes"] == json::array());
    CHECK(s["perdidas"] == 0);
    CHECK(s["contatos"] == json::array());
    for (const char* key : {"microfones", "altoFalantes", "microfone", "altoFalante", "toque", "desconectados"}) {
        INFO(key);
        CHECK(s["audio"].contains(key));
    }
    CHECK(s["iniciarComWindows"] == true);
    CHECK(s["versao"] == "");
    CHECK(s["teclado"] == "");
    CHECK(s["tecladoVez"] == 0);
    CHECK(s["atalhos"] == json::array());
    CHECK(s["admin"] ==
          json({{"aberto", false}, {"naoPerturbe", true}, {"atenderAuto", true}, {"blf", false}, {"puxa", false}}));
    CHECK(s["entrarAdmin"] == json({{"erro", ""}, {"esperaAte", 0}, {"vez", 0}}));
    CHECK(s["config"] == json({{"bipeFim", true}}));
    REQUIRE(s.contains("empresa"));
    CHECK(s["empresa"] == json({{"link", ""},
                                {"situacao", "nenhuma"},
                                {"erro", ""},
                                {"atualizadaEm", 0},
                                {"quantos", 0},
                                {"vez", 0}}));
}

TEST_CASE("the state serializes the company list (rc.4)") {
    BridgeState state;
    state.company.link = "https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit";
    state.company.status = CompanyListStatus::Error;
    state.company.error = "Sem conex\xc3\xa3o com a planilha. Fica a \xc3\xbaltima lista.";
    state.company.updatedMs = 1761062400000LL;
    state.company.count = 230;
    state.company.seq = 4;
    const json s = Parse(StateMessage(state))["state"];
    REQUIRE(s.contains("empresa"));
    const json empresa = s["empresa"];
    CHECK(empresa.size() == 6);
    CHECK(empresa == json({{"link", "https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit"},
                           {"situacao", "erro"},
                           {"erro", "Sem conex\xc3\xa3o com a planilha. Fica a \xc3\xbaltima lista."},
                           {"atualizadaEm", 1761062400000LL},
                           {"quantos", 230},
                           {"vez", 4}}));
    state.company.error.clear();
    state.company.status = CompanyListStatus::Reading;
    CHECK(Parse(StateMessage(state))["state"]["empresa"]["situacao"] == "lendo");
    state.company.status = CompanyListStatus::Ok;
    CHECK(Parse(StateMessage(state))["state"]["empresa"]["situacao"] == "ok");
    state.company.status = CompanyListStatus::None;
    CHECK(Parse(StateMessage(state))["state"]["empresa"]["situacao"] == "nenhuma");
}

TEST_CASE("the company contacts message carries the list and its turn (rc.4)") {
    std::vector<SheetContact> contacts;
    contacts.push_back(SheetContact{L"Jos\u00e9 Ara\u00fajo", "(11) 3001-0000", L"Recep\u00e7\u00e3o"});
    contacts.push_back(SheetContact{L"Ana", "3002", L""});
    CHECK(CompanyContactsMessage(3, contacts) ==
          "{\"v\":1,\"type\":\"contatosEmpresa\",\"vez\":3,\"contatos\":["
          "{\"nome\":\"Jos\xc3\xa9 Ara\xc3\xbajo\",\"numero\":\"(11) 3001-0000\","
          "\"observacao\":\"Recep\xc3\xa7\xc3\xa3o\"},"
          "{\"nome\":\"Ana\",\"numero\":\"3002\",\"observacao\":\"\"}]}");
    // A lista vazia (o link saiu).
    CHECK(CompanyContactsMessage(5, {}) == R"({"v":1,"type":"contatosEmpresa","vez":5,"contatos":[]})");
}

TEST_CASE("the state serializes the shortcuts, the admin area, the internet and the end beep setting (rc.3)") {
    BridgeState state;
    AccountView account;
    account.id = "a1";
    account.internet = false;
    state.account = account;
    ShortcutView a;
    a.id = "s1";
    a.name = "Ana";
    a.number = "2007";
    a.action = "transferir";
    a.blf = true;
    a.state = "tocando";
    ShortcutView b;
    b.id = "s2";
    b.name = "Menu";
    b.number = "12#";
    b.action = "teclas";
    state.shortcuts = {a, b};
    state.admin.showDoNotDisturb = false;
    state.admin.blf = true;
    state.admin.picksUp = true;
    state.admin.pickup = true;
    state.admin.pickupCode = "**{ramal}";
    state.admin.servers.push_back(ServerView{"starcloud1-starsonic.com.br", 35060});
    state.admin.channel = "estavel";
    state.adminLogin.error = "Senha incorreta.";
    state.adminLogin.waitUntilMs = 1761062430000LL;
    state.adminLogin.seq = 3;
    state.endBeep = false;

    json s = Parse(StateMessage(state))["state"];
    CHECK(s["conta"]["internet"] == false);
    CHECK(s["atalhos"] == json::array({json({{"id", "s1"},
                                             {"nome", "Ana"},
                                             {"numero", "2007"},
                                             {"acao", "transferir"},
                                             {"blf", true},
                                             {"estado", "tocando"}}),
                                       json({{"id", "s2"},
                                             {"nome", "Menu"},
                                             {"numero", "12#"},
                                             {"acao", "teclas"},
                                             {"blf", false},
                                             {"estado", nullptr}})}));
    // Fechada, a area mostra so o que a interface precisa para esconder os botoes e para a ajuda do puxar.
    CHECK(s["admin"] ==
          json({{"aberto", false}, {"naoPerturbe", false}, {"atenderAuto", true}, {"blf", true}, {"puxa", true}}));
    CHECK(s["entrarAdmin"] == json({{"erro", "Senha incorreta."}, {"esperaAte", 1761062430000LL}, {"vez", 3}}));
    CHECK(s["config"] == json({{"bipeFim", false}}));

    state.admin.open = true;
    s = Parse(StateMessage(state))["state"];
    CHECK(s["admin"] == json({{"aberto", true},
                              {"naoPerturbe", false},
                              {"atenderAuto", true},
                              {"blf", true},
                              {"puxa", true},
                              {"puxar", true},
                              {"codigoPuxar", "**{ramal}"},
                              {"servidores", json::array({json({{"endereco", "starcloud1-starsonic.com.br"},
                                                                {"porta", 35060}})})},
                              {"canal", "estavel"},
                              {"videoH264", true},
                              {"videoVp8", true},
                              {"videoVp9", false},
                              {"videoPrimeiro", "h264"},
                              {"videoQualidade", "media"},
                              {"porteiros", json::array()}}));
}

TEST_CASE("the state serializes the accounts, the recents, the contacts and the audio") {
    BridgeState state;
    state.mainScreen = true;
    AccountView account;
    account.id = "a1";
    account.name = "Recep";
    account.ramal = "2001";
    account.server = "pbx.example.com";
    account.transport = "tcp";
    account.status = AccountStatus::Connected;
    account.text = "Conectado \xc2\xb7 pbx.example.com";
    state.account = account;
    account.inUse = true;
    state.accounts.push_back(account);
    RecentView recent;
    recent.number = "2002";
    recent.name = "Ana";
    recent.kind = Recent::Missed;
    recent.startMs = 1761062400000LL;
    recent.durationMs = 0;
    recent.contactId = "c1";
    state.recents.push_back(recent);
    state.missed = 1;
    state.contacts.push_back(ContactView{"c1", "Ana", "2002", "cliente"});
    state.audio.captures.push_back(AudioOption{0, "Microfone"});
    state.audio.playbacks.push_back(AudioOption{1, "Alto-falantes"});
    state.audio.capture = "Headset";
    state.audio.disconnected.push_back("Headset");
    state.doNotDisturb = true;
    state.autoAnswer = true;
    state.autoAnswerSeconds = 5;
    state.version = "0.1.0-rc.1";
    state.keypad = "2003";
    state.keypadSeq = 2;

    const json s = Parse(StateMessage(state))["state"];
    CHECK(s["tela"] == "principal");
    CHECK(s["conta"] == json({{"id", "a1"},
                              {"nome", "Recep"},
                              {"ramal", "2001"},
                              {"servidor", "pbx.example.com"},
                              {"protocolo", "tcp"},
                              {"status", "conectado"},
                              {"texto", "Conectado \xc2\xb7 pbx.example.com"},
                              {"internet", true}}));
    CHECK(s["contas"][0] == json({{"id", "a1"},
                                  {"nome", "Recep"},
                                  {"ramal", "2001"},
                                  {"servidor", "pbx.example.com"},
                                  {"protocolo", "tcp"},
                                  {"emUso", true}}));
    CHECK(s["recentes"][0] == json({{"numero", "2002"},
                                    {"nome", "Ana"},
                                    {"tipo", "perdida"},
                                    {"inicio", 1761062400000LL},
                                    {"duracao", 0},
                                    {"contatoId", "c1"}}));
    CHECK(s["perdidas"] == 1);
    CHECK(s["contatos"][0] == json({{"id", "c1"}, {"nome", "Ana"}, {"numero", "2002"}, {"observacao", "cliente"}}));
    CHECK(s["audio"]["microfones"] == json::array({json({{"id", 0}, {"nome", "Microfone"}})}));
    CHECK(s["audio"]["altoFalantes"] == json::array({json({{"id", 1}, {"nome", "Alto-falantes"}})}));
    CHECK(s["audio"]["microfone"] == "Headset");
    CHECK(s["audio"]["altoFalante"] == "");
    CHECK(s["audio"]["desconectados"] == json::array({"Headset"}));
    CHECK(s["naoPerturbe"] == true);
    CHECK(s["atenderAutomatico"] == json({{"on", true}, {"segundos", 5}}));
    CHECK(s["versao"] == "0.1.0-rc.1");
    CHECK(s["teclado"] == "2003");
    CHECK(s["tecladoVez"] == 2);

    for (AccountStatus status : {AccountStatus::Connecting, AccountStatus::NoConnection, AccountStatus::Error}) {
        state.account->status = status;
        const std::string text = Parse(StateMessage(state))["state"]["conta"]["status"];
        CHECK(text == (status == AccountStatus::Connecting     ? "conectando"
                       : status == AccountStatus::NoConnection ? "sem_conexao"
                                                               : "erro"));
    }
    state.recents[0].kind = Recent::Outgoing;
    CHECK(Parse(StateMessage(state))["state"]["recentes"][0]["tipo"] == "feita");
    state.recents[0].kind = Recent::Incoming;
    CHECK(Parse(StateMessage(state))["state"]["recentes"][0]["tipo"] == "recebida");
}

TEST_CASE("the call serializes with the names of the snapshot and the second of a conference as active") {
    BridgeState state;
    CallView top;
    top.id = 11;
    top.number = "2002";
    top.name = "Ana";
    top.incoming = false;
    top.phase = CallView::Active;
    top.video.offered = true;   // o bloco video da ligacao: oferece, ativo, imagem, camera, cedo, porteiro
    top.video.active = true;
    top.video.camera = true;
    top.activeSinceMs = 1761062400000LL;
    CallView second;
    second.id = 12;
    second.number = "2003";
    second.name = "";
    second.incoming = true;
    second.phase = CallView::Ringing;
    state.call.top = top;
    state.call.second = second;
    state.call.secondKind = CallSnapshot::Ringing;
    state.call.muted = true;
    state.call.endMessage = "Ocupado";   // vai como toast, nao no estado

    json call = Parse(StateMessage(state))["state"]["ligacao"];
    CHECK(call == json({{"top",
                         {{"id", 11},
                          {"number", "2002"},
                          {"name", "Ana"},
                          {"incoming", false},
                          {"phase", "active"},
                          {"activeSinceMs", 1761062400000LL},
                          {"held", false},
                          {"video",
                           {{"oferece", true}, {"ativo", true}, {"imagem", false}, {"camera", true}, {"cedo", false},
                            {"porteiro", false}}}}},
                        {"second",
                         {{"id", 12},
                          {"number", "2003"},
                          {"name", ""},
                          {"incoming", true},
                          {"phase", "ringing"},
                          {"activeSinceMs", 0},
                          {"held", false},
                          {"video",
                           {{"oferece", false}, {"ativo", false}, {"imagem", false}, {"camera", false}, {"cedo", false},
                            {"porteiro", false}}}}},
                        {"secondKind", "ringing"},
                        {"muted", true},
                        {"conference", false},
                        {"conferenceSinceMs", 0},
                        {"consulting", false},
                        {"colleagueActive", false},
                        {"sala", nullptr}}));

    state.call.second->phase = CallView::Active;
    state.call.second->held = true;
    state.call.secondKind = CallSnapshot::Held;
    CHECK(Parse(StateMessage(state))["state"]["ligacao"]["secondKind"] == "held");

    // Na conferencia o controlador deixa o secondKind Held (com held false): a ponte o mostra como ativa.
    state.call.second->held = false;
    state.call.conference = true;
    state.call.conferenceSinceMs = 1761062500000LL;
    call = Parse(StateMessage(state))["state"]["ligacao"];
    CHECK(call["secondKind"] == "active");
    CHECK(call["second"]["held"] == false);
    CHECK(call["conference"] == true);
    CHECK(call["conferenceSinceMs"] == 1761062500000LL);

    state.call.second.reset();
    state.call.secondKind = CallSnapshot::None;
    state.call.conference = false;
    state.call.top->phase = CallView::Dialing;
    state.call.top->id = 0;
    call = Parse(StateMessage(state))["state"]["ligacao"];
    CHECK(call["second"].is_null());
    CHECK(call["secondKind"] == "none");
    CHECK(call["top"]["phase"] == "dialing");
    CHECK(call["top"]["id"] == 0);

    // So o aviso (sem ligacao): ligacao null.
    state.call = CallSnapshot();
    state.call.endMessage = "Ocupado";
    CHECK(Parse(StateMessage(state))["state"]["ligacao"].is_null());
}

TEST_CASE("the update message carries the version and the notes") {
    CHECK(Parse(UpdateMessage("0.1.0-rc.2", "Corre\xc3\xa7\xc3\xb5" "es no aviso")) ==
          json({{"v", 1}, {"type", "update"}, {"versao", "0.1.0-rc.2"}, {"notas", "Corre\xc3\xa7\xc3\xb5" "es no aviso"}}));
    CHECK(Parse(UpdateMessage("0.1.0", "")) == json({{"v", 1}, {"type", "update"}, {"versao", "0.1.0"}, {"notas", ""}}));
}

// 0.2.0: o chat (docs/ponte-windows.md, "O chat (0.2.0)").
namespace {

// Uma chave inventada (43 de [A-Za-z0-9_-]) e o id de um arquivo (32 de [0-9a-f]), nunca de verdade.
const char* const kChatKey = "Chave_de-teste-inventada-0123456789-ABCDxyz";
const char* const kFileId = "0123456789abcdef0123456789abcdef";

// O motivo da recusa (o teste falha se o comando passou).
std::string RefusalOf(const std::string& text) {
    std::string error;
    const bool refused = !ParseCommand(text, &error).has_value();
    INFO(text);
    CHECK(refused);
    return error;
}

std::string ChatLinkCommand(const std::string& chave, const json& empresa) {
    return json({{"v", 1}, {"cmd", "chatLink"}, {"chave", chave}, {"empresa", empresa}}).dump();
}
std::string ChatNotifyCommand(const json& conversa, const std::string& titulo, const std::string& texto) {
    return json({{"v", 1}, {"cmd", "chatNotify"}, {"conversa", conversa}, {"titulo", titulo}, {"texto", texto}}).dump();
}
std::string ChatDownloadCommand(const std::string& arquivo, const std::string& nome) {
    return json({{"v", 1}, {"cmd", "chatDownload"}, {"arquivo", arquivo}, {"nome", nome}}).dump();
}

// Um texto de n caracteres com acento (2 bytes cada): os limites contam os caracteres, nao os bytes.
std::string Accented(size_t n) {
    std::string out;
    for (size_t i = 0; i < n; ++i) out += "\xc3\xa9";
    return out;
}

}  // namespace

TEST_CASE("every chat command parses") {
    Command c = Parsed(R"({"v":1,"cmd":"chatKey"})");
    CHECK(c.kind == CommandKind::ChatKey);
    CHECK(std::string(CommandName(c.kind)) == "chatKey");
    c = Parsed(R"({"v":1,"cmd":"chatUnlink"})");
    CHECK(c.kind == CommandKind::ChatUnlink);
    CHECK(std::string(CommandName(c.kind)) == "chatUnlink");

    c = Parsed(ChatLinkCommand(kChatKey, "ACME Com\xc3\xa9rcio Ltda"));
    CHECK(c.kind == CommandKind::ChatLink);
    CHECK(std::string(CommandName(c.kind)) == "chatLink");
    CHECK(c.chat.key == kChatKey);
    CHECK(c.chat.company == "ACME Com\xc3\xa9rcio Ltda");
    c = Parsed(ChatLinkCommand(kChatKey, Accented(80)));   // o limite: 80 caracteres
    CHECK(c.chat.company == Accented(80));

    c = Parsed(ChatNotifyCommand(7, "Ana Souza", "Bom dia!\nO pedido chegou."));
    CHECK(c.kind == CommandKind::ChatNotify);
    CHECK(std::string(CommandName(c.kind)) == "chatNotify");
    CHECK(c.chat.conversation == 7);
    CHECK(c.chat.title == "Ana Souza");
    CHECK(c.chat.text == "Bom dia!\nO pedido chegou.");
    // A conversa 0 (a aba Chat), o texto vazio, os limites (200 e 500 caracteres) e uma conversa grande.
    c = Parsed(ChatNotifyCommand(0, Accented(200), ""));
    CHECK(c.chat.conversation == 0);
    CHECK(c.chat.title == Accented(200));
    CHECK(c.chat.text.empty());
    c = Parsed(ChatNotifyCommand(9007199254740991LL, "A", Accented(500)));
    CHECK(c.chat.conversation == 9007199254740991LL);
    CHECK(c.chat.text == Accented(500));

    c = Parsed(R"({"v":1,"cmd":"chatBadge","n":3})");
    CHECK(c.kind == CommandKind::ChatBadge);
    CHECK(std::string(CommandName(c.kind)) == "chatBadge");
    CHECK(c.chat.badge == 3);
    c = Parsed(R"({"v":1,"cmd":"chatBadge","n":0})");
    CHECK(c.chat.badge == 0);

    c = Parsed(ChatDownloadCommand(kFileId, "Relat\xc3\xb3rio de mar\xc3\xa7o.pdf"));
    CHECK(c.kind == CommandKind::ChatDownload);
    CHECK(std::string(CommandName(c.kind)) == "chatDownload");
    CHECK(c.chat.fileId == kFileId);
    CHECK(c.chat.fileName == "Relat\xc3\xb3rio de mar\xc3\xa7o.pdf");
    c = Parsed(ChatDownloadCommand(kFileId, Accented(255)));
    CHECK(c.chat.fileName == Accented(255));
}

TEST_CASE("a chat command with a bad field parses into nothing") {
    // O motivo diz o comando e o campo, nunca o valor (a chave, a empresa, o titulo, o texto, o nome do arquivo).
    const std::string key = kChatKey;
    // chatLink: a chave de 42 caracteres (ou de 44, ou com o + do base64), a empresa vazia (ou de 81, ou com controle).
    CHECK(RefusalOf(ChatLinkCommand(key.substr(0, 42), "ACME")) == "chatLink: chave invalida");
    CHECK(RefusalOf(ChatLinkCommand(key + "x", "ACME")) == "chatLink: chave invalida");
    CHECK(RefusalOf(ChatLinkCommand(key.substr(0, 42) + "+", "ACME")) == "chatLink: chave invalida");
    CHECK(RefusalOf(ChatLinkCommand(key, "")) == "chatLink: empresa invalida");
    CHECK(RefusalOf(ChatLinkCommand(key, Accented(81))) == "chatLink: empresa invalida");
    CHECK(RefusalOf(ChatLinkCommand(key, "ACME\nLtda")) == "chatLink: empresa invalida");
    CHECK(RefusalOf(ChatLinkCommand(key, 5)) == "chatLink: o campo empresa precisa ser texto");
    CHECK(RefusalOf(R"({"v":1,"cmd":"chatLink","empresa":"ACME"})") == "chatLink: falta o campo chave");
    // chatNotify: a conversa -1 (ou em texto, ou com fracao), o titulo vazio ou de 201 caracteres, o texto de 501.
    const char* const kNotWhole = "o campo conversa precisa ser inteiro de 0 para cima";
    CHECK(RefusalOf(ChatNotifyCommand(-1, "Ana", "Oi")) == std::string("chatNotify: ") + kNotWhole);
    CHECK(RefusalOf(ChatNotifyCommand("7", "Ana", "Oi")) == std::string("chatNotify: ") + kNotWhole);
    CHECK(RefusalOf(ChatNotifyCommand(1.5, "Ana", "Oi")) == std::string("chatNotify: ") + kNotWhole);
    CHECK(RefusalOf(ChatNotifyCommand(7, "", "Oi")) == "chatNotify: titulo invalido");
    CHECK(RefusalOf(ChatNotifyCommand(7, Accented(201), "Oi")) == "chatNotify: titulo invalido");
    CHECK(RefusalOf(ChatNotifyCommand(7, "Ana", Accented(501))) == "chatNotify: texto invalido");
    CHECK(RefusalOf(R"({"v":1,"cmd":"chatNotify","conversa":7,"titulo":"Ana"})") == "chatNotify: falta o campo texto");
    // chatBadge: o n -1 ou "3".
    const char* const kBadgeNotWhole = "chatBadge: o campo n precisa ser inteiro de 0 para cima";
    CHECK(RefusalOf(R"({"v":1,"cmd":"chatBadge","n":-1})") == kBadgeNotWhole);
    CHECK(RefusalOf(R"({"v":1,"cmd":"chatBadge","n":"3"})") == kBadgeNotWhole);
    CHECK(RefusalOf(R"({"v":1,"cmd":"chatBadge"})") == "chatBadge: falta o campo n");
    // chatDownload: o arquivo em maiusculas (ou de 31), o nome vazio (ou de 256).
    const std::string fileId = kFileId;
    CHECK(RefusalOf(ChatDownloadCommand("0123456789ABCDEF0123456789ABCDEF", "a.pdf")) ==
          "chatDownload: arquivo invalido");
    CHECK(RefusalOf(ChatDownloadCommand(fileId.substr(0, 31), "a.pdf")) == "chatDownload: arquivo invalido");
    CHECK(RefusalOf(ChatDownloadCommand(kFileId, "")) == "chatDownload: nome invalido");
    CHECK(RefusalOf(ChatDownloadCommand(kFileId, Accented(256))) == "chatDownload: nome invalido");
}

TEST_CASE("the state serializes the chat field") {
    BridgeState state;
    ChatView chat;
    chat.linked = true;
    chat.company = "ACME Com\xc3\xa9rcio Ltda";
    chat.computer = "RECEPCAO-01";
    chat.accountConnected = true;
    state.chat = chat;
    // Letra por letra, como no contrato, depois do empresa (no fim do estado do Windows).
    const std::string text = StateMessage(state);
    const std::string end = R"(,"chat":{"ligado":true,"empresa":"ACME Com)" "\xc3\xa9"
                            R"(rcio Ltda","computador":"RECEPCAO-01","contaConectada":true}}})";
    REQUIRE(text.size() > end.size());
    CHECK(text.substr(text.size() - end.size()) == end);
    CHECK(text.find(R"(,"empresa":{"link":)") < text.find(R"("chat":)"));
    state.chat = ChatView();
    CHECK(Parse(StateMessage(state))["state"]["chat"] ==
          json({{"ligado", false}, {"empresa", ""}, {"computador", ""}, {"contaConectada", false}}));
    // Sem o chat (o iPhone): nenhuma chave a mais.
    state.chat.reset();
    CHECK_FALSE(Parse(StateMessage(state))["state"].contains("chat"));

    // As mensagens do chat, letra por letra.
    CHECK(ChatKeyMessage(kChatKey, "ACME Com\xc3\xa9rcio Ltda") ==
          std::string(R"({"v":1,"type":"chatChave","chave":")") + kChatKey + R"(","empresa":"ACME Com)" "\xc3\xa9"
                                                                              R"(rcio Ltda"})");
    CHECK(ChatKeyMessage("", "") == R"({"v":1,"type":"chatChave","chave":"","empresa":""})");
    CHECK(WindowMessage(true) == R"({"v":1,"type":"janela","frente":true})");
    CHECK(WindowMessage(false) == R"({"v":1,"type":"janela","frente":false})");
    CHECK(OpenChatMessage(7) == R"({"v":1,"type":"abrir","tela":"chat","conversa":7})");
    CHECK(OpenChatMessage(0) == R"({"v":1,"type":"abrir","tela":"chat","conversa":0})");
}

TEST_CASE("toast and ring messages") {
    CHECK(Parse(ToastMessage("A troca de conta fica para o fim da liga\xc3\xa7\xc3\xa3o.")) ==
          json({{"v", 1}, {"type", "toast"}, {"texto", "A troca de conta fica para o fim da liga\xc3\xa7\xc3\xa3o."}}));
    CHECK(Parse(RingMessage(RingKind::Full)) == json({{"v", 1}, {"type", "ring"}, {"tipo", "completo"}}));
    CHECK(Parse(RingMessage(RingKind::Waiting)) == json({{"v", 1}, {"type", "ring"}, {"tipo", "espera"}}));
    CHECK(Parse(RingMessage(RingKind::Stop)) == json({{"v", 1}, {"type", "ring"}, {"tipo", "parar"}}));
    // rc.3: o bipe do fim da ligacao, uma vez.
    CHECK(Parse(EndBeepMessage()) == json({{"v", 1}, {"type", "ring"}, {"tipo", "fim"}}));
    // Um nome da central com bytes que nao sao UTF-8 nao impede a mensagem.
    CHECK_NOTHROW(Parse(ToastMessage("Liga\xc3\xa7\xc3\xa3o perdida de \xff\xfe")));
}

TEST_CASE("the state serializes the video block, letter by letter, between the company and the chat") {
    BridgeState state;
    state.video.on = true;
    state.video.voiceOnly = true;
    state.video.cameras = {"Integrated Camera", "USB 2.0 Camera"};
    state.video.camera = "USB 2.0 Camera";
    state.video.cameraDisconnected = true;
    state.video.test = true;
    state.video.h264Card = true;
    state.video.h264Person = false;
    state.video.h264State = H264State::Failed;
    state.video.window = "telaCheia";
    const std::string text = StateMessage(state);
    const std::string video =
        R"("video":{"ligado":true,"soVoz":true,"cameras":["Integrated Camera","USB 2.0 Camera"],)"
        R"("camera":"USB 2.0 Camera",)"
        R"("cameraDesconectada":true,"teste":true,"h264":{"cartao":true,"pessoa":false,"situacao":"falhou"},)"
        R"("janela":"telaCheia"})";
    CHECK(text.find(video) != std::string::npos);
    CHECK(text.find(R"("empresa":{)") < text.find(video));
    for (const auto& [value, name] :
         {std::pair<H264State, const char*>{H264State::Off, "desligado"}, {H264State::Downloading, "baixando"},
          {H264State::Installed, "instalado"}, {H264State::Failed, "falhou"}}) {
        state.video.h264State = value;
        CHECK(Parse(StateMessage(state))["state"]["video"]["h264"]["situacao"] == name);
    }
}

TEST_CASE("setVideo, cameraTest, videoViews, videoWindow and h264Retry are read with their fields") {
    const std::optional<Command> set = ParseCommand(R"({"v":1,"cmd":"setVideo","camera":"","h264":false})");
    REQUIRE(set);
    CHECK(set->kind == CommandKind::SetVideo);
    REQUIRE(set->cameraName);
    CHECK(*set->cameraName == "");
    REQUIRE(set->h264);
    CHECK(*set->h264 == false);
    const std::optional<Command> none = ParseCommand(R"({"v":1,"cmd":"setVideo"})");
    REQUIRE(none);
    CHECK_FALSE(none->cameraName);
    CHECK_FALSE(none->h264);
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"setVideo","camera":3})"));
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"setVideo","h264":"sim"})"));

    const std::optional<Command> test = ParseCommand(R"({"v":1,"cmd":"cameraTest","on":true})");
    REQUIRE(test);
    CHECK(test->kind == CommandKind::CameraTest);
    CHECK(test->on.value_or(false));

    const std::optional<Command> views =
        ParseCommand(R"({"v":1,"cmd":"videoViews","pagina":"principal","vistas":["remoto","local"]})");
    REQUIRE(views);
    CHECK(views->page == "principal");
    CHECK(views->views == std::vector<std::string>({"remoto", "local"}));

    const std::optional<Command> window = ParseCommand(R"({"v":1,"cmd":"videoWindow","modo":"grande"})");
    REQUIRE(window);
    CHECK(window->mode == "grande");
    CHECK(window->fixed == false);
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"videoWindow"})"));
    // O fixo e opcional e booleano: um tamanho que nenhuma ligacao pediu.
    const std::optional<Command> fixed = ParseCommand(R"({"v":1,"cmd":"videoWindow","modo":"grande","fixo":true})");
    REQUIRE(fixed);
    CHECK(fixed->mode == "grande");
    CHECK(fixed->fixed == true);
    CHECK(ParseCommand(R"({"v":1,"cmd":"videoWindow","modo":"normal","fixo":false})")->fixed == false);
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"videoWindow","modo":"grande","fixo":"sim"})"));
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"videoWindow","modo":"grande","fixo":1})"));
    std::string error;
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"videoWindow","modo":"grande","fixo":null})", &error));
    CHECK(error.find("fixo") != std::string::npos);

    const std::optional<Command> retry = ParseCommand(R"({"v":1,"cmd":"h264Retry"})");
    REQUIRE(retry);
    CHECK(retry->kind == CommandKind::H264Retry);
    CHECK(std::string(CommandName(CommandKind::VideoViews)) == "videoViews");
}

TEST_CASE("soVoz is read with its required boolean") {
    const std::optional<Command> on = ParseCommand(R"({"v":1,"cmd":"soVoz","ligado":true})");
    REQUIRE(on);
    CHECK(on->kind == CommandKind::VoiceOnly);
    CHECK(on->on == std::optional<bool>(true));
    const std::optional<Command> off = ParseCommand(R"({"v":1,"cmd":"soVoz","ligado":false})");
    REQUIRE(off);
    CHECK(off->on == std::optional<bool>(false));
    CHECK(std::string(CommandName(CommandKind::VoiceOnly)) == "soVoz");
    std::string error;
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"soVoz"})", &error));
    CHECK(error.find("ligado") != std::string::npos);
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"soVoz","ligado":"sim"})"));
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"soVoz","ligado":1})"));
}

TEST_CASE("noticeHeight takes a whole height between 168 and 480") {
    const std::optional<Command> ok = ParseCommand(R"({"v":1,"cmd":"noticeHeight","altura":222})");
    REQUIRE(ok);
    CHECK(ok->kind == CommandKind::NoticeHeight);
    CHECK(ok->noticeHeight == 222);
    CHECK(std::string(CommandName(CommandKind::NoticeHeight)) == "noticeHeight");
    const std::optional<Command> low = ParseCommand(R"({"v":1,"cmd":"noticeHeight","altura":168})");
    REQUIRE(low);
    CHECK(low->noticeHeight == 168);
    const std::optional<Command> high = ParseCommand(R"({"v":1,"cmd":"noticeHeight","altura":480})");
    REQUIRE(high);
    CHECK(high->noticeHeight == 480);
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"noticeHeight"})"));
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"noticeHeight","altura":167})"));
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"noticeHeight","altura":481})"));
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"noticeHeight","altura":"222"})"));
    CHECK_FALSE(ParseCommand(R"({"v":1,"cmd":"noticeHeight","altura":222.5})"));
}

// 0.4.0: a sala de video (docs/ponte-windows.md, "A sala de video (0.4.0)").
TEST_CASE("the room commands parse") {
    // salaAdicionar: o numero (obrigatorio) e o contato (opcional; ausente, false), como o dial.
    Command c = Parsed(R"({"v":1,"cmd":"salaAdicionar","numero":"2004"})");
    CHECK(c.kind == CommandKind::RoomAdd);
    CHECK(c.number == "2004");
    CHECK_FALSE(c.contact);
    c = Parsed(R"({"v":1,"cmd":"salaAdicionar","numero":"+55 11 98888-7777","contato":true})");
    CHECK(c.kind == CommandKind::RoomAdd);
    CHECK(c.number == "+55 11 98888-7777");
    CHECK(c.contact);
    CHECK(Refused(R"({"v":1,"cmd":"salaAdicionar"})"));
    CHECK(Refused(R"({"v":1,"cmd":"salaAdicionar","numero":2004})"));
    CHECK(Refused(R"({"v":1,"cmd":"salaAdicionar","numero":"2004","contato":"sim"})"));

    // salaTirar: o id do convidado, um inteiro de 1 para cima, obrigatorio.
    c = Parsed(R"({"v":1,"cmd":"salaTirar","id":31})");
    CHECK(c.kind == CommandKind::RoomRemove);
    CHECK(c.callId == 31);
    CHECK(Refused(R"({"v":1,"cmd":"salaTirar"})"));
    CHECK(Refused(R"({"v":1,"cmd":"salaTirar","id":0})"));
    CHECK(Refused(R"({"v":1,"cmd":"salaTirar","id":"31"})"));
    CHECK(Refused(R"({"v":1,"cmd":"salaTirar","id":-1})"));
    CHECK(Refused(R"({"v":1,"cmd":"salaTirar","id":1.5})"));

    // salaEncerrar e salaVoltar: sem campos.
    CHECK(Parsed(R"({"v":1,"cmd":"salaEncerrar"})").kind == CommandKind::RoomEnd);
    CHECK(Parsed(R"({"v":1,"cmd":"salaVoltar"})").kind == CommandKind::RoomReturn);

    CHECK(std::string(CommandName(CommandKind::RoomAdd)) == "salaAdicionar");
    CHECK(std::string(CommandName(CommandKind::RoomRemove)) == "salaTirar");
    CHECK(std::string(CommandName(CommandKind::RoomEnd)) == "salaEncerrar");
    CHECK(std::string(CommandName(CommandKind::RoomReturn)) == "salaVoltar");
}

// ---------------------------------------------------------------- as reunioes (a etapa 2)

namespace {

// Os valores inventados das reunioes (nunca de verdade): o codigo, o passe (43 de [A-Za-z0-9_-]) e o id de um pedido.
const char* const kMeetingCode = "k7q49xwpht";
const char* const kMeetingPass = "Passe_de-teste-inventado-0123456789-ABCDxyz";
const char* const kMeetingRequestId = "8899aabbccddeeff";

std::string MeetingBrowserCommand(const json& codigo, const json& passe = nullptr) {
    json message = {{"v", 1}, {"cmd", "reuniaoNavegador"}, {"codigo", codigo}};
    if (!passe.is_null()) message["passe"] = passe;
    return message.dump();
}
std::string MeetingRequestCommand(const json& pedido, const json& escondida = true) {
    json message = {{"v", 1}, {"cmd", "reuniaoPedido"}, {"pedido", pedido}};
    if (!escondida.is_null()) message["escondida"] = escondida;
    return message.dump();
}
json MeetingRequest(const json& id, const json& nome, const json& assunto) {
    return {{"id", id}, {"nome", nome}, {"assunto", assunto}};
}
std::string MeetingAnswerCommand(const json& pedido, const json& resposta) {
    json message = {{"v", 1}, {"cmd", "reuniaoResposta"}, {"pedido", pedido}};
    if (!resposta.is_null()) message["resposta"] = resposta;
    return message.dump();
}

}  // namespace

TEST_CASE("the meeting commands are read with their fields") {
    // reuniaoNavegador: com e sem o passe.
    Command c = Parsed(MeetingBrowserCommand(kMeetingCode, kMeetingPass));
    CHECK(c.kind == CommandKind::MeetingBrowser);
    CHECK(std::string(CommandName(c.kind)) == "reuniaoNavegador");
    CHECK(c.meeting.code == kMeetingCode);
    CHECK(c.meeting.pass == kMeetingPass);
    c = Parsed(MeetingBrowserCommand(kMeetingCode));
    CHECK(c.kind == CommandKind::MeetingBrowser);
    CHECK(c.meeting.code == kMeetingCode);
    CHECK(c.meeting.pass.empty());

    // reuniaoPedido: o nome com acento e o assunto com texto, vazio e null.
    c = Parsed(MeetingRequestCommand(MeetingRequest(kMeetingRequestId, "Maria Lima", "Planejamento de dezembro")));
    CHECK(c.kind == CommandKind::MeetingRequest);
    CHECK(std::string(CommandName(c.kind)) == "reuniaoPedido");
    CHECK(c.meeting.hasRequest);
    CHECK(c.meeting.requestId == kMeetingRequestId);
    CHECK(c.meeting.requestName == "Maria Lima");
    REQUIRE(c.meeting.requestSubject.has_value());
    CHECK(*c.meeting.requestSubject == "Planejamento de dezembro");
    CHECK(c.meeting.hidden);
    c = Parsed(MeetingRequestCommand(MeetingRequest(kMeetingRequestId, "Jos\xc3\xa9 \xc3\x82ngelo", ""), false));
    CHECK(c.meeting.requestName == "Jos\xc3\xa9 \xc3\x82ngelo");
    REQUIRE(c.meeting.requestSubject.has_value());
    CHECK(*c.meeting.requestSubject == "");
    CHECK_FALSE(c.meeting.hidden);
    c = Parsed(MeetingRequestCommand(MeetingRequest(kMeetingRequestId, "Maria Lima", nullptr)));
    CHECK(c.meeting.hasRequest);
    CHECK_FALSE(c.meeting.requestSubject.has_value());
    // Os limites contam os caracteres: 120 de dois bytes valem.
    c = Parsed(MeetingRequestCommand(MeetingRequest(kMeetingRequestId, Accented(120), Accented(120))));
    CHECK(c.meeting.requestName == Accented(120));
    CHECK(*c.meeting.requestSubject == Accented(120));
    // Sem o pedido: nenhum para mostrar.
    c = Parsed(R"({"v":1,"cmd":"reuniaoPedido"})");
    CHECK(c.kind == CommandKind::MeetingRequest);
    CHECK_FALSE(c.meeting.hasRequest);

    // reuniaoResposta: as tres respostas.
    for (const char* answer : {"aceitar", "recusar", "fechar"}) {
        INFO(answer);
        c = Parsed(MeetingAnswerCommand(kMeetingRequestId, answer));
        CHECK(c.kind == CommandKind::MeetingAnswer);
        CHECK(std::string(CommandName(c.kind)) == "reuniaoResposta");
        CHECK(c.meeting.requestId == kMeetingRequestId);
        CHECK(c.meeting.answer == answer);
    }

    // reuniaoMostrar.
    c = Parsed(R"({"v":1,"cmd":"reuniaoMostrar"})");
    CHECK(c.kind == CommandKind::MeetingShow);
    CHECK(std::string(CommandName(c.kind)) == "reuniaoMostrar");
}

TEST_CASE("the meeting commands with bad fields are refused without the values") {
    const std::string pass = kMeetingPass;
    std::vector<std::pair<std::string, std::string>> refusals;   // o comando e o motivo esperado
    auto expect = [&](const std::string& command, const std::string& reason) {
        refusals.emplace_back(command, reason);
    };

    // O codigo de 9 e de 11 caracteres, em maiusculas, e com "i", "l", "o", "u", "0" ou "1".
    for (const char* code : {"k7q49xwph", "k7q49xwpht2", "K7Q49XWPHT", "k7q49xwpil", "k7q49xwpho", "k7q49xwphu",
                             "k7q49xwph0", "k7q49xwph1", ""}) {
        expect(MeetingBrowserCommand(code), "reuniaoNavegador: codigo invalido");
    }
    expect(MeetingBrowserCommand(7), "reuniaoNavegador: o campo codigo precisa ser texto");
    expect(R"({"v":1,"cmd":"reuniaoNavegador"})", "reuniaoNavegador: falta o campo codigo");
    // O passe de 42 caracteres, de 44, ou com "+".
    expect(MeetingBrowserCommand(kMeetingCode, pass.substr(0, 42)), "reuniaoNavegador: passe invalido");
    expect(MeetingBrowserCommand(kMeetingCode, pass + "x"), "reuniaoNavegador: passe invalido");
    expect(MeetingBrowserCommand(kMeetingCode, pass.substr(0, 42) + "+"), "reuniaoNavegador: passe invalido");
    expect(MeetingBrowserCommand(kMeetingCode, 5), "reuniaoNavegador: o campo passe precisa ser texto");

    // O pedido que nao e objeto; o id de 15 caracteres ou em maiusculas; o nome vazio, de 121 ou com "\n"; o assunto
    // de 121 caracteres ou um numero.
    const std::string id = kMeetingRequestId;
    expect(MeetingRequestCommand("Maria Lima"), "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(json::array()), "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(MeetingRequest(id.substr(0, 15), "Maria Lima", "x")),
           "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(MeetingRequest("8899AABBCCDDEEFF", "Maria Lima", "x")),
           "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(MeetingRequest(5, "Maria Lima", "x")), "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(MeetingRequest(id, "", "x")), "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(MeetingRequest(id, Accented(121), "x")), "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(MeetingRequest(id, "Maria\nLima", "x")), "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(MeetingRequest(id, "Maria Lima", Accented(121))), "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(MeetingRequest(id, "Maria Lima", "Pauta\tde dezembro")),
           "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(MeetingRequest(id, "Maria Lima", 7)), "reuniaoPedido: pedido invalido");
    // O pedido sem um dos campos.
    expect(MeetingRequestCommand(json{{"nome", "Maria Lima"}, {"assunto", "x"}}), "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(json{{"id", id}, {"assunto", "x"}}), "reuniaoPedido: pedido invalido");
    expect(MeetingRequestCommand(json{{"id", id}, {"nome", "Maria Lima"}}), "reuniaoPedido: pedido invalido");
    // O pedido sem o escondida, e o escondida que nao e booleano.
    expect(MeetingRequestCommand(MeetingRequest(id, "Maria Lima", "x"), nullptr),
           "reuniaoPedido: falta o campo escondida");
    expect(MeetingRequestCommand(MeetingRequest(id, "Maria Lima", "x"), "sim"),
           "reuniaoPedido: o campo escondida precisa ser booleano");

    // O reuniaoResposta sem a resposta, com outra palavra ou com o pedido que nao e um id.
    expect(MeetingAnswerCommand(id, nullptr), "reuniaoResposta: falta o campo resposta");
    expect(MeetingAnswerCommand(id, "sim"), "reuniaoResposta: resposta invalida");
    expect(MeetingAnswerCommand(id, "Aceitar"), "reuniaoResposta: resposta invalida");
    expect(MeetingAnswerCommand("8899aabbccddeef", "aceitar"), "reuniaoResposta: pedido invalido");
    expect(MeetingAnswerCommand("8899AABBCCDDEEFF", "aceitar"), "reuniaoResposta: pedido invalido");
    expect(MeetingAnswerCommand(5, "aceitar"), "reuniaoResposta: o campo pedido precisa ser texto");
    expect(R"({"v":1,"cmd":"reuniaoResposta","resposta":"aceitar"})", "reuniaoResposta: falta o campo pedido");

    for (const auto& refusal : refusals) {
        INFO(refusal.first);
        const std::string reason = RefusalOf(refusal.first);
        CHECK(reason == refusal.second);
        // Em todas as recusas: o texto nao leva nenhum dos valores mandados.
        for (const char* value : {kMeetingCode, kMeetingPass, kMeetingRequestId, "Maria Lima", "Maria\nLima"}) {
            CHECK(reason.find(value) == std::string::npos);
        }
    }
}

TEST_CASE("the meeting messages to the interface") {
    CHECK(Parse(MeetingAnswerMessage(kMeetingRequestId, "aceitar")) ==
          json({{"v", 1}, {"type", "reuniaoResposta"}, {"pedido", kMeetingRequestId}, {"resposta", "aceitar"}}));
    CHECK(Parse(OpenMeetingsMessage()) == json({{"v", 1}, {"type", "abrir"}, {"tela", "reunioes"}}));
}

TEST_CASE("the meeting link command is read with its url") {
    Command c = Parsed(R"({"v":1,"cmd":"reuniaoLink","url":"https://exemplo.com/a?b=1"})");
    CHECK(c.kind == CommandKind::MeetingLink);
    CHECK(std::string(CommandName(c.kind)) == "reuniaoLink");
    CHECK(c.url == "https://exemplo.com/a?b=1");
    c = Parsed(R"({"v":1,"cmd":"reuniaoLink","url":"HTTP://exemplo.com"})");
    CHECK(c.url == "HTTP://exemplo.com");
}

TEST_CASE("the meeting link command with a bad url is refused without the url") {
    const std::string tooLong = "https://exemplo.com/" + std::string(2029, 'a');   // 2049 caracteres
    REQUIRE(tooLong.size() == 2049);
    std::vector<std::string> commands = {
        R"({"v":1,"cmd":"reuniaoLink"})",
        R"({"v":1,"cmd":"reuniaoLink","url":7})",
        R"({"v":1,"cmd":"reuniaoLink","url":"ftp://x"})",
        R"({"v":1,"cmd":"reuniaoLink","url":"https://"})",
        R"({"v":1,"cmd":"reuniaoLink","url":"https://a b"})",
        "{\"v\":1,\"cmd\":\"reuniaoLink\",\"url\":\"https://a\\u0007b\"}",
        R"j({"v":1,"cmd":"reuniaoLink","url":"javascript:alert(1)"})j",
        json({{"v", 1}, {"cmd", "reuniaoLink"}, {"url", tooLong}}).dump(),
    };
    for (const std::string& command : commands) {
        INFO(command.substr(0, 60));
        const std::string reason = RefusalOf(command);
        CHECK(reason == "reuniaoLink: endereco invalido");
        CHECK(reason.find("exemplo") == std::string::npos);
        CHECK(reason.find("alert") == std::string::npos);
    }
    // Com 2048 caracteres vale.
    const std::string longest = "https://exemplo.com/" + std::string(2028, 'a');
    Parsed(json({{"v", 1}, {"cmd", "reuniaoLink"}, {"url", longest}}).dump());
}

TEST_CASE("the session message to the interface") {
    CHECK(Parse(SessionMessage(true)) == json({{"v", 1}, {"type", "sessao"}, {"bloqueada", true}}));
    CHECK(Parse(SessionMessage(false)) == json({{"v", 1}, {"type", "sessao"}, {"bloqueada", false}}));
}
