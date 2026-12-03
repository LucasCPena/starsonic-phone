# A localização do motorista — especificação de design

- **Data:** 01/12/2026
- **Status:** pedido pelo responsável em 01/12/2026, às 09:52. O desenho foi combinado no chat, em cinco respostas (09:56, 10:05, 10:06, 10:10 e 11:42). A spec escrita foi aprovada por ele em 01/12/2026, às 14:15 ("segue o resto"). As telas passam por um quadro, que ele aprova antes de elas serem construídas (seção 9).
- **Versões alvo:**
  - o servidor do chat 0.3.0 (tag `chat-v0.3.0`);
  - a próxima versão do app do Android. O número fica para o plano: o mapa das versões reservou a 0.3 para o QR code e a Google Play;
  - o app do Windows 0.6.0.
- **Base:**
  - o servidor do chat na 0.2.0-rc.7 (`chat-servidor/`), com as empresas, as pessoas, os computadores e a página de administração. A spec dele é `docs/superpowers/specs/2026-11-04-starsonic-phone-chat-design.md`, e o contrato da API, `docs/chat-protocolo.md`;
  - o app do Android na 0.2.0-rc.3 (`android/`), que hoje só faz ligações;
  - o app do Windows na 0.5.0 (`windows/ui` e `starsonic/desktop`), com a aba Chat e o cliente do chat.

> **Decisões do responsável** (01/12/2026):
> 1. **O pedido** (09:52): "Colocar um mapa de geolocalização no softphone do celular, no painel do chat ter essa opção de ativar ou desativar a geolocalização" e "o serviço de geolocalização para o gerente saber onde o motorista tá".
> 2. **O que o gerente vê:** onde o motorista está agora, num mapa que se atualiza a cada minuto ou dois. Não há o caminho do dia (09:56: "gasta menos bateria e guarda menos dados").
> 3. **Onde fica o mapa:** no PC, no app do Windows. O celular do motorista só manda a posição (10:05).
> 4. **Quando o celular manda:** pelo horário da empresa. No expediente, ele manda sozinho, com um aviso fixo na tela. Fora dele, não manda nada (10:06).
> 5. **O resto, como proposto às 10:06 e seguido às 10:10** ("pode seguir"):
>    - a página de administração do chat liga a localização da empresa e define o expediente;
>    - o técnico liga o celular ao chat com o código da empresa, como já faz no PC;
>    - a aba Mapa é só para os gerentes (o item 8 diz como);
>    - quem fica 10 minutos sem mandar fica cinza;
>    - o servidor guarda só a última posição;
>    - tudo passa pelo servidor do chat, e o mapa é o do OpenStreetMap;
>    - por enquanto, só no Android.
> 6. **O chat no celular vem depois,** numa spec própria. Ele aproveita a ligação do celular ao chat feita aqui (proposto às 09:56 e seguido).
> 7. **A folga e as férias** (11:42, "pode seguir o recomendado"): cada motorista ganha, no mapa do PC, o "Pausar" e o "Retomar". O gerente pausa, e o celular do motorista para de mandar até o gerente retomar.
> 8. **Quem vê o mapa** (11:42, "pode seguir o recomendado"): só os PCs que o técnico marcar na página de administração, como o do gerente ou o da expedição. Um PC novo não mostra o mapa até ser marcado, mesmo com a conta do gerente. Assim, quem descobrir o código da empresa não consegue ver os motoristas.

## 1. Por quê

Clientes da Starsonic com motoristas (entregas, frota, técnicos na rua) querem que o gerente saiba onde cada um está, sem precisar ligar para perguntar.

O motorista já usa o Starsonic Phone no celular para as ligações da empresa. O gerente já usa o app no PC, com o chat. A localização junta os dois.

**O que é sucesso, para o responsável:** o gerente abre o mapa no PC e vê, no expediente, cada motorista com o nome e há quanto tempo veio a posição. Fora do expediente, ninguém é localizado.

## 2. Objetivos, não objetivos e anti-objetivos

