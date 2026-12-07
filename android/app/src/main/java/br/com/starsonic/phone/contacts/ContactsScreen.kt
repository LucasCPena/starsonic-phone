package br.com.starsonic.phone.contacts

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import br.com.starsonic.phone.agenda.ListaGuardada
import br.com.starsonic.phone.ui.Avatar
import br.com.starsonic.phone.ui.BesideOrUnder
import br.com.starsonic.phone.ui.BlueButton
import br.com.starsonic.phone.ui.ButtonSize
import br.com.starsonic.phone.ui.FilterPill
import br.com.starsonic.phone.ui.ListEmptyText
import br.com.starsonic.phone.ui.ListGroupTitle
import br.com.starsonic.phone.ui.ListRow
import br.com.starsonic.phone.ui.ListRowSub
import br.com.starsonic.phone.ui.ListRowTitle
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.RowIconButton
import br.com.starsonic.phone.ui.Starsonic
import br.com.starsonic.phone.ui.StarsonicIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A aba Contatos (spec da 0.2, 4.1 e 7.5; spec 3.2 e o quadro Contatos do canvas; com a lista da empresa, a spec da
 * agenda no celular, 3.2). O desenho é o [ContactsContent]; aqui ficam o pedido da permissão de contatos e a volta ao
 * app. A [company] é a lista da empresa de agora (null, ou com a versão vazia: sem lista), e [companyRows], as linhas
 * dela já preparadas por quem fica por fora das abas ([rememberCompanyRows]; null enquanto as de uma lista nova ficam
 * prontas). [onCall] liga para o número de um contato (com a regra dos números dos contatos) e [onAdd] abre a tela de
 * contato novo do app de contatos do Android.
 *
 * A permissão de contatos é pedida pela janela do Android na primeira abertura da aba (uma vez por processo: nada é
 * guardado). Sem ela, o Permitir pede de novo, ou abre os ajustes do app quando o Android já não pergunta (negada de
 * vez: depois de um pedido, o Android não dá mais a explicação, shouldShowRequestPermissionRationale). A permissão dada
 * nos ajustes vale na volta ao app.
 */
@Composable
fun ContactsScreen(
    source: ContactsSource,
    company: ListaGuardada?,
    companyRows: List<CompanyRow>?,
    onCall: (String) -> Unit,
    onAdd: () -> Unit,
) {
    val activity = LocalContext.current.findActivity()
    var granted by remember { mutableStateOf(source.available()) }
    var blocked by remember { mutableStateOf(askedThisProcess && activity?.refusedForGood() == true) }
    var resumes by remember { mutableIntStateOf(0) }   // as voltas à aba: a permissão e a agenda de novo
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        blocked = !ok && activity?.refusedForGood() == true
    }
    LifecycleResumeEffect(Unit) {
        granted = source.available()
        resumes++
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        if (!granted && !askedThisProcess) {
            askedThisProcess = true
            request.ask()
        }
    }
    ContactsContent(
        granted = granted,
        search = source::search,
        company = company,
        companyRows = companyRows,
        resumes = resumes,
        onAllow = {
            if (blocked) {
                openAppSettings(activity)
            } else {
                askedThisProcess = true
                request.ask()
            }
        },
        onCall = onCall,
        onAdd = onAdd,
    )
}

