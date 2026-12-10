package br.com.starsonic.phone.chat.telas

import br.com.starsonic.phone.chat.AnexoEscolhido
import br.com.starsonic.phone.chat.ConversaAberta
import br.com.starsonic.phone.chat.MANDE_ATE_10
import br.com.starsonic.phone.chat.MAX_ANEXOS
import br.com.starsonic.phone.chat.MAX_ARQUIVO
import br.com.starsonic.phone.chat.MAX_TEXTO
import br.com.starsonic.phone.chat.Mensagem
import br.com.starsonic.phone.chat.PASSA_DE_25_MB
import br.com.starsonic.phone.chat.Pendente
import br.com.starsonic.phone.chat.TipoDaMensagem
import br.com.starsonic.phone.chat.VOCE
import br.com.starsonic.phone.chat.nomeDaPessoa
import br.com.starsonic.phone.chat.textoDoAvisoDeGrupo
import br.com.starsonic.phone.main.clockTime
import br.com.starsonic.phone.main.dayGroup
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

// O que a tela da conversa mostra e guarda, sem o Android (a tradução do itensDa do Conversa.tsx, do "Faltam" do
// Escrever.tsx e do anexar do useAnexos do PC): os itens da lista, as chaves deles, o que falta do texto e os anexos
// que entram.

/**
 * Uma linha da lista da conversa, da mais antiga para a mais nova. O texto (`toString`) de cada uma mostra só ids e
 * tipos: o nome de uma pessoa, o texto de uma mensagem e o dia nunca vão parar num log.
 */
sealed interface ItemDaConversa {
    /** O separador antes da primeira mensagem de um dia: "Hoje", "Ontem" ou a data ([dayGroup]). */
    data class Dia(val texto: String) : ItemDaConversa {
        override fun toString(): String = "Dia"
    }

    /**
     * Um aviso de grupo ("Você pôs Igor Mendes no grupo", o [textoDoAvisoDeGrupo]), a mensagem [id]: o id é a chave
     * dele na lista, porque dois avisos podem ter o mesmo texto.
     */
    data class AvisoDoGrupo(val texto: String, val id: Long) : ItemDaConversa {
        override fun toString(): String = "AvisoDoGrupo(id=$id)"
    }

    /** Uma mensagem: a [minha] à direita; com [mostraAutor] (as dos outros, no grupo), o nome de quem mandou. */
    data class DaMensagem(val mensagem: Mensagem, val minha: Boolean, val mostraAutor: Boolean) : ItemDaConversa {
        override fun toString(): String =
            "DaMensagem(mensagem=${mensagem.id}, tipo=${mensagem.tipo}, minha=$minha, mostraAutor=$mostraAutor)"
    }

    /** Uma minha que ainda não chegou ao servidor: "Enviando…" ou "Não enviada". */
    data class DoPendente(val pendente: Pendente) : ItemDaConversa {
        override fun toString(): String = "DoPendente(pendente=${pendente.idLocal}, estado=${pendente.estado})"
    }
}

/**
 * Os itens da [aberta] para a pessoa [eu], vistos em [agora] (o itensDa do PC): o separador antes da primeira de cada
 * dia (o dia pela data no [fuso]), os avisos de grupo e as mensagens (a minha pelo id do autor; o nome de quem mandou
 * só nas dos outros num [grupo]) e, no fim, os pendentes, depois de um separador de hoje quando a última é de outro
 * dia.
 */
fun itensDa(aberta: ConversaAberta, eu: Long, grupo: Boolean, agora: Long, fuso: ZoneId): List<ItemDaConversa> {
    val itens = mutableListOf<ItemDaConversa>()
    var dia: LocalDate? = null
    fun separar(ms: Long) {
        val data = Instant.ofEpochMilli(ms).atZone(fuso).toLocalDate()
        if (data == dia) return
        dia = data
        itens += ItemDaConversa.Dia(dayGroup(ms, agora, fuso))
    }
    for (m in aberta.mensagens) {
        separar(m.criadaEm)
        itens += if (m.tipo == TipoDaMensagem.AVISO) {
            ItemDaConversa.AvisoDoGrupo(m.aviso?.let { textoDoAvisoDeGrupo(it, eu) }.orEmpty(), m.id)
        } else {
            val minha = m.autor?.id == eu
            ItemDaConversa.DaMensagem(m, minha, mostraAutor = grupo && !minha)
        }
    }
    if (aberta.pendentes.isNotEmpty()) separar(agora)
    aberta.pendentes.mapTo(itens) { ItemDaConversa.DoPendente(it) }
    return itens
}

