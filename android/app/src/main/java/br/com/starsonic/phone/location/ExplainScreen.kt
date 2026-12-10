package br.com.starsonic.phone.location

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import br.com.starsonic.phone.ui.ButtonSize
import br.com.starsonic.phone.ui.CyanButton
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.StarsonicIcons

/**
 * A explicação da localização (o quadro "A explicação, na primeira vez" do canvas), que vem antes do pedido de
 * permissão do Android (o "aviso em destaque" da Google Play): o título, os quatro itens, a frase do pedido e, fixo no
 * fim da tela, o Continuar ([onContinue], que abre as Permissões). [empresa] é o nome da empresa e [expediente] o texto
 * do expediente ([textoDoExpediente]; vazio se a semana não tem dia). O voltar do Android é da activity: ele sai sem
 * marcar a explicação como vista.
 */
@Composable
fun ExplainScreen(empresa: String, expediente: String, onContinue: () -> Unit) {
    val colors = LocalStarsonicColors.current
    Column(Modifier.fillMaxSize().background(colors.surface).testTag("explicacao")) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            // A coluna tem pelo menos a altura da tela: o Continuar fica no fim dela (o flex: 1 do quadro); sem espaço
            // (a letra grande), ele vem depois do texto, e a tela rola.
            val screen = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = screen)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(start = 22.dp, top = 34.dp, end = 22.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Text(TITLE, style = Title, color = colors.textStrong, modifier = Modifier.semantics { heading() })
                    for ((index, item) in itensDaExplicacao(empresa, expediente).withIndex()) {
                        Row(
                            Modifier.testTag("explicacao-item-$index"),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                ITEM_ICONS[index],
                                contentDescription = null,
                                tint = colors.icon,
                                modifier = Modifier.padding(top = 3.dp).size(18.dp),
                            )
                            Text(item, style = Item, color = colors.text, modifier = Modifier.weight(1f))
                        }
                    }
                    Text(ASK, style = Ask, color = colors.textMuted, modifier = Modifier.testTag("explicacao-pedido"))
                }
                CyanButton(
                    CONTINUE,
                    tag = "explicacao-continuar",
                    size = ButtonSize.Large,
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                    onClick = onContinue,
                )
            }
        }
    }
}

/**
 * A explicação vem antes das Permissões (o "aviso em destaque" vem antes do pedido do Android, spec 3.2): o celular
 * manda a posição ([manda]: a empresa ligou a localização e marcou a pessoa) e a pessoa ainda não a viu ([vista]
 * false). Com [vista] null (o celular ainda não entrou no chat como a conta de agora, [vistaSeJaEntrou]), ela não vem.
 * Vale para a que abre sozinha na tela principal e para o Permissões e bateria das Configurações.
 */
internal fun explicaAntes(manda: Boolean, vista: Boolean?): Boolean = manda && vista == false

/**
 * A marca da explicação só vale para a conta de agora: o ramal de [entrouComo] ("<ramal>\n<nome>", o que vem antes da
 * quebra) é o [ramal] da conta. Sem conta ([ramal] null) ou sem entrada no chat ([entrouComo] null), não vale.
 */
internal fun vistaPelaConta(marca: Boolean, entrouComo: String?, ramal: String?): Boolean =
    marca && entrouComo != null && ramal != null && entrouComo.substringBefore('\n') == ramal

/**
 * A marca da explicação para a conta de agora ([vistaPelaConta]), ou null enquanto o celular não entrou no chat como
 * ela: o ramal de [entrouComo] não é o [ramal] da conta (o Editar para outro ramal, com a entrada ainda por vir). Até
 * lá, a ui da localização ainda pode ser a da pessoa de antes, e não se sabe se a nova manda: nada da localização
 * aparece por ela (spec 5.2, ponto 5). Sem conta ([ramal] null), como em [vistaPelaConta].
 */
internal fun vistaSeJaEntrou(marca: Boolean, entrouComo: String?, ramal: String?): Boolean? =
    if (ramal != null && entrouComo?.substringBefore('\n') != ramal) null else vistaPelaConta(marca, entrouComo, ramal)

/** A leitura da marca só a sobe: uma leitura que acaba depois do Continuar não a desfaz. Só o [endLogin] a desce. */
internal fun vistaDepoisDaLeitura(atual: Boolean, lida: Boolean): Boolean = atual || lida

/**
 * A seção da localização nas Permissões e os três avisos da localização na faixa da tela principal só aparecem depois
 * da explicação vista: o pedido do Android nunca vem antes dela, por nenhum caminho (spec 3.2).
 */
internal fun localizacaoLiberada(manda: Boolean, vista: Boolean): Boolean = manda && vista

/**
 * Os quatro itens da explicação, nesta ordem. Sem texto do expediente ([expediente] vazio: a semana sem dia), o
 * primeiro não diz as horas.
 */
internal fun itensDaExplicacao(empresa: String, expediente: String): List<String> = listOf(
    if (expediente.isEmpty()) {
        "No expediente, este celular manda onde ele está a cada minuto ou dois, também com o app fechado."
    } else {
        "No expediente, $expediente, este celular manda onde ele está a cada minuto ou dois, também com o app fechado."
    },
    "Os gerentes da $empresa veem a posição num mapa, no PC.",
    "Fora do expediente, o celular não manda nada.",
    "A Starsonic guarda só a última posição e a apaga no fim do expediente.",
)

// O relógio, o computador, o X e o escudo do quadro.
private val ITEM_ICONS =
    listOf(StarsonicIcons.Recents, StarsonicIcons.Monitor, StarsonicIcons.Close, StarsonicIcons.Shield)

private const val TITLE = "A sua empresa ligou a localização"
private const val ASK =
    "Para isso, o Android vai pedir a sua permissão para usar a localização, também com o app fechado."
private const val CONTINUE = "Continuar"

private val Base = TextStyle(
    fontFamily = PlusJakartaSans,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

// O .titulo do quadro (22, extranegrito), o .ponto (14,5, altura 1,55) e o .ajuda (13,5, altura 1,55).
private val Title = Base.copy(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 1.2.em)
private val Item = Base.copy(fontSize = 14.5.sp, lineHeight = 1.55.em)
private val Ask = Base.copy(fontSize = 13.5.sp, lineHeight = 1.55.em)