/**
 * O desenho da aba Contatos ([ContactsScreen]; o teste do emulador o desenha sem a janela da permissão):
 * - **Em cima:** a busca em pílula ("Buscar contato") e, na mesma linha, o "+" (Contato novo: [onAdd]). Com a lista da
 *   empresa ([company] com a versão), as pílulas Todos, Meus e Empresa embaixo ([ContactsFilter]; o Todos é o padrão).
 *   Sem ela, a aba é a da agenda do celular, sem as pílulas.
 * - **A lista** ([contactsRows]), em ordem alfabética e em grupos pela letra. Cada contato do celular tem o avatar das
 *   iniciais, o nome, os números e o ligar redondo: tocar nele (ou no ligar) com um número liga para ele ([onCall]);
 *   com mais de um, vem a escolha do número. Cada um da empresa tem o avatar, o nome com a etiqueta "Empresa", o número
 *   e a observação, e o ligar redondo: o toque liga para o número dele. A lista vazia diz "Nenhum contato encontrado."
 *   numa busca e, sem busca, "Nenhum contato com número no celular." (o Todos e o Meus) ou "Nenhum contato da
 *   empresa." (o Empresa).
 * - **Sem a permissão de contatos** ([granted] false; o Permitir chama o [onAllow]): sem a lista da empresa, só o aviso
 *   "Permita o acesso aos contatos para ligar pelo nome." e o Permitir, sem a busca. Com ela, o Meus mostra esse aviso;
 *   o Todos, o aviso numa linha com o Permitir, em cima da lista da empresa; e o Empresa é o de sempre.
 *
 * Nada disso roda na thread principal: a agenda do celular inteira ([search] com "") é lida a cada abertura da aba e a
 * cada volta ao app ([resumes]); as linhas da empresa ([companyRows]) chegam prontas, preparadas uma vez por lista por
 * fora das abas ([rememberCompanyRows]); e cada busca e cada filtro juntam as duas de novo. Enquanto a agenda ou as
 * linhas da lista de agora não estão prontas, a lista não aparece. Nada da agenda fica guardado.
 */
@Composable
internal fun ContactsContent(
    granted: Boolean,
    search: (String) -> List<Contact>,
    company: ListaGuardada?,
    companyRows: List<CompanyRow>?,
    resumes: Int,
    onAllow: () -> Unit,
    onCall: (String) -> Unit,
    onAdd: () -> Unit,
) {
    val list = company?.takeIf { it.versao.isNotEmpty() }
    if (!granted && list == null) {
        PermissionNeeded(onAllow)
        return
    }
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableStateOf(ContactsFilter.ALL) }
    val filter = if (list == null) ContactsFilter.ALL else chosen
    // A agenda do celular inteira (a busca é feita junto com a lista da empresa); null até a primeira leitura.
    var mine by remember { mutableStateOf<List<Contact>?>(null) }
    LaunchedEffect(granted, resumes) {
        mine = if (granted) withContext(Dispatchers.IO) { search("") } else emptyList()
    }
    // As linhas da lista da empresa de agora: nenhuma sem lista; null enquanto as de uma lista nova ficam prontas.
    val companyNow = if (list == null) emptyList() else companyRows
    var shown by remember { mutableStateOf<Shown?>(null) }
    LaunchedEffect(mine, companyNow, filter, query) {
        val phone = mine
        val rows = companyNow
        if (phone == null || rows == null) {
            shown = null   // nem as linhas de uma lista que já saiu
            return@LaunchedEffect
        }
        shown = withContext(Dispatchers.Default) {
            Shown(filter, query, contactsRows(phone, rows, filter, query).groupBy { it.letter }.toList())
        }
    }
    var choosing by remember { mutableStateOf<Contact?>(null) }
    Column(Modifier.fillMaxSize()) {
        // A busca e o "+" (o .search e o .row-call do PC, 10 dp um do outro).
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, top = 18.dp, end = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchField(query, onChange = { query = it }, Modifier.weight(1f))
            RowIconButton(StarsonicIcons.Add, NEW_CONTACT, tag = "contatos-novo", onClick = onAdd)
        }
        if (list != null) {
            Filters(filter, onChange = { chosen = it }, Modifier.padding(start = 20.dp, top = 10.dp, end = 20.dp))
        }
        if (!granted && filter == ContactsFilter.MINE) {
            PermissionNeeded(onAllow)
            return@Column
        }
        val now = shown ?: return@Column
        val lastShown = now.groups.lastOrNull()?.second?.lastOrNull()
        // O gap do canvas até a lista (que rola embaixo): 10 dp da busca, ou 6 dp dos filtros, como no Recentes.
        val top = if (list != null) 6.dp else 10.dp
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, top = top, end = 20.dp, bottom = 14.dp),
        ) {
            if (!granted && filter == ContactsFilter.ALL) item { PermissionLine(onAllow) }
            if (now.groups.isEmpty()) item { ListEmptyText(emptyText(now.filter, now.query)) }
            for ((letter, inGroup) in now.groups) {
                item { ListGroupTitle(letter) }
                items(inGroup) { row ->
                    when (row) {
                        is ContactsRow.Phone -> ContactRow(row.contact, last = row === lastShown) {
                            val contact = row.contact
                            if (contact.numbers.size == 1) onCall(contact.numbers.single()) else choosing = contact
                        }
                        is ContactsRow.Company -> CompanyContactRow(row.row, last = row === lastShown, onCall)
                    }
                }
            }
        }
    }
    choosing?.let { contact ->
        NumberChoice(
            contact,
            onPick = { number ->
                choosing = null
                onCall(number)
            },
            onDismiss = { choosing = null },
        )
    }
}

