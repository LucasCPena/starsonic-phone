package br.com.starsonic.phone.chat

import br.com.starsonic.phone.chat.Resposta.Ok
import br.com.starsonic.phone.core.FakeClock
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.data.AccountStore
import br.com.starsonic.phone.engine.Transport
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.Executor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue

/**
 * A base dos testes da conversa aberta, dos envios, dos anexos, dos downloads e das ações do chat: a sessão com o
 * relógio falso, a rede direta (o pedido roda na hora, e a resposta volta pela thread do relógio) e o servidor, o
 * canal, as gravações, os avisos e os anexos falsos, que anotam as chamadas; a pasta do chat fica numa pasta
 * temporária. A ligação ao chat ([ChatLinker]) é a de verdade, sobre a entrada falsa: o servidor de verdade nunca é
 * chamado.
 */
abstract class SessaoDeTeste {
    /**
     * O servidor das conversas: anota cada pedido ("mensagens:7:antes=101", "enviar:7", "lida:7:105"…) e responde o que
     * o teste pôs; sem nada, uma resposta que dá certo. O [durante] de um tipo de pedido ("criarDupla", "enviar"…) roda
     * uma vez, no meio do próximo dele (um evento que chega antes da resposta).
     */
    class FakeConversas : ConversasApi {
        val pedidos = mutableListOf<String>()
        val durante = mutableMapOf<String, () -> Unit>()
        var conversas: Resposta<List<Conversa>> = Ok(emptyList())
        val bilhetes = ArrayDeque<Resposta<String>>()

        /** As respostas das próximas páginas de mensagens; sem nenhuma, uma página vazia. */
        val paginas = ArrayDeque<Resposta<Pagina>>()

        /**
         * As respostas dos próximos envios; sem nenhuma, a mensagem gravada, que é a mesma para o mesmo idLocal (como
         * no servidor).
         */
        val envios = ArrayDeque<Resposta<Mensagem>>()
        val idsLocais = mutableListOf<String>()
        private val gravadas = mutableMapOf<String, Mensagem>()
        private var proximaId = 1_000L

        val lidas = ArrayDeque<Resposta<Unit>>()
        var pessoas: Resposta<List<Pessoa>> = Ok(listOf(ANA, CARLA))

        /** As respostas dos próximos criar (a dupla ou o grupo). */
        val criadas = ArrayDeque<Resposta<Conversa>>()
        var membros: Resposta<List<Membro>> = Ok(emptyList())

        /** As respostas dos próximos pôr e tirar; sem nenhuma, Ok. */
        val mudancas = ArrayDeque<Resposta<Unit>>()
        private var numero = 0

        private fun pedido(texto: String) {
            pedidos += texto
            durante.remove(texto.substringBefore(':'))?.invoke()
        }

        override fun conversas(chave: String): Resposta<List<Conversa>> {
            pedido("conversas")
            return conversas
        }

        override fun bilhete(chave: String): Resposta<String> {
            pedido("bilhete")
            return bilhetes.removeFirstOrNull() ?: Ok("bilhete-${++numero}")
        }

        override fun mensagens(
            chave: String,
            conversa: Long,
            antes: Long?,
            depois: Long?,
            limite: Int,
        ): Resposta<Pagina> {
            pedido("mensagens:$conversa" + (antes?.let { ":antes=$it" } ?: "") + (depois?.let { ":depois=$it" } ?: ""))
            return paginas.removeFirstOrNull() ?: Ok(Pagina(emptyList(), temMais = false))
        }

        override fun enviarTexto(chave: String, conversa: Long, idLocal: String, texto: String): Resposta<Mensagem> {
            idsLocais += idLocal
            val gravada = gravadas.getOrPut(idLocal) { msg(proximaId++, conversa, BRUNO, texto, idLocal) }
            pedido("enviar:$conversa")
            return envios.removeFirstOrNull() ?: Ok(gravada)
        }

        override fun lida(chave: String, conversa: Long, ate: Long): Resposta<Unit> {
            pedido("lida:$conversa:$ate")
            return lidas.removeFirstOrNull() ?: Ok(Unit)
        }

        override fun pessoas(chave: String): Resposta<List<Pessoa>> {
            pedido("pessoas")
            return pessoas
        }

        override fun criarDupla(chave: String, com: Long): Resposta<Conversa> {
            pedido("criarDupla:$com")
            return criadas.removeFirst()
        }

