package br.com.starsonic.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.starsonic.phone.chat.Arquivo
import br.com.starsonic.phone.chat.ChatUi
import br.com.starsonic.phone.chat.Conversa
import br.com.starsonic.phone.chat.Membro
import br.com.starsonic.phone.chat.Mensagem
import br.com.starsonic.phone.chat.Pessoa
import br.com.starsonic.phone.chat.SituacaoDoChat
import br.com.starsonic.phone.chat.TipoDaConversa
import br.com.starsonic.phone.chat.TipoDaMensagem
import br.com.starsonic.phone.chat.telas.ChatTab
import br.com.starsonic.phone.chat.telas.MembrosConteudo
import br.com.starsonic.phone.chat.telas.NovaConversaConteudo
import br.com.starsonic.phone.chat.telas.NovoGrupoConteudo
import br.com.starsonic.phone.chat.telas.PorPessoasConteudo
import br.com.starsonic.phone.service.Dot
import br.com.starsonic.phone.service.Status
import br.com.starsonic.phone.ui.AccountCard
import br.com.starsonic.phone.ui.BottomNav
import br.com.starsonic.phone.ui.BrandHeader
import br.com.starsonic.phone.ui.HeaderChip
import br.com.starsonic.phone.ui.HeaderMenuButton
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.StarsonicIcons
import br.com.starsonic.phone.ui.StarsonicTheme
import br.com.starsonic.phone.ui.isDark
import java.time.LocalDate
import java.time.ZoneId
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
 * As telas da aba Chat no emulador (os quadros 1 a 7, 14, 15 e 19 do chat no celular): cada uma sozinha na activity
 * vazia do teste (o createComposeRule; o build de debug a declara no manifesto dele), com os dados inventados do
 * quadro, sem o motor e sem o chat. Os toques são conferidos pelo que cada tela chama. A lista vem com o cabeçalho da
 * tela principal e a navegação de baixo, como no quadro.
 *
 * Cada teste roda na tela do tamanho dos quadros (390 × 844 dp) e guarda as fotos da tela no claro e no escuro
 * ([Emulator.setNightMode], que não recria a activity do teste) na pasta telas ([Emulator.saveScreen]), que o
 * android.yml publica para a conferência com o quadro. Os toques têm pelo menos 48 dp. O fim devolve a tela e o tema
 * de antes.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ChatScreensTest {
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
    fun aListaDoQuadro() {
        val chamadas = Chamadas()
        mostrar { TelaPrincipal(LISTA, chamadas) }
        // As conversas do quadro, na ordem da lista, com a prévia (a do PC: o primeiro nome no grupo, e o nome do
        // arquivo) e a hora.
        val alturas = LINHAS.map { linha ->
            val no = compose.onNodeWithTag("conversa-${linha.conversa.id}")
            no.assert(hasText(linha.nome)).assert(hasText(linha.previa)).assert(hasText(linha.hora))
            no.fetchSemanticsNode().positionInRoot.y
        }
        assertEquals("as conversas na ordem da lista", alturas.sorted(), alturas)
        // O número 2 na Ana Souza, lido "2 mensagens não lidas".
        emulator.drawnText("conversa-11", "2").assertExists()
        compose.onNodeWithTag("conversa-11").assert(hasText("2 mensagens não lidas"))
        // A aba Chat, com o número 3 e o nome para o leitor de tela.
        compose.onNodeWithTag("aba-chat").assertIsSelected()
            .assertContentDescriptionEquals("Chat, 3 mensagens não lidas")
        emulator.drawnText("aba-chat", "3").assertExists()
        for (tag in listOf("chat-busca", "chat-mais", "conversa-11", "conversa-16", "aba-chat")) {
            emulator.assertTouchAtLeast48(tag)
        }
        fotos("lista")
        compose.onNodeWithTag("conversa-12").performClick()
        assertEquals(listOf("abrir 12"), chamadas.lista)
    }

    @Test
    fun aListaVaziaComecaUmaConversa() {
        val chamadas = Chamadas()
        mostrar { TelaPrincipal(ChatUi(situacao = SituacaoDoChat.PRONTO, eu = BRUNO.id), chamadas) }
        assertTrue(emulator.showsText("Nenhuma conversa ainda"))
        assertTrue(
            emulator.showsText("Converse com os colegas da sua empresa, mande arquivos e fotos, e monte grupos."),
        )
        compose.onNodeWithTag("chat-vazio").assert(hasText("Começar uma conversa"))
        assertFalse("sem a busca", emulator.showsTag("chat-busca"))
        compose.onNodeWithTag("aba-chat").assertContentDescriptionEquals("Chat")
        emulator.assertTouchAtLeast48("chat-vazio")
        fotos("vazia")
        compose.onNodeWithTag("chat-vazio").performClick()
        assertEquals(listOf("nova conversa"), chamadas.lista)
    }

    @Test
    fun aBuscaDaListaAchaPeloNome() {
        mostrar { TelaPrincipal(LISTA, Chamadas()) }
        compose.onNodeWithTag("chat-busca").performTextInput("zona")
        emulator.waitUntil("só o Entregas zona sul") {
            emulator.showsTag("conversa-12") && LINHAS.filter { it.conversa.id != 12L }.none { mostra(it) }
        }
        compose.onNodeWithTag("chat-busca").performTextReplacement("xyz")
        emulator.waitUntil("nenhuma conversa") {
            emulator.showsText("Nenhuma conversa encontrada.") && LINHAS.none { mostra(it) }
        }
    }

    @Test
    fun oComputadorNovoEASemConexaoNaLista() {
        val chamadas = Chamadas()
        mostrar { TelaPrincipal(LISTA.copy(conectado = false, computadorNovo = "RECEPCAO-02"), chamadas) }
        compose.onNodeWithTag("chat-aviso-computador")
            .assert(hasText("Seu chat entrou em outro computador: RECEPCAO-02"))
        compose.onNodeWithTag("chat-faixa").assert(hasText("Sem conexão com o chat. Tentando de novo…"))
        val fecharOAviso = compose.onNodeWithContentDescription("Fechar o aviso")
        toqueDe48("o × do aviso", fecharOAviso)
        fotos("avisos")
        fecharOAviso.performClick()
        assertEquals(listOf("fechar o aviso"), chamadas.lista)
    }

    @Test
    fun oMaisAbreNovaConversaENovoGrupo() {
        val chamadas = Chamadas()
        mostrar { TelaPrincipal(LISTA, chamadas) }
        compose.onNodeWithTag("chat-mais").assertContentDescriptionEquals("Nova conversa ou novo grupo").performClick()
        compose.onNodeWithTag("chat-menu-nova").assert(hasText("Nova conversa"))
        compose.onNodeWithTag("chat-menu-grupo").assert(hasText("Novo grupo"))
        emulator.assertTouchAtLeast48("chat-menu-nova")
        emulator.assertTouchAtLeast48("chat-menu-grupo")
        fotos("lista-mais")
        compose.onNodeWithTag("chat-menu-nova").performClick()
        emulator.waitUntil("o menu fechado") { !emulator.showsTag("chat-menu-nova") }
        compose.onNodeWithTag("chat-mais").performClick()
        compose.onNodeWithTag("chat-menu-grupo").performClick()
        assertEquals(listOf("nova conversa", "novo grupo"), chamadas.lista)
    }

    @Test
    fun semALigacaoAAbaLigaAoChat() {
        val chamadas = Chamadas()
        mostrar { TelaPrincipal(ChatUi(), chamadas) }
        assertTrue(emulator.showsText("Ligue este celular ao chat da empresa para conversar com os colegas."))
        compose.onNodeWithTag("chat-ligar").assert(hasText("Ligar ao chat"))
        assertFalse("sem o +", emulator.showsTag("chat-mais"))
        emulator.assertTouchAtLeast48("chat-ligar")
        fotos("sem-ligacao")
        compose.onNodeWithTag("chat-ligar").performClick()
        assertEquals(listOf("ligar ao chat"), chamadas.lista)
    }

    @Test
    fun aNovaConversa() {
        val chamadas = Chamadas()
        mostrar {
            NovaConversaConteudo(
                colegas = COLEGAS,
                conectado = true,
                ocupado = false,
                onVoltar = { chamadas.add("voltar") },
                onNovoGrupo = { chamadas.add("novo grupo") },
                onAbrir = { chamadas.add("abrir ${it.id}") },
                onLigar = { chamadas.add("ligar ${it.ramal}") },
            )
        }
        compose.onNode(hasText("Nova conversa") and isHeading()).assertExists()
        compose.onNodeWithTag("voltar").assertContentDescriptionEquals("Voltar para as conversas")
        assertTrue("a busca", emulator.showsText("Procurar pelo nome ou pelo ramal"))
        val novoGrupo = compose.onNodeWithText("Novo grupo")
        assertTrue("o título dos colegas (em maiúsculas na tela)", emulator.showsText("Colegas no chat"))
        assertTrue(emulator.showsText("Aparecem só os colegas da sua empresa que já usam o chat."))
        for (p in COLEGAS) {
            compose.onNodeWithTag("colega-${p.id}").assert(hasText(p.nome)).assert(hasText("Ramal ${p.ramal}"))
        }
        compose.onNodeWithTag("colega-ligar-${ANA.id}")
            .assertContentDescriptionEquals("Ligar para Ana Souza, ramal 2001")
        for (tag in listOf("voltar", "chat-busca", "colega-${ANA.id}", "colega-ligar-${ANA.id}")) {
            emulator.assertTouchAtLeast48(tag)
        }
        toqueDe48("o Novo grupo", novoGrupo)
        fotos("nova-conversa")
        compose.onNodeWithTag("colega-ligar-${ANA.id}").performClick()
        compose.onNodeWithTag("colega-${CARLA.id}").performClick()
        novoGrupo.performClick()
        compose.onNodeWithTag("voltar").performClick()
        assertEquals(listOf("ligar 2001", "abrir ${CARLA.id}", "novo grupo", "voltar"), chamadas.lista)
        // A busca acha também pelo ramal.
        compose.onNodeWithTag("chat-busca").performTextInput("2004")
        emulator.waitUntil("só a Carla Dias") {
            emulator.showsTag("colega-${CARLA.id}") &&
                COLEGAS.filter { it != CARLA }.none { emulator.showsTag("colega-${it.id}") }
        }
    }

    @Test
    fun aNovaConversaSemColegas() {
        mostrar { NovaConversaConteudo(emptyList(), conectado = true, ocupado = false, {}, {}, {}, {}) }
        assertTrue(emulator.showsText("Nenhum colega no chat ainda."))
    }

    @Test
    fun oNovoGrupo() {
        val chamadas = Chamadas()
        mostrar {
            NovoGrupoConteudo(
                colegas = ESCOLHA,
                conectado = true,
                ocupado = false,
                onVoltar = { chamadas.add("voltar") },
                onCriar = { nome, pessoas -> chamadas.add("criar $nome $pessoas") },
            )
        }
        compose.onNode(hasText("Novo grupo") and isHeading()).assertExists()
        compose.onNodeWithTag("voltar").assertContentDescriptionEquals("Voltar")
        assertTrue(emulator.showsText("Nome do grupo"))
        compose.onNodeWithTag("grupo-criar").assert(hasText("Criar grupo")).assertIsNotEnabled()
        // Duas pessoas escolhidas, cada uma com o × dela; sem o nome, o botão ainda não vale.
        compose.onNodeWithTag("colega-${ANA.id}").performClick()
        compose.onNodeWithTag("colega-${CARLA.id}").performClick()
        compose.onNodeWithTag("colega-${ANA.id}").assertIsOn()
        compose.onNodeWithTag("colega-${DIEGO.id}").assertIsOff()
        assertTrue(emulator.showsText("Pessoas · 2 escolhidas"))
        val tirarACarla = compose.onNodeWithContentDescription("Tirar Carla Dias")
        compose.onNodeWithContentDescription("Tirar Ana Souza").assertExists()
        compose.onNodeWithTag("grupo-criar").assert(hasText("Criar grupo com 3 pessoas")).assertIsNotEnabled()
        // Com o nome, vale.
        compose.onNodeWithTag("grupo-nome").performTextInput("Entregas zona sul")
        compose.onNodeWithTag("grupo-nome").performImeAction()
        compose.onNodeWithTag("grupo-criar").assertIsEnabled()
        for (tag in listOf("voltar", "grupo-nome", "colega-${ANA.id}", "grupo-criar")) {
            emulator.assertTouchAtLeast48(tag)
        }
        toqueDe48("o × da Carla Dias", tirarACarla)
        fotos("novo-grupo")
        // Só espaços no nome não vale.
        compose.onNodeWithTag("grupo-nome").performTextReplacement("   ")
        compose.onNodeWithTag("grupo-nome").performImeAction()
        compose.onNodeWithTag("grupo-criar").assertIsNotEnabled()
        // O campo não aceita mais de 60 caracteres.
        compose.onNodeWithTag("grupo-nome").performTextReplacement("A".repeat(70))
        compose.onNodeWithTag("grupo-nome").performImeAction()
        assertEquals("o nome no campo", "A".repeat(60), emulator.editableText("grupo-nome"))
        // O × tira a escolhida.
        tirarACarla.performClick()
        assertTrue(emulator.showsText("Pessoas · 1 escolhida"))
        compose.onNodeWithTag("colega-${CARLA.id}").assertIsOff()
        compose.onNodeWithTag("grupo-criar").assert(hasText("Criar grupo com 2 pessoas"))
        // Criar leva o nome sem os espaços das pontas.
        compose.onNodeWithTag("grupo-nome").performTextReplacement("  Entregas zona sul  ")
        compose.onNodeWithTag("grupo-nome").performImeAction()
        compose.onNodeWithTag("grupo-criar").performClick()
        assertEquals(listOf("criar Entregas zona sul [${ANA.id}]"), chamadas.lista)
    }

    @Test
    fun oPorPessoas() {
        val chamadas = Chamadas()
        mostrar {
            PorPessoasConteudo(
                grupo = "Entregas zona sul",
                pessoasNoGrupo = 5,
                fora = listOf(GABRIEL, HELENA),
                conectado = true,
                ocupado = false,
                onVoltar = { chamadas.add("voltar") },
                onPor = { chamadas.add("pôr $it") },
            )
        }
        compose.onNode(hasText("Pôr pessoas no grupo") and isHeading()).assertExists()
        assertTrue("o nome do grupo em cima do título", emulator.showsText("Entregas zona sul"))
        assertFalse("sem o campo do nome", emulator.showsTag("grupo-nome"))
        assertFalse(emulator.showsText("Nome do grupo"))
        compose.onNodeWithTag("grupo-criar").assert(hasText("Pôr pessoas no grupo")).assertIsNotEnabled()
        compose.onNodeWithTag("colega-${GABRIEL.id}").performClick()
        compose.onNodeWithTag("colega-${HELENA.id}").performClick()
        compose.onNodeWithTag("grupo-criar").assert(hasText("Pôr 2 pessoas no grupo")).assertIsEnabled()
        emulator.assertTouchAtLeast48("colega-${GABRIEL.id}")
        fotos("por-pessoas")
        compose.onNodeWithTag("grupo-criar").performClick()
        assertEquals(listOf("pôr [${GABRIEL.id}, ${HELENA.id}]"), chamadas.lista)
    }

    @Test
    fun oPorPessoasParaEm200() {
        // O grupo com 199 pessoas: só mais uma.
        mostrar {
            PorPessoasConteudo(
                grupo = "Entregas zona sul",
                pessoasNoGrupo = 199,
                fora = listOf(GABRIEL, HELENA),
                conectado = true,
                ocupado = false,
                onVoltar = {},
                onPor = {},
            )
        }
        compose.onNodeWithTag("colega-${GABRIEL.id}").performClick()
        compose.onNodeWithTag("colega-${HELENA.id}").performClick()
        compose.onNodeWithTag("colega-${GABRIEL.id}").assertIsOn()
        compose.onNodeWithTag("colega-${HELENA.id}").assertIsOff()
        compose.onNodeWithTag("grupo-criar").assert(hasText("Pôr 1 pessoa no grupo"))
    }

    @Test
    fun osMembrosParaQuemCuida() {
        val chamadas = Chamadas()
        mostrar {
            MembrosConteudo(
                grupo = "Entregas zona sul",
                membros = MEMBROS,
                eu = BRUNO.id,
                conectado = true,
                ocupado = false,
                onVoltar = { chamadas.add("voltar") },
                onPorPessoas = { chamadas.add("pôr pessoas") },
                onTirar = { chamadas.add("tirar ${it.id}") },
                onSair = { chamadas.add("sair") },
            )
        }
        compose.onNode(hasText("Membros do grupo") and isHeading()).assertExists()
        assertTrue("o nome do grupo em cima do título", emulator.showsText("Entregas zona sul"))
        compose.onNodeWithTag("voltar").assertContentDescriptionEquals("Voltar para a conversa")
        assertTrue(
            emulator.showsText(
                "Você cuida deste grupo: só você põe e tira pessoas. Quem está no grupo pode sair quando quiser.",
            ),
        )
        assertTrue("o título do cartão (em maiúsculas na tela)", emulator.showsText("5 pessoas"))
        compose.onNodeWithTag("membro-${BRUNO.id}").assert(hasText("Bruno Lima (você)"))
            .assert(hasText("Ramal 2003 · criou o grupo"))
        assertFalse("sem o Tirar de quem cuida", emulator.showsTag("membro-tirar-${BRUNO.id}"))
        for (m in MEMBROS.drop(1)) {
            val p = m.pessoa
            compose.onNodeWithTag("membro-${p.id}").assert(hasText(p.nome)).assert(hasText("Ramal ${p.ramal}"))
            compose.onNodeWithTag("membro-tirar-${p.id}").assert(hasText("Tirar"))
                .assertContentDescriptionEquals("Tirar ${p.nome} do grupo")
        }
        compose.onNodeWithTag("grupo-por").assert(hasText("Pôr pessoas no grupo"))
        compose.onNodeWithTag("grupo-sair").assert(hasText("Sair do grupo")).assertIsEnabled()
        for (tag in listOf("voltar", "membro-tirar-${ANA.id}", "grupo-por", "grupo-sair")) {
            emulator.assertTouchAtLeast48(tag)
        }
        fotos("membros")
        compose.onNodeWithTag("grupo-por").performClick()
        // O Sair pergunta antes.
        compose.onNodeWithTag("grupo-sair").performClick()
        assertTrue(emulator.showsText("Sair do grupo?"))
        assertTrue(emulator.showsText("Para voltar, quem cuida do grupo precisa pôr você de novo."))
        fotos("membros-sair")
        compose.onNodeWithTag("grupo-confirmar").assert(hasText("Sair do grupo")).performClick()
        emulator.waitUntil("a pergunta fechada") { !emulator.showsText("Sair do grupo?") }
        // O Tirar também, com o nome.
        compose.onNodeWithTag("membro-tirar-${ANA.id}").performClick()
        assertTrue(emulator.showsText("Tirar Ana Souza do grupo?"))
        assertTrue(emulator.showsText("Ana Souza deixa de ver as mensagens novas do grupo."))
        fotos("membros-tirar")
        compose.onNodeWithTag("grupo-cancelar").performClick()
        emulator.waitUntil("a pergunta fechada") { !emulator.showsText("Tirar Ana Souza do grupo?") }
        compose.onNodeWithTag("membro-tirar-${ANA.id}").performClick()
        compose.onNodeWithTag("grupo-confirmar").assert(hasText("Tirar")).performClick()
        assertEquals(listOf("pôr pessoas", "sair", "tirar ${ANA.id}"), chamadas.lista)
    }

    @Test
    fun osMembrosParaQuemNaoCuida() {
        mostrar {
            MembrosConteudo(
                grupo = "Entregas zona sul",
                membros = MEMBROS,
                eu = ANA.id,
                conectado = true,
                ocupado = false,
                onVoltar = {},
                onPorPessoas = {},
                onTirar = {},
                onSair = {},
            )
        }
        compose.onNodeWithTag("membro-${ANA.id}").assert(hasText("Ana Souza (você)"))
        for (m in MEMBROS) assertFalse("sem o Tirar", emulator.showsTag("membro-tirar-${m.pessoa.id}"))
        assertFalse("sem o Pôr pessoas", emulator.showsTag("grupo-por"))
        assertFalse(
            "sem o texto de quem cuida",
            emulator.showsText(
                "Você cuida deste grupo: só você põe e tira pessoas. Quem está no grupo pode sair quando quiser.",
            ),
        )
        compose.onNodeWithTag("grupo-sair").assertIsEnabled()
        fotos("membros-sem-cuidar")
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
        emulator.waitUntil("a tela no tema ${if (escuro) "escuro" else "claro"}") {
            compose.waitForIdle()
            desenhadaNoEscuro == escuro
        }
    }

    // As fotos da tela [nome] no claro e no escuro (fica no escuro).
    private fun fotos(nome: String) {
        noTema(false)
        emulator.saveScreen("chat-$nome-claro.png")
        noTema(true)
        emulator.saveScreen("chat-$nome-escuro.png")
    }

    // A área de toque do elemento [no] tem pelo menos 48 × 48 dp ([oQue]: qual é, para a falha).
    private fun toqueDe48(oQue: String, no: SemanticsNodeInteraction) {
        val node = no.fetchSemanticsNode()
        val minimo = with(node.layoutInfo.density) { 48.dp.toPx() }
        val toque = node.touchBoundsInRoot
        assertTrue(
            "a área de toque de $oQue tem ${toque.width} × ${toque.height} px (pelo menos $minimo)",
            toque.width >= minimo - 0.5f && toque.height >= minimo - 0.5f,
        )
    }

    // A linha da conversa está na lista.
    private fun mostra(linha: Linha): Boolean = emulator.showsTag("conversa-${linha.conversa.id}")

    // A tela principal do quadro com a aba Chat: o cabeçalho de hoje, a aba e a navegação de baixo.
    @Composable
    private fun TelaPrincipal(ui: ChatUi, chamadas: Chamadas) {
        Column(Modifier.fillMaxSize()) {
            BrandHeader(menu = { HeaderMenuButton {} }) {
                AccountCard(Status(Dot.ONLINE, "Conectado · sip.exemplo.com.br", ""), "Ramal 2003")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeaderChip("Não perturbe", StarsonicIcons.DoNotDisturb, on = false, tag = "nao-perturbe") {}
                    HeaderChip("Atender automático", StarsonicIcons.Incoming, on = false, tag = "atender-auto") {}
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                ChatTab(
                    ui = ui,
                    agora = AGORA,
                    onAbrir = { chamadas.add("abrir $it") },
                    onNovaConversa = { chamadas.add("nova conversa") },
                    onNovoGrupo = { chamadas.add("novo grupo") },
                    onLigarAoChat = { chamadas.add("ligar ao chat") },
                    onFecharAviso = { chamadas.add("fechar o aviso") },
                )
            }
            BottomNav(selected = 3, naoLidas = ui.naoLidas, onSelect = {})
        }
    }

    // O que as telas chamaram, na ordem (os toques chegam na thread principal).
    private class Chamadas {
        val lista: MutableList<String> = CopyOnWriteArrayList()

        fun add(chamada: String) {
            lista += chamada
        }
    }

    // Uma conversa do quadro e o que a linha dela mostra: o nome, a prévia e a hora.
    private class Linha(val conversa: Conversa, val nome: String, val previa: String, val hora: String)

    private companion object {
        val ZONA: ZoneId = ZoneId.systemDefault()

        // Um sábado: a segunda-feira é desta semana ("Seg"), e o dia 28/11 fica uma semana para trás.
        val HOJE: LocalDate = LocalDate.of(2026, 12, 5)
        val AGORA = em(HOJE, 10, 0)

        val BRUNO = Pessoa(1, "2003", "Bruno Lima", false)
        val ANA = Pessoa(2, "2001", "Ana Souza", false)
        val CARLA = Pessoa(4, "2004", "Carla Dias", false)
        val DIEGO = Pessoa(5, "2005", "Diego Rocha", false)
        val GABRIEL = Pessoa(6, "2006", "Gabriel Nunes", false)
        val HELENA = Pessoa(7, "2007", "Helena Costa", false)
        val IGOR = Pessoa(8, "2008", "Igor Mendes", false)

        // Os colegas da Nova conversa (tela 6) e os do Novo grupo (tela 7).
        val COLEGAS = listOf(ANA, CARLA, DIEGO, GABRIEL, HELENA, IGOR)
        val ESCOLHA = listOf(ANA, CARLA, DIEGO, GABRIEL, HELENA)

        // Os membros do Entregas zona sul (tela 14): quem cuida primeiro.
        val MEMBROS = listOf(
            Membro(BRUNO, cuida = true, criou = true),
            Membro(ANA, cuida = false, criou = false),
            Membro(CARLA, cuida = false, criou = false),
            Membro(DIEGO, cuida = false, criou = false),
            Membro(IGOR, cuida = false, criou = false),
        )

        // As conversas da tela 1, a mais recente em cima. As horas: hoje, ontem, a segunda-feira desta semana e o dia
        // 28/11, uma semana antes.
        val ONTEM: LocalDate = HOJE.minusDays(1)
        val SEGUNDA: LocalDate = LocalDate.of(2026, 11, 30)
        val SEMANA_PASSADA: LocalDate = LocalDate.of(2026, 11, 28)
        val LINHAS = listOf(
            Linha(
                dupla(11, ANA, texto(101, 11, ANA, "Pode me mandar a proposta da ACME?", em(HOJE, 9, 41)), 2),
                "Ana Souza", "Pode me mandar a proposta da ACME?", "09:41",
            ),
            Linha(
                grupo(12, "Entregas zona sul", 5, arquivo(102, 12, CARLA, "carga.jpg", FOTO_JPEG, em(HOJE, 9, 20)), 1),
                "Entregas zona sul", "Carla: Foto", "09:20",
            ),
            Linha(
                dupla(13, DIEGO, texto(103, 13, BRUNO, "Combinado, até amanhã.", em(ONTEM, 18, 10)), 0),
                "Diego Rocha", "Você: Combinado, até amanhã.", "Ontem",
            ),
            Linha(
                grupo(14, "Comercial", 4, texto(104, 14, HELENA, "A reunião ficou para as 15h.", em(ONTEM, 16, 0)), 0),
                "Comercial", "Helena: A reunião ficou para as 15h.", "Ontem",
            ),
            Linha(
                dupla(15, IGOR, arquivo(105, 15, IGOR, "Pedido 4471.xlsx", PLANILHA, em(SEGUNDA, 11, 5)), 0),
                "Igor Mendes", "Pedido 4471.xlsx", "Seg",
            ),
            Linha(
                dupla(16, GABRIEL, texto(106, 16, GABRIEL, "Obrigado.", em(SEMANA_PASSADA, 17, 30)), 0),
                "Gabriel Nunes", "Obrigado.", "28/11",
            ),
        )

        // A lista da tela 1: a Ana Souza com 2 não lidas e o Entregas zona sul com 1, que somam o 3 da aba.
        val LISTA = ChatUi(
            situacao = SituacaoDoChat.PRONTO,
            conectado = true,
            eu = BRUNO.id,
            conversas = LINHAS.map { it.conversa },
            naoLidas = 3,
        )

        const val FOTO_JPEG = "image/jpeg"
        const val PLANILHA = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

        fun em(dia: LocalDate, hora: Int, minuto: Int): Long =
            dia.atTime(hora, minuto).atZone(ZONA).toInstant().toEpochMilli()

        fun texto(id: Long, conversa: Long, autor: Pessoa, texto: String, quando: Long) =
            Mensagem(id, conversa, autor, TipoDaMensagem.TEXTO, texto, null, null, null, quando)

        fun arquivo(id: Long, conversa: Long, autor: Pessoa, nome: String, tipo: String, quando: Long): Mensagem {
            val foto = tipo.startsWith("image/")
            val arquivo = Arquivo("0123456789abcdef0123456789abcdef", nome, tipo, 48_000, foto, foto, false)
            return Mensagem(id, conversa, autor, TipoDaMensagem.ARQUIVO, null, arquivo, null, null, quando)
        }

        fun dupla(id: Long, com: Pessoa, ultima: Mensagem, naoLidas: Int) =
            Conversa(id, TipoDaConversa.DUPLA, com, null, 2, false, ultima, naoLidas, ultima.criadaEm)

        fun grupo(id: Long, nome: String, pessoas: Int, ultima: Mensagem, naoLidas: Int) =
            Conversa(id, TipoDaConversa.GRUPO, null, nome, pessoas, true, ultima, naoLidas, ultima.criadaEm)
    }
}
