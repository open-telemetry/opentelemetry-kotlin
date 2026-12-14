package io.opentelemetry.kotlin.baggage

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.ContextKey
import io.opentelemetry.kotlin.error.reportApiUserCodeError

@OptIn(ExperimentalApi::class)
internal fun emptyBaggage(): Baggage = BaggageImpl.EMPTY

@OptIn(ExperimentalApi::class)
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

@OptIn(ExperimentalApi::class)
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

@OptIn(ExperimentalApi::class)
private val BAGGAGE_KEY: ContextKey<Baggage> = ContextKey.create("otel-kotlin-baggage")

@OptIn(ExperimentalApi::class)
internal fun baggageFromContext(context: Context): Baggage = context.get(BAGGAGE_KEY) ?: BaggageImpl.EMPTY

@OptIn(ExperimentalApi::class)
internal fun storeBaggageInContext(context: Context, baggage: Baggage): Context = context.set(BAGGAGE_KEY, baggage)

@OptIn(ExperimentalApi::class)
internal fun clearBaggageFromContext(context: Context): Context = context.set(BAGGAGE_KEY, null)
