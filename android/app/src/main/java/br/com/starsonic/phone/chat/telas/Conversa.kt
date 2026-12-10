package br.com.starsonic.phone.chat.telas

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import br.com.starsonic.phone.about.DiagnosticsLog
import br.com.starsonic.phone.chat.Anexos
import br.com.starsonic.phone.chat.AnexoEscolhido
import br.com.starsonic.phone.chat.Arquivo
import br.com.starsonic.phone.chat.ChatSessao
import br.com.starsonic.phone.chat.Conversa
import br.com.starsonic.phone.chat.ConversaAberta
import br.com.starsonic.phone.chat.ESCREVA_PARA_O_GRUPO
import br.com.starsonic.phone.chat.ESCREVA_UMA_MENSAGEM
import br.com.starsonic.phone.chat.MANDE_ATE_10
import br.com.starsonic.phone.chat.MAX_ANEXOS
import br.com.starsonic.phone.chat.NAO_SALVOU
import br.com.starsonic.phone.chat.PastaDoChat
import br.com.starsonic.phone.chat.Resultado
import br.com.starsonic.phone.chat.SEM_APP_DE_CAMERA
import br.com.starsonic.phone.chat.SEM_APP_PARA_ABRIR
import br.com.starsonic.phone.chat.TipoDaConversa
import br.com.starsonic.phone.chat.VOLTAR_PARA_AS_CONVERSAS
import br.com.starsonic.phone.chat.ligarPara
import br.com.starsonic.phone.chat.mensagemPara
import br.com.starsonic.phone.chat.mensagemParaOGrupo
import br.com.starsonic.phone.chat.mensagensCom
import br.com.starsonic.phone.chat.mensagensDoGrupo
import br.com.starsonic.phone.chat.nomeDaConversa
import br.com.starsonic.phone.chat.nomeNaPasta
import br.com.starsonic.phone.chat.pessoasVerOsMembros
import br.com.starsonic.phone.chat.ramalN
import br.com.starsonic.phone.chat.saiuDoChat
import br.com.starsonic.phone.chat.semDirecao
import br.com.starsonic.phone.chat.textoDaFalhaAoAbrir
import br.com.starsonic.phone.chat.tipoSemParametros
import br.com.starsonic.phone.chat.verOsMembrosDoGrupo
import br.com.starsonic.phone.contacts.initials
import br.com.starsonic.phone.ui.Avatar
import br.com.starsonic.phone.ui.LocalStarsonicColors
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.Starsonic
import br.com.starsonic.phone.ui.StarsonicColors
import br.com.starsonic.phone.ui.StarsonicIcons
import br.com.starsonic.phone.ui.bottomLine
import br.com.starsonic.phone.ui.isDark
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A conversa (os quadros 8 a 12, 16, 20 e 21 do chat no celular; a Conversa.tsx do PC), sem estado da sessão: a
 * [conversa] da lista (null antes de a lista chegar), a [aberta] (as mensagens e os pendentes), quem é [eu], a hora de
 * [agora] (os separadores) e os [anexos] escolhidos vêm de quem chama, e os toques vão para ele.
 * - **O alto** é escuro (o gradiente do cabeçalho): o voltar (conversa-voltar, [onVoltar]), o avatar e o nome e, na
 *   conversa a dois, "Ramal N" e o Ligar (conversa-ligar, "Ligar para Ana Souza, ramal 2001", [onLigar] com o ramal;
 *   não com quem saiu do chat); no grupo, o nome e "N pessoas · ver os membros", que leva aos membros
 *   (conversa-membros, [onMembros]). Sem o [conectado], a faixa.
 * - **A lista** (conversa-mensagens) começa no fim: os separadores dos dias, os avisos de grupo, os balões e os
 *   pendentes ([itensDa]). Com as 3 do alto à vista, ela pede as anteriores ([onMaisAntigas]); uma mensagem nova só a
 *   leva ao fim quando ela já estava nele, e o Enviar também. [miniatura] traz a miniatura de uma foto.
 * - **Embaixo**, o escrever ([Escrever]; [onEnviar] com o texto), ou, na conversa a dois com quem saiu do chat, "<nome>
 *   saiu do chat.". O clipe abre a folha das três opções ([onClipe]), com o voltar do Android fechando a folha.
 */
