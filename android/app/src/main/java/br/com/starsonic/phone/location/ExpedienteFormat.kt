package br.com.starsonic.phone.location

import br.com.starsonic.phone.chat.Expediente
import br.com.starsonic.phone.chat.Turno

/**
 * O expediente da empresa em português, como a pessoa lê nas Configurações: "de segunda a sexta, das 8:00 às 18:00".
 * Os dias vão da segunda ao domingo; os dias seguidos com o mesmo turno viram um grupo ("de segunda a sexta" com três
 * dias ou mais, "na segunda e na terça" com dois, "no sábado" com um; todos os sete, "todos os dias"), e os grupos
 * vêm juntos por "; ". Sem nenhum dia com expediente, o texto é vazio.
 */
fun textoDoExpediente(e: Expediente): String {
    // Da segunda (índice 1) ao domingo (índice 0).
    val dias = (1..7).map { it % 7 }.map { dia -> dia to e.dias.getOrNull(dia) }
    val grupos = mutableListOf<Pair<List<Int>, Turno>>()
    for ((dia, turno) in dias) {
        if (turno == null) continue
        val ultimo = grupos.lastOrNull()
        if (ultimo != null && ultimo.second == turno && ultimo.first.last() == anterior(dia)) {
            grupos[grupos.lastIndex] = (ultimo.first + dia) to turno
        } else {
            grupos += listOf(dia) to turno
        }
    }
    return grupos.joinToString("; ") { (grupo, turno) -> "${nomeDoGrupo(grupo)}, ${horas(turno)}" }
}

// O dia antes de [dia], com o domingo (0) depois do sábado (6) e a segunda (1) depois do domingo.
private fun anterior(dia: Int): Int = (dia + 6) % 7

private val NOMES = listOf("domingo", "segunda", "terça", "quarta", "quinta", "sexta", "sábado")

// "na segunda", "no sábado".
private fun naData(dia: Int): String = (if (dia == 0 || dia == 6) "no " else "na ") + NOMES[dia]

private fun nomeDoGrupo(grupo: List<Int>): String = when {
    grupo.size == 7 -> "todos os dias"
    grupo.size >= 3 -> "de ${NOMES[grupo.first()]} a ${NOMES[grupo.last()]}"
    else -> grupo.joinToString(" e ") { naData(it) }
}

// "das 8:00 às 18:00": o artigo concorda com a hora, no singular para 0:xx e 1:xx ("da 1:00", "à 0:00").
private fun horas(turno: Turno): String {
    val inicio = hora(turno.inicio)
    val fim = hora(turno.fim)
    return "${if (singular(inicio)) "da" else "das"} $inicio ${if (singular(fim)) "à" else "às"} $fim"
}

// A hora sem o zero da frente: "08:00" vira "8:00".
private fun hora(texto: String): String = texto.trim().trimStart('0').let { if (it.startsWith(":")) "0$it" else it }

private fun singular(hora: String): Boolean = hora.substringBefore(':') in listOf("0", "1")
