# A versão estável do celular e a Play Store (Android 0.3.0) — especificação de design

- **Data:** 10/12/2026
- **Status:** aprovada pelo responsável em 10/12/2026, às 10:17 ("pode seguir").
- **Versões alvo:**
  - **O app do Android 0.3.0**, a primeira versão estável. Antes dela sai a `0.3.0-rc.1`, para teste.
  - **O servidor do chat não muda.** O app do Windows também não muda nesta entrega: o conserto do motor (seção 5.2,
    ponto 6) chega a ele na versão seguinte dele.
- **Base:**
  - o app do Android na `0.2.3-rc.2` (a `main` `0487dbf`);
  - o guia "Starsonic Phone: publicar o app Android na Play Store" (02/12/2026), que o responsável anexou ao pedido. Ele
    divide a publicação em 8 passos: os passos 1, 3, 4, 5, 6 e 7 são do comercial no Play Console, e o passo 2 (a versão
    do app para a loja) é técnico.

> **Decisões do responsável:**
> 1. **O pedido** (10/12, 09:47): "prepare a versão do celular para ser a estavel vamos começar o processor de publicar
>    o app na play store", com o guia anexado.
> 2. **O QR code** (10/12): "Depois (Recomendado)". O mapa das versões reservava a 0.3 para o QR code e a Google Play;
>    a 0.3.0 sai só com a loja, e o QR code fica para uma versão seguinte.
> 3. **A política de privacidade do app** (10/12): "Página nova no site (Recomendado)", com o exemplo
>    `starsonic.com.br/politica-de-privacidade-app`. Eu escrevo o texto, e quem cuida do site publica.
> 4. **As falhas de ligação de 03/12** (10/12): a opção recomendada. Entra na 0.3.0 o conserto da oferta com texto em
>    tempo real (a central local que recusava as ligações feitas); o do registro depois de um `403` vai separado.

## 1. Por quê

- **Hoje o app só se instala pelo link do GitHub** (o APK). Cada pessoa precisa liberar "instalar apps desconhecidos"
  e passar pelo aviso do Play Protect. Pela loja, a instalação e as atualizações são as de qualquer app.
- **Todas as versões do celular até hoje são de teste** (as `-rc`). A 0.3.0 é a primeira para os clientes.
- **A loja tem regras que o app de hoje não cumpre:**
  - um app da loja não pode se atualizar por fora dela;
  - a permissão de instalar apps (`REQUEST_INSTALL_PACKAGES`) só é aceita quando instalar apps é a função do app;
  - a loja recebe um arquivo AAB, e não o APK;
  - a política de privacidade tem de estar no Play Console e também dentro do app.
- **O que já está certo:** o app mira o Android 16 (API 36), o mínimo da loja desde 31/08/2026, e as bibliotecas
  dele já saem alinhadas a 16 KB.

## 2. Objetivos, não objetivos e anti-objetivos

- **Objetivos:**
  - a cada versão, um AAB para a loja, assinado com a chave de hoje, além do APK do link;
  - o app da loja sem a atualização pelo GitHub e sem a permissão de instalar apps;
  - o app do link igual ao de hoje, com a atualização dele;
  - a 0.3.0 como primeira versão estável: ela vai para o canal estável do link, e os celulares com uma versão de teste
    também a recebem;
  - os consertos pequenos que as revisões deixaram para antes da versão estável, e o da oferta com texto em tempo
    real (decisão 4);
  - a política de privacidade acessível dentro do app;
  - os textos e os materiais da loja prontos para o comercial copiar no Play Console.
- **Não objetivos (desta vez):**
  - o QR code (decisão 2);
  - o aviso de ligação pelo Google, sem o serviço sempre ligado (o push, a 0.4);
  - enviar o AAB à loja pelo GitHub, sozinho. Isso pediria uma conta de serviço do Google e um segredo novo no
    repositório, e o primeiro envio é feito à mão de qualquer jeito;
  - publicar uma versão do Windows ou mudar o servidor do chat;
  - o registro que não volta depois de um `403` (decisão 4).
