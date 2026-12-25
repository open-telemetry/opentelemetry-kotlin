package io.opentelemetry.kotlin.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaLogger
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.setExceptionAttributes
import io.opentelemetry.kotlin.attributes.toOtelJavaValue
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.toOtelJavaContext
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guard
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalApi::class)
internal class LoggerAdapter(
    private val impl: OtelJavaLogger,
    private val sdkErrorHandler: SdkErrorHandler,
) : Logger {

    override fun enabled(
        context: Context?,
        severityNumber: SeverityNumber?,
        eventName: String?,
    ): Boolean = sdkErrorHandler.sdkGuardOrDefault(false, "Logger.enabled failed") {
        // eventName has no equivalent in opentelemetry-java, so it is not taken into account
        val severity = (severityNumber ?: SeverityNumber.UNKNOWN).toOtelJavaSeverityNumber()
        when (context) {
            null -> impl.isEnabled(severity)
            else -> impl.isEnabled(severity, context.toOtelJavaContext())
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
        // and are not overwritten by exception-derived attributes. Each step is guarded on its
        // own, so a throw keeps the log with the attributes set before it.
        val container = CompatAttributesModel()
        if (attributes != null) {
            sdkErrorHandler.guard("Logger.emit attributes failed") { attributes(container) }
        }
        if (exception != null) {
            sdkErrorHandler.guard("LogRecord.exception attributes failed") { container.setExceptionAttributes(exception) }
        }
        if (exception != null || attributes != null) {
            builder.setAllAttributes(container.otelJavaAttributes())
        }
        builder.emit()
    }
}