**Objetivos**
- No expediente, o gerente vê no PC onde está agora cada motorista da empresa. Com o celular na internet, a posição tem no máximo uns 2 minutos.
- A Starsonic liga e desliga a localização de cada empresa, define o expediente e diz quem manda a posição e em quais PCs o mapa aparece.
- O gerente pausa o motorista que está de folga ou de férias.
- O motorista sabe quando está sendo localizado.
- O mínimo de dados: só a última posição, só no expediente.

**Não objetivos (ficam de fora desta versão)**
- O caminho do dia, o histórico, os relatórios, a velocidade e a quilometragem.
- O mapa no celular, do gerente ou do motorista.
- O iPhone, porque o app dele ainda não foi publicado. No modo iPhone da interface, a aba Mapa fica escondida.
- O chat no celular, que tem spec própria, depois desta.
- As cercas (avisar quando alguém entra ou sai de um lugar) e qualquer outro aviso automático ao gerente.
- Um expediente diferente para cada motorista, as escalas e os feriados: há um expediente só por empresa (4.1). Para a folga de uma escala, as férias e os feriados, o gerente pausa o motorista (3.3).
- As equipes: o gerente vê todos os motoristas da empresa.

**Anti-objetivos (seria um fracasso, mesmo funcionando)**
- Localizar alguém fora do expediente, ou alguém que a empresa não marcou.
- Uma posição que continua guardada depois do fim do expediente, ou que vai para o banco, para a cópia de segurança, para os registros ou para o diagnóstico.
- Uma empresa ver qualquer coisa de outra.
- O motorista ser localizado sem saber.
- Gastar tanta bateria que o motorista desliga o app.
- O mapa ficar em branco porque o OpenStreetMap bloqueou o acesso, sem um jeito de trocar o fornecedor sem atualizar os apps.

## 3. Como funciona, para cada pessoa

### 3.1 O técnico da Starsonic: a página de administração do chat

A página de cada empresa ganha um cartão novo, **LOCALIZAÇÃO**:
- **Ligar e desligar** a localização da empresa. Toda empresa começa com ela desligada.
- **O expediente:** para cada dia da semana, "sem expediente" ou um horário de início e de fim. Na primeira vez que a localização é ligada, ele vem preenchido de segunda a sexta, das 8:00 às 18:00. *(proposta minha)*
- **O fuso:** o horário de Brasília, com a opção dos outros fusos do Brasil. *(proposta minha)*

A tabela PESSOAS NO CHAT ganha duas marcas:
- **Manda a localização**, em cada pessoa: o motorista. *(proposta minha: evita localizar todo mundo que tiver o celular ligado ao chat, o que vai importar quando o chat chegar ao celular)*
- **Mostra o mapa**, em cada computador da pessoa: o PC do gerente, ou o da expedição (decisão 8). O celular não tem essa marca, porque o mapa é só no PC.

Na linha de quem manda, a página mostra há quanto tempo chegou a última posição, como "posição há 1 min", ou "pausada", e nunca onde a pessoa está. Isso serve para o suporte saber se o celular está mandando. *(proposta minha)*

O celular aparece como um aparelho da pessoa, ao lado dos computadores, com o "×" para tirá-lo do chat, como os computadores.

### 3.2 O motorista: o app do Android

**O nome da conta.** A conta do Android ganha o campo **Nome**, como o "Nome da conta" do Windows, na tela Entrar e no Editar. É esse nome que aparece no mapa. *(proposta minha)*
- Assim o nome acompanha a conta: um celular que passa para outro motorista, com outra conta, mostra o nome do motorista novo.
- O mesmo ramal no PC e no celular é a mesma pessoa no chat, e o nome dela é o da última entrada, como no chat de hoje.

**Ligar o celular ao chat (o técnico, uma vez só):**
1. Em Configurações, o técnico abre o item novo **Chat da empresa**.
2. Ele escreve o código da empresa e toca em **Ligar ao chat**. Se a conta ainda não tem nome (uma conta de antes desta versão), a tela pede o nome também e o guarda na conta.
3. O app entra no chat com o ramal e o nome da conta.
4. O código não fica guardado no celular: depois de ligar, só a chave do aparelho fica.

