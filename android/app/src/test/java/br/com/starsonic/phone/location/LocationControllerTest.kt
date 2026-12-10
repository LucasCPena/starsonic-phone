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
import br.com.starsonic.phone.core.FakeClock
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
        chatStore.save(ChatLink(CHAVE, EMPRESA, if (entrou) "2001\nBruno Lima" else null, if (entrou) 12L else null))
    }

    private fun comecar() {
        controller.start()
        clock.advance()
    }

    private fun minutos(n: Int) = clock.advance(n * MINUTO)

    // O celular andando: cada posição fica 100 m ao norte da anterior. As duas são tiradas na hora do pedido (a idade
    // 0), como a do GPS que liga para o pedido: uma posição tirada antes de o ciclo começar não vai (E3, E37).
    private fun andando() = Fix(norte(100.0 * ++passos), LON, 8.0, 0)

    private fun parado() = Fix(LAT, LON, 8.0, 0)

    private fun norte(metros: Double) = LAT + Math.toDegrees(metros / 6_371_000.0)

    // Sem internet: nada chega ao servidor.
    private fun semRede() {
        api.estado = SemRede
        api.aoMandar = SemRede
        api.aoEntrar = SemRede
    }

    // O que as telas decidiriam agora, como a MainActivity, com a ui do controlador e a marca lida para a conta de
    // agora: a explicação abre antes das Permissões, e a seção "Para a localização" delas (com os avisos da faixa)
    // aparece.
    private fun abreAExplicacao(): Boolean = explicaAntes(mandaAPosicao(ui), marcaLida())

    private fun mostraASecao(): Boolean = localizacaoLiberada(mandaAPosicao(ui), marcaLida() == true)

    private fun marcaLida() = vistaSeJaEntrou(chatStore.explicacaoVista(), chatStore.entrouComo(), contas.load()?.ramal)

    // A pessoa de antes (o 2001) localiza e já viu a explicação.
    private fun pessoaDeAntesLocalizando() {
        ligar()
        chatStore.marcarExplicacaoVista()
        source.proxima = ::andando
        comecar()
        assertTrue(mandaAPosicao(ui))
        assertFalse(abreAExplicacao())
    }

    // O Editar grava a conta do 2003, a "Ana Prado".
    private fun editarParaOutroRamal() = contas.save(conta.copy(ramal = "2003", nome = "Ana Prado"))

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
        // O expediente acabou no servidor: a recusa e a consulta dizem o mesmo.
        api.aoMandar = Recusa(409, "foraDoExpediente")
        api.estado = Ok(DENTRO.copy(dentro = false, muda = INICIO + 16 * HORA))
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
        val tiradas = (1..5).map { Fix(norte(100.0 * it), LON, 8.0, 1_000L * (it - 1)) }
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
        api.aoEntrar = Ok(12L)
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
        source.proxima = { Fix(-23.561729, -46.655981, 12.75, 0) }
        comecar()
        minutos(4)                                          // mandadas em 0, 2 e 4 min
        api.aoMandar = Recusa(503, "segredo-do-servidor")
        minutos(2)                                          // 6 min: a recusa que espera
        api.aoMandar = Recusa(409, "pausada")
        minutos(1)                                          // 7 min: a pausa
        controller.stop()
        clock.advance()
        val mandada = Regex("localização: posição mandada às \\d{2}:\\d{2}:\\d{2}")
        // Só a primeira: as de 2 e 4 min vêm antes de passarem 10 min dela (E34).
        assertEquals(1, notas.count { mandada.matches(it) })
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
        // A posição vem no segundo pedido (o de 1 min), tirada 3 s antes dele; depois, nenhuma.
        var vez = 0
        source.proxima = { if (++vez == 2) Fix(LAT, LON, 8.0, 3_000) else null }
        api.aoMandar = SemRede
        comecar()
        minutos(10)   // 1 a 10 min: a guardada vai de novo a cada minuto, um minuto mais velha
        assertEquals((0..9).map { 3_000 + it * MINUTO }, posicoes.map { it.idadeMs })
        api.aoMandar = Ok(Unit)
        minutos(1)    // 11 min: teria 603 s ao ir; sai sem ir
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

    @Test
    fun testPosicaoDeAntesDoCicloNaoVai() {
        ligar()
        // O Android responde na hora com uma posição que ele já tinha, tirada 5 s antes de o celular começar a
        // localizar (antes do expediente); depois, as tiradas na hora do pedido.
        var vez = 0
        source.proxima = { if (++vez == 1) Fix(LAT, LON, 8.0, 5_000) else parado() }
        comecar()
        assertEquals(1, source.pedidos)
        assertTrue(posicoes.isEmpty())
        minutos(1)    // a seguinte, tirada depois do começo, vai
        assertEquals(1, posicoes.size)
        assertEquals(0L, posicoes.single().idadeMs)
    }

    @Test
    fun testRelogioQueVoltouNaoParaAsPosicoes() {
        ligar()
        source.proxima = ::andando
        comecar()
        minutos(2)
        assertEquals(3, posicoes.size)
        // O celular acerta o relógio, que estava 2 h adiantado: a hora da parede fica antes do começo do ciclo. O tempo
        // desde o começo é desconhecido (como no deveMandar), e as posições continuam a ir.
        clock.voltar(2 * HORA)
        minutos(3)
        assertEquals(6, posicoes.size)
    }

    @Test
    fun testPosicaoDaPausaNaoVaiDepoisDoRetomar() {
        ligar()
        source.proxima = ::andando
        comecar()
        api.aoMandar = Recusa(409, "pausada")
        minutos(1)    // a pausa
        assertFalse(ui.localizando)
        api.aoMandar = Ok(Unit)
        val antes = posicoes.size
        // O Retomar chega na consulta da hora, e o Android responde com uma posição de 5 min atrás, tirada na pausa.
        source.proxima = { Fix(norte(1_000.0), LON, 8.0, 5 * MINUTO) }
        clock.advance(HORA - MINUTO)
        assertTrue(ui.localizando)
        assertEquals(antes, posicoes.size)
        source.proxima = ::andando
        minutos(1)    // a seguinte, tirada depois do Retomar, vai
        assertEquals(antes + 1, posicoes.size)
    }

    @Test
    fun testForaDoExpedienteAntesDoMudaConsultaEmUmMinuto() {
        ligar()
        source.proxima = ::andando
        comecar()     // a consulta: no expediente, até daqui a 8 h
        // A recusa diz que a posição é de fora do expediente, e o muda da consulta ainda não chegou: o servidor e o
        // celular discordam (uma posição de antes do começo, os relógios). Uma hora parado custaria caro.
        api.aoMandar = Recusa(409, "foraDoExpediente")
        minutos(1)
        assertFalse(ui.localizando)
        assertEquals(1, consultas())
        api.aoMandar = Ok(Unit)
        minutos(1)    // a consulta vem um período depois, e não na da hora
        assertEquals(2, consultas())
        assertTrue(ui.localizando)
    }

    @Test
    fun testMudaQuePassouDormindoConsultaEmUmMinuto() {
        ligar()
        source.proxima = ::andando
        api.estado = Ok(DENTRO.copy(muda = INICIO + 10 * MINUTO + 30_000))
        comecar()
        minutos(5)
        // O celular dorme e passa do muda: o aviso dele e a consulta marcada para logo depois dele atrasam uma hora.
        clock.dormir(HORA)
        api.estado = Ok(DENTRO.copy(dentro = false, muda = INICIO + 24 * HORA))
        minutos(1)    // a volta vê que a hora da parede passou do muda, e para
        assertFalse(ui.localizando)
        val antes = consultas()
        minutos(1)    // a consulta vem um período depois, e não no aviso atrasado
        assertEquals(antes + 1, consultas())
        assertFalse(ui.localizando)
    }

    @Test
    fun testEditarQueNaoEntraDesligaOGps() {
        ligar()
        source.proxima = ::andando
        comecar()
        assertTrue(ui.localizando)
        assertTrue(ui.manda)
        // O Editar grava a conta 2003 e consulta, e a entrada no chat como ela falha: o estado e as marcas eram os da
        // pessoa de antes.
        contas.save(conta.copy(ramal = "2003"))
        api.aoEntrar = SemRede
        controller.consultarAgora()
        clock.advance()
        val pedidos = source.pedidos
        assertFalse(ui.localizando)
        assertFalse(ui.manda)
        assertEquals(EMPRESA, ui.empresa)   // continua ligado ao chat
        minutos(10)                         // a entrada é tentada de novo a cada minuto, sem o GPS
        assertEquals(pedidos, source.pedidos)
        assertFalse(ui.localizando)
        assertEquals(1, posicoes.size)
        // A entrada dá certo: a consulta diz as marcas da pessoa nova, e ela localiza.
        api.aoEntrar = Ok(12L)
        minutos(1)
        assertTrue(ui.localizando)
        assertEquals("2003\nBruno Lima", chatStore.load()?.entrouComo)
    }

    @Test
    fun testEditarQueNaoEntraTiraAsMarcasDaPessoaDeAntes() {
        ligar()
        api.estado = Ok(DENTRO.copy(pausada = true))
        comecar()
        assertTrue(ui.manda)
        assertTrue(ui.pausada)
        contas.save(conta.copy(ramal = "2003"))
        api.aoEntrar = SemRede
        controller.consultarAgora()
        clock.advance()
        assertFalse(ui.manda)
        assertFalse(ui.pausada)
    }

    @Test
    fun testEditarParaOutroRamalNadaDaLocalizacaoAntesDeEntrar() {
        pessoaDeAntesLocalizando()
        editarParaOutroRamal()
        // A consulta do Editar entra no chat como o 2003, e a entrada demora (a rede lenta): no meio dela, a tela
        // principal e o Permissões e bateria decidem com a ui e a marca de agora.
        var naEntrada: LocationUi? = null
        var abriaNaEntrada: Boolean? = null
        var secaoNaEntrada: Boolean? = null
        api.duranteAEntrada = {
            naEntrada = ui
            abriaNaEntrada = abreAExplicacao()
            secaoNaEntrada = mostraASecao()
        }
        controller.consultarAgora()
        clock.advance()
        // Antes da entrada, as marcas da pessoa de antes já saíram: nada da localização aparece pela nova (spec 5.2,
        // ponto 5), e nenhum "Continuar" fica antes da entrada, que tiraria a marca dele.
        assertFalse(naEntrada!!.manda)
        assertEquals(false, abriaNaEntrada)
        assertEquals(false, secaoNaEntrada)
        // Depois da entrada, a resposta da pessoa nova decide: ela localiza, e a explicação abre para ela (a marca era
        // da pessoa de antes). A seção espera o Continuar.
        assertEquals("2003\nAna Prado", chatStore.entrouComo())
        assertTrue(mandaAPosicao(ui))
        assertTrue(abreAExplicacao())
        assertFalse(mostraASecao())
    }

    @Test
    fun testEditarParaOutroRamalSemAMarcaNadaDaLocalizacao() {
        pessoaDeAntesLocalizando()
        editarParaOutroRamal()
        api.estado = Ok(DENTRO.copy(manda = false))   // a empresa não marcou o 2003
        var naEntrada: Boolean? = null
        api.duranteAEntrada = { naEntrada = abreAExplicacao() || mostraASecao() }
        controller.consultarAgora()
        clock.advance()
        assertEquals(false, naEntrada)
        // A resposta da pessoa nova: ela não localiza, e nada da localização aparece, nem depois.
        assertFalse(mandaAPosicao(ui))
        assertFalse(abreAExplicacao())
        assertFalse(mostraASecao())
        minutos(5)
        assertFalse(ui.localizando)
        assertEquals(1, posicoes.size)   // só a da pessoa de antes, antes do Editar
    }

    @Test
    fun testEditarNoMeioDeUmEnvioNadaDaLocalizacaoAntesDeEntrar() {
        pessoaDeAntesLocalizando()
        // O Editar acaba enquanto a thread da localização espera a resposta de um envio da pessoa de antes (a rede
        // lenta): a consulta dele só roda depois, e a ui ainda tem as marcas de antes. Nesse meio-tempo, a tela
        // principal e o Permissões e bateria decidem com a marca lida para a conta nova.
        var mandavaNoEnvio: Boolean? = null
        var abriaNoEnvio: Boolean? = null
        var secaoNoEnvio: Boolean? = null
        api.duranteOEnvio = {
            api.duranteOEnvio = {}
            editarParaOutroRamal()
            controller.consultarAgora()
            mandavaNoEnvio = mandaAPosicao(ui)
            abriaNoEnvio = abreAExplicacao()
            secaoNoEnvio = mostraASecao()
        }
        minutos(1)
        assertEquals(true, mandavaNoEnvio)   // a ui ainda era a da pessoa de antes
        assertEquals(false, abriaNoEnvio)
        assertEquals(false, secaoNoEnvio)
        // Depois do envio, a consulta entra como o 2003, e a resposta dele decide: ele localiza, e a explicação abre.
        assertEquals("2003\nAna Prado", chatStore.entrouComo())
        assertTrue(abreAExplicacao())
    }

    @Test
    fun testStopLimpaAUiMenosOQueFaltaNoCelular() {
        ligar()
        api.estado = Ok(DENTRO.copy(pausada = true))
        access.tempoTodo = false
        comecar()
        assertEquals(EMPRESA, ui.empresa)
        assertTrue(ui.pausada)
        controller.stop()
        clock.advance()
        // Sem a empresa, o expediente e as marcas da pessoa de antes: depois do Sair, outra pessoa pode entrar.
        assertEquals(LocationUi(faltaTempoTodo = true), ui)
    }

    @Test
    fun testEmpresaNaTelaAntesDeEntrar() {
        ligar(entrou = false)
        var naEntrada: String? = null
        api.duranteAEntrada = { naEntrada = ui.empresa }
        comecar()
        // Durante uma entrada lenta, o celular ligado já aparece ligado (e o Chat da empresa não pede o código).
        assertEquals(EMPRESA, naEntrada)
    }

    @Test
    fun testDiagnosticoDizPorQueParou() {
        ligar()
        source.proxima = ::parado
        access.ligada = false
        comecar()
        minutos(3)
        // A localização do próprio celular desligada não é a falta de permissão.
        assertEquals(1, notas.count { it == "localização: parada (localização desligada no celular)" })
        assertFalse(notas.contains("localização: parada (sem permissão)"))
        access.ligada = true
        access.tempoTodo = false
        minutos(1)
        assertEquals("localização: parada (sem permissão)", notas.last())
        access.tempoTodo = true
        minutos(1)
        assertTrue(notas.contains("localização: ligada no expediente"))
        // Sem conta: fora do chat, uma vez só, também com as consultas de depois.
        contas.clear()
        minutos(1)
        controller.consultarAgora()
        clock.advance()
        assertEquals(1, notas.count { it == "localização: parada (fora do chat)" })
        assertEquals("localização: parada (fora do chat)", notas.last())
        // O serviço parou: a última linha diz isso, uma vez.
        controller.stop()
        clock.advance()
        controller.stop()
        clock.advance()
        assertEquals(1, notas.count { it == "localização: parada (serviço parado)" })
        assertEquals("localização: parada (serviço parado)", notas.last())
        for (nota in notas) assertTrue(nota, PERMITIDAS.matches(nota))
    }

    @Test
    fun testHoraDaPosicaoMandadaACadaDezMinutos() {
        ligar()
        source.proxima = ::andando
        comecar()
        minutos(25)   // andando, uma posição mandada por minuto
        assertEquals(26, posicoes.size)
        val mandada = Regex("localização: posição mandada às \\d{2}:\\d{2}:\\d{2}")
        // A primeira depois de começar a localizar e, depois, no máximo uma a cada 10 min: a de 0, 10 e 20 min.
        assertEquals(3, notas.count { mandada.matches(it) })
        // A pausa e o Retomar (ao abrir o app): a primeira depois da volta vai ao diagnóstico, antes dos 10 min.
        api.aoMandar = Recusa(409, "pausada")
        minutos(1)
        api.aoMandar = Ok(Unit)
        controller.consultarAgora()
        clock.advance()
        assertEquals(4, notas.count { mandada.matches(it) })
    }

    // Localiza com um pedido ao GPS a caminho, que ainda não respondeu (o GPS demora).
    private fun comPedidoACaminho() {
        ligar()
        source.segurar = true
        comecar()
        assertEquals(1, source.pedidos)
        assertTrue(ui.localizando)
        assertEquals(0, source.cancelados)
    }

    @Test
    fun testPausaDesligaOGpsNaHora() {
        comPedidoACaminho()
        api.estado = Ok(DENTRO.copy(pausada = true))
        controller.consultarAgora()   // a pausa, na consulta
        clock.advance()
        assertEquals(1, source.cancelados)
    }

    @Test
    fun testFimDoExpedienteDesligaOGpsNaHora() {
        api.estado = Ok(DENTRO.copy(muda = INICIO + 20_000))
        comPedidoACaminho()
        clock.advance(20_000)         // o muda, com o GPS ainda sem resposta
        assertFalse(ui.localizando)
        assertEquals(1, source.cancelados)
    }

    @Test
    fun testStopDesligaOGpsNaHora() {
        comPedidoACaminho()
        controller.stop()
        clock.advance()
        assertEquals(1, source.cancelados)
    }

    @Test
    fun testPermissaoQueSaiDesligaOGpsNaHora() {
        comPedidoACaminho()
        access.tempoTodo = false
        minutos(1)                    // a volta sem a permissão: o GPS sai, e o pedido sem resposta com ele
        assertEquals(1, source.pedidos)
        assertEquals(1, source.cancelados)
    }

    @Test
    fun testIdadeContaDaHoraEmQueAPosicaoChegou() {
        ligar()
        source.segurar = true
        comecar()                                         // 0 s: o pedido sai
        clock.advance(5_000)
        source.esperando[0](Fix(LAT, LON, 8.0, 1_000))    // 5 s: a posição chega, tirada 1 s antes
        clock.passar(30_000)                              // a thread do relógio presa num pedido ao chat por 30 s
        clock.advance()                                   // só agora ela pula para a thread do relógio, e vai
        assertEquals(1_000L + 30_000, posicoes.single().idadeMs)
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
        "pausada|sem a marca|desligada na empresa|celular tirado do chat|sem permissão|" +
        "localização desligada no celular|fora do chat|serviço parado)\\))",
)

