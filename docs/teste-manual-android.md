# Teste manual do Starsonic Phone (Android)

Faça este roteiro antes de cada versão estável (spec §11.3), com a versão candidata (`android-vX.Y.Z-rc.N`). Use pelo menos dois celulares de marcas diferentes (ex.: Samsung e Motorola; um Xiaomi, se houver), com o Android 9 ou mais novo (de preferência um deles com o Android 14 ou mais novo), e dois ramais de teste: um num servidor por UDP e outro num servidor por TCP. Para as seções 11 a 17 (a 0.2, a 0.2.0-rc.2 e a 0.2.0-rc.3), mais dois ramais de teste na mesma central do ramal do celular (veja a seção 11). Para a seção 18 (a localização, 0.2.1-rc.1), um chat de teste e um PC com o mapa (veja o começo da seção). Para a seção 19 (o chat, 0.2.2-rc.1), dois celulares com esta versão e um PC com o app do Windows, ligados ao mesmo chat de teste (veja o começo da seção). Para a seção 21 (a versão da loja e a 0.3.0, 0.3.0-rc.1), o teste interno da Play Console e uma central local de teste (veja o começo da seção). Ramais e senhas de teste ficam fora do repositório. Para as ligações, tenha à mão outro telefone (o outro ramal, o Starsonic Phone no PC ou um celular comum).

Marque cada linha nas colunas A1 e A2 (um celular em cada); na seção 3, faça cada linha no Wi-Fi e no 4G (desligue o Wi-Fi para o 4G). Se algo não sair como o esperado, anote a versão, o celular, o passo e o que apareceu (de preferência com um print da tela) e mande o diagnóstico (Menu → Sobre → Enviar diagnóstico).

Versão testada: `__________`  Data: `__________`  Quem testou: `__________`

A1 (marca, modelo, Android): `__________`  A2: `__________`

## 1. Instalação pelo link e permissões

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 1.1 | No navegador do celular, abra a página do release no GitHub (`…/releases/tag/android-v<versão>`), baixe `StarsonicPhone-android-<versão>.apk` e abra o arquivo. | O Android avisa que o app vem de fora da loja e pede para permitir que o navegador instale apps ("Instalar apps desconhecidos"); depois de permitir, pede a confirmação da instalação. Se o Play Protect avisar que não conhece o app, "Mais detalhes" → "Instalar assim mesmo". | ☐ | ☐ |
| 1.2 | Termine a instalação e procure o app na tela inicial e na lista de apps. | Ícone azul com o fone branco e o anel ciano, com "Starsonic" embaixo. Em Configurações → Apps, o nome é "Starsonic Phone". | ☐ | ☐ |
| 1.3 | Abra o app. | Abertura azul com o ícone e depois a tela Entrar, em pé, com o logo no cabeçalho escuro (rc.2; o desenho está em 16.1). | ☐ | ☐ |
| 1.4 | Depois do primeiro Entrar (seção 2), siga a tela Permissões: "Permitir" em cada item e, no fim, "Continuar". | Notificações, microfone, tela cheia (Android 14 ou mais novo, quando o Android pedir) e uso de bateria sem restrição, cada um pela janela do próprio Android. Depois, o Teclado. | ☐ | ☐ |
| 1.5 | Num Xiaomi, Redmi ou POCO, ou num Samsung: siga o passo a passo da tela Permissões com "Abrir ajustes". | Xiaomi: ativar "Início automático" e, em "Economia de bateria", escolher "Sem restrições". Samsung: "Bateria" → "Sem restrições". Os nomes batem com os do MIUI/HyperOS ou do One UI do aparelho (anote os que não baterem). | ☐ | ☐ |
| 1.6 | Nas configurações do Android, tire uma de cada vez: as notificações, o microfone, a tela cheia e a isenção de bateria; volte ao app depois de cada uma. No fim, conceda tudo de novo. | A faixa mostra um aviso por vez, nesta ordem: "Permita as notificações para receber ligações.", "Permita o microfone para fazer e receber ligações.", "Permita a tela cheia para ver as ligações com o celular bloqueado.", "Libere o uso de bateria para receber ligações com o app fechado.". O botão "Abrir ajustes" abre o ajuste certo. | ☐ | ☐ |

## 2. Entrar

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 2.1 | Olhe a tela Entrar. | "Servidor (endereço ou IP)", "Protocolo" (UDP marcado), "Ramal", "Senha" (com o botão de mostrar), "Entrar" e "Precisa de ajuda? (11) 5060-3000" (rc.2: o desenho está em 16.1). Nenhum outro campo técnico (porta, proxy, codecs etc.). | ☐ | ☐ |
| 2.2 | Toque em "Precisa de ajuda? (11) 5060-3000". | O discador do celular abre com o número. | ☐ | ☐ |
| 2.3 | Toque em Entrar: com o Servidor vazio; com o endereço e a porta (ex.: `starcloud1-starsonic.com.br:5060`); com o ramal com espaço no meio (ex.: `20 01`); e com a senha vazia. | "Digite o endereço do servidor."; "Digite só o endereço do servidor, como starcloud1-starsonic.com.br."; "Digite só o número do ramal."; "Digite a senha." | ☐ | ☐ |
| 2.4 | Ramal certo com a senha errada. | "Ramal ou senha incorretos." e a tela continua aberta. | ☐ | ☐ |
| 2.5 | Endereço que não existe (ex.: `starcloud9-starsonic.com.br`). | "Não foi possível falar com o servidor. Confira o endereço e a sua internet." | ☐ | ☐ |
| 2.6 | No modo avião, tente entrar. | Uma mensagem de erro da tabela 11.1 (em geral "Não foi possível falar com o servidor. Confira o endereço e a sua internet."), sem código técnico além do "(código n)" previsto. | ☐ | ☐ |
| 2.7 | Internet de volta: entre com o ramal do servidor por UDP (Protocolo UDP), com espaços nas pontas e letras maiúsculas no endereço (ex.: ` Starcloud1-Starsonic.com.br `). | A tela Permissões (no primeiro Entrar) e depois o Teclado, com "Conectado · <servidor>" no cartão da conta (rc.2; antes, "<ramal>" na faixa). Na gaveta de notificações, a notificação fixa "Conectado (ramal <ramal>)", com "Starsonic Phone" no cabeçalho. | ☐ | ☐ |
| 2.8 | Menu → Configurações → o lápis de Editar conta (rc.2; antes, Menu (⋮) → Editar conta): entre com o ramal do servidor por TCP, com o Protocolo TCP. Depois, abra o Editar conta de novo e volte. | O Editar abre com o servidor, o protocolo e o ramal preenchidos e a senha vazia. Depois de Entrar: "Conectado · <servidor TCP>" (rc.2; antes, "<ramal TCP>"). No Editar seguinte, o Protocolo aparece como TCP. | ☐ | ☐ |
| 2.9 | No PABX (ou com o fornecedor), confira o User-Agent do registro. | `Starsonic Phone Android/<versão>`, e o servidor aceita o registro. Se a plataforma filtrar esse User-Agent, anote (o plano B é usar o do Windows). | ☐ | ☐ |

## 3. Ligar e receber

Faça cada linha no Wi-Fi e no 4G. A conta fica conectada com o processador acordado (decisão 6 da spec), também com a tela apagada.

| # | Passo | Resultado esperado | A1 Wi-Fi | A1 4G | A2 Wi-Fi | A2 4G |
|---|-------|--------------------|----------|-------|----------|-------|
| 3.1 | Com o app aberto, ligue pelo Teclado para outro ramal e para um número externo. | Chama, completa e o áudio passa nos dois sentidos. O botão Ligar é ciano (rc.2; antes, verde). A tela apaga ao encostar no rosto e volta ao afastar. | ☐ | ☐ | ☐ | ☐ |
| 3.2 | Com o app aberto, receba uma ligação. | Toca e mostra o nome do contato do celular, ou o número (e o nome, se o PABX mandar), com "Recusar" em vermelho e "Atender" em verde (rc.2: na tela cheia da recebida, o Atender é ciano; veja 16.16). Atende, e o áudio passa. | ☐ | ☐ | ☐ | ☐ |
| 3.3 | Saia do app (botão de início), use o celular e receba uma ligação. | A notificação de ligação aparece no alto da tela, com "Atender" e "Recusar"; atender abre a tela de chamada. | ☐ | ☐ | ☐ | ☐ |
| 3.4 | Tire o app da lista de apps recentes e receba uma ligação. | Toca do mesmo jeito; a notificação fixa continua. | ☐ | ☐ | ☐ | ☐ |
| 3.5 | Com a tela bloqueada, e depois com a tela apagada, receba uma ligação. | Tela cheia por cima da tela bloqueada, com "Atender" e "Recusar"; atende sem desbloquear. | ☐ | ☐ | ☐ | ☐ |
| 3.6 | Deixe o celular parado, com a tela apagada, por 1 hora, sem abrir o app. Ligue para o ramal. | Toca. | ☐ | ☐ | ☐ | ☐ |
| 3.7 | Reinicie o celular e desbloqueie, sem abrir o app. Ligue para o ramal. | A notificação fixa volta sozinha depois do primeiro desbloqueio, e a ligação toca. | ☐ | ☐ | ☐ | ☐ |
| 3.8 | Receba uma ligação com o celular no modo normal, no vibrar, no silencioso e no Não perturbe do Android (rc.2: não é o Não perturbe do app, da seção 16). | Toca e vibra conforme o modo do celular, como uma ligação comum. | ☐ | ☐ | ☐ | ☐ |
| 3.9 | Com uma ligação tocando, aperte o botão de volume. | O toque para, e o aviso no alto da tela continua. | ☐ | ☐ | ☐ | ☐ |
| 3.10 | Com uma ligação tocando, abra a cortina de notificações. | Anote se o toque para. | ☐ | ☐ | ☐ | ☐ |
| 3.11 | Deixe uma ligação tocar até o outro lado desistir. | Notificação "Ligação perdida de <contato ou número>" e a ligação no Recentes como perdida. | ☐ | ☐ | ☐ | ☐ |
| 3.12 | Recuse uma ligação. | Quem liga ouve ocupado; a ligação entra no Recentes como perdida. | ☐ | ☐ | ☐ | ☐ |
| 3.13 | No Recentes, toque numa ligação. | Liga de volta. O Recentes mostra número, data, hora e duração, das mais novas para as mais antigas. | ☐ | ☐ | ☐ | ☐ |
| 3.14 | Durante uma ligação, toque em "Transferir" e digite outro ramal do mesmo PABX com separadores (ex.: para o 2003, `20.03`, `20-03` ou `(20) 03`; dá para colar também). Toque em "Transferir". | A ligação passa para o ramal digitado: o app manda só o que importa (sem espaços, traços, pontos e parênteses). Se o PABX do teste não aceitar transferência, anote e pule. | ☐ | ☐ | ☐ | ☐ |
| 3.15 | Ligue para um ramal ocupado, para um número que não existe e para um que não atende. | A tela de chamada mostra por 2 s "Ocupado", "Número não encontrado" ou "Não atendeu" (outros códigos: "Não foi possível completar a ligação (código <n>)."). | ☐ | ☐ | ☐ | ☐ |
| 3.16 | Android 14 ou mais novo: com a tela apagada, atenda uma ligação pelo botão do fone Bluetooth, sem abrir a tela de chamada. | Anote se o outro lado ouve (o Android pode recusar o microfone com o app em segundo plano). | ☐ | ☐ | ☐ | ☐ |

## 4. Troca de rede e sem internet

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 4.1 | Sem ligação, troque do Wi-Fi para o 4G e depois de volta; em cada rede, ligue para o ramal. | O status volta a "Conectado · <servidor>" sozinho (rc.2; antes, "<ramal>"), e a ligação toca nas duas redes. | ☐ | ☐ |
| 4.2 | Com uma ligação em andamento, troque do Wi-Fi para o 4G. | Anote o que acontece (a ligação pode cair, o que é aceito na etapa 1). O registro volta sozinho. | ☐ | ☐ |
| 4.3 | Ligue o modo avião por 1 minuto e desligue. | Durante: o cartão da conta e a notificação fixa mostram "Sem internet · tentando de novo" (rc.2; antes, "Sem internet" na faixa). Depois: "Conectado · <servidor>", sem fazer nada. | ☐ | ☐ |
| 4.4 | Com o modo avião ligado, tente ligar. | "Sem conexão com o servidor. Tente de novo em instantes." e o app não liga. | ☐ | ☐ |

## 5. Durante a ligação

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 5.1 | Mudo; depois, tire o mudo. | O outro lado deixa de ouvir e volta a ouvir. | ☐ | ☐ |
| 5.2 | Viva-voz. Com um fone Bluetooth conectado, escolha "Celular", "Viva-voz" e "Bluetooth". | O áudio sai por onde foi escolhido; no Bluetooth, os dois lados se ouvem. | ☐ | ☐ |
| 5.3 | Espera; depois, Retomar. | O outro lado ouve a espera; o áudio volta ao retomar. | ☐ | ☐ |
| 5.4 | Transferir para outro ramal (digite o número). | A ligação passa para o outro ramal; no app, ela termina quando o PABX aceita a transferência. | ☐ | ☐ |
| 5.5 | Ligue para uma URA e use o Teclado da ligação. | A URA reconhece as teclas. | ☐ | ☐ |
| 5.6 | Desligar. | A ligação termina e entra no Recentes com a duração. | ☐ | ☐ |

## 6. Duas ligações por vez e as ligações do celular

A partir da 0.2 o ramal recebe uma segunda ligação (seção 11); a terceira ouve ocupado. Com uma ligação do celular (da operadora) em andamento, o ramal continua dando ocupado.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 6.1 | Durante uma ligação do ramal, ligue para o ramal de outro telefone. | Toca como segunda ligação (a faixa, seção 11); a primeira continua. Com duas ligações já no celular, a terceira ouve ocupado (11.12). | ☐ | ☐ |
| 6.2 | Durante uma ligação do celular (da operadora), ligue para o ramal. | Quem liga ouve ocupado; a ligação entra no Recentes como perdida. | ☐ | ☐ |
| 6.3 | Durante uma ligação do ramal, receba uma ligação do celular. | Anote o que acontece. | ☐ | ☐ |
| 6.4 | Com uma ligação do ramal tocando, receba uma ligação do celular. | Anote o que acontece. | ☐ | ☐ |
| 6.5 | Atenda a ligação do celular durante uma do ramal. | A do ramal vai para a espera ("Em espera"; o outro lado ouve a espera) e continua. Quando a do celular acaba: anote se ela volta sozinha ou se precisa de Retomar (15.4). | ☐ | ☐ |
| 6.6 | Com uma ligação do celular em andamento, tente ligar pelo app. | "Termine a ligação do celular para ligar pelo ramal." por 2 s, e o app não liga. | ☐ | ☐ |

## 7. Atualização de uma versão de teste para a seguinte

Use duas rc seguidas: a anterior, já publicada (ex.: `android-v0.1.0-rc.1`), e a seguinte (ex.: `android-v0.1.0-rc.2`). As rc procuram atualização no pre-release fixo `canal-teste-android`, que o workflow `android-release` atualiza a cada rc. Faça num Android 11 ou mais novo e, se houver, num Android 9 ou 10.

A ordem dos passos importa, por causa da regra dos 15 minutos da abertura e do "Agora não" de 24 h:

- Ao abrir, o app só confere o canal se a última verificação foi há 15 minutos ou mais. A primeira abertura depois de instalar sempre confere.
- A verificação conta (a próxima abertura que confere é 15 minutos depois) quando o canal responde sem versão nova, quando a pessoa toca em "Agora não" (ou fecha o aviso) e quando toca em "Atualizar" com uma ligação em andamento ou com o download começando.
- O "Agora não" (ou o aviso fechado) deixa de lado só aquela versão: ela volta 24 h depois. Uma versão mais nova que a deixada de lado aparece na abertura seguinte que conferir (15 minutos ou mais depois).
- Por isso, publique a rc seguinte **antes** de instalar a anterior: aberta com o canal ainda na anterior, ela só veria o aviso na abertura 15 minutos depois.
- Cada vez que o roteiro pede o aviso de novo, desinstale o app e instale a rc anterior outra vez. Isso zera a verificação, mas também apaga a conta (entre de novo), tira as permissões do app (depois de entrar, siga a tela Permissões de novo: sem a de notificações, por exemplo, a notificação do 7.11 não sai) e tira a permissão de instalar apps (o primeiro "Atualizar" depois disso leva de novo ao ajuste do Android).

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 7.1 | Publique a rc seguinte (tag `android-v…-rc.N+1`, ou Actions → android-release → Run workflow) e espere o workflow terminar. | O release da rc nova e o `canal-teste-android` têm o APK e o `versao-android.json` dela. | ☐ | ☐ |
| 7.2 | Desinstale o app (se estiver instalado) e instale a rc anterior pelo link da página dela (`…/releases/tag/android-v…-rc.N`). Abra, entre com o ramal e siga a tela Permissões. | Na tela principal, o aviso "Nova versão do Starsonic Phone disponível (<rc nova>). Atualizar agora?", com as notas, "Atualizar" e "Agora não". | ☐ | ☐ |
| 7.3 | Toque em "Agora não". Tire o app da lista de apps recentes e abra de novo, antes e depois de 15 minutos. | O aviso sai e não volta, nem depois dos 15 minutos (a mesma versão só volta 24 h depois). Menu → Sobre mostra a rc anterior. | ☐ | ☐ |
| 7.4 | Desinstale o app, instale a rc anterior de novo, abra, entre e siga a tela Permissões. Com o aviso na tela, receba uma ligação no ramal e atenda; com ela em andamento, volte ao app pelo ícone e toque em "Atualizar". Depois, desligue. | O aviso aparece de novo depois da reinstalação. Com a ligação: "Termine a chamada para atualizar." e nada mais acontece; depois da ligação, o aviso não volta. | ☐ | ☐ |
| 7.5 | Desinstale o app, instale a rc anterior de novo, abra, entre e siga a tela Permissões. Toque em "Atualizar". | O Android abre "Instalar apps desconhecidos" do Starsonic Phone (a reinstalação tirou a permissão). | ☐ | ☐ |
| 7.6 | Permita. No Android 11 ou mais novo, o app fecha: abra-o de novo. No Android 9 ou 10, volte ao app. | O aviso continua (no Android 11 ou mais novo, ele volta quando o app abre). | ☐ | ☐ |
| 7.7 | Ligue o modo avião e toque em "Atualizar". Depois, desligue o modo avião. | "Não foi possível baixar a atualização. Tentaremos de novo mais tarde.", e o app continua funcionando. O aviso não volta. | ☐ | ☐ |
| 7.8 | Desinstale o app, instale a rc anterior de novo, abra, entre e siga a tela Permissões. Toque em "Atualizar", permita a instalação de apps (como em 7.5 e 7.6) e, com o aviso de volta, toque em "Atualizar" de novo. | "Baixando atualização…" e depois a confirmação do Android; confirme a atualização. | ☐ | ☐ |
| 7.9 | Sem abrir o app, ligue para o ramal. Depois, abra o app e o Menu → Sobre. | A notificação fixa voltou sozinha depois da atualização, e a ligação toca. O Sobre mostra a rc nova; a conta continua lá, sem pedir a senha. | ☐ | ☐ |
| 7.10 | Menu → Sobre → Enviar diagnóstico. | As linhas "atualização:" estão no arquivo, sem endereços assinados (nada de `X-Amz-` ou `token=`). | ☐ | ☐ |
| 7.11 | (Opcional) Desinstale o app, instale a rc anterior de novo, abra, entre e siga a tela Permissões (a de notificações é a que importa aqui); sem responder ao aviso, saia do app (botão de início) e espere mais de 24 h. | A notificação "Atualizações" com a pergunta; tocar nela abre o app com o aviso. | ☐ | ☐ |
| 7.12 | (Quando houver versão estável) Com uma versão estável instalada (ex.: `0.1.0`), publique uma rc. | Nenhum aviso: a versão estável só olha o `canal-android`. | ☐ | ☐ |

## 8. Bateria

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 8.1 | Com a conta conectada e tudo concedido, carregue até 100 % e deixe o celular 24 h em espera, no uso normal do dia. Anote a carga no começo e no fim e o consumo do Starsonic Phone em Configurações → Bateria. | A1: `____` % em 24 h (app: `____` %). A2: `____` % em 24 h (app: `____` %). O responsável aprova o consumo (spec §3). | ☐ | ☐ |

