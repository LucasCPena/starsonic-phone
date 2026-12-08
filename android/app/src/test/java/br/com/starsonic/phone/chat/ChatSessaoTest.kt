package br.com.starsonic.phone.chat

import br.com.starsonic.phone.chat.Resposta.Ok
import br.com.starsonic.phone.chat.Resposta.Recusa
import br.com.starsonic.phone.chat.Resposta.SemRede
import br.com.starsonic.phone.core.FakeClock
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.data.AccountStore
import br.com.starsonic.phone.engine.Transport
import java.io.File
import java.io.InputStream
import java.util.concurrent.Executor
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A sessão do chat com o relógio falso, a rede direta (o pedido roda na hora, e a resposta volta pela thread do
 * relógio) e o servidor, o canal, as gravações e os avisos falsos, que anotam as chamadas. A ligação ao chat
 * ([ChatLinker]) é a de verdade, sobre a entrada falsa: o servidor de verdade nunca é chamado.
 */
class ChatSessaoTest {
    /** O servidor das conversas: anota os pedidos (o bilhete com a hora do relógio) e responde o que o teste pôs. */
    private class FakeConversas(private val relogio: FakeClock) : ConversasApi {
        val pedidos = mutableListOf<String>()
        val horasDosBilhetes = mutableListOf<Long>()
        var conversas: Resposta<List<Conversa>> = Ok(emptyList())

        /** As respostas dos próximos pedidos das conversas; sem nenhuma, as [conversas]. */
        val respostas = ArrayDeque<Resposta<List<Conversa>>>()

        /** As respostas dos próximos bilhetes; sem nenhuma, um bilhete novo. */
        val bilhetes = ArrayDeque<Resposta<String>>()

        /** Roda uma vez, no meio do próximo pedido das conversas (um evento que chega antes da resposta). */
        var duranteAsConversas: () -> Unit = {}
        private var numero = 0

        override fun conversas(chave: String): Resposta<List<Conversa>> {
            pedidos += "conversas"
            val durante = duranteAsConversas
            duranteAsConversas = {}
            durante()
            return respostas.removeFirstOrNull() ?: conversas
        }

        override fun bilhete(chave: String): Resposta<String> {
            pedidos += "bilhete"
            horasDosBilhetes += relogio.nowMillis()
            return bilhetes.removeFirstOrNull() ?: Ok("bilhete-${++numero}")
        }

        override fun pessoas(chave: String): Resposta<List<Pessoa>> = error("não usado")

        override fun criarDupla(chave: String, com: Long): Resposta<Conversa> = error("não usado")

        override fun criarGrupo(chave: String, nome: String, pessoas: List<Long>): Resposta<Conversa> =
            error("não usado")

        override fun membros(chave: String, conversa: Long): Resposta<List<Membro>> = error("não usado")

        override fun porPessoas(chave: String, conversa: Long, pessoas: List<Long>): Resposta<Unit> =
            error("não usado")

        override fun tirar(chave: String, conversa: Long, pessoa: Long): Resposta<Unit> = error("não usado")

        override fun mensagens(
            chave: String,
            conversa: Long,
            antes: Long?,
            depois: Long?,
            limite: Int,
        ): Resposta<Pagina> = error("não usado")

        override fun enviarTexto(chave: String, conversa: Long, idLocal: String, texto: String): Resposta<Mensagem> =
            error("não usado")

        override fun enviarArquivo(
            chave: String,
            conversa: Long,
            idLocal: String,
            arquivo: String,
        ): Resposta<Mensagem> = error("não usado")

        override fun lida(chave: String, conversa: Long, ate: Long): Resposta<Unit> = error("não usado")

        override fun subirArquivo(
            chave: String,
            nome: String,
            tipo: String,
            tamanho: Long,
            abrir: () -> InputStream,
        ): Resposta<Arquivo> = error("não usado")

        override fun subirMiniatura(chave: String, arquivo: String, jpeg: ByteArray): Resposta<Unit> =
            error("não usado")

        override fun baixarArquivo(chave: String, arquivo: String, destino: File): Resposta<Unit> = error("não usado")

        override fun baixarMiniatura(chave: String, arquivo: String, destino: File): Resposta<Unit> = error("não usado")
    }

    /** O canal: cada abertura fica anotada, com o bilhete e o ouvinte; o teste dá os avisos à mão. */
    private class FakeCanal : CanalDeEventos {
        class Aberta(val bilhete: String, val ouvinte: OuvinteDoCanal) : ConexaoDoCanal {
            var fechada = false

            override fun fechar() {
                fechada = true
            }
        }

        val aberturas = mutableListOf<Aberta>()
        val ultima: Aberta
            get() = aberturas.last()

        override fun abrir(bilhete: String, ouvinte: OuvinteDoCanal): ConexaoDoCanal =
            Aberta(bilhete, ouvinte).also { aberturas += it }
    }

    /** A entrada no chat, para o [ChatLinker] (o resto do [ChatApi] é da localização): cada ramal é uma pessoa. */
    private class FakeChatApi : ChatApi {
        val entradas = mutableListOf<String>()

