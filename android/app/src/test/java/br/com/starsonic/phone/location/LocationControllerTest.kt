package br.com.starsonic.phone.location

import br.com.starsonic.phone.chat.ChatApi
import br.com.starsonic.phone.chat.ChatLink
import br.com.starsonic.phone.chat.ChatLinker
import br.com.starsonic.phone.chat.Envio
import br.com.starsonic.phone.chat.EstadoDoChat
import br.com.starsonic.phone.chat.Expediente
import br.com.starsonic.phone.chat.Ligacao
import br.com.starsonic.phone.chat.PreferencesChatStore
import br.com.starsonic.phone.chat.Resposta
import br.com.starsonic.phone.chat.Resposta.Ok
import br.com.starsonic.phone.chat.Resposta.Recusa
import br.com.starsonic.phone.chat.Resposta.SemRede
import br.com.starsonic.phone.chat.Turno
import br.com.starsonic.phone.core.Clock
import br.com.starsonic.phone.core.Scheduled
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.data.FakePreferences
import br.com.starsonic.phone.data.FakeSeal
import br.com.starsonic.phone.data.PasswordSeal
import br.com.starsonic.phone.data.PreferencesAccountStore
import br.com.starsonic.phone.engine.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * O controlador da localização com o relógio, o chat, a posição e as permissões falsos: nem o servidor de verdade nem
 * o GPS são chamados. A ligação ao chat ([ChatLinker]) e os stores são os de verdade, sobre as preferências na memória.
 */
class LocationControllerTest {
    private val clock = FakeClock(INICIO)
    private val api = FakeApi()

    // Quanto tempo a cifra leva cada vez que abre a chave ou a senha (o Keystore de verdade leva alguns ms).
    private var demoraDaCifra = 0L
    private val cifra = object : PasswordSeal {
        private val falsa = FakeSeal()

        override fun encrypt(senha: String): String = falsa.encrypt(senha)

        override fun decrypt(text: String): String? {
            clock.passar(demoraDaCifra)
            return falsa.decrypt(text)
        }
    }
    private val chatStore = PreferencesChatStore(FakePreferences(), cifra)
    private val contas = PreferencesAccountStore(FakePreferences(), cifra)
    private val linker = ChatLinker(api, chatStore, contas) { "Pixel de teste" }
    private val source = FakeSource()
    private val access = FakeAccess()
    private val notas = mutableListOf<String>()
    private val controller = LocationController(api, linker, chatStore, source, access, clock) { notas += it }
    private val conta = Account("sip.exemplo.com.br", Transport.UDP, "2001", "senha-de-teste", "Bruno Lima")
    private var passos = 0

    private val ui: LocationUi
        get() = controller.ui.value

    // As tentativas de mandar a posição, na ordem (as que falharam também).
    private val posicoes: List<Envio.Posicao>
        get() = api.envios.filterIsInstance<Envio.Posicao>()

    private fun consultas() = api.chamadas.count { it == "localizacao" }

    // O celular ligado ao chat da ACME com a conta 2001; com [entrou], o aparelho já entrou no chat como ela.
    private fun ligar(entrou: Boolean = true) {
        contas.save(conta)
        chatStore.save(ChatLink(CHAVE, EMPRESA, if (entrou) "2001\nBruno Lima" else null))
    }

    private fun comecar() {
        controller.start()
        clock.advance()
    }

    private fun minutos(n: Int) = clock.advance(n * MINUTO)

    // O celular andando: cada posição fica 100 m ao norte da anterior.
    private fun andando() = Fix(norte(100.0 * ++passos), LON, 8.0, 2_000)

    private fun parado() = Fix(LAT, LON, 8.0, 2_000)

    private fun norte(metros: Double) = LAT + Math.toDegrees(metros / 6_371_000.0)

    // Sem internet: nada chega ao servidor.
    private fun semRede() {
        api.estado = SemRede
        api.aoMandar = SemRede
        api.aoEntrar = SemRede
    }

    @Test
    fun testConsultaAoComecar() {
        ligar(entrou = false)
        controller.consultarAgora()   // antes do start: nada
        clock.advance()
        assertTrue(api.chamadas.isEmpty())
        comecar()
        assertEquals(listOf("entrar:2001", "localizacao"), api.chamadas.take(2))
        assertEquals(EMPRESA, ui.empresa)
        assertEquals(SEG_A_SEX, ui.expediente)
        assertTrue(ui.ligada)
        assertTrue(ui.manda)
        assertFalse(ui.pausada)
    }