## 9. Conta, menu e Sobre

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 9.1 | Toque no botão do menu, no canto direito do cabeçalho (rc.2; antes, o menu ⋮ da faixa). | "Configurações" e "Sobre" (rc.2: "Editar conta" e "Sair da conta" passaram para Configurações → Conta; veja 16.9). | ☐ | ☐ |
| 9.2 | Abra o Sobre. | "Starsonic Phone <versão>", "Licença GPL v3", "Usa o PJSIP (GPL v2 ou posterior) e o Opus (BSD).", o site, o WhatsApp, o telefone de suporte, o link do código-fonte e "Enviar diagnóstico". | ☐ | ☐ |
| 9.3 | No Sobre, toque no site, no WhatsApp, no telefone e no link do código-fonte. | O site abre no navegador; o wa.me abre o WhatsApp; o discador abre com (11) 5060-3000; o código-fonte abre no GitHub. | ☐ | ☐ |
| 9.4 | "Enviar diagnóstico" para o WhatsApp e, depois, para o Gmail. | O anexo chega e abre; a senha do ramal não aparece nele. | ☐ | ☐ |
| 9.5 | Durante uma ligação, Menu → Configurações → o lápis de Editar conta (rc.2) e toque em Entrar. | A ligação cai e vai para o Recentes; a conta registra de novo. | ☐ | ☐ |
| 9.6 | Menu → Configurações → Sair da conta (rc.2); toque em "Cancelar"; depois, Sair da conta de novo e "Sair". | Pede confirmação: "Sair da conta?" — "Este celular deixa de receber as ligações do ramal. Para entrar de novo, você vai precisar da senha.". "Cancelar" não muda nada; "Sair" volta à tela Entrar, a notificação fixa some e o Recentes continua. | ☐ | ☐ |
| 9.7 | Durante uma ligação, Menu → Configurações → Sair da conta (rc.2) → "Sair". | A ligação termina, e o app volta à tela Entrar. | ☐ | ☐ |
| 9.8 | Troque a senha do ramal no PABX com o app na frente; repita com o app em segundo plano (a recusa chega na renovação do registro, em até 5 min). | A tela Entrar abre com "Ramal ou senha incorretos." (com o app em segundo plano, quando ele é aberto). | ☐ | ☐ |
| 9.9 | Android 12 ou mais novo: transfira os dados para um celular novo (pela cópia do Android/Google ou pelo cabo do fabricante) e abra o app no celular novo. | A conta não vai junto: o app abre na tela Entrar. | ☐ | ☐ |

## 10. Marca

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 10.1 | Passe por todas as telas, avisos e notificações. | "MicroSIP" não aparece em lugar nenhum. | ☐ | ☐ |
| 10.2 | Use o app com o celular no modo claro e no escuro. | O app segue o modo do celular; o cabeçalho escuro com o logo "starsonic" em branco e ciano e o logo da tela Entrar não mudam. Ligar e Atender em ciano; Recusar e Desligar em vermelho (rc.2; antes, a faixa azul e o Ligar e o Atender em verde). O visual completo está na seção 16. | ☐ | ☐ |
| 10.3 | Com os ícones temáticos ligados (Android 13 ou mais novo), olhe o ícone na tela inicial; olhe também o ícone da notificação fixa. | O ícone temático (de uma cor só) e o da notificação (só branco) aparecem completos. | ☐ | ☐ |

## 11. Segunda ligação (0.2)

Para as seções 11 a 15, mais dois ramais de teste na mesma central do ramal do celular, cada um num telefone à mão (o Starsonic Phone no PC, um ATA ou outro celular): um faz de **cliente** e o outro de **colega**. Antes de começar, confirme com a Starsonic que a central entrega uma segunda ligação a um ramal que já está numa ligação (o limite de chamadas do ramal precisa ser 2 ou mais); se a central der ocupado na segunda, nada desta seção é do app — anote e peça o ajuste na central.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 11.1 | Com o app aberto, numa ligação com o cliente, receba a ligação do colega. | A faixa "Ligação de <nome ou número>" no alto da tela de chamada, com Atender e Recusar; em vez do toque, um bipe curto repetido (chamada em espera) e a vibração. A conversa com o cliente continua. | ☐ | ☐ |
| 11.2 | Toque em Atender na faixa. | O colega vira a ligação de cima (com o tempo); o cliente fica no cartão de baixo, "Em espera", e ouve a espera. Os botões passam a ser Mudo, Teclado, Viva-voz, Alternar, Juntar e Transferir (rc.2; antes, também o Espera); Nova ligação não aparece com duas ligações. | ☐ | ☐ |
| 11.3 | Toque em Alternar, duas vezes. | Os cartões trocam de lugar; quem está em cima tem o som e o outro ouve a espera. | ☐ | ☐ |
| 11.4 | Toque em Desligar com o colega em cima. | A ligação do colega acaba e a do cliente volta sozinha: o cartão "Em espera" some, o cliente fica em cima e o áudio volta sem tocar em nada. | ☐ | ☐ |
| 11.5 | Numa ligação, receba a segunda e toque em Recusar na faixa. | O colega ouve ocupado; a ligação entra no Recentes como perdida, sem notificação; a do cliente continua sem mudança. | ☐ | ☐ |
| 11.6 | Numa ligação, receba a segunda e deixe o colega desistir. | A faixa some; notificação "Ligação perdida de <contato ou número>" e a ligação no Recentes como perdida. | ☐ | ☐ |
| 11.7 | Saia do app (botão de início) numa ligação e receba a segunda. | A notificação de ligação aparece no alto (sem tela cheia, porque já há uma ligação), com o bipe de chamada em espera; Atender abre a tela de chamada com os dois cartões. | ☐ | ☐ |
| 11.8 | Numa ligação, receba a segunda e, com ela ainda tocando, o cliente desliga. | A segunda passa a tocar como uma ligação normal (toque completo e, com o app fora da tela, a tela cheia). | ☐ | ☐ |
| 11.9 | Numa ligação com o cliente, toque em Nova ligação, digite o ramal do colega (ou toque numa sugestão de contato) e toque em Ligar. | O cliente vai para a espera ("Em espera"); o teclado abre com as sugestões de contatos ao digitar; o cartão de cima mostra "Chamando…" até o colega atender. Enquanto chama, Alternar fica desabilitado. | ☐ | ☐ |
| 11.10 | Com as duas em andamento, o cliente (o de baixo, em espera) desliga. | O cartão de baixo some com "<nome ou número> desligou" por 2 s; a ligação de cima continua. | ☐ | ☐ |
| 11.11 | Com as duas em andamento, o colega (o de cima, ativo) desliga. | A ligação de cima acaba e a de baixo volta sozinha, com o áudio. | ☐ | ☐ |
| 11.12 | Com as duas em andamento, ligue para o ramal de um terceiro telefone. | O terceiro ouve ocupado; a ligação entra no Recentes como perdida e as duas continuam. | ☐ | ☐ |
| 11.13 | Com uma ligação só, em espera (botão Espera), receba a segunda. | A faixa aparece e Atender funciona: a nova fica em cima, a outra continua em espera. | ☐ | ☐ |
| 11.14 | Com uma ligação chamando (antes de o outro lado atender), receba uma ligação. | Quem liga ouve ocupado e a ligação entra no Recentes como perdida; a que chama continua. | ☐ | ☐ |

## 12. Transferência com consulta (0.2)

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 12.1 | Numa ligação com o cliente, toque em Transferir. | O campo do número com a busca nos contatos e os botões Consultar e Transferir agora. | ☐ | ☐ |
| 12.2 | Digite o ramal do colega e toque em Consultar. | O cliente vai para o cartão de baixo, "Em espera · transferência", e ouve a espera; o colega chama em cima ("Chamando…"); os botões são Concluir transferência, Alternar e Cancelar (rc.2; Concluir transferência e Alternar apagados até o colega atender). | ☐ | ☐ |
| 12.3 | O colega atende. Fale com ele e toque em Concluir transferência. | Com o colega em cima, os botões são Concluir transferência, Alternar e Cancelar. Ao concluir, as duas ligações saem do celular e a tela de chamada fecha; na central (ou nos dois telefones), o cliente e o colega ficam falando entre si. Anote se "<nome ou número> desligou" piscar por um instante antes de a tela fechar (depende da ordem em que a central desliga as duas; o resultado final tem de ser o mesmo). | ☐ | ☐ |
| 12.4 | Repita a consulta e toque em Alternar com o colega em cima; depois, Concluir transferência com o cliente em cima. | Alternar volta a falar com o cliente (o colega fica "Em espera"); Concluir funciona de qualquer um dos dois lados. | ☐ | ☐ |
| 12.5 | Repita a consulta e toque em Cancelar com o colega em linha. | A ligação do colega acaba e o cliente volta sozinho, sem o rótulo de transferência. | ☐ | ☐ |
| 12.6 | Repita a consulta e deixe o colega não atender (ou recuse no telefone dele). | O app volta ao cliente sozinho e mostra "<nome ou número do colega>: Não atendeu" (ou "Ocupado") por 2 s. | ☐ | ☐ |
| 12.7 | Repita a consulta e, com o colega em linha, o cliente desliga. | A consulta vira uma ligação normal com o colega: o rótulo sai, "<nome ou número> desligou" por 2 s, e a conversa com o colega continua. | ☐ | ☐ |
| 12.8 | Transferir → Transferir agora para um ramal que exista; depois, para um que não exista (ou que a central recuse). | O primeiro passa como na etapa 1 (a ligação sai do celular). O segundo: "O servidor não aceitou a transferência." por 2 s e a ligação continua. | ☐ | ☐ |
| 12.9 | Com duas ligações em andamento (sem consulta), toque em Transferir. | Só Transferir agora: Consultar fica desabilitado (já há duas ligações). | ☐ | ☐ |
| 12.10 | Repita a consulta e, com o colega chamando (sem atender), toque em Cancelar. | O colega para de chamar e o cliente volta sozinho. | ☐ | ☐ |

## 13. Conferência (0.2)

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 13.1 | Com o cliente e o colega em andamento (um em espera), toque em Juntar. | A tela vira "Conferência", com os dois nomes ou números e o tempo desde o Juntar; os três se ouvem. Os botões: Mudo, Teclado, Viva-voz, Separar e Desligar. | ☐ | ☐ |
| 13.2 | Fale os três por um minuto. Toque em Mudo e fale. | Ninguém ouve o celular enquanto está no mudo; os outros dois continuam se ouvindo. | ☐ | ☐ |
| 13.3 | Toque em Separar. | A tela volta aos dois cartões: a última ligação que entrou fica "Em espera" e a outra em cima, com o som. Juntar de novo refaz a conferência. | ☐ | ☐ |
| 13.4 | Na conferência, o colega desliga. | "<nome ou número> desligou" por 2 s e a ligação com o cliente continua como uma ligação normal, com o som. | ☐ | ☐ |
| 13.5 | Na conferência, toque em Desligar. | As duas ligações acabam (os dois telefones ouvem o fim) e a tela de chamada fecha; as duas entram no Recentes com a duração. | ☐ | ☐ |
| 13.6 | Na conferência, use o Teclado da ligação numa URA (um dos dois é uma URA). | Anote o que acontece: as teclas vão só para a ligação de cima. | ☐ | ☐ |
| 13.7 | Durante uma consulta (seção 12), procure o botão Juntar. | Não aparece: antes, Cancelar ou Concluir transferência. | ☐ | ☐ |
| 13.8 | Na conferência, olhe a notificação na gaveta. | A notificação fixa mostra "Ocupado · em ligação" (rc.2; antes, "Conectado (ramal <ramal>)"); nenhuma notificação do app Telefone do celular aparece por causa da conferência. | ☐ | ☐ |

## 14. Contatos (0.2)

Antes: grave no celular um contato com o número de um ramal de teste (sem DDD), um com um número externo com DDD (ex.: `(11) 5060-3000`) e um com o mesmo número externo com "+55" (ex.: `+55 11 5060-3000`), e um contato com dois números.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 14.1 | Abra a aba Contatos pela primeira vez e negue a permissão. | A janela do Android pede a permissão de contatos. Negada: o aviso "Permita o acesso aos contatos para ligar pelo nome." com o botão Permitir. Teclado e Recentes continuam funcionando só com números. | ☐ | ☐ |
| 14.2 | Toque em Permitir e conceda. (Se o Android não perguntar mais, o botão abre os ajustes do app: conceda lá e volte.) | A lista dos contatos do celular em ordem alfabética, com nome e números, e o campo "Buscar contato" em cima. | ☐ | ☐ |
| 14.3 | Busque por parte do nome e por parte do número. | A lista filtra nos dois casos. | ☐ | ☐ |
| 14.4 | Toque no contato do ramal de teste. | Liga para o ramal, sem prefixo (número curto). | ☐ | ☐ |
| 14.5 | Toque no contato externo com DDD e, depois, no com "+55". | Os dois ligam para o mesmo número: o "+55" sai e fica DDD + número (e o prefixo de linha externa na frente, se a central da Starsonic exigir e ele estiver no perfil). Confira na central o número discado. | ☐ | ☐ |
| 14.6 | Toque no contato com dois números. | A escolha do número; cada um liga. | ☐ | ☐ |
| 14.7 | Receba uma ligação do ramal gravado como contato, com o app na frente e com o app fora da tela; deixe uma tocar até perder. | O nome do contato (no lugar do número) na tela de chamada, na notificação de ligação, na notificação "Ligação perdida de <contato>" e no Recentes. | ☐ | ☐ |
| 14.8 | No Teclado, digite os primeiros dígitos do número de um contato. | Até três sugestões (nome e número) abaixo do número; um toque preenche o número já pronto para discar (sem o "+55"). | ☐ | ☐ |
| 14.9 | Numa ligação, receba a segunda do ramal gravado como contato. | A faixa "Ligação de <nome do contato>". | ☐ | ☐ |
| 14.10 | Nas configurações do Android, tire a permissão de contatos e volte ao app. | A aba Contatos mostra o aviso e o botão de novo; o resto do app segue; os Recentes voltam a mostrar os números. | ☐ | ☐ |
| 14.11 | Menu → Sobre → Enviar diagnóstico depois de usar os contatos. | Nenhum nome da agenda no arquivo (os números das ligações aparecem, como na etapa 1). | ☐ | ☐ |

## 15. Fone Bluetooth, viva-voz, ligações do celular, bateria e dados (0.2)

Repita as seções 11 a 13 com um fone Bluetooth conectado e, depois, no viva-voz. Além disso:

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 15.1 | Na conferência, aperte o botão de desligar do fone Bluetooth. | As duas ligações acabam (como o Desligar da tela): nenhum dos dois continua na linha. | ☐ | ☐ |
| 15.2 | Com duas ligações em andamento, use o comando de alternar do fone ou do kit do carro (segurar o botão, ou "trocar chamada"). | Os cartões trocam de lugar e o som passa para a outra ligação. Depois, Desligar a de cima: a outra volta sozinha. | ☐ | ☐ |
| 15.3 | Com duas ligações em andamento, receba e atenda uma ligação do celular (da operadora). Desligue a do celular. Toque em Alternar e depois em Juntar. | Durante a ligação do celular, as duas do ramal ficam em espera (os dois ouvem a espera) e nenhuma volta sozinha. Depois dela: Alternar dá o som a uma delas, e Juntar faz a conferência normalmente. | ☐ | ☐ |
| 15.4 | Numa ligação do ramal, atenda uma ligação do celular; desligue a do celular. | A do ramal vai para "Em espera" e continua. Quando a do celular acaba: anote se ela volta sozinha ou se precisa de Retomar; o áudio volta ao retomar. | ☐ | ☐ |
| 15.5 | Com duas ligações no celular e uma ligação do celular tocando, recuse a do celular. | As duas do ramal continuam como estavam. | ☐ | ☐ |
| 15.6 | Faça uma conferência de 10 minutos no 4G, com o celular carregado e a tela apagada a maior parte do tempo. Anote a carga e os dados do app antes e depois (Configurações → Bateria e → Uso de dados). | A1: `____` % e `____` MB em 10 min. A2: `____` % e `____` MB. O responsável aprova. | ☐ | ☐ |
| 15.7 | No viva-voz, na conferência, troque para "Celular" e para o fone Bluetooth pela escolha de áudio. | O áudio dos dois sai por onde foi escolhido. | ☐ | ☐ |

## 16. Visual do Windows, Não perturbe, Atender automático, Rediscar, bolinha e bipe (0.2.0-rc.2)

Compare com os 19 quadros do canvas "Starsonic Phone Android — visual do Windows e funções novas" (claude.ai), aberto ao lado: Teclado, Recentes, Contatos, Configurações, Sobre, Entrar e Permissões, claros e escuros; mais Em ligação, Duas ligações, Ligação recebida (tela cheia), Menu aberto e Bolinha de status e notificação fixa. A consulta, a conferência e a Nova ligação não têm quadro: compare com o quadro "Duas ligações" e com o app do Windows.

Para as ligações, tenha à mão os dois ramais da seção 11 (o cliente e o colega), outro celular com chip (para ligar para o número deste celular: a ligação da operadora), um fone com fio e um fone Bluetooth. O tema escuro é o de Configurações do Android → Tela → Tema escuro. A letra grande é a de Configurações do Android → Tela → Tamanho da fonte, no máximo. Entre uma linha e outra, deixe as chaves como vêm de fábrica (Não perturbe e Atender automático desligados, tempo de 3 s, bipe ligado), a não ser que a linha diga outra coisa. "Configurações → Ligações" quer dizer: menu → Configurações e, na tela, a parte "Ligações".

Na tela, os rótulos de seção (como CONTA e EM LIGAÇÃO) e os selos (como ATIVA, EM ESPERA e ATENDER AUTOMÁTICO · EM 3 S) aparecem em maiúsculas. Aqui eles estão como o leitor de tela os lê.

### Primeiro uso, com o app recém-instalado

Faça estas linhas na instalação nova (seções 1 e 2), no tema claro e com a letra normal. Se você já passou dessa parte, desinstale o app, instale de novo pelo link (1.1) e abra.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 16.1 | Olhe a tela Entrar. Compare com o quadro "Entrar · claro". | O cabeçalho escuro com o logo, "Ramal no celular" em ciano e "Entre com o seu ramal". Embaixo: "Servidor (endereço ou IP)"; "Protocolo", com UDP e TCP lado a lado e o escolhido em destaque (de início, o UDP); "Ramal"; "Senha", com o olho para mostrar; o botão "Entrar" ciano, com a seta; e, no pé da tela, "Precisa de ajuda? (11) 5060-3000". | ☐ | ☐ |
| 16.2 | Entre com o ramal do servidor por UDP (2.7). Olhe a tela Permissões. Compare com o quadro "Permissões · claro". Toque em "Permitir" num dos avisos e dê a permissão. | A barra escura com o Voltar e "Permissões"; "Para as ligações chegarem" e os quatro avisos (notificações, microfone, tela cheia e uso da bateria), cada um com o ícone, o texto e o botão azul "Permitir"; "Continuar" ciano no fim da tela. O aviso que você deu troca o botão por um sinal de feito verde. Num Samsung, Xiaomi, Redmi ou POCO, também o cartão do fabricante, com "Nos celulares Samsung, libere também o app nos ajustes:" (ou "Nos celulares Xiaomi, Redmi e POCO, libere também o app nos ajustes:"), os passos numerados e "Abrir ajustes"; nas outras marcas, o cartão não aparece. | ☐ | ☐ |
| 16.3 | Com pelo menos uma permissão ainda sem dar, aperte a tecla Voltar do celular. | A tela principal (o Teclado) abre, e o app não fecha. O Voltar da barra escura da tela faz o mesmo. | ☐ | ☐ |
| 16.4 | Na tela principal, antes de qualquer ligação, olhe o Rediscar e as duas pílulas do cabeçalho. Depois, abra o menu → Configurações e olhe a parte "Ligações". | O Rediscar fica apagado, e tocar nele não faz nada. "Não perturbe" e "Atender automático" estão desligados (só o contorno branco, sem o ciano). Em Ligações: o bipe ligado; "Atender automaticamente" desligado, com "Depois de 3 segundos tocando" embaixo; "Tempo para atender" em "3 s". | ☐ | ☐ |

### Visual: tema claro, letra normal

