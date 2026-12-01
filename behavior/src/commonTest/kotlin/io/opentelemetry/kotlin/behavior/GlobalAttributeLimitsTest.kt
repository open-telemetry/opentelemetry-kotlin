package io.opentelemetry.kotlin.behavior

import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import io.opentelemetry.kotlin.behavior.logging.LoggerProviderBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanLimitsBehavior
import io.opentelemetry.kotlin.behavior.tracing.TracerProviderBehavior
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class GlobalAttributeLimitsTest {

    private val resolver = BehaviorResolverImpl()

    @Test
    fun globalLimitsReachBothSignalsWhenNeitherIsConfigured() {
        val resolved = resolve(AttributeLimitsBehavior(attributeCountLimit = 64, attributeValueLengthLimit = 8))
        assertEquals(64, resolved.tracerProvider?.spanLimits?.attributeCountLimit)
        assertEquals(8, resolved.tracerProvider?.spanLimits?.attributeValueLengthLimit)
        assertEquals(64, resolved.loggerProvider?.logRecordLimits?.attributeCountLimit)
        assertEquals(8, resolved.loggerProvider?.logRecordLimits?.attributeValueLengthLimit)
    }

    @Test
    fun globalLimitsReachEveryAttributeLimitOfEachSignal() {
        val resolved = resolve(
            AttributeLimitsBehavior(
                attributeCountLimit = 64,
                attributeValueLengthLimit = 8,
                attributeValueDepthLimit = 12,
            )
        )
        assertEquals(
            SpanLimitsBehavior(
                attributeCountLimit = 64,
                attributeValueLengthLimit = 8,
                attributeValueDepthLimit = 12,
                attributeCountPerEventLimit = 64,
                attributeCountPerLinkLimit = 64,
            ),
            resolved.tracerProvider?.spanLimits,
        )
        assertEquals(
            LogRecordLimitsBehavior(
                attributeCountLimit = 64,
                attributeValueLengthLimit = 8,
                attributeValueDepthLimit = 12,
            ),
            resolved.loggerProvider?.logRecordLimits,
        )
    }

    @Test
    fun signalLimitWinsOverGlobal() {
        val resolved = resolver.resolve(
            envars = null,
            declarativeFile = null,
            dsl = OpenTelemetryBehavior(
                fileFormat = OpenTelemetryBehavior.DEFAULT_FILE_FORMAT_VERSION,
                attributeLimits = AttributeLimitsBehavior(attributeCountLimit = 64),
                tracerProvider = TracerProviderBehavior(
                    spanLimits = SpanLimitsBehavior(
                        attributeCountLimit = 32,
                        attributeCountPerEventLimit = 16,
                        attributeCountPerLinkLimit = 8,
                    ),
                ),
                loggerProvider = LoggerProviderBehavior(
                    logRecordLimits = LogRecordLimitsBehavior(attributeCountLimit = 16),
                ),
            ),
        )
        assertEquals(32, resolved.tracerProvider?.spanLimits?.attributeCountLimit)
        assertEquals(16, resolved.tracerProvider?.spanLimits?.attributeCountPerEventLimit)
        assertEquals(8, resolved.tracerProvider?.spanLimits?.attributeCountPerLinkLimit)
        assertEquals(16, resolved.loggerProvider?.logRecordLimits?.attributeCountLimit)
    }

    @Test
    fun leavesNonAttributeSpanLimitsAlone() {
        val resolved = resolver.resolve(
            envars = null,
            declarativeFile = null,
            dsl = OpenTelemetryBehavior(
                fileFormat = OpenTelemetryBehavior.DEFAULT_FILE_FORMAT_VERSION,
                attributeLimits = AttributeLimitsBehavior(attributeCountLimit = 64),
                tracerProvider = TracerProviderBehavior(
                    spanLimits = SpanLimitsBehavior(linkCountLimit = 5),
                ),
            ),
        )
        val spanLimits = resolved.tracerProvider?.spanLimits
        assertEquals(5, spanLimits?.linkCountLimit)
        assertEquals(64, spanLimits?.attributeCountLimit)
        assertNull(spanLimits?.eventCountLimit)
    }

    @Test
    fun theWinningGlobalBlockIsTheOneThatApplies() {
        val resolved = resolver.resolve(
            envars = OpenTelemetryBehavior(
                fileFormat = OpenTelemetryBehavior.DEFAULT_FILE_FORMAT_VERSION,
                attributeLimits = AttributeLimitsBehavior(attributeCountLimit = 5),
            ),
            declarativeFile = null,
            dsl = OpenTelemetryBehavior(
                fileFormat = OpenTelemetryBehavior.DEFAULT_FILE_FORMAT_VERSION,
                attributeLimits = AttributeLimitsBehavior(attributeCountLimit = 50),
            ),
        )
        assertEquals(50, resolved.tracerProvider?.spanLimits?.attributeCountLimit)
        assertEquals(50, resolved.loggerProvider?.logRecordLimits?.attributeCountLimit)
    }

    @Test
    fun preservesAValueOfZero() {
        val resolved = resolve(AttributeLimitsBehavior(attributeCountLimit = 0))
        assertEquals(0, resolved.tracerProvider?.spanLimits?.attributeCountLimit)
        assertEquals(0, resolved.tracerProvider?.spanLimits?.attributeCountPerEventLimit)
        assertEquals(0, resolved.tracerProvider?.spanLimits?.attributeCountPerLinkLimit)
        assertEquals(0, resolved.loggerProvider?.logRecordLimits?.attributeCountLimit)
    }

    private fun resolve(attributeLimits: AttributeLimitsBehavior) = resolver.resolve(
        envars = null,
        declarativeFile = null,
        dsl = OpenTelemetryBehavior(
            fileFormat = OpenTelemetryBehavior.DEFAULT_FILE_FORMAT_VERSION,
            attributeLimits = attributeLimits
        ),
    )
}
