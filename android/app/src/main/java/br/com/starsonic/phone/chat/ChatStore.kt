package br.com.starsonic.phone.chat

import android.content.Context
import android.content.SharedPreferences
import br.com.starsonic.phone.data.PasswordCipher
import br.com.starsonic.phone.data.PasswordSeal
import java.io.IOException

/**
 * A ligação do celular ao chat da empresa: a [chave] (que só vem na hora de ligar), o nome da [empresa] e, em
 * [entrouComo], a pessoa com quem o aparelho já entrou no chat ("<ramal>\n<nome>"), ou null se ainda não entrou, e em
 * [pessoa], o id dessa pessoa no servidor (null se a entrada é da 0.2.1, que não o guardava). O código da empresa
 * nunca é guardado.
 */
data class ChatLink(val chave: String, val empresa: String, val entrouComo: String?, val pessoa: Long? = null) {
    /** Sem a chave (o texto pode ir parar num log). */
    override fun toString(): String = "ChatLink(empresa=$empresa)"
}

/** Onde a ligação ao chat fica gravada. Uma por celular. */
interface ChatStore {
    /** A ligação gravada, ou null (sem ligação, ou a chave não pôde ser decifrada). */
    fun load(): ChatLink?

    /**
     * Grava a ligação (Keystore e disco: nunca na thread principal). Lança exceção se o Keystore ou o disco falham, e
     * aí a ligação anterior continua sendo a gravada.
     */
    fun save(link: ChatLink)

    /**
     * A explicação da localização já foi vista (a pessoa tocou em Continuar) pela pessoa com quem o celular entrou no
     * chat. Lê o disco: fora da thread principal.
     */
    fun explicacaoVista(): Boolean

    /** Marca a explicação como vista. Grava no disco: fora da thread principal. */
    fun marcarExplicacaoVista()

    /**
     * Tira a marca da explicação (o celular entrou no chat como outro ramal: a pessoa nova a vê de novo). A ligação
     * fica. Grava no disco: fora da thread principal.
     */
    fun desmarcarExplicacaoVista()

    /**
     * Com quem o celular entrou no chat ("<ramal>\n<nome>"), ou null. Lê só essa chave, sem a cifra (a marca da
     * explicação precisa dela sem esperar o Keystore). Lê o disco: fora da thread principal.
     */
    fun entrouComo(): String? = load()?.entrouComo

    /** Apaga a ligação, a chave e a marca da explicação. Não espera o disco. */
    fun clear()
}

/**
 * A ligação no armazenamento privado do app (SharedPreferences "chat"), com a chave cifrada (alias starsonic-chat).
 * Segue o mesmo desenho do [br.com.starsonic.phone.data.PreferencesAccountStore].
 */
class PreferencesChatStore(
    private val preferences: SharedPreferences,
    private val cipher: PasswordSeal = PasswordCipher(alias = "starsonic-chat"),
) : ChatStore {
    /** A ligação no arquivo "chat" do app. */
    constructor(context: Context, cipher: PasswordSeal = PasswordCipher(alias = "starsonic-chat")) :
        this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE), cipher)

    override fun load(): ChatLink? {
        val sealed = preferences.getString(KEY_CHAVE, null) ?: return null
        val empresa = preferences.getString(KEY_EMPRESA, null) ?: return null
        val chave = cipher.decrypt(sealed) ?: return null
        // O id vai como texto (o SharedPreferences falso dos testes não guarda Long, e o desfazer do save o lê igual).
        val pessoa = preferences.getString(KEY_PESSOA, null)?.toLongOrNull()
        return ChatLink(chave, empresa, preferences.getString(KEY_ENTROU, null), pessoa)
    }

    override fun save(link: ChatLink) {
        val sealed = cipher.encrypt(link.chave)   // antes de mexer no arquivo: o Keystore pode falhar
        val before = KEYS.associateWith { preferences.getString(it, null) }
        val editor = preferences.edit()
            .putString(KEY_CHAVE, sealed)
            .putString(KEY_EMPRESA, link.empresa)
        if (link.entrouComo == null) editor.remove(KEY_ENTROU) else editor.putString(KEY_ENTROU, link.entrouComo)
        if (link.pessoa == null) editor.remove(KEY_PESSOA) else editor.putString(KEY_PESSOA, link.pessoa.toString())
        if (!editor.commit()) {
            // O commit() muda a memória antes do disco: devolve o que havia antes.
            val back = preferences.edit()
            for ((key, value) in before) if (value == null) back.remove(key) else back.putString(key, value)
            back.apply()
            throw IOException("a ligação ao chat não foi gravada no disco")
        }
    }

    override fun entrouComo(): String? = preferences.getString(KEY_ENTROU, null)

    override fun explicacaoVista(): Boolean = preferences.getBoolean(KEY_EXPLICACAO, false)

    override fun marcarExplicacaoVista() {
        preferences.edit().putBoolean(KEY_EXPLICACAO, true).commit()
    }

    override fun desmarcarExplicacaoVista() {
        preferences.edit().remove(KEY_EXPLICACAO).commit()
    }

    override fun clear() {
        preferences.edit().clear().apply()
    }

    internal companion object {
        const val FILE = "chat"
        private const val KEY_CHAVE = "chave-cifrada"
        private const val KEY_EMPRESA = "empresa"
        private const val KEY_ENTROU = "entrou-como"
        private const val KEY_PESSOA = "pessoa"
        private const val KEY_EXPLICACAO = "explicacao-vista"
        private val KEYS = listOf(KEY_CHAVE, KEY_EMPRESA, KEY_ENTROU, KEY_PESSOA)
    }
}
