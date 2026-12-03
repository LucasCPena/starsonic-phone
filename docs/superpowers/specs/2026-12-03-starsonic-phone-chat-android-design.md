# O chat no celular (Android) — especificação de design

- **Data:** 03/12/2026
- **Status:**
  - O pedido veio em 01/12/2026, às 09:52, e de novo em 02/12, às 08:56.
  - O desenho foi combinado no chat, em quatro respostas: 02/12 às 09:07, 09:10 e 19:35, e 03/12 às 06:36.
  - Esta spec espera a aprovação do responsável.
  - As telas passam por um quadro, que ele aprova antes de elas serem construídas (seção 9).
- **Versões alvo:**
  - **O servidor do chat 0.4.0** (tag `chat-v0.4.0`).
  - **A próxima versão do app do Android.** O número fica para o plano. O mapa das versões reservou a 0.3 para o QR code e a
    Google Play.
  - **O app do Windows não muda.** As listas dele vêm do servidor (seção 6.3).
- **Base:**
  - **O servidor do chat** na 0.3.0-rc.2 (`chat-servidor/`, na `main` `e020695`). A spec dele é
    `docs/superpowers/specs/2026-11-04-starsonic-phone-chat-design.md`, e o contrato da API, `docs/chat-protocolo.md`.
  - **O app do Android** na 0.2.1, com quatro coisas que esta spec usa:
    - a ligação do celular ao chat (Configurações → Chat da empresa);
    - o cliente HTTP do chat (`chat/ChatApi.kt`);
    - a localização;
    - o serviço do ramal em primeiro plano (`service/SipService.kt`).
  - **O chat do PC** (`windows/ui/src/chat`). O comportamento dele é a referência desta spec: a spec do chat, seções 4.1,
    4.2 e 10.

> **Decisões do responsável:**
> 1. **O pedido** (01/12, 09:52): "o chat no celular". Ele veio de novo em 02/12, às 08:56: "e a parte do chat que
>    pedi tbm para ter no celular?".
> 2. **Quem conversa** (02/12, 09:07): "os operadores entre si, diretor com os operadores, e por ai vai". É o mesmo chat
>    da empresa do PC.
> 3. **Onde** (02/12, 09:10): "deixa pelo android por enquanto". O iPhone fica para depois.
> 4. **A lista** (proposta em 02/12 e aprovada às 19:35 com "a lista esta boa"):
>    1. uma aba Chat, com as conversas e o número de não lidas;
>    2. as conversas com um colega e os grupos: criar o grupo, pôr e tirar pessoas (quem cuida do grupo) e sair;
>    3. a lista de colegas da empresa, com o ramal, e um toque para ligar;
>    4. as mensagens de texto;
>    5. as fotos da galeria ou da câmera, em tela cheia;
>    6. os arquivos de até 25 MB, para mandar e baixar;
>    7. o aviso de mensagem nova com o app fechado, pela notificação do ramal, sem o Google;
>    8. uma mensagem lida no PC fica lida no celular, e vice-versa;
>    9. quem só tem celular passa a aparecer como colega no PC.
>
>    Ficam de fora as reuniões de vídeo e o iPhone.
> 5. **O caminho** (03/12, 06:36): "faça as telas do celular". É o caminho 1: as telas próprias do Android (seção 5).

## 1. Por quê

Os motoristas e os operadores passam o dia longe do PC. Hoje o chat da empresa só existe no app do Windows. Quem está
na rua só recebe uma ligação, e o recado escrito, a foto da entrega ou o arquivo esperam a volta ao escritório.

O celular do motorista já está ligado ao chat da empresa por causa da localização. Ele já tem a chave e já entra como a
pessoa da conta. Falta o chat em si: as telas, os avisos e a conversa com o servidor.

## 2. Objetivos, não objetivos e anti-objetivos

**Objetivos**
- **O mesmo chat do PC:** o celular tem as mesmas conversas e os mesmos grupos. Uma mensagem escrita num aparelho
  aparece no outro.
- **O aviso com o app fechado:** a mensagem nova avisa com o app fechado, enquanto a conta está ativa, pelo serviço do
  ramal que já fica ligado. O app não usa o Google (Firebase).
- **Um app só:** o chat é uma aba do app do ramal, e não um app à parte.
- **O jeito do Android:** as telas seguem o desenho do app do Android (o tema, os componentes, o claro e o escuro).
- **Quem só tem celular** passa a conversar com os colegas do PC.