@Composable
fun ConversaConteudo(
    conversa: Conversa?,
    aberta: ConversaAberta?,
    eu: Long,
    conectado: Boolean,
    agora: Long,
    anexos: List<AnexoEscolhido>,
    onVoltar: () -> Unit,
    onLigar: (ramal: String) -> Unit,
    onMembros: () -> Unit,
    onMaisAntigas: () -> Unit,
    onEnviar: (texto: String) -> Unit,
    onTentarDeNovo: (idLocal: String) -> Unit,
    onAbrirFoto: (mensagem: Long) -> Unit,
    onAbrirArquivo: (Arquivo) -> Unit,
    onSalvarArquivo: (Arquivo) -> Unit,
    onClipe: (OpcaoDoClipe) -> Unit,
    onTirarAnexo: (Int) -> Unit,
    toast: ToastDoChat = rememberToastDoChat(),
    miniatura: suspend (Arquivo) -> ImageBitmap? = { null },
) {
    val colors = LocalStarsonicColors.current
    val foco = LocalFocusManager.current
    val escopo = rememberCoroutineScope()
    val lista = rememberLazyListState()
    var clipeAberto by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = clipeAberto) { clipeAberto = false }
    val grupo = conversa?.tipo == TipoDaConversa.GRUPO
    val nome = conversa?.let(::nomeDaConversa).orEmpty()
    val com = conversa?.com?.takeIf { !grupo }
    Box(Modifier.fillMaxSize().background(colors.surface)) {
        // Com a folha aberta, o leitor de tela só vê a folha.
        Column(Modifier.fillMaxSize().then(if (clipeAberto) Modifier.clearAndSetSemantics {} else Modifier)) {
            TopoDaConversa(conversa, nome, onVoltar, onLigar, onMembros)
            if (!conectado) FaixaSemConexao()
            Column(Modifier.fillMaxWidth().weight(1f).imePadding()) {
                val fundo = if (colors.isDark) colors.surface else Starsonic.Soft
                Box(Modifier.fillMaxWidth().weight(1f).background(fundo)) {
                    Mensagens(
                        aberta,
                        eu,
                        grupo,
                        rotulo = if (grupo) mensagensDoGrupo(nome) else mensagensCom(nome),
                        agora,
                        lista,
                        onMaisAntigas,
                        onTentarDeNovo,
                        onAbrirFoto,
                        onAbrirArquivo,
                        onSalvarArquivo,
                        miniatura,
                    )
                    AvisoDoChat(
                        toast,
                        Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
                when {
                    conversa == null -> Spacer(Modifier.navigationBarsPadding())
                    com?.saiu == true -> SaiuDoChat(com.nome)
                    else -> Escrever(
                        rotulo = if (grupo) mensagemParaOGrupo(nome) else mensagemPara(nome),
                        dica = if (grupo) ESCREVA_PARA_O_GRUPO else ESCREVA_UMA_MENSAGEM,
                        anexos = anexos,
                        onClipe = {
                            foco.clearFocus()
                            clipeAberto = true
                        },
                        onTirarAnexo = onTirarAnexo,
                        onEnviar = { texto ->
                            onEnviar(texto)
                            // A minha vai ao fim, sempre (o irAoFim do PC).
                            escopo.launch { lista.scrollToItem(0) }
                        },
                    )
                }
            }
        }
        if (clipeAberto) {
            FolhaDoClipe(
                onEscolher = { opcao ->
                    clipeAberto = false
                    onClipe(opcao)
                },
                onFechar = { clipeAberto = false },
            )
        }
    }
}

/**
 * A conversa [conversa] da [sessao], aberta nela enquanto aparece (o que chega nela é lido com o app na frente), com a
 * foto grande da mensagem [foto] por cima (null: nenhuma). O voltar ([onVoltar]) é o da tela de agora: da conversa, a
 * lista; da foto, a conversa. [irPara] leva aos membros e à foto grande; [onLigar] liga para o ramal.
 * - **Os anexos** vêm dos apps do Android ([OpcaoDoClipe]), cada escolha descrita fora da thread principal
 *   ([Anexos.descrever]) e com os limites do PC ([anexosCom]): a galeria (até 10 menos os que já estão), a câmera (a
 *   foto vai para a pasta do envio da pessoa, [PastaDoChat.envio]; sem app de câmera, o aviso) e os arquivos. A foto da
 *   câmera que sai de cima do campo sem ir (o ×, ou a conversa que fecha) sai também do celular ([Anexos.descartar]).
 * - **O Enviar** é um lote só ([ChatSessao.enviar]): os anexos na ordem e o texto por último; os anexos saem do campo.
 * - **Os arquivos:** o toque baixa ([ChatSessao.arquivo]) e abre com o app que o Android escolher (sem app, o aviso); o
 *   "Salvar" pergunta ao Android onde guardar e copia o arquivo para lá (na falha, o aviso, e o que foi criado sai).
 * - O escrito, os anexos, a câmera e o Salvar em curso sobrevivem à tela recriada (o tema que muda, o Android que
 *   fecha o app no meio da câmera).
 */
@Composable
internal fun Conversa(
    sessao: ChatSessao,
    anexosDoChat: Anexos,
    pasta: PastaDoChat,
    conversa: Long,
    foto: Long?,
    irPara: (ChatTela?) -> Unit,
    onVoltar: () -> Unit,
    onLigar: (ramal: String) -> Unit,
) {
    DisposableEffect(conversa) {
        sessao.abrir(conversa)
        onDispose { sessao.fechar() }
    }
    val ui by sessao.ui.collectAsState()
    val context = LocalContext.current
    val escopo = rememberCoroutineScope()
    val foco = LocalFocusManager.current
    val toast = rememberToastDoChat()
    val eu = ui.eu
    val pessoa by rememberUpdatedState(eu)
    val aberta = ui.aberta?.takeIf { it.id == conversa }
    val agora = remember(aberta) { System.currentTimeMillis() }
    val anexos = rememberSaveable(saver = AnexosSalvos) { mutableStateListOf<AnexoEscolhido>() }
    // A foto que a câmera está tirando (o caminho na pasta do envio) e o arquivo que o Android está salvando.
    var fotoDaCamera by rememberSaveable { mutableStateOf<String?>(null) }
    var salvando by rememberSaveable(stateSaver = ArquivoSalvo) { mutableStateOf<Arquivo?>(null) }
    // Os arquivos baixando para abrir: um toque a mais não abre duas vezes.
    val abrindo = remember { mutableSetOf<String>() }

    // As escolhas descritas entram em cima do campo, com o aviso do que ficou de fora. A foto da câmera ([daCamera])
    // que não se lê, ou que não entrou, sai do celular.
    fun receber(uris: List<Uri>, daCamera: File? = null) {
        if (uris.isEmpty()) return
        escopo.launch {
            val escolhidos = withContext(Dispatchers.IO) { uris.mapNotNull { anexosDoChat.descrever(it.toString()) } }
            if (daCamera != null && escolhidos.isEmpty()) withContext(Dispatchers.IO) { daCamera.delete() }
            val r = anexosCom(anexos.toList(), escolhidos)
            anexos.clear()
            anexos.addAll(r.anexos)
            r.aviso?.let(toast::mostrar)
            for (a in escolhidos) if (a !in r.anexos) descartar(anexosDoChat, a, pessoa)
        }
    }

    // Os seletores do Android (os contratos ficam os mesmos: um contrato novo registraria o seletor de novo).
    val galeria = rememberLauncherForActivityResult(remember { PickMultipleVisualMedia(MAX_ANEXOS) }) { receber(it) }
    val umaFoto = rememberLauncherForActivityResult(remember { PickVisualMedia() }) { receber(listOfNotNull(it)) }
    val documentos = rememberLauncherForActivityResult(remember { OpenMultipleDocuments() }) { receber(it) }
    val camera = rememberLauncherForActivityResult(remember { TakePicture() }) { tirou ->
        val caminho = fotoDaCamera ?: return@rememberLauncherForActivityResult
        fotoDaCamera = null
        val arquivo = File(caminho)
        if (tirou) {
            receber(listOf(uriDoApp(context, arquivo)), daCamera = arquivo)
        } else {
            // A câmera fechou sem a foto: o que ela deixou sai.
            CoroutineScope(Dispatchers.IO).launch { arquivo.delete() }
        }
    }
    val salvarComo = rememberLauncherForActivityResult(SalvarComo) { destino ->
        val a = salvando ?: return@rememberLauncherForActivityResult
        salvando = null
        if (destino != null) escopo.launch { salvar(context, sessao, a, destino, toast) }
    }

    fun escolher(opcao: OpcaoDoClipe) {
        val vagas = MAX_ANEXOS - anexos.size
        if (vagas <= 0) return toast.mostrar(MANDE_ATE_10)
        try {
            when (opcao) {
                OpcaoDoClipe.GALERIA -> if (vagas > 1) {
                    galeria.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly, vagas))
                } else {
                    umaFoto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                }
                OpcaoDoClipe.ARQUIVO -> documentos.launch(arrayOf(QUALQUER_TIPO))
                OpcaoDoClipe.CAMERA -> {
                    val dela = eu ?: return
                    escopo.launch {
                        val arquivo = withContext(Dispatchers.IO) { fotoNova(pasta.envio(dela)) }
                        fotoDaCamera = arquivo.path
                        try {
                            camera.launch(uriDoApp(context, arquivo))
                        } catch (_: ActivityNotFoundException) {
                            fotoDaCamera = null
                            toast.mostrar(SEM_APP_DE_CAMERA)
                        }
                    }
                }
            }
        } catch (_: ActivityNotFoundException) {
            // Sem o seletor do Android (um celular sem ele): nada abre.
        }
    }

    fun abrir(a: Arquivo) {
        if (!abrindo.add(a.id)) return
        escopo.launch {
            try {
                when (val r = sessao.arquivo(a)) {
                    is Resultado.Ok -> if (!abrirComOAndroid(context, r.valor, tipoParaOAndroid(a))) {
                        toast.mostrar(SEM_APP_PARA_ABRIR)
                    }
                    is Resultado.Falha -> toast.mostrar(textoDaFalhaAoAbrir(r.texto))
                }
            } finally {
                abrindo.remove(a.id)
            }
        }
    }

    fun pedirParaSalvar(a: Arquivo) {
        salvando = a
        try {
            salvarComo.launch(ParaSalvar(nomeNaPasta(a.nome), tipoParaOAndroid(a)))
        } catch (_: ActivityNotFoundException) {
            salvando = null
            toast.mostrar(NAO_SALVOU)
        }
    }

    // A conversa que fecha leva a foto da câmera que ficou em cima do campo; a tela que o Android recria volta com os
    // anexos ([voltaDepois]), e as fotos ficam.
    DisposableEffect(Unit) {
        onDispose {
            if (!voltaDepois(context.activity())) {
                for (a in anexos.toList()) descartar(anexosDoChat, a, pessoa)
            }
        }
    }

    val daLista = ui.conversas.find { it.id == conversa }
    Box(Modifier.fillMaxSize()) {
        // Com a foto grande por cima, o leitor de tela só vê a foto.
        Box(Modifier.fillMaxSize().then(if (foto != null) Modifier.clearAndSetSemantics {} else Modifier)) {
            ConversaConteudo(
                conversa = daLista,
                aberta = aberta,
                eu = eu ?: 0L,
                conectado = ui.conectado,
                agora = agora,
                anexos = anexos,
                onVoltar = onVoltar,
                onLigar = onLigar,
                onMembros = { irPara(ChatTela.Membros(conversa)) },
                onMaisAntigas = sessao::maisAntigas,
                onEnviar = { texto ->
                    // Um Enviar é um lote só: os anexos, na ordem, e o texto por último.
                    sessao.enviar(texto, anexos.toList())
                    anexos.clear()
                },
                onTentarDeNovo = sessao::tentarDeNovo,
                onAbrirFoto = { mensagem ->
                    foco.clearFocus()
                    irPara(ChatTela.Foto(conversa, mensagem))
                },
                onAbrirArquivo = ::abrir,
                onSalvarArquivo = ::pedirParaSalvar,
                onClipe = ::escolher,
                onTirarAnexo = { n ->
                    if (n in anexos.indices) descartar(anexosDoChat, anexos.removeAt(n), pessoa)
                },
                toast = toast,
                miniatura = { a -> miniaturaDa(sessao, a) },
            )
        }
        if (foto != null) {
            val mensagem = aberta?.mensagens?.find { it.id == foto }
            if (mensagem?.arquivo != null) {
                FotoGrande(
                    sessao,
                    mensagem,
                    eu ?: 0L,
                    agora,
                    toast,
                    onFechar = onVoltar,
                    onSalvar = ::pedirParaSalvar,
                )
            } else {
                // A foto ainda não chegou (a tela que voltou com a conversa carregando): o fundo preto da foto grande;
                // com a conversa lida e sem ela, a conversa.
                Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {})
                val carregada = aberta != null && !aberta.carregando
                LaunchedEffect(carregada) { if (carregada) onVoltar() }
            }
        }
    }
}