    @Test
    fun testLocalizaNoExpediente() {
        ligar()
        source.proxima = ::andando
        comecar()
        assertEquals(1, source.pedidos)
        assertEquals(1, posicoes.size)   // a primeira vai logo
        assertTrue(ui.localizando)
        minutos(5)
        assertEquals(6, source.pedidos)   // uma posição por minuto
        assertEquals(6, posicoes.size)    // andando 100 m por minuto, todas vão
        assertEquals(listOf("localizacao") + List(6) { "posicao" }, api.chamadas)
        assertTrue(notas.contains("localização: ligada no expediente"))
    }

    @Test
    fun testParadoMandaACadaDoisMinutos() {
        ligar()
        source.proxima = ::parado
        comecar()
        minutos(6)
        assertEquals(7, source.pedidos)
        assertEquals(4, posicoes.size)   // 0, 2, 4 e 6 min
        // Abrir o app consulta, e o ritmo das posições segue o mesmo: nada vai a mais.
        controller.consultarAgora()
        clock.advance()
        assertEquals(2, consultas())
        assertEquals(7, source.pedidos)
        assertEquals(4, posicoes.size)
    }

    @Test
    fun testParadoMandaEmDoisMinutosComOGpsLento() {
        ligar()
        source.segurar = true
        comecar()                          // 0 min: o pedido sai
        clock.advance(5_000)
        source.esperando[0](parado())      // a resposta vem 5 s depois, e vai
        clock.advance()
        assertEquals(1, posicoes.size)
        clock.advance(MINUTO - 5_000)      // 1 min
        source.esperando[1](parado())      // na hora; parado há 1 min: não vai
        clock.advance()
        assertEquals(1, posicoes.size)
        clock.advance(MINUTO)              // 2 min
        clock.advance(1_000)
        source.esperando[2](parado())      // 1 s depois: os 2 min contam das voltas, e não das respostas do GPS
        clock.advance()
        assertEquals(2, posicoes.size)
    }

    @Test
    fun testNaoLocalizaSemAMarca() {
        ligar()
        api.estado = Ok(DENTRO.copy(manda = false))
        access.tempoTodo = false   // nem o semLocalizacao vai: falta a marca
        comecar()
        minutos(10)
        assertEquals(0, source.pedidos)
        assertTrue(api.envios.isEmpty())
        assertEquals(listOf("localizacao"), api.chamadas)
        assertEquals(EMPRESA, ui.empresa)
        assertFalse(ui.manda)
        assertFalse(ui.localizando)
        assertTrue(notas.contains("localização: parada (sem a marca)"))
    }

    @Test
    fun testPausaParaOGps() {
        ligar()
        source.proxima = ::andando
        comecar()
        api.aoMandar = Recusa(409, "pausada")
        minutos(1)
        assertTrue(ui.pausada)
        assertFalse(ui.localizando)
        assertEquals(2, source.pedidos)
        clock.advance(HORA - MINUTO - 1)   // até 1 ms antes da consulta da hora
        assertEquals(2, source.pedidos)
        assertEquals(2, posicoes.size)
        assertTrue(notas.contains("localização: parada (pausada)"))
    }

    @Test
    fun testRetomarNaConsultaSeguinte() {
        ligar()
        source.proxima = ::andando
        comecar()
        api.aoMandar = Recusa(409, "pausada")
        minutos(1)
        assertTrue(ui.pausada)
        api.aoMandar = Ok(Unit)
        clock.advance(HORA - MINUTO)   // a consulta da hora diz pausada = false
        assertFalse(ui.pausada)
        assertTrue(ui.localizando)
        assertEquals(3, source.pedidos)
        assertEquals(3, posicoes.size)   // a primeira depois do Retomar vai logo
        assertEquals(listOf("localizacao", "posicao"), api.chamadas.takeLast(2))
    }

    @Test
    fun testParaNoMudaSemResposta() {
        ligar()
        source.proxima = ::andando
        api.estado = Ok(DENTRO.copy(muda = INICIO + 10 * MINUTO + 30_000))
        comecar()
        semRede()
        minutos(10)
        assertTrue(ui.localizando)
        assertEquals(11, source.pedidos)
        clock.advance(30_000)   // o muda: para, mesmo sem resposta do servidor
        assertFalse(ui.localizando)
        minutos(60)
        assertEquals(11, source.pedidos)
        assertTrue(notas.contains("localização: parada (fora do expediente)"))
    }

