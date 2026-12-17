package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.aliases.OtelJavaAggregation
import io.opentelemetry.kotlin.aliases.OtelJavaAggregationTemporality
import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaCompletableResultCode
import io.opentelemetry.kotlin.aliases.OtelJavaGaugeData
import io.opentelemetry.kotlin.aliases.OtelJavaImmutableMetricData
import io.opentelemetry.kotlin.aliases.OtelJavaInstrumentType
import io.opentelemetry.kotlin.aliases.OtelJavaInstrumentationScopeInfo
import io.opentelemetry.kotlin.aliases.OtelJavaLongPointData
import io.opentelemetry.kotlin.aliases.OtelJavaMetricData
import io.opentelemetry.kotlin.aliases.OtelJavaMetricDataType
import io.opentelemetry.kotlin.aliases.OtelJavaResource
import io.opentelemetry.kotlin.aliases.OtelJavaSummaryData
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class OtelJavaMetricExporterAdapterTest {
    private val errorHandler = FakeSdkErrorHandler()
    private val resource = OtelJavaResource.builder().build()
    private val scope = OtelJavaInstrumentationScopeInfo.builder("test").build()
    private val metric = OtelJavaImmutableMetricData.createLongGauge(
        resource,
        scope,
        "converted",
        "description",
        "1",
        OtelJavaGaugeData.createLongGaugeData(listOf(OtelJavaLongPointData.create(10, 20, OtelJavaAttributes.empty(), 42)))
    )

    @Test
    fun `export converts metrics and skips unsupported summaries`() {
        val impl = FakeMetricExporter()
        val adapter = OtelJavaMetricExporterAdapter(impl, errorHandler)
        val summary = OtelJavaImmutableMetricData.createDoubleSummary(
            resource,
            scope,
            "summary",
            "",
            "",
            OtelJavaSummaryData.create(emptyList())
        )
        try {
            assertTrue(adapter.export(mutableListOf(summary, metric)).await().isSuccess)
            assertEquals("converted", impl.exportCalls.single().single().name)
            assertEquals(1, errorHandler.apiMisuses.size)
        } finally {
            adapter.shutdown().await()
        }
    }

    @Test
    fun `operation failures and timeouts are propagated`() {
        for (code in listOf(OperationResultCode.Failure, OperationResultCode.Timeout)) {
            val impl = FakeMetricExporter(
                exportReturnValue = { code },
                forceFlushReturnValue = { code },
                shutdownReturnValue = { code },
            )
            val adapter = OtelJavaMetricExporterAdapter(impl, errorHandler)
            try {
                assertFalse(adapter.export(mutableListOf(metric)).await().isSuccess)
                assertFalse(adapter.flush().await().isSuccess)
                assertEquals(1, impl.forceFlushCalls)
            } finally {
                assertFalse(adapter.shutdown().await().isSuccess)
            }
        }
        assertFalse(errorHandler.hasErrors())
    }

    @Test
    fun `exporter exceptions are reported and fail the result`() {
        val impl = FakeMetricExporter(
            exportReturnValue = { error("export") },
            forceFlushReturnValue = { error("flush") },
            shutdownReturnValue = { error("shutdown") },
        )
        val adapter = OtelJavaMetricExporterAdapter(impl, errorHandler)
        try {
            assertFalse(adapter.export(mutableListOf(metric)).await().isSuccess)
            assertFalse(adapter.flush().await().isSuccess)
        } finally {
            assertFalse(adapter.shutdown().await().isSuccess)
        }
        assertEquals(3, errorHandler.userCodeErrors.size)
    }

    @Test
    fun `conversion exceptions cannot escape export`() {
        val broken = object : OtelJavaMetricData by metric {
            override fun getType(): OtelJavaMetricDataType = error("broken metric")
        }
        val impl = FakeMetricExporter()
        val adapter = OtelJavaMetricExporterAdapter(impl, errorHandler)
        try {
            assertFalse(adapter.export(mutableListOf(broken)).await().isSuccess)
            assertTrue(impl.exportCalls.isEmpty())
            assertEquals("broken metric", errorHandler.userCodeErrors.single().cause.message)
        } finally {
            adapter.shutdown().await()
        }
    }

    @Test
    fun `operations after shutdown fail without invoking the exporter`() {
        val impl = FakeMetricExporter()
        val adapter = OtelJavaMetricExporterAdapter(impl, errorHandler)

        assertTrue(adapter.shutdown().await().isSuccess)
        assertFalse(adapter.export(mutableListOf(metric)).await().isSuccess)
        assertFalse(adapter.flush().await().isSuccess)
        assertEquals(1, impl.shutdownCalls)
        assertTrue(impl.exportCalls.isEmpty())
        assertEquals(0, impl.forceFlushCalls)
    }

    @Test
    fun `selector overrides receive the matching instrument kind`() {
        val received = mutableListOf<InstrumentKind>()
        val impl = object : MetricExporter by FakeMetricExporter() {
            override fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality {
                received.add(instrumentKind)
                return AggregationTemporality.DELTA
            }

            override fun defaultAggregation(instrumentKind: InstrumentKind): DefaultAggregation {
                received.add(instrumentKind)
                return DefaultAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM
            }
        }
        val adapter = OtelJavaMetricExporterAdapter(impl, errorHandler)
        for (type in OtelJavaInstrumentType.entries) {
            assertEquals(OtelJavaAggregationTemporality.DELTA, adapter.getAggregationTemporality(type))
            assertEquals(OtelJavaAggregation.base2ExponentialBucketHistogram(), adapter.getDefaultAggregation(type))
            val expected = InstrumentKind.valueOf(type.name)
            assertEquals(listOf(expected, expected), received.takeLast(2))
        }
        assertFalse(errorHandler.hasErrors())
    }

    @Test
    fun `default selectors use cumulative temporality and default aggregation`() {
        val adapter = OtelJavaMetricExporterAdapter(FakeMetricExporter(), errorHandler)
        assertEquals(OtelJavaAggregationTemporality.CUMULATIVE, adapter.getAggregationTemporality(OtelJavaInstrumentType.COUNTER))
        assertEquals(OtelJavaAggregation.defaultAggregation(), adapter.getDefaultAggregation(OtelJavaInstrumentType.HISTOGRAM))
    }

    @Test
    fun `selector exceptions are reported and use safe defaults`() {
        val impl = object : MetricExporter by FakeMetricExporter() {
            override fun aggregationTemporality(
                instrumentKind: InstrumentKind
            ): AggregationTemporality = error("temporality")
            override fun defaultAggregation(
                instrumentKind: InstrumentKind,
            ): DefaultAggregation = error("aggregation")
        }
        val adapter = OtelJavaMetricExporterAdapter(impl, errorHandler)
        assertEquals(OtelJavaAggregationTemporality.CUMULATIVE, adapter.getAggregationTemporality(OtelJavaInstrumentType.COUNTER))
        assertEquals(OtelJavaAggregation.defaultAggregation(), adapter.getDefaultAggregation(OtelJavaInstrumentType.HISTOGRAM))
        assertEquals(2, errorHandler.userCodeErrors.size)
    }

    private fun OtelJavaCompletableResultCode.await(): OtelJavaCompletableResultCode =
        join(5, TimeUnit.SECONDS).also { assertTrue(it.isDone, "Operation did not complete") }
}
