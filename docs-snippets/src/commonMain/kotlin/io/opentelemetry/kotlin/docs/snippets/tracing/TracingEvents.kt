package io.opentelemetry.kotlin.docs.snippets.tracing

import io.opentelemetry.kotlin.logging.Logger

// region tracing-events
fun onPaymentStep(logger: Logger, step: String) {
    logger.emit(eventName = "payment.step") {
        setStringAttribute("payment.step.name", step)
    }
}
// end-region