**Quando a conta muda** (o Editar ou o Sair e o Entrar com outro ramal), o celular continua ligado ao chat e passa a agir como a pessoa da conta nova. A posição da pessoa de antes é apagada (4.3), e a pessoa nova só manda se tiver a marca.

O motorista não tem um botão para desligar o celular do chat. Quem tira o celular é o técnico, pelo "×" na página de administração. *(proposta minha)*

**Quando a pessoa é marcada para mandar:**
- **Na primeira vez,** o app mostra uma tela que explica, em palavras simples:
  - a empresa ligou a localização;
  - no expediente (os dias e as horas), o celular manda onde ele está a cada minuto ou dois, e os gerentes da empresa veem num mapa;
  - fora do expediente, ele não manda nada;
  - a Starsonic guarda só a última posição e a apaga no fim do expediente.

  Com **Continuar**, o app pede as permissões (3.2.1).

  A tela segue as regras do "aviso em destaque" da Google Play: ela vem antes do pedido de permissão do Android e diz que o app usa a localização com o app fechado, no expediente, e para quê. Assim, a mesma tela serve se o app for para a Google Play. *(proposta minha)*
- **No expediente,** o app manda a posição sozinho, também com a tela desligada e com o app fechado: o serviço do ramal já fica sempre de pé. Enquanto ele manda, a notificação fixa diz "Localização ligada no expediente".
- **Fora do expediente,** o app não liga o GPS e não manda nada. A notificação volta a ser só a do ramal.
- **Pausado pelo gerente** (3.3), o app não liga o GPS e não manda nada, como fora do expediente, até o gerente retomar.
- **Em Configurações,** o item Chat da empresa mostra a empresa e, para quem manda, o expediente, como "Localização no expediente: de segunda a sexta, das 8:00 às 18:00". Com a pausa, ele diz "Localização pausada pela empresa". *(proposta minha: o motorista sabe que não está sendo localizado)*

**3.2.1 As permissões.** A localização precisa de duas permissões do Android. O app as pede na tela Permissões, numa seção nova, "Para a localização", que só aparece para quem manda:
- **a localização precisa**, com o "Permitir";
- **a localização o tempo todo**, com o "Permitir o tempo todo". Sem ela, o Android não deixa o app começar a mandar sozinho, às 8:00, com o app fechado. No Android 11 ou mais novo, essa escolha fica nos ajustes do Android: o app os abre, e o técnico escolhe "Permitir o tempo todo".

A faixa de avisos do app, a mesma que avisa o que falta para as ligações, também mostra quando falta uma dessas permissões e quando a localização do próprio celular está desligada.

**3.2.2 O que o celular manda:** a latitude, a longitude, a precisão em metros e a hora da posição. Nada mais: nem o endereço, nem a velocidade.

### 3.3 O gerente: o app do Windows

A interface ganha uma aba nova, **Mapa**. Ela só aparece quando três coisas valem juntas:
- o PC está ligado ao chat;
- a localização da empresa está ligada;
- o técnico marcou este PC com "Mostra o mapa" (decisão 8). A conta em uso no PC não muda isso.

**No expediente:**
- o mapa mostra cada motorista no lugar dele, com o nome;
- ao lado, fica a lista dos motoristas, em ordem de nome, com o nome, o ramal e há quanto tempo veio a posição, como "agora" ou "há 2 min";
- um clique no nome centraliza o mapa nele, e o "Ver todos" enquadra todos;
- o botão **Ligar** liga para o ramal do motorista, como o Ligar de um contato *(proposta minha)*;
- o mapa se atualiza sozinho quando chega uma posição nova, sem recarregar.

**Pausar e Retomar** (decisão 7):
- cada motorista da lista tem o **Pausar** e, depois de pausado, o **Retomar**;
- pausado, ele sai do mapa e fica na lista com "pausado por <nome> às <hora>", e o celular dele para de mandar *(quem pausou e a hora são proposta minha)*;
- a pausa vale para todos os PCs que mostram o mapa, e qualquer um deles retoma;
- ela continua nos dias seguintes, até alguém retomar: serve para a folga e para as férias;
- o Pausar e o Retomar também valem fora do expediente, para pausar na véspera.

