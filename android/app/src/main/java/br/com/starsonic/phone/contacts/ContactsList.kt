package br.com.starsonic.phone.contacts

import br.com.starsonic.phone.agenda.ContatoDaEmpresa
import br.com.starsonic.phone.agenda.ListaGuardada
import java.text.CollationKey
import java.text.Collator

// A lista da aba Contatos com a lista da empresa (a spec da agenda no celular, 3.2; a lista-de-contatos.ts do PC): os
// contatos do celular e os da empresa juntos, em ordem alfabética, com os filtros Todos, Meus e Empresa e a busca. A
// lista da empresa pode ter 10.000 contatos: cada linha dela leva o que a busca e a ordem usam já calculado
// ([companyRows], uma vez por lista: [PreparedCompanyRows]), e a aba só filtra e junta ([contactsRows]), fora da
// thread principal.

/** Os filtros da aba com a lista da empresa: Todos (os dois juntos), Meus (a agenda do celular) e Empresa (a lista). */
enum class ContactsFilter { ALL, MINE, COMPANY }

/**
 * Um contato da lista da empresa pronto para a aba ([companyRows]): o [contato], o nome sem maiúsculas e sem acentos
 * ([folded]) e os dígitos do número ([digits]), que a busca e o contato repetido usam, a letra do grupo ([letter], a do
 * celular) e a chave da ordem alfabética ([sortKey], do Collator da lista inteira).
 */
class CompanyRow internal constructor(val contato: ContatoDaEmpresa, order: Collator) {
    internal val folded: String = fold(contato.nome)
    internal val digits: String = digitsOf(contato.numero)
    internal val letter: String = groupLetter(contato.nome)
    internal val sortKey: CollationKey = order.getCollationKey(contato.nome)

    /** Sem o nome e o número (o texto pode ir parar num log). */
    override fun toString(): String = "CompanyRow"
}

/** Uma linha da aba: um contato da agenda do celular ([Phone]) ou um da lista da empresa ([Company]). */
sealed interface ContactsRow {
    data class Phone(val contact: Contact) : ContactsRow

    data class Company(val row: CompanyRow) : ContactsRow
}

/**
 * As linhas da lista da empresa ([contatos], na ordem da planilha) em ordem alfabética, a do [searchContacts] (o
 * português, sem diferença de maiúsculas, e os acentos só desempatando); no empate, a ordem da planilha. Feitas uma vez
 * por lista, fora da thread principal: a chave da ordem de cada nome é calculada uma vez.
 */
fun companyRows(contatos: List<ContatoDaEmpresa>): List<CompanyRow> {
    val order = alphabeticalOrder()
    return contatos.map { CompanyRow(it, order) }.sortedBy { it.sortKey }   // o sortedBy não troca os empatados
}

/**
 * As linhas da lista da empresa de agora, preparadas uma vez por lista ([companyRows]): a mesma lista (a mesma
 * instância de [ListaGuardada]) devolve as mesmas linhas, sem preparar de novo; outra lista prepara as dela, e as da
 * anterior saem; sem lista (null, ou a da empresa sem lista: a versão vazia), nenhuma, e as da anterior saem também.
 * Preparar uma lista grande leva tempo: fora da thread principal, uma chamada por vez.
 */
internal class PreparedCompanyRows {
    private val lock = Any()
    private var list: ListaGuardada? = null
    private var rows: List<CompanyRow>? = null

    /** As linhas da [list] (null: nenhuma), preparadas agora só se ela não é a da chamada anterior. */
    fun of(list: ListaGuardada?): List<CompanyRow>? = synchronized(lock) {
        val now = list?.takeIf { it.versao.isNotEmpty() }
        if (now !== this.list) {
            rows = now?.let { companyRows(it.contatos) }
            this.list = now
        }
        rows
    }
}

/**
 * As linhas da aba no filtro [filter] com a busca [query]:
 * - **Meus:** os contatos do celular ([mine], em ordem, como a agenda os dá: [searchContacts]).
 * - **Empresa:** a lista da empresa inteira ([company], das [companyRows]).
 * - **Todos:** os dois juntos, numa passada só e sem ordenar de novo (no empate da ordem, o do celular vem antes),
 *   sem o da empresa repetido: o que tem o mesmo nome (sem maiúsculas e sem acentos) e os mesmos dígitos de um dos
 *   números de um contato do celular (o R16 do PC: fica o do celular).
 *
 * A busca é a da agenda do celular nos dois ([Search], a do [searchContacts]): o nome tem o texto (sem os espaços das
 * pontas, sem diferença de maiúsculas e acentos) ou, num texto sem letras, um número tem os dígitos dele; a observação
 * não entra; "" acha todos.
 */
fun contactsRows(
    mine: List<Contact>,
    company: List<CompanyRow>,
    filter: ContactsFilter,
    query: String,
): List<ContactsRow> {
    val search = Search(query)
    val phone = if (filter == ContactsFilter.COMPANY) emptyList() else mine.filter(search::finds)
    val fromCompany = when (filter) {
        ContactsFilter.MINE -> emptyList()
        ContactsFilter.COMPANY -> company.filter(search::finds)
        ContactsFilter.ALL -> {
            // Os dígitos de cada número dos contatos do celular, pelo nome deles sem maiúsculas e sem acentos. Basta
            // olhar os achados pela busca: um da empresa repetido que a busca acha tem um do celular que ela também
            // acha.
            val numbers = HashMap<String, MutableSet<String>>()
            for (contact in phone) {
                numbers.getOrPut(fold(contact.name)) { HashSet() }.addAll(contact.numbers.map(::digitsOf))
            }
            company.filter { row -> search.finds(row) && numbers[row.folded]?.contains(row.digits) != true }
        }
    }
    return merged(phone, fromCompany)
}

/** A letra do grupo da linha na aba (a do celular, [groupLetter]). */
internal val ContactsRow.letter: String
    get() = when (this) {
        is ContactsRow.Phone -> groupLetter(contact.name)
        is ContactsRow.Company -> row.letter
    }

// As duas listas, cada uma já em ordem, numa só (o merge do merge sort): no empate da ordem, o do celular antes.
private fun merged(phone: List<Contact>, company: List<CompanyRow>): List<ContactsRow> {
    val order = alphabeticalOrder()
    val rows = ArrayList<ContactsRow>(phone.size + company.size)
    var p = 0
    var c = 0
    while (p < phone.size || c < company.size) {
        val phoneFirst = c == company.size ||
            (p < phone.size && order.compare(phone[p].name, company[c].contato.nome) <= 0)
        rows += if (phoneFirst) ContactsRow.Phone(phone[p++]) else ContactsRow.Company(company[c++])
    }
    return rows
}