**Não objetivos** (como no PC, seção 5 da spec do chat, mais os do celular)
- As reuniões de vídeo no celular.
- O iPhone.
- Os áudios gravados.
- Apagar ou editar uma mensagem, o "visto", quem está online, responder citando, as reações e procurar dentro das
  mensagens.
- Responder pela notificação. Como no PC, a notificação abre a conversa.
- Mandar para o chat a partir de outro app (o "Compartilhar" do Android).

**Anti-objetivos** (o que faria o trabalho falhar, mesmo funcionando)
- **Uma mensagem que some:** ela chega ao servidor e nunca aparece no celular, ou aparece duas vezes.
- **As mensagens da pessoa de antes:** o celular passa a outra conta, e as mensagens da pessoa anterior continuam à
  vista.
- **Um texto no diagnóstico:** o texto de uma mensagem, um nome de arquivo, o nome de uma pessoa ou uma imagem vai
  para o diagnóstico ou para o logcat.
- **Uma permissão nova do Android só por causa do chat.** A câmera e os arquivos passam pelos apps do próprio Android
  (seção 4.2).
- **A bateria ou a rede muito piores** que hoje, com o app parado.
- **Ligações piores:** o chat atrasa ou atrapalha uma ligação.

## 3. Como funciona, para cada pessoa

### 3.1 O motorista ou o operador: o app do Android

**A aba Chat.** Ela é a quarta aba de baixo, depois de Teclado, Recentes e Contatos. O rótulo dela tem o número de
não lidas, de 1 a 9 e "9+", como o ícone do PC. *(proposta minha: a ordem das abas fica para o quadro)*

**Sem a ligação ao chat.** O celular ainda não está ligado ao chat da empresa. A aba mostra "Ligue este celular ao chat
da empresa para conversar com os colegas." e o botão "Ligar ao chat", que abre Configurações → Chat da empresa.
*(proposta minha)*

**As telas.** São as do PC (a spec do chat, seção 4.1), no formato do celular. O quadro desenha cada uma:
- **A lista de conversas.** A mais recente fica em cima. Cada conversa tem:
  - as iniciais, ou o ícone de grupo;
  - o nome;
  - o começo da última mensagem;
  - a hora;
  - o número de não lidas.

  Em cima ficam a busca "Procurar conversa" e o botão "+". O "+" tem "Nova conversa" e "Novo grupo".
- **A primeira vez:** "Nenhuma conversa ainda", com "Começar uma conversa".
- **Nova conversa:** a busca "Procurar pelo nome ou pelo ramal", o atalho "Novo grupo" e os colegas, com o nome e o
  ramal.
- **Novo grupo:** o "Nome do grupo", a escolha das pessoas com a busca, e "Criar grupo com N pessoas".
- **A conversa com uma pessoa:**
  - **no alto:** o nome, "Ramal N" e o botão Ligar, que liga pelo próprio app;
  - **as mensagens:** em balões, as suas de um lado e as dos outros do outro, com a hora e o separador do dia;
  - **a foto** aparece pequena, e **o arquivo** aparece com o nome, o tamanho e o tipo;
  - **embaixo:** o clipe, o campo "Escreva uma mensagem" e o Enviar.
- **A conversa de grupo:**
  - o nome de quem mandou vai em cima do balão;
  - no alto ficam o nome do grupo e "N pessoas · ver os membros";
  - a entrada e a saída de alguém aparecem na conversa.
- **Os membros:**
  - a lista, com o ramal e quem cuida do grupo;
  - "Tirar" e "Pôr pessoas no grupo", só para quem cuida;
  - "Sair do grupo", para todos.
- **Sem internet:** a faixa "Sem conexão com o chat. Tentando de novo…", e a mensagem marcada "Não enviada", com
  "Tentar de novo".
- **A foto grande:** a foto em tela cheia, dentro do app, com "Salvar" e "Compartilhar". *(proposta minha: os dois
  botões)*

**Os textos** são os do PC (`windows/ui/src/chat/textos.ts`). Só os do celular são novos, e o quadro os fixa.

### 3.2 Os colegas no PC

