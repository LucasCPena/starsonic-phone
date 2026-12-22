#pragma once
// O nucleo do app de PC (spec da W1, secoes 6 e 7), em C++ portatil: junta o controlador de ligacoes, as lojas
// (contas, contatos, recentes e configuracoes), a migracao da rc.7 e o registro da conta, e conversa com a
// interface pelo protocolo da ponte (Protocol.h, docs/ponte-windows.md). O executavel do Windows so o hospeda: da
// a ele o motor (CallEngine e RegistrationPort), o disco, o cifrador, o relogio, o agendador e os ganchos (hooks). O
// app do iPhone o hospeda do mesmo jeito, com DesktopConfig::platform IPhone (o modo iPhone, abaixo).
//
// Concorrencia:
// - Uma thread de comandos (o Executor; o SerialExecutor quando nenhum e dado) faz tudo o que o DesktopApp decide:
//   os comandos da interface, o resultado do registro, a troca de conta, as lojas, o estado e as mensagens para a
//   interface. O estado do DesktopApp so e lido e escrito nela, sem trava; post e chamado so dela, uma vez por
//   mensagem, na ordem.
// - HandleCommand (na thread da interface) so le o JSON e poe o comando na fila; DialLink, RefreshAudioDevices,
//   SetAgenda, SetAudioRoute, OpenRecents, SetWindowInFront, SetWindowOutOfSight, OpenChat e Start tambem so poem na
//   fila. Nada disso espera o motor.
// - Os comandos de ligacao chamam o controlador na thread de comandos: ele chama o motor na thread de quem chama
//   (o Dial espera o MakeCall, o Hold ate ~2 s), e os efeitos de comandos de threads diferentes nao teriam ordem
//   entre si. Com uma thread so, os comandos da interface chegam ao motor na ordem em que foram mandados (o
//   SetAccount, que espera ate ~5 s, tambem roda nela).
// - Os eventos de ligacao do motor (OnIncomingCall, OnRejectedBusy, OnCallState, OnTransfer, OnCallVideo, OnRoom) vao
//   direto ao controlador, na thread de eventos do motor (o controlador tem a trava dele). O OnRegistration e o OnBlf
//   vao para a fila (o OnBlf leva a vez das assinaturas de quando chegou: um aviso de uma assinatura que ja saiu, da
//   conta anterior ou de um ramal que saiu e voltou a lista, nao vale).
// - Os avisos do controlador (o estado da ligacao, os Recentes, a perdida, o toque e os da sala) chegam em qualquer
//   thread (a do motor, a de comandos ou a do agendador), na ordem dele, e vao para a fila na mesma ordem.
// - Os callbacks do WhenIdle (a troca de conta e o Entrar esperando o fim da ligacao) rodam na thread do motor, na
//   do agendador ou na de comandos: so poem a troca na fila (nunca a fazem ali, nem esperam um evento do motor).
//   Quando a troca roda, confere de novo se ainda nao ha ligacao (uma pode ter chegado no meio) e, se ha, espera o
//   fim dela.
// - As tarefas do agendador (o tempo do Entrar, e a leitura de 15 min da lista da empresa) so poem o trabalho na fila.
// - Os callbacks dos ganchos da rc.4 (as janelas de arquivo e a leitura da lista da empresa) chegam em qualquer thread
//   e so poem o resultado na fila; um que chega depois do Shutdown e descartado (Post).
// - Corrida herdada (nao resolvida aqui): a volta sozinha da ligacao em espera (o Activate que o controlador pede
//   quando a ativa acaba) roda na thread de eventos do motor, depois de o controlador soltar a trava. Um comando da
//   thread de comandos (um Dial, um Swap) pode chegar ao motor entre a decisao e esse Activate. A thread de comandos
//   unica nao tira essa corrida (o outro lado e a thread do motor); ela vem do CallManager do Android e fica para o
//   controlador.
// - Sair (o comando quit): as ligacoes acabam (OnLogout do controlador, com os Recentes delas), e depois disso os
//   comandos sao ignorados. Uma troca de conta que esperava o fim da ligacao nao registra a conta (o app esta
//   saindo), mas fica gravada como a em uso no contas.json: a proxima abertura entra nela (menos uma conta sem a
//   senha: a em uso continua). Um Entrar que esperava o
//   fim da ligacao e descartado (a conta nunca registrou, entao nao e gravada).
// - O log (hooks.log) e chamado de qualquer thread (tambem do OnLog do motor, com travas do motor presas): ele nao
//   pode esperar a thread de comandos nem chamar o motor.
//
// Para fechar, nesta ordem: Shutdown() (a fila roda o que ja tinha e para); Stop() do agendador; o motor destruido
// (nenhum evento depois); o DesktopApp destruido; o agendador destruido. O motor, o disco, o cifrador, o relogio e
// o agendador precisam durar mais que o DesktopApp.
#include <atomic>
#include <cstdint>
#include <functional>
#include <memory>
#include <optional>
#include <string>
#include <vector>

#include "Admin.h"
#include "Agenda.h"
#include "Atalhos.h"
#include "CallController.h"
#include "CallEngine.h"
#include "Chat.h"
#include "Cipher.h"
#include "Files.h"
#include "H264Module.h"
#include "InternetState.h"
#include "LegacyImport.h"
#include "ListaEmpresa.h"
#include "Localizacao.h"
#include "LoginFlow.h"
#include "Profile.h"
#include "Protocol.h"
#include "SipEngine.h"
#include "Stores.h"
#include "Threads.h"

