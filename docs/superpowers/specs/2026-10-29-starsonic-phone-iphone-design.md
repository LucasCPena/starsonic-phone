# Starsonic Phone para iPhone 1.0 — especificação de design

- **Data:** 29/10/2026
- **Status:** desenho aprovado pelo responsável no chat em 29/10/2026, em cinco partes: o que a primeira versão faz, como o app é montado, a ligação com o app fechado, build e publicação, testes e etapas. A spec escrita foi aprovada pelo responsável em 29/10/2026. A etapa 1 (o motor com o baresip, no Linux) terminou em 30/10/2026, pelo plano `docs/superpowers/plans/2026-10-29-iphone-etapa-1-motor-baresip.md`; o que ela decidiu e o que deixou para as etapas seguintes está na seção 15, no fim. A parte 1 da etapa 2 (o modo iPhone da interface e do núcleo, no Linux) terminou em 30/10/2026, pelo plano `docs/superpowers/plans/2026-10-30-iphone-etapa-2a-modo-iphone.md`; o que ela decidiu e o que a parte 2 precisa ligar e conferir está na seção 16. A parte 2, o app em Swift, ganha plano próprio. As etapas 3 e 4 ainda não começaram. Em 21/12/2026, o responsável pôs na 1.0 o chat da empresa, a lista da empresa e a localização no expediente: o desenho disso está em `docs/superpowers/specs/2026-12-21-iphone-telas-novas-design.md` (aprovada em 21/12/2026), que muda as seções 3, 4.1, 5, 6, 9.2, 12, 13 e 14 desta.
- **Versão alvo:** 1.0.0 (TestFlight, depois App Store).
- **Base:**
  - o app do Windows na 0.1.0-rc.4: as telas (`windows/ui`) e o núcleo (`starsonic/desktop`), com as specs da W1, da W3 e da rc.4 e o contrato da ponte em `docs/ponte-windows.md`;
  - o Android 0.2.0-rc.3, que define o que a primeira versão faz (specs da etapa 1, da 0.2 e do visual de 26/10/2026);
  - o contrato do motor de ligações, `starsonic/phone/SipEngine.h`.

> **Decisões do responsável** (29/10/2026):
> 1. A primeira versão do iPhone é completa e já vem com push.
> 2. O push é o da própria plataforma do PABX em Nuvem (o cadastro de push do painel dela), e não um servidor da Starsonic na frente da central.
> 3. Marca própria. No iPhone, o motor de ligações é o baresip (licença BSD) no lugar do PJSIP. A licença comercial do PJSIP, necessária para a App Store, foi cotada em 29/10/2026 e ficou cara. O teste de viabilidade do mesmo dia concluiu que o baresip faz o que o app precisa.
> 4. As telas são as do Windows, dentro do app, com um modo iPhone (caminho A). Descartados: B, telas novas em SwiftUI (tudo escrito de novo, e cada mudança dependendo do Mac), e C, as telas do Android com o Compose Multiplatform (mexeria no app do Android que já funciona).
> 5. O trabalho começa no repositório público de hoje; ele será fechado depois.
> 6. A Starsonic tem um Mac: o build e a assinatura do iPhone saem dele.

## 1. Contexto

No iPhone, o iOS congela o app poucos segundos depois de ele sair da tela, e a conexão com a central cai junto. Só o push de VoIP da Apple (PushKit) acorda o app. A regra da Apple: cada push de VoIP vira, na hora, uma ligação na tela de chamada do próprio iPhone (CallKit). Um app que recebe o push e não mostra a ligação é fechado pelo iOS, e, se isso se repete, deixa de receber os avisos.

A plataforma do PABX em Nuvem já manda push. No painel dela, em Sistema → Push, cada app tem um cadastro com:
- o certificado de push do app;
- o Apple Bundle ID com o final `.voip`;
- a Server Key do Android;
- o "Tempo em Segundos Wait PUSH";
- a opção "Aguardar Ramal Online", que segura a ligação até o aparelho voltar.

O motor de ligações do Windows e do Android é o PJSIP, sob GPL. As regras da App Store não combinam com a GPL, e a licença comercial do PJSIP ficou cara (decisão 3). O baresip e a libre, sob a licença BSD, fazem o que o motor precisa (seção 6.1).

A interface do Windows já tem o tamanho de um celular: os testes dela rodam em 400×720, 340×560 e 300×440. O Android usa o mesmo visual desde 26/10/2026.

## 2. Objetivos

1. **Ramal no bolso, no iPhone:** o iPhone toca com o app fechado e a tela bloqueada.
2. **Marca própria,** com o mesmo visual do PC e do Android.
3. **As mesmas funções do Android de hoje.**
4. **Reaproveitar:** a interface e o núcleo do Windows, o contrato do motor e os testes dele. Só o que é do iPhone fica numa camada própria, em Swift.
5. **Nenhuma licença paga de terceiros.**

## 3. Critérios de sucesso (1.0)

- Uma pessoa sem conhecimento técnico instala o app, digita o servidor, o ramal e a senha (o Protocolo já vem com o padrão do perfil) e completa uma ligação, sem mexer em mais nada técnico.
- Com o app fechado (fora da tela ou tirado da lista de apps abertos) e a tela bloqueada, uma ligação para o ramal toca na tela de chamada do iPhone e pode ser atendida, com áudio nos dois sentidos. Vale:
  - no Wi-Fi e no 4G;
  - depois de 1 hora com o iPhone parado;
  - depois de reiniciar o iPhone, a partir do primeiro desbloqueio;
  - em pelo menos dois iPhones, um com o iOS 16 e um com o iOS mais novo.
- Na ligação funcionam: mudo, teclado (DTMF), viva-voz, fone Bluetooth, espera, segunda ligação, transferência direta e com consulta e conferência a três.
- O Não perturbe e o Atender automático funcionam também com o app fechado.
- O suporte identifica o app e a versão pela tela Sobre e pelo User-Agent `Starsonic Phone iOS/<versão>`.
- A pessoa não consegue mudar nada técnico além do servidor, do protocolo, do ramal e da senha.
- O consumo de bateria num dia em espera é medido no teste manual e aprovado pelo responsável.
- O app passa na revisão da App Store.
- O motor com o baresip passa nos testes do contrato do motor (seção 11.2).

## 4. O que a 1.0 entrega

### 4.1 Telas

As telas são as do Windows, no modo iPhone (seção 8).

| Tela | Conteúdo |
|------|----------|
| Entrar | Como no Windows: servidor com o protocolo, ramal e senha (com o botão de mostrar). Em "Precisa de ajuda? (11) 5060-3000", tocar no número abre o discador do iPhone. Uma conta só, sem a lista de contas. |
| Faixa de cima | Como no Windows: a conta, a bolinha de status e os botões Não perturbe e Atender automático. |
| Teclado | Como no Windows: número, teclado, sugestões dos contatos da agenda, Rediscar e Ligar. Novo no iPhone: o bipe ao digitar, como no Android 0.2.0-rc.3. |
| Recentes | Como no Windows: feitas, recebidas e perdidas. Tocar numa delas liga de volta. |
| Contatos | Os contatos da agenda do iPhone, só para ver e ligar, como no Android: busca por nome ou número; tocar liga, e um contato com mais de um número abre a escolha. Sem o "+" e sem o "⋯". Sem a permissão, o aviso "Permita o acesso aos contatos para ligar pelo nome." e o botão Permitir. |
| Ligação (no app) | A do Windows: uma ou duas ligações, Mudo, Teclado, Áudio (iPhone, Viva-voz ou o fone Bluetooth), Espera, Transferir (direta ou com consulta), Alternar, Juntar e Separar, Desligar. A tela apaga ao encostar no rosto. |
| Tela de chamada do iPhone (CallKit) | Toda ligação recebida aparece nela, com o app aberto ou fechado. Também mostra a ligação em andamento quando o app está fora da tela. Os botões dela (atender, recusar, mudo, teclado, áudio, espera, juntar) fazem as mesmas ações do app. |
| Configurações | Ligações: o tempo do Atender automático, o bipe do fim da ligação e o bipe ao digitar. Sem dispositivos de som, sem Iniciar com o Windows, sem a planilha da empresa e sem a parte de atualização. |
| Menu da conta | Editar conta, Sair e Sobre. |
| Sobre | A versão, o site, o WhatsApp, o telefone de suporte, o Enviar diagnóstico (abre a janela de compartilhar do iPhone) e os avisos de licença (seção 10). |
| Permissões | Depois do primeiro Entrar: o microfone e as notificações, cada um pela janela do próprio iPhone. Os contatos, na primeira abertura da aba Contatos. |

### 4.2 Decisões

- **Uma conta por iPhone.** Entrar com outra conta troca a que está em uso, como no Android.
- **Duas ligações, uma ativa.** A terceira que chega recebe ocupado (486), como no Windows e no Android.
- **Ligação da operadora junto com uma do ramal:** quem decide é o iPhone, como no app Telefone. A segunda aparece com as opções do próprio iPhone (recusar, pôr a primeira em espera e atender, encerrar a primeira e atender).
- **As ligações do app ficam só nos Recentes do app.** Não entram nos Recentes do app Telefone.
- **Toque:** o do iPhone, na tela de chamada. Segue o silencioso e os modos de Foco.
- **Perfil:** o mesmo `branding/perfil.ini` do Windows e do Android: porta, protocolo, proxy, SRTP, keep-alive, STUN, codecs e DTMF. O keep-alive só vale com o app na tela.
- **Codecs:** os do perfil (G.722, PCMA e PCMU). O Opus fica disponível; não há G.729.
- **iPhone com iOS 16 ou mais novo** (do iPhone 8 em diante). Só iPhone e só português.
- **Identificação:** o User-Agent `Starsonic Phone iOS/<versão>` e o Bundle ID `br.com.starsonic.phone`, o mesmo identificador do Android.
- **Versão:** 1.0.0. Cada build de teste ganha um número próprio no TestFlight.
- **Atualização:** pela App Store (e pelo TestFlight nos testes). O app não tem o aviso de atualização do Windows e do Android.

## 5. Fora do escopo da 1.0

- Atalhos, BLF e puxar ligação, área do administrador, lista da empresa e planilhas (importar e exportar), e contatos editáveis no app, como no Android.
- Várias contas, iPad, outros idiomas, vídeo, mensagens, gravação e TLS.
- Ligar pelo app Telefone, pela Siri ou pelos Recentes do iPhone.
- Distribuição fora da App Store e do TestFlight.
- Mudanças no Windows e no Android. As partes compartilhadas mudam só atrás do modo iPhone.

## 6. Arquitetura

### 6.1 As camadas

1. **Interface:** a `windows/ui` (TypeScript e Preact), sem cópia separada, mostrada num WKWebView.
   - O estado traz `plataforma: "ios"`, e a interface entra no modo iPhone (seção 8).
   - Ponte: no começo da página, o hospedeiro injeta um objeto com a mesma forma do `window.chrome.webview` do WebView2 (o `postMessage` e o evento `message`). Assim, o `bridge.ts` não muda.