    @Test
    fun testParaNoMudaMesmoDormindo() {
        ligar()
        source.proxima = ::andando
        api.estado = Ok(DENTRO.copy(muda = INICIO + 10 * MINUTO + 30_000))
        comecar()
        semRede()            // sem rede, nada segura o processador: com a tela apagada, o celular dorme
        minutos(5)
        assertTrue(ui.localizando)
        assertEquals(6, source.pedidos)
        clock.dormir(HORA)   // a hora da parede passa do muda, e o aviso dele, que só conta o tempo acordado, não vem
        minutos(1)           // acordado, a volta seguinte vê que o muda passou: para, sem pedir a posição
        assertEquals(6, source.pedidos)
        assertFalse(ui.localizando)
        assertTrue(notas.contains("localização: parada (fora do expediente)"))
    }

    @Test
    fun testPosicaoQueChegaDepoisDoMudaNaoVai() {
        ligar()
        source.proxima = ::andando
        api.estado = Ok(DENTRO.copy(muda = INICIO + 10 * MINUTO + 30_000))
        comecar()
        minutos(9)                       // 0 a 9 min: as posições vão
        source.segurar = true
        minutos(1)                       // 10 min: o pedido sai, e o GPS demora
        clock.dormir(MINUTO)             // o celular dorme e passa do muda (10 min 30 s) sem o aviso dele
        source.esperando[0](andando())   // a posição chega depois do muda: não vai
        clock.advance()
        assertEquals(10, posicoes.size)
        assertFalse(ui.localizando)
    }

    @Test
    fun testForaDoExpedientePara() {
        ligar()
        source.proxima = ::andando
        comecar()
        api.aoMandar = Recusa(409, "foraDoExpediente")
        minutos(1)   // a recusa para na hora
        assertFalse(ui.localizando)
        assertEquals(2, source.pedidos)
        minutos(30)
        assertEquals(2, source.pedidos)
        assertTrue(notas.contains("localização: parada (fora do expediente)"))
    }

    @Test
    fun testSemRedeMandaSoAMaisNova() {
        ligar()
        val tiradas = (1..5).map { Fix(norte(100.0 * it), LON, 8.0, 1_000L * it) }
        var i = 0
        source.proxima = { tiradas.getOrNull(i++) }   // 5 posições, e depois nenhuma
        api.aoMandar = SemRede
        comecar()     // 0 min: a primeira não vai
        minutos(4)    // 1 a 4 min: cada nova toma o lugar da anterior
        assertEquals(5, posicoes.size)
        assertEquals(tiradas.map { it.lat }, posicoes.map { it.lat })
        api.aoMandar = Ok(Unit)
        minutos(1)    // 5 min: a internet voltou, sem posição nova: a guardada vai, uma vez
        assertEquals(6, posicoes.size)
        assertEquals(tiradas[4].lat, posicoes[5].lat, 0.0)
        // A idade na hora de mandar: a que ela tinha ao chegar mais o minuto que esperou.
        assertEquals(tiradas[4].idadeMs + MINUTO, posicoes[5].idadeMs)
        minutos(5)
        assertEquals(6, posicoes.size)
    }

    @Test
    fun testTrocaDeContaEntraDeNovo() {
        ligar()
        source.proxima = ::andando
        comecar()
        api.chamadas.clear()
        contas.save(conta.copy(ramal = "2003"))
        minutos(1)
        // Antes do envio, entra como a pessoa nova e consulta as marcas dela.
        assertEquals(listOf("entrar:2003", "localizacao", "posicao"), api.chamadas)
        assertEquals("2003\nBruno Lima", chatStore.load()?.entrouComo)
    }

    @Test
    fun testPessoaNovaSemAMarcaNaoManda() {
        ligar()
        source.proxima = ::andando
        comecar()
        api.chamadas.clear()
        contas.save(conta.copy(ramal = "2003"))
        api.estado = Ok(DENTRO.copy(manda = false))
        minutos(1)
        assertEquals(listOf("entrar:2003", "localizacao"), api.chamadas)
        assertFalse(ui.localizando)
        assertFalse(ui.manda)
        minutos(30)
        assertEquals(2, source.pedidos)
        assertEquals(1, posicoes.size)
    }