- **Quem só tem celular** aparece na Nova conversa, no Novo grupo e no "Pôr pessoas" do PC. Isso só vale depois que o
  celular dela tiver o chat, ou seja, depois que o celular abriu o canal dos eventos pelo menos uma vez (seção 4.3).
  Assim, ninguém manda uma mensagem para um celular com uma versão sem o chat.
- **A reunião "agora"** continua sem quem só tem celular, porque o celular não tem as reuniões.
- **O app do Windows não muda.** As listas vêm do servidor.

### 3.3 O técnico da Starsonic: a página de administração

- Nada muda no que ele faz: o celular se liga ao chat como hoje.
- **A página de administração não muda.** O estado do ramal do celular continua fora dela, como hoje.
  - A página conta de propósito só os PCs.
  - Contar o celular tornaria "Online" alguém com o ramal do PC caído e esconderia a falha do PC no cartão
    "Sem registro agora".
  *(decisão minha, depois da leitura do construtor)*

## 4. As regras

### 4.1 Como no PC

Valem as regras da spec do chat, seção 4.2, sem mudança. Elas são:
- **Os limites:** o texto tem até 4.000 caracteres, e o campo mostra quantos faltam perto do limite. O arquivo tem até
  25 MB, e cada envio leva até 10 arquivos. O grupo tem até 200 pessoas e um nome de até 60 caracteres.
- **Os grupos:** quem criou cuida do grupo, e qualquer um sai. Se quem cuida sair, a pessoa mais antiga passa a
  cuidar.
- **A conversa a dois** é uma só para cada par.
- **Lida:** uma conversa aberta, com o app na frente, marca as mensagens como lidas. Ler num aparelho zera o número nos
  outros aparelhos da mesma pessoa.
- **As mais antigas:** chegam rolando para cima, de 50 em 50.
- **A busca:** a da lista acha pelo nome da pessoa ou do grupo, e a da nova conversa, pelo nome (sem acento e sem caixa)
  ou pelo ramal.
- **Quem aparece:** os colegas da mesma empresa que entraram no chat e não foram tirados. Quem saiu aparece com
  "(saiu)".
- **O envio que falha:** a mensagem fica marcada "Não enviada", com "Tentar de novo". O `idLocal` garante que um envio
  repetido não vira duas mensagens.
- **A foto:** a jpg, a png, a gif e a webp ganham uma miniatura de até 480 px, feita pelo celular de quem manda.

### 4.2 O que muda no celular

- **Enviar.** O teclado do celular pula linha, e o botão Enviar envia. *(proposta minha: no celular não há o
  Shift+Enter)*
- **O clipe.** Ele abre três opções: "Foto da galeria", "Tirar foto" e "Arquivo".
  - A galeria e os arquivos usam o seletor do Android. A câmera usa o app de câmera do celular.
  - Nenhum dos três pede uma permissão nova: o app não declara a permissão da câmera nem a dos arquivos.
  - Antes do Enviar, os escolhidos aparecem em cima do campo, cada um com um "×", como no PC.
- **O arquivo recebido.** Um toque baixa o arquivo e o abre com o app que o Android escolher ("Abrir com"). O balão
  também tem "Salvar", que pede ao Android onde guardar. Assim o app não precisa da permissão dos arquivos, que o
  Android 9 pediria para gravar em Downloads. *(proposta minha)*
- **Um pacote de instalação** (`.apk`, `.apks`, `.xapk`) recebido só tem o "Salvar".
  - O "Abrir com" não abre o pacote.
  - O app tem a permissão de instalar outros apps, usada só pela atualização dele. Por isso, um pacote aberto pelo
    chat iria direto para a instalação, com o Starsonic Phone como fonte já confiável.
  - Salvo, o pacote só se instala pelo app de arquivos do Android, com os avisos dele. *(decisão minha)*
- **A foto sai sem o lugar onde foi tirada.** Antes de mandar, o celular tira da foto os dados de GPS.
  - Isso vale para a foto da câmera, que sai em JPEG, e para a foto da galeria, em jpg, png e webp.
  - O motivo: a localização do motorista só vai pelo mapa, no expediente, e só a última. Uma foto com GPS ficaria
    365 dias no servidor e nas cópias, à vista dos colegas, a qualquer hora.
  - Um arquivo que não é foto sai como está. *(decisão minha)*