        override fun entrar(chave: String, ramal: String, nome: String): Resposta<Long> {
            entradas += "$ramal:$nome"
            return Ok(PESSOAS.getValue(ramal))
        }

        override fun ligar(codigo: String, aparelho: String): Resposta<Ligacao> = error("não usado")

        override fun localizacao(chave: String): Resposta<EstadoDoChat> = error("não usado")

        override fun mandar(chave: String, envio: Envio): Resposta<Unit> = error("não usado")
    }

    /** A ligação gravada, na memória; anota as vezes que foi apagada. */
    private class FakeChatStore : ChatStore {
        var ligacao: ChatLink? = null
        var limpezas = 0

        override fun load(): ChatLink? = ligacao

        override fun save(link: ChatLink) {
            ligacao = link
        }

        override fun explicacaoVista(): Boolean = false

        override fun marcarExplicacaoVista() {}

        override fun desmarcarExplicacaoVista() {}

        override fun clear() {
            limpezas++
            ligacao = null
        }
    }

    /** A conta gravada, na memória. */
    private class FakeContas : AccountStore {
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
    private class FakeAvisos : AvisosDoChat {
        val chamadas = mutableListOf<String>()

        private fun som(comSom: Boolean) = if (comSom) "som" else "silencio"

        override fun mensagem(conversa: Conversa, mensagem: Mensagem, comSom: Boolean) {
            chamadas += "mensagem:${conversa.id}:${mensagem.id}:${som(comSom)}"
        }

        override fun resumo(conversa: Conversa, comSom: Boolean) {
            chamadas += "resumo:${conversa.id}:${conversa.naoLidas}:${som(comSom)}"
        }

        override fun computadorNovo(computador: String, comSom: Boolean) {
            chamadas += "computadorNovo:$computador:${som(comSom)}"
        }

        override fun lida(conversa: Long) {
            chamadas += "lida:$conversa"
        }

        override fun limpar() {
            chamadas += "limpar"
        }
    }

    /** A rede: roda cada pedido na hora; com [segurando], guarda os pedidos até o [soltar]. */
    private class FakeRede : Executor {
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

    private val clock = FakeClock(INICIO)
    private val api = FakeConversas(clock)
    private val canal = FakeCanal()
    private val chatApi = FakeChatApi()
    private val store = FakeChatStore()
    private val contas = FakeContas()
    private val linker = ChatLinker(chatApi, store, contas) { "Pixel de teste" }
    private val avisos = FakeAvisos()
    private val rede = FakeRede()
    private val notas = mutableListOf<String>()
    private var emLigacao = false
    private var naoPerturbe = false
    private var arquivosLimpos = 0
    private val listaDaEmpresa = mutableListOf<String?>()
    private val sessao = ChatSessao(
        api, canal, linker, store, contas, avisos, clock, rede, { 0.5 },
        emLigacao = { emLigacao },
        naoPerturbe = { naoPerturbe },
        // Os anexos e a pasta não são usados aqui (os testes deles são o ChatAnexosTest e o ChatDownloadsTest).
        anexos = object : Anexos {
            override fun descrever(uri: String): AnexoEscolhido? = error("não usado")

            override fun preparar(anexo: AnexoEscolhido, pessoa: Long): Preparado? = error("não usado")
        },
        pasta = PastaDoChat(File("nao-usada")),
        redeDosDownloads = { error("não usado") },
        limparArquivos = { arquivosLimpos++ },
        note = { notas += it },
        listaDaEmpresa = { listaDaEmpresa += it },
    )

    private val ui: ChatUi
        get() = sessao.ui.value

    // O celular ligado ao chat da ACME, com a conta do Bruno (2001); com [entrou], ele já entrou no chat como ela.
    private fun ligar(entrou: Boolean = true) {
        contas.conta = CONTA_DO_BRUNO
        store.ligacao =
            if (entrou) ChatLink(CHAVE, EMPRESA, "2001\nBruno Lima", BRUNO.id) else ChatLink(CHAVE, EMPRESA, null)
    }

    private fun comecar() {
        sessao.start()
        clock.advance()
    }

    // Os avisos do canal de agora, como a OkHttp os dá; a sessão os pula para a thread do relógio.
    private fun abriu() {
        canal.ultima.ouvinte.abriu()
        clock.advance()
    }

    private fun chegou(texto: String) {
        canal.ultima.ouvinte.chegou(texto)
        clock.advance()
    }

    private fun fechou(codigo: Int?) {
        canal.ultima.ouvinte.fechou(codigo)
        clock.advance()
    }

    /** O Bruno no chat, com a [lista] no servidor e o canal aberto. */
    private fun pronto(vararg lista: Conversa) {
        api.conversas = Ok(lista.toList())
        ligar()
        comecar()
        abriu()
    }

    private fun bilhetes() = api.pedidos.count { it == "bilhete" }

    private fun releituras() = api.pedidos.count { it == "conversas" }

    private fun ids() = ui.conversas.map { it.id }

    private fun conversa(id: Long) = ui.conversas.single { it.id == id }

