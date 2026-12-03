package br.com.starsonic.phone.chat

import br.com.starsonic.phone.chat.telas.ItemDaConversa.AvisoDoGrupo
import br.com.starsonic.phone.chat.telas.ItemDaConversa.DaMensagem
import br.com.starsonic.phone.chat.telas.ItemDaConversa.Dia
import br.com.starsonic.phone.chat.telas.ItemDaConversa.DoPendente
import br.com.starsonic.phone.chat.telas.amostraDaFoto
import br.com.starsonic.phone.chat.telas.anexosCom
import br.com.starsonic.phone.chat.telas.chavesDos
import br.com.starsonic.phone.chat.telas.itensDa
import br.com.starsonic.phone.chat.telas.linhaDaFoto
import br.com.starsonic.phone.chat.telas.noCampo
import br.com.starsonic.phone.chat.telas.restam
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Os itens da lista da conversa, como o itensDa do Conversa.tsx do PC: o separador de cada dia, os avisos de grupo, as
 * minhas e as dos outros (com o nome de quem mandou, no grupo) e os pendentes no fim; as chaves da lista; o que falta
 * do texto; os anexos que entram com os limites (o useAnexos do PC); a linha e a amostra da foto grande; e o texto
 * (`toString`) de cada um, só com ids e tipos.
 */
class ItensDaConversaTest {
    private val fuso = ZoneId.of("America/Sao_Paulo")
    private val eu = Pessoa(1, "2003", "Bruno Lima", false)
    private val ana = Pessoa(2, "2001", "Ana Souza", false)
    private val carla = Pessoa(4, "2004", "Carla Dias", false)
    private val igor = Pessoa(8, "2008", "Igor Mendes", false)

    // Um sábado, às 10:00 em São Paulo.
    private val agora = em(2026, 12, 5, 10, 0)

    private fun em(ano: Int, mes: Int, dia: Int, h: Int, min: Int): Long =
        ZonedDateTime.of(ano, mes, dia, h, min, 0, 0, fuso).toInstant().toEpochMilli()

    private fun texto(id: Long, autor: Pessoa, t: String, quando: Long) =
        Mensagem(id, 7, autor, TipoDaMensagem.TEXTO, t, null, null, null, quando)

    private fun aviso(id: Long, acao: AcaoDoAviso, quem: Pessoa, alvo: Pessoa?, quando: Long) =
        Mensagem(id, 7, null, TipoDaMensagem.AVISO, null, null, AvisoDeGrupo(acao, quem, alvo), null, quando)

    private fun pendente(idLocal: String, t: String) = Pendente(idLocal, 7, t, null, EstadoDoEnvio.ENVIANDO)

    private fun aberta(vararg mensagens: Mensagem, pendentes: List<Pendente> = emptyList()) =
        ConversaAberta(7, mensagens.toList(), temMaisAntigas = false, carregando = false, pendentes = pendentes)

    private fun anexo(nome: String, tamanho: Long = 1_000) =
        AnexoEscolhido("content://fotos/$nome", nome, "image/jpeg", tamanho)

    @Test
    fun umSeparadorAntesDaPrimeiraDeCadaDia_hojeOntemEAData() {
        val antiga = texto(101, ana, "Tabela de preços", em(2025, 12, 2, 16, 5))
        val semana = texto(102, ana, "Bom dia", em(2026, 11, 30, 8, 0))
        val ontem1 = texto(103, ana, "Saí agora", em(2026, 12, 4, 9, 12))
        val ontem2 = texto(104, eu, "Combinado", em(2026, 12, 4, 18, 10))
        val hoje = texto(105, ana, "Pode me mandar a proposta da ACME?", em(2026, 12, 5, 9, 41))
        assertEquals(
            listOf(
                Dia("2 de dezembro de 2025"),
                DaMensagem(antiga, minha = false, mostraAutor = false),
                Dia("30 de novembro"),
                DaMensagem(semana, minha = false, mostraAutor = false),
                Dia("Ontem"),
                DaMensagem(ontem1, minha = false, mostraAutor = false),
                DaMensagem(ontem2, minha = true, mostraAutor = false),
                Dia("Hoje"),
                DaMensagem(hoje, minha = false, mostraAutor = false),
            ),
            itensDa(aberta(antiga, semana, ontem1, ontem2, hoje), eu.id, grupo = false, agora, fuso),
        )
    }

