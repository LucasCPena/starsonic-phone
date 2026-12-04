package br.com.starsonic.phone.chat.telas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import br.com.starsonic.phone.chat.CRIAR_GRUPO
import br.com.starsonic.phone.chat.ChatSessao
import br.com.starsonic.phone.chat.NENHUM_COLEGA_NO_CHAT
import br.com.starsonic.phone.chat.NINGUEM_ENCONTRADO
import br.com.starsonic.phone.chat.NOME_DO_GRUPO
import br.com.starsonic.phone.chat.NOVO_GRUPO
import br.com.starsonic.phone.chat.O_GRUPO_JA_TEM_200
import br.com.starsonic.phone.chat.POR_PESSOAS_NO_GRUPO
import br.com.starsonic.phone.chat.PROCURAR_PELO_NOME_OU_PELO_RAMAL
import br.com.starsonic.phone.chat.PROCURAR_UMA_PESSOA
import br.com.starsonic.phone.chat.Pessoa
import br.com.starsonic.phone.chat.TipoDaConversa
import br.com.starsonic.phone.chat.VOLTAR
import br.com.starsonic.phone.chat.criarGrupoCom
import br.com.starsonic.phone.chat.nomeDaPessoa
import br.com.starsonic.phone.chat.pessoasDaBusca
import br.com.starsonic.phone.chat.pessoasEscolhidas
import br.com.starsonic.phone.chat.porNoGrupo
import br.com.starsonic.phone.chat.ramalN
import br.com.starsonic.phone.chat.tirarOAnexo
import br.com.starsonic.phone.contacts.initials
import br.com.starsonic.phone.login.Field
import br.com.starsonic.phone.ui.Avatar
import br.com.starsonic.phone.ui.ButtonSize
import br.com.starsonic.phone.ui.CyanButton
import br.com.starsonic.phone.ui.ListEmptyText
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.Starsonic
import br.com.starsonic.phone.ui.StarsonicIcons
import br.com.starsonic.phone.ui.bottomLine

/**
 * O Novo grupo (o quadro 7, a NovoGrupo.tsx do PC), sem estado da sessão: os [colegas] que dá para escolher (null antes
 * de eles chegarem) e os toques vêm de quem chama. O "Nome do grupo" (grupo-nome: sem os caracteres de controle, até 60
 * caracteres, [nomeNoCampo]), a escolha das pessoas e o "Criar grupo com N pessoas" (grupo-criar, contando quem cria),
 * que só vale com o nome ([nomeDoGrupoVale]) e alguém escolhido; [onCriar] recebe o nome sem os espaços das pontas e as
 * escolhidas, na ordem da lista. O grupo tem até 200 pessoas: a escolha para em 199, com o aviso "O grupo já tem 200
 * pessoas.". Com um grupo sendo criado ([ocupado]), o botão fica desligado.
 */
@Composable
fun NovoGrupoConteudo(
    colegas: List<Pessoa>?,
    conectado: Boolean,
    ocupado: Boolean,
    onVoltar: () -> Unit,
    onCriar: (nome: String, pessoas: List<Long>) -> Unit,
    toast: ToastDoChat = rememberToastDoChat(),
) {
    var nome by rememberSaveable { mutableStateOf("") }
    Escolha(
        titulo = NOVO_GRUPO,
        grupo = null,
        pessoas = colegas,
        max = MAX_DO_GRUPO - 1,
        vazia = NENHUM_COLEGA_NO_CHAT,
        conectado = conectado,
        ocupado = ocupado,
        onVoltar = onVoltar,
        toast = toast,
        campoDoNome = {
            Field(
                label = NOME_DO_GRUPO,
                value = nome,
                onValueChange = { nome = nomeNoCampo(it) },
                tag = "grupo-nome",
                enabled = !ocupado,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
            )
        },
        botao = { n -> if (n > 0) criarGrupoCom(n + 1) else CRIAR_GRUPO },
        vale = { n -> n > 0 && nomeDoGrupoVale(nome) },
        onConfirmar = { pessoas -> onCriar(nome.trim(), pessoas) },
    )
}