Volte o celular ao tema claro e à letra normal, se tiver mudado.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 16.5 | Olhe o Teclado. Compare com o quadro "Teclado · claro". | O cabeçalho escuro vai até o topo da tela, por trás da barra de status do Android, com o logo e o botão do menu. Embaixo, o cartão da conta (a bolinha, o ramal e a linha de status) e as pílulas "Não perturbe" e "Atender automático". Depois, o número grande com o Apagar, as 12 teclas quadradas com as letras e, na última linha, o Rediscar (redondo, com contorno) e o Ligar (pílula ciano). A navegação de baixo tem "Teclado", "Recentes" e "Contatos", com a aba ativa numa pílula ciano clara, e deixa o respiro da barra de gestos. | ☐ | ☐ |
| 16.6 | Toque em "Recentes" (com ligações feitas, recebidas e perdidas). Compare com o quadro "Recentes · claro". | Os filtros "Todas" e "Perdidas · <n>" (só "Perdidas", se não há nenhuma). As ligações em grupos por dia ("Hoje", "Ontem" ou a data, como "24 de outubro"). Cada linha tem o ícone do tipo num quadrado (o da perdida em vermelho claro), o nome ou o número (o ramal vem ao lado do nome, como "Marcos Lima · 2005"), o tipo ("Feita", "Recebida" ou "Perdida") com a hora e, se foi atendida, a duração (ex.: "Feita · 14:32 · 2 min 05 s"), e o botão redondo de ligar. | ☐ | ☐ |
| 16.7 | Toque em "Contatos" (com a permissão dada, 14.2). Compare com o quadro "Contatos · claro". | A busca em pílula ("Buscar contato"); os grupos pela letra; cada contato com o avatar das iniciais, o nome, os números e o botão redondo de ligar. | ☐ | ☐ |
| 16.8 | Toque no botão do menu (os dois controles deslizantes), no canto direito do cabeçalho. Compare com o quadro "Menu aberto". | O menu abre debaixo do botão, só com "Configurações" e "Sobre", e a tela por trás escurece. Tocar fora do menu, ou apertar a tecla Voltar do celular, fecha o menu. | ☐ | ☐ |
| 16.9 | No menu, toque em "Configurações". Compare com o quadro "Configurações · claro (nova)". | A barra escura com o Voltar e "Configurações". Três partes, cada uma com o rótulo em maiúsculas e o traço ciano. "Conta": a bolinha, o ramal e "servidor · protocolo", o lápis de "Editar conta" e "Sair da conta" (ícone vermelho), com "O celular deixa de receber as ligações do ramal.". "Ligações": "Bipe quando a ligação cai ou termina" (com "Vem ligado. Um bipe curto no fone quando a outra pessoa desliga ou a ligação cai."), "Atender automaticamente" e "Tempo para atender", com as chaves ciano. "Celular": "Permissões e bateria" (com "Notificações, microfone e o uso da bateria, para as ligações chegarem com a tela apagada"). | ☐ | ☐ |
| 16.10 | Menu → Sobre. Compare com o quadro "Sobre · claro". | A barra escura com o Voltar e "Sobre"; o logo principal (colorido); "Starsonic Phone <versão>", "Licença GPL v3" e "Usa o PJSIP (GPL v2 ou posterior) e o Opus (BSD)."; o cartão com o site ("starsonic.com.br"), o telefone de suporte ("(11) 5060-3000") com o link "WhatsApp" ao lado e o código-fonte; e "Enviar diagnóstico" no pé da tela. | ☐ | ☐ |
| 16.11 | Ligue para o cliente (3.1) e olhe a tela de chamada. Compare com o quadro "Em ligação". Depois, aperte Voltar e olhe a tela principal. | A tela escura. No alto, a bolinha vermelha com "Ocupado · em ligação" e o seu ramal à direita. Depois, "Em ligação" em ciano, o avatar com as iniciais (sem nome, o fone), o nome (ou o número) e, embaixo do nome, "Ramal <n>" (ou o número, se não for um ramal); "Chamando…", que vira o tempo em ciano. Os controles redondos em grade de 3 (Mudo, Teclado, Viva-voz; Espera, Transferir, Nova ligação; com um fone Bluetooth ligado, o áudio ganha também Celular e Bluetooth), o ligado em ciano, e o Desligar vermelho. Na tela principal, a faixa ciano "Ligação em andamento. Toque para voltar." embaixo do cabeçalho; tocar nela volta para a ligação. | ☐ | ☐ |
| 16.12 | Com a ligação do cliente em andamento, receba a do colega e atenda (11.1 e 11.2). Olhe a faixa antes de atender e a tela depois. Compare com o quadro "Duas ligações". | Antes de atender, a faixa "Ligação de <nome ou número>", com Recusar (vermelho) e Atender (ciano) redondos. Depois, "Duas ligações" em ciano; o cartão da ativa (borda ciano, com "Ativa") e o da outra ("Em espera"), cada um com o avatar, o nome, o número ("Ramal <n>" num ramal) e o tempo. Os controles: Mudo, Teclado, Viva-voz, Alternar, Juntar e Transferir; o Desligar vermelho. | ☐ | ☐ |
| 16.13 | Numa ligação, toque em Transferir, digite o ramal do colega e toque em Consultar; olhe a tela com o colega chamando e, depois, com ele em linha (12.2 e 12.3). | O colega em cima ("Chamando…" e depois o tempo); o cliente num cartão embaixo, "Em espera · transferência". Os controles: Mudo, Teclado, Viva-voz, Concluir transferência, Alternar e Cancelar; Concluir transferência e Alternar ficam apagados enquanto o colega chama. O desenho é o dos cartões do quadro "Duas ligações". | ☐ | ☐ |
| 16.14 | Junte as duas ligações (13.1) e olhe a tela. | "Conferência" em ciano e o tempo desde o Juntar; um cartão para cada um dos dois, com o alto-falante; os controles Mudo, Teclado, Viva-voz e Separar; o Desligar vermelho. | ☐ | ☐ |
| 16.15 | Numa ligação só, toque em "Nova ligação" e digite um número. | O painel "Nova ligação": o campo "Número", o Rediscar (redondo, com contorno) à esquerda do Ligar (ciano), as sugestões de contatos ao digitar e "Cancelar" embaixo. | ☐ | ☐ |
| 16.16 | Com o Atender automático desligado, bloqueie o celular e receba uma ligação do cliente. Compare com o quadro "Ligação recebida (tela cheia)". | O fundo escuro; "Ligação recebida · <seu ramal>" em ciano; o avatar com os anéis; o nome (ou o número) e, embaixo do nome, o número; Recusar (vermelho) e Atender (ciano), afastados um do outro. Sem o selo "Atender automático". | ☐ | ☐ |

### Visual: tema escuro

Ponha o celular no tema escuro.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 16.17 | Repita o Teclado, o Recentes, o Contatos e o menu (16.5 a 16.8). Compare com os quadros "Teclado · escuro", "Recentes · escuro" e "Contatos · escuro". | O mesmo desenho do tema claro, com o fundo, os cartões, os campos, as teclas e a navegação nas cores escuras (o menu aberto não tem quadro escuro). O cabeçalho é o mesmo nos dois temas; as pílulas ligadas e a aba ativa continuam ciano. Nenhum texto some no fundo. | ☐ | ☐ |
| 16.18 | Repita as Configurações, o Sobre, o Entrar (pelo lápis de Editar conta, em Configurações → Conta) e as Permissões (por Configurações → Permissões e bateria). Compare com os quadros escuros. | O mesmo desenho do tema claro, nas cores escuras. No Sobre, o logo é o negativo (claro). As chaves ligadas, o "Entrar" e o "Continuar" continuam ciano; o "Permitir" continua azul. Num Samsung ou Xiaomi, o cartão do fabricante também fica escuro e legível. | ☐ | ☐ |
| 16.19 | Olhe a ligação, as duas ligações, a consulta, a conferência, a Nova ligação e a recebida (16.11 a 16.16), com o celular nos dois temas. | São iguais nos dois temas: a tela da ligação é sempre escura. No tema claro, a tela de chamada não pisca em branco ao abrir, nem por cima da tela bloqueada. | ☐ | ☐ |

### Visual: letra no máximo

Volte ao tema claro. Ponha a letra do celular no máximo.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 16.20 | Na tela principal, percorra o Teclado (digite um número bem longo), o Recentes (com várias ligações), o Contatos e o menu. | Nada fica cortado, escondido ou sobreposto, e dá para chegar ao cabeçalho, às 12 teclas, ao Rediscar, ao Ligar e à navegação, rolando onde preciso. Quando o cabeçalho (com a faixa de aviso e a da ligação em andamento, se houver) toma mais da metade da tela, ele sobe junto com a aba ao rolar (a volta dele é o 16.71), e a navegação de baixo fica parada e inteira. Se as duas pílulas do cabeçalho não couberem lado a lado, a segunda desce para a linha de baixo. Os filtros do Recentes ficam inteiros (o segundo desce, se for preciso). O menu cresce junto com o texto. No Teclado, o número digitado fica parado em cima das teclas e mostra os últimos dígitos (a reticência fica no começo); as sugestões, as teclas, o Rediscar e o Ligar rolam por baixo dele, e o número continua à vista, também depois de rolar até o Ligar. | ☐ | ☐ |
| 16.21 | Com pelo menos um aviso das Permissões ainda sem dar (como no 16.3), abra as Configurações, o Sobre, o Entrar (pelo lápis de Editar conta) e as Permissões. | Cada tela rola até o fim, com os textos inteiros e sem sobreposição. Nenhuma palavra quebra no meio: quando uma palavra do texto não cabe ao lado do botão, da chave ou do link, ele desce para baixo do texto (o que cabe, como o sinal de feito, o "3 s" e a setinha, continua ao lado). Nas Permissões, a linha de um aviso com o botão "Permitir" fica inteira (o texto e o botão). Nas Configurações, "Atender automaticamente" aparece inteiro, com a chave. No Sobre, o telefone "(11) 5060-3000" fica inteiro, com o link "WhatsApp" ao lado ou embaixo, ao alcance do toque. | ☐ | ☐ |
| 16.22 | Num Samsung, Xiaomi, Redmi ou POCO, olhe o cartão do fabricante nas Permissões. | Os passos "1.", "2." e "3." aparecem inteiros: o número de cada passo não quebra nem corta, e "Abrir ajustes" fica inteiro. | ☐ | ☐ |
| 16.23 | Faça uma ligação e olhe a tela de chamada, o painel do Transferir (com "Consultar" e "Transferir agora"), as duas ligações, a consulta, a conferência, a Nova ligação e a recebida (com o Atender automático ligado). | Os nomes dos controles não quebram no meio de uma palavra (a letra encolhe; quebrar num espaço, como em "Nova ligação", pode). No painel do Transferir, "Consultar" e "Transferir agora" ficam inteiros: lado a lado, se couberem, ou um embaixo do outro, cada um com a largura toda. A tela rola onde não cabe, e o Desligar (ou o Recusar e o Atender) continua ao alcance. Na recebida, o selo "Atender automático · em <n> s" não separa o "em", o número e o "s". A linha de status do alto pode terminar em "…". | ☐ | ☐ |
| 16.24 | Num celular pequeno, de uns 360 dp de largura (se o seu for maior, aumente o zoom da tela: em Configurações do Android → Tela, o item "Tamanho da tela", "Tamanho de exibição" ou "Zoom da tela", conforme o celular), com a letra no máximo (200 %, se o celular chegar a tanto) e as outras três permissões dadas, deixe o uso da bateria sem permissão (não toque em "Permitir" nesse aviso) e abra o app. | A tela principal abre mostrando o cabeçalho e a faixa de aviso ("Libere o uso de bateria para receber ligações com o app fechado."), sem palavra quebrada no meio: o texto fica numa coluna estreita e comprida, ao lado do "Abrir ajustes" (ou, se uma palavra não couber ali, o link desce para baixo do texto). O Teclado começa embaixo da faixa. A barra de baixo (Teclado, Recentes, Contatos) fica parada e inteira na tela. Puxando o dedo para cima, o cabeçalho e a faixa saem pelo alto, e aparecem o número (parado em cima), as 12 teclas, o Rediscar e o Ligar. Dá para digitar um número, tocar no Ligar e trocar de aba. Anote como ficou a faixa: o tamanho dela com a letra no máximo é um ponto em aberto para o responsável (seção 14 da spec do visual do Windows). | ☐ | ☐ |
| 16.25 | (Opcional) Volte a letra ao normal e ligue o TalkBack. Passe o dedo pelo sinal de feito de uma permissão dada, pelo botão de ligar de uma linha do Recentes, pelo Rediscar (com uma feita) e pelo Desligar com duas ligações. Com um erro de cadastro (16.63), passe o dedo pelo triângulo do cartão da conta. | Ele diz "Permitida", "Ligar", "Rediscar <número>" (ou "Rediscar <número> · <nome>"), "Desligar a ligação ativa" e "Atenção". | ☐ | ☐ |

### Não perturbe

Desligue o Atender automático. Os ramais são o cliente e o colega.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 16.26 | Toque em "Não perturbe" no cabeçalho. Depois, toque de novo. | Ligado: a pílula fica ciano, com o texto escuro; a bolinha do cartão fica vermelha, com "Não perturbe · as ligações não tocam"; a notificação fixa vira "Não perturbe (ramal <ramal>)". Desligado de novo: a pílula volta ao contorno branco, a bolinha fica verde, com "Conectado · <servidor>", e a notificação fixa volta a "Conectado (ramal <ramal>)". | ☐ | ☐ |
| 16.27 | Ligue o Não perturbe. Receba uma ligação do cliente com o app na frente; depois, com o app fora da tela e a tela apagada. | O celular não toca nem vibra, e a tela cheia não abre. Quem liga ouve ocupado. A ligação entra no Recentes como "Perdida", e o filtro mostra "Perdidas · <n>" com uma a mais. Na gaveta de notificações, "Ligação perdida de <contato ou número>" aparece sem som e sem vibrar. Em Configurações do Android → Apps → Starsonic Phone → Notificações, o canal dela se chama "Ligações perdidas no Não perturbe". | ☐ | ☐ |
| 16.28 | Desligue o Não perturbe. Use outro app (o navegador, por exemplo) e receba uma ligação do cliente. Com ela tocando, abra o Starsonic pelo ícone (não pela notificação) e ligue o Não perturbe. Depois, atenda pela notificação (puxe a gaveta), converse um instante e desligue. Por fim, o colega liga. | A ligação que já tocava continua tocando e atende normalmente (o Não perturbe vale para as próximas). Depois que ela acaba, o colega ouve ocupado, e a ligação dele entra no Recentes como perdida, sem som. | ☐ | ☐ |
| 16.29 | Com o Não perturbe ligado, ligue para o cliente pelo Teclado e, depois de desligar, pelo Rediscar. | As duas chamam e completam normalmente. Durante a ligação, a bolinha é vermelha, com "Ocupado · em ligação"; ao desligar, volta "Não perturbe · as ligações não tocam". | ☐ | ☐ |
| 16.30 | Com o Não perturbe ligado, tire o app da lista de apps recentes e olhe a notificação fixa. Reinicie o celular, desbloqueie sem abrir o app, olhe a notificação de novo e ligue do cliente. Abra o app. Por fim, desligue o Não perturbe e ligue do cliente. | A notificação continua "Não perturbe (ramal <ramal>)". Depois de reiniciar, ela volta sozinha (primeiro "Conectando…" e, com o ramal registrado, "Não perturbe (ramal <ramal>)"), e o cliente ouve ocupado. No app, a pílula continua ligada. Desligado, a ligação do cliente toca normalmente. | ☐ | ☐ |

### Atender automático

Desligue o Não perturbe. O Atender automático atende sozinho, no caminho de áudio de sempre (fone, headset ou Bluetooth).

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 16.31 | Toque em "Atender automático" no cabeçalho. Abra o menu → Configurações e olhe a parte "Ligações". Desligue "Atender automaticamente", volte à tela principal e ligue a pílula de novo. | A pílula fica ciano. Em Ligações, "Atender automaticamente" está ligado, com "Depois de 3 segundos tocando" embaixo e "Tempo para atender" em "3 s". Desligar a chave nas Configurações desliga a pílula do cabeçalho, e ligar a pílula liga a chave. | ☐ | ☐ |
| 16.32 | Com o Atender automático ligado e o tempo em 8 s (Configurações → Ligações → Tempo para atender), bloqueie o celular e receba uma ligação do cliente. Olhe a tela cheia. | A recebida mostra o selo "Atender automático · em 8 s" e conta "em 7 s", "em 6 s" e assim por diante, de segundo em segundo, desde que o celular começou a tocar. No fim, o app atende sozinho, sem desbloquear, e o áudio passa nos dois sentidos. | ☐ | ☐ |
| 16.33 | Com o tempo ainda em 8 s, receba outra ligação e, antes de a contagem acabar, toque em Atender. Repita tocando em Recusar. | Faz só o que foi tocado. Atender atende uma vez só (o app não atende de novo). Recusar dá ocupado a quem liga, e a ligação entra no Recentes como perdida. Nos dois, o selo da contagem some. | ☐ | ☐ |
| 16.34 | Em Configurações → Ligações, escolha "Tempo para atender" → "Na hora". Bloqueie o celular e receba uma ligação. | A recebida mostra, por um instante, "Atender automático · na hora" e é atendida assim que o celular toca. Em Ligações, "Atender automaticamente" mostra "Assim que tocar". | ☐ | ☐ |
| 16.35 | Escolha "1 s" e depois "5 s", olhando a linha de baixo de "Atender automaticamente". Abra "Tempo para atender" de novo. | "Depois de 1 segundo tocando" e "Depois de 5 segundos tocando". A lista oferece "Na hora", "1 s", "2 s", "3 s", "5 s", "8 s", "10 s", "15 s", "20 s" e "30 s", com a de agora marcada. | ☐ | ☐ |
| 16.36 | Com o tempo em 3 s, tire o app da lista de apps recentes, apague a tela e deixe o celular parado. Ligue do cliente. Repita com "Na hora". | Toca, com a tela cheia por cima da tela bloqueada e a contagem; depois de 3 s o app atende sozinho, sem desbloquear, e o áudio passa. Android 14 ou mais novo: se o Android não deixar o microfone, a ligação continua tocando (atenda à mão). Anote, e mande o diagnóstico (Sobre → Enviar diagnóstico): a linha "Atender automático: o Android não deixou o microfone; a ligação continua tocando" mostra que foi o Android. Se isso acontecer, faça o 16.70 com essa ligação. | ☐ | ☐ |
| 16.37 | Com um fone Bluetooth conectado, receba uma ligação com o Atender automático ligado, com o app na frente e depois com o app fechado e a tela apagada. | É atendida sozinha, e o áudio vai pelo fone Bluetooth, nos dois sentidos. Com o app fechado e a tela apagada, anote se o outro lado ouve (3.16). | ☐ | ☐ |
| 16.38 | Com o tempo em 5 s, use outro app, com a tela acesa, e receba uma ligação. | A notificação no alto da tela mostra "Atender automático · em 5 s" (parada, sem contar), com Atender e Recusar. Depois de 5 s, o app atende sozinho. | ☐ | ☐ |
| 16.39 | Com o Atender automático ligado e o tempo em 3 s, reinicie o celular e desbloqueie. Não abra o app e não ligue nada. Ligue do cliente. | A notificação fixa voltou sozinha (3.7), e a ligação toca e é atendida sozinha depois de 3 s. Se ela continuar tocando, atenda à mão e mande o diagnóstico: a linha "Atender automático: o Android não deixou o microfone; a ligação continua tocando" mostra que foi o Android que não deixou. Anote o celular e o Android. Se isso acontecer, faça o 16.70 com essa ligação. | ☐ | ☐ |
| 16.40 | Com o Atender automático ligado, ponha o tempo em 15 s. Use outro app e receba uma ligação do cliente. Com ela tocando, abra o Starsonic pelo ícone (não pela notificação) e desligue "Atender automático" no cabeçalho. O cliente precisa continuar chamando; se ele desistir antes, repita. | A ligação continua tocando e não é atendida sozinha, mesmo passando os 15 s. A notificação pode continuar mostrando "Atender automático · em 15 s": é esperado (o Android calaria o toque se o app mudasse a notificação de uma ligação que toca). Atenda ou recuse à mão. | ☐ | ☐ |
| 16.41 | Repita o passo anterior, mas, no lugar de desligar o Atender automático, ligue o "Não perturbe". Depois que a ligação acabar, o colega liga. | A ligação que tocava continua tocando e não é atendida sozinha (vale o Não perturbe). Atenda à mão. A do colega ouve ocupado. | ☐ | ☐ |
| 16.42 | Numa ligação com o cliente, com o Atender automático ligado, receba a do colega. | Toca na faixa "Ligação de <nome ou número>", sem o selo da contagem, e não é atendida sozinha. Atender e Recusar funcionam (11.1 e 11.5). | ☐ | ☐ |
| 16.43 | Ligue o Atender automático e o Não perturbe. Ligue do cliente. | Quem liga ouve ocupado. Nada toca e nada é atendido sozinho (vale o Não perturbe). | ☐ | ☐ |
| 16.44 | Com o Atender automático ligado, atenda uma ligação do celular (da operadora) e, com ela em andamento, ligue do cliente. | O cliente ouve ocupado (6.2), e nada é atendido sozinho. A ligação da operadora segue sem ser atrapalhada. | ☐ | ☐ |
| 16.45 | Ponha o tempo em 30 s. Receba uma ligação do cliente e, enquanto ela toca (nos primeiros 10 s), ligue para o número do celular com o outro celular com chip. | A ligação da operadora não pode ser atrapalhada: ela toca e atende normalmente, sem cair nem ficar sem som. Anote o que acontece com a do ramal (continua tocando, parou de tocar ou foi atendida sozinha). | ☐ | ☐ |

### Bipe no fim da ligação

Deixe o bipe ligado (Configurações → Ligações). Salvo quando a linha disser outra coisa, use o fone do ouvido do celular (nem o viva-voz nem um fone).

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 16.46 | Ligue para o cliente, espere atender, converse um instante e deixe o cliente desligar. | Dois bipes curtos no fone do ouvido, logo depois de o cliente desligar. O alto-falante do toque (o do viva-voz) não toca. | ☐ | ☐ |
| 16.47 | Receba uma ligação do cliente, atenda e desligue pelo botão Desligar. | Dois bipes curtos no fone do ouvido. | ☐ | ☐ |
| 16.48 | Com uma ligação atendida, faça a ligação cair: troque do Wi-Fi para o 4G (4.2). Se ela não cair, anote e pule. | Quando a ligação cai, dois bipes curtos. | ☐ | ☐ |
| 16.49 | Plugue um fone com fio (ou USB-C) e repita as duas linhas acima (deixar o cliente desligar e desligar você). | Os bipes saem no fone com fio, e não no alto-falante do celular. | ☐ | ☐ |
| 16.50 | Conecte um fone Bluetooth, atenda uma ligação por ele e deixe a outra pessoa desligar. Repita desligando você. | Os bipes saem no fone Bluetooth, e não no alto-falante do celular. Anote se os dois bipes saem inteiros. | ☐ | ☐ |
| 16.51 | Recuse uma ligação. Deixe uma tocar até perder. Ligue para um número que não atende e desista antes de atender. | Nenhum bipe. | ☐ | ☐ |
| 16.52 | Com duas ligações, desligue uma e continue na outra. Depois, desligue a outra. | Ao desligar a primeira, nenhum bipe. Ao desligar a última, o bipe. | ☐ | ☐ |
| 16.53 | Numa ligação do ramal, atenda uma ligação do celular (da operadora): a do ramal fica em espera. Com a da operadora em andamento, deixe a outra pessoa da ligação do ramal desligar. Depois, desligue a da operadora. | Nenhum bipe do app, nem quando a ligação em espera acaba: o som é da ligação da operadora. | ☐ | ☐ |
| 16.54 | Em Configurações → Ligações, desligue "Bipe quando a ligação cai ou termina" e repita as duas primeiras linhas deste bloco. Tire o app da lista de apps recentes e abra de novo. | Nenhum bipe, e a chave continua desligada. Numa instalação nova ela vem ligada (16.4). Ligue-a de novo. | ☐ | ☐ |
| 16.55 | Depois dos bipes, Menu → Sobre → Enviar diagnóstico, e abra o arquivo. | O arquivo tem a linha "ligação: bipe do fim: tocando (modo do áudio 3)" para cada bipe (o 3 é o modo de ligação; se for outro número, anote). Pode aparecer também a linha "ligação: bipe do fim: sem a marca do fim, acabou pelo tempo": está certa (o celular não avisou o fim do som; anote qual é o celular). Nunca aparece "bipe do fim: o som não acabou em 1500 ms" nem "bipe do fim: não tocou". | ☐ | ☐ |
| 16.56 | Termine uma ligação atendida e, no mesmo instante, faça o colega ligar: combinem um "já!", em que o cliente desliga e o colega liga. Repita algumas vezes. | A nova ligação toca normalmente (pode soar, por um instante, como o bipe de chamada em espera) e dá para atender. A ligação que acabou some da tela. Anote se alguma recebeu ocupado. | ☐ | ☐ |

