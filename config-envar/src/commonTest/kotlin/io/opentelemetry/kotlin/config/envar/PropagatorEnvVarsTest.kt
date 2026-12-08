package io.opentelemetry.kotlin.config.envar

import io.opentelemetry.kotlin.behavior.PropagatorBehavior
import io.opentelemetry.kotlin.behavior.PropagatorType
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.reportingEnvVarReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class PropagatorEnvVarsTest {

    @Test
    fun `should leave unset env var unset`() {
        assertNull(read(null).behavior)
    }

    @Test
    fun `should leave blank env var unset`() {
        assertNull(read("  ").behavior)
    }

    @Test
    fun `should map every known propagator in order`() {
        val result = read("b3multi,tracecontext,b3,baggage")
        assertEquals(
            composite(
                PropagatorType.B3_MULTI,
                PropagatorType.TRACE_CONTEXT,
                PropagatorType.B3,
                PropagatorType.BAGGAGE,
            ),
            result.behavior,
        )
        assertEquals(emptyList(), result.warnings)
    }

    @Test
    fun `should trim whitespace and ignore case`() {
        val result = read(" TraceContext , BAGGAGE ")
        assertEquals(composite(PropagatorType.TRACE_CONTEXT, PropagatorType.BAGGAGE), result.behavior)
        assertEquals(emptyList(), result.warnings)
    }

    @Test
    fun `should drop duplicates keeping first position`() {
        val result = read("baggage,tracecontext,baggage,TRACECONTEXT")
        assertEquals(composite(PropagatorType.BAGGAGE, PropagatorType.TRACE_CONTEXT), result.behavior)
        assertEquals(emptyList(), result.warnings)
    }

    @Test
    fun `should skip empty entries`() {
        val result = read("tracecontext,,baggage,")
        assertEquals(composite(PropagatorType.TRACE_CONTEXT, PropagatorType.BAGGAGE), result.behavior)
        assertEquals(emptyList(), result.warnings)
    }

    @Test
    fun `should map none to an empty composite`() {
        val result = read("none")
        assertEquals(composite(), result.behavior)
        assertEquals(emptyList(), result.warnings)
    }

    @Test
    fun `should prefer none over other values and warn`() {
        val result = read("tracecontext,none")
        assertEquals(composite(), result.behavior)
        assertEquals(
            listOf(
                EnvVarReadWarning(
                    PropagatorEnvVars.PROPAGATORS,
                    "'none' is combined with other values; using 'none'",
                ),
            ),
            result.warnings,
        )
    }

    @Test
    fun `should skip unknown values and warn`() {
        val result = read("xray,tracecontext,ottrace")
        assertEquals(composite(PropagatorType.TRACE_CONTEXT), result.behavior)
        assertEquals(
            listOf(EnvVarReadWarning(PropagatorEnvVars.PROPAGATORS, "Unknown values 'xray', 'ottrace'; ignoring")),
            result.warnings,
        )
    }

    @Test
    fun `should ignore env var when every value is unknown`() {
        val result = read("jaeger")
        assertNull(result.behavior)
        assertEquals(
            listOf(EnvVarReadWarning(PropagatorEnvVars.PROPAGATORS, "Unknown values 'jaeger'; ignoring")),
            result.warnings,
        )
    }

    @Test
    fun `should ignore env var with no values`() {
        val result = read(",,")
        assertNull(result.behavior)
        assertEquals(
            listOf(EnvVarReadWarning(PropagatorEnvVars.PROPAGATORS, "No propagators listed in ',,'; ignoring")),
            result.warnings,
        )
    }

    private class Result(val behavior: PropagatorBehavior?, val warnings: List<EnvVarReadWarning>)

    private fun read(value: String?): Result {
        val warnings = mutableListOf<EnvVarReadWarning>()
        val reader = reportingEnvVarReader(
            getEnvVar = { name -> value.takeIf { name == PropagatorEnvVars.PROPAGATORS } },
            onWarning = warnings::add,
        )
        return Result(PropagatorEnvVars(reader).toBehavior(), warnings)
    }

    private fun composite(vararg types: PropagatorType) = PropagatorBehavior.Composite(types.toList())
}
