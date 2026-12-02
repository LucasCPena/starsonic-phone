package br.com.starsonic.phone.data

import android.content.Context
import android.content.SharedPreferences
import br.com.starsonic.phone.engine.Transport
import java.io.IOException

/**
 * A conta do celular: o endereço do servidor e o ramal já normalizados pelo núcleo, o protocolo e a senha
 * (que só fica gravada cifrada; ver [PreferencesAccountStore]) e o nome da conta, que a empresa vê no chat e no mapa
 * (vazio: a conta não tem nome, e entra com o ramal).
 */
data class Account(
    val address: String,
    val transport: Transport,
    val ramal: String,
    val senha: String,
    val nome: String = "",
) {
    /** Sem a senha (o texto pode ir parar num log). */
    override fun toString(): String = "Account(address=$address, transport=$transport, ramal=$ramal)"
}

/**
 * Se [a] e [b] são a mesma conta para o SIP: endereço, transporte, ramal e senha. O nome não conta, porque o motor não
 * o recebe: a conta que a tela Entrar põe no motor não tem nome, e a gravada tem. Para saber se a conta mudou (e
 * precisa ser gravada), compare as contas com `==`.
 */
fun mesmaContaSip(a: Account?, b: Account?): Boolean =
    a === b || (a != null && b != null && a.address == b.address && a.transport == b.transport &&
        a.ramal == b.ramal && a.senha == b.senha)

/** O tamanho máximo do nome da conta, em pontos de código. */
internal const val NOME_MAX = 80

/**
 * Se o [nome] (já sem as pontas) serve de nome da conta: até [NOME_MAX] pontos de código e sem caracteres de controle.
 * Vazio passa (conta sem nome); quem exige o nome confere isso antes. A tela Entrar e a ligação ao chat usam esta
 * regra.
 */
internal fun nomeDaContaValido(nome: String): Boolean =
    nome.codePointCount(0, nome.length) <= NOME_MAX && nome.none { Character.isISOControl(it) }

/** Onde a conta fica gravada. Uma conta por celular. */
interface AccountStore {
    /** A conta gravada, ou null (sem conta, ou a senha não pôde ser decifrada). */
    fun load(): Account?

    /**
     * Grava a conta (Keystore e disco: nunca na thread principal). Lança exceção se o Keystore ou o disco falham, e aí
     * a conta anterior continua sendo a gravada (quem lê depois acha ela, ou nenhuma).
     */
    fun save(account: Account)

    /** Apaga a conta e a senha: quem lê depois já não acha a conta. Não espera o disco. */
    fun clear()
}

/**
 * A conta no armazenamento privado do app (SharedPreferences "conta"), com a senha cifrada pelo
 * [PasswordCipher]. Desinstalar o app apaga tudo; o manifesto deixa os dados do app fora do backup na nuvem e da
 * transferência para outro celular.
 */
class PreferencesAccountStore(
    private val preferences: SharedPreferences,
    private val cipher: PasswordSeal = PasswordCipher(),
) : AccountStore {
    /** A conta no arquivo "conta" do app. */
    constructor(context: Context, cipher: PasswordSeal = PasswordCipher()) :
        this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE), cipher)

    override fun load(): Account? {
        val address = preferences.getString(KEY_ADDRESS, null) ?: return null
        val ramal = preferences.getString(KEY_RAMAL, null) ?: return null
        val transport = if (preferences.getString(KEY_TRANSPORT, null) == TCP) Transport.TCP else Transport.UDP
        val sealed = preferences.getString(KEY_SENHA, null) ?: return null
        val senha = cipher.decrypt(sealed) ?: return null
        // Uma conta gravada antes de existir o nome não tem a chave: volta sem nome.
        return Account(address, transport, ramal, senha, preferences.getString(KEY_NOME, null).orEmpty())
    }

    override fun save(account: Account) {
        val sealed = cipher.encrypt(account.senha)   // antes de mexer no arquivo: o Keystore pode falhar
        val before = KEYS.associateWith { preferences.getString(it, null) }
        val written = preferences.edit()
            .putString(KEY_ADDRESS, account.address)
            .putString(KEY_TRANSPORT, if (account.transport == Transport.TCP) TCP else UDP)
            .putString(KEY_RAMAL, account.ramal)
            .putString(KEY_SENHA, sealed)
            .putString(KEY_NOME, account.nome)
            .commit()   // no disco antes de a tela Entrar acabar
        if (!written) {
            // O commit() muda a memória antes de gravar o disco, e a falha do disco não a desfaz: sem isto, quem lê
            // depois (o serviço, a activity recriada) acharia a conta que não foi gravada.
            putBack(before)
            throw IOException("a conta não foi gravada no disco")
        }
    }

    // Na memória na hora e no disco logo depois (apply): serve na thread principal (Sair), e uma gravação que vem
    // depois (o próximo Entrar) vai ao disco depois desta.
    override fun clear() {
        preferences.edit().clear().apply()
    }

    // Devolve à memória os valores de antes de um save que falhou (e manda gravá-los, sem esperar o disco).
    private fun putBack(values: Map<String, String?>) {
        val editor = preferences.edit()
        for ((key, value) in values) {
            if (value == null) editor.remove(key) else editor.putString(key, value)
        }
        editor.apply()
    }

    internal companion object {
        /**
         * O arquivo da conta, que o Sair apaga. As configurações de ligação ficam em outro
         * ([PreferencesCallSettingsStore.FILE]).
         */
        const val FILE = "conta"
        private const val KEY_ADDRESS = "servidor"
        private const val KEY_TRANSPORT = "protocolo"
        private const val KEY_RAMAL = "ramal"
        private const val KEY_SENHA = "senha-cifrada"
        private const val KEY_NOME = "nome"
        private const val UDP = "udp"
        private const val TCP = "tcp"
        private val KEYS = listOf(KEY_ADDRESS, KEY_TRANSPORT, KEY_RAMAL, KEY_SENHA, KEY_NOME)
    }
}