2. **Núcleo:** o `starsonic/desktop` (o `DesktopApp`), compilado para o iPhone, com um campo novo em `DesktopConfig`: a plataforma (Windows por padrão, ou iPhone). No modo iPhone:
   - **Conta única:** Entrar com outra conta troca a que está em uso.
   - **Desligado (os comandos são recusados):** atalhos, BLF, área do administrador, planilhas, lista da empresa, Iniciar com o Windows, atualização, migração da rc.7, e janela (minimizar, bandeja e redimensionar).
   - **Contatos:** vêm da agenda, entregues pelo hospedeiro e guardados só na memória. Servem para os nomes (na recebida, nos Recentes e na perdida) e para a aba Contatos.
   - **Push:** o hospedeiro entrega o token. O núcleo registra com os dados de push quando há token e o Não perturbe está desligado.
   - **Bipe ao digitar:** a configuração nova, com o som tocado pelo hospedeiro.
3. **Motor:** o `starsonic/phone` ganha uma segunda implementação do `SipEngine`, sobre o baresip e a libre (4.12 ou mais nova, versão fixa no `build/deps.lock`).
   - **O que não muda:** o `CallController` e a fila de eventos. O PJSIP continua no Windows e no Android, e o CMake escolhe um dos dois.
   - **O que a interface do motor ganha:** um método só, `SetPushData`, com os dados de push que vão nos próximos REGISTER (ou nenhum). Ele registra de novo na hora, sem mexer nas ligações em andamento. O `RegistrationPort` do núcleo ganha o mesmo método. No motor do PJSIP, ele não faz nada.
   - **Módulos:**
     - `g711`;
     - `libg722`, com a libg722 da Sippy;
     - `opus`;
     - `srtp`;
     - `audiounit`, que usa o VoiceProcessingIO, o cancelamento de eco do próprio iPhone;
     - `mixminus`, para a conferência.
   - **Fora:** o módulo `g722` (usa a spandsp, sob LGPL).
   - **No baresip:** `WatchBlf` não faz nada e não avisa. `AudioDevices` devolve só o dispositivo padrão, e `SetAudioDevices` e `RefreshAudioDevices` não fazem nada, porque quem escolhe o caminho do som é o iPhone (seção 7.7).
   - **Escrito à parte:** o leitor do XML do BLF fica no motor do PJSIP, onde já está. O baresip não precisa dele nesta versão.
4. **Hospedeiro, em Swift (`ios/`):** o equivalente ao `windows/app` do Windows. Cuida de:
   - o ciclo de vida do app;
   - o WKWebView e a ponte;
   - o CallKit (`CXProvider` e `CXCallController`);
   - o PushKit (`PKPushRegistry`, tipo VoIP);
   - a sessão de áudio (`AVAudioSession`, categoria `playAndRecord`, modo `voiceChat`) e as rotas;
   - a agenda (Contacts);
   - o cifrador do núcleo, com a chave no Keychain;
   - os arquivos na pasta do app;
   - as notificações locais;
   - o sensor de proximidade;
   - o Enviar diagnóstico;
   - os ganchos do `DesktopHooks` que valem no iPhone (`post`, `log`, `openUrl`, `quit`, `sendDiagnostics`).

### 6.2 Repositório

- `ios/`: o projeto do Xcode, o código em Swift e os testes do simulador (XCTest).
- `build/ios/build-deps.sh`: monta a libre, o baresip (com os módulos da seção 6.1), a libg722 e o Opus para o iPhone. Gera um XCFramework com o aparelho (arm64) e o simulador (arm64 e x86_64), nas versões fixas do `build/deps.lock`.
- `starsonic/phone/`: os arquivos novos da implementação com o baresip.
- `windows/ui/`: o modo iPhone. A pasta não muda de nome nesta versão.
- `docs/ponte-windows.md`: uma seção nova para o iPhone, com os campos e os comandos novos.
- `docs/teste-manual-ios.md`: o roteiro do teste manual.
- `.github/workflows/ios.yml`: o build do iPhone no Mac do GitHub, sem assinatura e sem segredos.
- O job do núcleo no Linux passa a compilar e testar também o motor com o baresip.

### 6.3 Perfil e registro

O perfil é o mesmo do Windows e do Android. O tempo do registro com push é o maior que a plataforma aceitar (seção 12), para o registro continuar valendo com o iPhone dormindo.

### 6.4 Dados no iPhone

- **Arquivos do núcleo** (contas, Recentes, configurações): na pasta Application Support do app, com a proteção de arquivo "até o primeiro desbloqueio".
- **Senha:** fica cifrada pelo `Cipher` do núcleo, com a chave guardada no Keychain. A chave abre depois do primeiro desbloqueio, só neste aparelho, e não passa para outro iPhone por backup.
- **Contatos:** lidos da agenda a cada uso e guardados só na memória. O app não guarda cópia nem manda os contatos a lugar nenhum, como no Android.
- **Token de push:** só na memória do app e no registro na plataforma.
- **Diagnóstico:** o log do núcleo, sem senhas e sem contatos (`LogRedaction`), num arquivo da pasta do app. Ele sai do iPhone só quando a pessoa usa o Enviar diagnóstico.

## 7. Fluxos

### 7.1 Entrar, editar e sair

- O Entrar e o Editar são como no Windows: as validações, os 15 s pelo resultado e as mensagens.
- O Sair desregistra e apaga a conta. Os Recentes ficam, como no Android.
- Depois do primeiro Entrar, o app pede as permissões do microfone e das notificações.

### 7.2 Com o app na tela e fora dela

- **Na tela:** o app fica registrado como no Windows, com o keep-alive do perfil.
- **Ao sair da tela:** o app não faz nada; o iOS o congela. O registro continua valendo na plataforma até vencer. Com uma ligação em andamento, o app continua rodando.
- **Ao voltar para a tela:** o app registra de novo, com os dados de push.
- **A rede mudou** (Wi-Fi e 4G) com o app na tela: o app registra de novo.

### 7.3 O registro com push

1. Na abertura, e sempre que o iOS trocar o token, o hospedeiro pede o token de VoIP ao PushKit e o entrega ao núcleo.
2. O núcleo registra com os dados de push quando há token e o Não perturbe está desligado. Se o token ainda não chegou, registra sem eles e registra de novo quando ele chega.
3. O motor põe os dados de push no REGISTER no formato da plataforma (seção 12): parâmetros no Contact (como na RFC 8599) ou cabeçalhos próprios. O motor aceita os dois jeitos, e o formato fica numa função só.
4. Na plataforma entra um cadastro de push novo, pelo "Adicionar push":
   - o certificado de push do app;
   - o Apple Bundle ID `br.com.starsonic.phone.voip`;
   - "Aguardar Ramal Online" ligado;
   - o "Tempo em Segundos Wait PUSH" acertado no teste da etapa 3.

   O cadastro que já existe na plataforma, de outro app, fica como está.

### 7.4 Ligação recebida com o app fechado

1. A plataforma segura a ligação e manda o push.
2. O iOS acorda o app. Na hora, antes de devolver o push ao PushKit, o hospedeiro mostra a ligação na tela de chamada (CallKit), com:
   - o nome do contato da agenda, se o número do push bater com um;
   - senão, o número e o nome que vierem no push;
   - senão, "Starsonic Phone".
3. Ao mesmo tempo, o núcleo e o motor sobem e registram com os dados de push.
4. A plataforma entrega o INVITE, e o hospedeiro junta a ligação do motor com a da tela de chamada. A junção é pelo identificador da ligação que vier no push; sem ele, vale a primeira ligação recebida até o fim do tempo de espera. O tempo de espera do app é o mesmo "Tempo em Segundos Wait PUSH" do cadastro na plataforma.
5. **Atender antes de o INVITE chegar:** o app guarda o pedido e atende quando ele chega. Recusar antes funciona do mesmo jeito: o app recusa com ocupado (486) quando o INVITE chega.
6. **O áudio:** só começa quando o CallKit ativa a sessão de áudio. O motor abre o microfone e o alto-falante nessa hora.
7. **A tela de chamada fecha e a ligação entra nos Recentes como perdida** quando:
   - a ligação não chega até o fim do tempo de espera;
   - chega um CANCEL, porque quem ligou desistiu ou outro aparelho atendeu.

   Nos dois casos, sai o aviso "Ligação perdida de <nome ou número>".
8. **Push com uma ligação já em andamento:** é a segunda ligação, também pela tela de chamada.

### 7.5 Ligação recebida com o app na tela

O INVITE chega direto, porque o app está registrado. O motor responde 180, o hospedeiro mostra a ligação na tela de chamada do iPhone, e a interface mostra a ligação como no Windows.

### 7.6 Ligação feita

- **Ligar** pelo Teclado, pelos Recentes, pelos Contatos ou pelo Rediscar: o hospedeiro pede a ligação ao CallKit. Com o OK do iPhone, o motor liga, e o hospedeiro informa ao iPhone quando a ligação está conectando e quando conecta. Assim, o iPhone sabe que há uma ligação e pausa a música, por exemplo.
- As mensagens de ligação não completada são as do Windows.

### 7.7 Durante a ligação

- **Os botões da interface e os da tela do iPhone fazem as mesmas ações:** mudo, teclado, espera, juntar e separar, desligar. As duas telas mostram sempre o mesmo estado.
- **Áudio:** iPhone (o alto-falante do ouvido), Viva-voz ou o fone Bluetooth. A interface pede a escolha ao hospedeiro, que mostra a do próprio iPhone. Uma troca feita na tela do iPhone, ou ao ligar um fone, aparece na interface.
- **Proximidade:** a tela apaga ao encostar no rosto, com a ligação no alto-falante do ouvido.
- **Duas ligações:** só a ativa usa o microfone e o alto-falante. A outra fica em espera, com o áudio parado.
- **Conferência:** feita no iPhone, pelo `mixminus`. A central não fica sabendo, como no Windows e no Android.
- **Transferências:** a direta (REFER) e a com consulta (REFER com Replaces), como no Windows.

### 7.8 Não perturbe e Atender automático

- **Não perturbe ligado:** o núcleo registra sem os dados de push, e a plataforma não acorda o iPhone. Com o app na tela, as ligações recebem ocupado e entram como perdidas, sem tocar e sem aviso, como no Windows.
- **Não perturbe desligado:** o núcleo registra de novo com os dados de push.
- **Atender automático:** depois do tempo escolhido, o hospedeiro pede o atender ao CallKit, a mesma ação do botão Atender. Vale com o app aberto ou fechado.

### 7.9 Perdidas e notificações

Uma ligação recebida que acaba sem ser atendida gera o aviso "Ligação perdida de <nome ou número>", se a pessoa permitiu as notificações. Tocar no aviso abre os Recentes. A contagem de perdidas segue a do Windows.

## 8. Interface e marca

- **Visual:** o do Windows (manual de identidade): as cores, a fonte, os componentes e os temas claro e escuro, que seguem o tema do iPhone.
- **O modo iPhone na interface:**
  - esconde o que está fora da 1.0 (seção 5), a lista de contas, os dispositivos de som, o Iniciar com o Windows e a atualização;
  - a aba Contatos mostra a agenda, só para ver e ligar, com o aviso de permissão;
  - a tela respeita a área segura do iPhone (o entalhe e a barra de baixo);
  - tocar e segurar faz o que o botão direito faz no PC;
  - os atalhos de teclado do PC e as zonas de redimensionar a janela saem;
  - o botão de áudio da ligação abre a escolha do iPhone.
