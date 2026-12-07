# Starsonic Phone (Android) — o chat da empresa na 0.2.2 e a lista da empresa na 0.2.3

A 0.2.2 traz o **chat da empresa** para o celular: as conversas a dois e os grupos, as fotos e os arquivos, com o aviso de mensagem nova também com o app fechado. É o mesmo chat do app do Windows, no mesmo servidor da Starsonic, e o celular entra nele como a pessoa da conta (o ramal e o "Nome da conta"), pela ligação ao chat que a 0.2.1 já fazia para a localização. Esta nota diz o que o app faz com o chat no celular, para a Starsonic atualizar a política de privacidade do site (a página é da Starsonic; o app não traz uma política própria) e responder ao que as lojas vão perguntar. A localização está em `docs/privacidade-android-localizacao.md`, e os contatos, em `docs/privacidade-android-0.2.md`.

**Quem usa o chat é a empresa cliente:** ela liga os aparelhos ao chat (pelo técnico da Starsonic) e decide quem conversa. As mensagens ficam no servidor do chat da Starsonic, como as do PC: lá, a Starsonic consegue lê-las, como no Teams e no 3CX (a spec do chat, seção 9.5). Esta nota não é uma orientação jurídica.

## O que o app passa a acessar

- **Nenhuma permissão nova do Android.** A lista de permissões é a da 0.2.1, e o `check_apk.py` a confere a cada build.
  - A **galeria** é o seletor de fotos do Android, e o **"Arquivo"**, o seletor de arquivos do Android: o app só recebe o que a pessoa escolhe, uma vez, e não lê nenhuma pasta do celular.
  - A **câmera** é o app de câmera do próprio celular: ele grava a foto num arquivo que o app lhe entrega, na pasta do chat (abaixo). O app não tem a permissão da câmera.
  - O **"Salvar"** pede ao Android onde guardar, e o app grava só naquele lugar.
- **As notificações** usam a permissão que o app já pedia para as ligações, num canal só do chat, "Mensagens do chat", que a pessoa ajusta ou desliga nas configurações do Android.
- **A rede:** para o chat, o app fala só com o servidor do chat da Starsonic, por HTTPS, e recebe os avisos em tempo real por um WebSocket cifrado no mesmo endereço. O app não usa o Google (Firebase): o aviso com o app fechado sai do serviço do ramal, que já fica ligado enquanto há uma conta.

## O que vai ao servidor

- **O que a pessoa manda:** o texto das mensagens, as fotos e os arquivos (até 25 MB cada), e os grupos que ela cria, com as pessoas que põe e tira.
- **A miniatura de cada foto,** feita no celular a partir da foto já sem o GPS: um JPEG novo, de até 480 px no lado maior e até 200 KiB, sem os dados do Exif.
- **A leitura:** até qual mensagem a pessoa leu cada conversa, para o número de não lidas ficar igual nos aparelhos dela.
- **Quem é a pessoa:** o ramal e o nome da conta, que os colegas da empresa veem no chat (como na 0.2.1, para o mapa), e o nome do aparelho, ao ligar o celular ao chat.
- O que o servidor guarda, e por quanto tempo, é o mesmo do chat do PC: um arquivo, por exemplo, fica 365 dias (o protocolo do chat, seção 8) e depois aparece como "Arquivo expirado".

## O que fica no celular

### Na memória, só enquanto o app roda

- A lista de conversas, as mensagens das conversas abertas, as mensagens que ainda não foram ("Enviando…" e "Não enviada"), as leituras e o número de não lidas.
- Nada disso vai para o disco. Quando o Android fecha o app, tudo isso some com ele; quando o app começa de novo, ele pede tudo ao servidor.

### No cache do app, numa pasta para cada pessoa

A pasta do chat é `cache/chat`, dentro da área privada do app, com uma pasta para cada pessoa (o id dela no chat):

