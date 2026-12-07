package br.com.starsonic.phone.settings

import br.com.starsonic.phone.agenda.ContatoDaEmpresa
import br.com.starsonic.phone.agenda.ListaGuardada
import br.com.starsonic.phone.data.AUTO_ANSWER_SECONDS
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.chat.Expediente
import br.com.starsonic.phone.chat.Turno
import br.com.starsonic.phone.engine.Transport
import br.com.starsonic.phone.location.LocationUi
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * O que as Configurações escrevem do Atender automático, como no app do Windows (windows/ui/src/format.ts e
 * Configuracoes.tsx): a linha de baixo do "Atender automaticamente" (R27) e as opções do "Tempo para atender". E as
 * linhas do Chat da empresa: as da ligação e da localização, e a da lista da empresa (o readTime e o contactCount do
 * PC).
 */
class SettingsFormatTest {
    @Test
    fun `the auto answer help follows the Windows wording`() {
        assertEquals("na hora", "Assim que tocar", autoAnswerLine(0))
        assertEquals("um segundo, no singular", "Depois de 1 segundo tocando", autoAnswerLine(1))
        assertEquals("Depois de 2 segundos tocando", autoAnswerLine(2))
        assertEquals("o de fábrica", "Depois de 3 segundos tocando", autoAnswerLine(3))
        assertEquals("Depois de 5 segundos tocando", autoAnswerLine(5))
        assertEquals("Depois de 30 segundos tocando", autoAnswerLine(30))
    }

    @Test
    fun `the time options are na hora and the seconds`() {
        assertEquals(
            listOf("Na hora", "1 s", "2 s", "3 s", "5 s", "8 s", "10 s", "15 s", "20 s", "30 s"),
            AUTO_ANSWER_SECONDS.map(::autoAnswerOption),
        )
    }

    @Test
    fun `the account title is the ramal and the name`() {
        val account = Account("sip.exemplo.com.br", Transport.UDP, "2003", "senha")
        assertEquals("2003 · Bruno Lima", accountTitle(account.copy(nome = "Bruno Lima")))
        assertEquals("sem nome, só o ramal", "2003", accountTitle(account))
    }

    private val semana = Expediente("America/Sao_Paulo", List(7) { if (it in 1..5) Turno("08:00", "18:00") else null })
    private val ligadoNaAcme =
        LocationUi(empresa = "ACME Comércio Ltda", expediente = semana, ligada = true, manda = true)
    private val primeira = "Ligado ao chat da ACME Comércio Ltda."

    @Test
    fun testLinhasDoChat() {
        assertEquals(
            listOf(primeira, "Localização no expediente: de segunda a sexta, das 8:00 às 18:00."),
            linhasDoChat(ligadoNaAcme),
        )
        assertEquals(
            listOf(primeira, "Localização pausada pela empresa."),
            linhasDoChat(ligadoNaAcme.copy(pausada = true)),
        )
        assertEquals("sem a marca, só a primeira", listOf(primeira), linhasDoChat(ligadoNaAcme.copy(manda = false)))
        assertEquals(listOf("Este celular não está ligado ao chat."), linhasDoChat(LocationUi()))
    }

    @Test
    fun testLinhasDoChatComALocalizacaoDesligada() {
        // Sem a localização da empresa ligada, nem o expediente nem a pausa aparecem.
        assertEquals(listOf(primeira), linhasDoChat(ligadoNaAcme.copy(ligada = false)))
        assertEquals(listOf(primeira), linhasDoChat(ligadoNaAcme.copy(ligada = false, pausada = true)))
    }

    @Test
    fun testLinhasDoChatSemExpediente() {
        val semDia = Expediente("x", List(7) { null })
        assertEquals("sem dia nenhum", listOf(primeira), linhasDoChat(ligadoNaAcme.copy(expediente = semDia)))
        assertEquals("sem o expediente", listOf(primeira), linhasDoChat(ligadoNaAcme.copy(expediente = null)))
        // A pausa não depende do texto do expediente.
        assertEquals(
            listOf(primeira, "Localização pausada pela empresa."),
            linhasDoChat(ligadoNaAcme.copy(expediente = null, pausada = true)),
        )
    }