        override fun criarGrupo(chave: String, nome: String, pessoas: List<Long>): Resposta<Conversa> {
            pedido("criarGrupo:$nome:$pessoas")
            return criadas.removeFirst()
        }

        override fun membros(chave: String, conversa: Long): Resposta<List<Membro>> {
            pedido("membros:$conversa")
            return membros
        }

        override fun porPessoas(chave: String, conversa: Long, pessoas: List<Long>): Resposta<Unit> {
            pedido("porPessoas:$conversa:$pessoas")
            return mudancas.removeFirstOrNull() ?: Ok(Unit)
        }

        override fun tirar(chave: String, conversa: Long, pessoa: Long): Resposta<Unit> {
            pedido("tirar:$conversa:$pessoa")
            return mudancas.removeFirstOrNull() ?: Ok(Unit)
        }

        /**
         * Os arquivos: o upload anota "subirArquivo:<nome>:<tipo>:<tamanho>" e lê o fluxo inteiro ([subidos]); sem
         * nada em [falhasDoUpload] para o nome, ele grava o arquivo, com o id [idDoArquivo] da vez (foto pelo tipo).
         */
        val falhasDoUpload = mutableMapOf<String, Resposta<Arquivo>>()
        val subidos = mutableListOf<ByteArray>()
        private val arquivos = mutableMapOf<String, Arquivo>()

        /** As respostas das próximas miniaturas ("subirMiniatura:<id>:<bytes>"); sem nenhuma, Ok. */
        val miniaturas = ArrayDeque<Resposta<Unit>>()

        /**
         * As respostas dos próximos downloads ("baixarArquivo:<id>" ou "baixarMiniatura:<id>"); sem nenhuma, o
         * [conteudo] gravado no destino. Como no de verdade, o destino só aparece quando dá certo.
         */
        val downloads = ArrayDeque<Resposta<Unit>>()
        val conteudo = "%PDF-1.4 teste".toByteArray()

        override fun subirArquivo(
            chave: String,
            nome: String,
            tipo: String,
            tamanho: Long,
            abrir: () -> InputStream,
        ): Resposta<Arquivo> {
            subidos += abrir().use { it.readBytes() }
            pedido("subirArquivo:$nome:$tipo:$tamanho")
            falhasDoUpload.remove(nome)?.let { return it }
            val a = Arquivo(idDoArquivo(arquivos.size + 1), nome, tipo, tamanho, ehFoto(tipo), false, false)
            arquivos[a.id] = a
            return Ok(a)
        }

        override fun subirMiniatura(chave: String, arquivo: String, jpeg: ByteArray): Resposta<Unit> {
            pedido("subirMiniatura:$arquivo:${jpeg.size}")
            return miniaturas.removeFirstOrNull() ?: Ok(Unit)
        }

        /** O envio de um arquivo: a resposta é a dos [envios]; sem nenhuma, a mensagem gravada com o idLocal. */
        override fun enviarArquivo(
            chave: String,
            conversa: Long,
            idLocal: String,
            arquivo: String,
        ): Resposta<Mensagem> {
            idsLocais += idLocal
            pedido("enviarArquivo:$conversa:$arquivo")
            envios.removeFirstOrNull()?.let { return it }
            val gravada = gravadas.getOrPut(idLocal) {
                val id = proximaId++
                val a = arquivos[arquivo] ?: Arquivo(arquivo, "arquivo", "application/zip", 0, false, false, false)
                Mensagem(id, conversa, BRUNO, TipoDaMensagem.ARQUIVO, null, a, null, idLocal, id * 1000)
            }
            return Ok(gravada)
        }

        override fun baixarArquivo(chave: String, arquivo: String, destino: File): Resposta<Unit> {
            pedido("baixarArquivo:$arquivo")
            return baixar(destino)
        }

        override fun baixarMiniatura(chave: String, arquivo: String, destino: File): Resposta<Unit> {
            pedido("baixarMiniatura:$arquivo")
            return baixar(destino)
        }

        private fun baixar(destino: File): Resposta<Unit> {
            val r = downloads.removeFirstOrNull() ?: Ok(Unit)
            if (r is Ok) destino.writeBytes(conteudo)
            return r
        }
    }

    /**
     * Os anexos: cada preparo fica anotado ("<nome>:<pessoa>") e devolve 1.234 bytes, com a [MINIATURA] se o tipo é de
     * foto; um endereço em [naoLe] devolve null (não lê, ou passa de 25 MB). Os descartes são contados. O [durante]
     * roda uma vez, no meio do próximo preparo.
     */
    class FakeAnexos : Anexos {
        val preparos = mutableListOf<String>()
        val naoLe = mutableSetOf<String>()
        var descartes = 0
        var durante: (() -> Unit)? = null