### Rediscar

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 16.57 | Ligue para o cliente, espere atender e desligue. Volte ao Teclado, olhe o Rediscar e segure o dedo nele. | O Rediscar fica ativo. Segurar o dedo não liga: mostra, por uns 2 segundos, um balão escuro com "Rediscar <número do cliente>" ou, se o número é de um contato, "Rediscar <número> · <nome>". | ☐ | ☐ |
| 16.58 | Ligue para o colega e desligue. Depois, receba uma ligação do cliente, atenda e desligue. Toque no Rediscar. | Liga para o colega: a feita mais nova (a recebida do cliente não conta), pelo mesmo caminho do botão de ligar da linha "Feita" do Recentes. | ☐ | ☐ |
| 16.59 | Receba uma ligação do cliente, atenda e, com ela em andamento, toque em Nova ligação. Segure o dedo no Rediscar do painel e toque nele. Depois, em outra ligação, abra o Teclado da ligação (os tons). | O Rediscar do painel fica à esquerda do Ligar e tem o mesmo nome do balão. Ao tocar, o cliente vai para a espera e a feita mais nova (o colega, se foi a última que você fez) é discada (11.9). O Teclado da ligação (os tons) não tem o Rediscar. | ☐ | ☐ |

### A bolinha e a notificação fixa

Compare com o quadro "Bolinha de status e notificação fixa". O Não perturbe está em 16.26. Em cada estado, olhe o cartão da conta e puxe a gaveta de notificações.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 16.60 | Com a internet normal e a conta conectada, olhe o cartão da conta e a notificação fixa. | Bolinha verde, o ramal e "Conectado · <servidor>". A notificação fixa: "Conectado (ramal <ramal>)". | ☐ | ☐ |
| 16.61 | Desligue o Wi-Fi e os dados móveis (ou ligue o modo avião). | Em poucos segundos, bolinha cinza com "Sem internet · tentando de novo", no cartão e na notificação fixa. | ☐ | ☐ |
| 16.62 | Ligue a internet de novo e olhe o cartão logo em seguida. | Bolinha ciano com "Conectando…" (no cartão e na notificação; pode durar só um instante) e, em poucos segundos, verde com "Conectado · <servidor>". | ☐ | ☐ |
| 16.63 | Troque a senha do ramal no PABX com o app em segundo plano (a recusa chega em até 5 min, 9.8). Olhe a notificação fixa, abra o app e aperte Voltar na tela Entrar que abrir. Depois, conserte: menu → Configurações → lápis de Editar conta, com a senha certa. | A notificação fixa mostra "Ramal ou senha incorretos."; o app abre o Editar conta com a mesma frase. Depois do Voltar, o cartão tem a bolinha cinza, o triângulo amarelo e "Ramal ou senha incorretos.". Entrando com a senha certa, volta o verde. | ☐ | ☐ |
| 16.64 | Com a letra normal, ponha o celular num Wi-Fi sem internet (o roteador com o cabo do provedor desligado) e desligue os dados móveis. Espere e olhe o cartão. Anote o tempo até mudar: `____`. | Primeiro "Conectando…" (ciano). Depois, bolinha cinza, sem o triângulo, com a frase inteira no cartão e na notificação fixa: "Não foi possível falar com o servidor. Confira o endereço e a sua internet.". No cartão, a frase ocupa duas linhas num celular comum (até quatro, num celular estreito), e o final, "Confira o endereço e a sua internet.", tem de aparecer inteiro; nos outros estados, como "Sem internet · tentando de novo", a linha do cartão continua numa só. Quando a internet volta: "Conectando…" e "Conectado · <servidor>" sozinhos. A mesma frase, inteira, aparece embaixo da senha no Entrar com um endereço errado (2.5). | ☐ | ☐ |
| 16.65 | Faça uma ligação para o cliente e, com ela em andamento, olhe a tela de chamada, a tela principal (Voltar) e a notificação fixa. Depois, com uma ligação tocando (o cliente liga), puxe a gaveta de notificações. | Na tela de chamada, no alto, a bolinha vermelha com "Ocupado · em ligação" e o seu ramal à direita. Na tela principal, a faixa ciano "Ligação em andamento. Toque para voltar." e, no cartão, a bolinha vermelha com "Ocupado · em ligação". A notificação fixa diz "Ocupado · em ligação", também enquanto a ligação toca. | ☐ | ☐ |
| 16.66 | Com o Não perturbe ligado: tire a internet; ponha a internet de volta; faça uma ligação. | Sem internet: cinza com "Sem internet · tentando de novo" (não vermelha). Com a internet de volta: "Conectando…" e depois vermelha com "Não perturbe · as ligações não tocam". Na ligação: vermelha com "Ocupado · em ligação"; ao desligar, "Não perturbe · as ligações não tocam". | ☐ | ☐ |

### Configurações e Permissões

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 16.67 | Menu → Configurações → "Permissões e bateria". Aperte a tecla Voltar do celular. Abra de novo e toque em "Continuar". | A tela Permissões abre, com os quatro avisos. O Voltar do celular (como o da barra e o Continuar) volta às Configurações, e o app não fecha. | ☐ | ☐ |
| 16.68 | Ligue o Não perturbe e o Atender automático, ponha o tempo em 8 s e desligue o bipe. Em Configurações → Conta, toque em "Sair da conta", em "Cancelar" e de novo em "Sair da conta" e "Sair". Entre de novo com o mesmo ramal e siga as Permissões, se aparecerem. | "Cancelar" não muda nada. "Sair" volta à tela Entrar. Depois do novo Entrar, as duas pílulas estão ligadas, e em Configurações → Ligações o tempo continua em "8 s" e o bipe, desligado. As chaves valem de novo: o cliente ouve ocupado. Ponha tudo como veio de fábrica. | ☐ | ☐ |
| 16.69 | (Opcional) Com a 0.2.0-rc.1 instalada e usada (conta, contatos, Recentes), atualize para a rc.2 pelo aviso (7.2 a 7.9). | O aviso mostra as notas desta versão (sem palavras técnicas, terminando em "Esta é uma versão de teste."). Depois de atualizar, o app abre conectado, sem pedir a senha, e com os Recentes de antes. Os padrões das chaves novas: Não perturbe e Atender automático desligados, tempo de 3 s e bipe ligado. | ☐ | ☐ |

### Da revisão final

Estas três linhas vêm da última revisão do código da 0.2.0-rc.2, que corrigiu o que ela achou. Faça depois das outras.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 16.70 | Com o Atender automático ligado, reinicie o celular, desbloqueie e não abra o app (é o começo do 16.39: se a ligação que continuou tocando já está na sua mão, siga daqui). Ligue do cliente. Se a ligação continuar tocando depois do tempo (o Android não deixou atender sozinho), atenda à mão, converse e, no meio da ligação, aperte o botão Início do celular (ou faça o gesto de ir para a tela inicial). Continue falando uns 15 segundos. | O cliente continua ouvindo você durante a ligação toda, também depois do Início, com o app fora da tela. Se a ligação foi atendida sozinha, o Android não recusou nada: não há o que conferir aqui; anote o celular e o Android, e repita em outra ocasião. Se o cliente deixou de ouvir você depois do Início, anote e mande o diagnóstico (Sobre → Enviar diagnóstico). | ☐ | ☐ |
| 16.71 | Num celular pequeno (uns 360 dp de largura, como no 16.24), com a letra no máximo e o uso da bateria sem permissão, abra o Teclado e puxe o dedo para cima até aparecerem as teclas e o Ligar. Depois, puxe o dedo para baixo, quantas vezes precisar, até o fim. Repita no Recentes e no Contatos, com muitos itens. | Ao subir, o cabeçalho (o menu, o "Não perturbe", o "Atender automático" e a linha da conta) e a faixa de aviso saem pelo alto; a barra de baixo fica parada e inteira; e o alto da tela, atrás da barra de status do Android, fica azul-marinho, com os ícones dela legíveis. Ao puxar para baixo, a aba volta ao começo e, em seguida, o cabeçalho e a faixa voltam inteiros. Esta é a única conferência dessa volta (não há teste automático): anote se o cabeçalho ficou preso em cima, sem voltar. | ☐ | ☐ |
| 16.72 | Tire o app da lista de apps recentes e abra pelo ícone. Olhe a tela de abertura, o fundo que aparece antes da tela principal. Se passar rápido demais, repita algumas vezes (ou grave a tela do celular e veja o vídeo devagar). | O fundo da abertura é o azul-marinho bem escuro do cabeçalho da tela principal, e não o azul-arroxeado de antes. A tela principal aparece sem um pulo de cor. | ☐ | ☐ |

## 17. Bipe ao digitar (0.2.0-rc.3)

Cada tecla do Teclado e do teclado da ligação faz o bipe de telefone (os tons do app de telefone do Android). Comece com o celular no modo normal (com som), o volume do toque no meio e, em Configurações → Ligações, "Bipe ao digitar" ligado (ele vem ligado). Para as ligações, use o cliente da seção 11.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 17.1 | Quem atualizou da 0.2.0-rc.2 (seção 7): abra Menu → Configurações e olhe a parte "Ligações". | Logo abaixo de "Bipe quando a ligação cai ou termina", a chave "Bipe ao digitar", ligada, com "Vem ligado. Cada tecla faz o bipe de telefone. Com o celular no silencioso, só toca durante a ligação." embaixo. As outras chaves de "Ligações" continuam como estavam. | ☐ | ☐ |
| 17.2 | No Teclado, toque cada tecla, uma de cada vez: do 1 ao 9, o *, o 0 e o #. | Cada tecla faz um bipe curto de telefone, cada uma com o seu som (como no app de telefone do celular), e o número aparece no campo. Se não ouvir nada, confira o volume do toque (num Samsung, o volume de Sistema). | ☐ | ☐ |
| 17.3 | Digite rápido um número comprido (uns 11 dígitos). | Um bipe para cada tecla, e o número aparece inteiro, sem atraso. | ☐ | ☐ |
| 17.4 | Toque no Apagar e numa sugestão de contato. | Nenhum dos dois faz o bipe. | ☐ | ☐ |
| 17.5 | Nas configurações do Android (Som), aumente e diminua o volume do toque (num Samsung, o volume de Sistema) e digite no Teclado depois de cada mudança. | O bipe fica mais alto ou mais baixo junto com esse volume. | ☐ | ☐ |
| 17.6 | Ponha o celular no silencioso e digite no Teclado. Depois, ponha só vibrando e digite de novo. No fim, volte ao som normal. | Nenhum bipe, nos dois modos; os números aparecem no campo. | ☐ | ☐ |
| 17.7 | Plugue um fone com fio (ou conecte um fone Bluetooth) e digite no Teclado. | O bipe sai no fone, e não no alto-falante do celular. | ☐ | ☐ |
| 17.8 | Ligue para o cliente e, com a ligação em andamento, toque em Teclado (o teclado da ligação) e digite algumas teclas, com o celular no ouvido. | Cada tecla faz o bipe no fone do ouvido, junto com o som da ligação, e as teclas continuam chegando do outro lado, como no 5.5. | ☐ | ☐ |
| 17.9 | Na mesma ligação, ligue o viva-voz e digite. Depois, ponha o celular só vibrando e digite de novo. | No viva-voz, o bipe sai no alto-falante. Só vibrando, o bipe continua na ligação. | ☐ | ☐ |
| 17.10 | Ligue para uma URA (um menu de atendimento, do tipo "digite 1 para…", como no 5.5) e, no viva-voz, escolha uma opção com uma tecla. Repita com o celular no ouvido. | O menu entende a tecla uma vez só. Se ele entender duas vezes (pular duas opções ou repetir o número), anote se foi no viva-voz, no ouvido ou nos dois. | ☐ | ☐ |
| 17.11 | Em Configurações → Ligações, desligue "Bipe ao digitar". Digite no Teclado e, numa ligação, no teclado da ligação. Tire o app da lista de apps recentes, abra de novo e olhe a chave. No fim, ligue a chave de novo. | Nenhum bipe, e os números continuam aparecendo e indo para a ligação. A chave continua desligada depois de abrir o app de novo. | ☐ | ☐ |
| 17.12 | Com a letra do celular no máximo, abra Configurações e olhe a linha "Bipe ao digitar". | O título e o texto inteiros, sem palavra quebrada no meio; a chave ao lado, ou embaixo do texto quando não cabe. | ☐ | ☐ |

## 18. A localização (0.2.1-rc.1)

A localização do motorista: o celular manda onde ele está, só no expediente da empresa. Faça esta seção com **um celular de verdade**, que ande de verdade (a posição do emulador não vale), e com o Android 11 ou mais novo (no 10 e no 9 o pedido do "tempo todo" é diferente: veja o 18.12). Comece com o app já entrado com o ramal de teste e o celular **sem** a ligação ao chat (um celular que nunca foi ligado, ou um que o técnico tirou do chat, como no 18.26).

O que você precisa, tudo fora do repositório:
- **O chat de teste** (a versão `0.3.0` ou mais nova), com a empresa de teste **ACME Comércio Ltda**: a localização `LIGADA`, o expediente de segunda a sexta, das 08:00 às 18:00 (ou um que cubra o seu teste), o código de entrada (aqui, `STAR-TEST-0001`) e dois ramais de teste na mesma empresa: o `2003` ("Bruno Lima"), **marcado** com "Manda a localização", e o `2001` ("Ana Prado"), **sem** a marca. Os dois ramais são do mesmo servidor SIP de teste (aqui, `sip.exemplo.com.br`).
- **Um PC com o app do Windows 0.6** (ou mais novo), marcado com "Mostra o mapa", com a aba Mapa aberta, e a **página de administração** do chat aberta na página da empresa (o "servidor" nas linhas abaixo: a linha de cada pessoa diz `posição há <tempo>`, `pausada pelo gerente` ou `sem posição`; recarregue a página para ver o tempo de agora).
- **Duas pessoas:** uma anda com o celular (a pé ou de carro, por uns 15 minutos) e a outra olha o PC e a página de administração. Ou uma só, que olha o PC depois de cada trecho.
- O fim do expediente da empresa de teste **depois** do fim do teste: nas linhas 18.17 a 18.20, 18.33 e 18.36 você muda o expediente de propósito na página da empresa, e volta ao normal depois de cada uma.

Os tempos abaixo são "até": o celular tira a posição a cada minuto, e a manda quando andou 50 metros ou mais, ou quando a última já tem 2 minutos. Anote a hora de cada passo (do celular) para conferir com o PC.

### Ligar o celular ao chat

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 18.1 | Com o celular ainda sem a ligação, abra Menu → Configurações e olhe o item "Chat da empresa" (logo abaixo da conta). Depois, abra a tela Permissões (Configurações → Permissões e bateria). | O item diz "Este celular não está ligado ao chat.". A tela Permissões só tem "Para as ligações chegarem": nenhuma seção "Para a localização". A notificação fixa é só a do ramal ("Conectado (ramal 2003)"), sem texto embaixo. | ☐ | ☐ |
| 18.2 | Entre com o ramal `2003` do servidor de teste e, no campo "Nome da conta", escreva `Bruno Lima`. (Se o app já está entrado com ele, abra o Editar conta e confira o nome.) | O campo "Nome da conta" tem embaixo "É o nome que a sua empresa vê no chat e no mapa.". Depois de Entrar, a linha da conta em Configurações mostra "2003 · Bruno Lima". | ☐ | ☐ |
| 18.3 | Toque em "Chat da empresa". Olhe a tela. | "Ligue este celular ao chat da sua empresa com o código que a Starsonic passou.", o campo "Código da empresa" (com `STAR-XXXX-XXXX` de exemplo), "O código não fica guardado no celular. Para tirar o celular do chat, fale com a Starsonic." e o botão "Ligar ao chat". Com uma conta sem nome (uma conta de antes da 0.2.1), o campo "Nome da conta" vem antes do botão. | ☐ | ☐ |
| 18.4 | Toque em "Ligar ao chat" com o código vazio. Depois, escreva um código que não existe (`STAR-TEST-9999`) e toque de novo. **Pare por aqui: o servidor conta as tentativas erradas, e depois de algumas só deixa tentar de novo uma hora depois.** | As duas vezes: "Esse código não existe. Confira o código que a Starsonic passou." (com o triângulo vermelho), e a tela continua aberta. | ☐ | ☐ |
| 18.5 | Ligue o modo avião, escreva `STAR-TEST-0001` e toque em "Ligar ao chat". Depois, desligue o modo avião. | Com o modo avião: "Sem internet. Confira a conexão e tente de novo.". O código continua no campo. | ☐ | ☐ |
| 18.6 | Toque em "Ligar ao chat" com `STAR-TEST-0001`. | A tela passa a mostrar "Ligado ao chat da ACME Comércio Ltda." e, embaixo, "Localização no expediente: de segunda a sexta, das 8:00 às 18:00." (ou o expediente que você pôs). Embaixo, o texto "Para tirar o celular do chat, fale com a Starsonic.". O campo do código sumiu. Saia da tela e entre de novo: o código não aparece em lugar nenhum. Num campo de texto de outro app (uma nota, por exemplo), escreva `STAR`: o teclado não sugere o código. | ☐ | ☐ |
| 18.7 | Na página de administração, olhe a linha de "Bruno Lima" (ramal 2003). | A linha tem um aparelho novo, um celular, com o nome que o Android dá a ele (veja a coluna `APARELHOS`). | ☐ | ☐ |

### A explicação e as permissões

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 18.8 | Volte (Voltar duas vezes) até a tela principal, sem estar numa ligação. | Abre sozinha a tela "A sua empresa ligou a localização", com os quatro itens: "No expediente, de segunda a sexta, das 8:00 às 18:00, este celular manda onde ele está a cada minuto ou dois, também com o app fechado.", "Os gerentes da ACME Comércio Ltda veem a posição num mapa, no PC.", "Fora do expediente, o celular não manda nada.", "A Starsonic guarda só a última posição e a apaga no fim do expediente.", e, embaixo, "Para isso, o Android vai pedir a sua permissão para usar a localização, também com o app fechado." e o botão "Continuar". O Android ainda não pediu nada. | ☐ | ☐ |
| 18.9 | Aperte o Voltar do Android. Abra Menu → Configurações → Permissões e bateria e, na tela que abrir, aperte o Voltar do Android. Tire o app da lista de apps recentes e abra de novo. | O Voltar sai da tela sem pedir permissão nenhuma, e a tela principal mostra a faixa "Permita a localização precisa para mandar a posição no expediente.". Permissões e bateria abre antes a explicação, e não a tela Permissões (o pedido do Android nunca vem antes dela); o Voltar dela volta às Configurações. Ao abrir o app de novo, a explicação volta (ela só some de vez com o "Continuar"). | ☐ | ☐ |
| 18.10 | Toque em "Continuar" na explicação. | Abre a tela Permissões. A parte "Para as ligações chegarem" continua como antes, e embaixo vem "Para a localização", com "Localização precisa" ("Para o mapa mostrar a rua em que o celular está.") e o botão "Permitir", e "Localização o tempo todo" ("Nos ajustes do Android, escolha "Permitir o tempo todo".") e o botão "Abrir ajustes". | ☐ | ☐ |
| 18.11 | Toque em "Permitir" na localização precisa e, na janela do Android, escolha a localização **precisa** e "Ao usar o app" (ou "Só desta vez", se for o que o seu Android mostra: depois, repita o toque). Volte ao app. | A linha da localização precisa passa a mostrar o sinal de feito ("Permitida"). A do tempo todo continua com "Abrir ajustes". A faixa da tela principal passa a dizer "Permita a localização o tempo todo para mandar a posição com o app fechado.". | ☐ | ☐ |
| 18.12 | Android 11 ou mais novo: toque em "Abrir ajustes" na localização o tempo todo. Nos ajustes do app, abra Permissões → Localização e escolha "Permitir o tempo todo" (com a localização precisa ligada). Volte ao app. **Android 10:** o toque abre a janela do Android, com "Permitir o tempo todo". **Android 9:** não há esta linha para conceder (a precisa vale pelas duas); pule para o 18.13. | A linha da localização o tempo todo passa a mostrar "Permitida". A faixa da tela principal some (se não faltar mais nada). | ☐ | ☐ |
| 18.13 | Toque em "Continuar" na tela Permissões. Se a faixa de avisos mostrar "Ligue a localização do celular para mandar a posição no expediente.", ligue a localização do celular (o botão "Localização" do painel rápido, ou Configurações → Localização) e volte ao app. | A tela principal, sem faixa de aviso. A explicação não volta mais (nem ao tirar o app dos recentes e abrir de novo). | ☐ | ☐ |