    @Test
    fun testPontoFinalDaEmpresa() {
        assertEquals(
            "sem ponto, ganha um",
            "Ligado ao chat da Loja Exemplo.",
            linhasDoChat(LocationUi(empresa = "Loja Exemplo")).first(),
        )
        assertEquals(
            "com ponto, não ganha outro",
            "Ligado ao chat da ACME Comércio Ltda.",
            linhasDoChat(LocationUi(empresa = "ACME Comércio Ltda.")).first(),
        )
    }

    private val saoPaulo: TimeZone = TimeZone.getTimeZone("America/Sao_Paulo")

    // A leitura da planilha em 03/12/2026, às 14:32 de Brasília (17:32 em UTC).
    private val lidaEm =
        ZonedDateTime.of(2026, 12, 3, 14, 32, 0, 0, ZoneId.of("America/Sao_Paulo")).toInstant().toEpochMilli()

    private fun lista(contatos: Int) =
        ListaGuardada("v1", lidaEm, List(contatos) { ContatoDaEmpresa("Helena Costa", "2005", "") })

    @Test
    fun testLinhaDaListaNoMesmoDia() {
        val noFimDoDia = lidaEm + 9 * HORA   // 23:32
        val linha = "Lista da empresa: 230 contatos · atualizada às 14:32"
        assertEquals(linha, linhaDaLista(lista(230), noFimDoDia, saoPaulo))
        assertEquals("na hora da leitura", linha, linhaDaLista(lista(230), lidaEm, saoPaulo))
    }

    @Test
    fun testLinhaDaListaEmOutroDia() {
        val noDiaSeguinte = lidaEm + 10 * HORA   // 00:32 do dia 4
        assertEquals(
            "Lista da empresa: 1 contato · atualizada em 03/12 às 14:32",
            linhaDaLista(lista(1), noDiaSeguinte, saoPaulo),
        )
        // No fuso do celular: em UTC, a leitura foi às 17:32, e as 23:32 de Brasília já são o dia seguinte.
        val utc = TimeZone.getTimeZone("UTC")
        assertEquals("Lista da empresa: 1 contato · atualizada às 17:32", linhaDaLista(lista(1), lidaEm, utc))
        assertEquals(
            "Lista da empresa: 1 contato · atualizada em 03/12 às 17:32",
            linhaDaLista(lista(1), lidaEm + 9 * HORA, utc),
        )
    }

    @Test
    fun testLinhaDaListaComAHoraDaUltimaLeitura() {
        // Um 304 trouxe a hora de uma leitura mais nova da mesma lista, no dia seguinte às 09:05: a linha mostra essa.
        val noDiaSeguinte = lidaEm + 18 * HORA + 33 * MINUTO   // 04/12, 09:05
        assertEquals(
            "Lista da empresa: 230 contatos · atualizada às 09:05",
            linhaDaLista(lista(230), noDiaSeguinte, saoPaulo, lidaEm = noDiaSeguinte),
        )
        // Sem ela, vale a da lista.
        assertEquals(
            "Lista da empresa: 230 contatos · atualizada em 03/12 às 14:32",
            linhaDaLista(lista(230), noDiaSeguinte, saoPaulo, lidaEm = null),
        )
    }

    @Test
    fun testLinhaDaListaSemLista() {
        assertNull("sem lista", linhaDaLista(null, lidaEm, saoPaulo))
        val semLista = ListaGuardada("", 0, emptyList())
        assertNull("a empresa sem lista (a versão vazia)", linhaDaLista(semLista, lidaEm, saoPaulo))
    }

    private companion object {
        const val MINUTO = 60_000L
        const val HORA = 60 * MINUTO
    }
}
