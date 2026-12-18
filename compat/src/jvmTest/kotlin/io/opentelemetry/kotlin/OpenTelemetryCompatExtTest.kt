package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.aliases.OtelJavaOpenTelemetry
import io.opentelemetry.kotlin.aliases.OtelJavaOpenTelemetrySdk
import io.opentelemetry.kotlin.aliases.OtelJavaSdkMeterProvider
import io.opentelemetry.kotlin.fakes.otel.java.FakeOtelJavaMetricReader
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

@OptIn(ExperimentalApi::class)
internal class OpenTelemetryCompatExtTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `toOtelJavaApi returns noop when called on noop instance`() {
        val noopKotlinInstance = NoopOpenTelemetry
        val result = noopKotlinInstance.toOtelJavaApi()
        assertSame(OtelJavaOpenTelemetry.noop(), result)
    }

    @Test
    fun `Java API round trip returns the original instance`() {
        val java = OtelJavaOpenTelemetry.propagating(OtelJavaOpenTelemetry.noop().propagators)
        val kotlin = java.toOtelKotlinApi().also(sdks::track)

        assertSame(java, kotlin.toOtelJavaApi())
        assertSame(java, kotlin.toOtelJavaApi())
    }

    @Test
    fun `Java SDK round trip preserves counter and histogram measurements`() {
        val reader = FakeOtelJavaMetricReader()
        val provider = OtelJavaSdkMeterProvider.builder().registerMetricReader(reader).build()
        val java = OtelJavaOpenTelemetrySdk.builder().setMeterProvider(provider).build()
        val kotlin = java.toOtelKotlinApi().also(sdks::track)
        val converted = kotlin.toOtelJavaApi()

        assertSame(java, converted)
        kotlin.meterProvider.getMeter("kotlin-instrumentation").createLongUpDownCounter("active").add(3)
        val meter = converted.meterProvider.get("java-instrumentation")
        meter.counterBuilder("requests").build().add(7)
        meter.histogramBuilder("duration").build().record(2.5)

        val metrics = reader.collect().associateBy { it.name }
        assertEquals(3L, metrics.getValue("active").longSumData.points.single().value)
        assertEquals(7L, metrics.getValue("requests").longSumData.points.single().value)
        val histogram = metrics.getValue("duration").histogramData.points.single()
        assertEquals(1L, histogram.count)
        assertEquals(2.5, histogram.sum)
    }

    @Test
    fun `DSL-created SDK exposes its backing Java SDK and configured providers`() = runTest {
        var spans = 0
        var logs = 0
        val kotlin = createCompatOpenTelemetry {
            tracerProvider { export { FakeSpanProcessor(endAction = { spans++ }) } }
            loggerProvider { export { FakeLogRecordProcessor(action = { _, _ -> logs++ }) } }
        }.also(sdks::track)
        val java = assertIs<OtelJavaOpenTelemetrySdk>(kotlin.toOtelJavaApi())

        assertSame(java, kotlin.toOtelJavaApi())
        java.tracerProvider.get("java").spanBuilder("java-span").startSpan().end()
        kotlin.tracerProvider.getTracer("kotlin").startSpan("kotlin-span").end()
        java.logsBridge.get("java").logRecordBuilder().setBody("java-log").emit()
        kotlin.loggerProvider.getLogger("kotlin").emit("kotlin-log")

        assertEquals(2, spans)
        assertEquals(2, logs)
        kotlin.shutdown()
        java.tracerProvider.get("java").spanBuilder("after-shutdown").startSpan().end()
        java.logsBridge.get("java").logRecordBuilder().setBody("after-shutdown").emit()
        assertEquals(2, spans)
        assertEquals(2, logs)
    }
}