    @Test
    fun oDiaContaPelaDataNoFuso() {
        // 23:30 e 00:30 em São Paulo: o mesmo dia em UTC, dias diferentes aqui.
        val antes = texto(101, ana, "a", em(2026, 12, 4, 20, 30))
        val tarde = texto(102, ana, "b", em(2026, 12, 4, 23, 30))
        val depois = texto(103, ana, "c", em(2026, 12, 5, 0, 30))
        assertEquals(
            listOf(
                Dia("Ontem"),
                DaMensagem(antes, false, false),
                DaMensagem(tarde, false, false),
                Dia("Hoje"),
                DaMensagem(depois, false, false),
            ),
            itensDa(aberta(antes, tarde, depois), eu.id, grupo = false, agora, fuso),
        )
    }

    @Test
    fun oAvisoDeGrupo_comOTextoDoPC() {
        val pos = aviso(101, AcaoDoAviso.POS, eu, igor, em(2026, 12, 5, 9, 0))
        val tirou = aviso(102, AcaoDoAviso.TIROU, carla, eu, em(2026, 12, 5, 9, 5))
        val criou = aviso(103, AcaoDoAviso.CRIOU, ana, null, em(2026, 12, 5, 9, 6))
        assertEquals(
            listOf(
                Dia("Hoje"),
                AvisoDoGrupo("Você pôs Igor Mendes no grupo", 101),
                AvisoDoGrupo("Carla Dias tirou você do grupo", 102),
                AvisoDoGrupo("Ana Souza criou o grupo", 103),
            ),
            itensDa(aberta(pos, tirou, criou), eu.id, grupo = true, agora, fuso),
        )
    }

    @Test
    fun aMinhaPeloIdDoAutor_eNoGrupoONomeSoNasDosOutros() {
        val dela = texto(101, carla, "Saí agora com a carga da ACME.", em(2026, 12, 5, 9, 12))
        // Uma pessoa com o mesmo nome, mas outro id, não sou eu.
        val xara = texto(102, eu.copy(id = 99), "Chego às 10h.", em(2026, 12, 5, 9, 31))
        val minha = texto(103, eu, "Ótimo.", em(2026, 12, 5, 9, 33))
        val noGrupo = itensDa(aberta(dela, xara, minha), eu.id, grupo = true, agora, fuso)
        assertEquals(
            listOf(
                Dia("Hoje"),
                DaMensagem(dela, minha = false, mostraAutor = true),
                DaMensagem(xara, minha = false, mostraAutor = true),
                DaMensagem(minha, minha = true, mostraAutor = false),
            ),
            noGrupo,
        )
        val naDupla = itensDa(aberta(dela, xara, minha), eu.id, grupo = false, agora, fuso)
        assertEquals(
            listOf(
                Dia("Hoje"),
                DaMensagem(dela, minha = false, mostraAutor = false),
                DaMensagem(xara, minha = false, mostraAutor = false),
                DaMensagem(minha, minha = true, mostraAutor = false),
            ),
            naDupla,
        )
    }

    @Test
    fun osPendentesNoFim_comOSeparadorDeHojeQuandoAUltimaEDeOutroDia() {
        val ontem = texto(101, ana, "Recebi a proposta.", em(2026, 12, 4, 18, 0))
        val vai = pendente("a1", "Te mando o contrato em 5 minutos.")
        val vaiTambem = pendente("a2", "Já mando.")
        assertEquals(
            listOf(
                Dia("Ontem"),
                DaMensagem(ontem, false, false),
                Dia("Hoje"),
                DoPendente(vai),
                DoPendente(vaiTambem),
            ),
            itensDa(aberta(ontem, pendentes = listOf(vai, vaiTambem)), eu.id, grupo = false, agora, fuso),
        )
        // Com a última de hoje, nenhum separador a mais.
        val hoje = texto(102, ana, "Falta só o contrato.", em(2026, 12, 5, 9, 2))
        assertEquals(
            listOf(
                Dia("Ontem"),
                DaMensagem(ontem, false, false),
                Dia("Hoje"),
                DaMensagem(hoje, false, false),
                DoPendente(vai),
            ),
            itensDa(aberta(ontem, hoje, pendentes = listOf(vai)), eu.id, grupo = false, agora, fuso),
        )
        // Sem mensagem nenhuma, os pendentes vêm depois de "Hoje".
        assertEquals(
            listOf(Dia("Hoje"), DoPendente(vai)),
            itensDa(aberta(pendentes = listOf(vai)), eu.id, grupo = false, agora, fuso),
        )
        assertEquals(emptyList<Any>(), itensDa(aberta(), eu.id, grupo = false, agora, fuso))
    }

