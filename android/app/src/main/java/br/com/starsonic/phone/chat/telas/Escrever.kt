package br.com.starsonic.phone.chat.telas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import br.com.starsonic.phone.chat.ANEXAR
import br.com.starsonic.phone.chat.ARQUIVO_DO_CLIPE
import br.com.starsonic.phone.chat.AnexoEscolhido
import br.com.starsonic.phone.chat.ENVIAR
import br.com.starsonic.phone.chat.FOTO_DA_GALERIA
import br.com.starsonic.phone.chat.TIRAR_FOTO
import br.com.starsonic.phone.chat.ehFoto
import br.com.starsonic.phone.chat.faltam
import br.com.starsonic.phone.chat.semDirecao
import br.com.starsonic.phone.chat.tirarOAnexo
import br.com.starsonic.phone.ui.IconTile
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.Starsonic
import br.com.starsonic.phone.ui.StarsonicIcons
import br.com.starsonic.phone.ui.isDark

// O escrever da conversa (o .compositor dos quadros 8 a 11; o Escrever.tsx e a Anexos.tsx do PC) e a folha do clipe
// (o quadro 10).

/** As três opções do clipe (o quadro 10): a galeria, a câmera e os arquivos do Android. */
enum class OpcaoDoClipe { GALERIA, CAMERA, ARQUIVO }

/**
 * O escrever (etiqueta escrever): os [anexos] em cima do campo (anexo-<n>, cada um com o × "Tirar <nome>",
 * anexo-tirar-<n>, que chama [onTirarAnexo]); o clipe ("Anexar um arquivo ou uma foto", clipe, [onClipe]); o campo de
 * várias linhas ([rotulo] para o leitor de tela, a [dica] no vazio), em que o Enter do teclado pula linha, com até
 * 4.000 pontos de código e o "Faltam N" a partir de 200 (escrever-faltam); e o Enviar (enviar), que só vale com texto
 * (não só de espaços) ou com anexo: ele chama [onEnviar] com o texto e limpa o campo.
 */
@Composable
internal fun Escrever(
    rotulo: String,
    dica: String,
    anexos: List<AnexoEscolhido>,
    onClipe: () -> Unit,
    onTirarAnexo: (Int) -> Unit,
    onEnviar: (String) -> Unit,
) {
    val colors = LocalStarsonicColors.current
    var texto by rememberSaveable { mutableStateOf("") }
    val falta = restam(texto)
    val vale = texto.isNotBlank() || anexos.isNotEmpty()
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .linhaEmCima(colors.border)
            .navigationBarsPadding()
            .padding(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (anexos.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                anexos.forEachIndexed { n, anexo -> AnexoEmCima(n, anexo, onTirarAnexo) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            Clipe(onClipe, Modifier.padding(bottom = 1.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (falta <= FALTAM_A_PARTIR_DE) {
                    Text(
                        faltam(falta),
                        style = Faltam,
                        color = colors.textMuted,
                        modifier = Modifier.align(Alignment.End).padding(end = 12.dp).testTag("escrever-faltam"),
                    )
                }
                Campo(texto, { texto = noCampo(it) }, rotulo, dica)
            }
            Enviar(vale) {
                onEnviar(texto)
                texto = ""
            }
        }
    }
}

/**
 * A folha do clipe (o .folha do quadro 10), por cima da tela toda, com o véu atrás: a alça e as três opções
 * (clipe-galeria, clipe-camera e clipe-arquivo), que chamam [onEscolher]. Um toque no véu chama [onFechar].
 */
@Composable
internal fun BoxScope.FolhaDoClipe(onEscolher: (OpcaoDoClipe) -> Unit, onFechar: () -> Unit) {
    val colors = LocalStarsonicColors.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Starsonic.Navy950.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onFechar() } },
    )
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .dropShadow(FormaDaFolha, SombraDaFolha)
            .clip(FormaDaFolha)
            .background(colors.popover)
            // Um toque na folha fica nela: o véu de baixo não fecha.
            .pointerInput(Unit) {}
            .semantics { paneTitle = ANEXAR }
            .navigationBarsPadding()
            .padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = 26.dp),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 12.dp)
                .size(width = 36.dp, height = 4.dp)
                .background(colors.border, RoundedCornerShape(2.dp)),
        )
        OpcaoDaFolha(FOTO_DA_GALERIA, StarsonicIcons.Image, "clipe-galeria") { onEscolher(OpcaoDoClipe.GALERIA) }
        OpcaoDaFolha(TIRAR_FOTO, StarsonicIcons.Camera, "clipe-camera") { onEscolher(OpcaoDoClipe.CAMERA) }
        OpcaoDaFolha(ARQUIVO_DO_CLIPE, StarsonicIcons.File, "clipe-arquivo") { onEscolher(OpcaoDoClipe.ARQUIVO) }
    }
}

// Uma opção da folha (o .folha-item do quadro): 60 dp, o quadrado do ícone e o texto.
@Composable
private fun OpcaoDaFolha(texto: String, icone: ImageVector, tag: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icone, size = 44.dp, corner = 14.dp, iconSize = 20.dp)
        Text(texto, style = OpcaoDoClipeTexto, color = LocalStarsonicColors.current.text)
    }
}

