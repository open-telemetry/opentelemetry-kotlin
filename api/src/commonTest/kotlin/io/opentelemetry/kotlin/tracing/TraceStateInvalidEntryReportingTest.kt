package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.RecordingSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.propagation.TextMapGetter
import io.opentelemetry.kotlin.propagation.TextMapPropagator
import io.opentelemetry.kotlin.propagation.TraceStateMarshaller
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class TraceStateInvalidEntryReportingTest {

    private val errorHandler = RecordingSdkErrorHandler()
    private val traceId = "0af7651916cd43dd8448eb211c80319c"
    private val spanId = "b7ad6b7169203331"

    @BeforeTest
    fun setUp() {
        TraceStateImpl.invalidEntryReported.set(false)
        errorHandler.install()
    }

    @AfterTest
    fun tearDown() {
        errorHandler.uninstall()
    }

    @Test
    fun testPutWithInvalidKeyIsReported() {
        val original = TraceStateImpl.EMPTY
        val result = original.put("MyVendor", "1")

        assertSame(original, result)
        val error = assertIs<SdkError.ApiMisuse>(errorHandler.errors.single())
        assertEquals("TraceState.put", error.api)
        assertEquals(SdkErrorSeverity.WARNING, error.severity)
        assertTrue(error.message.contains("key 'MyVendor'"), error.message)
    }

    @Test
    fun testPutWithInvalidValueIsReported() {
        TraceStateImpl.EMPTY.put("vendor", "a=b")

        val error = assertIs<SdkError.ApiMisuse>(errorHandler.errors.single())
        assertTrue(error.message.contains("value for key 'vendor'"), error.message)
    }

    @Test
    fun testValidPutReportsNothing() {
        TraceStateImpl.EMPTY.put("vendor", "1")

        assertEquals(emptyList(), errorHandler.errors)
    }

    @Test
    fun testCreationActionWithInvalidEntryIsReported() {
        val spanContext = SpanContext.create(traceId, spanId) {
            traceState { put("MyVendor", "1") }
        }

        assertTrue(spanContext.traceState.asMap().isEmpty())
        val error = assertIs<SdkError.ApiMisuse>(errorHandler.errors.single())
        assertEquals("SpanContext.create traceState", error.api)
    }

    @Test
    fun testOnlyFirstInvalidEntryIsReported() {
        repeat(100) {
            TraceStateImpl.EMPTY.put("Bad$it", "1")
            SpanContext.create(traceId, spanId) {
                traceState { put("Bad$it", "1") }
            }
        }

        assertEquals(1, errorHandler.errors.size, "errors: ${errorHandler.errors}")
    }

    @Test
    fun testMalformedHeaderEntriesAreNotReported() {
        val carrier = mapOf(
            "traceparent" to "00-$traceId-$spanId-01",
            "tracestate" to "vendor=1,MyVendor=2,other=a=b",
        )
        val context = TextMapPropagator.w3cTraceContext.extract(
            Context.root(),
            carrier,
            MapGetter,
        )
        TraceStateMarshaller.decode("vendor=1,MyVendor=2")

        assertEquals("1", SpanContext.fromContext(context).traceState.get("vendor"))
        assertEquals(emptyList(), errorHandler.errors)
    }

    private object MapGetter : TextMapGetter<Map<String, String>> {
        override fun keys(carrier: Map<String, String>): Collection<String> = carrier.keys
        override fun get(carrier: Map<String, String>, key: String): String? = carrier[key]
        override fun getAll(carrier: Map<String, String>, key: String): List<String> =
            carrier[key]?.let { listOf(it) } ?: emptyList()
    }
}
