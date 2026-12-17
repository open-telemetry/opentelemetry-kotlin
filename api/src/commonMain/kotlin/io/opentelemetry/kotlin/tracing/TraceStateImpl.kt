package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.AtomicBoolean
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.propagation.utils.W3CTraceStateValidator

internal class TraceStateImpl(
    private val data: LinkedHashMap<String, String>
) : TraceState {

    companion object {
        val EMPTY: TraceState = TraceStateImpl(linkedMapOf())

        private const val MAX_REPORTED_KEY_LENGTH = 64

        /**
         * Whether an invalid trace state entry has been reported in this process.
         */
        internal val invalidEntryReported = AtomicBoolean(false)

        /**
         * Reports the first entry passed to [api] that is dropped because its key or value is
         * invalid. Later drops are not reported, so repeated misuse can't flood the error handler.
         */
        internal fun reportInvalidEntry(api: String, key: String) {
            if (!invalidEntryReported.compareAndSet(expect = false, update = true)) {
                return
            }
            val shownKey = key.take(MAX_REPORTED_KEY_LENGTH)
            val invalidPart = if (W3CTraceStateValidator.isValidKey(key)) {
                "value for key '$shownKey' is not a valid W3C tracestate value"
            } else {
                "key '$shownKey' is not a valid W3C tracestate key"
            }
            reportError(
                SdkError.ApiMisuse(
                    api = api,
                    message = "Trace state entry dropped because its $invalidPart. " +
                        "Later invalid entries are not reported.",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
        }

        internal fun isValidEntry(key: String, value: String): Boolean =
            W3CTraceStateValidator.isValidKey(key) && W3CTraceStateValidator.isValidValue(value)
    }

    override fun get(key: String): String? = data[key]

    override fun asMap(): Map<String, String> = data.toMap()

    override fun put(key: String, value: String): TraceState {
        if (!W3CTraceStateValidator.canPut(data, key, value)) {
            if (!isValidEntry(key, value)) {
                reportInvalidEntry("TraceState.put", key)
            }
            return this
        }
        // Per W3C spec: modified keys MUST be moved to the beginning (left) of the list
        // New keys SHOULD be added to the beginning of the list
        val newData = linkedMapOf<String, String>()
        newData[key] = value
        data.forEach { (k, v) ->
            if (k != key) {
                newData[k] = v
            }
        }
        return TraceStateImpl(newData)
    }

    override fun remove(key: String): TraceState {
        if (!data.containsKey(key)) {
            return this
        }

        // Preserve order when removing key
        val newData = linkedMapOf<String, String>()
        data.forEach { (k, v) ->
            if (k != key) {
                newData[k] = v
            }
        }
        return TraceStateImpl(newData)
    }

    // W3C tracestate order is significant, so compare ordered entries rather than map equality
    override fun equals(other: Any?): Boolean {
        if (this === other) {
            return true
        }
        if (other !is TraceStateImpl) {
            return false
        }
        return data.entries.toList() == other.data.entries.toList()
    }

    override fun hashCode(): Int = data.entries.toList().hashCode()

    override fun toString(): String =
        data.entries.joinToString(separator = ",", prefix = "TraceStateImpl(", postfix = ")") {
            "${it.key}=${it.value}"
        }
}
