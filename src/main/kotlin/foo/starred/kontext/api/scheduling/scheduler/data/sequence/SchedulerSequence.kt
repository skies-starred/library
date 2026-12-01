package foo.starred.kontext.api.scheduling.scheduler.data.sequence

import foo.starred.kontext.Kontext
import foo.starred.kontext.api.scheduling.scheduler.data.tasks.base.SchedulerTask
import foo.starred.kontext.api.scheduling.scheduler.impl.AbstractScheduler
import java.util.concurrent.CancellationException
import kotlin.coroutines.*
import kotlin.time.Duration

@RestrictsSuspension
class SchedulerSequence internal constructor(
    private val scheduler: AbstractScheduler,
    private val action: suspend SchedulerSequence.() -> Unit
) : SchedulerTask {
    private val lock = Any()
    private var pending: SchedulerTask? = null
    private var continuation: Continuation<Unit>? = null

    @Volatile
    var started = false
        private set

    @Volatile
    var cancelled = false
        private set

    @Volatile
    var completed = false
        private set

    val active: Boolean
        get() = started && !cancelled && !completed

    override fun cancel() {
        val suspended = synchronized(lock) {
            if (cancelled) return
            if (completed) return

            cancelled = true
            pending?.cancel()
            pending = null

            release()
        }

        suspended?.resumeWithException(CancellationException())
    }

    fun start() {
        synchronized(lock) {
            if (cancelled) return
            if (completed) return
            if (started) return

            started = true
        }

        action.startCoroutine(this, Continuation(EmptyCoroutineContext) { result ->
            synchronized(lock) {
                completed = true
                pending = null
                continuation = null
            }

            val exception = result.exceptionOrNull() ?: return@Continuation
            if (exception is CancellationException) return@Continuation

            Kontext.LOGGER.warn("Scheduler sequence failed", exception)
        })
    }

    suspend fun client(delay: Int, start: Boolean = false) {
        require(delay >= 0)
        park { scheduler.client(delay.coerceAtLeast(1), start, it) }
    }

    suspend fun server(delay: Int) {
        require(delay >= 0)
        park { scheduler.server(delay.coerceAtLeast(1), it) }
    }

    suspend fun timer(delay: Duration) {
        require(!delay.isNegative())
        park { scheduler.timer(delay, it) }
    }

    suspend fun await(start: Boolean = false, condition: () -> Boolean) {
        while (!condition()) {
            client(1, start)
        }
    }

    suspend fun await(timeout: Int, start: Boolean = false, condition: () -> Boolean): Boolean {
        require(timeout >= 0)

        repeat(timeout) {
            if (condition()) return true
            client(1, start)
        }

        return condition()
    }

    private suspend fun park(schedule: (() -> Unit) -> SchedulerTask) {
        suspendCoroutine { suspended ->
            synchronized(lock) {
                if (!active) {
                    suspended.resumeWithException(CancellationException())
                    return@suspendCoroutine
                }

                continuation = suspended
                pending = schedule {
                    synchronized(lock) {
                        if (!active) return@schedule

                        pending = null
                        release()
                    }?.resume(Unit)
                }
            }
        }

        if (cancelled) {
            throw CancellationException()
        }
    }

    private fun release(): Continuation<Unit>? {
        val suspended = continuation
        continuation = null
        return suspended
    }
}
