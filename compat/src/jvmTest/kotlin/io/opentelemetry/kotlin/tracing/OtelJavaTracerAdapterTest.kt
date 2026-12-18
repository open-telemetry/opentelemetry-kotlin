package io.opentelemetry.kotlin.tracing

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class OtelJavaTracerAdapterTest {

    @Test
    fun `isEnabled returns true when kotlin tracer is enabled`() {
        val adapter = OtelJavaTracerAdapter(FakeTracer(name = "enabled", enabledResult = { true }))
        assertTrue(adapter.isEnabled)
    }

    @Test
    fun `isEnabled returns false when kotlin tracer is disabled`() {
        val adapter = OtelJavaTracerAdapter(FakeTracer(name = "disabled", enabledResult = { false }))
        assertFalse(adapter.isEnabled)
    }
}
