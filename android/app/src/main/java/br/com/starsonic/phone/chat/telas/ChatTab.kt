package br.com.starsonic.phone.chat.telas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import br.com.starsonic.phone.chat.COMECAR_UMA_CONVERSA
import br.com.starsonic.phone.chat.CONVERSE_COM_OS_COLEGAS
import br.com.starsonic.phone.chat.ChatUi
import br.com.starsonic.phone.chat.Conversa
import br.com.starsonic.phone.chat.FECHAR_O_AVISO
import br.com.starsonic.phone.chat.LIGAR_AO_CHAT
import br.com.starsonic.phone.chat.LIGUE_ESTE_CELULAR
import br.com.starsonic.phone.chat.NENHUMA_CONVERSA_AINDA
import br.com.starsonic.phone.chat.NENHUMA_CONVERSA_ENCONTRADA
import br.com.starsonic.phone.chat.NOVA_CONVERSA
import br.com.starsonic.phone.chat.NOVA_CONVERSA_OU_NOVO_GRUPO
import br.com.starsonic.phone.chat.NOVO_GRUPO
import br.com.starsonic.phone.chat.PROCURAR_CONVERSA
import br.com.starsonic.phone.chat.SEM_CONEXAO_TENTANDO
import br.com.starsonic.phone.chat.SituacaoDoChat
import br.com.starsonic.phone.chat.TipoDaConversa
import br.com.starsonic.phone.chat.computadorNovo
import br.com.starsonic.phone.chat.fold
import br.com.starsonic.phone.chat.horaDaLista
import br.com.starsonic.phone.chat.mensagensNaoLidas
import br.com.starsonic.phone.chat.nomeDaConversa
import br.com.starsonic.phone.chat.nomeParaBusca
import br.com.starsonic.phone.chat.previa
import br.com.starsonic.phone.contacts.initials
import br.com.starsonic.phone.ui.Avatar
import br.com.starsonic.phone.ui.ButtonSize
import br.com.starsonic.phone.ui.CountBadge
import br.com.starsonic.phone.ui.CyanButton
import br.com.starsonic.phone.ui.CyanShadow
import br.com.starsonic.phone.ui.IconTile
import br.com.starsonic.phone.ui.ListEmptyText
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.Popover
import br.com.starsonic.phone.ui.PopoverEntry
import br.com.starsonic.phone.ui.Starsonic
import br.com.starsonic.phone.ui.StarsonicIcons
import br.com.starsonic.phone.ui.bottomLine
import java.util.Locale

/**
 * A aba Chat (os quadros 1 a 5 e 19 do chat no celular, a Lista.tsx do PC), debaixo do cabeçalho da tela principal:
 * - Sem a ligação ao chat ([SituacaoDoChat.SEM_LIGACAO]): "Ligue este celular ao chat da empresa…" e o "Ligar ao chat"
 *   (etiqueta chat-ligar, [onLigarAoChat]).
 * - Entrando, nada embaixo do cabeçalho, até a lista chegar (o PC não mostra a busca nem a lista antes dela).
 * - Sem nenhuma conversa: "Nenhuma conversa ainda", o texto e o "Começar uma conversa" (etiqueta chat-vazio, que abre a
 *   Nova conversa, [onNovaConversa]).
 * - Com elas: a busca "Procurar conversa" (etiqueta chat-busca: o nome, sem acento e sem caixa), o + (chat-mais), que
 *   abre "Nova conversa" e "Novo grupo" (chat-menu-nova e chat-menu-grupo), e as conversas na ordem da lista
 *   ([ChatUi.conversas], a mais nova em cima; etiquetas conversa-<id>, que abrem a conversa, [onAbrir]), cada uma com o
 *   avatar, o nome, a prévia da última mensagem, a hora ([horaDaLista], vista em [agora]) e o número de não lidas. Sem
 *   nenhuma achada, "Nenhuma conversa encontrada.".
 * - Em cima, sem a conexão, a faixa "Sem conexão com o chat. Tentando de novo…" (chat-faixa) e, com o chat da pessoa em
 *   outro computador, o aviso do PC (chat-aviso-computador), com o × ([onFecharAviso]).
 */
