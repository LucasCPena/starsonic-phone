# Teste manual do Starsonic Phone (iPhone)

Faça este roteiro no iPhone de verdade antes de cada versão de teste do app do iPhone, com o build que vai ser testado. Este roteiro cobre a base do app (etapa 2, parte 2, plano 1: o Entrar, o registro, a rede e a página). As ligações (o plano 2) e o resto das telas (o plano 3) ganham as seções delas quando ficarem prontas. Use pelo menos dois iPhones, se houver: um com o iOS 16 (do iPhone 8 em diante) e um com o iOS mais novo. Tenha dois ramais de teste: um num servidor por UDP e outro num servidor por TCP. Ramais e senhas de teste ficam fora do repositório.

Marque cada linha nas colunas I1 e I2 (um iPhone em cada). Se algo não sair como o esperado, anote a versão, o iPhone, o passo e o que apareceu (de preferência com um print da tela) e guarde o diagnóstico (seção 4).

Versão testada: `__________`  Data: `__________`  Quem testou: `__________`

I1 (modelo, iOS): `__________`  I2: `__________`

## 0. Como preparar o Mac

O app é instalado no iPhone pelo Xcode, num Mac com o macOS Sequoia (o Mac da Starsonic). Uma vez por Mac:

1. Instale o Xcode 26.3, da página de downloads da Apple para desenvolvedores (developer.apple.com/download/all, com o Apple ID). É o mais novo que roda no macOS Sequoia, e é o mesmo do `build/deps.lock`.
2. No Terminal, na pasta do repositório: `bash build/ios/build-deps.sh work/ios-deps ios/Dependencias`. Ele baixa e confere as ferramentas (o CMake, o XcodeGen e o Node) e monta as bibliotecas das ligações. Leva uns 20 minutos; de novo, só quando o `build/deps.lock` mudar.
3. `bash build/ios/gerar-projeto.sh` (de novo a cada atualização do repositório).
4. Abra o `ios/StarsonicPhone.xcodeproj` no Xcode, com o esquema `StarsonicPhone`.
5. Crie o `ios/Config/Local.xcconfig` (ele fica fora do Git) com o time da conta da Apple, que o Xcode mostra em Settings → Accounts:
   ```
   DEVELOPMENT_TEAM = <o time>
   ```
   **Atenção:** com o Apple ID grátis (o "Personal Team"), ponha também `PRODUCT_BUNDLE_IDENTIFIER = br.com.starsonic.phone.teste`. O identificador de um app é único entre todas as contas da Apple: instalado com o Apple ID grátis, o `br.com.starsonic.phone` ficaria preso a ele, e a conta paga da Starsonic não conseguiria cadastrá-lo.
6. Ligue o iPhone no Mac pelo cabo, escolha-o como destino no Xcode e rode (o botão ▶). Na primeira vez, no iPhone: Ajustes → Geral → VPN e Gerenciamento de Dispositivos → o desenvolvedor → Confiar. No iOS 16 ou mais novo, ligue também o Modo de Desenvolvedor (Ajustes → Privacidade e Segurança), quando o iPhone pedir.

**Dica:** com o Apple ID grátis, o app instalado vence em 7 dias. Depois disso, ele não abre: rode pelo Xcode de novo.

## 1. Instalação e abertura

| # | Passo | Resultado esperado | I1 | I2 |
|---|-------|--------------------|----|----|
| 1.1 | Procure o app na tela de início. | Ícone azul com o fone branco e o anel ciano, com "Starsonic" embaixo. | ☐ | ☐ |
| 1.2 | Abra o app. | A abertura azul-escura com o símbolo da Starsonic no meio, e depois a tela Entrar, sem piscar branco entre as duas. O cabeçalho diz "Ramal no iPhone". | ☐ | ☐ |
| 1.3 | Gire o iPhone com a tela Entrar aberta. | A tela fica em pé. | ☐ | ☐ |
| 1.4 | Olhe o alto e o pé da tela Entrar (num iPhone com entalhe ou com a ilha, e num com o botão de início). | Nada fica embaixo do relógio, do entalhe ou da barra de voltar ao início; a barra de status tem o texto claro sobre o fundo escuro. | ☐ | ☐ |
| 1.5 | Toque em "Precisa de ajuda? (11) 5060-3000". | O iPhone pergunta se quer ligar para o número do suporte (o discador). Cancele. | ☐ | ☐ |

## 2. Entrar e Sair