    @Test
    fun testSemRedeAoEntrarGuardaAPosicao() {
        ligar()
        source.proxima = ::andando
        comecar()
        contas.save(conta.copy(ramal = "2003"))
        api.aoEntrar = SemRede
        minutos(2)    // não deu para entrar como a pessoa nova: nada vai, e a mais nova fica guardada
        assertEquals(1, posicoes.size)
        val maisNova = source.dadas.last()!!
        api.aoEntrar = Ok(Unit)
        source.proxima = { null }
        api.chamadas.clear()
        minutos(1)    // entra, consulta, e a guardada vai
        assertEquals(listOf("entrar:2003", "localizacao", "posicao"), api.chamadas)
        assertEquals(maisNova.lat, posicoes.last().lat, 0.0)
    }

    @Test
    fun testContaQueSaiuParaTudo() {
        ligar()
        source.proxima = ::andando
        comecar()
        assertTrue(ui.localizando)
        contas.clear()
        minutos(1)    // sem conta: para, e a ui perde a empresa
        assertFalse(ui.localizando)
        assertNull(ui.empresa)
        api.chamadas.clear()
        clock.advance(3 * HORA)
        assertTrue(api.chamadas.isEmpty())
        assertEquals(2, source.pedidos)
        assertNotNull(chatStore.load())   // só o técnico tira o celular do chat
    }

    @Test
    fun testTiradoAoEntrarPara() {
        ligar()
        source.proxima = ::andando
        comecar()
        contas.save(conta.copy(ramal = "2003"))
        api.aoEntrar = Recusa(401, "chave")
        minutos(1)    // ao entrar como a pessoa nova, a chave recusada: o celular foi tirado do chat
        assertNull(chatStore.load())
        assertFalse(ui.localizando)
        assertNull(ui.empresa)
        assertTrue(notas.contains("localização: parada (celular tirado do chat)"))
        api.chamadas.clear()
        clock.advance(3 * HORA)
        assertTrue(api.chamadas.isEmpty())
        assertEquals(2, source.pedidos)
    }

    @Test
    fun testCelularTiradoEsqueceALigacao() {
        ligar()
        source.proxima = ::andando
        comecar()
        api.aoMandar = Recusa(401, "chave")
        minutos(1)
        assertNull(chatStore.load())
        assertFalse(ui.localizando)
        assertNull(ui.empresa)
        assertTrue(notas.contains("localização: parada (celular tirado do chat)"))
        api.chamadas.clear()
        clock.advance(3 * HORA)
        assertTrue(api.chamadas.isEmpty())
        assertEquals(2, source.pedidos)
    }

    @Test
    fun testConsultaComAChaveRecusadaEsquece() {
        ligar()
        api.estado = Recusa(401, "chave")
        comecar()
        assertNull(chatStore.load())
        assertNull(ui.empresa)
        assertEquals(0, source.pedidos)
        api.chamadas.clear()
        clock.advance(3 * HORA)
        assertTrue(api.chamadas.isEmpty())
        // Ligado de novo (a tela do Chat da empresa chama o consultarAgora): volta a valer.
        ligar()
        api.estado = Ok(DENTRO)
        controller.consultarAgora()
        clock.advance()
        assertEquals(EMPRESA, ui.empresa)
        assertTrue(ui.localizando)
    }

    @Test
    fun testSemPermissaoMandaSemLocalizacao() {
        ligar()
        source.proxima = ::parado
        access.tempoTodo = false
        comecar()
        minutos(10)
        assertEquals(0, source.pedidos)
        assertTrue(posicoes.isEmpty())
        assertEquals(6, api.envios.count { it == Envio.SemLocalizacao })   // 0, 2, 4, 6, 8 e 10 min
        assertTrue(ui.faltaTempoTodo)
        assertFalse(ui.faltaPrecisa)
        assertFalse(ui.desligadaNoCelular)
        assertFalse(ui.localizando)
        assertTrue(notas.contains("localização: parada (sem permissão)"))
        // A permissão voltou: a posição vai logo.
        access.tempoTodo = true
        minutos(1)
        assertEquals(1, source.pedidos)
        assertEquals(1, posicoes.size)
        assertTrue(ui.localizando)
        // A localização do celular desligada: o semLocalizacao vai logo, e o GPS sai.
        access.ligada = false
        minutos(1)
        assertTrue(ui.desligadaNoCelular)
        assertFalse(ui.localizando)
        assertEquals(1, source.pedidos)
        assertEquals(7, api.envios.count { it == Envio.SemLocalizacao })
    }