### A localização no expediente

Confira cada linha no PC (a aba Mapa) **e** na página de administração do servidor. Comece com o celular com a tela desligada no bolso e o app fora da lista de apps recentes.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 18.14 | No expediente, olhe a gaveta de notificações do celular e a tela do PC. | A notificação fixa "Conectado (ramal 2003)" ganha o texto "Localização ligada no expediente". Em Configurações, o item Chat da empresa mostra "Ligado ao chat da ACME Comércio Ltda." e "Localização no expediente: de segunda a sexta, das 8:00 às 18:00.". Em até uns 2 minutos, "Bruno Lima" aparece no mapa do PC, no lugar onde o celular está, e o servidor diz `posição há <tempo>` (de menos de 3 minutos). | ☐ | ☐ |
| 18.15 | Ande por uns 10 minutos, com o celular com a tela desligada e o app fechado (fora dos recentes). A cada 2 ou 3 minutos, olhe o PC (ou peça a quem está no PC). | O pino de "Bruno Lima" anda junto, com uma posição nova a cada minuto, mais ou menos. A lista do PC mostra `agora` ou `há 1 min`, e o servidor nunca passa de `posição há 2 min` (3 min, com o servidor recarregado na hora errada). O pino está no lugar certo: perto de onde você está de verdade. | ☐ | ☐ |
| 18.16 | Pare e deixe o celular parado, numa mesa perto de uma janela, por uns 10 minutos, com o app fechado. | O pino fica onde está, e a posição se renova **a cada 2 minutos**: o servidor vai de `posição há 1 min` até `posição há 2 min` e volta para o começo, sem passar muito de 2 minutos. Se o GPS "pular" mais de 50 metros num minuto, o celular manda na hora: isso não é falha. | ☐ | ☐ |

### O começo e o fim do expediente

Na página da empresa, mude o expediente de hoje e clique em "Guardar o expediente". Volte ao normal depois de cada linha.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 18.17 | **O fim.** Ponha o fim do expediente de hoje daqui a uns 8 minutos e guarde. **Abra o app** no celular (ele pergunta o expediente de novo ao abrir) e, depois, feche-o e desligue a tela. Espere o fim, com o celular andando ou parado. | Quando o expediente acaba, o pino sai do mapa do PC (em até 15 segundos), o PC mostra "Fora do expediente" e o servidor diz `sem posição`. No celular, em até 1 minuto, o texto "Localização ligada no expediente" sai da notificação, que volta a ser só "Conectado (ramal 2003)". | ☐ | ☐ |
| 18.18 | **Fora do expediente, nada.** Fique mais 10 minutos fora do expediente, com o celular andando. No Android 12 ou mais novo, abra depois Configurações → Privacidade → Painel de privacidade → Localização (ou o que o seu Android tem de parecido). | Nenhuma posição no PC nem no servidor (`sem posição`). O painel do Android não mostra o app usando a localização nesses minutos. Se o seu Android não tem o painel, anote. | ☐ | ☐ |
| 18.19 | **O começo.** Ponha o início do expediente de hoje daqui a uns 8 minutos (e o fim, bem depois) e guarde. **Abra o app** no celular, depois feche-o e desligue a tela. Espere, com o celular andando. | Antes da hora, nada no mapa. Depois dela, em até uns 5 minutos, a notificação ganha "Localização ligada no expediente" e o pino aparece. Volte o expediente ao normal. | ☐ | ☐ |
| 18.20 | **O servidor manda parar.** Com o celular mandando, e **sem abrir o app**, mude o expediente de hoje para uma janela que já passou (das 05:00 às 06:00, por exemplo) e guarde. Espere uns 2 minutos. Depois, volte o expediente ao normal e **abra o app** no celular. | O servidor recusa a posição seguinte, e o celular para em até 2 minutos: a notificação perde o texto da localização, e o pino sai do mapa. Ao abrir o app depois de o expediente voltar, ele pergunta de novo ao servidor e volta a mandar em até 2 minutos: o pino volta ao mapa e a notificação ganha o texto de novo. | ☐ | ☐ |

### A pausa e o retomar

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 18.21 | No mapa do PC, pause "Bruno Lima" (o botão "Pausar"). Olhe o PC, o servidor e, em até 2 minutos, o celular. | O pino sai do mapa na hora, e o servidor diz `pausada pelo gerente`. No celular, em até 2 minutos, o texto "Localização ligada no expediente" sai da notificação, e em Configurações o item Chat da empresa diz "Localização pausada pela empresa.". Nenhuma posição nova chega. | ☐ | ☐ |
| 18.22 | Continue com a pausa por uns 5 minutos, andando com o celular. Depois, clique em "Retomar" no mapa do PC e **abra o app** no celular. | Durante a pausa, nada chega ao PC. Depois do Retomar e de abrir o app, em até 2 minutos, o texto "Localização ligada no expediente" volta, o pino aparece de novo no mapa e o item Chat da empresa mostra de novo "Localização no expediente: …". (Sem abrir o app, o Retomar chega ao celular em até uma hora.) | ☐ | ☐ |

### A troca de conta

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 18.23 | Menu → Configurações → Sair da conta → "Sair". Entre com o ramal `2001` (nome "Ana Prado"), que **não tem a marca**, e olhe o PC e o item Chat da empresa. | O celular continua ligado ao chat: Chat da empresa diz "Ligado ao chat da ACME Comércio Ltda." sem pedir o código de novo, e sem a linha do expediente, porque a pessoa não tem a marca. Em até 2 minutos, o pino de "Bruno Lima" sai do mapa (o servidor apaga a posição da pessoa de antes quando o celular entra como outra). Nenhum pino de "Ana Prado" e nenhuma posição no servidor. A explicação não volta. A notificação fica só com o ramal. | ☐ | ☐ |
| 18.24 | Na página da empresa, ponha a marca "Manda a localização" no ramal `2001`. No celular, abra o app (e, se preciso, Menu → Configurações → o lápis de Editar conta → Entrar de novo). | A explicação "A sua empresa ligou a localização" abre de novo, agora para "Ana Prado" (a de "Bruno Lima" não vale para ela): toque em "Continuar" e, nas Permissões (já dadas), em "Continuar". Em até 2 minutos: "Ana Prado" aparece no mapa, no lugar do celular, e a notificação ganha "Localização ligada no expediente". "Bruno Lima" não aparece. O chat do PC mostra o ramal `2001` com o nome "Ana Prado" (o nome da última entrada). Tire a marca do `2001` ao fim. | ☐ | ☐ |
| 18.25 | Volte à conta `2003`: Menu → Configurações → Sair da conta → "Sair" e Entrar com o ramal `2003` e "Bruno Lima". | A explicação abre de novo, agora para "Bruno Lima" (o celular passou de novo para outra pessoa): toque em "Continuar" e, nas Permissões, em "Continuar". Em até 2 minutos, "Bruno Lima" volta ao mapa e "Ana Prado" some (a posição da conta de antes é apagada). O celular continua ligado, sem pedir o código. | ☐ | ☐ |

### O celular tirado pelo técnico

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 18.26 | Na página da empresa, tire o celular do chat: o "×" do aparelho dele na linha de "Bruno Lima". Olhe o PC e, em até 2 minutos, o celular (Configurações → Chat da empresa). | O pino sai do mapa na hora. No celular, em até 2 minutos, o texto da notificação sai, e o item Chat da empresa diz "Este celular não está ligado ao chat.". Nenhuma mensagem de erro na tela. | ☐ | ☐ |
| 18.27 | Se o código mudou, troque `STAR-TEST-0001` pelo código de agora. Ligue o celular de novo (Chat da empresa → o código → "Ligar ao chat"). | O celular liga de novo ("Ligado ao chat da ACME Comércio Ltda."). Volte (Voltar duas vezes) até a tela principal, tire o app da lista de apps recentes e abra de novo: a explicação aparece de novo, uma vez (a ligação nova é nova; sem tirar o app dos recentes, ela não volta, como no 18.9). Depois de "Continuar" (e, se faltar, das permissões, que já estão dadas), o pino volta ao mapa em até uns 2 minutos. | ☐ | ☐ |

### Sem internet e sem sinal

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 18.28 | Andando, com o app fechado, ligue o modo avião por uns 4 minutos e depois desligue. | O app não mostra erro. Sem internet, o PC fica com a última posição. Em até uns 2 minutos depois da volta da internet, o pino aparece **onde o celular está agora**, sem pinos do caminho feito sem internet. O servidor diz `posição há 1 min` ou `há 2 min` logo depois. | ☐ | ☐ |
| 18.29 | Vá a um lugar sem sinal de GPS (um subsolo, ou dentro de um prédio grande) por uns 5 minutos, e saia. | Nenhuma posição inventada ou velha chega ao PC. Onde o celular ainda acha a posição pela rede (o Wi-Fi ou a operadora; no Android 9 a 11, o app pede à rede quando o GPS não responde), o pino fica perto de onde você está, menos preciso. Onde nem a rede acha, o pino fica onde estava, e a lista do PC diz há quanto tempo ele está parado. O PC **não** mostra "localização desligada no celular" (ela é só de quem está sem permissão ou com a localização desligada). Com o sinal de volta, a posição volta em até 2 minutos. | ☐ | ☐ |

### Tirar a permissão

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 18.30 | Nos ajustes do Android, em Apps → Starsonic Phone → Permissões → Localização, troque "Permitir o tempo todo" por "Permitir só com o app em uso" (o Android pode fechar o app ao mudar: se fechar, abra de novo e siga). Volte ao app e olhe o PC e a notificação, no expediente. | A faixa do app diz "Permita a localização o tempo todo para mandar a posição com o app fechado.", e a tela Permissões mostra "Abrir ajustes" na localização o tempo todo. Em até uns 2 minutos, a lista do PC mostra, para "Bruno Lima", `localização desligada no celular` (no lugar da posição), e o servidor diz `sem posição`. A notificação perde o texto "Localização ligada no expediente". | ☐ | ☐ |
| 18.31 | Tire a localização por inteiro ("Não permitir"). Volte ao app. Depois, dê de novo as duas (como no 18.11 e 18.12). | Sem a permissão: a faixa diz "Permita a localização precisa para mandar a posição no expediente." e o PC continua com `localização desligada no celular`. Dadas de novo, em até uns 2 minutos o PC volta a mostrar o pino de "Bruno Lima", e a notificação volta a dizer "Localização ligada no expediente". | ☐ | ☐ |
| 18.32 | Desligue a localização do próprio celular (o botão "Localização" do painel rápido). Volte ao app. Depois, ligue de novo. | Com ela desligada: a faixa diz "Ligue a localização do celular para mandar a posição no expediente.", e o PC mostra `localização desligada no celular`. Ligada de novo, a posição volta ao mapa em até uns 2 minutos. | ☐ | ☐ |
| 18.33 | Tire de novo a permissão (como no 18.30), **fora do expediente** (mude o expediente para uma janela que já passou, como no 18.20, e abra o app). | Fora do expediente, nada vai ao PC, nem o aviso: o PC mostra "Fora do expediente", e não "localização desligada no celular". Ponha o expediente de volta e dê as permissões de novo. | ☐ | ☐ |

### O celular reiniciado e o diagnóstico

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 18.34 | No expediente, com tudo dado, reinicie o celular. Desbloqueie e **não abra o app**. | A notificação fixa volta sozinha e, em até uns 2 minutos, ganha "Localização ligada no expediente". O pino aparece no mapa do PC. Se a localização não voltar sem abrir o app, anote o celular e o Android e mande o diagnóstico (procure a linha "primeiro plano: o Android não deixou o tipo da localização"). | ☐ | ☐ |
| 18.35 | Menu → Sobre → Enviar diagnóstico (para o Gmail ou o WhatsApp) e abra o arquivo, depois de rodar as linhas acima. Procure por números de latitude e longitude (como `-23.55`), pelo endereço, pelo código `STAR-TEST-0001` e pela senha do ramal. | O arquivo traz linhas como "localização: ligada no expediente", "localização: posição mandada às 14:05:09" (a primeira depois de ligar e, depois, uma a cada 10 minutos no máximo) e "localização: parada (…)", com o motivo (fora do expediente, pausada, sem permissão, localização desligada no celular, fora do chat, celular tirado do chat, serviço parado). **Nunca** uma latitude, uma longitude, um endereço, o código da empresa, a chave do aparelho ou o texto de uma resposta do servidor. | ☐ | ☐ |

### Uma ligação durante a mudança

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 18.36 | Duas ligações com o ramal `2003`, cada uma com o app em segundo plano (com a ligação em andamento, aperte o botão de início do Android) e com alguém falando dos dois lados o tempo todo. **A primeira, o começo e o fim:** ponha o início do expediente de hoje daqui a uns 3 minutos e o fim daqui a uns 8, guarde, abra o app, faça a ligação (ou receba uma e atenda) e fique nela até depois do fim. **A segunda, a pausa:** volte o expediente ao normal e abra o app (ele pergunta o expediente de novo ao abrir); com o celular localizando (a notificação diz "Localização ligada no expediente"), faça outra ligação e, no PC, pause "Bruno Lima"; fique nela uns 3 minutos. Retome "Bruno Lima" ao fim. | Nas duas, a ligação não cai e o áudio segue nos dois sentidos, também nos momentos em que o celular começa a localizar (no início do expediente) e para (no fim dele e na pausa). A notificação da ligação continua, e a fixa ganha ou perde o texto "Localização ligada no expediente" em até 2 minutos de cada mudança. Se o áudio de um lado sumir ou a ligação cair, anote a hora, o celular e o Android, e mande o diagnóstico. | ☐ | ☐ |

## 19. O chat (0.2.2-rc.1)

O chat da empresa no celular: a aba Chat, as conversas a dois e os grupos, as fotos e os arquivos, e o aviso de mensagem nova com o app fechado. Faça esta seção com **dois celulares** com esta versão e **um PC**. O A1 é o celular do Bruno Lima, e a Ana Souza tem o chat em dois aparelhos: o A2 e o PC. Assim o Bruno só tem celular, e a Ana confere a leitura entre os aparelhos dela. Marque, em cada linha, a coluna do celular que ela confere.

O que você precisa, tudo fora do repositório:
- **O chat de teste** (a versão `0.4.0` ou mais nova), com a empresa de teste **ACME Comércio Ltda**, o código de entrada dela (aqui, `STAR-TEST-0001`) e três ramais de teste do mesmo servidor SIP de teste (aqui, `sip.exemplo.com.br`): o `2001`, o `2003` e o `2009`. A localização da empresa pode ficar desligada.
- **O A1** entrado com o ramal `2001` e o nome `Bruno Lima`, **sem** a ligação ao chat (um celular que nunca foi ligado, ou um que o técnico tirou do chat, como no 18.26).
- **O A2** entrado com o ramal `2003` e o nome `Ana Souza`, já ligado ao chat da empresa (Configurações → Chat da empresa).
- **O PC** com o app do Windows (0.6 ou mais novo), com o ramal `2003`, ligado ao chat da mesma empresa: o chat dele é o da Ana Souza.
- **Os arquivos:** no A1, umas fotos na galeria tiradas com o lugar ligado na câmera (o GPS na foto: a Galeria mostra o lugar nos detalhes dela); e, no PC e no A1, um arquivo de uns 20 MB (um vídeo ou um PDF grande), um PDF pequeno e um `.apk` qualquer (pode ser o do próprio Starsonic Phone).
- **Para a pasta do chat** (19.24 a 19.27): o APK de debug do mesmo commit (o artefato `StarsonicPhone-android-debug-<commit>` do run do CI), num celular com as opções do desenvolvedor ligadas, e o `adb` num computador. Só o app de debug deixa o `adb shell run-as` ver a pasta do app. A assinatura é outra: desinstale o app antes, e instale de novo a versão de teste depois.

Os tempos abaixo são "até": com a internet de pé, uma mensagem chega ao outro aparelho em poucos segundos.

### Ligar o celular ao chat

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 19.1 | No A1, ainda sem a ligação ao chat, toque na aba Chat (a quarta, depois de Contatos). | A aba mostra "Ligue este celular ao chat da empresa para conversar com os colegas." e o botão "Ligar ao chat". A aba não tem número. | ☐ | |
| 19.2 | No PC, abra a Nova conversa do chat e procure "Bruno". | O Bruno Lima não aparece: quem só tem celular só aparece depois de o celular abrir o chat. | ☐ | |
| 19.3 | No A1, toque em "Ligar ao chat". Na tela Chat da empresa, escreva o código e toque em "Ligar ao chat". Depois, toque no voltar. | A tela diz "Ligado ao chat da ACME Comércio Ltda.", e o voltar leva de volta à aba Chat. A aba mostra "Nenhuma conversa ainda", com "Converse com os colegas da sua empresa, mande arquivos e fotos, e monte grupos." e o botão "Começar uma conversa" (ou as conversas que o Bruno já tinha no chat). | ☐ | |
| 19.4 | No PC, feche e abra de novo a Nova conversa. | Em até 1 minuto, o Bruno Lima aparece, com o ramal 2001. | ☐ | |

### As mensagens e a leitura

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 19.5 | No A1, toque em "Começar uma conversa". Olhe a tela e toque em "Ana Souza". | A Nova conversa tem a busca "Procurar pelo nome ou pelo ramal", o atalho "Novo grupo", "COLEGAS NO CHAT", "Aparecem só os colegas da sua empresa que já usam o chat." e a Ana Souza com "Ramal 2003". O toque abre a conversa com ela: no alto, o nome, "Ramal 2003" e o botão de ligar; embaixo, o clipe, o campo "Escreva uma mensagem" e o Enviar. | ☐ | |
| 19.6 | No A1, escreva `Bom dia. Você viu o pedido da ACME?`, aperte o Enter do teclado e escreva `Pode me ligar?`; toque no Enviar. | O Enter pula linha, e o Enviar manda: o balão do A1 tem as duas linhas, à direita, com a hora. Em poucos segundos, a mensagem chega ao PC e ao A2. No A2, a lista mostra o Bruno Lima com a prévia e o número 1, a aba Chat tem o número 1, e a notificação "Bruno Lima" mostra o começo do texto. O PC também mostra 1 não lida. | ☐ | ☐ |
| 19.7 | No A2, abra a conversa com o Bruno. Olhe o PC. | A mensagem está lá. O número some no A2 e, em poucos segundos, **também no PC** (a leitura vale nos dois aparelhos da Ana). A notificação sai do A2. | | ☐ |
| 19.8 | No PC, responda `Te mando o contrato em 5 minutos.`. | A mensagem chega ao A1, à esquerda, e o A2 a mostra como da Ana (na lista, "Você: Te mando o contrato em 5 minutos."), sem número. | ☐ | ☐ |
| 19.9 | No A1, mande mais uma. Deixe o A2 na lista (sem abrir a conversa) e leia a mensagem no PC. | No A2, o número 1 aparece e, quando o PC lê, some sozinho, com a notificação. | | ☐ |

### O grupo

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 19.10 | No A1, na lista, toque no "+" → "Novo grupo". Escreva o nome `Entregas zona sul`, escolha a Ana Souza e toque em "Criar grupo com 2 pessoas". | O grupo abre, com "Você criou o grupo" e "Você pôs Ana Souza no grupo" e, no alto, "2 pessoas · ver os membros". O grupo aparece no PC e no A2. | ☐ | ☐ |
| 19.11 | No A1, volte à lista. No A2, mande `Saiu a rota de hoje.` no grupo. No A1, toque na notificação. | O A1 avisa: a notificação diz "Ana Souza no Entregas zona sul", com "Saiu a rota de hoje.". O toque abre o grupo, e o balão da Ana tem o nome dela em cima. | ☐ | ☐ |
| 19.12 | No A1, abra o grupo e toque no alto ("2 pessoas · ver os membros"). Toque em "Tirar" na Ana Souza e confirme. | Os membros: "Bruno Lima (você)" com "Ramal 2001 · criou o grupo", a Ana Souza com "Tirar", o texto de quem cuida do grupo, "Pôr pessoas no grupo" e "Sair do grupo". O "Tirar" pergunta "Tirar Ana Souza do grupo?", com "Ana Souza deixa de ver as mensagens novas do grupo.". Depois dele, o grupo sai do PC e do A2, e o A1 mostra "Você tirou Ana Souza do grupo". | ☐ | ☐ |
| 19.13 | No A1, toque em "Pôr pessoas no grupo", escolha a Ana Souza e toque em "Pôr 1 pessoa no grupo". | O A1 mostra "Você pôs Ana Souza no grupo", e o grupo volta ao PC e ao A2. | ☐ | ☐ |
| 19.14 | No A1, nos membros, toque em "Sair do grupo" e confirme. | A pergunta "Sair do grupo?" diz "Para voltar, quem cuida do grupo precisa pôr você de novo.". Depois dela, o grupo sai da lista do A1. No PC e no A2, o grupo mostra "Bruno Lima saiu do grupo", e a Ana passa a cuidar dele. | ☐ | ☐ |