- `<pessoa>/<id do arquivo>/<nome>`: os arquivos e as fotos baixados, para o "Abrir com", a foto grande, o "Salvar" e o "Compartilhar";
- `<pessoa>/mini/<id do arquivo>.jpg`: as miniaturas das fotos das conversas;
- `<pessoa>/envio/`: as fotos da câmera e as cópias dos anexos que estão subindo.

Outro app não lê essa pasta. O app só entrega um arquivo dela a outro app quando a pessoa pede (veja "Os arquivos só saem quando a pessoa pede"). É o cache do Android: o sistema pode apagá-lo quando falta espaço, e o app baixa de novo o que precisar.

### As notificações

- Cada conversa tem uma notificação só, com até as 5 mensagens mais novas. O título é o nome de quem mandou (no grupo, "Nome no Grupo"), e o texto é o começo da mensagem (até 120 caracteres), "Foto" ou "Arquivo: <nome>".
- **Na tela bloqueada,** ela segue o ajuste do próprio celular, como os outros apps de mensagem: num celular que esconde o conteúdo das notificações na tela bloqueada, ela diz só "Chat" e "Nova mensagem", sem nome e sem texto. O app não muda esse ajuste.
- Quando o app começa de novo depois de o Android fechá-lo, ele tira as notificações do chat que tinham ficado do processo de antes e mostra de novo, em silêncio, só as conversas com mensagens não lidas.

### A ligação ao chat

Ela fica no arquivo "chat" do app (as preferências dele, na área privada), com o que a 0.2.1 já guardava:

- a chave do aparelho, cifrada pelo Keystore do Android;
- o nome da empresa;
- o ramal e o nome com que o aparelho entrou no chat (o `entrou-como`), que são os da conta;
- a marca de que essa pessoa já viu a explicação da localização.

A 0.2.2 guarda ali também o id dessa pessoa no chat. Quando o celular entra no chat com outra conta, o ramal, o nome e o id passam a ser os dela, e a marca sai se o ramal mudou. O código da empresa nunca fica guardado.

### Nada vai para a cópia do Android

Como o resto do app, nada do chat vai para o backup na nuvem nem passa para outro celular na transferência.

## O que some, e quando

- **Na troca de pessoa** (o Editar com outro ramal, ou o Sair e o Entrar com outro), na hora, antes de o app entrar no chat como a pessoa nova: o que estava na memória, as notificações do chat e a pasta do chat no cache (a de todas as pessoas). Uma resposta do servidor a um pedido da pessoa de antes (uma página, um envio, um download) que chega depois não entra em nada da pessoa nova, e o que ela deixaria na pasta sai. Mudar só o nome, com o mesmo ramal, não apaga nada.
- **No Sair:** o chat para, e o mesmo some. A ligação ao chat fica, com o ramal, o nome e o id da última pessoa que entrou: o celular continua ligado à empresa (quem o tira do chat é o técnico da Starsonic).
- **Com o celular tirado do chat** (pelo técnico, ou com a pessoa tirada): a ligação é esquecida, e a memória, as notificações e a pasta somem.
- **A notificação de uma conversa** sai quando a conversa é lida, aqui ou em outro aparelho da mesma pessoa.
- **A foto da câmera** (com o GPS, se a câmera põe) sai da pasta do envio assim que a cópia sem o GPS fica pronta, ou quando a pessoa a tira com o "×" antes de mandar. A cópia sai quando a mensagem chega ao servidor.
- **Quando o Android fecha o app,** a memória some com ele; os arquivos do cache ficam até a troca de pessoa, o Sair ou a limpeza do cache pelo Android.

## O que nunca sai do app

- **O diagnóstico** ("Enviar diagnóstico") **e o logcat** recebem do chat só os estados dele: "chat: conectado", "chat: caiu (código N)", "chat: nova tentativa em N s", "chat: fora do chat" e "chat: outra pessoa". Nunca o texto de uma mensagem, um nome de arquivo, o nome de uma pessoa ou de um grupo, uma imagem, a chave do aparelho ou o código da empresa, também nas mensagens dos erros. Quando o código do app escreve um objeto do chat (uma conversa, uma mensagem, um anexo), ele mostra só os ids e os tipos.
- As linhas do diagnóstico só vão ao logcat no build de debug, como as outras do app.

