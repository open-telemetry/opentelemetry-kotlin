package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

internal class NoopMetricExporterTest {

    @Test
    fun exportFailsBecauseNothingWasExported() = runTest {
        assertEquals(OperationResultCode.Failure, NoopMetricExporter.export(listOf(FakeMetricData())))
        assertEquals(OperationResultCode.Failure, NoopMetricExporter.export(emptyList()))
    }

    @Test
    fun flushAndShutdownSucceed() = runTest {
        assertEquals(OperationResultCode.Success, NoopMetricExporter.forceFlush())
        assertEquals(OperationResultCode.Success, NoopMetricExporter.shutdown())
        assertEquals(OperationResultCode.Success, NoopMetricExporter.forceFlush())
    }
}
