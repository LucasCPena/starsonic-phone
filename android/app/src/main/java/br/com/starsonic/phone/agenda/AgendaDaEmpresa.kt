package br.com.starsonic.phone.agenda

import br.com.starsonic.phone.chat.ChatStore
import br.com.starsonic.phone.chat.Resposta
import br.com.starsonic.phone.core.Clock
import br.com.starsonic.phone.core.Scheduled
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A lista da empresa no celular (a spec da agenda no celular, seção 6.2): a última lista de contatos que o servidor do
 * chat leu da planilha da empresa, na memória ([lista]) e no arquivo ([ArquivoDaLista]). Ela vale só com a ligação ao
 * chat que a recebeu ([donaDa]), e sai com ela ([apagar]).
 *
 * - **Quando confere,** com a ligação ao chat feita: no [comecar] (o serviço do ramal subiu) e depois de hora em hora,
 *   até o [parar]; no [conferirAgora] (logo depois de ligar ao chat, e a cada abertura do canal do chat, a primeira e
 *   cada volta); no [avisoDoServidor] (o aviso do chat, se a versão dele não é a da lista de agora); e no
 *   [voltouAoApp], se a última conferência foi há 15 minutos ou mais (a que falhou também conta). Com o serviço de pé,
 *   cada conferência marca a seguinte para dali a uma hora.
 * - **Uma conferência:** sem a ligação, a lista sai. Com ela, a lista de agora é a da memória ou a do arquivo, só com a
 *   dona desta ligação: a de outra ligação (gravada por cima desta sem o clear(), como no ChatLinker.ligar) sai da
 *   memória e do disco antes do pedido. A lista de agora vai à [lista] antes do pedido, e o pedido leva a versão dela.
 *   O 200 com uma lista a põe na memória e no arquivo; o 200 com a versão vazia (a empresa sem lista) a tira; o 304 a
 *   deixa, e muda só a hora da última leitura ([lidaEm]).
 * - **A ligação que sai, ou é trocada, no meio de uma conferência** nunca deixa a lista dela no celular: chegada a
 *   resposta, qualquer que seja, a ligação é lida de novo, e sem ela, ou com outra chave, a resposta é jogada fora e a
 *   lista sai, como no [apagar]. Um [apagar] no meio também joga a resposta fora, mesmo a que chega logo depois dessa
 *   leitura.
 * - **O 401 `chave`** (o celular tirado do chat) tira a lista, e a ligação também, se a chave gravada ainda é a
 *   recusada (uma ligação nova, feita nesse meio-tempo, fica). **As outras falhas** (sem rede, um corpo que não é a
 *   lista, o 404 de um chat sem a lista, um 5xx, o 429) deixam a lista como está, e o pedido seguinte é o do horário de
 *   sempre.
 * - **O diagnóstico** ([note]) recebe uma linha por conferência, só com o estado e a quantidade de contatos ("lista da
 *   empresa: 230 contatos", "lista da empresa: sem mudança"), e a da lista que sai ("lista da empresa: apagada"). Nunca
 *   um nome, um número, uma observação ou a chave.
 *
 * - **Os [nomes]** (os da lista, por número, para as ligações, o Recentes e o Rediscar) são refeitos cada vez que a
 *   lista de agora vira outra, na mesma trava, e saem (null) com ela. Eles e a [lidaEm] mudam antes da [lista]: quem
 *   vê a lista mudar já vê os nomes e a hora dela.
 *
 * Threads: tudo roda na thread do [clock] (um relógio só da lista), uma coisa por vez: a leitura do arquivo, a rede e a
 * gravação. Os métodos voltam na hora e servem a qualquer thread. O [apagar] tira a lista da memória na hora; o arquivo
 * sai na thread do relógio, sem quem chamou esperar o disco.
 */
class AgendaDaEmpresa(
    private val api: ListaApi,
    private val ligacao: ChatStore,
    private val arquivo: ArquivoDaLista,
    private val clock: Clock,
    private val normalizar: (String) -> String,
    private val note: (String) -> Unit,
) {
    private val mutableLista = MutableStateFlow<ListaGuardada?>(null)
    private val mutableLidaEm = MutableStateFlow<Long?>(null)

    /** A lista de agora (null: nenhuma). Qualquer thread lê. */
    val lista: StateFlow<ListaGuardada?> = mutableLista

    /**
     * A hora da última leitura boa da [lista] de agora no servidor, em ms desde 1970 (null: sem lista). Qualquer thread
     * lê. É o lidaEm da lista e, depois, o de cada 304 (o cabeçalho `Lista-Lida-Em`), que muda a cada leitura, mesmo
     * com a mesma lista. A hora fica fora da lista: o 304 a muda sem trocar a instância da lista, que segura os [nomes]
     * e as linhas da aba. O arquivo guarda só a hora da lista; depois de reiniciar, vale ela até a primeira conferência.
     */
    val lidaEm: StateFlow<Long?> = mutableLidaEm

    /**
     * Os nomes da [lista] de agora (null: sem lista), feitos uma vez por lista, na mesma trava em que a lista muda
     * (na thread do relógio, ou no [apagar]). Só esta classe o escreve.
     */
    @Volatile
    var nomes: NomesDaEmpresa? = null
        private set

    // A [lista] só muda com a trava: no [apagar], de qualquer thread, e na conferência, na thread do relógio. Cada
    // [apagar] sobe a [geracao]; a conferência guarda a geração do começo dela, e só põe uma lista na memória se a
    // geração ainda é aquela.
    private val trava = Any()
    private var geracao = 0

    // Daqui para baixo, só na thread do relógio.
    private var rodando = false
    private var proxima: Scheduled? = null
    private var ultimaConferencia: Long? = null

    // A dona da lista que está na memória (null: nenhuma lista).
    private var donaDaMemoria: String? = null

    /** O serviço do ramal subiu: confere agora e depois de hora em hora, até o [parar]. */
    fun comecar() {
        naThread {
            if (!rodando) {
                rodando = true
                conferir()
            }
        }
    }

    /** O serviço do ramal parou: as conferências de hora em hora param. A lista fica. */
    fun parar() {
        naThread {
            rodando = false
            proxima?.cancel()
            proxima = null
        }
    }

    /** Confere agora, sem esperar os 15 minutos: logo depois de ligar ao chat. */
    fun conferirAgora() {
        naThread { conferir() }
    }

    /**
     * O aviso do servidor de que a lista da empresa mudou (o evento do chat), com a [versao] dela ("" sem lista). A
     * versão que a lista de agora já tem não pede nada; outra confere como o [conferirAgora].
     */
    fun avisoDoServidor(versao: String) {
        naThread {
            if (versao == (mutableLista.value?.versao ?: "")) {
                note("lista da empresa: aviso sem mudança")
            } else {
                conferir()
            }
        }
    }

    /** A volta ao app: confere se a última conferência foi há 15 minutos ou mais, ou se ainda não houve uma. */
    fun voltouAoApp() {
        naThread {
            val agora = clock.nowMillis()
            val antes = ultimaConferencia
            // A hora da parede pode voltar (o celular acertou o relógio): aí o tempo desde a última é desconhecido.
            if (antes == null || agora < antes || agora - antes >= VOLTA_AO_APP) conferir()
        }
    }

    /**
     * A ligação ao chat saiu: a lista sai da memória na hora, e do disco na thread do relógio, sem esperar o disco. Uma
     * conferência no meio não a traz de volta.
     */
    fun apagar() {
        val tinha = synchronized(trava) {
            geracao++
            val tinha = mutableLista.value != null
            // Os nomes e a hora saem antes da lista: quem vê a lista sair já não vê os dela.
            nomes = null
            mutableLidaEm.value = null
            mutableLista.value = null
            tinha
        }
        if (tinha) note("lista da empresa: apagada")
        naThread { arquivo.apagar() }
    }

    // Uma conferência: a lista de agora vai à memória, e o servidor diz se ela mudou.
    private fun conferir() {
        ultimaConferencia = clock.nowMillis()
        if (rodando) {
            proxima?.cancel()
            proxima = clock.schedule(HORA) { conferir() }
        }
        val desde = synchronized(trava) { geracao }
        val chave = ligacao.load()?.chave
        if (chave == null) {
            apagar()   // sem a ligação, a lista não vale
            return
        }
        // A lista de agora é a desta ligação: a da memória, se é de outra (gravada por cima desta sem o clear()), sai
        // antes do pedido, e a do arquivo com outra dona, a leitura apaga.
        val dona = donaDa(chave)
        val naMemoria = mutableLista.value
        val deOutraLigacao = naMemoria != null && donaDaMemoria != dona
        val atual = (if (deOutraLigacao) null else naMemoria) ?: arquivo.ler(dona)
        if (!mostrar(desde, dona, atual)) return
        if (deOutraLigacao) note("lista da empresa: apagada")
        val resposta = api.buscar(chave, atual?.versao)
        // A ligação pode ter saído, ou outra pode ter sido gravada por cima desta, enquanto o servidor respondia: a
        // resposta, qualquer que seja, é jogada fora, e a lista desta ligação sai.
        if (ligacao.load()?.chave != chave) {
            apagar()
            return
        }
        when (resposta) {
            is Resposta.Ok -> respondeu(resposta.valor, dona, desde)
            is Resposta.Recusa -> recusou(resposta, chave)
            Resposta.SemRede -> note("lista da empresa: sem resposta")
        }
    }

    // A resposta Ok do pedido desta ligação, que ainda é a gravada: o 304 (a lista sem mudança, com a hora da última
    // leitura, quando ela vem) ou a lista nova.
    private fun respondeu(conferida: ListaConferida, dona: String, desde: Int) {
        val nova = when (conferida) {
            is ListaConferida.SemMudanca -> {
                conferida.lidaEm?.let { mostrarHora(desde, it) }
                note("lista da empresa: sem mudança")
                return
            }
            is ListaConferida.Nova -> conferida.lista
        }
        if (nova.versao.isEmpty()) {
            if (!mostrar(desde, null, null)) return
            arquivo.apagar()
            note("lista da empresa: a empresa não tem lista")
            return
        }
        if (!mostrar(desde, dona, nova)) return
        note("lista da empresa: ${contatos(nova.contatos.size)}")
        try {
            arquivo.gravar(dona, nova)
        } catch (e: IOException) {
            // Sem espaço, por exemplo: a lista fica na memória, e o arquivo, como estava.
            note("lista da empresa: não foi gravada no celular")
        }
    }

    // O servidor recusou. O 401 "chave" é o celular tirado do chat: a lista sai, e a ligação também, se ela ainda é a
    // da chave recusada (como no ChatSessao). As outras recusas (o 404 de um chat sem a lista, um 5xx, o 429) deixam a
    // lista como está, e o pedido seguinte é o do horário de sempre.
    private fun recusou(recusa: Resposta.Recusa, chave: String) {
        if (recusa.status == 401 && recusa.erro == "chave") {
            apagar()
            if (ligacao.load()?.chave == chave) ligacao.clear()
        } else {
            note("lista da empresa: recusada (${recusa.status})")
        }
    }

    // Põe a [nova] lista (da [dona]) na memória, se nenhum [apagar] veio desde o começo da conferência ([desde]). True
    // se pôs.
    private fun mostrar(desde: Int, dona: String?, nova: ListaGuardada?): Boolean {
        synchronized(trava) {
            if (geracao != desde) return false
            // A mesma lista de novo (o 304, a conferência seguinte) fica com os mesmos nomes e a mesma hora. Os de uma
            // lista nova mudam antes dela (como no [apagar]): quem vê a lista mudar já vê os dela.
            if (nova !== mutableLista.value) {
                nomes = nova?.let { NomesDaEmpresa(it, normalizar) }
                mutableLidaEm.value = nova?.lidaEm
            }
            mutableLista.value = nova
            donaDaMemoria = if (nova == null) null else dona
        }
        return true
    }

    // Põe a hora de uma leitura mais nova da lista de agora (a do 304), sem trocar a lista, se nenhum [apagar] veio
    // desde o começo da conferência ([desde]).
    private fun mostrarHora(desde: Int, lida: Long) {
        synchronized(trava) {
            if (geracao == desde && mutableLista.value != null) mutableLidaEm.value = lida
        }
    }

    private fun contatos(n: Int): String = if (n == 1) "1 contato" else "$n contatos"

    private fun naThread(acao: () -> Unit) {
        clock.schedule(0, acao)
    }

    private companion object {
        const val HORA = 60 * 60_000L
        const val VOLTA_AO_APP = 15 * 60_000L
    }
}
