package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.behavior.BehaviorResolverImpl
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.SeverityLevel
import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SimpleSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.logging.SeverityNumber
import io.opentelemetry.kotlin.propagation.FakeTextMapPropagator
import io.opentelemetry.kotlin.propagation.SdkGuardedTextMapPropagator
import io.opentelemetry.kotlin.tracing.export.batchSpanProcessor
import io.opentelemetry.kotlin.tracing.export.compositeSpanProcessor
import io.opentelemetry.kotlin.tracing.export.simpleSpanProcessor
import io.opentelemetry.kotlin.tracing.export.stdoutSpanExporter
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.time.Duration.Companion.milliseconds

internal class CompatOpenTelemetryConfigTest {

    private val clock = FakeClock()

    @Test
    fun `shutdown timeout accepts positive values and rejects nonpositive values`() {
        val errors = FakeSdkErrorHandler()
        val cfg = CompatOpenTelemetryConfig().apply { errorHandler(errors) }
        assertEquals(5000L, cfg.shutdownTimeoutMs)
        cfg.shutdownTimeout(6000)
        assertEquals(6000L, cfg.shutdownTimeoutMs)
        assertEquals(0, errors.apiMisuses.size)
        listOf(0L, -1L).forEach { timeout ->
            cfg.shutdownTimeout(timeout)
            assertEquals(6000L, cfg.shutdownTimeoutMs)
        }
        assertEquals(2, errors.apiMisuses.size)
    }

    @Test
    fun `disabled and log level are supplied as behavior`() {
        val cfg = CompatOpenTelemetryConfig()
        cfg.disabled(true)
        cfg.logLevel(SeverityNumber.WARN2)
        val behavior = cfg.toBehavior()
        assertEquals(true, behavior.disabled)
        assertEquals(SeverityLevel.WARN2, behavior.logLevel)
    }

    @Test
    fun `log level drops reports below it`() {
        val errors = FakeSdkErrorHandler()
        val cfg = CompatOpenTelemetryConfig().apply { errorHandler(errors) }
        cfg.logLevel(SeverityNumber.ERROR)
        cfg.shutdownTimeout(-1)
        assertEquals(0, errors.errors.size)

        cfg.minimumErrorSeverity = SdkErrorSeverity.WARNING
        cfg.shutdownTimeout(-1)
        assertEquals(1, errors.apiMisuses.size)
    }

    @Test
    fun `unknown log level is reported and ignored`() {
        val errors = FakeSdkErrorHandler()
        val cfg = CompatOpenTelemetryConfig().apply { errorHandler(errors) }
        cfg.logLevel(SeverityNumber.UNKNOWN)
        assertEquals("OpenTelemetryConfigDsl.logLevel", errors.apiMisuses.single().api)
        assertNull(cfg.toBehavior().logLevel)
    }

    @Test
    fun `propagator uses the supplied custom propagator`() {
        val custom = FakeTextMapPropagator()
        val cfg = CompatOpenTelemetryConfig()
        cfg.propagator { custom }
        assertSame(custom, assertIs<SdkGuardedTextMapPropagator>(cfg.createPropagator()).delegate)
    }

    @Test
    fun `propagator supplier is invoked lazily`() {
        var calls = 0
        val cfg = CompatOpenTelemetryConfig()
        cfg.propagator {
            calls++
            FakeTextMapPropagator()
        }
        assertEquals(0, calls)
        cfg.createPropagator()
        assertEquals(1, calls)
    }

    @Test
    fun `throwing propagator supplier falls back to noop`() {
        val errors = FakeSdkErrorHandler()
        val cfg = CompatOpenTelemetryConfig().apply { errorHandler(errors) }
        cfg.propagator { error("boom") }
        assertEquals(emptyList(), cfg.createPropagator().fields().toList())
        assertEquals(1, errors.userCodeErrors.size)
    }

    @Test
    fun `propagator defaults to noop`() {
        assertEquals(emptyList(), CompatOpenTelemetryConfig().createPropagator().fields().toList())
    }

    @Test
    fun `span limits dsl is reflected in resolved behavior`() {
        val cfg = CompatOpenTelemetryConfig()
        cfg.tracerProvider {
            spanLimits {
                attributeCountLimit = 8
                attributeValueLengthLimit = 16
                linkCountLimit = 32
                eventCountLimit = 64
                attributeCountPerEventLimit = 128
                attributeCountPerLinkLimit = 512
            }
        }

        val behavior = defaultCompatBehaviorReader().read(cfg.configFilePath, cfg::toBehavior)
        val configFactory = CompatSdkConfigFactory(cfg, behavior, clock)
        val spanLimits = configFactory.spanLimits
        assertEquals(8, spanLimits.attributeCountLimit)
        assertEquals(16, spanLimits.attributeValueLengthLimit)
        assertEquals(32, spanLimits.linkCountLimit)
        assertEquals(64, spanLimits.eventCountLimit)
        assertEquals(128, spanLimits.attributeCountPerEventLimit)
        assertEquals(512, spanLimits.attributeCountPerLinkLimit)
    }

    @Test
    fun `single processor DSL is reflected in resolved behavior`() {
        val config = CompatOpenTelemetryConfig().apply {
            tracerProvider {
                export {
                    simpleSpanProcessor(stdoutSpanExporter())
                }
            }
        }

        val resolved = BehaviorResolverImpl().resolve(
            envars = null,
            declarativeFile = null,
            dsl = config.toBehavior(),
        )

        assertEquals(
            listOf(
                SpanProcessorBehavior(
                    simple = SimpleSpanProcessorBehavior(
                        exporter = SpanExporterBehavior(
                            console = ConsoleExporterBehavior(),
                        ),
                    ),
                ),
            ),
            resolved.tracerProvider?.processors,
        )
    }

    @Test
    fun `batch processor DSL is reflected in resolved behavior`() {
        val config = CompatOpenTelemetryConfig().apply {
            tracerProvider {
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
        }

        val resolved = BehaviorResolverImpl().resolve(
            envars = null,
            declarativeFile = null,
            dsl = config.toBehavior(),
        )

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
            resolved.tracerProvider?.processors,
        )
    }

    @Test
    fun `composite processor DSL is reflected in resolved behavior`() {
        val config = CompatOpenTelemetryConfig().apply {
            tracerProvider {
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
        }

        val resolved = BehaviorResolverImpl().resolve(
            envars = null,
            declarativeFile = null,
            dsl = config.toBehavior(),
        )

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
                        exporter = SpanExporterBehavior(
                            console = ConsoleExporterBehavior(),
                        ),
                    ),
                ),
            ),
            resolved.tracerProvider?.processors,
        )
    }

    @Test
    fun `log record limits dsl is reflected in resolved behavior`() {
        val cfg = CompatOpenTelemetryConfig()
        cfg.loggerProvider {
            logRecordLimits {
                attributeCountLimit = 8
                attributeValueLengthLimit = 16
            }
        }

        val behavior = defaultCompatBehaviorReader().read(cfg.configFilePath, cfg::toBehavior)
        val logRecordLimits = CompatSdkConfigFactory(cfg, behavior, clock).logRecordLimits
        assertEquals(8, logRecordLimits.attributeCountLimit)
        assertEquals(16, logRecordLimits.attributeValueLengthLimit)
    }
}
