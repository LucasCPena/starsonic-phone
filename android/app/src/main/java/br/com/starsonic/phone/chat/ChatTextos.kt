package br.com.starsonic.phone.chat

// Os textos do chat, letra por letra, os de windows/ui/src/chat/textos.ts (ficam de fora os só do PC: a ligação do
// computador, o desligar e o "outro computador" de quem liga), e no fim os textos só do celular.

const val CHAT = "Chat"
const val PROCURAR_CONVERSA = "Procurar conversa"
const val NOVA_CONVERSA_OU_NOVO_GRUPO = "Nova conversa ou novo grupo"
const val NOVA_CONVERSA = "Nova conversa"
const val NOVO_GRUPO = "Novo grupo"
const val NENHUMA_CONVERSA_AINDA = "Nenhuma conversa ainda"
const val CONVERSE_COM_OS_COLEGAS = "Converse com os colegas da sua empresa, mande arquivos e fotos, e monte grupos."
const val COMECAR_UMA_CONVERSA = "Começar uma conversa"
const val NENHUMA_CONVERSA_ENCONTRADA = "Nenhuma conversa encontrada."
const val SEM_CONEXAO_TENTANDO = "Sem conexão com o chat. Tentando de novo…"
const val CONECTE_A_SUA_CONTA = "Conecte a sua conta para usar o chat."
const val FECHAR_O_AVISO = "Fechar o aviso"
const val FOTO = "Foto"

/** Eu, no começo de uma frase ("Você: <texto>", "Você criou o grupo"). */
const val VOCE = "Você"

/** O começo do aviso do computador novo; o nome do computador vem depois. */
const val SEU_CHAT_ENTROU_EM = "Seu chat entrou em outro computador: "

/** O texto da faixa da lista do computador novo. */
fun computadorNovo(nome: String): String = "$SEU_CHAT_ENTROU_EM$nome"

/** "1 mensagem não lida" ou "<n> mensagens não lidas". */
fun mensagensNaoLidas(n: Int): String = if (n == 1) "1 mensagem não lida" else "$n mensagens não lidas"

/** O rótulo de leitor de tela da aba: "Chat" sem nenhuma, senão "Chat, <n> mensagens não lidas". */
fun rotuloDaAba(naoLidas: Int): String = if (naoLidas > 0) "$CHAT, ${mensagensNaoLidas(naoLidas)}" else CHAT

/** O nome de uma pessoa: quem saiu do chat ganha " (saiu)". */
fun nomeDaPessoa(p: Pessoa): String = if (p.saiu) "${p.nome} (saiu)" else p.nome

// A conversa.
const val VOLTAR_PARA_AS_CONVERSAS = "Voltar para as conversas"
const val ESCREVA_UMA_MENSAGEM = "Escreva uma mensagem"
const val ESCREVA_PARA_O_GRUPO = "Escreva para o grupo"
const val ENVIAR = "Enviar"

/** No lugar da hora, enquanto a mensagem não chegou ao servidor. */
const val ENVIANDO = "Enviando…"
const val NAO_ENVIADA = "Não enviada"
const val TENTAR_DE_NOVO = "Tentar de novo"

/** "Ramal 2003". */
fun ramalN(ramal: String): String = "Ramal $ramal"

/** O Ligar da conversa a dois: "Ligar para Ana Souza, ramal 2003". */
fun ligarPara(nome: String, ramal: String): String = "Ligar para $nome, ramal $ramal"

/** "1 pessoa" ou "<n> pessoas". */
fun nPessoas(n: Int): String = if (n == 1) "1 pessoa" else "$n pessoas"

/** A linha de baixo do cabeçalho do grupo: "5 pessoas · ver os membros". */
fun pessoasVerOsMembros(n: Int): String = "${nPessoas(n)} · ver os membros"

/** O botão do cabeçalho do grupo, que leva aos Membros. */
fun verOsMembrosDoGrupo(grupo: String): String = "Ver os membros do grupo $grupo"

/** A lista de mensagens: "Mensagens com Ana Souza". */
fun mensagensCom(nome: String): String = "Mensagens com $nome"

fun mensagensDoGrupo(grupo: String): String = "Mensagens do grupo $grupo"

/** O campo de escrever: "Mensagem para Ana Souza". */
fun mensagemPara(nome: String): String = "Mensagem para $nome"

