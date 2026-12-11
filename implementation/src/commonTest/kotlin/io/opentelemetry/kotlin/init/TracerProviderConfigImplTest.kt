package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.assertHasSdkDefaultAttributes
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.attributes.DEFAULT_ATTRIBUTE_LIMIT
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SimpleSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.factory.ResourceFactoryImpl
import io.opentelemetry.kotlin.factory.hexToByteArray
import io.opentelemetry.kotlin.resource.SdkMode
import io.opentelemetry.kotlin.resource.sdkDefaultResource
import io.opentelemetry.kotlin.sdkDefaultAttributes
import io.opentelemetry.kotlin.sdkDefaultSchemaUrl
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import io.opentelemetry.kotlin.semconv.TelemetryAttributes
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import io.opentelemetry.kotlin.tracing.export.batchSpanProcessor
import io.opentelemetry.kotlin.tracing.export.compositeSpanProcessor
import io.opentelemetry.kotlin.tracing.export.simpleSpanProcessor
import io.opentelemetry.kotlin.tracing.export.stdoutSpanExporter
import io.opentelemetry.kotlin.tracing.sampling.FakeSampler
import io.opentelemetry.kotlin.tracing.sampling.ParentBasedSampler
import io.opentelemetry.kotlin.tracing.sampling.Sampler
import io.opentelemetry.kotlin.tracing.sampling.SamplingResult.Decision
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.time.Duration.Companion.milliseconds

internal class TracerProviderConfigImplTest {

    private val clock = FakeClock()
    private val base = ResourceFactoryImpl(NoopSdkErrorHandler).sdkDefaultResource(SdkMode.REGULAR)

