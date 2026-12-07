package br.com.starsonic.phone.settings

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import br.com.starsonic.phone.agenda.ListaGuardada
import br.com.starsonic.phone.chat.ChatLinker
import br.com.starsonic.phone.chat.ResultadoDaLigacao
import br.com.starsonic.phone.location.LocationUi
import br.com.starsonic.phone.login.Field
import br.com.starsonic.phone.ui.ButtonSize
import br.com.starsonic.phone.ui.CyanButton
import br.com.starsonic.phone.ui.DarkBar
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.Starsonic
import br.com.starsonic.phone.ui.StarsonicIcons
import kotlinx.coroutines.launch

/**
 * A tela Chat da empresa (o quadro "Configurações → Chat da empresa" do canvas), aberta pelo item das Configurações.
 * - Sem a ligação: o texto, o campo "Código da empresa" e o botão "Ligar ao chat" (desligado enquanto liga). Uma conta
 *   sem nome ([needsName] true) ganha antes do botão o campo "Nome da conta". Os erros são só as mensagens do
 *   [ChatLinker]; o texto do servidor nunca chega aqui.
 * - Ligado (o [ui] com a empresa, ou a que acabou de ligar): as [linhasDoChat], a linha da lista da empresa
 *   ([linhaDaLista], quando a [lista] existe, com a hora da última leitura boa, [lidaEm]; tag chat-lista) e como tirar
 *   o celular do chat.
 *
 * [link] liga o celular (fora da thread principal: quem chama a manda para o disco e a rede) com o código e o nome que
 * faltava ([needsName] false: null); [onLinked] roda depois de ligar (a consulta da localização, o chat e a conferência
 * da lista da empresa). O código fica só no campo: ele não é gravado, nem sobrevive à tela recriada, nem fica no
 * teclado (sem a correção automática e sem o aprendizado dele), e sai do campo assim que o celular liga. [needsName] é
 * null enquanto a conta é lida (o campo do nome só vem depois).
 */