/**
 * Um arquivo da pasta do app como outro app o recebe: a URI do FileProvider do app (AndroidManifest.xml e
 * res/xml/file_paths.xml), que só vale com a permissão de cada envio.
 */
internal fun uriDoApp(context: Context, arquivo: File): Uri =
    FileProvider.getUriForFile(context, DiagnosticsLog.authority(context), arquivo)

/**
 * O tipo de um arquivo para os apps do Android (o abrir, o Salvar e o compartilhar): o do envio, sem os parâmetros; o
 * genérico ("application/octet-stream"), ou nenhum, vira o do MimeTypeMap pela extensão do nome, se ele conhece.
 */
internal fun tipoParaOAndroid(a: Arquivo): String {
    val tipo = tipoSemParametros(a.tipo)
    if (tipo.isNotEmpty() && tipo != TIPO_GENERICO) return tipo
    val extensao = semDirecao(a.nome).substringAfterLast('.', "").lowercase(Locale.ROOT)
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extensao) ?: TIPO_GENERICO
}

/**
 * O "Salvar" do arquivo [a] no [destino] que o Android deu: o arquivo da pasta (baixado agora, se ainda não estava)
 * copiado para lá, fora da thread principal. Ele vai até o fim também se a tela sair. Na falha, o que o Android criou
 * sai, e o aviso: o do download ("Arquivo expirado", sem conexão…), ou "Não deu para salvar o arquivo. Tente de novo.".
 */
