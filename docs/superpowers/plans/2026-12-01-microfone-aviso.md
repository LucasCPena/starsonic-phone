# O microfone que não abre — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** quando o Windows recusa o microfone, o motor tenta os outros microfones. Se nenhum abrir, o app mostra um aviso amigável em vez de a ligação sumir. E o alto-falante "padrão" deixa de virar o número do microfone padrão.

**Architecture:** a recusa é detectada no motor (`starsonic/phone`), no `makeCall` e no atender. O motor troca o dispositivo de captura e tenta de novo. Se todos falharem, avisa o ouvinte por um `OnMicrophoneProblem()` novo, com corpo vazio por padrão, como o `OnCameraProblem`. O núcleo (`DesktopApp`) transforma esse aviso num toast, pelo mesmo caminho do `HandleCameraProblem`. Não há comando nem mensagem nova na ponte.

**Tech Stack:** C++17 (pjsua2 2.17), doctest (`tests/phone` e `tests/desktop`, no Linux).

**Spec:** `docs/superpowers/specs/2026-12-01-starsonic-phone-microfone-aviso-design.md`

## Global Constraints

- **O texto do aviso, letra por letra:** "Não deu para usar o microfone. Confira se ele está conectado e tente de novo. Se continuar, chame o suporte."
- **A escolha da pessoa:** o microfone que a pessoa escolheu nas Configurações não muda por causa da tentativa. A tentativa vale só para aquela ligação.
- **Os padrões do PJSIP:** o microfone padrão é `-1` (`PJMEDIA_AUD_DEFAULT_CAPTURE_DEV`). O alto-falante padrão é `-2` (`PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV`).
- **O que vai para o diagnóstico:** os nomes dos dispositivos podem ir. Nada da ligação além do que já vai hoje.
- **O Android:** o motor é o mesmo do Android. O `OnMicrophoneProblem` tem corpo vazio por padrão, e o build do Android continua passando.
- **O iPhone:** no modo iPhone, o núcleo ignora o aviso, como faz com o da câmera (`if (IPhone()) return;`).
- **O repositório é público:** os nomes dos fabricantes que aparecem no diagnóstico do cliente não entram em nenhum arquivo.

## Review Focus

1. **Atender com o microfone recusado.** Quem atende não pode ficar numa ligação muda, nem ver a ligação sumir sem aviso. A tentativa e o aviso valem no atender também (Task 1, teste do atender).
2. **A escolha da pessoa sobrevive.** Depois de uma ligação que usou outro microfone, a próxima começa pela escolha das Configurações (Task 1).
3. **Um alto-falante que não abre não diz "microfone".** O aviso só sai quando a captura falha (Task 1).
4. **O padrão "Padrão do Windows" do alto-falante.** Ele fica `-2` pelo `SetAudioDevices(-1, -1)` do núcleo e pelo `RefreshAudioDevices` (Task 1).
5. **O modo iPhone não manda o toast** (Task 2).

---

### Task 1: O motor tenta os outros microfones e avisa quando nenhum abre

**Files:**
- Modify: `starsonic/phone/SipEngine.h`: o `OnMicrophoneProblem()` no ouvinte, com o comentário de quando sai.
- Modify: `starsonic/phone/SipEngine.cpp`, `starsonic/phone/EngineCall.cpp` e os vizinhos do atender.
- Test: `tests/phone/test_engine_audio.cpp`.

**Interfaces:**
- Produces: `virtual void OnMicrophoneProblem() {}` em `SipEngineListener`.
  - Sai uma vez por ligação que não saiu, ou não foi atendida, porque nenhum microfone abriu.
  - Chega na thread dos eventos do motor, como o `OnCameraProblem`.

- [ ] **Step 1: Escreva os testes que falham** (em `tests/phone/test_engine_audio.cpp`)

Os testes usam um driver de som de teste (`pjmedia_aud_register_factory`) com três microfones: o primeiro não abre e devolve um erro da faixa de entrada do WMME (`PJMEDIA_AUDIODEV_WMME_IN_ERROR_START + 11`), os outros dois abrem. E um alto-falante que abre.

```cpp
TEST_CASE("a call goes out on the next microphone when the chosen one does not open");
// SetAudioDevices(<o que falha>, <o alto-falante>); Dial → a ligação sai (OnCallState chega a Calling/Confirmed);
// o diagnóstico tem a linha com o nome do que falhou e do que abriu; nenhum OnMicrophoneProblem.
TEST_CASE("no microphone opens: the call does not go out and OnMicrophoneProblem comes once");
// Os três microfones falham: Dial devolve -1; o ouvinte recebe um OnMicrophoneProblem.
TEST_CASE("answering tries the other microphones too");
// Uma ligação recebida; o microfone escolhido falha e o próximo abre: Answer dá certo. Todos falhando: o atender não
// fica mudo, a ligação não é atendida e sai um OnMicrophoneProblem.
TEST_CASE("the next call starts from the person's choice");
// Depois de uma ligação que saiu no segundo microfone, getCaptureDev() é de novo o escolhido.
TEST_CASE("a speaker that does not open says nothing about the microphone");
// Um erro da faixa de saída (PJMEDIA_AUDIODEV_WMME_OUT_ERROR_START + 11): nenhum OnMicrophoneProblem, como hoje.
TEST_CASE("the default speaker stays the default playback device");
// SetAudioDevices(-1, -1) → getPlaybackDev() == PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV (-2);
// RefreshAudioDevices() com os padrões → getCaptureDev() == -1 e getPlaybackDev() == -2.
```

