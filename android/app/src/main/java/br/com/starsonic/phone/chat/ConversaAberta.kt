package br.com.starsonic.phone.chat

import br.com.starsonic.phone.core.Scheduled

// A conversa aberta na tela, do abrir ao fechar (a tradução do windows/ui/src/chat/aberta.ts): as páginas dela, a
// volta do canal e a hora da leitura. A sessão ([ChatSessao]) faz uma [Abertura] a cada abrir e solta a de antes. O
// que a tela mostra dela é a [ConversaAberta] (ChatUi.kt).

/** O texto de uma mensagem tem até 4.000 pontos de código (`docs/chat-protocolo.md`, seção 3). */
internal const val MAX_TEXTO = 4_000

/** O texto vai numa mensagem: não é vazio nem só de espaços, e tem até [MAX_TEXTO] pontos de código. */
internal fun textoQueVai(texto: String): Boolean =
    texto.isNotBlank() && texto.codePointCount(0, texto.length) <= MAX_TEXTO

/** As mensagens com as [novas], em ordem de id: um id que já está não entra de novo (a mesma lista, se nada entrou). */
internal fun juntarPorId(lista: List<Mensagem>, novas: List<Mensagem>): List<Mensagem> {
    val ids = lista.mapTo(HashSet()) { it.id }
    val entram = novas.filter { ids.add(it.id) }
    return if (entram.isEmpty()) lista else (lista + entram).sortedBy { it.id }
}

/** O que a conversa aberta usa da sessão. Tudo roda na thread do estado dela. */
internal interface ContextoDaAbertura {
    /** O canal dos eventos está aberto. */
    val eventosNoAr: Boolean

    /** A vez da conexão do canal: muda a cada uma que começa ou acaba. */
    val conexao: Int

    /**
     * Uma página das mensagens da [conversa], como a pessoa da vez: as mais novas, as anteriores a [antes] ou as
     * seguintes a [depois]. A [resposta] volta na thread do estado.
     */
    fun pedirPagina(conversa: Long, antes: Long?, depois: Long?, resposta: (Resposta<Pagina>) -> Unit)

    /**
     * Roda [acao] depois da espera da [tentativa] (com o 429, também o [esperarSegundos], até 60 s). Sem rede, ela não
     * roda: a próxima abertura do canal tenta ([Abertura.conectou]).
     */
    fun depoisDaEspera(tentativa: Int, esperarSegundos: Int?, acao: () -> Unit): Scheduled

    /** O que a tela mostra da conversa aberta mudou (as mensagens, as mais antigas, o carregando ou a faixa). */
    fun mudou()

    /** As mensagens de uma página entraram: os meus pendentes que viraram uma delas saem. */
    fun chegaram(mensagens: List<Mensagem>)

    /** A leitura até a mais nova (com o app na frente). */
    fun ler()

    /** O 404 de uma página: a conversa não é mais da pessoa (a lista é relida, e a aberta fecha com ela). */
    fun naoEMais()

    /** O 401 "chave" de uma página: o celular saiu do chat. */
    fun fora()
}

/**
 * Uma abertura da conversa [id]: as mensagens dela, em ordem de id, e os pedidos das páginas.
 * - **As páginas:** as 50 mais novas ([carregar]), as anteriores de 50 em 50 ([maisAntigas]) e, a cada abertura do
 *   canal ([conectou]), a volta: as de depois da última que ela tem sem buraco, até o `temMais` dar false. Um id
 *   repetido não entra.
 * - **O buraco:** com o canal caído, uma mensagem pode não chegar. A mensagem dos eventos só avança o "até onde ela
 *   tem todas" com o canal aberto desde a última página, e a de um envio meu, que vem pela resposta, nunca o avança.
 * - **As falhas:** sem rede, um 5xx, um 429…: a faixa, enquanto o pedido não dá certo, e outra tentativa depois da
 *   espera da vez; a abertura do canal tenta na hora. O 404 e o 401 "chave" desistem (a sessão os trata).
 * - **A leitura:** a primeira página, cada mensagem dos eventos e o fim de uma volta pedem a leitura até a mais nova.
 *
 * Depois do [soltar], nada do que chega dela vale, e as esperas dela acabam.
 */