| # | Passo | Resultado esperado | I1 | I2 |
|---|-------|--------------------|----|----|
| 2.1 | Ramal certo com a senha errada. | "Ramal ou senha incorretos." e a tela continua aberta. | ☐ | ☐ |
| 2.2 | Entre com o ramal do servidor por UDP (Protocolo UDP). | A tela principal, com "Conectado · <servidor>" no cartão da conta. | ☐ | ☐ |
| 2.3 | No PABX (ou com o fornecedor), confira o User-Agent do registro. | `Starsonic Phone iOS/1.0.0`, e o servidor aceita o registro. | ☐ | ☐ |
| 2.4 | Feche o app de vez (deslize para cima na lista de apps abertos) e abra de novo. | A tela principal volta e registra sozinha ("Conectado"), sem pedir a senha. | ☐ | ☐ |
| 2.5 | Menu → Sair; na pergunta "Sair da conta?", confirme. | A tela Entrar. | ☐ | ☐ |
| 2.6 | Entre com o ramal do servidor por TCP (Protocolo TCP), e repita o 2.4. | "Conectado · <servidor TCP>", também depois de abrir de novo. | ☐ | ☐ |

**Atenção:** neste build, o app registra, mas ainda não faz nem recebe ligações (elas vêm no plano 2). Uma ligação para o ramal não toca no iPhone.

## 3. A rede

Faça com o app na frente e o ramal conectado.

| # | Passo | Resultado esperado | I1 | I2 |
|---|-------|--------------------|----|----|
| 3.1 | Desligue o Wi-Fi (o iPhone passa para o 4G ou o 5G). Depois, ligue o Wi-Fi de novo. | Nas duas trocas, a conta volta a "Conectado" em poucos segundos, sem pedir nada. | ☐ | ☐ |
| 3.2 | Ligue o modo avião. | "Sem internet · tentando de novo". | ☐ | ☐ |
| 3.3 | Desligue o modo avião. | Volta a "Conectado" em poucos segundos. | ☐ | ☐ |
| 3.4 | Se houver uma rede só IPv6 (ou o compartilhamento de internet de um Mac com o NAT64 ligado), entre nela (spec 15.10, itens 1 a 3). | O registro volta, e a conta fica em "Conectado". | ☐ | ☐ |

## 4. O diagnóstico

O diagnóstico fica na pasta do app. Para pegá-lo pelo Mac: no Xcode, Window → Devices and Simulators → o iPhone → o Starsonic Phone em "Installed Apps" → o botão de engrenagem → Download Container. No pacote baixado (botão direito → Mostrar Conteúdo do Pacote), o arquivo fica em `AppData/Library/Application Support/Starsonic/diagnostico.log`.

| # | Passo | Resultado esperado | I1 | I2 |
|---|-------|--------------------|----|----|
| 4.1 | Procure a linha da pasta de dados. | `dados: protecao NSFileProtectionCompleteUntilFirstUserAuthentication`. | ☐ | ☐ |
| 4.2 | Procure o User-Agent. | `Starsonic Phone iOS/1.0.0`. | ☐ | ☐ |
| 4.3 | Procure a senha do ramal de teste (Buscar, no editor de texto), também no `contas.json` da mesma pasta. | A senha não aparece em nenhum dos dois. | ☐ | ☐ |

## 5. A página

| # | Passo | Resultado esperado | I1 | I2 |
|---|-------|--------------------|----|----|
| 5.1 | Deixe o app em segundo plano por muito tempo (ou abra vários apps pesados, como a Câmera gravando vídeo e jogos), e volte ao app. | O logo aparece e depois a tela, sem tela branca. A conta continua (ou volta a) "Conectado". | ☐ | ☐ |
| 5.2 | No build Debug, com o iPhone no cabo: no Safari do Mac, Desenvolver → o iPhone → a página do Starsonic. | O Safari inspeciona a página (o console e os elementos). | ☐ | ☐ |

## 6. Os itens da spec 16.5 que já valem

A agenda fica para o plano 3.

| # | Passo | Resultado esperado | I1 | I2 |
|---|-------|--------------------|----|----|
| 6.1 | No iOS 16.0 a 16.3, toque bem na borda dos botões e dos campos da tela Entrar e da tela principal (as áreas de 44 px). | Cada toque na borda pega o botão ou o campo certo. | ☐ | ☐ |
| 6.2 | Toque num botão e tire o dedo (o Entrar, o Protocolo, os itens do Menu). | Nenhum botão fica com a cor de "passando por cima" depois do toque (o `:hover` preso). | ☐ | ☐ |
| 6.3 | Menu → Sobre → "Avisos de licença". | O texto das licenças do iPhone abre inteiro e rola até o fim. | ☐ | ☐ |