        override fun descrever(uri: String): AnexoEscolhido? = error("não usado")

        override fun preparar(anexo: AnexoEscolhido, pessoa: Long): Preparado? {
            preparos += "${anexo.nome}:$pessoa"
            durante?.also { durante = null }?.invoke()
            if (anexo.uri in naoLe) return null
            val bytes = ByteArray(1_234) { it.toByte() }
            val miniatura = if (ehFoto(anexo.tipo)) MINIATURA else null
            return Preparado(anexo.nome, anexo.tipo, bytes.size.toLong(), { bytes.inputStream() }, miniatura) {
                descartes++
            }
        }
    }

    /** O canal: cada abertura fica anotada, com o ouvinte; o teste dá os avisos à mão. */
    class FakeCanal : CanalDeEventos {
        class Aberta(val ouvinte: OuvinteDoCanal) : ConexaoDoCanal {
            var fechada = false

            override fun fechar() {
                fechada = true
            }
        }

        val aberturas = mutableListOf<Aberta>()
        val ultima: Aberta
            get() = aberturas.last()

        override fun abrir(bilhete: String, ouvinte: OuvinteDoCanal): ConexaoDoCanal =
            Aberta(ouvinte).also { aberturas += it }
    }

    /** A entrada no chat, para o [ChatLinker] (o resto do [ChatApi] é da localização): cada ramal é uma pessoa. */
    class FakeChatApi : ChatApi {
        val entradas = mutableListOf<String>()

        override fun entrar(chave: String, ramal: String, nome: String): Resposta<Long> {
            entradas += "$ramal:$nome"
            return Ok(PESSOAS.getValue(ramal))
        }

        override fun ligar(codigo: String, aparelho: String): Resposta<Ligacao> = error("não usado")

        override fun localizacao(chave: String): Resposta<EstadoDoChat> = error("não usado")

        override fun mandar(chave: String, envio: Envio): Resposta<Unit> = error("não usado")
    }

    /** A ligação gravada, na memória. */
    class FakeChatStore : ChatStore {
        var ligacao: ChatLink? = null

        override fun load(): ChatLink? = ligacao

        override fun save(link: ChatLink) {
            ligacao = link
        }

        override fun explicacaoVista(): Boolean = false

        override fun marcarExplicacaoVista() {}

        override fun desmarcarExplicacaoVista() {}

        override fun clear() {
            ligacao = null
        }
    }

    /** A conta gravada, na memória. */
    class FakeContas : AccountStore {
        var conta: Account? = null

        override fun load(): Account? = conta

        override fun save(account: Account) {
            conta = account
        }

        override fun clear() {
            conta = null
        }
    }

    /** Os avisos, anotados na ordem: a conversa, a mensagem, as não lidas e se foi com som. */
    class FakeAvisos : AvisosDoChat {
        val chamadas = mutableListOf<String>()

        private fun som(comSom: Boolean) = if (comSom) "som" else "silencio"

        override fun mensagem(conversa: Conversa, mensagem: Mensagem, comSom: Boolean) {
            chamadas += "mensagem:${conversa.id}:${mensagem.id}:${som(comSom)}"
        }

        override fun resumo(conversa: Conversa, comSom: Boolean) {
            chamadas += "resumo:${conversa.id}:${conversa.naoLidas}:${som(comSom)}"
        }

        override fun computadorNovo(computador: String, comSom: Boolean) {
            chamadas += "computadorNovo:${som(comSom)}"
        }

        override fun lida(conversa: Long) {
            chamadas += "lida:$conversa"
        }

        override fun limpar() {
            chamadas += "limpar"
        }
    }

    /** A rede: roda cada pedido na hora; com [segurando], guarda os pedidos até o [soltar]. */
    class FakeRede : Executor {
        var segurando = false
        private val guardados = mutableListOf<Runnable>()

        override fun execute(command: Runnable) {
            if (segurando) guardados += command else command.run()
        }

        fun soltar() {
            segurando = false
            val agora = guardados.toList()
            guardados.clear()
            agora.forEach { it.run() }
        }
    }

    internal val clock = FakeClock(INICIO)
    protected val api = FakeConversas()
    protected val canal = FakeCanal()
    protected val chatApi = FakeChatApi()
    protected val store = FakeChatStore()
    protected val contas = FakeContas()
    protected val avisos = FakeAvisos()
    protected val rede = FakeRede()