internal suspend fun salvar(context: Context, sessao: ChatSessao, a: Arquivo, destino: Uri, toast: ToastDoChat) {
    val app = context.applicationContext
    withContext(NonCancellable) {
        val r = sessao.arquivo(a)
        val copiou = r is Resultado.Ok && withContext(Dispatchers.IO) { copiar(app, r.valor, destino) }
        if (copiou) return@withContext
        withContext(Dispatchers.IO) { apagarODocumento(app, destino) }
        when (r) {
            is Resultado.Ok -> toast.mostrar(NAO_SALVOU)
            is Resultado.Falha -> r.texto?.let(toast::mostrar)
        }
    }
}

/** A miniatura da foto [a] (um JPEG de até 480 px na pasta da pessoa), lida fora da thread principal; null sem ela. */
internal suspend fun miniaturaDa(sessao: ChatSessao, a: Arquivo): ImageBitmap? {
    val arquivo = sessao.miniatura(a) ?: return null
    return withContext(Dispatchers.IO) {
        try {
            BitmapFactory.decodeFile(arquivo.path)?.asImageBitmap()
        } catch (_: OutOfMemoryError) {
            null
        }
    }
}

// O alto da conversa (o .topo-conversa do quadro): o gradiente do cabeçalho, de ponta a ponta (também atrás da barra de
// status), com a linha de baixo no escuro.
@Composable
private fun TopoDaConversa(
    conversa: Conversa?,
    nome: String,
    onVoltar: () -> Unit,
    onLigar: (String) -> Unit,
    onMembros: () -> Unit,
) {
    val colors = LocalStarsonicColors.current
    val grupo = conversa?.tipo == TipoDaConversa.GRUPO
    Row(
        Modifier
            .fillMaxWidth()
            .background(Starsonic.HeroGradient)
            .then(if (colors.isDark) Modifier.bottomLine(colors.border) else Modifier)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 8.dp, top = 14.dp, end = 14.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onVoltar)
                .semantics { contentDescription = VOLTAR_PARA_AS_CONVERSAS }
                .testTag("conversa-voltar"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                StarsonicIcons.ChevronLeft,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
        if (conversa != null) AvatarDoTopo(conversa)
        val com = conversa?.com
        if (grupo) {
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClick = onMembros)
                    .semantics { contentDescription = verOsMembrosDoGrupo(nome) }
                    .testTag("conversa-membros"),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(nome, style = NomeNoTopo, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(pessoasVerOsMembros(conversa.pessoas), style = SubNoTopo, color = SubDoTopo, maxLines = 1)
            }
        } else {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    nome,
                    style = NomeNoTopo,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                if (com != null) Text(ramalN(com.ramal), style = SubNoTopo, color = SubDoTopo, maxLines = 1)
            }
            if (com != null && !com.saiu) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Starsonic.Cyan)
                        .clickable(role = Role.Button) { onLigar(com.ramal) }
                        .semantics { contentDescription = ligarPara(com.nome, com.ramal) }
                        .testTag("conversa-ligar"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        StarsonicIcons.Phone,
                        contentDescription = null,
                        tint = Starsonic.OnCyan,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

// O avatar do alto (o .av de 40 dp, com o anel claro de 2 dp em volta): as iniciais, ou o ícone do grupo.
@Composable
private fun AvatarDoTopo(conversa: Conversa) {
    val anel = Modifier.drawBehind {
        drawCircle(Color.White.copy(alpha = 0.16f), radius = size.minDimension / 2 + 2.dp.toPx())
    }
    if (conversa.tipo == TipoDaConversa.GRUPO) {
        Box(
            anel.size(40.dp).background(Starsonic.BrandGradient, CircleShape).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Icon(StarsonicIcons.Group, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    } else {
        Avatar(initials(conversa.com?.nome.orEmpty()), anel, size = 40.dp, letters = 13.5.sp)
    }
}

// A lista das mensagens (o .mensagens do quadro; o [rotulo] é o nome dela para o leitor de tela): de baixo para cima,
// a mais nova embaixo; com as do alto à vista, as anteriores; uma nova leva ao fim só quem já estava nele.
@Composable
private fun Mensagens(
    aberta: ConversaAberta?,
    eu: Long,
    grupo: Boolean,
    rotulo: String,
    agora: Long,
    lista: LazyListState,
    onMaisAntigas: () -> Unit,
    onTentarDeNovo: (String) -> Unit,
    onAbrirFoto: (Long) -> Unit,
    onAbrirArquivo: (Arquivo) -> Unit,
    onSalvarArquivo: (Arquivo) -> Unit,
    miniatura: suspend (Arquivo) -> ImageBitmap?,
) {
    val fuso = ZoneId.systemDefault()
    val itens = remember(aberta, eu, grupo, agora, fuso) {
        aberta?.let { itensDa(it, eu, grupo, agora, fuso) }.orEmpty()
    }
    val chaves = remember(itens) { chavesDos(itens) }

    // A mais nova chegou: com a lista no fim (a até 80 dp dele, antes de a nova entrar), ela vai até a nova.
    val perto = with(LocalDensity.current) { PERTO_DO_FIM.roundToPx() }
    val noFim by remember(lista, perto) {
        derivedStateOf { lista.firstVisibleItemIndex == 0 && lista.firstVisibleItemScrollOffset <= perto }
    }
    val estavaNoFim = noFim
    val maisNova = chaves.lastOrNull()
    LaunchedEffect(maisNova) { if (estavaNoFim && maisNova != null) lista.scrollToItem(0) }

    // As anteriores, com as 3 do alto à vista: de novo a cada página que chega com o alto ainda à vista.
    val temMaisAntigas = aberta?.temMaisAntigas == true
    val pedir by rememberUpdatedState(onMaisAntigas)
    LaunchedEffect(lista, temMaisAntigas) {
        if (!temMaisAntigas) return@LaunchedEffect
        snapshotFlow {
            val info = lista.layoutInfo
            val alto = info.visibleItemsInfo.maxOfOrNull { it.index } ?: -1
            (info.totalItemsCount > 0 && alto >= info.totalItemsCount - ITENS_DO_ALTO) to info.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (noAlto, _) -> if (noAlto) pedir() }
    }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = rotulo }
            .testTag("conversa-mensagens"),
        state = lista,
        reverseLayout = true,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom),
    ) {
        // De trás para a frente: o 0 da lista é a mais nova, embaixo.
        val ultimo = itens.lastIndex
        items(
            count = itens.size,
            key = { chaves[ultimo - it] },
            contentType = { tipoDoItem(itens[ultimo - it]) },
        ) { i ->
            when (val item = itens[ultimo - i]) {
                is ItemDaConversa.Dia -> SeparadorDoDia(item.texto)
                is ItemDaConversa.AvisoDoGrupo -> AvisoNaConversa(item)
                is ItemDaConversa.DaMensagem ->
                    BalaoDaMensagem(item, miniatura, onAbrirFoto, onAbrirArquivo, onSalvarArquivo)
                is ItemDaConversa.DoPendente -> BalaoDoPendente(item.pendente, onTentarDeNovo)
            }
        }
    }
}