    @Test
    fun asChavesSaoUnicasEFicamDeUmaPaginaParaAOutra() {
        // Dois avisos iguais (pôs, tirou e pôs de novo) e o mesmo dia duas vezes (o relógio do servidor que voltou).
        val pos1 = aviso(101, AcaoDoAviso.POS, eu, igor, em(2026, 12, 4, 9, 0))
        val pos2 = aviso(103, AcaoDoAviso.POS, eu, igor, em(2026, 12, 5, 9, 5))
        val volta = texto(104, ana, "o relógio voltou", em(2026, 12, 4, 23, 0))
        val vai = pendente("a1", "oi")
        val itens = itensDa(aberta(pos1, pos2, volta, pendentes = listOf(vai)), eu.id, grupo = true, agora, fuso)
        val chaves = chavesDos(itens)
        assertEquals(listOf("dm101", "m101", "dm103", "m103", "dm104", "m104", "dp:a1", "p:a1"), chaves)
        // Uma página mais antiga não muda a chave de quem já estava.
        val antiga = texto(90, ana, "antes", em(2026, 12, 4, 8, 0))
        val comAAntiga = chavesDos(itensDa(aberta(antiga, pos1, pos2, volta), eu.id, grupo = true, agora, fuso))
        assertEquals(listOf("dm90", "m90", "m101", "dm103", "m103", "dm104", "m104"), comAAntiga)
    }

    @Test
    fun restam_contaOsPontosDeCodigo_eOEmojiVale1() {
        assertEquals(4_000, restam(""))
        assertEquals(200, restam("a".repeat(3_800)))
        assertEquals(3_999, restam("😀"))
        assertEquals(3_998, restam("ç😀"))
        assertEquals(-1, restam("a".repeat(4_001)))
    }

    @Test
    fun noCampo_guardaAte4000PontosDeCodigo_semCortarUmEmoji() {
        assertEquals("a".repeat(4_000), noCampo("a".repeat(4_010)))
        val emojis = "😀".repeat(4_001)
        assertEquals("😀".repeat(4_000), noCampo(emojis))
        assertEquals("oi\ntudo bem?", noCampo("oi\ntudo bem?"))
    }

    @Test
    fun aLinhaDaFotoGrande_quemMandouOdiaEAHora() {
        val foto = Arquivo("a".repeat(32), "nota-fiscal.jpg", "image/jpeg", 412_000, true, true, false)
        fun daFoto(autor: Pessoa, quando: Long) =
            Mensagem(202, 7, autor, TipoDaMensagem.ARQUIVO, null, foto, null, null, quando)
        assertEquals("Ana Souza · hoje, 09:38", linhaDaFoto(daFoto(ana, em(2026, 12, 5, 9, 38)), eu.id, agora, fuso))
        assertEquals("Você · ontem, 18:10", linhaDaFoto(daFoto(eu, em(2026, 12, 4, 18, 10)), eu.id, agora, fuso))
        assertEquals(
            "Igor Mendes (saiu) · 2 de dezembro de 2025, 16:05",
            linhaDaFoto(daFoto(igor.copy(saiu = true), em(2025, 12, 2, 16, 5)), eu.id, agora, fuso),
        )
    }