- **Ícone do app:** o da marca, o mesmo do Android, em todos os tamanhos do iPhone.
- **Tela de abertura:** o logo.
- **Na tela de chamada do iPhone:** o nome "Starsonic Phone" e o ícone da marca em modelo.
- **Textos novos para aprovar:**
  - "Permita o acesso aos contatos para ligar pelo nome." e "Permitir" (os mesmos do Android);
  - "Ligação perdida de <nome ou número>";
  - "Starsonic Phone" na tela de chamada, quando o push não traz número;
  - o pedido do microfone: "O Starsonic Phone usa o microfone nas ligações.";
  - o pedido dos contatos: "Para ligar pelo nome e mostrar quem está ligando.";
  - sem microfone: "Sem acesso ao microfone. Libere em Ajustes → Starsonic Phone.";
  - as opções de áudio: "iPhone", "Viva-voz" e o nome do fone Bluetooth.

## 9. Build e publicação

### 9.1 As bibliotecas

O `build/ios/build-deps.sh` baixa as versões fixas e confere o SHA-256 de cada uma, como o `build/android/build-deps.sh` faz. Depois, monta o XCFramework com a libre, o baresip, a libg722 e o Opus. Ele roda no Mac e no workflow `ios`.

### 9.2 O app

- O projeto do Xcode compila o núcleo (`starsonic/core`, `starsonic/phone` com o baresip e `starsonic/desktop`) e o hospedeiro em Swift.
- Ele roda o `npm run build` da `windows/ui` e põe a interface pronta dentro do app.
- No `Info.plist`:
  - os modos de segundo plano `voip` e `audio`;
  - os textos de permissão (seção 8);
  - `ITSAppUsesNonExemptEncryption` com a resposta da seção 12.
- O direito de push (`aps-environment`) fica no arquivo de direitos do app.

### 9.3 GitHub (workflow `ios`)

A cada push e pull request, num Mac do GitHub (grátis enquanto o repositório for público), o workflow:
- monta as bibliotecas;
- compila o app para o simulador;
- roda os testes do XCTest.

Ele não assina nada e não usa segredos. O workflow `build` de hoje passa a compilar e testar o motor com o baresip no Linux (seção 11.2).

### 9.4 Assinatura e certificado de push

- **Só no Mac da Starsonic,** nunca no GitHub. O Xcode cuida da assinatura sozinho, com a conta da Apple da Starsonic.
- **Na conta da Apple:** o identificador `br.com.starsonic.phone`, com push.
- **O certificado de push de VoIP do app:** cadastrado na plataforma (seção 7.3). Ele tem data de validade, e a Starsonic renova antes de vencer.
- **Nada disso entra no repositório.**

### 9.5 TestFlight e App Store

- **Envio:** do Mac para o App Store Connect.
- **TestFlight:** primeiro para a equipe da Starsonic (até 100 pessoas, sem revisão da Apple). Depois, um grupo de clientes, com a revisão de teste da Apple.
- **App Store:** pública, com o nome Starsonic Phone. Quem não tem ramal não consegue entrar.
- **Na revisão,** a Apple recebe:
  - um ramal de teste só para ela (servidor, ramal e senha);
  - uma nota explicando que o app é o ramal de uma central da Starsonic.
- **Na App Store Connect:**
  - a política de privacidade, publicada no site da Starsonic;
  - a declaração dos dados que o app usa: o ramal, o número de quem liga, o código de push e o diagnóstico, quando a pessoa manda.

## 10. Licenças

- **Peças de terceiros no app do iPhone:**
  - baresip e libre (BSD de 3 cláusulas);
  - libg722 (o código da CMU, de uso livre; a parte de Steve Underwood, em domínio público; e a da Sippy, BSD);
  - Opus (BSD);
  - Plus Jakarta Sans (OFL);
  - Preact (MIT);
  - nlohmann/json (MIT);
  - miniz (MIT), se o núcleo a levar junto.
- **Os avisos de cada uma** ficam na tela Sobre e no pacote do app.
- **Nenhuma peça de terceiros sob GPL ou LGPL entra no app do iPhone:** nem o PJSIP, nem o bcg729, nem o módulo `g722` do baresip (que usa a spandsp).
- **O código da Starsonic:** é da Starsonic. A publicação do app do iPhone na App Store não depende de licença de terceiros.

## 11. Erros e testes

### 11.1 Mensagens

As do Windows (Entrar, registro, ligação não completada), mais as da seção 8.

### 11.2 Testes automáticos (a cada build)

- **Motor com o baresip** (Linux, com o registrador falso `tests/smoke/fake_registrar.py`; o executável `phone_tests_baresip`, no job `core-tests` do workflow `build`):
  - passa nos testes do contrato, os mesmos do motor do PJSIP, um arquivo por assunto em `tests/phone/`: `test_engine_setup.cpp`, `test_engine_register.cpp`, `test_engine_network.cpp`, `test_engine_calls.cpp`, `test_engine_hold.cpp` (com o 486 na terceira ligação), `test_engine_transfer.cpp` e `test_engine_conference.cpp`, e nos que não usam o motor, `test_push_data.cpp` e `test_account_config.cpp`;
  - os que ficam só para o PJSIP: a escolha de dispositivos de som (`test_engine_audio.cpp`), o BLF (`test_engine_blf.cpp`) e os do próprio PJSIP (`test_engine_pjsip.cpp`);
  - os só do motor com o baresip, no `test_engine_baresip.cpp`:
    - os dados de push no REGISTER, nos dois formatos, e o registro sem eles;
    - o `SetPushData` registrando de novo sem derrubar uma ligação em andamento;
    - a troca de rede: os endereços locais lidos de novo e o REGISTER a caminho no TCP;
    - o áudio só na ativa, e nas duas na conferência (seção 7.7), pelo `SipEngineTestAccess`;
    - os módulos contra o `build/deps.lock`, o keep-alive, o motor destruído com um REGISTER a caminho e criado de novo no mesmo processo;
    - o que este motor faz de diferente do PJSIP (seção 15) e o `OnLog` que lança.
- **Núcleo no modo iPhone** (doctest):
  - a conta única;
  - os comandos do PC recusados;
  - os nomes vindos da agenda;
  - o registro com e sem os dados de push (com e sem token, Não perturbe ligado e desligado);
  - a configuração do bipe ao digitar.

  O modo Windows continua passando em todos os testes de hoje.
- **Interface no modo iPhone** (Playwright):
  - as fotos das telas nos tamanhos do iPhone (375×667, 390×844 e 430×932), nos temas claro e escuro;
  - a conferência de acessibilidade (axe);
  - o que fica escondido;
  - a aba Contatos com e sem a permissão.
- **Hospedeiro** (XCTest, no simulador):
  - a ponte;
  - a ligação entre o CallKit e o motor, com um motor falso;
  - os casos do push: atender antes do INVITE, recusar antes do INVITE, INVITE que não chega, CANCEL e push com uma ligação em andamento;
  - o Não perturbe tirando os dados de push.

### 11.3 Teste manual (`docs/teste-manual-ios.md`)

Num iPhone de verdade, antes de cada versão:
- **Os casos da seção 3:**
  - receber com o app aberto, em segundo plano, tirado da lista e com a tela bloqueada;
  - no Wi-Fi e no 4G;
  - depois de 1 hora parado;
  - depois de reiniciar.
- **Atender e recusar antes de a ligação chegar,** quem ligou desistir e outro aparelho atender.
- **Na ligação:**
  - o áudio nos dois sentidos, o mudo e o teclado (a URA entende cada tecla uma vez);
  - o viva-voz, o fone Bluetooth e a proximidade;
  - a espera, a segunda ligação (só a ativa com áudio) e a ligação da operadora junto;
  - as duas transferências e a conferência.
- **Com o app fechado:** o Não perturbe e o Atender automático.
- **A bateria** num dia em espera.
- **Os aparelhos:** pelo menos dois iPhones, um com o iOS 16 e um com o iOS mais novo.

## 12. Entradas necessárias da Starsonic

1. **A conta de desenvolvedor da Apple, em nome da Starsonic,** com o número D-U-N-S, e o nome de quem fica responsável por ela.
2. **O manual do push da plataforma:**
   - o formato dos dados de push no REGISTER;
   - o que vem no push (o número, o nome e o identificador da ligação);
   - o máximo do "Wait PUSH" e o que o "Aguardar Ramal Online" faz;
   - o tempo máximo de registro, e o que acontece com o registro quando a conexão cai;
   - se a plataforma manda o push para o ambiente de teste da Apple ou só para o de produção.
3. **O Mac com o Xcode atualizado.** De preferência, ligado ao Claude pelo app do Claude no Mac, para os builds rodarem lá direto.
4. **Os aparelhos e o ramal de teste:** dois iPhones de teste (um com iOS 16 e um com o iOS mais novo) e um ramal de teste no servidor que já está na versão nova da plataforma.
5. **O ramal da revisão da Apple:** um ramal de teste só para ela.
6. **A política de privacidade,** publicada no site da Starsonic.
7. **As imagens da App Store:** as fotos de tela e o texto da página do app. Eu preparo um rascunho para aprovar.
8. **A resposta sobre criptografia** para a Apple: o app usa só a criptografia padrão (SRTP e a autenticação SIP). Eu preparo a resposta para aprovar.
9. **A aprovação dos textos novos** da seção 8.

## 13. Riscos

| Risco | O que fazer |
|------|-------------|
| Áudio no iPhone com duas ligações: o baresip abre o áudio por ligação, e o iPhone tem um microfone só. | O motor para o áudio da ligação que vai para a espera e o retoma na volta. Teste no aparelho na etapa 2. |
| O áudio começar antes de o CallKit liberar a sessão (som mudo ou cortado). | O motor só abre o áudio depois do `didActivate`. Teste no aparelho nas etapas 2 e 3. |
| O formato de push da plataforma não servir para um app de fora, ou o registro vencer com o iPhone dormindo e o push parar. | Combinar com o fornecedor da plataforma. Em último caso, a Starsonic põe um servidor SIP próprio, com push, na frente da central. |
| Dois motores (PJSIP e baresip) com comportamentos diferentes. | A mesma bateria de testes do contrato para os dois. |
| A revisão da Apple recusar (app que parece site, ou VoIP fora das regras do CallKit). | A integração nativa (CallKit, PushKit, áudio, agenda), o ramal de teste e a nota para a revisão. |
| O certificado de push vencer. | Um lembrete antes da data de validade (seção 9.4). |
| O repositório público mostrar o trabalho do iPhone. | Decisão do responsável (decisão 5). Antes de fechar o repositório, as atualizações do Windows e do Android precisam passar a vir de outro lugar. |

## 14. Etapas e próximos passos

Cada etapa termina com algo que dá para testar.

