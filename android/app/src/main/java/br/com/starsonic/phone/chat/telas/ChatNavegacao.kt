package br.com.starsonic.phone.chat.telas

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import br.com.starsonic.phone.chat.Anexos
import br.com.starsonic.phone.chat.ChatSessao
import br.com.starsonic.phone.chat.ChatUi
import br.com.starsonic.phone.chat.PastaDoChat
import br.com.starsonic.phone.chat.Resultado
import br.com.starsonic.phone.chat.SituacaoDoChat
import br.com.starsonic.phone.chat.TipoDaConversa
import br.com.starsonic.phone.ui.Eyebrow
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.Starsonic
import br.com.starsonic.phone.ui.StarsonicIcons
import br.com.starsonic.phone.ui.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// A navegação do chat: as telas por cima da principal (a conversa, a nova conversa, o novo grupo, o pôr pessoas, os
// membros e a foto grande), o voltar de cada uma, e o que as telas delas dividem (o alto com o voltar, o aviso de 2 s,
// as leituras e as ações).

/** A tela do chat por cima da principal, sem o cabeçalho e sem a navegação de baixo (null: a aba Chat, com a lista). */
sealed interface ChatTela {
    /** A conversa [id]. */
    data class Conversa(val id: Long) : ChatTela

    data object NovaConversa : ChatTela

    data object NovoGrupo : ChatTela

    /** O Pôr pessoas do grupo [conversa] (aberto pelos membros). */
    data class PorPessoas(val conversa: Long) : ChatTela

    /** Os membros do grupo [conversa] (abertos pela conversa). */
    data class Membros(val conversa: Long) : ChatTela

    /** A foto grande da [mensagem] da [conversa]. */
    data class Foto(val conversa: Long, val mensagem: Long) : ChatTela
}

/** O texto da tela, para o estado salvo da MainActivity: "conversa:12", "nova-conversa", "foto:12:345"… */
fun ChatTela.paraTexto(): String = when (this) {
    is ChatTela.Conversa -> "$TELA_CONVERSA:$id"
    ChatTela.NovaConversa -> TELA_NOVA_CONVERSA
    ChatTela.NovoGrupo -> TELA_NOVO_GRUPO
    is ChatTela.PorPessoas -> "$TELA_POR_PESSOAS:$conversa"
    is ChatTela.Membros -> "$TELA_MEMBROS:$conversa"
    is ChatTela.Foto -> "$TELA_FOTO:$conversa:$mensagem"
}

/**
 * A tela do [texto] do [paraTexto]. Sem texto, ou com um que não vale (outro nome, os ids que faltam ou sobram, um id
 * que não é um número inteiro positivo), null.
 */
fun chatTelaDe(texto: String?): ChatTela? {
    val partes = texto?.split(':') ?: return null
    val ids = partes.drop(1).map { idDoTexto(it) ?: return null }
    return when (partes.first()) {
        TELA_CONVERSA -> ids.singleOrNull()?.let { ChatTela.Conversa(it) }
        TELA_NOVA_CONVERSA -> ChatTela.NovaConversa.takeIf { ids.isEmpty() }
        TELA_NOVO_GRUPO -> ChatTela.NovoGrupo.takeIf { ids.isEmpty() }
        TELA_POR_PESSOAS -> ids.singleOrNull()?.let { ChatTela.PorPessoas(it) }
        TELA_MEMBROS -> ids.singleOrNull()?.let { ChatTela.Membros(it) }
        TELA_FOTO -> if (ids.size == 2) ChatTela.Foto(ids[0], ids[1]) else null
        else -> null
    }
}

/**
 * Para onde o voltar leva, o do Android e o da tela (os do PC): da conversa, da nova conversa e do novo grupo, à lista
 * (null); dos membros e da foto, à conversa; do pôr pessoas, aos membros.
 */
fun ChatTela.anterior(): ChatTela? = when (this) {
    is ChatTela.Conversa, ChatTela.NovaConversa, ChatTela.NovoGrupo -> null
    is ChatTela.Membros -> ChatTela.Conversa(conversa)
    is ChatTela.PorPessoas -> ChatTela.Membros(conversa)
    is ChatTela.Foto -> ChatTela.Conversa(conversa)
}

