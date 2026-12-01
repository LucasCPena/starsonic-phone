# O microfone que não abre — especificação de design (curta)

- **Data:** 01/12/2026
- **Status:** pedido pelo responsável em 01/12/2026, às 09:52: "se o microfone não reconhecer, coloque uma mensagem falando sobre o microfone".
  - O texto foi pedido "mais amigável e menos técnico" às 10:05 ("os técnicos já vão saber como ver e tratar").
  - O texto abaixo foi proposto às 10:05. Às 10:06 ele seguiu para o assunto seguinte, sem pedir mudança.
- **Versão alvo:** 0.5.0-rc.2 do app do Windows.

## Por quê

Um cliente na 0.4.0-rc.2 não conseguiu ligar: a ligação caía na hora, sem nenhuma explicação.

O diagnóstico dele (01/12, 08:58) mostra o que acontece:
- o motor abre o alto-falante;
- o Windows recusa o microfone padrão (o "Wave mapper" de entrada) em todas as taxas de som, com o erro `450011`, que é a soma de `PJMEDIA_AUDIODEV_WMME_IN_ERROR_START` com `MMSYSERR_INVALPARAM`;
- o `makeCall` falha, e a ligação some.

O mesmo PC tinha um segundo microfone, o do headset USB. Com outro programa, no mesmo PC, a ligação funcionou.

## O que muda

1. **O motor tenta os outros microfones.**
   - Quando o `makeCall` (ou o atender) falha porque o dispositivo de som não abriu, o motor tenta de novo com cada um dos outros microfones da lista, na ordem dela.
   - O primeiro que abrir fica para aquela ligação. O diagnóstico ganha uma linha com o nome do que falhou e do que abriu.
   - Depois da ligação, a escolha da pessoa nas Configurações não muda.
2. **Nenhum microfone abriu: o aviso.**
   - A ligação não sai (ou não é atendida), como hoje.
   - O app mostra o aviso curto de sempre, o mesmo toast dos avisos da câmera, com o texto aprovado. A pessoa vê a mensagem em vez de uma ligação que some.
3. **O número do alto-falante padrão, depois de reler os dispositivos.**
   - Hoje, depois que o motor relê os dispositivos de som, o alto-falante "Padrão do Windows" fica com o número do microfone padrão (`-1`), quando devia ficar com `-2` (`PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV`). Está em `SipEngine.cpp`, `IdOf`/`RefreshAudioDevices`.
   - É só o número certo no motor. A PJSIP já troca o `-1` do alto-falante por `-2` ao abrir o som (`pjsua_aud.c`), então ninguém ouve diferença.

## O texto (o aviso curto)

> Não deu para usar o microfone. Confira se ele está conectado e tente de novo. Se continuar, chame o suporte.

## Abordagem

Uma só faz sentido. O motor já informa os problemas da câmera ao núcleo (`CameraProblem`, que vira o `HandleCameraProblem` e um toast). O microfone segue o mesmo caminho: um aviso do motor ao núcleo, e o núcleo manda o toast. Não há tela nova nem comando novo na ponte.

Para trás ficam duas outras ideias:
- **Um texto técnico, com o caminho da privacidade do Windows:** o responsável pediu um texto amigável.
- **Desligar a ligação com o código do erro na tela:** é técnico e não ajuda quem está ligando.

## Fora do escopo

- O Android. O motor é o mesmo, mas lá ele segue o caminho de antes: não tenta os outros microfones e não avisa. Os erros do Oboe são genéricos e não dizem se falhou o microfone ou o alto-falante, e tentar o som antes do 200 mudaria o momento em que o áudio abre. O app do Windows liga a tentativa e o aviso com a opção `tryOtherMicrophones` do motor; o Android não a liga, e a tela dele não ganha o aviso.
- Ler a privacidade do Windows para dizer se o microfone foi bloqueado. O texto é o mesmo nos dois casos.

## Como provar

- **Testes do motor (Linux):**
  - um microfone que não abre, com outro que abre: a ligação sai, e o diagnóstico diz qual abriu;
  - todos que não abrem: o motor avisa o núcleo, e o núcleo manda o toast com o texto acima;
  - o alto-falante padrão continua o padrão (`-2`) depois de reler os dispositivos.
- **No Windows:** a linha do roteiro do teste manual, com o microfone bloqueado na privacidade do Windows, mostra o aviso.