1. **O motor com o baresip, no Linux:** passa nos testes da seção 11.2. Não precisa do Mac nem da Apple. Se der muito errado, a licença comercial do PJSIP volta a ser a saída. Feita em 30/10/2026 (seção 15).
2. **O app no iPhone, com o app aberto:** entra, liga, recebe e faz todas as funções da seção 4. Instalado pelo Xcode num iPhone de teste, pode começar antes da conta paga da Apple. A parte 1, o modo iPhone da interface e do núcleo, no Linux, foi feita em 30/10/2026 (seção 16); a parte 2 é o app em Swift, em três planos: a base do app (feita em 28/12/2026, seção 17), as ligações e o resto das telas.
3. **O push:** a ligação com o app fechado (seção 7.4). Precisa da conta da Apple, do certificado e do manual da plataforma. O teste vai pelo TestFlight.
4. **A publicação:** a revisão da Apple e a App Store.

O plano de implementação da etapa 1 vem primeiro. As etapas 2 a 4 ganham plano próprio quando as entradas da seção 12 chegarem.

## 15. Como ficou (etapa 1)

A etapa 1 terminou em 30/10/2026, pelo plano `docs/superpowers/plans/2026-10-29-iphone-etapa-1-motor-baresip.md`. O motor com o baresip (`starsonic/phone/baresip/`) passa no Linux, contra o registrador falso, nos testes do contrato do motor e nos só dele (seção 11.2), também com o ASan, o UBSan e o TSan. Aqui ficam as decisões tomadas durante a construção, com o que cada uma custa se estiver errada, o que ficou de fora e o que as etapas 2 e 3 precisam conferir. Onde o contrato (`starsonic/phone/SipEngine.h`) não diz, a referência foi o motor do PJSIP.

### 15.1 O registro

- **O cliente de REGISTER é do próprio motor,** sobre a pilha SIP da libre (`sip_drequestf`), e não o `sipreg` da libre. O `sipreg` não deixa saber se há um REGISTER a caminho, não para as novas tentativas sem tirar o registro do servidor e manda a saída sozinho quando é destruído; o contrato pede o contrário nos três casos. O registro do baresip fica desligado (`regint=0`), e a conta do baresip serve só às ligações.
- **O REGISTER:**
  - o `Expires` vai no cabeçalho, porque o registrador falso e muitas centrais só leem ele;
  - o Contact é escrito na hora do envio, com o endereço local do socket que manda o pedido;
  - um 401 ou 407 leva o Digest, e o pedido sai de novo uma vez; um 423 também sai de novo uma vez, com o `Min-Expires` da resposta, que passa a ser o tempo pedido da conta;
  - o tempo concedido é o `expires` do nosso Contact no 2xx; sem ele, o `Expires` do 2xx; sem os dois, o pedido.
- **A renovação é a do PJSIP, linha a linha,** e não o "concedido menos 5 s" do resumo do plano: com 6 a 9 s concedidos, ela sai aos 5 s. Custo se errado: nenhum.
- **As novas tentativas são as do PJSIP:** depois de 408, 480, 500, 502, 503, 504, 6xx ou um erro de transporte, a primeira em 0 a 10 s e as seguintes a cada 290 a 310 s, até um 2xx; depois de outro código (403, 404...), nenhuma.
- **O pedido a caminho:** um REGISTER pedido com outro a caminho (o `Reregister`, o `SetPushData`, a rede que volta, a troca de rede) sai logo depois da resposta dele, e essa resposta nunca vira evento. O PJSIP aceita o 2xx do pedido a caminho como a renovação. A regra única é mais simples, e nenhum teste do contrato distingue as duas. Custo se errado: um REGISTER a mais nesses casos.
- **O `SetPushData`, com conta e rede, registra de novo na hora também com a conta sem registro** (depois de uma falha, ou depois do pedido a caminho). Custo se errado: um REGISTER a mais numa conta que já falhou.
- **A saída de uma conta sem registro** (a última resposta foi uma falha, ou nenhuma chegou) não manda o REGISTER com Expires 0, como no PJSIP, que nesse caso recusa a saída. O `OnRegistration(200, false, id)` chega do mesmo jeito, uma vez. Custo se errado: a central não recebe uma saída de um registro que ela não tinha.
- **O `SetAccount` e o `RemoveAccount` desligam as ligações com o `Disconnected` de sempre,** como o contrato diz. Só o destrutor as encerra sem eventos, porque a fila dos eventos já parou. Aqui cada ligação sai das vagas dentro do `Run`, então não há a espera de até 2 s do PJSIP. Custo se errado: nenhum, o contrato manda.
- **Com a conta saindo, a ligação que chega recebe 480, sem evento,** como no PJSIP.

### 15.2 A troca de rede

- **O `HandleIpChange` lê de novo os endereços locais antes de refazer os transportes.** O baresip só lê os endereços das interfaces ao subir, e o `uag_reset_transp` abre os transportes SIP nos endereços dessa lista. O plano mandava só o `uag_reset_transp(false, false)`: numa troca do Wi-Fi para o 4G, os transportes voltariam no endereço da rede de antes, e a conta ficaria sem registro até o app reiniciar. A revisão final achou a falta, e o motor segue agora a receita do módulo `netroam` do próprio baresip, num `Run` só:
  1. esvazia a lista;
  2. põe nela os endereços de agora das interfaces, pelo filtro do baresip, e o 127.0.0.1 dos testes, com o mesmo código da subida;
  3. lê de novo os servidores de DNS do sistema (`net_dns_refresh`);
  4. refaz os transportes e registra, como antes.

  No Linux, o teste simula a lista velha com a lista vazia (`SipEngineTestAccess::FlushLocalAddresses`): depois do `HandleIpChange`, a conta registra de novo, e uma ligação recebida e uma feita funcionam, em UDP e em TCP. A troca de verdade fica para o aparelho (15.10). Custo se errado: umas 15 linhas que o Linux só exercita por simulação.
- **O hospedeiro chama o `HandleIpChange` a cada troca de caminho** (do Wi-Fi para o 4G e de volta, ou uma rede nova), e não só o `SetNetworkAvailable(true)`. Só o `HandleIpChange` lê os endereços de novo, refaz os transportes e tira do caminho o REGISTER que ia pela conexão TCP de antes. O `Reregister`, o `SetPushData` e a rede que volta, com um pedido a caminho numa conexão TCP morta, esperam o Timer F da libre (32 s).
- **No TCP, o REGISTER a caminho é largado na troca de rede,** e o novo sai na hora. O `uag_reset_transp` fecha a conexão sem avisar a transação do pedido, que só acabaria no Timer F, com o REGISTER da troca esperando atrás dela pela regra do pedido a caminho. As contas da central usam TCP, e o iPhone troca de rede o tempo todo: 32 s sem registro é ligação perdida. A resposta do pedido largado não vira evento. No UDP, as repetições do pedido já saem pelo socket novo, e a regra do pedido a caminho segue. Custo se errado: umas linhas e um teste.
- **A ligação em andamento não manda re-INVITE na troca de rede** (`uag_reset_transp(…, reinvite=false)`): o outro lado continua mandando o áudio para o endereço de antes. O PJSIP, no padrão dele, manda o re-INVITE com o endereço novo. A etapa 2 decide no aparelho.

### 15.3 A conexão TCP

- **Uma conexão que o servidor fecha só é notada na renovação seguinte.** A libre só avisa o fim de uma conexão pelo keep-alive da RFC 5626 (`sip_keepalive_start`), que pede a resposta do servidor. O PJSIP percebe na hora.
- **O keep-alive do motor (`\r\n\r\n`) numa conexão morta abre outra, sem registro e sem aviso,** porque a libre conecta de novo para mandar. O registro só volta a valer na conexão nova na renovação seguinte.
- **A libre fecha a conexão TCP que fica 900 s sem nada chegar.** Isso pesa na etapa 3: o tempo do registro com push vai ao máximo da plataforma (seção 6.3), e talvez a plataforma não responda ao keep-alive.

### 15.4 As ligações

- **Os módulos no Linux** são os da lista `baresip.modules` do `build/deps.lock`: `g711`, `libg722`, `opus`, `srtp`, `stun` e `mixminus`. O `stun` entrou para o STUN da mídia do perfil; o `audiounit` (6.1) é da etapa 2, no iPhone. O `phone_tests_baresip` confere a lista do motor contra a do `deps.lock`, nome a nome e na ordem, em todo build: o script do baresip só roda no CI quando falta o cache. Custo se errado: um teste e uma função a mais.
- **O `AudioDevices` devolve a lista vazia** (com o `nullAudio` dos testes, só o dispositivo nulo), e não "só o dispositivo padrão" (6.1): o padrão do sistema é o -1, que o contrato não põe na lista e o `SetAudioDevices` aceita.
- **O 127.0.0.1 entra na lista dos endereços locais do baresip,** que o filtro dele deixa de fora: sem ele, nenhuma ligação com o registrador falso, no 127.0.0.1, acha o endereço da mídia. No iPhone ele só abre um transporte SIP a mais no 127.0.0.1, que nenhum destino de verdade escolhe. Ele é IPv4, e numa rede só IPv6 não atrapalha.
- **A ligação que chega toca até quem liga desistir** (`call_local_timeout 0`), como no PJSIP: o padrão do baresip a recusa com 486 depois de 120 s.
- **O limite de ligações do próprio baresip é 8** (`call_max_calls`). Uma ligação desligada que ainda espera a resposta do outro lado (o CANCEL de uma feita que não teve 18x, o BYE de uma atendida que não teve o ACK) conta nesse limite. Com o 4 de antes, uma ligação que chegasse nessa hora levava o 486 do próprio baresip, sem passar pelo motor e sem o `OnRejectedBusy`. A regra das duas ligações continua do motor, com o 486 e o `OnRejectedBusy` da terceira. Custo se errado: nenhum; o motor nunca passa de duas.
- **O `Hangup` que precisa da resposta do outro lado espera por ela.** O de uma feita antes de qualquer 18x manda o CANCEL quando o 18x chega: antes dele, a libre larga o INVITE sem cancelar, e um 200 que viesse depois ficaria sem ACK e sem BYE. O de uma recebida atendida antes do ACK manda o BYE depois do ACK, para ele poder ser repetido. O `Disconnected` sai na hora. O BYE de quem ligou, antes do ACK dele, dá `Disconnected/200`, como o BYE de qualquer lado. Custo se errado: umas linhas a mais.
- **Uma ligação que acaba sem resposta final** dá 408 com o tempo esgotado e 503 nos outros erros, os códigos do PJSIP.

### 15.5 Duas ligações e um microfone só

- **Um microfone só:** o baresip abre o áudio por ligação, e o motor para o áudio de toda ligação que não é a ativa (`audio_stop`) logo depois de cada SDP aplicado, num temporizador de 0 ms, porque o baresip abre de novo a fonte de som de uma ligação em espera a cada SDP dela. A fonte da em espera ainda abre por um instante a cada renegociação, e nenhum RTP sai durante a espera. A ideia do revisor, uma fonte de silêncio só para a em espera (`audio_set_source`), fica para a etapa 2, com o `audiounit` de verdade. Custo se errado: retrabalho na etapa 2, que é onde o áudio de verdade entra.
- **A ativa é uma marca do motor,** como no PJSIP, e não "a confirmada fora da espera": uma ligação confirmada quando a outra já é a ativa fica sem o áudio até um `Activate`.
- **O `Activate` é o `Focus` do PJSIP:** a escolhida vira a ativa e a outra perde o áudio na hora; a espera da outra é de boa vontade; o resultado é só o da retomada da escolhida, e, nos dois motores, uma retomada que não sai dá false, com a escolhida ainda em espera. Antes, com a espera da outra presa numa renegociação, a ligação que o app já mostrava em espera seguia com o microfone. Custo se errado: umas linhas e dois testes.
- **Um pedido que manda re-INVITE espera até ~2 s a renegociação anterior da ligação** (`MakeCall`, `Answer`, `Activate`, `SetHold`, `Join` e `Split`), conferindo a cada 20 ms, porque a recusa de um re-INVITE não vira evento do baresip. Passado o prazo, o `MakeCall` e o `Answer` seguem assim mesmo, e a outra fica fora da espera e sem o áudio daqui, como no PJSIP: atender é o principal do app. Custo se errado: umas linhas.
- **Cada pedido começa limpo,** e a espera da outra que não sai é tentada e escrita no log uma vez por pedido. O `Activate` só volta sem fazer nada quando a escolhida já é a ativa com o áudio aberto; sem o áudio, ele o devolve sem re-INVITE.

