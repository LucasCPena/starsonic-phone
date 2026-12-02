# Starsonic Phone: a localização do motorista (chat 0.3)

A partir do chat `0.3.0`, uma empresa cliente pode pedir que o celular dos seus motoristas diga onde eles estão durante o expediente, para o gerente ver num mapa no PC. Esta nota diz o que o servidor do chat faz com essa posição, para a Starsonic atualizar a política de privacidade do site (a página é da Starsonic) e para a empresa avisar os motoristas. O que o app do Windows do gerente faz com a posição está em "O PC do gerente (app do Windows 0.6)". O que o app do Android pede e mostra no celular está em `docs/privacidade-android-localizacao.md`. O guia de quem instala é o passo 14 do `docs/chat-servidor.md`, e o protocolo, a seção 13 do `docs/chat-protocolo.md`.

**Quem decide é a empresa cliente:** quem é localizado e em quais PCs o mapa aparece. Ela responde por avisar os motoristas, e a Starsonic guarda e repassa. A localização vem desligada: só passa a valer quando a empresa pede à Starsonic. Vale o jurídico da Starsonic olhar o contrato com os clientes antes de ligar a localização da primeira empresa. Esta nota não é uma orientação jurídica.

## O que é coletado, e quando

- **Só no expediente da empresa.** O expediente (os dias, o início, o fim e o fuso) é da empresa, e quem decide se é expediente agora é o servidor, pelo relógio dele. Fora do expediente, o servidor não aceita nenhuma posição.
- **Só de quem a empresa marcou,** e só do celular. O computador não manda posição.
- **O que o celular manda:** a última posição (a latitude, a longitude, a precisão em metros e há quanto tempo o celular a tirou) ou, no lugar dela, o aviso de que a localização do celular está desligada. O celular manda de novo a cada minuto ou dois.
- **O que não é coletado:** o caminho percorrido (só a última posição existe), o nome do lugar e qualquer coisa fora do expediente.

## Quem vê

- **Só os PCs que a empresa mandou marcar** com "Mostra o mapa", seja quem for a pessoa que está usando o PC. Um computador novo, ou ligado por alguém que descobriu o código da empresa, não vê nada, mesmo com o ramal do gerente. O celular nunca vê a posição de ninguém.
- **A página de administração do chat** (a da Starsonic) mostra só há quanto tempo chegou a última posição de cada pessoa, como `posição há 2 min`, ou `sem posição` ou `pausada pelo gerente`. Ela nunca mostra um lugar.
- Nada de uma empresa chega a outra.

## Quanto tempo fica

- **Só a última posição** de cada pessoa, **só na memória do servidor do chat.** Ela não vai para o banco, para a cópia de segurança, para os registros do servidor, para as mensagens de erro nem para a página de administração.
- **Ela é apagada** em até 15 segundos depois do fim do expediente: o servidor olha o expediente de cada empresa a cada 15 segundos. Ela é apagada na hora quando o gerente pausa a pessoa, quando a marca da pessoa é tirada (pelo técnico da Starsonic, a pedido da empresa), quando a pessoa ou o celular sai do chat, quando o celular passa para outra conta, quando a localização é desligada (também pelo técnico, a pedido da empresa) ou a empresa é apagada, e quando o servidor reinicia.
- **O que fica no banco de dados** (e, por isso, na cópia de segurança): a marca de cada pessoa ("Manda a localização"), a pausa dela (quem pausou, pelo nome da pessoa do PC ou do computador, e quando), a marca de cada computador ("Mostra o mapa"), o tipo de cada aparelho (computador ou celular), o expediente e o fuso da empresa e se a localização está ligada. Nenhuma posição.
- **As imagens do mapa.** Para mostrar o mapa, o servidor busca pequenas imagens num servidor de mapas de fora (por padrão, o OpenStreetMap) e guarda uma cópia delas no disco, separada para cada empresa:
  - cada imagem fica pelo menos 7 dias, a não ser que falte espaço (veja abaixo);
  - uma imagem que nenhum PC pediu há 30 dias é apagada no máximo um dia depois: o servidor olha isso ao abrir e uma vez por dia;
  - com mais de 1 GiB de imagens, as menos usadas saem primeiro, mesmo antes dos 7 dias;
  - apagar a empresa apaga as imagens dela.

  Só o servidor do chat fala com o servidor de mapas: nem o PC do gerente nem o celular falam com ele. O servidor de mapas recebe os pedidos de imagem do servidor do chat na hora em que o mapa os faz. Cada pedido leva só o zoom, os números da imagem e o nome do programa do chat: nunca uma posição ou o nome de alguém. A cópia também não guarda posição nem nome. Mas os pedidos e a cópia mostram as áreas que os mapas da empresa olharam e quando: num zoom alto, cada imagem é um quadrado de uns 75 a 300 metros de lado, e a área olhada fica perto de onde havia um motorista. A cópia guarda isso pelos prazos da lista acima, também depois do fim do expediente. Ela fica fora da cópia de segurança.

