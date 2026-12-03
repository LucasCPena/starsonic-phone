package br.com.starsonic.phone.chat

import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** A leitura dos objetos do protocolo (`docs/chat-protocolo.md`, seção 4), com os exemplos de lá. */
class ObjetosJsonTest {
    private val ana = ANA
    private val bruno = """{"id":13,"ramal":"2001","nome":"Bruno Lima","saiu":true}"""
    private val arquivo = """{"id":"9f1c0000000000000000000000000abc","nome":"Proposta ACME.pdf",
        "tipo":"application/pdf","tamanho":1258291,"foto":false,"miniatura":false,"expirado":false}"""

    @Test
    fun `a person has the four fields`() {
        assertEquals(Pessoa(12, "2003", "Ana Souza", false), pessoaDe(JSONObject(ana)))
        assertEquals(Pessoa(13, "2001", "Bruno Lima", true), pessoaDe(JSONObject(bruno)))
    }

    @Test
    fun `a file has the seven fields`() {
        val esperado = Arquivo("9f1c0000000000000000000000000abc", "Proposta ACME.pdf", "application/pdf", 1258291L,
            foto = false, miniatura = false, expirado = false)
        assertEquals(esperado, arquivoDe(JSONObject(arquivo)))
    }

    @Test
    fun `a text message has the author, the text and the local id`() {
        val json = """{"id":123,"conversa":7,"autor":$ana,"tipo":"texto","texto":"Bom dia","idLocal":"abc-1",
            "criadaEm":1793790000000}"""
        val m = mensagemDe(JSONObject(json))
        assertEquals(Mensagem(123, 7, Pessoa(12, "2003", "Ana Souza", false), TipoDaMensagem.TEXTO, "Bom dia", null,
            null, "abc-1", 1793790000000L), m)
    }

    @Test
    fun `a file message has the file and no text, and a null local id is null`() {
        val json = """{"id":124,"conversa":7,"autor":$ana,"tipo":"arquivo","arquivo":$arquivo,"idLocal":null,
            "criadaEm":1793790000001}"""
        val m = mensagemDe(JSONObject(json))
        assertEquals(TipoDaMensagem.ARQUIVO, m.tipo)
        assertNull(m.texto)
        assertNull(m.idLocal)
        assertEquals("Proposta ACME.pdf", m.arquivo?.nome)
    }

    @Test
    fun `a notice has the four actions, and leaving has no target`() {
        fun aviso(acao: String, alvo: String) = mensagemDe(JSONObject(
            """{"id":1,"conversa":7,"autor":null,"tipo":"aviso",
            "aviso":{"acao":"$acao","quem":$ana,"alvo":$alvo},"idLocal":null,"criadaEm":5}""",
        ))
        val criou = aviso("criou", "null")
        assertNull("o autor null", criou.autor)
        assertEquals(AvisoDeGrupo(AcaoDoAviso.CRIOU, Pessoa(12, "2003", "Ana Souza", false), null), criou.aviso)
        val pos = aviso("pos", bruno)
        assertEquals(AcaoDoAviso.POS, pos.aviso?.acao)
        assertEquals(13L, pos.aviso?.alvo?.id)
        assertEquals(AcaoDoAviso.TIROU, aviso("tirou", bruno).aviso?.acao)
        val saiu = aviso("saiu", "null")
        assertEquals(AcaoDoAviso.SAIU, saiu.aviso?.acao)
        assertNull(saiu.aviso?.alvo)
    }

    @Test
    fun `a pair conversation has the other person and a group has name, size and care`() {
        val ultima = """{"id":123,"conversa":7,"autor":$ana,"tipo":"texto","texto":"Oi","idLocal":null,"criadaEm":9}"""
        val dupla = conversaDe(JSONObject(
            """{"id":7,"tipo":"dupla","com":$ana,"ultima":$ultima,"naoLidas":2,"atualizadaEm":1793790000000}""",
        ))
        assertEquals(TipoDaConversa.DUPLA, dupla.tipo)
        assertEquals(Pessoa(12, "2003", "Ana Souza", false), dupla.com)
        assertNull(dupla.nome)
        assertEquals(2, dupla.pessoas)
        assertFalse(dupla.cuida)
        assertEquals(123L, dupla.ultima?.id)
        assertEquals(2, dupla.naoLidas)
        val grupo = conversaDe(JSONObject(
            """{"id":8,"tipo":"grupo","nome":"Comercial","pessoas":5,"cuida":true,"ultima":null,"naoLidas":0,
            "atualizadaEm":3}""",
        ))
        assertEquals(TipoDaConversa.GRUPO, grupo.tipo)
        assertNull(grupo.com)
        assertEquals("Comercial", grupo.nome)
        assertEquals(5, grupo.pessoas)
        assertTrue(grupo.cuida)
        assertNull(grupo.ultima)
    }

