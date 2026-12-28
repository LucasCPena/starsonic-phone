# A base do app do iPhone (etapa 2, parte 2, plano 1) — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** o app do iPhone existe e abre no simulador: as bibliotecas das ligações montadas para o iPhone, o núcleo compilado para ele, o projeto do Xcode, o hospedeiro em Swift com o WKWebView e a ponte, o Entrar que registra o ramal com a senha guardada pelo Keychain, a rede que muda, e o workflow `ios` que compila e testa tudo num Mac do GitHub.

**Architecture:** a parte 2 da etapa 2 (o app em Swift) vem em três planos. Este é o primeiro: a base. O segundo liga as ligações (o CallKit, a sessão de áudio, o `audiounit`, a proximidade, os bipes e o aviso da perdida). O terceiro liga o resto das telas (a agenda, o chat, a localização e o Enviar diagnóstico). O push é a etapa 3. Aqui:
- As bibliotecas em C (a libre, o baresip com os módulos, a libg722 e o Opus) viram um XCFramework, montado pelo `build/ios/build-deps.sh`.
- O que dá para escrever em C++ portátil fica em `starsonic/iphone/` e passa por testes no Linux, contra o registrador falso: o disco, o diagnóstico, o motor numa thread própria e o app inteiro (o `IPhoneApp`).
- O Xcode compila esse C++ junto com o núcleo de sempre. Um embrulho em Objective-C++ (o `SSCore`) leva o `IPhoneApp` ao Swift.
- O Swift fica fino: o ciclo de vida por cenas, o WKWebView com o endereço `starsonic-app://app`, a ponte com a forma do `window.chrome.webview`, o cifrador com a chave no Keychain, a pasta de dados e o monitor de rede.

**Tech Stack:** Swift 5 no Xcode 26.3 (UIKit com cenas, WebKit, Network, CryptoKit e Security), Objective-C++ e C++17, XcodeGen 2.49.1, CMake 4.5.2 e Node 22.24.0 no Mac. No Linux: doctest e o registrador falso (`tests/smoke/fake_registrar.py`). No GitHub: o `macos-26` com o Xcode 26.3.

**Spec:** `docs/superpowers/specs/2026-10-29-starsonic-phone-iphone-design.md`, seções 4.2, 6.1, 6.2, 6.4, 8, 9.1 a 9.4, 11.2, 14, 15.2, 15.10 e 16.4. Com as mudanças da `docs/superpowers/specs/2026-12-21-iphone-telas-novas-design.md` (seções 9 e 10). O contrato da interface é o `docs/ponte-windows.md` ("O modo iPhone (etapa 2)" e as seções seguintes). Os modelos no repositório:
- o hospedeiro do Windows: `windows/app/src/main.cpp` (a ordem da abertura e do fechamento), `EngineHost.{h,cpp}` (o motor numa thread própria) e `DiagLog.{h,cpp}` (o diagnóstico);
- os scripts: `build/baresip/build-linux.sh` (a libre, o baresip e a libg722) e `build/android/build-deps.sh` (as anotações e as conferências);
- os testes do motor: `tests/phone/registrar_fixture.h` (o registrador falso como processo) e `tests/phone/CMakeLists.txt` (o link do baresip).

**Fora deste plano:**
- **As ligações (plano 2):** o CallKit, a `AVAudioSession`, o `audiounit` carregado pelo motor, o microfone e o pedido dele, a proximidade, a escolha de áudio, o `keyTone`, o `endBeep`, o aviso da perdida e o `OpenRecents`. Até lá, o app registra, mas não faz nem recebe ligações.
- **O resto das telas (plano 3):** a agenda (o `SetAgenda`), os avisos e os arquivos do chat, a localização (o `chatRequest`, o GPS e a vigia), o Enviar diagnóstico e os Ajustes do app.
- **O push (etapa 3)** e a publicação (etapa 4).
- **A instalação num iPhone de verdade:** depende do Mac do responsável ligado a esta conversa. O roteiro fica pronto no `docs/teste-manual-ios.md` (Task 8).
- **O Windows e o Android:** nenhum arquivo deles muda. Só os filtros de caminho dos workflows `build` e `android`.

## Global Constraints

- **O iPhone:** "iPhone com iOS 16 ou mais novo (do iPhone 8 em diante). Só iPhone e só português." (spec 4.2). O alvo é o `16.0`, e a família é só o iPhone (`TARGETED_DEVICE_FAMILY = 1`).
- **A identificação:** "o User-Agent `Starsonic Phone iOS/<versão>` e o Bundle ID `br.com.starsonic.phone`" (spec 4.2). A versão de agora é `1.0.0` (build `1`).
- **O nome:** "Starsonic" embaixo do ícone (o `launcher_name` do Android) e "Starsonic Phone" no resto (o `app_name`).
- **A tela:** "o app fica só em pé (retrato)" (16.4).
- **O ciclo de vida:** "ele usa o ciclo de vida por cenas (o `UIScene`), que o SDK do iOS 27 exige" (telas novas, 10).
- **A interface:** "a `windows/ui` (TypeScript e Preact), sem cópia separada, mostrada num WKWebView" (spec 6.1). Ela não muda neste plano:
  - **A ponte:** "o hospedeiro injeta um objeto com a mesma forma do `window.chrome.webview` do WebView2 (o `postMessage` e o evento `message`). Assim, o `bridge.ts` não muda." (spec 6.1).
  - **A origem:** a página vem de `starsonic-app://app`, a origem que o servidor do chat 0.6.0 já aceita.
  - **A abertura:** o WKWebView "fica escondido, com o logo por cima, até a interface ficar pronta (o `body[data-pronto]`)" (16.4).
- **Os dados no iPhone (spec 6.4):**
  - "Arquivos do núcleo (contas, Recentes, configurações): na pasta Application Support do app, com a proteção de arquivo 'até o primeiro desbloqueio'."
  - "Senha: fica cifrada pelo `Cipher` do núcleo, com a chave guardada no Keychain. A chave abre depois do primeiro desbloqueio, só neste aparelho, e não passa para outro iPhone por backup."
  - "Diagnóstico: o log do núcleo, sem senhas e sem contatos (`LogRedaction`), num arquivo da pasta do app." Ele tem o formato do Windows: a data e a hora com milissegundos, e o arquivo passa a `.1` depois de 1 MB.
- **As bibliotecas (spec 6.1, 6.2 e 15.4):**
  - a libre, o baresip e a libg722 nos commits da chave `baresip` do `build/deps.lock`, os mesmos do motor testado no Linux;
  - os módulos `g711`, `libg722`, `opus`, `srtp`, `stun` e `mixminus`, mais o `audiounit` só no iPhone;
  - "Fora: o módulo `g722` (usa a spandsp, sob LGPL)";
  - o XCFramework tem "o aparelho (arm64) e o simulador (arm64 e x86_64)". O Mac do responsável é Intel, e o simulador dele é x86_64.
- **O GitHub (spec 9.3):** o workflow `ios` roda "num Mac do GitHub (grátis enquanto o repositório for público)". Ele "não assina nada e não usa segredos". No simulador, o Xcode assina só para rodar ali (a assinatura `-`, sem conta e sem certificado), o que o Keychain do simulador pede.
- **A assinatura e os segredos (spec 9.4 e as regras do projeto):**
  - a assinatura é "só no Mac da Starsonic, nunca no GitHub", e "nada disso entra no repositório";
  - o repositório é público: nenhuma senha (administrador ou ramal) entra em código, teste ou documento;
  - o ramal dos testes é o do registrador falso, com uma senha sorteada a cada execução.
- **A marca:** nada de "MicroSIP" visível no app (o `build/check_branding.py` confere o binário e a pasta `ui`). As cores são as da Starsonic: o fundo da abertura é o `#070B18` (o `starsonic_navy_950` da abertura do Android), e o ícone é o desenho do ícone do Android, sobre o azul `#383881`.
- **A rede (as regras do projeto):** "O app não pode ficar offline só porque o Windows indica 'sem internet'". E "uma falha só de DNS não pode derrubar um registro ativo".
  - No iPhone, só o caminho `unsatisfied` do `NWPathMonitor` é "sem rede" (o `NoNetwork`).
  - O `requiresConnection` conta como rede.
  - O `NoDns` nunca é mandado.
  - O hospedeiro chama o `HandleIpChange` "a cada troca de caminho" (15.2).
- **O motor não muda neste plano.** O `audiounit` entra no XCFramework, e o plano 2 o carrega junto com a sessão de áudio. A regra do NS500 e do Starcloud fica atendida porque nada do registro e das ligações muda.
- **O C++:**
  - os literais são ASCII (`build/check_source_text.py`): sem acento dentro de aspas, como no resto do núcleo; os comentários podem ter acento;
  - o código novo de `starsonic/iphone/` nunca entra no Windows nem no Android, que só pegam `starsonic/core`, `desktop` e `phone/*.cpp`.
- **Os nomes:** os tipos e os testes ficam em inglês, como no resto do repositório; os comentários, os textos e as linhas do diagnóstico, em português.
- **Os arquivos entregues** (as capturas) têm nomes sem espaço e sem acento.
- **A branch:** `iphone-base-do-app`, saída do `main` em `4a2f634`. Nada vai ao `main` sem a palavra do responsável, e não há force push.

## As escolhas deste plano

Cada uma tem o custo se estiver errada.

1. **A parte 2 vem em três planos** (a base, as ligações e o resto das telas), e não num só como a spec 14 diz. Cada plano termina com o app testado no simulador.
   - Custo se errado: nenhum. Muda só a ordem do trabalho.
2. **O projeto do Xcode sai de um arquivo de texto** (`ios/project.yml`), gerado pelo XcodeGen. O `.xcodeproj` gerado não vai ao repositório.
   - Por quê: um `.xcodeproj` escrito à mão, sem um Mac aqui, quebraria a cada mudança. O texto se revisa como o resto do código.
   - Custo se errado: uma ferramenta a mais no Mac. O script a baixa sozinho.
3. **As ferramentas do Mac são baixadas e conferidas pelo script** (`build/ios/ferramentas.sh`): o CMake 4.5.2, o XcodeGen 2.49.1 e o Node 22.24.0, nas versões e nos SHA-256 do `build/deps.lock`. No Mac do responsável basta o Xcode 26.3.
   - Custo se errado: uns 140 MB baixados uma vez por Mac.
4. **A cifra do SRTP é a da própria Apple** (a libre com o CommonCrypto, sem o OpenSSL).
   - O que vale: o SRTP `AES_CM_128_HMAC_SHA1_80` e `_32` funciona igual ao do Linux.
   - O que muda: as suítes `AEAD_AES_*_GCM` não. Numa oferta com o GCM primeiro, o módulo `srtp` pula para a linha seguinte (o `sdp_attr_handler` do baresip 4.12). Uma oferta só com o GCM fica sem SRTP, o que o `srtp=opcional` do perfil aceita.
   - Por quê: a spec não lista o OpenSSL, o build fica menor e a cifra fica a do sistema, o que simplifica a resposta sobre criptografia da App Store (spec 12).
   - Custo se errado: o OpenSSL entra depois, num script a mais, se uma central só oferecer o GCM.
5. **Um XCFramework só** (`StarsonicDeps.xcframework`, com as quatro bibliotecas num `.a` por fatia) e os cabeçalhos numa pasta ao lado (`ios/Dependencias/include`).
   - Custo se errado: nenhum. Os cabeçalhos são os mesmos nas três fatias.
6. **O C++ do iPhone fica em `starsonic/iphone/`, testado no Linux:** o `PosixFiles`, o `DiagFile`, o `EngineRunner` e o `IPhoneApp`, com o registro de verdade contra o registrador falso, em segundos. O Swift só embrulha. O ciclo no GitHub leva uns 15 minutos, e o do Linux, um.
   - Custo se errado: uma camada a mais entre o Swift e o `DesktopApp`.
7. **O caminho da rede:**
   - O hospedeiro só diz ao `IPhoneApp` se o caminho serve.
   - O `IPhoneApp` decide o resto: compara os endereços locais (o `getifaddrs`) com os da última vez e chama o `HandleIpChange` quando eles mudam ou quando o caminho volta.
   - Um aviso do `NWPathMonitor` sem mudança de endereço não refaz os transportes. Isso importa durante uma ligação.
   - Custo se errado: um Wi-Fi novo com o mesmo endereço do anterior não refaz os transportes. A renovação seguinte do registro o pega.
8. **A chave do cifrador:**
   - É uma chave AES de 256 bits do CryptoKit (o `AES.GCM`), guardada no Keychain com `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`.
   - Ela só nasce quando o Keychain diz que não há chave (`errSecItemNotFound`). Qualquer outro erro (o iPhone ainda trancado, por exemplo) devolve "não deu" e não cria outra: uma chave nova deixaria as senhas guardadas ilegíveis para sempre.
   - O texto cifrado é o base64 do `combined` (o nonce de 12 bytes, o texto e a marca de 16 bytes).
   - Custo se errado: com o Keychain trancado, o app pede a senha de novo. Ela não se perde.
9. **O GitHub usa o Xcode 26.3,** o mesmo do Mac do responsável (o mais novo que roda no Sequoia), e o primeiro simulador de iPhone que esse Xcode aceita.
   - Se a imagem `macos-26` não tiver simulador para o 26.3, os testes rodam com o Xcode padrão da imagem, com um aviso no resumo do run. O build continua no 26.3.
   - As bibliotecas ficam num cache.
   - Um segundo job compila o app para o simulador x86_64, o do Mac Intel, sem rodar os testes.
   - Custo se errado: o dia em que a imagem tirar o 26.3, o workflow falha com a lista dos Xcode que existem, e o `deps.lock` muda.