- [ ] **Step 2: Rode e veja falhar.** Rode `cmake -S tests/phone -B work/build-phone -DPJPROJECT_PREFIX="$PWD/work/pj-linux" && cmake --build work/build-phone -j2 && work/build-phone/phone_tests -tc="*microphone*,*speaker*,*answering*,*next call*"`. O pjproject do Linux já está montado em `work/pj-linux`. No GitHub, esses testes rodam no workflow `android`. Esperado: FAIL, porque o motor não tenta outros microfones e o alto-falante padrão vira `-1`.

- [ ] **Step 3: Implemente.**
  - Uma função que reconhece o erro de captura: a faixa de entrada do WMME e os erros genéricos de abrir a captura do `pjmedia-audiodev`.
  - No `Dial` e no atender, com esse erro, tente cada outro microfone da lista (`ListAudioDevices`, com `capture`), na ordem dela, e devolva a escolha da pessoa no fim.
  - Na falha de todos, o `OnMicrophoneProblem()`.
  - O padrão do alto-falante é `PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV` no `SetAudioDevices`, no `IdOf` (para `capture = false`) e no `RefreshAudioDevices`.

- [ ] **Step 4: Rode e veja passar, com a suíte do motor inteira.** Esperado: tudo passa.

- [ ] **Step 5: Commit** — `fix(motor): outro microfone quando o escolhido não abre, e o aviso quando nenhum abre`

---

### Task 2: O núcleo transforma o aviso num toast, e o roteiro e as notas da rc.2

**Files:**
- Modify: `starsonic/desktop/DesktopApp.h`, `starsonic/desktop/DesktopApp.cpp` e onde estão os textos dos toasts do som (junto do `kNoCamera`, em `DesktopAppVideo.cpp`, ou num lugar de som, se houver).
- Modify: `docs/teste-manual.md` (uma linha nova, numa seção "32. O microfone que não abre (0.5.0-rc.2)").
- Create: `notas/v0.5.0-rc.2.txt`, no formato da `v0.5.0-rc.1.txt`, com até 500 caracteres.
- Test: `tests/desktop/test_desktop_app.cpp`.

**Interfaces:**
- Consumes: `SipEngineListener::OnMicrophoneProblem()` (Task 1). O caminho dele até o `DesktopApp` é o mesmo do `OnCameraProblem`.
- Produces:
  - `void DesktopApp::OnMicrophoneProblem() override;`, que posta `HandleMicrophoneProblem()`;
  - o log `som: nenhum microfone abriu`;
  - o `Toast(kNoMicrophone)` com o texto das Global Constraints.

- [ ] **Step 1: Escreva os testes que falham.**

```cpp
TEST_CASE("no microphone becomes the friendly toast");
// O motor falso emite OnMicrophoneProblem → a ponte recebe {"v":1,"type":"toast","texto":"Não deu para usar o microfone.
// Confira se ele está conectado e tente de novo. Se continuar, chame o suporte."}, e o diagnóstico tem
// "som: nenhum microfone abriu".
TEST_CASE("the iPhone mode ignores the microphone problem");   // nenhum toast
```

- [ ] **Step 2: Rode e veja falhar.** Rode `cmake -S tests/desktop -B work/build-desktop -DCMAKE_BUILD_TYPE=Release && cmake --build work/build-desktop -j2 && work/build-desktop/desktop_tests`. Esperado: FAIL.

- [ ] **Step 3: Implemente**, no molde do `HandleCameraProblem`. Escreva também:
  - **A linha do roteiro:** no Windows, bloqueie o microfone em Configurações → Privacidade e segurança → Microfone e ligue. A ligação não sai, e aparece o aviso, com o texto acima. Depois, libere o microfone de novo e ligue: a ligação sai.
  - **As notas da rc.2:** "Quando o Windows não deixa usar o microfone, o app tenta os outros microfones e, se nenhum funcionar, avisa na tela." Mais a linha "Esta é uma versão de teste.".

- [ ] **Step 4: Rode e veja passar.**
  - A suíte do `desktop_tests` inteira.
  - `python3 build/check_source_text.py`.
  - A suíte da interface só se algum arquivo dela mudar. Esta task não deve mudar nenhum.

- [ ] **Step 5: Commit** — `fix(nucleo): o aviso do microfone que não abre, o roteiro e as notas da 0.5.0-rc.2`