// O tipo de um item, para a lista reaproveitar os de um mesmo tipo.
private fun tipoDoItem(item: ItemDaConversa): Int = when (item) {
    is ItemDaConversa.Dia -> 0
    is ItemDaConversa.AvisoDoGrupo -> 1
    is ItemDaConversa.DaMensagem -> 2
    is ItemDaConversa.DoPendente -> 3
}

// Na conversa a dois com quem saiu do chat, no lugar do escrever (o .conversa-saiu do PC): "<nome> saiu do chat.".
@Composable
private fun SaiuDoChat(nome: String) {
    val colors = LocalStarsonicColors.current
    Text(
        saiuDoChat(nome),
        style = Saiu,
        color = colors.textMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .linhaEmCima(colors.border)
            .navigationBarsPadding()
            .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 16.dp),
    )
}

// O "Salvar como" do Android (o CreateDocument, com o tipo de cada arquivo): o Android pergunta onde guardar o arquivo
// com o nome dado e devolve o lugar (null: a pessoa desistiu).
private object SalvarComo : ActivityResultContract<ParaSalvar, Uri?>() {
    override fun createIntent(context: Context, input: ParaSalvar): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.tipo)
            .putExtra(Intent.EXTRA_TITLE, input.nome)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent.takeIf { resultCode == Activity.RESULT_OK }?.data
}