    @Test
    fun testDefaultSamplerParentBased() {
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).generateTracingConfig(base)
        val sampler = assertIs<ParentBasedSampler>(cfg.samplerFactory())
        assertContains(sampler.description, "root:AlwaysOnSampler")
    }

    @Test
    fun testDefaultSamplerRootSamples() {
        assertEquals(Decision.RECORD_AND_SAMPLE, defaultSampler().decisionFor(Context.root()))
    }

    @Test
    fun testDefaultSamplerRemoteParentSampled() {
        val context = contextWithParent(sampled = true, isRemote = true)
        assertEquals(Decision.RECORD_AND_SAMPLE, defaultSampler().decisionFor(context))
    }

    @Test
    fun testDefaultSamplerRemoteParentNotSampled() {
        val context = contextWithParent(sampled = false, isRemote = true)
        assertEquals(Decision.DROP, defaultSampler().decisionFor(context))
    }

    @Test
    fun testDefaultSamplerLocalParentSampled() {
        val context = contextWithParent(sampled = true, isRemote = false)
        assertEquals(Decision.RECORD_AND_SAMPLE, defaultSampler().decisionFor(context))
    }

    @Test
    fun testDefaultSamplerLocalParentNotSampled() {
        val context = contextWithParent(sampled = false, isRemote = false)
        assertEquals(Decision.DROP, defaultSampler().decisionFor(context))
    }

    @Test
    fun testBuiltInSamplerConfig() {
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            sampler { alwaysOn() }
        }.generateTracingConfig(base)
        assertNotNull(cfg.samplerFactory())
    }

    @Test
    fun testCustomSamplerConfig() {
        val sampler = FakeSampler()
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            sampler {
                sampler
            }
        }.generateTracingConfig(base)
        assertSame(sampler, cfg.samplerFactory())
    }

    @Test
    fun testSimpleSpanProcessorDslBehaviorIsCaptured() {
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            export {
                simpleSpanProcessor(stdoutSpanExporter())
            }
        }

        assertEquals(
            listOf(
                SpanProcessorBehavior(
                    simple = SimpleSpanProcessorBehavior(
                        exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()),
                    ),
                ),
            ),
            cfg.toBehavior().processors,
        )
    }

    @Test
    fun testBatchSpanProcessorDslBehaviorIsCaptured() {
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            export {
                batchSpanProcessor(
                    exporter = stdoutSpanExporter(),
                    maxQueueSize = 128,
                    scheduleDelay = 50.milliseconds,
                    exportTimeout = 150.milliseconds,
                    maxExportBatchSize = 32,
                )
            }
        }

        assertEquals(
            listOf(
                SpanProcessorBehavior(
                    batch = BatchSpanProcessorBehavior(
                        scheduleDelay = 50,
                        exportTimeout = 150,
                        maxQueueSize = 128,
                        requestedQueueSize = 32,
                        exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()),
                    ),
                ),
            ),
            cfg.toBehavior().processors,
        )
    }

    @Test
    fun testCompositeSpanProcessorDslBehaviorIsCaptured() {
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            export {
                compositeSpanProcessor(
                    batchSpanProcessor(
                        exporter = stdoutSpanExporter(),
                        maxQueueSize = 128,
                        scheduleDelay = 50.milliseconds,
                        exportTimeout = 150.milliseconds,
                        maxExportBatchSize = 32,
                    ),
                    simpleSpanProcessor(stdoutSpanExporter()),
                )
            }
        }

        assertEquals(
            listOf(
                SpanProcessorBehavior(
                    batch = BatchSpanProcessorBehavior(
                        scheduleDelay = 50,
                        exportTimeout = 150,
                        maxQueueSize = 128,
                        requestedQueueSize = 32,
                        exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()),
                    ),
                ),
                SpanProcessorBehavior(
                    simple = SimpleSpanProcessorBehavior(
                        exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()),
                    ),
                ),
            ),
            cfg.toBehavior().processors,
        )
    }

    @Test
    fun testDefaultTracingConfig() {
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).generateTracingConfig(base)
        assertEquals("NoopSpanProcessor", cfg.processor?.let { it::class.simpleName })
        assertEquals(sdkDefaultAttributes, cfg.resource.attributes)
        assertEquals(sdkDefaultSchemaUrl, cfg.resource.schemaUrl)
    }

    @Test
    fun testTracingConfigInstallsMultipleProcessors() {
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).generateTracingConfig(
            base,
            listOf(
                SpanProcessorBehavior(
                    simple = SimpleSpanProcessorBehavior(
                        exporter = SpanExporterBehavior(
                            console = ConsoleExporterBehavior(),
                        ),
                    )
                ),
                SpanProcessorBehavior(
                    batch = BatchSpanProcessorBehavior(
                        exporter = SpanExporterBehavior(
                            console = ConsoleExporterBehavior(),
                        ),
                    )
                )
            )
        )
        assertEquals("CompositeSpanProcessor", cfg.processor?.let { it::class.simpleName })
    }

    @Test
    fun testTracingConfigWithEmptyProcessorEmitsNoError() {
        var errorCount = 0
        class ErrorHandler : SdkErrorHandler {
            override fun onError(error: SdkError) {
                errorCount++
            }
        }
        TracerProviderConfigImpl(clock, ErrorHandler()).generateTracingConfig(base)
        assertEquals(0, errorCount)
    }

    @Test
    fun testConsoleBehaviorInstallsProcessor() {
        assertEquals(
            "CompositeSpanProcessor",
            processorClassName(
                SpanProcessorBehavior(
                    simple = SimpleSpanProcessorBehavior(
                        exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()),
                    ),
                )
            ),
        )
    }

    @Test
    fun testSimpleBehaviorInstallsSimpleProcessor() {
        assertEquals(
            "CompositeSpanProcessor",
            processorClassName(
                SpanProcessorBehavior(
                    simple = SimpleSpanProcessorBehavior(
                        exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()),
                    ),
                ),
            ),
        )
    }

    @Test
    fun testBatchBehaviorInstallsBatchProcessor() {
        assertEquals(
            "CompositeSpanProcessor",
            processorClassName(
                SpanProcessorBehavior(
                    batch = BatchSpanProcessorBehavior(
                        scheduleDelay = 100,
                        exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()),
                    ),
                ),
            ),
        )
    }

    @Test
    fun testExplicitSimpleWinsOverBatch() {
        assertEquals(
            "CompositeSpanProcessor",
            processorClassName(
                SpanProcessorBehavior(
                    simple = SimpleSpanProcessorBehavior(
                        exporter = SpanExporterBehavior(console = ConsoleExporterBehavior())
                    ),
                    batch = BatchSpanProcessorBehavior(
                        scheduleDelay = 100,
                        exporter = SpanExporterBehavior(console = ConsoleExporterBehavior())
                    ),
                ),
            ),
        )
    }

    @Test
    fun testSimpleWithoutConsoleInstallsNothing() {
        assertEquals(
            "NoopSpanProcessor",
            processorClassName(SpanProcessorBehavior(simple = SimpleSpanProcessorBehavior()))
        )
    }

    @Test
    fun testDslExportWithMultipleProcessors() {
        val dslProcessor = FakeSpanProcessor()
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            export { compositeSpanProcessor(dslProcessor, dslProcessor) }
        }.generateTracingConfig(
            base,
        )
        assertNotSame(dslProcessor, cfg.processor)
        assertEquals("CompositeSpanProcessor", cfg.processor?.let { it::class.simpleName })
    }

    @Test
    fun testDslExportTakesPrecedenceOverConsoleBehavior() {
        val dslProcessor = FakeSpanProcessor()
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            export { dslProcessor }
        }.generateTracingConfig(
            base,
            listOf(
                SpanProcessorBehavior(
                    simple = SimpleSpanProcessorBehavior(
                        exporter = SpanExporterBehavior(
                            console = ConsoleExporterBehavior(),
                        ),
                    )
                )
            ),
        )
        assertSame(dslProcessor, cfg.processor)
    }

    @Test
    fun testSdkDefaultAttributes() {
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).generateTracingConfig(base)
        assertHasSdkDefaultAttributes(cfg.resource.attributes)
    }

    @Test
    fun testOverrideTracingConfig() {
        val firstProcessor = FakeSpanProcessor()
        val secondProcessor = FakeSpanProcessor()
        val schemaUrl = "https://example.com/schema"

        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            export { compositeSpanProcessor(firstProcessor, secondProcessor) }

            resource(schemaUrl) {
                setStringAttribute("key", "value")
            }
        }.generateTracingConfig(base)

        assertNotNull(cfg.processor)
        assertEquals(schemaUrl, cfg.resource.schemaUrl)
        assertEquals(sdkDefaultAttributes + mapOf("key" to "value"), cfg.resource.attributes)
    }

    @Test
    fun testResourceOverride() {
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf("extra" to true))
        }.generateTracingConfig(base)
        assertEquals(sdkDefaultAttributes + mapOf("extra" to true), cfg.resource.attributes)
    }

    @Test
    fun testSimpleResourceConfig() {
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf("key" to "value"))
        }.generateTracingConfig(base)
        assertEquals(sdkDefaultAttributes + mapOf("key" to "value"), cfg.resource.attributes)
    }

    @Test
    fun testNoResourceLimit() {
        val count = DEFAULT_ATTRIBUTE_LIMIT + 3
        val attrs = (0 until count).associate { "key$it" to "value$it" }
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(attrs)
        }.generateTracingConfig(base)
        assertEquals(count + sdkDefaultAttributes.size, cfg.resource.attributes.size)
    }

    @Test
    fun testSdkDefaultAttributes2() {
        val value = "my-custom-sdk"
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf(TelemetryAttributes.TELEMETRY_SDK_NAME to value))
        }.generateTracingConfig(base)
        assertEquals(value, cfg.resource.attributes[TelemetryAttributes.TELEMETRY_SDK_NAME])
    }

    @Test
    fun testServiceNameDefaults() {
        val value = "my-service"
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf(ServiceAttributes.SERVICE_NAME to value))
        }.generateTracingConfig(base)
        assertEquals(value, cfg.resource.attributes[ServiceAttributes.SERVICE_NAME])
    }

    @Test
    fun testServiceNameOverride() {
        val value = "my-service"
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            serviceName = value
        }.generateTracingConfig(base)
        assertEquals(value, cfg.resource.attributes[ServiceAttributes.SERVICE_NAME])
    }

    @Test
    fun testServiceNamePrecedence() {
        val value = "custom"
        val cfg = TracerProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf(ServiceAttributes.SERVICE_NAME to "res"))
            serviceName = value
        }.generateTracingConfig(base)
        assertEquals(value, cfg.resource.attributes[ServiceAttributes.SERVICE_NAME])
    }

    private fun processorClassName(behavior: SpanProcessorBehavior): String? =
        TracerProviderConfigImpl(clock, NoopSdkErrorHandler)
            .generateTracingConfig(base, listOf(behavior))
            .processor
            ?.let { it::class.simpleName }

    private fun defaultSampler(): Sampler =
        TracerProviderConfigImpl(
            clock,
            NoopSdkErrorHandler
        ).generateTracingConfig(base).samplerFactory()

    private fun contextWithParent(sampled: Boolean, isRemote: Boolean): Context {
        val parentSpanContext = SpanContext.create("12345678901234567890123456789012", "1234567890123456") {
            isSampled = sampled
            this.isRemote = isRemote
        }
        val parentSpan = Span.nonRecording(parentSpanContext)
        return Context.root().storeSpan(parentSpan)
    }

    private fun Sampler.decisionFor(context: Context): Decision = shouldSample(
        context = context,
        traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
        name = "span",
        spanKind = SpanKind.INTERNAL,
        attributes = AttributesModel(),
        links = emptyList(),
    ).decision
}