@Composable
fun ChatTab(
    ui: ChatUi,
    agora: Long,
    onAbrir: (Long) -> Unit,
    onNovaConversa: () -> Unit,
    onNovoGrupo: () -> Unit,
    onLigarAoChat: () -> Unit,
    onFecharAviso: () -> Unit,
) {
    var busca by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        val ativa = ui.situacao != SituacaoDoChat.SEM_LIGACAO
        if (ativa && !ui.conectado) FaixaSemConexao()
        val computador = ui.computadorNovo
        if (ativa && computador != null) AvisoDoComputador(computador, onFecharAviso)
        when {
            ui.situacao == SituacaoDoChat.SEM_LIGACAO ->
                Vazio(null, LIGUE_ESTE_CELULAR, LIGAR_AO_CHAT, "chat-ligar", onLigarAoChat, Modifier.weight(1f))
            ui.situacao == SituacaoDoChat.ENTRANDO -> Unit
            ui.conversas.isEmpty() -> Vazio(
                NENHUMA_CONVERSA_AINDA,
                CONVERSE_COM_OS_COLEGAS,
                COMECAR_UMA_CONVERSA,
                "chat-vazio",
                onNovaConversa,
                Modifier.weight(1f),
            )
            else -> {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BuscaDoChat(busca, { busca = it }, PROCURAR_CONVERSA, PROCURAR_CONVERSA, Modifier.weight(1f))
                    Mais(onNovaConversa, onNovoGrupo)
                }
                val termo = fold(busca.trim())
                val achadas = ui.conversas.filter { termo.isEmpty() || nomeParaBusca(it).contains(termo) }
                if (achadas.isEmpty()) {
                    ListEmptyText(NENHUMA_CONVERSA_ENCONTRADA, Modifier.padding(horizontal = 20.dp))
                } else {
                    LazyColumn(
                        Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 14.dp),
                    ) {
                        items(achadas, key = { it.id }) { c ->
                            LinhaDaConversa(c, ui.eu ?: 0L, agora, last = c === achadas.last(), onAbrir)
                        }
                    }
                }
            }
        }
    }
}

/**
 * A busca das telas do chat (o .busca do quadro): a pílula de 48 dp com a lupa e a [dica] no campo vazio; o contorno
 * fica ciano com o foco. O [nome] é o dela para o leitor de tela, quando não é a dica (o aria-label do PC). Etiqueta
 * chat-busca.
 */
@Composable
internal fun BuscaDoChat(
    texto: String,
    onTexto: (String) -> Unit,
    dica: String,
    nome: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalStarsonicColors.current
    val interacoes = remember { MutableInteractionSource() }
    val focada by interacoes.collectIsFocusedAsState()
    BasicTextField(
        value = texto,
        onValueChange = onTexto,
        singleLine = true,
        textStyle = TextoDaBusca.copy(color = colors.text),
        cursorBrush = SolidColor(Starsonic.Cyan),
        interactionSource = interacoes,
        modifier = modifier
            .fillMaxWidth()
            .then(if (nome != dica) Modifier.semantics { contentDescription = nome } else Modifier)
            .testTag("chat-busca"),
        decorationBox = { campo ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(colors.field)
                    .border(1.dp, if (focada) Starsonic.Cyan else colors.border, CircleShape)
                    .padding(horizontal = 1.dp + 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    StarsonicIcons.Search,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(16.dp),
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (texto.isEmpty()) {
                        Text(
                            dica,
                            style = TextoDaBusca,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    campo()
                }
            }
        },
    )
}

/**
 * A faixa "Sem conexão com o chat. Tentando de novo…" (o .faixa do quadro, a Faixa.tsx do PC), de ponta a ponta, com o
 * wi-fi riscado; o leitor de tela a diz quando ela aparece. Etiqueta chat-faixa.
 */
@Composable
internal fun FaixaSemConexao() {
    val colors = LocalStarsonicColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .bottomLine(colors.border)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .testTag("chat-faixa")
            .padding(start = 14.dp, top = 10.dp, end = 14.dp, bottom = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            StarsonicIcons.WifiOff,
            contentDescription = null,
            tint = colors.textStrong,
            modifier = Modifier.size(16.dp),
        )
        Text(SEM_CONEXAO_TENTANDO, style = TextoDaFaixa, color = colors.textStrong, textAlign = TextAlign.Center)
    }
}