### 15.6 Teclas, mudo e transferências

- **Uma transferência no ar por vez, nas duas ligações juntas:** o `Transfer` e o `TransferAttended` são recusados com outra ainda sem resultado, também da outra ligação. No PJSIP, só o `CallController` impede o segundo pedido.
- **A transferência que acaba com erro avisa o `OnTransfer`:** 408 com o tempo esgotado e 503 nos outros erros, como no PJSIP. O baresip só escreve a linha de informação `call: subscription closed: <erro>`, sem evento, e o motor a lê no gancho das linhas do baresip, que monta pelo menos as de informação em qualquer nível do log. A linha não diz de qual ligação ela é: daí a regra de uma por vez. Um teste pina o texto. Custo se errado: código preso ao texto de uma linha do baresip (o do commit do `deps.lock`) e uma segunda transferência simultânea recusada.
- **O 202 sem NOTIFY nenhum deixa a transferência pendente até a ligação acabar,** como no PJSIP: nenhum dos dois tem prazo para o NOTIFY. Um prazo do motor erraria com o colega ainda tocando, porque nem o 202 nem os NOTIFY 1xx chegam ao motor. Custo se errado: com uma central que não manda o NOTIFY, a transferência fica pendente até a ligação acabar e segura as da outra ligação.
- **O REFER que chega é recusado com 501,** pela chave `call_transfer=no` da conta: com ela, a libre responde 501; sem ela, o baresip aceitaria com 202 antes de qualquer evento. O PJSIP recusa com 603. As duas recusam só a transação, e a ligação segue igual. Custo se errado: a central vê 501 em vez de 603.
- **O INVITE com Replaces é recusado com 603** antes de o baresip aceitar a ligação (o aceite dele fecharia a ligação trocada), sem evento e sem mexer na ligação de agora, como no PJSIP.
- **Diferenças do PJSIP que ficam,** e que o app não usa: todo INVITE com Replaces leva 603 (o PJSIP dá 481 quando nenhum diálogo casa); as teclas `a` a `d` minúsculas são recusadas (o PJSIP as aceita, e o app só manda `0-9*#`); o `Allow` sai sem o REFER, coerente com a recusa. Custo se errado: nenhum para quem usa.
- **Os testes do REFER e do Replaces recebidos ficam no `test_engine_baresip.cpp`,** com comandos novos no registrador falso; o motor do PJSIP não ganhou teste do 603. Custo se errado: o PJSIP segue sem esse teste, como antes.
- **O mudo** é a marca `audio_mute` de cada ligação, de agora e das próximas; na conferência, como no PJSIP, os dois do outro lado continuam se ouvindo.

### 15.7 A conferência

- **A mesa é o `mixminus`,** ligado pela marca `audio_set_conference` de cada ligação. O motor não usa o comando `conference` do módulo, que retomaria todas as ligações por conta própria.
- **Na conferência as duas ligações ficam com o áudio aberto:** duas fontes e duas saídas, que a etapa 2 confere no aparelho. Se o RTP de uma para no meio, o `mixminus` atrasa o som que sai para a outra em até ~19 ms por quadro. Os testes conferem só as marcas e o estado, porque o áudio nulo não manda amostras.
- **O `SetHold` de uma delas** a tira do som e da mistura, e a conferência segue com a outra, como no PJSIP; só o `Activate` (ou o `SetHold(false)`) a desfaz.
- **Duas diferenças do PJSIP no `Join`:** com as duas em espera, o motor confere as duas ofertas antes de mudar algo; e quando uma ligação acaba durante a espera do `Join`, a outra fica como estava (a em espera segue em espera, até um `Activate`). Quem usa ouve o mesmo nos dois motores: silêncio até um `Activate`. Custo se errado: uma diferença do PJSIP que nenhum teste do contrato confere.

### 15.8 Mídia, o log e os dados de push