**Os estados de cada motorista** (o texto final fica no quadro das telas):
- **"agora" ou "há N min":** a posição está chegando. O tempo conta da hora da posição, e não da hora em que ela chegou ao servidor;
- **cinza, com "sem posição há N min":** nada chega há 10 minutos ou mais. O celular pode estar sem internet ou desligado, ou o app pode ter parado;
- **"localização desligada no celular":** o celular avisou que não consegue a posição, porque a permissão foi tirada ou a localização do aparelho está desligada;
- **"ainda sem posição hoje":** nada chegou desde o começo do expediente;
- **"pausado por <nome> às <hora>":** o gerente pausou.

**Fora do expediente,** o mapa fica sem ninguém, com o aviso "Fora do expediente. A localização volta <dia> às <hora>." A lista continua, com o Pausar e o Retomar.

O mapa é o do OpenStreetMap, com o crédito "© OpenStreetMap" sempre à vista, no canto, como a licença dele pede.

## 4. As regras

### 4.1 O expediente
- Há um expediente por empresa: para cada dia da semana, ou nada, ou um horário de início e de fim, em horas e minutos.
- **Um horário que termina antes de começar passa da meia-noite.** Por exemplo, "22:00 às 06:00" na segunda vai até as 6:00 da terça. *(proposta minha, pensando no turno da noite dos motoristas)*
- **Há um intervalo só por dia:** o almoço fica dentro do expediente. *(proposta minha)*
- O fuso é o da empresa, e o padrão é `America/Sao_Paulo`.
- Quem decide se é expediente agora é sempre o servidor, pelo relógio dele, e nunca o relógio do celular.

### 4.2 Quando o celular manda
- **No expediente, o celular pega a posição a cada minuto.** Ele a manda quando andou 50 metros ou mais desde a última que mandou, ou quando a última que mandou já tem 2 minutos. Assim, com o celular parado, o mapa fica no máximo uns 2 minutos atrasado, e quem está andando aparece a cada minuto.
- **Sem internet, o celular não guarda posições para mandar depois.** Quando a internet volta, ele manda a mais nova.
- **O celular sabe o expediente pelo servidor.** A cada consulta, o servidor diz se é expediente agora e quando isso muda. O celular consulta ao abrir, ao se ligar ao chat, a cada hora e na hora da mudança.
- **O começo e o fim:** o celular começa a mandar em até 5 minutos depois do início do expediente, e para no fim dele. O servidor recusa uma posição que chega fora do expediente, e então o celular para na hora.
- **O que precisa valer, junto:** a pessoa marcada com "Manda a localização" e não pausada, a localização da empresa ligada e a conta do celular entrada no chat. Faltando qualquer uma, o celular não liga o GPS para a localização.
- **A pausa chega ao celular** na próxima vez que ele manda uma posição: o servidor recusa, e o celular para na hora. O Retomar chega na consulta seguinte, em até uma hora. *(proposta minha: o celular não precisa de uma conexão aberta o tempo todo; quem pausa vê o efeito na hora, porque o servidor já tira o motorista do mapa)*

### 4.3 O que o servidor guarda
- **A posição fica só na memória do servidor:** a última de cada pessoa. Ela nunca vai para o banco, para a cópia de segurança nem para os registros. Um reinício do servidor apaga todas as posições, e os celulares mandam de novo em até 2 minutos. *(proposta minha: assim a Starsonic não tem o caminho de ninguém, nem numa cópia de segurança)*
- **O servidor apaga a posição de uma pessoa,** e os mapas abertos tiram essa pessoa, quando:
  - o expediente acaba;
  - a localização da empresa é desligada;
  - a pessoa perde a marca "Manda a localização" ou é tirada do chat;
  - o gerente pausa a pessoa;
  - o celular dela é tirado do chat, ou passa a agir como outra pessoa (outra conta no celular);
  - a empresa é apagada.
