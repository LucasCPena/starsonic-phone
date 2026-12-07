package br.com.starsonic.phone.contacts

import br.com.starsonic.phone.agenda.ContatoDaEmpresa
import br.com.starsonic.phone.agenda.ListaGuardada
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A aba Contatos com a lista da empresa na JVM (a spec da agenda no celular, 3.2): as linhas da empresa
 * ([companyRows]), preparadas uma vez por lista ([PreparedCompanyRows]), os filtros Todos, Meus e Empresa, a junção em
 * ordem alfabética, o contato repetido (o R16 do PC) e a busca ([contactsRows]). Os contatos do celular chegam como a
 * agenda os dá: em ordem ([searchContacts]).
 */
class ContactsListTest {
    private val bruno = Contact("Bruno Lima", listOf("(11) 98765-4321"))
    private val anaDoCelular = Contact("ana souza", listOf("11 3456 7890"))

    private val ana = ContatoDaEmpresa("Ana Souza", "(11) 3456-7890", "Financeiro")
    private val carla = ContatoDaEmpresa("Carla Dias", "(11) 2222-3333", "Comercial")
    private val helena = ContatoDaEmpresa("Helena Costa", "2005", "Recepção")
    private val igor = ContatoDaEmpresa("Igor Mendes", "(11) 4444-5555", "")

    // A agenda do celular como a aba a recebe: só os com número, em ordem alfabética.
    private fun phone(vararg contacts: Contact): List<Contact> = searchContacts(contacts.toList(), "")

    // O que a aba mostra, na ordem: "celular:<nome>" e "empresa:<nome>".
    private fun shown(rows: List<ContactsRow>): List<String> = rows.map { row ->
        when (row) {
            is ContactsRow.Phone -> "celular:${row.contact.name}"
            is ContactsRow.Company -> "empresa:${row.row.contato.nome}"
        }
    }

    private fun shown(mine: List<Contact>, company: List<CompanyRow>, filter: ContactsFilter, query: String = "") =
        shown(contactsRows(mine, company, filter, query))

    @Test
    fun `without a company list the tab is the phone list`() {
        val mine = phone(bruno, anaDoCelular, Contact("Carla Dias", listOf("3001", "2003")))
        for (query in listOf("", "  ", "ana", "BRU", "300", "3456-7", "11 9876", "ramal 3001", "Zé")) {
            val expected = searchContacts(mine, query).map { ContactsRow.Phone(it) }
            assertEquals("\"$query\" no Todos", expected, contactsRows(mine, emptyList(), ContactsFilter.ALL, query))
            assertEquals("\"$query\" no Meus", expected, contactsRows(mine, emptyList(), ContactsFilter.MINE, query))
        }
    }

    @Test
    fun `mine shows only the phone contacts and company only the list`() {
        val mine = phone(bruno, anaDoCelular)
        val company = companyRows(listOf(helena, igor, ana, carla))
        assertEquals(listOf("celular:ana souza", "celular:Bruno Lima"), shown(mine, company, ContactsFilter.MINE))
        assertEquals(
            "a lista inteira, em ordem",
            listOf("empresa:Ana Souza", "empresa:Carla Dias", "empresa:Helena Costa", "empresa:Igor Mendes"),
            shown(mine, company, ContactsFilter.COMPANY),
        )
        assertEquals("sem a permissão", emptyList<String>(), shown(emptyList(), company, ContactsFilter.MINE))
        assertEquals("o Empresa sem lista", emptyList<String>(), shown(mine, emptyList(), ContactsFilter.COMPANY))
    }

    @Test
    fun `all merges both in alphabetical order with phone contacts first on ties`() {
        // "helena costa" e "Helena Costa" (com outro número) empatam na ordem do português, sem caixa: o do celular vem
        // antes. Numa comparação de texto simples, o "h" minúsculo viria depois do "I" do Igor.
        val mine = phone(bruno, Contact("helena costa", listOf("2006")))
        val company = companyRows(listOf(igor, helena, ana, carla))
        assertEquals(
            listOf(
                "empresa:Ana Souza",
                "celular:Bruno Lima",
                "empresa:Carla Dias",
                "celular:helena costa",
                "empresa:Helena Costa",
                "empresa:Igor Mendes",
            ),
            shown(mine, company, ContactsFilter.ALL),
        )
        // O acento só desempata: "Agata" antes de "Ágata", e as duas antes de "Ana".
        val acentos = phone(Contact("Ágata Souza", listOf("2007")), Contact("Agata Souza", listOf("2008")))
        assertEquals(
            listOf("celular:Agata Souza", "celular:Ágata Souza", "empresa:Ana Souza"),
            shown(acentos, companyRows(listOf(ana)), ContactsFilter.ALL),
        )
        // Dois da empresa com o mesmo nome ficam na ordem da planilha.
        val carlaDoFinanceiro = ContatoDaEmpresa("Carla Dias", "(11) 6666-7777", "Financeiro")
        assertEquals(listOf(carla, carlaDoFinanceiro), companyRows(listOf(carla, carlaDoFinanceiro)).map { it.contato })
        assertEquals(listOf(carlaDoFinanceiro, carla), companyRows(listOf(carlaDoFinanceiro, carla)).map { it.contato })
    }