10. **Nos testes do Xcode, o app não sobe o núcleo.** Os testes rodam dentro do app, e o laço da libre é um por processo. Por isso, com o XCTest, o app só mostra o logo, e cada teste sobe e desce o núcleo dele.
    - Custo se errado: nenhum para quem usa.
11. **A abertura e o ícone repetem o Android:** a abertura é o símbolo sobre o `#070B18`, como a do Android 12. O ícone é o do ícone adaptável: o símbolo a 66% sobre o `#383881`, em 1024×1024 sem transparência. As duas imagens saem do `branding/fontes/gerar_marca.py`.
    - Custo se errado: duas imagens geradas de novo.
12. **O núcleo é do app, e a página é da cena.** O `AppDelegate` cria o núcleo uma vez. Cada cena que conecta ganha um `WebViewController` novo, que pede o estado com o `ready`.
    - Custo se errado: nenhum. O iOS pode desconectar a cena em segundo plano, e ela volta sem derrubar o registro.

## Review Focus

1. **O Keychain que não abre na hora** (o iPhone ainda não desbloqueado depois de ligar, ou um erro de leitura): o cifrador devolve "não deu" e nunca cria uma chave nova. Depois do desbloqueio, a senha guardada volta a abrir.
2. **A rede que cai e volta com o mesmo endereço** (o modo avião ligado e desligado, ou o Wi-Fi que pisca), e o caminho `requiresConnection` (uma VPN sob demanda): a conta registra de novo e não fica em "Sem internet". O `requiresConnection` nunca é "sem rede".
3. **A página que o iOS mata em segundo plano** (o processo da página morre): o logo volta por cima, a página recarrega, e o `ready` dela recebe o estado inteiro. Nada de tela branca.
4. **Um endereço que tenta sair da pasta da interface** (`..` ou `%2e%2e`), outro host ou um arquivo que não existe: 404. O app nunca serve o `Info.plist`, o `perfil.ini` ou outro arquivo do pacote.
5. **O app aberto de novo com a conta gravada:** registra sem pedir a senha. A senha nunca fica legível no `contas.json` nem no `diagnostico.log`.

## Como rodar

- **No Linux (as Tasks 2 a 4):**
  - uma vez: `bash build/baresip/build-linux.sh work/baresip-src baresip-linux`, na raiz do repositório (as duas pastas ficam fora do Git). Pede o `libopus-dev`, já instalado aqui. Neste ambiente o prefixo já está montado (28/12).
  - os testes:
    `cmake -S tests/iphone -B build-iphone-tests -DBARESIP_PREFIX="$PWD/baresip-linux" && cmake --build build-iphone-tests -j 2 && build-iphone-tests/iphone_tests`
  - os do núcleo, que não podem quebrar:
    `cmake --build build-desktop-tests -j 2 && build-desktop-tests/desktop_tests`
- **Os scripts em Python:** `python3 -m unittest discover -s tests/python -p 'test_*_ios.py' -v`
- **No Mac** (o do GitHub, ou o do responsável quando estiver ligado a esta conversa):
  1. `bash build/ios/build-deps.sh work/ios-deps ios/Dependencias` (uma vez por versão do `deps.lock`);
  2. `bash build/ios/testar.sh` (gera o projeto, sobe o registrador falso e roda o XCTest no simulador).
- **No GitHub:** depois do `git push origin iphone-base-do-app`:

  `gh run watch "$(gh run list --workflow ios.yml --branch iphone-base-do-app --limit 1 --json databaseId --jq '.[0].databaseId')" --exit-status`

  Numa falha, use `gh run view <id> --log-failed | tail -100`, e as capturas e o `.xcresult` nos artefatos do run.
- **O vermelho nas tarefas do Mac** (Tasks 5 a 7): os testes vão primeiro, com o mínimo para compilar (os tipos existem e o comportamento falta). O push deles tem de falhar no job `app`, nos testes que a tarefa diz. Depois vem a implementação, e o push seguinte passa. Com o Mac do responsável ligado, o `build/ios/testar.sh` roda nele e dispensa a espera do GitHub.

---

### Task 1: As bibliotecas do iPhone (o XCFramework) e o workflow `ios`

**Files:**
- Modify: `build/deps.lock` (a chave `ios`)
- Create: `build/ios/deps_ios.py` (lê o `deps.lock` e confere os módulos)
- Create: `build/ios/comum.sh` (as funções dos scripts do iPhone)
- Create: `build/ios/ferramentas.sh` (o CMake, o XcodeGen e o Node fixos)
- Create: `build/ios/escolher-xcode.sh` (só no GitHub)
- Create: `build/ios/build-deps.sh`
- Create: `tests/python/test_deps_ios.py`
- Create: `.github/workflows/ios.yml` (o job `bibliotecas`)
- Modify: `.github/workflows/build.yml` (o `paths-ignore`)
- Modify: `.github/workflows/android.yml` (os `paths` do push e do pull request)
- Modify: `.gitignore`
- Modify: `docs/build-notes.md` (a seção "O app do iPhone (Mac)", com as bibliotecas)

**Interfaces:**
- Produces:
  - A chave `ios` do `build/deps.lock`, logo depois da `baresip`:
    ```json
    "ios": {
      "xcode": "26.3",
      "deploymentTarget": "16.0",
      "modules": ["audiounit"],
      "opus": {"repo": "https://github.com/xiph/opus", "tag": "v1.6.1", "commit": "22244de5a79bd1d6d623c32e72bf1954b56235be"},
      "ferramentas": {
        "cmake": {"version": "4.5.2", "url": "https://github.com/Kitware/CMake/releases/download/v4.5.2/cmake-4.5.2-macos-universal.tar.gz", "sha256": "55d0cc30ab949dfa074a84cce5b90b45554ed035e032cd6470bc8dae09e86778"},
        "xcodegen": {"version": "2.49.1", "url": "https://github.com/yonaskolb/XcodeGen/releases/download/2.49.1/xcodegen.zip", "sha256": "85a9fc411a8d0c1679093b9cd56f6cc4d6b360758eb8a0819cc730e10730f63b"},
        "node": {"version": "22.24.0",
                 "arm64": {"url": "https://nodejs.org/dist/v22.24.0/node-v22.24.0-darwin-arm64.tar.gz", "sha256": "3c50870c74752340f1413be9b5005f1b1d71dbbe8e1a890a9425568614a75b5b"},
                 "x64": {"url": "https://nodejs.org/dist/v22.24.0/node-v22.24.0-darwin-x64.tar.gz", "sha256": "c31d8e8e0312aa534472f9bbc08745cc00df11ec32038a29a52c34a486478741"}}
      }
    }
    ```
    A libre, o baresip e a libg722 continuam lidos da chave `baresip`. O Opus é o mesmo commit da chave `android`.
  - `build/ios/deps_ios.py`. As funções levam o `lock` já lido (um `dict`). A linha de comando é a mesma, com o `build/deps.lock`:
    - `modulos(lock) -> list[str]`: o `baresip.modules` e depois o `ios.modules`;
    - `fontes(lock) -> list[tuple[str, str, str]]`: `(nome, repo, commit)` de `re`, `baresip`, `libg722` e `opus`, nessa ordem;
    - `conferir_modulos(texto_do_nm: str, esperados: list[str]) -> list[str]`: os problemas, em português, vazio quando confere. Um módulo é um símbolo `exports_<nome>` ou `_exports_<nome>` (o `nm` do Mac põe o sublinhado), numa linha `<endereço> <tipo> <nome>` com o tipo diferente de `U`;
    - `ferramenta(lock, nome: str, arquitetura: str | None) -> tuple[str, str]`: `(url, sha256)`. O `node` pede `arm64` ou `x64`; outro nome ou outra arquitetura levanta `KeyError`;
    - linha de comando: `valor <chave>...` (uma lista sai um item por linha), `modulos`, `fontes` (`nome repo commit` por linha), `conferir-modulos <arquivo do nm>` (código 1 com um problema por linha) e `ferramenta <nome> [arquitetura]` (`url sha256`).
  - `build/ios/comum.sh` (o `source` dos outros scripts):
    - `RAIZ` (a raiz do repositório);
    - `valor_do_lock <chave>...`;
    - `falhar <texto>`: a anotação `::error` no GitHub e a saída 1;
    - `usar_ferramentas <nome>...`: põe no `PATH` o `cmake`, o `xcodegen` e o `node` pedidos e roda o `ferramentas.sh` para o que falta.
  - `build/ios/ferramentas.sh [nome...]`: baixa em `${STARSONIC_FERRAMENTAS:-$HOME/Library/Caches/starsonic-ferramentas}/<nome>-<versão>/`, confere o SHA-256 antes de abrir, abre e marca com `.conferido`. A pasta marcada vale sem baixar de novo. O Node escolhe pela `uname -m`: `arm64` ou `x64`.
  - `build/ios/build-deps.sh WORKDIR OUT`. A saída é esta, e as Tasks 5 a 7 dependem dela:
    - `OUT/StarsonicDeps.xcframework`, com `libstarsonic-deps.a` nas fatias `ios-arm64` e `ios-arm64_x86_64-simulator`;
    - `OUT/include/re/*.h`, `OUT/include/baresip.h`, os cabeçalhos da libg722 e `OUT/include/opus/*.h`.

- [ ] **Step 1: Write the failing tests** em `tests/python/test_deps_ios.py`, no estilo do `test_deps_lock.py`: o `build/ios` vai no `sys.path`, e os textos do `nm` ficam escritos no próprio teste.

  ```python
  def test_modules_are_the_linux_ones_plus_audiounit(self):
      self.assertEqual(deps_ios.modulos(self.lock), ["g711", "libg722", "opus", "srtp", "stun", "mixminus", "audiounit"])

  def test_ios_reuses_the_commits_of_the_linux_engine(self):
      fontes = dict((nome, commit) for nome, _repo, commit in deps_ios.fontes(self.lock))
      self.assertEqual(fontes["re"], self.lock["baresip"]["re"]["commit"])
      self.assertEqual(fontes["baresip"], self.lock["baresip"]["baresip"]["commit"])
      self.assertEqual(fontes["libg722"], self.lock["baresip"]["libg722"]["commit"])
      self.assertEqual(fontes["opus"], "22244de5a79bd1d6d623c32e72bf1954b56235be")

  def test_nm_with_every_module_passes(self):
      self.assertEqual(deps_ios.conferir_modulos(NM_COMPLETO, deps_ios.modulos(self.lock)), [])

  def test_missing_module_is_named(self):        # NM_COMPLETO sem o _exports_audiounit
      self.assertEqual(deps_ios.conferir_modulos(NM_SEM_AUDIOUNIT, deps_ios.modulos(self.lock)),
                       ["falta o módulo audiounit"])

  def test_lgpl_g722_or_any_extra_module_is_refused(self):   # NM_COMPLETO com o _exports_g722
      self.assertEqual(deps_ios.conferir_modulos(NM_COM_G722, deps_ios.modulos(self.lock)),
                       ["sobra o módulo g722, que não está no build/deps.lock"])

  def test_symbols_with_and_without_the_mac_underscore(self):
      mac = "libstarsonic-deps.a(g711.c.o):\n0000000000000000 D _exports_g711\n                 U _exports_opus\n"
      linux = "0000000000000000 D exports_g711\n"
      self.assertEqual(deps_ios.conferir_modulos(mac, ["g711"]), [])     # o U (só usado) não conta
      self.assertEqual(deps_ios.conferir_modulos(linux, ["g711"]), [])
      self.assertEqual(deps_ios.conferir_modulos(mac, ["g711", "opus"]), ["falta o módulo opus"])

  def test_pinned_tools_have_url_and_sha256(self):
      self.assertEqual(deps_ios.ferramenta(self.lock, "node", "x64"),
                       ("https://nodejs.org/dist/v22.24.0/node-v22.24.0-darwin-x64.tar.gz",
                        "c31d8e8e0312aa534472f9bbc08745cc00df11ec32038a29a52c34a486478741"))
      # e o node arm64, o cmake e o xcodegen com os valores da chave ios acima

  def test_unknown_tool_or_arch_fails(self):
      with self.assertRaises(KeyError): deps_ios.ferramenta(self.lock, "ninja", None)
      with self.assertRaises(KeyError): deps_ios.ferramenta(self.lock, "node", "ppc")

  def test_ios_targets_iphone_16_and_xcode_26_3(self):
      self.assertEqual(self.lock["ios"]["deploymentTarget"], "16.0")
      self.assertEqual(self.lock["ios"]["xcode"], "26.3")
  ```

- [ ] **Step 2: Run them to make sure they fail**

  Run: `python3 -m unittest discover -s tests/python -p 'test_deps_ios.py' -v`
  Expected: FAIL (`ModuleNotFoundError: No module named 'deps_ios'`)

- [ ] **Step 3: Write the `ios` key in `build/deps.lock` and `build/ios/deps_ios.py`**, com as funções do Interfaces. O `json` vem da biblioteca padrão, e o script roda com `python3 -I`, como o `lock_value` do `build-linux.sh`.

- [ ] **Step 4: Run the tests to make sure they pass**

  Run: `python3 -m unittest discover -s tests/python -p 'test_deps_ios.py' -v && python3 -m unittest discover -s tests/python -p 'test_deps_lock.py'`
  Expected: PASS (9 testes novos; os do `deps.lock` seguem passando)