### As fotos e os arquivos

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 19.15 | No A1, na conversa com a Ana, toque no clipe. | A folha de baixo tem "Foto da galeria", "Tirar foto" e "Arquivo". Nenhuma janela do Android pede permissão, nem aqui nem nas linhas seguintes. | ☐ | |
| 19.16 | Toque em "Tirar foto", tire uma foto com o lugar ligado na câmera, confirme e toque no Enviar. No PC, abra a foto, toque em "Baixar" e, no arquivo baixado, abra Propriedades → Detalhes. | A foto aparece em cima do campo, com o "×", antes do Enviar. Depois, ela aparece pequena no A1, no PC e no A2. No PC, os detalhes do arquivo **não** têm a seção GPS (latitude e longitude). | ☐ | ☐ |
| 19.17 | Toque em "Foto da galeria", escolha duas fotos tiradas com o lugar (as da lista do começo) e toque no Enviar. No PC, baixe uma delas e olhe os detalhes. | As duas chegam como fotos, cada uma numa mensagem. No PC, sem a seção GPS, também na que a Galeria do A1 mostra com o lugar. | ☐ | |
| 19.18 | No A1, toque numa foto. Toque em "Salvar", escolha uma pasta e confirme. Depois, toque em "Compartilhar". | A foto grande abre no fundo preto, com o nome, quem mandou, o dia e a hora, "Salvar" e "Compartilhar". O "Salvar" pede ao Android onde guardar, e a foto aparece lá (no app de arquivos). O "Compartilhar" abre a lista de apps do Android. | ☐ | |
| 19.19 | No PC, mande o arquivo de 20 MB ao Bruno. No A1, toque no balão dele e, depois, em "Salvar". | O balão mostra o nome, o tamanho e o tipo. O toque baixa o arquivo e o abre com o app que o Android escolher (ou pergunta qual). O "Salvar" pede onde guardar, e o arquivo aparece lá. | ☐ | |
| 19.20 | No A1, toque no clipe → "Arquivo", escolha o arquivo de 20 MB e toque no Enviar. | O balão fica "Enviando…" enquanto o arquivo sobe e, depois, mostra a hora. O arquivo chega ao PC e abre lá. | ☐ | |
| 19.21 | No PC, mande o `.apk` ao Bruno. No A1, olhe o balão e toque nele. | O balão do `.apk` só tem o "Salvar", sem o ícone de abrir. O toque também salva (pede onde guardar): o app nunca abre a instalação. | ☐ | |
| 19.22 | Desative por um momento os apps que abrem PDF no A1 (Configurações → Apps → o app → Desativar; num celular sem nenhum, nada a fazer). No PC, mande o PDF pequeno, e toque nele no A1. Depois, ative os apps de novo. | O aviso "Nenhum app deste celular abre este arquivo." aparece por uns segundos, e nada abre. O "Salvar" continua funcionando. | ☐ | |
| 19.23 | No A1, mande uma mensagem com o modo avião ligado. Desligue o modo avião e toque em "Tentar de novo". | Com o modo avião, a faixa "Sem conexão com o chat. Tentando de novo…" aparece, e a mensagem fica "Não enviada", com "Tentar de novo". Depois do toque, ela vai, uma vez só (o PC mostra uma mensagem, e não duas). | ☐ | |

### A pasta do chat e a câmera (com o APK de debug)

Com o app de debug instalado num celular (como no começo da seção), entrado, ligado ao chat e com uma conversa aberta. Para ver a pasta do chat no computador: `adb shell run-as br.com.starsonic.phone ls -R cache/chat` (cada pessoa tem uma pasta com o id dela; a `envio` guarda as fotos da câmera e as cópias que sobem).

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 19.24 | Toque no clipe → "Tirar foto", tire uma foto e confirme. Com ela em cima do campo, gire o celular (deitado e de novo de pé) e rode o comando. | A foto continua em cima do campo depois de girar. A pasta `envio` tem a foto (`IMG_<data>_<hora>.jpg`). | ☐ | ☐ |
| 19.25 | Tire a foto com o "×" dela e rode o comando de novo. | A pasta `envio` fica vazia: a foto, com o GPS, saiu do celular. | ☐ | ☐ |
| 19.26 | Tire outra foto, mande-a e, depois que o balão mostrar a hora, rode o comando. | A pasta `envio` fica vazia: o original da câmera saiu quando a cópia sem o GPS ficou pronta, e a cópia, quando a mensagem chegou. A pasta `mini` tem a miniatura da foto. | ☐ | ☐ |
| 19.27 | Ligue "Não manter atividades" (Configurações → Sistema → Opções do desenvolvedor). Toque no clipe → "Tirar foto", tire a foto e confirme. Mande-a. No fim, desligue a opção. | Na volta da câmera, a conversa abre de novo (o Android a recriou) com a foto em cima do campo. Ela vai e chega ao outro aparelho. | ☐ | ☐ |

### O app fechado, a queda e a tela bloqueada

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 19.28 | No A1, tire o app da lista de apps recentes e apague a tela. No PC, mande três mensagens ao Bruno. | Em poucos segundos, o A1 toca o som da notificação, e a gaveta tem **uma** notificação "Ana Souza", com as três mensagens (até as 5 mais novas). Em Configurações → Apps → Starsonic Phone → Notificações, o canal se chama "Mensagens do chat". O toque na notificação abre o app na conversa com a Ana. | ☐ | |
| 19.29 | No A1, com o app aberto na aba Chat, ligue o modo avião por **5 minutos**. Nesse tempo, mande duas mensagens do PC. Depois, apague a tela do A1 e desligue o modo avião. | Com o modo avião, a aba mostra a faixa "Sem conexão com o chat. Tentando de novo…". Em até 1 minuto depois de a internet voltar, o A1 avisa com som, numa notificação "Ana Souza" com "2 mensagens não lidas". Com o app aberto de novo, a faixa sumiu e as duas mensagens estão na conversa. | ☐ | |
| 19.30 | Mande uma mensagem do PC ao Bruno e não a leia no A1. Reinicie o A1, desbloqueie e não abra o app. Depois, mande mais uma do PC. | Sem abrir o app, a notificação "Ana Souza" volta **sem** som, com "1 mensagem não lida" (a conversa que ficou sem ler). A mensagem nova avisa com som, como no 19.28. | ☐ | |
| 19.31 | No A1, ligue o ajuste do Android que esconde o conteúdo das notificações na tela bloqueada (em geral, Configurações → Notificações → Tela de bloqueio → conteúdo sensível; o nome muda com a marca). Bloqueie o A1 e mande uma mensagem do PC. Depois, desbloqueie. | Na tela bloqueada, a notificação diz só "Chat" e "Nova mensagem", sem o nome e sem o texto. Desbloqueado, ela mostra "Ana Souza" e o texto. | ☐ | ☐ |
| 19.32 | Ligue o ajuste contrário (mostrar todo o conteúdo na tela bloqueada) e repita. | Na tela bloqueada, a notificação mostra "Ana Souza" e o começo do texto. Volte o ajuste ao que era. | ☐ | ☐ |
| 19.33 | Do PC, ligue para o ramal `2001` e atenda no A1. Com a ligação em andamento, mande uma mensagem do A2 ao Bruno. | A ligação continua sem nenhum corte nem som do chat: a notificação chega **sem** som, e nada abre por cima da tela da ligação. Depois da ligação, a mensagem está na conversa. | ☐ | |
| 19.34 | No A1, ligue o "Não perturbe" (a pílula do alto da tela principal). Mande duas mensagens do PC. Depois, desligue o "Não perturbe". | Nenhuma notificação do chat aparece, mas o número da aba Chat e o da conversa contam as duas mensagens. | ☐ | |

### A troca de conta e o diagnóstico

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 19.35 | No A1, deixe uma mensagem da Ana sem ler (com a notificação na gaveta) e abra uma foto antes. Depois, Menu → Configurações → o lápis de Editar conta: troque o ramal para `2009`, o nome para `Diego Rocha`, ponha a senha e toque em Entrar. | Logo depois de Entrar, a aba Chat não tem nenhuma conversa do Bruno ("Nenhuma conversa ainda"), e a notificação da Ana sai da gaveta. Nenhuma tela mostra o que era do Bruno. No PC, a Nova conversa passa a ter o Diego Rocha. | ☐ | |
| 19.36 | Volte à conta do Bruno (o Editar com o ramal `2001` e o nome `Bruno Lima`). | As conversas do Bruno voltam, com as mensagens (elas vêm do servidor), e as fotos aparecem de novo, baixadas outra vez. | ☐ | |
| 19.37 | Menu → Configurações → Sair da conta → "Sair". Mande uma mensagem do PC ao Bruno. Entre de novo com o ramal `2001`. | Depois do Sair, nenhuma notificação do chat aparece: sem conta, o chat para. Depois de Entrar, a mensagem está na conversa (o celular continua ligado ao chat, sem pedir o código). | ☐ | |
| 19.38 | Menu → Sobre → Enviar diagnóstico (para o Gmail ou o WhatsApp) e abra o arquivo. Procure os textos mandados nas linhas acima, os nomes (Ana Souza, Bruno Lima, Entregas zona sul), o nome do PDF e do `.apk` e o código `STAR-TEST-0001`. | Nenhum deles está lá. Do chat, o arquivo só tem estados: "chat: conectado", "chat: caiu (código N)", "chat: nova tentativa em N s", "chat: fora do chat" e "chat: outra pessoa". | ☐ | |

### A bateria num dia de trabalho

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 19.39 | Com o A1 entrado, ligado ao chat e com tudo concedido, carregue até 100 % e use o celular num dia de trabalho (umas 9 horas), quase sempre com a tela apagada, recebendo umas 20 mensagens ao longo do dia (do PC ou do A2). Anote a carga no começo e no fim e o consumo do Starsonic Phone em Configurações → Bateria. Compare com a medida da seção 8. | A1: `____` % em `____` h (app: `____` %). O responsável aprova o consumo do canal do chat, que fica aberto com o app fechado (spec do chat no celular, §11). | ☐ | |

## 20. A lista da empresa (0.2.3-rc.2)

A lista de contatos da empresa no celular: o técnico cola o link da planilha na página da empresa, o servidor do chat a lê, e o celular ligado ao chat a mostra na aba Contatos, nas ligações e no Recentes. Faça esta seção com **um celular** (o A1) e **um computador** com a página de administração do chat. O 20.21 usa o celular mais simples que vocês têm (pode ser o próprio A1); o 20.22 e o 20.23 voltam ao A1.

O que você precisa, tudo fora do repositório:
- **O chat de teste** na versão `0.5.0-rc.2` ou mais nova (com o `0.5.0-rc.1`, o celular só confere a lista como no 20.7, sem o aviso dos passos 20.22 e 20.23), com a empresa de teste **ACME Comércio Ltda** (a da seção 19) e a saída para a internet liberada: é o servidor que abre o link da planilha (Google, Microsoft e Dropbox).
- **Uma planilha de teste** com as colunas `Nome`, `Número` e `Observação` e **três contatos inventados**. Ponha nela o `2005` (como "Helena Costa", com a observação "Financeiro"), o `2006` (como "Igor Mendes") e um número fixo (como "Carla Dias"). O `2005` e o `2006` são ramais de teste do mesmo servidor SIP, e você pode ligar deles ao A1.
- **Um link de cada tipo para essa mesma planilha**, compartilhado para qualquer pessoa com o link: o do Google Planilhas, o de um arquivo do Google Drive, o do OneDrive, o do SharePoint e o do Dropbox.
- **O A1** entrado com o ramal `2001` e o nome `Bruno Lima`, **ligado ao chat** da empresa (Configurações → Chat da empresa, como no 19.3), com a permissão dos contatos dada. Na agenda do A1, ponha o contato "Helena Costa" com o número `2005` (o 20.9 usa esse contato; ponha-o depois do 20.8, para o 20.8 mostrar a lista como veio).
- **O app do PC** não entra nesta seção: ele não muda.

Os tempos abaixo são "até": com a internet de pé, o servidor lê a planilha em poucos segundos.

### O técnico cola o link na página da empresa

| # | Passo | Resultado esperado | A1 |
|---|-------|--------------------|----|
| 20.1 | No computador, abra a página da empresa na administração do chat. Procure o quadro "LISTA DE CONTATOS". Cole, no campo "Planilha da empresa", o link do **Google Planilhas** e aperte "Salvar". | O quadro mostra "Lendo a planilha…" e, em até 30 segundos (ou recarregue a página), "Atualizada às HH:MM · 3 contatos" (a hora de agora, no horário de Brasília). Aparecem também os botões "Atualizar agora" e "Tirar a lista". | ☐ |
| 20.2 | Cole o link do **arquivo do Google Drive** e aperte "Salvar". | Igual ao 20.1: "Atualizada às HH:MM · 3 contatos". | ☐ |
| 20.3 | Cole o link do **OneDrive** e aperte "Salvar". | Igual ao 20.1. | ☐ |
| 20.4 | Cole o link do **SharePoint** e aperte "Salvar". | Igual ao 20.1. | ☐ |
| 20.5 | Cole o link do **Dropbox** e aperte "Salvar". | Igual ao 20.1. | ☐ |
| 20.6 | Cole um texto que não é um link `https://` (um caminho de arquivo, como `C:\contatos\lista.csv`) e aperte "Salvar". Depois, cole o link de uma planilha que **não** está compartilhada e aperte "Salvar". | O primeiro mostra uma página de erro com o título "Link inválido" e o texto "Use um link https://."; a lista de antes não muda. O segundo mostra, no quadro, "Não consegui abrir o link. Confira se a planilha está compartilhada para qualquer pessoa com o link." e, embaixo, "Última lista: às HH:MM · 3 contatos". Volte ao link bom e aperte "Salvar" antes de seguir. | ☐ |

### A lista chega ao celular

| # | Passo | Resultado esperado | A1 |
|---|-------|--------------------|----|
| 20.7 | No A1, com o app aberto, vá a Menu → Configurações → Chat da empresa. Com o chat `0.5.0-rc.2`, a lista chega ao celular **em poucos segundos** depois do "Salvar" do 20.1, sem reabrir o app. (Com o chat `0.5.0-rc.1`, que ainda não avisa o celular, só confere a lista na hora quem usa Configurações do Android → Apps → Starsonic Phone → "Forçar parada" e abre o app de novo, ou volta ao app depois de 15 minutos da última conferência; abrir as Configurações do app não faz o celular conferir.) | Em Configurações → Chat da empresa, abaixo da ligação, aparece "Lista da empresa: 3 contatos · atualizada às HH:MM". | ☐ |
| 20.8 | Toque na aba Contatos. | Aparecem as pílulas "Todos", "Meus" e "Empresa". Toque em "Empresa": estão lá "Helena Costa" (com "2005 · Financeiro"), "Igor Mendes" e "Carla Dias", cada um com a etiqueta "Empresa" e sem menu. Toque em "Meus": só a agenda do celular. Em "Todos", os dois grupos juntos, em ordem alfabética. | ☐ |
| 20.9 | Com o contato "Helena Costa" e o número `2005` na agenda do A1 (como no começo da seção), olhe o "Todos" e o "Empresa". | No "Todos", a "Helena Costa" aparece **uma vez só**, a da agenda do celular, sem a etiqueta (a regra R16 do PC). No "Empresa", a lista inteira continua, com a Helena Costa. | ☐ |
| 20.10 | Na busca, escreva "igor", depois "3456" (parte do número fixo da Carla Dias) e depois apague. Com o "Empresa" escolhido, repita. | A busca vale para os dois grupos, pelo nome ou pelos dígitos do número. Sem texto, a lista volta inteira. | ☐ |
| 20.11 | Tire a permissão dos contatos do app (Configurações do Android → Apps → Starsonic Phone → Permissões) e abra a aba Contatos. | O "Meus" mostra o aviso da permissão, com o "Permitir". O "Empresa" funciona, e o "Todos" mostra a lista da empresa com o aviso em cima. Dê a permissão de novo. | ☐ |
| 20.12 | Toque no "+" ao lado da busca. | Abre a tela de contato novo do app de contatos do Android, sem pedir permissão nenhuma. Num celular sem app de contatos, o app avisa "Este celular não tem um app de contatos." por uns 2 segundos. | ☐ |

### Ligações e Recentes

| # | Passo | Resultado esperado | A1 |
|---|-------|--------------------|----|
| 20.13 | Na aba Contatos, no "Empresa", toque na linha do "Igor Mendes" (ou no botão redondo de ligar dela). Espere atender e desligue. | A ligação sai para o `2006`, sem menu antes. A tela de chamada mostra "Igor Mendes". Depois do Desligar, o Recentes mostra a ligação feita com o nome "Igor Mendes". | ☐ |
| 20.14 | Digite no Teclado um número da lista que **não** está na agenda do celular (o `2006`) e ligue. | A tela de chamada e o Recentes mostram o nome "Igor Mendes". As sugestões do Teclado, enquanto você digita, são só as da agenda do celular. | ☐ |
| 20.15 | Do ramal `2006`, ligue para o A1 e deixe tocar. Atenda ou recuse. | A ligação que toca (na tela e na notificação) mostra "Igor Mendes", e o Recentes guarda o nome. Se o número também está na agenda do celular, vale o nome da agenda (ela vem primeiro). | ☐ |

### Mudar a planilha, tirar a lista e as trocas

| # | Passo | Resultado esperado | A1 |
|---|-------|--------------------|----|
| 20.16 | Na planilha, troque o nome da "Carla Dias" por "Carla Dias Souza". Na página da empresa, aperte "Atualizar agora". No A1, volte ao app depois de 15 minutos da última conferência (ou use o "Forçar parada" e abra o app de novo). | A página mostra "Atualizada às HH:MM · 3 contatos". No A1, o "Empresa" passa a mostrar "Carla Dias Souza", e a linha das Configurações mostra a hora nova. | ☐ |
| 20.17 | Na página da empresa, aperte "Tirar a lista". No A1, volte ao app depois de 15 minutos (ou o "Forçar parada" e abra o app de novo). | A página fica sem o link e sem a situação. No A1, a aba Contatos volta a ser a de antes, sem as pílulas e sem a etiqueta, e a linha "Lista da empresa" some das Configurações. Cole o link de novo, aperte "Salvar" e espere a lista voltar ao A1 antes de seguir. | ☐ |
| 20.18 | No A1, Menu → Configurações → o lápis de Editar conta: troque o ramal para `2009` e o nome para `Diego Rocha`, ponha a senha e toque em Entrar. Olhe a aba Contatos e a linha das Configurações. Depois, Configurações → Sair da conta → "Sair", e entre de novo com a conta do Bruno Lima (o ramal `2001`, o nome `Bruno Lima` e a senha dele): o 20.19 precisa dele ativo no chat. | A lista **fica** depois do Editar e depois do Sair: a ligação ao chat fica, e a lista é da empresa, não da pessoa. As três pílulas e a linha "Lista da empresa: 3 contatos · atualizada às HH:MM" continuam. | ☐ |
| 20.19 | Na página da empresa, em "PESSOAS NO CHAT", aperte "Tirar do chat" na linha do "Bruno Lima". No A1, volte ao app (ou use o "Forçar parada" e abra o app de novo). | O celular perde a lista **junto com a ligação ao chat**: a aba Contatos fica sem pílulas e sem a etiqueta, o Recentes volta a mostrar só o nome da central, e a aba Chat volta a pedir "Ligar ao chat". | ☐ |
| 20.20 | Menu → Sobre → Enviar diagnóstico (para o Gmail ou o WhatsApp) e abra o arquivo. Procure o link da planilha, os nomes da lista e os números dela. | Nenhum deles está lá. Da lista, o arquivo só tem estados e contagens, como "lista da empresa: 3 contatos", "lista da empresa: sem mudança" e "lista da empresa: apagada". | ☐ |

### A lista de 10.000 contatos num celular simples

Este passo confere a lista no tamanho máximo (10.000 contatos) no celular mais simples que vocês têm. O celular precisa estar entrado e ligado ao chat da ACME (Configurações → Chat da empresa, como no 19.3; depois do 20.19, ligue-o de novo).

Antes, monte no Google Planilhas a planilha de teste, só com nomes inventados. As fórmulas são as do Planilhas em português, com o `;` como separador:

1. Na linha 1, escreva os títulos: `Nome` na A1, `Número` na B1 e `Observação` na C1.
2. Na A2, escreva `="Contato "&TEXTO(LIN()-1;"00000")`.
3. Na B2, escreva `=11900000000+LIN()`.
4. Selecione a A2 e a B2 e arraste as duas fórmulas até a linha 10001. A planilha fica com 10.000 contatos, do "Contato 00001" ao "Contato 10000".
5. Compartilhe a planilha para qualquer pessoa com o link.

| # | Passo | Resultado esperado | Celular simples |
|---|-------|--------------------|-----------------|
| 20.21 | No computador, cole o link dessa planilha na página da empresa, aperte "Salvar" e espere o quadro mostrar "Atualizada às HH:MM · 10000 contatos". No celular, use Configurações do Android → Apps → Starsonic Phone → "Forçar parada" e abra o app de novo. Toque na aba Contatos e em "Empresa". Na busca, escreva "Contato 09999", uma letra de cada vez, e depois apague. Role a lista para baixo e para cima, rápido, por uns 10 segundos. Por fim, vá a Menu → Configurações → Chat da empresa. | A aba Contatos abre sem travar. Cada letra aparece no campo na hora, e a lista acompanha a busca sem o app travar. A lista rola sem travar. A linha das Configurações diz "Lista da empresa: 10000 contatos · atualizada às HH:MM". No fim, cole de novo o link da planilha de três contatos e aperte "Salvar". | ☐ |