- **Anti-objetivos:**
  - a chave de assinatura, uma senha ou o ramal de teste do revisor do Google no repositório, num log ou num arquivo
    publicado;
  - um app da loja que baixa ou instala um APK por fora da loja: a Google tiraria o app da loja;
  - quem já tem o app pelo link perdendo a conta ou os Recentes ao instalar pela loja;
  - um celular do link deixando de receber versões, ou voltando para uma versão mais velha;
  - o app da loja diferente do app do link em qualquer coisa além da atualização: as ligações, o chat, a localização e
    a lista da empresa são os mesmos.

## 3. As abordagens

- **Para o app da loja:**
  1. **Duas versões do mesmo código** (os "sabores" do Gradle, `link` e `loja`). A da loja é montada sem as peças da
     atualização e sem a permissão; a do link fica como hoje. Uma correção feita uma vez vale para as duas. **Escolhida**
     (comunicada ao responsável em 10/12).
  2. **Um app só, que desliga a atualização quando vem da loja.** Não serve: o código que baixa e instala APK e a
     permissão continuariam dentro do app, e a Google recusa pelos dois.
  3. **Uma cópia do projeto só para a loja.** Não serve: cada correção teria de ser feita duas vezes.
- **Para os celulares que estão numa versão de teste:** hoje o app escolhe o canal pela própria versão (`UpdateDecider`:
  uma `-rc` procura no canal de teste; uma final, no estável). Um celular na `0.2.3-rc.2` nunca veria a 0.3.0.
  1. **A versão estável vai também para o canal de teste**, quando é mais nova que a de lá. **Escolhida:** é a única
     que alcança os celulares que já estão em uso, sem mudar o app deles. Depois de instalar a 0.3.0, o celular passa a
     procurar no canal estável.
  2. O app de teste procurar também no canal estável: só valeria a partir da próxima versão de teste, e os celulares de
     hoje ficariam de fora.
  3. Instalar a 0.3.0 à mão em cada celular de teste: funciona, mas é trabalho a cada celular.
- **Para a chave de envio à loja:** a Play guarda a chave que assina o app (a "chave de assinatura do app") e recebe os
  AABs assinados por uma "chave de envio".
  1. **A chave de hoje faz as duas coisas.** **Escolhida:** o GitHub já guarda essa chave para assinar o APK do link,
     então uma chave de envio separada não protegeria nada a mais, e ela pediria uma chave nova e dois segredos novos
     no repositório. A Google recomenda chaves separadas, mas aceita a mesma (seção 10, risco 4).
  2. Uma chave de envio nova, só para a loja: a recomendação da Google, com uma chave a mais para guardar e dois
     segredos novos.

## 4. Como fica para cada pessoa

### 4.1 O cliente que instala pela loja

- Procura "Starsonic Phone" na Play Store (no começo, só no Brasil), instala e entra com o ramal, como no app de hoje.
- As atualizações chegam pela Play Store. O app nunca mostra o aviso de versão nova nem baixa nada do GitHub.
- A tela Sobre ganha a linha "Política de privacidade", que abre a página do site no navegador (seção 5.3).

### 4.2 O cliente do link

- Nada muda no app dele. Depois da 0.3.0, o aviso de versão nova vem do canal estável.
- A loja pode instalar por cima do app do link sem que ele perca a conta, porque a chave é a mesma. Quando a loja
  instala uma versão por cima, o app passa a ser o da loja: daí em diante, quem atualiza é a loja.

### 4.3 A equipe que testa as versões `-rc`

- Quando a 0.3.0 sai, os celulares de teste recebem o aviso dela, como de qualquer versão nova.
- Depois de instalada, a 0.3.0 procura só no canal estável. Para testar a próxima `-rc`, a pessoa a instala à mão uma
  vez (o APK do GitHub); a partir daí, o celular volta ao canal de teste.

### 4.4 O responsável, a cada versão

- Publica pelo `android-release`, como hoje. O release da versão (`android-v<versão>`) ganha também o
  `StarsonicPhone-android-<versão>.aab`.