- **O STUN aqui é só da mídia** (`medianat=stun`, com o primeiro servidor do perfil como o `stunserver` da conta), nunca o Contact do SIP.
- **O SRTP opcional do perfil é o `srtp` do baresip:** a resposta leva o `a=crypto` num `RTP/AVP` também quando a oferta não trouxe nenhum (o "melhor esforço" do módulo). A etapa 2 confere como a central lida com isso.
- **O registrador falso nunca pede autenticação num INVITE,** nos dois motores: o 401 e o 407 das ligações ficam para o teste no aparelho.
- **Nenhuma exceção volta para a libre e o baresip, que são C,** e um `OnLog` que lança (um `bad_alloc` no app) só perde a linha: os ganchos do log, do trace do SIP e dos eventos têm o `try/catch`, e o log do próprio motor também. Antes da revisão final, o do motor não tinha, e um `OnLog` que lançasse no resultado de uma transferência deixava uma vaga com a ligação que o baresip solta logo depois do aviso. Custo se errado: nenhum, só a linha perdida.
- **O laço que para sozinho:** depois que o `re_main` volta sem o pedido do destrutor, o `BaresipLoop::Run` não roda mais nada (escreve no log e devolve false), e o motor não solta mais nada da libre. Custo se errado: umas linhas a mais.
- **Os dados de push** (o `PushDataProblem`, o mesmo nos dois motores) também recusam os nomes de cabeçalho de uma letra só, que são a forma compacta de outro cabeçalho (o `m` seria um segundo Contact), o `Proxy-Authorization`, que a libre escreve depois de um 407, e os nomes com `` ` `` ou `%`, que o nome de um parâmetro do Contact não aceita soltos. Os nomes vêm do código do app, e não da rede, e o Windows e o Android não chamam o `SetPushData`. Custo se errado: um nome de push desses recusado.

### 15.9 Falhas conhecidas

- **Uma falha assíncrona de um re-INVITE** (um erro de transporte no TCP, ou o DNS que falha depois) deixa a libre com a oferta no ar para sempre, porque só o tempo esgotado a desfaz: aquela ligação não vai mais para a espera nem volta dela (cada pedido espera os ~2 s e é recusado), e o `CallController` mostra o estado errado.
- **Uma feita que só teve o 100 Trying espera o 18x para mandar o CANCEL** do `Hangup`, porque o baresip não avisa o 100. Com uma central, o 18x vem logo depois.
- **O pedido largado na troca de rede** (15.2) deixa uns 2,4 KB na lista de pedidos da libre até o fim do SIP. Um largado ainda no DNS (só com o servidor por nome) segue e manda depois um REGISTER sem Contact, cuja resposta é ignorada.
- **O `SendDtmf` devolve true quando as teclas do RFC 2833 não saem agora:** numa ligação em espera, ou sem o áudio daqui, elas esperam na fila e saem na retomada (o app só manda teclas para a ativa); sem o `telephone-event` na resposta do outro lado, elas se perdem, e o PJSIP devolve erro.
- **O NOTIFY final com `Subscription-State: terminated` e um sipfrag 1xx** termina a assinatura do REFER sem erro e sem linha do baresip: nenhum `OnTransfer`. Raro.
- **Uma assinatura velha da outra ligação** que falhe mais tarde conta contra a transferência no ar, porque a linha do baresip não diz a ligação. Pede um outro lado que mantenha a assinatura depois de uma falha final.
- **O motor destruído logo depois do fim de uma ligação cujo REFER ainda espera o NOTIFY final** deixa uns 48 KB da pilha SIP sem soltar, uma vez.
- **Se o pedido de fim do laço falhar no destrutor** (`re_thread_async_main`, só sem memória), a espera pela thread do laço não acaba.

### 15.10 O que a etapa 2 confere no aparelho

O Linux não troca de rede, não tem rede só IPv6 e não tem o áudio do iPhone. Por isso, no iPhone:

1. **A troca de rede de verdade,** do Wi-Fi para o 4G e de volta, em UDP e em TCP, com e sem ligação: a conta volta a registrar em poucos segundos, e o diagnóstico mostra o REGISTER saindo do endereço novo. O hospedeiro chama o `HandleIpChange` a cada troca (15.2). É também onde se decide o re-INVITE da ligação em andamento. Conferir também o primeiro instante depois da troca: o `uag_reset_transp` desiste no primeiro endereço da lista que não dá para usar ainda (um IPv6 provisório, por exemplo; os de link-local também entram, `use_linklocal` ligado), e o motor tenta uma vez só, enquanto o `netroam` do baresip espera 1 s e tenta de novo. Se acontecer, fazer como ele.
2. **Uma rede só IPv6** (NAT64 e DNS64), que a revisão da Apple exige.
3. **A central pelo nome** depois de uma troca, com os servidores de DNS da rede nova. Cuidado conhecido: se o `HandleIpChange` roda num instante em que o sistema ainda não tem servidor de DNS (sem rede, ou o DNS da rede nova ainda não configurado), o `net_dns_refresh` deixa a libre sem servidor nenhum. Daí toda consulta falha, até a de um nome que está no cache, até o próximo `HandleIpChange`; no iOS os servidores vêm só do `res_ninit`. A correção provável é trocar os servidores só quando o sistema dá pelo menos um, ou atualizar também no `SetNetworkAvailable(true)`.
4. **O áudio com o `audiounit`:** só a ativa com o microfone, a fonte da em espera que abre por um instante a cada renegociação (e a ideia da fonte de silêncio), as duas fontes e as duas saídas da conferência, e o áudio só depois do `didActivate` do CallKit.
5. **A central de verdade:** o `a=crypto` nas respostas `RTP/AVP` com o SRTP opcional e o 401 e o 407 nos INVITE.
6. **A espera e a retomada durante uma troca de rede no TCP** (a falha assíncrona do re-INVITE, 15.9) e o CANCEL depois de um 100 Trying sem 18x.

### 15.11 Para depois

- **Antes da etapa 3,** o registrador falso ganha os comandos do 423 (`Min-Expires`) e do 407, com testes dos dois caminhos do motor, que hoje foram conferidos só à mão. O 423 pesa na etapa 3, quando o tempo do registro com push vai ao máximo da plataforma. O proxy de saída e o formato do STUN na conta (`;medianat=stun;stunserver=stun:<servidor>`) também foram conferidos só à mão e ganham testes junto.
- **Um teste mais forte da troca de rede:** o de agora esvazia a lista de endereços antes do `HandleIpChange` e passaria mesmo sem o `net_flush_addresses`. Um gancho que deixe na frente da lista um endereço que não é desta máquina prenderia essa linha, que é a que conserta o caso do aparelho.
- **Da camada do app:** o `CallController` ignora o retorno do `Activate`, do `SetHold` e do `Join`, nos dois motores. Uma espera que não sai aparece como em espera, com o microfone aberto para o outro lado, e uma retomada que não sai aparece como ativa. Quando uma ligação acaba durante a espera do `Join`, o app mostra a que fica em andamento sem chamar o `Activate`.

### 15.12 O processo

- O trabalho foi direto no `main`, sem ramo, que é a regra do responsável para este repositório. Custo se errado: um revert no `main`.
- O CI de cada tarefa foi conferido pelo controlador em paralelo com a revisão, e a tarefa só fechou com ele verde. Custo se errado: nenhum.
- O `Co-Authored-By` de cada commit nomeia o modelo que o escreveu. Custo se errado: só a linha de atribuição.
- Um caso de `test_engine_network.cpp` ficou fora do `phone_tests_baresip` da Task 3 até a Task 4, porque precisava das ligações. Custo se errado: um caso fora por uma tarefa.
- As quatro células do `docs/teste-manual-android.md` que apontavam para testes que mudaram de arquivo foram corrigidas na Task 1. Custo se errado: nenhum.
- A Task 7 juntou às dela os minors da Task 6 e dois do `Activate` da Task 5, e a rodada de correção dela juntou mais quatro achados pequenos: nenhum teste que falha ao acaso, nenhuma exceção que volta para o C e nenhuma ligação que fica muda ficaram para depois. Custo se errado: um diff maior para a revisão.
- A revisão final pediu as correções que esta seção já descreve (a troca de rede, o log do motor, o limite de ligações do baresip, os nomes dos dados de push e os comentários do `SipEngine.h`) antes de dar a etapa por feita, e elas entraram numa onda só. Custo se errado: uma onda um pouco maior.
- O TSan roda com uma libre montada sobre as pthreads: com as threads do C11 da glibc, o TSan do GCC 13 não enxerga a trava da libre e acusa corridas que não existem.

## 16. Como ficou (etapa 2, parte 1)

A parte 1 da etapa 2 terminou em 30/10/2026, pelo plano `docs/superpowers/plans/2026-10-30-iphone-etapa-2a-modo-iphone.md`. A interface (`windows/ui`) e o núcleo (`starsonic/desktop`) ganharam o modo iPhone e foram testados no Linux:

- a interface, pelo Playwright, em três tamanhos de iPhone (375×667, 390×844 e 430×932), no claro e no escuro;
- o núcleo, pelo `desktop_tests`.

O contrato entre os dois é a seção "O modo iPhone (etapa 2)" do `docs/ponte-windows.md`, ainda no protocolo v1. O Windows segue igual, com uma exceção sem efeito: a chave nova no `config.json` (16.2).

Esta seção guarda:

- as decisões tomadas durante a construção, com o que cada uma custa se estiver errada;
- os textos;
- o que a parte 2 (o app em Swift) precisa ligar e o que ela precisa conferir no aparelho;
- o que ficou para depois.

### 16.1 A interface

- **O que é só do PC some no iPhone:**
  - a barra de título, os atalhos de teclado e a aba Atalhos;
  - a atualização e a área do administrador.

  O Sair do Menu é o da conta e pede confirmação antes.
- **O "Remover" do Editar conta não aparece no iPhone,** porque lá quem tira a conta é o Sair. Custo se errado: uma linha.
- **A busca dos Contatos segue a do Android:** procura sempre pelo nome, sem ligar para acento nem maiúscula, e também pelos dígitos quando o texto não tem letras. O plano dizia outra coisa: "com letras, o nome; sem letras, os dígitos". Custo se errado: nenhum.
- **A agenda grande (mais de 1.000 contatos):**
  - **Com o `content-visibility`** (o Safari 18 ou mais novo), a lista entra inteira, e o navegador não desenha o que está fora da tela.
  - **Sem ele** (o iOS 16 e o 17), a lista é desenhada em pedaços: as 100 primeiras linhas na hora e o resto logo depois, sem travar a aba. No Chromium do Linux, as 100 primeiras saem em 12 a 15 ms e as 5.000 em 1,3 a 1,4 s, sem nenhuma tarefa acima de uns 90 ms. Antes, a aba ficava parada 0,7 a 0,8 s numa tarefa só.
  - **Até 1.000 contatos,** a lista entra sempre inteira, e o VoiceOver alcança cada linha.

  Custo se errado: o aparelho ainda achar lento (16.5).
- **O "+ do 0 segurado" do plano não existe:** não há esse gesto no Windows nem no Android, e a spec não o pede. O "+" do teclado físico vai como a tecla 0. Custo se errado: nenhum.
- **Toda área de toque tem pelo menos 44 px no iPhone.** Nos botões pequenos, a área cresce por um `::after`. Um teste passa por cada controle visível de cada tela do iPhone e falha se algum ficar abaixo de 44 px.
- **Os avisos de licença** ficam numa tela própria, aberta pelo Sobre. Cada peça tem o nome como título, e os parágrafos são refeitos para caber na tela. O arquivo `assets/licencas-ios.txt` continua igual aos textos originais das versões fixas.
- **No Transferir e no Consultar da ligação,** um número escolhido da agenda vai com o `contato: true` e passa pela mesma regra de discagem do Ligar. Assim um contato salvo com +55 transfere do mesmo jeito que liga. Se a pessoa edita o número depois de escolher, ele vai como número digitado. O Windows leva a mesma regra desde a 0.1.0-rc.5, com as sugestões de "Meus contatos", e desde a 0.1.0-rc.6 também com os da lista da empresa (16.6).
- **Um toque no aviso da perdida durante uma ligação** troca a vista para os Recentes por baixo da ligação. Quando a última ligação acaba, a tela volta ao Teclado, como sempre, e os Recentes não chegam a aparecer. Custo se errado: a pessoa abre os Recentes ela mesma.

### 16.2 O núcleo

- **O `DesktopConfig` tem o campo `platform`,** que é Windows quando não se diz nada. No iPhone, a abertura deixa de fora tudo isto:
  - a migração da rc.7;
  - os atalhos e o administrador;
  - a lista da empresa e o BLF;
  - o `contatos.json`.

  O `config.json` funciona como no Windows.
- **Uma conta só:**
  - um Entrar novo deixa só essa conta no `contas.json`;
  - a abertura apaga as contas que não são a em uso;
  - o Sair sempre volta à tela Entrar e nunca registra outra conta guardada.

  Assim, num iPhone usado por mais de uma pessoa, a conta de outra pessoa não volta a registrar sem ninguém ver. Custo se errado: duas regras pequenas.
- **Comandos do outro sistema são recusados antes de tudo:** os do PC no iPhone e os do iPhone no Windows. Nada muda, e o diagnóstico ganha uma linha. A lista é um `switch` sem `default`, então o compilador avisa quando aparece um comando novo sem lado definido.
- **O `quit` é recusado no iPhone.** A spec 6.1 o punha entre os ganchos do iPhone, mas um app do iPhone não se fecha sozinho; o Sair do iPhone é o da conta. Custo se errado: nenhum.
- **A agenda:**
  - Dois números são o mesmo (`SameAgendaNumber`) quando os dígitos são iguais, ou quando os dois têm 8 dígitos ou mais e os 8 últimos batem.
  - Os índices são montados uma vez só. O `NameFor` roda na thread do motor, com uma trava própria.
  - O nome mostrado é o da agenda; sem ele, o da central. Um contato de nome vazio não dá nome.
  - O `recentes.json` guarda o nome da central: a agenda só aparece na tela.
  - Quando dois números de DDDs diferentes têm os mesmos 8 últimos dígitos, vale o primeiro contato com nome na ordem da agenda, mesmo que outro, mais abaixo, tenha os dígitos iguais aos que a central manda. É o limite conhecido; a melhoria possível está em 16.6.
- **O `ring` e o `update` não chegam à interface no iPhone.** O bipe do fim vai ao gancho `endBeep`, e o `OfferUpdate` só escreve uma linha no log. Quem atualiza o app no iPhone é a App Store.
- **O `ready` no iPhone manda, nesta ordem:**
  1. o estado;
  2. a `agenda`, quando o `vez` é maior que 0;
  3. o `abrir` pedido antes do `ready`.
- **O `keyTone` com uma tecla errada é recusado já na leitura do comando.** O `inCall` é verdadeiro com qualquer ligação, até uma recebida que ainda está tocando. Nesse estado a tela não tem teclado, então a diferença não aparece.
- **O texto da perdida** é o de sempre (o `MissedText`): o nome da agenda, ou então o número, mesmo quando a central manda um nome. Custo se errado: o número aparece no lugar do nome da central.
- **O `transfer` e o `consult` aceitam o `contato`,** como o `dial`.
- **No Windows,** o `config.json` ganha a chave `bipe_tecla` na próxima gravação. O Windows nunca a lê, do mesmo jeito que a `planilha_empresa` da rc.4. Custo se errado: uma chave sem uso.

### 16.3 Os textos

- Os textos do plano, que são os da spec 8 e os do Android 0.2.0-rc.3 adaptados ao iPhone, como "Este iPhone deixa de receber as ligações do ramal".
- **"Ramal no iPhone",** no alto da tela Entrar do iPhone. É o "Ramal no celular" do Android, adaptado como os outros textos. O Windows segue com "Ramal no computador". Ainda falta a confirmação do responsável.

### 16.4 O que a parte 2 liga

- **A plataforma:** `DesktopConfig.platform = Platform::IPhone`.
- **A agenda, com o `SetAgenda(permissão, contatos)`.** O app chama o `SetAgenda` em três momentos:
  - quando a interface manda o `contactsOpened` (gancho `readAgenda`);
  - quando a pessoa responde ao pedido de permissão (gancho `allowContacts`);
  - quando o app volta para a frente. A aba só manda o `contactsOpened` ao abrir, e sem essa chamada a permissão dada nos Ajustes não aparece.
- **A rota do áudio, com o `SetAudioRoute(nome)`,** chamado a cada troca de rota: fone, alto-falante ou Bluetooth. O gancho `chooseAudioRoute` abre a escolha do iOS.
- **Os bipes:**
  - o gancho `keyTone(tecla, emLigacao)` toca o bipe de telefone da tecla;
  - o gancho `endBeep()` toca o bipe do fim.
- **A perdida:** o gancho `missedCall(texto)` mostra o aviso do iOS. Com o app na frente, a interface já mostra o aviso de 2 s; o app decide se o aviso do iOS aparece também.
- **O `OpenRecents()`:** é chamado quando a pessoa toca no aviso da perdida. O núcleo só guarda esse toque até o primeiro `ready`. O iOS pode matar a página em segundo plano; se o app a recarregar, ele chama o `OpenRecents` só depois do `ready` da página nova.
- **O WKWebView:**
  - fica escondido, com o logo por cima, até a interface ficar pronta (o `body[data-pronto]`);
  - usa o `viewport-fit=cover`;
  - o `openExternal` com `tel:+551150603000` abre o discador do iPhone.
- **A tela:** o app fica só em pé (retrato).

### 16.5 O que a parte 2 confere no aparelho

- **A agenda grande no iOS 16 e 17 (o caminho em pedaços):**
  - o tempo para abrir uma agenda de 5.000 contatos num iPhone 8;
  - o tamanho do pedaço (aqui cada pedaço custa uns 50 ms);
  - a rolagem que pula para o alto quando chega uma agenda mudada com a pessoa lá embaixo da lista.
- **A agenda grande no iOS 18 ou mais novo:** o VoiceOver e o `overflow-clip-margin` com o `content-visibility`.
- **As áreas de toque do `::after` no iOS 16.0 a 16.3:** o WebKit só passou a recortar o toque pelo botão no 257439@main, por volta do iOS 16.4. Tocar na borda de uma área de 44 px, também no cabeçalho.
- **O `:hover` que fica preso depois de um toque no WebKit:** a borda ciano continua na última tecla tocada.
- **Os avisos de licença:** o `fetch('assets/licencas-ios.txt')` no WKWebView.
- **A permissão dos contatos negada e depois dada nos Ajustes,** com a volta ao app.
- **Transferir e consultar para um contato salvo com +55.**
- **E os itens da 15.10:** a troca de rede e o DNS.

### 16.6 Para depois

- **O Transferir e o Consultar do Windows:** o responsável pediu a regra, e a 0.1.0-rc.5 a leva: um contato de "Meus contatos" salvo com +55, escolhido na sugestão, vai com o `contato: true` e passa pela regra de discagem do Ligar, como no iPhone. A lista da empresa nas sugestões do Windows deixou de ser para depois: desde a 0.1.0-rc.6, o Teclado, o Transferir, o Consultar e a Nova ligação acham o contato pelo nome ou pelo número, nos meus e nos da lista da empresa, e o escolhido da empresa vai com o `contato: true` também. Só o número digitado, sem um contato escolhido, vai cru. O iPhone segue com a agenda e o campo só de número. A busca para ligar e transferir do Windows (o Teclado e os painéis da ligação) segue a regra do Android e do iPhone, a do `searchAgenda` (o nome sempre, os dígitos do número só num texto sem letras, e a observação não entra), e a aba Contatos do Windows segue com a dela (o nome, a observação e os dígitos, também num texto com letras).
- **A colisão de DDDs:** quando os dois números têm 10 dígitos ou mais, comparar os 10 últimos antes de cair nos 8.
- **Nomes feitos só de espaços especiais:** o `Trimmed` só tira os brancos ASCII. Um nome feito só de espaços não ASCII, como o NBSP, aparece como um nome invisível na tela da ligação, enquanto a interface mostra o número.
- **O número do suporte em mais de um lugar:** ele aparece fora do `branding.h`, no `kSupportTel` do núcleo e no `EXTERNAL_URLS.suporte` da interface.
- **Os testes da interface:**
  - a docstring do `ios-helpers.ts`;
  - o seletor do teste de toque: faltam os `role` tab, link, checkbox, radio e option, e também `summary`, `tabindex` e `onclick`;
  - as quebras de texto do Sobre e dos avisos.
- **Um caso que já existia no Windows:** quando a gravação das contas falha depois de um Entrar que deu certo, o cabeçalho mostra a conta anterior como "sem conexão".

### 16.7 O processo

- **Seis tarefas.** Cada uma foi feita por um agente novo e teve uma revisão logo depois, com rodadas de correção quando foi preciso. Só se seguiu para a próxima com o CI verde. Como na etapa 1, o trabalho foi direto no `main`.
- **A revisão final do ramo inteiro** achou três pontos importantes:
  - o Transferir com +55;
  - a agenda grande no iOS 16 e 17;
  - o texto do Entrar.

  Achou também um reforço, o Sair num iPhone usado por mais de uma pessoa. Os quatro foram corrigidos numa leva só e conferidos numa segunda revisão.
- **Os testes no fim:**
  - o Playwright, com 700 casos do Windows e do iPhone;
  - o `desktop_tests`, com 322;
  - o `phone_tests` e o `call_controller_tests`.
- **No CI do Windows,** a primeira abertura do WebView2 leva uns 18 s, e uma vez passou dos 30 s que o teste de fumaça espera. Na repetição, passou.

## 17. Como ficou (etapa 2, parte 2: a base do app)

A parte 2 da etapa 2 (o app em Swift) vem em três planos: a base do app, as ligações e o resto das telas. O primeiro, a base, terminou em 28/12/2026, pelo plano `docs/superpowers/plans/2026-12-28-iphone-base-do-app.md`, no ramo `iphone-base-do-app`. O app do iPhone existe e abre no simulador:

- as bibliotecas das ligações (a libre, o baresip com os módulos, a libg722 e o Opus), num XCFramework com o aparelho (arm64) e o simulador (arm64 e x86_64), montado pelo `build/ios/build-deps.sh`;
- o C++ do iPhone (`starsonic/iphone/`: o disco, o diagnóstico, o motor numa thread própria e o `IPhoneApp`), testado no Linux contra o registrador falso, e compilado no Xcode junto com o núcleo de sempre;
- o projeto do Xcode (`ios/project.yml`, pelo XcodeGen), o hospedeiro em Swift (as cenas, o WKWebView com o `starsonic-app://app`, a ponte, o cifrador com a chave no Keychain, a pasta de dados e o monitor de rede) e o Objective-C++ que leva o núcleo ao Swift (`ios/Bridge/SSCore.mm`);
- o workflow `ios`, nos Macs do GitHub: as bibliotecas (num cache), o XCTest no simulador x86_64 (o do Mac Intel da Starsonic), com o Entrar de verdade contra o registrador falso e a captura da tela Entrar, a marca e o build para o simulador arm64 (o dos Macs com Apple Silicon).

