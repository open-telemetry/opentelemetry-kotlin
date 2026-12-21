@file:Suppress("DEPRECATION")

package io.opentelemetry.kotlin.tracing.model

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.ClockProvider
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.ReportOnce
import io.opentelemetry.kotlin.ThreadLocal
import io.opentelemetry.kotlin.attributes.AnyValue
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.LazyAttributesHolder
import io.opentelemetry.kotlin.attributes.reportLimitDrop
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guard
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.error.userCode
import io.opentelemetry.kotlin.init.config.SpanLimitConfig
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanCreationAction
import io.opentelemetry.kotlin.tracing.SpanDataImpl
import io.opentelemetry.kotlin.tracing.SpanEventImpl
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.StatusData
import io.opentelemetry.kotlin.tracing.data.SpanEventData
import io.opentelemetry.kotlin.tracing.data.SpanLinkData
import io.opentelemetry.kotlin.tracing.export.SpanProcessor
import io.opentelemetry.kotlin.tracing.toSnapshot

/**
 * The single source of truth for span state. This is not exposed to consumers of the API - they
 * are presented with views such as [CreatedSpan], or an immutable snapshot once the
 * span has ended, depending on which API call they make.
 */
internal class SpanModel(
    override val clock: Clock,
    private val processor: SpanProcessor?,
    name: String,
    override val spanKind: SpanKind,
    override val spanType: String?,
    override val startTimestamp: Long,
    override val instrumentationScopeInfo: InstrumentationScopeInfo,
    override val resource: Resource,
    override val parent: SpanContext,
    override val spanContext: SpanContext,
    private val spanLimitConfig: SpanLimitConfig,
    initialLinks: List<SpanLink>,
    private val initialDroppedAttributesCount: Int = 0,
    initialDroppedLinksCount: Int = 0,
    private val sdkErrorHandler: SdkErrorHandler
) : ReadWriteSpan, SpanCreationAction, ClockProvider {

    private enum class State {
        STARTED,
        ENDING,
        ENDED
    }

    /**
     * The instance returned to the caller by the span creation API. Exposed to processors via
     * [ReadWriteSpan.createdSpan] so they can obtain the same instance, as the spec requires.
     */
    override val createdSpan: Span = CreatedSpan(this)

    private val lock = ReentrantReadWriteLock()

    private val limitDropReported = ReportOnce()

    init {
        when {
            initialDroppedAttributesCount > 0 -> reportLimitDrop("Tracer.startSpan", "Attribute")
            initialDroppedLinksCount > 0 -> reportLimitDrop("Tracer.startSpan", "Link")
            initialLinks.any(::hasDroppedAttributes) -> reportLimitDrop("Tracer.startSpan", "Link attribute")
        }
    }

    private var readWriteSpanImpl: ReadWriteSpan? = null

    /**
     * The view passed to processors in `onStart` and `onEnding`, so they see the same object in
     * each callback.
     */
    internal val readWriteSpan: ReadWriteSpan
        get() = lock.write {
            readWriteSpanImpl ?: ReadWriteSpanImpl(this).also { readWriteSpanImpl = it }
        }
    private val endingSpan = lazy { ThreadLocal<SpanModel>() }

    private var state: State = State.STARTED

    private var nameImpl: String = name
    private var statusImpl: StatusData = StatusData.Unset

    override val name: String
        get() = lock.read { nameImpl }

    override val status: StatusData
        get() = lock.read { statusImpl }

    /**
     * Runs [action] behind the write lock if the span is still recording. Input supplied by the
     * host application must never escape a public API method, so a failure is reported and
     * swallowed.
     */
    private inline fun mutate(details: String, action: () -> Unit) {
        sdkErrorHandler.sdkGuard(details) {
            lock.write {
                if (canMutateInternal()) {
                    action()
                }
            }
        }
    }

    private fun canMutateInternal(): Boolean {
        val isEndingOnThisThread = state == State.ENDING &&
            endingSpan.isInitialized() && endingSpan.value.get() === this
        return state == State.STARTED || isEndingOnThisThread
    }

    override fun setName(name: String) {
        if (name.isBlank()) {
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "Span.setName",
                    message = "Span name must be non-empty",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
            return
        }
        mutate("Span.setName failed") {
            nameImpl = name
        }
    }

    override fun setStatus(status: StatusData) {
        if (status is StatusData.Unset) {
            return
        }
        mutate("Span.setStatus failed") {
            if (statusImpl !is StatusData.Ok) {
                statusImpl = status
            }
        }
    }

    override fun end() {
        // a broken clock must not stop the span ending, so fall back to a zero timestamp
        endInternal(
            sdkErrorHandler.guardOrDefault(0L, "Clock.now failed during Span.end") {
                clock.now()
            }
        )
    }

    override fun end(timestamp: Long) {
        if (timestamp <= 0L) {
            end()
        } else {
            endInternal(timestamp)
        }
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun endInternal(timestamp: Long) {
        sdkErrorHandler.sdkGuard("Span.end failed") {
            val shouldEnd = lock.write {
                if (state != State.STARTED) {
                    return@write false
                }
                state = State.ENDING
                endTimestampImpl = timestamp
                true
            }
            if (!shouldEnd) {
                return
            }
            sdkErrorHandler.guard {
                processor?.takeIf(SpanProcessor::isOnEndingRequired)?.let { endingProcessor ->
                    val callbackSpan = endingSpan.value
                    val previousEndingSpan = callbackSpan.get()
                    callbackSpan.set(this)
                    try {
                        endingProcessor.onEnding(readWriteSpan)
                    } finally {
                        callbackSpan.set(previousEndingSpan)
                    }
                }
            }

            val toExport = lock.write {
                state = State.ENDED
                // take a snapshot so that processors retain plain data rather than this
                // model, releasing its properties once the span
                // has ended. Only built if a processor needs it.
                processor?.takeIf { userCode { it.isEndRequired() } }?.let { endProcessor ->
                    endProcessor to toSpanData()
                }
            }

            if (toExport != null) {
                val (endProcessor, snapshot) = toExport
                sdkErrorHandler.guard {
                    endProcessor.onEnd(snapshot)
                }
            }
        }
    }

    override fun isRecording(): Boolean =
        sdkErrorHandler.sdkGuardOrDefault(false, "Span.isRecording failed") {
            lock.read { isRecordingInternal() }
        }

    /**
     * Reads [state] without acquiring [lock]. Callers must already hold [lock].
     */
    private fun isRecordingInternal(): Boolean = state != State.ENDED

    private val eventsList = mutableListOf<SpanEventData>()

    private var droppedEventsCountImpl = 0

    @Deprecated("Span events are deprecated. Use log records with an event name instead.")
    override val events: List<SpanEventData>
        get() = lock.read {
            eventsList.toList()
        }

    @Deprecated("Span events are deprecated. Use log records with an event name instead.")
    override val droppedEventsCount: Int
        get() = lock.read {
            droppedEventsCountImpl
        }

    private val linksList = initialLinks.toMutableList<SpanLinkData>()

    private var droppedLinksCountImpl = initialDroppedLinksCount

    override val links: List<SpanLinkData>
        get() = lock.read {
            linksList.toList()
        }

    override val droppedLinksCount: Int
        get() = lock.read {
            droppedLinksCountImpl
        }

    override fun addLink(
        spanContext: SpanContext,
        attributes: (AttributesMutator.() -> Unit)?
    ) {
        sdkErrorHandler.sdkGuard("Span.addLink failed") {
            val hasCapacity = reserve(
                hasCapacity = { linksList.size < spanLimitConfig.linkCountLimit },
                onDropped = ::dropLink
            )
            if (!hasCapacity) {
                return
            }
            // avoid running user code under the lock
            val link = buildSpanLink(spanContext, attributes, spanLimitConfig, sdkErrorHandler) ?: return
            if (hasDroppedAttributes(link)) {
                reportLimitDrop("Span.addLink", "Link attribute")
            }
            mutate("Span.addLink failed") {
                if (linksList.size < spanLimitConfig.linkCountLimit) {
                    linksList.add(link)
                } else {
                    dropLink()
                }
            }
        }
    }

    @Deprecated("Use Logger.emit with an eventName instead.")
    override fun addEvent(
        name: String,
        timestamp: Long,
        attributes: (AttributesMutator.() -> Unit)?
    ) {
        sdkErrorHandler.sdkGuard("Span.addEvent failed") {
            val hasCapacity = reserve(
                hasCapacity = { eventsList.size < spanLimitConfig.eventCountLimit },
                onDropped = ::dropEvent
            )
            if (!hasCapacity) {
                return
            }
            // avoid running user code under the lock
            val eventTimestamp = when {
                timestamp > 0 -> timestamp
                else -> userCode { clock.now() }
            }
            val event = SpanEventImpl(
                name = name,
                timestamp = eventTimestamp,
                attributeLimit = spanLimitConfig.attributeCountPerEventLimit,
                attributeValueLengthLimit = spanLimitConfig.attributeValueLengthLimit,
            )
            if (attributes != null) {
                sdkErrorHandler.guard("Span event attributes failed") { attributes(event) }
            }
            if (hasDroppedAttributes(event)) {
                reportLimitDrop("Span.addEvent", "Event attribute")
            }
            mutate("Span.addEvent failed") {
                if (eventsList.size < spanLimitConfig.eventCountLimit) {
                    eventsList.add(event)
                } else {
                    dropEvent()
                }
            }
        }
    }

    private fun dropLink() {
        droppedLinksCountImpl++
        reportLimitDrop("Span.addLink", "Link")
    }

    private fun dropEvent() {
        droppedEventsCountImpl++
        reportLimitDrop("Span.addEvent", "Event")
    }

    private fun reportLimitDrop(api: String, dropped: String) {
        sdkErrorHandler.reportLimitDrop(limitDropReported, api, "span", dropped)
    }

    private fun hasDroppedAttributes(item: Any): Boolean =
        item is LazyAttributesHolder && item.droppedAttributesCount > 0

    private inline fun reserve(hasCapacity: () -> Boolean, onDropped: () -> Unit): Boolean =
        lock.write {
            when {
                !canMutateInternal() -> {
                    false
                }
                hasCapacity() -> {
                    true
                }
                else -> {
                    onDropped()
                    false
                }
            }
        }

    /**
     * Takes the snapshot under a single read lock so that the returned [ReadableSpan] is internally
     * consistent.
     */
    override fun toSpanData(): ReadableSpan = lock.read {
        SpanDataImpl(
            nameImpl,
            statusImpl,
            parent,
            spanContext,
            spanKind,
            spanType,
            startTimestamp,
            endTimestampImpl,
            attrs.attributes,
            eventsList.map { it.toSnapshot() },
            droppedEventsCountImpl,
            linksList.map { it.toSnapshot() },
            droppedLinksCountImpl,
            resource,
            instrumentationScopeInfo,
            state == State.ENDED,
            attrs.droppedAttributesCount + initialDroppedAttributesCount
        )
    }

    private var endTimestampImpl: Long? = null

    override val endTimestamp: Long?
        get() = lock.read { endTimestampImpl }

    override val isEnded: Boolean
        get() = lock.read { state == State.ENDED }

    private val attrs by lazy {
        AttributesModel(
            attributeLimit = spanLimitConfig.attributeCountLimit,
            attributeValueLengthLimit = spanLimitConfig.attributeValueLengthLimit,
            attrs = mutableMapOf(),
            onDropped = { reportLimitDrop("Span.setAttribute", "Attribute") },
        )
    }

    override val attributes: Map<String, Any>
        get() = lock.read {
            attrs.attributes
        }

    override val droppedAttributesCount: Int
        get() = lock.read {
            attrs.droppedAttributesCount + initialDroppedAttributesCount
        }

    override fun setBooleanAttribute(key: String, value: Boolean) {
        mutate("Span.setBooleanAttribute failed") {
            attrs.setBooleanAttribute(key, value)
        }
    }

    override fun setStringAttribute(key: String, value: String) {
        mutate("Span.setStringAttribute failed") {
            attrs.setStringAttribute(key, value)
        }
    }

    override fun setLongAttribute(key: String, value: Long) {
        mutate("Span.setLongAttribute failed") {
            attrs.setLongAttribute(key, value)
        }
    }

    override fun setDoubleAttribute(key: String, value: Double) {
        mutate("Span.setDoubleAttribute failed") {
            attrs.setDoubleAttribute(key, value)
        }
    }

    override fun setBooleanListAttribute(
        key: String,
        value: List<Boolean>
    ) {
        mutate("Span.setBooleanListAttribute failed") {
            userCode { attrs.setBooleanListAttribute(key, value) }
        }
    }

    override fun setStringListAttribute(
        key: String,
        value: List<String>
    ) {
        mutate("Span.setStringListAttribute failed") {
            userCode { attrs.setStringListAttribute(key, value) }
        }
    }

    override fun setLongListAttribute(
        key: String,
        value: List<Long>
    ) {
        mutate("Span.setLongListAttribute failed") {
            userCode { attrs.setLongListAttribute(key, value) }
        }
    }

    override fun setDoubleListAttribute(
        key: String,
        value: List<Double>
    ) {
        mutate("Span.setDoubleListAttribute failed") {
            userCode { attrs.setDoubleListAttribute(key, value) }
        }
    }

    override fun setByteArrayAttribute(key: String, value: ByteArray) {
        mutate("Span.setByteArrayAttribute failed") {
            attrs.setByteArrayAttribute(key, value)
        }
    }

    override fun setAnyValueAttribute(key: String, value: AnyValue) {
        mutate("Span.setAnyValueAttribute failed") {
            userCode { attrs.setAnyValueAttribute(key, value) }
        }
    }
}