- [ ] **Step 5: Write `comum.sh`, `ferramentas.sh`, `escolher-xcode.sh` and `build-deps.sh`.** As decisões do `build-deps.sh`:
  - **As fontes:** cada uma buscada no commit fixado e conferida (a função `fetch` do `build-linux.sh`, lendo o `deps_ios.py fontes`).
  - **As fatias:** três builds separados, cada um começando do zero:
    - `iphoneos` com `arm64`;
    - `iphonesimulator` com `arm64`;
    - `iphonesimulator` com `x86_64`.

    Com as duas arquiteturas juntas, a detecção de SIMD do Opus erra.
  - **O CMake de todas as fatias:**
    - o sistema e a fatia: `-DCMAKE_SYSTEM_NAME=iOS -DCMAKE_OSX_SYSROOT=<sdk> -DCMAKE_OSX_ARCHITECTURES=<arch>`;
    - o alvo e o build: `-DCMAKE_OSX_DEPLOYMENT_TARGET=<ios.deploymentTarget> -DCMAKE_BUILD_TYPE=Release`;
    - sem o OpenSSL: `-DCMAKE_DISABLE_FIND_PACKAGE_OpenSSL=ON`;
    - o prefixo da fatia: `-DCMAKE_INSTALL_PREFIX=<WORKDIR>/<fatia>/prefixo`.

    O script roda com o `PKG_CONFIG_LIBDIR` e o `PKG_CONFIG_PATH` apontando para uma pasta vazia, para nada do Homebrew entrar. Se o `try_compile` do CMake falhar no link para o iPhone, use `-DCMAKE_TRY_COMPILE_TARGET_TYPE=STATIC_LIBRARY` e anote a decisão no ledger.
  - **Cada biblioteca:**
    - **o Opus:** só estático, sem os testes, os programas e os arquivos de pkg-config e de CMake;
    - **a libg722:** com as opções do `build-linux.sh`;
    - **a libre:** as opções do `build-linux.sh`, trocando o `-DUSE_OPENSSL=ON` por `-DUSE_OPENSSL=OFF`. É a escolha 4: com isso, a libre usa o `src/aes/apple` e o `src/hmac/apple`;
    - **o baresip:** `-DSTATIC=ON` e `-DMODULES=` com os sete módulos do `deps_ios.py modulos`; a libre e a libg722 como no `build-linux.sh`; e o Opus pelo caminho, com `-DOPUS_INCLUDE_DIR=<prefixo>/include -DOPUS_LIBRARY=<prefixo>/lib/libopus.a`.
  - **Um `.a` por fatia:** `libtool -static -o libstarsonic-deps.a libbaresip.a libre.a libg722.a libopus.a`. Os dois `sdp.c.o` do `libbaresip.a` ficam: o aviso de nome repetido do `libtool` é esperado.
  - **A conferência:** `nm -gU` de cada `.a`, antes de juntar as fatias, com o `deps_ios.py conferir-modulos`. Um problema para o script com a mensagem do `deps_ios.py`. A conferência que passa escreve `build-deps: <fatia>: módulos conferidos: g711 libg722 opus srtp stun mixminus audiounit`.
  - **O XCFramework:**
    1. `lipo -create` junta as duas fatias do simulador;
    2. `xcodebuild -create-xcframework -library <aparelho>/libstarsonic-deps.a -library <simulador>/libstarsonic-deps.a -output OUT/StarsonicDeps.xcframework`, sem `-headers`;
    3. os cabeçalhos do prefixo do aparelho vão para `OUT/include` (a `re/` inteira, o `baresip.h`, os da libg722 e a `opus/`).
  - **O `OUT` é apagado e refeito a cada build.** Um XCFramework de outra versão nunca fica.
  - **A última linha** lê os `LibraryIdentifier` do `Info.plist` do XCFramework (o `plistlib`) e escreve `build-deps: XCFramework: ios-arm64 ios-arm64_x86_64-simulator`. Outra lista para o script.

  O `ferramentas.sh` confere o SHA-256 com o `shasum -a 256`, e um SHA que não confere apaga o download e para. O `escolher-xcode.sh` faz o `sudo xcode-select -s "/Applications/Xcode_<ios.xcode>.app"`. Sem essa pasta, ele para com a lista dos `Xcode*.app` que existem em `/Applications`.

- [ ] **Step 6: Write `.github/workflows/ios.yml` with the job `bibliotecas`**, e os filtros dos outros workflows.
  - **O `ios.yml`:**
    - dispara no push de qualquer branch, no pull request e no `workflow_dispatch`, nestes caminhos: `ios/**`, `build/ios/**`, `build/deps.lock`, `starsonic/**`, `branding/**`, `windows/ui/**`, `tests/smoke/fake_registrar.py`, `tests/python/test_*_ios.py`, `tests/python/test_branding_assets.py`, `build/check_branding.py` e `.github/workflows/ios.yml`;
    - tem `permissions: contents: read` e a concorrência `ios-${{ github.ref }}` com `cancel-in-progress: true`.
  - **O job `bibliotecas`** ("Bibliotecas do iPhone (XCFramework)", no `macos-26`):
    1. o checkout;
    2. o `build/ios/escolher-xcode.sh`;
    3. os testes `python3 -m unittest discover -s tests/python -p 'test_*_ios.py' -v`;
    4. o `actions/cache/restore@v4` da pasta `ios/Dependencias`, com a chave `ios-deps-v1-${{ hashFiles('build/deps.lock', 'build/ios/build-deps.sh', 'build/ios/comum.sh', 'build/ios/deps_ios.py', 'build/ios/ferramentas.sh') }}`;
    5. sem o cache: o `bash build/ios/build-deps.sh "$RUNNER_TEMP/ios-deps" ios/Dependencias` e o `actions/cache/save@v4`.
  - **O `build.yml`:** o `paths-ignore` ganha `ios/**`, `build/ios/**`, `.github/workflows/ios.yml` e `docs/teste-manual-ios.md`.
  - **O `android.yml`:** os dois `paths` ganham, no fim, `'!starsonic/iphone/**'` e `'!tests/python/test_*_ios.py'`.
  - **O `.gitignore`** ganha, com um comentário: `/ios/Dependencias/`, `/ios/StarsonicPhone.xcodeproj/`, `/ios/Config/Local.xcconfig` e `/build-ios/`.

- [ ] **Step 7: Write the section "O app do iPhone (Mac)" in `docs/build-notes.md`**, com "Como compilar" (as bibliotecas) e "Ajustes", no estilo da seção do baresip. O título do arquivo passa a "Notas do build no Windows, no Linux e no Mac". Os "Ajustes":
  - a escolha 4 (a cifra da Apple e o GCM);
  - o `.a` único com o `libtool`;
  - a conferência dos sete módulos;
  - as três fatias;
  - o `PKG_CONFIG` vazio.

- [ ] **Step 8: Commit and push, and watch the job**

  ```bash
  git add build/deps.lock build/ios tests/python/test_deps_ios.py .github/workflows .gitignore docs/build-notes.md
  git commit -m "ci(ios): as bibliotecas do iPhone num XCFramework (libre, baresip, libg722 e Opus)"
  git push -u origin iphone-base-do-app
  ```
  Run: o `gh run watch` do "Como rodar"
  Expected: o job `bibliotecas` passa. O log tem as três linhas `build-deps: <fatia>: módulos conferidos: g711 libg722 opus srtp stun mixminus audiounit` e a linha `build-deps: XCFramework: ios-arm64 ios-arm64_x86_64-simulator`.

---

### Task 2: O disco e o diagnóstico do iPhone (C++, no Linux)

**Files:**
- Create: `starsonic/iphone/PosixFiles.h`, `starsonic/iphone/PosixFiles.cpp`
- Create: `starsonic/iphone/DiagFile.h`, `starsonic/iphone/DiagFile.cpp`
- Create: `tests/iphone/CMakeLists.txt`, `tests/iphone/main.cpp` (o do doctest), `tests/iphone/iphone_fixture.h`
- Test: `tests/iphone/test_posix_files.cpp`, `tests/iphone/test_diag_file.cpp`
- Modify: `.github/workflows/build.yml` (o passo "Testes do C++ do iPhone" no `core-tests`)

**Interfaces:**
- Produces:
  - `class PosixFiles : public FileSystem` (o `Files.h` do núcleo): o `Read`, o `Exists` e o `Rename`, e o `WriteAtomic` assim:
    1. grava `<path>.tmp` (`O_CREAT|O_TRUNC|O_WRONLY`, 0600) até o fim e faz o `fsync`;
    2. faz o `rename` sobre o `<path>`;
    3. faz o `fsync` da pasta.

    Qualquer falha apaga o `.tmp` e devolve false, e o arquivo de antes fica.
  - `class DiagFile`: `static constexpr long long kMaxBytes = 1024 * 1024;`, `explicit DiagFile(std::string path)` (a pasta precisa existir), `void Write(const std::string& line)` e `const std::string& Path() const`.
    - Cada linha sai assim: `AAAA-MM-DD hh:mm:ss.mmm <linha>\n`, na hora local (`localtime_r`).
    - O texto passa pelo `RedactSecrets` antes, e as quebras de linha viram espaço, como no `DiagLog.cpp` do Windows.
    - Passando de `kMaxBytes`, o arquivo vira `<path>.1` (o `.1` de antes sai) e um novo começa.
    - O `Write` pode vir de qualquer thread: só pega a trava dele.
  - `tests/iphone/iphone_fixture.h`:
    - `class TempFolder` (um `mkdtemp` em `$TMPDIR`, apagado no destrutor com o `std::filesystem::remove_all`), com `Path()` e `File(nome)`;
    - `std::string ReadAll(const std::string& path)`;
    - `bool WaitUntil(const std::function<bool()>& condition, int timeoutMs)`, que confere a cada 20 ms.
  - `tests/iphone/CMakeLists.txt` monta o `iphone_tests` com:
    - **as fontes:**
      - o `starsonic/core/*.cpp` e o `starsonic/desktop/*.cpp`;
      - do `starsonic/phone`: o `CallController.cpp`, o `CallEngine.cpp`, o `EngineEvents.cpp`, o `AccountConfig.cpp`, o `PushDataCheck.cpp` e o `Video.cpp`;
      - o `starsonic/phone/baresip/*.cpp` e o `starsonic/iphone/*.cpp`;
      - o miniz, com as duas definições do `tests/desktop/CMakeLists.txt`;
      - os `test_*.cpp` daqui;
    - **o link:**
      - o SQLite3 e as Threads;
      - o baresip do `-DBARESIP_PREFIX`, entre `--start-group` e `--end-group`, como no `phone_tests_baresip`, com as bibliotecas do `starsonic-baresip-libs.txt`;
      - sem o `-DBARESIP_PREFIX`, o configure para com uma mensagem;
    - **os includes:** core, desktop, phone, phone/baresip, iphone, third_party, `branding`, a pasta `tests` (para os `phone/registrar_fixture.h` e `desktop/desktop_fixture.h`) e os do prefixo;
    - **o resto:** `STARSONIC_REPO_DIR` e `-Wall -Wextra`.

- [ ] **Step 1: Write the failing tests**

  `tests/iphone/test_posix_files.cpp`:
  - `TEST_CASE("PosixFiles writes atomically and reads back")`: `WriteAtomic(f, "abc")` true; `Read(f) == "abc"`; `Exists(f)`.
  - `TEST_CASE("PosixFiles replaces an existing file and leaves no .tmp behind")`: duas gravações; `Read == "segunda"`; `!Exists(f + ".tmp")`.
  - `TEST_CASE("PosixFiles reports a missing file and a write into a missing folder as failures")`: `Read(semArquivo) == std::nullopt`; `WriteAtomic(pastaQueNaoExiste + "/x.json", "a")` false.
  - `TEST_CASE("PosixFiles renames over an existing file")`: `Rename(a, b)` true; `Read(b)` tem o conteúdo de `a`; `!Exists(a)`.

  `tests/iphone/test_diag_file.cpp`:
  - `TEST_CASE("DiagFile stamps each line with the local date and time to the millisecond")`: uma linha bate com a regex `^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3} abrindo\n$`.
  - `TEST_CASE("DiagFile turns line breaks into spaces and removes the Authorization values")`: `Write("REGISTER sip:x\r\nAuthorization: Digest username=\"2001\", response=\"abc123\"\r\n")`. O arquivo tem uma linha só, sem `abc123`, com a marca do `RedactSecrets` (a mesma do `tests/desktop/test_log_redaction.cpp`).
  - `TEST_CASE("DiagFile rotates past 1 MB into diagnostico.log.1, replacing the old one")`:
    1. um `diagnostico.log.1` velho com `"velho"`;
    2. linhas até passar de `kMaxBytes`;
    3. o `.1` não tem mais `"velho"`, e o arquivo novo tem menos de `kMaxBytes`.
  - `TEST_CASE("DiagFile writes from many threads without mixing lines")`: 4 threads × 500 linhas com o número da thread. São 2.000 linhas, e cada uma bate com a regex do carimbo.

  Primeiro, crie os `.h` com as assinaturas e os `.cpp` vazios: `Read` devolve `std::nullopt`, as outras devolvem false, e o `Write` não faz nada.

- [ ] **Step 2: Run them to make sure they fail**

  Run: `cmake -S tests/iphone -B build-iphone-tests -DBARESIP_PREFIX="$PWD/baresip-linux" && cmake --build build-iphone-tests -j 2 && build-iphone-tests/iphone_tests`
  Expected: FAIL nos 8 casos (as asserções, não a compilação)

