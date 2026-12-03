package br.com.starsonic.phone.chat

import br.com.starsonic.phone.chat.Resposta.Recusa
import br.com.starsonic.phone.chat.Resposta.SemRede
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Os downloads: o arquivo e a miniatura na pasta da pessoa da vez, uma vez só, o 410 do arquivo expirado, as falhas e a
 * troca de pessoa no meio, com o servidor falso.
 */
class ChatDownloadsTest : SessaoDeTeste() {
    /** Uma mensagem da Ana com o arquivo [a]. */
    private fun comArquivo(id: Long, conversa: Long, a: Arquivo) =
        Mensagem(id, conversa, ANA, TipoDaMensagem.ARQUIVO, null, a, null, null, id * 1000)

    @Test
    fun arquivo_baixaParaAPastaDaPessoaUmaVez_eASegundaNaoBaixaDeNovo() {
        pronto(dupla(7, ANA, comArquivo(105, 7, PROPOSTA)))
        val destino = pasta.arquivo(BRUNO.id, PROPOSTA)
        assertEquals(Resultado.Ok(destino), esperar { arquivo(PROPOSTA) })
        assertArrayEquals(api.conteudo, destino.readBytes())
        assertEquals(listOf("baixarArquivo:${PROPOSTA.id}"), pedidosDe("baixarArquivo"))
        assertEquals(Resultado.Ok(destino), esperar { arquivo(PROPOSTA) })
        assertEquals(1, pedidosDe("baixarArquivo").size)
    }

    @Test
    fun o410_eArquivoExpirado_semArquivoNaPasta_eAMensagemDaAbertaPassaAExpirada() {
        pronto(dupla(7, ANA, comArquivo(105, 7, PROPOSTA)))
        abrir(7, msg(104, 7, ANA), comArquivo(105, 7, PROPOSTA))
        api.downloads += Recusa(410, "expirado")
        assertEquals(Resultado.Falha("Arquivo expirado"), esperar { arquivo(PROPOSTA) })
        val destino = pasta.arquivo(BRUNO.id, PROPOSTA)
        assertFalse(destino.exists())
        assertFalse(destino.parentFile!!.exists())
        assertEquals(listOf(null, true), aberta.mensagens.map { it.arquivo?.expirado })
    }

    @Test
    fun miniatura_semAMiniaturaNaoPedeNada_eComElaBaixaUmaVez() {
        pronto(dupla(7, ANA, comArquivo(105, 7, FOTO)))
        assertNull(esperar { miniatura(FOTO.copy(miniatura = false)) })
        assertTrue(api.pedidos.none { it.startsWith("baixar") })
        val destino = pasta.miniatura(BRUNO.id, FOTO.id)
        assertEquals(destino, esperar { miniatura(FOTO) })
        assertArrayEquals(api.conteudo, destino.readBytes())
        assertEquals(destino, esperar { miniatura(FOTO) })
        assertEquals(listOf("baixarMiniatura:${FOTO.id}"), pedidosDe("baixarMiniatura"))
        // A que não vem fica null (o balão mostra o quadro da foto).
        api.downloads += SemRede
        assertNull(esperar { miniatura(FOTO.copy(id = OUTRO_ID)) })
    }

    @Test
    fun aTrocaDePessoaDuranteODownload_naoDeixaOArquivoEmNenhumaPasta() {
        // O Bruno e o Diego estão no grupo 7.
        pronto(grupo(7, comArquivo(105, 7, PROPOSTA)))
        // A conta passa para o Diego com o download do Bruno no caminho, e a lista do Diego chega antes do fim dele.
        api.durante["baixarArquivo"] = {
            contas.conta = CONTA_DO_DIEGO
            sessao.agora()
            clock.advance()
            abriu()
        }
        assertEquals(Resultado.Falha(null), esperar { arquivo(PROPOSTA) })
        assertEquals(DIEGO.id, ui.eu)
        assertFalse(pasta.arquivo(BRUNO.id, PROPOSTA).exists())
        assertFalse(pasta.arquivo(DIEGO.id, PROPOSTA).exists())
        // O Diego baixa o arquivo para a pasta dele.
        assertEquals(Resultado.Ok(pasta.arquivo(DIEGO.id, PROPOSTA)), esperar { arquivo(PROPOSTA) })
        assertEquals(2, pedidosDe("baixarArquivo").size)
    }

