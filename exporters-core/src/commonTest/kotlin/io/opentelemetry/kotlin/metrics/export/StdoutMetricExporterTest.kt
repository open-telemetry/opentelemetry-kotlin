package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.export.FakeExportConfig
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.FakeLongGaugeData
import io.opentelemetry.kotlin.metrics.data.FakeLongPoint
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import io.opentelemetry.kotlin.resource.FakeResource
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class StdoutMetricExporterTest {

    private val exportConfig = FakeExportConfig()

    @Test
    fun testExportMetric() = runTest {
        val output = mutableListOf<String>()
        val exporter = exportConfig.stdoutMetricExporter(output::add)

        val metric = FakeMetricData(
            name = "test.counter",
            description = "A test counter",
            unit = "1",
            resource = FakeResource(attributes = mapOf("service.name" to "test-service")),
            instrumentationScopeInfo = FakeInstrumentationScopeInfo(
                name = "io.opentelemetry.test",
                version = "1.0.0",
            ),
            data = FakeLongGaugeData(
                points = listOf(
                    FakeLongPoint(
                        value = 42L,
                        startEpochNanos = 1000L,
                        epochNanos = 2000L,
                        attributes = mapOf("env" to "prod"),
                    )
                )
            ),
        )

        val result = exporter.export(listOf(metric))
        assertEquals(OperationResultCode.Success, result)
        assertEquals(1, output.size)

        val text = output.single()
        assertTrue(text.contains("Metric: test.counter (1)"))
        assertTrue(text.contains("Description: A test counter"))
        assertTrue(text.contains("Type: Gauge"))
        assertTrue(text.contains("value=42"))
        assertTrue(text.contains("service.name: test-service"))
        assertTrue(text.contains("InstrumentationScope: io.opentelemetry.test (1.0.0)"))
    }

    @Test
    fun testExportAfterShutdownReturnsFailure() = runTest {
        val output = mutableListOf<String>()
        val exporter = exportConfig.stdoutMetricExporter(output::add)

        assertEquals(OperationResultCode.Success, exporter.forceFlush())
        assertEquals(OperationResultCode.Success, exporter.shutdown())
        assertEquals(OperationResultCode.Failure, exporter.export(listOf(FakeMetricData())))
        assertTrue(output.isEmpty())
    }

    @Test
    fun testExportHandlesLoggerException() = runTest {
        val errorHandler = FakeSdkErrorHandler()
        val exporter = FakeExportConfig(sdkErrorHandler = errorHandler).stdoutMetricExporter {
            error("boom")
        }

        val result = exporter.export(listOf(FakeMetricData()))
        assertEquals(OperationResultCode.Failure, result)
        assertEquals(1, errorHandler.errors.size)
    }
}
