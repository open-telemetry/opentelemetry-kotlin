package io.opentelemetry.kotlin.tracing.ext

import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import io.opentelemetry.kotlin.aliases.OtelJavaTraceStateBuilder
import io.opentelemetry.kotlin.error.ErrorRateLimiter
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.setProcessSdkErrorHandler
import io.opentelemetry.kotlin.tracing.FakeTraceState
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.TraceState
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.function.BiConsumer
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

internal class TraceStateExtTest {

    @Before
    fun setUp() {
        setProcessSdkErrorHandler(null)
    }

    @After
    fun tearDown() {
        setProcessSdkErrorHandler(null)
    }

    @Test
    fun toOtelJavaTraceState() {
        val expected = FakeTraceState()
        val observed = expected.toOtelJavaTraceState()
        assertEquals(expected.asMap(), observed.asMap())
    }

    @Test
    fun `java trace state is copied into kotlin trace state in order`() {
        val javaState = OtelJavaTraceState.builder()
            .put("first", "1")
            .put("second", "2")
            .put("third", "3")
            .build()
        val expectedKeys = mutableListOf<String>()
        javaState.forEach { key, _ -> expectedKeys.add(key) }

        val observed = javaState.toOtelKotlinTraceState()
        assertEquals(expectedKeys, observed.asMap().keys.toList())
        assertEquals(javaState.asMap(), observed.asMap())
    }

    @Test
    fun `entries that fail kotlin validation are dropped`() {
        val javaState = MapTraceState(linkedMapOf("valid" to "1", "Invalid" to "2", "other" to "3"))
        val observed = javaState.toOtelKotlinTraceState()
        assertEquals(listOf("valid", "other"), observed.asMap().keys.toList())
    }

    @Test
    fun `empty java trace state converts to the shared empty trace state`() {
        assertSame(SpanContext.invalid.traceState, OtelJavaTraceState.getDefault().toOtelKotlinTraceState())
    }

    @Test
    fun `round trip preserves entries`() {
        val kotlinState = SpanContext.invalid.traceState
            .put("vendor", "value")
            .put("tenant@system", "other")
        val observed = kotlinState.toOtelJavaTraceState().toOtelKotlinTraceState()
        assertEquals(kotlinState.asMap().toList(), observed.asMap().toList())
    }

    @Test
    fun `throwing trace state falls back to empty and reports rate-limited errors`() {
        val handler = FakeSdkErrorHandler()
        check(setProcessSdkErrorHandler(handler))
        val timeSource = TestTimeSource()
        val interval = 1.minutes
        val limiter = ErrorRateLimiter(minInterval = interval, timeSource = timeSource)
        val cause = IllegalStateException("broken compat tracestate")
        val throwingState = object : TraceState {
            override fun get(key: String): String? = null
            override fun asMap(): Map<String, String> = throw cause
            override fun put(key: String, value: String): TraceState = this
            override fun remove(key: String): TraceState = this
        }

        repeat(5) {
            assertTrue(throwingState.toOtelJavaTraceState(limiter).isEmpty)
        }
        assertEquals(1, handler.userCodeErrors.size)
        val error = handler.userCodeErrors.single()
        assertTrue(error.message.contains("TraceState.toOtelJavaTraceState"))
        assertSame(cause, error.cause)

        timeSource += interval
        assertTrue(throwingState.toOtelJavaTraceState(limiter).isEmpty)
        assertEquals(2, handler.userCodeErrors.size)
    }

    private class MapTraceState(private val entries: Map<String, String>) : OtelJavaTraceState {
        override fun get(key: String): String? = entries[key]
        override fun size(): Int = entries.size
        override fun isEmpty(): Boolean = entries.isEmpty()
        override fun forEach(consumer: BiConsumer<String, String>) = entries.forEach(consumer)
        override fun asMap(): Map<String, String> = entries
        override fun toBuilder(): OtelJavaTraceStateBuilder = throw UnsupportedOperationException()
    }
}
