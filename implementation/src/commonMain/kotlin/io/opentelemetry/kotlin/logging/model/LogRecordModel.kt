package io.opentelemetry.kotlin.logging.model

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.ReportOnce
import io.opentelemetry.kotlin.attributes.AnyValue
import io.opentelemetry.kotlin.attributes.AttributeValue
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.attributes.DEFAULT_ATTRIBUTE_LIMIT
import io.opentelemetry.kotlin.attributes.DEFAULT_ATTRIBUTE_VALUE_LENGTH_LIMIT
import io.opentelemetry.kotlin.attributes.reportLimitDrop
import io.opentelemetry.kotlin.behavior.AttributeLimitsBehavior
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guard
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.logging.LogRecordDataImpl
import io.opentelemetry.kotlin.logging.SeverityNumber
import io.opentelemetry.kotlin.logging.data.LogRecordData
import io.opentelemetry.kotlin.logging.normalizeLogBody
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.tracing.SpanContext

/**
 * The single source of truth for log record state. This is not exposed to consumers of the API - they
 * are presented with views such as [ReadWriteLogRecordImpl], or an immutable snapshot taken via
 * [toLogRecordData], depending on which API call they make.
 */
internal class LogRecordModel(
    override val resource: Resource,
    override val instrumentationScopeInfo: InstrumentationScopeInfo,
    timestamp: Long?,
    observedTimestamp: Long,
    body: Any?,
    eventName: String?,
    severityText: String?,
    severityNumber: SeverityNumber?,
    spanContext: SpanContext,
    logRecordLimits: AttributeLimitsBehavior,
    private val sdkErrorHandler: SdkErrorHandler,
) : ReadWriteLogRecord {

    private val lock = ReentrantReadWriteLock()

    private val limitDropReported = ReportOnce()

    private var timestampImpl: Long? = timestamp
    private var observedTimestampImpl: Long? = observedTimestamp
    private var severityNumberImpl: SeverityNumber? = severityNumber
    private var severityTextImpl: String? = severityText
    private var bodyImpl: Any? = sdkErrorHandler.guardOrDefault(null, BODY_ERROR) {
        normalizeLogBody(body)
    }
    private var spanContextImpl: SpanContext = spanContext
    private var eventNameImpl: String? = eventName

    /**
     * Runs [action] behind the write lock. Input supplied by the host application must never escape
     * a public API method, so a failure is reported and swallowed.
     */
    private inline fun mutate(details: String, action: () -> Unit) {
        sdkErrorHandler.sdkGuard(details) {
            lock.write {
                action()
            }
        }
    }

    override var timestamp: Long?
        get() = lock.read { timestampImpl }
        set(value) = mutate("LogRecord.timestamp failed") {
            timestampImpl = value
        }

    override var observedTimestamp: Long?
        get() = lock.read { observedTimestampImpl }
        set(value) = mutate("LogRecord.observedTimestamp failed") {
            observedTimestampImpl = value
        }

    override var severityNumber: SeverityNumber?
        get() = lock.read { severityNumberImpl }
        set(value) = mutate("LogRecord.severityNumber failed") {
            severityNumberImpl = value
        }

    override var severityText: String?
        get() = lock.read { severityTextImpl }
        set(value) = mutate("LogRecord.severityText failed") {
            severityTextImpl = value
        }

    override var body: Any?
        get() = lock.read { bodyImpl }
        set(value) = sdkErrorHandler.guard(BODY_ERROR) {
            val normalized = normalizeLogBody(value)
            lock.write {
                bodyImpl = normalized
            }
        }

    override var spanContext: SpanContext
        get() = lock.read { spanContextImpl }
        set(value) = mutate("LogRecord.spanContext failed") {
            spanContextImpl = value
        }

    override var eventName: String?
        get() = lock.read { eventNameImpl }
        set(value) = mutate("LogRecord.eventName failed") {
            eventNameImpl = value
        }

    private val attrs by lazy {
        AttributesModel(
            attributeLimit = logRecordLimits.attributeCountLimit ?: DEFAULT_ATTRIBUTE_LIMIT,
            attributeValueLengthLimit = logRecordLimits.attributeValueLengthLimit
                ?: DEFAULT_ATTRIBUTE_VALUE_LENGTH_LIMIT,
            attrs = mutableMapOf(),
        )
    }

    override val attributes: Map<String, Any>
        get() = lock.read {
            attrs.attributes
        }

    override val droppedAttributesCount: Int
        get() = lock.read {
            attrs.droppedAttributesCount
        }

    private inline fun mutateAttribute(details: String, action: () -> Unit) {
        var dropped = false
        mutate(details) {
            val before = attrs.droppedAttributesCount
            action()
            dropped = attrs.droppedAttributesCount != before
        }
        if (dropped) {
            sdkErrorHandler.reportLimitDrop(limitDropReported, "LogRecord.setAttribute", "log record", "Attribute")
        }
    }

    private inline fun setCopiedAttribute(key: String, details: String, copy: (Int) -> AttributeValue) {
        var lengthLimit: Int? = null
        mutateAttribute(details) {
            if (attrs.canSetOrDrop(key)) {
                lengthLimit = attrs.lengthLimit
            }
        }
        val limit = lengthLimit ?: return
        val copied = sdkErrorHandler.guardOrDefault(null, details) { copy(limit) } ?: return
        mutateAttribute(details) { attrs.set(key, copied) }
    }

    override fun setBooleanAttribute(key: String, value: Boolean) {
        mutateAttribute("LogRecord.setBooleanAttribute failed") {
            attrs.setBooleanAttribute(key, value)
        }
    }

    override fun setStringAttribute(key: String, value: String) {
        mutateAttribute("LogRecord.setStringAttribute failed") {
            attrs.setStringAttribute(key, value)
        }
    }

    override fun setLongAttribute(key: String, value: Long) {
        mutateAttribute("LogRecord.setLongAttribute failed") {
            attrs.setLongAttribute(key, value)
        }
    }

    override fun setDoubleAttribute(key: String, value: Double) {
        mutateAttribute("LogRecord.setDoubleAttribute failed") {
            attrs.setDoubleAttribute(key, value)
        }
    }

    override fun setBooleanListAttribute(
        key: String,
        value: List<Boolean>
    ) {
        setCopiedAttribute(key, "LogRecord.setBooleanListAttribute failed") {
            AttributeValue.BoolList(value)
        }
    }

    override fun setStringListAttribute(
        key: String,
        value: List<String>
    ) {
        setCopiedAttribute(key, "LogRecord.setStringListAttribute failed") {
            AttributeValue.StrList(value, it)
        }
    }

    override fun setLongListAttribute(
        key: String,
        value: List<Long>
    ) {
        setCopiedAttribute(key, "LogRecord.setLongListAttribute failed") {
            AttributeValue.LongList(value)
        }
    }

    override fun setDoubleListAttribute(
        key: String,
        value: List<Double>
    ) {
        setCopiedAttribute(key, "LogRecord.setDoubleListAttribute failed") {
            AttributeValue.DoubleList(value)
        }
    }

    override fun setByteArrayAttribute(key: String, value: ByteArray) {
        mutateAttribute("LogRecord.setByteArrayAttribute failed") {
            attrs.setByteArrayAttribute(key, value)
        }
    }

    override fun setAnyValueAttribute(key: String, value: AnyValue) {
        setCopiedAttribute(key, "LogRecord.setAnyValueAttribute failed") {
            AttributeValue.Value(value, it)
        }
    }

    override fun removeAttribute(key: String) {
        mutate("LogRecord.removeAttribute failed") {
            attrs.removeAttribute(key)
        }
    }

    /**
     * Takes the snapshot under a single read lock so that the returned [LogRecordData] is internally
     * consistent.
     */
    override fun toLogRecordData(): LogRecordData = lock.read {
        LogRecordDataImpl(
            timestampImpl,
            observedTimestampImpl,
            severityNumberImpl,
            severityTextImpl,
            bodyImpl,
            eventNameImpl,
            spanContextImpl,
            attrs.attributes,
            resource,
            instrumentationScopeInfo,
            attrs.droppedAttributesCount
        )
    }
}

private const val BODY_ERROR = "LogRecord.body failed"
