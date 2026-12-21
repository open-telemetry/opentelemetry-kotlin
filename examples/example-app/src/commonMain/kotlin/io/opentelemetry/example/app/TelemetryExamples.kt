@file:OptIn(ExperimentalApi::class, IncubatingApi::class)

package io.opentelemetry.example.app

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.logging.Logger
import io.opentelemetry.kotlin.logging.SeverityNumber
import io.opentelemetry.kotlin.semconv.DbAttributes
import io.opentelemetry.kotlin.semconv.ErrorAttributes
import io.opentelemetry.kotlin.semconv.ExceptionAttributes
import io.opentelemetry.kotlin.semconv.HttpAttributes
import io.opentelemetry.kotlin.semconv.IncubatingApi
import io.opentelemetry.kotlin.semconv.ServerAttributes
import io.opentelemetry.kotlin.semconv.UrlAttributes
import io.opentelemetry.kotlin.semconv.UserAttributes
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.Tracer

/**
 * Runs platform-independent examples demonstrating how to use opentelemetry-kotlin's API.
 * Telemetry is exported to [url] via OTLP/HTTP, and the SDK reports its own errors to
 * [sdkErrorHandler] (or to the platform log if it is null).
 */
suspend fun runAllExamples(
    platform: String,
    url: String = AppConfig.url,
    sdkErrorHandler: SdkErrorHandler? = null,
): ExampleRunResult {
    println("=== OpenTelemetry Kotlin Example ($platform) ===")
    println()
    println("Telemetry will be exported to: $url")
    println()

    val otel = initializeOtelSdk(url, sdkErrorHandler)
    val tracer = otel.tracerProvider.getTracer(AppConfig.APP_NAME)
    val logger = otel.loggerProvider.getLogger(AppConfig.APP_NAME)

    demonstrateBasicSpan(tracer)
    demonstrateComplexSpan(tracer)
    demonstrateSpanNesting(tracer)
    demonstrateBasicLogging(logger)
    demonstrateComplexLogging(logger)

    // flush all pending telemetry before terminating
    val result = ExampleRunResult(forceFlush = otel.forceFlush(), shutdown = otel.shutdown())
    println(result)
    return result
}

/**
 * Results of flushing and shutting down the SDK at the end of [runAllExamples].
 */
data class ExampleRunResult(val forceFlush: OperationResultCode, val shutdown: OperationResultCode) {

    val succeeded: Boolean
        get() = forceFlush == OperationResultCode.Success && shutdown == OperationResultCode.Success

    override fun toString(): String = "forceFlush: ${forceFlush.describe()}, shutdown: ${shutdown.describe()}"

    private fun OperationResultCode.describe(): String = when (this) {
        OperationResultCode.Success -> "success"
        OperationResultCode.Timeout -> "timeout"
        is OperationResultCode.Failure -> "failure"
    }
}

/**
 * Creates a basic span with no attributes.
 */
private fun demonstrateBasicSpan(tracer: Tracer) {
    val span = tracer.startSpan("basic-span")
    span.end()
}

/**
 * Creates a complex span with attributes and events.
 */
private fun demonstrateComplexSpan(tracer: Tracer) {
    val span = tracer.startSpan(
            name = "http-request",
            spanKind = SpanKind.CLIENT,
            action = {
                setStringAttribute(HttpAttributes.HTTP_REQUEST_METHOD, "GET")
                setStringAttribute(UrlAttributes.URL_FULL, "https://api.example.com/users/123")
                setStringAttribute(ServerAttributes.SERVER_ADDRESS, "api.example.com")
                setLongAttribute(ServerAttributes.SERVER_PORT, 443L)
            })

    // Add an event to mark when the request started
    span.addEvent("request-started")

    // Add more attributes during span lifetime
    span.setLongAttribute(HttpAttributes.HTTP_RESPONSE_STATUS_CODE, 200L)

    // Add an event with attributes
    span.addEvent(name = "response-received") {
        setBooleanAttribute("success", true)
        setLongAttribute("bytes_received", 1234L)
    }

    span.end()
}

/**
 * Creates nested spans that represent parent-child relationships.
 */
private fun demonstrateSpanNesting(tracer: Tracer) {
    val parentSpan = tracer.startSpan(
        "parent-operation",
        null,
        SpanKind.INTERNAL,
        0
    ) { setStringAttribute("operation.type", "database-transaction") }
    val parentContext = Span.storeInContext(Context.current(), parentSpan)

    // Create first child span (database query)
    val childSpan1 =
        tracer.startSpan(
            name = "database-query",
            parentContext = parentContext,
            spanKind = SpanKind.INTERNAL,
            action = {
                setStringAttribute(DbAttributes.DB_SYSTEM_NAME, "postgresql")
                setStringAttribute(DbAttributes.DB_QUERY_TEXT, "SELECT * FROM users WHERE id = ?")
                setStringAttribute(DbAttributes.DB_COLLECTION_NAME, "users")
            })
    childSpan1.end()

    // Create second child span (cache lookup)
    val childSpan2 = tracer.startSpan(
        "cache-lookup",
        parentContext,
        SpanKind.INTERNAL,
        0
    ) { setStringAttribute("cache.type", "redis") }
    childSpan2.end()

    parentSpan.end()
}

/**
 * Emits a basic log.
 */
private fun demonstrateBasicLogging(logger: Logger) {
    logger.emit("Application started successfully")
}

/**
 * Emits complex logs.
 */
private fun demonstrateComplexLogging(logger: Logger) {
    // Info log
    logger.emit(
        body = "User authentication successful",
        severityNumber = SeverityNumber.INFO,
        severityText = "INFO",
        attributes = {
            setStringAttribute(UserAttributes.USER_ID, "user-123")
            setStringAttribute("auth.method", "oauth2")
        })

    // Warning log
    logger.emit(
        body = "Request rate limit approaching threshold",
        severityNumber = SeverityNumber.WARN,
        severityText = "WARN",
        attributes = {
            setStringAttribute("component", "rate-limiter")
            setDoubleAttribute("usage_percentage", 95.0)
        })

    // Error log
    logger.emit(
        body = "Failed to connect to database",
        severityNumber = SeverityNumber.ERROR,
        severityText = "ERROR",
        attributes = {
            setStringAttribute(ErrorAttributes.ERROR_TYPE, "DatabaseConnectionError")
            setStringAttribute(ExceptionAttributes.EXCEPTION_MESSAGE, "Connection timeout after 30s")
            setStringAttribute("db.host", "db.example.com")
        })
}