    /** A rede só dos downloads (os arquivos e as miniaturas). */
    protected val redeDosDownloads = FakeRede()
    protected val notas = mutableListOf<String>()
    protected val anexos = FakeAnexos()

    // A pasta do chat numa pasta temporária. A limpeza da troca de pessoa (o limparArquivos) não a apaga: um arquivo
    // que fica nela depois da troca é um que a sessão deixou.
    private val raiz: File = Files.createTempDirectory("pasta-do-chat").toFile()
    protected val pasta = PastaDoChat(raiz)
    protected val sessao = ChatSessao(
        api, canal, ChatLinker(chatApi, store, contas) { "Pixel de teste" }, store, contas, avisos, clock, rede,
        { 0.5 },
        emLigacao = { false },
        naoPerturbe = { false },
        anexos = anexos,
        pasta = pasta,
        redeDosDownloads = redeDosDownloads,
        limparArquivos = {},
        note = { notas += it },
    )

    protected val ui: ChatUi
        get() = sessao.ui.value

    /** A conversa aberta na ui (o teste falha sem ela). */
    protected val aberta: ConversaAberta
        get() = checkNotNull(ui.aberta) { "nenhuma conversa aberta" }

    protected fun conversa(id: Long) = ui.conversas.single { it.id == id }

    protected fun ids() = ui.conversas.map { it.id }

    /** As ids das mensagens da conversa aberta. */
    protected fun idsDaAberta() = aberta.mensagens.map { it.id }

    /** Os pedidos de um tipo ("mensagens", "lida", "enviar"…), na ordem. */
    protected fun pedidosDe(tipo: String) = api.pedidos.filter { it.substringBefore(':') == tipo }

    /** O [acao] na sessão, e o que ele pôs na thread do estado (e as respostas da rede) já aconteceu. */
    protected fun fazer(acao: ChatSessao.() -> Unit) {
        sessao.acao()
        clock.advance()
    }

    // Os avisos do canal de agora, como a OkHttp os dá; a sessão os pula para a thread do relógio.
    protected fun abriu() {
        canal.ultima.ouvinte.abriu()
        clock.advance()
    }

    protected fun chegou(texto: String) {
        canal.ultima.ouvinte.chegou(texto)
        clock.advance()
    }

    protected fun fechou(codigo: Int?) {
        canal.ultima.ouvinte.fechou(codigo)
        clock.advance()
    }

    /** O Bruno (2001) no chat da ACME, com a [lista] no servidor e o canal aberto. */
    protected fun pronto(vararg lista: Conversa) {
        api.conversas = Ok(lista.toList())
        contas.conta = CONTA_DO_BRUNO
        store.ligacao = ChatLink(CHAVE, EMPRESA, "2001\nBruno Lima", BRUNO.id)
        fazer { start() }
        abriu()
    }

    /** Abre a [conversa], com as [mensagens] (a página das mais novas) no servidor. */
    protected fun abrir(conversa: Long, vararg mensagens: Mensagem, temMais: Boolean = false) {
        api.paginas += Ok(Pagina(mensagens.toList(), temMais))
        fazer { abrir(conversa) }
    }

    /** A conta passa para o Diego (2009), como no Editar, e o agora troca de pessoa. */
    protected fun trocarParaODiego() {
        contas.conta = CONTA_DO_DIEGO
        fazer { agora() }
    }

    /** Começa uma ação da sessão: ela volta quando o relógio anda (a resposta vem pela thread do estado). */
    protected fun <T> pedir(acao: suspend ChatSessao.() -> T): Deferred<T> =
        CoroutineScope(Dispatchers.Unconfined).async { sessao.acao() }

    /** O que a ação deu: ela já voltou. */
    protected fun <T> Deferred<T>.deu(): T {
        assertTrue("a ação não voltou", isCompleted)
        return runBlocking { await() }
    }

    /** Uma ação da sessão, até a resposta. */
    protected fun <T> esperar(acao: suspend ChatSessao.() -> T): T {
        val pedido = pedir(acao)
        clock.advance()
        return pedido.deu()
    }

    @After
    fun soAsLinhasDoDiagnosticoPermitidas() {
        for (nota in notas) assertTrue("linha do diagnóstico fora da lista: $nota", PERMITIDAS.matches(nota))
    }

    @After
    fun apagarAPasta() {
        raiz.deleteRecursively()
    }

