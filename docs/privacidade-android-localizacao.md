# Starsonic Phone (Android) — a localização do motorista na 0.2.1

A 0.2.1 é a primeira versão do app que pede a **localização do celular**. O app só a usa quando a empresa do motorista pede à Starsonic para ligar a localização e marca a pessoa, e só no expediente da empresa. Esta nota diz o que o app faz com a localização, para a Starsonic atualizar a política de privacidade do site (a página é da Starsonic; o app não traz uma política própria) e responder ao que as lojas vão perguntar. O que o servidor do chat faz com a posição está em `docs/privacidade-localizacao.md`, e o que a 0.2 já pedia (os contatos), em `docs/privacidade-android-0.2.md`.

**Quem decide é a empresa cliente:** quem é localizado e quem vê o mapa. Ela responde por avisar os motoristas, e a Starsonic guarda e repassa. Esta nota não é uma orientação jurídica.

## O que o app passa a acessar

- **A localização precisa** (permissão `ACCESS_FINE_LOCATION`, com a `ACCESS_COARSE_LOCATION`, que o Android exige junto).
- **A localização o tempo todo, com o app fechado** (permissão `ACCESS_BACKGROUND_LOCATION`). Sem ela, o Android não deixa o app começar a mandar sozinho, às 8:00, com o app fechado. No Android 9, o Android não separa essa permissão: lá, ela vale com a precisa.
- **O serviço em primeiro plano do tipo `location`** (permissão `FOREGROUND_SERVICE_LOCATION`). É o serviço do ramal, que já ficava de pé, e que passa a ter também esse tipo enquanto o celular manda a posição.
- O app não usa a biblioteca de localização do Google Play: a posição vem do próprio Android.
- **As permissões só são pedidas a quem a empresa marcou.** Antes do pedido do Android, o app mostra uma tela que explica (veja "A tela que explica"). Quem não é marcado nunca é perguntado.

## Quando o app usa a localização

- **Só no expediente da empresa** (os dias, o início, o fim e o fuso), e quem decide se é expediente agora é o servidor, pelo relógio dele. O app pergunta ao servidor ao abrir, ao ligar ao chat, quando a internet volta, a cada hora e na hora em que o expediente muda.
- **Só com tudo junto:** o celular ligado ao chat, a conta do celular entrada no chat, a localização ligada pela empresa, a pessoa marcada com "Manda a localização" e sem pausa do gerente. Faltando qualquer uma, o app não liga o GPS para a localização. Depois de trocar de conta, as marcas da pessoa de antes não valem para a nova: até o app entrar no chat como ela, o GPS fica desligado.
- **Fora do expediente, e na pausa, o app não liga o GPS e não manda nada.**
- **O motorista sabe quando é usada:** a notificação fixa do ramal diz "Localização ligada no expediente" enquanto o celular manda a posição, e o item Chat da empresa, em Configurações, mostra o expediente ("Localização no expediente: de segunda a sexta, das 8:00 às 18:00.") ou "Localização pausada pela empresa.".
- **O ritmo:** o app tira a posição a cada minuto. Ele a manda quando o celular andou 50 metros ou mais desde a última que mandou, ou quando a última que mandou já tem 2 minutos. O celular parado manda uma a cada 2 minutos.

## O que vai ao servidor

- **A posição:** a latitude (`lat`), a longitude (`lon`), a precisão em metros (`precisao`) e a idade da posição em milissegundos (`idadeMs`). A idade é contada no instante em que a posição é mandada. **Nada mais:** nem o endereço, nem a velocidade, nem a direção, nem o caminho.
- **Sem fila.** Se a internet cai, o app não guarda um caminho para mandar depois: guarda só a posição mais nova que não foi, e a manda com a idade verdadeira dela. Uma posição com mais de 10 minutos não é mandada, nem uma que o Android já tinha de antes de o app começar a mandar (de antes do expediente ou da pausa).
- **O aviso de localização desligada:** quando falta a permissão da localização precisa, a do tempo todo ou a localização do próprio celular está desligada, o app manda o aviso `semLocalizacao`, no lugar da posição. É só isso: o aviso não leva lugar nenhum, e o gerente vê "localização desligada no celular". Ele vai só no expediente, só de quem tem a marca e sem pausa, e no máximo a cada 2 minutos. Quando o celular não acha a posição (no Android 9 a 11, nem pelo GPS nem, depois dele, pela rede), o app não manda nada.
- **Ao ligar o celular ao chat** (o item Chat da empresa, que o técnico faz uma vez), o app manda:
  - o código da empresa, uma vez só: ele não fica guardado no celular, e depois de ligar só a chave do aparelho fica, cifrada pelo Keystore do Android;
  - o nome do aparelho (o que o Android dá a ele ou, sem isso, o fabricante e o modelo);
  - o ramal e o nome da conta ("Nome da conta" na tela Entrar), que a empresa vê no chat e no mapa. Quando a conta do celular muda, o app entra no chat de novo com o ramal e o nome da conta nova.
- **Para onde:** só ao servidor do chat da Starsonic, por HTTPS. O app não manda a posição a mais ninguém, e o servidor do chat não a manda a terceiros.

## Quem vê e quanto tempo fica

O que o servidor faz com a posição está em `docs/privacidade-localizacao.md`. Em resumo:

- **Quem vê:** só os PCs que a empresa marcou com "Mostra o mapa". O celular nunca vê a posição de ninguém, e a página de administração só diz há quanto tempo chegou a última posição.
- **Quanto tempo fica:** só a última posição de cada pessoa, só na memória do servidor, apagada no fim do expediente, na pausa, quando a pessoa ou o celular sai do chat, quando o celular passa para outra conta e quando o servidor reinicia.
- **No celular, a posição não fica:** ela só passa pela memória do app até ser mandada. O app não a grava em arquivo.
- **No diagnóstico** ("Enviar diagnóstico"), o app escreve só se a localização está ligada, por que ela parou (fora do expediente, pausada, sem permissão, localização desligada no celular, fora do chat, celular tirado do chat, serviço parado...) e a hora da primeira posição mandada depois de ligar e, depois, de uma a cada 10 minutos no máximo. Nunca a posição, o endereço, a chave, o código da empresa nem o texto de resposta do servidor.

## A tela que explica

Na primeira vez em que a pessoa está marcada, antes do pedido do Android, o app mostra a tela "A sua empresa ligou a localização", com estes itens:

1. No expediente, este celular manda onde ele está a cada minuto ou dois, também com o app fechado.
2. Os gerentes da empresa veem a posição num mapa, no PC.
3. Fora do expediente, o celular não manda nada.
4. A Starsonic guarda só a última posição e a apaga no fim do expediente.

E, embaixo: "Para isso, o Android vai pedir a sua permissão para usar a localização, também com o app fechado." Só o botão "Continuar" segue para o pedido, também quando a pessoa abre a tela Permissões pelas Configurações antes de ver a explicação. Até a explicação ser vista, nem a seção "Para a localização" das Permissões nem os avisos de localização da tela principal aparecem, por nenhum caminho (nem depois do Entrar). Essa tela é o "aviso em destaque" que a Google Play pede para a localização com o app fechado.

A tela é de cada pessoa: um celular que passa para outro motorista, com outra conta (outro ramal), mostra a explicação de novo, a ele.

## Como parar

1. **A empresa pede à Starsonic.** A localização é desligada, e a marca da pessoa é tirada, na página de administração do chat, que o técnico da Starsonic cuida. O técnico também tira o celular do chat (o "×" dele na página): o motorista não tem um botão para isso.
2. **O gerente pausa o motorista** no mapa do PC, para folgas e férias. O app para de mandar e só volta quando o gerente retoma.
3. **O motorista pode tirar a permissão de localização** no Android. O app para de mandar a posição, e o gerente passa a ver `localização desligada no celular` no lugar dela. O app avisa o que falta na faixa de avisos e na tela Permissões.

## O que a política de privacidade deve dizer (sugestão)

1. Dados tratados, só nas empresas que ligaram a localização e só dos motoristas que elas marcaram: a posição do celular durante o expediente (latitude, longitude, precisão e idade) e o aviso de que a localização do celular está desligada. Para ligar o celular ao chat: o nome do aparelho, o ramal e o nome da conta.
2. Finalidade: a empresa ver onde estão os motoristas, no expediente, para organizar o trabalho. Base legal e aviso aos motoristas: da empresa, que decide quem é localizado. A permissão do Android é do motorista e pode ser retirada a qualquer momento.
3. Quando: só no expediente, com a marca e sem pausa. Fora dele, o app não usa a localização, nem com o app fechado.
4. Quem vê: só os computadores que a empresa marcou. A Starsonic não vê a posição nas páginas dela, e só guarda e repassa.
5. Armazenamento: no celular, nada; no servidor, só a última posição, só na memória, apagada no fim do expediente (veja `docs/privacidade-localizacao.md`).
6. Como parar, como acima.

## Para as lojas

- **Google Play, localização com o app fechado** (a declaração da permissão `ACCESS_BACKGROUND_LOCATION` e do tipo `location` do serviço em primeiro plano):
  - o uso que se declara é o do motorista que a empresa localiza no expediente, e o recurso não funciona sem a localização com o app fechado, porque o celular manda sozinho no começo do expediente, com o app fechado e a tela apagada;
  - o vídeo da declaração mostra, nesta ordem: ligar o celular ao chat da empresa; a tela que explica; o pedido da localização e a escolha de "Permitir o tempo todo" nos ajustes; a notificação "Localização ligada no expediente"; e o mapa do PC com a posição;
  - a tela que explica já segue as regras do "aviso em destaque": ela vem antes do pedido do Android, e diz que o app usa a localização com o app fechado, no expediente, e para quê.
- **Google Play (Data safety):** declarar "Localização precisa" como dado coletado (enviado ao servidor da Starsonic), para a função do app, e não compartilhado com terceiros nem usado para anúncios. Dizer que ele só é guardado na memória e apagado no fim do expediente, e que a localização é opcional para o app (ela só vale para quem a empresa marcou). O que a 0.2 declarou dos contatos não muda.
- **App Store (quando houver iPhone):** "Precise Location" em Privacy Nutrition Labels, como coletada e usada só para a função do app, e a `NSLocationAlwaysAndWhenInUseUsageDescription` com o texto da tela que explica.
- A lista exata de permissões é conferida a cada build pelo `check_apk.py`.

## O que não mudou

Quem não é marcado não é localizado: o app não pede a permissão a ele e não manda posição nenhuma. Sem a localização ligada pela empresa, o app funciona como na 0.2. O app não tem analytics, não tem anúncios e não manda dados a terceiros.