/**
 * O título de uma seção do chat (o .secao do quadro: "COLEGAS NO CHAT", "5 PESSOAS"), em maiúsculas espaçadas, na cor
 * forte. O leitor de tela o lê como está escrito ([texto], sem as maiúsculas) e como um título.
 */
@Composable
internal fun TituloDaSecao(texto: String, modifier: Modifier = Modifier) {
    Text(
        texto.uppercase(PT_BR),
        style = Secao,
        color = LocalStarsonicColors.current.textStrong,
        modifier = modifier.clearAndSetSemantics {
            this.text = AnnotatedString(texto)
            heading()
        },
    )
}

// O + redondo (o .redondo-ciano do quadro): 48 dp, ciano, com a sombra do botão ciano; abre o menu (o .pop do quadro,
// o Popover do app) com a Nova conversa e o Novo grupo.
@Composable
private fun Mais(onNovaConversa: () -> Unit, onNovoGrupo: () -> Unit) {
    var aberto by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .size(48.dp)
                .dropShadow(CircleShape, CyanShadow)
                .clip(CircleShape)
                .background(Starsonic.Cyan)
                .clickable(role = Role.Button) { aberto = true }
                .semantics { contentDescription = NOVA_CONVERSA_OU_NOVO_GRUPO }
                .testTag("chat-mais"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                StarsonicIcons.Add,
                contentDescription = null,
                tint = Starsonic.OnCyan,
                modifier = Modifier.size(22.dp),
            )
        }
        Popover(
            expanded = aberto,
            onDismiss = { aberto = false },
            modifier = Modifier.widthIn(min = 220.dp),
            offset = DpOffset(0.dp, 8.dp),
        ) {
            PopoverEntry(NOVA_CONVERSA, StarsonicIcons.Chat, "chat-menu-nova") {
                aberto = false
                onNovaConversa()
            }
            PopoverEntry(NOVO_GRUPO, StarsonicIcons.Group, "chat-menu-grupo") {
                aberto = false
                onNovoGrupo()
            }
        }
    }
}

// Uma conversa da lista (o .linha do quadro), um botão inteiro: o avatar, o nome e a prévia, e a hora com o número de
// não lidas embaixo dela (lido "2 mensagens não lidas"); com não lidas, a prévia e a hora em destaque.
@Composable
private fun LinhaDaConversa(c: Conversa, eu: Long, agora: Long, last: Boolean, onAbrir: (Long) -> Unit) {
    val colors = LocalStarsonicColors.current
    val nova = c.naoLidas > 0
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onAbrir(c.id) }
            .testTag("conversa-${c.id}")
            .then(if (last) Modifier else Modifier.bottomLine(colors.border))
            .padding(top = 12.dp, bottom = if (last) 12.dp else 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (c.tipo == TipoDaConversa.GRUPO) {
            AvatarDoGrupo()
        } else {
            Avatar(initials(c.com?.nome.orEmpty()), size = AVATAR, letters = 14.sp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                nomeDaConversa(c),
                style = Nome,
                color = colors.textStrong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                previa(c, eu),
                style = if (nova) PreviaNova else Previa,
                color = if (nova) colors.text else colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                horaDaLista(c.atualizadaEm, agora),
                style = if (nova) HoraNova else Hora,
                color = if (nova) colors.textStrong else colors.textMuted,
                maxLines = 1,
            )
            if (nova) CountBadge(c.naoLidas.toString(), readAs = mensagensNaoLidas(c.naoLidas))
        }
    }
}