    private fun msg(id: Long, conversa: Long, autor: Pessoa?, texto: String = "Bom dia") =
        Mensagem(id, conversa, autor, TipoDaMensagem.TEXTO, texto, null, null, null, id * 1000)

    private fun avisoDeGrupo(id: Long, conversa: Long): Mensagem {
        val aviso = AvisoDeGrupo(AcaoDoAviso.POS, ANA, CARLA)
        return Mensagem(id, conversa, null, TipoDaMensagem.AVISO, null, null, aviso, null, id * 1000)
    }

    private fun dupla(id: Long, com: Pessoa, ultima: Mensagem?, naoLidas: Int = 0) =
        Conversa(id, TipoDaConversa.DUPLA, com, null, 2, false, ultima, naoLidas, ultima?.criadaEm ?: 0)

    private fun grupo(id: Long, ultima: Mensagem?, naoLidas: Int = 0) =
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
        m.aviso?.let { a ->
            val aviso = JSONObject()
                .put("acao", a.acao.name.lowercase())
                .put("quem", pessoaJson(a.quem))
                .put("alvo", a.alvo?.let(::pessoaJson) ?: JSONObject.NULL)
            json.put("aviso", aviso)
        }
        return json
    }

    private fun eventoMensagem(m: Mensagem) =
        JSONObject().put("tipo", "mensagem").put("mensagem", mensagemJson(m)).toString()

    private fun eventoLida(conversa: Long, ate: Long) =
        JSONObject().put("tipo", "lida").put("conversa", conversa).put("ate", ate).toString()

    private fun eventoSaiu(conversa: Long) =
        JSONObject().put("tipo", "conversaSaiu").put("conversa", conversa).toString()

    private fun eventoComputadorNovo(nome: String) =
        JSONObject().put("tipo", "computadorNovo").put("computador", nome).toString()

    @After
    fun soAsLinhasDoDiagnosticoPermitidas() {
        for (nota in notas) assertTrue("linha do diagnóstico fora da lista: $nota", PERMITIDAS.matches(nota))
    }

    @Test
    fun semLigacao_mostraALigacao() {
        contas.conta = CONTA_DO_BRUNO
        comecar()
        assertEquals(SituacaoDoChat.SEM_LIGACAO, ui.situacao)
        clock.advance(HORA)
        assertEquals(SituacaoDoChat.SEM_LIGACAO, ui.situacao)
        assertTrue(api.pedidos.isEmpty())
        assertTrue(canal.aberturas.isEmpty())
        assertTrue(chatApi.entradas.isEmpty())
    }

    @Test
    fun conecta_releALista() {
        ligar(entrou = false)
        // O servidor responde fora da ordem: a lista fica com a atualizada mais nova primeiro.
        api.conversas = Ok(
            listOf(dupla(8, CARLA, msg(50, 8, CARLA), naoLidas = 2), dupla(7, ANA, msg(60, 7, ANA), naoLidas = 1)),
        )
        comecar()
        assertEquals(listOf("2001:Bruno Lima"), chatApi.entradas)
        assertEquals(listOf("bilhete"), api.pedidos)
        assertEquals("bilhete-1", canal.ultima.bilhete)
        assertEquals(SituacaoDoChat.ENTRANDO, ui.situacao)
        abriu()
        assertEquals(listOf("bilhete", "conversas"), api.pedidos)
        assertEquals(SituacaoDoChat.PRONTO, ui.situacao)
        assertEquals(listOf(7L, 8L), ids())
        assertEquals(BRUNO.id, ui.eu)
        assertEquals(3, ui.naoLidas)
        assertTrue(ui.conectado)
        assertEquals(listOf("chat: conectado"), notas)
    }

    @Test
    fun mensagemNova_mudaALista_eAvisa() {
        pronto(dupla(7, ANA, msg(100, 7, ANA)), dupla(8, CARLA, msg(200, 8, CARLA)), grupo(9, msg(150, 9, CARLA)))
        assertEquals(listOf(8L, 9L, 7L), ids())
        chegou(eventoMensagem(msg(201, 7, ANA)))
        assertEquals(listOf(7L, 8L, 9L), ids())
        assertEquals(1, conversa(7).naoLidas)
        assertEquals(1, ui.naoLidas)
        assertEquals(listOf("mensagem:7:201:som"), avisos.chamadas)
        // A minha (de outro aparelho meu) e um aviso de grupo entram na lista, mas não somam nem avisam.
        chegou(eventoMensagem(msg(202, 7, BRUNO)))
        chegou(eventoMensagem(avisoDeGrupo(203, 9)))
        assertEquals(202L, conversa(7).ultima?.id)
        assertEquals(203L, conversa(9).ultima?.id)
        assertEquals(listOf(9L, 7L, 8L), ids())
        assertEquals(1, ui.naoLidas)
        assertEquals(listOf("mensagem:7:201:som"), avisos.chamadas)
    }