namespace starsonic {

// O registro da conta e os dispositivos de som do motor (o SipEngine de verdade, por um adaptador no executavel).
// Os contratos sao os do SipEngine: SetAccount devolve o id que o OnRegistration traz (0: nao ha conta) e espera
// ate ~5 s; SetAudioDevices com -1 e o padrao do Windows e devolve false se um id nao serve; RefreshAudioDevices
// rele a lista do sistema (os ids de AudioDevices mudam depois dele). WatchBlf e SetNetworkAvailable (rc.3) sao os do
// SipEngine: a lista do BLF e da conta de agora (SetAccount e RemoveAccount a esvaziam).
class RegistrationPort {
public:
    virtual ~RegistrationPort() = default;
    virtual int SetAccount(const AccountInput& input) = 0;
    virtual void RemoveAccount() = 0;
    virtual std::vector<AudioDevice> AudioDevices() = 0;
    virtual bool SetAudioDevices(int captureId, int playbackId) = 0;
    virtual void RefreshAudioDevices() = 0;
    virtual void WatchBlf(const std::vector<std::string>& numbers) = 0;
    virtual void SetNetworkAvailable(bool available) = 0;
    // Video (0.3.0): os contratos sao os do SipEngine (VideoDevices, SetCaptureDevice, RefreshVideoDevices,
    // StartCameraTest, StopCameraTest e SetVideoSettings). As cameras abrem, fecham e sao lidas na thread de quem chama:
    // so a thread de comandos chama (nunca a da janela, que e STA). No iPhone, o nucleo nao chama nenhum.
    virtual std::vector<VideoDevice> VideoDevices() = 0;
    virtual bool SetCaptureDevice(const std::string& name) = 0;
    virtual void RefreshVideoDevices() = 0;
    virtual bool StartCameraTest() = 0;
    virtual void StopCameraTest() = 0;
    virtual void SetVideoSettings(const VideoSettings& settings) = 0;
};

// Os arquivos (caminhos UTF-8): os quatro da pasta de dados (spec 6.6) e os da rc.7 (LegacyImport.h).
struct DesktopPaths {
    std::string accounts;   // contas.json
    std::string contacts;   // contatos.json
    std::string recents;    // recentes.json
    std::string settings;   // config.json
    std::string atalhos;    // atalhos.json (rc.3)
    std::string admin;      // admin.json (rc.3; pelo cifrador)
    std::string companyList;   // contatos-empresa.json (rc.4): a ultima lista boa da planilha da empresa
    // chat.json (0.2.0; pelo cifrador): a chave do chat e os ramais conectados. Vazio: o computador nunca fica ligado
    // ao chat (o chatLink nao grava).
    std::string chat;
    LegacyPaths legacy;
};

// Onde o nucleo roda (spec do iPhone, 6.1): o app de PC (o Windows) ou o app do iPhone.
enum class Platform { Windows, IPhone };

struct DesktopConfig {
    // IPhone: o modo iPhone do docs/ponte-windows.md ("O modo iPhone"; ver o DesktopApp abaixo). Windows: o de sempre.
    Platform platform = Platform::Windows;
    // 0.3.0: o download do modulo H.264 da Cisco liberado neste build (a opcao STARSONIC_H264_DOWNLOAD do
    // windows/app/CMakeLists.txt). A etapa 2 do video o ligou no app, junto com a chave da pessoa, o
    // aviso "OpenH264 Video Codec provided by Cisco Systems, Inc." e a licenca na tela de Licencas (as condicoes da
    // licenca do binario). Desligado (o padrao do nucleo), o H.264 nao vale: a situacao fica "desligado", o modulo nunca e pedido
    // (hooks.h264Ensure) e o motor nunca recebe o h264Available.
    bool h264Download = false;
    DesktopPaths paths;
    Profile profile;                 // o perfil embutido (ParseProfile): o protocolo padrao, o ddi e o prefixo
    std::string version;             // a versao do app (versao, no estado)
    LegacyDecryptFunction decrypt;   // a senha da rc.7 (LegacyDecrypt); vazio: as contas migram sem senha
    // O Iniciar com o Windows que o executavel viu no registro na abertura (o valor do Run, e nao desligado no
    // Gerenciador de Tarefas). O registro vale mais que o config.json: na abertura, a configuracao passa a ser esta
    // (gravada no config.json e no estado), sem o gancho setStartWithWindows. Nada: vale o config.json.
    std::optional<bool> observedStartWithWindows;
    // A conferencia da senha do administrador (rc.3). Vazio: CheckAdminPassword (o resumo embutido). Os testes dao uma
    // senha deles (nunca a de verdade).
    std::function<bool(const std::string& typed)> checkAdminPassword;
    std::string computerName;   // (0.2.0) o chat.computador: o nome do computador no Windows; no iPhone, o nome que o
                                // hospedeiro da ao aparelho ("iPhone", sem a permissao especial da Apple)
};

// O que o executavel faz pelo DesktopApp. Todos chamados na thread de comandos, menos o log (ver acima). Um vazio
// nao faz nada.
struct DesktopHooks {
    std::function<void(const std::string& json)> post;   // uma mensagem para a interface (o postMessage)
    std::function<void(const std::string& line)> log;    // uma linha do diagnostico (sem senhas)
    std::function<void(const std::string& url)> openUrl;   // no navegador padrao (so os links permitidos)
    std::function<void()> minimize;
    std::function<void()> closeToTray;
    // A interface pegou uma zona de redimensionar ("cima", "cima-esquerda", "cima-direita", "baixo-direita"): o
    // executavel so poe na fila da janela (o redimensionar do Windows roda nela).
    std::function<void(const std::string& edge)> resize;
    std::function<void()> quit;                          // depois do Sair: o executavel fecha (ver acima)
    std::function<void()> sendDiagnostics;
    std::function<void(bool on)> setStartWithWindows;    // o Iniciar com o Windows (HKCU\...\Run)
    std::function<void(bool now)> updateAnswer;          // a resposta a OfferUpdate (true: Atualizar agora)
    // O canal de atualizacao que vale (rc.3): "teste", "estavel" ou "" (o do build). Na abertura e quando o
    // administrador muda o canal; vale a partir da proxima verificacao.
    std::function<void(const std::string& channel)> updateChannel;
    // rc.4 (spec da rc.4, 7.4). Os tres sao chamados na thread de comandos e nunca esperam; o callback pode vir de
    // qualquer thread, uma vez por pedido, e so poe o resultado na fila de comandos.
    // A janela de abrir planilha; o callback leva o caminho (UTF-8), ou "" se a pessoa cancelou.
    std::function<void(std::function<void(const std::string& path)>)> pickImportFile;
    // A janela de salvar; o callback leva o caminho e o formato ("xlsx" | "csv"), ou "" se cancelou.
    std::function<void(std::function<void(const std::string& path, const std::string& format)>)> pickExportFile;
    // Le a fonte fora da thread de comandos; o callback leva o resultado.
    std::function<void(const CompanySource& source, std::function<void(const CompanyFetch& result)>)> fetchCompanyList;
    // iPhone (docs/ponte-windows.md, "Os comandos do iPhone"). A lista que o hospedeiro le volta pelo SetAgenda.
    // A aba Contatos abriu (contactsOpened, a cada vez): le a agenda de novo e, na primeira vez, pede a permissao.
    std::function<void()> readAgenda;
    // O Permitir do aviso da aba Contatos (allowContacts): pede a permissao (pendente) ou abre os Ajustes (negada).
    std::function<void()> allowContacts;
    // O botao Audio da ligacao (audioRoute): mostra a escolha do iPhone (iPhone, Viva-voz ou o fone). A saida escolhida
    // volta pelo SetAudioRoute.
    std::function<void()> chooseAudioRoute;
    // O bipe de telefone de uma tecla (keyTone, so com o bipeTecla ligado): key de "0" a "9", "*" ou "#"; inCall com
    // uma ligacao (na ligacao, a tecla vai tambem como dtmf, pelo comando de sempre).
    std::function<void(const std::string& key, bool inCall)> keyTone;
    // O bipe do fim da ligacao, no lugar da mensagem ring fim (a mesma regra, com o bipeFim).
    std::function<void()> endBeep;
    // A perdida que a pessoa nao viu, com o texto do aviso de 2 s ("Ligacao perdida de <nome ou numero>"): o aviso do
    // iPhone (spec do iPhone, 7.9). A recusada pelo Nao perturbe nao tem aviso (7.8).
    std::function<void(const std::string& text)> missedCall;
    // 0.2.0: o chat (docs/ponte-windows.md, "O chat (0.2.0)" e "O chat no iPhone"). Nenhum espera: so poem o trabalho
    // na fila do executavel (do hospedeiro, no iPhone).
    // O aviso de uma mensagem (chatNotify, sem o Nao perturbe): no Windows, o aviso do Windows; no iPhone, a
    // notificacao no alto da tela. O clique (o toque) nele volta pelo OpenChat(conversa).
    std::function<void(int64_t conversa, const std::string& titulo, const std::string& texto)> chatNotice;
    // O numero no icone da barra de tarefas (chatBadge, so quando muda; 0: sem numero).
    std::function<void(int n)> chatBadge;
    // Baixa o arquivo do chat com a chave guardada (chatDownload), para a pasta Downloads, marca como vindo da internet
    // e abre. Um erro volta como toast pelo Notify: "Arquivo expirado" (o 410) ou "Nao foi possivel baixar o arquivo.".
    std::function<void(const std::string& arquivo, const std::string& nome, const std::string& chave)> chatDownload;
    // iPhone: tira as notificacoes do chat da conversa (chatClearNotices; 0: todas as do chat).
    std::function<void(int64_t conversa)> chatClearNotices;
    // iPhone: o arquivo do chat com a chave guardada (o chatDownload do iPhone), com a acao: "abrir" (a
    // pre-visualizacao, com o Compartilhar e o Salvar em Arquivos), "salvarNasFotos" ou "compartilhar".
    std::function<void(const std::string& arquivo, const std::string& nome, const std::string& chave,
                       const std::string& acao)>
        chatFile;
    // As reunioes (so no Windows): abre a reuniao no navegador padrao (reuniaoNavegador). pass: "" sem o passe. Nunca
    // espera. Nada da reuniao (o codigo, o passe) vai ao diagnostico.
    std::function<void(const std::string& code, const std::string& pass)> openMeeting;
    // O link do chat da reuniao (reuniaoLink), no navegador padrao: qualquer http ou https valido, fora da lista do
    // openUrl. Nunca espera. Nada vai ao diagnostico alem do esquema e do servidor (o nucleo escreve essa linha).
    std::function<void(const std::string& url)> openMeetingLink;
    // 0.3.0: o video (docs/ponte-windows.md, "O video (0.3.0)"), so no Windows. Ligados no executavel (Tasks 8 e 9); um
    // vazio nao faz nada. Todos chamados na thread de comandos e nunca esperam.
    // As vistas do video que a pagina mostra agora (videoViews, ja sem as que nao sao da pagina), e se e a pagina do
    // aviso (a do Porteiro).
    std::function<void(const std::vector<std::string>& views, bool noticePage)> videoViews;
    // O modo da janela (videoWindow, ou "normal" no fim da ultima ligacao): "normal", "grande" ou "telaCheia".
    std::function<void(const std::string& mode)> videoWindow;
    // A altura do aviso de ligacao recebida (noticeHeight, so da pagina do aviso), em pixels logicos de 168 a 480.
    std::function<void(int height)> noticeHeight;
    // Roda o H264Module::Ensure fora da fila de comandos (baixa e confere o modulo) e responde pelo SetH264State
    // (Installed ou Failed). So e chamado com o DesktopConfig::h264Download. Vazio: a situacao fica "baixando".
    std::function<void()> h264Ensure;
    // A privacidade do Windows nega a camera aos apps da area de trabalho (so para escolher o aviso do OpenFailed).
    // Vazio: false.
    std::function<bool()> cameraBlocked;
    // iPhone: a localizacao (docs/ponte-windows.md, "A localizacao no iPhone"). Nenhum espera.
    // Um pedido ao servidor do chat (o endereco inteiro, a chave do Authorization e o corpo em JSON). A resposta vem
    // uma vez, de qualquer thread (o status 0 sem resposta em 30 s), e o nucleo a poe na fila de comandos. Vazio: todo
    // pedido fica sem resposta.
    std::function<void(const ChatHttpRequest& request, std::function<void(const ChatHttpResponse& response)>)>
        chatRequest;
    std::function<void(bool on)> locationGps;     // liga e desliga o GPS da localizacao (so quando muda)
    std::function<void(bool on)> locationWatch;   // a vigia das mudancas grandes de lugar (so quando muda)
    // O Continuar da explicacao (locationExplained): o hospedeiro pede a permissao em dois passos, "durante o uso" e
    // depois "Sempre".
    std::function<void()> locationAsk;
    std::function<void()> openAppSettings;        // o Abrir Ajustes (locationSettings): os Ajustes do app no iPhone
};

// O app de PC. Responsavel por:
// - Entrar (spec do Windows 7.1 e 11.1): as validacoes do nucleo na ordem (servidor, ramal, senha), o registro com
//   ate 15 s pelo resultado, a conta gravada (e em uso) so depois de registrar, e as mensagens do RegistrationMessage.
//   Editar (contaId) com a senha vazia mantem a gravada. Uma conta sem senha (a migracao) abre a tela Entrar
//   preenchida, com "Digite a senha de novo para continuar.".
// - Contas: trocar (com uma ligacao, so no fim dela, com o aviso "A troca de conta fica para o fim da ligacao.";
//   o Entrar tambem espera; para uma conta sem a senha, a tela Entrar pede a senha dela com o Cancelar, e a em uso
//   continua registrada e gravada ate o Entrar registrar), remover (nao a em uso com uma ligacao; a em uso removida da a vez para a primeira das
//   outras, ou a tela Entrar sem nenhuma).
// - As ligacoes, pelo controlador; o Nao perturbe e o Atender automatico, gravados no config.json e repostos na
//   abertura; Recentes (e as perdidas desde a ultima visita a eles), contatos e configuracoes.
// - A abertura (Start): as lojas, a migracao da rc.7, o registro da conta em uso e (rc.4) a lista da empresa.
// - DialLink (o link tel:): so poe o numero no Teclado, nunca liga.
// - rc.3 (spec 3 a 8):
//   - Os atalhos (atalhos.json): saveShortcut, removeShortcut e useShortcut, com a acao da spec 3.2 pelos comandos de
//     sempre do controlador e a regra dos contatos (DialContact; a transferencia e a consulta com o numero ja pela
//     regra; Enviar teclas sem ligacao e recusado). Num atalho com o BLF tocando, com o puxar e o codigo do
//     administrador, o useShortcut liga para o PickupNumber (pelo Dial, sem a regra), em vez da acao.
//   - O BLF: assina (RegistrationPort::WatchBlf) os numeros dos atalhos com o BLF, se o administrador ligou o BLF, na
//     conta em uso (registrada no motor, sem um Entrar esperando): de novo quando os atalhos, o administrador ou a
//     conta mudam, e quando a conta volta a ficar registrada.
//   - A area do administrador (admin.json): adminLogin (a senha; 5 erradas seguidas: 30 s de espera, so na memoria),
//     adminSet (so com a area aberta), adminLogout; a area fecha sozinha depois de 10 min sem nenhum comando, e no
//     closeToTray e no quit. O Nao perturbe e o Atender automatico escondidos ficam desligados (e o comando que os
//     liga e recusado). Os servidores do administrador sao a tabela de portas da conta (AccountInput::serverPorts);
//     a porta do servidor em uso mudou: a conta registra de novo (no fim da ligacao, se ha uma, sem aviso; fora da
//     troca de conta que espera: escolher a mesma conta nao o tira, e um SetAccount no meio ja leva a lista nova).
//   - SetInternet: a internet que o host ve (InternetState.h; RegistrationPort::SetNetworkAvailable; conta.internet).
//   - O bipe do fim (ring fim): uma ligacao atendida acabou, nenhuma outra ficou e o bipeFim esta ligado.
// - rc.4 (spec da rc.4, 4 e 5): as planilhas de contatos (Planilha.h):
//   - importContacts: a janela de abrir (hooks.pickImportFile); os contatos novos entram nos meus (contatos.json),
//     numa gravacao so, sem os que ja existiam (o mesmo nome sem acento e sem caixa, o mesmo numero pelo
//     NormalizeDialString) e sem os repetidos da planilha; o resultado num toast.
//   - exportContacts: a janela de salvar (hooks.pickExportFile); os meus contatos, em ordem alfabetica, no formato
//     escolhido; o resultado num toast.
//   - A lista da empresa (contatos-empresa.json, a CompanyListStore): o link salvo no config.json (setCompanyList),
//     lido pelo executavel (hooks.fetchCompanyList, fora da thread de comandos) na abertura, a cada 15 min (contados
//     da ultima leitura que comecou), no setCompanyList e no refreshCompanyList. Uma leitura por vez: um pedido no
//     meio dela marca "de novo" e roda uma vez quando ela volta. Uma leitura boa troca a lista inteira (o vez sobe, e
//     a lista vai a interface na mensagem contatosEmpresa); uma que falha deixa a lista de antes, com o erro. A
//     leitura que volta depois de o link mudar (ou sair) e descartada. Sem o link, a lista e vazia.
//   - Os nomes (na recebida, nos Recentes, na perdida): o meu contato com o numero, depois o da lista da empresa,
//     depois o que a central mandou.
//   O diagnostico nunca leva o link nem os nomes e os numeros dos contatos: so o tipo da fonte e as contagens.
// - O modo iPhone (DesktopConfig::platform IPhone; spec do iPhone, 4.2, 6.1 e 7.1; docs/ponte-windows.md, "O modo
//   iPhone"):
//   - O estado leva plataforma "ios", a agenda, a rota de audio e o bipeTecla, e os campos do PC com o valor neutro
//     (contas so com a em uso, sem contatos nem atalhos, o administrador de fabrica, sem a lista da empresa e sem os
//     dispositivos de som).
//   - A abertura le so as contas, os Recentes e as configuracoes: sem os meus contatos, os atalhos, o admin.json (vale
//     o de fabrica), a lista da empresa e a migracao da rc.7, e sem o BLF. As contas que nao sao a em uso saem do
//     contas.json (uma linha no diagnostico, so com a contagem).
//   - Uma conta so: o Entrar que registra uma conta nova deixa so ela no contas.json. O Sair e o removeAccount da em
//     uso e volta sempre a tela Entrar: nunca troca para outra conta guardada, como o Windows faz.
//   - Os comandos do PC (a janela, o quit, a troca de conta, o som, o Iniciar com o Windows, os meus contatos, os
//     atalhos, a area do administrador, as planilhas, a lista da empresa e a atualizacao) sao recusados inteiros, com
//     uma linha no diagnostico; no Windows, os do iPhone tambem. O openExternal aceita o tel: do suporte e recusa o
//     codigo-fonte.
//   - A agenda (Agenda.h), so na memoria: o hospedeiro a entrega pelo SetAgenda (a cada contactsOpened, que chama o
//     hooks.readAgenda, e quando o app volta para a frente, tambem dos Ajustes depois do allowContacts, que chama o
//     hooks.allowContacts). Cada lista sobe o agenda.vez e vai a interface na mensagem agenda (de novo no ready, logo
//     depois do estado, com o vez maior que 0). Os nomes (na recebida, nos Recentes, na perdida): o da agenda, depois
//     o que a central mandou; o contatoId dos Recentes fica "". O diagnostico so leva a contagem e a permissao.
//   - O som e os avisos (spec do iPhone, 7.7 a 7.9): quem toca e a tela de chamada do iPhone (nenhuma mensagem ring,
//     nem no ready), e a atualizacao e a da App Store (nenhuma update: o OfferUpdate so deixa uma linha). O bipe do fim
//     (a regra do ring fim) vai ao hooks.endBeep; o keyTone, com o bipeTecla (config.json) ligado, ao hooks.keyTone;
//     o audioRoute, ao hooks.chooseAudioRoute, e a saida escolhida volta pelo SetAudioRoute (a rotaAudio); a perdida
//     que a pessoa nao viu vai tambem ao hooks.missedCall, com o texto do aviso de 2 s. O OpenRecents (o toque no
//     aviso) manda o abrir dos Recentes; o pedido antes do primeiro ready vai nele, depois do estado e da agenda.
// - 0.2.0: o chat (docs/ponte-windows.md, "O chat (0.2.0)"). No iPhone (o iPhone 1.0, "O chat no iPhone"), o mesmo, com
//   estas diferencas: o chat.computador e o nome que o hospedeiro da ao aparelho; o chatDownload vai ao hooks.chatFile,
//   com a acao (abrir, salvarNasFotos ou compartilhar; o Windows so aceita o abrir); o chatClearNotices (so do iPhone)
//   vai ao hooks.chatClearNotices; e o ready manda a janela depois da agenda, e o abrir pedido antes dele (um so, o do
//   ultimo toque: o dos Recentes ou o do chat) por ultimo.
//   - O chat.json (a ChatStore, pelo cifrador, lida na abertura): a chave do computador, a empresa dela e os ramais que
//     ja se conectaram a central neste computador. O par servidor|ramal da conta do motor entra nele a cada registro
//     (2xx), tambem o do Entrar; o estado diz se o da conta em uso esta la (chat.contaConectada). Um chat.json ilegivel
//     na abertura nunca e trocado por um registro (o par fica so na memoria): so o chatLink e o chatUnlink gravam um
//     arquivo novo.
//   - chatKey responde com a mensagem chatChave (a chave nunca vai no estado); chatLink grava a chave e a empresa (o
//     disco que recusa: um toast); chatUnlink as apaga (os ramais ficam); chatNotify vai ao hooks.chatNotice (com o Nao
//     perturbe, nada); chatBadge, ao hooks.chatBadge so quando o numero muda (comeca em 0); chatDownload, ao
//     hooks.chatDownload com a chave guardada (sem ela, ignorado).
//   - A janela na frente (SetWindowInFront: a mensagem janela, false ate a primeira chamada, depois do estado a cada
//     ready e a cada mudanca) e o clique no aviso do chat (OpenChat: o abrir do chat; o pedido antes do primeiro ready
//     vai nele, no fim, como o OpenRecents do iPhone).
//   - O chatKey, o chatNotify e o chatBadge vem do chat, sem a pessoa: nao recomecam os 10 min do administrador.
//   O diagnostico nunca leva a chave, a empresa, o titulo, o texto ou o nome do arquivo: so "chat: <comando>" (e o
//   numero do chatBadge), e um comando recusado diz so o comando e o campo.
// - iPhone 1.0: a localizacao (docs/ponte-windows.md, "A localizacao no iPhone"; o motor e o LocationEngine,
//   Localizacao.h), so no iPhone. O motor roda na fila de comandos: as tarefas dele passam pelo agendador e voltam a
//   fila, os pedidos vao ao hooks.chatRequest (com o kChatServer e a chave do chat.json) e a resposta volta a fila, e
//   o GPS e a vigia vao aos hooks.locationGps e locationWatch. A conta dele e a em uso (o ramal e o ChatPersonName).
//   - O Start na abertura e no Entrar que registra depois do Sair; o Stop no Sair (o removeAccount da conta em uso);
//     o ConsultNow no chatLink, no chatUnlink e nos outros Entrar que registram (o Editar). O SetWindowInFront(true)
//     e o Foreground do motor; o SetLocationAccess, o LocationFixArrived e o LocationWake sao as entradas do
//     hospedeiro. O 401 "chave" do motor faz o que o chatUnlink faz (apaga a chave e a lista).
//   - O estado leva o localizacao (a View do motor e a explicada); o locationExplained grava a marca da ligacao e do
//     ramal da conta em uso no config.json (localizacao_explicada: "<dona da chave>|<ramal>") e chama o
//     hooks.locationAsk; o locationSettings, o hooks.openAppSettings.
//   - O diagnostico leva so as linhas do motor: nunca a posicao, a chave, a empresa ou um nome.
// - 0.3.0: o video (docs/ponte-windows.md, "O video (0.3.0)"), so no Windows; as escolhas, nao as ligacoes (as da
//   ligacao vem nas Tasks seguintes). No iPhone (o motor baresip nao tem video), video.ligado e sempre false, os cinco
//   pedidos de video sao recusados como os do PC e o nucleo nunca chama o porto nem os ganchos do video.
//   - As escolhas que vao ao motor (RegistrationPort::SetVideoSettings), na abertura e a cada mudanca: os campos do
//     cartao Video do administrador (admin.json), os Porteiros e o h264Available, que vale o download liberado no build
//     (DesktopConfig::h264Download), o H.264 do cartao ligado, a chave da pessoa ligada (config.json: h264) e o modulo
//     instalado.
//   - A situacao do modulo H.264: desligado (o build sem o download, o cartao ou a pessoa o desliga); na abertura, ou
//     quando ele volta a ser ligado, baixando (hooks.h264Ensure) se ainda nao esta instalado; o resultado volta pelo
//     SetH264State (instalado ou falhou; com o H.264 desligado, nada muda); o h264Retry so chama de novo depois de uma
//     falha.
//   - As ligacoes (Task 7): o dial e o answer levam o video so com o video.ligado (no iPhone, nunca), que conta o H.264
//     so com o download, o cartao e a pessoa (o modulo que ainda baixa conta); o camera liga ou desliga a camera da
//     ligacao de cima; o OnCallVideo vai ao controlador (o bloco video de cada ligacao no estado). A recusa do video (o
//     OnVideoRefused do controlador: o refused do motor, ou o 488/415 que virou voz) vira um aviso (toast): o do H.264
//     se o download, o cartao e a pessoa o ligam e o modulo nao esta instalado, senao o da outra ponta.
//   - A camera (config.json: camera; "" = a primeira) vai ao motor na abertura e no setVideo; o teste da camera
//     (cameraTest) e a lista de cameras (relida no RefreshAudioDevices) vao ao estado. O ready da janela principal
//     (nao o do aviso: HandleCommand com noticePage) desliga o teste ligado, e a janela principal fora da vista
//     (SetWindowOutOfSight) tambem. O OnCameraProblem vira um aviso (toast); no OpenFailed, o texto depende do
//     hooks.cameraBlocked (vazio: false).
//   - videoViews e videoWindow so repassam ao executavel (os ganchos); o modo da janela volta a normal quando a ultima
//     ligacao acaba, menos o fixo (o videoWindow com o fixo: um tamanho que nenhuma ligacao pediu). O diagnostico
//     nunca leva o nome da camera.
//   - soVoz: enquanto ligado, o answer e o dial vao ao controlador sem o video, mesmo pedidos com ele (como o video
//     que vale so com o VideoOn); o estado o leva em video.soVoz. O nucleo guarda o ultimo valor (a interface o manda
//     de novo a cada ready dela). So no Windows.
// - 0.4.0: a sala de video em grupo (docs/ponte-windows.md, "A sala de video (0.4.0)"), so no Windows. Os quatro
//   pedidos vao ao controlador: salaAdicionar (RoomAdd; com o contato, RoomAddContact, pela regra dos contatos),
//   salaTirar (RoomRemove), salaEncerrar (RoomEnd) e salaVoltar (RoomReturn). O OnRoom vai direto ao controlador, e o
//   estado leva a sala em ligacao.sala. Cada aviso da sala (o OnRoomEvent) deixa uma linha "sala: ..." no diagnostico,
//   so com as contagens e o codigo SIP, nunca um nome ou um numero de telefone. O convidado que nao entra mostra o
//   aviso de 2 s de sempre (o endMessage, como toast). No iPhone, os quatro pedidos sao recusados como os do PC, e o
//   ligacao.sala e sempre null (o motor do iPhone nunca avisa o OnRoom).
class DesktopApp : public EngineListener {
public:
    // O tempo do Entrar (spec do Windows 7.1).
    static constexpr int64_t kLoginTimeoutMs = 15000;
    // A leitura da lista da empresa (spec da rc.4, 5.3): a cada 15 min com o app aberto.
    static constexpr int64_t kCompanyListRefreshMs = 15 * 60 * 1000;
    // A area do administrador (spec 6.1): fecha depois de 10 min sem comando; 5 senhas erradas seguidas: 30 s.
    static constexpr int64_t kAdminIdleMs = 10 * 60 * 1000;
    static constexpr int64_t kAdminLockMs = 30000;
    static constexpr int kAdminMaxFailures = 5;