- **O aviso de mensagem nova** é uma notificação do Android. Ele aparece quando a conversa da mensagem não está aberta
  com o app na frente.
  - **O que ele mostra:**
    - o título é o nome, e no grupo, "Nome no Grupo";
    - o texto é o começo da mensagem, "Foto" ou "Arquivo: <nome>", como no PC.
  - **Na tela bloqueada,** ele segue o ajuste do próprio celular, como os outros apps de mensagem.
    - Num celular que esconde o conteúdo das notificações na tela bloqueada, ele mostra só "Chat" e "Nova mensagem".
    - Num celular que mostra tudo, ele mostra o nome e o começo do texto.
    - O app não muda esse ajuste. *(decisão minha: garantir o contrário pediria acompanhar o bloqueio da tela e
      refazer cada notificação, ou esconder o texto sempre)*
  - **As mensagens** de uma mesma conversa se juntam numa notificação só.
  - **Um toque** abre o app nessa conversa.
  - **No "Não perturbe" do app,** a notificação não aparece, mas o número continua, como no PC.
  - **O som** é o da notificação do Android, num canal próprio, "Mensagens do chat". Assim a pessoa ajusta o som do
    chat separado do som das ligações.
- **Depois de uma queda.** O canal dos eventos pode cair: o Doze do Android, a falta de sinal, o fabricante fechando o
  app, o celular reiniciando ou o app atualizando.
  - **Quando o canal volta com o app ainda rodando,** o celular avisa com som as mensagens que chegaram na queda e
    continuam não lidas. Ele faz uma notificação por conversa, com o número de mensagens, sem limite de idade.
  - **Quando o app começa de novo** (o celular ligou, o app atualizou ou o Android o fechou), as conversas com
    mensagens não lidas aparecem nas notificações em silêncio.
  - Nada disso vai para o disco. *(decisão minha: o PC só avisa a última mensagem de até 2 minutos, mas no celular as
    quedas são o normal, e o aviso com o app fechado é a promessa principal)*
- **O app fechado.** O chat fica ligado enquanto o serviço do ramal está ligado, ou seja, enquanto há uma conta. As
  mensagens chegam e avisam com o app fechado. Isso muda em relação ao PC, onde o "Sair" desliga tudo.
- **A conta em uso.** O chat é o da pessoa da conta do celular, a mesma que manda a posição.
  - Quando a conta muda (o Editar, ou o Sair e o Entrar com outro ramal), o chat troca de pessoa.
  - O que estava na memória, as fotos guardadas e as notificações da pessoa anterior somem na hora.
  - Sem conta ("Sair"), o chat para.
- **Um aparelho novo.** Quando a pessoa entra no chat em outro aparelho, o celular mostra o aviso do PC:
  "Seu chat entrou em outro computador: <nome>". *(proposta minha: o texto do PC, sem mudar)*
- **Uma ligação em andamento.** Nada do chat toca ou abre por cima da tela da ligação. As notificações chegam
  silenciosas durante a ligação. *(proposta minha)*

### 4.3 Quem só tem o celular (substitui a regra 4.5 da spec da localização)

- **Para o chat,** o servidor passa a contar o celular "com o chat" depois que ele abre o canal dos eventos (o
  WebSocket) pela primeira vez. Ele guarda o instante, e o celular conta assim até ser tirado.
- **Na lista de colegas** (`GET /api/v1/pessoas`), uma pessoa sem computador aparece se tiver pelo menos um celular
  com o chat. Uma pessoa com computador aparece como hoje.
- **Na reunião "agora",** a lista continua sem quem só tem celular, como hoje.
- **Por que assim:** os celulares que já mandam a posição (a 0.2.1) não têm o chat. Se eles aparecessem para os colegas
  assim que o servidor fosse atualizado, alguém mandaria uma mensagem que o motorista não teria onde ler.
  *(proposta minha; a outra saída é mostrar todos e atualizar os celulares antes do servidor)*

## 5. Os caminhos

O caminho foi escolhido pelo responsável em 03/12, às 06:36. Os três considerados:
- **As telas próprias do Android (o escolhido).**
  - O chat é escrito no desenho do app do Android.
  - A conversa com o servidor fica no serviço do ramal, e o aviso com o app fechado sai dele.
  - A câmera e os arquivos usam o próprio Android.
  - O custo é escrever de novo as telas e as regras do chat do PC, que estão em outra linguagem.