    @Test
    fun mensagemDuranteAReleitura_contaUmaVez() {
        val nova = msg(101, 7, ANA)
        ligar()
        // A resposta já tem a mensagem como a última, e o evento dela chega entre o pedido e a resposta.
        api.conversas = Ok(listOf(dupla(7, ANA, nova, naoLidas = 1)))
        api.duranteAsConversas = { canal.ultima.ouvinte.chegou(eventoMensagem(nova)) }
        comecar()
        abriu()
        assertEquals(1, ui.naoLidas)
        assertEquals(1, conversa(7).naoLidas)
        // A mensagem de uma conversa que a lista ainda não tinha pede uma releitura a mais.
        assertEquals(2, releituras())
        // Ela não avisou sozinha: o começo a avisa, uma vez.
        assertEquals(listOf("resumo:7:1:silencio"), avisos.chamadas)
        // Na volta de uma queda, a resposta é de antes da mensagem que chega no meio dela: a mensagem não se perde,
        // conta uma vez, avisa uma vez e pede a releitura que confere.
        avisos.chamadas.clear()
        val outra = msg(102, 7, ANA)
        api.respostas += Ok(listOf(dupla(7, ANA, nova, naoLidas = 1)))
        api.conversas = Ok(listOf(dupla(7, ANA, outra, naoLidas = 2)))
        api.duranteAsConversas = { canal.ultima.ouvinte.chegou(eventoMensagem(outra)) }
        fechou(null)
        abriu()
        assertEquals(102L, conversa(7).ultima?.id)
        assertEquals(2, ui.naoLidas)
        assertEquals(4, releituras())
        assertEquals(listOf("mensagem:7:102:som"), avisos.chamadas)
    }

    @Test
    fun releituraQueFalha_mostraAFaixa_eTentaDeNovo() {
        ligar()
        api.conversas = Ok(listOf(dupla(7, ANA, msg(100, 7, ANA), naoLidas = 1)))
        api.respostas += listOf(SemRede, Recusa(500, "servidor"))
        comecar()
        abriu()                                     // sem rede: a faixa, e outro pedido em 1 s
        assertFalse(ui.conectado)
        assertEquals(SituacaoDoChat.ENTRANDO, ui.situacao)
        clock.advance(999)
        assertEquals(1, releituras())
        clock.advance(1)                            // 1 s: o 500, e outro pedido em 2 s
        assertEquals(2, releituras())
        clock.advance(1_999)
        assertEquals(2, releituras())
        clock.advance(1)                            // 2 s: a lista
        assertEquals(3, releituras())
        assertTrue(ui.conectado)
        assertEquals(SituacaoDoChat.PRONTO, ui.situacao)
        assertEquals(listOf(7L), ids())
        // A releitura que falha numa conexão que cai: o pedido marcado não sai, e a próxima abertura relê.
        api.respostas += SemRede
        chegou(eventoMensagem(msg(300, 99, ANA)))
        assertEquals(4, releituras())
        fechou(null)
        clock.advance(HORA)
        assertEquals(4, releituras())
        // O 401 "chave" na releitura é o celular fora do chat.
        api.respostas += Recusa(401, "chave")
        abriu()
        assertEquals(5, releituras())
        assertEquals(SituacaoDoChat.SEM_LIGACAO, ui.situacao)
        assertEquals(1, store.limpezas)
    }

    @Test
    fun lida_zera_eTiraOAviso() {
        pronto(dupla(7, ANA, msg(105, 7, ANA), naoLidas = 3), dupla(8, CARLA, msg(200, 8, CARLA), naoLidas = 1))
        avisos.chamadas.clear()
        chegou(eventoLida(7, 105))
        assertEquals(0, conversa(7).naoLidas)
        assertEquals(1, ui.naoLidas)
        assertEquals(listOf("lida:7"), avisos.chamadas)
        // Lida em outro aparelho até uma mensagem que ainda não chegou aqui: zera também.
        chegou(eventoLida(8, 250))
        assertEquals(0, ui.naoLidas)
        assertEquals(listOf("lida:7", "lida:8"), avisos.chamadas)
        assertEquals(1, releituras())
    }

    @Test
    fun conversaSaiu_tiraDaLista() {
        pronto(dupla(7, ANA, msg(100, 7, ANA)), grupo(9, msg(300, 9, CARLA), naoLidas = 2))
        avisos.chamadas.clear()
        chegou(eventoSaiu(9))
        assertEquals(listOf(7L), ids())
        assertEquals(0, ui.naoLidas)
        // O aviso do grupo sai com ele.
        assertEquals(listOf("lida:9"), avisos.chamadas)
    }

    @Test
    fun computadorNovo_mostraAFaixa_eAvisa() {
        pronto(dupla(7, ANA, msg(100, 7, ANA)))
        chegou(eventoComputadorNovo("Balcão"))
        assertEquals("Balcão", ui.computadorNovo)
        assertEquals(listOf("computadorNovo:Balcão:som"), avisos.chamadas)
        sessao.fecharAvisoDoComputador()
        clock.advance()
        assertNull(ui.computadorNovo)
    }

