# O aviso da lista e a procura da versão nova no celular — desenho curto

- **Data:** 07/12/2026.
- **O pedido (Lucas, 07/12):**
  - às 16:12: "o celular n esta atualizando sozinho, toda vez tenho que ir no github e baixar o apk";
  - às 16:20: "eu tive que deslogar o ramal e logar novamente para aparecer a lista de ramais";
  - às 16:23, entre as três saídas para a lista: "na vdd sempre que o O servidor avisa os celulares pelo chat";
  - às 16:25: "ele atualiza a lista quando o servidor manda a lista";
  - para a versão nova do app, entre quatro saídas: "Procurar ao abrir (Recomendado)".
- **As versões:**
  - o servidor do chat sai como `0.5.0-rc.2`;
  - o Android sai como `0.2.3-rc.2`. As duas versões ainda estão em teste (rc.1, de hoje);
  - o app do Windows não muda.
- **O tamanho:** uma mudança pequena, em duas partes (o servidor e o celular), com os testes de cada uma e o teste de
  ponta a ponta no emulador.

## Por quê

- **A lista:** o celular só confere a lista ao subir o serviço, ao voltar ao app depois de 15 minutos e de hora em hora
  (a decisão 9 do desenho da agenda). Depois de colar o link, o Lucas teve de sair do ramal e entrar de novo para ver a
  lista. Ele quer a lista no celular assim que o servidor a tem.
- **A versão nova:** o celular procura versão nova no máximo uma vez a cada 24 horas, tanto ao abrir o app quanto em
  segundo plano. Quem publica e quer testar na hora acaba baixando o APK do GitHub.

## Objetivos, não objetivos e anti-objetivos

- **Objetivos:**
  - a lista nova chega em segundos a um celular conectado ao chat, mesmo com o app fechado;
  - um celular que estava sem conexão quando a lista mudou a recebe logo que volta a se conectar;
  - depois de publicar uma versão, abrir o app mostra o aviso de versão nova.
- **Não objetivos (desta vez):**
  - instalar a versão nova sem a confirmação do Android;
  - o botão "Procurar atualização";
  - mudar o PC, que lê a planilha sozinho;
  - mandar os contatos pelo canal do chat: eles continuam indo pelo `GET /api/v1/empresa/contatos`.
- **Anti-objetivos:**
  - um link, um nome ou um número no aviso, num registro (log) ou no diagnóstico;
  - a lista de uma empresa chegando a um celular de outra;
  - o aviso de versão nova perseguindo o motorista: depois do "Agora não", a mesma versão não volta a cada abertura;
  - um app de hoje (Windows, ou um celular 0.2.3-rc.1) quebrando com o aviso novo.

## As abordagens

- **Para a lista:**
  1. **O servidor avisa os celulares pelo chat** (a escolha do Lucas, 16:23): a lista chega em segundos, mesmo com o
     app fechado. Pede o servidor e o celular novos.
  2. **Conferir sempre que o app abre:** só o celular muda, mas a lista só chega quando alguém abre o app.
  3. **Deixar como está:** a lista chega em até uma hora.
- **Para a versão nova:**
  1. **Procurar ao abrir, se a última procura foi há 15 minutos ou mais** (a escolha do Lucas).
  2. **O botão "Procurar atualização" nas Configurações:** fica para depois.
  3. **Instalar sem perguntar** (Android 12 ou mais novo): fica para depois. O app fecharia e voltaria sozinho durante a
     troca, e o motorista não escolheria a hora.
  4. **Deixar uma vez por dia:** é o que o Lucas não quer.

## O desenho

### O servidor do chat (0.5.0-rc.2)

- **Um evento novo no WebSocket** (a seção 7 do protocolo): `{"tipo": "listaDeContatos", "versao": "<versão>"}`. A
  `versao` é a da lista guardada agora: os 32 caracteres hexadecimais, ou `""` quando a empresa ficou sem lista.
- **Quando sai:**
  - uma leitura boa grava uma versão diferente da que estava guardada;
  - o "Tirar a lista" da página tira uma lista que existia.
- **Quando não sai:**
  - uma leitura com a mesma versão;
  - uma leitura com erro (o celular fica com a lista que tem);
  - o Salvar de um link novo (a lista de antes fica até a primeira leitura boa do link novo, que avisa se mudou).
- **Para quem:** os celulares daquela empresa que estão com o canal aberto agora. Os PCs não recebem.
- **O registro (log):** só a empresa e para quantos celulares o aviso foi. Nunca a versão, o link, um nome ou um número.
- **Os documentos:** a seção 7 e a seção 14 do protocolo, e a seção 15 do guia do servidor.

### O celular (Android 0.2.3-rc.2)

- **Com o aviso:** se a lista do celular já tem aquela versão, nada acontece. Senão, ele confere na hora, com o mesmo
  pedido de hoje (200 com a lista, ou 304).
- **Quando o canal do chat abre ou volta** (depois de ficar sem rede, por exemplo): ele confere também, para não perder
  um aviso que passou com o canal fechado.
- **As conferências de hoje ficam como reserva:** ao subir o serviço, ao voltar ao app depois de 15 minutos e de hora em
  hora.
- **Com um servidor sem o aviso** (0.5.0-rc.1 ou mais velho): o celular funciona como hoje.

### A procura da versão nova (Android 0.2.3-rc.2)

- **Ao abrir o app:** procura se a última procura foi há 15 minutos ou mais (hoje são 24 horas).
- **O "Agora não"** deixa aquela versão de lado por 24 horas: nesse prazo, abrir o app não mostra de novo o aviso da
  mesma versão. Uma versão mais nova aparece na abertura seguinte.
- **A procura de fundo,** a cada 24 horas, fica como está.

### Os testes

- **O servidor:**
  - o evento sai na versão nova e no "Tirar a lista";
  - não sai na mesma versão, nem no erro;
  - vai só para os celulares conectados da empresa, e nunca para os de outra.
- **O celular:**
  - a leitura do evento;
  - a conferência com o aviso, e nenhuma com a mesma versão;
  - a conferência quando o canal abre;
  - a regra dos 15 minutos e o "Agora não" que deixa a mesma versão de lado por 24 horas.
- **De ponta a ponta, no emulador:** a planilha muda no meio do teste, e a lista nova aparece na aba Contatos sem
  reabrir o app.

### A publicação

- O servidor e o celular podem sair em qualquer ordem: um celular rc.2 com o servidor rc.1 confere como hoje, e um
  celular rc.1 ignora o evento novo (como o Windows, ele descarta um tipo que não conhece).
- Quem publica é o Lucas: o `chat-release` com `0.5.0-rc.2` e o `android-release` com `0.2.3-rc.2`.

## O que fica para quem constrói

- Como o servidor percebe que a versão mudou (comparando com a guardada na mesma transação, por exemplo).
- Como o teste de ponta a ponta troca a planilha e faz o servidor ler de novo no meio do teste.
- Os nomes no código e a forma exata das linhas do diagnóstico, que nunca levam um nome, um número ou o link.
