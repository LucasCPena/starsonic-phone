package br.com.starsonic.phone.chat.telas

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import br.com.starsonic.phone.chat.ARQUIVO_EXPIRADO
import br.com.starsonic.phone.chat.AnexoEscolhido
import br.com.starsonic.phone.chat.Arquivo
import br.com.starsonic.phone.chat.ENVIANDO
import br.com.starsonic.phone.chat.EstadoDoEnvio
import br.com.starsonic.phone.chat.Mensagem
import br.com.starsonic.phone.chat.NAO_ENVIADA
import br.com.starsonic.phone.chat.Pendente
import br.com.starsonic.phone.chat.SALVAR
import br.com.starsonic.phone.chat.TENTAR_DE_NOVO
import br.com.starsonic.phone.chat.VOCE
import br.com.starsonic.phone.chat.abrirAFoto
import br.com.starsonic.phone.chat.abrirOArquivo
import br.com.starsonic.phone.chat.ehFoto
import br.com.starsonic.phone.chat.ehPacote
import br.com.starsonic.phone.chat.nomeDaPessoa
import br.com.starsonic.phone.chat.semDirecao
import br.com.starsonic.phone.chat.tamanhoDoArquivo
import br.com.starsonic.phone.chat.tipoDoArquivo
import br.com.starsonic.phone.main.clockTime
import br.com.starsonic.phone.ui.ButtonSize
import br.com.starsonic.phone.ui.CssLinearGradient
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.OutlineButton
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.Starsonic
import br.com.starsonic.phone.ui.StarsonicColors
import br.com.starsonic.phone.ui.StarsonicIcons
import br.com.starsonic.phone.ui.isDark
import kotlin.math.roundToInt

// Os balões da conversa (os quadros 8, 9, 12, 16, 20 e 21; a Balao.tsx do PC), nas cores do chat.css do quadro: os
// meus à direita (blue com o texto branco no claro; cyan com o texto on-cyan no escuro) e os dos outros à esquerda, no
// card com a borda; embaixo de cada um, a hora. Todo nome de arquivo vai sem as marcas de direção (semDirecao). Cada
// balão é lido junto pelo leitor de tela, com quem mandou antes do texto quando a tela não o mostra (o sr-only do PC):
// "Você" nos meus e, na conversa a dois, o nome do outro.