- [ ] **Step 3: Implement `PosixFiles` and `DiagFile`**, com o contrato do Interfaces.

- [ ] **Step 4: Run the tests to make sure they pass**

  Run: `cmake --build build-iphone-tests -j 2 && build-iphone-tests/iphone_tests && python3 build/check_source_text.py`
  Expected: PASS (8 casos) e `ok`

- [ ] **Step 5: Add the step to `build.yml`**: no job `core-tests`, depois de "Testes do motor com o baresip":

  ```yaml
      - name: Testes do C++ do iPhone
        run: |
          cmake -S tests/iphone -B build-iphone-tests -DBARESIP_PREFIX="$PWD/baresip-linux"
          cmake --build build-iphone-tests -j 4
          ctest --test-dir build-iphone-tests --output-on-failure
  ```
  O `.gitignore` ganha `/build-iphone-tests/`.

- [ ] **Step 6: Commit**

  ```bash
  git add starsonic/iphone tests/iphone .github/workflows/build.yml .gitignore
  git commit -m "feat(iphone): o disco e o diagnóstico do iPhone, testados no Linux"
  ```

---

### Task 3: O motor numa thread própria (o `EngineRunner`, no Linux)

**Files:**
- Create: `starsonic/iphone/EngineRunner.h`, `starsonic/iphone/EngineRunner.cpp`
- Test: `tests/iphone/test_engine_runner.cpp`

**Interfaces:**
- Consumes: o `SipEngine` (`starsonic/phone/SipEngine.h`), o `CallEngine` e o `RegistrationPort` (`DesktopApp.h`); o `FakeRegistrar` (`tests/phone/registrar_fixture.h`) e o `RecordingListener` (`tests/phone/engine_fixture.h`); o `iphone_fixture.h` (Task 2).
- Produces: `class EngineRunner : public CallEngine, public RegistrationPort, public EngineListener`. É o `EngineHost` do Windows sem o COM e sem o vídeo:
  ```cpp
  using LogFunction = std::function<void(const std::string& line)>;
  using Factory = std::function<std::unique_ptr<SipEngine>(const EngineConfig&, EngineListener*, std::string* error)>;
  EngineRunner(EngineConfig config, LogFunction log, Factory factory = nullptr);   // nullptr: SipEngine::Create
  ~EngineRunner() override;                       // Stop()
  void SetListener(EngineListener* listener);     // antes do Start
  void Start();                                   // uma vez: cria o motor numa thread propria
  void Stop();                                    // espera a criacao, destroi o motor (nenhum evento depois); de novo: nada
  void HandleIpChange();                          // SipEngine::HandleIpChange (espera o motor)
  ```
  - **Os métodos do `CallEngine` e do `RegistrationPort`** esperam o motor ficar pronto e chamam o de mesmo nome.
  - **Sem o Start, antes do Start ou com o motor que não nasceu,** cada um devolve o "não deu" dele, sem esperar:
    - `-1` no `MakeCall` e no `RoomAdd`;
    - `0` no `SetAccount`;
    - `false` nos que devolvem bool;
    - a lista vazia no `AudioDevices`.

    O `CallCount` nunca espera: sem motor, é 0.
  - **O vídeo nunca chega ao motor** (o iPhone não tem vídeo): o `VideoDevices` devolve vazio, o `SetCaptureDevice`, o `StartCameraTest` e o `SetCamera` devolvem false, e os outros não fazem nada.
  - **Os eventos do motor vão ao listener,** e nada passa depois do Stop. O `OnLog` vai direto ao `log`, como `"motor " + nivel + ": " + linha`.
  - **As linhas do diagnóstico:** `"motor pronto: " + userAgent` quando o motor nasce, e `"o motor nao abriu: " + erro` quando não nasce. São as mesmas do Windows.

- [ ] **Step 1: Write the failing tests** em `tests/iphone/test_engine_runner.cpp`. O motor é o de verdade, com o `nullAudio`, contra o `FakeRegistrar(kSenhaDeTeste)`; o perfil dos testes aponta para a porta dele; a conta é a `Input(Transport::Udp)` do `engine_fixture.h`.
  - `TEST_CASE("EngineRunner creates the engine on its own thread and SetAccount waits for it")`: `Start()`; `SetAccount(input)` > 0; o `RecordingListener` recebe `OnRegistration(200, true, id)` em até 5 s; o log tem `"motor pronto: "`.
  - `TEST_CASE("EngineRunner answers CallCount and the video calls without waiting and without an engine")`: sem o `Start`: `CallCount() == 0`, `VideoDevices().empty()`, `!SetCaptureDevice("x")` e `!StartCameraTest()`, tudo em menos de 100 ms.
  - `TEST_CASE("EngineRunner gives the failure value of each call when the engine cannot be created")`: a `Factory` devolve `nullptr` com o erro `"sem rede de teste"`:
    - `MakeCall("2002", false) == -1`, `SetAccount(input) == 0`, `!Answer(1, false)`, `AudioDevices().empty()` e `CallCount() == 0`;
    - o log tem `"o motor nao abriu: sem rede de teste"`.
  - `TEST_CASE("EngineRunner HandleIpChange registers again")`: registrado; `HandleIpChange()`; o número do `registrar.Control("REGISTERS 2001")` sobe em até 5 s.
  - `TEST_CASE("EngineRunner Stop right after Start waits for the creation and returns")`: `Start(); Stop();` volta em até 5 s.
  - `TEST_CASE("EngineRunner delivers no event after Stop, and a second Stop does nothing")`: registrado; `Stop()`; a contagem de eventos do listener não muda em 500 ms; um segundo `Stop()` volta na hora.

  Primeiro, o `.cpp` com tudo devolvendo o "não deu" e o `Start` sem fazer nada.

- [ ] **Step 2: Run them to make sure they fail**

  Run: `cmake --build build-iphone-tests -j 2 && build-iphone-tests/iphone_tests -tc="EngineRunner*"`
  Expected: FAIL em 4 casos: o SetAccount, o HandleIpChange, o "no event after Stop" e o "cannot be created", este pela linha do log. O "without an engine" e o "Stop right after Start" passam já com o esqueleto, e isso é esperado: eles prendem o "não espera".

- [ ] **Step 3: Implement `EngineRunner`**: a thread da criação, o `std::condition_variable` do pronto, o `listener_` atômico e o `Stop` que espera a criação e solta o motor fora da trava. O modelo é o `windows/app/src/EngineHost.cpp`, sem o COM, a pausa da câmera e o sink de vídeo.

- [ ] **Step 4: Run the tests to make sure they pass**

  Run: `cmake --build build-iphone-tests -j 2 && build-iphone-tests/iphone_tests`
  Expected: PASS (14 casos)

- [ ] **Step 5: Commit**

  ```bash
  git add starsonic/iphone/EngineRunner.* tests/iphone/test_engine_runner.cpp
  git commit -m "feat(iphone): o motor do iPhone numa thread própria (EngineRunner)"
  ```

---

### Task 4: O app do iPhone em C++ (o `IPhoneApp`, no Linux)

**Files:**
- Create: `starsonic/iphone/IPhoneApp.h`, `starsonic/iphone/IPhoneApp.cpp`
- Test: `tests/iphone/test_iphone_app.cpp`

**Interfaces:**
- Consumes: o `PosixFiles` e o `DiagFile` (Task 2), o `EngineRunner` (Task 3), o `DesktopApp` com o `DesktopHooks` (`DesktopApp.h`), o `ParseProfile` (`Profile.h`), o `SystemClock` e o `ThreadScheduler` (`Threads.h`), e o `HexCipher` (`tests/desktop/desktop_fixture.h`).
- Produces (o `SSCore` da Task 6 só chama isto):
  ```cpp
  struct IPhoneAppConfig {
      std::string dataFolder;    // a pasta de dados, ja criada, sem a barra no fim
      std::string profileText;   // o perfil.ini embutido (UTF-8, com ou sem BOM)
      std::string version;       // o versao do estado e o User-Agent "Starsonic Phone iOS/<versao>"
      std::string deviceName;    // o chat.computador ("iPhone")
      bool nullAudio = false;    // o dispositivo nulo do motor (os testes)
      // Os enderecos locais de agora, para a troca de rede. Vazio: LocalAddresses().
      std::function<std::vector<std::string>()> localAddresses;
  };

  class IPhoneApp {
  public:
      static std::unique_ptr<IPhoneApp> Create(IPhoneAppConfig config, DesktopHooks hooks, SecretCipher& cipher,
                                               std::string* error);
      ~IPhoneApp();                                  // Shutdown()
      void Start();                                  // uma vez: o EngineRunner::Start e o DesktopApp::Start
      void HandleCommand(const std::string& json);   // DesktopApp::HandleCommand
      void SetNetworkPath(bool usable);              // a regra da rede, abaixo
      void SetInFront(bool inFront);                 // DesktopApp::SetWindowInFront
      void Log(const std::string& line);             // uma linha do hospedeiro no diagnostico.log
      void Shutdown();                               // a ordem do DesktopApp.h; de novo: nada
      const std::string& DiagnosticsPath() const;    // <dataFolder>/diagnostico.log
  };

  // Os enderecos IPv4 e IPv6 das interfaces ligadas (getifaddrs), como "<interface> <endereco>", sem o loopback e sem
  // os link-local (169.254.0.0/16 e fe80::/10), em ordem e sem repetir.
  std::vector<std::string> LocalAddresses();
  ```
  - **O `Create`, nesta ordem** (a do `windows/app/src/main.cpp`):
    1. o `DiagFile` em `<dataFolder>/diagnostico.log`, com a linha `"Starsonic Phone iOS " + version + " abrindo"`;
    2. o `ParseProfile`. Um perfil que não lê devolve `nullptr`, com `*error` (e a linha no diagnóstico) `"perfil invalido (linha N): <mensagem>"`;
    3. o `DesktopConfig`:
       - `platform = Platform::IPhone`;
       - os caminhos `contas.json`, `contatos.json`, `recentes.json`, `config.json`, `atalhos.json`, `admin.json`, `contatos-empresa.json` e `chat.json`, dentro de `dataFolder`, com os do `legacy` vazios;
       - o perfil, a `version` e o `computerName = deviceName`;
    4. o `EngineConfig` com `userAgent = "Starsonic Phone iOS/" + version`, o perfil e o `nullAudio`;
    5. o `PosixFiles`, o `SystemClock`, o `ThreadScheduler`, o `EngineRunner` e o `DesktopApp`, com o `EngineRunner` como o `CallEngine`, o `RegistrationPort` e o listener do motor.

    O `hooks.log` passa a escrever no `DiagFile`. O que o hospedeiro deu nele também recebe cada linha, depois.
  - **O `Shutdown`:** `DesktopApp::Shutdown`, o `ThreadScheduler::Stop` e o `EngineRunner::Stop`, nessa ordem. O destrutor o chama antes de soltar os membros, porque o motor precisa morrer antes do `DesktopApp`.
  - **A regra da rede** (o `SetNetworkPath`, de qualquer thread, com a trava própria; antes do `Start`, só guarda):
    - **`usable == false`:** `SetInternet(InternetState::NoNetwork)`, só quando muda.
    - **`usable == true`,** com os endereços de agora em mãos:
      - **o primeiro caminho:** só guarda os endereços. O motor acabou de lê-los ao subir;
      - **o caminho que volta** (vinha `false`): `SetInternet(InternetState::Online)`, guarda os endereços e chama o `EngineRunner::HandleIpChange`;
      - **o caminho que segue:** chama o `HandleIpChange` só quando os endereços mudaram (e guarda os novos).
    - O `NoDns` nunca é mandado.

