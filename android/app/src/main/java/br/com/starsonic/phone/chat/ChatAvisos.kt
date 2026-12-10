package br.com.starsonic.phone.chat

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import br.com.starsonic.phone.R

// As notificações do chat (spec 7). Cada conversa tem uma só, atualizada a cada mensagem; a da tela bloqueada diz só
// "Chat" e "Nova mensagem". Nenhum nome nem texto vai para um log, e nenhum método lança: a sessão os chama na thread
// do estado, onde uma exceção deixaria uma troca de pessoa pela metade.

internal const val CANAL_DAS_MENSAGENS_ID = "chat-mensagens"
internal const val TAG_DO_COMPUTADOR = "chat-computador"
private const val ID_DA_NOTIFICACAO = 1
private const val MAXIMO_DE_LINHAS = 5

internal fun tagDaConversa(conversa: Long): String = "chat-$conversa"

/** Das [tags] das notificações ativas do app, as do chat: "chat-<id>" e [TAG_DO_COMPUTADOR]. */
internal fun tagsDoChat(tags: List<String?>): List<String> = tags.filterNotNull().filter { it.startsWith("chat-") }

/** As 5 linhas mais novas do aviso da conversa, a [nova] por último. */
internal fun linhasDoAviso(anteriores: List<String>, nova: String): List<String> =
    (anteriores + nova).takeLast(MAXIMO_DE_LINHAS)

/** A linha de uma mensagem no aviso: na dupla, o texto do aviso; no grupo, "<primeiro nome>: <texto do aviso>". */
internal fun linhaDoAviso(conversa: Conversa, mensagem: Mensagem): String {
    val texto = textoDoAviso(mensagem)
    val autor = mensagem.autor
    return if (conversa.tipo == TipoDaConversa.GRUPO && autor != null) "${primeiroNome(autor.nome)}: $texto" else texto
}

/** Os avisos do chat como notificações do Android. [abrirConversa] dá o toque que abre a conversa. */
class AndroidChatAvisos(
    private val context: Context,
    private val abrirConversa: (Long) -> PendingIntent,
) : AvisosDoChat {
    private val manager: NotificationManager? = runCatching {
        context.getSystemService(NotificationManager::class.java)
    }.getOrNull()
    private val linhas = HashMap<Long, List<String>>() // só a thread do estado da sessão mexe
    private val tags = HashSet<String>()

    init {
        seguro {
            manager?.createNotificationChannel(
                NotificationChannel(CANAL_DAS_MENSAGENS_ID, CANAL_DAS_MENSAGENS, NotificationManager.IMPORTANCE_HIGH),
            )
            varrer()
        }
    }

    override fun mensagem(conversa: Conversa, mensagem: Mensagem, comSom: Boolean) = seguro {
        val atuais = linhasDoAviso(linhas[conversa.id].orEmpty(), linhaDoAviso(conversa, mensagem))
        linhas[conversa.id] = atuais
        postarConversa(
            conversa, tituloDoAviso(conversa, mensagem), textoDoAviso(mensagem), atuais, comSom,
        )
    }

    override fun resumo(conversa: Conversa, comSom: Boolean) = seguro {
        val texto = mensagensNaoLidas(conversa.naoLidas)
        linhas.remove(conversa.id)
        postarConversa(conversa, nomeDaConversa(conversa), texto, listOf(texto), comSom)
    }

    override fun computadorNovo(computador: String, comSom: Boolean) = seguro {
        if (!podeAvisar()) return@seguro
        val texto = computadorNovo(computador)
        val notificacao = NotificationCompat.Builder(context, CANAL_DAS_MENSAGENS_ID)
            .setSmallIcon(R.drawable.ic_stat_starsonic)
            .setContentTitle(AVISO_PUBLICO_TITULO)
            .setContentText(texto)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setSilent(!comSom)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publica())
            .setContentIntent(abrirConversa(0L)) // sem conversa: leva à aba Chat
            .build()
        manager?.notify(TAG_DO_COMPUTADOR, ID_DA_NOTIFICACAO, notificacao)
        tags.add(TAG_DO_COMPUTADOR)
    }

    override fun lida(conversa: Long) = seguro {
        linhas.remove(conversa)
        val tag = tagDaConversa(conversa)
        tags.remove(tag)
        manager?.cancel(tag, ID_DA_NOTIFICACAO)
    }

    override fun limpar() = seguro {
        linhas.clear()
        val saidas = tags.toList()
        tags.clear()
        for (tag in saidas) runCatching { manager?.cancel(tag, ID_DA_NOTIFICACAO) }
        seguro { varrer() }
    }

    /**
     * Cancela toda notificação ativa do chat, também a de um processo que morreu: ela ainda mostra o texto da pessoa
     * de antes. As do app que não são do chat (a conexão, as ligações, as atualizações) ficam.
     */
    private fun varrer() {
        val ativas = manager?.activeNotifications ?: return
        for (n in ativas) {
            val tag = n.tag
            if (tagsDoChat(listOf(tag)).isNotEmpty()) runCatching { manager?.cancel(tag, n.id) }
        }
    }

    private fun postarConversa(c: Conversa, titulo: String, texto: String, lista: List<String>, comSom: Boolean) {
        if (!podeAvisar()) return
        val estilo = NotificationCompat.InboxStyle()
        for (linha in lista) estilo.addLine(linha)
        val notificacao = NotificationCompat.Builder(context, CANAL_DAS_MENSAGENS_ID)
            .setSmallIcon(R.drawable.ic_stat_starsonic)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(estilo)
            .setNumber(c.naoLidas)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setSilent(!comSom)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publica())
            .setContentIntent(abrirConversa(c.id))
            .build()
        val tag = tagDaConversa(c.id)
        manager?.notify(tag, ID_DA_NOTIFICACAO, notificacao)
        tags.add(tag)
    }

    /** A versão da tela bloqueada: sem nome e sem texto. */
    private fun publica() = NotificationCompat.Builder(context, CANAL_DAS_MENSAGENS_ID)
        .setSmallIcon(R.drawable.ic_stat_starsonic)
        .setContentTitle(AVISO_PUBLICO_TITULO)
        .setContentText(AVISO_PUBLICO_TEXTO)
        .build()

    /** Sem a permissão de notificações (Android 13 ou mais), nada sai. */
    private fun podeAvisar(): Boolean =
        manager != null && (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            )

    // Nenhuma falha sai daqui, e a mensagem dela (que pode ter um nome ou um texto) não vai para lugar nenhum.
    private inline fun seguro(bloco: () -> Unit) {
        try {
            bloco()
        } catch (_: Exception) {
        }
    }
}
