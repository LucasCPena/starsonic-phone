package br.com.starsonic.phone.chat.telas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import br.com.starsonic.phone.chat.APARECEM_SO_OS_COLEGAS
import br.com.starsonic.phone.chat.COLEGAS_NO_CHAT
import br.com.starsonic.phone.chat.ChatSessao
import br.com.starsonic.phone.chat.NENHUM_COLEGA_NO_CHAT
import br.com.starsonic.phone.chat.NINGUEM_ENCONTRADO
import br.com.starsonic.phone.chat.NOVA_CONVERSA
import br.com.starsonic.phone.chat.NOVO_GRUPO
import br.com.starsonic.phone.chat.PROCURAR_PELO_NOME_OU_PELO_RAMAL
import br.com.starsonic.phone.chat.PROCURAR_UM_COLEGA
import br.com.starsonic.phone.chat.Pessoa
import br.com.starsonic.phone.chat.VOLTAR_PARA_AS_CONVERSAS
import br.com.starsonic.phone.chat.ligarPara
import br.com.starsonic.phone.chat.nomeDaPessoa
import br.com.starsonic.phone.chat.pessoasDaBusca
import br.com.starsonic.phone.chat.ramalN
import br.com.starsonic.phone.contacts.initials
import br.com.starsonic.phone.ui.Avatar
import br.com.starsonic.phone.ui.IconTile
import br.com.starsonic.phone.ui.ListEmptyText
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.StarsonicIcons
import br.com.starsonic.phone.ui.bottomLine

/**
 * A Nova conversa (o quadro 6, a NovaConversa.tsx do PC), sem estado da sessão: os [colegas] que já usam o chat (null
 * antes de eles chegarem) e os toques vêm de quem chama. A busca "Procurar pelo nome ou pelo ramal" (chat-busca: o nome
 * sem acento e sem caixa, ou o ramal), o atalho Novo grupo ([onNovoGrupo]), "COLEGAS NO CHAT" com a ajuda dele, e cada
 * colega (colega-<id>) com as iniciais, o nome e "Ramal N": o toque abre a conversa a dois com ele ([onAbrir]; com uma
 * abrindo, [ocupado], os colegas ficam desligados), e o telefone ao lado (colega-ligar-<id>, "Ligar para Ana Souza,
 * ramal 2001") liga para o ramal ([onLigar]). Sem colegas, "Nenhum colega no chat ainda."; a busca sem nenhum, "Ninguém
 * encontrado.". Sem o [conectado], a faixa. O voltar (o do Android também) é o [onVoltar].
 */
@Composable
fun NovaConversaConteudo(
    colegas: List<Pessoa>?,
    conectado: Boolean,
    ocupado: Boolean,
    onVoltar: () -> Unit,
    onNovoGrupo: () -> Unit,
    onAbrir: (Pessoa) -> Unit,
    onLigar: (Pessoa) -> Unit,
    toast: ToastDoChat = rememberToastDoChat(),
) {
    var busca by rememberSaveable { mutableStateOf("") }
    TelaDoChat(NOVA_CONVERSA, VOLTAR_PARA_AS_CONVERSAS, onVoltar, conectado, toast) {
        BuscaDoChat(
            busca,
            { busca = it },
            PROCURAR_PELO_NOME_OU_PELO_RAMAL,
            PROCURAR_UM_COLEGA,
            Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp),
        )
        val achados = colegas?.let { pessoasDaBusca(it, busca) }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 20.dp, top = 6.dp, end = 20.dp, bottom = 14.dp),
        ) {
            item { AtalhoDoNovoGrupo(onNovoGrupo) }
            item {
                Column {
                    TituloDaSecao(COLEGAS_NO_CHAT, Modifier.padding(top = 16.dp, bottom = 2.dp))
                    Text(
                        APARECEM_SO_OS_COLEGAS,
                        style = Ajuda,
                        color = LocalStarsonicColors.current.textMuted,
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                    )
                }
            }
            when {
                colegas == null || achados == null -> Unit
                achados.isEmpty() -> item {
                    ListEmptyText(if (colegas.isEmpty()) NENHUM_COLEGA_NO_CHAT else NINGUEM_ENCONTRADO)
                }
                else -> items(achados, key = { it.id }) { p ->
                    LinhaDoColega(p, last = p === achados.last(), ocupado, onAbrir, onLigar)
                }
            }
        }
    }
}

