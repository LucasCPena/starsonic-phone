# Starsonic Phone para iPhone 1.0 — as telas novas (chat, lista da empresa e localização) — especificação de design

- **Data:** 21/12/2026
- **Status:** combinado no chat em 21/12/2026 (as decisões abaixo) e aprovado pelo responsável no mesmo dia, às 10:47 ("pode"). Ela
  muda a spec do iPhone de 29/10/2026 (`docs/superpowers/specs/2026-10-29-starsonic-phone-iphone-design.md`) só nos
  pontos da seção 12. O resto daquela spec continua valendo.
- **Versões alvo:**
  - **O app do iPhone 1.0.0,** como na spec de 29/10.
  - **O servidor do chat 0.6.0** (tag `chat-v0.6.0`): o aviso pela Apple e a origem do app do iPhone.
  - **O app do Windows e o do Android não mudam.**
- **Base:**
  - a spec do iPhone de 29/10, com a etapa 1 e a parte 1 da etapa 2 feitas (seções 15 e 16 dela);
  - o Android 0.3.0, o da Play Store, e as specs dele: o chat (`2026-12-03-starsonic-phone-chat-android-design.md`), a
    lista da empresa (`2026-12-04-starsonic-phone-agenda-celular-design.md`) e a localização
    (`2026-12-01-starsonic-phone-localizacao-design.md`);
  - o chat do PC (`windows/ui/src/chat`), a referência do comportamento do chat, com o contrato da API
    (`docs/chat-protocolo.md`) e o da ponte (`docs/ponte-windows.md`, "O chat");
  - o servidor do chat na 0.5.0-rc.2;
  - a `main` em `1922e88`.

> **Decisões do responsável** (21/12/2026):
> 1. **As telas novas entram na 1.0** (10:17): "preciso que inclua as telas novas na 1.0". O chat da empresa e a lista
>    da empresa entram na primeira versão do iPhone. Isso substitui o "o iPhone fica para depois" da spec do chat no
>    celular (decisão de 02/12, às 09:10) e tira a lista da empresa e as mensagens do "fora do escopo" da spec de 29/10
>    (seção 5).
> 2. **A localização também** (resposta à pergunta do chat, antes das 10:25): "Sim, entra na 1.0". A pergunta já dizia
>    o custo no iPhone: a pessoa precisa permitir a localização "Sempre", o iPhone pergunta de tempos em tempos se ela
>    quer continuar, e a revisão da Apple confere com mais cuidado.
> 3. **O Mac** (10:25): o Mac da Starsonic é um MacBook com Intel de quatro núcleos, no macOS Sequoia 15.8.4. O que
>    isso muda na publicação está na seção 10. Não muda este desenho.
>
> As reuniões de vídeo continuam fora, como no Android *(dito no chat em 21/12, sem objeção)*.

## 1. Por quê

A spec de 29/10 tem como objetivo "as mesmas funções do Android de hoje" (objetivo 3). Desde então, o Android ganhou o
chat da empresa, a lista da empresa e a localização no expediente, e chegou à Play Store com os três. Sem eles, quem
usa iPhone fica sem o recado escrito, sem os contatos da empresa e fora do mapa do gerente.

## 2. Objetivos, não objetivos e anti-objetivos

**Objetivos**
- **O mesmo chat do PC e do Android:** as mesmas conversas e grupos, as fotos, os arquivos de até 25 MB, a lista de
  colegas com o ramal e o toque para ligar, e a mensagem lida que fica lida em todos os aparelhos.
- **O aviso de mensagem nova com o app fechado,** com o nome e o começo da mensagem, como no Android.
- **A lista da empresa nos Contatos,** com os filtros do Android, e o nome dela nas ligações, também com o app fechado.
- **A localização no expediente,** com as regras do Android onde o iPhone deixa, e as diferenças ditas à pessoa.
- **Uma ligação ao chat só,** pelo "Código da empresa", que serve às três.
- **Reaproveitar,** como na spec de 29/10: as telas do PC no modo iPhone e as regras no núcleo, testadas no Linux. Só
  o que é do iPhone fica em Swift.

**Não objetivos** (os do chat e da lista no Android, mais estes)
- As reuniões de vídeo e o mapa dos motoristas (o mapa é do PC).
- Responder pela notificação, e mandar para o chat a partir de outro app (o "Compartilhar" do iPhone).
- Mudanças no Windows e no Android.

**Anti-objetivos** (o que faria o trabalho falhar, mesmo funcionando)
- **Uma mensagem que some, aparece duas vezes ou avisa duas vezes.**
- **O texto de uma mensagem, um nome ou uma posição** passando pela Apple às claras, ou indo para o diagnóstico.
- **O que é da pessoa de antes** (mensagens, notificações, lista) à vista depois da troca de conta.
- **A localização fora do expediente,** ou escondida da pessoa.
- **Ligações piores:** o chat ou a localização atrasando a tela de chamada ou cortando o áudio.
- **A revisão da Apple recusando** o app por uma permissão sem explicação.

