package io.opentelemetry.kotlin.propagation

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.baggage.createBaggage
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.rootContext
import io.opentelemetry.kotlin.error.RecordingSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.tracing.createSpanContext
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class GuardedTextMapPropagatorTest {

    private val errorHandler = RecordingSdkErrorHandler()

    @BeforeTest
    fun setUp() {
        errorHandler.install()
    }

    @AfterTest
    fun tearDown() {
        errorHandler.uninstall()
    }

    private val builtIns = listOf(
        TextMapPropagator.w3cTraceContext,
        TextMapPropagator.w3cBaggage,
        TextMapPropagator.composite(TextMapPropagator.w3cTraceContext, TextMapPropagator.w3cBaggage),
    )

    private val populatedContext: Context = rootContext()
        .storeSpanContext(createSpanContext("0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331"))
        .storeBaggage(createBaggage().put("user", "alice"))

    @Test
    fun `built-in propagators are singletons`() {
        assertSame(TextMapPropagator.w3cTraceContext, TextMapPropagator.w3cTraceContext)
        assertSame(TextMapPropagator.w3cBaggage, TextMapPropagator.w3cBaggage)
        assertSame(TextMapPropagator.noop, TextMapPropagator.noop)
    }

    @Test
    fun `throwing setter does not escape built-in propagators`() {
        builtIns.forEach { propagator ->
            propagator.inject(populatedContext, mutableMapOf(), ThrowingTextMapSetter)
        }
    }

    @Test
    fun `throwing getter returns the supplied context from built-in propagators`() {
        val ctx = rootContext()
        builtIns.forEach { propagator ->
            assertSame(ctx, propagator.extract(ctx, emptyMap(), ThrowingTextMapGetter))
        }
    }

    @Test
    fun `composite skips a throwing delegate and runs the rest`() {
        val composite = TextMapPropagator.composite(
            TextMapPropagator.w3cTraceContext,
            ThrowingPropagator,
            TextMapPropagator.w3cBaggage,
        )
        assertEquals(listOf("traceparent", "tracestate", "baggage"), composite.fields().toList())

        val carrier = mutableMapOf<String, String>()
        composite.inject(populatedContext, carrier, FakeTextMapSetter)
        assertEquals(setOf("traceparent", "baggage"), carrier.keys)

        val extracted = composite.extract(rootContext(), carrier, FakeTextMapGetter)
        assertEquals("b7ad6b7169203331", extracted.span.spanContext.spanId)
        assertEquals("alice", extracted.baggage.getValue("user"))
    }

    @Test
    fun `throwing fields reports one user code error`() {
        assertEquals(emptyList(), ThrowingPropagator.guarded().fields().toList())
        errorHandler.assertSingleUserCodeError(BOOM)
    }

    @Test
    fun `throwing inject reports one user code error`() {
        ThrowingPropagator.guarded().inject(populatedContext, mutableMapOf(), FakeTextMapSetter)
        errorHandler.assertSingleUserCodeError(BOOM)
    }

    @Test
    fun `throwing extract reports one user code error`() {
        val ctx = rootContext()
        assertSame(ctx, ThrowingPropagator.guarded().extract(ctx, emptyMap(), FakeTextMapGetter))
        errorHandler.assertSingleUserCodeError(BOOM)
    }

    @Test
    fun `composite reports each throwing delegate once per call`() {
        val composite = TextMapPropagator.composite(ThrowingPropagator, ThrowingPropagator)
        assertReportedTwice()

        errorHandler.errors.clear()
        composite.inject(populatedContext, mutableMapOf(), FakeTextMapSetter)
        assertReportedTwice()
    }

    private fun assertReportedTwice() {
        assertEquals(2, errorHandler.errors.size)
        assertTrue(errorHandler.errors.all { it is SdkError.UserCodeError && it.cause === BOOM })
    }

    @Test
    fun `successful propagation reports nothing`() {
        val carrier = mutableMapOf<String, String>()
        builtIns.forEach { propagator ->
            propagator.fields()
            propagator.inject(populatedContext, carrier, FakeTextMapSetter)
            propagator.extract(rootContext(), carrier, FakeTextMapGetter)
        }
        assertEquals(emptyList(), errorHandler.errors)
    }

    private companion object {
        val BOOM = IllegalStateException("boom")
    }

    private object ThrowingPropagator : TextMapPropagator {
        override fun fields(): Collection<String> = throw BOOM
        override fun <T> inject(context: Context, carrier: T, setter: TextMapSetter<T>): Unit = throw BOOM
        override fun <T> extract(context: Context, carrier: T, getter: TextMapGetter<T>): Context = throw BOOM
    }

    private object ThrowingTextMapSetter : TextMapSetter<MutableMap<String, String>> {
        override fun set(carrier: MutableMap<String, String>, key: String, value: String): Unit = error("boom")
    }

    private object ThrowingTextMapGetter : TextMapGetter<Map<String, String>> {
        override fun keys(carrier: Map<String, String>): Collection<String> = error("boom")
        override fun get(carrier: Map<String, String>, key: String): String? = error("boom")
        override fun getAll(carrier: Map<String, String>, key: String): List<String> = error("boom")
    }
}
