package br.com.starsonic.phone.chat

import br.com.starsonic.phone.chat.Resposta.Ok
import br.com.starsonic.phone.chat.Resposta.Recusa
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.data.AccountStore
import br.com.starsonic.phone.data.NOME_MAX
import br.com.starsonic.phone.data.mesmaContaSip
import br.com.starsonic.phone.data.nomeDaContaValido
import br.com.starsonic.phone.login.LoginViewModel

/** O nome da conta como o chat o vê: o nome sem as pontas, ou o ramal; até 80 pontos de código. */
fun nomeNoChat(account: Account): String {
    val nome = account.nome.trim().ifEmpty { account.ramal }
    if (nome.codePointCount(0, nome.length) <= NOME_MAX) return nome
    return nome.substring(0, nome.offsetByCodePoints(0, NOME_MAX))
}

/**
 * O nome do aparelho no chat: o [nomeDoSistema] (`Settings.Global.DEVICE_NAME`) ou, sem ele, "[fabricante] [modelo]",
 * sem caracteres de controle, sem as pontas e com até 64 pontos de código. Se nada sobra, "Celular".
 */
fun nomeDoAparelho(nomeDoSistema: String?, fabricante: String, modelo: String): String {
    fun limpo(texto: String) = texto.filterNot { Character.isISOControl(it) }.trim()
    val nome = limpo(nomeDoSistema.orEmpty()).ifEmpty { limpo("$fabricante $modelo") }
    if (nome.isEmpty()) return "Celular"
    return if (nome.codePointCount(0, nome.length) <= NOME_DO_APARELHO_MAX) nome
    else nome.substring(0, nome.offsetByCodePoints(0, NOME_DO_APARELHO_MAX)).trim()
}

private const val NOME_DO_APARELHO_MAX = 64

/** O resultado de [ChatLinker.ligar]. */
sealed interface ResultadoDaLigacao {
    data class Ligado(val empresa: String) : ResultadoDaLigacao

    /** [mensagem] é um dos textos do [ChatLinker], para a tela. */
    data class Erro(val mensagem: String) : ResultadoDaLigacao
}

/** O resultado de [ChatLinker.entrarSePreciso]. */
enum class Entrada {
    /** O aparelho já entrou como a conta de agora. */
    JaEstava,

    /** Entrou agora. */
    Entrou,

    /** Sem conta ou sem ligação: nada a fazer. */
    SemLigacao,

    /** O servidor não reconhece mais a chave: a ligação foi esquecida. */
    Tirado,

    /** Não deu (rede, servidor, resposta ilegível): a próxima consulta tenta de novo. */
    SemRede,
}

/**
 * Liga o celular ao chat da empresa e o faz entrar nele como a conta do celular. Tudo fora da thread principal.
 * [ligar], [entrarSePreciso] e [entrarDeNovo] andam sob uma trava só: duas entradas no chat nunca se sobrepõem. A
 * chave e o código não vão a log, a mensagem ou tela, e o texto de erro do servidor só é comparado com os códigos
 * conhecidos.
 */