## 3. O que muda para a pessoa

| Onde | O que muda |
|------|------------|
| Configurações → Chat da empresa | Nova no iPhone, como a do Android: o campo "Código da empresa" (`STAR-XXXX-XXXX`), o botão "Ligar ao chat", os erros do Android e, depois de ligado, o nome da empresa e a linha do expediente. Com a localização da empresa ligada e a marca da pessoa, a seção "Para a localização" (4.5). |
| Aba Chat | A quarta aba, depois de Contatos, com o número de não lidas, como no Android. As telas são as do chat do PC no modo iPhone: a lista, a conversa, a nova conversa, o novo grupo, os membros e a foto grande. Sem a ligação ao chat, a aba mostra o convite do Android, com o botão "Ligar ao chat". |
| Contatos | Os filtros "Todos", "Meus" e "Empresa", como no Android. O "Meus" é a agenda do iPhone. Os da empresa têm a etiqueta "Empresa" e só ligam. Sem a ligação ao chat, a aba fica como hoje. |
| Ligações, Recentes e perdidas | O nome vem da agenda do iPhone e, sem nome, da lista da empresa, também na tela de chamada com o app fechado. |
| Notificações | A mensagem nova, juntas por conversa, e o aviso "Seu chat entrou em outro computador". O toque abre a conversa. O ícone do app mostra o número de não lidas. |
| Localização | A explicação na primeira vez (a do Android, adaptada), a seção "Para a localização", os avisos no alto da tela principal e o indicador de localização do iPhone durante o expediente. |
| Permissões novas | A localização ("durante o uso", depois "Sempre", e a precisa), depois da explicação. A câmera, na primeira foto tirada pelo chat. As notificações já são pedidas depois do primeiro Entrar (spec de 29/10, 4.1). |

## 4. Como funciona

### 4.1 A ligação ao chat

- **Como no Android:** Configurações → Chat da empresa, com o "Código da empresa". O app chama o
  `POST /api/v1/computadores` com o `tipo` `celular` (protocolo, seção 13).
- **O nome do aparelho** é o que o iPhone der ao app. Sem uma permissão especial da Apple, ele é só "iPhone". *(decisão
  minha: o nome só aparece na página do técnico)*
- **A chave fica com o núcleo,** como no PC: no `chat.json`, cifrada pelo `Cipher`, com a chave dele no Keychain (spec
  de 29/10, 6.4). Ela não vai ao estado nem ao diagnóstico, como no Windows.
- **A pessoa do chat** é a do ramal da conta em uso. A troca de conta e o Sair seguem o Android: o que era da pessoa
  anterior (as conversas na memória, as fotos guardadas e as notificações já entregues) some na hora.
- **O celular tirado do chat** (o 401 `chave`): o app esquece a ligação, a lista da empresa e o registro do aviso
  (4.3), e mostra o texto do Android.

### 4.2 O chat com o app na tela

- **O cliente do chat do PC** roda dentro do WKWebView e fala com o servidor direto, pela API e pelo WebSocket, como no
  Windows. O servidor passa a aceitar a origem do app do iPhone (6.1).
- **As regras** são as do chat do PC, com as mudanças do celular que o Android já fez (spec do chat no Android, 4.2 e
  4.3), menos as que dependem do serviço em primeiro plano do Android.
- **Mandar:**
  - o clipe abre a escolha do próprio iPhone: as Fotos, a câmera e os Arquivos;
  - a foto sai sem os dados de lugar (o GPS e os outros), como no Android;
  - a câmera pede a permissão do iPhone na primeira foto. No Android ela não pede, porque lá a foto sai do app de câmera
    do sistema. *(decisão minha)*
- **Receber:**
  - o toque num arquivo baixa e abre a pré-visualização do iPhone, com "Compartilhar" e "Salvar em Arquivos". No PC o
    arquivo vai para Downloads, e no Android abre com "Abrir com";
  - a foto grande tem "Salvar" (nas Fotos do iPhone) e "Compartilhar".
- **O aviso com o app na tela:** a conversa aberta não avisa. A mensagem de outra conversa aparece no alto da tela, como
  nos outros apps do iPhone, sem som durante uma ligação.
- **Depois de uma queda do canal,** o app não avisa de novo o que chegou na queda: no iPhone, quem avisa é o aviso pela
  Apple (4.3). A lista e o número de não lidas se acertam na volta, como no PC.

### 4.3 O aviso com o app fechado

No iPhone, o app fora da tela para em poucos segundos, e o canal do chat fecha junto. O push de VoIP serve só às
ligações (spec de 29/10, seção 1). Por isso, o aviso de mensagem nova vem do servidor do chat pelo serviço de avisos da
Apple (o APNs), como nos outros apps de mensagem.