O contrato do hospedeiro com a página é a seção "O hospedeiro do iPhone" do `docs/ponte-windows.md`. O Windows e o Android não mudam: só os filtros de caminho dos workflows `build` e `android`. O roteiro do aparelho é o `docs/teste-manual-ios.md`.

### 17.1 As escolhas

Cada uma com o que custa se estiver errada.

1. **A parte 2 em três planos** (a base, as ligações e o resto das telas), e não num só. Cada plano termina com o app testado no simulador. Custo: nenhum; muda só a ordem do trabalho.
2. **O projeto do Xcode sai de um texto** (`ios/project.yml`, pelo XcodeGen 2.49.1). O `.xcodeproj` gerado fica fora do Git. Custo: uma ferramenta a mais no Mac, que o script baixa e confere sozinho.
3. **As ferramentas do Mac pelo script** (`build/ios/ferramentas.sh`): o CMake 4.5.2, o XcodeGen 2.49.1 e o Node 22.24.0, nas versões e nos SHA-256 do `build/deps.lock`. No Mac da Starsonic basta o Xcode 26.3. Custo: uns 140 MB baixados uma vez por Mac.
4. **A cifra do SRTP é a da Apple** (a libre com o CommonCrypto, sem o OpenSSL). O `AES_CM_128_HMAC_SHA1_80` e o `_32` funcionam como no Linux; as suítes `AEAD_AES_*_GCM` não. Numa oferta com o GCM primeiro, o módulo `srtp` pula para a linha seguinte; uma oferta só com o GCM fica sem SRTP, o que o `srtp=opcional` do perfil aceita. Custo: o OpenSSL entra depois, num script a mais, se uma central só oferecer o GCM.
5. **Um XCFramework só** (`StarsonicDeps.xcframework`, as quatro bibliotecas num `.a` por fatia), com os cabeçalhos ao lado (`ios/Dependencias/include`). O build confere os módulos de cada fatia contra o `build/deps.lock`. Custo: nenhum.
6. **O C++ do iPhone em `starsonic/iphone/`, testado no Linux:** o ciclo no Linux leva um minuto, e o do GitHub, uns 15. O Swift só embrulha. Custo: uma camada a mais entre o Swift e o `DesktopApp`.
7. **O caminho da rede:** o hospedeiro só diz se o caminho serve; o `IPhoneApp` compara os endereços locais e chama o `HandleIpChange` quando eles mudam ou quando o caminho volta. Depois da revisão final, também a cada aviso do sistema sem ligação, e na volta do segundo plano (17.5): o plano deixava um aviso com os mesmos endereços sem efeito, e o aviso anterior pode ter vindo antes do DNS da rede nova (15.10, item 3), o que deixaria uma conta com o servidor pelo nome sem registro até outra troca. No meio de uma ligação, um aviso sem mudança de endereço continua sem efeito. Custo: um registro a mais a cada aviso do sistema com o app parado.
8. **A chave do cifrador:** AES-GCM de 256 bits (o CryptoKit), no Keychain com o `AfterFirstUnlockThisDeviceOnly`. Ela só nasce com o `errSecItemNotFound`; qualquer outro erro devolve "não deu" e não cria outra. Custo: com o Keychain trancado, o app pede a senha de novo; ela não se perde.
9. **O GitHub usa o Xcode 26.3,** o do Mac da Starsonic. Se a imagem não tiver um simulador para ele, os testes rodam no Xcode padrão da imagem, com um aviso no resumo do run. Os testes rodam no simulador x86_64 (o do Mac Intel), e um segundo job compila para o simulador arm64 (no plano, era o contrário; ver os Macs do GitHub, abaixo). Custo: o dia em que a imagem tirar o 26.3, o workflow falha com a lista dos Xcode que existem, e o `deps.lock` muda.
10. **Nos testes do Xcode, o app não sobe o núcleo:** cada teste sobe e desce o dele (o laço da libre é um por processo). Custo: nenhum para quem usa.
11. **A abertura e o ícone repetem o Android:** o símbolo sobre o `#070B18`, e o ícone do ícone adaptável (o símbolo a 66% sobre o `#383881`, em 1024×1024 sem transparência), as duas saídas do `branding/fontes/gerar_marca.py`. Custo: duas imagens geradas de novo.
12. **O núcleo é do app, e a página é da cena.** Custo: nenhum; o iOS pode desconectar a cena em segundo plano, e ela volta sem derrubar o registro.

As decisões tomadas durante a construção:

