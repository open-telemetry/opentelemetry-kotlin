package io.opentelemetry.kotlin.propagation

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.PropagatorBehavior
import io.opentelemetry.kotlin.behavior.PropagatorType
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame

@OptIn(ExperimentalApi::class)
internal class PropagatorBehaviorMappingTest {

    private val handler = FakeSdkErrorHandler()

    @Test
    fun `unset behavior uses noop`() {
        assertSame(TextMapPropagator.noop, null.toTextMapPropagator(handler))
    }

    @Test
    fun `unset behavior uses the supplied noop`() {
        val noop = FakeTextMapPropagator()
        assertSame(noop, null.toTextMapPropagator(handler, noop))
    }

    @Test
    fun `empty composite uses noop`() {
        assertSame(TextMapPropagator.noop, PropagatorBehavior.Composite(emptyList()).toTextMapPropagator(handler))
        assertFalse(handler.hasErrors())
    }

    @Test
    fun `single named propagator is used directly`() {
        val behavior = PropagatorBehavior.Composite(listOf(PropagatorType.BAGGAGE))
        assertSame(TextMapPropagator.w3cBaggage, behavior.toTextMapPropagator(handler))
    }

    @Test
    fun `named propagators run in order`() {
        val behavior = PropagatorBehavior.Composite(
            listOf(PropagatorType.BAGGAGE, PropagatorType.TRACE_CONTEXT, PropagatorType.BAGGAGE)
        )
        val propagator = behavior.toTextMapPropagator(handler)
        assertEquals(listOf("baggage", "traceparent", "tracestate"), propagator.fields().toList())
        assertFalse(handler.hasErrors())
    }

    @Test
    fun `b3 propagators are reported and skipped`() {
        val behavior = PropagatorBehavior.Composite(
            listOf(PropagatorType.B3, PropagatorType.TRACE_CONTEXT, PropagatorType.B3_MULTI)
        )
        assertSame(TextMapPropagator.w3cTraceContext, behavior.toTextMapPropagator(handler))
        assertEquals(2, handler.apiMisuses.size)
        assertEquals(SdkErrorSeverity.WARNING, handler.apiMisuses.first().severity)
    }

    @Test
    fun `only b3 propagators uses noop`() {
        val behavior = PropagatorBehavior.Composite(listOf(PropagatorType.B3))
        assertSame(TextMapPropagator.noop, behavior.toTextMapPropagator(handler))
        assertEquals(1, handler.apiMisuses.size)
    }

    @Test
    fun `custom propagator is guarded`() {
        val custom = FakeTextMapPropagator()
        val behavior = PropagatorBehavior.Custom { custom }
        assertSame(custom, assertIs<SdkGuardedTextMapPropagator>(behavior.toTextMapPropagator(handler)).delegate)
    }

    @Test
    fun `throwing custom supplier uses noop`() {
        val behavior = PropagatorBehavior.Custom { error("boom") }
        assertSame(TextMapPropagator.noop, behavior.toTextMapPropagator(handler))
        assertEquals(1, handler.userCodeErrors.size)
    }
}