- Baixa o AAB do release e o envia no Play Console: primeiro no teste interno, depois na produção (os passos 6 e 7 do
  guia).
- Na primeira versão, antes de qualquer envio, escolhe no Play Console usar a chave de hoje (seção 5.6).

### 4.5 O comercial

- Recebe o pacote de textos e os materiais da loja (seção 5.5), para copiar e colar nos passos 4 e 5 do guia.

## 5. As partes

### 5.1 O app: duas versões do mesmo código

- **Os dois sabores**, `link` e `loja`, numa só dimensão (por exemplo, `distribuicao`):
  - o mesmo `applicationId` (`br.com.starsonic.phone`), o mesmo `versionName`, o mesmo `versionCode`
    (`build/android/version_code.py`) e a mesma chave;
  - o mesmo código em tudo, menos na atualização.
- **O que só o `link` tem** (hoje em `update/` e nos pontos que o ligam):
  - a procura da versão nova (ao abrir, depois de 15 minutos, e a de 24 h em segundo plano), o aviso, o "Agora não",
    o download, a conferência do SHA-256 e a instalação pelo instalador do Android;
  - a permissão `REQUEST_INSTALL_PACKAGES` e o receptor `UpdateStatusReceiver`, no manifesto;
  - o canal de notificação "Atualizações".
- **No `loja`**, no lugar dessas peças, uma peça vazia: o app não procura, não avisa, não baixa e não instala nada, e
  nada no APK que a loja gera aponta para o GitHub, a não ser o link "Código-fonte" da tela Sobre.
- **O código comum fala com a atualização por uma interface pequena,** com uma implementação em cada sabor. O que hoje
  o `App.kt` e a `MainActivity.kt` chamam do `Updater` passa por ela.
- **O diagnóstico diz qual das duas versões é** ("versão da loja" ou "versão do link"), na linha do começo, para o
  suporte saber de onde veio o app.
- **O que fica igual nas duas, de propósito:** um pacote de instalação (`.apk`, `.apks`, `.xapk`) recebido no chat só
  tem o "Salvar", também no app da loja, que não tem a permissão de instalar. Uma regra só nas duas versões.

### 5.2 Os consertos antes da versão estável (nas duas versões)

As revisões finais do chat (0.2.2) e da localização (0.2.1) deixaram estes cinco pontos para antes da versão estável.

1. **Um arquivo sem tamanho conhecido, acima de 25 MB.** Hoje: o seletor do Android não disse o tamanho, o app só
   descobre ao preparar o envio, e a mensagem fica "Não enviada", com o "Tentar de novo", sem dizer por quê; tentar de
   novo falha sempre. Depois: o anexo sai da conversa e aparece o aviso "Este arquivo passa de 25 MB." (o mesmo de
   quando o tamanho é conhecido na escolha). O resto do envio segue.
2. **A notificação "Seu chat entrou em outro computador: …".** Hoje: o toque nela não faz nada e ela não sai. Depois:
   o toque abre o app na aba Chat e a notificação sai, como as de mensagem.
3. **O toque num arquivo do chat que falha sem um texto de erro.** Hoje: nada aparece. Depois: aparece "Não deu para
   abrir o arquivo. Tente de novo." (texto novo, para a aprovação do responsável; segue o "Não deu para salvar o
   arquivo. Tente de novo." que já existe).
4. **A seção "PARA A LOCALIZAÇÃO" logo depois do `Continuar` da explicação.** Hoje: ela pode sumir por um instante e só
   volta quando o app volta à frente. Depois: ela aparece e fica.
5. **O Editar para outro ramal.** Hoje: um aviso de localização da faixa pode aparecer por menos de um segundo, antes
   de o app saber se a pessoa nova manda a localização. Depois: nenhum aviso de localização aparece antes disso.

Os pontos 4 e 5 importam para a loja: a Google exige que a explicação venha antes de qualquer pedido da localização.

**E uma falha de ligação achada nos diagnósticos de 03/12** (decisão 4):