@Composable
fun CompanyChatScreen(
    ui: LocationUi,
    lista: ListaGuardada?,
    lidaEm: Long?,
    needsName: Boolean?,
    link: suspend (code: String, name: String?) -> ResultadoDaLigacao,
    onLinked: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalStarsonicColors.current
    val scope = rememberCoroutineScope()
    // A hora de agora para a linha da lista ("às 14:32" no mesmo dia), vista de novo quando a lista ou a hora da
    // leitura muda.
    val agora = remember(lista, lidaEm) { System.currentTimeMillis() }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var linking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    // A empresa que acabou de ligar, até o controlador da localização ter a dele (nenhum "não está ligado" no meio).
    var justLinked by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ui.empresa) { if (ui.empresa != null) justLinked = null }
    val shown = if (ui.empresa == null && justLinked != null) ui.copy(empresa = justLinked) else ui

    fun submit() {
        if (linking) return
        // Um campo vazio nem sai do celular: o servidor conta as tentativas erradas.
        if (code.isBlank()) {
            message = ChatLinker.CODIGO_ERRADO
            return
        }
        linking = true
        message = ""
        scope.launch {
            when (val result = link(code, if (needsName == true) name else null)) {
                is ResultadoDaLigacao.Ligado -> {
                    code = ""
                    justLinked = result.empresa
                    onLinked()
                }
                is ResultadoDaLigacao.Erro -> message = result.mensagem
            }
            linking = false
        }
    }

    Column(Modifier.fillMaxSize().background(colors.surface)) {
        DarkBar(TITLE, onBack = onBack)
        // A coluna tem pelo menos a altura da área da tela: o botão fica no fim dela (o flex: 1 do quadro); sem espaço
        // (a letra grande, o teclado aberto), ele vem logo depois dos campos, e a tela rola.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val area = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = area)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (shown.empresa != null) {
                        Column(Modifier.testTag("chat-ligado"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (line in linhasDoChat(shown)) Text(line, style = Lead, color = colors.textStrong)
                            linhaDaLista(lista, agora, lidaEm = lidaEm)?.let { line ->
                                Text(
                                    line,
                                    style = Lead,
                                    color = colors.textStrong,
                                    modifier = Modifier.testTag("chat-lista"),
                                )
                            }
                        }
                        Text(HOW_TO_LEAVE, style = Help, color = colors.textMuted)
                    } else {
                        Text(INTRO, style = Lead, color = colors.textStrong)
                        // O teclado não aprende o código, nem o sugere depois (a ajuda diz que ele não fica guardado
                        // no celular): sem a correção automática e sem o aprendizado do teclado. Ele fica à vista.
                        NoKeyboardLearning {
                            Field(
                                label = CODE_LABEL,
                                value = code,
                                onValueChange = { code = it },
                                tag = "chat-codigo",
                                enabled = !linking,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Characters,
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Ascii,
                                    imeAction = if (needsName == true) ImeAction.Next else ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(onDone = { submit() }),
                                placeholder = CODE_PLACEHOLDER,
                            )
                        }
                        Text(CODE_HELP, style = Help, color = colors.textMuted)
                        if (needsName == true) {
                            Field(
                                label = NAME_LABEL,
                                value = name,
                                onValueChange = { name = it },
                                tag = "chat-nome",
                                enabled = !linking,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(onDone = { submit() }),
                                help = NAME_HELP,
                            )
                        }
                        if (message.isNotEmpty()) {
                            // O aviso como o da tela Entrar: o triângulo vermelho e o texto.
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                Icon(
                                    StarsonicIcons.Warning,
                                    contentDescription = null,
                                    tint = Starsonic.Danger,
                                    modifier = Modifier.padding(top = 1.dp).size(16.dp),
                                )
                                Text(
                                    message,
                                    style = Notice,
                                    color = colors.text,
                                    modifier = Modifier.testTag("chat-aviso"),
                                )
                            }
                        }
                    }
                }
                if (shown.empresa == null) {
                    CyanButton(
                        LINK,
                        tag = "chat-ligar",
                        enabled = !linking && needsName != null,
                        size = ButtonSize.Large,
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                        onClick = ::submit,
                    )
                }
            }
        }
    }
}

// Os campos de dentro abrem o teclado sem o aprendizado dele (IME_FLAG_NO_PERSONALIZED_LEARNING): o teclado não guarda
// o que é digitado, nem o sugere depois. O texto continua à vista (não é uma senha).
@Composable
private fun NoKeyboardLearning(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            nextHandler.startInputMethod(
                PlatformTextInputMethodRequest { outAttributes ->
                    request.createInputConnection(outAttributes).also {
                        outAttributes.imeOptions =
                            outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    }
                },
            )
        },
        content = content,
    )
}

private val Base = TextStyle(
    fontFamily = PlusJakartaSans,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

// O texto de cima (o .ajuda de 14,5 do quadro, em cor forte), a ajuda e o aviso.
private val Lead = Base.copy(fontSize = 14.5.sp, lineHeight = 1.4.em)
private val Help = Base.copy(fontSize = 13.sp, lineHeight = 1.4.em)
private val Notice = Base.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.35.em)

private const val TITLE = "Chat da empresa"
private const val INTRO = "Ligue este celular ao chat da sua empresa com o código que a Starsonic passou."
private const val CODE_PLACEHOLDER = "STAR-XXXX-XXXX"
private const val CODE_LABEL = "Código da empresa"
private const val CODE_HELP =
    "O código não fica guardado no celular. Para tirar o celular do chat, fale com a Starsonic."
private const val NAME_LABEL = "Nome da conta"
private const val NAME_HELP = "É o nome que a sua empresa vê no chat e no mapa."
private const val LINK = "Ligar ao chat"
private const val HOW_TO_LEAVE = "Para tirar o celular do chat, fale com a Starsonic."
