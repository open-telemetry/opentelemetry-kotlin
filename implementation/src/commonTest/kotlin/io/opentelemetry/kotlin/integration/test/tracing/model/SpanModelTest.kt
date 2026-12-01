package io.opentelemetry.kotlin.integration.test.tracing.model

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.init.config.SpanLimitConfig
import io.opentelemetry.kotlin.resource.FakeResource
import io.opentelemetry.kotlin.tracing.FakeSpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.export.SpanProcessor
import io.opentelemetry.kotlin.tracing.model.ReadWriteSpan
import io.opentelemetry.kotlin.tracing.model.ReadableSpan
import io.opentelemetry.kotlin.tracing.model.SpanModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class SpanModelTest {

    @Test
    fun `testSpanModelEnd`() {
        val span = createSpan()
        assertTrue(span.isRecording())
        span.end()
        assertFalse(span.isRecording())
    }

    @Test
    fun `failure in isOnEndingRequired does not prevent subsequent processors`() {
        val calls = mutableListOf<String>()
        val failingProcessor = TestSpanProcessor(
            onEndingRequired = { error("failure") }
        )
        val secondProcessor = TestSpanProcessor(
            onEndingRequired = { true },
            endingCallback = { calls += "second" }
        )
        val thirdProcessor = TestSpanProcessor(
            onEndingRequired = { true },
            endingCallback = { calls += "third" }
        )

        val span = createSpan(failingProcessor, secondProcessor, thirdProcessor)
        span.end()
        assertEquals(listOf("second", "third"), calls)
    }

    @Test
    fun `failure in isEndingRequired does not prevent subsequent processors`() {
        val calls = mutableListOf<String>()
        val failingProcessor = TestSpanProcessor(
            onEndRequired = { error("failure") }
        )
        val secondProcessor = TestSpanProcessor(
            onEndRequired = { true },
            endCallback = { calls += "second" }
        )
        val thirdProcessor = TestSpanProcessor(
            onEndRequired = { true },
            endCallback = { calls += "third" }
        )

        val span = createSpan(failingProcessor, secondProcessor, thirdProcessor)
        span.end()
        assertEquals(listOf("second", "third"), calls)
    }

    @Test
    fun `failure in onEnding does not prevent subsequent processors`() {
        val calls = mutableListOf<String>()
        val failingProcessor = TestSpanProcessor(
            onEndingRequired = { true },
            endingCallback = { error("failure") }
        )
        val secondProcessor = TestSpanProcessor(
            onEndingRequired = { true },
            endingCallback = { calls += "second" }
        )
        val thirdProcessor = TestSpanProcessor(
            onEndingRequired = { true },
            endingCallback = { calls += "third" }
        )

        val span = createSpan(failingProcessor, secondProcessor, thirdProcessor)
        span.end()
        assertEquals(listOf("second", "third"), calls)
    }

    @Test
    fun `onEnd receives mutations from processors after an onEnding failure`() {
        var exportedSpan: ReadableSpan? = null
        val failingProcessor = TestSpanProcessor(
            onEndingRequired = { true },
            endingCallback = { span ->
                span.setStringAttribute("first", "present")
                error("processor failure")
            },
        )
        val secondProcessor = TestSpanProcessor(
            onEndingRequired = { true },
            endingCallback = { span -> span.setStringAttribute("second", "present") },
        )
        val exportingProcessor = TestSpanProcessor(
            onEndRequired = { true },
            endCallback = { span -> exportedSpan = span },
        )

        val span = createSpan(failingProcessor, secondProcessor, exportingProcessor)
        span.end()
        assertEquals(
            "present",
            exportedSpan?.attributes?.get("first"),
        )
        assertEquals(
            "present",
            exportedSpan?.attributes?.get("second"),
        )
    }

    private fun createSpan(
        vararg processors: SpanProcessor,
    ) : SpanModel {
        return SpanModel(
            FakeClock(),
            processors.toList(),
            "span",
            SpanKind.INTERNAL,
            0L,
            FakeInstrumentationScopeInfo(),
            FakeResource(),
            FakeSpanContext.INVALID,
            FakeSpanContext.VALID,
            SpanLimitConfig(
                attributeCountLimit = 100,
                attributeValueLengthLimit = Int.MAX_VALUE,
                linkCountLimit = 100,
                eventCountLimit = 100,
                attributeCountPerEventLimit = 100,
                attributeCountPerLinkLimit = 100
            ),
            initialLinks = emptyList(),
            sdkErrorHandler = NoopSdkErrorHandler,
        )
    }

    private class TestSpanProcessor(
        private val endingCallback: (ReadWriteSpan) -> Unit = {},
        private val endCallback: (ReadableSpan) -> Unit = {},
        private val onEndingRequired: () -> Boolean = { false },
        private val onEndRequired: () -> Boolean = { false },
    ) : SpanProcessor {

        override fun isOnEndingRequired(): Boolean = onEndingRequired()

        override fun isEndRequired(): Boolean = onEndRequired()

        override fun onStart(span: ReadWriteSpan, parentContext: Context) = run {  }

        override fun onEnding(span: ReadWriteSpan) = endingCallback(span)

        override fun onEnd(span: ReadableSpan) = endCallback(span)

        override suspend fun forceFlush(): OperationResultCode = OperationResultCode.Success

        override suspend fun shutdown(): OperationResultCode = OperationResultCode.Success
    }
}
