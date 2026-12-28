#pragma once
// Perfil embutido no app (branding/perfil.ini, spec seção 6.3): vale para todas as contas; o
// endereço do servidor é digitado na tela Entrar.
#include <string>
#include <vector>

namespace starsonic {

enum class Transport { Udp, Tcp };   // o TLS saiu na revisão 1.4 (spec 6.3)
enum class SrtpMode { Disabled, Optional, Mandatory };
enum class DtmfMethod { Auto = 0, Inband = 1, Rfc2833 = 2, SipInfo = 3 };   // valores = DTMFMethod do MicroSIP

// Uma linha da seção [portas]: o servidor (endereço normalizado, como na tela Entrar) que usa uma porta
// diferente da [conta] (UDP e TCP).
struct ServerPort {
    std::wstring address;
    int port = 0;
};

// Seção [conta]: o que toda conta recebe, além do endereço, do ramal e da senha. transport é o
// protocolo padrão da tela Entrar; cada conta guarda o seu (UDP ou TCP). port é a porta de todo
// servidor fora de serverPorts (a seção [portas], opcional).
struct AccountProfile {
    int port = 0;
    std::vector<ServerPort> serverPorts;
    Transport transport = Transport::Udp;
    std::wstring proxy;
    SrtpMode srtp = SrtpMode::Disabled;
    int keepAliveSeconds = 15;
    std::wstring ddi = L"55";            // DDI dos contatos do aparelho: "+55" sai do número
    std::wstring externalPrefix;         // prefixo para sair da central, nos números com mais de 6 dígitos
};

// Seção [geral]. Sem ela, valem os padrões do MicroSIP.
struct GlobalProfile {
    std::wstring stun;
    std::vector<std::wstring> codecs = {L"PCMA", L"PCMU"};
    DtmfMethod dtmf = DtmfMethod::Auto;
};

struct Profile {
    GlobalProfile global;
    AccountProfile account;
};

// errorLine começa em 1; 0 quando o erro é do arquivo inteiro (ex.: sem [conta]).
struct ParseResult {
    bool ok = false;
    int errorLine = 0;
    std::wstring errorMessage;   // pt-BR, cita a seção, a chave ou o valor
};

// Só as seções [geral] (opcional), [conta] (obrigatória) e [portas] (opcional). Em caso de erro, *out não é
// alterado.
ParseResult ParseProfile(const std::wstring& text, Profile* out);
// Nomes normalizados (opus, G722, PCMA, PCMU, G729) → lista de codecs do MicroSIP.
std::wstring CodecsToAudioCodecs(const std::vector<std::wstring>& codecs);

}  // namespace starsonic
