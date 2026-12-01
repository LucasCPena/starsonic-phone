# Starsonic Phone: a localização do motorista (chat 0.3)

A partir do chat `0.3.0`, uma empresa cliente pode pedir que o celular dos seus motoristas diga onde eles estão durante o expediente, para o gerente ver num mapa no PC. Esta nota diz o que o servidor do chat faz com essa posição, para a Starsonic atualizar a política de privacidade do site (a página é da Starsonic) e para a empresa avisar os motoristas. O que o app do Android pede e mostra no celular tem a nota dele. O guia de quem instala é o passo 14 do `docs/chat-servidor.md`, e o protocolo, a seção 13 do `docs/chat-protocolo.md`.

**Quem decide é a empresa cliente:** quem é localizado e em quais PCs o mapa aparece. Ela responde por avisar os motoristas, e a Starsonic guarda e repassa. A localização vem desligada: só passa a valer quando a empresa pede à Starsonic. Vale o jurídico da Starsonic olhar o contrato com os clientes antes de ligar a localização da primeira empresa. Esta nota não é uma orientação jurídica.

## O que é coletado, e quando

- **Só no expediente da empresa.** O expediente (os dias, o início, o fim e o fuso) é da empresa, e quem decide se é expediente agora é o servidor, pelo relógio dele. Fora do expediente, o servidor não aceita nenhuma posição.
- **Só de quem a empresa marcou,** e só do celular. O computador não manda posição.
- **O que o celular manda:** a última posição (a latitude, a longitude, a precisão em metros e há quanto tempo o celular a tirou) ou, no lugar dela, o aviso de que a localização do celular está desligada. O celular manda de novo a cada minuto ou dois.
- **O que não é coletado:** o caminho percorrido (só a última posição existe), o nome do lugar e qualquer coisa fora do expediente.

## Quem vê

- **Só os PCs que a empresa mandou marcar** com "Mostra o mapa", e só o gerente que está neles. Um computador novo, ou ligado por alguém que descobriu o código da empresa, não vê nada, mesmo com o ramal do gerente. O celular nunca vê a posição de ninguém.
- **A página de administração do chat** (a da Starsonic) mostra só há quanto tempo chegou a última posição de cada pessoa, como `posição há 2 min`, ou `sem posição` ou `pausada pelo gerente`. Ela nunca mostra um lugar.
- Nada de uma empresa chega a outra.

## Quanto tempo fica

- **Só a última posição** de cada pessoa, **só na memória do servidor do chat.** Ela não vai para o banco, para a cópia de segurança, para os registros do servidor, para as mensagens de erro nem para a página de administração.
- **Ela é apagada** no fim do expediente, quando o gerente pausa a pessoa, quando a empresa ou a Starsonic tira a marca da pessoa, quando a pessoa ou o celular sai do chat, quando o celular passa para outra conta, quando a empresa desliga a localização ou é apagada, e quando o servidor reinicia.
- **As imagens do mapa.** Para mostrar o mapa, o servidor busca pequenas imagens num servidor de mapas de fora e guarda uma cópia delas no disco, separada para cada empresa, por pelo menos 7 dias (até 30). Só o servidor do chat fala com o servidor de mapas: nem o PC do gerente nem o celular falam com ele. A cópia e o pedido ao servidor de mapas dizem só quais partes do mapa os PCs olharam, e não quem estava lá: eles não têm posição de ninguém. Ela fica fora da cópia de segurança.

## Como parar

1. **A empresa pede à Starsonic.** A localização é ligada e desligada, e as marcas são postas e tiradas, na página de administração do chat, que o técnico da Starsonic cuida. Desligada a localização, ou tirada a marca da pessoa, a posição some na hora e o celular para de mandar.
2. **O gerente pausa o motorista** no mapa do PC, para folgas e férias. A posição dele some, e nada é mandado até a pausa sair.
3. **O motorista pode tirar a permissão de localização** no Android. O gerente passa a ver "localização desligada no celular" no lugar da posição.

## O que a política de privacidade deve dizer (sugestão)

1. Dados tratados, só nas empresas que ligaram a localização e só dos motoristas que elas marcaram: a posição do celular durante o expediente (latitude, longitude, precisão e idade) e o aviso de que a localização do celular está desligada.
2. Finalidade: a empresa ver onde estão os motoristas, no expediente, para organizar o trabalho. Quem decide é a empresa, que avisa os motoristas.
3. Quem vê: só os computadores que a empresa marcou. A Starsonic não vê a posição nas páginas dela, e só guarda e repassa.
4. Armazenamento: só a última posição, só na memória do servidor, apagada nas situações acima e a cada reinício. Não há histórico, e a posição não entra na cópia de segurança.
5. As imagens do mapa, de um servidor de mapas de fora, ficam numa cópia por empresa, por 7 a 30 dias, sem posição de ninguém, e o pedido ao servidor de mapas leva só a parte do mapa.
6. Como parar, como acima.

## O que não mudou

Quem não é marcado não é localizado. Com a localização desligada (o padrão), o chat funciona como antes, e nada disto é coletado. O chat não tem analytics, não tem anúncios e não manda dados a terceiros, fora o pedido das imagens do mapa, que o servidor faz e que leva só os números da parte do mapa pedida, nunca a posição de uma pessoa.
