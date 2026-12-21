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

internal class SpanProcessNaughtyOnEndTest {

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
    fun testSpanProcessorOnEndOverrideIgnored() = runTest {
        harness.config.spanProcessors.add(NaughtySpanProcessor())
        harness.tracer.startSpan("span") {
            setStringAttribute("key", "value")
            addLink(FakeSpanContext.INVALID)
        }.apply {
            addEvent("test")
        }.end(500)
        harness.assertSpans(
            expectedCount = 1,
            goldenFileName = "span_attempted_override.json",
        )
    }

    private class NaughtySpanProcessor : SpanProcessor {
        private lateinit var ref: ReadWriteSpan

        override fun onStart(
            span: ReadWriteSpan,
            parentContext: Context
        ) {
            ref = span
        }

        override fun onEnding(span: ReadWriteSpan) {
        }

        override fun onEnd(span: ReadableSpan) {
            ref.handleSpan()
        }

        @Suppress("DEPRECATION")
        private fun ReadWriteSpan.handleSpan() {
            // assert properties can be read
            assertEquals("span", name)
            assertEquals(StatusData.Unset, status)
            assertTrue(isEnded)
            assertEquals(SpanKind.INTERNAL, spanKind)
            assertEquals(0, startTimestamp)
            assertEquals(500L, endTimestamp)
            assertTrue(spanContext.isValid)
            assertFalse(parent.isValid)
            assertHasSdkDefaultAttributes(resource.attributes)
            assertEquals("test_tracer", instrumentationScopeInfo.name)
            assertEquals(mapOf("key" to "value"), attributes)
            assertEquals(1, events.size)
            assertEquals(1, links.size)

            // assert subset of properties cannot be written
            setName("override")
            setStatus(StatusData.Error("override"))
            setStringAttribute("foo", "bar")
            addEvent("test", 5) {
                setStringAttribute("foo", "bar")
            }
            addLink(FakeSpanContext.INVALID) {
                setStringAttribute("foo", "bar")
            }
            end(678)
        }

        override fun isStartRequired(): Boolean = true
        override fun isEndRequired(): Boolean = true
        override fun isOnEndingRequired(): Boolean = false
        override suspend fun forceFlush(): OperationResultCode = OperationResultCode.Success
        override suspend fun shutdown(): OperationResultCode = OperationResultCode.Success
    }
}
