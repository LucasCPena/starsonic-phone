package br.com.starsonic.phone.settings

import br.com.starsonic.phone.agenda.ListaGuardada
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.location.LocationUi
import br.com.starsonic.phone.location.textoDoExpediente
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone

/**
 * A linha de baixo do "Atender automaticamente" nas Configurações (spec 8 e 10, R27), como no Windows
 * (windows/ui/src/format.ts, autoAnswerLine): "Assim que tocar" na hora (0 s), "Depois de 1 segundo tocando" e
 * "Depois de <n> segundos tocando".
 */
fun autoAnswerLine(seconds: Int): String = when {
    seconds <= 0 -> "Assim que tocar"
    seconds == 1 -> "Depois de 1 segundo tocando"
    else -> "Depois de $seconds segundos tocando"
}

/**
 * O nome de uma opção do "Tempo para atender" (spec 5 e 10), como no Windows (Configuracoes.tsx): "Na hora" para 0 s e
 * "<n> s" para as outras.
 */
fun autoAnswerOption(seconds: Int): String = if (seconds == 0) "Na hora" else "$seconds s"

/** O título da linha da conta nas Configurações: "2003 · Bruno Lima", ou só o ramal se a conta não tem nome. */
fun accountTitle(account: Account): String =
    if (account.nome.isEmpty()) account.ramal else "${account.ramal} · ${account.nome}"

/**
 * As linhas do item "Chat da empresa" nas Configurações. Sem a ligação, uma só ("Este celular não está ligado ao
 * chat."). Ligado, a primeira diz a empresa, com um ponto só no fim; a segunda vem com a localização da empresa
 * ligada e a marca da pessoa: a pausa, ou o expediente (sem texto de expediente, ela não vem).
 */
fun linhasDoChat(ui: LocationUi): List<String> {
    val empresa = ui.empresa ?: return listOf(NOT_LINKED)
    val primeira = "Ligado ao chat da $empresa".let { if (it.endsWith(".")) it else "$it." }
    if (!ui.ligada || !ui.manda) return listOf(primeira)
    if (ui.pausada) return listOf(primeira, "Localização pausada pela empresa.")
    val expediente = ui.expediente?.let(::textoDoExpediente).orEmpty()
    return if (expediente.isEmpty()) listOf(primeira) else listOf(primeira, "Localização no expediente: $expediente.")
}

/** A frase do item "Chat da empresa" (e da tela dele) quando o celular não está ligado. */
const val NOT_LINKED = "Este celular não está ligado ao chat."

/**
 * A linha da lista da empresa na tela Chat da empresa (a spec da agenda no celular, 3.2), com o readTime e o
 * contactCount do PC: "Lista da empresa: 230 contatos · atualizada às 14:32", com a lista lida no mesmo dia de [agora],
 * e "Lista da empresa: 1 contato · atualizada em 03/12 às 14:32", lida em outro dia; a hora e o dia no [fuso] do
 * celular. A hora é a [lidaEm], a da última leitura boa que o celular sabe (a do AgendaDaEmpresa.lidaEm, que o 304
 * também muda); sem ela, a da [lista]. Null sem lista: [lista] null, ou a da empresa sem lista (a versão vazia).
 */
fun linhaDaLista(
    lista: ListaGuardada?,
    agora: Long,
    fuso: TimeZone = TimeZone.getDefault(),
    lidaEm: Long? = null,
): String? {
    if (lista == null || lista.versao.isEmpty()) return null
    val zona = fuso.toZoneId()
    val lida = Instant.ofEpochMilli(lidaEm ?: lista.lidaEm).atZone(zona)
    val hora = "às ${lida.format(HORA)}"
    val quando = if (lida.toLocalDate() == Instant.ofEpochMilli(agora).atZone(zona).toLocalDate()) {
        hora
    } else {
        "em ${lida.format(DIA)} $hora"
    }
    val contatos = if (lista.contatos.size == 1) "1 contato" else "${lista.contatos.size} contatos"
    return "Lista da empresa: $contatos · atualizada $quando"
}

private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")
private val HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", PT_BR)
private val DIA: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM", PT_BR)