- [ ] **Step 1: Write the failing tests** em `tests/iphone/test_iphone_app.cpp`.
  - **A montagem:** um `TempFolder`, o `HexCipher`, o `FakeRegistrar(kSenhaDeTeste)` e o perfil dos testes: o texto do `branding/perfil.ini` (o mesmo que vai no app, já sem STUN) com o `porta=5060` trocado pela porta do registrador, como o `LoadProfile` do `tests/phone/engine_fixture.h` faz.
  - **O que os testes leem:** os `post` numa lista com trava; um auxiliar `WaitForState(posts, predicado, ms)` lê cada post com o `nlohmann::json` e procura um `type == "state"` que case.
  - **O Entrar:** `{"v":1,"cmd":"login","servidor":"127.0.0.1","protocolo":"udp","ramal":"2001","senha":kSenhaDeTeste,"nome":""}`, com `kSenhaDeTeste = "senha-de-teste-iphone"`.

  Os casos:
  - `TEST_CASE("IPhoneApp refuses a profile that does not parse")`: `profileText = "[conta]\nporta=abc\n"`; `Create` devolve `nullptr`; `error` começa com `"perfil invalido (linha "`; o `diagnostico.log` tem a mesma linha.
  - `TEST_CASE("IPhoneApp answers ready with the iPhone state, the version and the device name")`: `version = "9.8.7"`, `deviceName = "iPhone de teste"`; depois do `ready`, um estado com `plataforma == "ios"`, `tela == "entrar"`, `versao == "9.8.7"` e `chat.computador == "iPhone de teste"`.
  - `TEST_CASE("IPhoneApp logs in, registers with the iPhone user agent and keeps the password sealed")`:
    - o Entrar dá `conta.status == "conectado"` em até 10 s;
    - o `registrar.UserAgent()` é `"Starsonic Phone iOS/9.8.7"`;
    - o `contas.json` tem `"enc:"` e não tem `kSenhaDeTeste`;
    - o `diagnostico.log` não tem `kSenhaDeTeste`.
  - `TEST_CASE("IPhoneApp opens again with the saved account and registers without asking the password")`: depois do Entrar, o `Shutdown` e um `IPhoneApp` novo na mesma pasta, com o mesmo cifrador; `Start` e `ready`; `conta.status == "conectado"` e `entrar.pedeSenha == false`.
  - `TEST_CASE("IPhoneApp Sair goes back to Entrar")`: registrado; o `removeAccount` com o `conta.id`; `tela == "entrar"` e `conta` nulo.
  - `TEST_CASE("IPhoneApp shows no internet on an unusable path and registers again when it comes back")`. Os endereços falsos não mudam: `{"en0 10.0.0.2"}`.
    1. registrado, com um primeiro `SetNetworkPath(true)`;
    2. `SetNetworkPath(false)` dá `conta.internet == false`;
    3. `SetNetworkPath(true)` dá `conta.internet == true`, o número do `registrar.Control("REGISTERS 2001")` sobe em até 5 s, e `conta.status == "conectado"`.
  - `TEST_CASE("IPhoneApp calls HandleIpChange only when the local addresses change")`:
    1. registrado, com o primeiro `SetNetworkPath(true)` sobre `{"en0 10.0.0.2"}`: o `REGISTERS 2001` não sobe em 1 s;
    2. de novo com os mesmos endereços: não sobe em 1 s;
    3. com `{"pdp_ip0 10.1.0.3"}`: sobe em até 5 s.
  - `TEST_CASE("IPhoneApp tells the page when it is in front")`: `SetInFront(true)` dá o post `{"v":1,"type":"janela","frente":true}`.
  - `TEST_CASE("IPhoneApp Shutdown can run twice and the destructor after it")`: `Shutdown(); Shutdown();` e o fim do escopo, sem travar.
  - `TEST_CASE("LocalAddresses leaves out the loopback and the link-local addresses")`: a lista não é vazia (o Linux daqui e o do GitHub têm o `eth0` com endereço); nenhum item tem `127.`, `::1`, `169.254.` ou `fe80:`; cada item tem um espaço; a lista está em ordem e sem repetição.

  Primeiro, o `Create` devolve `nullptr` sem erro, e o `LocalAddresses` devolve vazio.

- [ ] **Step 2: Run them to make sure they fail**

  Run: `cmake --build build-iphone-tests -j 2 && build-iphone-tests/iphone_tests -tc="IPhoneApp*,LocalAddresses*"`
  Expected: FAIL nos 10 casos: sem o `Create`, o `REQUIRE` do app de cada um falha, e o do `LocalAddresses` falha no "não vazio".

- [ ] **Step 3: Implement `IPhoneApp` and `LocalAddresses`**, com o contrato do Interfaces.

- [ ] **Step 4: Run the tests to make sure they pass**

  Run: `cmake --build build-iphone-tests -j 2 && build-iphone-tests/iphone_tests && cmake --build build-desktop-tests -j 2 && build-desktop-tests/desktop_tests && python3 build/check_source_text.py`
  Expected: PASS (24 casos no `iphone_tests`; os 647 do `desktop_tests` seguem passando) e `ok`

- [ ] **Step 5: Commit and push** (o `build` do GitHub passa com o passo novo)

  ```bash
  git add starsonic/iphone/IPhoneApp.* tests/iphone/test_iphone_app.cpp
  git commit -m "feat(iphone): o app do iPhone em C++ (IPhoneApp), com o registro, o cifrador e a rede"
  git push
  ```
  Expected: o `build` passa, com o passo "Testes do C++ do iPhone" verde.

---

### Task 5: O projeto do Xcode e o pacote do app

**Files:**
- Create: `ios/project.yml`, `ios/Config/Base.xcconfig`, `ios/Starsonic/Info.plist`
- Create: `ios/Starsonic/App/AppDelegate.swift`, `ios/Starsonic/App/SceneDelegate.swift`, `ios/Starsonic/App/AppEnvironment.swift`, `ios/Starsonic/App/SplashView.swift`
- Create: `ios/Starsonic/Assets.xcassets/`, com o `Contents.json`, o `AppIcon.appiconset/` (o `icone-1024.png`), o `LogoAbertura.imageset/` (o `logo-abertura.png`, `@2x` e `@3x`) e o `FundoAbertura.colorset/`
- Create: `ios/StarsonicPhoneTests/BundleTests.swift`
- Create: `build/ios/gerar-projeto.sh`, `build/ios/copiar-interface.sh`, `build/ios/testar.sh`, `build/ios/escolher_simulador.py`
- Modify: `branding/fontes/gerar_marca.py` (o `make_ios()`)
- Modify: `.github/workflows/ios.yml` (os jobs `app` e `app-intel`)
- Modify: `docs/build-notes.md` (o projeto e os testes)
- Test: `tests/python/test_projeto_ios.py`, `tests/python/test_simulador_ios.py`, `tests/python/test_branding_assets.py`, `ios/StarsonicPhoneTests/BundleTests.swift`

**Interfaces:**
- Consumes: o XCFramework e o `include/` (Task 1), e o C++ de `starsonic/iphone` (Tasks 2 a 4).
- Produces (as Tasks 6 e 7 penduram nisto):
  - **O `ios/project.yml`** (XcodeGen), com o nome `StarsonicPhone`, o `configFiles` com o `Config/Base.xcconfig` nas duas configurações e três alvos:
    - **`StarsonicCore`** (`library.static`):
      - as fontes:
        - as pastas `../starsonic/core`, `../starsonic/desktop`, `../starsonic/iphone` e `../starsonic/phone/baresip`;
        - a pasta `../starsonic/phone`, com `includes` só para o `CallController.cpp`, o `CallEngine.cpp`, o `EngineEvents.cpp`, o `AccountConfig.cpp`, o `PushDataCheck.cpp` e o `Video.cpp`;
        - o `../starsonic/third_party/miniz/miniz.c`;
      - o `HEADER_SEARCH_PATHS` com essas pastas, o `third_party`, o `../branding`, o `Dependencias/include` e o `Dependencias/include/re`;
      - o `GCC_PREPROCESSOR_DEFINITIONS` com `MINIZ_NO_STDIO=1` e `MINIZ_NO_ZLIB_COMPATIBLE_NAMES=1`.
    - **`StarsonicPhone`** (`application`):
      - as fontes: a pasta `Starsonic` e o `../branding/perfil.ini` (`buildPhase: resources`);
      - as dependências: o alvo `StarsonicCore`; o `Dependencias/StarsonicDeps.xcframework` (`embed: false`); e do SDK o `libsqlite3.tbd`, o `libz.tbd`, o `libresolv.tbd`, o `AudioToolbox`, o `AVFoundation`, o `CoreAudio`, o `SystemConfiguration`, o `WebKit`, o `Network` e o `Security`;
      - o `postBuildScripts` "Interface (windows/ui)", que roda o `"${SRCROOT}/../build/ios/copiar-interface.sh"`, com `basedOnDependencyAnalysis: false`;
      - o `INFOPLIST_FILE: Starsonic/Info.plist` e o `ENABLE_USER_SCRIPT_SANDBOXING: NO` (o script lê a `windows/ui`);
      - a assinatura: `CODE_SIGN_STYLE: Automatic` e `"CODE_SIGN_IDENTITY[sdk=iphonesimulator*]": "-"`.
    - **`StarsonicPhoneTests`** (`bundle.unit-test`, dentro do app): as fontes em `StarsonicPhoneTests`, o `PRODUCT_BUNDLE_IDENTIFIER: br.com.starsonic.phone.testes` e o `GENERATE_INFOPLIST_FILE: YES`.

    O esquema `StarsonicPhone` tem o teste com `parallelizable: false`.
  - **O `ios/Config/Base.xcconfig`:**
    ```
    PRODUCT_BUNDLE_IDENTIFIER = br.com.starsonic.phone
    MARKETING_VERSION = 1.0.0
    CURRENT_PROJECT_VERSION = 1
    IPHONEOS_DEPLOYMENT_TARGET = 16.0
    TARGETED_DEVICE_FAMILY = 1
    SWIFT_VERSION = 5.0
    CLANG_CXX_LANGUAGE_STANDARD = c++17
    DEVELOPMENT_TEAM =
    #include? "Local.xcconfig"
    ```
    O comentário no topo explica o `Local.xcconfig`, que fica fora do repositório:
    - ele leva o `DEVELOPMENT_TEAM` do Mac;
    - com o Apple ID grátis, leva também `PRODUCT_BUNDLE_IDENTIFIER = br.com.starsonic.phone.teste`. O identificador é único entre todas as contas da Apple, e o de verdade precisa ficar livre para a conta paga da Starsonic.
  - **O `ios/Starsonic/Info.plist`:**
    - os nomes: `CFBundleDisplayName` = `Starsonic` e `CFBundleName` = `Starsonic Phone`;
    - as variáveis: `CFBundleIdentifier` = `$(PRODUCT_BUNDLE_IDENTIFIER)`, `CFBundleShortVersionString` = `$(MARKETING_VERSION)` e `CFBundleVersion` = `$(CURRENT_PROJECT_VERSION)`;
    - o resto do pacote: `CFBundleDevelopmentRegion` = `pt-BR`, `CFBundleExecutable` = `$(EXECUTABLE_NAME)`, `CFBundlePackageType` = `APPL` e `LSRequiresIPhoneOS` = true;
    - a tela: `UISupportedInterfaceOrientations` = `[UIInterfaceOrientationPortrait]`;
    - a abertura: `UILaunchScreen` = `{UIImageName: LogoAbertura, UIColorName: FundoAbertura}`;
    - a cena: `UIApplicationSceneManifest` com `UIApplicationSupportsMultipleScenes` = false e uma configuração `UIWindowSceneSessionRoleApplication` com `UISceneDelegateClassName` = `$(PRODUCT_MODULE_NAME).SceneDelegate`;
    - nenhum `UIBackgroundModes` e nenhum `ITSAppUsesNonExemptEncryption` ainda: o primeiro vem nos planos 2 e 3, e o segundo depende da resposta da Starsonic (spec 12).
  - **No Swift:**
    - `enum AppEnvironment { static var isRunningUnitTests: Bool }`: o `XCTestConfigurationFilePath` no ambiente do processo;
    - `final class SplashView: UIView`: o `LogoAbertura` no meio, sobre o `FundoAbertura`. É o mesmo desenho da abertura do iOS, e a Task 7 o usa por cima do WKWebView;
    - `AppDelegate.didStartTheApp: Bool`: true só quando o caminho do app de verdade rodou;
    - o `SceneDelegate`: a janela com a `SplashView` (o app de verdade, por ora) ou com um `UIViewController` em branco (com o XCTest). O app só fica em pé.
  - **O `build/ios/gerar-projeto.sh`:** `usar_ferramentas xcodegen` e depois `xcodegen generate --spec ios/project.yml --project ios --quiet`. Sem o `ios/Dependencias/StarsonicDeps.xcframework`, para com `"rode antes: bash build/ios/build-deps.sh work/ios-deps ios/Dependencias"`.
  - **O `build/ios/copiar-interface.sh`** (no build do Xcode):
    1. `usar_ferramentas node`;
    2. na `windows/ui`, o `npm ci` quando falta o `node_modules/.package-lock.json` ou ele é mais velho que o `package-lock.json`;
    3. o `npm run build`;
    4. `rsync -a --delete dist/ "$TARGET_BUILD_DIR/$UNLOCALIZED_RESOURCES_FOLDER_PATH/ui/"`.
  - **O `build/ios/escolher_simulador.py`:**
    - `escolher(texto_do_showdestinations: str, arquitetura_da_maquina: str) -> str | None` devolve `platform=iOS Simulator,id=<id>`;
    - a escolha: só `platform:iOS Simulator` com `OS:` e com o `name:` começando por `iPhone`; o `OS` mais alto; no empate, o `arch` da máquina; depois, a ordem da lista;
    - na linha de comando, lê o texto da entrada padrão, usa a `uname -m` e sai com o código 1 e `"nenhum simulador de iPhone para este Xcode"` quando não acha.
  - **O `build/ios/testar.sh`:**
    1. gera o projeto;
    2. escolhe o destino (o `STARSONIC_DESTINO`, ou o `escolher_simulador.py` sobre o `xcodebuild -showdestinations`);
    3. roda `xcodebuild test -project ios/StarsonicPhone.xcodeproj -scheme StarsonicPhone -destination "$DESTINO" -derivedDataPath build-ios/DerivedData -resultBundlePath build-ios/resultado.xcresult`;
    4. exporta as capturas com `xcrun xcresulttool export attachments --path build-ios/resultado.xcresult --output-path build-ios/capturas`.

    No Mac do responsável, avisa (sem parar) quando o `xcodebuild -version` não é o `ios.xcode`.