/**
 * A conversa que a tela deixa aberta na sessão enquanto aparece: a da conversa e a da foto grande dela. As outras
 * telas, e nenhuma tela (a lista), não deixam nenhuma (null).
 */
fun ChatTela?.conversaAberta(): Long? = when (this) {
    is ChatTela.Conversa -> id
    is ChatTela.Foto -> conversa
    else -> null
}

/**
 * A tela ainda vale com o chat [ui] (o R26 do PC): a de uma conversa precisa dela na lista, e os membros e o pôr
 * pessoas, de um grupo. Antes de a lista chegar ([SituacaoDoChat.PRONTO]), todas valem: a conversa de um aviso tocado
 * com o app abrindo espera por ela.
 */
fun ChatTela.valeCom(ui: ChatUi): Boolean {
    if (ui.situacao != SituacaoDoChat.PRONTO) return true
    return when (this) {
        ChatTela.NovaConversa, ChatTela.NovoGrupo -> true
        is ChatTela.Conversa -> ui.conversas.any { it.id == id }
        is ChatTela.Foto -> ui.conversas.any { it.id == conversa }
        is ChatTela.Membros -> temOGrupo(ui, conversa)
        is ChatTela.PorPessoas -> temOGrupo(ui, conversa)
    }
}

/**
 * A [tela] do chat da [sessao], por cima da principal. [irPara] troca de tela (null: a lista); o voltar do Android leva
 * à [anterior]. [onLigar] liga para um ramal (o Ligar de um colega, pelo caminho do Ligar de um contato). Os [anexos] e
 * a [pasta] do chat são os da conversa: o que a pessoa escolhe nos apps do Android, e a pasta da foto da câmera.
 * - A tela que não vale mais ([valeCom]: a conversa saiu da lista, o grupo de que a pessoa saiu) volta à lista. Todas
 *   voltam quando a pessoa do chat sai dele ou troca (a memória dela some): nenhuma mostra o que era da de antes.
 * - A conversa fica aberta na sessão enquanto a tela dela, ou a foto grande dela, aparece ([conversaAberta]): a sessão
 *   a abre ao aparecer e a fecha ao sair. A foto grande vem por cima da conversa ([Conversa]): o que estava escrito, os
 *   anexos e o lugar da lista ficam para a volta. Outra conversa começa do zero (o que estava escrito é de uma só).
 */
@Composable
fun ChatPorCima(
    tela: ChatTela,
    sessao: ChatSessao,
    anexos: Anexos,
    pasta: PastaDoChat,
    irPara: (ChatTela?) -> Unit,
    onLigar: (ramal: String) -> Unit,
) {
    val ui by sessao.ui.collectAsState()
    val voltar = { irPara(tela.anterior()) }
    BackHandler(onBack = voltar)
    val vale = tela.valeCom(ui)
    LaunchedEffect(tela, vale) {
        // A lista de agora confere: a coletada pode ser de um instante antes (a conversa que uma tela acabou de criar).
        if (!vale && !tela.valeCom(sessao.ui.value)) irPara(null)
    }
    var pessoa by remember { mutableStateOf(ui.eu) }
    LaunchedEffect(ui.eu) {
        if (pessoa != null && ui.eu != pessoa) irPara(null)
        pessoa = ui.eu
    }
    val aberta = tela.conversaAberta()
    if (aberta != null) {
        key(aberta) {
            Conversa(
                sessao,
                anexos,
                pasta,
                conversa = aberta,
                foto = (tela as? ChatTela.Foto)?.mensagem,
                irPara = irPara,
                onVoltar = voltar,
                onLigar = onLigar,
            )
        }
        return
    }
    when (tela) {
        ChatTela.NovaConversa -> NovaConversa(
            sessao,
            onVoltar = voltar,
            onNovoGrupo = { irPara(ChatTela.NovoGrupo) },
            onAbrir = { irPara(ChatTela.Conversa(it)) },
            onLigar = onLigar,
        )
        ChatTela.NovoGrupo -> NovoGrupo(sessao, onVoltar = voltar, onAbrir = { irPara(ChatTela.Conversa(it)) })
        is ChatTela.PorPessoas -> PorPessoas(sessao, tela.conversa, onVoltar = voltar)
        is ChatTela.Membros -> Membros(
            sessao,
            tela.conversa,
            onVoltar = voltar,
            onPorPessoas = { irPara(ChatTela.PorPessoas(tela.conversa)) },
        )
        is ChatTela.Conversa, is ChatTela.Foto -> Unit
    }
}