- **Os caches do Windows e do Android, uma vez.** A chave `ios` no `build/deps.lock` muda as chaves dos caches que levam o `deps.lock` inteiro (as dependências do Windows, o `pj-linux` e o `android-deps` do Android e o `baresip-linux`). Custo: os builds seguintes do Windows (uns 13 min) e do Android refazem as dependências, e de novo a cada mudança da chave `ios`.
- **O vídeo nunca chega ao motor do iPhone.** O `RoomAdd` e o `SetCamera` do `EngineRunner` devolvem a recusa na hora, sem chamar o motor, como o resto do vídeo, que o iPhone não tem. Custo: nenhum; o núcleo no iPhone recusa os pedidos de vídeo antes.
- **O stub do TLS da libre.** A libre 4.12.0 sem o OpenSSL não compila o `src/tls/stub.c` no Apple (o `CMakeLists.txt` dela só põe o aes e o hmac da Apple), e o `ua.c` do baresip chama o `tls_add_certf` sempre: o link do app falhava assim que o motor entrou nele. O `build-deps.sh` põe o stub no `CMakeLists.txt` da libre (o `deps_ios.py stub-tls`, que falha alto se o arquivo mudar numa versão nova) e confere o `tls_add_certf` em cada fatia. O stub devolve "não implementado", e nada o chama: o motor abre só o UDP e o TCP (o `ua_init` sem o TLS), e o `tls_add_certf` só roda numa conta com certificado, que o app não cria. Custo: a cada versão nova da libre, conferir se o stub ainda é preciso.
- **O `MACOSX_BUNDLE` desligado** nos quatro projetos do `build-deps.sh`: o CMake o liga sozinho no iOS, e o `install` do executável do baresip (que nem é compilado) parava o configure. Custo: nenhum.
- **A primeira linha do `xcodebuild -version`** sai da saída inteira (a função `primeira_linha` do `build/ios/comum.sh`), sem o `| head -n 1`: com o cano fechado pelo `head`, o `xcodebuild` morria às vezes ("Broken pipe"). Custo: nenhum.
- **Os Macs do GitHub.** Os Macs arm64 do GitHub ficaram sem vaga ("not acquired") duas vezes seguidas no meio do trabalho. As bibliotecas e os testes passaram para o `macos-26-intel`, no simulador x86_64 (o do Mac Intel da Starsonic), e o segundo job passou a compilar o simulador arm64 (o dos Macs com Apple Silicon) no `macos-26`. O cache das ferramentas do Mac ganhou a arquitetura na chave (o Node de um é o errado no outro). O `testar.sh` chama o `simctl` antes do `-showdestinations` e tenta de novo, porque o serviço dos simuladores às vezes ainda está subindo; sem simulador, ele sai com o código 3 e mostra o que o Xcode viu. Custo: os Macs Intel do GitHub acabam com o macOS 26; quando saírem, os testes voltam ao `macos-26`.
- **A marca também quando um teste falha:** o `check_branding` roda em todo build montado. Custo: um build que nem montou mostra duas falhas.
- **As portas do registrador falso** saem de um script próprio (`build/ios/portas_livres.py`), e não de um texto dentro do `$(...)`, que o bash 3.2 do macOS lê errado. Custo: nenhum.
- **A área segura vem do hospedeiro.** No simulador do iOS 26.2, o `env(safe-area-inset-*)` da página ficou em 0 com o `viewport-fit=cover` (o WKWebView com o `safeAreaInsets` 62 e 34, e o cabeçalho embaixo do relógio): é o bug 301108 do WebKit. O hospedeiro põe o `safeAreaInsets` do UIKit nas variáveis `--safe-*` do `:root` (o app.css já as lê, e os testes do Playwright as trocam do mesmo jeito), antes de o logo sair; o `AppFlowTests` confere o padding da janela da página contra a área segura. Custo: nenhum; se o WebKit voltar a dar o env, o valor é o mesmo.
- **A ponte só ouve o quadro principal:** uma mensagem de um quadro interno (o do chat, pelo `frame-src` do CSP) não vai ao núcleo, além da que não é texto. Custo: um quadro interno que precisasse mandar um comando ao núcleo não conseguiria; nenhum precisa.
- **Os testes de 404 com um controle de 200:** cada teste do 404 do endereço do app confere também um arquivo que dá 200, para não passar num tratador que só responde 404. Custo: nenhum.
- **A marca do iPhone pelo `gerar_marca.py ios`**, com o `STARSONIC_CHROMIUM` para apontar o Chromium que desenha as imagens. Sem argumento, ele faz o mesmo de antes. Custo: nenhum.

### 17.2 O que o aparelho confere

O simulador não troca de rede de verdade, não tem rede só IPv6 e não tem o Keychain trancado de um iPhone recém-ligado. Por isso, no iPhone (o `docs/teste-manual-ios.md`):

- a instalação, a abertura sem tela branca, a tela só em pé e nada embaixo do entalhe;
- o Entrar em UDP e em TCP, a conta gravada que registra de novo sem a senha depois de o app ser fechado, e o Sair;
- os itens 1 a 3 da 15.10: a troca de rede de verdade (o Wi-Fi para o 4G e de volta, e o modo avião), a rede só IPv6 e a central pelo nome depois de uma troca;
- o diagnóstico: a proteção da pasta (`dados: protecao NSFileProtectionCompleteUntilFirstUserAuthentication`), o User-Agent `Starsonic Phone iOS/1.0.0` e nenhuma senha;
- a página que o iOS mata em segundo plano, e o Safari do Mac inspecionando a página do build Debug;
- da 16.5, o que já vale: o toque nas bordas das áreas de 44 px no iOS 16.0 a 16.3, o `:hover` preso e os avisos de licença.

### 17.3 O que os planos 2 e 3 ligam

- **As ligações (plano 2):** o CallKit, a `AVAudioSession`, o `audiounit` carregado pelo motor junto com a sessão de áudio e o áudio só depois do `didActivate` do CallKit, o microfone e o pedido dele, a proximidade, a escolha de áudio (o `SetAudioRoute` e o `chooseAudioRoute`), os bipes (o `keyTone` e o `endBeep`), a perdida (o `missedCall`) e o `OpenRecents`. Também a "fonte de silêncio" da 15.5 e os itens 4 a 6 da 15.10. Até lá, o app registra, mas não faz nem recebe ligações.
- **O resto das telas (plano 3):** a agenda (o `SetAgenda`, o `readAgenda` e o `allowContacts`), os avisos e os arquivos do chat, a localização (o `chatRequest`, o GPS e a vigia), o Enviar diagnóstico e os Ajustes do app.
- **O push (etapa 3)** e a publicação (etapa 4).

### 17.4 Para depois

- **Os pontos menores da revisão final** (17.5). Nenhum muda o que a pessoa vê hoje; ficam para o plano ou a etapa que os pede:
  - as anotações de erro do `comum.sh` levam aspas a mais no bash 3.2 do macOS (só a aparência da anotação);
  - o Keychain que falha e depois abre não tem teste, e a ponte diz "volta a abrir depois do desbloqueio" quando é na abertura seguinte do app;
  - o teste da navegação para fora do app pode passar numa ponte quebrada (ele só olha o endereço depois de 1 segundo);
  - a ponte que só ouve o quadro principal não tem teste (uma página com um iframe que manda ao `starsonic`);
  - os testes de caminho não cobrem a barra codificada (`%2e%2e%2f`) nem a pasta vizinha (`ui-outro`);
  - no simulador, a conferência da senha guardada olha só o `contas.json` (o Linux olha também o `diagnostico.log`);
  - uma página que nunca fica pronta deixa o logo para sempre, sem linha no diagnóstico (um aviso depois de alguns segundos e uma recarga ajudariam o suporte);
  - o processo da página que morre com o app suspenso: na volta para a frente, recarregar se a página não tiver endereço;
  - a ordem entre o `Start` e um aviso da rede no meio dele (não acontece hoje: o `AppDelegate` sobe o núcleo antes do monitor);
  - um `CoreHost` solto sem o `shutdown()` pode esperar a própria thread de comandos (o app e os testes sempre chamam o `shutdown()`);
  - o `fatalError` da pasta de dados e a proteção posta de novo a cada abertura (pesam na etapa 3, quando o push pode abrir o app antes do primeiro desbloqueio);
  - os jobs do Mac não têm limite de tempo (o `timeout-minutes`);
  - três textos que ficaram para trás: o comentário "job app-intel" no `ios.yml`, o comentário do `didFinish` no `WebViewController` e o cabeçalho do plano, com o arranjo dos Macs de antes da troca para os Intel;
  - a comparação dos endereços conta todas as interfaces: um IPv6 temporário que gira no meio de uma ligação refaz os transportes (para o plano 2, com as ligações).
- **Os testes da interface que às vezes falham no GitHub** (da etapa anterior, não deste plano): o `tests/chat/iphone-lista-da-empresa.spec.ts` ("the same version sends nothing and only moves the read time") e o `tests/ios-localizacao.spec.ts` ("the explanation lets the person through when the core does not confirm the Continuar") falharam uma vez cada em cerca de 1.900 casos, e passaram na repetição. Aqui, 120 rodadas do primeiro passaram.

### 17.5 O processo

- **Oito tarefas numa sessão só,** no ramo `iphone-base-do-app` (o `main` só recebe com a palavra do responsável), com os testes primeiro em cada uma: o vermelho visto antes do verde. O C++ do iPhone foi testado no Linux (o `iphone_tests`, com 24 casos, contra o registrador falso), e o Swift no Mac do GitHub (o XCTest, com 36 casos e o Entrar de verdade contra o registrador falso, mais o build do simulador arm64 e a marca).
- **Os Macs do GitHub:** cada verificação levou de 15 minutos a uma hora, quase tudo na fila, e os arm64 ficaram sem vaga duas vezes. Para poupar idas e voltas, o verde de uma tarefa e o vermelho da seguinte foram juntos, no mesmo envio.
- **Os consertos no caminho** (17.1): o configure do baresip com o `MACOSX_BUNDLE`, o `xcodebuild -version` com o cano fechado, o serviço dos simuladores que demora a subir, o Node no cache da outra arquitetura e o stub do TLS da libre.
- **A revisão final do ramo inteiro,** por um revisor de fora, no modelo mais capaz: "com correções", nada crítico, quatro pontos importantes e 14 menores (17.4). Os quatro entraram numa onda só, cada um com um teste que falhou antes do conserto:
  - **A marca lia só a partida do app.** No Debug, o executável do pacote só dá a partida, e o código fica no `StarsonicPhone.debug.dylib`: o passo da marca lê agora todo binário da raiz do pacote, e falha se nenhum tem o User-Agent do app (a prova de que leu o código). Lendo o código de verdade, ela achou o nome de uma função do núcleo, o `CodecsToMicrosip`, na tabela de símbolos do build de teste (a regra do app novo não aceita "microsip" em nenhuma grafia): a função virou `CodecsToAudioCodecs`, o nome do campo que ela preenche. O Windows e o Android compilam igual.
  - **Um aviso da rede com os mesmos endereços nunca refazia o registro** (17.1, escolha 7).
  - **Nada refazia o registro na volta do segundo plano:** a cena que volta para a frente pede agora ao núcleo um registro novo, sem ligação no meio. Com os dois consertos, o `iphone_tests` foi a 26 casos e o XCTest a 37.
  - **Nenhum job ligava a fatia do aparelho:** o job arm64 compila agora também para o iPhone, sem assinatura (sem conta e sem segredo).
- **Os doze pontos que o revisor deixou para o dono** ficaram com o plano ou a etapa que os pede: o áudio no WKWebView (plano 2); a abertura antes do primeiro desbloqueio, que lê o `contas.json` ilegível como vazio (etapa 3, com o push); o backup restaurado em outro iPhone, que pede a senha uma vez (o que a 6.4 quer); o teclado sobre os campos, o zoom e a seleção (a interface; o roteiro ganha uma linha do teclado no plano 3); o VoiceOver e o Dynamic Type (antes da publicação); o manifesto de privacidade e a chave da exportação de criptografia (etapa 4); o SRTP GCM (escolha 4); o NS500 e o Starcloud (o motor e o registro não mudaram); as linhas antigas do núcleo; o iPad e a tela deitada (fora da spec); o ícone e a abertura (conferidos pela captura e pelo roteiro); e a página que morre em laço (sem evidência; o ponto menor do logo para sempre a mostraria).
