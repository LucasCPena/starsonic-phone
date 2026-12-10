package br.com.starsonic.phone.distribuicao

import android.content.Intent
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow

/**
 * A atualização do app, que depende da versão: a do link se atualiza pelo GitHub; a da loja deixa isso à Google Play
 * (e só limpa o que a versão do link deixou). O resto do app só fala com esta interface ([criarAtualizacoes] é de cada
 * versão).
 */
interface Atualizacoes {
    /** O começo do app ([br.com.starsonic.phone.App.onCreate]): o link agenda a verificação de 24 h. */
    fun comecar()

    /** O app está (ou deixou de estar) na tela: a MainActivity avisa no onStart (`true`) e no onStop (`false`). */
    fun naTela(naTela: Boolean)

    /** A procura ao abrir o app, se a última foi há 15 minutos ou mais; vem depois do `naTela(true)`. */
    fun procurarAoAbrir()

    /**
     * A confirmação do instalador do Android (a atualização baixada e conferida), segurada enquanto há uma ligação
     * ([emLigacao]). A da loja só emite `null`.
     */
    fun confirmacoes(emLigacao: Flow<Boolean>): Flow<Intent?>

    /** Tira a [confirmacao] da fila e diz se ela é para abrir agora. A da loja devolve `false`. */
    fun tomarConfirmacao(confirmacao: Intent): Boolean

    /** O aviso de atualização, por cima das telas (também das do chat). A da loja não desenha nada. */
    @Composable
    fun Aviso()
}

/** Os nomes que o link usa para se atualizar e que a loja limpa do que ele deixou no celular. */
object NomesDaAtualizacao {
    /** O trabalho único da verificação de 24 h, no WorkManager. */
    const val TRABALHO = "atualizacao"

    /** O canal das notificações de atualização. */
    const val CANAL = "atualizacao"

    /** As preferências da atualização (a hora da última verificação e o "Agora não"). */
    const val PREFERENCIAS = "atualizacao"

    /** O APK baixado, na pasta de cache do app. */
    const val APK = "update.apk"
}