/**
 * A Nova conversa da [sessao]: os colegas, lidos com o chat conectado (de novo a cada volta da conexão), e a conversa a
 * dois com o colega tocado (a que já existe, ou uma nova), que abre ([onAbrir], com o id dela, já na lista). A falha
 * com texto vira o aviso; sem texto (o colega saiu do chat nesse meio), os colegas vêm de novo. [onLigar] recebe o
 * ramal.
 */
@Composable
fun NovaConversa(
    sessao: ChatSessao,
    onVoltar: () -> Unit,
    onNovoGrupo: () -> Unit,
    onAbrir: (Long) -> Unit,
    onLigar: (ramal: String) -> Unit,
) {
    val ui by sessao.ui.collectAsState()
    val toast = rememberToastDoChat()
    val colegas = rememberLeitura(ui, toast) { sessao.colegas() }
    val acao = rememberAcao(toast)
    NovaConversaConteudo(
        colegas = colegas.dados,
        conectado = ui.conectado,
        ocupado = acao.emCurso,
        onVoltar = onVoltar,
        onNovoGrupo = onNovoGrupo,
        onAbrir = { p -> acao.fazer({ sessao.criarDupla(p.id) }, deu = { onAbrir(it.id) }, falhou = colegas::reler) },
        onLigar = { p -> onLigar(p.ramal) },
        toast = toast,
    )
}

// O atalho para o Novo grupo (o primeiro .linha do quadro 6): o quadrado com o grupo e "Novo grupo".
@Composable
private fun AtalhoDoNovoGrupo(onNovoGrupo: () -> Unit) {
    val colors = LocalStarsonicColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onNovoGrupo)
            .bottomLine(colors.border)
            .padding(top = 12.dp, bottom = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(StarsonicIcons.Group, size = 44.dp, corner = 14.dp, iconSize = 20.dp)
        Text(NOVO_GRUPO, style = Nome, color = colors.textStrong)
    }
}

// Um colega (o .linha do quadro 6): o toque nas iniciais, no nome e no ramal abre a conversa (colega-<id>), e o
// telefone redondo ao lado liga (colega-ligar-<id>; 40 dp, o toque tem 48).
@Composable
private fun LinhaDoColega(
    p: Pessoa,
    last: Boolean,
    ocupado: Boolean,
    onAbrir: (Pessoa) -> Unit,
    onLigar: (Pessoa) -> Unit,
) {
    val colors = LocalStarsonicColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (last) Modifier else Modifier.bottomLine(colors.border))
            .padding(top = 12.dp, bottom = if (last) 12.dp else 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .clickable(enabled = !ocupado, role = Role.Button) { onAbrir(p) }
                .testTag("colega-${p.id}"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(initials(p.nome), size = 44.dp, letters = 14.sp)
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
        }
        Box(
            Modifier
                .size(40.dp)
                .background(colors.iconTile, CircleShape)
                .clickable(role = Role.Button) { onLigar(p) }
                .semantics { contentDescription = ligarPara(p.nome, p.ramal) }
                .testTag("colega-ligar-${p.id}"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(StarsonicIcons.Phone, contentDescription = null, tint = colors.icon, modifier = Modifier.size(17.dp))
        }
    }
}

private val Base = TextStyle(
    fontFamily = PlusJakartaSans,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

// .nome, .sub e .ajuda do quadro 6
private val Nome = Base.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Bold, lineHeight = 1.25.em)
private val Sub = Base.copy(fontSize = 13.5.sp, lineHeight = 1.3.em)
private val Ajuda = Base.copy(fontSize = 13.sp, lineHeight = 1.5.em)
