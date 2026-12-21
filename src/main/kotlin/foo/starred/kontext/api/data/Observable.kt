@file:Suppress("Unused")

package foo.starred.kontext.api.data

import foo.starred.kbus.base.IReactiveProperty
import foo.starred.kontext.api.data.modified.CombinedObservable
import foo.starred.kontext.api.data.modified.MappedObservable
import kotlinx.atomicfu.atomic
import java.util.concurrent.ConcurrentHashMap

open class Observable<T>(initial: T) : IReactiveProperty<T> {
    private val state = atomic(initial)
    private val immutable = atomic(false)

    @Volatile
    var listeners: MutableSet<(T) -> Unit>? = null
        private set

    override var value: T
        get() = state.value
        set(value) {
            if (immutable.value) throw UnsupportedOperationException("Reactive value is set as immutable.")

            val old = state.getAndSet(value)
            if (old == value) return

            listeners?.forEach { it(value) }
        }

    override fun observe(callback: (T) -> Unit): Observable<T> {
        if (immutable.value) return this

        val activate = synchronized(this) {
            val set = listeners ?: ConcurrentHashMap.newKeySet<(T) -> Unit>().also { listeners = it }
            val empty = set.isEmpty()

            set.add(callback) && empty
        }

        if (activate) {
            toggle(true)
        }

        return this
    }

    override fun unobserve(callback: (T) -> Unit): Observable<T> {
        if (immutable.value) return this

        val deactivate = synchronized(this) {
            val set = listeners ?: return this
            if (!set.remove(callback)) return this

            val empty = set.isEmpty()
            if (empty) listeners = null

            empty
        }

        if (deactivate) {
            toggle(false)
        }

        return this
    }

    fun immutable(): Observable<T> {
        immutable.value = true

        val deactivate = synchronized(this) {
            val last = listeners != null
            listeners = null

            last
        }

        if (deactivate) {
            toggle(false)
        }

        return this
    }

    fun <R> map(transform: (T) -> R): Observable<R> {
        return MappedObservable(this, transform)
    }

    fun <O, R> combine(other: Observable<O>, transform: (T, O) -> R): Observable<R> {
        return CombinedObservable(this, other, transform)
    }

    protected fun sync(next: T) {
        state.value = next
    }

    protected open fun toggle(active: Boolean) {
    }

    companion object {
        infix fun Observable<Boolean>.and(other: IReactiveProperty<Boolean>): Observable<Boolean> {
            return CombinedObservable(this, other) { left, right -> left && right }
        }

        infix fun Observable<Boolean>.or(other: IReactiveProperty<Boolean>): Observable<Boolean> {
            return CombinedObservable(this, other) { left, right -> left || right }
        }
    }
}