/**
 * As linhas da lista da empresa ([list]) para a aba Contatos, preparadas fora da thread principal uma vez por lista
 * ([PreparedCompanyRows]). Quem chama fica por fora das abas e das telas (a MainActivity): voltar à aba com a mesma
 * lista não as prepara de novo. Null sem lista e enquanto as de uma lista nova ficam prontas; a lista que sai (sem
 * lista, ou outra) leva as dela.
 */
@Composable
internal fun rememberCompanyRows(list: ListaGuardada?): List<CompanyRow>? {
    val prepared = remember { PreparedCompanyRows() }
    val rows by produceState<List<CompanyRow>?>(null, list) {
        value = null   // as da lista que saiu deixam a tela já, antes das da nova
        value = withContext(Dispatchers.Default) { prepared.of(list) }
    }
    return rows
}

// A busca (o .search do canvas): a pílula de 48 dp com a lupa e "Buscar contato"; o contorno fica ciano com o foco. A
// etiqueta contatos-busca é a do campo.
@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier) {
    val colors = LocalStarsonicColors.current
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = SearchText.copy(color = colors.text),
        cursorBrush = SolidColor(Starsonic.Cyan),
        interactionSource = interactions,
        modifier = modifier.fillMaxWidth().testTag("contatos-busca"),
        decorationBox = { field ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(colors.field)
                    .border(1.dp, if (focused) Starsonic.Cyan else colors.border, CircleShape)
                    .padding(horizontal = 1.dp + 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(StarsonicIcons.Search, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(16.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(SEARCH, style = SearchText, color = colors.textMuted, maxLines = 1)
                    field()
                }
            }
        },
    )
}