/**
 * O aviso de 2 s de uma tela do chat (o toast do PC, R31): o [texto] de agora ("" sem nenhum). Cada [mostrar] é um
 * aviso novo, também com o mesmo texto. Só na thread principal.
 */
@Stable
class ToastDoChat {
    var texto by mutableStateOf("")
        private set

    internal var vez by mutableIntStateOf(0)
        private set

    fun mostrar(texto: String) {
        this.texto = texto
        vez++
    }

    // O aviso da [vez] acabou: some, se outro não veio depois dele.
    internal fun acabou(vez: Int) {
        if (this.vez == vez) texto = ""
    }
}

/** O aviso de 2 s de uma tela, que vive com ela. */
@Composable
fun rememberToastDoChat(): ToastDoChat = remember { ToastDoChat() }

/**
 * O quadro de uma tela do chat por cima da principal (os quadros 6, 7 e 14): o alto claro, com o voltar redondo (o
 * [voltar] é o nome dele para o leitor de tela; etiqueta `voltar`), a [sobrancelha] (o nome do grupo) e o [titulo]; a
 * faixa "Sem conexão com o chat. Tentando de novo…" sem o [conectado]; o [conteudo] embaixo, acima da barra de gestos e
 * do teclado; e o aviso de 2 s ([toast]) por cima, no fim da tela. Atrás da barra de status, a faixa azul-marinho do
 * cabeçalho que sobe (os ícones dela são claros nas telas do app).
 */
@Composable
internal fun TelaDoChat(
    titulo: String,
    voltar: String,
    onVoltar: () -> Unit,
    conectado: Boolean,
    toast: ToastDoChat,
    sobrancelha: String? = null,
    conteudo: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalStarsonicColors.current
    Box(Modifier.fillMaxSize().background(colors.surface)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Starsonic.Navy950))
            Topo(titulo, sobrancelha, voltar, onVoltar)
            if (!conectado) FaixaSemConexao()
            Column(Modifier.fillMaxWidth().weight(1f).navigationBarsPadding().imePadding(), content = conteudo)
        }
        AvisoDoChat(
            toast,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

/**
 * O aviso de 2 s de uma tela do chat (o toast do PC, R31; etiqueta `aviso-chat`), no lugar que o [modifier] dá: o texto
 * de agora do [toast], que some 2 s depois, se outro não veio depois dele.
 */
@Composable
internal fun AvisoDoChat(toast: ToastDoChat, modifier: Modifier = Modifier) {
    val vez = toast.vez
    LaunchedEffect(vez) {
        if (vez == 0) return@LaunchedEffect
        delay(TOAST_MS)
        toast.acabou(vez)
    }
    Toast(toast.texto, tag = "aviso-chat", modifier = modifier)
}

// O alto das telas (o .topo do quadro): o voltar redondo de 40 dp (o toque tem 48) e, ao lado, a sobrancelha (o
// Eyebrow do app) em cima do título.
@Composable
private fun Topo(titulo: String, sobrancelha: String?, voltar: String, onVoltar: () -> Unit) {
    val colors = LocalStarsonicColors.current
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colors.field)
                .clickable(role = Role.Button, onClick = onVoltar)
                .semantics { contentDescription = voltar }
                .testTag("voltar"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                StarsonicIcons.Back,
                contentDescription = null,
                tint = colors.textStrong,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (sobrancelha != null) Eyebrow(sobrancelha)
            Text(titulo, style = Titulo, color = colors.textStrong, modifier = Modifier.semantics { heading() })
        }
    }
}

