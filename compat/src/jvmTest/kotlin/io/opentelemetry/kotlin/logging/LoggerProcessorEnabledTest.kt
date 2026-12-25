package io.opentelemetry.kotlin.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.aliases.OtelJavaSdkLoggerProvider
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.ContextKey
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.fakes.otel.java.FakeOtelJavaLogRecordProcessor
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.logging.export.LogRecordProcessor
import io.opentelemetry.kotlin.logging.export.compositeLogRecordProcessor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class LoggerProcessorEnabledTest {
    private val sdks = SdkTracker()
    private val errorHandler = FakeSdkErrorHandler()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `processor enabled result is checked on every call`() {
        var enabled = false
        val logger = logger(FakeLogRecordProcessor(enabledResult = { enabled }))

        assertFalse(logger.enabled())
        enabled = true
        assertTrue(logger.enabled())
        enabled = false
        assertFalse(logger.enabled())
    }

    @Test
    fun `composite is disabled only when all processors are disabled`() {
        var enabled = false
        val sdk = createCompatOpenTelemetry {
            errorHandler(errorHandler)
            loggerProvider {
                export {
                    compositeLogRecordProcessor(
                        FakeLogRecordProcessor(enabledResult = { false }),
                        FakeLogRecordProcessor(enabledResult = { enabled }),
                    )
                }
            }
        }.also(sdks::track)
        val logger = sdk.loggerProvider.getLogger("test")

        assertFalse(logger.enabled())
        enabled = true
        assertTrue(logger.enabled())
    }

    @Test
    fun `throwing processor is reported and treated as enabled`() {
        val logger = logger(FakeLogRecordProcessor(enabledResult = { error("boom") }))

        assertTrue(logger.enabled())
        assertEquals(listOf("LogRecordProcessor.enabled failed"), errorHandler.userCodeErrors.map { it.message })
        assertTrue(errorHandler.sdkCodeErrors.isEmpty())
    }

    @Test
    fun `disabled Java logger does not call processor`() {
        var calls = 0
        val processor = FakeLogRecordProcessor(enabledResult = {
            calls++
            true
        })
        val sdk = createCompatOpenTelemetry {
            errorHandler(errorHandler)
            loggerProvider {
                loggerConfigurator {
                    object : LoggerConfig {
                        override val enabled = false
                    }
                }
                export { processor }
            }
        }.also(sdks::track)

        assertFalse(sdk.loggerProvider.getLogger("test").enabled())
        assertEquals(0, calls)
    }

    @Test
    fun `existing Java providers retain their enabled checks`() {
        val provider = OtelJavaSdkLoggerProvider.builder()
            .addLogRecordProcessor(FakeOtelJavaLogRecordProcessor())
            .build()
        try {
            assertTrue(LoggerProviderAdapter(provider, errorHandler).getLogger("test").enabled())
            assertTrue(LoggerAdapter(provider.get("test"), errorHandler).enabled())
        } finally {
            provider.close()
        }
        assertTrue(errorHandler.errors.isEmpty())
    }

    @Test
    fun `processor receives scope severity event name and explicit or current context`() {
        val contextKey = ContextKey.create<String>("key")
        val contexts = mutableListOf<String?>()
        val scopes = mutableListOf<InstrumentationScopeInfo>()
        val severities = mutableListOf<SeverityNumber?>()
        val events = mutableListOf<String?>()
        val processor = object : LogRecordProcessor by FakeLogRecordProcessor() {
            override fun enabled(
                context: Context,
                instrumentationScopeInfo: InstrumentationScopeInfo,
                severityNumber: SeverityNumber?,
                eventName: String?,
            ): Boolean {
                contexts.add(context.get(contextKey))
                scopes.add(instrumentationScopeInfo)
                severities.add(severityNumber)
                events.add(eventName)
                return true
            }
        }
        val sdk = createCompatOpenTelemetry {
            errorHandler(errorHandler)
            loggerProvider { export { processor } }
        }.also(sdks::track)
        val logger = sdk.loggerProvider.getLogger("test", "1.0", "schema") {
            setStringAttribute("scope", "value")
        }
        val scope = Context.root().set(contextKey, "current").attach()
        try {
            assertTrue(logger.enabled(Context.root().set(contextKey, "explicit"), SeverityNumber.INFO, "event"))
            assertTrue(logger.enabled())
        } finally {
            scope.detach()
        }

        assertEquals(listOf<String?>("explicit", "current"), contexts)
        assertEquals(listOf(SeverityNumber.INFO, null), severities)
        assertEquals(listOf("event", null), events)
        scopes.forEach {
            assertEquals("test", it.name)
            assertEquals("1.0", it.version)
            assertEquals("schema", it.schemaUrl)
            assertEquals("value", it.attributes["scope"])
        }
        assertTrue(errorHandler.errors.isEmpty())
    }

    private fun logger(processor: LogRecordProcessor): Logger = createCompatOpenTelemetry {
        errorHandler(errorHandler)
        loggerProvider { export { processor } }
    }.also(sdks::track).loggerProvider.getLogger("test")
}