    @Test
    fun testSemLocalizacaoACadaDoisMinutosComOKeystoreLento() {
        ligar()
        access.tempoTodo = false
        demoraDaCifra = 2   // antes de cada envio, a conta e a chave abrem três vezes: 6 ms
        comecar()
        clock.advance(10 * MINUTO + 1_000)
        // 0, 2, 4, 6, 8 e 10 min: os 2 min contam das voltas, e não da hora em que o Keystore respondeu.
        assertEquals(6, api.envios.count { it == Envio.SemLocalizacao })
    }

    @Test
    fun testDiagnosticoSemPosicao() {
        ligar()
        source.proxima = { Fix(-23.561729, -46.655981, 12.75, 1_000) }
        comecar()
        minutos(4)                                          // mandadas em 0, 2 e 4 min
        api.aoMandar = Recusa(503, "segredo-do-servidor")
        minutos(2)                                          // 6 min: a recusa que espera
        api.aoMandar = Recusa(409, "pausada")
        minutos(1)                                          // 7 min: a pausa
        val mandada = Regex("localização: posição mandada às \\d{2}:\\d{2}:\\d{2}")
        assertEquals(3, notas.count { mandada.matches(it) })
        assertTrue(notas.contains("localização: ligada no expediente"))
        assertTrue(notas.contains("localização: parada (pausada)"))
        val proibidos = listOf("23.5", "23,5", "46.6", "46,6", "561729", "655981", "12.75", "12,75", CHAVE, "segredo")
        for (nota in notas) {
            assertTrue(nota, PERMITIDAS.matches(nota))
            for (proibido in proibidos) assertFalse("$nota tem $proibido", nota.contains(proibido))
        }
    }

    @Test
    fun testPessoaEntraDeNovo() {
        ligar()
        source.proxima = ::andando
        comecar()
        api.aoMandar = Recusa(409, "pessoa")
        api.chamadas.clear()
        minutos(1)    // o servidor não sabe quem está no celular: entra de novo na hora
        assertEquals(listOf("posicao", "entrar:2001"), api.chamadas)
        val guardada = source.dadas.last()!!
        api.aoMandar = Ok(Unit)
        source.proxima = { null }
        api.chamadas.clear()
        minutos(1)    // a guardada vai na volta seguinte
        assertEquals(listOf("posicao"), api.chamadas)
        assertEquals(guardada.lat, posicoes.last().lat, 0.0)
        assertEquals("2001\nBruno Lima", chatStore.load()?.entrouComo)
    }

    @Test
    fun testConsultaSemRespostaTentaDeNovo() {
        ligar()
        api.estado = SemRede
        comecar()
        assertEquals(1, consultas())
        assertEquals(0, source.pedidos)
        assertEquals(EMPRESA, ui.empresa)   // ligado ao chat, mesmo sem resposta
        minutos(1)
        assertEquals(2, consultas())
        api.estado = Recusa(503, "")   // uma recusa que espera vale como sem resposta
        minutos(1)
        assertEquals(3, consultas())
        api.estado = Ok(DENTRO)
        minutos(1)
        assertEquals(4, consultas())
        assertTrue(ui.localizando)
        minutos(59)   // respondida: a próxima é a da hora
        assertEquals(4, consultas())
        // A da hora sem resposta: o estado respondido vale até o muda, e ela é tentada de novo a cada minuto.
        api.estado = SemRede
        minutos(1)
        assertEquals(5, consultas())
        assertTrue(ui.localizando)
        val pedidos = source.pedidos
        minutos(1)
        assertEquals(6, consultas())
        assertEquals(pedidos + 1, source.pedidos)
    }

    @Test
    fun testParadaJogaForaAPosicaoNaoMandada() {
        ligar()
        source.proxima = ::andando
        api.aoMandar = SemRede
        comecar()
        minutos(2)    // a mais nova fica guardada
        api.estado = Ok(DENTRO.copy(pausada = true))
        controller.consultarAgora()
        clock.advance()   // a pausa: o GPS para, e a guardada sai
        assertFalse(ui.localizando)
        val antes = posicoes.size
        api.aoMandar = Ok(Unit)
        api.estado = Ok(DENTRO)
        source.proxima = { null }
        controller.consultarAgora()
        clock.advance()   // o Retomar, sem posição nova: a de antes da pausa não vai
        assertTrue(ui.localizando)
        assertEquals(antes, posicoes.size)
        source.proxima = ::andando
        minutos(1)    // só as tiradas depois do Retomar vão
        assertEquals(antes + 1, posicoes.size)
        assertEquals(source.dadas.last()!!.lat, posicoes.last().lat, 0.0)
    }