- **O registro:**
  - depois de ligar ao chat, o app pede ao iPhone o endereço dos avisos dele (o token);
  - o app cria uma chave só deste iPhone para os avisos (a chave do aviso), guarda no Keychain e manda ao servidor o
    token, a chave do aviso, o ambiente da Apple (teste ou produção) e o Não perturbe;
  - ele manda de novo quando o token muda, quando outra pessoa entra e quando o Não perturbe muda;
  - o pedido de permissão das notificações não muda: é o de depois do primeiro Entrar. Sem ela, o iPhone não mostra
    nada, e o número de não lidas continua no app.
- **O que o servidor manda,** a cada mensagem nova, a cada iPhone registrado de cada pessoa da conversa, menos a quem
  escreveu:
  - um título e um texto que não dizem nada: "Chat" e "Nova mensagem";
  - o id da conversa e o da mensagem;
  - o número de não lidas da pessoa, para o ícone do app;
  - o nome e o começo da mensagem, cifrados com a chave do aviso daquele iPhone. São os textos da notificação do
    Android: o título é o nome e, no grupo, "Nome no Grupo"; o texto é o começo da mensagem, "Foto" ou
    "Arquivo: <nome>".
- **No iPhone,** uma parte pequena do app (a extensão das notificações) abre o nome e o texto com a chave do aviso e os
  põe na notificação antes de ela aparecer. Se não conseguir, ficam o "Chat" e o "Nova mensagem". A Apple vê só o texto
  que não diz nada, os ids, o número e o cifrado.
- **Como no Android:**
  - as notificações de uma conversa ficam juntas;
  - o toque abre o app nessa conversa;
  - na tela bloqueada, vale o ajuste de pré-visualização do próprio iPhone. Num iPhone que esconde o conteúdo, aparece
    só o nome do app. O app não muda esse ajuste;
  - no Não perturbe do app, o servidor manda só o número, sem som e sem texto;
  - durante uma ligação, a notificação chega sem som.
- **A mensagem lida em outro aparelho** (o evento `lida`) manda ao iPhone só o número novo, sem som e sem texto, para o
  ícone acertar.
- **O aviso do computador novo** ("Seu chat entrou em outro computador: <nome>") também vai pela Apple, do mesmo jeito,
  com o nome do computador cifrado.
- **Com o app na tela,** a notificação da conversa aberta não aparece, e a de outra conversa aparece uma vez só: o app
  não mostra uma segunda para a mesma mensagem.
- **As notificações saem como no Android:**
  - a conversa lida no iPhone tira as notificações dela na hora;
  - a lida em outro aparelho acerta o número na hora, mas as notificações dela só saem quando o app abre, porque o
    iPhone não deixa o app fechado mexer nelas;
  - a troca de pessoa tira todas as notificações do chat.
- **Um token que a Apple recusa** (o app foi apagado do iPhone, por exemplo) sai do servidor. O celular tirado do chat
  também perde o registro.

### 4.4 A lista da empresa

- **Como no Android** (spec da lista no celular, 6.2):
  - a fonte é o servidor do chat: `GET /api/v1/empresa/contatos`, com a versão que o app tem;
  - o app confere logo depois de ligar ao chat, ao abrir, ao voltar para a frente se a última conferência foi há 15
    minutos ou mais, e quando chega o evento `listaDeContatos` com o app na tela. O Android confere também a cada 60
    minutos com o serviço de pé; o iPhone não tem serviço de pé;
  - a última lista fica guardada num arquivo do app, com a proteção "até o primeiro desbloqueio" (spec de 29/10, 6.4).
    Ela sai com o 401 `chave` e não vale com a ligação de outra empresa;
  - uma falha de rede deixa a lista como está.
- **Os nomes:** a agenda do iPhone primeiro e, sem nome, a lista da empresa; depois, o nome que a central manda. Vale
  para a tela de chamada (também com o app fechado), os Recentes e a perdida. As sugestões do Teclado continuam só com a
  agenda do iPhone, como no Android.
- **A aba Contatos** ganha os filtros "Todos", "Meus" e "Empresa" e o texto "Nenhum contato da empresa.", os do PC e
  do Android. Um contato da empresa com o mesmo nome e os mesmos dígitos de um da agenda some do Todos, como no PC.
- **O núcleo guarda a lista** (o `CompanyListStore` que o Windows já usa) e dá os nomes, também com o app acordado só
  por uma ligação.

### 4.5 A localização no expediente

**As regras são as do Android** (spec da localização e entrega 0.2.1), onde o iPhone deixa:
- **Quando localiza:** só com tudo junto: o iPhone ligado ao chat, a localização da empresa ligada, o expediente
  (quem diz é o servidor, pelo `dentro` e pelo `muda` do `GET /api/v1/localizacao`) e a pessoa com a marca e sem pausa.
- **Quanto manda:** pega a posição a cada minuto e manda quando andou 50 metros, ou a cada 2 minutos parado.
- **O fim do expediente:** para na hora, também com a tela apagada.
- **Sem internet:** guarda só a posição mais nova e manda quando a internet volta, com a idade certa. Uma posição com
  mais de 10 minutos não vai.
