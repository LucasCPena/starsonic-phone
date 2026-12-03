package br.com.starsonic.phone.chat

import br.com.starsonic.phone.chat.Resposta.Ok
import br.com.starsonic.phone.chat.Resposta.Recusa
import br.com.starsonic.phone.chat.Resposta.SemRede
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Os envios de texto: o pendente, a resposta e o evento, as falhas e o "Tentar de novo" (como os `Envios` do PC). */
class ChatEnviosTest : SessaoDeTeste() {
    /** O Bruno com a conversa 7, com a Ana, aberta (a última é a 105), e a 8, com a Carla, mais nova na lista. */
    private fun comAConversaAberta() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)), dupla(8, CARLA, msg(200, 8, CARLA)))
        abrir(7, msg(105, 7, ANA))
    }

    private fun pendente() = aberta.pendentes.single()

    @Test
    fun enviarTexto_poeOPendente_eARespostaPoeAMensagemUmaVez() {
        comAConversaAberta()
        rede.segurando = true
        fazer { enviarTexto(CONTRATO) }
        val idLocal = pendente().idLocal
        assertTrue(idLocal, UUID.matches(idLocal))
        assertEquals(Pendente(idLocal, 7, CONTRATO, null, EstadoDoEnvio.ENVIANDO), pendente())
        rede.soltar()
        clock.advance()
        assertEquals(listOf("enviar:7"), pedidosDe("enviar"))
        assertEquals(listOf(idLocal), api.idsLocais)
        assertTrue(aberta.pendentes.isEmpty())
        val enviada = aberta.mensagens.last()
        assertEquals(idLocal, enviada.idLocal)
        assertEquals(CONTRATO, enviada.texto)
        assertEquals(1, aberta.mensagens.count { it.idLocal == idLocal })
        // A lista também: a conversa sobe, com a minha como a última, sem não lidas.
        assertEquals(enviada, conversa(7).ultima)
        assertEquals(listOf(7L, 8L), ids())
        assertEquals(0, ui.naoLidas)
    }

    @Test
    fun oEventoAntesDaResposta_trocaOPendente_eARespostaNaoSomaOutra() {
        comAConversaAberta()
        rede.segurando = true
        fazer { enviarTexto(CONTRATO) }
        val idLocal = pendente().idLocal
        val gravada = msg(106, 7, BRUNO, CONTRATO, idLocal)
        api.envios += Ok(gravada)
        // O servidor gravou, e o evento chega pelo canal antes da resposta HTTP.
        chegou(eventoMensagem(gravada))
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(listOf(105L, 106L), idsDaAberta())
        rede.soltar()
        clock.advance()
        assertEquals(listOf(105L, 106L), idsDaAberta())
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(106L, conversa(7).ultima?.id)
        assertEquals(0, ui.naoLidas)
        assertTrue(avisos.chamadas.toString(), avisos.chamadas.isEmpty())
    }

    @Test
    fun aRespostaQueSePerde_eAMensagemQueVemNaVolta_ficaUmaSo() {
        comAConversaAberta()
        // O servidor gravou, mas a resposta se perdeu, e o canal caiu junto: o evento dela também não chegou.
        api.envios += SemRede
        fazer { enviarTexto(CONTRATO) }
        val idLocal = pendente().idLocal
        assertEquals(EstadoDoEnvio.NAO_ENVIADA, pendente().estado)
        fechou(null)
        // Na volta, a página traz a mensagem: o pendente sai, e ela aparece uma vez só.
        api.paginas += Ok(Pagina(listOf(msg(106, 7, BRUNO, CONTRATO, idLocal)), temMais = false))
        abriu()
        assertEquals("mensagens:7:depois=105", pedidosDe("mensagens").last())
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(listOf(105L, 106L), idsDaAberta())
    }

    @Test
    fun aConversaQueSaiDaLista_levaOsPendentes_eARespostaAtrasadaNaoVale() {
        pronto(dupla(8, CARLA, msg(200, 8, CARLA)), grupo(7, msg(105, 7, ANA)))
        abrir(7, msg(105, 7, ANA))
        rede.segurando = true
        fazer { enviarTexto(CONTRATO) }
        // O Bruno é tirado do grupo com o envio no caminho.
        chegou(eventoSaiu(7))
        assertNull(ui.aberta)
        rede.soltar()
        clock.advance()
        assertEquals(listOf(8L), ids())
        // A resposta que chega depois não põe a conversa de volta nem pede uma releitura.
        assertEquals(1, pedidosDe("conversas").size)
        // Posto de novo no grupo, ele o abre sem o pendente de antes.
        chegou(eventoConversa(grupo(7, msg(105, 7, ANA))))
        abrir(7, msg(105, 7, ANA))
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(listOf(105L), idsDaAberta())
    }

    @Test
    fun falhas_deixamNaoEnviada_eOTentarDeNovoMandaOMesmoIdLocal() {
        comAConversaAberta()
        api.envios += listOf(SemRede, Recusa(500, "servidor"))
        fazer { enviarTexto(CONTRATO) }
        val idLocal = pendente().idLocal
        assertEquals(EstadoDoEnvio.NAO_ENVIADA, pendente().estado)
        fazer { tentarDeNovo(idLocal) }
        assertEquals(EstadoDoEnvio.NAO_ENVIADA, pendente().estado)
        // A próxima resposta se perde depois de o servidor gravar: o "Tentar de novo" volta a "Enviando…", e o mesmo
        // idLocal devolve a mesma mensagem, uma vez só.
        api.envios += SemRede
        fazer { tentarDeNovo(idLocal) }
        rede.segurando = true
        fazer { tentarDeNovo(idLocal) }
        assertEquals(EstadoDoEnvio.ENVIANDO, pendente().estado)
        rede.soltar()
        clock.advance()
        assertEquals(List(4) { idLocal }, api.idsLocais)
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(1, aberta.mensagens.count { it.idLocal == idLocal })
        assertEquals(idLocal, conversa(7).ultima?.idLocal)
        // O que não ficou "Não enviada" não vai de novo.
        fazer { tentarDeNovo(idLocal) }
        assertEquals(4, api.idsLocais.size)
    }

    @Test
    fun pessoa409_entraDeNovo_eMandaUmaVezMaisSozinho() {
        comAConversaAberta()
        api.envios += Recusa(409, "pessoa")
        fazer { enviarTexto(CONTRATO) }
        assertEquals(listOf("2001:Bruno Lima"), chatApi.entradas)
        val idLocal = api.idsLocais.first()
        assertEquals(listOf(idLocal, idLocal), api.idsLocais)
        assertTrue(aberta.pendentes.isEmpty())
        assertEquals(idLocal, aberta.mensagens.last().idLocal)
    }

    @Test
    fun chave401_levaAoFora() {
        comAConversaAberta()
        api.envios += Recusa(401, "chave")
        fazer { enviarTexto(CONTRATO) }
        assertEquals(SituacaoDoChat.SEM_LIGACAO, ui.situacao)
        assertNull(store.ligacao)
        assertNull(ui.aberta)
        assertTrue(ui.conversas.isEmpty())
        assertTrue(notas.contains("chat: fora do chat"))
    }

    @Test
    fun regrasDoTexto_oVazio_soDeEspacos_eOLongoNaoVao() {
        comAConversaAberta()
        val emoji = String(Character.toChars(0x1F600))     // um ponto de código, dois chars
        for (texto in listOf("", "   ", " \n\t ", "a".repeat(4_001), emoji.repeat(4_001))) fazer { enviarTexto(texto) }
        assertTrue(aberta.pendentes.isEmpty())
        assertTrue(api.idsLocais.isEmpty())
        // 4.000 pontos de código vão, também com emojis (8.000 chars).
        fazer { enviarTexto(emoji.repeat(4_000)) }
        fazer { enviarTexto("a".repeat(4_000)) }
        assertEquals(2, api.idsLocais.size)
    }

    @Test
    fun aDuplaComQuemSaiuDoChat_naoRecebe() {
        pronto(dupla(7, ANA.copy(saiu = true), msg(105, 7, ANA)))
        abrir(7, msg(105, 7, ANA))
        fazer { enviarTexto(CONTRATO) }
        assertTrue(aberta.pendentes.isEmpty())
        assertTrue(api.idsLocais.isEmpty())
    }

    @Test
    fun aConversaFechada_continuaOEnvio() {
        comAConversaAberta()
        rede.segurando = true
        fazer { enviarTexto(CONTRATO) }
        val idLocal = pendente().idLocal
        fazer { fechar() }
        rede.soltar()
        clock.advance()
        assertEquals(idLocal, conversa(7).ultima?.idLocal)
        abrir(7, msg(105, 7, ANA), conversa(7).ultima!!)
        assertTrue(aberta.pendentes.isEmpty())
        // O que falha com ela fechada aparece "Não enviada" quando ela abre de novo.
        api.envios += SemRede
        fazer { enviarTexto("Pode ser às 15h?") }
        fazer { fechar() }
        abrir(7, msg(105, 7, ANA))
        assertEquals(EstadoDoEnvio.NAO_ENVIADA, pendente().estado)
    }

    @Test
    fun trocaDePessoa_comOEnvioEmCurso_naoPoeNadaNaListaNova() {
        comAConversaAberta()
        // A conta passa para o Diego com o envio do Bruno no servidor: a resposta chega depois da troca.
        api.durante["enviar"] = {
            contas.conta = CONTA_DO_DIEGO
            sessao.agora()
        }
        api.conversas = Ok(listOf(dupla(10, ANA, msg(400, 10, ANA))))
        fazer { enviarTexto(CONTRATO) }
        assertNull(ui.aberta)
        abriu()
        assertEquals(DIEGO.id, ui.eu)
        assertEquals(listOf(10L), ids())
        assertEquals(400L, conversa(10).ultima?.id)
    }

    @Test
    fun trocaDePessoa_comOEnvioAindaNaFila_naoMandaComoAPessoaNova() {
        comAConversaAberta()
        rede.segurando = true
        fazer { enviarTexto(CONTRATO) }
        assertEquals(EstadoDoEnvio.ENVIANDO, pendente().estado)
        trocarParaODiego()
        api.conversas = Ok(listOf(dupla(10, ANA, msg(400, 10, ANA))))
        rede.soltar()
        clock.advance()
        abriu()
        assertTrue(api.idsLocais.isEmpty())
        assertEquals(listOf(10L), ids())
        assertNull(ui.aberta)
    }

    private companion object {
        const val CONTRATO = "Te mando o contrato em 5 minutos."
        val UUID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    }
}
