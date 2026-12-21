package foo.starred.kontext.api.data.modified

import foo.starred.kbus.base.IReactiveProperty
import foo.starred.kontext.api.data.Observable

class MappedObservable<S, T>(
    private val source: IReactiveProperty<S>,
    private val transform: (S) -> T
) : Observable<T>(transform(source.value)), (S) -> Unit {
    override var value: T
        get() = if (listeners != null) super.value else transform(source.value)
        set(next) {
            super.value = next
        }

    override fun invoke(next: S) {
        value = transform(next)
    }

    override fun toggle(active: Boolean) {
        if (!active) {
            source.unobserve(this)
            return
        }

        source.observe(this)
        sync(transform(source.value))
    }
}