- **A pausa e o Retomar, a troca de conta, o celular tirado do chat e o diagnóstico sem a posição:** como no Android.
  Antes de mandar, o núcleo confere que o servidor tem como pessoa da vez a da conta em uso (o entrar), também com o
  app fora da tela.

**O que muda no iPhone, e por quê:**
- **A permissão "Sempre".** O iPhone pede em dois passos: primeiro "durante o uso do app", depois "Sempre". A explicação
  vem antes, como no Android. Com o "Sempre" e a localização precisa, o app localiza com a tela apagada e o app fora da
  tela.
- **O indicador do iPhone.** Durante o expediente, o iPhone mostra na barra do alto que o app usa a localização. Ele faz
  o papel da notificação fixa "Localização ligada no expediente" do Android. *(decisão minha: com o "Sempre", o
  indicador é opcional; deixei ligado para a pessoa ver quando o app localiza)*
- **O começo do expediente.** O iPhone não deixa o app acordar sozinho numa hora marcada. O app começa a localizar no
  expediente quando ele abre ou volta para a frente, quando uma ligação o acorda, ou quando o iPhone se move bastante (o
  iPhone acorda o app nessas mudanças grandes). O primeiro ponto do dia pode atrasar até a pessoa se mover ou abrir o
  app.
- **O app fechado de vez.** Se a pessoa fecha o app arrastando para cima na lista de apps abertos, o iPhone para a
  localização até o app abrir de novo. As ligações e os avisos do chat continuam chegando. A explicação diz isso à
  pessoa (seção 16), e no PC o ponto fica cinza depois de 10 minutos, como hoje.
- **Sem o "Sempre", sem a precisa ou com a localização do iPhone desligada,** o app não fica acordado. Ele manda o
  "sem localização" quando pode (ao abrir, ao voltar para a frente e quando é acordado), e não a cada 2 minutos como o
  Android. O aviso no alto da tela principal diz o que falta, com o botão que abre os Ajustes do iPhone.
- **A pergunta do iPhone.** De tempos em tempos, o iPhone pergunta à pessoa se ela quer continuar com o "Sempre". Se
  ela trocar para "durante o uso", o app cai no caso de cima.

**Onde fica cada parte:**
- **As regras** ficam no núcleo (C++), testadas no Linux com um relógio e um servidor falsos, como o motor e o modo
  iPhone. *(decisão minha: as do Android são em Kotlin, que o iPhone não roda)*
- **O hospedeiro (Swift)** liga e desliga o GPS, entrega ao núcleo as posições e o estado das permissões, liga a vigia
  das mudanças grandes e faz os pedidos ao servidor que o núcleo pede, por um gancho novo (do jeito do
  `fetchCompanyList`). Tudo isso também com o app fora da tela, sem a interface.
- **A interface** mostra a explicação, a seção "Para a localização", os avisos e a linha do expediente.

## 5. Os caminhos

### 5.1 O aviso de mensagem com o app fechado

- **A. O servidor do chat manda pela Apple, com o texto cifrado (o escolhido).** A Apple entrega, mas não lê o nome nem
  a mensagem. Custo: a extensão das notificações no app e a cifra no servidor.
- **B. Pela Apple, com o texto às claras.** Mais simples, mas o nome e o começo de cada mensagem passariam pela Apple, e
  a política de privacidade teria de dizer isso.
- **C. Pela Apple, sem texto nenhum** ("Nova mensagem"). O mais simples e privado, mas pior que o Android: sem o nome e
  sem o começo.
- **D. O canal do chat aberto com o app fora da tela.** O iPhone não deixa: ele congela o app, e o push de VoIP só pode
  virar ligação.
- **E. Um serviço de avisos de outra empresa** (Firebase, OneSignal). Mais uma empresa no meio, e o chat do Android foi
  feito sem o Google de propósito.

### 5.2 A localização

- **A. Contínua no expediente, com o "Sempre" (o escolhido).** O mesmo ritmo do Android; o app fica acordado só no
  expediente. Custo: a bateria no expediente, medida no teste manual.
- **B. Só as mudanças grandes do iPhone** (umas centenas de metros, sem hora certa). Gasta menos, mas o ponto pula e
  fica cinza com o carro parado, e o mapa perde o uso. Fica só como o gatilho que acorda o app (4.5).
- **C. Só com o app na tela, com a permissão "durante o uso".** É a reserva do Android para uma recusa da Google, e
  não serve bem para quem dirige. Fica como reserva se a Apple recusar o "Sempre" (seção 13).

### 5.3 O que não reabro

- **As telas são as do PC no modo iPhone** (decisão 4 da spec de 29/10). As do chat do Android são em Kotlin e não
  rodam no iPhone.
- **A lista da empresa vem do servidor do chat,** como no Android, e não da planilha no app.

## 6. As partes

### 6.1 O servidor do chat (0.6.0)

- **A origem do app do iPhone** entra na lista padrão do CORS e do WebSocket, ao lado da `https://app.starsonic.local`
  do Windows. O app do iPhone serve a interface num endereço fixo dele (seção 11).