/**
 * Uma leitura de uma tela (os colegas, os membros), como o useLeitura do PC: [dados] é null até a primeira resposta, e
 * a que não vem deixa o que havia. Só na thread principal.
 */
@Stable
internal class Leitura<T> {
    var dados by mutableStateOf<T?>(null)

    var vez by mutableIntStateOf(0)
        private set

    /** Lê de novo (depois de uma ação, de uma falha). */
    fun reler() {
        vez++
    }
}

/**
 * A leitura [ler] de uma tela, com a pessoa dentro do chat e ele conectado (a lista chegou, sem a faixa): quando a tela
 * abre, a cada [Leitura.reler], a cada mudança das [chaves] e a cada volta da conexão. A resposta de uma leitura que
 * não é mais a de agora, ou da tela que saiu, não vale. A falha com texto vira o aviso ([toast]).
 */
@Composable
internal fun <T> rememberLeitura(
    ui: ChatUi,
    toast: ToastDoChat,
    vararg chaves: Any?,
    ler: suspend () -> Resultado<T>,
): Leitura<T> {
    val leitura = remember { Leitura<T>() }
    val pode = ui.situacao == SituacaoDoChat.PRONTO && ui.conectado
    val lerAgora by rememberUpdatedState(ler)
    LaunchedEffect(pode, leitura.vez, *chaves) {
        if (!pode) return@LaunchedEffect
        when (val r = lerAgora()) {
            is Resultado.Ok -> leitura.dados = r.valor
            is Resultado.Falha -> r.texto?.let(toast::mostrar)
        }
    }
    return leitura
}

/**
 * As ações de uma tela (criar, pôr, tirar, sair), uma de cada vez, como o useAcao do PC: [emCurso] desliga os botões
 * delas. O resultado só vale com a tela aberta: o deu, ou, na falha, o aviso com o texto dela ([toast]) ou, sem texto,
 * o falhou da tela (ler de novo). Só na thread principal.
 */
@Stable
internal class AcaoDaTela(private val escopo: CoroutineScope, private val toast: ToastDoChat) {
    var emCurso by mutableStateOf(false)
        private set

    fun <T> fazer(pedir: suspend () -> Resultado<T>, deu: (T) -> Unit, falhou: () -> Unit = {}) {
        if (emCurso) return
        emCurso = true
        escopo.launch {
            val r = try {
                pedir()
            } finally {
                emCurso = false
            }
            when (r) {
                is Resultado.Ok -> deu(r.valor)
                is Resultado.Falha -> if (r.texto != null) toast.mostrar(r.texto) else falhou()
            }
        }
    }
}

/** As ações da tela, que valem enquanto ela está na tela. */
@Composable
internal fun rememberAcao(toast: ToastDoChat): AcaoDaTela {
    val escopo = rememberCoroutineScope()
    return remember(escopo, toast) { AcaoDaTela(escopo, toast) }
}

// A [conversa] da lista do [ui] é um grupo.
private fun temOGrupo(ui: ChatUi, conversa: Long): Boolean =
    ui.conversas.any { it.id == conversa && it.tipo == TipoDaConversa.GRUPO }

// Um id do texto de uma tela: só os algarismos de um número positivo que cabe num Long.
private fun idDoTexto(texto: String): Long? =
    if (texto.isNotEmpty() && texto.all { it in '0'..'9' }) texto.toLongOrNull()?.takeIf { it > 0 } else null

// Os nomes das telas no texto do estado salvo.
private const val TELA_CONVERSA = "conversa"
private const val TELA_NOVA_CONVERSA = "nova-conversa"
private const val TELA_NOVO_GRUPO = "novo-grupo"
private const val TELA_POR_PESSOAS = "por-pessoas"
private const val TELA_MEMBROS = "membros"
private const val TELA_FOTO = "foto"

// O tempo do aviso na tela (o toast do PC).
private const val TOAST_MS = 2_000L

// O .titulo do quadro: 22, extranegrito.
private val Titulo = TextStyle(
    fontFamily = PlusJakartaSans,
    fontSize = 22.sp,
    fontWeight = FontWeight.ExtraBold,
    letterSpacing = (-0.02).em,
    lineHeight = 1.2.em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)