    // executor: a fila de comandos (nullptr: um SerialExecutor; os testes dao uma que rodam na mao).
    DesktopApp(DesktopConfig config, DesktopHooks hooks, CallEngine& engine, RegistrationPort& port,
               FileSystem& files, SecretCipher& cipher, Clock& clock, Scheduler& scheduler,
               std::unique_ptr<Executor> executor = nullptr);
    // Shutdown(), e o tempo do Entrar (e a leitura de 15 min da lista da empresa) sai do agendador.
    ~DesktopApp() override;

    DesktopApp(const DesktopApp&) = delete;
    DesktopApp& operator=(const DesktopApp&) = delete;

    // A abertura (uma vez): carrega as lojas, migra a rc.7, aplica as configuracoes e registra a conta em uso.
    void Start();
    // Um comando da interface (JSON do protocolo). Invalido: ignorado, com uma linha no diagnostico. noticePage: veio da
    // pagina do aviso (o aviso.html), e nao da janela principal.
    void HandleCommand(const std::string& json, bool noticePage = false);
    // O numero de um link tel:/sip:/callto: (ja lido): vai para o Teclado; nunca liga.
    void DialLink(const std::string& number);
    // Os dispositivos de som mudaram (um headset entrou ou saiu): o motor rele a lista do sistema
    // (RegistrationPort::RefreshAudioDevices), e a escolha gravada vale de novo pelo nome (a que saiu fica no padrao,
    // com "(desconectado)"; a que voltou, de novo em uso). So poe na fila.
    void RefreshAudioDevices();
    // A janela foi movida (o canto de cima, em pixels da tela): grava no config.json (so se mudou). Antes da abertura
    // (Start), nada. So poe na fila.
    void SaveWindowPosition(int x, int y);
    // A pessoa mudou o tamanho da janela (a area da interface, em pixels logicos): grava no config.json, ao lado da
    // posicao (so se mudou; zero ou negativo: nada). Antes da abertura (Start), nada. So poe na fila.
    void SaveWindowSize(int width, int height);
    // O atualizador achou uma versao nova: a interface pergunta ({"type":"update"}, de novo a cada ready ate a
    // resposta), e a resposta (updateNow/updateLater) vai uma vez ao hooks.updateAnswer. Uma pergunta nova toma o
    // lugar da que estava aberta. Saindo (quit), a aberta vale "Depois". No iPhone (a atualizacao e a da App Store),
    // nada fica guardado e nada vai a interface: so uma linha no diagnostico. So poe na fila.
    void OfferUpdate(const std::string& version, const std::string& notes);
    // Um aviso de 2 s do executavel (o toast: "Termine a chamada para atualizar."). So poe na fila.
    void Notify(const std::string& text);
    // A internet que o host ve (o monitor de rede, rc.3, com o Ruling 23; InternetState.h). Sem ela (NoNetwork ou
    // NoDns), conta.internet false. NoNetwork para o registro no motor (SetNetworkAvailable(false)) e a ligacao nao
    // sai; NoDns nao mexe no motor (o registro vivo e a ligacao continuam). De NoNetwork para outro: o motor volta
    // (registra de novo, Conectando). De NoDns para Online: a conta sem registro registra de novo na hora, sem troca de
    // conta (SetNetworkAvailable(true) com a rede ja la). O mesmo valor de antes: nada. Antes de qualquer chamada,
    // Online. So poe na fila.
    void SetInternet(InternetState state);
    // iPhone: a agenda que o hospedeiro leu, com a permissao de agora (Agenda.h): na abertura, a cada contactsOpened e
    // quando o app volta para a frente (tambem dos Ajustes, depois do allowContacts). Troca a lista inteira (sem a
    // permissao concedida, vazia), sobe o agenda.vez, manda a mensagem agenda e o estado, e escreve so a contagem e a
    // permissao no diagnostico. No Windows, nada (uma linha no diagnostico). So poe na fila.
    void SetAgenda(AgendaPermission permission, std::vector<AgendaContact> contacts);
    // iPhone: a saida de som de agora, com o nome que o iPhone da ("iPhone", "Viva-voz" ou o do fone; "" sem saber),
    // tambem a trocada fora do app: a rotaAudio do estado (so na memoria). No Windows, nada (uma linha no diagnostico).
    // So poe na fila.
    void SetAudioRoute(const std::string& name);
    // iPhone: a pessoa tocou no aviso da perdida: a interface vai para os Recentes (a mensagem abrir). Antes do
    // primeiro ready (a pagina ainda carrega), o abrir fica para ele, depois do estado e da agenda. No Windows, nada
    // (uma linha no diagnostico). So poe na fila.
    void OpenRecents();
    // 0.2.0: a janela principal ficou na frente (visivel, sem minimizar e ativa, com a sessao do Windows desbloqueada e
    // conectada) ou saiu dela: a mensagem janela, so quando muda (antes da primeira chamada, false). No iPhone, o app
    // na frente (a cena ativa). So poe na fila.
    void SetWindowInFront(bool inFront);
    // 0.2.0: a pessoa clicou no aviso do chat (o do hooks.chatNotice, com a conversa dele; 0: a aba Chat): a mensagem
    // abrir do chat. Antes do primeiro ready, o abrir fica para ele, depois do estado (dois cliques: o do ultimo). Esse
    // ready e o de qualquer pagina, tambem o do aviso.html: vale porque o executavel so abre o aviso depois da primeira
    // mensagem da janela principal (MainWindow.cpp), e o primeiro ready e sempre o dela. No iPhone, o toque na
    // notificacao do chat (antes do primeiro ready, o ultimo toque vale, contra o do aviso da perdida). So poe na fila.
    void OpenChat(int64_t conversa);
    // Plano 3b: o link starsonic://reuniao/<codigo> (ja conferido pelo ParseMeetingLink): a mensagem abrir da reuniao,
    // so para a janela principal (o aviso nao a recebe). Antes do primeiro ready da janela PRINCIPAL (o do aviso nao
    // conta), espera por ele e vai no fim do ready, depois do resto (dois links: o do ultimo). No iPhone, recusado com
    // uma linha no diagnostico. Deixa "reunioes: link do app", sem o codigo. So poe na fila.
    void OpenMeeting(const std::string& code);
    // A sessao do Windows bloqueada ou desconectada (o mesmo valor que pausa a camera do motor): a mensagem sessao,
    // so quando muda (false ate a primeira chamada) e o valor de agora em todo ready da janela principal, depois do
    // estado e antes dos abrir pedidos. Nada vai ao diagnostico. No iPhone, nada. So poe na fila.
    void SetSessionLocked(bool locked);
    // iPhone: o acesso a localizacao de agora (a precisa, o "Sempre" e os servicos de localizacao), na abertura e a
    // cada mudanca. No Windows, nada (uma linha no diagnostico). So poe na fila.
    void SetLocationAccess(const LocationAccess& access);
    // iPhone: uma posicao do GPS (com ele ligado pelo hooks.locationGps). No Windows, nada. So poe na fila.
    void LocationFixArrived(const LocationFix& fix);
    // iPhone: o iPhone acordou o app (uma mudanca grande de lugar, uma ligacao). No Windows, nada. So poe na fila.
    void LocationWake();
    // 0.3.0: o modulo H.264 terminou de baixar e conferir (Installed) ou falhou (Failed), em qualquer thread: vai para a
    // fila. Com o H.264 desligado (no cartao ou pela pessoa), nada muda. No iPhone, nada. So poe na fila.
    void SetH264State(H264State state);
    // 0.3.0: a janela principal saiu da vista (minimizada, ou escondida na bandeja: a pagina nao ve, o WebView2 segue
    // visivel para ela) ou voltou. Fora da vista, o teste da camera ligado para (a luz da camera ficaria acesa sem a
    // previa a vista), com uma linha no diagnostico, e o estado sai com o video.teste false; a volta nao liga o teste de
    // novo. Sem o teste ligado (no iPhone ele nunca liga), nada. So poe na fila.
    void SetWindowOutOfSight(bool outOfSight);
    // A fila de comandos roda o que ja tinha e para; daqui em diante nada mais entra. Nunca de dentro de um gancho.
    void Shutdown();