// O avatar de um grupo: o ícone do grupo no círculo do gradiente da marca. É enfeite: o nome vem ao lado.
@Composable
private fun AvatarDoGrupo() {
    Box(
        Modifier
            .size(AVATAR)
            .background(Starsonic.BrandGradient, CircleShape)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Icon(StarsonicIcons.Group, contentDescription = null, tint = Starsonic.White, modifier = Modifier.size(20.dp))
    }
}

// O aviso do chat da pessoa em outro computador (o .aviso-topo do quadro), com o computador, o texto do PC e o ×.
@Composable
private fun AvisoDoComputador(computador: String, onFechar: () -> Unit) {
    val colors = LocalStarsonicColors.current
    Row(
        Modifier
            .padding(start = 20.dp, top = 12.dp, end = 20.dp)
            .fillMaxWidth()
            .background(colors.iconTile, RoundedCornerShape(14.dp))
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .testTag("chat-aviso-computador")
            .padding(start = 14.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            StarsonicIcons.Monitor,
            contentDescription = null,
            tint = colors.textStrong,
            modifier = Modifier.padding(top = 1.dp).size(18.dp),
        )
        Text(
            computadorNovo(computador),
            style = TextoDoAviso,
            color = colors.textStrong,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .size(24.dp)
                .clickable(role = Role.Button, onClick = onFechar)
                .semantics { contentDescription = FECHAR_O_AVISO },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                StarsonicIcons.Close,
                contentDescription = null,
                tint = colors.textStrong,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

// A aba sem a lista (o vazio do quadro): o quadrado do chat, o [titulo] (sem a ligação, nenhum), o [texto] e o botão
// ciano ([botao], etiqueta [tag]), no meio; com a letra grande, rola.
@Composable
private fun Vazio(
    titulo: String?,
    texto: String,
    botao: String,
    tag: String,
    onBotao: () -> Unit,
    modifier: Modifier,
) {
    val colors = LocalStarsonicColors.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val area = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = area)
                .padding(horizontal = 36.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconTile(StarsonicIcons.Chat, size = 64.dp, corner = 20.dp, iconSize = 28.dp)
            if (titulo != null) {
                Text(
                    titulo,
                    style = TituloDoVazio,
                    color = colors.textStrong,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp).semantics { heading() },
                )
            }
            Text(texto, style = TextoDoVazio, color = colors.textMuted, textAlign = TextAlign.Center)
            CyanButton(
                botao,
                tag = tag,
                size = ButtonSize.Large,
                modifier = Modifier.padding(top = 10.dp),
                onClick = onBotao,
            )
        }
    }
}

private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

// O avatar das conversas (o .av do quadro).
private val AVATAR = 44.dp

private val Base = TextStyle(
    fontFamily = PlusJakartaSans,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

// .busca, .faixa, .secao e .aviso-topo
private val TextoDaBusca = Base.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 1.3.em)
private val TextoDaFaixa = Base.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.35.em)
private val Secao = Base.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.14.em)
private val TextoDoAviso = Base.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.45.em)

// .nome, .sub e .hora-lista de uma conversa (com não lidas, a .linha.nova)
private val Nome = Base.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Bold, lineHeight = 1.25.em)
private val Previa = Base.copy(fontSize = 13.5.sp, lineHeight = 1.3.em)
private val PreviaNova = Previa.copy(fontWeight = FontWeight.SemiBold)
private val Hora = Base.copy(fontSize = 12.sp, lineHeight = 1.2.em)
private val HoraNova = Hora.copy(fontWeight = FontWeight.Bold)

// O título e o texto do vazio
private val TituloDoVazio =
    Base.copy(fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em, lineHeight = 1.25.em)
private val TextoDoVazio = Base.copy(fontSize = 14.sp, lineHeight = 1.55.em)