// O que o Salvar pede ao Android: o nome e o tipo.
private class ParaSalvar(val nome: String, val tipo: String)

// Abre o [arquivo] com o app que o Android escolher (o "Abrir com" dele, quando há mais de um), só para ler. false:
// nenhum app deste celular abre o [tipo].
private fun abrirComOAndroid(context: Context, arquivo: File, tipo: String): Boolean {
    val ver = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uriDoApp(context, arquivo), tipo)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return try {
        context.startActivity(ver)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

/**
 * O "Compartilhar" do [arquivo], com o [tipo]: a lista de apps do Android (o ACTION_SEND), que recebe o arquivo só para
 * ler.
 */
internal fun compartilhar(context: Context, arquivo: File, tipo: String) {
    val uri = uriDoApp(context, arquivo)
    val enviar = Intent(Intent.ACTION_SEND)
        .setType(tipo)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .apply { clipData = ClipData.newRawUri("", uri) }
    try {
        context.startActivity(Intent.createChooser(enviar, null))
    } catch (_: ActivityNotFoundException) {
        // Sem a lista de apps do Android: nada a fazer.
    }
}

// Copia o [arquivo] da pasta para o [destino] que o Android deu. false: não deu.
private fun copiar(context: Context, arquivo: File, destino: Uri): Boolean = try {
    val saida = context.contentResolver.openOutputStream(destino)
    saida?.use { para -> arquivo.inputStream().use { it.copyTo(para) } } != null
} catch (_: Exception) {
    false
}

// O documento que o Android criou para um Salvar que não deu sai (se o app dele deixa).
private fun apagarODocumento(context: Context, documento: Uri) {
    try {
        DocumentsContract.deleteDocument(context.contentResolver, documento)
    } catch (_: Exception) {
        // O app do lugar escolhido não deixa: o arquivo vazio fica, como a pessoa o criou.
    }
}

// O anexo que sai de cima do campo sem ir: a foto da câmera sai do celular (fora da thread principal).
private fun descartar(anexos: Anexos, anexo: AnexoEscolhido, pessoa: Long?) {
    if (pessoa == null) return
    CoroutineScope(Dispatchers.IO).launch { anexos.descartar(anexo, pessoa) }
}

// O arquivo novo da câmera na [pasta] do envio: IMG_<aaaaMMdd_HHmmss>.jpg, na hora de agora (com "_2", "_3"… se já há
// um com esse nome).
private fun fotoNova(pasta: File): File {
    val base = "IMG_" + LocalDateTime.now().format(HORA_DA_FOTO)
    var arquivo = File(pasta, "$base.jpg")
    var n = 2
    while (arquivo.exists()) arquivo = File(pasta, "${base}_${n++}.jpg")
    return arquivo
}

// A activity da tela (para saber se ela está sendo recriada).
private fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

// A tela que sai agora volta depois, com o que estava salvo: a [atividade] que o Android recria (a configuração que
// muda) ou que ele fecha sem a pessoa ter saído (para voltar depois). A conversa que a pessoa deixa (com a activity
// viva, ou a que termina) não volta.
private fun voltaDepois(atividade: Activity?): Boolean {
    if (atividade == null) return false
    if (atividade.isChangingConfigurations) return true
    val fechada = (atividade as? LifecycleOwner)?.lifecycle?.currentState == Lifecycle.State.DESTROYED
    return fechada && !atividade.isFinishing
}

// Os anexos em cima do campo sobrevivem à tela recriada: o endereço, o nome, o tipo e o tamanho de cada um.
private val AnexosSalvos = listSaver<SnapshotStateList<AnexoEscolhido>, String>(
    save = { lista -> lista.flatMap { listOf(it.uri, it.nome, it.tipo, it.tamanho.toString()) } },
    restore = { partes ->
        partes.chunked(4).map { (uri, nome, tipo, tamanho) ->
            AnexoEscolhido(uri, nome, tipo, tamanho.toLongOrNull() ?: -1L)
        }.toMutableStateList()
    },
)

// O arquivo do Salvar em curso sobrevive à tela recriada: o id, o nome e o tipo (o que o download e o Salvar usam).
private val ArquivoSalvo = Saver<Arquivo?, ArrayList<String>>(
    save = { a -> a?.let { arrayListOf(it.id, it.nome, it.tipo) } },
    restore = { (id, nome, tipo) -> Arquivo(id, nome, tipo, 0, false, false, false) },
)

/** O tipo dos arquivos que o Android não sabe dizer. */
private const val TIPO_GENERICO = "application/octet-stream"

// Os arquivos do clipe: qualquer tipo.
private const val QUALQUER_TIPO = "*/*"

// Uma mensagem nova só leva ao fim quem está a até 80 dp dele (o PERTO_DO_FIM_PX do PC).
private val PERTO_DO_FIM = 80.dp

// As anteriores vêm com as 3 do alto à vista.
private const val ITENS_DO_ALTO = 3

private val HORA_DA_FOTO: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT)

// A linha de baixo do alto (o .topo-sub): o cinza claro, nos dois temas.
private val SubDoTopo = StarsonicColors.Dark.textMuted

private val Base = TextStyle(
    fontFamily = PlusJakartaSans,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

// .topo-nome e .topo-sub do quadro, e o "saiu do chat" (o .conversa-saiu do PC)
internal val NomeNoTopo =
    Base.copy(fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em, lineHeight = 1.25.em)
internal val SubNoTopo = Base.copy(fontSize = 12.5.sp, lineHeight = 1.3.em)
private val Saiu = Base.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.45.em)