/** O chat falso: anota cada chamada e cada envio, e responde o que o teste pôs. */
private class FakeApi : ChatApi {
    val chamadas = mutableListOf<String>()
    val envios = mutableListOf<Envio>()
    var estado: Resposta<EstadoDoChat> = Ok(DENTRO)
    var aoMandar: Resposta<Unit> = Ok(Unit)
    var aoEntrar: Resposta<Long> = Ok(12L)

    /** Roda no meio da entrada no chat (o servidor que demora a responder). */
    var duranteAEntrada: () -> Unit = {}

    /** Roda no meio de cada envio (o servidor que demora a responder). */
    var duranteOEnvio: () -> Unit = {}

    override fun ligar(codigo: String, aparelho: String): Resposta<Ligacao> = error("não usado")

    override fun entrar(chave: String, ramal: String, nome: String): Resposta<Long> {
        chamadas += "entrar:$ramal"
        duranteAEntrada()
        return aoEntrar
    }

    override fun localizacao(chave: String): Resposta<EstadoDoChat> {
        chamadas += "localizacao"
        return estado
    }

    override fun mandar(chave: String, envio: Envio): Resposta<Unit> {
        chamadas += if (envio is Envio.Posicao) "posicao" else "semLocalizacao"
        envios += envio
        duranteOEnvio()
        return aoMandar
    }
}

/**
 * A posição falsa: conta os pedidos e responde na hora com [proxima], ou segura a resposta ([segurar]). Um pedido
 * segurado pode ser cancelado (o GPS desligado na hora: [cancelados]); a resposta dele ainda pode ser dada à mão, como
 * a de um Android que respondeu tarde.
 */
private class FakeSource : PositionSource {
    var pedidos = 0
    var proxima: () -> Fix? = { null }
    var segurar = false
    val esperando = mutableListOf<(Fix?) -> Unit>()

    /** Quantos pedidos segurados, ainda sem resposta, foram cancelados. */
    var cancelados = 0

    /** O que cada pedido respondido na hora devolveu. */
    val dadas = mutableListOf<Fix?>()

    override fun current(done: (Fix?) -> Unit): PositionRequest {
        pedidos++
        if (!segurar) {
            val fix = proxima()
            dadas += fix
            done(fix)
            return PositionRequest {}
        }
        var aberto = true
        esperando += { fix ->
            aberto = false
            done(fix)
        }
        return PositionRequest {
            if (aberto) {
                aberto = false
                cancelados++
            }
        }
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
