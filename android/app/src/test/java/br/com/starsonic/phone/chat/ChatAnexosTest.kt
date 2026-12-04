package br.com.starsonic.phone.chat

import br.com.starsonic.phone.chat.EstadoDoEnvio.ENVIANDO
import br.com.starsonic.phone.chat.EstadoDoEnvio.NAO_ENVIADA
import br.com.starsonic.phone.chat.Resposta.Recusa
import br.com.starsonic.phone.chat.Resposta.SemRede
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * O envio das fotos e dos arquivos (como os `Envios` do PC, envios.ts): o preparo, o upload, a miniatura e a mensagem,
 * um anexo de cada vez, as falhas, o "Tentar de novo" e a troca de pessoa, com os anexos falsos.
 */
class ChatAnexosTest : SessaoDeTeste() {
    /** O Bruno com a conversa 7, com a Ana, aberta (a última é a 105). */
    private fun comAConversaAberta() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        abrir(7, msg(105, 7, ANA))
    }

    private fun pendente() = aberta.pendentes.single()

    /** Os pedidos dos arquivos (o upload, a miniatura e a mensagem), na ordem. */
    private fun pedidosDosArquivos() =
        api.pedidos.filter { it.substringBefore(':') in setOf("subirArquivo", "subirMiniatura", "enviarArquivo") }

    // Os pedidos esperados: o upload do [anexo] (com o tamanho do preparo), a miniatura e a mensagem do arquivo [n].
    private fun upload(anexo: AnexoEscolhido) = "subirArquivo:${anexo.nome}:${anexo.tipo}:1234"

    private fun miniatura(n: Int) = "subirMiniatura:${idDoArquivo(n)}:${MINIATURA.size}"

    private fun mensagem(n: Int, conversa: Long = 7) = "enviarArquivo:$conversa:${idDoArquivo(n)}"

    // Os nomes dos anexos dos uploads, na ordem.
    private fun nomesDosUploads() = pedidosDe("subirArquivo").map { it.split(':')[1] }

    // Os pedidos das mensagens (a do texto, "enviar:7", e a de um arquivo), na ordem em que chegaram ao servidor.
    private fun mensagensPedidas() = api.pedidos.filter { it.substringBefore(':') in setOf("enviar", "enviarArquivo") }

    // As mensagens novas da conversa aberta (depois da 105), pelo nome do arquivo ou pelo texto.
    private fun mensagensNovas() = aberta.mensagens.filter { it.id > 105 }.map { it.arquivo?.nome ?: it.texto }

    private fun fotos(n: Int) = (1..n).map { FOTO.copy(uri = "content://fotos/$it", nome = "IMG_$it.jpg") }

    @Test
    fun umEnviar_osAnexosVaoNaOrdem_eOTextoPorUltimo() {
        comAConversaAberta()
        val (a, b) = fotos(2)
        rede.segurando = true
        fazer { enviar(TEXTO, listOf(a, b)) }
        // Os pendentes vêm na ordem do Enviar: os anexos, e o texto por último.
        assertEquals(listOf(a, b, null), aberta.pendentes.map { it.anexo })
        assertEquals(TEXTO, aberta.pendentes.last().texto)
        rede.soltar()
        clock.advance()
        assertEquals(listOf(mensagem(1), mensagem(2), "enviar:7"), mensagensPedidas())
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(listOf("IMG_1.jpg", "IMG_2.jpg", TEXTO), mensagensNovas())
    }

    @Test
    fun aFalhaDoPrimeiroAnexo_deixaOSegundoEOTextoNaoEnviada_eOTentarDeNovoMandaOsTresNaOrdem() {
        comAConversaAberta()
        val (a, b) = fotos(2)
        api.falhasDoUpload[a.nome] = SemRede
        fazer { enviar(TEXTO, listOf(a, b)) }
        assertEquals(listOf(NAO_ENVIADA, NAO_ENVIADA, NAO_ENVIADA), aberta.pendentes.map { it.estado })
        assertEquals(listOf(upload(a)), pedidosDe("subirArquivo"))
        assertTrue(mensagensPedidas().isEmpty())
        fazer { tentarDeNovo(aberta.pendentes.first().idLocal) }
        assertEquals(listOf(upload(a), upload(a), upload(b)), pedidosDe("subirArquivo"))
        assertEquals(listOf(mensagem(1), mensagem(2), "enviar:7"), mensagensPedidas())
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(listOf("IMG_1.jpg", "IMG_2.jpg", TEXTO), mensagensNovas())
    }

    @Test
    fun umAnexoQueNaoPrepara_noMeio_soEleFicaNaoEnviada_eOProximoEOTextoVao() {
        comAConversaAberta()
        // O do meio não lê (ou passa de 25 MB): o "Tentar de novo" não resolve, e o lote não para por ele.
        val (a, x, b) = fotos(3)
        anexos.naoLe += x.uri
        fazer { enviar(TEXTO, listOf(a, x, b)) }
        assertEquals(listOf(mensagem(1), mensagem(2), "enviar:7"), mensagensPedidas())
        assertEquals(listOf(x), aberta.pendentes.map { it.anexo })
        assertEquals(NAO_ENVIADA, aberta.pendentes.single().estado)
        assertEquals(listOf("IMG_1.jpg", "IMG_3.jpg", TEXTO), mensagensNovas())
    }

    @Test
    fun umEnviarSoDeTexto_duranteOsUploadsDeOutroEnviar_saiNaHora() {
        comAConversaAberta()
        // No meio do upload da foto, a pessoa manda um texto sozinho: ele não espera a foto nem o texto dela.
        api.durante["subirArquivo"] = {
            sessao.enviar(RECEBI, emptyList())
            clock.advance()
        }
        fazer { enviar(TEXTO, listOf(FOTO)) }
        assertEquals(listOf("enviar:7", mensagem(1), "enviar:7"), mensagensPedidas())
        assertEquals(listOf(RECEBI, "IMG_2031.jpg", TEXTO), mensagensNovas())
        assertTrue(aberta.pendentes.isEmpty())
    }

    @Test
    fun oEnviarSemTextoQueVai_soMandaOsAnexos_eSemNadaNaoFazNada() {
        comAConversaAberta()
        fazer { enviar("   ", listOf(FOTO)) }
        assertEquals(listOf(mensagem(1)), mensagensPedidas())
        fazer { enviar("", emptyList()) }
        assertEquals(1, mensagensPedidas().size)
        assertTrue(aberta.pendentes.isEmpty())
    }

    @Test
    fun aFoto_sobeOArquivo_depoisAMiniatura_eAMensagem_eOPendenteSai() {
        comAConversaAberta()
        rede.segurando = true
        fazer { enviarAnexos(listOf(FOTO)) }
        val p = pendente()
        assertEquals(Pendente(p.idLocal, 7, null, FOTO, ENVIANDO), p)
        rede.soltar()
        clock.advance()
        assertEquals(listOf(upload(FOTO), miniatura(1), mensagem(1)), pedidosDosArquivos())
        assertEquals(listOf("IMG_2031.jpg:${BRUNO.id}"), anexos.preparos)
        assertEquals(1_234, api.subidos.single().size)
        assertEquals(listOf(p.idLocal), api.idsLocais)
        assertTrue(aberta.pendentes.isEmpty())
        val m = aberta.mensagens.last()
        assertEquals(p.idLocal, m.idLocal)
        assertEquals(idDoArquivo(1), m.arquivo?.id)
        assertEquals(m, conversa(7).ultima)
        // O arquivo preparado sai quando a mensagem chega.
        assertEquals(1, anexos.descartes)
    }

    @Test
    fun aMiniaturaQueFalha_naoImpedeAMensagem_eSoAFotoTemMiniatura() {
        comAConversaAberta()
        api.miniaturas += SemRede
        fazer { enviarAnexos(listOf(FOTO, PROPOSTA)) }
        assertEquals(
            listOf(upload(FOTO), miniatura(1), mensagem(1), upload(PROPOSTA), mensagem(2)),
            pedidosDosArquivos(),
        )
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(listOf(idDoArquivo(1), idDoArquivo(2)), aberta.mensagens.mapNotNull { it.arquivo?.id })
    }

    @Test
    fun aFalhaDepoisDoUpload_guardaOArquivoNoPendente_eOTentarDeNovoSoMandaAMensagem() {
        comAConversaAberta()
        api.envios += SemRede
        fazer { enviarAnexos(listOf(FOTO)) }
        val p = pendente()
        assertEquals(NAO_ENVIADA, p.estado)
        assertEquals(idDoArquivo(1), p.arquivo)
        fazer { tentarDeNovo(p.idLocal) }
        assertEquals(listOf(upload(FOTO), miniatura(1), mensagem(1), mensagem(1)), pedidosDosArquivos())
        assertEquals(listOf(p.idLocal, p.idLocal), api.idsLocais)
        assertEquals(1, anexos.preparos.size)
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(idDoArquivo(1), aberta.mensagens.last().arquivo?.id)
    }

    @Test
    fun o400DoCampoArquivo_tiraOIdDoPendente_eOTentarDeNovoSobeDeNovo() {
        comAConversaAberta()
        // O arquivo do upload já não vale no servidor (expirou, ou saiu 24 horas depois sem mensagem).
        api.envios += Recusa(400, "invalido", campo = "arquivo")
        fazer { enviarAnexos(listOf(FOTO)) }
        val p = pendente()
        assertEquals(NAO_ENVIADA, p.estado)
        assertNull(p.arquivo)
        fazer { tentarDeNovo(p.idLocal) }
        assertEquals(
            listOf(upload(FOTO), miniatura(1), mensagem(1), upload(FOTO), miniatura(2), mensagem(2)),
            pedidosDosArquivos(),
        )
        // O mesmo preparo: o arquivo do celular não é lido de novo.
        assertEquals(1, anexos.preparos.size)
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(idDoArquivo(2), aberta.mensagens.last().arquivo?.id)
        // Um 400 de outro campo não perde o upload: o "Tentar de novo" só manda a mensagem.
        api.envios += Recusa(400, "invalido", campo = "idLocal")
        fazer { enviarAnexos(listOf(PROPOSTA)) }
        assertEquals(idDoArquivo(3), pendente().arquivo)
        fazer { tentarDeNovo(pendente().idLocal) }
        assertEquals(3, pedidosDe("subirArquivo").size)
        assertEquals(listOf(mensagem(3), mensagem(3)), pedidosDe("enviarArquivo").takeLast(2))
        assertTrue(aberta.pendentes.isEmpty())
    }

    @Test
    fun oPreparadoNull_deixaNaoEnviada_semUpload() {
        comAConversaAberta()
        // O app não disse o tamanho, e o arquivo tem 25 MB e 1 byte (ou ele não lê): o preparo dá null.
        val grande = AnexoEscolhido("content://arquivos/backup", "Backup.zip", "application/zip", -1)
        anexos.naoLe += grande.uri
        fazer { enviarAnexos(listOf(grande)) }
        assertEquals(NAO_ENVIADA, pendente().estado)
        assertNull(pendente().arquivo)
        assertTrue(pedidosDosArquivos().isEmpty())
        // O "Tentar de novo" prepara de novo; ainda sem ler, fica "Não enviada".
        fazer { tentarDeNovo(pendente().idLocal) }
        assertEquals(NAO_ENVIADA, pendente().estado)
        assertEquals(2, anexos.preparos.size)
        assertTrue(pedidosDosArquivos().isEmpty())
    }

    @Test
    fun aTrocaDePessoaNoMeioDoUpload_descartaOPreparado_eNaoPoeNadaNaListaNova() {
        // O Bruno e o Diego estão no grupo 7.
        pronto(grupo(7, msg(105, 7, ANA)))
        abrir(7, msg(105, 7, ANA))
        // A conta passa para o Diego com o upload do Bruno no servidor, e a lista do Diego chega antes da resposta.
        api.durante["subirArquivo"] = {
            contas.conta = CONTA_DO_DIEGO
            sessao.agora()
            clock.advance()
            abriu()
        }
        fazer { enviarAnexos(listOf(FOTO)) }
        assertEquals(DIEGO.id, ui.eu)
        assertEquals(1, anexos.descartes)
        assertEquals(listOf(upload(FOTO)), pedidosDosArquivos())
        assertEquals(listOf(7L), ids())
        assertEquals(105L, conversa(7).ultima?.id)
        assertNull(ui.aberta)
        // O Diego abre o grupo: nada do Bruno nele.
        abrir(7, msg(105, 7, ANA))
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(listOf(105L), idsDaAberta())
    }

    @Test
    fun aTrocaDePessoaNoMeioDoPreparo_descartaOQueVolta() {
        comAConversaAberta()
        anexos.durante = {
            contas.conta = CONTA_DO_DIEGO
            sessao.agora()
            clock.advance()
        }
        fazer { enviarAnexos(listOf(FOTO)) }
        assertEquals(DIEGO.id, ui.eu)
        assertEquals(listOf("IMG_2031.jpg:${BRUNO.id}"), anexos.preparos)
        assertEquals(1, anexos.descartes)
        assertTrue(pedidosDosArquivos().isEmpty())
    }

    @Test
    fun muitosAnexos_soOs10PrimeirosVao() {
        comAConversaAberta()
        val onze = (1..11).map { n -> FOTO.copy(uri = "content://fotos/$n", nome = "IMG_20$n.jpg") }
        fazer { enviarAnexos(onze) }
        assertEquals(onze.take(10).map { "${it.nome}:${BRUNO.id}" }, anexos.preparos)
        assertEquals(10, pedidosDe("enviarArquivo").size)
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(10, aberta.mensagens.count { it.tipo == TipoDaMensagem.ARQUIVO })
    }

    @Test
    fun umAnexoDeCadaVez_naOrdem_eAFalhaParaOsQueEsperavamDepoisDele() {
        comAConversaAberta()
        val (a, b, c) = listOf("a.pdf", "b.pdf", "c.pdf").map { PROPOSTA.copy(uri = "content://$it", nome = it) }
        // Durante o upload do primeiro, o segundo ainda nem foi preparado.
        api.durante["subirArquivo"] = { assertEquals(listOf("a.pdf:${BRUNO.id}"), anexos.preparos) }
        api.falhasDoUpload["b.pdf"] = SemRede
        fazer { enviarAnexos(listOf(a, b, c)) }
        // O a foi; o b falhou, e o c, que esperava depois dele, também fica "Não enviada", sem sair.
        assertEquals(listOf("a.pdf", "b.pdf"), nomesDosUploads())
        assertEquals(listOf(b, c), aberta.pendentes.map { it.anexo })
        assertEquals(listOf(NAO_ENVIADA, NAO_ENVIADA), aberta.pendentes.map { it.estado })
        // O "Tentar de novo" do b manda o b e o c, na ordem.
        fazer { tentarDeNovo(aberta.pendentes.first().idLocal) }
        assertEquals(listOf("a.pdf", "b.pdf", "b.pdf", "c.pdf"), nomesDosUploads())
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(listOf("a.pdf", "b.pdf", "c.pdf"), aberta.mensagens.mapNotNull { it.arquivo?.nome })
    }

    @Test
    fun aConversaQueSaiDaLista_levaOsAnexos_eAFilaAnda() {
        pronto(dupla(8, CARLA, msg(200, 8, CARLA)), grupo(7, msg(105, 7, ANA)))
        abrir(7, msg(105, 7, ANA))
        rede.segurando = true
        fazer { enviarAnexos(listOf(FOTO, PROPOSTA)) }
        // O Bruno sai do grupo com a foto se preparando e a proposta na fila.
        chegou(eventoSaiu(7))
        rede.soltar()
        clock.advance()
        assertEquals(1, anexos.descartes)
        assertEquals(listOf("IMG_2031.jpg:${BRUNO.id}"), anexos.preparos)
        assertTrue(pedidosDosArquivos().isEmpty())
        // A fila não ficou presa: o anexo de outra conversa sai na hora.
        abrir(8, msg(200, 8, CARLA))
        fazer { enviarAnexos(listOf(PROPOSTA)) }
        assertEquals(listOf(upload(PROPOSTA), mensagem(1, conversa = 8)), pedidosDosArquivos())
    }

    @Test
    fun aDuplaComQuemSaiuDoChat_naoRecebeAnexos() {
        pronto(dupla(7, ANA.copy(saiu = true), msg(105, 7, ANA)))
        abrir(7, msg(105, 7, ANA))
        fazer { enviarAnexos(listOf(FOTO)) }
        assertTrue(aberta.pendentes.isEmpty())
        assertTrue(anexos.preparos.isEmpty())
    }

    private companion object {
        const val TEXTO = "Seguem as fotos da entrega."
        const val RECEBI = "Recebi, obrigado."
        val FOTO = AnexoEscolhido("content://fotos/2031", "IMG_2031.jpg", "image/jpeg", 2_048_000)
        val PROPOSTA = AnexoEscolhido("content://arquivos/proposta", "Proposta ACME.pdf", "application/pdf", 1_258_291)
    }
}