## A foto sai sem o GPS

Antes de mandar, o celular tira da foto os dados do lugar onde ela foi tirada. São os primeiros bytes do arquivo, e não o tipo que o app de origem declara, que dizem se ele é uma foto.

- **O que a regra cobre:** a foto da câmera (um JPEG) e as fotos da galeria ou do "Arquivo" em JPEG, PNG e WebP. Delas saem:
  - **no JPEG:** o GPS do Exif (o bloco do GPS fica vazio, e o resto do Exif, como a orientação, fica), o XMP, o bloco do Photoshop com o IPTC (o APP13, que pode ter a cidade e o país), o índice MPF e tudo o que vem depois do fim da imagem (o vídeo de uma foto com movimento, o mapa de ganho do Ultra HDR, qualquer resto). Um Exif que não se lê inteiro sai todo;
  - **no PNG:** o Exif (`eXIf`), o XMP e o Exif que o ImageMagick guarda num texto, e o que vem depois do fim (`IEND`);
  - **no WebP:** o `EXIF` e o `XMP`, com as marcas deles, e o que passa do tamanho que o próprio arquivo declara.

  A imagem em si não muda: o app não a codifica de novo.
- **Uma foto em GIF** vai como está, com o que tiver dentro: o GIF não tem o Exif, mas pode ter um bloco XMP, que vai junto. Ela ganha a miniatura, como as outras fotos.
- **Um arquivo que não é foto** vai como está, com o que tiver dentro: um PDF, um vídeo, uma foto em HEIC ou em RAW (o HEIC não está entre as fotos do chat).
- **Por quê:** a localização do motorista só vai pelo mapa, no expediente, e só a última. Uma foto com o GPS ficaria 365 dias no servidor e nas cópias de segurança, à vista dos colegas da conversa, a qualquer hora (a spec do chat no celular, seção 4.2).

## Os arquivos só saem quando a pessoa pede

- **"Abrir com":** o toque num arquivo o baixa para a pasta do chat e o entrega ao app que o Android escolher (ou pergunta qual), só para ler aquele arquivo. Sem nenhum app que o abra, o aviso é "Nenhum app deste celular abre este arquivo.".
- **"Salvar":** o Android pergunta onde guardar, e o app copia o arquivo só para lá.
- **"Compartilhar"**, na foto grande: a lista de apps do Android, que recebe a foto só para ler.
- **Um pacote de instalação** (`.apk`, `.apks` ou `.xapk`) só tem o "Salvar", também no toque: o app tem a permissão de instalar apps (só para a atualização dele), e um pacote aberto pelo chat iria direto para a instalação. Salvo, ele só se instala pelo app de arquivos do Android, com os avisos dele.
- Nada vai sozinho para a pasta Downloads ou para a galeria.

## A lista de contatos da empresa (0.2.3)

A 0.2.3 mostra no celular a **lista de contatos da empresa**: a planilha que o técnico da Starsonic cola na página da empresa, no servidor do chat. Ela aparece na aba Contatos (com a etiqueta "Empresa"), e o nome dela aparece nas ligações e no Recentes quando o número não está na agenda do celular. Só vale para o celular ligado ao chat da empresa.

