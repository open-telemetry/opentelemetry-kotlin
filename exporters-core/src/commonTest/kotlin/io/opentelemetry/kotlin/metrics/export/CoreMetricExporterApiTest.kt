package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.export.FakeExportConfig
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class CoreMetricExporterApiTest {

    private val handler = FakeSdkErrorHandler()
    private val config = FakeExportConfig(sdkErrorHandler = handler)
    private val batch = listOf(FakeMetricData())

    @Test
    fun compositeWithoutExportersIsTheNoopExporter() {
        assertSame(NoopMetricExporter, config.compositeMetricExporter())
    }

    @Test
    fun compositeWithoutExportersReportsApiMisuse() {
        config.compositeMetricExporter()
        val misuse = handler.apiMisuses.single()
        assertEquals("ExportConfigDsl.compositeMetricExporter", misuse.api)
        assertEquals(SdkErrorSeverity.WARNING, misuse.severity)
        assertTrue(misuse.message.isNotBlank())
        assertEquals(1, handler.errors.size)
    }

    @Test
    fun compositeWithExportersDelegatesToAllOfThem() = runTest {
        val a = FakeMetricExporter(id = "a")
        val b = FakeMetricExporter(id = "b")
        val exporter = config.compositeMetricExporter(a, b)
        assertEquals(OperationResultCode.Success, exporter.export(batch))
        assertEquals(1, a.exportCalls.size)
        assertEquals(1, b.exportCalls.size)
        assertFalse(handler.hasErrors())
    }

    @Test
    fun throwingExporterIsReportedToTheConfigsErrorHandler() = runTest {
        val bad = FakeMetricExporter(exportReturnValue = { throw IllegalStateException("boom") })
        val good = FakeMetricExporter()
        val exporter = config.compositeMetricExporter(bad, good)
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertEquals(1, handler.userCodeErrors.size)
        assertEquals(1, good.exportCalls.size)
    }

    @Test
    fun aSingleExporterIsGuardedToo() = runTest {
        val bad = FakeMetricExporter(exportReturnValue = { throw IllegalStateException("boom") })
        assertEquals(OperationResultCode.Failure, config.compositeMetricExporter(bad).export(batch))
        assertEquals(1, handler.userCodeErrors.size)

        val ok = FakeMetricExporter()
        val exporter = config.compositeMetricExporter(ok)
        exporter.shutdown()
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertTrue(ok.exportCalls.isEmpty())
    }
}
