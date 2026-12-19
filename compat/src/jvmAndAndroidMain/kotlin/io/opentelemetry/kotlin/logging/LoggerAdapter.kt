package io.opentelemetry.kotlin.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.aliases.OtelJavaLogger
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.compatAttributes
import io.opentelemetry.kotlin.attributes.setExceptionAttributes
import io.opentelemetry.kotlin.attributes.toOtelJavaValue
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.toOtelJavaContext
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.logging.export.LogRecordProcessor
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalApi::class)
internal class LoggerAdapter(
    private val impl: OtelJavaLogger,
    private val sdkErrorHandler: SdkErrorHandler,
    private val scope: InstrumentationScopeInfo? = null,
    private val processor: LogRecordProcessor? = null,
) : Logger {

    override fun enabled(
        context: Context?,
        severityNumber: SeverityNumber?,
        eventName: String?,
    ): Boolean = sdkErrorHandler.sdkGuardOrDefault(false, "Logger.enabled failed") {
        // eventName has no equivalent in opentelemetry-java, so only the Kotlin processor sees it
        val severity = (severityNumber ?: SeverityNumber.UNKNOWN).toOtelJavaSeverityNumber()
        val javaEnabled = when (context) {
            null -> impl.isEnabled(severity)
            else -> impl.isEnabled(severity, context.toOtelJavaContext())
        }
        javaEnabled && processorEnabled(context, severityNumber, eventName)
    }

    /**
     * opentelemetry-java has no processor hook for `isEnabled`, so the Kotlin processor configured
     * through `export { }` is asked directly. A processor that throws is reported and treated as
     * enabled, as in the Kotlin SDK.
     */
    private fun processorEnabled(
        context: Context?,
        severityNumber: SeverityNumber?,
        eventName: String?,
    ): Boolean {
        val processor = processor ?: return true
        val scope = scope ?: return true
        return sdkErrorHandler.guardOrDefault(true, "LogRecordProcessor.enabled failed") {
            processor.enabled(context ?: Context.current(), scope, severityNumber, eventName)
        }
    }

    override fun emit(
        body: Any?,
        eventName: String?,
        timestamp: Long,
        observedTimestamp: Long,
        context: Context?,
        severityNumber: SeverityNumber?,
        severityText: String?,
        exception: Throwable?,
        attributes: (AttributesMutator.() -> Unit)?
    ) {
        sdkErrorHandler.sdkGuard("Logger.emit failed") {
            processTelemetry(
                eventName = eventName,
                body = body,
                timestamp = timestamp,
                observedTimestamp = observedTimestamp,
                context = context,
                severityNumber = severityNumber,
                severityText = severityText,
                exception = exception,
                attributes = attributes
            )
        }
    }

    private fun processTelemetry(
        eventName: String?,
        body: Any?,
        timestamp: Long,
        observedTimestamp: Long,
        context: Context?,
        severityNumber: SeverityNumber?,
        severityText: String?,
        exception: Throwable?,
        attributes: (AttributesMutator.() -> Unit)?
    ) {
        val builder = impl.logRecordBuilder()

        val otelJavaBody = sdkErrorHandler.guardOrDefault(null, "LogRecord.body failed") {
            body?.toOtelJavaValue()
        }
        if (otelJavaBody != null) {
            builder.setBody(otelJavaBody)
        }
        if (eventName != null) {
            builder.setEventName(eventName)
        }
        if (timestamp > 0) {
            builder.setTimestamp(timestamp, TimeUnit.NANOSECONDS)
        }
        if (observedTimestamp > 0) {
            builder.setObservedTimestamp(observedTimestamp, TimeUnit.NANOSECONDS)
        }
        if (context != null) {
            builder.setContext(context.toOtelJavaContext())
        }
        if (severityNumber != null) {
            builder.setSeverity(severityNumber.toOtelJavaSeverityNumber())
        }
        if (severityText != null) {
            builder.setSeverityText(severityText)
        }

        // Process user attributes first so they take precedence for attribute count limit
        // and are not overwritten by exception-derived attributes.
        val container = compatAttributes {
            attributes?.invoke(this)
            exception?.let { setExceptionAttributes(it) }
        }
        if (exception != null || attributes != null) {
            builder.setAllAttributes(container.otelJavaAttributes())
        }
        builder.emit()
    }
}