    @Test
    fun aAmostraDaFotoGrande_oBastanteParaATela_deitadaOuDePe() {
        // 4000 × 3000 numa tela de 1080 × 2400: a metade basta, também de pé (o Exif pode girar a foto).
        assertEquals(2, amostraDaFoto(4_000, 3_000, 1_080, 2_400))
        assertEquals(2, amostraDaFoto(3_000, 4_000, 1_080, 2_400))
        assertEquals(8, amostraDaFoto(12_000, 9_000, 1_080, 2_400))
        // A pequena fica inteira, e medidas que não valem também.
        assertEquals(1, amostraDaFoto(800, 600, 1_080, 2_400))
        assertEquals(1, amostraDaFoto(0, 0, 1_080, 2_400))
        assertEquals(1, amostraDaFoto(4_000, 3_000, 0, 0))
    }

    @Test
    fun anexosCom_ate25MBEAte10_comOAvisoDoPC() {
        val dois = listOf(anexo("a.jpg"), anexo("b.jpg"))
        // Cabem todos: nenhum aviso, na ordem.
        val tres = anexosCom(dois, listOf(anexo("c.jpg")))
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg"), tres.anexos.map { it.nome })
        assertNull(tres.aviso)
        // 26.214.400 bytes cabem; 1 byte a mais, não. O tamanho que o app não diz (-1) entra (o envio confere).
        val grandes = anexosCom(
            emptyList(),
            listOf(anexo("ate.jpg", 26_214_400), anexo("passa.jpg", 26_214_401), anexo("sem.jpg", -1)),
        )
        assertEquals(listOf("ate.jpg", "sem.jpg"), grandes.anexos.map { it.nome })
        assertEquals("Este arquivo passa de 25 MB.", grandes.aviso)
        // Mais de 10: os primeiros que cabem, e o aviso dos 10 vem antes do dos 25 MB.
        val nove = (1..9).map { anexo("$it.jpg") }
        val cheio = anexosCom(nove, listOf(anexo("passa.jpg", 26_214_401), anexo("10.jpg"), anexo("11.jpg")))
        assertEquals((1..10).map { "$it.jpg" }, cheio.anexos.map { it.nome })
        assertEquals("Mande até 10 arquivos de uma vez.", cheio.aviso)
        // Com 10, nada entra.
        val dez = (1..10).map { anexo("$it.jpg") }
        val nada = anexosCom(dez, listOf(anexo("11.jpg")))
        assertEquals(dez, nada.anexos)
        assertEquals("Mande até 10 arquivos de uma vez.", nada.aviso)
    }

    @Test
    fun oTextoDeCadaItem_soIdsETipos() {
        // Cada variante com nomes de pessoas, o texto de uma mensagem e o nome de um arquivo: o toString de nenhuma os
        // mostra (restricoes.md: só ids e tipos), nem o dia do separador nem o aviso dos anexos.
        val dela = texto(101, ana, "Bom dia. Você viu o pedido da ACME?", em(2026, 12, 5, 9, 12))
        val pos = aviso(102, AcaoDoAviso.POS, carla, igor, em(2026, 12, 5, 9, 20))
        val proposta = AnexoEscolhido("content://docs/Proposta%20ACME.pdf", "Proposta ACME.pdf", "application/pdf", -1)
        val vai = Pendente("a1", 7, "Te mando o contrato.", proposta, EstadoDoEnvio.NAO_ENVIADA)
        val itens = itensDa(aberta(dela, pos, pendentes = listOf(vai)), eu.id, grupo = true, agora, fuso)
        assertEquals(
            listOf("Dia", "DaMensagem", "AvisoDoGrupo", "DoPendente"),
            itens.map { it.javaClass.simpleName },
        )
        val anexados = anexosCom(emptyList(), listOf(proposta, anexo("Foto da Ana.jpg", 26_214_401)))
        val segredos = listOf(
            "Ana", "Souza", "Carla", "Dias", "Igor", "Mendes", "Bom dia", "ACME", "contrato", "Proposta", "content",
            "Foto", "Hoje", "25 MB",
        )
        val vazam = (itens + anexados).map { it.toString() }.filter { texto -> segredos.any { it in texto } }
        assertEquals(emptyList<String>(), vazam)
    }
}
