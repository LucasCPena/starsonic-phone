package br.com.starsonic.phone.distribuicao

import br.com.starsonic.phone.App
import java.util.concurrent.Executors

/** Como o diagnóstico chama esta versão do app. */
const val NOME_DA_DISTRIBUICAO = "versão da loja"

/** A atualização desta versão: a da Google Play, e o app só limpa o que a versão do link deixou. */
fun criarAtualizacoes(app: App): Atualizacoes {
    // Uma thread própria e curta: a limpeza mexe no disco, e a thread principal não espera por ela.
    val limpeza = Executors.newSingleThreadExecutor { tarefa ->
        Thread(tarefa, "starsonic-loja").apply { isDaemon = true }
    }
    return AtualizacoesDaLoja(AndroidLimpezaDoLink(app), limpeza::execute)
}
