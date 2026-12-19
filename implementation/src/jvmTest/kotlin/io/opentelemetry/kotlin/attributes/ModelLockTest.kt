package io.opentelemetry.kotlin.attributes

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.behavior.AttributeLimitsBehavior
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.init.config.SpanLimitConfig
import io.opentelemetry.kotlin.logging.SeverityNumber
import io.opentelemetry.kotlin.logging.model.LogRecordModel
import io.opentelemetry.kotlin.resource.FakeResource
import io.opentelemetry.kotlin.tracing.FakeSpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import io.opentelemetry.kotlin.tracing.export.SpanProcessor
import io.opentelemetry.kotlin.tracing.model.SpanModel
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

internal class ModelLockTest {

    private var workerResult: Result<Unit>? = null
    private lateinit var read: () -> Unit
    private val errorHandler = SdkErrorHandler { error ->
        if (error is SdkError.ApiMisuse) {
            workerResult = fromOtherThread(read)
        }
    }

    @Test
    fun spanLimitHandlerCanReadSpan() {
        val span = createSpan()
        read = { span.attributes }
        span.setLongAttribute("first", 1)
        span.setLongAttribute("second", 2)
        assertNotNull(workerResult).getOrThrow()
    }

    @Test
    fun logLimitHandlerCanReadRecord() {
        val log = createLogRecord()
        read = { log.attributes }
        log.setLongAttribute("first", 1)
        log.setLongAttribute("second", 2)
        assertNotNull(workerResult).getOrThrow()
    }

    @Test
    fun endCheckCanReadEndedSpan() {
        var ended = false
        lateinit var span: SpanModel
        val processor = object : SpanProcessor by FakeSpanProcessor() {
            override fun isEndRequired(): Boolean {
                workerResult = fromOtherThread { ended = !span.isRecording() }
                return true
            }
        }
        span = createSpan(processor)
        span.end()
        assertNotNull(workerResult).getOrThrow()
        assertTrue(ended)
    }

    @Test
    fun eventDropsAllowReadsBeforeAndAfterBuilding() {
        for (fillDuringBuild in listOf(false, true)) {
            val span = createSpan()
            read = { span.events }
            workerResult = null
            var added: Result<Unit>? = null
            if (!fillDuringBuild) {
                span.addEvent("first")
            }
            span.addEvent("second") {
                added = fromOtherThread { span.addEvent("first") }
            }
            assertEquals(fillDuringBuild, added != null)
            added?.getOrThrow()
            assertNotNull(workerResult).getOrThrow()
            assertEquals("first", span.events.single().name)
            assertEquals(1, span.droppedEventsCount)
        }
    }

    @Test
    fun linkDropsAllowReadsBeforeAndAfterBuilding() {
        for (fillDuringBuild in listOf(false, true)) {
            val span = createSpan()
            read = { span.links }
            workerResult = null
            var added: Result<Unit>? = null
            fun addFirstLink() = span.addLink(FakeSpanContext.VALID) { setStringAttribute("id", "first") }

            if (!fillDuringBuild) {
                addFirstLink()
            }
            span.addLink(FakeSpanContext.VALID) {
                added = fromOtherThread(::addFirstLink)
            }
            assertEquals(fillDuringBuild, added != null)
            added?.getOrThrow()
            assertNotNull(workerResult).getOrThrow()
            assertEquals("first", span.links.single().attributes["id"])
            assertEquals(1, span.droppedLinksCount)
        }
    }

    @Test
    fun listCopyAllowsConcurrentSpanWrite() {
        val span = createSpan()
        read = { span.attributes }
        var accesses = 0
        var writeResult: Result<Unit>? = null
        val values = object : AbstractList<String>() {
            override val size = 1
            override fun get(index: Int): String {
                accesses++
                writeResult = fromOtherThread { span.setLongAttribute("first", 1) }
                return "value"
            }
        }
        span.setStringListAttribute("second", values)
        assertNotNull(writeResult).getOrThrow()
        assertEquals(mapOf("first" to 1L), span.attributes)
        assertEquals(1, span.droppedAttributesCount)

        val accessesBeforeDrop = accesses
        span.setStringListAttribute("third", values)
        assertEquals(accessesBeforeDrop, accesses)
        assertEquals(2, span.droppedAttributesCount)
    }

    @Test
    fun nestedValueCopyAllowsConcurrentLogWrite() {
        val log = createLogRecord()
        val values = object : AbstractList<AnyValue>() {
            override val size = 1
            override fun get(index: Int): AnyValue {
                workerResult = fromOtherThread { log.body = "updated" }
                return AnyValue.NullValue
            }
        }
        log.setAnyValueAttribute("key", AnyValue.ListValue(values))
        assertNotNull(workerResult).getOrThrow()
        assertEquals("updated", log.body)
    }

    // Rethrow failures outside the SDK callback, where the SDK cannot swallow them.
    private fun fromOtherThread(action: () -> Unit): Result<Unit> {
        val task = FutureTask { action() }
        thread(isDaemon = true) { task.run() }
        return runCatching { task.get(5, TimeUnit.SECONDS) }
    }

    private fun createSpan(processor: SpanProcessor? = null) = SpanModel(
        clock = FakeClock(),
        processor = processor,
        name = "span",
        spanKind = SpanKind.INTERNAL,
        spanType = null,
        startTimestamp = 1L,
        instrumentationScopeInfo = FakeInstrumentationScopeInfo(),
        resource = FakeResource(),
        parent = FakeSpanContext.INVALID,
        spanContext = FakeSpanContext.VALID,
        spanLimitConfig = SpanLimitConfig(attributeCountLimit = 1, eventCountLimit = 1, linkCountLimit = 1),
        initialLinks = emptyList(),
        sdkErrorHandler = errorHandler,
    )

    private fun createLogRecord() = LogRecordModel(
        resource = FakeResource(),
        instrumentationScopeInfo = FakeInstrumentationScopeInfo(),
        timestamp = 0L,
        observedTimestamp = 0L,
        body = null,
        eventName = null,
        severityText = null,
        severityNumber = SeverityNumber.INFO,
        spanContext = FakeSpanContext.VALID,
        logRecordLimits = AttributeLimitsBehavior(attributeCountLimit = 1),
        sdkErrorHandler = errorHandler,
    )
}