    @Test
    fun `a member has the person and the two marks`() {
        val m = membroDe(JSONObject("""{"pessoa":$ana,"cuida":true,"criou":false}"""))
        assertEquals(Membro(Pessoa(12, "2003", "Ana Souza", false), cuida = true, criou = false), m)
    }

    @Test
    fun `a missing field or a wrong value throws JSONException`() {
        val msg = """"conversa":7,"autor":null,"idLocal":null,"criadaEm":1"""
        val casos = listOf<() -> Any>(
            { pessoaDe(JSONObject("""{"id":12,"ramal":"2003","nome":"Ana Souza"}""")) },
            { pessoaDe(JSONObject("""{"id":"12","ramal":"2003","nome":"Ana Souza","saiu":false}""")) },
            { pessoaDe(JSONObject("""{"id":12,"ramal":2003,"nome":"Ana Souza","saiu":false}""")) },
            { arquivoDe(JSONObject("""{"id":"x","nome":"a","tipo":"b","tamanho":1,"foto":false}""")) },
            { mensagemDe(JSONObject("""{"id":1,$msg,"tipo":"texto"}""")) },
            { mensagemDe(JSONObject("""{"id":1,"conversa":7,"autor":null,"tipo":"texto","texto":"a"}""")) },
            { mensagemDe(JSONObject("""{"id":1,$msg,"tipo":"video"}""")) },
            { mensagemDe(JSONObject("""{"id":1,$msg,"tipo":"aviso","aviso":{"acao":"voou","quem":$ANA}}""")) },
            { conversaDe(JSONObject("""{"id":7,"tipo":"dupla","ultima":null,"naoLidas":0,"atualizadaEm":1}""")) },
            { conversaDe(JSONObject("""{"id":7,"tipo":"grupo","nome":"A","pessoas":2,"ultima":null,"naoLidas":0}""")) },
            { membroDe(JSONObject("""{"pessoa":$ANA,"cuida":true}""")) },
        )
        for ((i, caso) in casos.withIndex()) {
            try {
                caso()
                fail("o caso $i devia lançar")
            } catch (e: JSONException) {
                // esperado
            }
        }
    }

    @Test
    fun `the text of a person, a message and a file has only ids and types`() {
        val m = mensagemDe(JSONObject(
            """{"id":123,"conversa":7,"autor":$ana,"tipo":"texto","texto":"Segredo do orçamento","idLocal":"abc-1",
            "criadaEm":1}""",
        ))
        assertEquals("Mensagem(id=123, conversa=7, tipo=TEXTO)", m.toString())
        val p = pessoaDe(JSONObject(ana))
        val a = arquivoDe(JSONObject(arquivo))
        val c = conversaDe(JSONObject(
            """{"id":8,"tipo":"grupo","nome":"Comercial","pessoas":5,"cuida":true,"ultima":null,"naoLidas":0,
            "atualizadaEm":3}""",
        ))
        val aviso = AvisoDeGrupo(AcaoDoAviso.POS, p, p)
        val membro = Membro(p, cuida = true, criou = false)
        val pagina = Pagina(listOf(m), temMais = false)
        val textos = listOf(m, p, a, c, aviso, membro, pagina).joinToString(" ") { it.toString() }
        val segredos = listOf("Ana", "Souza", "2003", "Segredo", "orçamento", "Proposta", "pdf", "Comercial", "abc-1")
        for (segredo in segredos) {
            assertFalse("$segredo em $textos", textos.contains(segredo))
        }
        assertTrue(p.toString(), p.toString().contains("id=12"))
        assertTrue(a.toString(), a.toString().contains("9f1c0000000000000000000000000abc"))
    }

    private companion object {
        const val ANA = """{"id":12,"ramal":"2003","nome":"Ana Souza","saiu":false}"""
    }
}
