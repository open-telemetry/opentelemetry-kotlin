package io.opentelemetry.kotlin.factory

import io.opentelemetry.kotlin.ReportOnce
import io.opentelemetry.kotlin.aliases.OtelJavaIdGenerator
import io.opentelemetry.kotlin.aliases.OtelJavaSpanId
import io.opentelemetry.kotlin.aliases.OtelJavaTraceId
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.error.reportUserCodeError
import io.opentelemetry.kotlin.propagation.utils.isValidSpanIdBytes
import io.opentelemetry.kotlin.propagation.utils.isValidTraceIdBytes

/**
 * Wraps a user-supplied [IdGenerator] so one that throws or returns invalid IDs cannot destabilize
 * the SDK. Invalid IDs and exceptions are reported once each per member to [sdkErrorHandler],
 * and the fallback generator's ID is used instead.
 *
 * It is also the [OtelJavaIdGenerator] handed to the Java SDK. A [delegate] that implements
 * [OtelJavaIdGenerator] itself is read through that interface, exactly as it would be unwrapped;
 * any other is adapted from its byte-array methods.
 */
internal class GuardedCompatIdGenerator(
    private val delegate: IdGenerator,
    private val sdkErrorHandler: SdkErrorHandler,
    private val fallback: IdGenerator = CompatIdGenerator(),
) : IdGenerator, OtelJavaIdGenerator {

    private val javaDelegate: OtelJavaIdGenerator =
        delegate as? OtelJavaIdGenerator ?: OtelJavaIdGeneratorAdapter(delegate)

    private val spanIdBytesFailure = ReportOnce()
    private val traceIdBytesFailure = ReportOnce()
    private val randomTraceIdsPropertyFailure = ReportOnce()
    private val spanIdFailure = ReportOnce()
    private val traceIdFailure = ReportOnce()
    private val randomTraceIdsFailure = ReportOnce()
    private val invalidSpanIdBytes = ReportOnce()
    private val invalidTraceIdBytes = ReportOnce()
    private val invalidSpanId = ReportOnce()
    private val invalidTraceId = ReportOnce()

    override fun generateSpanIdBytes(): ByteArray =
        guardId(
            "generateSpanIdBytes",
            invalidSpanIdBytes,
            spanIdBytesFailure,
            fallback::generateSpanIdBytes,
            ByteArray::isValidSpanIdBytes,
            delegate::generateSpanIdBytes,
        )

    override fun generateTraceIdBytes(): ByteArray =
        guardId(
            "generateTraceIdBytes",
            invalidTraceIdBytes,
            traceIdBytesFailure,
            fallback::generateTraceIdBytes,
            ByteArray::isValidTraceIdBytes,
            delegate::generateTraceIdBytes,
        )

    override val generatesRandomTraceIds: Boolean
        get() = guard(
            "generatesRandomTraceIds",
            randomTraceIdsPropertyFailure,
            { false },
            delegate::generatesRandomTraceIds,
        )

    override fun generateSpanId(): String =
        guardId(
            "generateSpanId",
            invalidSpanId,
            spanIdFailure,
            { fallback.generateSpanIdBytes().toHexString() },
            OtelJavaSpanId::isValid,
            javaDelegate::generateSpanId,
        )

    override fun generateTraceId(): String =
        guardId(
            "generateTraceId",
            invalidTraceId,
            traceIdFailure,
            { fallback.generateTraceIdBytes().toHexString() },
            OtelJavaTraceId::isValid,
            javaDelegate::generateTraceId,
        )

    override fun generatesRandomTraceIds(): Boolean =
        guard("generatesRandomTraceIds", randomTraceIdsFailure, { false }, javaDelegate::generatesRandomTraceIds)

    private inline fun <T> guardId(
        member: String,
        invalid: ReportOnce,
        failure: ReportOnce,
        fallback: () -> T,
        isValid: (T) -> Boolean,
        action: () -> T,
    ): T = guard(member, failure, fallback) {
        val id = action()
        if (isValid(id)) {
            id
        } else {
            if (invalid.tryAcquire()) {
                sdkErrorHandler.reportError(
                    SdkError.ApiMisuse(
                        api = "IdGenerator",
                        message = "IdGenerator.$member returned an invalid ID, using fallback. " +
                            "Later invalid IDs from this member are not reported.",
                        severity = SdkErrorSeverity.WARNING,
                    )
                )
            }
            fallback()
        }
    }

    private inline fun <T> guard(
        member: String,
        failure: ReportOnce,
        fallback: () -> T,
        action: () -> T,
    ): T = try {
        action()
    } catch (exc: Throwable) {
        sdkErrorHandler.reportUserCodeError(
            exc,
            "IdGenerator.$member failed, using fallback. Later failures are not reported.",
            failure,
        )
        fallback()
    }
}

/**
 * Wraps [this] when it is user-supplied, so its failures are reported rather than escaping into
 * the Java SDK. Generators the SDK itself adapted are returned unwrapped.
 */
internal fun IdGenerator.guarded(sdkErrorHandler: SdkErrorHandler): IdGenerator = when (this) {
    is CompatIdGenerator, is GuardedCompatIdGenerator -> this
    else -> GuardedCompatIdGenerator(this, sdkErrorHandler)
}