    @Test
    fun fora_esqueceALigacao() {
        // O evento fora, e o fechamento 4001 que o servidor manda depois dele: uma parada só.
        pronto(dupla(7, ANA, msg(100, 7, ANA), naoLidas = 1))
        chegou(EVENTO_FORA)
        assertTrue(canal.ultima.fechada)
        fechou(FECHOU_FORA)
        conferirQueSaiu(vezes = 1)
        // Ligado de novo (o agora depois de ligar), e então só o 4001.
        ligar()
        sessao.agora()
        clock.advance()
        abriu()
        assertEquals(SituacaoDoChat.PRONTO, ui.situacao)
        fechou(FECHOU_FORA)
        conferirQueSaiu(vezes = 2)
    }

    // A ligação esquecida, a memória e os avisos limpos, e nenhuma tentativa nova numa hora.
    private fun conferirQueSaiu(vezes: Int) {
        assertEquals(vezes, store.limpezas)
        assertNull(store.ligacao)
        assertEquals(SituacaoDoChat.SEM_LIGACAO, ui.situacao)
        assertTrue(ui.conversas.isEmpty())
        assertEquals(0, ui.naoLidas)
        assertNull(ui.eu)
        assertEquals(vezes, avisos.chamadas.count { it == "limpar" })
        assertEquals(vezes, arquivosLimpos)
        assertEquals(vezes, notas.count { it == "chat: fora do chat" })
        val aberturas = canal.aberturas.size
        val pedidos = bilhetes()
        clock.advance(HORA)
        assertEquals(aberturas, canal.aberturas.size)
        assertEquals(pedidos, bilhetes())
    }

    @Test
    fun avisoDaListaChegaAoParametro() {
        pronto(dupla(7, ANA, msg(100, 7, ANA)))
        listaDaEmpresa.clear()   // a conferência da abertura do canal não é a do aviso
        val antiga = canal.ultima
        chegou("""{"tipo":"listaDeContatos","versao":"ab12"}""")
        assertEquals(listOf<String?>("ab12"), listaDaEmpresa)
        // Um evento de uma conexão antiga (o canal caiu e voltou) não entrega.
        fechou(null)
        abriu()
        listaDaEmpresa.clear()
        antiga.ouvinte.chegou("""{"tipo":"listaDeContatos","versao":"cd34"}""")
        clock.advance()
        assertTrue(listaDaEmpresa.isEmpty())
    }

    @Test
    fun canalAbriu_confereALista() {
        ligar()
        api.conversas = Ok(emptyList())
        comecar()
        assertTrue(listaDaEmpresa.isEmpty())
        abriu()
        assertEquals(listOf<String?>(null), listaDaEmpresa)
        // A volta depois de uma queda confere de novo, uma vez.
        fechou(null)
        abriu()
        assertEquals(listOf<String?>(null, null), listaDaEmpresa)
    }

    @Test
    fun queda_tentaDeNovo() {
        pronto(dupla(7, ANA, msg(100, 7, ANA)))
        // As tentativas falham sem rede, com um 5xx e com um 429 que pede menos que a espera da vez.
        api.bilhetes += listOf(SemRede, Recusa(500, "servidor"), Recusa(429, "limite", 1))
        val caiu = clock.nowMillis()
        fechou(null)
        assertFalse(ui.conectado)
        assertEquals(listOf(7L), ids())
        assertEquals(2, bilhetes())                         // logo
        clock.advance(999)
        assertEquals(2, bilhetes())
        clock.advance(1)
        assertEquals(3, bilhetes())                         // 1 s
        clock.advance(1_999)
        assertEquals(3, bilhetes())
        clock.advance(1)
        assertEquals(4, bilhetes())                         // 2 s
        clock.advance(4_999)
        assertEquals(4, bilhetes())
        clock.advance(1)
        assertEquals(5, bilhetes())                         // 5 s: o canal abre
        assertEquals(listOf(0L, 1_000L, 3_000L, 8_000L), api.horasDosBilhetes.drop(1).map { it - caiu })
        assertEquals(2, canal.aberturas.size)
        assertFalse(ui.conectado)
        abriu()
        assertEquals(2, releituras())
        assertTrue(ui.conectado)
        // O canal abriu: a conta das tentativas volta ao começo, e a próxima queda tenta logo.
        fechou(null)
        assertEquals(6, bilhetes())
    }

    @Test
    fun limite_esperaOQueOServidorPede_ateUmMinuto() {
        pronto(dupla(7, ANA, msg(100, 7, ANA)))
        api.bilhetes += listOf(Recusa(429, "limite", 40), Recusa(429, "limite", 600))
        val caiu = clock.nowMillis()
        fechou(null)
        clock.advance(HORA)
        assertEquals(listOf(0L, 40_000L, 100_000L), api.horasDosBilhetes.drop(1).map { it - caiu })
    }

