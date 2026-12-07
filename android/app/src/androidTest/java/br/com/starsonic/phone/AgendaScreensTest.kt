package br.com.starsonic.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.starsonic.phone.agenda.ContatoDaEmpresa
import br.com.starsonic.phone.agenda.ListaGuardada
import br.com.starsonic.phone.contacts.Contact
import br.com.starsonic.phone.contacts.ContactsContent
import br.com.starsonic.phone.contacts.rememberCompanyRows
import br.com.starsonic.phone.contacts.searchContacts
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.StarsonicTheme
import br.com.starsonic.phone.ui.isDark
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * A aba Contatos com a lista da empresa no emulador (a spec da agenda no celular, 3.2): o desenho da aba
 * ([ContactsContent]) sozinho na activity vazia do teste (o createComposeRule; o build de debug a declara no manifesto
 * dele), sem a janela da permissão, com uma agenda do celular em memória (Bruno Lima e "ana souza") e uma lista da
 * empresa inventada (Ana Souza, Carla Dias, Helena Costa e Igor Mendes, fora da ordem alfabética na planilha). Os
 * toques são conferidos pelo que a aba chama. A aba lê a agenda e junta as listas fora da thread principal: cada passo
 * espera as linhas aparecerem ([esperar]).
 *
 * Cada teste roda na tela do tamanho dos quadros (390 × 844 dp) e guarda as fotos da tela no claro e no escuro
 * ([Emulator.setNightMode], que não recria a activity do teste) na pasta telas (agenda-*.png; [Emulator.saveScreen]),
 * que o android.yml publica. Os toques têm pelo menos 48 dp. O fim devolve a tela e o tema de antes.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AgendaScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val emulator = Emulator(compose)

    // O tema em que a tela foi desenhada por último (escrito na thread principal).
    @Volatile
    private var desenhadaNoEscuro: Boolean? = null

    @Before
    fun preparar() {
        emulator.useCanvasDisplay()
        emulator.setNightMode(false)
    }

    @After
    fun fechar() {
        emulator.restoreLook()
    }

    @Test
    fun osFiltrosEAEtiqueta() {
        val chamadas = Chamadas()
        mostrar { Aba(chamadas) }
        esperar("as linhas do Todos") { emulator.showsTag("empresa-Igor Mendes") }
        // As três pílulas, com o Todos escolhido.
        compose.onNodeWithTag("filtro-contatos-todos").assert(hasText("Todos")).assertIsSelected()
        compose.onNodeWithTag("filtro-contatos-meus").assert(hasText("Meus")).assertIsNotSelected()
        compose.onNodeWithTag("filtro-contatos-empresa").assert(hasText("Empresa")).assertIsNotSelected()
        // Os do celular e os da empresa juntos, em ordem alfabética. A "Ana Souza" da planilha tem o nome e os dígitos
        // da "ana souza" do celular: só a do celular fica (o R16).
        val daEmpresa = listOf("Carla Dias", "Helena Costa", "Igor Mendes")
        val todos = listOf("contato-ana souza", "contato-Bruno Lima") + daEmpresa.map { "empresa-$it" }
        assertEquals("as linhas na ordem", todos, todos.sortedBy(::altura))
        assertEquals("a Ana Souza uma vez só", 0, quantas("empresa-Ana Souza"))
        // A etiqueta "Empresa" em cada linha da empresa, e em nenhuma do celular.
        assertEquals("três etiquetas", 3, etiquetas())
        for (nome in daEmpresa) etiquetaDe("empresa-$nome").assert(hasText("Empresa"))
        for (linha in listOf("contato-ana souza", "contato-Bruno Lima")) etiquetaDe(linha).assertDoesNotExist()
        // O número e a observação juntos; sem a observação, só o número.
        compose.onNodeWithTag("empresa-Carla Dias").assert(hasText("(11) 3456-7890 · Comercial"))
        compose.onNodeWithTag("empresa-Igor Mendes").assert(hasText("(11) 2222-3333"))
        for (tag in FILTROS + "empresa-Helena Costa") emulator.assertTouchAtLeast48(tag)
        fotos("todos")
        compose.onNodeWithTag("empresa-Helena Costa").performClick()
        compose.onNode(hasTestTag("empresa-ligar") and hasAnyAncestor(hasTestTag("empresa-Carla Dias"))).performClick()
        assertEquals(listOf("ligar 2005", "ligar (11) 3456-7890"), chamadas.lista)
    }

    @Test
    fun oFiltroEmpresaEABusca() {
        mostrar { Aba(Chamadas()) }
        esperar("as linhas do Todos") { emulator.showsTag("empresa-Igor Mendes") }
        compose.onNodeWithTag("filtro-contatos-empresa").performClick()
        // A lista inteira da empresa, em ordem (também a Ana Souza, repetida no celular), sem os do celular.
        esperar("só a lista da empresa") {
            emulator.showsTag("empresa-Ana Souza") && !emulator.showsTag("contato-Bruno Lima")
        }
        compose.onNodeWithTag("filtro-contatos-empresa").assertIsSelected()
        compose.onNodeWithTag("filtro-contatos-todos").assertIsNotSelected()
        val daEmpresa = EMPRESA.map { "empresa-$it" }
        assertEquals("a lista em ordem", daEmpresa, daEmpresa.sortedBy(::altura))
        assertEquals("sem os do celular", 0, quantas("contato-ana souza"))
        fotos("empresa")
        // A busca pelo nome, sem caixa, e pelos dígitos do número.
        compose.onNodeWithTag("contatos-busca").performTextInput("helena")
        esperar("só a Helena Costa") { mostraSo("Helena Costa") }
        compose.onNodeWithTag("contatos-busca").performTextReplacement("3456")
        esperar("só a Carla Dias") { mostraSo("Carla Dias") }
        fotos("empresa-busca")
    }

    @Test
    fun semALista() {
        val lista = mutableStateOf<ListaGuardada?>(null)
        mostrar { Aba(Chamadas(), lista.value) }
        esperar("as linhas do celular") { emulator.showsTag("contato-Bruno Lima") }
        semPilulasNemEtiqueta()
        assertTrue("o +", emulator.showsTag("contatos-novo"))
        fotos("sem-lista")
        // A empresa sem lista (a versão vazia) é como nenhuma lista.
        lista.value = ListaGuardada("", 0, emptyList())
        compose.waitForIdle()
        esperar("as linhas do celular") { emulator.showsTag("contato-ana souza") }
        semPilulasNemEtiqueta()
    }

    @Test
    fun aListaVaziaDaEmpresa() {
        mostrar { Aba(Chamadas(), ListaGuardada("v2", LIDA_EM, emptyList())) }
        esperar("as linhas do celular") { emulator.showsTag("contato-Bruno Lima") }
        compose.onNodeWithTag("filtro-contatos-empresa").performClick()
        esperar("o aviso da lista vazia") { emulator.showsText("Nenhum contato da empresa.") }
        assertFalse("sem os do celular", emulator.showsTag("contato-Bruno Lima"))
        fotos("empresa-vazia")
    }

    @Test
    fun semAPermissao() {
        val chamadas = Chamadas()
        mostrar { Aba(chamadas, permitido = false) }
        // O Todos: o aviso numa linha com o Permitir, em cima, e as linhas da empresa embaixo (sem a agenda do celular,
        // nenhuma se repete).
        esperar("as linhas da empresa") { emulator.showsTag("empresa-Igor Mendes") }
        assertTrue(emulator.showsText(PERMITA))
        assertTrue("o aviso em cima", altura("contatos-permitir") < altura("empresa-Ana Souza"))
        assertEquals("sem os do celular", 0, quantas("contato-Bruno Lima"))
        emulator.assertTouchAtLeast48("contatos-permitir")
        fotos("sem-permissao")
        compose.onNodeWithTag("contatos-permitir").performClick()
        assertEquals(listOf("permitir"), chamadas.lista)
        // O Meus: só o aviso e o Permitir.
        compose.onNodeWithTag("filtro-contatos-meus").performClick()
        esperar("o Meus só com o aviso") { !emulator.showsTag("empresa-Ana Souza") }
        assertTrue(emulator.showsText(PERMITA))
        assertTrue("o Permitir", emulator.showsTag("contatos-permitir"))
        assertTrue("nenhuma linha", (EMPRESA.map { "empresa-$it" } + "contato-Bruno Lima").all { quantas(it) == 0 })
        fotos("sem-permissao-meus")
        // O Empresa funciona, sem o aviso.
        compose.onNodeWithTag("filtro-contatos-empresa").performClick()
        esperar("a lista da empresa sem o aviso") {
            emulator.showsTag("empresa-Ana Souza") && !emulator.showsTag("contatos-permitir")
        }
    }

    @Test
    fun oMais() {
        val chamadas = Chamadas()
        mostrar { Aba(chamadas) }
        compose.onNodeWithTag("contatos-novo").assertContentDescriptionEquals("Contato novo")
        emulator.assertTouchAtLeast48("contatos-novo")
        compose.onNodeWithTag("contatos-novo").performClick()
        assertEquals(listOf("contato novo"), chamadas.lista)
    }

    // A aba com a agenda do celular em memória e a [lista] da empresa, com as linhas dela preparadas como no app
    // ([rememberCompanyRows]; [permitido]: a permissão de contatos), e os toques anotados em [chamadas].
    @Composable
    private fun Aba(chamadas: Chamadas, lista: ListaGuardada? = LISTA, permitido: Boolean = true) {
        ContactsContent(
            granted = permitido,
            search = { searchContacts(AGENDA, it) },
            company = lista,
            companyRows = rememberCompanyRows(lista),
            resumes = 0,
            onAllow = { chamadas.add("permitir") },
            onCall = { chamadas.add("ligar $it") },
            onAdd = { chamadas.add("contato novo") },
        )
    }

    // A tela [conteudo] na activity do teste, no tema do app (o do celular), no fundo da tela.
    private fun mostrar(conteudo: @Composable () -> Unit) {
        compose.setContent {
            StarsonicTheme {
                val colors = LocalStarsonicColors.current
                SideEffect { desenhadaNoEscuro = colors.isDark }
                Box(Modifier.fillMaxSize().background(colors.surface)) { conteudo() }
            }
        }
    }

    // O tema do celular [escuro] ou claro, e a tela desenhada nele.
    private fun noTema(escuro: Boolean) {
        emulator.setNightMode(escuro)
        esperar("a tela no tema ${if (escuro) "escuro" else "claro"}") { desenhadaNoEscuro == escuro }
    }

    // Espera a [condicao] ([oQue]: o que é, para a falha), com o Compose andando a cada volta: a regra v2 só roda os
    // efeitos da tela (a leitura da agenda e a junção das listas, que vão para fora da thread principal) quando o teste
    // espera por ele.
    private fun esperar(oQue: String, condicao: () -> Boolean) =
        emulator.waitUntil(oQue) {
            compose.waitForIdle()
            condicao()
        }

    // As fotos da tela [nome] no claro e no escuro (fica no escuro).
    private fun fotos(nome: String) {
        noTema(false)
        emulator.saveScreen("agenda-$nome-claro.png")
        noTema(true)
        emulator.saveScreen("agenda-$nome-escuro.png")
    }

    // Sem as pílulas dos filtros e sem a etiqueta "Empresa": a aba só com a agenda do celular.
    private fun semPilulasNemEtiqueta() {
        for (tag in FILTROS) assertFalse("sem a pílula $tag", emulator.showsTag(tag))
        assertEquals("sem a etiqueta", 0, etiquetas())
        assertTrue("a ana souza do celular", emulator.showsTag("contato-ana souza"))
        assertTrue("o Bruno Lima do celular", emulator.showsTag("contato-Bruno Lima"))
    }

    // Quantas etiquetas "Empresa" há na tela (elas ficam dentro das linhas: na árvore sem a fusão).
    private fun etiquetas(): Int =
        compose.onAllNodesWithTag("etiqueta-empresa", useUnmergedTree = true).fetchSemanticsNodes().size

    // A etiqueta "Empresa" dentro da linha [linha].
    private fun etiquetaDe(linha: String) =
        compose.onNode(hasTestTag("etiqueta-empresa") and hasAnyAncestor(hasTestTag(linha)), useUnmergedTree = true)

    // Só a linha da empresa de [nome] à vista, entre as da lista.
    private fun mostraSo(nome: String): Boolean =
        EMPRESA.all { emulator.showsTag("empresa-$it") == (it == nome) }

    // Quantas linhas com a etiqueta [tag] há na tela.
    private fun quantas(tag: String): Int = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size

    // A altura do elemento [tag] na tela.
    private fun altura(tag: String): Float = compose.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y

    // O que a aba chamou, na ordem (os toques chegam na thread principal).
    private class Chamadas {
        val lista: MutableList<String> = CopyOnWriteArrayList()

        fun add(chamada: String) {
            lista += chamada
        }
    }

    private companion object {
        const val PERMITA = "Permita o acesso aos contatos para ligar pelo nome."

        // As pílulas dos filtros: Todos, Meus e Empresa.
        val FILTROS = listOf("filtro-contatos-todos", "filtro-contatos-meus", "filtro-contatos-empresa")

        // A leitura da planilha (03/12/2026, 14:32 de Brasília).
        const val LIDA_EM = 1_796_319_120_000L

        // A agenda do celular: a "ana souza" tem o número da Ana Souza da planilha.
        val AGENDA = listOf(
            Contact("Bruno Lima", listOf("(11) 98765-4321")),
            Contact("ana souza", listOf("11 5060 3000")),
        )

        // Os nomes da lista da empresa, em ordem alfabética.
        val EMPRESA = listOf("Ana Souza", "Carla Dias", "Helena Costa", "Igor Mendes")

        // A lista da empresa, fora da ordem alfabética (a da planilha).
        val LISTA = ListaGuardada(
            "v1",
            LIDA_EM,
            listOf(
                ContatoDaEmpresa("Igor Mendes", "(11) 2222-3333", ""),
                ContatoDaEmpresa("Helena Costa", "2005", "Recepção"),
                ContatoDaEmpresa("Carla Dias", "(11) 3456-7890", "Comercial"),
                ContatoDaEmpresa("Ana Souza", "(11) 5060-3000", "Financeiro"),
            ),
        )
    }
}