- **No banco ficam só as escolhas:**
  - da empresa: a localização ligada ou não, o expediente e o fuso;
  - de cada pessoa: a marca "Manda a localização" e a pausa, com quem pausou e quando;
  - de cada aparelho: se é um computador ou um celular e, no computador, a marca "Mostra o mapa".

### 4.4 Quem vê
- Só os computadores marcados com "Mostra o mapa", da mesma empresa, e só no expediente. A conta em uso no PC não importa (decisão 8).
- Um computador novo nunca vem marcado, mesmo com a conta de quem já tem um PC marcado.
- A página de administração nunca mostra onde alguém está.
- Tirar a marca, ou tirar o computador do chat, vale na hora: o PC deixa de receber as posições, e a aba Mapa some.

### 4.5 Quem só tem o celular, no chat do PC (substituída pela spec do chat no celular, seção 4.3)
- Enquanto o celular não tem o chat, quem só tem o celular ligado ao chat não aparece no chat do PC: nem na Nova conversa, nem no Novo grupo, nem no "Pôr pessoas". Assim, ninguém manda uma mensagem que o motorista não tem onde ler. *(proposta minha)*
- Quem tem o PC e o celular aparece como hoje.
- O mapa e a página de administração mostram todos.
- A spec do chat no celular tira essa regra.

## 5. Os caminhos

**Por onde passa a posição.** O responsável seguiu o caminho pelo servidor do chat (10:10). Os três considerados:
- **Pelo servidor do chat (o escolhido):** ele já tem as empresas, as pessoas, a chave de cada aparelho e a página de administração. O celular se liga a ele do mesmo jeito que o PC, e o PC do gerente já fala com ele.
- **Um servidor só da localização:** repetiria as empresas, as chaves e a administração, e seria mais uma VM para cuidar.
- **Um serviço pronto de rastreamento:** os dados sairiam da Starsonic, com um custo por mês e outro app no celular do motorista.

**De onde vêm as imagens do mapa** *(escolha minha, dentro do OpenStreetMap que o responsável seguiu)*:
- **Pelo servidor do chat, que busca no OpenStreetMap e guarda uma cópia (o escolhido):**
  - o PC do gerente só fala com o servidor da Starsonic, como hoje, e isso passa pelo firewall das empresas;
  - o OpenStreetMap só vê o servidor, e nunca o PC do gerente ou a região que ele olha;
  - cumprir as regras de uso do OpenStreetMap (o nome do programa em cada pedido e a cópia guardada por 7 dias) fica num lugar só;
  - se o OpenStreetMap bloquear, ou se a Starsonic quiser outro fornecedor, a troca é feita no servidor, sem atualizar os apps.
- **Direto do OpenStreetMap, no PC:** é o mais simples. Mas o endereço fica preso no app, e trocar de fornecedor pede atualizar todos os PCs. E o OpenStreetMap avisa que pode cortar, a qualquer momento, o acesso de quem é um serviço comercial.
- **O Google Maps ou outro fornecedor pago:** pede uma chave, uma conta e uma cobrança pelo uso.

**Quem vê o mapa.** O responsável escolheu os PCs marcados (11:42). Os dois considerados:
- **Os PCs que o técnico marca (o escolhido):** o mapa fica preso à chave de cada PC. Quem descobre o código da empresa e liga outro computador não vê os motoristas. O custo é o técnico marcar o PC novo quando o gerente troca de computador.
- **As pessoas que o técnico marca, em qualquer PC:** é como o chat funciona hoje e dá menos trabalho ao técnico. Mas quem tiver o código da empresa e entrar com o ramal do gerente vê o mapa, e o gerente só recebe o aviso de computador novo.

**A folga e as férias.** O responsável escolheu a pausa pelo gerente (11:42). Os três considerados:
- **O gerente pausa no mapa do PC (o escolhido):** a empresa continua no controle, e quem está de folga ou de férias não é localizado.
- **O motorista pausa no celular:** protege mais o motorista, mas ele pode pausar quando quiser.
- **Só o técnico, tirando a marca na página de administração:** cada folga viraria um pedido ao suporte da Starsonic.

