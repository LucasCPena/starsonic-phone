package br.com.starsonic.phone.core

/**
 * O relógio falso dos testes da localização e do chat: só anda com [advance], e cada aviso roda na hora dele, na ordem
 * (os marcados no caminho também).
 */
internal class FakeClock(private var now: Long) : Clock {
    private class Task(var at: Long, val order: Long, val action: () -> Unit)

    private val tasks = mutableListOf<Task>()
    private var count = 0L

    override fun nowMillis() = now

    override fun schedule(delayMillis: Long, action: () -> Unit): Scheduled {
        val task = Task(now + delayMillis, count++, action)
        tasks += task
        return Scheduled { tasks.remove(task) }
    }

    /**
     * O celular dorme [millis] ms: a hora da parede anda, e cada aviso marcado atrasa o mesmo tanto (o DeviceClock só
     * conta o tempo acordado).
     */
    fun dormir(millis: Long) {
        now += millis
        for (task in tasks) task.at += millis
    }

    /** O tempo de um trabalho no meio de um aviso (o Keystore, por exemplo): a hora anda, e nenhum aviso roda. */
    fun passar(millis: Long) {
        now += millis
    }

    /**
     * A hora da parede volta [millis] ms (o celular acertou o relógio): os avisos marcados continuam a vir no mesmo
     * tempo (o DeviceClock conta o tempo, e não a hora da parede).
     */
    fun voltar(millis: Long) {
        now -= millis
        for (task in tasks) task.at -= millis
    }

    fun advance(millis: Long = 0) {
        val until = now + millis
        while (true) {
            val due = tasks.filter { it.at <= until }.minWithOrNull(compareBy<Task>({ it.at }, { it.order })) ?: break
            tasks.remove(due)
            now = maxOf(now, due.at)
            due.action()
        }
        now = until
    }
}