/**
 * O Pôr pessoas no grupo (o quadro 7 sem o nome, a PorPessoas.tsx do PC), sem estado da sessão: o nome do [grupo] em
 * cima do título, a escolha entre os colegas que estão [fora] dele (null antes de chegarem) e o "Pôr N pessoas no
 * grupo" (grupo-criar), que só vale com alguém escolhido; [onPor] recebe as escolhidas, na ordem da lista. A escolha
 * para nas 200 pessoas do grupo, contando as [pessoasNoGrupo], com o aviso "O grupo já tem 200 pessoas.".
 */
@Composable
fun PorPessoasConteudo(
    grupo: String,
    pessoasNoGrupo: Int,
    fora: List<Pessoa>?,
    conectado: Boolean,
    ocupado: Boolean,
    onVoltar: () -> Unit,
    onPor: (pessoas: List<Long>) -> Unit,
    toast: ToastDoChat = rememberToastDoChat(),
) {
    Escolha(
        titulo = POR_PESSOAS_NO_GRUPO,
        grupo = grupo,
        pessoas = fora,
        max = maxOf(0, MAX_DO_GRUPO - pessoasNoGrupo),
        vazia = NINGUEM_ENCONTRADO,
        conectado = conectado,
        ocupado = ocupado,
        onVoltar = onVoltar,
        toast = toast,
        campoDoNome = null,
        botao = { n -> if (n > 0) porNoGrupo(n) else POR_PESSOAS_NO_GRUPO },
        vale = { n -> n > 0 },
        onConfirmar = onPor,
    )
}

/**
 * O Novo grupo da [sessao]: os colegas, lidos com o chat conectado, e o grupo criado, que abre ([onAbrir], com o id
 * dele, já na lista). A falha com texto vira o aviso (também "O grupo já tem 200 pessoas."); sem texto (uma pessoa
 * escolhida saiu do chat nesse meio), os colegas vêm de novo.
 */
@Composable
fun NovoGrupo(sessao: ChatSessao, onVoltar: () -> Unit, onAbrir: (Long) -> Unit) {
    val ui by sessao.ui.collectAsState()
    val toast = rememberToastDoChat()
    val colegas = rememberLeitura(ui, toast) { sessao.colegas() }
    val acao = rememberAcao(toast)
    NovoGrupoConteudo(
        colegas = colegas.dados,
        conectado = ui.conectado,
        ocupado = acao.emCurso,
        onVoltar = onVoltar,
        onCriar = { nome, pessoas ->
            acao.fazer({ sessao.criarGrupo(nome, pessoas) }, deu = { onAbrir(it.id) }, falhou = colegas::reler)
        },
        toast = toast,
    )
}

/**
 * O Pôr pessoas da [sessao] no grupo [conversa] (o da lista): os colegas que não estão nele (os membros, lidos de novo
 * quando o grupo muda), e, postas, a volta aos membros ([onVoltar]). Quem deixa de cuidar do grupo volta aos membros,
 * que não têm mais o Pôr pessoas (o 403 do PC). A falha com texto vira o aviso; sem texto, os colegas e os membros vêm
 * de novo.
 */
@Composable
fun PorPessoas(sessao: ChatSessao, conversa: Long, onVoltar: () -> Unit) {
    val ui by sessao.ui.collectAsState()
    val grupo = ui.conversas.find { it.id == conversa && it.tipo == TipoDaConversa.GRUPO }
    val toast = rememberToastDoChat()
    val colegas = rememberLeitura(ui, toast) { sessao.colegas() }
    val membros = rememberLeitura(ui, toast, grupo?.pessoas) { sessao.membros(conversa) }
    val acao = rememberAcao(toast)
    val voltar by rememberUpdatedState(onVoltar)
    LaunchedEffect(grupo?.cuida) { if (grupo?.cuida == false) voltar() }
    val dentro = membros.dados?.mapTo(HashSet()) { it.pessoa.id }
    val fora = colegas.dados?.let { lista -> dentro?.let { d -> lista.filter { it.id !in d } } }
    PorPessoasConteudo(
        grupo = grupo?.nome.orEmpty(),
        pessoasNoGrupo = grupo?.pessoas ?: 0,
        fora = fora,
        conectado = ui.conectado,
        ocupado = acao.emCurso,
        onVoltar = onVoltar,
        onPor = { pessoas ->
            acao.fazer({ sessao.porPessoas(conversa, pessoas) }, deu = { onVoltar() }) {
                colegas.reler()
                membros.reler()
            }
        },
        toast = toast,
    )
}