**Como o celular manda no expediente:**
- **O serviço do ramal, que já fica sempre de pé, ganha a localização no expediente (o escolhido):** é um serviço só e uma notificação só.
- **Uma tarefa periódica do Android (o WorkManager):** o Android não a roda com menos de 15 minutos entre uma vez e outra, e o responsável pediu a cada minuto ou dois.
- **Só com o app aberto:** o motorista teria de deixar o app na tela o dia inteiro.

## 6. As partes

### 6.1 O servidor do chat
- **O banco,** numa migração nova:
  - na empresa: a localização ligada, o expediente (os 7 dias) e o fuso;
  - na pessoa: "manda a localização" e a pausa (quem pausou e quando);
  - no aparelho: o tipo, computador ou celular, e, no computador, "mostra o mapa".
- **A memória:** a última posição de cada pessoa que manda, com a hora da posição e a hora em que chegou, ou o aviso de que o celular está sem localização.
- **A API.** Os nomes e os campos exatos vão para o `docs/chat-protocolo.md`, numa seção nova:
  - ligar o aparelho com o tipo "celular": o `POST /api/v1/computadores` ganha esse campo;
  - ler a localização para o aparelho: se a da empresa está ligada, se a pessoa da vez manda e se está pausada, se este computador mostra o mapa, se é expediente agora, quando isso muda e o expediente para mostrar;
  - mandar a posição, ou o aviso de sem localização, com um limite só dessa operação. Fora do expediente, sem a marca ou com a pausa, o servidor recusa;
  - ler as posições e os motoristas da empresa, para os computadores que mostram o mapa;
  - pausar e retomar um motorista, só desses computadores;
  - as imagens do mapa, só desses computadores, com um limite só delas, fora dos 600 pedidos por minuto de cada aparelho.
- **Os eventos,** no WebSocket do app, só para os computadores que mostram o mapa:
  - a posição nova de um motorista;
  - um motorista que saiu do mapa;
  - um motorista pausado ou retomado;
  - a localização da empresa que mudou (ligada ou desligada, o expediente, as marcas), que também faz a aba aparecer ou sumir no PC cuja marca mudou.
- **As imagens do mapa:**
  - o servidor as busca no endereço da configuração. O padrão é o do OpenStreetMap, `https://tile.openstreetmap.org/{z}/{x}/{y}.png`;
  - cada pedido leva um User-Agent próprio e estável, com o nome e a versão do programa e o endereço do repositório;
  - o servidor guarda as imagens na pasta de dados pelo tempo que o OpenStreetMap manda, e pelo menos 7 dias, até um tamanho máximo;
  - ele só busca uma imagem quando alguém a olha: o OpenStreetMap proíbe buscar antes, e também não há mapa para usar sem internet;
  - o crédito do mapa vem da configuração, junto com o endereço;
  - no modo de teste, o servidor nunca busca fora: ele entrega uma imagem fixa.
- **A página de administração:** o cartão LOCALIZAÇÃO, a marca "Manda a localização" de cada pessoa e a marca "Mostra o mapa" de cada computador (3.1), com a proteção contra CSRF de sempre.
- **O guia** (`docs/chat-servidor.md`) ganha uma seção nova: liberar a saída da VM do chat para o `tile.openstreetmap.org`, na porta 443, e o que fazer se o OpenStreetMap bloquear.

### 6.2 O app do Android
- **A conta** ganha o campo Nome, na tela Entrar e no Editar (3.2).
- **A ligação ao chat:** o item Chat da empresa (3.2). A chave do aparelho fica guardada cifrada pelo Android Keystore, como a senha do ramal. O nome da empresa também fica no celular, e o código, não.
- **A localização:** um pedaço novo, que liga e desliga o GPS conforme o servidor diz, dentro do serviço do ramal. Ele usa o tipo `location` do serviço em primeiro plano, com a permissão `FOREGROUND_SERVICE_LOCATION`, e não usa a biblioteca do Google Play, da qual o app não depende hoje.
- **A rede:** o HTTPS pelo `HttpURLConnection`, como a atualização do app.
- **O diagnóstico** diz se a localização está ligada e quando o celular mandou a última posição, e nunca a posição.
- **A política de privacidade do Android** ganha a parte da localização (seção 7).

