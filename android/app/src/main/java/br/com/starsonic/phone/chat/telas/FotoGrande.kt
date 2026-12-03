package br.com.starsonic.phone.chat.telas

import android.graphics.ImageDecoder
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import br.com.starsonic.phone.chat.ARQUIVO_EXPIRADO
import br.com.starsonic.phone.chat.Arquivo
import br.com.starsonic.phone.chat.COMPARTILHAR
import br.com.starsonic.phone.chat.ChatSessao
import br.com.starsonic.phone.chat.FECHAR
import br.com.starsonic.phone.chat.Mensagem
import br.com.starsonic.phone.chat.Resultado
import br.com.starsonic.phone.chat.SALVAR
import br.com.starsonic.phone.chat.semDirecao
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.StarsonicColors
import br.com.starsonic.phone.ui.StarsonicIcons
import java.io.File
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A foto grande (o quadro 13), por cima da conversa, sem estado da sessão: a foto da [mensagem] em tela cheia, dentro
 * do app, no fundo preto. No alto, o fechar (foto-fechar, "Fechar", [onFechar]), o nome da foto (sem as marcas de
 * direção) e "<quem mandou> · <dia>, <hora>" ([linhaDaFoto], para a pessoa [eu], vista em [agora]); no meio, a [foto]
 * (null enquanto ela não veio: o ícone, com "Arquivo expirado" na expirada); embaixo, o "Salvar" (foto-salvar,
 * [onSalvar]) e o "Compartilhar" (foto-compartilhar, [onCompartilhar]).
 */
@Composable
fun FotoGrandeConteudo(
    mensagem: Mensagem,
    eu: Long,
    agora: Long,
    foto: ImageBitmap?,
    onFechar: () -> Unit,
    onSalvar: () -> Unit,
    onCompartilhar: () -> Unit,
    toast: ToastDoChat = rememberToastDoChat(),
) {
    val a = mensagem.arquivo
    val nome = semDirecao(a?.nome.orEmpty())
    // Um toque na foto fica nela: a conversa embaixo não o recebe.
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {}) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(start = 8.dp, top = 16.dp, end = 14.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onFechar)
                        .semantics { contentDescription = FECHAR }
                        .testTag("foto-fechar"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        StarsonicIcons.Close,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        nome,
                        style = NomeNoTopo,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        linhaDaFoto(mensagem, eu, agora, ZoneId.systemDefault()),
                        style = SubNoTopo,
                        color = StarsonicColors.Dark.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (foto != null) {
                    Image(
                        foto,
                        contentDescription = nome,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            StarsonicIcons.Image,
                            contentDescription = null,
                            tint = StarsonicColors.Dark.textMuted,
                            modifier = Modifier.size(40.dp),
                        )
                        if (a?.expirado == true) {
                            Text(ARQUIVO_EXPIRADO, style = Espera, color = StarsonicColors.Dark.textMuted)
                        }
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                BotaoBranco(SALVAR, StarsonicIcons.Download, "foto-salvar", onSalvar)
                BotaoBranco(COMPARTILHAR, StarsonicIcons.ShareNodes, "foto-compartilhar", onCompartilhar)
            }
        }
        AvisoDoChat(
            toast,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 92.dp),
        )
    }
}

/**
 * A foto grande da [mensagem] da [sessao]: a foto baixada para a pasta da pessoa ([ChatSessao.arquivo]) e lida, fora da
 * thread principal, no tamanho da tela (de pé, pela orientação do Exif). A falha com texto vira o aviso ([toast]), e o
 * 410 deixa a mensagem expirada. O "Salvar" é o da conversa ([onSalvar]); o "Compartilhar" abre a lista de apps do
 * Android com a foto da pasta.
 */
@Composable
internal fun FotoGrande(
    sessao: ChatSessao,
    mensagem: Mensagem,
    eu: Long,
    agora: Long,
    toast: ToastDoChat,
    onFechar: () -> Unit,
    onSalvar: (Arquivo) -> Unit,
) {
    val a = mensagem.arquivo ?: return
    val context = LocalContext.current
    val escopo = rememberCoroutineScope()
    val tela = LocalWindowInfo.current.containerSize
    val foto by produceState<ImageBitmap?>(null, a.id) {
        when (val r = sessao.arquivo(a)) {
            is Resultado.Ok -> value = withContext(Dispatchers.IO) { fotoParaATela(r.valor, tela.width, tela.height) }
            is Resultado.Falha -> r.texto?.let(toast::mostrar)
        }
    }
    FotoGrandeConteudo(
        mensagem,
        eu,
        agora,
        foto,
        onFechar = onFechar,
        onSalvar = { onSalvar(a) },
        onCompartilhar = {
            escopo.launch {
                when (val r = sessao.arquivo(a)) {
                    is Resultado.Ok -> compartilhar(context, r.valor, tipoParaOAndroid(a))
                    is Resultado.Falha -> r.texto?.let(toast::mostrar)
                }
            }
        },
        toast = toast,
    )
}

// Um botão de contorno branco da foto grande (o .botao-branco do quadro): 46 dp, o ícone e o texto.
@Composable
private fun BotaoBranco(texto: String, icone: ImageVector, tag: String, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 46.dp)
            .clip(CircleShape)
            .border(1.5.dp, Color.White.copy(alpha = 0.28f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 21.5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icone, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(texto, style = TextoDoBotao, color = Color.White)
    }
}

// A foto do [arquivo] lida para uma tela de [largura] × [altura] pixels ([amostraDaFoto]), já de pé: o ImageDecoder
// segue a orientação do Exif. null: ela não se lê (ou não cabe na memória).
private fun fotoParaATela(arquivo: File, largura: Int, altura: Int): ImageBitmap? = try {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(arquivo)) { decodificador, info, _ ->
        decodificador.setTargetSampleSize(amostraDaFoto(info.size.width, info.size.height, largura, altura))
    }.asImageBitmap()
} catch (_: Exception) {
    null
} catch (_: OutOfMemoryError) {
    null
}

private val Base = TextStyle(
    fontFamily = PlusJakartaSans,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

// .botao-branco do quadro e a espera da foto (o .foto-grande-espera do PC)
private val TextoDoBotao = Base.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Bold, lineHeight = 1.2.em)
private val Espera = Base.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.4.em)