- **As telas do PC dentro do app, numa janela de navegador.**
  - O ganho seria ter as mesmas telas e regras do PC.
  - Mas a cara seria a do PC, e o aviso com o app fechado precisaria da parte própria do Android de qualquer jeito.
  - A câmera, os arquivos e o teclado passariam por uma ponte.
  - Esse fica como o caminho natural do iPhone, que já usa as telas do PC.
- **Um app só para o chat.** Seriam dois apps, duas ligações ao chat e dois avisos fixos. Foi descartado.

## 6. As partes

### 6.1 O servidor do chat (0.4.0)

- **O celular "com o chat"** (seção 4.3):
  - o banco ganha o instante em que cada celular abriu o canal dos eventos pela primeira vez;
  - a lista de colegas do chat usa esse instante;
  - a da reunião continua como está.
- **O protocolo** (`docs/chat-protocolo.md`) e o guia do servidor (`docs/chat-servidor.md`) dizem essa regra.
- **Nada mais muda na API.** O canal dos eventos já aceita uma conexão sem `Origin` com o bilhete (protocolo, seção 7),
  e é assim que o núcleo do PC entra. Os arquivos, as miniaturas, as conversas e as mensagens já existem.
- **A página de administração não muda** (seção 3.3).

### 6.2 O app do Android

- **O cliente do chat.**
  - Ele usa as operações do protocolo que o PC usa: as conversas, as mensagens, os membros, os arquivos, as
    miniaturas e o lida. O estado do ramal fica de fora (seção 3.3).
  - Ele aproveita o `ChatApi` da localização e a chave guardada (`ChatStore`).
- **O canal dos eventos** é um WebSocket, com o bilhete, no serviço do ramal.
  - Ele reconecta sozinho, esperando um pouco mais a cada tentativa.
  - Na volta, busca o que perdeu com o `depois`, como o PC.
  - Ele trata os eventos `mensagem`, `lida`, `conversa`, `conversaSaiu`, `computadorNovo` e `fora`, e ignora os
    outros, como os das reuniões e da localização.
- **A memória.**
  - As conversas e as mensagens ficam só na memória.
  - As miniaturas e as fotos abertas ficam numa pasta do app, no cache, separada por pessoa.
  - Tudo isso some quando a conta muda ou sai.
  - Nada do chat vai para a cópia do Android, como já acontece com o resto do app.
- **As telas** são em Compose, no tema e nos componentes do app, desenhadas no quadro (seção 9).
- **O Ligar** usa o mesmo caminho do Ligar de um contato.
- **A biblioteca do WebSocket.** O Android não tem um WebSocket próprio. A biblioteca é a OkHttp, da Square, com a
  licença Apache 2.0. Ela entra nos avisos de licença do app. *(proposta minha)*

### 6.3 O app do Windows

Não muda. As listas de colegas vêm do servidor (seção 4.3).

## 7. Privacidade e segurança

- **As mensagens** ficam no servidor da empresa, como no PC (a spec do chat, seção 9.5).
- **No celular,** as mensagens e as listas ficam na memória. Só as miniaturas e as fotos abertas vão ao cache do app,
  e tudo isso some quando a conta muda ou sai.
- **O que nunca sai do app:** o diagnóstico e o logcat nunca levam o texto de uma mensagem, um nome de arquivo, o nome
  de uma pessoa, uma imagem, a chave ou o código da empresa.
- **A tela bloqueada** segue o ajuste do celular (seção 4.2).
- **A foto sai sem o GPS** (seção 4.2).
- **Um pacote de instalação** recebido só se salva (seção 4.2).
- **Um arquivo baixado** só sai do app quando a pessoa pede, pelo "Abrir com" ou pelo "Salvar".
- **A nota de privacidade do Android** ganha a parte do chat.

## 8. Os testes

- **No computador** (as unidades):
  - o cliente do chat;
  - as regras da lista e das não lidas;
  - o lida;
  - a reconexão com o `depois`;
  - o aviso depois de uma queda e ao começar de novo;
  - o `idLocal`;
  - a troca de pessoa, em que tudo some;
  - o GPS tirado da foto;
  - o pacote de instalação só com "Salvar";
  - os textos: o aviso, a versão da tela bloqueada e "(saiu)".