/**
 * A chave de cada um dos [itens] na lista da tela: única na conversa e a mesma de uma página para a outra. A mensagem e
 * o aviso vão pelo id ("m123"), o pendente pelo idLocal ("p:<idLocal>"), e o separador pela chave do item que vem logo
 * depois dele, com um "d" na frente (o mesmo dia pode aparecer duas vezes, com o relógio do servidor que voltou).
 */
fun chavesDos(itens: List<ItemDaConversa>): List<String> {
    val chaves = arrayOfNulls<String>(itens.size)
    var depois = ""
    for (i in itens.indices.reversed()) {
        val chave = when (val item = itens[i]) {
            is ItemDaConversa.Dia -> "d$depois"
            is ItemDaConversa.AvisoDoGrupo -> "m${item.id}"
            is ItemDaConversa.DaMensagem -> "m${item.mensagem.id}"
            is ItemDaConversa.DoPendente -> "p:${item.pendente.idLocal}"
        }
        chaves[i] = chave
        depois = chave
    }
    return chaves.map { it.orEmpty() }
}

/** O "Faltam" do escrever aparece com 200 ou menos. */
internal const val FALTAM_A_PARTIR_DE = 200

/** Quanto falta do texto: os 4.000 pontos de código de uma mensagem menos os do [texto] (um emoji conta 1). */
fun restam(texto: String): Int = MAX_TEXTO - texto.codePointCount(0, texto.length)

/** O [texto] como o campo de escrever o guarda: os primeiros 4.000 pontos de código (o limitCharacters do PC). */
fun noCampo(texto: String): String =
    if (restam(texto) >= 0) texto else texto.substring(0, texto.offsetByCodePoints(0, MAX_TEXTO))

/**
 * Os anexos em cima do campo depois de uma escolha, e o [aviso] do que ficou de fora (null: entraram todos). O texto
 * (`toString`) só conta: nem o nome nem o endereço de um anexo.
 */
data class Anexados(val anexos: List<AnexoEscolhido>, val aviso: String?) {
    override fun toString(): String = "Anexados(anexos=${anexos.size}, aviso=${aviso != null})"
}

/**
 * Os [atuais] com os [novos] escolhidos (o anexar do useAnexos do PC): o de mais de 25 MB fica de fora (a escolha mede
 * o que o app não diz o tamanho, [tamanhoDaEscolha]: o que passa de 25 MB já chega com o tamanho acima do limite, e o
 * que ficou sem tamanho é medido de novo no envio), e cabem até 10, na ordem. O aviso é "Mande até 10 arquivos de uma vez."
 * quando um que cabia ficou de fora pelo número, senão "Este arquivo passa de 25 MB." quando um passou do tamanho.
 */
fun anexosCom(atuais: List<AnexoEscolhido>, novos: List<AnexoEscolhido>): Anexados {
    val cabem = novos.filter { it.tamanho <= MAX_ARQUIVO }
    val entram = cabem.take(maxOf(0, MAX_ANEXOS - atuais.size))
    val aviso = when {
        entram.size < cabem.size -> MANDE_ATE_10
        cabem.size < novos.size -> PASSA_DE_25_MB
        else -> null
    }
    return Anexados(atuais + entram, aviso)
}

/**
 * A linha de baixo da foto grande (o quadro 13): quem mandou ("Você", na minha) e quando, "Ana Souza · hoje, 09:38" (o
 * dia do separador, com a primeira letra minúscula no meio da frase).
 */
fun linhaDaFoto(mensagem: Mensagem, eu: Long, agora: Long, fuso: ZoneId): String {
    val quem = mensagem.autor?.let { if (it.id == eu) VOCE else nomeDaPessoa(it) }.orEmpty()
    val dia = dayGroup(mensagem.criadaEm, agora, fuso).replaceFirstChar { it.lowercase(PT_BR) }
    return "$quem · $dia, ${clockTime(mensagem.criadaEm, fuso)}"
}

/**
 * De quanto em quanto pixel a foto grande é lida (o inSampleSize, uma potência de 2) para uma foto de [largura] ×
 * [altura] caber na tela de [larguraDaTela] × [alturaDaTela] sem perder nitidez: a maior amostra que ainda deixa a foto
 * do tamanho em que ela aparece, deitada ou de pé (a orientação do Exif pode girá-la). Com medidas que não valem, 1.
 */
fun amostraDaFoto(largura: Int, altura: Int, larguraDaTela: Int, alturaDaTela: Int): Int {
    if (largura <= 0 || altura <= 0 || larguraDaTela <= 0 || alturaDaTela <= 0) return 1
    val escala = maxOf(
        minOf(larguraDaTela.toDouble() / largura, alturaDaTela.toDouble() / altura),
        minOf(larguraDaTela.toDouble() / altura, alturaDaTela.toDouble() / largura),
    )
    var amostra = 1
    while (escala * amostra * 2 <= 1.0) amostra *= 2
    return amostra
}

private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")
