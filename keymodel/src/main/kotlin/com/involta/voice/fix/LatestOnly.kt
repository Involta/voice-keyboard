package com.involta.voice.fix

/**
 * Один запрос за раз, только последний: новый запрос заменяет ждущий и отменяет идущий (его
 * [Job.cancelled] становится true, итог не отдаётся). Одинаковый вход не считается дважды и
 * не отменяет уже идущий или ждущий запрос с тем же входом.
 * Потокобезопасно; считает тот поток, что вызывает [runNext].
 */
class LatestOnly<T : Any, R : Any>(private val compute: (T, Job) -> R?) {
    inner class Job internal constructor(val id: Int, val input: T) {
        /** Запрос устарел: можно бросить работу. */
        val cancelled: Boolean get() = synchronized(lock) { id != latest }
    }

    private val lock = Any()
    private var latest = 0
    private var waiting: Job? = null
    private var running: Job? = null
    /** Последний посчитанный вход и итог. */
    private var done: Pair<T, R>? = null

    /** Новый запрос: true — его нужно посчитать (вызвать [runNext]), false — итог уже есть. */
    fun submit(input: T): Boolean = synchronized(lock) {
        // Тот же вход уже ждёт или считается — пусть доделает.
        val same = waiting?.takeIf { it.input == input } ?: running?.takeIf { it.input == input && it.id == latest }
        if (same != null) return true
        latest++
        if (done?.first == input) { waiting = null; return false }
        waiting = Job(latest, input)
        true
    }

    /** Отменить ждущий и идущий запросы. */
    fun cancel() = synchronized(lock) { latest++; waiting = null }

    /** Посчитать ждущий запрос; итог — если он всё ещё последний. */
    fun runNext(): Pair<T, R>? {
        val job = synchronized(lock) { waiting.also { waiting = null; running = it } } ?: return null
        val r = try { compute(job.input, job) } finally { synchronized(lock) { if (running === job) running = null } } ?: return null
        synchronized(lock) {
            if (job.id != latest) return null
            done = job.input to r
        }
        return job.input to r
    }

    /** Итог для [input], если он уже посчитан. */
    fun resultFor(input: T): R? = synchronized(lock) { done?.takeIf { it.first == input }?.second }

    /** Запрос [id] всё ещё последний. */
    fun isLatest(job: Job): Boolean = synchronized(lock) { job.id == latest }
}