    @Test
    fun testStopJogaForaAPosicao() {
        ligar()
        source.proxima = ::andando
        api.aoMandar = SemRede
        comecar()     // a primeira não vai e fica guardada
        source.segurar = true
        minutos(1)    // um pedido a caminho
        controller.stop()
        clock.advance()
        assertFalse(ui.localizando)
        api.aoMandar = Ok(Unit)
        controller.start()
        clock.advance()
        assertEquals(3, source.pedidos)
        source.esperando[0](andando())   // a resposta de antes do stop: não vale
        clock.advance()
        source.esperando[1](null)        // sem posição nova: a guardada de antes do stop não vai
        clock.advance()
        assertEquals(1, posicoes.size)
        source.segurar = false
        minutos(1)
        assertEquals(2, posicoes.size)
        assertEquals(source.dadas.last()!!.lat, posicoes.last().lat, 0.0)
    }

    @Test
    fun testPosicaoVelhaDemaisNaoVai() {
        ligar()
        var primeira = true
        source.proxima = {
            if (primeira) Fix(LAT, LON, 8.0, 3_000).also { primeira = false } else null
        }
        api.aoMandar = SemRede
        comecar()
        minutos(9)    // a guardada vai de novo a cada minuto, um minuto mais velha
        assertEquals((0..9).map { 3_000 + it * MINUTO }, posicoes.map { it.idadeMs })
        api.aoMandar = Ok(Unit)
        minutos(1)    // 10 min: teria 603 s ao ir; sai sem ir
        assertEquals(10, posicoes.size)
        minutos(5)
        assertEquals(10, posicoes.size)
        // Uma que já chega mais velha que o limite vale como nenhuma; a do limite vai.
        source.proxima = { Fix(LAT, LON, 8.0, Envios.POSICAO_MAIS_VELHA + 1) }
        minutos(1)
        assertEquals(10, posicoes.size)
        source.proxima = { Fix(LAT, LON, 8.0, Envios.POSICAO_MAIS_VELHA) }
        minutos(1)
        assertEquals(11, posicoes.size)
        assertEquals(Envios.POSICAO_MAIS_VELHA, posicoes.last().idadeMs)
    }

    @Test
    fun testSoNumerosFinitos() {
        ligar()
        val ruins = listOf(
            Fix(Double.NaN, LON, 8.0, 1_000),
            Fix(LAT, Double.POSITIVE_INFINITY, 8.0, 1_000),
            Fix(LAT, LON, Double.NaN, 1_000),
            Fix(Double.NEGATIVE_INFINITY, LON, 8.0, 1_000),
        )
        var i = 0
        source.proxima = { ruins.getOrNull(i++) ?: parado() }
        comecar()
        minutos(3)    // as quatro com um número que não é finito: nenhuma vai
        assertTrue(posicoes.isEmpty())
        minutos(1)
        assertEquals(1, posicoes.size)
        // A que não é finita vale como nenhuma posição: a guardada vai no lugar dela.
        api.aoMandar = SemRede
        source.proxima = ::andando
        minutos(1)
        api.aoMandar = Ok(Unit)
        source.proxima = { Fix(Double.NaN, Double.NaN, Double.NaN, 1_000) }
        minutos(1)
        assertEquals(3, posicoes.size)
        assertEquals(posicoes[1].lat, posicoes[2].lat, 0.0)
        assertTrue(posicoes.all { it.lat.isFinite() && it.lon.isFinite() && it.precisao.isFinite() })
    }

    @Test
    fun testMudaQueJaPassouConsultaDeNovoLogo() {
        ligar()
        // O relógio do celular à frente do do servidor: a resposta traz um muda que, para o celular, já passou.
        api.estado = Ok(DENTRO.copy(dentro = false, muda = INICIO - 10_000))
        comecar()
        assertEquals(1, consultas())
        assertFalse(ui.localizando)
        api.estado = Ok(DENTRO)
        minutos(1)    // de novo daqui a um minuto, e não daqui a uma hora
        assertEquals(2, consultas())
        assertTrue(ui.localizando)
    }
}