- **O que vem do servidor:** a lista da empresa (o nome, o número e a observação de cada contato, até 10.000) e a versão dela. O servidor do chat, e não o celular, abre o link da planilha. O celular não recebe o link: ele só pede a lista ao servidor do chat, com a chave do aparelho, e manda a versão que já tem. Se nada mudou, o servidor responde sem lista (304) e nada é baixado de novo. Cada celular só recebe a lista da própria empresa.
- **Quando o app pede:** ao ligar o celular ao chat, quando o serviço do ramal começa, de hora em hora enquanto ele está de pé e na volta ao app, se a última conferência foi há 15 minutos ou mais.
- **Onde fica:** num arquivo privado do app (`lista-da-empresa.json`, na pasta de dados do app, **fora do cache**). Ele guarda os contatos, a versão, a hora da leitura e uma marca da ligação ao chat que recebeu a lista (um resumo da chave, nunca a chave). Não vai para a cópia do Android: nem para o backup na nuvem nem para outro celular na transferência, como o resto do app. Na memória, o app guarda a lista e os nomes dela enquanto roda.
- **Quando sai:**
  - com a ligação ao chat: o celular **tirado do chat** (pelo técnico, na página da empresa) perde a lista junto com a ligação, e uma ligação gravada com outra chave também a tira;
  - quando a empresa fica sem lista (o técnico usa o "Tirar a lista"): o celular a apaga na conferência seguinte;
  - a **troca de pessoa** (o Editar) e o **Sair da conta** não a apagam: a ligação ao chat fica, e a lista é da empresa, não da pessoa.
- **Nunca vai ao diagnóstico** nem ao logcat. O "Enviar diagnóstico" e o logcat recebem só estados e contagens ("lista da empresa: 230 contatos", "lista da empresa: sem mudança", "lista da empresa: apagada"). Nunca um nome, um número, uma observação, o link da planilha ou a chave do aparelho, também nas mensagens de erro. Quando o código do app escreve a lista, ele mostra só a versão e a quantidade de contatos.
- **Nenhuma permissão nova do Android.** O "+" da aba Contatos abre a tela de contato novo do app de contatos do celular, que não pede permissão. As sugestões do Teclado continuam só com a agenda do celular.

## O que a política de privacidade deve dizer (sugestão)

1. Dados tratados pelo chat, só nas empresas que o usam: as mensagens, as fotos e os arquivos que a pessoa manda e recebe, os grupos e as leituras; o nome e o ramal da conta, que os colegas veem; o nome do aparelho, ao ligar o celular ao chat.
2. Finalidade: a conversa entre as pessoas da mesma empresa. Quem conversa é decidido pela empresa.
3. Onde ficam: no servidor do chat da Starsonic, como no PC (com o tempo de cada coisa, como na parte do chat da política). No celular, as conversas e as mensagens ficam só na memória do app; os arquivos abertos, as miniaturas e as fotos da câmera, no cache privado do app, até a troca de conta ou o Sair. A ligação do celular ao chat, com o ramal e o nome da última conta que entrou nele, fica nas preferências privadas do app até o celular sair do chat.
4. A foto da câmera (um JPEG) e as fotos em JPEG, PNG e WebP da galeria ou do "Arquivo" saem sem o lugar onde foram tiradas. Os outros arquivos vão como estão, com o que tiverem dentro, também uma foto em GIF ou em HEIC (veja "A foto sai sem o GPS").
5. Quem vê: as pessoas da mesma empresa que estão na conversa. A Starsonic guarda e repassa, e no servidor consegue ler, como no PC.
6. A lista de contatos da empresa, só nas empresas que a usam: o nome, o número e a observação de cada contato que a empresa pôs na planilha dela, que o celular ligado ao chat recebe do servidor do chat da Starsonic e guarda num arquivo privado até o celular sair do chat.
7. Nada vai a terceiros: o app não tem anúncios nem analytics, e os avisos não passam pelo Google.

## Para as lojas

- **Google Play (Data safety):** declarar como coletados (enviados ao servidor da Starsonic), para a função do app, e não compartilhados com terceiros nem usados para anúncios: "Mensagens" (outras mensagens no app), "Fotos" e "Arquivos e documentos", só quando a pessoa os manda no chat. Os dados viajam cifrados. O que a 0.2 e a 0.2.1 declararam (os contatos e a localização) não muda.
- **App Store:** o chat do iPhone ainda não existe.
- A lista exata de permissões é conferida a cada build pelo `check_apk.py`: o chat não pede nenhuma.

## O que não mudou

Sem o celular ligado ao chat, o app funciona como na 0.2.1, e a aba Chat só mostra "Ligar ao chat". O app não tem analytics, não tem anúncios e não manda dados a terceiros.