class ChatLinker(
    private val api: ChatApi,
    private val store: ChatStore,
    private val accounts: AccountStore,
    private val aparelho: () -> String,
) {
    private val lock = Any()

    /**
     * Liga o aparelho com o [codigo] da empresa (como foi digitado, sem as pontas) e entra no chat. Uma conta sem nome
     * precisa do [nomeQueFaltava], que vai para a conta gravada.
     */
    fun ligar(codigo: String, nomeQueFaltava: String?): ResultadoDaLigacao = synchronized(lock) {
        var conta = accounts.load() ?: return@synchronized ResultadoDaLigacao.Erro(NAO_LIGOU)
        if (conta.nome.trim().isEmpty()) {
            val nome = nomeQueFaltava.orEmpty().trim()
            if (nome.isEmpty()) return@synchronized ResultadoDaLigacao.Erro(FALTA_O_NOME)
            if (!nomeDaContaValido(nome)) return@synchronized ResultadoDaLigacao.Erro(LoginViewModel.NOME_LONGO)
            // O nome vai para a conta antes de ligar: nada acontece entre ler a conta e gravá-la.
            conta = conta.copy(nome = nome)
            try {
                accounts.save(conta)
            } catch (e: Exception) {
                return@synchronized ResultadoDaLigacao.Erro(NAO_LIGOU)
            }
        }
        val ligacao = when (val resposta = api.ligar(codigo.trim(), aparelho())) {
            is Ok -> resposta.valor
            is Recusa -> return@synchronized ResultadoDaLigacao.Erro(
                when {
                    resposta.status == 404 && resposta.erro == "codigo" -> CODIGO_ERRADO
                    resposta.status == 429 && resposta.erro == "tentativas" -> TENTATIVAS
                    else -> NAO_LIGOU
                },
            )
            Resposta.SemRede -> return@synchronized ResultadoDaLigacao.Erro(SEM_REDE)
        }
        val ligado = ChatLink(ligacao.chave, ligacao.empresa, null)
        try {
            store.save(ligado)
        } catch (e: Exception) {
            store.clear()
            return@synchronized ResultadoDaLigacao.Erro(NAO_LIGOU)
        }
        // A conta pode ter mudado (ou saído) enquanto o servidor respondia: o aparelho continua ligado, e quem
        // entra no chat é a conta de agora. Se é outra conta do SIP, o entrarSePreciso da próxima consulta entra.
        val agora = accounts.load()
        if (agora != null && mesmaContaSip(agora, conta) &&
            // Uma falha ao entrar não desfaz a ligação: o entrarSePreciso tenta de novo. Só a chave recusada a desfaz.
            entrar(ligado, agora) == Entrada.Tirado
        ) {
            return@synchronized ResultadoDaLigacao.Erro(NAO_LIGOU)
        }
        ResultadoDaLigacao.Ligado(ligacao.empresa)
    }

    /** Entra no chat como a conta de agora, se o aparelho ainda não entrou como ela. */
    fun entrarSePreciso(): Entrada = synchronized(lock) {
        val conta = accounts.load() ?: return@synchronized Entrada.SemLigacao
        val ligacao = store.load() ?: return@synchronized Entrada.SemLigacao
        entrar(ligacao, conta)
    }

    /**
     * O aparelho já entrou no chat como o ramal da conta de agora (o ramal de [ChatLink.entrouComo] é o dela). Sem
     * conta, ou sem entrada, não. Só lê, sem a trava: não espera uma entrada que está na rede. Lê o cofre da conta:
     * fora da thread principal.
     */
    fun entrouComoORamalDaConta(): Boolean {
        val ramal = accounts.load()?.ramal ?: return false
        return store.entrouComo()?.substringBefore('\n') == ramal
    }

    /**
     * Entra de novo como a conta gravada, mesmo que a ligação diga que já entrou como ela: o servidor esqueceu quem
     * está neste aparelho (409 "pessoa"). A ligação gravada só muda como no [entrarSePreciso]: com a entrada que deu
     * certo, ou com a chave recusada.
     */
    fun entrarDeNovo(): Entrada = synchronized(lock) {
        val conta = accounts.load() ?: return@synchronized Entrada.SemLigacao
        val ligacao = store.load() ?: return@synchronized Entrada.SemLigacao
        entrar(ligacao, conta, mesmoJaTendoEntrado = true)
    }

    // Com a trava: entra como a conta, se a ligação não diz que já entrou com a pessoa (ou [mesmoJaTendoEntrado]). Só
    // a chave recusada (401 "chave") muda o que está gravado (apaga a ligação); qualquer outra falha deixa tudo como
    // estava. A entrada que deu certo como outro ramal tira a marca da explicação da localização: o celular passou
    // para outra pessoa, e ela a vê de novo (E35). O mesmo ramal (o nome mudou, ou o servidor esqueceu a pessoa) a
    // deixa.
    private fun entrar(ligacao: ChatLink, conta: Account, mesmoJaTendoEntrado: Boolean = false): Entrada {
        val nome = nomeNoChat(conta)
        val como = "${conta.ramal}\n$nome"
        // Uma ligação da 0.2.1 sabe com quem entrou, mas não o id da pessoa: entra de novo, para guardá-lo.
        if (!mesmoJaTendoEntrado && ligacao.entrouComo == como && ligacao.pessoa != null) return Entrada.JaEstava
        return when (val resposta = api.entrar(ligacao.chave, conta.ramal, nome)) {
            is Ok -> try {
                // A marca sai antes de gravar a entrada: nunca fica a marca de outra pessoa com a entrada desta.
                if (ligacao.entrouComo?.substringBefore('\n') != conta.ramal) store.desmarcarExplicacaoVista()
                store.save(ligacao.copy(entrouComo = como, pessoa = resposta.valor))
                Entrada.Entrou
            } catch (e: Exception) {
                Entrada.SemRede
            }
            is Recusa -> if (resposta.status == 401 && resposta.erro == "chave") {
                store.clear()
                Entrada.Tirado
            } else {
                Entrada.SemRede
            }
            Resposta.SemRede -> Entrada.SemRede
        }
    }

    companion object {
        const val CODIGO_ERRADO = "Esse código não existe. Confira o código que a Starsonic passou."
        const val TENTATIVAS = "Muitas tentativas erradas. Espere uma hora e tente de novo."
        const val SEM_REDE = "Sem internet. Confira a conexão e tente de novo."
        const val FALTA_O_NOME = "Escreva o nome da conta."
        const val NAO_LIGOU = "Não deu para ligar ao chat. Tente de novo."
    }
}