- **No servidor:** a regra do celular "com o chat" (seção 4.3), na lista de colegas e na da reunião.
- **No emulador, no GitHub:**
  1. ligar o celular ao chat;
  2. ver a lista;
  3. mandar e receber uma mensagem;
  4. ver a notificação com o app fechado, e depois de uma queda do canal;
  5. tocar na notificação e abrir a conversa;
  6. mandar uma foto;
  7. trocar de conta: o chat da pessoa anterior some.

  O servidor de verdade, no modo de teste, roda na máquina do GitHub, e nunca o de produção. *(proposta minha)*
- **No roteiro de teste manual,** com dois celulares e um PC:
  - as mensagens nos dois sentidos;
  - o grupo;
  - a foto da câmera;
  - um arquivo grande;
  - o app fechado;
  - a ligação no meio de uma conversa;
  - a troca de conta.

## 9. A entrega, em etapas

1. **Esta spec,** aprovada pelo responsável.
2. **O quadro** "Starsonic — chat no celular", com as telas do celular, no claro e no escuro. O responsável aprova o
   quadro antes da construção das telas.
3. **O servidor 0.4.0,** primeiro: é pequeno, e o celular precisa dele.
4. **O app do Android,** em partes, com a revisão de cada parte e a revisão final, como na localização.

## 10. O que fica para quem constrói

- A divisão das partes do plano.
- A forma de guardar as não lidas e o estado das conversas na memória.
- **O tempo entre as tentativas de reconexão,** com estes limites:
  - a primeira vem logo;
  - o intervalo nunca passa de 1 minuto;
  - a reconexão não insiste com a rede desligada.
- Como a miniatura de até 480 px e até 200 KiB é feita.
- **O envio de um arquivo grande:** ele não pode carregar 25 MB na memória de uma vez. Leve em conta que a localização
  tirou o `setFixedLengthStreamingMode` por causa de um `401` (a rodada final da 0.2.1).
- O nome das classes, dos arquivos e dos testes.

## 11. Riscos

- **A bateria.** O WebSocket fica aberto enquanto o ramal está ligado. O ramal já segura o processador quando está
  registrado, e o servidor manda um ping a cada 25 s. Isso precisa ser medido num celular de verdade.
- **Os fabricantes.** Xiaomi e Samsung podem fechar o serviço. Hoje o guia de bateria das Permissões já trata disso para
  as ligações, e o chat fica coberto do mesmo jeito.
- **O Doze do Android** pode segurar o canal com a tela apagada por muito tempo. O aviso chega quando o canal volta
  (seção 4.2), com o atraso da queda. O roteiro mede isso.
- **Um arquivo grande nos dados móveis** gasta o plano. Hoje não há aviso para isso, como no PC.

## 12. As decisões que eu tomei, para o responsável conferir

1. **A aba Chat é a quarta,** depois de Contatos, com o número de não lidas. O quadro mostra.
2. **Sem a ligação ao chat,** a aba manda para Configurações → Chat da empresa.
3. **Na tela bloqueada,** a notificação segue o ajuste do celular. Ela esconde o texto onde o celular esconde, como os
   outros apps de mensagem.
4. **O som do chat** tem um canal próprio.
5. **O clipe** tem "Foto da galeria", "Tirar foto" e "Arquivo", sem nenhuma permissão nova.
6. **O arquivo recebido** abre com "Abrir com" e tem "Salvar". Ele não vai sozinho para Downloads, como acontece no PC.
7. **A foto grande** tem "Salvar" e "Compartilhar".
8. **O chat fica ligado com o app fechado,** enquanto há uma conta. No PC, o "Sair" desliga.
9. **Na troca de conta,** tudo do chat da pessoa anterior some na hora.
10. **Quem só tem celular** aparece para os colegas depois que o celular dele abriu o chat (seção 4.3).
11. **A página de administração não muda:** o estado do ramal do celular continua fora dela, como hoje.
12. **Durante uma ligação,** as notificações do chat chegam sem som.
13. **A biblioteca OkHttp** cuida do WebSocket.
14. **O teste no emulador** usa o servidor de verdade no modo de teste.
15. **O aviso de "outro computador"** usa o texto do PC.
16. **Depois de uma queda do canal,** as mensagens não lidas que chegaram avisam com som, uma notificação por conversa.
    Ao começar de novo, elas aparecem em silêncio.
17. **Um pacote de instalação** (`.apk`) recebido só tem o "Salvar".
18. **A foto sai sem os dados de GPS.**