    @Test
    fun semRede_naoTenta_eVoltaComARede() {
        pronto(dupla(7, ANA, msg(100, 7, ANA)))
        sessao.redeMudou(false)
        clock.advance()
        assertFalse(ui.conectado)
        assertTrue(canal.ultima.fechada)
        clock.advance(HORA)
        assertEquals(1, bilhetes())
        assertEquals(1, canal.aberturas.size)
        sessao.redeMudou(true)
        clock.advance()
        assertEquals(2, bilhetes())
        abriu()
        assertTrue(ui.conectado)
        // A rede some no meio das esperas de uma queda: nenhuma tentativa até ela voltar, e então uma na hora.
        api.bilhetes += SemRede
        fechou(null)
        assertEquals(3, bilhetes())
        sessao.redeMudou(false)
        clock.advance(HORA)
        assertEquals(3, bilhetes())
        assertFalse(ui.conectado)
        sessao.redeMudou(true)
        clock.advance()
        assertEquals(4, bilhetes())
        assertEquals(3, canal.aberturas.size)
        // A rede sai com uma tentativa a caminho: a resposta dela não abre o canal.
        abriu()
        rede.segurando = true
        fechou(null)
        sessao.redeMudou(false)
        clock.advance()
        rede.soltar()
        clock.advance(HORA)
        assertEquals(5, bilhetes())
        assertEquals(3, canal.aberturas.size)
        assertFalse(ui.conectado)
    }

    @Test
    fun agora_naEspera_tentaNaHora() {
        pronto(dupla(7, ANA, msg(100, 7, ANA)))
        api.bilhetes += listOf(SemRede, SemRede)
        fechou(null)                // a tentativa logo falha: a próxima em 1 s
        clock.advance(1_000)        // e essa também: a próxima em 2 s
        assertEquals(3, bilhetes())
        sessao.agora()              // o app abriu
        clock.advance()
        assertEquals(4, bilhetes())
    }

    @Test
    fun volta_avisaComSom_oQueChegouNaQueda() {
        pronto(dupla(7, ANA, msg(100, 7, ANA)), dupla(8, CARLA, msg(200, 8, CARLA), naoLidas = 2))
        avisos.chamadas.clear()
        // Na queda, a Ana mandou três mensagens; a Carla, nada.
        api.conversas = Ok(
            listOf(dupla(7, ANA, msg(103, 7, ANA), naoLidas = 3), dupla(8, CARLA, msg(200, 8, CARLA), naoLidas = 2)),
        )
        fechou(null)
        abriu()
        assertEquals(listOf("resumo:7:3:som"), avisos.chamadas)
        // Na volta seguinte, a mensagem que chega pelos eventos durante a releitura já avisa sozinha.
        avisos.chamadas.clear()
        val nova = msg(105, 7, ANA)
        api.conversas = Ok(
            listOf(dupla(7, ANA, nova, naoLidas = 5), dupla(8, CARLA, msg(200, 8, CARLA), naoLidas = 2)),
        )
        api.duranteAsConversas = { canal.ultima.ouvinte.chegou(eventoMensagem(nova)) }
        fechou(null)
        abriu()
        assertEquals(listOf("mensagem:7:105:som"), avisos.chamadas)
        assertEquals(7, ui.naoLidas)
    }

    @Test
    fun comeco_avisaEmSilencio() {
        pronto(
            dupla(7, ANA, msg(100, 7, ANA), naoLidas = 2),
            dupla(8, CARLA, msg(200, 8, CARLA)),
            grupo(9, msg(300, 9, CARLA), naoLidas = 1),
        )
        assertEquals(setOf("resumo:7:2:silencio", "resumo:9:1:silencio"), avisos.chamadas.toSet())
        assertEquals(2, avisos.chamadas.size)
    }

    @Test
    fun naoPerturbe_naoAvisa_masConta() {
        naoPerturbe = true
        pronto(dupla(7, ANA, msg(100, 7, ANA), naoLidas = 1))
        chegou(eventoMensagem(msg(101, 7, ANA)))
        assertEquals(2, ui.naoLidas)
        chegou(eventoComputadorNovo("Balcão"))
        assertEquals("Balcão", ui.computadorNovo)
        api.conversas = Ok(listOf(dupla(7, ANA, msg(103, 7, ANA), naoLidas = 4)))
        fechou(null)
        abriu()
        assertEquals(4, ui.naoLidas)
        assertTrue(avisos.chamadas.toString(), avisos.chamadas.isEmpty())
    }

    @Test
    fun emLigacao_avisaSemSom() {
        pronto(dupla(7, ANA, msg(100, 7, ANA)))
        emLigacao = true
        chegou(eventoMensagem(msg(101, 7, ANA)))
        chegou(eventoComputadorNovo("Balcão"))
        api.conversas = Ok(listOf(dupla(7, ANA, msg(103, 7, ANA), naoLidas = 3)))
        fechou(null)
        abriu()
        assertEquals(
            listOf("mensagem:7:101:silencio", "computadorNovo:Balcão:silencio", "resumo:7:3:silencio"),
            avisos.chamadas,
        )
    }