    // EngineListener: os eventos do motor (o executavel os repassa, ou da o DesktopApp ao motor como o listener).
    void OnRegistration(int sipCode, bool active, int accountId) override;
    void OnIncomingCall(int callId, const std::string& remoteUser, const std::string& remoteName) override;
    void OnRejectedBusy(const std::string& remoteUser, const std::string& remoteName) override;
    void OnCallState(int callId, CallState state, int sipCode) override;
    void OnTransfer(int callId, int sipCode) override;
    void OnBlf(const std::string& number, BlfState state) override;
    // 0.3.0: um problema da camera, na thread de eventos do motor: vai para a fila e vira um aviso (toast).
    void OnCameraProblem(CameraProblem problem) override;
    // 0.5.0-rc.2: nenhum microfone abriu (a ligacao nao saiu ou nao foi atendida), na thread de eventos do motor: vai
    // para a fila e vira um aviso (toast).
    void OnMicrophoneProblem() override;
    // 0.3.0: o video de uma ligacao, na thread de eventos do motor: vai direto ao controlador, como o OnCallState.
    void OnCallVideo(int callId, const CallVideo& video) override;
    // 0.4.0: a sala de video, na thread de eventos do motor: vai direto ao controlador, como o OnCallVideo.
    void OnRoom(const RoomInfo& room) override;
    void OnLog(int level, const std::string& line) override;

private:
    class Names;
    class Listener;
    class LocationScheduler;
    struct LoginRequest {
        std::string accountId;   // "" = conta nova
        AccountInput input;
        std::wstring name;
    };
    // Uma troca de conta (switchTo) ou um Entrar (login) esperando o fim da ligacao.
    struct PendingChange {
        int token = 0;
        std::string switchTo;
        std::optional<LoginRequest> login;
    };

