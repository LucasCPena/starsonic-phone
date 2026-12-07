package br.com.starsonic.phone.contacts

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** Um contato da agenda do celular: o nome e os números, como estão gravados (sem números repetidos). */
data class Contact(val name: String, val numbers: List<String>)

/**
 * A agenda do celular (spec da 0.2, 4.2, 6.2 e 7.5), só para ler: nada dela é guardado no app nem sai do celular. No
 * app, [AndroidContactsSource]; nos testes da JVM, uma em memória.
 *
 * Threads: [lookup] e [search] leem a agenda do Android (o disco) e nunca rodam na thread principal: as telas os chamam
 * numa corrotina em Dispatchers.IO, e o CallManager, na thread dos eventos do motor (a recebida) ou na dele (a feita).
 * [available] vale em qualquer thread.
 */
interface ContactsSource {
    /** A pessoa deu a permissão de ler os contatos (READ_CONTACTS). Sem ela, [lookup] e [search] não acham nada. */
    fun available(): Boolean

    /** O nome do contato com o número [number] (o Android compara os números do jeito dele), ou null. */
    fun lookup(number: String): String?

    /** Os contatos da busca [text] ([searchContacts]); "" dá todos. */
    fun search(text: String): List<Contact>
}

/**
 * A busca da aba Contatos e das sugestões do Teclado: dos contatos [all], só os que têm algum número, em ordem
 * alfabética (a do português). Com [text] (sem os espaços das pontas), os que têm o texto no nome (sem diferença de
 * maiúsculas e acentos) ou, num texto sem letras, os que têm um número com os dígitos dele; "" dá todos.
 */
fun searchContacts(all: List<Contact>, text: String): List<Contact> {
    val listed = all.filter { it.numbers.isNotEmpty() }.sortedWith(compareBy(alphabeticalOrder()) { it.name })
    return listed.filter(Search(text)::finds)
}

/**
 * A busca de [text] na agenda do celular ([searchContacts]) e na lista da empresa ([contactsRows]): o nome tem o texto
 * (sem os espaços das pontas, sem diferença de maiúsculas e acentos) ou, num texto sem letras, um número tem os dígitos
 * dele; a observação de um contato da empresa não entra; o texto vazio acha todos.
 */
internal class Search(text: String) {
    private val wanted = text.trim()
    private val name = fold(wanted)
    private val digits = digitsOf(wanted).takeIf { wanted.none(Char::isLetter) }.orEmpty()

    /** O contato do celular tem o texto no nome, ou os dígitos dele num dos números. */
    fun finds(contact: Contact): Boolean =
        wanted.isEmpty() || name in fold(contact.name) ||
            (digits.isNotEmpty() && contact.numbers.any { digits in digitsOf(it) })

    /** O contato da empresa tem o texto no nome, ou os dígitos dele no número. */
    fun finds(row: CompanyRow): Boolean =
        wanted.isEmpty() || name in row.folded || (digits.isNotEmpty() && digits in row.digits)
}

/**
 * A ordem alfabética dos contatos, a do português: sem diferença de maiúsculas, e os acentos só desempatam. Um Collator
 * novo a cada busca: ele não é para várias threads.
 */
internal fun alphabeticalOrder(): Collator = Collator.getInstance(PT_BR).apply { strength = Collator.SECONDARY }

/** Só os dígitos de [text] (um número sem os separadores, o "+", o "*" e o "#"). */
fun digitsOf(text: String): String = text.filter(Char::isDigit)

/**
 * As iniciais do avatar de um contato (as do Windows): a primeira letra do primeiro e do último nome ("Ana Souza" dá
 * "AS"), ou as duas primeiras de um nome só ("Financeiro" dá "FI"), em maiúsculas; "?" sem nome.
 */
fun initials(name: String): String {
    val words = name.trim().split(SPACES).filter { it.isNotEmpty() }
    val letters = when (words.size) {
        0 -> return "?"
        1 -> words.single().take(2)
        else -> "${words.first().first()}${words.last().first()}"
    }
    return letters.uppercase(PT_BR)
}

/** A letra do grupo de um contato na lista (a do Windows): a primeira, sem o acento ("Ágata" fica no A); o resto, "#". */
fun groupLetter(name: String): String {
    val letter = fold(name.trim()).firstOrNull()?.uppercaseChar()
    return if (letter != null && letter in 'A'..'Z') letter.toString() else "#"
}

/** O texto sem maiúsculas e sem acentos, para comparar nomes ("João" e "joao" são iguais). */
internal fun fold(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ROOT)

private val MARKS = Regex("\\p{Mn}+")
private val SPACES = Regex("\\s+")
private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")
