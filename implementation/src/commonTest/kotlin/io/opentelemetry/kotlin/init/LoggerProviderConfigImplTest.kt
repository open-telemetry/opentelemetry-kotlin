package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.attributes.DEFAULT_ATTRIBUTE_LIMIT
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.BatchLogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.OtlpHttpLogsExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.SimpleLogRecordProcessorBehavior
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.factory.ResourceFactoryImpl
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.logging.export.LogRecordProcessor
import io.opentelemetry.kotlin.logging.export.compositeLogRecordProcessor
import io.opentelemetry.kotlin.logging.export.simpleLogRecordProcessor
import io.opentelemetry.kotlin.logging.export.stdoutLogRecordExporter
import io.opentelemetry.kotlin.resource.SdkMode
import io.opentelemetry.kotlin.resource.sdkDefaultResource
import io.opentelemetry.kotlin.sdkDefaultAttributes
import io.opentelemetry.kotlin.sdkDefaultSchemaUrl
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import io.opentelemetry.kotlin.semconv.TelemetryAttributes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame

internal class LoggerProviderConfigImplTest {

    private val clock = FakeClock()
    private val base = ResourceFactoryImpl(NoopSdkErrorHandler).sdkDefaultResource(SdkMode.REGULAR)

    @Test
    fun testDefaultLoggingConfig() {
        val cfg = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).generateLoggingConfig(base)
        assertNull(cfg.processor)
        assertEquals(sdkDefaultAttributes, cfg.resource.attributes)
        assertEquals(sdkDefaultSchemaUrl, cfg.resource.schemaUrl)
    }

    @Test
    fun testLoggingConfigInstallMultipleProcessors() {
        val cfg = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).generateLoggingConfig(
            base,
            listOf(
                SimpleLogRecordProcessorBehavior(
                    exporter = LogRecordExporterBehavior(console = ConsoleExporterBehavior())
                ),
                BatchLogRecordProcessorBehavior(
                    exporter = LogRecordExporterBehavior(console = ConsoleExporterBehavior())
                )
            )
        )
        assertEquals("CompositeLogRecordProcessor", cfg.processor?.let { it::class.simpleName })
    }

    @Test
    fun testLoggingConfigWithEmptyProcessorEmitsNoError() {
        var errorCount = 0
        class ErrorHandler : SdkErrorHandler {
            override fun onError(error: SdkError) {
                errorCount++
            }
        }
        LoggerProviderConfigImpl(clock, ErrorHandler()).generateLoggingConfig(base)
        assertEquals(0, errorCount)
    }

    @Test
    fun testDslExportTakesPrecedenceOverConsoleBehavior() {
        val dslProcessor = FakeLogRecordProcessor()
        val cfg = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            export { dslProcessor }
        }.generateLoggingConfig(
            base,
            listOf(
                SimpleLogRecordProcessorBehavior(
                    exporter = LogRecordExporterBehavior(console = ConsoleExporterBehavior())
                )
            )
        )
        assertSame(dslProcessor, cfg.processor)
    }

    @Test
    fun testNodeWithoutAConsoleExporterIsSkipped() {
        val otlpOnly = listOf(
            BatchLogRecordProcessorBehavior(
                exporter = LogRecordExporterBehavior(http = OtlpHttpLogsExporterBehavior())
            ),
        )
        val noProcessor = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).generateLoggingConfig(base, otlpOnly)
        assertNull(noProcessor.processor)

        val consoleOnSimple = listOf(
            SimpleLogRecordProcessorBehavior(
                exporter = LogRecordExporterBehavior(console = ConsoleExporterBehavior())
            ),
        ) + otlpOnly
        val processor = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler)
            .generateLoggingConfig(base, consoleOnSimple).processor
        assertNotNull(processor)
    }

    @Test
    fun testDslExportWithMultipleProcessors() {
        val dslProcessor = FakeLogRecordProcessor()
        val cfg = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            export { compositeLogRecordProcessor(dslProcessor, dslProcessor) }
        }.generateLoggingConfig(base)
        assertNotSame(dslProcessor, cfg.processor)
        assertEquals("CompositeLogRecordProcessor", cfg.processor?.let { it::class.simpleName })
    }

    @Test
    fun testOverrideLoggingConfig() {
        val firstProcessor = FakeLogRecordProcessor()
        val secondProcessor = FakeLogRecordProcessor()
        val schemaUrl = "https://example.com/schema"

        val cfg = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            export { compositeLogRecordProcessor(firstProcessor, secondProcessor) }

            resource(schemaUrl) {
                setStringAttribute("key", "value")
            }
        }.generateLoggingConfig(base)

        assertNotNull(cfg.processor)
        assertEquals(schemaUrl, cfg.resource.schemaUrl)
        assertEquals(sdkDefaultAttributes + mapOf("key" to "value"), cfg.resource.attributes)
    }

    @Test
    fun testDoubleExportConfigKeepsLast() {
        var first: LogRecordProcessor? = null
        var second: LogRecordProcessor? = null
        val cfg = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            export {
                simpleLogRecordProcessor(stdoutLogRecordExporter()).apply {
                    first = this
                }
            }
            export {
                simpleLogRecordProcessor(stdoutLogRecordExporter()).apply {
                    second = this
                }
            }
        }.generateLoggingConfig(base)
        assertSame(second, cfg.processor)
        assertNotSame(first, cfg.processor)
    }

    @Test
    fun testDoubleExportReportsApiMisuse() {
        val handler = FakeSdkErrorHandler()
        LoggerProviderConfigImpl(clock, handler).apply {
            export { simpleLogRecordProcessor(stdoutLogRecordExporter()) }
            export { simpleLogRecordProcessor(stdoutLogRecordExporter()) }
        }.generateLoggingConfig(base)
        assertEquals(1, handler.apiMisuses.size)
        assertEquals("LoggerProviderConfigDsl.export", handler.apiMisuses.single().api)
        assertEquals(EXPORT_CALLED_AGAIN, handler.apiMisuses.single().message)
    }

    @Test
    fun testResourceOverride() {
        val cfg = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf("extra" to true))
        }.generateLoggingConfig(base)
        assertEquals(sdkDefaultAttributes + mapOf("extra" to true), cfg.resource.attributes)
    }

    @Test
    fun testSimpleResourceConfig() {
        val cfg = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf("key" to "value"))
        }.generateLoggingConfig(base)
        assertEquals(sdkDefaultAttributes + mapOf("key" to "value"), cfg.resource.attributes)
    }

    @Test
    fun testSdkDefaultAttributes() {
        val value = "my-custom-sdk"
        val cfg = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf(TelemetryAttributes.TELEMETRY_SDK_NAME to value))
        }.generateLoggingConfig(base)
        assertEquals(value, cfg.resource.attributes[TelemetryAttributes.TELEMETRY_SDK_NAME])
    }

    @Test
    fun testServiceNameDefaults() {
        val value = "my-service"
        val cfg = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf(ServiceAttributes.SERVICE_NAME to value))
        }.generateLoggingConfig(base)
        assertEquals(value, cfg.resource.attributes[ServiceAttributes.SERVICE_NAME])
    }

    @Test
    fun testNoResourceLimit() {
        val count = DEFAULT_ATTRIBUTE_LIMIT + 3
        val attrs = (0 until count).associate { "key$it" to "value$it" }
        val cfg = LoggerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(attrs)
        }.generateLoggingConfig(base)
        assertEquals(count + sdkDefaultAttributes.size, cfg.resource.attributes.size)
    }
}