internal class Abertura(val id: Long, private val ctx: ContextoDaAbertura) {
    /** Em ordem de id: da mais antiga para a mais nova. */
    var mensagens: List<Mensagem> = emptyList()
        private set

    /** O servidor tem mensagens anteriores à primeira. */
    var temMaisAntigas = false
        private set

    // A primeira página chegou; os pedidos em curso.
    private var carregada = false
    private var pedindoAPrimeira = false
    private var pedindoAntigas = false
    private var voltando = false

    // Até esta mensagem, a aberta tem todas, sem buraco: a volta busca as de depois dela (null: nenhuma, e a volta lê
    // as mais novas).
    private var ate: Long? = null

    // O canal está aberto desde que o [ate] fechou sem buraco: cada mensagem que chega pelos eventos o avança.
    private var continuo = false

    // Os pedidos que falharam e ainda não deram certo (a faixa).
    private val falhando = mutableSetOf<Pedido>()
    private var solta = false

    /** A primeira página, ou as mais antigas, estão vindo. */
    val carregando: Boolean
        get() = !carregada || pedindoAntigas

    /** Um pedido dela falhou e espera outra tentativa: a faixa. */
    val falhou: Boolean
        get() = falhando.isNotEmpty()

    /** As 50 mais novas, se ainda não vieram nem estão vindo. */
    fun carregar() {
        if (solta || carregada || pedindoAPrimeira) return
        pedindoAPrimeira = true
        Pedido(antes = null, depois = null) { pagina, semBuraco ->
            pedindoAPrimeira = false
            carregada = true
            // Com o canal aberto do pedido à resposta, o que veio depois da página chegou pelos eventos; senão, a
            // volta busca o que pode ter ficado entre a página e eles (já, ou na próxima abertura do canal).
            continuo = semBuraco
            mensagens = juntarPorId(mensagens, pagina.mensagens)
            temMaisAntigas = pagina.temMais
            ate = (if (continuo) mensagens else pagina.mensagens).lastOrNull()?.id
            ctx.mudou()
            ctx.ler()
            if (!continuo && ctx.eventosNoAr) voltar()
        }.fazer()
    }

    /** As 50 anteriores à primeira (o alto da lista apareceu): uma página de cada vez, enquanto o servidor tiver. */
    fun maisAntigas() {
        if (solta || !carregada || !temMaisAntigas || mensagens.isEmpty() || pedindoAntigas) return
        pedindoAntigas = true
        ctx.mudou()
        Pedido(antes = mensagens.first().id, depois = null) { pagina, _ ->
            pedindoAntigas = false
            mensagens = juntarPorId(mensagens, pagina.mensagens)
            temMaisAntigas = pagina.temMais
            ctx.mudou()
        }.fazer()
    }

    /**
     * O canal abriu: o pedido que esperava outra tentativa vai na hora, e a volta busca o que pode ter ficado de fora
     * (sem a primeira página ainda, ela vai).
     */
    fun conectou() {
        if (solta) return
        for (p in falhando.filter { it.esperando }) p.fazer()
        if (carregada) voltar() else carregar()
    }

    /** O canal caiu: sem os eventos, a aberta pode perder uma mensagem, e o "até onde" para até a volta. */
    fun caiu() {
        continuo = false
    }

    /**
     * Uma mensagem desta conversa: pelos eventos (ela avança o "até onde", com o canal aberto desde a última página,
     * e é lida) ou pela resposta de um envio meu. Quem chama mostra a ui nova.
     */
    fun chegou(m: Mensagem, pelosEventos: Boolean) {
        if (solta) return
        mensagens = juntarPorId(mensagens, listOf(m))
        if (!pelosEventos) return
        if (continuo) ate = maxOf(ate ?: m.id, m.id)
        ctx.ler()
    }