### O aviso: a lista nova em poucos segundos (chat 0.5.0-rc.2)

Antes, deixe no chat a planilha de três contatos (como no fim do 20.21) e o A1 com a lista de três contatos. Estes dois passos só valem com o chat `0.5.0-rc.2` ou mais novo.

| # | Passo | Resultado esperado | A1 |
|---|-------|--------------------|----|
| 20.22 | Na planilha, ponha um quarto contato inventado: "Diego Rocha", número `2008`. Na página da empresa, aperte "Atualizar agora". No A1, não faça nada: deixe o app aberto na aba Contatos, em "Empresa". Depois, repita com um quinto contato, mas com o app **fechado** (saia pelo Voltar e deixe o celular parado, com a tela apagada, sem "Forçar parada"); abra o app uns 10 segundos depois do "Atualizar agora". | A página mostra "Atualizada às HH:MM · 4 contatos". No A1, o "Diego Rocha" aparece no "Empresa" em poucos segundos, sem tocar em nada. No segundo caso, o contato novo já está na lista quando o app abre, sem esperar 15 minutos. A linha das Configurações mostra a contagem e a hora novas. | ☐ |
| 20.23 | Na página da empresa, aperte "Tirar a lista". No A1, olhe a aba Contatos sem tocar em nada (e, em outra tentativa, com o app fechado, abrindo-o uns 10 segundos depois). | A lista sai do celular em poucos segundos: a aba Contatos volta a ser a de antes, sem as pílulas e sem a etiqueta, e a linha "Lista da empresa" some das Configurações. Cole o link de novo, aperte "Salvar" e espere a lista voltar ao A1. | ☐ |

## 21. A versão da loja e a 0.3.0 (0.3.0-rc.1)

A 0.3.0 é a primeira versão estável e a primeira da Google Play. O app passa a ter duas versões do mesmo código: a do **link** (o APK do GitHub, que se atualiza por lá) e a da **loja** (a da Play, sem atualizador). Esta seção confere a da loja, a troca do link pela loja, a atualização de uma `-rc` para a estável e os consertos que vieram junto. Faça com **dois celulares** (A1 e A2). A localização, o chat e a lista da empresa (seções 18 a 20) valem nas duas versões; aqui entram só os consertos novos deles.

O que você precisa, tudo fora do repositório:
- **O teste interno da Play Console** com o pacote `StarsonicPhone-android-0.3.0-rc.1.aab` (baixado do release `android-v0.3.0-rc.1` e enviado por quem cuida da loja), e o e-mail de cada celular na lista de testadores. A primeira versão só chega com o passo da chave da Play feito (README, "Chave de assinatura"): sem ele, o 21.3 não instala.
- **O chat de teste e um PC** com o app do Windows, como nas seções 18 e 19: a empresa **ACME Comércio Ltda** com a localização ligada e o expediente cobrindo o teste, o ramal `2003` ("Bruno Lima") **marcado** com "Manda a localização", o `2001` ("Ana Prado") também marcado, o `2009` ("Diego Rocha") **sem** a marca, e a **Ana Souza**, aqui no ramal `2005`, com o chat no PC e no A2.
- **O A1** com o app **do link numa versão mais velha** que a `0.3.0-rc.1` (por exemplo, a `0.2.3-rc.2`, instalada pelo APK do release), entrado com o ramal `2003` e o nome `Bruno Lima`, ligado ao chat (como no 19.3) e com algumas ligações nos Recentes. A versão do link e a da loja têm o mesmo `versionCode`: a Play só oferece "Atualizar" por cima de um app do link **mais velho**.
- **O A2** sem o app, para o 21.1 (que o instala pela Play e o liga ao chat como a Ana Souza) e o 21.2. Para o 21.4, o APK da `0.3.0-rc.1` **do link** (o do release), que vai por cima do app da loja.
- **Uma central local de teste** que recusava a ligação do celular (a que não aceitava a oferta com texto em tempo real) e a central em nuvem de teste da seção 3, com um ramal de cada uma e um segundo ramal em cada, para ligar entre eles.
- **Os arquivos:** um de uns 20 MB, um de mais de 25 MB e um PDF pequeno.
- Para o 21.4: a `0.3.0` já publicada (a tag `android-v0.3.0`), para ela estar no `canal-teste-android`.

### Instalar pela loja

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 21.1 | No A2 (sem o app), abra o convite do teste interno da Play, toque em "Instalar" e abra o app. Entre com o ramal `2005` (o nome "Ana Souza") e siga a tela Permissões. Ligue o A2 ao chat, como no 19.3 (o 21.8 precisa dele ligado). Vá a Menu → Sobre. Depois, nas configurações do Android, procure Apps → "Acesso especial a apps" (o nome muda de marca para marca) → "Instalar apps desconhecidos". | Instala e abre como o app do link: Entrar, Permissões e conta funcionam, e o Chat da empresa diz "Ligado ao chat da ACME Comércio Ltda.". O Sobre mostra `0.3.0-rc.1`. Na lista "Instalar apps desconhecidos", o Starsonic Phone **não aparece** (o app da loja não tem essa permissão). | | ☐ |
| 21.2 | No A2, deixe o app aberto por uns 2 minutos, feche e abra de novo, e repita 15 minutos depois. Olhe a tela principal e, nas configurações do Android, Apps → Starsonic Phone → Notificações. | Nenhum aviso "Nova versão do Starsonic Phone disponível". A lista de notificações do app não tem a categoria "Atualizações". Quem avisa de versão nova é a loja. | | ☐ |
| 21.3 | No A1 (o app do link mais velho, com a conta, os Recentes e a ligação ao chat), abra a página do app no teste interno da Play e toque em "Atualizar". Abra o app. Depois, vá a Menu → Configurações → Chat da empresa, à aba Recentes e a Menu → Sobre. | A Play atualiza por cima, sem desinstalar. O app abre já entrado com o ramal `2003`, sem pedir a senha. Os Recentes são os de antes. O Chat da empresa diz "Ligado ao chat da ACME Comércio Ltda.", sem pedir o código de novo. O Sobre mostra `0.3.0-rc.1`. Nenhum aviso de versão nova. Se o app do link já tinha mostrado a notificação "Atualizações" (como no 7.11), a categoria some das notificações do app. Se a Play disser que não dá para atualizar por causa da assinatura, **pare**: a chave da Play não é a do link (o passo da chave do README). | ☐ | |
| 21.4 | Com a `0.3.0` já publicada, no A2 (o app da loja do 21.1, entrado e ligado ao chat), instale o APK da `0.3.0-rc.1` **do link por cima do app da loja**: baixe `StarsonicPhone-android-0.3.0-rc.1.apk` do release `android-v0.3.0-rc.1` e abra o arquivo, como no 1.1. Abra o app, feche e abra de novo. Quando o aviso aparecer, toque em "Atualizar" e confirme no Android. Depois, abra o app de novo e, 15 minutos depois, mais uma vez. | O APK do link instala por cima do app da loja, sem desinstalar: o app abre entrado com o ramal `2005` e ligado ao chat, sem pedir a senha (se o Android recusar por causa da assinatura, **pare**, como no 21.3: a chave da Play não é a do link). A `0.3.0-rc.1` procura no canal de teste e vê a `0.3.0`: "Nova versão do Starsonic Phone disponível (0.3.0). Atualizar agora?". Depois de atualizar, o Sobre mostra `0.3.0`, e a conta continua lá, sem pedir a senha. Já na estável, o app procura no canal estável: nas aberturas seguintes, nenhum aviso, e o diagnóstico tem "atualização: nada novo (publicada 0.3.0, instalada 0.3.0)" (a linha só sai se o canal estável já tiver a `0.3.0` ou mais nova). Se a `0.3.0` ainda não saiu, pule este passo. | | ☐ |

### A política de privacidade e o diagnóstico

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 21.5 | No A1, vá a Menu → Sobre e olhe as linhas entre "Telefone de suporte" e "Código-fonte". Toque em "Política de privacidade". | Há a linha **"Política de privacidade"**, com o texto `starsonic.com.br/politica-de-privacidade-app`. O toque abre o navegador em `https://starsonic.com.br/politica-de-privacidade-app`, com a página carregada (confira o que ela diz contra `docs/privacidade-android-loja.md`). | ☐ | |
| 21.6 | Nos dois celulares, Menu → Sobre → Enviar diagnóstico (para o Gmail ou o WhatsApp) e abra o arquivo. Olhe a primeira linha. No A2, faça uma vez com a loja (depois do 21.2) e outra com o app do link (no 21.4, antes de atualizar). | No app da loja, a primeira linha é do tipo `app: Starsonic Phone 0.3.0-rc.1 (versão da loja) começou, Android …`, e o arquivo não tem linhas "atualização:". No app do link, a linha diz `(versão do link)`. | ☐ | ☐ |

### Os consertos do chat

Estes três valem para o app do link e para o da loja. Faça com o chat de teste e o PC.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 21.7 | No A1, numa conversa, toque no clipe → "Arquivo" e escolha o arquivo **de mais de 25 MB**. Se houver um app de arquivos que não diga o tamanho (alguns apps de nuvem), escolha-o por ele. Depois, escolha o de uns 20 MB. | O de mais de 25 MB: "Este arquivo passa de 25 MB.", e ele não vira anexo (nada é enviado). O de uns 20 MB anexa e vai (como no 19.20). Se nenhum app do celular esconder o tamanho, o primeiro caso vale só com o app de arquivos comum: anote. | ☐ | |
| 21.8 | No PC, entre no chat da Ana Souza (ramal `2005`) em **outro computador**, que ela ainda não usou (como no 22.30 do roteiro do Windows). No A2, com o app **fechado** (saia pelo Voltar e apague a tela), espere o aviso e toque nele. | Chega a notificação "Seu chat entrou em outro computador: <nome do PC>". O toque **abre o app na aba Chat** (antes, o toque não abria nada). Com o app na frente, a faixa com o mesmo texto aparece na lista, como antes. | | ☐ |
| 21.9 | A Ana, no PC, cria um grupo com o Bruno e manda o PDF pequeno. No A1, sem tocar no arquivo, a Ana tira o Bruno do grupo; no mesmo instante, toque no arquivo, antes de a lista mudar. | O aviso **"Não deu para abrir o arquivo. Tente de novo."** aparece por uns segundos (antes, nada aparecia). Um arquivo vencido continua com "Arquivo expirado", e sem rede, com o aviso de sem conexão. A falha é difícil de provocar com o servidor de teste: se não conseguir, anote "não provocado" (o texto tem teste automático, o `ChatTextosTest`). | ☐ | |

### Os consertos da localização

Faça no A1, com a localização da empresa ligada e o `2003` marcado. Os dois valem para as duas versões.

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 21.10 | No A1, num celular que ainda não viu a explicação (instale de novo, ou ligue o celular ao chat de novo, como no 18.26 e no 18.27), abra o app. Toque em "Continuar" na explicação e, na tela Permissões, olhe a seção "Para a localização". Toque em "Permitir" na localização precisa e volte ao app. Repita o abrir e voltar das Permissões umas 5 vezes. | A explicação abre uma vez. Depois do "Continuar", a tela Permissões **mostra a seção "Para a localização"** (com "Localização precisa" e "Localização o tempo todo") e ela **não some** depois de uns segundos nem ao voltar da janela do Android. | ☐ | |
| 21.11 | No A1, já com a explicação vista pelo `2003`, use Menu → Configurações → o lápis de Editar conta, troque para o ramal `2001` (o nome "Ana Prado", marcado), ponha a senha dele e toque em Entrar. Olhe a tela principal até a explicação abrir, toque em "Continuar" e, depois, abra Menu → Configurações → Permissões e bateria. Editar de novo, com o mesmo ramal `2001` e só o nome trocado. Por fim, Editar para o ramal `2009` (o nome "Diego Rocha", **sem** a marca): olhe a tela principal por uns 30 segundos e abra Permissões e bateria. Se der, faça as duas trocas de ramal também com a internet do celular fraca (longe do Wi-Fi, por exemplo). | Com o ramal `2001`, a explicação "A sua empresa ligou a localização" abre **de novo**, para a conta nova: a marca de "vista" é de quem a viu (o `2003`) e não vale para o `2001`. Ela abre **uma vez**, só depois de o app entrar no chat como a conta nova (com a internet fraca, demora mais), e **nada pisca** antes: ela não abre e fecha, e nenhum aviso da localização aparece na faixa. A seção "Para a localização" das Permissões e o pedido do Android só vêm depois do "Continuar" dela. Com o mesmo ramal e só o nome trocado, a explicação **não** volta. Com o `2009`, **nada** da localização, em nenhum momento: nem a explicação (nem por um instante), nem um aviso da localização na faixa, nem a seção "Para a localização" nas Permissões. | ☐ | |

### As ligações para uma central local

| # | Passo | Resultado esperado | A1 | A2 |
|---|-------|--------------------|----|----|
| 21.12 | Entre no A1 com um ramal da **central local de teste**. Ligue para o segundo ramal dela e atenda lá. Fale nos dois sentidos por uns 20 segundos. Depois, ligue do outro ramal para o A1 e atenda. | A ligação **toca, completa e tem áudio nos dois sentidos**, tanto a que o A1 faz quanto a que ele recebe (antes, essa central recusava a ligação feita pelo celular). | ☐ | |
| 21.13 | Na mesma ligação, toque em "Espera" e aguarde uns 10 segundos. Toque de novo no botão da espera, para retomar. | A ligação fica em espera e **volta** com o áudio nos dois sentidos, sem cair. A central local não recusa a espera nem a retomada. | ☐ | |
| 21.14 | Repita o 21.12 e o 21.13 num ramal da **central em nuvem de teste** (a da seção 3). | O mesmo: a central em nuvem continua ligando, em espera e retomando como antes. | ☐ | |

## Onde cada critério de sucesso é verificado

| Critério (spec §3) | Automático (a cada build) | Neste roteiro |
|--------------------|---------------------------|---------------|
| Instalar o APK pelo link, digitar o servidor, o ramal e a senha e completar uma ligação sem mexer em outro campo técnico | `LoginScreenTest` (emulador, contra o registrador falso), testes do motor no Linux, `check_apk.py` | 1, 2, 3.1 |
| Com o app fechado, a ligação toca (em tela cheia ou no alto da tela) no Wi-Fi e no 4G, depois de 1 hora parado e depois de reiniciar, em duas marcas | `ServiceTest`, `check-boot.sh` e `CallFlowTest` (emulador); `SipEngine` no Linux (registro de novo na troca de rede) | 3, 4 |
| Áudio nos dois sentidos; mudo, viva-voz, Bluetooth, espera, transferir e teclado (DTMF) | `CallFlowTest` (emulador) e os testes do motor no Linux, sem áudio de verdade | 3.1, 5 |
| Nenhum "MicroSIP"; o suporte identifica o app e a versão pelo Sobre e pelo User-Agent | `check_apk.py` (todo arquivo do APK), `AboutAndAccountTest` (versão), User-Agent recebido pelo registrador falso | 2.9, 9.2, 10.1 |
| Nada técnico além do servidor, do protocolo, do ramal e da senha | testes do núcleo (perfil e conta montada a partir dele), `LoginScreenTest` | 2.1 |
| Uma versão de teste nova chega como aviso e instala com a confirmação do Android | `UpdateDeciderTest` e `UpdaterTest` (JVM), `UpdatePromptTest` (emulador) | 7 |
| Consumo de bateria num dia em espera, medido e aprovado | — | 8 |
| Código-fonte completo junto de cada APK publicado | workflow `android-release` (APK, `versao-android.json` e código-fonte completo em cada release) | 7.1 |

### Critérios da 0.2 (spec da 0.2, §3)

| Critério | Automático (a cada build) | Neste roteiro |
|----------|---------------------------|---------------|
| Numa ligação, a segunda toca na tela de chamada, é atendida (a primeira vai para a espera), a pessoa alterna, e ao desligar a ativa a outra volta sozinha | `test_engine_hold` (motor, segunda ligação e `Activate`), `CallManagerTest` (JVM), `CallFlowTest` (emulador) | 11 |
| Transferência com consulta: concluir (as duas saem), cancelar, o colega não atende | `test_engine_transfer` (REFER com Replaces, NOTIFY 200 e 603), `CallManagerTest`, `CallFlowTest` | 12 |
| Conferência: juntar, separar, desligar; um sai e a ligação continua com o outro | `test_engine_conference` (`Join`/`Split` na mesa), `CallManagerTest`, `CallFlowTest` | 13 |
| Contatos do celular: a aba, ligar pelo nome, o nome na ligação recebida, na tela, na notificação e nos Recentes; sem a permissão, só números | `ContactsTest` e `CallManagerTest` (JVM), `ContactsFlowTest` (emulador), `test_call_messages` (`ContactDialString`), `check_apk.py` (`READ_CONTACTS` e nenhuma outra permissão nova) | 14 |
| A terceira ligação recebe ocupado; uma ligação da operadora em andamento continua bloqueando | `test_engine_hold` (486), `CallManagerTest` | 6, 11.12, 15 |
| Tudo acima com fone Bluetooth e viva-voz; bateria e dados numa conferência de 10 minutos | — | 15 |

### Critérios da 0.2.0-rc.2 (spec do visual do Windows, §1 e §11)

| Critério | Automático (a cada build) | Neste roteiro |
|----------|---------------------------|---------------|
| O visual do Windows em todas as telas, nos temas claro e escuro e com a letra no máximo | `StarsonicColorsTest` (as cores), `MainScreenTest` (os dois temas, o menu e a letra no máximo: a faixa de aviso com o Teclado e a navegação à mão em `theBannerLeavesTheDialerAndTheNavUsableAtTheLargestFontScale`, o número à vista em `theTypedNumberStaysInViewAtTheLargestFontScale`), `SettingsFlowTest` (as telas de dentro nos dois temas, o passo a passo do fabricante e as palavras inteiras com a letra no máximo: `thePermissionRowsKeepTheirWordsWholeAtTheLargestFont`, `theSettingsKeepTheirWordsWholeAtTheLargestFont`, `theSupportRowOfSobreKeepsItsWordsWholeAtTheLargestFont`), `CallFlowTest` (a segunda ligação, a consulta e a conferência, a letra no máximo na recebida e `theTransferPanelKeepsItsButtonsWholeAtTheLargestFont`), os prints que o CI guarda (`telas-<sha>`), comparados com o canvas; a volta do cabeçalho e a tela de abertura só no manual | 16.1 a 16.25, 16.71, 16.72 |
| Não perturbe: quem liga ouve ocupado, a perdida fica sem som, a que já toca continua, e a chave fica gravada | `CallManagerTest` (`do not disturb answers busy and logs a silent missed call`, `do not disturb spares the call already ringing`, `do not disturb wins over auto answer`), `CallSettingsStoreTest`, `CallFlowTest` (`doNotDisturbMakesTheCallerHearBusy`), `MainScreenTest` (`theChipsToggleAndChangeTheDot`) | 16.26 a 16.30, 16.41, 16.43 |
| Atender automático: o tempo, a contagem na recebida e só a mesma ligação que ainda toca; nada com uma segunda ligação, com o Não perturbe ou com uma ligação da operadora | `CallManagerTest` (`auto answer …`: o tempo, na hora, a segunda ligação, o Não perturbe, a ligação da operadora, a que parou de tocar e o microfone recusado), `CallFormatTest` (a contagem), `SettingsFormatTest`, `CallFlowTest` (`autoAnswerAnswersByItselfAfterTheTime`, `theIncomingScreenCountsDownTheAutoAnswer`), `SettingsFlowTest` (`autoAnswerAndItsTimeAreRemembered`) | 16.31 a 16.45 |
| Atender automático com o app fechado, com a tela apagada e logo depois de reiniciar o celular (o Android 14 pode recusar o microfone) | `ForegroundReentryTest` (JVM: o microfone recusado volta quando a pessoa atende à mão); o resto, só no manual (o emulador não repete a recusa do Android) | 16.36, 16.39, 16.70 |
| Rediscar: apagado sem ligação feita, liga para a feita mais nova, o nome no aperto longo e também na Nova ligação | `RedialTest`, `MainScreenTest` (`rediscarIsDisabledUntilACallIsMadeThenDialsTheLastOne`), `CallFlowTest` (`rediscarInNovaLigacaoDialsTheLastCall`) | 16.57 a 16.59 |
| A bolinha nos seis estados e a notificação fixa com o mesmo título | `StatusModelTest` (as seis linhas e os empates), `ConnectionTest`, `ConnectionNoticeTest`, `ServiceTest`, `MainScreenTest` (o título "Não perturbe (ramal …)"; o aviso do servidor inteiro no cartão, em `theUnreachableServerMessageIsWholeInTheAccountCard`), `CallFlowTest` (`theCallScreenShowsOcupadoEmLigacao`), `AboutAndAccountTest` (a senha recusada); "Sem internet" e "Conectando…" só na JVM | 16.60 a 16.66 |
| O bipe no fim da ligação: quando toca, onde toca (fone, headset, Bluetooth) e quando não toca | `CallManagerTest` (`an answered call that ends beeps once and then disconnects`, `a rejected, missed or unanswered call never beeps`, `no beep while another call remains, one when the last answered call ends`, `no beep with the setting off`, `no beep for a call held by a carrier call`, `the end beep never holds the Connection more than 1500 ms`, `a call during the end beep is not delayed or blocked`), `EndBeepToneTest` (o som), `EndBeepTimesTest` (o fim pela marca e pelo tempo); o fone, o headset e o Bluetooth, só no manual | 16.46 a 16.56 |
| Configurações: as chaves ficam gravadas e continuam depois do "Sair da conta" | `CallSettingsStoreTest` (`call settings survive sign out`), `SettingsFlowTest` (`sairDaContaAsksFirstAndKeepsTheCallSettings`, `theBeepSwitchStartsOnAndIsRemembered`) | 16.9, 16.67 a 16.69 |
| A tecla Voltar na tela Permissões | `SettingsFlowTest` (`backOnPermissoesAfterTheFirstEntrarGoesToTheMainScreen`, `backOnPermissoesFromConfiguracoesReturnsToConfiguracoes`) | 16.3, 16.67 |