    @Test
    fun oMesmoArquivoPedidoDeNovoEnquantoBaixa_esperaOMesmoDownload() {
        pronto(dupla(7, ANA, comArquivo(105, 7, PROPOSTA)))
        redeDosDownloads.segurando = true
        val primeiro = pedir { arquivo(PROPOSTA) }
        val segundo = pedir { arquivo(PROPOSTA) }
        clock.advance()
        redeDosDownloads.soltar()
        clock.advance()
        val destino = pasta.arquivo(BRUNO.id, PROPOSTA)
        assertEquals(Resultado.Ok(destino), primeiro.deu())
        assertEquals(Resultado.Ok(destino), segundo.deu())
        assertEquals(1, pedidosDe("baixarArquivo").size)
    }

    @Test
    fun umDownloadPresoNaRedeDele_naoSeguraOTextoNemAsPaginas() {
        pronto(dupla(7, ANA, comArquivo(105, 7, PROPOSTA)))
        // O arquivo e a miniatura estão presos (uma rede lenta), cada um no executor dos downloads.
        redeDosDownloads.segurando = true
        val download = pedir { arquivo(PROPOSTA) }
        val miniatura = pedir { miniatura(FOTO) }
        clock.advance()
        // A página da conversa e o texto saem mesmo assim, pela rede de sempre.
        abrir(7, comArquivo(105, 7, PROPOSTA))
        fazer { enviarTexto("Recebi, obrigado.") }
        assertEquals(listOf("mensagens:7"), pedidosDe("mensagens"))
        assertEquals(listOf("enviar:7"), pedidosDe("enviar"))
        assertTrue(aberta.pendentes.isEmpty())
        assertTrue(api.pedidos.none { it.startsWith("baixar") })
        assertFalse(download.isCompleted)
        assertFalse(miniatura.isCompleted)
        // Soltos, os downloads acabam.
        redeDosDownloads.soltar()
        clock.advance()
        assertEquals(Resultado.Ok(pasta.arquivo(BRUNO.id, PROPOSTA)), download.deu())
        assertEquals(pasta.miniatura(BRUNO.id, FOTO.id), miniatura.deu())
    }

    @Test
    fun asOutrasFalhas_dizemOToast_umIdForaDoProtocoloNaoPede_eO401LevaAoFora() {
        pronto(dupla(7, ANA, comArquivo(105, 7, PROPOSTA)))
        api.downloads += SemRede
        assertEquals(Resultado.Falha("Sem conexão com o chat. Tente de novo."), esperar { arquivo(PROPOSTA) })
        assertFalse(pasta.arquivo(BRUNO.id, PROPOSTA).exists())
        // Um id que não é o do protocolo não vira caminho nem pedido.
        assertEquals(Resultado.Falha(null), esperar { arquivo(PROPOSTA.copy(id = "../../shared_prefs")) })
        assertNull(esperar { miniatura(FOTO.copy(id = "../mini")) })
        assertEquals(1, api.pedidos.count { it.startsWith("baixar") })
        api.downloads += Recusa(401, "chave")
        assertEquals(Resultado.Falha(null), esperar { arquivo(PROPOSTA) })
        assertEquals(SituacaoDoChat.SEM_LIGACAO, ui.situacao)
        assertNull(store.ligacao)
        assertTrue(notas.contains("chat: fora do chat"))
    }

    @Test
    fun semAPessoaNoChat_naoBaixaNada() {
        contas.conta = CONTA_DO_BRUNO
        fazer { start() }
        assertEquals(Resultado.Falha(null), esperar { arquivo(PROPOSTA) })
        assertNull(esperar { miniatura(FOTO) })
        assertTrue(api.pedidos.isEmpty())
    }

    private companion object {
        const val OUTRO_ID = "00112233445566778899aabbccddeeff"
        val PROPOSTA = Arquivo(
            "9f1c0d2e3b4a59687766554433221100", "Proposta ACME.pdf", "application/pdf", 14, false, false, false,
        )
        val FOTO = Arquivo("0123456789abcdef0123456789abcdef", "IMG_2031.jpg", "image/jpeg", 14, true, true, false)
    }
}