// Um contato da lista (tag contato-<nome>): o avatar, o nome, os números e o ligar redondo; a linha toda liga também.
@Composable
private fun ContactRow(contact: Contact, last: Boolean, onClick: () -> Unit) {
    val colors = LocalStarsonicColors.current
    ListRow(
        tag = "contato-${contact.name}",
        last = last,
        onClick = onClick,
        leading = { Avatar(initials(contact.name)) },
        trailing = { RowIconButton(StarsonicIcons.Phone, CALL, tag = "contato-ligar", onClick = onClick) },
    ) {
        Text(contact.name, style = ListRowTitle, color = colors.textStrong)
        Text(
            contact.numbers.joinToString(" · "),
            style = ListRowSub,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// Um contato da lista da empresa (tag empresa-<nome>): o avatar, o nome com a etiqueta "Empresa", o número e a
// observação, e o ligar redondo (empresa-ligar); a linha toda liga também, para o número dele ([onCall]). Ele não tem
// a escolha do número (é um só) nem menu: muda só na planilha. Com a letra grande, o nome quebra e a etiqueta fica
// inteira ao lado dele.
@Composable
private fun CompanyContactRow(row: CompanyRow, last: Boolean, onCall: (String) -> Unit) {
    val colors = LocalStarsonicColors.current
    val contato = row.contato
    val call = { onCall(contato.numero) }
    ListRow(
        tag = "empresa-${contato.nome}",
        last = last,
        onClick = call,
        leading = { Avatar(initials(contato.nome)) },
        trailing = { RowIconButton(StarsonicIcons.Phone, CALL, tag = "empresa-ligar", onClick = call) },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                contato.nome,
                style = ListRowTitle,
                color = colors.textStrong,
                modifier = Modifier.weight(1f, fill = false),
            )
            CompanyTag()
        }
        Text(
            if (contato.obs.isEmpty()) contato.numero else "${contato.numero} · ${contato.obs}",
            style = ListRowSub,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// A etiqueta "Empresa" (a .etiqueta do PC; tag etiqueta-empresa): a pílula pequena com o contorno ciano, no fundo dos
// ícones e com o texto de destaque do tema, em maiúsculas espaçadas. O leitor de tela a lê como está escrita.
@Composable
private fun CompanyTag() {
    val colors = LocalStarsonicColors.current
    Box(
        Modifier
            .testTag("etiqueta-empresa")
            .clearAndSetSemantics { text = AnnotatedString(COMPANY) }
            .heightIn(min = 18.dp)
            .background(colors.iconTile, CircleShape)
            .border(1.dp, Starsonic.Cyan.copy(alpha = 0.35f), CircleShape)
            .padding(horizontal = 1.dp + 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(COMPANY.uppercase(), style = TagText, color = colors.accentText, maxLines = 1)
    }
}

// Os filtros com a lista da empresa (as pílulas do Recentes): Todos, Meus e Empresa; o escolhido ([filter]) fica cheio.
// Sem espaço lado a lado (a letra grande numa tela estreita), os seguintes descem, inteiros.
@Composable
private fun Filters(filter: ContactsFilter, onChange: (ContactsFilter) -> Unit, modifier: Modifier) {
    FlowRow(
        modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterPill(ALL, selected = filter == ContactsFilter.ALL, tag = "filtro-contatos-todos") {
            onChange(ContactsFilter.ALL)
        }
        FilterPill(MINE, selected = filter == ContactsFilter.MINE, tag = "filtro-contatos-meus") {
            onChange(ContactsFilter.MINE)
        }
        FilterPill(COMPANY, selected = filter == ContactsFilter.COMPANY, tag = "filtro-contatos-empresa") {
            onChange(ContactsFilter.COMPANY)
        }
    }
}

// O aviso sem a permissão em cima do Todos, com a lista da empresa embaixo: o texto e o Permitir azul compacto
// (contatos-permitir) na mesma linha; com a letra grande, o Permitir desce para baixo do texto.
@Composable
private fun PermissionLine(onAllow: () -> Unit) {
    val colors = LocalStarsonicColors.current
    BesideOrUnder(
        spacing = 12.dp,
        underGap = 8.dp,
        modifier = Modifier.fillMaxWidth().padding(start = 2.dp, top = 4.dp, end = 2.dp, bottom = 6.dp),
        trailing = { BlueButton(ALLOW, tag = "contatos-permitir", size = ButtonSize.Compact, onClick = onAllow) },
    ) {
        Text(PERMISSION_NEEDED, style = PermissionText, color = colors.textMuted)
    }
}

// As linhas à vista, em grupos pela letra, com o filtro e a busca que as deram (o aviso da lista vazia é o deles).
private class Shown(val filter: ContactsFilter, val query: String, val groups: List<Pair<String, List<ContactsRow>>>)

// O aviso da lista vazia: o da busca, ou o de cada filtro sem busca.
private fun emptyText(filter: ContactsFilter, query: String): String = when {
    query.isNotBlank() -> NOT_FOUND
    filter == ContactsFilter.COMPANY -> NO_COMPANY_CONTACTS
    else -> EMPTY
}

// A escolha do número de um contato com mais de um (tags numero-<n>, n a partir de 0).
@Composable
private fun NumberChoice(contact: Contact, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(contact.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                contact.numbers.forEachIndexed { index, number ->
                    TextButton(
                        onClick = { onPick(number) },
                        modifier = Modifier.fillMaxWidth().testTag("numero-$index"),
                    ) {
                        Text(number, style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(CANCEL) }
        },
    )
}

// Sem a permissão: o aviso e o Permitir (o botão azul do Windows).
@Composable
private fun PermissionNeeded(onAllow: () -> Unit) {
    val colors = LocalStarsonicColors.current
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(PERMISSION_NEEDED, style = PermissionText, color = colors.textMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        BlueButton(ALLOW, tag = "contatos-permitir", onClick = onAllow)
    }
}

/** Uma sugestão ao digitar um número: o nome do contato, o número como está gravado e o número como é discado. */
internal data class Suggestion(val name: String, val number: String, val dial: String)

/**
 * As sugestões (até três) para o número digitado [typed] (spec da 0.2, 4.1): os contatos que têm um número com os
 * dígitos dele ([suggest], a busca da agenda), com esse número e, para preencher o campo, o número como ele é discado
 * ([contactNumber], a regra dos números dos contatos). Lidas fora da thread principal a cada mudança; sem dígitos,
 * nenhuma.
 */
@Composable
internal fun rememberSuggestions(
    typed: String,
    suggest: (String) -> List<Contact>,
    contactNumber: (String) -> String,
): List<Suggestion> {
    var found by remember { mutableStateOf(emptyList<Suggestion>()) }
    LaunchedEffect(typed) {
        val digits = digitsOf(typed)
        found = if (digits.isEmpty()) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) {
                suggest(typed).asSequence()
                    .mapNotNull { contact ->
                        contact.numbers.firstOrNull { digits in digitsOf(it) }?.let { contact.name to it }
                    }
                    .take(MAX_SUGGESTIONS)
                    .map { (name, number) -> Suggestion(name, number, contactNumber(number)) }
                    .toList()
            }
        }
    }
    return found
}

// A permissão já foi pedida neste processo (a primeira abertura da aba pede uma vez). Só na thread principal.
private var askedThisProcess = false

// Pede a permissão de contatos pela janela do Android. Um Android sem a janela (ou que recusa abri-la) deixa o app sem a
// permissão, com o aviso e o Permitir; o motivo vai ao logcat.
private fun ActivityResultLauncher<String>.ask() {
    try {
        launch(READ_CONTACTS)
    } catch (e: RuntimeException) {
        Log.w(TAG, "a janela da permissão de contatos não abriu", e)
    }
}

// Negada de vez: o Android já não mostra a janela (sem a explicação depois de um pedido negado).
private fun Activity.refusedForGood(): Boolean = !shouldShowRequestPermissionRationale(READ_CONTACTS)

// Os ajustes do app no Android (onde a pessoa dá a permissão negada de vez).
private fun openAppSettings(activity: Activity?) {
    val context = activity ?: return
    val settings = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    )
    try {
        context.startActivity(settings)
    } catch (e: ActivityNotFoundException) {
        // Um Android sem a tela dos ajustes do app: nada a fazer.
    }
}

// A activity da tela (o LocalContext do setContent é ela, ou um embrulho dela).
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val READ_CONTACTS = Manifest.permission.READ_CONTACTS
private const val TAG = "StarsonicContatos"
private const val MAX_SUGGESTIONS = 3
private const val SEARCH = "Buscar contato"
private const val EMPTY = "Nenhum contato com número no celular."
private const val NO_COMPANY_CONTACTS = "Nenhum contato da empresa."
private const val NOT_FOUND = "Nenhum contato encontrado."
private const val PERMISSION_NEEDED = "Permita o acesso aos contatos para ligar pelo nome."
private const val ALLOW = "Permitir"
private const val CANCEL = "Cancelar"
private const val CALL = "Ligar"
private const val NEW_CONTACT = "Contato novo"

// Os filtros; o "Empresa" é também a etiqueta dos contatos da lista da empresa.
private const val ALL = "Todos"
private const val MINE = "Meus"
private const val COMPANY = "Empresa"

// O texto da busca (.search) e o aviso sem a permissão.
private val SearchText = TextStyle(
    fontFamily = PlusJakartaSans,
    fontSize = 14.sp,
    lineHeight = 1.3.em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)
private val PermissionText = SearchText.copy(lineHeight = 1.55.em)

// A etiqueta "Empresa" (a .etiqueta do PC: 10, extranegrito, com 0,1 em entre as letras).
private val TagText =
    SearchText.copy(fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 1.em, letterSpacing = 0.1.em)