- **O registro do aviso:** `PUT /api/v1/computadores/eu/aviso` e `DELETE /api/v1/computadores/eu/aviso`, só para
  celular (um computador recebe `403 proibido`).
  - O corpo do `PUT`: `{"token": "<hex>", "ambiente": "producao" | "teste", "chave": "<base64 de 32 bytes>",
    "naoPerturbe": false}`.
  - Cada aparelho tem um registro só: o novo troca o de antes.
  - Os nomes, os limites e os erros exatos vão para o `docs/chat-protocolo.md`, numa seção nova.
- **O envio:**
  - **Quando:** a cada mensagem nova de texto ou de arquivo (os avisos de grupo não avisam, como no PC), para cada
    pessoa da conversa menos a que escreveu, a cada iPhone registrado dela; a cada `lida`, só o número; a cada
    `computadorNovo`, o aviso dele.
  - **Como:** pela API HTTP/2 da Apple, com a chave da Apple (o arquivo `.p8`, o Key ID e o Team ID) na configuração do
    servidor e o tópico `br.com.starsonic.phone`, no ambiente que o aparelho registrou.
  - **O conteúdo:** o `aps` com o "Chat" e o "Nova mensagem", o som, o número (`badge`), a conversa como grupo
    (`thread-id`) e o `mutable-content`; mais a conversa, a mensagem e o cifrado. A cifra é AES-256-GCM, com a chave do
    aviso do aparelho e um nonce novo a cada envio. Vão cifrados o título e o texto do aviso do PC (o `tituloDoAviso` e
    o `textoDoAviso` de `windows/ui/src/chat/formato.ts`, com o mesmo limite do começo), dentro dos 4 KB que a Apple
    aceita.
  - **No Não perturbe do aparelho:** só o `badge`, sem alerta e sem som.
  - **Numa fila à parte:** o aviso nunca atrasa a mensagem nem o WebSocket. Uma falha da Apple (429 ou 5xx) tenta de
    novo algumas vezes, com uma espera crescente, e depois desiste.
  - **O token recusado** (o 410, ou o 400 `BadDeviceToken`) sai do banco.
  - **Sem a chave da Apple na configuração,** o servidor não manda nada e escreve uma linha só, na abertura. Um 403 da
    Apple (a chave errada) para os envios até o servidor reiniciar, com uma linha no log.
- **O banco:** uma migração nova guarda, por aparelho, o token, o ambiente, a chave do aviso e o Não perturbe. Tirar o
  aparelho apaga o registro.
- **Os logs** não levam o token inteiro, a chave do aviso, a chave da Apple, o texto nem nomes: só o id do aparelho, as
  contagens e o status da Apple.
- **O guia do servidor** (`docs/chat-servidor.md`) ganha o passo da chave da Apple: onde criar na conta da Apple, onde
  pôr no servidor e como conferir.

### 6.2 A interface (`windows/ui`, modo iPhone)

- **As abas:** Teclado, Recentes, Contatos e Chat (com o número de não lidas), como no Android. Sem a ligação ao chat,
  a aba Chat mostra o convite e o "Ligar ao chat", que abre Configurações → Chat da empresa.
- **Configurações → Chat da empresa,** com os textos e os erros do Android (`settings/CompanyChatScreen.kt`), a linha do
  expediente e a seção "Para a localização".
- **As telas do chat do PC no modo iPhone:**
  - as áreas de toque de 44 px, a área segura e o claro e o escuro, como no resto do modo iPhone (spec de 29/10, 16.1);
  - o campo de escrever acima do teclado do iPhone;
  - o clipe pela escolha do iPhone, e o baixar e o abrir pelo hospedeiro (6.4);
  - a foto sem os dados de lugar antes do envio.
- **O cliente do chat no modo iPhone:**
  - sem os avisos de depois da queda (4.2), e o `chatNotify` só com o app na tela e a conversa fechada;
  - sem o estado do ramal (`PUT /api/v1/computadores/eu/ramal`), que o Android também não manda;
  - sem as reuniões: o cliente delas não sobe no iPhone.
- **Contatos:** os filtros e a etiqueta (4.4).
- **A localização:** a explicação, a seção "Para a localização" ("Localização precisa" e "Localização \"Sempre\"", cada
  uma com "Abrir Ajustes"), os avisos no alto da tela principal e a linha do expediente, com os textos da seção 16.

### 6.3 O núcleo (`starsonic/desktop`, modo iPhone)

- **Os comandos do chat** passam a valer no iPhone (`chatKey`, `chatLink`, `chatUnlink`, `chatBadge`, `chatNotify` e
  `chatDownload`), com os ganchos indo para o hospedeiro. O campo `chat` do estado passa a vir também no iPhone.
- **A lista da empresa:** a interface entrega a lista que baixou, e o núcleo a guarda (o `CompanyListStore`) e dá os
  nomes (4.4).
