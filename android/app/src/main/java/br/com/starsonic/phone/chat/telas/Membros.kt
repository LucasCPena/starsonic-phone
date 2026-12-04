package br.com.starsonic.phone.chat.telas

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import br.com.starsonic.phone.chat.CANCELAR
import br.com.starsonic.phone.chat.ChatSessao
import br.com.starsonic.phone.chat.MEMBROS_DO_GRUPO
import br.com.starsonic.phone.chat.Membro
import br.com.starsonic.phone.chat.PARA_VOLTAR
import br.com.starsonic.phone.chat.POR_PESSOAS_NO_GRUPO
import br.com.starsonic.phone.chat.Pessoa
import br.com.starsonic.phone.chat.SAIR_DO_GRUPO
import br.com.starsonic.phone.chat.SAIR_DO_GRUPO_PERGUNTA
import br.com.starsonic.phone.chat.TIRAR
import br.com.starsonic.phone.chat.TipoDaConversa
import br.com.starsonic.phone.chat.VOCE_CUIDA_DESTE_GRUPO
import br.com.starsonic.phone.chat.VOLTAR_PARA_A_CONVERSA
import br.com.starsonic.phone.chat.deixaDeVer
import br.com.starsonic.phone.chat.linhaDoMembro
import br.com.starsonic.phone.chat.nPessoas
import br.com.starsonic.phone.chat.nomeDaPessoa
import br.com.starsonic.phone.chat.nomeDoMembro
import br.com.starsonic.phone.chat.tirarDoGrupo
import br.com.starsonic.phone.chat.tirarDoGrupoPergunta
import br.com.starsonic.phone.contacts.initials
import br.com.starsonic.phone.ui.Avatar
import br.com.starsonic.phone.ui.BlueButton
import br.com.starsonic.phone.ui.ButtonSize
import br.com.starsonic.phone.ui.DialogText
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.OutlineButton
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.SettingsCard
import br.com.starsonic.phone.ui.StarsonicDialog
import br.com.starsonic.phone.ui.StarsonicIcons
import br.com.starsonic.phone.ui.bottomLine

/**
 * Os membros do grupo (os quadros 14 e 15, a Membros.tsx do PC), sem estado da sessão: o nome do [grupo] em cima do
 * título, os [membros] (null antes de chegarem; quem cuida primeiro) e os toques vêm de quem chama. Para quem cuida (um
 * membro [eu] que cuida), o texto de quem cuida; o cartão "N PESSOAS", com cada membro (membro-<id>: as iniciais, o
 * nome, o meu com " (você)", e "Ramal N · criou o grupo", "Ramal N · cuida do grupo" ou "Ramal N") e, para quem cuida,
 * o Tirar ao lado de cada outro (membro-tirar-<id>, "Tirar Ana Souza do grupo"); o "Pôr pessoas no grupo" (grupo-por,
 * [onPorPessoas], só para quem cuida) e o "Sair do grupo" (grupo-sair, para todos). O Tirar e o Sair perguntam antes (a
 * janela do app, com o Cancelar e o confirmar: grupo-cancelar e grupo-confirmar) e então chamam [onTirar] e [onSair];
 * com uma ação em curso ([ocupado]), os dois ficam desligados.
 */
@Composable
fun MembrosConteudo(
    grupo: String,
    membros: List<Membro>?,
    eu: Long?,
    conectado: Boolean,
    ocupado: Boolean,
    onVoltar: () -> Unit,
    onPorPessoas: () -> Unit,
    onTirar: (Pessoa) -> Unit,
    onSair: () -> Unit,
    toast: ToastDoChat = rememberToastDoChat(),
) {
    val colors = LocalStarsonicColors.current
    val cuido = membros?.any { it.cuida && it.pessoa.id == eu } == true
    var pergunta by remember { mutableStateOf<Pergunta?>(null) }
    TelaDoChat(MEMBROS_DO_GRUPO, VOLTAR_PARA_A_CONVERSA, onVoltar, conectado, toast, sobrancelha = grupo) {
        // A coluna tem pelo menos a altura da área: o Sair fica no fim dela (o flex: 1 do quadro); sem espaço, ele vem
        // depois do resto, e a tela rola.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val area = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = area)
                    .padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (cuido) Text(VOCE_CUIDA_DESTE_GRUPO, style = Ajuda, color = colors.textMuted)
                    if (membros != null) {
                        SettingsCard {
                            TituloDaSecao(nPessoas(membros.size), Modifier.padding(top = 12.dp, bottom = 4.dp))
                            for ((i, m) in membros.withIndex()) {
                                LinhaDoMembro(
                                    m,
                                    eu,
                                    podeTirar = cuido && m.pessoa.id != eu,
                                    ocupado = ocupado,
                                    last = i == membros.lastIndex,
                                ) { pergunta = Pergunta.Tirar(m.pessoa) }
                            }
                        }
                    }
                    if (cuido) PorPessoasNoGrupo(onPorPessoas)
                }
                OutlineButton(
                    SAIR_DO_GRUPO,
                    tag = "grupo-sair",
                    enabled = !ocupado,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                ) { pergunta = Pergunta.Sair }
            }
        }
    }
    when (val p = pergunta) {
        null -> Unit
        Pergunta.Sair -> Confirmacao(SAIR_DO_GRUPO_PERGUNTA, PARA_VOLTAR, SAIR_DO_GRUPO, { pergunta = null }) {
            pergunta = null
            onSair()
        }
        is Pergunta.Tirar -> {
            val nome = nomeDaPessoa(p.pessoa)
            Confirmacao(tirarDoGrupoPergunta(nome), deixaDeVer(nome), TIRAR, { pergunta = null }) {
                pergunta = null
                onTirar(p.pessoa)
            }
        }
    }
}