6. **A oferta com texto em tempo real.** A PJSIP põe na oferta de cada ligação uma linha de texto em tempo real
   (`m=text`), que o app não usa. Uma central local recusa a ligação inteira por causa dela: as ligações feitas recebem
   `406`, e as recebidas funcionam. O conserto tira essa linha em todos os lugares do motor que montam uma ligação (seis,
   no levantamento de 03/12), com um teste que confere que nenhuma oferta leva `m=text`. Se a causa da recusa for outra,
   o conserto não atrapalha nada, porque nenhuma central da Starsonic usa o texto em tempo real. O motor é o mesmo do
   Windows, que recebe o conserto na versão seguinte dele.

O registro que não volta depois de um `403` numa renovação fica para uma mudança separada (decisão 4): ele pede uma
espera entre as tentativas que não faça o servidor bloquear o endereço do cliente, e um texto novo para o aviso.

### 5.3 A política de privacidade dentro do app

- **A Play exige** o link da política no Play Console e também dentro do app.
- **Na tela Sobre, nas duas versões,** uma linha "Política de privacidade", no mesmo formato das linhas "Site" e
  "Código-fonte", que abre a página no navegador.
- **O endereço:** `https://starsonic.com.br/politica-de-privacidade-app`, uma página nova do site (decisão 3). A
  política de hoje do site (`/politica-de-privacidade`) cobre só o site e fica como está. Quem cuida do site cria a
  página nesse endereço, com o texto do pacote (seção 5.5); se o site usar outro endereço, ele muda numa linha do app.

### 5.4 O build, as conferências e a publicação (GitHub)

- **O `android.yml`:**
  - os testes da JVM rodam nos dois sabores. Os testes da atualização ficam só no `link`;
  - os testes do emulador rodam no `link`, como hoje, e uma parte curta roda no `loja`: o app abre, entra no ramal, a
    tela Sobre mostra a política e nenhum aviso de versão nova aparece;
  - o job do build de publicação monta o APK do `link` (como hoje) e o AAB do `loja`, os dois com a chave de verdade
    nos builds da `main` e das tags, e confere os dois.
- **A conferência do AAB** (a mesma régua do `check_apk.py`):
  - a versão e o `versionCode`;
  - as permissões, exatamente as do APK do link menos a `REQUEST_INSTALL_PACKAGES`;
  - nenhuma peça da atualização: sem o `UpdateStatusReceiver` no manifesto e sem as classes de `update/` no código;
  - as três ABIs, com as bibliotecas alinhadas a 16 KB;
  - nenhum "MicroSIP";
  - a assinatura com a chave de verdade (o SHA-256 de `build/android/signing-cert.sha256`).
- **O AAB leva os símbolos** que deixam o Play Console mostrar as falhas do app com os nomes das funções: o mapa do R8
  (o AGP já o põe) e a tabela de símbolos das bibliotecas nativas.
- **O `android-release`:**
  - o release da versão ganha o `StarsonicPhone-android-<versão>.aab`, nas `-rc` e nas estáveis. Os canais continuam
    só com o APK e o `versao-android.json`;
  - uma versão estável vai para o `canal-android` e também para o `canal-teste-android`, em cada um só se for mais nova
    que a de lá (a regra do `versionCode` de hoje);
  - o resto fica como está: `--latest=false`, a conferência do "latest" do Windows e as notas obrigatórias da estável
    (`notas/android-v0.3.0.txt`).
- **O código-fonte completo** do release vale para as duas versões: ele é o repositório inteiro.

### 5.5 Os textos e os materiais da loja

Ficam fora do repositório, num documento interno para o comercial, porque são do Play Console e não do app:

- **A página da loja:** o nome (Starsonic Phone), a descrição curta (até 80 caracteres), a descrição completa, o texto
  "O que há de novo" da 0.3.0 e a categoria (Comunicação).