private const val MINUTO = 60_000L
private const val HORA = 3_600_000L
private const val INICIO = 1_796_000_000_000L
private const val CHAVE = "chave-secreta-de-teste"
private const val EMPRESA = "ACME Comércio Ltda"
private const val LAT = -23.5505
private const val LON = -46.6333
private val SEG_A_SEX = Expediente("America/Sao_Paulo", listOf(null) + List(5) { Turno("08:00", "18:00") } + null)

/** No expediente, com a marca e sem pausa; o expediente acaba daqui a 8 h. */
private val DENTRO = EstadoDoChat(
    ligada = true, expediente = SEG_A_SEX, dentro = true, muda = INICIO + 8 * HORA, manda = true, pausada = false,
)

/** As únicas linhas que o controlador escreve no diagnóstico. */
private val PERMITIDAS = Regex(
    "localização: (ligada no expediente|posição mandada às \\d{2}:\\d{2}:\\d{2}|parada \\((fora do expediente|" +
        "pausada|sem a marca|desligada na empresa|celular tirado do chat|sem permissão)\\))",
)

/** O relógio falso: só anda com [advance], e cada aviso roda na hora dele, na ordem (os marcados no caminho também). */
private class FakeClock(private var now: Long) : Clock {
    private class Task(var at: Long, val order: Long, val action: () -> Unit)

    private val tasks = mutableListOf<Task>()
    private var count = 0L

    override fun nowMillis() = now

    override fun schedule(delayMillis: Long, action: () -> Unit): Scheduled {
        val task = Task(now + delayMillis, count++, action)
        tasks += task
        return Scheduled { tasks.remove(task) }
    }

    /**
     * O celular dorme [millis] ms: a hora da parede anda, e cada aviso marcado atrasa o mesmo tanto (o DeviceClock só
     * conta o tempo acordado).
     */
    fun dormir(millis: Long) {
        now += millis
        for (task in tasks) task.at += millis
    }

    /** O tempo de um trabalho no meio de um aviso (o Keystore, por exemplo): a hora anda, e nenhum aviso roda. */
    fun passar(millis: Long) {
        now += millis
    }

    fun advance(millis: Long = 0) {
        val until = now + millis
        while (true) {
            val due = tasks.filter { it.at <= until }.minWithOrNull(compareBy<Task>({ it.at }, { it.order })) ?: break
            tasks.remove(due)
            now = maxOf(now, due.at)
            due.action()
        }
        now = until
    }
}

/** O chat falso: anota cada chamada e cada envio, e responde o que o teste pôs. */
private class FakeApi : ChatApi {
    val chamadas = mutableListOf<String>()
    val envios = mutableListOf<Envio>()
    var estado: Resposta<EstadoDoChat> = Ok(DENTRO)
    var aoMandar: Resposta<Unit> = Ok(Unit)
    var aoEntrar: Resposta<Unit> = Ok(Unit)

    override fun ligar(codigo: String, aparelho: String): Resposta<Ligacao> = error("não usado")

    override fun entrar(chave: String, ramal: String, nome: String): Resposta<Unit> {
        chamadas += "entrar:$ramal"
        return aoEntrar
    }

    override fun localizacao(chave: String): Resposta<EstadoDoChat> {
        chamadas += "localizacao"
        return estado
    }

    override fun mandar(chave: String, envio: Envio): Resposta<Unit> {
        chamadas += if (envio is Envio.Posicao) "posicao" else "semLocalizacao"
        envios += envio
        return aoMandar
    }
}

/** A posição falsa: conta os pedidos e responde na hora com [proxima], ou segura a resposta ([segurar]). */
private class FakeSource : PositionSource {
    var pedidos = 0
    var proxima: () -> Fix? = { null }
    var segurar = false
    val esperando = mutableListOf<(Fix?) -> Unit>()

    /** O que cada pedido respondido na hora devolveu. */
    val dadas = mutableListOf<Fix?>()

    override fun current(done: (Fix?) -> Unit) {
        pedidos++
        if (segurar) {
            esperando += done
            return
        }
        val fix = proxima()
        dadas += fix
        done(fix)
    }
}

/** As permissões e a localização do celular, à mão. */
private class FakeAccess : LocationAccess {
    var precisa = true
    var tempoTodo = true
    var ligada = true

    override fun precisa() = precisa

    override fun tempoTodo() = tempoTodo

    override fun ligadaNoCelular() = ligada
}