    companion object {
        const val INICIO = 1_796_000_000_000L
        const val CHAVE = "chave-secreta-de-teste"
        const val EMPRESA = "ACME Comércio Ltda"
        val BRUNO = Pessoa(12, "2001", "Bruno Lima", false)
        val ANA = Pessoa(13, "2003", "Ana Souza", false)
        val CARLA = Pessoa(14, "2004", "Carla Dias", false)
        val DIEGO = Pessoa(19, "2009", "Diego Rocha", false)
        val CONTA_DO_BRUNO = Account("sip.exemplo.com.br", Transport.UDP, "2001", "senha-de-teste", "Bruno Lima")
        val CONTA_DO_DIEGO = Account("sip.exemplo.com.br", Transport.UDP, "2009", "senha-de-teste", "Diego Rocha")
        private val PESSOAS = mapOf(BRUNO.ramal to BRUNO.id, DIEGO.ramal to DIEGO.id)

        /** A miniatura JPEG dos preparos de foto do [FakeAnexos]. */
        val MINIATURA = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())

        /** O id (32 hexadecimais) do [n]-ésimo arquivo que o servidor falso grava. */
        fun idDoArquivo(n: Int): String = "%032x".format(n)

        /** As únicas linhas que a sessão escreve no diagnóstico (só estados). */
        val PERMITIDAS =
            Regex("chat: (conectado|caiu \\(código \\d+\\)|nova tentativa em \\d+ s|fora do chat|outra pessoa)")

        /** Uma mensagem de texto, criada no instante [id] × 1000. */
        fun msg(id: Long, conversa: Long, autor: Pessoa?, texto: String = "Bom dia", idLocal: String? = null) =
            Mensagem(id, conversa, autor, TipoDaMensagem.TEXTO, texto, null, null, idLocal, id * 1000)

        /** As mensagens da Ana na [conversa], uma para cada id. */
        fun msgs(conversa: Long, ids: LongRange): List<Mensagem> = ids.map { msg(it, conversa, ANA) }

        fun dupla(id: Long, com: Pessoa, ultima: Mensagem?, naoLidas: Int = 0) =
            Conversa(id, TipoDaConversa.DUPLA, com, null, 2, false, ultima, naoLidas, ultima?.criadaEm ?: 0)

        fun grupo(id: Long, ultima: Mensagem?, naoLidas: Int = 0) =
            Conversa(id, TipoDaConversa.GRUPO, null, "Comercial", 5, false, ultima, naoLidas, ultima?.criadaEm ?: 0)

        // Os eventos do canal, no JSON do protocolo (seção 7).
        private fun pessoaJson(p: Pessoa) =
            JSONObject().put("id", p.id).put("ramal", p.ramal).put("nome", p.nome).put("saiu", p.saiu)

        private fun mensagemJson(m: Mensagem): JSONObject {
            val json = JSONObject()
                .put("id", m.id)
                .put("conversa", m.conversa)
                .put("autor", m.autor?.let(::pessoaJson) ?: JSONObject.NULL)
                .put("tipo", m.tipo.name.lowercase())
                .put("idLocal", m.idLocal ?: JSONObject.NULL)
                .put("criadaEm", m.criadaEm)
            m.texto?.let { json.put("texto", it) }
            return json
        }

        private fun conversaJson(c: Conversa): JSONObject {
            val json = JSONObject()
                .put("id", c.id)
                .put("ultima", c.ultima?.let(::mensagemJson) ?: JSONObject.NULL)
                .put("naoLidas", c.naoLidas)
                .put("atualizadaEm", c.atualizadaEm)
            val com = c.com
            return if (c.tipo == TipoDaConversa.DUPLA && com != null) {
                json.put("tipo", "dupla").put("com", pessoaJson(com))
            } else {
                json.put("tipo", "grupo").put("nome", c.nome).put("pessoas", c.pessoas).put("cuida", c.cuida)
            }
        }

        fun eventoMensagem(m: Mensagem) =
            JSONObject().put("tipo", "mensagem").put("mensagem", mensagemJson(m)).toString()

        fun eventoLida(conversa: Long, ate: Long) =
            JSONObject().put("tipo", "lida").put("conversa", conversa).put("ate", ate).toString()

        fun eventoConversa(c: Conversa) =
            JSONObject().put("tipo", "conversa").put("conversa", conversaJson(c)).toString()

        fun eventoSaiu(conversa: Long) =
            JSONObject().put("tipo", "conversaSaiu").put("conversa", conversa).toString()
    }
}
