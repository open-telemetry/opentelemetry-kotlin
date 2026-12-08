package io.opentelemetry.kotlin.config.envar

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.PropagatorBehavior
import io.opentelemetry.kotlin.behavior.PropagatorType
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Invalid
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Value
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Maps `OTEL_PROPAGATORS` onto behavior.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#general-sdk-configuration
 */
@OptIn(ExperimentalApi::class)
class PropagatorEnvVars(
    private val reader: ReportingEnvVarReader,
) {

    fun toBehavior(): PropagatorBehavior? = reader.readStringAndTransform(PROPAGATORS, ::parse)

    private fun parse(value: String): EnvVarReadResult<PropagatorBehavior> {
        val names = value.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()

        if (NONE in names) {
            val warning = if (names.size > 1) {
                EnvVarReadWarning(PROPAGATORS, "'$NONE' is combined with other values; using '$NONE'")
            } else {
                null
            }
            return Value(PropagatorBehavior.Composite(emptyList()), warning)
        }

        val known = names.mapNotNull(KNOWN_PROPAGATORS::get)
        val unknown = names.filterNot(KNOWN_PROPAGATORS::containsKey)
        val unknownWarning = if (unknown.isEmpty()) {
            null
        } else {
            EnvVarReadWarning(PROPAGATORS, "Unknown values ${unknown.joinToString { "'$it'" }}; ignoring")
        }
        return when {
            known.isNotEmpty() -> Value(PropagatorBehavior.Composite(known), unknownWarning)
            unknownWarning != null -> Invalid(unknownWarning)
            else -> Invalid(EnvVarReadWarning(PROPAGATORS, "No propagators listed in '$value'; ignoring"))
        }
    }

    internal companion object {
        const val PROPAGATORS = "OTEL_PROPAGATORS"
        const val TRACE_CONTEXT = "tracecontext"
        const val BAGGAGE = "baggage"
        const val B3 = "b3"
        const val B3_MULTI = "b3multi"
        const val NONE = "none"

        private val KNOWN_PROPAGATORS = mapOf(
            TRACE_CONTEXT to PropagatorType.TRACE_CONTEXT,
            BAGGAGE to PropagatorType.BAGGAGE,
            B3 to PropagatorType.B3,
            B3_MULTI to PropagatorType.B3_MULTI,
        )
    }
}