    bool IPhone() const { return config_.platform == Platform::IPhone; }
    // Na thread de comandos (todas abaixo).
    void Post(std::function<void()> task);
    // noticePage: o comando veio da pagina do aviso (HandleCommand).
    void Execute(const Command& command, bool noticePage);
    void Initialize();
    void StartPcParts();
    void HandleLogin(const Command& command);
    void StartLogin(const LoginRequest& request);
    void ApplyLogin(const LoginOutcome& outcome);
    void HandleRegistration(int sipCode, bool active, int accountId);
    void SelectAccount(const std::string& id);
    void RemoveAccount(const std::string& id);
    // (iPhone) Tira do contas.json as contas que nao sao keep ("": todas); devolve quantas sairam.
    int KeepOnlyAccount(const std::string& keep);
    void SwitchTo(const std::string& id);
    void CancelPasswordSwitch();
    void ActivateStored(const SavedAccount& account);
    // keepEngine: a conta registrada continua no motor (a troca para uma conta sem a senha).
    void ShowPasswordRequest(const SavedAccount& account, bool keepEngine);
    void DropEngineAccount();
    void ResetLogin();
    void WhenIdle(PendingChange change);
    void RunPending(int token);
    void Quit();
    void ApplyAudio();
    void SaveSettings(const Settings& settings);
    void OpenExternal(const std::string& url);
    void PublishState(bool force);
    BridgeState BuildState() const;
    void Toast(const std::string& text);
    void Log(const std::string& line) const;
    // rc.3
    int RegisterInEngine(AccountInput input);
    std::string DialRule(const std::string& number) const;
    void SaveShortcut(const Command& command);
    void UseShortcut(const std::string& id);
    std::optional<std::string> ShortcutState(const Atalho& atalho) const;
    std::vector<std::string> BlfNumbers() const;
    void UpdateBlf();
    void HandleBlf(int64_t generation, const std::string& number, BlfState state);
    void AdminLogin(const std::string& typed);
    void AdminSet(const AdminChanges& changes);
    void TouchAdmin();
    void CloseAdmin(const char* why);
    void ApplyAdminLimits();
    void HandleInternet(InternetState state);
    void ScheduleReRegister();
    void RunReRegister();
    bool EnginePortChanged() const;
    // rc.4
    void PickImport();
    void ImportFrom(const std::string& path);
    void PickExport();
    void ExportTo(const std::string& path, const std::string& format);
    void StartCompanyList();
    void SetCompanyList(const std::string& link);
    void RequestCompanyRead();
    void HandleCompanyFetch(int seq, const CompanyFetch& result);
    void ApplyCompanyFetch(const CompanyFetch& result);
    void CompanyListFailed(const char* text, const char* why);
    void CompanyListChanged();
    void ScheduleCompanyTimer();
    void CancelCompanyTimer();
    void PostCompanyContacts();
    // iPhone: a lista da empresa do servidor do chat (docs/ponte-windows.md, "A lista da empresa no iPhone").
    bool HasIPhoneCompanyList() const;
    void StartIPhoneCompanyList();
    void HandleIPhoneCompanyList(const CompanyListFields& list);
    void ClearIPhoneCompanyList(const char* why);
    // iPhone
    void ApplyAgenda(AgendaPermission permission, std::vector<AgendaContact> contacts);
    void PostAgenda();
    // 0.3.0: o video
    void StartVideo();
    void RefreshCameras();
    VideoSettings VideoChoices() const;
    void PushVideoSettings();
    bool H264Wanted() const;
    void ApplyH264Wish();
    void SetVideoChoices(const Command& command);
    void CameraTest(bool on);
    void VideoViews(const Command& command);
    void VideoWindow(const std::string& mode, bool fixed);
    void HandleH264State(H264State state);
    void HandleCameraProblem(CameraProblem problem);
    void HandleMicrophoneProblem();
    void H264Retry();
    bool VideoOn() const;
    void CameraCommand(bool on);
    void HandleVideoRefused();
    // 0.2.0: o chat
    void AddConnectedRamal();
    // iPhone 1.0: a localizacao
    LocationDeps LocationDependencies();
    std::optional<LocationAccount> LocationAccountInUse() const;
    void LocationRemoved();
    void StartLocation();
    void StopLocation();
    void ConsultLocation();
    std::string LocationExplainedMark() const;
    LocationStateView LocationViewNow() const;

