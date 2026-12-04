package br.com.starsonic.phone.chat

import br.com.starsonic.phone.chat.Resposta.Ok
import br.com.starsonic.phone.chat.Resposta.Recusa
import br.com.starsonic.phone.chat.Resposta.SemRede
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A conversa aberta: as páginas, a leitura, os eventos dela e a volta do canal (como a `Aberta` do PC). */
class ChatAbertaTest : SessaoDeTeste() {
    @Test
    fun abrir_pedeAsMaisNovas() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        api.paginas += Ok(Pagina(msgs(7, 101L..105L), temMais = true))
        rede.segurando = true
        fazer { abrir(7) }
        // A conversa aparece na hora, carregando, enquanto a página espera a rede.
        assertEquals(ConversaAberta(7, emptyList(), false, true, emptyList()), ui.aberta)
        rede.soltar()
        clock.advance()
        assertEquals(listOf("mensagens:7"), pedidosDe("mensagens"))
        assertEquals((101L..105L).toList(), idsDaAberta())
        assertTrue(aberta.temMaisAntigas)
        assertFalse(aberta.carregando)
    }

    @Test
    fun abrir_antesDeAPessoaEntrar_carregaQuandoElaEntra() {
        api.conversas = Ok(listOf(dupla(7, ANA, msg(105, 7, ANA))))
        contas.conta = CONTA_DO_BRUNO
        store.ligacao = ChatLink(CHAVE, EMPRESA, "2001\nBruno Lima", BRUNO.id)
        rede.segurando = true
        fazer { start() }               // a entrada e o bilhete esperam a rede
        // A tela abre a conversa antes de a pessoa entrar (a notificação tocada com o app recém-aberto).
        api.paginas += Ok(Pagina(listOf(msg(105, 7, ANA)), temMais = false))
        fazer { abrir(7) }
        assertTrue(aberta.carregando)
        assertTrue(pedidosDe("mensagens").isEmpty())
        // A pessoa entrou: a página sai na hora, antes de o canal abrir.
        rede.soltar()
        clock.advance()
        assertEquals(listOf("mensagens:7"), pedidosDe("mensagens"))
        assertEquals(listOf(105L), idsDaAberta())
        // O canal abre: a lista tem a conversa, que fica aberta, e a volta busca o que veio depois da página.
        abriu()
        assertEquals(7L, aberta.id)
        assertEquals(listOf("mensagens:7", "mensagens:7:depois=105"), pedidosDe("mensagens"))
    }

    @Test
    fun maisAntigas_pedeAsAnterioresAPrimeira_umaPaginaDeCadaVez() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        abrir(7, *msgs(7, 101L..105L).toTypedArray(), temMais = true)
        api.paginas += Ok(Pagina(msgs(7, 51L..100L), temMais = false))
        rede.segurando = true
        fazer { maisAntigas() }
        assertTrue(aberta.carregando)
        fazer { maisAntigas() }         // com um pedido em curso: nada
        rede.soltar()
        clock.advance()
        assertEquals(listOf("mensagens:7", "mensagens:7:antes=101"), pedidosDe("mensagens"))
        assertEquals((51L..105L).toList(), idsDaAberta())
        assertFalse(aberta.temMaisAntigas)
        assertFalse(aberta.carregando)
        // Sem mais antigas no servidor: nada.
        fazer { maisAntigas() }
        assertEquals(2, pedidosDe("mensagens").size)
    }

    @Test
    fun leitura_comOAppNaFrente_leAteAUltima_umaVezPorId() {
        pronto(dupla(7, ANA, msg(105, 7, ANA), naoLidas = 2), dupla(8, CARLA, msg(200, 8, CARLA), naoLidas = 1))
        avisos.chamadas.clear()
        fazer { naFrente(true) }
        abrir(7, msg(104, 7, ANA), msg(105, 7, ANA))
        assertEquals(listOf("lida:7:105"), pedidosDe("lida"))
        assertEquals(0, conversa(7).naoLidas)
        assertEquals(1, ui.naoLidas)
        assertEquals(listOf("lida:7"), avisos.chamadas)
        // A mensagem nova da aberta é lida na hora: não conta nem avisa.
        chegou(eventoMensagem(msg(106, 7, ANA)))
        assertEquals(listOf("lida:7:105", "lida:7:106"), pedidosDe("lida"))
        assertEquals(0, conversa(7).naoLidas)
        assertEquals(listOf("lida:7"), avisos.chamadas)
        // O mesmo id não vai de novo: nem a repetida, nem a volta do app para a frente, nem o lido em outro aparelho.
        chegou(eventoMensagem(msg(106, 7, ANA)))
        fazer { naFrente(false) }
        fazer { naFrente(true) }
        chegou(eventoLida(7, 107))
        chegou(eventoMensagem(msg(107, 7, ANA)))
        assertEquals(listOf("lida:7:105", "lida:7:106"), pedidosDe("lida"))
    }

    @Test
    fun leitura_queFalha_ficaParaAProximaVez() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        fazer { naFrente(true) }
        api.lidas += SemRede
        abrir(7, msg(105, 7, ANA))
        fazer { naFrente(false) }
        fazer { naFrente(true) }
        assertEquals(listOf("lida:7:105", "lida:7:105"), pedidosDe("lida"))
    }

    @Test
    fun leitura_comOAppForaDaFrente_naoLe_eAMensagemNovaAvisa() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        abrir(7, msg(105, 7, ANA))
        chegou(eventoMensagem(msg(106, 7, ANA)))
        assertEquals(listOf(105L, 106L), idsDaAberta())
        assertTrue(pedidosDe("lida").isEmpty())
        assertEquals(1, conversa(7).naoLidas)
        assertEquals(listOf("mensagem:7:106:som"), avisos.chamadas)
        // De volta à frente: a aberta é lida até a mais nova, e o aviso dela sai.
        fazer { naFrente(true) }
        assertEquals(listOf("lida:7:106"), pedidosDe("lida"))
        assertEquals(0, ui.naoLidas)
        assertEquals(listOf("mensagem:7:106:som", "lida:7"), avisos.chamadas)
    }

    @Test
    fun eventos_aMensagemDaAbertaEntraNoFim_eARepetidaNaoEntra() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)), dupla(8, CARLA, msg(200, 8, CARLA)))
        abrir(7, msg(104, 7, ANA), msg(105, 7, ANA))
        chegou(eventoMensagem(msg(106, 7, ANA)))
        chegou(eventoMensagem(msg(201, 8, CARLA)))      // de outra conversa: fica fora da aberta
        chegou(eventoMensagem(msg(106, 7, ANA)))        // a repetida
        assertEquals(listOf(104L, 105L, 106L), idsDaAberta())
    }

    @Test
    fun volta_pedeAsDepoisDaUltima_ateOServidorNaoTerMais() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        abrir(7, msg(104, 7, ANA), msg(105, 7, ANA))
        // O canal cai, e na queda chegam 106 a 157 no servidor.
        fechou(null)
        api.paginas += Ok(Pagina(msgs(7, 106L..155L), temMais = true))
        api.paginas += Ok(Pagina(msgs(7, 156L..157L), temMais = false))
        abriu()
        assertEquals(
            listOf("mensagens:7", "mensagens:7:depois=105", "mensagens:7:depois=155"),
            pedidosDe("mensagens"),
        )
        assertEquals((104L..157L).toList(), idsDaAberta())
        // Sem queda, os eventos bastam: a próxima mensagem não pede página.
        chegou(eventoMensagem(msg(158, 7, ANA)))
        assertEquals(3, pedidosDe("mensagens").size)
        assertEquals(158L, idsDaAberta().last())
    }

    @Test
    fun volta_naoPulaOQueChegouNaQueda_mesmoComUmEnvioMeuNoMeio() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        abrir(7, msg(105, 7, ANA))
        fechou(null)
        // Na queda, a Ana manda a 106, que não chega aqui, e o meu envio volta pela resposta com a 1000.
        fazer { enviarTexto("Te mando o contrato em 5 minutos.") }
        assertEquals(listOf(105L, 1_000L), idsDaAberta())
        api.paginas += Ok(Pagina(listOf(msg(106, 7, ANA), msg(1_000, 7, BRUNO)), temMais = false))
        abriu()
        assertEquals("mensagens:7:depois=105", pedidosDe("mensagens").last())
        assertEquals(listOf(105L, 106L, 1_000L), idsDaAberta())
    }

    @Test
    fun conversaSaiu_fechaAAberta() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)), grupo(9, msg(300, 9, CARLA)))
        abrir(9, msg(300, 9, CARLA))
        assertEquals(listOf(300L), idsDaAberta())
        chegou(eventoSaiu(9))
        assertNull(ui.aberta)
        assertEquals(listOf(7L), ids())
    }

    @Test
    fun paginaQueFalha_mostraAFaixa_eTentaDeNovo() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        api.paginas += listOf(SemRede, Recusa(500, "servidor"), Ok(Pagina(listOf(msg(105, 7, ANA)), temMais = false)))
        fazer { abrir(7) }
        assertFalse(ui.conectado)
        assertTrue(aberta.carregando)
        clock.advance(999)
        assertEquals(1, pedidosDe("mensagens").size)
        clock.advance(1)                    // 1 s: o 500, e outra tentativa em 2 s
        assertEquals(2, pedidosDe("mensagens").size)
        assertFalse(ui.conectado)
        clock.advance(2_000)                // 2 s: a página
        assertEquals(3, pedidosDe("mensagens").size)
        assertTrue(ui.conectado)
        assertEquals(listOf(105L), idsDaAberta())
        assertFalse(aberta.carregando)
    }

    @Test
    fun paginaQueFalhaSemRede_esperaAVoltaDoCanal() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        api.paginas += SemRede
        fazer { abrir(7) }
        fazer { redeMudou(false) }
        clock.advance(3_600_000)
        assertEquals(1, pedidosDe("mensagens").size)
        // A rede volta, o canal abre, e a página sai na hora.
        api.paginas += Ok(Pagina(listOf(msg(105, 7, ANA)), temMais = false))
        fazer { redeMudou(true) }
        abriu()
        assertEquals(2, pedidosDe("mensagens").size)
        assertEquals(listOf(105L), idsDaAberta())
        assertTrue(ui.conectado)
    }

    @Test
    fun pagina404_releALista_eAConversaQueNaoEMaisDaPessoaFecha() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)), grupo(9, msg(300, 9, CARLA)))
        api.paginas += Recusa(404, "naoEncontrado")
        api.conversas = Ok(listOf(dupla(7, ANA, msg(105, 7, ANA))))
        fazer { abrir(9) }
        assertEquals(2, pedidosDe("conversas").size)
        assertNull(ui.aberta)
        assertEquals(listOf(7L), ids())
    }

    @Test
    fun chave401_numaPagina_levaAoFora() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        api.paginas += Recusa(401, "chave")
        fazer { abrir(7) }
        assertEquals(SituacaoDoChat.SEM_LIGACAO, ui.situacao)
        assertNull(store.ligacao)
        assertNull(ui.aberta)
        assertTrue(ui.conectado)
    }

    @Test
    fun chave401_naLeitura_levaAoFora() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        fazer { naFrente(true) }
        api.lidas += Recusa(401, "chave")
        abrir(7, msg(105, 7, ANA))
        assertEquals(listOf("lida:7:105"), pedidosDe("lida"))
        assertEquals(SituacaoDoChat.SEM_LIGACAO, ui.situacao)
        assertNull(store.ligacao)
    }

    @Test
    fun fechar_aPaginaQueChegaDepoisNaoEntra() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)), dupla(8, CARLA, msg(200, 8, CARLA)))
        api.paginas += Ok(Pagina(listOf(msg(105, 7, ANA)), temMais = false))
        rede.segurando = true
        fazer { abrir(7) }
        fazer { fechar() }
        assertNull(ui.aberta)
        api.paginas += Ok(Pagina(listOf(msg(200, 8, CARLA)), temMais = false))
        fazer { abrir(8) }
        rede.soltar()
        clock.advance()
        assertEquals(listOf(200L), idsDaAberta())
        assertEquals(8L, aberta.id)
    }

    @Test
    fun trocaDePessoa_comAPaginaNoCaminho_naoAbreNadaNaPessoaNova() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        api.paginas += Ok(Pagina(listOf(msg(105, 7, ANA)), temMais = false))
        rede.segurando = true
        fazer { abrir(7) }
        assertTrue(aberta.carregando)
        trocarParaODiego()
        assertNull(ui.aberta)
        api.conversas = Ok(listOf(dupla(7, ANA, msg(105, 7, ANA))))
        rede.soltar()
        clock.advance()
        abriu()
        assertEquals(DIEGO.id, ui.eu)
        assertNull(ui.aberta)
        assertTrue(pedidosDe("mensagens").isEmpty())
    }
}
