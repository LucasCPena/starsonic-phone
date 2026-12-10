# Starsonic Phone (Android) — a versão da loja na 0.3.0

A 0.3.0 é a primeira versão estável do app e a primeira que vai para a Google Play. O app passa a ter duas versões, do mesmo código e com a mesma chave de assinatura: a do **link** (o APK do GitHub, que se atualiza sozinha por lá) e a da **loja** (o pacote da Google Play). Esta nota diz o que a versão da loja tem de diferente, onde a pessoa acha a política de privacidade e o resumo do que sai do celular, para a Starsonic preencher a Segurança dos dados da Play. Não repete as notas de cada parte: elas continuam valendo e estão no fim desta nota. Ela não é uma orientação jurídica.

## O que a versão da loja tem de diferente

- **Não fala com o GitHub.** A versão do link procura a versão nova no GitHub. A da loja não tem o atualizador: quem atualiza é a Google Play, e o app não procura versão nova, não mostra o aviso de atualização e não baixa nada. A única coisa do GitHub que sobra é o link "Código-fonte" da tela Sobre, que só abre o navegador quando a pessoa toca nele.
- **Não tem a permissão de instalar apps** (`REQUEST_INSTALL_PACKAGES`), nem o receptor da resposta do instalador do Android. O app da loja nunca instala nada.
- **Limpa o que a versão do link deixou.** Quem trocou o app do link pelo da loja (a Play instala por cima, com a mesma chave, e a conta, os Recentes e a ligação ao chat ficam) ainda tem no celular o que o atualizador do link criou. Ao começar, o app da loja apaga: o trabalho da verificação de 24 horas, o canal de notificação "Atualizações", as preferências da atualização (a hora da última verificação e o "Agora não") e o APK baixado (`update.apk`, na pasta de cache do app). Uma limpeza que falha não impede as outras nem o app.
- **O diagnóstico diz qual é.** A primeira linha do "Enviar diagnóstico" traz "versão da loja" (ou "versão do link"), para o suporte saber de que versão a pessoa fala.
- O resto do app é igual nas duas: as ligações, o chat, a localização, a lista da empresa e os contatos. A lista de permissões do Android é a mesma, menos a de instalar apps, que só o link tem.

## A política de privacidade

A tela Sobre tem uma linha **"Política de privacidade"**, com o texto `starsonic.com.br/politica-de-privacidade-app`. O toque abre essa página no navegador do celular (`https://starsonic.com.br/politica-de-privacidade-app`). A página é da Starsonic e fica fora deste repositório; o texto dela precisa dizer o mesmo que o resumo abaixo e que as notas de cada parte. É esse o endereço que se informa à Play como a política do app.

## O que sai do celular (para a Segurança dos dados da Play)

O destino das ligações é **a central telefônica configurada na conta**: a central em nuvem da Starsonic ou a central local da própria empresa, conforme o servidor que a pessoa digitou na tela Entrar. O servidor do chat é sempre o da Starsonic.

| Dado | Para onde vai | Cifrado no caminho | Obrigatório |
|------|---------------|--------------------|-------------|
| **Ligações:** o ramal da conta e um código calculado a partir da senha, que a central confere para registrar o telefone (a senha em si nunca sai do celular: é a autenticação "digest" do SIP), o número discado e o áudio da conversa | A central telefônica da conta (a da Starsonic em nuvem ou a local da empresa) | **Sem cifra garantida.** A sinalização vai pelo SIP, em UDP ou em TCP (o que a conta usa), e o áudio, por RTP. O perfil do app liga o SRTP como opcional: o áudio só vai cifrado se a central aceitar | Sim: é o que o app faz. Sem a conta, o app não liga |
| **Chat:** as mensagens, as fotos e os arquivos (até 25 MB), os grupos e até onde a pessoa leu; o ramal, o nome da conta e o nome do aparelho | O servidor do chat da Starsonic | Sim: HTTPS, e os avisos em tempo real por um WebSocket cifrado (WSS) no mesmo endereço | Não: só no celular que o técnico ligou ao chat da empresa |
| **Localização precisa:** a latitude, a longitude, a precisão e a idade da posição, só no expediente da empresa; ou o aviso de que a localização do celular está desligada | O servidor do chat da Starsonic | Sim: HTTPS | Não: só para quem a empresa marcou, e só no expediente. A pessoa pode tirar a permissão no Android |
| **A lista de contatos da empresa:** o nome, o número e a observação | Chega do servidor do chat ao celular; o celular não manda nada dela | Sim: HTTPS | Não: só para a empresa que usa a lista |
| **Os contatos do celular:** o nome e o número da agenda do Android | **Não saem do celular.** São lidos na hora, para mostrar o nome na ligação, na aba Contatos e nas sugestões | Não se aplica | Não: a permissão é da pessoa e pode ser negada ou tirada |
| **O diagnóstico:** as linhas de estado do app (sem mensagem, nome, número da agenda, posição, senha ou chave) | Só sai quando a pessoa toca em "Enviar diagnóstico", para o app que ela escolher (e-mail ou WhatsApp, por exemplo). O app não o manda sozinho a ninguém | Depende do app que a pessoa escolher | Não |

O que o app **não** tem: anúncios, analytics, o Firebase e o Google Play Services da localização (a posição vem do próprio Android, e o aviso de mensagem com o app fechado sai do serviço do ramal, sem passar pelo Google). Nada vai a terceiros.

Dois cuidados para o formulário da Play:

- **"Os dados são cifrados em trânsito":** o chat, a localização e a lista da empresa são. As ligações não têm cifra garantida (veja a linha acima). Por isso, a marca de cifra de tudo, do app inteiro, não deve ser dada sem antes decidir como tratar as ligações (declarar que não, ou passar o SRTP do perfil para obrigatório, o que muda o que as centrais locais precisam aceitar). É uma decisão do responsável.
- **Não entram como coletados** os dados que ficam no celular: os contatos da agenda (lidos na hora) e a lista de contatos da empresa. O app só baixa a lista do servidor do chat (um pedido `GET`, com a chave do aparelho e a versão que já tem) e a lê no celular; ele nunca a envia. Quem a manda ao servidor é a planilha da empresa, pela página de administração, e não o app. Entram como coletados, porque o app os envia ao servidor da Starsonic, as mensagens, as fotos e os arquivos do chat (como declara `docs/privacidade-android-chat.md`), a localização precisa e os dados das ligações e da conta.

## Onde está o detalhe de cada parte

Cada nota abaixo continua valendo para as duas versões (a do link e a da loja), e diz o que o app faz, por quanto tempo guarda e como parar:

- `docs/privacidade-android-0.2.md`: os contatos do celular.
- `docs/privacidade-android-localizacao.md`: a localização do motorista, a tela que explica e o que declarar à Play para a localização com o app fechado.
- `docs/privacidade-android-chat.md`: o chat da empresa e a lista de contatos da empresa.
- `docs/privacidade-localizacao.md`: o que o servidor do chat faz com a posição.

Onde elas dizem que "o app não traz uma política própria" ou que ele "fala com a central e com o GitHub", vale agora: o app traz o link da política na tela Sobre, e só a versão do link fala com o GitHub (para se atualizar).
