package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.logging.export.compositeLogRecordProcessor
import io.opentelemetry.kotlin.metrics.MeterProviderAdapter
import io.opentelemetry.kotlin.metrics.export.FakeMetricExporter
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import io.opentelemetry.kotlin.tracing.export.compositeSpanProcessor
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalApi::class)
internal class CompatServiceNameTest {

    private val sdks = SdkTracker()

    private val serviceNameFirst: ResourceConfigDsl.() -> Unit = {
        serviceName = "checkout"
        resource(mapOf(ServiceAttributes.SERVICE_NAME to "other"))
    }

    private val resourceFirst: ResourceConfigDsl.() -> Unit = {
        resource(mapOf(ServiceAttributes.SERVICE_NAME to "other"))
        serviceName = "checkout"
    }

    private val resourceOnly: ResourceConfigDsl.() -> Unit = {
        resource(mapOf(ServiceAttributes.SERVICE_NAME to "other"))
    }

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `tracer serviceName takes precedence over later resource attribute`() {
        assertTracerServiceName("checkout", serviceNameFirst)
    }

    @Test
    fun `tracer serviceName takes precedence over earlier resource attribute`() {
        assertTracerServiceName("checkout", resourceFirst)
    }

    @Test
    fun `tracer uses resource attribute when serviceName is unset`() {
        assertTracerServiceName("other", resourceOnly)
    }

    @Test
    fun `logger serviceName takes precedence over later resource attribute`() {
        assertLoggerServiceName("checkout", serviceNameFirst)
    }

    @Test
    fun `logger serviceName takes precedence over earlier resource attribute`() {
        assertLoggerServiceName("checkout", resourceFirst)
    }

    @Test
    fun `logger uses resource attribute when serviceName is unset`() {
        assertLoggerServiceName("other", resourceOnly)
    }

    @Test
    fun `meter serviceName takes precedence over later resource attribute`() {
        assertMeterServiceName("checkout", serviceNameFirst)
    }

    @Test
    fun `meter serviceName takes precedence over earlier resource attribute`() {
        assertMeterServiceName("checkout", resourceFirst)
    }

    @Test
    fun `meter uses resource attribute when serviceName is unset`() {
        assertMeterServiceName("other", resourceOnly)
    }

    private fun assertTracerServiceName(expected: String, configure: ResourceConfigDsl.() -> Unit) {
        val processor = FakeSpanProcessor()
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                configure()
                export { compositeSpanProcessor(processor) }
            }
        }.also(sdks::track)

        sdk.tracerProvider.getTracer("test").startSpan("span").end()
        val span = processor.endCalls.single().toSpanData()
        assertEquals(expected, span.resource.attributes[ServiceAttributes.SERVICE_NAME])
    }

    private fun assertLoggerServiceName(expected: String, configure: ResourceConfigDsl.() -> Unit) {
        val processor = FakeLogRecordProcessor()
        val sdk = createCompatOpenTelemetry {
            loggerProvider {
                configure()
                export { compositeLogRecordProcessor(processor) }
            }
        }.also(sdks::track)

        sdk.loggerProvider.getLogger("test").emit(body = "log")
        val log = processor.logs.single().toLogRecordData()
        assertEquals(expected, log.resource.attributes[ServiceAttributes.SERVICE_NAME])
    }

    private fun assertMeterServiceName(expected: String, configure: ResourceConfigDsl.() -> Unit) = runBlocking {
        val exporter = FakeMetricExporter()
        val cfg = CompatOpenTelemetryConfig().apply {
            meterProvider { configure() }
        }
        // Trigger collection only through forceFlush.
        cfg.meterProviderConfig.addMetricReader(exporter, intervalMs = TimeUnit.DAYS.toMillis(1))
        val provider = CompatSdkConfigFactory(cfg, cfg.toBehavior(), FakeClock())
            .buildMeterProvider() as MeterProviderAdapter
        try {
            provider.getMeter("test").createLongUpDownCounter("active").add(7)
            assertEquals(OperationResultCode.Success, provider.forceFlush())

            val metric = exporter.exportCalls.flatten().single { it.name == "active" }
            assertEquals(expected, metric.resource.attributes[ServiceAttributes.SERVICE_NAME])
        } finally {
            provider.shutdown()
        }
    }
}