/**
 * Os membros do grupo [conversa] (o da lista) da [sessao], lidos com o chat conectado e de novo quando o grupo muda (as
 * pessoas dele, quem cuida), depois do Tirar e de uma falha sem texto. O Sair tira o grupo da lista: a tela volta a ela
 * (a [ChatPorCima]). A falha com texto vira o aviso.
 */
@Composable
fun Membros(sessao: ChatSessao, conversa: Long, onVoltar: () -> Unit, onPorPessoas: () -> Unit) {
    val ui by sessao.ui.collectAsState()
    val grupo = ui.conversas.find { it.id == conversa && it.tipo == TipoDaConversa.GRUPO }
    val toast = rememberToastDoChat()
    val membros = rememberLeitura(ui, toast, grupo?.pessoas, grupo?.cuida) { sessao.membros(conversa) }
    val acao = rememberAcao(toast)
    MembrosConteudo(
        grupo = grupo?.nome.orEmpty(),
        membros = membros.dados,
        eu = ui.eu,
        conectado = ui.conectado,
        ocupado = acao.emCurso,
        onVoltar = onVoltar,
        onPorPessoas = onPorPessoas,
        onTirar = { p ->
            acao.fazer({ sessao.tirar(conversa, p.id) }, deu = { membros.reler() }, falhou = membros::reler)
        },
        onSair = { acao.fazer({ sessao.sair(conversa) }, deu = {}, falhou = membros::reler) },
        toast = toast,
    )
}

// O que a janela pergunta: o Sair, ou o Tirar de uma pessoa.
private sealed interface Pergunta {
    data object Sair : Pergunta

    data class Tirar(val pessoa: Pessoa) : Pergunta
}

// Um membro (o .linha do quadro 14), lido junto pelo leitor de tela: as iniciais, o nome e a linha de baixo, e o Tirar
// (a .pilula do quadro) para quem cuida.
@Composable
private fun LinhaDoMembro(
    m: Membro,
    eu: Long?,
    podeTirar: Boolean,
    ocupado: Boolean,
    last: Boolean,
    onTirar: () -> Unit,
) {
    val colors = LocalStarsonicColors.current
    val p = m.pessoa
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag("membro-${p.id}")
            .then(if (last) Modifier else Modifier.bottomLine(colors.border))
            .padding(top = 10.dp, bottom = if (last) 10.dp else 11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(initials(p.nome), size = 36.dp, letters = 12.sp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                nomeDoMembro(p, eu ?: 0L),
                style = Nome,
                color = colors.textStrong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(linhaDoMembro(m), style = Sub, color = colors.textMuted)
        }
        if (podeTirar) {
            OutlineButton(
                TIRAR,
                tag = "membro-tirar-${p.id}",
                enabled = !ocupado,
                size = ButtonSize.Pill,
                modifier = Modifier.semantics { contentDescription = tirarDoGrupo(nomeDaPessoa(p)) },
                onClick = onTirar,
            )
        }
    }
}

// O "Pôr pessoas no grupo" (o .pilula-tracejada do quadro 14): a pílula de 36 dp com o contorno tracejado, o + e o
// texto.
@Composable
private fun PorPessoasNoGrupo(onClick: () -> Unit) {
    val colors = LocalStarsonicColors.current
    val traco = colors.switchOff
    Row(
        Modifier
            .heightIn(min = 36.dp)
            .drawBehind {
                val largura = 1.5.dp.toPx()
                val tracejado = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                drawRoundRect(
                    traco,
                    topLeft = Offset(largura / 2, largura / 2),
                    size = Size(size.width - largura, size.height - largura),
                    cornerRadius = CornerRadius(size.height / 2),
                    style = Stroke(largura, pathEffect = tracejado),
                )
            }
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("grupo-por")
            .padding(start = 12.dp, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(StarsonicIcons.Add, contentDescription = null, tint = colors.textStrong, modifier = Modifier.size(15.dp))
        Text(POR_PESSOAS_NO_GRUPO, style = Pilula, color = colors.textStrong)
    }
}

// A pergunta do Sair e do Tirar (o .dialogo do quadro 15, a janela do app): o [titulo], o [texto], o Cancelar e o
// [confirmar].
@Composable
private fun Confirmacao(
    titulo: String,
    texto: String,
    confirmar: String,
    onCancelar: () -> Unit,
    onConfirmar: () -> Unit,
) {
    StarsonicDialog(
        onDismiss = onCancelar,
        title = titulo,
        buttons = {
            OutlineButton(CANCELAR, tag = "grupo-cancelar", size = ButtonSize.Compact, onClick = onCancelar)
            BlueButton(confirmar, tag = "grupo-confirmar", size = ButtonSize.Compact, onClick = onConfirmar)
        },
    ) {
        DialogText(texto)
    }
}

private val Base = TextStyle(
    fontFamily = PlusJakartaSans,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

// .ajuda, o .nome e o .sub de um membro e a .pilula-tracejada do quadro 14
private val Ajuda = Base.copy(fontSize = 13.sp, lineHeight = 1.5.em)
private val Nome = Base.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Bold, lineHeight = 1.25.em)
private val Sub = Base.copy(fontSize = 12.5.sp, lineHeight = 1.3.em)
private val Pilula = Base.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 1.2.em)