fun mensagemParaOGrupo(grupo: String): String = "Mensagem para o grupo $grupo"

/** Perto do limite do texto: "Faltam 150". */
fun faltam(n: Int): String = "Faltam $n"

/** Na conversa a dois com quem saiu do chat: "Ana Souza saiu do chat.". */
fun saiuDoChat(nome: String): String = "$nome saiu do chat."

/** O texto do aviso de um arquivo: "Arquivo: Pedido 4471.xlsx" (a foto é "Foto"). */
fun arquivoNoAviso(nome: String): String = "Arquivo: $nome"

// Os arquivos e as fotos.
const val ANEXAR = "Anexar um arquivo ou uma foto"
const val MANDE_ATE_10 = "Mande até 10 arquivos de uma vez."
const val PASSA_DE_25_MB = "Este arquivo passa de 25 MB."
const val ARQUIVO_EXPIRADO = "Arquivo expirado"
const val BAIXAR = "Baixar"
const val FECHAR = "Fechar"
const val PDF = "PDF"
const val PLANILHA = "Planilha"
const val DOCUMENTO = "Documento"
const val APRESENTACAO = "Apresentação"
const val AUDIO = "Áudio"
const val VIDEO = "Vídeo"
const val ARQUIVO_COMPACTADO = "Arquivo compactado"
const val ARQUIVO = "Arquivo"

/** O "×" de um anexo: "Tirar nota-fiscal.png". */
fun tirarOAnexo(nome: String): String = "Tirar $nome"

/** O balão de um arquivo: "Abrir Proposta ACME.pdf, 1,2 MB". */
fun abrirOArquivo(nome: String, tamanho: String): String = "Abrir $nome, $tamanho"

/** O balão de uma foto: "Abrir a foto nota-fiscal.jpg". */
fun abrirAFoto(nome: String): String = "Abrir a foto $nome"

/** O "Baixar" da foto grande: "Baixar nota-fiscal.jpg". */
fun baixarAFoto(nome: String): String = "Baixar $nome"

/** O texto de um aviso de grupo; quem fez ou o alvo sou eu: "Você" no começo, "você" no meio. */
fun textoDoAvisoDeGrupo(aviso: AvisoDeGrupo, euId: Long): String {
    val quem = if (aviso.quem.id == euId) VOCE else nomeDaPessoa(aviso.quem)
    val alvo = when {
        aviso.alvo == null -> ""
        aviso.alvo.id == euId -> "você"
        else -> nomeDaPessoa(aviso.alvo)
    }
    return when (aviso.acao) {
        AcaoDoAviso.CRIOU -> "$quem criou o grupo"
        AcaoDoAviso.POS -> "$quem pôs $alvo no grupo"
        AcaoDoAviso.TIROU -> "$quem tirou $alvo do grupo"
        AcaoDoAviso.SAIU -> "$quem saiu do grupo"
    }
}

// A nova conversa, o novo grupo, o pôr pessoas e os membros.
const val VOLTAR_PARA_A_CONVERSA = "Voltar para a conversa"
const val PROCURAR_PELO_NOME_OU_PELO_RAMAL = "Procurar pelo nome ou pelo ramal"
const val PROCURAR_UM_COLEGA = "Procurar um colega pelo nome ou pelo ramal"
const val PROCURAR_UMA_PESSOA = "Procurar uma pessoa pelo nome ou pelo ramal"
const val COLEGAS_NO_CHAT = "Colegas no chat"
const val APARECEM_SO_OS_COLEGAS = "Aparecem só os colegas da sua empresa que já usam o chat."
const val NENHUM_COLEGA_NO_CHAT = "Nenhum colega no chat ainda."
const val NINGUEM_ENCONTRADO = "Ninguém encontrado."
const val NOME_DO_GRUPO = "Nome do grupo"
const val CRIAR_GRUPO = "Criar grupo"
const val O_GRUPO_JA_TEM_200 = "O grupo já tem 200 pessoas."
const val MEMBROS_DO_GRUPO = "Membros do grupo"
const val VOCE_CUIDA_DESTE_GRUPO =
    "Você cuida deste grupo: só você põe e tira pessoas. Quem está no grupo pode sair quando quiser."
const val TIRAR = "Tirar"
const val POR_PESSOAS_NO_GRUPO = "Pôr pessoas no grupo"
const val SAIR_DO_GRUPO = "Sair do grupo"
const val SAIR_DO_GRUPO_PERGUNTA = "Sair do grupo?"
const val PARA_VOLTAR = "Para voltar, quem cuida do grupo precisa pôr você de novo."