## O PC do gerente (app do Windows 0.6)

O app do Windows `0.6.0` mostra a aba `Mapa` só no PC que a empresa marcou com "Mostra o mapa" (e só com a localização da empresa ligada). O que ele faz com os dados:

- **As posições ficam só na memória da tela.** O PC pede a lista dos motoristas ao servidor, que a entrega com `Cache-Control: no-store` (o PC não a guarda). O app desenha os pinos e a lista com ela, e a esquece quando a aba some (a marca do PC sai, a localização é desligada) e quando o app fecha. Não há histórico no PC.
- **Nada da posição vai ao console, ao diagnóstico, a um arquivo, a uma mensagem de erro nem a um aviso.** O app também não escreve no diagnóstico o zoom e os números das imagens que pede.
- **As imagens do mapa não ficam no PC.** O app pede cada imagem ao servidor sem usar o cache (`cache: 'no-store'`), e a imagem fica só na memória da tela, num endereço `blob:` que é desfeito quando ela sai da tela. O servidor marca as imagens para valer um dia (`private, max-age=86400`), mas o app não usa essa marca. Elas mostram as áreas que o mapa olhou: num zoom alto, cada imagem é um quadrado de uns 75 a 300 metros de lado, perto de onde havia um motorista. Valem aqui as mesmas palavras da cópia do servidor ("As imagens do mapa", acima): as imagens não têm posição nem nome, mas mostram as áreas que os mapas da empresa olharam e quando.
- **Para o mapa, o PC só fala com o servidor do chat.** As imagens vêm dele, nunca do servidor de mapas de fora.

## Como parar

1. **A empresa pede à Starsonic.** A localização é ligada e desligada, e as marcas são postas e tiradas, na página de administração do chat, que o técnico da Starsonic cuida. Desligada a localização, ou tirada a marca da pessoa, a posição some na hora e o celular para de mandar.
2. **O gerente pausa o motorista** no mapa do PC, para folgas e férias. A posição dele some, e nada é mandado até a pausa sair.
3. **O motorista pode tirar a permissão de localização** no Android. O gerente passa a ver "localização desligada no celular" no lugar da posição.

## O que a política de privacidade deve dizer (sugestão)

1. Dados tratados, só nas empresas que ligaram a localização e só dos motoristas que elas marcaram: a posição do celular durante o expediente (latitude, longitude, precisão e idade) e o aviso de que a localização do celular está desligada.
2. Finalidade: a empresa ver onde estão os motoristas, no expediente, para organizar o trabalho. Quem decide é a empresa, que avisa os motoristas.
3. Quem vê: só os computadores que a empresa marcou. A Starsonic não vê a posição nas páginas dela, e só guarda e repassa.
4. Armazenamento: só a última posição, só na memória do servidor, apagada nas situações acima e a cada reinício. Não há histórico, e a posição não entra na cópia de segurança. O banco guarda só as marcas, a pausa (com quem pausou e quando), o tipo de cada aparelho e o expediente.
5. As imagens do mapa vêm de um servidor de mapas de fora (por padrão, o OpenStreetMap), que recebe os pedidos de imagem do servidor, nunca uma posição ou o nome de alguém. O servidor guarda uma cópia delas por empresa, pelo menos 7 dias e até 30 dias sem uso, com a data do último pedido de cada uma. Os pedidos e a cópia mostram as áreas que os mapas da empresa olharam e quando; num zoom alto, isso fica perto de onde havia um motorista.
6. O PC do gerente: as posições só na memória da tela, sem cópia em arquivo, e as imagens do mapa só na memória da tela, pedidas sem cache e desfeitas quando saem da tela, como acima.
7. Como parar, como acima.

## O que não mudou

Quem não é marcado não é localizado. Com a localização desligada (o padrão), o chat funciona como antes, e nada disto é coletado. O chat não tem analytics, não tem anúncios e não manda dados a terceiros, fora os pedidos das imagens do mapa, que o servidor faz e que levam o zoom e os números da imagem, nunca uma posição ou o nome de alguém (o que eles mostram está em "As imagens do mapa", acima).
