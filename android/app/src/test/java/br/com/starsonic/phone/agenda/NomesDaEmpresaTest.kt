package br.com.starsonic.phone.agenda

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Os nomes da lista da empresa por número, com um normalizador de teste (tira o espaço, o "-" e os parênteses). */
class NomesDaEmpresaTest {
    private val normalizar = { texto: String -> texto.filter { it !in " -()" } }

    private fun nomes(vararg contatos: ContatoDaEmpresa) =
        NomesDaEmpresa(ListaGuardada("v1", 1_793_790_000_000, contatos.toList()), normalizar)

    @Test
    fun `the name of a number compares normalized numbers`() {
        val nomes = nomes(ContatoDaEmpresa("Carla Dias", "(11) 3456-7890", ""))
        assertEquals("Carla Dias", nomes.nomeDe("1134567890"))
        val aoContrario = nomes(ContatoDaEmpresa("Carla Dias", "1134567890", ""))
        assertEquals("Carla Dias", aoContrario.nomeDe("(11) 3456-7890"))
    }

    @Test
    fun `the first contact wins a repeated number`() {
        val nomes = nomes(
            ContatoDaEmpresa("Helena Costa", "11911112222", ""),
            ContatoDaEmpresa("Igor Mendes", "(11) 91111-2222", ""),
        )
        assertEquals("Helena Costa", nomes.nomeDe("11911112222"))
    }

    @Test
    fun `a number that normalizes to nothing has no name`() {
        val nomes = nomes(ContatoDaEmpresa("Helena Costa", "---", ""), ContatoDaEmpresa("Igor Mendes", "11933334444", ""))
        assertNull(nomes.nomeDe("()"))
        assertNull(nomes.nomeDe(""))
        assertNull(nomes.nomeDe("99999"))
    }

    @Test
    fun `the ends of the number are trimmed`() {
        val nomes = nomes(ContatoDaEmpresa("Bruno Lima", "  11955556666\n", ""))
        assertEquals("Bruno Lima", nomes.nomeDe(" 11955556666 "))
        assertEquals("Bruno Lima", nomes.nomeDe("11955556666"))
    }

    @Test
    fun `the text of the names shows no name`() {
        assertFalse("Helena" in nomes(ContatoDaEmpresa("Helena Costa", "11911112222", "")).toString())
    }
}