/**
 * O nome do grupo como o campo o guarda: sem os caracteres de controle (um tab colado) e com até 60 caracteres,
 * contados em pontos de código, como o servidor conta (o limitCharacters do PC).
 */
internal fun nomeNoCampo(texto: String): String {
    val limpo = CONTROLE.replace(texto, "")
    return if (limpo.codePointCount(0, limpo.length) > MAX_DO_NOME) {
        limpo.substring(0, limpo.offsetByCodePoints(0, MAX_DO_NOME))
    } else {
        limpo
    }
}

/** O nome vale para o grupo: sem os espaços das pontas, de 1 a 60 caracteres (docs/chat-protocolo.md, seção 3). */
internal fun nomeDoGrupoVale(nome: String): Boolean {
    val limpo = nome.trim()
    return limpo.isNotEmpty() && limpo.codePointCount(0, limpo.length) <= MAX_DO_NOME
}

// A escolha de pessoas do Novo grupo e do Pôr pessoas (a Escolher.tsx do PC, no quadro 7): o [campoDoNome] (só no Novo
// grupo), "Pessoas · N escolhidas" com as escolhidas e o × de cada uma, a busca (o nome sem acento e sem caixa, ou o
// ramal) e as [pessoas] (null antes de chegarem), cada uma com a marca (a linha inteira marca e desmarca; colega-<id>);
// sem nenhuma, a [vazia]. As escolhidas continuam escolhidas fora da busca, e a que sai das [pessoas] sai delas. Até
// [max]: a próxima é o aviso "O grupo já tem 200 pessoas.". No fim, o botão ciano ([botao] com quantas, grupo-criar),
// que vale com o [vale] e sem uma ação em curso ([ocupado]).
@Composable
private fun Escolha(
    titulo: String,
    grupo: String?,
    pessoas: List<Pessoa>?,
    max: Int,
    vazia: String,
    conectado: Boolean,
    ocupado: Boolean,
    onVoltar: () -> Unit,
    toast: ToastDoChat,
    campoDoNome: (@Composable () -> Unit)?,
    botao: (Int) -> String,
    vale: (Int) -> Boolean,
    onConfirmar: (List<Long>) -> Unit,
) {
    val escolhidas = rememberSaveable(saver = EscolhidasSalvas) { mutableStateListOf<Long>() }
    var busca by rememberSaveable { mutableStateOf("") }
    val lista = pessoas.orEmpty()
    val naOrdem = lista.filter { it.id in escolhidas }
    fun marcar(p: Pessoa) {
        escolhidas.retainAll(lista.mapTo(HashSet()) { it.id })
        when {
            p.id in escolhidas -> escolhidas.remove(p.id)
            escolhidas.size >= max -> toast.mostrar(O_GRUPO_JA_TEM_200)
            else -> escolhidas.add(p.id)
        }
    }
    TelaDoChat(titulo, VOLTAR, onVoltar, conectado, toast, sobrancelha = grupo) {
        val achadas = pessoasDaBusca(lista, busca)
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 12.dp),
        ) {
            if (campoDoNome != null) item { Box(Modifier.padding(top = 6.dp)) { campoDoNome() } }
            item {
                Text(
                    pessoasEscolhidas(naOrdem.size),
                    style = Rotulo,
                    color = LocalStarsonicColors.current.textStrong,
                    modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
                )
            }
            if (naOrdem.isNotEmpty()) item { Escolhidas(naOrdem, ::marcar) }
            item { BuscaDoChat(busca, { busca = it }, PROCURAR_PELO_NOME_OU_PELO_RAMAL, PROCURAR_UMA_PESSOA) }
            when {
                pessoas == null -> Unit
                achadas.isEmpty() -> item {
                    ListEmptyText(if (lista.isEmpty()) vazia else NINGUEM_ENCONTRADO)
                }
                else -> items(achadas, key = { it.id }) { p ->
                    LinhaDaEscolha(p, marcada = p.id in escolhidas, last = p === achadas.last()) { marcar(p) }
                }
            }
        }
        CyanButton(
            botao(naOrdem.size),
            tag = "grupo-criar",
            enabled = vale(naOrdem.size) && !ocupado,
            size = ButtonSize.Large,
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 20.dp),
        ) { onConfirmar(naOrdem.map { it.id }) }
    }
}

