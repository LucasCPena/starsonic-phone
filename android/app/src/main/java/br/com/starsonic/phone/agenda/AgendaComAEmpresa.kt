package br.com.starsonic.phone.agenda

import br.com.starsonic.phone.contacts.Contact
import br.com.starsonic.phone.contacts.ContactsSource

/**
 * A agenda do celular com a lista da empresa por baixo, uma fonte de nomes só para as ligações, o Recentes e o
 * Rediscar: o nome do contato do celular primeiro, e a lista da empresa quando o celular não tem o número (também sem
 * a permissão de ler os contatos). [available] e [search] são os do [celular]: as sugestões do Teclado e a aba Contatos
 * seguem só com o celular. Os [nomes] são lidos a cada consulta, e valem os da lista de agora (null: sem lista).
 */
class AgendaComAEmpresa(
    private val celular: ContactsSource,
    private val nomes: () -> NomesDaEmpresa?,
) : ContactsSource {
    override fun available(): Boolean = celular.available()

    override fun lookup(number: String): String? = celular.lookup(number) ?: nomes()?.nomeDe(number)

    override fun search(text: String): List<Contact> = celular.search(text)
}