- [ ] **Step 1: Write the failing Linux tests**
  - **`tests/python/test_projeto_ios.py`** (`plistlib` e um leitor de `CHAVE = valor`):
    - `test_info_plist_names_and_orientation`;
    - `test_info_plist_launch_screen_and_scenes`;
    - `test_info_plist_has_no_background_mode_yet`;
    - `test_xcconfig_identity_and_targets`: o bundle, o `16.0` igual ao `deps.lock`, a família `1` e a versão `1.0.0`;
    - `test_project_generated_files_are_ignored`: as linhas do `.gitignore` da Task 1;
    - `test_nothing_in_ios_says_microsip`: nenhum arquivo de texto de `ios/`, sem diferenciar maiúsculas.
  - **`tests/python/test_simulador_ios.py`**, com o texto do `-showdestinations` escrito no teste: o iPhone 17 em 26.2 arm64 e x86_64, um iPad, os dois "Any iOS..." e um iPhone 16 em 26.0:
    - `test_picks_the_newest_iphone`;
    - `test_skips_placeholders_and_ipads`;
    - `test_prefers_the_host_architecture_on_a_tie`, que pede o `id` do x86_64 com `"x86_64"`;
    - `test_fails_without_an_iphone_simulator` (`None`).
  - **`tests/python/test_branding_assets.py`** ganha:
    - `test_ios_app_icon_is_1024_without_transparency`: o `png_header` é `(1024, 1024, 8, 2)`;
    - `test_ios_splash_logo_has_three_scales`: os lados de 120, 240 e 360 px;
    - `test_ios_splash_background_is_navy_950`: o `Contents.json` do `FundoAbertura` com `0x07`, `0x0B` e `0x18`.

- [ ] **Step 2: Run them to make sure they fail**

  Run: `python3 -m unittest discover -s tests/python -p 'test_*_ios.py' -v; python3 -m unittest discover -s tests/python -p 'test_branding_assets.py'`
  Expected: FAIL (os arquivos de `ios/` e o `escolher_simulador` não existem)

- [ ] **Step 3: Write the project, the Swift skeleton, the scripts and the assets**:
  - o `project.yml`, o `Base.xcconfig`, o `Info.plist` e o Swift do Interfaces;
  - o `make_ios()` do `gerar_marca.py`, rodado aqui: o ícone com o `background_vector` e o `symbol_vector` do Android, no quadro de 108 com o símbolo a 66%; o logo da abertura é o símbolo sem fundo, com 120 pt de lado. Ele usa o Chromium do Playwright: `PLAYWRIGHT_BROWSERS_PATH=/root/pw python3 branding/fontes/gerar_marca.py`;
  - o `escolher_simulador.py`, o `gerar-projeto.sh`, o `copiar-interface.sh` e o `testar.sh`.

  O `BundleTests.swift` (o teste do Mac), com tudo pronto, menos a fase "Interface (windows/ui)" e o `perfil.ini` no `project.yml`. Eles entram no Step 7, para o vermelho do Step 6:
  - `testTheAppCarriesTheBuiltInterface`: `ui/index.html`, `ui/app.js` e `ui/assets/licencas-ios.txt` no `Bundle.main`;
  - `testTheAppCarriesTheProfile`: o `perfil.ini` no `Bundle.main`, com `[conta]`;
  - `testTheSplashHasTheLogoOnTheNavyBackground`: a `SplashView()` tem um `UIImageView` com a `UIImage(named: "LogoAbertura")`, e o fundo é a `UIColor(named: "FundoAbertura")`, igual a RGB(7, 11, 24);
  - `testTheAppIsStarsonicOnTheHomeScreen`: o `CFBundleDisplayName == "Starsonic"`, e o `Bundle.main.bundleIdentifier` começa com `br.com.starsonic.phone` (o `Local.xcconfig` pode pôr o `.teste`);
  - `testUnitTestsDoNotStartTheCore`: `AppEnvironment.isRunningUnitTests` e `(UIApplication.shared.delegate as! AppDelegate).didStartTheApp == false`.

- [ ] **Step 4: Run the Linux tests to make sure they pass**

  Run: `python3 -m unittest discover -s tests/python -p 'test_*_ios.py' -v && python3 -m unittest discover -s tests/python -p 'test_branding_assets.py'`
  Expected: PASS

- [ ] **Step 5: Add the jobs to `ios.yml`**:
  - **O job `app`** ("App no simulador (XCTest)", `needs: bibliotecas`, no `macos-26`):
    1. o checkout e o `escolher-xcode.sh`;
    2. o cache `ios/Dependencias`, com a chave da Task 1 e o `fail-on-cache-miss: true`;
    3. o cache das ferramentas: `~/Library/Caches/starsonic-ferramentas`, com a chave `ferramentas-v1-${{ hashFiles('build/deps.lock') }}`;
    4. o cache do `~/.npm`, com a chave do `windows/ui/package-lock.json`;
    5. o `bash build/ios/testar.sh`. Se ele sair com o código 1 do `escolher_simulador.py`, o passo troca para o `/Applications/Xcode.app`, escreve um `::notice` ("os testes rodam no Xcode padrão da imagem: o 26.3 não tem simulador aqui") e tenta de novo;
    6. a marca: `python3 build/check_branding.py --repo . --app-novo build-ios/DerivedData/Build/Products/Debug-iphonesimulator/StarsonicPhone.app/StarsonicPhone --ui build-ios/DerivedData/Build/Products/Debug-iphonesimulator/StarsonicPhone.app/ui`;
    7. os artefatos: o `capturas-ios` (o `build-ios/capturas`, sempre) e o `resultado-xctest` (o `.xcresult`, só na falha).
  - **O job `app-intel`** ("App no simulador Intel (só o build)", `needs: bibliotecas`):
    1. os mesmos caches, o `escolher-xcode.sh` e o `gerar-projeto.sh`;
    2. `xcodebuild build -project ios/StarsonicPhone.xcodeproj -scheme StarsonicPhone -sdk iphonesimulator -arch x86_64 -derivedDataPath build-ios/DerivedData-intel`.

- [ ] **Step 6: Push the red run**

  ```bash
  git add ios build/ios branding/fontes/gerar_marca.py tests/python .github/workflows/ios.yml docs/build-notes.md
  git commit -m "test(iphone): o pacote do app do iPhone (vermelho: sem a interface e o perfil)"
  git push
  ```
  Expected:
  - no `ios`, os jobs `bibliotecas` e `app-intel` passam. O `app` falha só em `testTheAppCarriesTheBuiltInterface` e `testTheAppCarriesTheProfile`: o app compila, o C++ inteiro também, e os outros três testes passam;
  - o `build` (que roda pelo `tests/python` e pelo `branding`) passa.

- [ ] **Step 7: Add the build phase and the profile to `project.yml`, push the green run**

  ```bash
  git add ios/project.yml
  git commit -m "feat(iphone): o projeto do Xcode do app do iPhone, com a interface e o perfil no pacote"
  git push
  ```
  Expected: o `ios` passa inteiro: os 5 testes do `BundleTests` e o `check_branding` com `ok`.

- [ ] **Step 8: Write the project part in `docs/build-notes.md`** (o `gerar-projeto.sh`, o `testar.sh`, o `Local.xcconfig` com o aviso do identificador, o Xcode 26.3, a escolha 9 e a escolha 10), and commit it alone

  ```bash
  git add docs/build-notes.md && git commit -m "docs(iphone): como compilar o app do iPhone no Mac"
  ```

---

### Task 6: O núcleo dentro do app (o `SSCore`, o Keychain e a pasta de dados)

**Files:**
- Create: `ios/Bridge/SSCore.h`, `ios/Bridge/SSCore.mm`
- Create: `ios/Starsonic/Starsonic-Bridging-Header.h` (`#import "SSCore.h"`)
- Create: `ios/Starsonic/Core/KeychainCipher.swift`, `ios/Starsonic/Core/DataFolder.swift`, `ios/Starsonic/Core/CoreHost.swift`, `ios/Starsonic/Core/URLOpener.swift`
- Modify: `ios/Starsonic/App/AppDelegate.swift` (o núcleo do app)
- Modify: `ios/project.yml` (a pasta `Bridge` no `StarsonicCore`; o `SWIFT_OBJC_BRIDGING_HEADER: Starsonic/Starsonic-Bridging-Header.h` e o `HEADER_SEARCH_PATHS: $(SRCROOT)/Bridge` no app e nos testes)
- Modify: `build/ios/testar.sh` (o registrador falso)
- Modify: `.github/workflows/ios.yml` (o `STARSONIC_EXIGIR_REGISTRADOR=1` no job `app`)
- Test: `ios/StarsonicPhoneTests/TestSupport.swift`, `KeychainCipherTests.swift`, `DataFolderTests.swift`, `CoreHostTests.swift`, `RegistrarTests.swift`

**Interfaces:**
- Consumes: o `IPhoneApp` (Task 4) e o projeto (Task 5).
- Produces:
  - `ios/Bridge/SSCore.h` (Objective-C puro: o Swift o vê pelo cabeçalho de ponte):
    ```objc
    NS_ASSUME_NONNULL_BEGIN
    @protocol SSCipher <NSObject>
    - (nullable NSString *)protect:(NSString *)text;      // o base64, ou nil
    - (nullable NSString *)unprotect:(NSString *)sealed;  // o texto, ou nil
    @end
    @protocol SSCoreDelegate <NSObject>
    - (void)coreDidPost:(NSString *)json;   // na thread de comandos do nucleo
    - (void)coreOpenURL:(NSString *)url;    // na thread de comandos do nucleo
    @end
    @interface SSCore : NSObject
    - (nullable instancetype)initWithDataFolder:(NSString *)folder profile:(NSString *)profileText
                                        version:(NSString *)version deviceName:(NSString *)deviceName
                                      nullAudio:(BOOL)nullAudio cipher:(id<SSCipher>)cipher
                                       delegate:(id<SSCoreDelegate>)delegate error:(NSError **)error;
    - (void)start;
    - (void)handleCommand:(NSString *)json;
    - (void)setNetworkPathUsable:(BOOL)usable;
    - (void)setInFront:(BOOL)inFront;
    - (void)log:(NSString *)line;
    - (void)shutdown;
    @property (nonatomic, readonly) NSString *diagnosticsPath;
    @end
    NS_ASSUME_NONNULL_END
    ```
    O `SSCore.mm`:
    - chama o `IPhoneApp::Create`. O erro vira um `NSError` do domínio `br.com.starsonic.phone.nucleo`, código 1, com o texto do `error`;
    - adapta o `id<SSCipher>` a um `SecretCipher`, com a referência forte;
    - guarda o delegado fraco;
    - converte o UTF-8 com o `initWithBytes:length:encoding:` (um texto que não converte não vai);
    - chama o `shutdown` no `dealloc`.
  - `ios/Starsonic/Core/KeychainCipher.swift`:
    ```swift
    enum KeychainRead { case found(Data), notFound, failed(OSStatus) }
    protocol KeychainStore {
        func read(service: String, account: String) -> KeychainRead
        func add(service: String, account: String, data: Data) -> OSStatus
    }
    struct SystemKeychain: KeychainStore { ... }   // kSecClassGenericPassword; o add com
                                                   // kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly e sem o
                                                   // kSecAttrSynchronizable
    final class KeychainCipher: NSObject, SSCipher {
        static let defaultService = "br.com.starsonic.phone.cifrador"
        init(service: String = KeychainCipher.defaultService, account: String = "chave",
             store: KeychainStore = SystemKeychain())
    }
    ```
    A regra da chave é a escolha 8:
    - o `read` com `.notFound` cria a chave (32 bytes aleatórios do `SymmetricKey(size: .bits256)`). Um `errSecDuplicateItem` no `add` lê de novo;
    - um `.failed` devolve `nil` no `protect` e no `unprotect`, sem `add`.
  - `ios/Starsonic/Core/DataFolder.swift`: `enum DataFolder { static let name = "Starsonic"; static let protection = FileProtectionType.completeUntilFirstUserAuthentication; static func prepare(fileManager: FileManager = .default, base: URL? = nil) throws -> URL }`.
    - Sem o `base`, a pasta fica no Application Support do usuário.
    - Ela é criada com `[.protectionKey: protection]`. Se já existe, o atributo é posto de novo.
  - `ios/Starsonic/Core/URLOpener.swift`: `protocol URLOpening { func open(_ url: URL) }` e `struct SystemURLOpener: URLOpening` (o `UIApplication.shared.open`).
  - `ios/Starsonic/Core/CoreHost.swift`:
    ```swift
    protocol PageSink: AnyObject { func deliver(_ json: String) }        // o WebViewController (Task 7)
    final class CoreHost: NSObject, SSCoreDelegate {
        weak var page: PageSink?
        let core: SSCore
        init(dataFolder: URL, profile: String, version: String, deviceName: String, nullAudio: Bool,
             cipher: SSCipher, opener: URLOpening) throws
        static func builtInProfile() -> String                       // o perfil.ini do Bundle.main
        func send(_ json: String)                                    // core.handleCommand
        func start(); func shutdown(); func setInFront(_ inFront: Bool); func setNetworkPathUsable(_ usable: Bool)
    }
    ```
    O `coreDidPost` e o `coreOpenURL` passam para a fila principal antes de chamar o `page?.deliver` e o `opener.open`. Um URL que não lê fica fora, com uma linha no `core.log`.
  - O `AppDelegate`, fora do XCTest, no `didFinishLaunching`:
    1. `DataFolder.prepare()`;
    2. o `KeychainCipher()`;
    3. o `CoreHost` com o `builtInProfile()`, a `CFBundleShortVersionString`, o `UIDevice.current.name` e o `SystemURLOpener()`;
    4. o `start()`;
    5. no diagnóstico, `"dados: protecao <valor>"`, com o `.protectionKey` relido da pasta, para o teste no aparelho;
    6. `didStartTheApp = true`.

    Uma falha da pasta ou do perfil embutido é um `fatalError` com o motivo: só acontece num build quebrado, e o teste do perfil a pega antes. O `applicationWillTerminate` chama o `shutdown()`. O `coreHost` fica como `private(set) var coreHost: CoreHost?`.
  - **O `testar.sh` ganha o registrador falso:**
    1. uma porta livre e uma senha sorteada (`secrets.token_hex(8)`);
    2. `python3 tests/smoke/fake_registrar.py --host 127.0.0.1 --port <porta> --user 2001 --password <senha> --control-port <outra>`, em segundo plano, com o `trap` que o mata;
    3. a espera da porta de controle, até 10 s;
    4. o `xcodebuild` roda com `env TEST_RUNNER_STARSONIC_REGISTRADOR_PORTA=<porta> TEST_RUNNER_STARSONIC_REGISTRADOR_SENHA=<senha> TEST_RUNNER_STARSONIC_EXIGIR_REGISTRADOR=${STARSONIC_EXIGIR_REGISTRADOR:-0}`. São variáveis de ambiente do `xcodebuild`, não ajustes de build; o XCTest as recebe sem o `TEST_RUNNER_`.

    O job `app` do `ios.yml` passa `STARSONIC_EXIGIR_REGISTRADOR=1`.
  - **O `TestSupport.swift`:**
    - `RecordingPage: PageSink`: os JSON na fila principal, e `states()` com os `state` lidos pelo `JSONSerialization`;
    - `RecordingOpener: URLOpening`;
    - `waitUntil(timeout:_:)`, que roda a fila principal até a condição valer;
    - `TempFolder` e `testProfile(port:)`: o `CoreHost.builtInProfile()` com o `porta=5060` trocado pela porta do registrador, como nos testes do Linux;
    - `registrarEnvironment() throws -> (port: Int, password: String)`: sem a variável, `XCTSkip("sem o registrador falso: rode build/ios/testar.sh")`, ou `XCTFail` com o `STARSONIC_EXIGIR_REGISTRADOR=1`.

    Cada teste que sobe um núcleo o desce no `tearDown`: o laço da libre é um por processo.

