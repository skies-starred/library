package foo.starred.kontext.api.data.modified

import foo.starred.kbus.base.IReactiveProperty
import foo.starred.kontext.api.data.Observable

class CombinedObservable<A, B, R>(
    private val first: IReactiveProperty<A>,
    private val second: IReactiveProperty<B>,
    private val transform: (A, B) -> R
) : Observable<R>(transform(first.value, second.value)) {
    private val left: (A) -> Unit = { value = transform(it, second.value) }
    private val right: (B) -> Unit = { value = transform(first.value, it) }

    override var value: R
        get() = if (listeners != null) super.value else transform(first.value, second.value)
        set(next) {
            super.value = next
        }

    override fun toggle(active: Boolean) {
        if (!active) {
            first.unobserve(left)
            second.unobserve(right)
            return
        }

        first.observe(left)
        second.observe(right)
        sync(transform(first.value, second.value))
    }
}
