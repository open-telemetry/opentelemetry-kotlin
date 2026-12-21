package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.behavior.AttributeLimitsBehavior
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.IdGeneratorBehavior
import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.PropagatorBehavior
import io.opentelemetry.kotlin.behavior.PropagatorType
import io.opentelemetry.kotlin.behavior.ResourceBehavior
import io.opentelemetry.kotlin.behavior.SeverityLevel
import io.opentelemetry.kotlin.behavior.logging.BatchLogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import io.opentelemetry.kotlin.behavior.logging.LoggerProviderBehavior
import io.opentelemetry.kotlin.behavior.metrics.MeterProviderBehavior
import io.opentelemetry.kotlin.behavior.metrics.MetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PeriodicMetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PushMetricExporterBehavior
import io.opentelemetry.kotlin.behavior.toSeverityLevel
import io.opentelemetry.kotlin.behavior.tracing.SamplerBehavior
import io.opentelemetry.kotlin.behavior.tracing.SimpleSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanLimitsBehavior
import io.opentelemetry.kotlin.behavior.tracing.TracerProviderBehavior
import io.opentelemetry.kotlin.config.schema.model.AlwaysOffSampler
import io.opentelemetry.kotlin.config.schema.model.AttributeLimits
import io.opentelemetry.kotlin.config.schema.model.BatchLogRecordProcessor
import io.opentelemetry.kotlin.config.schema.model.BatchSpanProcessor
import io.opentelemetry.kotlin.config.schema.model.ConsoleExporter
import io.opentelemetry.kotlin.config.schema.model.ExperimentalOtlpFileExporter
import io.opentelemetry.kotlin.config.schema.model.IdGenerator
import io.opentelemetry.kotlin.config.schema.model.LogRecordExporter
import io.opentelemetry.kotlin.config.schema.model.LogRecordLimits
import io.opentelemetry.kotlin.config.schema.model.LogRecordProcessor
import io.opentelemetry.kotlin.config.schema.model.LoggerProvider
import io.opentelemetry.kotlin.config.schema.model.OpenTelemetryConfiguration
import io.opentelemetry.kotlin.config.schema.model.OtlpGrpcExporter
import io.opentelemetry.kotlin.config.schema.model.Propagator
import io.opentelemetry.kotlin.config.schema.model.RandomIdGenerator
import io.opentelemetry.kotlin.config.schema.model.Sampler
import io.opentelemetry.kotlin.config.schema.model.SeverityNumber
import io.opentelemetry.kotlin.config.schema.model.SimpleSpanProcessor
import io.opentelemetry.kotlin.config.schema.model.SpanExporter
import io.opentelemetry.kotlin.config.schema.model.SpanLimits
import io.opentelemetry.kotlin.config.schema.model.SpanProcessor
import io.opentelemetry.kotlin.config.schema.model.TextMapPropagator
import io.opentelemetry.kotlin.config.schema.model.TraceContextPropagator
import io.opentelemetry.kotlin.config.schema.model.TracerProvider
import io.opentelemetry.kotlin.config.yaml.tracing.toBehavior
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.framework.loadTestFixture
import io.opentelemetry.kotlin.metrics.ExemplarFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class OpenTelemetryConfigurationMapperTest {

    @Test
    fun mapsEverySectionOfTheGoldenConfigFile() {
        val config = OpenTelemetryConfigurationParser().parse(loadTestFixture(GOLDEN_FILE))

        val expected = OpenTelemetryBehavior(
            fileFormat = "1.0",
            disabled = false,
            logLevel = SeverityLevel.INFO,
            distribution = mapOf("key" to "value"),
            attributeLimits = AttributeLimitsBehavior(
                attributeCountLimit = 128,
                attributeValueLengthLimit = 4096,
            ),
            resource = ResourceBehavior(
                schemaUrl = "https://opentelemetry.io/schemas/1.37.0",
                attributes = mapOf(
                    "service.namespace" to "demo",
                    "service.version" to "1.0.0",
                    "service.name" to "unknown_service",
                ),
            ),
            tracerProvider = TracerProviderBehavior(
                processors = emptyList(),
                spanLimits = SpanLimitsBehavior(
                    attributeCountLimit = 128,
                    eventCountLimit = 64,
                ),
            ),
            loggerProvider = LoggerProviderBehavior(
                processors = emptyList(),
                logRecordLimits = LogRecordLimitsBehavior(
                    attributeCountLimit = 64,
                    attributeValueLengthLimit = 256,
                ),
            ),
        )
        assertEquals(expected, config.toBehavior())
    }

    @Test
    fun leavesOmittedSectionsUnset() {
        val config = OpenTelemetryConfiguration(fileFormat = FILE_FORMAT)
        assertEquals(OpenTelemetryBehavior(fileFormat = FILE_FORMAT), config.toBehavior())
    }

    @Test
    fun usesAFileOfANewerMinorFormatWithAWarning() {
        val handler = FakeSdkErrorHandler()
        val behavior = OpenTelemetryConfiguration(fileFormat = "1.3", disabled = true).toBehavior(handler)
        assertEquals(OpenTelemetryBehavior(fileFormat = "1.3", disabled = true), behavior)
        val warning = handler.apiMisuses.single()
        assertEquals("file_format", warning.api)
        assertTrue(warning.message.contains("'1.3'"))
    }

    @Test
    fun aSupportedFormatGivesNoWarning() {
        val handler = FakeSdkErrorHandler()
        OpenTelemetryConfiguration(fileFormat = FILE_FORMAT).toBehavior(handler)
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun leavesLimitsTheSpecDisallowsUnset() {
        val config = SpanLimits(attributeCountLimit = -1)
        assertEquals(
            SpanLimitsBehavior(),
            config.toBehavior()
        )
    }

    @Test
    fun mapsTracerProviderSampler() {
        val config = TracerProvider(
            processors = emptyList(),
            sampler = Sampler(alwaysOff = AlwaysOffSampler()),
        )
        assertEquals(
            TracerProviderBehavior(
                processors = emptyList(),
                sampler = SamplerBehavior.AlwaysOff,
            ),
            config.toBehavior()
        )
    }

    @Test
    fun leavesOmittedSamplerUnset() {
        val config = OpenTelemetryConfiguration(
            fileFormat = FILE_FORMAT,
            tracerProvider = TracerProvider(processors = emptyList()),
        )
        assertEquals(null, config.toBehavior().tracerProvider?.sampler)
    }

    @Test
    fun mapsTracerProviderIdGenerator() {
        val config = OpenTelemetryConfiguration(
            fileFormat = FILE_FORMAT,
            tracerProvider = TracerProvider(
                processors = emptyList(),
                idGenerator = IdGenerator(random = RandomIdGenerator()),
            ),
        )

        assertEquals(
            IdGeneratorBehavior.Random,
            config.toBehavior().tracerProvider?.idGenerator,
        )
    }

    @Test
    fun mapsSeverityNumberToSeverityLevel() {
        SeverityNumber.entries.forEach {
            assertEquals(it.name, it.toString().toSeverityLevel()?.name)
        }
    }

    @Test
    fun sdkErrorHandlerReceivesWarningForMalformedAttributesList() {
        val handler = FakeSdkErrorHandler()
        val config = OpenTelemetryConfiguration(
            fileFormat = FILE_FORMAT,
            resource = io.opentelemetry.kotlin.config.schema.model.Resource(attributesList = "bad-entry-no-equals"),
        )
        config.toBehavior(handler)

        assertEquals(1, handler.apiMisuses.size)
        assertEquals("resource.attributes_list", handler.apiMisuses.single().api)
    }

    @Test
    fun noErrorWhenResourceAttributesAreValid() {
        val handler = FakeSdkErrorHandler()
        val config = OpenTelemetryConfiguration(
            fileFormat = FILE_FORMAT,
            resource = io.opentelemetry.kotlin.config.schema.model.Resource(attributesList = "k=v"),
        )
        config.toBehavior(handler)

        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun reportsUnsupportedExportersNestedUnderBothProviders() {
        val handler = FakeSdkErrorHandler()
        val config = OpenTelemetryConfiguration(
            fileFormat = FILE_FORMAT,
            tracerProvider = TracerProvider(
                processors = listOf(
                    SpanProcessor(
                        simple = SimpleSpanProcessor(
                            exporter = SpanExporter(console = ConsoleExporter(), otlpGrpc = OtlpGrpcExporter()),
                        )
                    ),
                    SpanProcessor(
                        batch = BatchSpanProcessor(
                            exporter = SpanExporter(otlpFileDevelopment = ExperimentalOtlpFileExporter()),
                        )
                    ),
                ),
            ),
            loggerProvider = LoggerProvider(
                processors = listOf(
                    LogRecordProcessor(
                        batch = BatchLogRecordProcessor(
                            exporter = LogRecordExporter(console = ConsoleExporter(), otlpGrpc = OtlpGrpcExporter()),
                        )
                    ),
                    LogRecordProcessor(
                        batch = BatchLogRecordProcessor(
                            exporter = LogRecordExporter(otlpFileDevelopment = ExperimentalOtlpFileExporter()),
                        )
                    ),
                ),
            ),
        )

        val behavior = config.toBehavior(handler)

        assertEquals(
            listOf(
                "logger_provider.processors.exporter" to "otlp_grpc",
                "logger_provider.processors.exporter" to "otlp_file/development",
                "tracer_provider.processors.exporter" to "otlp_grpc",
                "tracer_provider.processors.exporter" to "otlp_file/development",
            ),
            handler.apiMisuses.map { it.api to it.message.substringBefore(' ') },
        )
        val consoleSpans = SpanExporterBehavior(console = ConsoleExporterBehavior())
        val spanProcessor = behavior.tracerProvider?.processors?.first() as SimpleSpanProcessorBehavior
        assertEquals(consoleSpans, spanProcessor.exporter)
        val consoleLogs = LogRecordExporterBehavior(console = ConsoleExporterBehavior())
        val logProcessor = behavior.loggerProvider?.processors?.first() as BatchLogRecordProcessorBehavior
        assertEquals(consoleLogs, logProcessor.exporter)
    }

    @Test
    fun aThrowingErrorHandlerDoesNotStopMapping() {
        val config = OpenTelemetryConfiguration(
            fileFormat = FILE_FORMAT,
            tracerProvider = TracerProvider(
                processors = listOf(
                    SpanProcessor(
                        simple = SimpleSpanProcessor(
                            exporter = SpanExporter(console = ConsoleExporter(), otlpGrpc = OtlpGrpcExporter()),
                        )
                    ),
                ),
            ),
        )

        val behavior = config.toBehavior { error("boom") }

        val processor = behavior.tracerProvider?.processors?.single() as SimpleSpanProcessorBehavior
        assertEquals(
            SpanExporterBehavior(console = ConsoleExporterBehavior()),
            processor.exporter,
        )
    }

    @Test
    fun mapsConfiguredPropagators() {
        val handler = FakeSdkErrorHandler()
        val config = OpenTelemetryConfiguration(
            fileFormat = FILE_FORMAT,
            propagator = Propagator(
                composite = listOf(TextMapPropagator(tracecontext = TraceContextPropagator())),
                compositeList = "tracecontext, b3",
            ),
        )
        assertEquals(
            OpenTelemetryBehavior(
                fileFormat = FILE_FORMAT,
                propagator = PropagatorBehavior.Composite(listOf(PropagatorType.TRACE_CONTEXT, PropagatorType.B3)),
            ),
            config.toBehavior(handler),
        )
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun sdkErrorHandlerReceivesWarningForEveryInvalidLimitAndProcessorValue() {
        val handler = FakeSdkErrorHandler()
        val config = OpenTelemetryConfiguration(
            fileFormat = FILE_FORMAT,
            attributeLimits = AttributeLimits(attributeCountLimit = -1),
            tracerProvider = TracerProvider(
                limits = SpanLimits(eventCountLimit = -1),
                processors = listOf(
                    SpanProcessor(batch = BatchSpanProcessor(maxQueueSize = 0, exporter = SpanExporter())),
                ),
            ),
            loggerProvider = LoggerProvider(
                limits = LogRecordLimits(attributeValueLengthLimit = -1),
                processors = listOf(
                    LogRecordProcessor(batch = BatchLogRecordProcessor(scheduleDelay = -1, exporter = LogRecordExporter())),
                ),
            ),
        )
        config.toBehavior(handler)

        assertEquals(
            listOf(
                "attribute_limits.attribute_count_limit",
                "logger_provider.limits.attribute_value_length_limit",
                "logger_provider.processors.batch.schedule_delay",
                "tracer_provider.limits.event_count_limit",
                "tracer_provider.processors.batch.max_queue_size",
            ),
            handler.apiMisuses.map { it.api }.sorted(),
        )
        assertEquals(handler.apiMisuses.size, handler.errors.size)
    }

    @Test
    fun mapsMeterProviderFromAConfigFile() {
        val handler = FakeSdkErrorHandler()
        val yaml = """
            file_format: "1.0"
            meter_provider:
              exemplar_filter: trace_based
              readers:
                - periodic:
                    interval: 10000
                    exporter:
                      console: {}
                - periodic:
                    interval: null
                    exporter:
                      console: {}
        """.trimIndent()

        val behavior = OpenTelemetryConfigurationParser().parse(yaml).toBehavior(handler)

        val consoleExporter = PushMetricExporterBehavior(console = ConsoleExporterBehavior())
        assertEquals(
            MeterProviderBehavior(
                readers = listOf(
                    MetricReaderBehavior(PeriodicMetricReaderBehavior(interval = 10_000, exporter = consoleExporter)),
                    // An explicit null interval gets the schema default.
                    MetricReaderBehavior(PeriodicMetricReaderBehavior(interval = 60_000, exporter = consoleExporter)),
                ),
                exemplarFilter = ExemplarFilter.TRACE_BASED,
            ),
            behavior.meterProvider,
        )
        assertTrue(handler.errors.isEmpty())
    }

    private companion object {
        const val GOLDEN_FILE = "minimal_config.yaml"
        const val FILE_FORMAT = "1.0"
    }
}