// O campo de escrever (o .escreva do quadro): a pílula de 44 dp que cresce até 5 linhas (depois, rola por dentro), com
// o contorno ciano no foco e a [dica] no vazio.
@Composable
private fun Campo(texto: String, onTexto: (String) -> Unit, rotulo: String, dica: String) {
    val colors = LocalStarsonicColors.current
    val interacoes = remember { MutableInteractionSource() }
    val focado by interacoes.collectIsFocusedAsState()
    BasicTextField(
        value = texto,
        onValueChange = onTexto,
        textStyle = TextoDoCampo.copy(color = colors.text),
        cursorBrush = SolidColor(Starsonic.Cyan),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        minLines = 1,
        maxLines = LINHAS_DO_CAMPO,
        interactionSource = interacoes,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = rotulo }
            .testTag("escrever"),
        decorationBox = { campo ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .background(colors.field, FormaDoCampo)
                    .border(1.dp, if (focado) Starsonic.Cyan else colors.border, FormaDoCampo)
                    .padding(horizontal = 17.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (texto.isEmpty()) {
                    Text(
                        dica,
                        style = TextoDoCampo,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                campo()
            }
        },
    )
}

// O clipe (o .clipe do quadro): o redondo de 42 dp com o contorno (mais claro no escuro).
@Composable
private fun Clipe(onClick: () -> Unit, modifier: Modifier) {
    val colors = LocalStarsonicColors.current
    val contorno = if (colors.isDark) Color.White.copy(alpha = 0.28f) else colors.border
    Box(
        modifier
            .size(42.dp)
            .clip(CircleShape)
            .border(1.5.dp, contorno, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = ANEXAR }
            .testTag("clipe"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            StarsonicIcons.Paperclip,
            contentDescription = null,
            tint = colors.textStrong,
            modifier = Modifier.size(18.dp),
        )
    }
}

// O Enviar (o .enviar do quadro): o redondo ciano de 44 dp com a seta; desligado sem texto e sem anexo ([vale]).
@Composable
private fun Enviar(vale: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Starsonic.Cyan)
            .clickable(enabled = vale, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = ENVIAR }
            .testTag("enviar"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(StarsonicIcons.Send, contentDescription = null, tint = Starsonic.OnCyan, modifier = Modifier.size(18.dp))
    }
}

// Um anexo em cima do campo (o .anexo do quadro 11): o quadradinho (a foto, ou a folha de um arquivo), o nome com as
// reticências e o × no canto.
@Composable
private fun AnexoEmCima(n: Int, anexo: AnexoEscolhido, onTirar: (Int) -> Unit) {
    val colors = LocalStarsonicColors.current
    val nome = semDirecao(anexo.nome)
    val foto = ehFoto(anexo.tipo)
    Box(Modifier.semantics(mergeDescendants = true) {}.testTag("anexo-$n")) {
        Row(
            Modifier
                .heightIn(min = 56.dp)
                .widthIn(max = 172.dp)
                .background(colors.field, FormaDoAnexo)
                .border(1.dp, colors.border, FormaDoAnexo)
                .padding(start = 6.dp, end = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .then(if (foto) Modifier.background(FundoDaFoto) else Modifier.background(colors.iconTile)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (foto) StarsonicIcons.Image else StarsonicIcons.File,
                    contentDescription = null,
                    tint = if (foto) Starsonic.Muted else colors.icon,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(nome, style = NomeDoAnexo, color = colors.textStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 6.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(colors.textStrong)
                .clickable(role = Role.Button) { onTirar(n) }
                .semantics { contentDescription = tirarOAnexo(nome) }
                .testTag("anexo-tirar-$n"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                StarsonicIcons.Close,
                contentDescription = null,
                tint = colors.surface,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

// A linha de 1 dp na cor [cor] em cima do elemento (o border-top do .compositor).
internal fun Modifier.linhaEmCima(cor: Color): Modifier = drawBehind {
    drawRect(cor, size = Size(size.width, 1.dp.toPx()))
}

// O campo cresce até 5 linhas (o max-height do PC).
private const val LINHAS_DO_CAMPO = 5

private val FormaDoCampo = RoundedCornerShape(22.dp)
private val FormaDoAnexo = RoundedCornerShape(14.dp)
private val FormaDaFolha = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)

// A sombra da folha (0 -18px 40px -12px rgba(7, 11, 24, .35)).
private val SombraDaFolha = Shadow(
    radius = 40.dp,
    color = Starsonic.Navy950.copy(alpha = 0.35f),
    spread = (-12).dp,
    offset = DpOffset(0.dp, (-18).dp),
)

private val Base = TextStyle(
    fontFamily = PlusJakartaSans,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

// .escreva, o "Faltam" (o .escrever-faltam do PC), .anexo e .folha-item
private val TextoDoCampo = Base.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium, lineHeight = 1.45.em)
private val Faltam = Base.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.3.em)
private val NomeDoAnexo = Base.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold, lineHeight = 1.3.em)
private val OpcaoDoClipeTexto = Base.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.3.em)