/** O voltar do Novo grupo e do Pôr pessoas: o "Voltar" do BackBar do PC. */
const val VOLTAR = "Voltar"

/** O outro botão das perguntas do Sair e do Tirar: o "Cancelar" do Confirm do PC. */
const val CANCELAR = "Cancelar"

/** O título da escolha: "Pessoas · 2 escolhidas" (com uma, "Pessoas · 1 escolhida"). */
fun pessoasEscolhidas(n: Int): String = "Pessoas · ${if (n == 1) "1 escolhida" else "$n escolhidas"}"

/** O botão do Novo grupo com alguém escolhido: "Criar grupo com 3 pessoas" (contando quem cria). */
fun criarGrupoCom(n: Int): String = "$CRIAR_GRUPO com ${nPessoas(n)}"

/** O botão do Pôr pessoas com alguém escolhido: "Pôr 1 pessoa no grupo". */
fun porNoGrupo(n: Int): String = "Pôr ${nPessoas(n)} no grupo"

/** O nome de um membro nos Membros: o meu ganha " (você)". */
fun nomeDoMembro(p: Pessoa, euId: Long): String = if (p.id == euId) "${nomeDaPessoa(p)} (você)" else nomeDaPessoa(p)

/** A linha de baixo de um membro: "Ramal 2001 · criou o grupo", "Ramal 2001 · cuida do grupo" ou "Ramal 2001". */
fun linhaDoMembro(m: Membro): String {
    val ramal = ramalN(m.pessoa.ramal)
    return when {
        m.criou -> "$ramal · criou o grupo"
        m.cuida -> "$ramal · cuida do grupo"
        else -> ramal
    }
}

/** O Tirar de um membro, para o leitor de tela: "Tirar Ana Souza do grupo". */
fun tirarDoGrupo(nome: String): String = "Tirar $nome do grupo"

/** A confirmação do Tirar: "Tirar Ana Souza do grupo?". */
fun tirarDoGrupoPergunta(nome: String): String = "${tirarDoGrupo(nome)}?"

fun deixaDeVer(nome: String): String = "$nome deixa de ver as mensagens novas do grupo."

// A ligação ao chat.
const val CODIGO_DA_EMPRESA = "Código da empresa"
const val LIGAR_AO_CHAT = "Ligar ao chat"
const val CODIGO_NAO_ENCONTRADO = "Código não encontrado. Confira o código na página de administração."
const val SEM_CONEXAO_TENTE = "Sem conexão com o chat. Tente de novo."

/** O 429 `tentativas` do código: a espera em minutos, arredondada para cima. */
fun muitasTentativas(esperarSegundos: Int): String {
    val minutos = maxOf(1, (esperarSegundos + 59) / 60)
    return if (minutos == 1) {
        "Muitas tentativas. Tente de novo daqui a 1 minuto."
    } else {
        "Muitas tentativas. Tente de novo daqui a $minutos minutos."
    }
}

// Os textos só do celular (spec e quadro, e os novos do plano).
const val LIGUE_ESTE_CELULAR = "Ligue este celular ao chat da empresa para conversar com os colegas."
const val FOTO_DA_GALERIA = "Foto da galeria"
const val TIRAR_FOTO = "Tirar foto"
const val ARQUIVO_DO_CLIPE = "Arquivo"
const val SALVAR = "Salvar"
const val COMPARTILHAR = "Compartilhar"
const val CANAL_DAS_MENSAGENS = "Mensagens do chat"
const val AVISO_PUBLICO_TITULO = "Chat"
const val AVISO_PUBLICO_TEXTO = "Nova mensagem"
const val SEM_APP_DE_CAMERA = "Este celular não tem um app de câmera."
const val SEM_APP_PARA_ABRIR = "Nenhum app deste celular abre este arquivo."
const val NAO_SALVOU = "Não deu para salvar o arquivo. Tente de novo."
const val NAO_ABRIU = "Não deu para abrir o arquivo. Tente de novo."

/** O texto da falha ao abrir um arquivo: o do servidor, ou [NAO_ABRIU] quando a falha não traz um. */
internal fun textoDaFalhaAoAbrir(texto: String?): String = texto ?: NAO_ABRIU
