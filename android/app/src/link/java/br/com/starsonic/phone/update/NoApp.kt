package br.com.starsonic.phone.update

import br.com.starsonic.phone.App
import br.com.starsonic.phone.distribuicao.AtualizacoesDoLink

/** O atualizador do app (versão do link), para o [UpdateWorker], o [AndroidInstaller] e os testes do emulador. */
val App.updater: Updater get() = (atualizacoes as AtualizacoesDoLink).updater

/** A instalação pelo Android (versão do link). */
val App.updateInstaller: AndroidInstaller get() = (atualizacoes as AtualizacoesDoLink).installer