    @Test
    fun trocaDePessoa_limpaTudoNaHora() {
        pronto(dupla(7, ANA, msg(100, 7, ANA), naoLidas = 1))
        avisos.chamadas.clear()
        val doBruno = canal.ultima
        // Uma releitura do Bruno a caminho (a mensagem de uma conversa que a lista não tem), presa na rede.
        rede.segurando = true
        chegou(eventoMensagem(msg(300, 99, ANA)))
        // O Editar passa a conta para o 2009: a lista some na hora, antes de qualquer resposta da rede.
        contas.conta = CONTA_DO_DIEGO
        sessao.agora()
        clock.advance()
        assertEquals(SituacaoDoChat.ENTRANDO, ui.situacao)
        assertTrue(ui.conversas.isEmpty())
        assertEquals(0, ui.naoLidas)
        assertNull(ui.eu)
        assertEquals(listOf("limpar"), avisos.chamadas)
        assertEquals(1, arquivosLimpos)
        assertTrue(doBruno.fechada)
        // A rede responde: primeiro a releitura atrasada do Bruno, com a lista dele, depois a entrada do Diego.
        api.conversas = Ok(listOf(dupla(7, ANA, msg(100, 7, ANA), naoLidas = 1), dupla(99, ANA, msg(300, 99, ANA))))
        rede.soltar()
        clock.advance()
        assertTrue(ui.conversas.isEmpty())
        assertEquals(listOf("2009:Diego Rocha"), chatApi.entradas)
        assertEquals(DIEGO.id, ui.eu)
        assertEquals(2, canal.aberturas.size)
        // O canal do Diego abre, com a lista dele, e o começo dele avisa em silêncio.
        api.conversas = Ok(listOf(dupla(10, ANA, msg(400, 10, ANA), naoLidas = 1)))
        abriu()
        assertEquals(listOf(10L), ids())
        assertEquals(listOf("limpar", "resumo:10:1:silencio"), avisos.chamadas)
        assertTrue(notas.contains("chat: outra pessoa"))
        // Um aviso atrasado do canal do Bruno não muda nada.
        doBruno.ouvinte.chegou(eventoMensagem(msg(301, 7, ANA)))
        clock.advance()
        assertEquals(listOf(10L), ids())
        assertEquals(listOf("limpar", "resumo:10:1:silencio"), avisos.chamadas)
    }

    @Test
    fun bilhete401_esqueceALigacao() {
        ligar()
        api.bilhetes += Recusa(401, "chave")
        comecar()
        assertEquals(1, store.limpezas)
        assertNull(store.ligacao)
        assertEquals(SituacaoDoChat.SEM_LIGACAO, ui.situacao)
        assertTrue(canal.aberturas.isEmpty())
        clock.advance(HORA)
        assertEquals(1, bilhetes())
        assertEquals(listOf("chat: fora do chat"), notas)
    }

    @Test
    fun bilhete409Pessoa_entraDeNovo() {
        // A ligação diz que o celular já entrou como o Bruno, mas o servidor esqueceu quem está nele.
        ligar(entrou = true)
        api.bilhetes += Recusa(409, "pessoa")
        comecar()
        assertEquals(listOf("2001:Bruno Lima"), chatApi.entradas)
        // O outro bilhete sai na hora.
        assertEquals(listOf(INICIO, INICIO), api.horasDosBilhetes)
        assertEquals(1, canal.aberturas.size)
        assertEquals("bilhete-1", canal.ultima.bilhete)
    }

    @Test
    fun stop_paraTudo() {
        pronto(dupla(7, ANA, msg(100, 7, ANA), naoLidas = 1))
        avisos.chamadas.clear()
        sessao.stop()
        clock.advance()
        assertTrue(canal.ultima.fechada)
        assertEquals(ChatUi(), ui)
        assertEquals(listOf("limpar"), avisos.chamadas)
        assertEquals(1, arquivosLimpos)
        clock.advance(HORA)
        assertEquals(1, bilhetes())
        assertEquals(1, canal.aberturas.size)
        // De novo, com uma queda e a próxima tentativa marcada para daqui a 1 s: o stop a cancela.
        comecar()
        abriu()
        api.bilhetes += SemRede
        fechou(null)
        val pedidos = bilhetes()
        sessao.stop()
        clock.advance(HORA)
        assertEquals(pedidos, bilhetes())
        // Nada mais abre: nem o agora, nem a volta da rede, nem um aviso atrasado do canal.
        sessao.agora()
        sessao.redeMudou(false)
        sessao.redeMudou(true)
        canal.ultima.ouvinte.abriu()
        clock.advance(HORA)
        assertEquals(pedidos, bilhetes())
        assertEquals(ChatUi(), ui)
    }

    @Test
    fun mudarSoONome_naoLimpa() {
        pronto(dupla(7, ANA, msg(100, 7, ANA), naoLidas = 1))
        avisos.chamadas.clear()
        contas.conta = CONTA_DO_BRUNO.copy(nome = "Bruno L.")
        sessao.agora()
        clock.advance()
        assertEquals(listOf(7L), ids())
        assertEquals(1, ui.naoLidas)
        assertEquals(BRUNO.id, ui.eu)
        assertTrue(avisos.chamadas.isEmpty())
        assertEquals(0, arquivosLimpos)
        // O servidor guarda a pessoa pelo ramal: a entrada só atualiza o nome, e o canal fica.
        assertEquals(listOf("2001:Bruno L."), chatApi.entradas)
        assertEquals(1, canal.aberturas.size)
        assertFalse(canal.ultima.fechada)
        assertFalse(notas.contains("chat: outra pessoa"))
    }

