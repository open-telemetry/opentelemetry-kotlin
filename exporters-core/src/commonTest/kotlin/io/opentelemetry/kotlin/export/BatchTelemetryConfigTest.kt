package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds

internal class BatchTelemetryConfigTest {

    @Test
    fun testDefaults() {
        val cfg = BatchTelemetryConfig(sdkErrorHandler = NoopSdkErrorHandler)
        assertEquals(BatchTelemetryDefaults.MAX_QUEUE_SIZE, cfg.maxQueueSize)
        assertEquals(BatchTelemetryDefaults.SPAN_SCHEDULE_DELAY_MS.milliseconds, cfg.scheduleDelay)
        assertEquals(BatchTelemetryDefaults.EXPORT_TIMEOUT_MS.milliseconds, cfg.exportTimeout)
        assertEquals(BatchTelemetryDefaults.MAX_EXPORT_BATCH_SIZE, cfg.maxExportBatchSize)
        assertEquals(BatchTelemetryDefaults.FORCE_FLUSH_TIMEOUT_MS.milliseconds, cfg.forceFlushTimeout)
    }

    @Test
    fun testInvalidConfigDoesNotThrow() {
        val handler = FakeSdkErrorHandler()
        val cfg = BatchTelemetryConfig(
            maxQueueSize = -1,
            scheduleDelay = (-1).milliseconds,
            exportTimeout = (-1).milliseconds,
            maxExportBatchSize = -1,
            forceFlushTimeout = (-1).milliseconds,
            sdkErrorHandler = handler,
        )
        assertEquals(5, handler.apiMisuses.size)
        val default = BatchTelemetryConfig(sdkErrorHandler = NoopSdkErrorHandler)
        assertEquals(default.maxQueueSize, cfg.maxQueueSize)
        assertEquals(default.scheduleDelay, cfg.scheduleDelay)
        assertEquals(default.exportTimeout, cfg.exportTimeout)
        assertEquals(default.maxExportBatchSize, cfg.maxExportBatchSize)
        assertEquals(default.forceFlushTimeout, cfg.forceFlushTimeout)
    }

    @Test
    fun testZeroQueueBatchAndForceFlushFallBackToDefaults() {
        val handler = FakeSdkErrorHandler()
        val cfg = BatchTelemetryConfig(
            maxQueueSize = 0,
            maxExportBatchSize = 0,
            forceFlushTimeout = Duration.ZERO,
            sdkErrorHandler = handler,
        )
        assertEquals(3, handler.apiMisuses.size)
        assertEquals(BatchTelemetryDefaults.MAX_QUEUE_SIZE, cfg.maxQueueSize)
        assertEquals(BatchTelemetryDefaults.MAX_EXPORT_BATCH_SIZE, cfg.maxExportBatchSize)
        assertEquals(BatchTelemetryDefaults.FORCE_FLUSH_TIMEOUT_MS.milliseconds, cfg.forceFlushTimeout)
    }

    @Test
    fun testMaxExportBatchSizeCappedToQueueSize() {
        val handler = FakeSdkErrorHandler()
        val cfg = BatchTelemetryConfig(
            maxQueueSize = 10,
            maxExportBatchSize = 100,
            sdkErrorHandler = handler,
        )
        assertEquals(1, handler.apiMisuses.size)
        assertEquals(10, cfg.maxExportBatchSize)
        assertEquals(10, cfg.maxQueueSize)
    }

    @Test
    fun testZeroExportTimeoutMeansNoLimit() {
        val handler = FakeSdkErrorHandler()
        val cfg = BatchTelemetryConfig(
            exportTimeout = Duration.ZERO,
            sdkErrorHandler = handler,
        )
        assertTrue(handler.apiMisuses.isEmpty())
        assertEquals(Duration.INFINITE, cfg.exportTimeout)
    }

    @Test
    fun testSubMillisecondDurationsRetainPrecision() {
        val handler = FakeSdkErrorHandler()
        val cfg = BatchTelemetryConfig(
            scheduleDelay = 500.microseconds,
            exportTimeout = 750.microseconds,
            forceFlushTimeout = 900.microseconds,
            sdkErrorHandler = handler,
        )

        assertTrue(handler.apiMisuses.isEmpty())
        assertEquals(500.microseconds, cfg.scheduleDelay)
        assertEquals(750.microseconds, cfg.exportTimeout)
        assertEquals(900.microseconds, cfg.forceFlushTimeout)
    }

    @Test
    fun testNegativeSubMillisecondDurationFallsBackToDefault() {
        val handler = FakeSdkErrorHandler()
        val cfg = BatchTelemetryConfig(
            scheduleDelay = (-500).microseconds,
            exportTimeout = (-750).microseconds,
            forceFlushTimeout = (-900).microseconds,
            sdkErrorHandler = handler,
        )

        assertEquals(3, handler.apiMisuses.size)
        assertEquals(BatchTelemetryDefaults.SPAN_SCHEDULE_DELAY_MS.milliseconds, cfg.scheduleDelay)
        assertEquals(BatchTelemetryDefaults.EXPORT_TIMEOUT_MS.milliseconds, cfg.exportTimeout)
        assertEquals(BatchTelemetryDefaults.FORCE_FLUSH_TIMEOUT_MS.milliseconds, cfg.forceFlushTimeout)
    }

    @Test
    fun testZeroScheduleDelayMeansImmediate() {
        val handler = FakeSdkErrorHandler()
        val cfg = BatchTelemetryConfig(
            scheduleDelay = Duration.ZERO,
            sdkErrorHandler = handler,
        )
        assertTrue(handler.apiMisuses.isEmpty())
        assertEquals(Duration.ZERO, cfg.scheduleDelay)
    }

    @Test
    fun testSignalSpecificDefaultScheduleDelay() {
        val handler = FakeSdkErrorHandler()
        val cfg = BatchTelemetryConfig(
            scheduleDelay = (-1).milliseconds,
            defaultScheduleDelay = BatchTelemetryDefaults.LOG_SCHEDULE_DELAY_MS.milliseconds,
            sdkErrorHandler = handler,
        )
        assertEquals(1, handler.apiMisuses.size)
        assertEquals(BatchTelemetryDefaults.LOG_SCHEDULE_DELAY_MS.milliseconds, cfg.scheduleDelay)
    }
}
