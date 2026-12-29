package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.behavior.PropagatorBehavior
import io.opentelemetry.kotlin.behavior.PropagatorType
import io.opentelemetry.kotlin.config.schema.model.B3MultiPropagator
import io.opentelemetry.kotlin.config.schema.model.B3Propagator
import io.opentelemetry.kotlin.config.schema.model.BaggagePropagator
import io.opentelemetry.kotlin.config.schema.model.Propagator
import io.opentelemetry.kotlin.config.schema.model.TextMapPropagator
import io.opentelemetry.kotlin.config.schema.model.TraceContextPropagator
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class PropagatorMapperTest {

    @Test
    fun emptyPropagatorIsNoop() {
        val handler = FakeSdkErrorHandler()
        assertEquals(PropagatorBehavior.Composite(emptyList()), Propagator().toBehavior(handler))
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun mapsCompositeInOrder() {
        val config = Propagator(
            composite = listOf(
                TextMapPropagator(b3multi = B3MultiPropagator()),
                TextMapPropagator(baggage = BaggagePropagator()),
                TextMapPropagator(tracecontext = TraceContextPropagator()),
                TextMapPropagator(b3 = B3Propagator()),
            )
        )
        assertEquals(
            PropagatorBehavior.Composite(
                listOf(
                    PropagatorType.B3_MULTI,
                    PropagatorType.BAGGAGE,
                    PropagatorType.TRACE_CONTEXT,
                    PropagatorType.B3,
                )
            ),
            config.toBehavior(),
        )
    }

    @Test
    fun emptyCompositeEntryIsIgnored() {
        val config = Propagator(composite = listOf(TextMapPropagator()))
        assertEquals(PropagatorBehavior.Composite(emptyList()), config.toBehavior())
    }

    @Test
    fun mapsCompositeList() {
        val handler = FakeSdkErrorHandler()
        val config = Propagator(compositeList = " TraceContext, baggage,,b3multi ")
        assertEquals(
            PropagatorBehavior.Composite(
                listOf(PropagatorType.TRACE_CONTEXT, PropagatorType.BAGGAGE, PropagatorType.B3_MULTI)
            ),
            config.toBehavior(handler),
        )
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun appendsCompositeListToCompositeWithoutDuplicates() {
        val config = Propagator(
            composite = listOf(
                TextMapPropagator(baggage = BaggagePropagator()),
                TextMapPropagator(baggage = BaggagePropagator()),
            ),
            compositeList = "b3,baggage,tracecontext,b3",
        )
        assertEquals(
            PropagatorBehavior.Composite(
                listOf(PropagatorType.BAGGAGE, PropagatorType.B3, PropagatorType.TRACE_CONTEXT)
            ),
            config.toBehavior(),
        )
    }

    @Test
    fun noneInCompositeListAddsNothing() {
        val handler = FakeSdkErrorHandler()
        assertEquals(
            PropagatorBehavior.Composite(emptyList()),
            Propagator(compositeList = "none").toBehavior(handler),
        )
        assertEquals(
            PropagatorBehavior.Composite(listOf(PropagatorType.B3)),
            Propagator(compositeList = "none,b3").toBehavior(handler),
        )
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun unknownCompositeListEntriesAreSkippedAndReported() {
        val handler = FakeSdkErrorHandler()
        val config = Propagator(compositeList = "xray,tracecontext,ottrace,xray")
        assertEquals(
            PropagatorBehavior.Composite(listOf(PropagatorType.TRACE_CONTEXT)),
            config.toBehavior(handler),
        )
        val error = handler.apiMisuses.single()
        assertEquals("propagator.composite_list", error.api)
        assertEquals("Unknown propagators 'xray', 'ottrace'; ignoring", error.message)
    }

    @Test
    fun aThrowingErrorHandlerDoesNotStopMapping() {
        val config = Propagator(compositeList = "xray,tracecontext")
        assertEquals(
            PropagatorBehavior.Composite(listOf(PropagatorType.TRACE_CONTEXT)),
            config.toBehavior { error("boom") },
        )
    }

    @Test
    fun omittedPropagatorIsUnset() {
        val config = OpenTelemetryConfigurationParser { null }.parse("file_format: \"1.0\"")
        assertNull(config.toBehavior().propagator)
    }

    @Test
    fun parsesPropagatorFromYaml() {
        val yaml = """
            file_format: "1.0"
            propagator:
              composite:
                - tracecontext: {}
                - baggage: {}
              composite_list: "b3"
        """.trimIndent()
        val config = OpenTelemetryConfigurationParser { null }.parse(yaml)
        assertEquals(
            PropagatorBehavior.Composite(
                listOf(PropagatorType.TRACE_CONTEXT, PropagatorType.BAGGAGE, PropagatorType.B3)
            ),
            config.toBehavior().propagator,
        )
    }
}
