package br.com.starsonic.phone.agenda

/**
 * Os nomes da lista da empresa por número: o mapa do número normalizado ([normalizar], a regra do motor) para o nome do
 * primeiro contato que o tem (como o `KeepEntries` do PC). Feito uma vez por lista; quem lê só consulta.
 */
class NomesDaEmpresa(lista: ListaGuardada, private val normalizar: (String) -> String) {
    private val porNumero: Map<String, String> = HashMap<String, String>().also { mapa ->
        for (contato in lista.contatos) {
            val numero = normalizar(contato.numero.trim())
            if (numero.isNotEmpty()) mapa.putIfAbsent(numero, contato.nome)
        }
    }

    /** O nome do primeiro contato com o mesmo número normalizado, ou null. */
    fun nomeDe(numero: String): String? {
        val normalizado = normalizar(numero.trim())
        return if (normalizado.isEmpty()) null else porNumero[normalizado]
    }

    /** Sem os nomes (o texto pode ir parar num log). */
    override fun toString(): String = "NomesDaEmpresa(contatos=${porNumero.size})"
}