    /** O [arquivo] saiu do servidor (o 410 de um download): a mensagem com ele passa a "Arquivo expirado". */
    fun expirou(arquivo: String) {
        if (solta) return
        mensagens = mensagens.map { m ->
            val a = m.arquivo
            if (a != null && a.id == arquivo && !a.expirado) m.copy(arquivo = a.copy(expirado = true)) else m
        }
    }

    /** Fecha: as esperas dela acabam, e nada do que ainda chegar dela vale. */
    fun soltar() {
        solta = true
        for (p in falhando) p.cancelar()
        falhando.clear()
    }

    // A volta: as de depois do [ate], até o temMais dar false. Uma de cada vez: se o canal abre de novo enquanto ela
    // lê, ela lê de novo no fim.
    private fun voltar() {
        if (solta || !carregada || voltando) return
        voltando = true
        lerDepois(ctx.conexao)
    }

    // As páginas de uma volta que começou na conexão [conexao]. Sem o [ate] (a aberta estava vazia), as mais novas, e
    // as anteriores a elas vêm pelo alto da lista.
    private fun lerDepois(conexao: Int) {
        val depois = ate
        Pedido(antes = null, depois = depois) { pagina, _ ->
            mensagens = juntarPorId(mensagens, pagina.mensagens)
            if (depois == null) temMaisAntigas = pagina.temMais
            ate = pagina.mensagens.lastOrNull()?.id ?: depois
            ctx.mudou()
            when {
                // Uma página vazia não pede outra (ela pediria a mesma de novo).
                depois != null && pagina.temMais && pagina.mensagens.isNotEmpty() -> lerDepois(conexao)
                ctx.eventosNoAr && ctx.conexao != conexao -> lerDepois(ctx.conexao)
                else -> {
                    // Sem buraco até a mais nova: com o canal aberto, os eventos avançam o "até onde" de novo.
                    voltando = false
                    continuo = ctx.eventosNoAr
                    if (continuo) ate = mensagens.lastOrNull()?.id
                    ctx.ler()
                }
            }
        }.fazer()
    }

    // Um pedido de página, até dar certo: a página vai para o [deu], que sabe se o canal ficou aberto do pedido à
    // resposta (sem buraco); a falha acende a faixa e tenta de novo depois da espera da vez. Um só na rede de cada vez.
    private inner class Pedido(
        private val antes: Long?,
        private val depois: Long?,
        private val deu: (pagina: Pagina, semBuraco: Boolean) -> Unit,
    ) {
        private var tentativa = 0
        private var espera: Scheduled? = null
        private var noArNoPedido = false
        private var conexaoNoPedido = 0

        /** Ele falhou e espera a próxima tentativa (que a abertura do canal adianta). */
        val esperando: Boolean
            get() = espera != null

        fun fazer() {
            espera?.cancel()
            espera = null
            noArNoPedido = ctx.eventosNoAr
            conexaoNoPedido = ctx.conexao
            ctx.pedirPagina(id, antes, depois) { r -> if (!solta) voltou(r) }
        }

        fun cancelar() {
            espera?.cancel()
            espera = null
        }

        private fun voltou(r: Resposta<Pagina>) {
            when {
                r is Resposta.Ok -> {
                    falhando.remove(this)
                    ctx.chegaram(r.valor.mensagens)
                    deu(r.valor, noArNoPedido && ctx.eventosNoAr && ctx.conexao == conexaoNoPedido)
                }
                ehChave(r) -> ctx.fora()
                r is Resposta.Recusa && r.status == 404 -> {
                    if (falhando.remove(this)) ctx.mudou()
                    ctx.naoEMais()
                }
                else -> {
                    tentativa++
                    falhando += this
                    val esperar = (r as? Resposta.Recusa)?.takeIf { it.status == 429 }?.esperarSegundos
                    espera = ctx.depoisDaEspera(tentativa, esperar) { fazer() }
                    ctx.mudou()
                }
            }
        }
    }
}
