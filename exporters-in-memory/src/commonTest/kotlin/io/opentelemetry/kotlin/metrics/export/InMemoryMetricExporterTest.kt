package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.init.ExportConfigDsl
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class InMemoryMetricExporterTest {

    private val fakeTelemetry = listOf(FakeMetricData())
    private lateinit var exporter: InMemoryMetricExporter

    @BeforeTest
    fun setUp() {
        exporter = InMemoryMetricExporterImpl()
    }

    @Test
    fun testExporterShutdown() = runTest {
        assertEquals(OperationResultCode.Success, exporter.shutdown())
    }

    @Test
    fun testExporterForceFlush() = runTest {
        assertEquals(OperationResultCode.Success, exporter.forceFlush())
    }

    @Test
    fun testExport() = runTest {
        exporter.export(fakeTelemetry)
        assertEquals(fakeTelemetry, exporter.exportedMetrics)
    }

    @Test
    fun testExportedMetricsAreSnapshots() = runTest {
        exporter.export(fakeTelemetry)
        val firstSnapshot = exporter.exportedMetrics

        exporter.export(fakeTelemetry)

        assertEquals(fakeTelemetry, firstSnapshot)
        assertEquals(fakeTelemetry + fakeTelemetry, exporter.exportedMetrics)
    }

    @Test
    fun testResetClearsTelemetryAndAllowsFurtherExports() = runTest {
        exporter.export(fakeTelemetry)
        val snapshot = exporter.exportedMetrics

        exporter.reset()

        assertTrue(exporter.exportedMetrics.isEmpty())
        assertEquals(fakeTelemetry, snapshot)
        assertEquals(OperationResultCode.Success, exporter.export(fakeTelemetry))
        assertEquals(fakeTelemetry, exporter.exportedMetrics)
    }

    @Test
    fun testResetIsIdempotent() {
        exporter.reset()
        exporter.reset()
        assertTrue(exporter.exportedMetrics.isEmpty())
    }

    @Test
    fun testResetAfterShutdownDoesNotReactivateExporter() = runTest {
        exporter.export(fakeTelemetry)
        exporter.shutdown()

        exporter.reset()

        assertTrue(exporter.exportedMetrics.isEmpty())
        assertEquals(OperationResultCode.Failure, exporter.export(fakeTelemetry))
        assertTrue(exporter.exportedMetrics.isEmpty())
    }

    @Test
    fun testExportReturnsFailureAfterShutdown() = runTest {
        exporter.shutdown()
        val result = exporter.export(fakeTelemetry)
        assertEquals(OperationResultCode.Failure, result)
        assertTrue(exporter.exportedMetrics.isEmpty())
    }

    @Test
    fun testShutdownReturnsSuccessOnSecondCall() = runTest {
        assertEquals(OperationResultCode.Success, exporter.shutdown())
        assertEquals(OperationResultCode.Success, exporter.shutdown())
    }

    @Test
    fun testForceFlushWorksAfterShutdown() = runTest {
        exporter.shutdown()
        assertEquals(OperationResultCode.Success, exporter.forceFlush())
    }

    @Test
    fun testDefaultAggregationTemporality() {
        InstrumentKind.entries.forEach { kind ->
            assertEquals(AggregationTemporality.CUMULATIVE, exporter.aggregationTemporality(kind))
        }
    }

    @Test
    fun testCustomAggregationTemporality() {
        val customExporter = InMemoryMetricExporterImpl(
            aggregationTemporality = { kind ->
                if (kind == InstrumentKind.COUNTER) {
                    AggregationTemporality.DELTA
                } else {
                    AggregationTemporality.CUMULATIVE
                }
            }
        )
        assertEquals(AggregationTemporality.DELTA, customExporter.aggregationTemporality(InstrumentKind.COUNTER))
        assertEquals(AggregationTemporality.CUMULATIVE, customExporter.aggregationTemporality(InstrumentKind.GAUGE))
    }

    @Test
    fun testDefaultAggregation() {
        InstrumentKind.entries.forEach { kind ->
            assertEquals(DefaultAggregation.DEFAULT, exporter.defaultAggregation(kind))
        }
    }

    @Test
    fun testCustomDefaultAggregation() {
        val customExporter = InMemoryMetricExporterImpl(
            defaultAggregation = { kind ->
                if (kind == InstrumentKind.HISTOGRAM) {
                    DefaultAggregation.DROP
                } else {
                    DefaultAggregation.DEFAULT
                }
            }
        )
        assertEquals(DefaultAggregation.DROP, customExporter.defaultAggregation(InstrumentKind.HISTOGRAM))
        assertEquals(DefaultAggregation.DEFAULT, customExporter.defaultAggregation(InstrumentKind.COUNTER))
    }

    @Test
    fun testDslGuardsThrowingSelectors() {
        val errorHandler = FakeSdkErrorHandler()
        val dsl = object : ExportConfigDsl {
            override val clock = FakeClock()
            override val sdkErrorHandler = errorHandler
        }
        val guardedExporter = dsl.inMemoryMetricExporter(
            aggregationTemporality = { error("temporality boom") },
            defaultAggregation = { error("aggregation boom") },
        )

        assertEquals(
            AggregationTemporality.CUMULATIVE,
            guardedExporter.aggregationTemporality(InstrumentKind.COUNTER),
        )
        assertEquals(
            DefaultAggregation.DEFAULT,
            guardedExporter.defaultAggregation(InstrumentKind.COUNTER),
        )
        assertEquals(2, errorHandler.userCodeErrors.size)
    }
}