- **A localização:** as regras (4.5), com um relógio e um servidor falsos nos testes. Os pedidos ao servidor vão pelo
  gancho novo do hospedeiro.
- **O contrato** fica no `docs/ponte-windows.md`, na seção do modo iPhone.

### 6.4 O hospedeiro em Swift (`ios/`) e a extensão

- **O hospedeiro ganha:**
  - as notificações remotas: o token, o registro (4.3) e o toque que abre a conversa;
  - o número no ícone do app;
  - a localização: o CoreLocation, com as permissões, o GPS contínuo no expediente e a vigia das mudanças grandes;
  - o gancho dos pedidos ao servidor do chat, com o endereço e a chave que o núcleo dá;
  - o baixar e o abrir dos arquivos (a pré-visualização do iPhone, o Compartilhar e o Salvar em Arquivos);
  - a câmera e as Fotos para o clipe, pela escolha do iPhone.
- **A extensão das notificações** (um alvo novo no projeto do Xcode): abre o cifrado com a chave do aviso, que fica no
  Keychain compartilhado com o app, e tira o som durante uma ligação. Ela não usa a rede.
- **No `Info.plist`:** o modo de segundo plano `location`, além do `voip` e do `audio`, e os textos da localização, da
  câmera e das Fotos (seção 16).
- **Na conta da Apple:** o identificador da extensão e o que ela divide com o app (o grupo do Keychain e, se preciso,
  um grupo de apps para a marca de "em ligação"). Como o resto da assinatura, só no Mac da Starsonic (spec de 29/10,
  9.4).

## 7. Privacidade e segurança

- **O que vai para a Apple:** o token, o "Chat" e o "Nova mensagem", os ids da conversa e da mensagem, o número de não
  lidas e o cifrado. Nunca o texto, um nome ou a posição às claras.
- **A chave do aviso** nasce no iPhone, fica no Keychain dele e no banco do servidor (junto com o aparelho), e sai com o
  aparelho.
- **A chave da Apple** fica só no servidor do chat, fora do repositório e da cópia de segurança do banco, como as outras
  chaves dele.
- **A posição** continua só na memória do servidor, como hoje (protocolo, seção 13).
- **O diagnóstico do iPhone** segue o do Windows e o do Android: sem o texto, os nomes, os arquivos, o token, as chaves e
  a posição.
- **A política de privacidade do app** ganha as partes do iPhone, e a App Store pede as respostas de privacidade do app.
  Eu preparo os dois textos para aprovar, na etapa 4.

## 8. Os testes

- **No Linux, a cada push (sem o Mac):**
  - a interface, pelo Playwright, nos três tamanhos de iPhone, no claro e no escuro: a ligação ao chat, as telas do
    chat, os filtros dos Contatos, a explicação e os avisos da localização;
  - o núcleo, pelo `desktop_tests`: os comandos do chat no iPhone, a lista e os nomes, e as regras da localização com o
    relógio e o servidor falsos (os casos da entrega 0.2.1 do Android);
  - o servidor do chat, pelos testes do Go, com uma Apple falsa (HTTP/2): o registro, o envio, o Não perturbe, o
    `lida`, o token recusado, a fila e os logs. A cifra é conferida por um vetor fixo, o mesmo que a extensão confere no
    Mac.
- **No Mac (XCTest, no simulador):** o hospedeiro e a extensão, com o mesmo vetor da cifra.
- **No roteiro manual** (`docs/teste-manual-ios.md`), seções novas:
  - o chat com dois iPhones e um PC: mandar e receber, o grupo, a foto da câmera, um arquivo grande e a troca de conta;
  - o aviso com o app fechado: com a tela bloqueada (nos dois ajustes de pré-visualização), no Não perturbe e durante
    uma ligação;
  - a lista e os nomes, também numa ligação com o app fechado;
  - a localização: um expediente inteiro com o iPhone no bolso, o fim do expediente, o app fechado de vez, a pergunta do
    "Sempre", a precisa desligada e a bateria do dia.

## 9. As etapas (substitui a seção 14 da spec de 29/10)

1. **O motor com o baresip, no Linux:** feita em 30/10.
2. **O app no iPhone, com o app aberto:**
   - **parte 1, o modo iPhone da interface e do núcleo, no Linux:** feita em 30/10;
   - **parte 1B, as telas novas, no Linux e sem o Mac:** a interface (6.2), o núcleo (6.3) e o servidor do chat 0.6.0
     (6.1). Começa já, enquanto o Mac e a conta da Apple se resolvem. Termina com os testes do Linux verdes e o servidor
     pronto para publicar: sem a chave da Apple, ele não manda nada;
   - **parte 2, o app em Swift, no Mac:** tudo com o app aberto, também as telas novas e a localização, instalado pelo
     Xcode num iPhone de teste. O que só funciona com a conta paga (o token dos avisos) fica para a etapa 3: sem ele, o
     app segue sem o aviso, sem erro.