- **As respostas dos formulários de "Conteúdo do app",** conferidas contra o código desta versão:
  - Acesso ao app: o roteiro do revisor, com os campos do ramal de teste em branco, para o responsável preencher no
    Play Console;
  - Anúncios, Classificação do conteúdo e Público-alvo;
  - a Segurança dos dados: o áudio das ligações, o ramal e o nome da conta, a localização no expediente, as mensagens,
    as fotos e os arquivos do chat, e o diagnóstico; os contatos do celular e a lista da empresa entram como lidos no
    celular, sem sair dele (a lista vem do servidor e nada dela é enviado);
  - os serviços em primeiro plano (ligação, microfone, uso especial e localização), a tela cheia e a localização em
    segundo plano, cada um com o texto e o roteiro do vídeo (até 30 segundos);
  - a justificativa da exceção da economia de bateria, se o revisor perguntar (seção 10, risco 3).
- **A política de privacidade do app,** em português, para quem cuida do site publicar. Ela junta as notas de
  privacidade do repositório (`docs/privacidade-android-*.md`) e diz quem é a Starsonic, o contato de privacidade, o que
  o app trata, por quê, onde fica, por quanto tempo e com quem.
- **Os materiais:** o ícone de 512 × 512 (do ícone do app) e a imagem de destaque de 1024 × 500, na marca da
  Starsonic. As fotos da tela ficam com o comercial, como diz o guia, com a empresa de teste.
- **No repositório,** as notas de privacidade ganham o resumo da Segurança dos dados da 0.3.0, com a lista da empresa
  (o ponto que ficou da agenda).

### 5.6 A chave na loja (os passos do responsável)

- Hoje não há conta nem app no Play Console: o passo 1 do guia ainda vai começar, então nenhuma chave foi gerada pela
  Google para este app.
- Na primeira versão, antes de qualquer envio (também o do teste interno), o responsável abre "Assinatura de apps" no
  Play Console e troca a chave gerada pela Google pela chave de hoje, com a ferramenta da Google que cifra a chave no
  computador dele (a PEPK). A Google só deixa trocar a chave antes da primeira versão aberta ao público; fazer antes do
  primeiro envio tira a dúvida.
- A chave sai só do computador do responsável para o Play Console. Ela nunca passa pelo repositório nem por este
  trabalho.
- A chave de envio é a mesma (seção 3). Se o Play Console recusar, o caminho é a chave de envio separada, com dois
  segredos novos no repositório, com o OK do responsável.

## 6. Privacidade e segurança

- **A chave:** fica como hoje: dois segredos do GitHub, decodificada só nos builds da `main` e das tags `android-v*`,
  e apagada depois do build. O AAB, como o APK, leva só o certificado público.
- **O app da loja** não fala com o GitHub. Ele fala só com a central (as ligações) e com o servidor do chat da
  Starsonic, como hoje.
- **O ramal de teste do revisor do Google** só vai no formulário "Acesso ao app" do Play Console, preenchido pelo
  responsável. Nunca no repositório, num documento ou num log.
- **A política de privacidade** é uma página pública do site; o app só leva o endereço dela.

## 7. Os testes

- **JVM:** a suíte comum nos dois sabores; a da atualização só no `link`; os testes novos dos consertos 1 a 5 e da
  linha da política na tela Sobre.
- **Motor:** o teste do conserto 6 entra nos testes do motor que o CI já roda (o motor contra o registrador falso):
  nenhuma oferta, ao ligar, ao atender ou ao tirar da espera, leva `m=text`.
- **Emulador:** a suíte inteira no `link`; a parte curta no `loja` (seção 5.4).
- **Os scripts:** testes da conferência do AAB (`tests/python`), também com um AAB que tem a permissão de instalar, um
  receptor da atualização ou outra chave, que a conferência tem de recusar.
- **O roteiro manual** (`docs/teste-manual-android.md`) ganha uma seção:
  - instalar pelo teste interno da loja e conferir que não aparece aviso de versão nova;
  - instalar pela loja por cima do app do link, sem perder a conta, os Recentes e a ligação ao chat;
  - um celular com a `0.3.0-rc.1` recebe a 0.3.0 pelo canal de teste e, depois, procura no estável;
  - os seis consertos, com uma ligação feita para uma central local que recusava o texto em tempo real;
  - a linha "Política de privacidade" abre a página.

## 8. A entrega