### 6.3 O app do Windows
- **A aba Mapa** fica na interface (`windows/ui/src`), numa pasta nova, `mapa/`. Ela usa a chave e o WebSocket do cliente do chat.
- **O mapa** usa a biblioteca Leaflet *(proposta minha)*, que entra na tela de avisos de licença do app.
- **As imagens** vêm do servidor do chat, com a chave, como as outras chamadas do cliente do chat. A política de conteúdo (CSP) do app não muda.
- **O núcleo (C++)** não muda.

## 7. Privacidade e segurança
- **A LGPD:**
  - o motorista sabe: a tela que explica, a notificação fixa e o item em Configurações;
  - a localização vale só no expediente;
  - os dados são o mínimo: a última posição, apagada no fim do expediente;
  - quem vê é só o PC que a empresa pediu para marcar;
  - na folga e nas férias, o gerente pausa.
- **Quem decide é a empresa cliente:** quem é localizado e em quais PCs o mapa aparece. Ela responde por avisar os motoristas, e a Starsonic guarda e repassa. Vale o jurídico da Starsonic olhar o contrato com os clientes antes de ligar a localização da primeira empresa. *(Isto não é uma orientação jurídica.)*
- **As políticas de privacidade** do Android e do chat ganham a parte da localização:
  - o que é coletado e quando;
  - quem vê;
  - quanto tempo fica: só na memória, até o fim do expediente;
  - como parar: a empresa pede à Starsonic, e o motorista pode tirar a permissão no Android, caso em que o gerente vê "localização desligada no celular".
- **As regras de sempre:** só HTTPS; a empresa vem sempre da chave; nada de uma empresa chega a outra; os testes do servidor provam isso para cada operação nova.
- **Nenhuma posição** vai para os registros do servidor, para o diagnóstico do app, para as mensagens de erro ou para a cópia de segurança.
- **O mapa fica preso ao computador marcado** (decisão 8): quem descobre o código da empresa e liga outro computador, mesmo entrando com o ramal do gerente, não vê os motoristas.
- **As imagens do mapa** são só para os computadores que mostram o mapa, para o servidor não virar um repassador aberto de imagens.
- **A revisão de segurança:** antes de a localização ser ligada no servidor de verdade, um revisor que não participou da construção olha a parte nova.

## 8. Os testes
- **O servidor (Go):**
  - o expediente: os dias, a virada da meia-noite, o fuso, e o minuto exato do começo e do fim;
  - quem manda e quem vê, empresa por empresa: outra empresa nunca vê nada;
  - o mapa só nos computadores marcados: um computador novo, com a conta de um gerente, não vê; tirar a marca corta na hora;
  - a pausa e o retomar: a posição recusada e apagada, os eventos, e a pausa que continua no dia seguinte;
  - a posição recusada fora do expediente e apagada no fim, com o evento aos mapas;
  - a posição que nunca chega ao banco nem aos registros;
  - as imagens do mapa: a cópia guardada, o limite, só para quem vê, e nunca um pedido para fora no modo de teste;
  - a página de administração: o cartão e as marcas.
- **O Android:**
  - os testes de JVM das regras de 4.2: o minuto, os 50 metros, os 2 minutos, o fim do expediente, a pausa e a recusa do servidor;
  - um teste no emulador, com uma posição falsa dada ao emulador.
- **O Windows:** os testes da interface (Playwright), com o servidor do chat no modo de teste: a aba só no PC marcado, a lista, o "há N min", o cinza, o fora do expediente, o Pausar e o Retomar, e o Ligar.
- **O roteiro do teste manual:** uma seção nova no roteiro do Android e outra no do Windows, com um celular de verdade andando.

