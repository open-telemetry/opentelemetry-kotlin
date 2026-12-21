package io.opentelemetry.kotlin.integration.test.tracing

import io.opentelemetry.kotlin.assertHasSdkDefaultAttributes
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.integration.test.IntegrationTestHarness
import io.opentelemetry.kotlin.tracing.FakeSpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.StatusData
import io.opentelemetry.kotlin.tracing.export.SpanProcessor
import io.opentelemetry.kotlin.tracing.model.ReadWriteSpan
import io.opentelemetry.kotlin.tracing.model.ReadableSpan
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class SpanProcessOnEndReadTest {

    private lateinit var harness: IntegrationTestHarness

    @BeforeTest
    fun setUp() = runTest {
        harness =
            IntegrationTestHarness(testScheduler)
    }

    @AfterTest
    fun tearDown() = harness.shutdown()

    @Test
    @Suppress("DEPRECATION")
    fun testReadPropertiesInProcessor() = runTest {
        harness.config.spanProcessors.add(OnEndSpanProcessor())
        harness.tracer.startSpan("span", null, SpanKind.INTERNAL, 0) {
            setStringAttribute("key", "value")
            addLink(FakeSpanContext.INVALID) {
                setStringAttribute("foo", "bar")
            }
        }.apply {
            addEvent("test")
        }.end()
        harness.assertSpans(
            expectedCount = 1,
            goldenFileName = "span_read_on_end.json",
        )
    }

    private class OnEndSpanProcessor : SpanProcessor {

        @Suppress("DEPRECATION")
        private fun ReadableSpan.handleSpan() {
            // assert properties can be read
            assertEquals("span", name)
            assertEquals(StatusData.Unset, status)
            assertTrue(isEnded)
            assertEquals(SpanKind.INTERNAL, spanKind)
            assertEquals(0, startTimestamp)
            assertEquals(0L, endTimestamp)
            assertTrue(spanContext.isValid)
            assertFalse(parent.isValid)
            assertHasSdkDefaultAttributes(resource.attributes)
            assertEquals("test_tracer", instrumentationScopeInfo.name)
            assertEquals(mapOf("key" to "value"), attributes)
            assertEquals("test", events.single().name)
            assertEquals("bar", links.single().attributes["foo"])
        }

        override fun onStart(
            span: ReadWriteSpan,
            parentContext: Context
        ) {
        }

        override fun onEnd(span: ReadableSpan) {
            span.handleSpan()
        }

        override fun onEnding(span: ReadWriteSpan) {
        }

        override fun isStartRequired(): Boolean = true
        override fun isEndRequired(): Boolean = true
        override fun isOnEndingRequired(): Boolean = false
        override suspend fun forceFlush(): OperationResultCode = OperationResultCode.Success
        override suspend fun shutdown(): OperationResultCode = OperationResultCode.Success
    }
}