3. **Os avisos com o app fechado:** a ligação (pela plataforma, spec de 29/10, 7.4) e a mensagem do chat (6.1 e 6.4).
   Precisa da conta da Apple, do certificado de VoIP, da chave da Apple no servidor do chat e do manual da plataforma.
   O teste vai pelo TestFlight.
4. **A publicação:** a revisão da Apple (com a localização, seção 13) e a App Store.

Cada parte ganha plano próprio. O da parte 1B vem primeiro.

## 10. O Mac e a publicação

- **A regra da Apple:** a partir de abril de 2027, a App Store só aceita apps feitos com o SDK do iOS 27, ou seja, com o
  Xcode 27, que pede o macOS Tahoe 26.6 ou mais novo. No Sequoia, o Xcode mais novo é o 26.3.
- **O Mac da Starsonic** (21/12, 10:44): o MacBook Pro de 13 polegadas, 2018, com quatro portas Thunderbolt 3 (Intel
  de quatro núcleos), no Sequoia 15.8.4. Ele não recebe o Tahoe: entre os MacBook com Intel, só o de 13 polegadas de
  2020 com quatro portas e o de 16 polegadas de 2019 recebem. Nenhum Mac com Intel recebe o macOS 27.
- **Para as etapas 2 e 3,** o Mac de hoje serve, com o Xcode 26.3 (baixado da página de downloads da Apple, porque a
  App Store só oferece o Xcode mais novo). Se ele não instalar o app num iPhone com o iOS 27, o teste no aparelho usa
  um iPhone com um iOS mais antigo até haver outro Mac.
- **Para a etapa 4,** a Starsonic precisa de um Mac com chip da Apple antes da publicação, ou de alugar um (o que muda
  a decisão 6 da spec de 29/10). A decisão é do responsável, com as opções e os custos ditos no chat em 21/12.
- **O hospedeiro já nasce pronto para o Xcode 27:** ele usa o ciclo de vida por cenas (o `UIScene`), que o SDK do iOS
  27 exige.
- **O iPhone com iOS 16:** se o Xcode da vez não instalar o app nele, o teste desse iPhone vai pelo TestFlight.

## 11. O que fica para quem constrói

- O endereço fixo de onde o app do iPhone serve a interface (e que o servidor aceita como origem).
- Os nomes das rotas, dos campos e dos erros novos do servidor, dentro do que diz a seção 6.1, escritos no protocolo.
- O formato exato do cifrado (a ordem do nonce, do texto e da marca) e o vetor de teste.
- Quem tira os dados de lugar da foto: a interface ou o hospedeiro.
- O gatilho das mudanças grandes: as mudanças grandes de lugar do iPhone, uma cerca em volta da última posição, ou as
  duas.
- A precisão pedida ao GPS em cada caso (andando ou parado), dentro do ritmo da seção 4.5.
- A espera e o número de tentativas da fila dos avisos.
- Os nomes das classes, dos arquivos e dos testes.

## 12. O que esta spec muda na de 29/10

| Seção | O que muda |
|-------|------------|
| 3 (critérios de sucesso) | Ganha: o aviso de mensagem com o app fechado e a tela bloqueada; a lista da empresa e o nome dela numa ligação com o app fechado; o ponto andando no mapa do PC no expediente, com o iPhone no bolso e a tela apagada, e parando no fim do expediente; a bateria de um dia de expediente com a localização, medida e aprovada pelo responsável. |
| 4.1 (telas) | Ganha as linhas da seção 3 desta spec. |
| 5 (fora do escopo) | Saem a lista da empresa e as mensagens. Continuam fora os atalhos, o BLF, a área do administrador, as planilhas, os contatos editáveis, as várias contas, o iPad, os outros idiomas, o vídeo (com as reuniões), a gravação e o TLS. |
| 6.1 e 6.2 (arquitetura) | O núcleo no iPhone liga o chat, a lista e a localização (6.3); o hospedeiro ganha o que está em 6.4; o projeto ganha a extensão. |
| 9.2 (o app) | O `Info.plist` ganha o modo `location` e os textos novos. |
| 12 (entradas) | Ganha: a chave da Apple para o servidor do chat (criada na conta da Apple e posta no servidor pelo responsável); o servidor do chat podendo falar com a Apple (a saída pela porta 443); a decisão do Mac (seção 10). |
| 13 (riscos) | Ganha os riscos da seção 13 desta spec. |
| 14 (etapas) | Fica a seção 9 desta spec. |

## 13. Riscos