    DesktopConfig config_;
    DesktopHooks hooks_;
    RegistrationPort& port_;
    FileSystem& files_;
    Clock& clock_;
    Scheduler& scheduler_;

    AccountsStore accounts_;
    ContactsStore contacts_;
    RecentsStore recents_;
    SettingsStore settings_;
    CompanyListStore company_;   // rc.4: a lista da empresa (antes do names_, que a le)
    AgendaStore agenda_;         // iPhone: a agenda (antes do names_, que a le; so na memoria)

    std::unique_ptr<Names> names_;
    std::unique_ptr<Listener> listener_;
    std::atomic<bool> registered_{false};   // lido pelo controlador (o Dial), escrito na thread de comandos
    std::unique_ptr<CallController> controller_;

    // O estado (so na thread de comandos).
    bool started_ = false;
    bool quitting_ = false;
    LoginView login_;
    LoginFlow flow_;
    std::optional<LoginRequest> loginRequest_;   // o Entrar esperando o registro
    int loginTimer_ = 0;                          // a tarefa do agendador do tempo do Entrar (0: nenhuma)
    int loginToken_ = 0;
    int engineAccountId_ = 0;       // o id do motor da conta registrada agora (0: nenhuma)
    std::string engineStoreId_;     // a conta da loja registrada agora ("" com o Entrar ou sem conta)
    std::optional<int> registration_;   // o ultimo codigo do registro da conta de agora (nenhum: esperando)
    std::optional<PendingChange> pending_;
    int pendingToken_ = 0;
    // A troca para uma conta sem a senha: a tela Entrar pede a senha dela (com o Cancelar), e a em uso continua
    // registrada e gravada ate o Entrar registrar ("" nenhuma).
    std::string passwordSwitch_;
    CallSnapshot call_;
    std::string lastEndMessage_;
    RingKind ring_ = RingKind::Stop;
    int64_t recentsSeenMs_ = 0;
    AudioView audio_;
    std::string keypad_;
    int keypadSeq_ = 0;
    std::string lastState_;
    struct UpdateOffer {
        std::string version;
        std::string notes;
    };
    std::optional<UpdateOffer> updateOffer_;   // a pergunta da atualizacao, esperando a resposta