/** O separador do dia (o .dia do quadro): a pílula no meio, com "Hoje", "Ontem" ou a data. */
@Composable
internal fun SeparadorDoDia(texto: String) {
    val colors = LocalStarsonicColors.current
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Text(
            texto,
            style = Dia,
            color = colors.textMuted,
            modifier = Modifier
                .background(colors.card, CircleShape)
                .border(1.dp, colors.border, CircleShape)
                .padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

/** Um aviso de grupo (o .aviso-grupo do quadro), no meio, em até 86% da largura. Etiqueta mensagem-<id>. */
@Composable
internal fun AvisoNaConversa(aviso: ItemDaConversa.AvisoDoGrupo) {
    Box(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
        Text(
            aviso.texto,
            style = Aviso,
            color = LocalStarsonicColors.current.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.larguraMaxima(LARGURA_DO_AVISO).testTag("mensagem-${aviso.id}"),
        )
    }
}

/**
 * Uma mensagem (etiqueta mensagem-<id>): o nome de quem mandou em cima, quando o item pede; o texto, a foto (a
 * miniatura, que [miniatura] traz, ou o quadro com o ícone e o nome; o toque abre a foto grande, [onAbrirFoto]) ou o
 * arquivo; e a hora. O arquivo tem o quadrado, o nome e "tamanho · tipo": o toque abre ([onAbrirArquivo]), e os dos
 * outros têm o "Salvar" ([onSalvarArquivo]); o pacote de instalação ([ehPacote]) só salva, também no toque; o expirado
 * mostra "Arquivo expirado" e não tem toque.
 */
@Composable
internal fun BalaoDaMensagem(
    item: ItemDaConversa.DaMensagem,
    miniatura: suspend (Arquivo) -> ImageBitmap?,
    onAbrirFoto: (Long) -> Unit,
    onAbrirArquivo: (Arquivo) -> Unit,
    onSalvarArquivo: (Arquivo) -> Unit,
) {
    val m = item.mensagem
    val autor = m.autor
    val quem = when {
        item.minha -> VOCE
        item.mostraAutor -> null
        else -> autor?.let(::nomeDaPessoa)
    }
    NoLado(item.minha, "mensagem-${m.id}", quem) {
        if (item.mostraAutor && autor != null) {
            Text(
                nomeDaPessoa(autor),
                style = Autor,
                color = corDoAutor(LocalStarsonicColors.current),
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        val a = m.arquivo
        when {
            a != null && a.foto -> BalaoDaFoto(m, a, item.minha, miniatura) { onAbrirFoto(m.id) }
            a != null -> BalaoDoArquivo(m, a, item.minha, onAbrirArquivo, onSalvarArquivo)
            else -> BalaoDeTexto(m.texto.orEmpty(), item.minha)
        }
        Hora(clockTime(m.criadaEm))
    }
}

/**
 * Uma minha que ainda não chegou ao servidor (etiqueta pendente-<idLocal>): o texto, ou o anexo como ele vai aparecer
 * (a foto no quadro, o arquivo com o tamanho, quando o app o diz, e o tipo); embaixo, "Enviando…" no lugar da hora, ou
 * "Não enviada · Tentar de novo" (pendente-tentar-<idLocal>, que chama [onTentarDeNovo]), com o texto apagado.
 */
@Composable
internal fun BalaoDoPendente(pendente: Pendente, onTentarDeNovo: (String) -> Unit) {
    val falhou = pendente.estado == EstadoDoEnvio.NAO_ENVIADA
    NoLado(minha = true, tag = "pendente-${pendente.idLocal}", quem = VOCE) {
        val anexo = pendente.anexo
        when {
            anexo == null -> BalaoDeTexto(pendente.texto.orEmpty(), minha = true, apagado = falhou)
            ehFoto(anexo.tipo) -> QuadroDaFoto(semDirecao(anexo.nome), null, formaDoBalao(minha = true))
            else -> ArquivoQueVai(anexo)
        }
        if (falhou) NaoEnviada(pendente.idLocal, onTentarDeNovo) else Hora(ENVIANDO)
    }
}

/**
 * Até [fracao] da largura que o pai dá (o max-width do quadro): o conteúdo fica com o tamanho dele, no lugar que o pai
 * escolher.
 */
internal fun Modifier.larguraMaxima(fracao: Float): Modifier = layout { medivel, limites ->
    val maxima = if (limites.hasBoundedWidth) (limites.maxWidth * fracao).roundToInt() else limites.maxWidth
    val colocavel = medivel.measure(limites.copy(minWidth = 0, maxWidth = maxima))
    layout(colocavel.width, colocavel.height) { colocavel.placeRelative(0, 0) }
}

// O balão no lado dele (o .msg do quadro): até 80% da largura, à direita (a minha) ou à esquerda, com as partes uma
// embaixo da outra, 3 dp entre elas. Lido junto pelo leitor de tela, com [quem] antes (null: a tela já mostra quem).
@Composable
private fun NoLado(minha: Boolean, tag: String, quem: String?, conteudo: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (minha) Alignment.TopEnd else Alignment.TopStart) {
        Column(
            Modifier
                .larguraMaxima(LARGURA_DO_BALAO)
                .semantics(mergeDescendants = true) { if (quem != null) text = AnnotatedString(quem) }
                .testTag(tag),
            horizontalAlignment = if (minha) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(3.dp),
            content = conteudo,
        )
    }
}

// O texto num balão (o .balao do quadro), com as quebras de linha dele; apagado ([apagado]) na minha que não foi.
@Composable
private fun BalaoDeTexto(texto: String, minha: Boolean, apagado: Boolean = false) {
    val cores = coresDoBalao(minha)
    Text(
        texto,
        style = if (minha && LocalStarsonicColors.current.isDark) TextoMeuNoEscuro else TextoDoBalao,
        color = cores.texto,
        modifier = Modifier
            .alpha(if (apagado) APAGADO else 1f)
            .fundoDoBalao(minha, cores)
            .padding(horizontal = 13.dp, vertical = 9.dp),
    )
}

// A foto num balão (o .foto do quadro): a miniatura, de 220 dp de largura na proporção dela (até 280 de altura), ou,
// enquanto ela não vem (e sem ela), o quadro com o ícone e o nome. O toque abre a foto grande; a expirada não abre.
@Composable
private fun BalaoDaFoto(
    m: Mensagem,
    a: Arquivo,
    minha: Boolean,
    miniatura: suspend (Arquivo) -> ImageBitmap?,
    onAbrir: () -> Unit,
) {
    val nome = semDirecao(a.nome)
    val forma = formaDoBalao(minha)
    if (a.expirado) {
        QuadroDaFoto(nome, ARQUIVO_EXPIRADO, forma, Modifier.alpha(EXPIRADO))
        return
    }
    val imagem by produceState<ImageBitmap?>(null, a.id, a.miniatura) { value = miniatura(a) }
    Box(
        Modifier
            .clip(forma)
            .clickable(role = Role.Button, onClick = onAbrir)
            .semantics { contentDescription = abrirAFoto(nome) }
            .testTag("foto-${m.id}"),
    ) {
        val pronta = imagem
        if (pronta != null && pronta.width > 0 && pronta.height > 0) {
            val altura = minOf(ALTURA_MAXIMA_DA_FOTO.value, LARGURA_DA_FOTO.value * pronta.height / pronta.width)
            Image(
                pronta,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(LARGURA_DA_FOTO, altura.dp),
            )
        } else {
            QuadroDaFoto(nome, null, forma)
        }
    }
}

// O quadro de uma foto sem a miniatura (o .foto do quadro): 220 × 150, o degradê, o ícone e o nome (até duas linhas)
// e, numa expirada, "Arquivo expirado".
@Composable
private fun QuadroDaFoto(nome: String, linha: String?, forma: Shape, modifier: Modifier = Modifier) {
    Column(
        modifier
            .size(LARGURA_DA_FOTO, ALTURA_DO_QUADRO)
            .clip(forma)
            .background(FundoDaFoto)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(StarsonicIcons.Image, contentDescription = null, tint = Starsonic.Muted, modifier = Modifier.size(28.dp))
        Text(
            nome,
            style = NomeNaFoto,
            color = Starsonic.Muted,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (linha != null) Text(linha, style = NomeNaFoto, color = Starsonic.Muted, textAlign = TextAlign.Center)
    }
}

// Um arquivo num balão (o .arquivo do quadro 12): a linha com o quadrado, o nome, "tamanho · tipo" e o ícone de abrir
// (o toque abre; no pacote, salva; no expirado, nada), e embaixo o "Salvar", nos dos outros.
@Composable
private fun BalaoDoArquivo(
    m: Mensagem,
    a: Arquivo,
    minha: Boolean,
    onAbrir: (Arquivo) -> Unit,
    onSalvar: (Arquivo) -> Unit,
) {
    val cores = coresDoBalao(minha)
    val nome = semDirecao(a.nome)
    val tamanho = tamanhoDoArquivo(a.tamanho)
    val pacote = ehPacote(a.nome, a.tipo)
    val toque = when {
        a.expirado -> Modifier
        pacote -> Modifier.clickable(role = Role.Button, onClickLabel = SALVAR) { onSalvar(a) }
        else -> Modifier
            .clickable(role = Role.Button) { onAbrir(a) }
            .semantics { contentDescription = abrirOArquivo(nome, tamanho) }
    }
    Column(
        Modifier
            .width(LARGURA_DO_ARQUIVO)
            .alpha(if (a.expirado) EXPIRADO else 1f)
            .fundoDoBalao(minha, cores)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LinhaDoArquivo(
            nome,
            if (a.expirado) ARQUIVO_EXPIRADO else "$tamanho · ${tipoDoArquivo(a)}",
            minha,
            abre = !a.expirado && !pacote,
            modifier = toque,
        )
        if (!minha && !a.expirado) {
            OutlineButton(
                SALVAR,
                tag = "arquivo-salvar-${m.id}",
                icon = StarsonicIcons.Download,
                size = ButtonSize.Pill,
            ) { onSalvar(a) }
        }
    }
}

// O arquivo de uma minha que ainda não foi (o ArquivoQueVai do PC): como ele vai aparecer, sem o toque; o tamanho só
// quando o app o diz.
@Composable
private fun ArquivoQueVai(anexo: AnexoEscolhido) {
    val nome = semDirecao(anexo.nome)
    val tipo = tipoDoArquivo(Arquivo("", anexo.nome, anexo.tipo, maxOf(0, anexo.tamanho), false, false, false))
    val linha = if (anexo.tamanho >= 0) "${tamanhoDoArquivo(anexo.tamanho)} · $tipo" else tipo
    Column(
        Modifier
            .width(LARGURA_DO_ARQUIVO)
            .fundoDoBalao(minha = true, coresDoBalao(minha = true))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        LinhaDoArquivo(nome, linha, minha = true, abre = false, modifier = Modifier)
    }
}

// A linha de um arquivo (o .arquivo-linha do quadro): o quadrado com a folha, o nome (com as reticências) e a linha de
// baixo, e o ícone de abrir quando o toque abre ([abre]).
@Composable
private fun LinhaDoArquivo(nome: String, linha: String, minha: Boolean, abre: Boolean, modifier: Modifier) {
    val colors = LocalStarsonicColors.current
    val cores = coresDoBalao(minha)
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(if (minha) cores.quadrado else colors.iconTile, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                StarsonicIcons.File,
                contentDescription = null,
                tint = if (minha) cores.texto else colors.icon,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nome, style = NomeDoArquivo, color = cores.texto, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(linha, style = SubDoArquivo, color = cores.sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (abre) {
            Icon(
                StarsonicIcons.OpenExternal,
                contentDescription = null,
                tint = if (minha) cores.texto else colors.icon,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

// A hora embaixo do balão (o .hora do quadro), ou "Enviando…".
@Composable
private fun Hora(texto: String) {
    Text(
        texto,
        style = HoraDoBalao,
        color = LocalStarsonicColors.current.textMuted,
        modifier = Modifier.padding(horizontal = 6.dp),
    )
}

// "Não enviada · Tentar de novo" (o .falhou do quadro 16): o alerta, o texto e o Tentar de novo sublinhado.
@Composable
private fun NaoEnviada(idLocal: String, onTentarDeNovo: (String) -> Unit) {
    val colors = LocalStarsonicColors.current
    Row(
        Modifier.padding(end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(StarsonicIcons.AlertCircle, contentDescription = null, tint = colors.text, modifier = Modifier.size(14.dp))
        Text(NAO_ENVIADA, style = Falha, color = colors.text)
        Text("·", style = Falha, color = colors.text, modifier = Modifier.clearAndSetSemantics {})
        Text(
            TENTAR_DE_NOVO,
            style = Tentar,
            color = colors.textStrong,
            modifier = Modifier
                .clickable(role = Role.Button) { onTentarDeNovo(idLocal) }
                .testTag("pendente-tentar-$idLocal"),
        )
    }
}

// As cores de um balão (o chat.css do quadro): o [fundo], o [texto], a linha de baixo do arquivo ([sub]), o quadrado do
// arquivo ([quadrado], só nos meus) e a [borda] (só nos dos outros).
private class CoresDoBalao(
    val fundo: Color,
    val texto: Color,
    val sub: Color,
    val quadrado: Color,
    val borda: Color?,
)

@Composable
private fun coresDoBalao(minha: Boolean): CoresDoBalao {
    val colors = LocalStarsonicColors.current
    return when {
        !minha -> CoresDoBalao(colors.card, colors.text, colors.textMuted, colors.iconTile, colors.border)
        colors.isDark -> CoresDoBalao(
            Starsonic.Cyan,
            Starsonic.OnCyan,
            Starsonic.OnCyan,
            Starsonic.OnCyan.copy(alpha = 0.12f),
            null,
        )
        else -> CoresDoBalao(
            Starsonic.Blue,
            Starsonic.White,
            StarsonicColors.Dark.textMuted,
            Starsonic.White.copy(alpha = 0.12f),
            null,
        )
    }
}

// O nome de quem mandou (o .quem do quadro): o ciano escuro no claro, o branco no escuro.
private fun corDoAutor(colors: StarsonicColors): Color = if (colors.isDark) colors.textStrong else Starsonic.CyanDark

// A forma de um balão: os cantos de 18 dp, menos o de baixo do lado de quem mandou (6 dp).
internal fun formaDoBalao(minha: Boolean): Shape =
    if (minha) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 6.dp, bottomStart = 18.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 6.dp)
    }

// O fundo de um balão na forma dele, com a borda nos dos outros.
private fun Modifier.fundoDoBalao(minha: Boolean, cores: CoresDoBalao): Modifier {
    val forma = formaDoBalao(minha)
    val comFundo = background(cores.fundo, forma)
    return if (cores.borda != null) comFundo.border(1.dp, cores.borda, forma) else comFundo
}

// O balão vai até 80% da largura (o .msg do quadro), e o aviso de grupo até 86%.
private const val LARGURA_DO_BALAO = 0.8f
private const val LARGURA_DO_AVISO = 0.86f

// A opacidade da minha que não foi (o .apagada) e a do expirado (o .arquivo.expirado).
private const val APAGADO = 0.72f
private const val EXPIRADO = 0.6f

// A foto (o .foto do quadro e o .balao-foto img do PC) e o arquivo (o .arquivo).
private val LARGURA_DA_FOTO: Dp = 220.dp
private val ALTURA_DO_QUADRO: Dp = 150.dp
private val ALTURA_MAXIMA_DA_FOTO: Dp = 280.dp
private val LARGURA_DO_ARQUIVO: Dp = 262.dp

/** O degradê do lugar de uma foto (o .foto e o .anexo-mini do quadro). */
internal val FundoDaFoto = CssLinearGradient(135f, listOf(0f to Color(0xFFDFE5F1), 1f to Color(0xFFC9D3E6)))

private val Base = TextStyle(
    fontFamily = PlusJakartaSans,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

// .dia, .aviso-grupo, .quem, .balao (o meu no escuro em 500) e .hora
private val Dia = Base.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Bold, lineHeight = 1.3.em)
private val Aviso = Base.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.4.em)
private val Autor = Base.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 1.3.em)
private val TextoDoBalao = Base.copy(fontSize = 14.5.sp, lineHeight = 1.45.em)
private val TextoMeuNoEscuro = TextoDoBalao.copy(fontWeight = FontWeight.Medium)
private val HoraDoBalao = Base.copy(fontSize = 11.sp, lineHeight = 1.3.em)

// .foto (o nome no quadro), .arquivo-nome e .arquivo-sub
private val NomeNaFoto = Base.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.35.em)
private val NomeDoArquivo = Base.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold, lineHeight = 1.3.em)
private val SubDoArquivo = Base.copy(fontSize = 12.sp, lineHeight = 1.3.em)

// .falhou e .tentar
private val Falha = Base.copy(fontSize = 12.sp, lineHeight = 1.3.em)
private val Tentar = Base.copy(
    fontSize = 12.sp,
    fontWeight = FontWeight.ExtraBold,
    lineHeight = 1.3.em,
    textDecoration = TextDecoration.Underline,
)