| Risco | O que fazer |
|------|-------------|
| A Apple recusar a localização "Sempre" na revisão. | A nota da revisão explica a localização da empresa, só no expediente e com a explicação antes; um vídeo curto fica pronto, caso a Apple peça. Reserva: a localização com a permissão "durante o uso", ligada quando a pessoa abre o app no expediente (5.2, C). |
| A bateria no expediente. | Medida no teste manual, num expediente inteiro, com a precisão menor com o carro parado. O responsável aprova, como a do dia em espera. |
| O app fechado de vez para a localização. | A explicação diz à pessoa, e o PC mostra o ponto cinza como hoje. O lembrete pelo aviso da Apple fica para depois (seção 14). |
| A origem do WKWebView no CORS e no WebSocket. | Conferida no aparelho, na parte 2. Se o WebKit não mandar a origem esperada, os pedidos do chat passam pelo hospedeiro. |
| A extensão sem tempo ou memória (o iOS dá pouco a ela). | Ela só abre o cifrado, sem rede. |
| O núcleo acordado sem a interface (pela localização ou por uma ligação). | Uma abertura sem a interface, rápida. A etapa 3 já precisa dela para as ligações. |
| A chave da Apple vazar. | Só no servidor, fora do repositório e da cópia. Revogar na conta da Apple invalida a antiga. |
| A publicação depender de outro Mac (seção 10). | A decisão do responsável antes da etapa 4. |

## 14. Para depois (fora da 1.0)

- O lembrete "Abra o app para mandar a localização do expediente", pelo aviso da Apple, quando um iPhone com a marca não
  manda nada no começo do expediente.
- Responder pela notificação.
- O "Compartilhar" de outro app para o chat.
- As reuniões de vídeo no celular.

## 15. As decisões que eu tomei, para o responsável conferir

1. **O texto da mensagem vai cifrado no aviso,** e só o iPhone abre (5.1, A). Se estiver errada: a extensão e a cifra
   sobram; o texto às claras (B) é mais simples.
2. **O indicador de localização do iPhone fica ligado no expediente** (4.5). Se estiver errada: uma linha.
3. **A explicação da localização diz que fechar o app de vez para a localização** (seção 16). Se estiver errada: uma
   frase.
4. **A câmera pede a permissão do iPhone na primeira foto** (4.2). Se estiver errada: o clipe fica só com as Fotos e os
   Arquivos.
5. **O número de não lidas no ícone do app,** mandado pelo servidor (4.3). Se estiver errada: o servidor deixa de
   contar.
6. **No Não perturbe do app, o iPhone recebe só o número** (4.3), como o Android, que esconde a notificação e mantém o
   número. Se estiver errada: um campo.
7. **A lista da empresa fica guardada no iPhone,** para o nome numa ligação com o app fechado (4.4). Se estiver errada:
   o nome da empresa só com o app aberto.
8. **As regras da localização ficam no núcleo,** em C++, testadas no Linux (4.5). Se estiver errada: elas iriam para o
   Swift e só se testariam no Mac.
9. **A parte 1B (Linux) vem antes da parte 2 (Mac)** (seção 9). Se estiver errada: nada se perde; a ordem só aproveita
   o tempo do Mac e da conta da Apple.
10. **O nome do aparelho no chat é o que o iPhone der** ("iPhone") (4.1). Se estiver errada: o técnico vê "iPhone" na
    página da empresa.

## 16. Os textos novos, para aprovar

- **Os textos do chat e da lista vindos do Android** mudam só o aparelho, como na spec de 29/10: "este celular" vira
  "este iPhone". Por exemplo: "Ligue este iPhone ao chat da empresa para conversar com os colegas." e "Ligue este
  iPhone ao chat da sua empresa com o código que a Starsonic passou."
- **A explicação da localização** (a do Android, adaptada):
  - o título: "A sua empresa ligou a localização";
  - "No expediente, <expediente>, este iPhone manda onde ele está a cada minuto ou dois, também com o app fora da
    tela." (sem o expediente: "No expediente, este iPhone manda…");
  - "Os gerentes da <empresa> veem a posição num mapa, no PC.";
  - "Fora do expediente, o iPhone não manda nada.";
  - "A Starsonic guarda só a última posição e a apaga no fim do expediente.";
  - novo: "Se você fechar o app de vez, arrastando para cima na lista de apps abertos, a localização para até você
    abrir o app de novo.";
  - o pedido: "Para isso, o iPhone vai pedir a sua permissão duas vezes: permita durante o uso do app e, depois,
    \"Sempre\".";
  - o botão: "Continuar".
- **Os avisos no alto da tela principal** (os do Android, com o iPhone):
  - "Permita a localização precisa para mandar a posição no expediente.";
  - "Permita a localização \"Sempre\" para mandar a posição com o app fora da tela.";
  - "Ligue a localização do iPhone para mandar a posição no expediente."
- **A seção "Para a localização":** "Localização precisa" e "Localização \"Sempre\"", cada uma com "Abrir Ajustes".
- **Os textos das janelas de permissão do iPhone** (`Info.plist`):
  - a localização durante o uso: "No expediente, o app manda a sua localização para o mapa da sua empresa. Fora do
    expediente, ele não manda nada.";
  - a localização "Sempre": "Com \"Sempre\", o app manda a sua localização no expediente também com a tela apagada.
    Fora do expediente, ele não manda nada.";
  - a câmera: "Para tirar fotos e mandar no chat da empresa.";
  - salvar nas Fotos: "Para salvar no iPhone as fotos recebidas no chat."