- **Primeiro a `0.3.0-rc.1`:** o canal de teste e o teste interno da loja, com o AAB dela. O AAB de uma `-rc` também
  vale para o teste interno: o `versionCode` de uma `-rc` é menor que o da final, então a final pode ser enviada
  depois.
- **Depois a 0.3.0:** o canal estável, o canal de teste e a produção da loja.
- **Um AAB enviado à loja não pode ser trocado por outro com o mesmo `versionCode`.** Se uma `-rc` enviada ao teste
  interno precisar de correção, a correção sai como a `-rc` seguinte.
- **As notas:** `notas/android-v0.3.0-rc.1.txt` e `notas/android-v0.3.0.txt` (textos para a aprovação do
  responsável).
- **Os documentos:** o README (seção Android: as duas versões, o AAB no release e a chave na loja), o roteiro manual e
  as notas de privacidade.
- **A publicação é do responsável,** como sempre: o `android-release`, o Play Console e a página do site.

## 9. O que fica para quem constrói

- Os nomes da dimensão, da interface e dos arquivos, e como os sabores separam as fontes e os manifestos.
- Como a conferência do AAB lê o manifesto e as bibliotecas (por exemplo, pelo `bundletool`, com a versão e o SHA-256
  fixos).
- Como a parte curta do emulador roda no `loja` sem atrasar muito o CI.
- Onde cada conserto da seção 5.2 entra no código, com o teste que mostra o defeito antes.

## 10. Riscos

1. **A Google recusar a localização em segundo plano.** É o formulário mais arriscado. O caminho de reserva está no
   guia: a localização liga quando o motorista abre o app no começo do expediente.
2. **A Google recusar o serviço em primeiro plano de "uso especial"** (manter o ramal registrado). A regra da Google
   aceita esse tipo "em cenários limitados", e todo serviço em primeiro plano passa por revisão. Se vier a recusa, o
   caminho é o aviso de ligação pelo Google (o push, a 0.4 do mapa); enquanto isso, o app do link continua.
3. **A exceção da economia de bateria** (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`). A regra do Android aceita a exceção
   para "apps de VoIP de empresa" que não podem usar o aviso do Google, que é o caso até a 0.4. O texto da
   justificativa fica no pacote.
4. **O Play Console não aceitar a mesma chave como chave de envio.** O caminho é a chave de envio separada (seção 5.6).
5. **A página da política não estar no ar** quando o app for enviado. Sem ela, o Play Console não deixa enviar, e o
   link do app não abre. A página tem de estar publicada antes do passo 4 do guia.

## 11. As decisões que eu tomei, para o responsável conferir

1. As duas versões são sabores do Gradle, `link` e `loja`, com o mesmo `applicationId`, a mesma versão e a mesma chave.
   Se estiver errada: outro nome nos arquivos.
2. A versão estável vai também para o canal de teste. Se estiver errada: os celulares de teste ficam na `-rc` até
   alguém instalar a 0.3.0 à mão.
3. A chave de hoje é também a chave de envio. Se estiver errada: uma chave nova e dois segredos.
4. O AAB vai no release público do GitHub, como o APK. Ele não tem nada que o APK não tenha.
5. O envio à loja é à mão. Se estiver errada: um envio automático pede uma conta de serviço do Google e um segredo.
6. O pacote de instalação recebido no chat continua só com o "Salvar" também na versão da loja.
7. O diagnóstico diz se o app é da loja ou do link.
8. O AAB leva os símbolos das falhas (o mapa do R8 e a tabela das bibliotecas nativas).
9. A lista da empresa não entra como dado coletado na Segurança dos dados: ela vem do servidor e não sai do celular. Ela
   entra na política de privacidade.
10. No conserto 1, o anexo grande demais sai da conversa com o aviso, em vez de ficar "Não enviada" com o motivo.
    Se estiver errada: a bolha fica, com outro texto.
11. No conserto 6, nenhuma oferta leva o texto em tempo real: nem a primeira (ligar e atender) nem as seguintes
    (pôr e tirar da espera, a consulta e a sala de vídeo do Windows). Se estiver errada: nenhuma, porque o app não usa
    o texto em tempo real.
