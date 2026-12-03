package br.com.starsonic.phone.chat

import br.com.starsonic.phone.main.clockTime
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

// Como o chat escreve uma conversa: a tradução de windows/ui/src/chat/formato.ts (e do `fold` do format.ts).

/** Os primeiros 120 pontos de código da mensagem vão no texto do aviso. */
private const val COMECO_NO_AVISO = 120

private val DIAS_DA_SEMANA = arrayOf("Dom", "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb")

private val MARCAS_COMBINANTES = Regex("[̀-ͯ]")

/** Minúsculas, sem acento: para a busca (o `fold` do format.ts). */
fun fold(texto: String): String =
    MARCAS_COMBINANTES.replace(Normalizer.normalize(texto, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)

/** Os primeiros [max] pontos de código do texto (o `limitCharacters` do format.ts). */
private fun limitarPontos(texto: String, max: Int): String =
    if (texto.codePointCount(0, texto.length) > max) texto.substring(0, texto.offsetByCodePoints(0, max)) else texto

private fun doisDigitos(n: Int): String = n.toString().padStart(2, '0')

/**
 * A hora da lista: "09:41" para hoje, "Ontem", o dia da semana dos últimos 6 dias ("Seg"), depois "dd/MM", e
 * "dd/MM/yyyy" para outro ano. Uma hora no futuro (o relógio do servidor adiantado) é a de hoje. Os dias contam pela
 * data no [zona].
 */
fun horaDaLista(
    ms: Long,
    agora: Long = System.currentTimeMillis(),
    zona: ZoneId = ZoneId.systemDefault(),
): String {
    val data: LocalDate = Instant.ofEpochMilli(ms).atZone(zona).toLocalDate()
    val hoje: LocalDate = Instant.ofEpochMilli(agora).atZone(zona).toLocalDate()
    val dias = ChronoUnit.DAYS.between(data, hoje)
    return when {
        dias <= 0 -> clockTime(ms, zona)
        dias == 1L -> "Ontem"
        dias <= 6 -> DIAS_DA_SEMANA[data.dayOfWeek.value % 7]
        else -> {
            val diaMes = "${doisDigitos(data.dayOfMonth)}/${doisDigitos(data.monthValue)}"
            if (data.year == hoje.year) diaMes else "$diaMes/${data.year}"
        }
    }
}

/** O nome da conversa: o do grupo, ou o da outra pessoa da dupla (com " (saiu)" se ela saiu do chat). */
fun nomeDaConversa(c: Conversa): String =
    if (c.tipo == TipoDaConversa.GRUPO) c.nome.orEmpty() else c.com?.let { nomeDaPessoa(it) }.orEmpty()

/** O nome da conversa para a busca: sem acento e sem caixa (e sem o " (saiu)"). */
fun nomeParaBusca(c: Conversa): String =
    fold(if (c.tipo == TipoDaConversa.GRUPO) c.nome.orEmpty() else c.com?.nome.orEmpty())

/**
 * A busca dos colegas: o nome sem acento e sem caixa, ou o ramal, como foi digitado; os espaços das pontas não
 * contam. Sem nada digitado, todos.
 */
fun pessoasDaBusca(pessoas: List<Pessoa>, busca: String): List<Pessoa> {
    val texto = busca.trim()
    if (texto.isEmpty()) return pessoas
    val termo = fold(texto)
    return pessoas.filter { fold(it.nome).contains(termo) || it.ramal.contains(texto) }
}

internal fun primeiroNome(nome: String): String =
    nome.trim().split(Regex("\\s+")).firstOrNull()?.takeIf { it.isNotEmpty() } ?: nome

/**
 * A prévia da última mensagem: "Você: <texto>" para a minha; num grupo, "<primeiro nome>: <texto>" para a dos outros.
 * Uma foto é "Foto", um arquivo é o nome dele, e um aviso de grupo é o texto do aviso. A linha toda vai sem as marcas
 * de direção.
 */
fun previa(c: Conversa, euId: Long): String = semDirecao(previaComMarcas(c, euId))

private fun previaComMarcas(c: Conversa, euId: Long): String {
    val m = c.ultima ?: return ""
    if (m.tipo == TipoDaMensagem.AVISO) return m.aviso?.let { textoDoAvisoDeGrupo(it, euId) }.orEmpty()
    val conteudo = if (m.tipo == TipoDaMensagem.ARQUIVO) {
        if (m.arquivo?.foto == true) FOTO else m.arquivo?.nome.orEmpty()
    } else {
        m.texto.orEmpty()
    }
    if (m.autor?.id == euId) return "$VOCE: $conteudo"
    if (c.tipo == TipoDaConversa.GRUPO && m.autor != null) return "${primeiroNome(m.autor.nome)}: $conteudo"
    return conteudo
}

/** O título do aviso: o nome de quem mandou; num grupo, "<nome> no <grupo>" ("Carla Dias no Entregas zona sul"). */
fun tituloDoAviso(c: Conversa, m: Mensagem): String {
    val autor = m.autor?.nome ?: if (c.tipo == TipoDaConversa.DUPLA) c.com?.nome.orEmpty() else ""
    return if (c.tipo == TipoDaConversa.GRUPO) "$autor no ${c.nome.orEmpty()}" else autor
}

/**
 * O texto do aviso: os 120 primeiros pontos de código da mensagem, com "…" quando corta; uma foto é "Foto", e um
 * arquivo, "Arquivo: <nome>", com o nome sem as marcas de direção.
 */
fun textoDoAviso(m: Mensagem): String {
    if (m.tipo == TipoDaMensagem.ARQUIVO) {
        return if (m.arquivo?.foto == true) FOTO else arquivoNoAviso(semDirecao(m.arquivo?.nome.orEmpty()))
    }
    val texto = m.texto.orEmpty()
    val comeco = limitarPontos(texto, COMECO_NO_AVISO)
    return if (comeco == texto) texto else "$comeco…"
}

/** O número da aba Chat: de 1 a 9, e "9+" acima disso. */
fun numeroDaAba(naoLidas: Int): String = if (naoLidas > 9) "9+" else naoLidas.toString()

/** Os controles de direção do Unicode: U+061C, U+200E, U+200F, U+202A a U+202E e U+2066 a U+2069. */
private val MARCAS_DE_DIRECAO = Regex("[؜‎‏‪-‮⁦-⁩]")

/** O texto sem os caracteres que trocam a direção: "Proposta<U+202E>fdp.exe" aparece como "Propostafdp.exe". */
fun semDirecao(texto: String): String = MARCAS_DE_DIRECAO.replace(texto, "")

private const val KB = 1024L
private const val MB = 1024L * KB

/** O tamanho de um arquivo, na base 1.024: "512 bytes", "48 KB" ou "1,2 MB" (o que daria 1.024 KB já é MB). */
fun tamanhoDoArquivo(bytes: Long): String {
    if (bytes < KB) return "$bytes bytes"
    val kb = (bytes + KB / 2) / KB
    if (kb < KB) return "$kb KB"
    return String.format(Locale.ROOT, "%.1f", bytes.toDouble() / MB).replace('.', ',') + " MB"
}

private val TIPOS_DE_FOTO = setOf("image/jpeg", "image/png", "image/gif", "image/webp")

/** O tipo MIME sem os parâmetros e sem caixa ("image/PNG; x=1" é "image/png"), como o servidor o lê. */
internal fun tipoSemParametros(tipo: String): String = tipo.substringBefore(';').trim().lowercase(Locale.ROOT)

/** O tipo do envio é o de uma foto: a mesma regra com que o servidor decide o `foto` do arquivo. */
fun ehFoto(tipo: String): Boolean = tipoSemParametros(tipo) in TIPOS_DE_FOTO

private val POR_EXTENSAO: Map<String, String> = buildMap {
    put("pdf", PDF)
    listOf("xls", "xlsx", "xlsm", "ods", "csv").forEach { put(it, PLANILHA) }
    listOf("doc", "docx", "odt", "rtf", "txt").forEach { put(it, DOCUMENTO) }
    listOf("ppt", "pptx", "pps", "ppsx", "odp").forEach { put(it, APRESENTACAO) }
    listOf("mp3", "wav", "ogg", "opus", "m4a", "aac", "flac", "wma").forEach { put(it, AUDIO) }
    listOf("mp4", "m4v", "mov", "avi", "mkv", "webm", "wmv").forEach { put(it, VIDEO) }
    listOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz").forEach { put(it, ARQUIVO_COMPACTADO) }
}

private val POR_TIPO: Map<String, String> = mapOf(
    "application/pdf" to PDF,
    "application/vnd.ms-excel" to PLANILHA,
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to PLANILHA,
    "application/vnd.oasis.opendocument.spreadsheet" to PLANILHA,
    "text/csv" to PLANILHA,
    "application/msword" to DOCUMENTO,
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to DOCUMENTO,
    "application/vnd.oasis.opendocument.text" to DOCUMENTO,
    "application/rtf" to DOCUMENTO,
    "text/plain" to DOCUMENTO,
    "application/vnd.ms-powerpoint" to APRESENTACAO,
    "application/vnd.openxmlformats-officedocument.presentationml.presentation" to APRESENTACAO,
    "application/vnd.oasis.opendocument.presentation" to APRESENTACAO,
    "application/zip" to ARQUIVO_COMPACTADO,
    "application/x-zip-compressed" to ARQUIVO_COMPACTADO,
    "application/vnd.rar" to ARQUIVO_COMPACTADO,
    "application/x-7z-compressed" to ARQUIVO_COMPACTADO,
    "application/gzip" to ARQUIVO_COMPACTADO,
)

/** A extensão do nome (a do último ponto, sem caixa); null sem uma (o ponto do começo de ".bashrc" não conta). */
private fun extensao(nome: String): String? {
    val i = nome.lastIndexOf('.')
    return if (i > 0 && i < nome.length - 1) nome.substring(i + 1).lowercase(Locale.ROOT) else null
}

/**
 * O tipo de um arquivo, na linha de baixo do balão ("1,2 MB · PDF"): a foto é "Foto"; o resto vai pela extensão do
 * nome e, num nome sem extensão, pelo tipo do envio. Uma extensão de fora da lista é "Arquivo", seja qual for o tipo
 * do envio: um ".exe" mandado como PDF nunca aparece "PDF".
 */
fun tipoDoArquivo(a: Arquivo): String {
    if (a.foto) return FOTO
    val ext = extensao(semDirecao(a.nome))
    if (ext != null) return POR_EXTENSAO[ext] ?: ARQUIVO
    val tipo = tipoSemParametros(a.tipo)
    if (tipo.startsWith("audio/")) return AUDIO
    if (tipo.startsWith("video/")) return VIDEO
    return POR_TIPO[tipo] ?: ARQUIVO
}