    @Test
    fun `a company contact with the same name and digits as a phone contact leaves all but stays in company`() {
        // "Ana Souza" com "(11) 3456-7890" na planilha e "ana souza" com "11 3456 7890" no celular: fica o do celular.
        val mine = phone(anaDoCelular, bruno)
        val company = companyRows(listOf(ana, carla))
        assertEquals(
            listOf("celular:ana souza", "celular:Bruno Lima", "empresa:Carla Dias"),
            shown(mine, company, ContactsFilter.ALL),
        )
        assertEquals("também na busca", listOf("celular:ana souza"), shown(mine, company, ContactsFilter.ALL, "souza"))
        assertEquals(listOf("empresa:Ana Souza", "empresa:Carla Dias"), shown(mine, company, ContactsFilter.COMPANY))
        // O contato do celular conta com qualquer um dos números dele.
        val comDoisNumeros = phone(Contact("Ána Sóuza", listOf("2003", "11 3456-7890")))
        assertEquals(
            "o mesmo nome sem acento e sem caixa, e os dígitos do segundo número",
            listOf("celular:Ána Sóuza", "empresa:Carla Dias"),
            shown(comDoisNumeros, company, ContactsFilter.ALL),
        )
        // Com outro nome e o mesmo número, ou com o mesmo nome e outro número, fica nos dois.
        val outroNome = phone(Contact("Ana Lima", listOf("11 3456 7890")))
        assertEquals(
            listOf("celular:Ana Lima", "empresa:Ana Souza", "empresa:Carla Dias"),
            shown(outroNome, company, ContactsFilter.ALL),
        )
        val outroNumero = phone(Contact("ana souza", listOf("11 3456 7891")))
        assertEquals(
            listOf("celular:ana souza", "empresa:Ana Souza", "empresa:Carla Dias"),
            shown(outroNumero, company, ContactsFilter.ALL),
        )
        // O DDI muda os dígitos: como no PC, o número precisa ter os mesmos.
        val comDdi = phone(Contact("ana souza", listOf("+55 11 3456-7890")))
        assertEquals(
            listOf("celular:ana souza", "empresa:Ana Souza", "empresa:Carla Dias"),
            shown(comDdi, company, ContactsFilter.ALL),
        )
    }

    @Test
    fun `the search finds company contacts by name without accents or case`() {
        val company = companyRows(listOf(helena, ContatoDaEmpresa("JOÃO Prado", "(11) 5060-3000", ""), igor))
        for (filter in listOf(ContactsFilter.ALL, ContactsFilter.COMPANY)) {
            val found = { query: String -> shown(listOf(bruno), company, filter, query) }
            assertEquals(listOf("empresa:JOÃO Prado"), found("joao"))
            assertEquals("sem o acento da busca", listOf("empresa:Helena Costa"), found("HELÊNA"))
            assertEquals("um pedaço do nome", listOf("empresa:Igor Mendes"), found(" mend "))
        }
    }

    @Test
    fun `a search with digits and no letters finds the company numbers`() {
        val company = companyRows(listOf(ana, carla, helena))
        for (filter in listOf(ContactsFilter.ALL, ContactsFilter.COMPANY)) {
            val found = { query: String -> shown(listOf(bruno), company, filter, query) }
            assertEquals(listOf("empresa:Ana Souza"), found("3456"))
            assertEquals("com os separadores", listOf("empresa:Ana Souza"), found("(11) 3456-78"))
            assertEquals("o ramal", listOf("empresa:Helena Costa"), found("2005"))
        }
    }