// As escolhidas (o .escolhidos do quadro 7), lado a lado e quebrando a linha: cada uma na pílula ciano clara, com as
// iniciais, o nome e o × que a tira ([onTirar]; "Tirar Ana Souza", o nome do × de um anexo; 24 dp, o toque tem 48).
@Composable
private fun Escolhidas(pessoas: List<Pessoa>, onTirar: (Pessoa) -> Unit) {
    val colors = LocalStarsonicColors.current
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (p in pessoas) {
            Row(
                Modifier.heightIn(min = 34.dp).background(colors.iconTile, CircleShape).padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(initials(p.nome), size = 24.dp, letters = 9.5.sp)
                Text(
                    nomeDaPessoa(p),
                    style = Escolhido,
                    color = colors.textStrong,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    Modifier
                        .size(24.dp)
                        .clickable(role = Role.Button) { onTirar(p) }
                        .semantics { contentDescription = tirarOAnexo(nomeDaPessoa(p)) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        StarsonicIcons.Close,
                        contentDescription = null,
                        tint = colors.textStrong,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

// Uma pessoa da escolha (o .linha do quadro 7): as iniciais, o nome e o ramal, e a marca redonda (ciano, com o sinal de
// feito, quando escolhida); para o leitor de tela, uma caixa de marcar.
@Composable
private fun LinhaDaEscolha(p: Pessoa, marcada: Boolean, last: Boolean, onMarcar: () -> Unit) {
    val colors = LocalStarsonicColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = marcada, role = Role.Checkbox) { onMarcar() }
            .testTag("colega-${p.id}")
            .then(if (last) Modifier else Modifier.bottomLine(colors.border))
            .padding(top = 12.dp, bottom = if (last) 12.dp else 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(initials(p.nome), size = 36.dp, letters = 12.sp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                nomeDaPessoa(p),
                style = Nome,
                color = colors.textStrong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(ramalN(p.ramal), style = Sub, color = colors.textMuted, maxLines = 1)
        }
        Box(
            Modifier
                .size(26.dp)
                .then(
                    if (marcada) {
                        Modifier.background(Starsonic.Cyan, CircleShape)
                    } else {
                        Modifier.border(2.dp, colors.switchOff, CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (marcada) {
                Icon(
                    StarsonicIcons.Check,
                    contentDescription = null,
                    tint = Starsonic.OnCyan,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

// As escolhidas sobrevivem à tela recriada (o tema do celular que muda).
private val EscolhidasSalvas = listSaver<SnapshotStateList<Long>, Long>(
    save = { it.toList() },
    restore = { it.toMutableStateList() },
)

/** Um grupo tem até 200 pessoas, contando quem cria (docs/chat-protocolo.md, seção 8). */
private const val MAX_DO_GRUPO = 200

/** O nome de um grupo tem até 60 caracteres (docs/chat-protocolo.md, seção 3). */
private const val MAX_DO_NOME = 60

// Os caracteres de controle não valem no nome: o servidor recusaria o grupo.
private val CONTROLE = Regex("\\p{Cc}")

private val Base = TextStyle(
    fontFamily = PlusJakartaSans,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

// .rotulo, .escolhido e o .nome e o .sub de uma pessoa do quadro 7
private val Rotulo = Base.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold, lineHeight = 1.3.em)
private val Escolhido = Base.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 1.2.em)
private val Nome = Base.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 1.25.em)
private val Sub = Base.copy(fontSize = 13.5.sp, lineHeight = 1.3.em)