- [ ] **Step 1: Write the failing tests**

  `KeychainCipherTests` (o `SystemKeychain` com um `service` próprio por teste, apagado no `tearDown`):
  - `testATextComesBackAfterSealing`: o `protect("senha-de-teste")` é diferente do texto, e o `unprotect` dele devolve o texto.
  - `testSealingTwiceGivesDifferentTexts`.
  - `testABrokenTextDoesNotOpen`: `unprotect("xyz") == nil`, e o base64 de 40 bytes aleatórios também.
  - `testTheKeyStaysInTheKeychainForAnotherInstance`: o selado por uma instância abre noutra, com o mesmo `service`.
  - `testTheKeyIsOnlyForThisDeviceAfterTheFirstUnlock`: o `SecItemCopyMatching` com o `kSecReturnAttributes` dá o `kSecAttrAccessible == kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, e o `kSecAttrSynchronizable` não é true.
  - `testALockedKeychainNeverCreatesAnotherKey` (Review Focus 1): um `FakeKeychainStore` que lê `.failed(errSecInteractionNotAllowed)` dá `protect == nil`, `unprotect(qualquer) == nil` e `store.addCount == 0`. Com `.notFound`, o primeiro `protect` faz um `add` só.

  `DataFolderTests`:
  - `testTheFolderIsStarsonicInsideApplicationSupport`: `prepare(base: tmp)` dá `tmp/Starsonic`, uma pasta.
  - `testTheFolderAsksForProtectionUntilTheFirstUnlock`: um `FileManager` espião (subclasse que guarda os atributos do `createDirectory`) recebe `[.protectionKey: .completeUntilFirstUserAuthentication]`.

  `CoreHostTests` (o perfil embutido, uma pasta temporária, o `nullAudio` e o `KeychainCipher` de teste):
  - `testTheBuiltInProfileOpensTheCore`: o `CoreHost(... profile: CoreHost.builtInProfile() ...)` não lança.
  - `testReadyAnswersWithTheIphoneState`: depois do `send("{\"v\":1,\"cmd\":\"ready\"}")`, o `RecordingPage` tem um estado com `plataforma == "ios"` e `tela == "entrar"`, em até 10 s.
  - `testTheSupportLinkGoesToTheDialer`: depois do `send` de `{"v":1,"cmd":"openExternal","url":"tel:+551150603000"}`, o `RecordingOpener` recebe `tel:+551150603000` em até 5 s.
  - `testBeingInFrontReachesThePage`: `setInFront(true)` dá o `{"v":1,"type":"janela","frente":true}` no `RecordingPage`.

  `RegistrarTests` (o `registrarEnvironment()`, o `testProfile(port:)` e o ramal `2001`):
  - `testEntrarRegistersOnTheFakeRegistrar`: o `login` dá `conta.status == "conectado"` em até 15 s.
  - `testTheSavedAccountRegistersAgainWithoutThePassword` (Review Focus 5):
    1. depois do Entrar, o `shutdown`;
    2. um `CoreHost` novo na mesma pasta e com o mesmo `service` do Keychain;
    3. o `ready` dá `conta.status == "conectado"` e `entrar.pedeSenha == false`;
    4. o `contas.json` não tem a senha.
  - `testSairGoesBackToEntrar`: o `removeAccount` dá `tela == "entrar"`.

  O mínimo para compilar:
  - o `SSCore.mm` com o `init` que devolve `nil` e um `NSError`;
  - o `KeychainCipher` que devolve `nil`;
  - o `DataFolder.prepare` que lança;
  - o `CoreHost` que repassa o erro.

- [ ] **Step 2: Push the red run**

  ```bash
  git add ios build/ios/testar.sh .github/workflows/ios.yml
  git commit -m "test(iphone): o núcleo dentro do app (vermelho)"
  git push
  ```
  Expected: o `app` falha nos 15 testes novos, e os 5 do `BundleTests` passam.

- [ ] **Step 3: Implement** o `SSCore.mm`, o `KeychainCipher`, o `DataFolder`, o `CoreHost`, o `SystemURLOpener` e o `AppDelegate`, com o contrato do Interfaces.

- [ ] **Step 4: Push the green run**

  ```bash
  git add ios
  git commit -m "feat(iphone): o núcleo dentro do app, com a senha pelo Keychain e o Entrar no simulador"
  git push
  ```
  Expected:
  - o `ios` passa inteiro (20 testes), e os 3 do `RegistrarTests` rodam, sem nenhum pulado. Confira com o `xcrun xcresulttool get test-results tests` no `.xcresult`, ou no resumo do run;
  - o `app-intel` passa: o link com o XCFramework na fatia x86_64.

---

### Task 7: A tela (o WKWebView, a ponte, a abertura e a rede)

**Files:**
- Create: `ios/Starsonic/Web/WebViewController.swift`, `ios/Starsonic/Web/AppSchemeHandler.swift`, `ios/Starsonic/Web/BridgeScript.swift`
- Create: `ios/Starsonic/Core/NetworkWatcher.swift`
- Modify: `ios/Starsonic/App/SceneDelegate.swift` (a página e a frente), `ios/Starsonic/App/AppDelegate.swift` (o monitor de rede)
- Modify: `ios/project.yml` (a pasta `StarsonicPhoneTests/Fixtures/ponte-teste` como `type: folder` nos testes)
- Create: `ios/StarsonicPhoneTests/Fixtures/ponte-teste/index.html`, `ios/StarsonicPhoneTests/Fixtures/ponte-teste/ponte-teste.js`
- Test: `ios/StarsonicPhoneTests/AppSchemeHandlerTests.swift`, `BridgeTests.swift`, `AppFlowTests.swift`, `NetworkWatcherTests.swift`; o `TestSupport.swift` ganha o `TestWindow.show(_:) -> UIWindow`

**Interfaces:**
- Consumes: o `CoreHost` e o `PageSink` (Task 6), e a `SplashView` (Task 5).
- Produces:
  - **`AppSchemeHandler`** (`final class AppSchemeHandler: NSObject, WKURLSchemeHandler`):
    - `static let scheme = "starsonic-app"`, `static let host = "app"`, `init(root: URL)`;
    - `func fileURL(for url: URL) -> URL?`:
      - `nil` para outro esquema, outro host ou um caminho que, decodificado e padronizado (`standardizedFileURL`), sai da `root`;
      - `/` vale `/index.html`;
    - `static func mimeType(forExtension: String) -> String`:
      - `html` → `text/html; charset=utf-8`, `js` → `text/javascript; charset=utf-8` e `css` → `text/css; charset=utf-8`;
      - `json` → `application/json`, `txt` → `text/plain; charset=utf-8` e `svg` → `image/svg+xml`;
      - `png` → `image/png`, `woff2` → `font/woff2`, `wav` → `audio/wav` e `ico` → `image/x-icon`;
      - o resto, `application/octet-stream`;
    - a resposta, inteira dentro do `start`:
      - o `HTTPURLResponse` 200 com o `Content-Type`, o `Content-Length` e o `Cache-Control: no-store`, e depois os bytes;
      - o 404, sem corpo, para o que não existe ou não vale.
  - **`BridgeScript`:** `enum BridgeScript { static let messageHandler = "starsonic"; static let readyHandler = "starsonicPronto"; static let source: String }`. O `source` é este, exatamente. Ele é o contrato com o `bridge.ts`, e o `WKUserScript` roda no `.atDocumentStart`, só no quadro principal:
    ```js
    (() => {
      const ouvintes = new Set();
      window.chrome = window.chrome || {};
      window.chrome.webview = {
        postMessage(mensagem) { window.webkit.messageHandlers.starsonic.postMessage(JSON.stringify(mensagem)); },
        addEventListener(tipo, ouvinte) { if (tipo === 'message') ouvintes.add(ouvinte); },
        removeEventListener(tipo, ouvinte) { if (tipo === 'message') ouvintes.delete(ouvinte); },
      };
      window.__starsonicRecebe = (texto) => {
        for (const ouvinte of [...ouvintes]) {
          try { ouvinte({ data: texto }); } catch (erro) { console.error(erro); }
        }
      };
      const vigiarOPronto = () => {
        const avisar = () => {
          if (!document.body.hasAttribute('data-pronto')) return false;
          window.webkit.messageHandlers.starsonicPronto.postMessage(true);
          return true;
        };
        if (avisar()) return;
        const vigia = new MutationObserver(() => { if (avisar()) vigia.disconnect(); });
        vigia.observe(document.body, { attributes: true, attributeFilter: ['data-pronto'] });
      };
      if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', vigiarOPronto, { once: true });
      else vigiarOPronto();
    })();
    ```
  - **`WebViewController`** (`final class WebViewController: UIViewController, PageSink, WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler`):
    - **A criação:** `init(link: CoreLink?, uiRoot: URL = Bundle.main.url(forResource: "ui", withExtension: nil)!)`, com o `protocol CoreLink: AnyObject { func send(_ json: String) }` no mesmo arquivo. O `CoreHost` obedece a ele por uma extensão (o `send` da Task 6), e os testes da ponte passam um `FakeLink`.
    - **O que os testes leem:** `private(set) var webView: WKWebView!`, `private(set) var splash: SplashView!`, `private(set) var isReady: Bool` e `var onReady: (() -> Void)?`.
    - **A configuração do WKWebView:**
      - o `setURLSchemeHandler(AppSchemeHandler(root: uiRoot), forURLScheme: "starsonic-app")`, o script, e os dois `messageHandler` por um intermediário fraco (sem o ciclo do `WKUserContentController`);
      - o `scrollView.contentInsetAdjustmentBehavior = .never`, o `scrollView.bounces = false`, o `allowsLinkPreview = false` e o `isOpaque = false`;
      - no Debug com o iOS 16.4 ou mais novo, o `isInspectable = true`, para o Safari do Mac.
    - **A abertura:** carrega `starsonic-app://app/index.html` com a `splash` por cima e o WKWebView com `alpha = 0`. O `starsonicPronto` tira a `splash` (`isHidden = true`), põe o `alpha = 1`, marca o `isReady` e chama o `onReady`.
    - **O `starsonic`** leva o texto ao `link?.send`. Uma mensagem que não é texto fica fora.
    - **O `deliver(_ json:)`** roda `webView.callAsyncJavaScript("window.__starsonicRecebe && window.__starsonicRecebe(m)", arguments: ["m": json], in: nil, in: .page)`. Um erro (a página ainda carregando) não faz nada: o `ready` da página traz o estado inteiro.
    - **O `webViewWebContentProcessDidTerminate`:** a `splash` volta, `isReady = false` e a página recarrega.
    - **A navegação:**
      - no quadro principal, o `decidePolicyFor` só deixa o esquema `starsonic-app` com o host `app`. O resto é `.cancel`: os links de fora vão pelo `openExternal` do núcleo. Os quadros internos seguem o CSP da página;
      - o `createWebViewWith` devolve `nil`.
    - **A barra e a tela:** o `preferredStatusBarStyle` é o `.lightContent`, e o `supportedInterfaceOrientations` é o `.portrait`.
  - **`NetworkWatcher`:** `final class NetworkWatcher { init(onChange: @escaping (Bool) -> Void); func start(); func stop(); static func isUsable(_ status: NWPath.Status) -> Bool }`, com o `NWPathMonitor` numa fila própria. Só o `.unsatisfied` é sem uso.
  - **As cenas e o app:**
    - o `SceneDelegate`, fora do XCTest: a janela com um `WebViewController(link: appDelegate.coreHost)`, e `coreHost.page = ` ele. O `sceneDidBecomeActive` faz o `setInFront(true)`, e o `sceneWillResignActive`, o `setInFront(false)`;
    - o `AppDelegate`: depois do `start()`, o `NetworkWatcher { usable in host.setNetworkPathUsable(usable) }.start()`.
  - **A página de teste** (`Fixtures/ponte-teste`, sem CSP):
    - o `index.html` carrega o `ponte-teste.js`;
    - logo no começo, o script guarda `window.__tipoDoShim = typeof window.chrome?.webview?.postMessage`;
    - assina o `message`. A cada mensagem: guarda o `typeof event.data` e o texto em `window.__recebidas`, põe o `document.body.dataset.pronto = ''` numa mensagem com `"type":"state"` e manda de volta `{"v":1,"cmd":"eco","recebido":<o texto>}`;
    - assina e desassina o `sharedbufferreceived` com um ouvinte que lança;
    - manda `{"v":1,"cmd":"ready"}` no fim.