    @Test
    fun derrubarParaTeste_seguraATentativa_eAvisaNaVolta() {
        pronto(dupla(7, ANA, msg(100, 7, ANA)))
        sessao.derrubarParaTeste(5_000)
        clock.advance()
        assertTrue(canal.ultima.fechada)
        assertFalse(ui.conectado)
        clock.advance(4_999)
        assertEquals(1, bilhetes())
        api.conversas = Ok(listOf(dupla(7, ANA, msg(101, 7, ANA), naoLidas = 1)))
        clock.advance(1)
        assertEquals(2, bilhetes())
        abriu()
        assertTrue(ui.conectado)
        assertEquals(listOf("resumo:7:1:som"), avisos.chamadas)
    }

    @Test
    fun linhasDoDiagnostico_soOsEstados() {
        pronto(dupla(7, ANA, msg(100, 7, ANA, TEXTO_SECRETO), naoLidas = 1))
        chegou(eventoMensagem(msg(101, 7, ANA, TEXTO_SECRETO)))
        chegou(eventoComputadorNovo("PC da Helena"))
        fechou(4000)                        // outra conexão deste aparelho: o código do servidor
        abriu()
        api.bilhetes += SemRede
        fechou(null)                        // sem código; a tentativa logo falha, e a próxima vem em 1 s
        clock.advance(1_000)
        abriu()
        contas.conta = CONTA_DO_DIEGO       // outra pessoa
        sessao.agora()
        clock.advance()
        abriu()
        chegou(EVENTO_FORA)
        val esperadas = listOf(
            "chat: conectado",
            "chat: caiu (código 4000)",
            "chat: caiu (código 1006)",
            "chat: nova tentativa em 0 s",
            "chat: nova tentativa em 1 s",
            "chat: outra pessoa",
            "chat: fora do chat",
        )
        for (linha in esperadas) assertTrue("falta \"$linha\" em $notas", linha in notas)
        val segredos =
            listOf("Bruno", "Ana", "Diego", "Helena", TEXTO_SECRETO, CHAVE, "STAR-TEST-0001", EMPRESA, "bilhete")
        for (nota in notas) {
            assertTrue(nota, PERMITIDAS.matches(nota))
            for (segredo in segredos) assertFalse(nota, nota.contains(segredo))
        }
    }

    @Test
    fun textoDosObjetos_soIdsETipos() {
        val anexo = AnexoEscolhido("content://docs/Proposta%20ACME.pdf", "Proposta ACME.pdf", "application/pdf", 1234)
        val pendente = Pendente("abc-1", 7, TEXTO_SECRETO, anexo, EstadoDoEnvio.ENVIANDO)
        val aberta = ConversaAberta(7, listOf(msg(100, 7, ANA, TEXTO_SECRETO)), true, false, listOf(pendente))
        val conversas = listOf(dupla(7, ANA, msg(100, 7, ANA, TEXTO_SECRETO)))
        val tela = ChatUi(SituacaoDoChat.PRONTO, true, BRUNO.id, conversas, 0, aberta, "PC da Helena")
        for (texto in listOf(anexo, pendente, aberta, tela).map { it.toString() }) {
            for (segredo in listOf("Proposta", "ACME", "content", "Ana", "Helena", "Bom dia")) {
                assertFalse(texto, texto.contains(segredo))
            }
        }
    }
}

private const val INICIO = 1_796_000_000_000L
private const val HORA = 3_600_000L
private const val CHAVE = "chave-secreta-de-teste"
private const val EMPRESA = "ACME Comércio Ltda"
private const val TEXTO_SECRETO = "Bom dia. Você viu o pedido da ACME?"
private const val EVENTO_FORA = """{"tipo":"fora"}"""
private val BRUNO = Pessoa(12, "2001", "Bruno Lima", false)
private val ANA = Pessoa(13, "2003", "Ana Souza", false)
private val CARLA = Pessoa(14, "2004", "Carla Dias", false)
private val DIEGO = Pessoa(19, "2009", "Diego Rocha", false)
private val PESSOAS = mapOf(BRUNO.ramal to BRUNO.id, DIEGO.ramal to DIEGO.id)
private val CONTA_DO_BRUNO = Account("sip.exemplo.com.br", Transport.UDP, "2001", "senha-de-teste", "Bruno Lima")
private val CONTA_DO_DIEGO = Account("sip.exemplo.com.br", Transport.UDP, "2009", "senha-de-teste", "Diego Rocha")

/** As únicas linhas que a sessão escreve no diagnóstico (só estados). */
private val PERMITIDAS =
    Regex("chat: (conectado|caiu \\(código \\d+\\)|nova tentativa em \\d+ s|fora do chat|outra pessoa)")