    @Test
    fun `a search with letters does not match by digits`() {
        // Como no celular: "ramal 2005" não acha o 2005 pelo número (nem o "ramal 3001" acha o 3001 da agenda).
        val mine = phone(Contact("Bruno Lima", listOf("3001")))
        val company = companyRows(listOf(helena, ana))
        assertEquals(emptyList<String>(), shown(mine, company, ContactsFilter.ALL, "ramal 2005"))
        assertEquals(emptyList<String>(), shown(mine, company, ContactsFilter.ALL, "ramal 3001"))
        assertEquals(emptyList<String>(), shown(mine, company, ContactsFilter.COMPANY, "a2005"))
    }

    @Test
    fun `the observation is not searched`() {
        val company = companyRows(listOf(ana, carla, helena))
        assertEquals(emptyList<String>(), shown(emptyList(), company, ContactsFilter.ALL, "finan"))
        assertEquals(emptyList<String>(), shown(emptyList(), company, ContactsFilter.COMPANY, "Recepção"))
    }

    @Test
    fun `the company rows are prepared once per list`() {
        val prepared = PreparedCompanyRows()
        val lista = ListaGuardada("v1", 1_000, listOf(carla, ana))
        val rows = prepared.of(lista)
        assertEquals("as linhas em ordem", listOf(ana, carla), rows?.map { it.contato })
        assertSame("a mesma lista: as mesmas linhas, sem preparar de novo", rows, prepared.of(lista))
        // Uma lista nova prepara as dela (também uma igual, noutra instância: a lista é a da instância).
        val nova = ListaGuardada("v2", 2_000, listOf(helena, carla, ana))
        val daNova = prepared.of(nova)
        assertNotSame(rows, daNova)
        assertEquals(listOf(ana, carla, helena), daNova?.map { it.contato })
        assertSame(daNova, prepared.of(nova))
        val igual = nova.copy()
        val daIgual = prepared.of(igual)
        assertNotSame("uma igual, noutra instância", daNova, daIgual)
        assertSame(daIgual, prepared.of(igual))
        // Sem lista, nenhuma; e as linhas saem com a lista: a mesma lista, de volta, é preparada de novo.
        assertNull("sem lista", prepared.of(null))
        assertNull("a empresa sem lista (a versão vazia)", prepared.of(ListaGuardada("", 3_000, emptyList())))
        val deVolta = prepared.of(igual)
        assertNotSame("preparada de novo", daIgual, deVolta)
        assertEquals(daIgual?.map { it.contato }, deVolta?.map { it.contato })
    }

    @Test
    fun `the group letter of company rows is the phone's`() {
        val nomes = listOf("Ágata Souza", "carla Dias", "JOÃO Prado", "2005 Recepção", "+55 Portaria", " Igor Mendes")
        val rows = companyRows(nomes.map { ContatoDaEmpresa(it, "2005", "") })
        for (row in rows) assertEquals(row.contato.nome, groupLetter(row.contato.nome), row.letter)
        assertEquals(
            mapOf(
                "Ágata Souza" to "A",
                "carla Dias" to "C",
                "JOÃO Prado" to "J",
                "2005 Recepção" to "#",
                "+55 Portaria" to "#",
                " Igor Mendes" to "I",
            ),
            rows.associate { it.contato.nome to it.letter },
        )
    }

    @Test
    fun `10 000 company rows and 1 000 phone contacts filter within one second`() {
        val nomes = listOf("Ana", "Bruno", "Carla", "Helena", "Igor", "João")
        val sobrenomes = listOf("Souza", "Lima", "Dias", "Costa", "Mendes", "Prado")
        val planilha = List(10_000) { i ->
            ContatoDaEmpresa("${nomes[i % 6]} ${sobrenomes[i / 6 % 6]} $i", "(11) 3${i % 1000}-${1000 + i}", "Vendas")
        }
        val agenda = List(1_000) { i -> Contact("${nomes[(i + 3) % 6]} ${sobrenomes[i % 6]} $i", listOf("11 9$i")) }
        val mine = searchContacts(agenda, "")
        val start = System.nanoTime()
        val company = companyRows(planilha)
        val found = listOf("a", "an", "ana").map { contactsRows(mine, company, ContactsFilter.ALL, it) }
        val millis = (System.nanoTime() - start) / 1_000_000
        assertTrue("o companyRows e as três buscas levaram $millis ms", millis < 1_000)
        assertTrue("o \"a\" acha mais que o \"ana\"", found[0].size > found[2].size)
        assertTrue("\"ana\" acha as Anas", found[2].isNotEmpty() && shown(found[2]).all { "Ana " in it })
    }
}