### Critérios da 0.2.0-rc.3 (o Bipe ao digitar)

| Critério | Automático (a cada build) | Neste roteiro |
|----------|---------------------------|---------------|
| Cada tecla do Teclado faz o bipe de telefone, com o som dela; nenhum no silencioso ou só vibrando | `KeyToneTest` (JVM: o tom de cada tecla e quando ele toca), `MainScreenTest` (`theKeysBeepWhileTypingUnlessThePhoneIsQuietOrTheSettingIsOff`: tocou, quieto só vibrando, desligado) | 17.2 a 17.7 |
| O teclado da ligação bipa junto com o som dela, também só vibrando, e o menu de atendimento entende cada tecla uma vez | `KeyToneTest`, `CallFlowTest` (`theCallKeypadBeepsEvenWithThePhoneOnVibrate`) | 17.8 a 17.10 |
| A chave "Bipe ao digitar": ligada de fábrica (também para quem vem da rc.2), gravada, depois do "Sair da conta" e inteira com a letra no máximo | `CallSettingsStoreTest` (`a file from before the key tones reads them as on`, `call settings survive sign out`), `SettingsFlowTest` (`theKeyToneSwitchStartsOnAndIsRemembered`, `sairDaContaAsksFirstAndKeepsTheCallSettings`, `theSettingsKeepTheirWordsWholeAtTheLargestFont`) | 17.1, 17.11, 17.12 |

### Critérios da 0.2.1-rc.1 (a localização do motorista, spec da localização, §3.2, §4 e §7)

| Critério | Automático (a cada build) | Neste roteiro |
|----------|---------------------------|---------------|
| Ligar o celular ao chat com o código da empresa; o código não fica guardado (nem no teclado); os erros do código e da internet; o nome da conta | `ChatLinkerTest`, `ChatStoreTest`, `HttpChatApiTest` (JVM), `SettingsFormatTest` (as linhas do item Chat da empresa); o teclado, só no manual | 18.1 a 18.7 |
| A tela que explica antes do pedido do Android (o "aviso em destaque"), uma vez para cada pessoa, também pelo Permissões e bateria; as permissões e os avisos da faixa; a seção "Para a localização" só para quem manda | `ExplainScreenTest` (os quatro itens, `testExplicacaoAntesDasPermissoes` e `testLocalizacaoLiberadaSoDepoisDaExplicacao`), `ChatLinkerTest` (`testOutroRamalTiraAMarcaDaExplicacao`), `BannersTest` (a ordem e só para quem manda), `LocationFlowTest` (emulador: a explicação, o Continuar e a seção; no passo 6, o Permissões e bateria) | 18.8 a 18.13, 18.24, 18.25 |
| No expediente, uma posição a cada minuto ao andar e uma a cada 2 minutos parado, com o app fechado e a tela apagada; a notificação "Localização ligada no expediente" | `EnviosTest` e `LocationControllerTest` (`testLocalizaNoExpediente`, `testParadoMandaACadaDoisMinutos`), `ForegroundTypesTest`, `LocationFlowTest` (a posição e a notificação) | 18.14 a 18.16 |
| Fora do expediente, nada; o começo e o fim vêm do servidor; o servidor que recusa para o celular | `LocationControllerTest` (`testParaNoMudaSemResposta`, `testParaNoMudaMesmoDormindo`, `testForaDoExpedientePara`, `testMudaQueJaPassouConsultaDeNovoLogo`, `testPosicaoDeAntesDoCicloNaoVai`, `testForaDoExpedienteAntesDoMudaConsultaEmUmMinuto`, `testMudaQuePassouDormindoConsultaEmUmMinuto`, `testFimDoExpedienteDesligaOGpsNaHora`) | 18.17 a 18.20 |
| A pausa para o celular e o retomar o põe de volta, sem mandar uma posição da pausa | `LocationControllerTest` (`testPausaParaOGps`, `testRetomarNaConsultaSeguinte`, `testPosicaoDaPausaNaoVaiDepoisDoRetomar`, `testPausaDesligaOGpsNaHora`), `LocationFlowTest` (a pausa) | 18.21, 18.22 |
| A troca de conta: a pessoa nova só manda com a marca, e a de antes sai do mapa | `LocationControllerTest` (`testTrocaDeContaEntraDeNovo`, `testPessoaNovaSemAMarcaNaoManda`, `testContaQueSaiuParaTudo`, `testEditarQueNaoEntraDesligaOGps`, `testStopLimpaAUiMenosOQueFaltaNoCelular`) | 18.23 a 18.25 |
| O celular tirado pelo técnico para de mandar e esquece a ligação; ligar de novo e abrir o app de novo mostra a explicação | `LocationControllerTest` (`testCelularTiradoEsqueceALigacao`, `testConsultaComAChaveRecusadaEsquece`, `testTiradoAoEntrarPara`), `HttpChatApiTest` (o 401 "chave" num pedido com corpo), `ChatStoreTest` | 18.26, 18.27 |
| Sem internet, só a posição mais nova vai, com a idade verdadeira; uma posição velha demais ou que não vem não é mandada; sem o GPS, a rede (Android 9 a 11) | `LocationControllerTest` (`testSemRedeMandaSoAMaisNova`, `testPosicaoVelhaDemaisNaoVai`, `testSoNumerosFinitos`, `testParadaJogaForaAPosicaoNaoMandada`, `testIdadeContaDaHoraEmQueAPosicaoChegou`), `PositionSourceTest` (os provedores e o tempo de cada um) | 18.28, 18.29 |
| Sem permissão, ou com a localização do celular desligada, vai o aviso (só no expediente, no máximo a cada 2 minutos) e o gerente vê "localização desligada no celular" | `LocationControllerTest` (`testSemPermissaoMandaSemLocalizacao`, `testSemLocalizacaoACadaDoisMinutosComOKeystoreLento`), `BannersTest` | 18.30 a 18.33 |
| O serviço volta sozinho depois de reiniciar o celular; o diagnóstico diz se a localização está ligada, por que parou e quando mandou, e nunca a posição | `LocationControllerTest` (`testDiagnosticoSemPosicao`, `testDiagnosticoDizPorQueParou`, `testHoraDaPosicaoMandadaACadaDezMinutos`), `LocationFlowTest` (a conferência do diagnóstico), `ServiceTest` | 18.34, 18.35 |
| Uma ligação em andamento, com o app em segundo plano, atravessa o começo e o fim do expediente e a pausa sem cair e com o áudio nos dois sentidos | `ForegroundReentryTest` (a volta da localização fica com os tipos da ligação), `ForegroundTypesTest`; o áudio, só no manual | 18.36 |

### Critérios da 0.2.2-rc.1 (o chat no celular, spec do chat no celular, §2, §4 e §7)

| Critério | Automático (a cada build) | Neste roteiro |
|----------|---------------------------|---------------|
| Ligar o celular ao chat pela aba Chat; a lista, mandar e receber, nos dois sentidos, o mesmo chat do PC | `ChatSessaoTest` (`semLigacao_mostraALigacao`, `conecta_releALista`, `mensagemNova_mudaALista_eAvisa`, `mensagemDuranteAReleitura_contaUmaVez`), `ListaTest`, `ChatEnviosTest`, `ChatScreensTest` (as telas, no claro e no escuro), `ChatFlowTest` (emulador, com o servidor de verdade: os passos 1, 3 e 4) | 19.1, 19.3, 19.5 a 19.8 |
| A leitura vale nos aparelhos da mesma pessoa | `ChatSessaoTest` (`lida_zera_eTiraOAviso`), `ChatAbertaTest` (`leitura_comOAppNaFrente_leAteAUltima_umaVezPorId`, `leitura_comOAppForaDaFrente_naoLe_eAMensagemNovaAvisa`), `ListaTest` (`lidaAteAUltimaZera`) | 19.7, 19.9 |
| Quem só tem celular aparece no PC depois de o celular abrir o chat | `TestColegas_SoCelularFicaDeFora` e `TestColegas_SoCelularComChat` (chat-servidor), `ChatFlowTest` (passo 2) | 19.2, 19.4 |
| O grupo: criar, pôr, tirar e sair | `ChatAcoesTest` (`criarGrupo_poeNaLista_eOGrupoCheioDizOLimite`, `colegasMembrosPorETirar_devolvemOQueOServidorDeu`, `sair_tiraAPessoaDaVez_eAConversaDaLista`), `ChatScreensTest` (`oNovoGrupo`, `oPorPessoas`, `osMembrosParaQuemCuida`, `osMembrosParaQuemNaoCuida`) | 19.10 a 19.14 |
| As fotos da câmera e da galeria saem sem o GPS, com a miniatura; a foto grande com o Salvar e o Compartilhar | `FotosTest`, `ChatAnexosTest` (`aFoto_sobeOArquivo_depoisAMiniatura_eAMensagem_eOPendenteSai`), `ChatScreensTest` (`aFotoGrande_oSalvarEOCompartilhar`), `ChatFlowTest` (passo 7: a foto com GPS chega sem ele, com a orientação e a miniatura) | 19.15 a 19.18 |
| Os arquivos até 25 MB, para mandar e baixar; o "Abrir com" e o "Salvar"; o `.apk` só com o "Salvar" | `ChatDownloadsTest`, `PastaDoChatTest`, `FotosTest` (`ehPacote_oApkOApksEOXapk_semCaixaESemAsMarcasDeDirecao_ouOTipoDoAndroid`), `ItensDaConversaTest` (`anexosCom_ate25MBEAte10_comOAvisoDoPC`), `ChatScreensTest` (`osArquivosRecebidos_oExpiradoOAbrirEOSalvar`) | 19.19 a 19.22 |
| A mensagem que não foi fica "Não enviada", e o "Tentar de novo" manda uma vez só | `ChatEnviosTest` (`falhas_deixamNaoEnviada_eOTentarDeNovoMandaOMesmoIdLocal`, `aRespostaQueSePerde_eAMensagemQueVemNaVolta_ficaUmaSo`), `ChatScreensTest` (`semConexao_aFaixaEANaoEnviadaComOTentarDeNovo`) | 19.23 |
| A foto da câmera não fica no celular: o "×", o envio, a tela girada e a recriada | `PastaDoChatTest` (`doEnvio_soUmArquivoDiretoDaPastaDoEnvioDaPessoa`: só um arquivo da pasta do envio da pessoa é apagado); o resto, só no manual | 19.24 a 19.27 |
| O aviso com o app fechado, uma notificação por conversa, e o toque que abre a conversa | `ChatAvisosTest`, `ChatSessaoTest` (`mensagemNova_mudaALista_eAvisa`), `ChatAfterTapTest`, `ChatFlowTest` (passo 5) | 19.6, 19.11, 19.28 |
| Depois de uma queda, o aviso com som do que chegou nela; ao começar de novo, em silêncio; sem rede, nenhuma tentativa, e as esperas até 1 minuto | `ChatSessaoTest` (`volta_avisaComSom_oQueChegouNaQueda`, `comeco_avisaEmSilencio`, `semRede_naoTenta_eVoltaComARede`, `queda_tentaDeNovo`, `limite_esperaOQueOServidorPede_ateUmMinuto`, `derrubarParaTeste_seguraATentativa_eAvisaNaVolta`), `ChatAbertaTest` (`volta_pedeAsDepoisDaUltima_ateOServidorNaoTerMais`), `ChatFlowTest` (passo 6) | 19.29, 19.30 |
| A tela bloqueada segue o ajuste do celular; na ligação, sem som; no "Não perturbe", sem aviso, mas com o número | `ChatAvisosTest` (`avisoPublico`), `ChatSessaoTest` (`emLigacao_avisaSemSom`, `naoPerturbe_naoAvisa_masConta`) | 19.31 a 19.34 |
| A troca de conta e o Sair: a memória, a pasta e as notificações da pessoa de antes somem | `ChatSessaoTest` (`trocaDePessoa_limpaTudoNaHora`, `stop_paraTudo`), `ChatEnviosTest`, `ChatAnexosTest`, `ChatDownloadsTest` e `ChatAbertaTest` (os casos da troca de pessoa com um pedido no caminho), `PastaDoChatTest` (`limparTudo_apagaAsPastasDeTodasAsPessoas_eNuncaLanca`), `ChatFlowTest` (passo 8) | 19.35 a 19.37 |
| O diagnóstico e o logcat só com os estados do chat: nunca uma mensagem, um nome, um arquivo, a chave ou o código | `ChatSessaoTest` (`linhasDoDiagnostico_soOsEstados`, `textoDosObjetos_soIdsETipos`), `ItensDaConversaTest` (`oTextoDeCadaItem_soIdsETipos`) | 19.38 |
| Nenhuma permissão nova do Android | `check_apk.py` (a lista exata das permissões) | 19.15 |
| A bateria num dia de trabalho, com o canal do chat aberto | — | 19.39 |

### Critérios da 0.2.3-rc.1 (a lista da empresa no celular, spec da agenda no celular, §2, §3, §4, §7 e §8)

| Critério | Automático (a cada build) | Neste roteiro |
|----------|---------------------------|---------------|
| O link fica na página da empresa; o Salvar, o Atualizar agora e o Tirar a lista; a situação e os erros com os textos do PC; o link recusado | `TestPlanilha_*` (chat-servidor, a página), `TestListas_*` (o banco), `test_chat_de_teste.py` (a planilha colada pela página da empresa) | 20.1 a 20.6, 20.16, 20.17 |
| Os mesmos links do PC (Google Planilhas, Google Drive, OneDrive, SharePoint, Dropbox) e a mesma planilha (as colunas, os limites, os erros) | `link_test.go` e `planilha_test.go` (chat-servidor, os casos do PC portados); o servidor lendo cada site de verdade, só no manual | 20.1 a 20.6 |
| O leitor do servidor nunca abre um endereço privado, segue só redirecionamentos seguros, tem tamanho e tempo limitados e deixa a última lista na falha | `rede_test.go`, `leitor_test.go` e `corrida_test.go` (chat-servidor, com o servidor de teste no 127.0.0.1) | 20.6 |
| O celular recebe a lista só da própria empresa e só baixa o que mudou (304), com a lista tirada, o 401 "chave" e a falha de rede | `TestContatosDaEmpresa_*` (chat-servidor, a API), `OkListaApiTest` e `AgendaDaEmpresaTest` (JVM) | 20.7, 20.16, 20.17, 20.19 |
| A lista guardada no celular num arquivo privado, que sai com a ligação ao chat e fica na troca de pessoa e no Sair | `ArquivoDaListaTest`, `AgendaDaEmpresaTest` e `LigacaoComAListaTest` (JVM), `AgendaFlowTest` (emulador: o arquivo some ao tirar a ligação) | 20.18, 20.19 |
| A aba Contatos com os filtros Todos, Meus e Empresa, a etiqueta, o contato repetido (R16), a busca e o aviso sem a permissão | `ContactsListTest` (JVM), `AgendaScreensTest` (emulador, no claro e no escuro), `AgendaFlowTest` (passo 3) | 20.8 a 20.11 |
| O "+" abre a tela de contato novo do app de contatos, sem permissão nova | `AgendaScreensTest` (`oMais`), `AgendaFlowTest` (passo 5: o `ACTION_INSERT` com o tipo dos contatos), `check_apk.py` (a lista exata das permissões) | 20.12 |
| O nome da lista nas ligações e no Recentes, com a agenda do celular primeiro; o Teclado só com a agenda | `NomesDaEmpresaTest` e `AgendaComAEmpresaTest` (JVM), `AgendaFlowTest` (passo 4: a ligação para a Helena Costa, o nome na tela e no Recentes) | 20.13 a 20.15 |
| A linha "Lista da empresa: <n> contatos · atualizada <quando>" em Configurações → Chat da empresa | `SettingsFormatTest` (`linhaDaLista`, JVM), `AgendaFlowTest` (passo 6) | 20.7 |
| A planilha de teste servida no 127.0.0.1 pelo modo de teste, a lista chegando ao celular de ponta a ponta | `test_chat_de_teste.py` e `AgendaFlowTest` (emulador, com o servidor do chat de verdade) | 20.1 a 20.8 |
| 10.000 contatos num celular simples: a aba Contatos abre, a busca responde a cada letra e a lista rola, sem travar | `ContactsListTest` (JVM: as 10.000 linhas da empresa e os 1.000 contatos do celular filtrados em até 1 segundo, numa máquina de mesa); o celular simples, só no manual | 20.21 |
| Nenhum link, nome, número ou observação da lista no diagnóstico, no log ou numa mensagem de erro | `AgendaDaEmpresaTest` (as linhas do diagnóstico), `TestPlanilha_LogSemLink` (chat-servidor) | 20.20 |

### Critérios da 0.2.3-rc.2 (o aviso da lista, spec do aviso da lista)

| Critério | Automático (a cada build) | Neste roteiro |
|----------|---------------------------|---------------|
| Com o aviso do chat, o celular confere a lista na hora; o aviso com a versão que o celular já tem não faz pedido | `AgendaDaEmpresaTest` (JVM), `AgendaFlowTest` (passo 7: a planilha trocada no meio do teste e a lista nova no celular em até 30 segundos, sem reabrir o app) | 20.7, 20.22, 20.23 |
| A planilha de teste que continua no ar, trocada pelo `/trocar`, que pede o "Atualizar agora" | `test_chat_de_teste.py` (`PlanilhaNoArTest`, `ProcessoDaPlanilhaTest`) | 20.22 |

### Critérios da 0.3.0-rc.1 (a versão da loja e a estável, desenho da 0.3.0)

| Critério | Automático (a cada build) | Neste roteiro |
|----------|---------------------------|---------------|
| A versão da loja não tem atualizador: não procura versão nova, não avisa e não tem a permissão de instalar apps nem o receptor do instalador | `AtualizacoesDaLojaTest` (JVM), `check_apk.py` e `check_aab.py` (a lista exata das permissões e a ausência do pacote `update`) | 21.1, 21.2 |
| A loja limpa o que a versão do link deixou (o trabalho de 24 h, o canal "Atualizações", as preferências e o `update.apk`), mesmo que uma limpeza falhe | `AtualizacoesDaLojaTest` (JVM), `LojaTest` (emulador, por cima do app do link: o trabalho `atualizacao` está lá e cancelado) | 21.3 |
| A Play instala a loja por cima do app do link, com a conta, os Recentes e a ligação ao chat | — (precisa da Play e da chave dela) | 21.3 |
| Uma `-rc` recebe a estável pelo canal de teste e, na estável, procura no canal estável | `UpdateDeciderTest` (`channelUrl`), `test_publicar_canal.py` (a estável vai aos dois canais, e um canal não volta para uma versão mais velha) | 21.4 |
| A linha "Política de privacidade" da tela Sobre abre a página da política | `AboutAndAccountTest` (emulador: o pedido de abertura) | 21.5 |
| O diagnóstico diz "versão da loja" ou "versão do link" | `LinhaDoComecoTest`, `AtualizacoesDaLojaTest` e `DistribuicaoDoLinkTest` (JVM) | 21.6 |
| O arquivo de mais de 25 MB que o app de origem não mede é recusado; a notificação do computador novo abre a aba Chat; o arquivo que não abre mostra "Não deu para abrir o arquivo. Tente de novo." | `TamanhoDaEscolhaTest` e `ChatTextosTest` (JVM), `ChatScreensTest` (emulador: `oAvisoDoComputadorNovoAbreAAbaDoChat`) | 21.7 a 21.9 |
| A marca da explicação da localização vale só para a conta de agora, e uma leitura atrasada não esconde a seção "Para a localização"; depois do Editar para outro ramal, nada da localização aparece antes de o app entrar no chat como a conta nova | `ExplainScreenTest` (`aMarcaValeSoParaORamalQueEntrouNoChat`, `aMarcaSoSeLeDepoisDeEntrarComoAConta`, `aLeituraSoSobeAMarca`), `ChatStoreTest` (`testEntrouComoLidoSemACifra`), `LocationControllerTest` (`testEditarParaOutroRamalNadaDaLocalizacaoAntesDeEntrar`, `testEditarParaOutroRamalSemAMarcaNadaDaLocalizacao`, `testEditarNoMeioDeUmEnvioNadaDaLocalizacaoAntesDeEntrar`), `ChatLinkerTest` (`testEntrouComoORamalDaConta`) | 21.10, 21.11 |
| Nenhuma oferta nem resposta do telefone leva o texto em tempo real (`m=text`), nas ligações novas, na espera e na retomada | `test_engine_calls.cpp` e `test_engine_hold.cpp` (`phone_tests`), `CallFlowTest` (emulador) | 21.12 a 21.14 |
| As duas versões do app (`link` e `loja`) saem do mesmo código, com o mesmo `applicationId`, o mesmo `versionCode` e a mesma chave; o pacote da loja é conferido antes de ir ao release | `check_apk.py`, `check_aab.py` e o job `publicar` do `android-release` | 21.3 |
