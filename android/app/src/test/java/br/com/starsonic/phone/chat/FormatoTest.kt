package br.com.starsonic.phone.chat

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatoTest {
    private val zona = ZoneId.of("America/Sao_Paulo")
    private val euId = 1L
    private val ana = Pessoa(2, "2001", "Ana Souza", false)
    private val bruno = Pessoa(3, "2002", "Bruno Lima", false)
    private val carla = Pessoa(4, "2003", "Carla Dias", false)
    private val igor = Pessoa(5, "2004", "Igor Mendes", false)
    private val eu = Pessoa(euId, "2000", "Helena Costa", false)

    private fun em(ano: Int, mes: Int, dia: Int, h: Int = 12, min: Int = 0): Long =
        ZonedDateTime.of(ano, mes, dia, h, min, 0, 0, zona).toInstant().toEpochMilli()

    private fun texto(autor: Pessoa?, t: String) =
        Mensagem(10, 7, autor, TipoDaMensagem.TEXTO, t, null, null, null, 0)

    private fun arquivo(nome: String, tipo: String = "application/pdf", foto: Boolean = false) =
        Arquivo("a".repeat(32), nome, tipo, 10, foto, foto, false)

    private fun conversa(tipo: TipoDaConversa, ultima: Mensagem?, nome: String? = null) = Conversa(
        7, tipo, if (tipo == TipoDaConversa.DUPLA) ana else null, nome, 2, false, ultima, 0, 0,
    )

    @Test
    fun horaDaListaPorDia() {
        val agora = em(2026, 12, 10, 15, 0) // quinta-feira
        assertEquals("09:41", horaDaLista(em(2026, 12, 10, 9, 41), agora, zona))
        assertEquals("Ontem", horaDaLista(em(2026, 12, 9, 23, 59), agora, zona))
        assertEquals("Seg", horaDaLista(em(2026, 12, 7, 8, 0), agora, zona))
        assertEquals("Sex", horaDaLista(em(2026, 12, 4, 8, 0), agora, zona))
        assertEquals("28/11", horaDaLista(em(2026, 11, 28, 8, 0), agora, zona))
        assertEquals("28/11/2025", horaDaLista(em(2025, 11, 28, 8, 0), agora, zona))
    }

    @Test
    fun horaDaListaContaPorDataEFuturoEHoje() {
        val agora = em(2026, 12, 10, 0, 5)
        assertEquals("Ontem", horaDaLista(em(2026, 12, 9, 23, 55), agora, zona))
        assertEquals("00:30", horaDaLista(em(2026, 12, 10, 0, 30), agora, zona))
        assertEquals("18:00", horaDaLista(em(2026, 12, 10, 18, 0), agora, zona))
        assertEquals("Dom", horaDaLista(em(2026, 12, 6, 8, 0), agora, zona))
        assertEquals("04/12", horaDaLista(em(2026, 12, 4, 8, 0), em(2026, 12, 11, 8, 0), zona))
    }

    @Test
    fun previa() {
        val minha = conversa(TipoDaConversa.DUPLA, texto(eu, "Combinado, até amanhã."))
        assertEquals("Você: Combinado, até amanhã.", previa(minha, euId))
        val foto = Mensagem(
            11, 7, carla, TipoDaMensagem.ARQUIVO, null, arquivo("a.png", "image/png", true), null, null, 0,
        )
        assertEquals("Carla: Foto", previa(conversa(TipoDaConversa.GRUPO, foto, "Entregas zona sul"), euId))
        val arq = Mensagem(12, 7, ana, TipoDaMensagem.ARQUIVO, null, arquivo("Pedido 4471.xlsx"), null, null, 0)
        assertEquals("Pedido 4471.xlsx", previa(conversa(TipoDaConversa.DUPLA, arq), euId))
        val aviso = Mensagem(
            13, 7, null, TipoDaMensagem.AVISO, null, null, AvisoDeGrupo(AcaoDoAviso.POS, eu, igor), null, 0,
        )
        assertEquals(
            "Você pôs Igor Mendes no grupo",
            previa(conversa(TipoDaConversa.GRUPO, aviso, "Entregas zona sul"), euId),
        )
        assertEquals("", previa(conversa(TipoDaConversa.DUPLA, null), euId))
    }

    @Test
    fun previaSemMarcasDeDirecao() {
        val arq = Mensagem(12, 7, ana, TipoDaMensagem.ARQUIVO, null, arquivo("Proposta‮fdp.exe"), null, null, 0)
        assertEquals("Propostafdp.exe", previa(conversa(TipoDaConversa.DUPLA, arq), euId))
    }

    @Test
    fun tituloETextoDoAviso() {
        val grupo = conversa(TipoDaConversa.GRUPO, null, "Entregas zona sul")
        assertEquals("Carla Dias no Entregas zona sul", tituloDoAviso(grupo, texto(carla, "oi")))
        assertEquals("Ana Souza", tituloDoAviso(conversa(TipoDaConversa.DUPLA, null), texto(null, "oi")))
        val longo = "ab😀".repeat(60) // 180 pontos de código
        val cortado = textoDoAviso(texto(ana, longo))
        assertEquals("ab😀".repeat(40) + "…", cortado)
        assertEquals(120, cortado.dropLast(1).codePointCount(0, cortado.length - 1))
        assertEquals("curto", textoDoAviso(texto(ana, "curto")))
        val foto = Mensagem(
            11, 7, ana, TipoDaMensagem.ARQUIVO, null, arquivo("a.png", "image/png", true), null, null, 0,
        )
        assertEquals("Foto", textoDoAviso(foto))
        val arq = Mensagem(12, 7, ana, TipoDaMensagem.ARQUIVO, null, arquivo("Pedido 4471.xlsx"), null, null, 0)
        assertEquals("Arquivo: Pedido 4471.xlsx", textoDoAviso(arq))
    }

    @Test
    fun numeroDaAba() {
        assertEquals("1", numeroDaAba(1))
        assertEquals("9", numeroDaAba(9))
        assertEquals("9+", numeroDaAba(10))
    }

    @Test
    fun tamanhoDoArquivo() {
        assertEquals("512 bytes", tamanhoDoArquivo(512))
        assertEquals("48 KB", tamanhoDoArquivo(48 * 1024))
        assertEquals("1,2 MB", tamanhoDoArquivo((1.2 * 1024 * 1024).toLong()))
        assertEquals("1,0 MB", tamanhoDoArquivo(1024L * 1024 - 1))
    }

    @Test
    fun tipoDoArquivo() {
        assertEquals("PDF", tipoDoArquivo(arquivo("Proposta ACME.pdf")))
        assertEquals("Planilha", tipoDoArquivo(arquivo("Pedido 4471.XLSX", "application/octet-stream")))
        assertEquals("Arquivo", tipoDoArquivo(arquivo("setup.exe", "application/pdf")))
        assertEquals("Foto", tipoDoArquivo(arquivo("a.png", "image/png", true)))
        assertEquals("Áudio", tipoDoArquivo(arquivo("nota", "audio/mpeg")))
        assertEquals("PDF", tipoDoArquivo(arquivo("relatorio", "application/pdf; x=1")))
    }

    @Test
    fun ehFoto() {
        assertEquals(true, ehFoto("image/PNG; x=1"))
        assertEquals(false, ehFoto("image/svg+xml"))
    }

    @Test
    fun semDirecaoTiraAsMarcas() {
        assertEquals("Propostafdp.exe", semDirecao("Proposta‮fdp.exe"))
    }

    @Test
    fun buscaSemAcentoEPeloRamal() {
        val pessoas = listOf(Pessoa(2, "2001", "Ana Souza", false), Pessoa(3, "2002", "Ângela Dias", false), igor)
        assertEquals(listOf(pessoas[0]), pessoasDaBusca(pessoas, " ANA "))
        assertEquals(listOf(pessoas[1]), pessoasDaBusca(pessoas, "angela"))
        assertEquals(listOf(igor), pessoasDaBusca(pessoas, "2004"))
        assertEquals(pessoas, pessoasDaBusca(pessoas, "  "))
        assertEquals("angela dias", fold("Ângela Dias"))
    }

    @Test
    fun nomeDaConversa() {
        assertEquals("Entregas zona sul", nomeDaConversa(conversa(TipoDaConversa.GRUPO, null, "Entregas zona sul")))
        val saiu = conversa(TipoDaConversa.DUPLA, null).copy(com = ana.copy(saiu = true))
        assertEquals("Ana Souza (saiu)", nomeDaConversa(saiu))
        assertEquals("ana souza", nomeParaBusca(saiu))
    }

    @Test
    fun textosDeAvisoDeGrupo() {
        assertEquals(
            "Você pôs Igor Mendes no grupo",
            textoDoAvisoDeGrupo(AvisoDeGrupo(AcaoDoAviso.POS, eu, igor), euId),
        )
        assertEquals(
            "Bruno Lima tirou você do grupo",
            textoDoAvisoDeGrupo(AvisoDeGrupo(AcaoDoAviso.TIROU, bruno, eu), euId),
        )
        assertEquals("Você criou o grupo", textoDoAvisoDeGrupo(AvisoDeGrupo(AcaoDoAviso.CRIOU, eu, null), euId))
        assertEquals("Carla Dias saiu do grupo", textoDoAvisoDeGrupo(AvisoDeGrupo(AcaoDoAviso.SAIU, carla, null), euId))
    }

    @Test
    fun textosComNumeros() {
        assertEquals("Muitas tentativas. Tente de novo daqui a 1 minuto.", muitasTentativas(30))
        assertEquals("Muitas tentativas. Tente de novo daqui a 2 minutos.", muitasTentativas(61))
        assertEquals("1 mensagem não lida", mensagensNaoLidas(1))
        assertEquals("Chat, 3 mensagens não lidas", rotuloDaAba(3))
        assertEquals("Chat", rotuloDaAba(0))
        assertEquals("Faltam 150", faltam(150))
        assertEquals("Ramal 2003", ramalN("2003"))
        assertEquals("Ligar para Ana Souza, ramal 2003", ligarPara("Ana Souza", "2003"))
        assertEquals("5 pessoas · ver os membros", pessoasVerOsMembros(5))
        assertEquals("Pessoas · 1 escolhida", pessoasEscolhidas(1))
        assertEquals("Criar grupo com 3 pessoas", criarGrupoCom(3))
        assertEquals("Pôr 1 pessoa no grupo", porNoGrupo(1))
        assertEquals("Ana Souza (você)", nomeDoMembro(ana, 2))
        assertEquals("Ramal 2001 · cuida do grupo", linhaDoMembro(Membro(ana, cuida = true, criou = false)))
        assertEquals("Tirar Ana Souza do grupo?", tirarDoGrupoPergunta("Ana Souza"))
        assertEquals("Seu chat entrou em outro computador: Balcão", computadorNovo("Balcão"))
        assertEquals("Abrir Proposta ACME.pdf, 1,2 MB", abrirOArquivo("Proposta ACME.pdf", "1,2 MB"))
        assertEquals("Abrir a foto a.jpg", abrirAFoto("a.jpg"))
        assertEquals("Tirar nota-fiscal.png", tirarOAnexo("nota-fiscal.png"))
        assertEquals("Ana Souza saiu do chat.", saiuDoChat("Ana Souza"))
        assertEquals("Arquivo: Pedido 4471.xlsx", arquivoNoAviso("Pedido 4471.xlsx"))
    }

    @Test
    fun textosSoDoCelular() {
        assertEquals("Ligue este celular ao chat da empresa para conversar com os colegas.", LIGUE_ESTE_CELULAR)
        assertEquals("Nova mensagem", AVISO_PUBLICO_TEXTO)
        assertEquals("Mensagens do chat", CANAL_DAS_MENSAGENS)
        assertEquals("Não deu para salvar o arquivo. Tente de novo.", NAO_SALVOU)
    }
}
