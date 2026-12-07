package br.com.starsonic.phone.agenda

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** O arquivo da lista da empresa, numa pasta temporária. */
class ArquivoDaListaTest {
    private val pasta: File = Files.createTempDirectory("arquivo-da-lista").toFile()
    private val caminho = File(pasta, "lista-da-empresa.json")
    private val arquivo = ArquivoDaLista { caminho }

    @After
    fun apagarAPasta() {
        pasta.deleteRecursively()
    }

    private fun nomesNaPasta(): List<String> = pasta.list()!!.sorted()

    @Test
    fun `writing and reading give the same list`() {
        arquivo.gravar(DONA, LISTA)
        assertEquals(LISTA, arquivo.ler(DONA))
        // Uma lista nova toma o lugar da de antes.
        val nova = LISTA.copy(versao = "v2", contatos = LISTA.contatos.take(1))
        arquivo.gravar(DONA, nova)
        assertEquals(nova, arquivo.ler(DONA))
    }

    @Test
    fun `without the file there is no list`() {
        assertNull(arquivo.ler(DONA))
        assertEquals(emptyList<String>(), nomesNaPasta())
    }

    @Test
    fun `reading with another owner gives null and deletes the file`() {
        arquivo.gravar(DONA, LISTA)
        assertNull(arquivo.ler(donaDa("outra-chave-de-teste-0123456789abcdefghijklmnop")))
        assertFalse(caminho.exists())
        assertNull(arquivo.ler(DONA))
    }

    @Test
    fun `a file that cannot be read gives null and is deleted`() {
        val ilegiveis = listOf(
            "não é JSON",
            "",
            """{"dona":"$DONA","versao":"v1","lidaEm":1793790000000,"contatos":[""",
            """{"dona":"$DONA","versao":"v1"}""",
            """{"versao":"v1","lidaEm":1793790000000,"contatos":[]}""",   // sem a dona
            """{"dona":"$DONA","versao":"v1","lidaEm":"ontem","contatos":[]}""",
        )
        for (texto in ilegiveis) {
            caminho.writeText(texto)
            assertNull(texto, arquivo.ler(DONA))
            assertFalse(texto, caminho.exists())
        }
    }

    @Test
    fun `apagar deletes the file and the temporary one of a write that did not end`() {
        arquivo.gravar(DONA, LISTA)
        File(pasta, "lista-da-empresa.json.tmp").writeText("""{"dona":"$DONA","versao":"v2","lidaEm":1,"contatos":[""")
        arquivo.apagar()
        assertEquals(emptyList<String>(), nomesNaPasta())
        arquivo.apagar()   // sem nada para apagar: nada acontece
        assertNull(arquivo.ler(DONA))
    }

    @Test
    fun `no temporary file stays in the folder after writing`() {
        arquivo.gravar(DONA, LISTA)
        assertEquals(listOf("lista-da-empresa.json"), nomesNaPasta())
        arquivo.gravar(DONA, LISTA.copy(versao = "v2"))
        assertEquals(listOf("lista-da-empresa.json"), nomesNaPasta())
    }

    @Test
    fun `a write that fails throws and leaves no temporary file`() {
        // A pasta do arquivo é um arquivo: nada pode ser gravado nela.
        val ocupada = File(pasta, "ocupada").also { it.writeText("x") }
        val semPasta = ArquivoDaLista { File(ocupada, "lista-da-empresa.json") }
        assertThrows(IOException::class.java) { semPasta.gravar(DONA, LISTA) }
        assertEquals(listOf("ocupada"), nomesNaPasta())
    }

    @Test
    fun `the file has the owner and never the key`() {
        arquivo.gravar(donaDa(CHAVE), LISTA)
        val texto = caminho.readText()
        assertFalse(texto.contains(CHAVE))
        val json = JSONObject(texto)
        assertEquals(setOf("dona", "versao", "lidaEm", "contatos"), json.chaves())
        assertEquals(donaDa(CHAVE), json.getString("dona"))
        val contato = json.getJSONArray("contatos").getJSONObject(1)
        assertEquals(setOf("nome", "numero", "obs"), contato.chaves())
        assertEquals("", contato.getString("obs"))
    }

    private fun JSONObject.chaves(): Set<String> = keys().asSequence().toSet()

    @Test
    fun `the owner is the SHA-256 of the key in hexadecimal`() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", donaDa("abc"))
        assertTrue(donaDa(CHAVE).matches(Regex("[0-9a-f]{64}")))
    }

    private companion object {
        const val CHAVE = "chave-de-teste-0123456789abcdefghijklmnopqrstuvwxy"
        val DONA = donaDa(CHAVE)
        val LISTA = ListaGuardada(
            "0123456789abcdef0123456789abcdef",
            1_793_790_000_000,
            listOf(
                ContatoDaEmpresa("Helena Costa", "11911112222", "Financeiro"),
                ContatoDaEmpresa("Igor Mendes", "(11) 3333-4444", ""),
                ContatoDaEmpresa("Carla Dias", "11955556666", "Recepção \"térreo\""),
            ),
        )
    }
}