## 9. A entrega, em etapas
1. **O quadro das telas:** o cartão e as marcas da página de administração, as telas do Android (o Nome da conta, a explicação, as permissões, o Chat da empresa e a notificação) e a aba Mapa do Windows, com o Pausar e o Retomar. O responsável aprova o quadro antes de as telas serem construídas.
2. **O servidor do chat 0.3.0,** com tudo da 6.1. Ele é instalado antes dos apps. Com os apps de antes, nada muda para quem usa.
3. **O Android e o Windows 0.6.0,** depois do servidor, com um plano para cada. Os dois podem andar juntos.

Cada etapa tem o seu plano, construído e revisado como os outros.

## 10. O que fica para quem constrói
- Os nomes e os campos exatos da API, no `docs/chat-protocolo.md`.
- Os números dos limites, das posições e das imagens, dentro do que a 6.1 pede.
- O tamanho máximo da cópia das imagens guardada no servidor.
- Como o serviço do Android junta o tipo `location` aos tipos que ele já tem, e de onde vem a posição no Android: o GPS, a rede ou o provedor "fused" do próprio Android.
- O desenho exato das telas, que fica no quadro.
- Os nomes dos arquivos e das pastas.

## 11. Riscos
- **O OpenStreetMap pode bloquear o servidor sem aviso,** ou o uso pode crescer além do que ele aceita. A troca do endereço na configuração do servidor resolve, sem atualizar os apps. Um fornecedor pago pede uma chave e uma conta.
- **Os fabricantes de celular que fecham os apps em segundo plano.** Para o ramal, isso já é tratado pela tela Permissões e pelo guia de cada fabricante. Se o app for fechado, a localização para junto, e o mapa mostra o cinza.
- **A bateria:** o GPS a cada minuto, por 10 horas, gasta. O motorista costuma ter o carregador no carro. Se não tiver, os números de 4.2 podem mudar depois de um teste na rua.
- **A permissão "o tempo todo"** fica nos ajustes do Android, e o motorista pode tirá-la. Nesse caso, o mapa mostra "localização desligada no celular".
- **A Google Play.** Se o app for para a Play, a localização com o app fechado e o serviço do tipo `location` pedem uma declaração à Google, com um vídeo, e a Google pode recusar. Nesse caso, a versão da Play sairia sem a localização, e o APK do GitHub continuaria com ela. A tela que explica já segue as regras da Play (3.2).

## 12. As decisões que eu tomei, para o responsável conferir
1. A marca "Manda a localização" em cada pessoa, para não localizar todo mundo que tiver o celular ligado ao chat (3.1).
2. O expediente que vem preenchido, de segunda a sexta, das 8:00 às 18:00, e o fuso por empresa, com Brasília como padrão (3.1).
3. A página de administração mostra só há quanto tempo veio a posição, ou "pausada", e nunca onde a pessoa está (3.1).
4. O campo Nome na conta do Android, como no Windows, e o celular que acompanha a conta quando ela muda (3.2).
5. O motorista não desliga o celular do chat: quem tira é o técnico (3.2).
6. A tela que explica a localização, na primeira vez, já nas regras da Google Play (3.2).
7. O celular diz "Localização pausada pela empresa" quando o gerente pausa (3.2).
8. O botão Ligar no mapa (3.3).
9. Na lista, quem pausou e a hora; a pausa vale em todos os PCs marcados, continua nos dias seguintes e pode ser feita fora do expediente (3.3).
10. O horário que passa da meia-noite, e um intervalo só por dia, com o almoço dentro (4.1).
11. A cada minuto, com o envio quando anda 50 metros ou quando a última tem 2 minutos (4.2).
12. A pausa chega ao celular no próximo envio, e o Retomar em até uma hora (4.2).
13. A posição só na memória do servidor, apagada no fim do expediente e na pausa (4.3).
14. Quem só tem o celular não aparece no chat do PC, até o celular ganhar o chat (4.5).
15. As imagens do mapa pelo servidor do chat, com a cópia guardada lá (5).
16. A biblioteca Leaflet no app do Windows (6.3).