    // rc.3 (so na thread de comandos, menos blfGeneration_).
    AtalhosStore atalhos_;
    AdminStore admin_;
    InternetState internet_ = InternetState::Online;
    // O que foi ao motor no ultimo SetAccount (o endereco, o ramal e a tabela de portas) e o registro de novo que
    // espera o fim da ligacao porque a porta do administrador mudou (fora do pending_: uma troca de conta nao o apaga).
    // O endereco e o ramal sao tambem o par dos ramais conectados do chat (0.2.0).
    std::wstring engineAddress_;
    std::wstring engineRamal_;
    std::vector<ServerPort> enginePorts_;
    bool reRegister_ = false;
    // O BLF: a lista pedida ao motor (na conta blfAccount_), a vez em que cada numero entrou nela e o ultimo estado de
    // cada numero. blfGeneration_ sobe antes de cada WatchBlf com um numero novo (o OnBlf, na thread do motor, le).
    std::vector<std::string> blfWatched_;
    int blfAccount_ = 0;
    bool blfForce_ = false;   // a conta voltou a registrar: pede a lista de novo
    std::atomic<int64_t> blfGeneration_{0};
    std::vector<std::pair<std::string, int64_t>> blfAdded_;
    std::vector<std::pair<std::string, BlfState>> blfStates_;
    // A area do administrador.
    bool adminOpen_ = false;
    int adminTimer_ = 0;
    int adminToken_ = 0;
    int adminFailures_ = 0;   // as senhas erradas seguidas (so na memoria: abrir o app de novo zera)
    AdminLoginView adminLogin_;

