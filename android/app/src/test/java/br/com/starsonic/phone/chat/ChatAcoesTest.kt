package br.com.starsonic.phone.chat

import br.com.starsonic.phone.chat.Resposta.Ok
import br.com.starsonic.phone.chat.Resposta.Recusa
import br.com.starsonic.phone.chat.Resposta.SemRede
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** As ações das telas: os colegas, a nova conversa, o novo grupo e os membros (como as do `cliente.ts` do PC). */
class ChatAcoesTest : SessaoDeTeste() {
    @Test
    fun criarDupla_devolveAConversa_eAListaAGanhaUmaVez_mesmoComOEventoAntes() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        val nova = dupla(8, CARLA, null)
        api.criadas += Ok(nova)
        // O evento "conversa" chega pelo canal antes da resposta HTTP.
        api.durante["criarDupla"] = { canal.ultima.ouvinte.chegou(eventoConversa(nova)) }
        assertEquals(Resultado.Ok(nova), esperar { criarDupla(CARLA.id) })
        assertEquals("criarDupla:${CARLA.id}", pedidosDe("criarDupla").single())
        assertEquals(listOf(7L, 8L), ids())
        // Sem o evento, a resposta põe a conversa na lista (a tela abre uma conversa que já está nela).
        val outra = dupla(9, DIEGO, null)
        api.criadas += Ok(outra)
        assertEquals(Resultado.Ok(outra), esperar { criarDupla(DIEGO.id) })
        assertEquals(listOf(7L, 9L, 8L), ids())
    }

    @Test
    fun criarGrupo_poeNaLista_eOGrupoCheioDizOLimite() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        val grupo = grupo(9, msg(300, 9, BRUNO))
        api.criadas += Ok(grupo)
        assertEquals(Resultado.Ok(grupo), esperar { criarGrupo("Comercial", listOf(ANA.id, CARLA.id)) })
        assertEquals("criarGrupo:Comercial:[13, 14]", pedidosDe("criarGrupo").single())
        assertEquals(listOf(9L, 7L), ids())
        api.criadas += Recusa(409, "grupoCheio")
        assertEquals(Resultado.Falha("O grupo já tem 200 pessoas."), esperar { criarGrupo("Vendas", listOf(ANA.id)) })
        assertEquals(listOf(9L, 7L), ids())
    }

    @Test
    fun falhasGerais_semRedeO5xxEO429DizemOToast_eO403EO404Nada() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)), grupo(9, msg(300, 9, CARLA)))
        api.pessoas = SemRede
        assertEquals(Resultado.Falha("Sem conexão com o chat. Tente de novo."), esperar { colegas() })
        api.pessoas = Recusa(503, "servidor")
        assertEquals(Resultado.Falha("Sem conexão com o chat. Tente de novo."), esperar { colegas() })
        api.pessoas = Recusa(429, "limite", esperarSegundos = 120)
        assertEquals(Resultado.Falha("Muitas tentativas. Tente de novo daqui a 2 minutos."), esperar { colegas() })
        api.pessoas = Recusa(429, "limite")
        assertEquals(Resultado.Falha("Muitas tentativas. Tente de novo daqui a 1 minuto."), esperar { colegas() })
        api.mudancas += Recusa(403, "proibido")
        assertEquals(Resultado.Falha(null), esperar { tirar(9, CARLA.id) })
        assertEquals(1, pedidosDe("conversas").size)
        // O 404 de um grupo relê a lista: ele não é mais da pessoa, e sai dela.
        api.membros = Recusa(404, "naoEncontrado")
        api.conversas = Ok(listOf(dupla(7, ANA, msg(105, 7, ANA))))
        assertEquals(Resultado.Falha(null), esperar { membros(9) })
        assertEquals(2, pedidosDe("conversas").size)
        assertEquals(listOf(7L), ids())
    }

    @Test
    fun colegasMembrosPorETirar_devolvemOQueOServidorDeu() {
        pronto(grupo(9, msg(300, 9, CARLA)))
        assertEquals(Resultado.Ok(listOf(ANA, CARLA)), esperar { colegas() })
        val membros = listOf(Membro(BRUNO, cuida = true, criou = true), Membro(CARLA, cuida = false, criou = false))
        api.membros = Ok(membros)
        assertEquals(Resultado.Ok(membros), esperar { membros(9) })
        assertEquals(Resultado.Ok(Unit), esperar { porPessoas(9, listOf(ANA.id)) })
        assertEquals(Resultado.Ok(Unit), esperar { tirar(9, CARLA.id) })
        assertEquals(
            listOf("pessoas", "membros:9", "porPessoas:9:[13]", "tirar:9:14"),
            api.pedidos.filter { it.substringBefore(':') in setOf("pessoas", "membros", "porPessoas", "tirar") },
        )
        // A lista muda pelo evento "conversa" do servidor: a ação não mexe nela.
        assertEquals(listOf(9L), ids())
    }

    @Test
    fun sair_tiraAPessoaDaVez_eAConversaDaLista() {
        pronto(dupla(8, CARLA, msg(200, 8, CARLA)), grupo(7, msg(300, 7, CARLA), naoLidas = 1))
        abrir(7, msg(300, 7, CARLA))
        avisos.chamadas.clear()
        assertEquals(Resultado.Ok(Unit), esperar { sair(7) })
        assertEquals("tirar:7:${BRUNO.id}", pedidosDe("tirar").single())
        assertEquals(listOf(8L), ids())
        assertNull(ui.aberta)
        assertEquals(0, ui.naoLidas)
        assertEquals(listOf("lida:7"), avisos.chamadas)
    }

    @Test
    fun semLigacao_colegasDaFalhaSemTexto() {
        contas.conta = CONTA_DO_BRUNO
        fazer { start() }
        assertEquals(SituacaoDoChat.SEM_LIGACAO, ui.situacao)
        assertEquals(Resultado.Falha(null), esperar { colegas() })
        assertTrue(api.pedidos.isEmpty())
    }

    @Test
    fun chave401_levaAoFora_eAFalhaNaoTemTexto() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        api.pessoas = Recusa(401, "chave")
        assertEquals(Resultado.Falha(null), esperar { colegas() })
        assertEquals(SituacaoDoChat.SEM_LIGACAO, ui.situacao)
        assertNull(store.ligacao)
        assertTrue(notas.contains("chat: fora do chat"))
    }

    @Test
    fun aRespostaDeOutraPessoa_daFalhaSemTexto_eNaoMudaAListaNova() {
        pronto(dupla(7, ANA, msg(105, 7, ANA)))
        api.criadas += Ok(dupla(8, CARLA, null))
        // A conta passa para o Diego com o pedido do Bruno no servidor: a resposta chega depois da troca.
        api.durante["criarDupla"] = {
            contas.conta = CONTA_DO_DIEGO
            sessao.agora()
        }
        api.conversas = Ok(listOf(dupla(10, ANA, msg(400, 10, ANA))))
        assertEquals(Resultado.Falha(null), esperar { criarDupla(CARLA.id) })
        abriu()
        assertEquals(DIEGO.id, ui.eu)
        assertEquals(listOf(10L), ids())
        // Um pedido do Bruno que ainda não tinha saído quando a pessoa trocou não sai mais.
        rede.segurando = true
        val doDiego = pedir { colegas() }
        clock.advance()
        contas.conta = CONTA_DO_BRUNO
        fazer { agora() }
        rede.soltar()
        clock.advance()
        assertEquals(Resultado.Falha(null), doDiego.deu())
        assertTrue(pedidosDe("pessoas").isEmpty())
    }
}