- [ ] **Step 1: Write the failing tests**

  `AppSchemeHandlerTests`: um `FakeSchemeTask: NSObject, WKURLSchemeTask` guarda a resposta, os bytes e o fim. A `root` é uma pasta temporária com `index.html`, `app.js`, `estilo.css`, `fonte.woff2`, `toque.wav` e `assets/licencas-ios.txt`, e com o `segredo.txt` um nível acima dela.
  - `testTheRootServesIndexHtml`: `starsonic-app://app/` dá 200, `text/html; charset=utf-8` e os bytes do `index.html`.
  - `testEachFileTypeHasItsMimeType`: `.js`, `.css`, `.woff2`, `.wav` e `.txt` com os tipos do Interfaces.
  - `testAMissingFileIs404`.
  - `testPathsOutsideTheUIFolderAre404` (Review Focus 4): `starsonic-app://app/../segredo.txt`, `starsonic-app://app/%2e%2e/segredo.txt` e `starsonic-app://app/assets/../../segredo.txt` dão 404, e nenhum byte do `segredo.txt` sai.
  - `testAnotherHostIs404`: `starsonic-app://outro/index.html`.

  `BridgeTests` (o `WebViewController` com a `uiRoot` da página de teste, um `FakeLink` e o `TestWindow.show`):
  - `testTheShimExistsBeforeThePageScripts`: `window.__tipoDoShim == "function"`.
  - `testThePageSendsCommandsAsJsonText`: o `FakeLink` recebe exatamente o texto `{"v":1,"cmd":"ready"}`.
  - `testTheHostDeliversMessagesAsText`: o `deliver("{\"v\":1,\"type\":\"state\",\"state\":{}}")` faz o eco chegar ao `FakeLink` com o mesmo texto em `recebido`, e `window.__recebidas[0].tipo == "string"`.
  - `testOnlyMessageListenersAreCalled`: o ouvinte do `sharedbufferreceived` nunca roda (a página registra um contador), e o eco chega.
  - `testTheLogoStaysUntilThePageIsReady`:
    1. antes do `deliver`: `splash.isHidden == false`, `webView.alpha == 0` e `isReady == false`;
    2. depois do `deliver` do `state`: `splash.isHidden == true`, `webView.alpha == 1` e o `onReady` chamado.
  - `testWebContentCrashReloadsBehindTheLogo` (Review Focus 3):
    1. pronto;
    2. `vc.webViewWebContentProcessDidTerminate(vc.webView)`;
    3. `splash.isHidden == false` na hora;
    4. o `FakeLink` recebe o segundo `{"v":1,"cmd":"ready"}`;
    5. depois do `deliver` do `state`, pronto de novo.
  - `testThePageIsASecureContextWithWebCrypto`: `window.isSecureContext && typeof crypto.subtle === 'object'` é `true`. É o que o chat do plano 3 pede.
  - `testNavigationOutsideTheAppIsBlocked`: depois de `location.href = 'https://example.com/'`, a `webView.url` continua com o esquema `starsonic-app`, 1 s depois.

  `AppFlowTests` (a página de verdade do `Bundle.main`, o `CoreHost` de verdade com o `nullAudio`, uma pasta temporária e o Keychain de teste, como as cenas montam):
  - `testTheRealPageGetsReadyOnTheEntrarScreen`:
    - em até 30 s: `isReady`;
    - o `document.querySelector('.win')?.dataset.plataforma == "ios"`;
    - o `document.body.innerText` tem `Ramal no iPhone`;
    - a captura do `webView.takeSnapshot` vai como `XCTAttachment` de nome `tela-entrar-iphone`, com o `lifetime = .keepAlways`.

  `NetworkWatcherTests`:
  - `testOnlyAnUnsatisfiedPathIsUnusable` (Review Focus 2): `isUsable(.unsatisfied) == false`, e `isUsable(.satisfied)` e `isUsable(.requiresConnection)` são `true`.

  O mínimo para compilar:
  - o `AppSchemeHandler` que responde 404 a tudo;
  - o `WebViewController` sem carregar nada;
  - o `BridgeScript.source = ""`;
  - o `NetworkWatcher.isUsable` que devolve `false`.

- [ ] **Step 2: Push the red run**

  ```bash
  git add ios
  git commit -m "test(iphone): a tela do app do iPhone (vermelho)"
  git push
  ```
  Expected: o `app` falha nos 15 testes novos, e os 20 de antes passam.

- [ ] **Step 3: Implement** o `AppSchemeHandler`, o `BridgeScript`, o `WebViewController`, o `NetworkWatcher`, o `SceneDelegate` e o `AppDelegate`, com o contrato do Interfaces.

- [ ] **Step 4: Push the green run**

  ```bash
  git add ios
  git commit -m "feat(iphone): a tela do app do iPhone (o WKWebView, a ponte, a abertura e a rede)"
  git push
  ```
  Expected: o `ios` passa inteiro (35 testes, com os 3 do registrador rodando), o `check_branding` dá `ok`, e o artefato `capturas-ios` tem a `tela-entrar-iphone`.

- [ ] **Step 5: Look at the capture**: baixe o artefato com o `gh run download <id> -n capturas-ios -D /home/claude/entrega/capturas-ios` e abra a imagem.
  Expected: a tela Entrar do iPhone ("Ramal no iPhone"), em pé, sem a barra de título do Windows e sem nada embaixo do relógio ou da barra de baixo.

---

### Task 8: Os documentos (o roteiro do iPhone, a ponte e a spec)

**Files:**
- Create: `docs/teste-manual-ios.md`
- Modify: `docs/ponte-windows.md` (a seção "O hospedeiro do iPhone", depois de "O modo iPhone (etapa 2)")
- Modify: `docs/superpowers/specs/2026-10-29-starsonic-phone-iphone-design.md` (a seção "17. Como ficou (etapa 2, parte 2: a base do app)")

**Interfaces:**
- Consumes: tudo das Tasks 1 a 7, e as escolhas e os `Ruling:` do ledger.

- [ ] **Step 1: Write `docs/teste-manual-ios.md`**, no formato do `docs/teste-manual-android.md` (as tabelas com `#`, `Passo`, `Resultado esperado` e as colunas `I1` e `I2`; "ramais e senhas de teste ficam fora do repositório"):
  - **"0. Como preparar o Mac":**
    1. o Xcode 26.3, da página de downloads da Apple;
    2. `bash build/ios/build-deps.sh work/ios-deps ios/Dependencias`;
    3. `bash build/ios/gerar-projeto.sh`;
    4. abrir o `ios/StarsonicPhone.xcodeproj`;
    5. o `ios/Config/Local.xcconfig`, com o aviso do identificador (o `br.com.starsonic.phone.teste` com o Apple ID grátis);
    6. no iPhone: os Ajustes → Geral → VPN e Gerenciamento de Dispositivos → confiar no desenvolvedor. Com o Apple ID grátis, o app vence em 7 dias.
  - **"1. Instalação e abertura":**
    - o ícone e o nome "Starsonic";
    - a abertura azul com o símbolo e depois a tela Entrar, em pé;
    - nada embaixo do entalhe;
    - o "Precisa de ajuda?" abre o discador.
  - **"2. Entrar e Sair":** num ramal de teste por UDP e num por TCP:
    - a mensagem da senha errada;
    - "Conectado";
    - o app fechado (tirado da lista) e aberto de novo registra sem pedir a senha;
    - o Sair volta à tela Entrar.
  - **"3. A rede":**
    - o Wi-Fi para o 4G e de volta, com o app na frente: volta a "Conectado" em poucos segundos;
    - o modo avião ligado ("Sem internet") e desligado;
    - uma rede só IPv6, se houver (15.10, itens 1 a 3).
  - **"4. O diagnóstico":** pelo Mac (o Xcode → Window → Devices and Simulators → o app → Download Container), o `diagnostico.log`:
    - tem a linha `dados: protecao NSFileProtectionCompleteUntilFirstUserAuthentication`;
    - tem o User-Agent `Starsonic Phone iOS/1.0.0`;
    - não tem a senha.
  - **"5. A página":**
    - com o app em segundo plano por muito tempo (ou depois de abrir vários apps pesados), a volta mostra o logo e depois a tela, sem tela branca;
    - o Safari do Mac (Desenvolver → o iPhone) inspeciona a página no build Debug.
  - **Os itens da 16.5 que valem já** (a agenda fica para o plano 3):
    - o toque nas bordas das áreas de 44 px no iOS 16.0 a 16.3;
    - o `:hover` preso;
    - os avisos de licença.

- [ ] **Step 2: Write the section "O hospedeiro do iPhone" in `docs/ponte-windows.md`**:
  - a origem `starsonic-app://app` e o `AppSchemeHandler` (os tipos, o 404 e o "nada fora da pasta `ui`");
  - o objeto da ponte (o texto JSON nos dois sentidos, só o evento `message`, e o `__starsonicRecebe`);
  - o aviso do `data-pronto` (o `starsonicPronto`);
  - a recarga da página que o iOS mata (o `ready` de novo);
  - o `deliver` que cai antes da página, sem problema;
  - os ganchos ligados neste plano: o `post`, o `log` (o `diagnostico.log`, com o formato do Windows) e o `openUrl`. Os outros ficam para os planos 2 e 3, e um vazio não faz nada;
  - a rede (a regra do `SetNetworkPath`);
  - a janela na frente (as cenas).

- [ ] **Step 3: Write section 17 of the spec**, "Como ficou (etapa 2, parte 2: a base do app)", no formato das seções 15 e 16:
  - o plano e a data;
  - as escolhas deste plano, com o custo de cada uma, e os `Ruling:` do ledger;
  - o que o aparelho confere (a Task 8, Step 1, e os itens 1 a 3 da 15.10);
  - o que os planos 2 e 3 ligam: os ganchos que faltam, o `audiounit` com a sessão de áudio e o `didActivate` do CallKit, e a "fonte de silêncio" da 15.5;
  - o que fica para depois: os minors adiados da revisão final.

  A tabela da seção 14 ganha a linha da parte 2 em três planos.

- [ ] **Step 4: Check the documents against the code**

  Run: `grep -n "starsonicPronto\|__starsonicRecebe\|starsonic-app://app" docs/ponte-windows.md ios/Starsonic/Web/BridgeScript.swift ios/Starsonic/Web/AppSchemeHandler.swift | wc -l`
  Expected: pelo menos 6 linhas: os três nomes nos documentos e no código.

  Confira, também à mão, que cada texto e cada linha de diagnóstico citada no roteiro existe no código (`grep -rn "dados: protecao" ios/`) e que nenhuma senha de verdade aparece (`grep -rni "senha" docs/teste-manual-ios.md`: só as instruções).

- [ ] **Step 5: Commit**

  ```bash
  git add docs/teste-manual-ios.md docs/ponte-windows.md docs/superpowers/specs/2026-10-29-starsonic-phone-iphone-design.md
  git commit -m "docs(iphone): o roteiro do iPhone, o hospedeiro na ponte e o que ficou da base do app"
  git push
  ```

---

## No fim

- [ ] **As provas, sobre a branch inteira**

  Run: `cmake --build build-iphone-tests -j 2 && build-iphone-tests/iphone_tests && cmake --build build-desktop-tests -j 2 && build-desktop-tests/desktop_tests && python3 build/check_source_text.py`
  Expected: PASS (24 e 647 casos) e `ok`

  Run: `cmake -S tests/phone -B build-phone-baresip -DBARESIP_PREFIX="$PWD/baresip-linux" && cmake --build build-phone-baresip -j 2 && ctest --test-dir build-phone-baresip --output-on-failure`
  Expected: PASS (o motor não mudou)

  Run: `env -u GITHUB_ACTIONS python3 -m unittest discover -s tests/python`
  Expected: OK

- [ ] **O GitHub:** no último commit da branch, o `build`, o `ios` (os jobs `bibliotecas`, `app` e `app-intel`) e o `android` passam.

- [ ] **A captura para o responsável:** a `tela-entrar-iphone.png` do artefato `capturas-ios`, mandada no chat: é o app do iPhone abrindo no simulador.

- [ ] **A entrega:** o documento `starsonic-phone/iphone-base-do-app-entrega.md` no Project, em português simples, com:
  - o que foi feito;
  - as escolhas e os `Ruling:`, com o custo de cada uma;
  - as provas;
  - o que o responsável precisa para o plano 2: o Mac ligado a esta conversa, o Xcode 26.3 e um iPhone de teste com um ramal de teste;
  - os minors adiados.