    // rc.4: a lista da empresa (so na thread de comandos). A lista em si e o company_.
    CompanyListStatus companyStatus_ = CompanyListStatus::None;
    std::string companyError_;   // o texto da spec 5.4 com o companyStatus_ Error
    int companySeq_ = 0;         // o vez: sobe a cada lista nova (0: nenhuma lista desde a abertura)
    int companyCount_ = 0;       // os contatos do company_ (o estado sai a cada tarefa: sem copiar a lista)
    // A leitura aberta (uma por vez): a vez dela (o callback que volta com outra vez e descartado: o de uma leitura
    // que ja voltou), o link que ela le (outro link salvo quando ela volta: descartada) e o pedido que chegou no meio.
    bool companyReading_ = false;
    int companyReadSeq_ = 0;
    std::string companyReadLink_;
    bool companyAgain_ = false;
    int companyTimer_ = 0;       // a tarefa do agendador da proxima leitura de 15 min (0: nenhuma)
    int companyTimerToken_ = 0;

    // iPhone: o agenda.vez (so na thread de comandos): sobe a cada SetAgenda (0: nenhuma lista desde a abertura). A
    // lista em si e o agenda_.
    int agendaSeq_ = 0;
    // iPhone (so na thread de comandos): a rotaAudio (a saida de som que o hospedeiro mandou; "" sem saber), se o
    // primeiro ready ja chegou (tambem no Windows, pelo abrir do chat) e o abrir pedido antes dele (vai no ready,
    // depois do estado e da agenda).
    std::string audioRoute_;
    bool interfaceReady_ = false;
    bool openRecentsPending_ = false;

    // 0.2.0: o chat (so na thread de comandos; no Windows e no iPhone). O chat.json; a janela principal (no iPhone, o
    // app) na frente (false ate o primeiro SetWindowInFront); o ultimo numero repassado ao hooks.chatBadge (0 na
    // abertura); e o abrir do chat pedido antes do primeiro ready (a conversa do ultimo clique).
    ChatStore chat_;
    bool windowInFront_ = false;
    int chatBadge_ = 0;
    std::optional<int64_t> openChatPending_;
    // O codigo do link starsonic://reuniao/<codigo> que espera o primeiro ready da janela principal (nunca no
    // diagnostico), e se esse ready ja veio (o interfaceReady_ conta o da pagina do aviso tambem).
    std::optional<std::string> openMeetingPending_;
    bool mainInterfaceReady_ = false;
    bool sessionLocked_ = false;   // a ultima sessao do Windows passada ao SetSessionLocked
    // O pedido para entrar que o aviso mostra (reuniaoPedido): so na memoria, e nunca no diagnostico. O ready da janela
    // principal o esquece (a interface que recarregou nao o conhece mais).
    std::optional<MeetingRequestView> meetingRequest_;

    // 0.3.0: o video (so na thread de comandos; so no Windows). As cameras que o motor lista (lidas na abertura e no
    // RefreshAudioDevices), o teste da camera ligado, a situacao do modulo H.264, o modo da janela do video (e se ele
    // e fixo: o fixo do videoWindow, um tamanho que nenhuma ligacao pediu) e as ultimas escolhas que foram ao motor
    // (so vai de novo o que mudou). O soVoz: as ligacoes so de voz, o ultimo valor que a interface mandou.
    std::vector<std::string> cameras_;
    bool cameraTest_ = false;
    H264State h264State_ = H264State::Off;
    std::string videoWindow_ = "normal";
    bool videoWindowFixed_ = false;
    bool voiceOnly_ = false;
    std::optional<VideoSettings> videoSent_;

    // iPhone 1.0: a localizacao (so no iPhone; so na thread de comandos). O agendador do motor (as tarefas dele voltam
    // a fila de comandos) vem antes do motor: o motor sai primeiro e tira as tarefas dele do agendador.
    std::unique_ptr<LocationScheduler> locationScheduler_;
    std::unique_ptr<LocationEngine> location_;
    bool locationRunning_ = false;   // entre o Start e o Stop do motor

    std::unique_ptr<Executor> executor_;   // por ultimo: parado primeiro (no destrutor)
};

}  // namespace starsonic
