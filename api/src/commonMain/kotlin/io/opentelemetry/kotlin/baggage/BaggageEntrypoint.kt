package io.opentelemetry.kotlin.baggage

import io.opentelemetry.kotlin.error.reportApiUserCodeError

internal fun emptyBaggage(): Baggage = BaggageImpl.EMPTY

internal fun createBaggageImpl(action: (BaggageCreationAction.() -> Unit)?): Baggage {
    if (action == null) {
        return BaggageImpl.EMPTY
    }
    val builder = BaggageCreationActionImpl()
    try {
        builder.action()
    } catch (e: Throwable) {
        reportApiUserCodeError(e, "Baggage.create action threw")
        return BaggageImpl.EMPTY
    }
    return builder.build()
}

private class BaggageCreationActionImpl : BaggageCreationAction {

    private var baggage: Baggage = BaggageImpl.EMPTY

    override fun put(name: String, value: String, metadata: String) {
        baggage = baggage.put(name, value, metadata)
    }

    override fun remove(name: String) {
        baggage = baggage.remove(name)
    }

    fun build(): Baggage = baggage
}
