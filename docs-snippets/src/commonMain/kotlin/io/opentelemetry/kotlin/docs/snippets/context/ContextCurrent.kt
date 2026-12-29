package io.opentelemetry.kotlin.docs.snippets.context

import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.ContextKey
import io.opentelemetry.kotlin.context.runWithContext

// region context-current
private val ORDER_ID: ContextKey<String> = ContextKey.create("order.id")

fun handleOrder(orderId: String) {
    val ctx = Context.current().set(ORDER_ID, orderId)

    ctx.runWithContext {
        chargeCard() // no extra parameter needed
    }
    // The previous context is current again here.
}

private fun chargeCard() {
    val orderId = Context.current().get(ORDER_ID)
    println("charging card for order $orderId")
}
// end-region
