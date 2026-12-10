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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasNoClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import br.com.starsonic.phone.chat.AcaoDoAviso
import br.com.starsonic.phone.chat.AndroidChatAvisos
import br.com.starsonic.phone.chat.AnexoEscolhido
import br.com.starsonic.phone.chat.Arquivo
import br.com.starsonic.phone.chat.AvisoDeGrupo
import br.com.starsonic.phone.chat.ChatUi
import br.com.starsonic.phone.chat.Conversa
import br.com.starsonic.phone.chat.ConversaAberta
import br.com.starsonic.phone.chat.EstadoDoEnvio
import br.com.starsonic.phone.chat.Membro
import br.com.starsonic.phone.chat.Mensagem
import br.com.starsonic.phone.chat.Pendente
import br.com.starsonic.phone.chat.Pessoa
import br.com.starsonic.phone.chat.SituacaoDoChat
import br.com.starsonic.phone.chat.TAG_DO_COMPUTADOR
import br.com.starsonic.phone.chat.TipoDaConversa
import br.com.starsonic.phone.chat.TipoDaMensagem
import br.com.starsonic.phone.chat.telas.ChatTab
import br.com.starsonic.phone.chat.telas.ConversaConteudo
import br.com.starsonic.phone.chat.telas.FotoGrandeConteudo
import br.com.starsonic.phone.chat.telas.MembrosConteudo
import br.com.starsonic.phone.chat.telas.NovaConversaConteudo
import br.com.starsonic.phone.chat.telas.NovoGrupoConteudo
import br.com.starsonic.phone.chat.telas.PorPessoasConteudo
import br.com.starsonic.phone.main.MainActivity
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
 * As telas da aba Chat no emulador (os quadros 1 a 16 e 19 a 21 do chat no celular, menos as notificações): cada uma
 * sozinha na activity vazia do teste (o createComposeRule; o build de debug a declara no manifesto dele), com os dados
 * inventados do quadro, sem o motor e sem o chat. Os toques são conferidos pelo que cada tela chama. A lista vem com o
 * cabeçalho da tela principal e a navegação de baixo, como no quadro; a conversa e a foto grande, sozinhas.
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

    // O aviso do computador novo só sai com a permissão de notificações (Android 13 ou mais).
    @get:Rule(order = 1)
    val notificacoes: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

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

    @Test
    fun aConversaADois() {
        val chamadas = Chamadas()
        mostrar { TelaDaConversa(DUPLA_ANA, ABERTA_ANA, chamadas) }
        // O alto da tela 8: o nome, o ramal e o Ligar.
        compose.onNode(hasText("Ana Souza") and isHeading()).assertExists()
        assertTrue(emulator.showsText("Ramal 2001"))
        compose.onNodeWithTag("conversa-voltar").assertContentDescriptionEquals("Voltar para as conversas")
        compose.onNodeWithTag("conversa-ligar").assertContentDescriptionEquals("Ligar para Ana Souza, ramal 2001")
        assertFalse("sem os membros", emulator.showsTag("conversa-membros"))
        compose.onNodeWithTag("conversa-mensagens").assertContentDescriptionEquals("Mensagens com Ana Souza")
        // O separador do dia, e os balões das duas pontas: os dela à esquerda, os meus à direita, com a hora.
        assertTrue(emulator.showsText("Hoje"))
        compose.onNodeWithTag("mensagem-201").assert(hasText("Bom dia. Você viu o pedido da ACME?"))
            .assert(hasText("09:32"))
        compose.onNodeWithTag("mensagem-205").assert(hasText("Segue a proposta. Qualquer dúvida, me liga."))
            .assert(hasText("09:43"))
        val lista = compose.onNodeWithTag("conversa-mensagens").fetchSemanticsNode().boundsInRoot
        val dela = compose.onNodeWithTag("mensagem-201").fetchSemanticsNode().boundsInRoot
        val minha = compose.onNodeWithTag("mensagem-205").fetchSemanticsNode().boundsInRoot
        assertTrue("o balão dela à esquerda: $dela em $lista", dela.left - lista.left < lista.right - dela.right)
        assertTrue("o meu à direita: $minha em $lista", lista.right - minha.right < minha.left - lista.left)
        // A foto e o arquivo da tela 8: o meu arquivo abre, e não tem o Salvar.
        compose.onNodeWithTag("foto-202").assertContentDescriptionEquals("Abrir a foto nota-fiscal.jpg")
        compose.onNodeWithContentDescription("Abrir Proposta ACME.pdf, 1,2 MB").assert(hasText("1,2 MB · PDF"))
        assertFalse("o meu arquivo sem o Salvar", emulator.showsTag("arquivo-salvar-204"))
        // O escrever, vazio: o Enviar ainda não vale.
        assertTrue(emulator.showsText("Escreva uma mensagem"))
        compose.onNodeWithTag("enviar").assertContentDescriptionEquals("Enviar").assertIsNotEnabled()
        for (tag in listOf("conversa-voltar", "conversa-ligar", "foto-202", "clipe", "enviar", "escrever")) {
            emulator.assertTouchAtLeast48(tag)
        }
        fotos("conversa")
        compose.onNodeWithTag("conversa-ligar").performClick()
        compose.onNodeWithTag("foto-202").performClick()
        compose.onNodeWithContentDescription("Abrir Proposta ACME.pdf, 1,2 MB").performClick()
        compose.onNodeWithTag("conversa-voltar").performClick()
        assertEquals(listOf("ligar 2001", "foto 202", "abrir Proposta ACME.pdf", "voltar"), chamadas.lista)
    }

    @Test
    fun aConversaDeGrupo() {
        val chamadas = Chamadas()
        mostrar { TelaDaConversa(GRUPO_ENTREGAS, ABERTA_GRUPO, chamadas) }
        // O alto da tela 9: o nome do grupo e "5 pessoas · ver os membros", que leva aos membros; sem o Ligar.
        compose.onNodeWithTag("conversa-membros").assert(hasText("Entregas zona sul"))
            .assert(hasText("5 pessoas · ver os membros"))
            .assertContentDescriptionEquals("Ver os membros do grupo Entregas zona sul")
        assertFalse("sem o Ligar", emulator.showsTag("conversa-ligar"))
        compose.onNodeWithTag("conversa-mensagens")
            .assertContentDescriptionEquals("Mensagens do grupo Entregas zona sul")
        // O aviso de grupo e o nome de quem mandou em cima dos balões dos outros (nunca nos meus).
        assertTrue(emulator.showsText("Você pôs Igor Mendes no grupo"))
        emulator.drawnText("mensagem-302", "Carla Dias").assertExists()
        emulator.drawnText("mensagem-303", "Carla Dias").assertExists()
        emulator.drawnText("mensagem-304", "Diego Rocha").assertExists()
        compose.onAllNodes(hasAnyAncestor(hasTestTag("mensagem-305")) and hasText("Bruno Lima"), useUnmergedTree = true)
            .assertCountEquals(0)
        compose.onNodeWithTag("foto-303").assertContentDescriptionEquals("Abrir a foto carga.jpg")
        assertTrue(emulator.showsText("Escreva para o grupo"))
        emulator.assertTouchAtLeast48("conversa-membros")
        fotos("grupo")
        compose.onNodeWithTag("conversa-membros").performClick()
        assertEquals(listOf("membros"), chamadas.lista)
    }

    @Test
    fun oEscrever_oFaltamEOEnviarSoComTexto() {
        val chamadas = Chamadas()
        mostrar { TelaDaConversa(DUPLA_ANA, ABERTA_ANA, chamadas) }
        compose.onNodeWithTag("escrever").assertContentDescriptionEquals("Mensagem para Ana Souza")
        compose.onNodeWithTag("enviar").assertIsNotEnabled()
        // Só espaços não vale.
        compose.onNodeWithTag("escrever").performTextInput("   ")
        compose.onNodeWithTag("enviar").assertIsNotEnabled()
        assertFalse("sem o Faltam longe do limite", emulator.showsTag("escrever-faltam"))
        // Com 3.800 caracteres, "Faltam 200"; o campo para nos 4.000.
        compose.onNodeWithTag("escrever").performTextReplacement("a".repeat(3_800))
        compose.onNodeWithTag("escrever-faltam").assert(hasText("Faltam 200"))
        compose.onNodeWithTag("enviar").assertIsEnabled()
        compose.onNodeWithTag("escrever").performTextReplacement("a".repeat(4_100))
        assertEquals("o campo com 4.000", 4_000, emulator.editableText("escrever").length)
        compose.onNodeWithTag("escrever-faltam").assert(hasText("Faltam 0"))
        // O Enviar manda o texto e limpa o campo; o Enter do teclado pula linha.
        compose.onNodeWithTag("escrever").performTextReplacement("Te mando o contrato\nem 5 minutos.")
        assertFalse(emulator.showsTag("escrever-faltam"))
        compose.onNodeWithTag("enviar").performClick()
        assertEquals(listOf("enviar Te mando o contrato\nem 5 minutos."), chamadas.lista)
        assertEquals("o campo limpo", "", emulator.editableText("escrever"))
        compose.onNodeWithTag("enviar").assertIsNotEnabled()
    }

    @Test
    fun semConexao_aFaixaEANaoEnviadaComOTentarDeNovo() {
        val chamadas = Chamadas()
        mostrar { TelaDaConversa(DUPLA_ANA, ABERTA_SEM_CONEXAO, chamadas, conectado = false) }
        compose.onNodeWithTag("chat-faixa").assert(hasText("Sem conexão com o chat. Tentando de novo…"))
        compose.onNodeWithTag("pendente-$FALHOU").assert(hasText("Te mando o contrato em 5 minutos."))
            .assert(hasText("Não enviada"))
        compose.onNodeWithTag("pendente-tentar-$FALHOU").assert(hasText("Tentar de novo"))
        emulator.assertTouchAtLeast48("pendente-tentar-$FALHOU")
        fotos("sem-conexao")
        compose.onNodeWithTag("pendente-tentar-$FALHOU").performClick()
        assertEquals(listOf("tentar $FALHOU"), chamadas.lista)
    }

    @Test
    fun osPendentesEnviando_oTextoAFotoEOArquivo() {
        val texto = Pendente("indo-1", 21, "Já mando a nota.", null, EstadoDoEnvio.ENVIANDO)
        val foto = Pendente("indo-2", 21, null, FOTO_ESCOLHIDA, EstadoDoEnvio.ENVIANDO)
        val arquivo = Pendente("indo-3", 21, null, PLANILHA_ESCOLHIDA, EstadoDoEnvio.ENVIANDO)
        val aberta = ABERTA_ANA.copy(pendentes = listOf(foto, arquivo, texto))
        mostrar { TelaDaConversa(DUPLA_ANA, aberta, Chamadas()) }
        compose.onNodeWithTag("pendente-indo-1").assert(hasText("Já mando a nota.")).assert(hasText("Enviando…"))
        compose.onNodeWithTag("pendente-indo-2").assert(hasText("IMG_2031.jpg")).assert(hasText("Enviando…"))
        // O tamanho que o app não diz fica de fora da linha do arquivo.
        compose.onNodeWithTag("pendente-indo-3").assert(hasText("Pedido 4471.xlsx")).assert(hasText("Planilha"))
            .assert(hasText("Enviando…"))
        for (id in listOf("indo-1", "indo-2", "indo-3")) {
            assertFalse("sem o Tentar de novo", emulator.showsTag("pendente-tentar-$id"))
        }
    }

    @Test
    fun osArquivosRecebidos_oExpiradoOAbrirEOSalvar() {
        val chamadas = Chamadas()
        mostrar { TelaDaConversa(DUPLA_IGOR, ABERTA_ARQUIVOS, chamadas) }
        assertTrue(emulator.showsText("2 de dezembro de 2025"))
        // O expirado: "Arquivo expirado", sem toque nenhum e sem o Salvar.
        compose.onNodeWithTag("mensagem-401").assert(hasText("Tabela de preços.pdf"))
            .assert(hasText("Arquivo expirado"))
            .assert(hasNoClickAction())
        compose.onAllNodes(hasAnyAncestor(hasTestTag("mensagem-401")) and hasClickAction(), useUnmergedTree = true)
            .assertCountEquals(0)
        assertFalse(emulator.showsTag("arquivo-salvar-401"))
        // A planilha e o PDF: o toque abre, e o Salvar.
        compose.onNodeWithContentDescription("Abrir Pedido 4471.xlsx, 48 KB").assert(hasText("48 KB · Planilha"))
        compose.onNodeWithContentDescription("Abrir Proposta ACME.pdf, 1,2 MB").assert(hasText("1,2 MB · PDF"))
        compose.onNodeWithTag("arquivo-salvar-402").assert(hasText("Salvar"))
        compose.onNodeWithTag("arquivo-salvar-403").assert(hasText("Salvar"))
        // O pacote (.APK, em maiúsculas): sem o abrir, só o Salvar, e o toque nele também salva.
        compose.onAllNodes(hasContentDescription("Abrir app-entregas.APK", substring = true)).assertCountEquals(0)
        compose.onNodeWithTag("arquivo-salvar-404").assert(hasText("Salvar"))
        for (tag in listOf("arquivo-salvar-402", "arquivo-salvar-403", "arquivo-salvar-404")) {
            emulator.assertTouchAtLeast48(tag)
        }
        fotos("arquivos")
        compose.onNodeWithTag("mensagem-401").performClick()
        compose.onNodeWithContentDescription("Abrir Proposta ACME.pdf, 1,2 MB").performClick()
        compose.onNodeWithTag("arquivo-salvar-403").performClick()
        compose.onNode(hasText("app-entregas.APK") and hasClickAction()).performClick()
        compose.onNodeWithTag("arquivo-salvar-404").performClick()
        assertEquals(
            listOf(
                "abrir Proposta ACME.pdf",
                "salvar Proposta ACME.pdf",
                "salvar app-entregas.APK",
                "salvar app-entregas.APK",
            ),
            chamadas.lista,
        )
    }

    @Test
    fun oClipe_aGaleriaACameraEOArquivo() {
        val chamadas = Chamadas()
        mostrar { TelaDaConversa(DUPLA_ANA, ABERTA_ANA, chamadas) }
        compose.onNodeWithTag("clipe").assertContentDescriptionEquals("Anexar um arquivo ou uma foto").performClick()
        compose.onNodeWithTag("clipe-galeria").assert(hasText("Foto da galeria"))
        compose.onNodeWithTag("clipe-camera").assert(hasText("Tirar foto"))
        compose.onNodeWithTag("clipe-arquivo").assert(hasText("Arquivo"))
        for (tag in listOf("clipe-galeria", "clipe-camera", "clipe-arquivo")) emulator.assertTouchAtLeast48(tag)
        fotos("clipe")
        compose.onNodeWithTag("clipe-galeria").performClick()
        emulator.waitUntil("a folha fechada") { !emulator.showsTag("clipe-galeria") }
        compose.onNodeWithTag("clipe").performClick()
        compose.onNodeWithTag("clipe-camera").performClick()
        compose.onNodeWithTag("clipe").performClick()
        compose.onNodeWithTag("clipe-arquivo").performClick()
        assertEquals(listOf("clipe GALERIA", "clipe CAMERA", "clipe ARQUIVO"), chamadas.lista)
    }

    @Test
    fun osAnexosEmCimaDoCampo_comOXEOEnviarSemTexto() {
        val chamadas = Chamadas()
        mostrar { TelaDaConversa(DUPLA_ANA, ABERTA_ANA, chamadas, anexos = listOf(FOTO_ESCOLHIDA, PLANILHA_ESCOLHIDA)) }
        compose.onNodeWithTag("anexo-0").assert(hasText("IMG_2031.jpg"))
        compose.onNodeWithTag("anexo-1").assert(hasText("Pedido 4471.xlsx"))
        compose.onNodeWithTag("anexo-tirar-0").assertContentDescriptionEquals("Tirar IMG_2031.jpg")
        compose.onNodeWithTag("anexo-tirar-1").assertContentDescriptionEquals("Tirar Pedido 4471.xlsx")
        val anexo = compose.onNodeWithTag("anexo-0").fetchSemanticsNode().boundsInRoot
        val campo = compose.onNodeWithTag("escrever").fetchSemanticsNode().boundsInRoot
        assertTrue("os anexos em cima do campo", anexo.bottom <= campo.top)
        // Com anexo, o Enviar vale sem texto.
        compose.onNodeWithTag("enviar").assertIsEnabled()
        emulator.assertTouchAtLeast48("anexo-tirar-0")
        fotos("anexos")
        compose.onNodeWithTag("anexo-tirar-1").performClick()
        compose.onNodeWithTag("escrever").performTextInput("Seguem a foto e o pedido.")
        compose.onNodeWithTag("enviar").performClick()
        assertEquals(listOf("tirar 1", "enviar Seguem a foto e o pedido."), chamadas.lista)
    }

    @Test
    fun aDuplaComQuemSaiuDoChat_semOEscrever() {
        mostrar { TelaDaConversa(DUPLA_ANA.copy(com = ANA.copy(saiu = true)), ABERTA_ANA, Chamadas()) }
        compose.onNode(hasText("Ana Souza (saiu)") and isHeading()).assertExists()
        assertTrue(emulator.showsText("Ana Souza saiu do chat."))
        for (tag in listOf("escrever", "enviar", "clipe", "conversa-ligar")) {
            assertFalse("sem $tag", emulator.showsTag(tag))
        }
    }

    @Test
    fun aListaComecaNoFim_pedeAsAnterioresNoAlto_eSoSegueANovaNoFim() {
        val chamadas = Chamadas()
        val muitas = (1..60L).map { n ->
            texto(500 + n, 21, if (n % 2 == 0L) ANA else BRUNO, "Mensagem $n", em(HOJE, 8, 0) + n * 60_000)
        }
        var aberta by mutableStateOf(ConversaAberta(21, muitas, true, false, emptyList()))
        mostrar { TelaDaConversa(DUPLA_ANA, aberta, chamadas) }
        // Começa no fim, e o alto ainda não pediu nada.
        emulator.waitUntil("a mais nova à vista") { aVista("mensagem-560") }
        assertFalse("a mais antiga longe", aVista("mensagem-501"))
        assertFalse("sem pedir as anteriores", "mais antigas" in chamadas.lista)
        // Com a lista no fim, a nova aparece.
        aberta = aberta.copy(mensagens = aberta.mensagens + texto(561, 21, ANA, "Nova", em(HOJE, 9, 30)))
        emulator.waitUntil("a nova à vista") { aVista("mensagem-561") }
        // Lendo mais acima, a nova não puxa a tela.
        compose.onNodeWithTag("conversa-mensagens").performScrollToIndex(30)
        compose.waitForIdle()
        aberta = aberta.copy(mensagens = aberta.mensagens + texto(562, 21, ANA, "Outra", em(HOJE, 9, 31)))
        compose.waitForIdle()
        assertFalse("a lista ficou onde estava", aVista("mensagem-562"))
        assertFalse("sem pedir as anteriores", "mais antigas" in chamadas.lista)
        // O alto à vista pede as anteriores, uma vez. A regra v2 roda a rolagem pedida e os efeitos da tela só quando o
        // teste espera o Compose: a condição espera por ele a cada volta, como no noTema (a lista das chamadas sozinha
        // não o faz andar).
        compose.onNodeWithTag("conversa-mensagens").performScrollToIndex(62)
        emulator.waitUntil("o pedido das anteriores") {
            compose.waitForIdle()
            "mais antigas" in chamadas.lista
        }
        assertTrue("a mais antiga à vista", aVista("mensagem-501"))
        assertEquals("um pedido só", 1, chamadas.lista.count { it == "mais antigas" })
    }

    @Test
    fun aFotoGrande_oSalvarEOCompartilhar() {
        val chamadas = Chamadas()
        mostrar {
            FotoGrandeConteudo(
                mensagem = NOTA_FISCAL,
                eu = BRUNO.id,
                agora = AGORA,
                foto = remember { fotoDeTeste() },
                onFechar = { chamadas.add("fechar") },
                onSalvar = { chamadas.add("salvar") },
                onCompartilhar = { chamadas.add("compartilhar") },
            )
        }
        compose.onNode(hasText("nota-fiscal.jpg") and isHeading()).assertExists()
        assertTrue(emulator.showsText("Ana Souza · hoje, 09:38"))
        compose.onNodeWithTag("foto-fechar").assertContentDescriptionEquals("Fechar")
        compose.onNodeWithTag("foto-salvar").assert(hasText("Salvar"))
        compose.onNodeWithTag("foto-compartilhar").assert(hasText("Compartilhar"))
        for (tag in listOf("foto-fechar", "foto-salvar", "foto-compartilhar")) emulator.assertTouchAtLeast48(tag)
        fotos("foto-grande")
        compose.onNodeWithTag("foto-salvar").performClick()
        compose.onNodeWithTag("foto-compartilhar").performClick()
        compose.onNodeWithTag("foto-fechar").performClick()
        assertEquals(listOf("salvar", "compartilhar", "fechar"), chamadas.lista)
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

    // O elemento [tag] está à vista na tela (não só composto pela lista).
    private fun aVista(tag: String): Boolean =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() && compose.onNodeWithTag(tag).isDisplayed()

    // A [conversa] (a [aberta] dela) vista pelo Bruno Lima, no [AGORA], com os toques anotados em [chamadas].
    @Composable
    private fun TelaDaConversa(
        conversa: Conversa,
        aberta: ConversaAberta,
        chamadas: Chamadas,
        conectado: Boolean = true,
        anexos: List<AnexoEscolhido> = emptyList(),
    ) {
        ConversaConteudo(
            conversa = conversa,
            aberta = aberta,
            eu = BRUNO.id,
            conectado = conectado,
            agora = AGORA,
            anexos = anexos,
            onVoltar = { chamadas.add("voltar") },
            onLigar = { chamadas.add("ligar $it") },
            onMembros = { chamadas.add("membros") },
            onMaisAntigas = { chamadas.add("mais antigas") },
            onEnviar = { chamadas.add("enviar $it") },
            onTentarDeNovo = { chamadas.add("tentar $it") },
            onAbrirFoto = { chamadas.add("foto $it") },
            onAbrirArquivo = { chamadas.add("abrir ${it.nome}") },
            onSalvarArquivo = { chamadas.add("salvar ${it.nome}") },
            onClipe = { chamadas.add("clipe $it") },
            onTirarAnexo = { chamadas.add("tirar $it") },
        )
    }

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

    @Test
    fun oAvisoDoComputadorNovoAbreAAbaDoChat() {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val pedidas = CopyOnWriteArrayList<Long>()
        val avisos = AndroidChatAvisos(app) { conversa ->
            pedidas.add(conversa)
            val intent = Intent(app, MainActivity::class.java)
                .setAction(MainActivity.ACTION_CONVERSA)
                .putExtra(MainActivity.EXTRA_CONVERSA, conversa)
                .setFlags(MainActivity.NOTIFICATION_FLAGS)
            PendingIntent.getActivity(
                app, conversa.toInt(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        try {
            avisos.computadorNovo("RECEPCAO-02", comSom = false)
            val manager = app.getSystemService(NotificationManager::class.java)
            // O serviço de notificações trata o notify() na thread dele: uma leitura logo depois pode não ver o aviso.
            // Espera até 5 s, de 100 em 100 ms.
            val limite = System.nanoTime() + 5_000_000_000L
            var aviso = manager.activeNotifications.firstOrNull { it.tag == TAG_DO_COMPUTADOR }
            while (aviso == null && System.nanoTime() < limite) {
                Thread.sleep(100)
                aviso = manager.activeNotifications.firstOrNull { it.tag == TAG_DO_COMPUTADOR }
            }
            assertTrue("o aviso do computador novo está ativo", aviso != null)
            val notificacao = aviso!!.notification
            assertTrue("o toque abre o app", notificacao.contentIntent != null)
            assertTrue("o toque tira o aviso", notificacao.flags and Notification.FLAG_AUTO_CANCEL != 0)
            assertEquals("sem conversa", listOf(0L), pedidas.toList())
        } finally {
            avisos.limpar()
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
        const val PDF = "application/pdf"
        const val PACOTE = "application/vnd.android.package-archive"

        // A conversa com a Ana Souza (as telas 8, 10, 11, 16 e 20): a foto, as duas pontas e o meu arquivo.
        val NOTA_FISCAL = arquivoDe(202, 21, ANA, "nota-fiscal.jpg", FOTO_JPEG, 412_000, em(HOJE, 9, 38))
        val ABERTA_ANA = abertaCom(
            21,
            texto(201, 21, ANA, "Bom dia. Você viu o pedido da ACME?", em(HOJE, 9, 32)),
            NOTA_FISCAL,
            texto(203, 21, ANA, "Pode me mandar a proposta da ACME?", em(HOJE, 9, 41)),
            arquivoDe(204, 21, BRUNO, "Proposta ACME.pdf", PDF, 1_258_291, em(HOJE, 9, 43)),
            texto(205, 21, BRUNO, "Segue a proposta. Qualquer dúvida, me liga.", em(HOJE, 9, 43)),
        )
        val DUPLA_ANA = dupla(21, ANA, ABERTA_ANA.mensagens.last(), 0)

        // O Entregas zona sul (as telas 9 e 21): o aviso, o nome de quem mandou e a foto.
        val ABERTA_GRUPO = abertaCom(
            22,
            Mensagem(
                301, 22, null, TipoDaMensagem.AVISO, null, null, AvisoDeGrupo(AcaoDoAviso.POS, BRUNO, IGOR), null,
                em(HOJE, 9, 0),
            ),
            texto(302, 22, CARLA, "Saí agora com a carga da ACME.", em(HOJE, 9, 12)),
            arquivoDe(303, 22, CARLA, "carga.jpg", FOTO_JPEG, 380_000, em(HOJE, 9, 20)),
            texto(304, 22, DIEGO, "Chego no cliente às 10h.", em(HOJE, 9, 31)),
            texto(305, 22, BRUNO, "Ótimo. Me avisem quando entregarem.", em(HOJE, 9, 33)),
        )
        val GRUPO_ENTREGAS = grupo(22, "Entregas zona sul", 5, ABERTA_GRUPO.mensagens.last(), 0)

        // Os arquivos do Igor Mendes (a tela 12): o expirado de outro ano, a planilha, o PDF e o pacote.
        val ABERTA_ARQUIVOS = abertaCom(
            23,
            arquivoDe(401, 23, IGOR, "Tabela de preços.pdf", PDF, 220_000, em(LocalDate.of(2025, 12, 2), 16, 5), true),
            arquivoDe(402, 23, IGOR, "Pedido 4471.xlsx", PLANILHA, 49_152, em(HOJE, 8, 50)),
            arquivoDe(403, 23, IGOR, "Proposta ACME.pdf", PDF, 1_258_291, em(HOJE, 8, 51)),
            arquivoDe(404, 23, IGOR, "app-entregas.APK", PACOTE, 9_437_184, em(HOJE, 8, 55)),
        )
        val DUPLA_IGOR = dupla(23, IGOR, ABERTA_ARQUIVOS.mensagens.last(), 0)

        // Sem conexão (a tela 16): a mensagem que não foi.
        const val FALHOU = "falhou-1"
        val ABERTA_SEM_CONEXAO = ConversaAberta(
            21,
            listOf(texto(601, 21, ANA, "Recebi a proposta, obrigada. Falta só o contrato.", em(HOJE, 10, 2))),
            temMaisAntigas = false,
            carregando = false,
            pendentes = listOf(
                Pendente(FALHOU, 21, "Te mando o contrato em 5 minutos.", null, EstadoDoEnvio.NAO_ENVIADA),
            ),
        )

        // Os anexos escolhidos (a tela 11): a foto da galeria e a planilha de um app que não diz o tamanho.
        val FOTO_ESCOLHIDA = AnexoEscolhido("content://fotos/IMG_2031.jpg", "IMG_2031.jpg", FOTO_JPEG, 2_400_000)
        val PLANILHA_ESCOLHIDA = AnexoEscolhido("content://arquivos/4471", "Pedido 4471.xlsx", PLANILHA, -1)

        fun em(dia: LocalDate, hora: Int, minuto: Int): Long =
            dia.atTime(hora, minuto).atZone(ZONA).toInstant().toEpochMilli()

        fun abertaCom(conversa: Long, vararg mensagens: Mensagem) = ConversaAberta(
            conversa, mensagens.toList(), temMaisAntigas = false, carregando = false, pendentes = emptyList(),
        )

        fun arquivoDe(
            id: Long,
            conversa: Long,
            autor: Pessoa,
            nome: String,
            tipo: String,
            tamanho: Long,
            quando: Long,
            expirado: Boolean = false,
        ): Mensagem {
            val foto = tipo.startsWith("image/")
            val arquivo = Arquivo(id.toString().padStart(32, '0'), nome, tipo, tamanho, foto, foto, expirado)
            return Mensagem(id, conversa, autor, TipoDaMensagem.ARQUIVO, null, arquivo, null, null, quando)
        }

        // A foto de teste da foto grande: o degradê do quadro (o .foto-grande) no lugar da foto.
        fun fotoDeTeste(): ImageBitmap {
            val foto = ImageBitmap(780, 1040)
            val pincel = Paint().apply {
                shader = LinearGradientShader(
                    Offset.Zero,
                    Offset(780f, 1040f),
                    listOf(Color(0xFFDFE5F1), Color(0xFFC9D3E6)),
                )
            }
            Canvas(foto).drawRect(0f, 0f, 780f, 1040f, pincel)
            return foto
        }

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
