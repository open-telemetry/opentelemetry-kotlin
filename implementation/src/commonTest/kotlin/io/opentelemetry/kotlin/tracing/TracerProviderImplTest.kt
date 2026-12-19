package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.behavior.AttributeLimitsBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanLimitsBehavior
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.factory.FakeIdGenerator
import io.opentelemetry.kotlin.factory.IdGenerator
import io.opentelemetry.kotlin.factory.IdGeneratorImpl
import io.opentelemetry.kotlin.init.SamplerConfigImpl
import io.opentelemetry.kotlin.init.config.DefaultSampler
import io.opentelemetry.kotlin.init.config.TracingConfig
import io.opentelemetry.kotlin.resource.FakeResource
import io.opentelemetry.kotlin.resource.ResourceImpl
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import io.opentelemetry.kotlin.tracing.export.SpanProcessor
import io.opentelemetry.kotlin.tracing.sampling.FakeSampler
import io.opentelemetry.kotlin.tracing.sampling.Sampler
import io.opentelemetry.kotlin.tracing.sampling.SamplingResult
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class TracerProviderImplTest {

    private val tracingConfig = TracingConfig(
        null,
        ResourceImpl(AttributesModel(), null),
        NoopSdkErrorHandler,
    )

    private lateinit var impl: TracerProviderImpl

    @BeforeTest
    fun setUp() {
        impl = TracerProviderImpl(
            clock = FakeClock(),
            tracingConfig = tracingConfig,
            idGenerator = FakeIdGenerator(),
            attributeLimits = AttributeLimitsBehavior(),
            spanLimits = SpanLimitsBehavior(),
        )
    }

    @Test
    fun testMinimalTracerProvider() {
        assertNotNull(impl.getTracer(name = ""))
    }

    @Test
    fun testEmptyTracerNameReportsApiMisuse() {
        val handler = FakeSdkErrorHandler()
        val config = TracingConfig(
            null,
            ResourceImpl(AttributesModel(), null),
            handler,
        )
        val provider = TracerProviderImpl(
            clock = FakeClock(),
            tracingConfig = config,
            idGenerator = FakeIdGenerator(),
            attributeLimits = AttributeLimitsBehavior(),
            spanLimits = SpanLimitsBehavior(),
        )
        provider.getTracer(name = "")
        assertEquals(1, handler.apiMisuses.size)
        assertEquals("TracerProvider.getTracer", handler.apiMisuses.single().api)
    }

    @Test
    fun testFullTracerProvider() {
        val first = impl.getTracer(
            name = "name",
            version = "0.1.0",
            schemaUrl = "https://example.com/foo"
        ) {
            setStringAttribute("key", "value")
        }
        assertNotNull(first)
    }

    @Test
    fun testTracerProviderSameName() {
        val provider = createProvider()
        val first = provider.getTracer(name = "name")
        val second = provider.getTracer(name = "name")
        val third = provider.getTracer(name = "other")
        assertSame(first, second)
        assertNotEquals(first, third)
    }

    @Test
    fun testTracerProviderSameVersion() {
        val provider = createProvider()
        val first = provider.getTracer(name = "name", version = "0.1.0")
        val second = provider.getTracer(name = "name", version = "0.1.0")
        val third = provider.getTracer(name = "name", version = "0.2.0")
        assertSame(first, second)
        assertNotEquals(first, third)
    }

    @Test
    fun testTracerProviderSameSchemaUrl() {
        val provider = createProvider()
        val first = provider.getTracer(name = "name", schemaUrl = "https://example.com/foo")
        val second = provider.getTracer(name = "name", schemaUrl = "https://example.com/foo")
        val third = provider.getTracer(name = "name", schemaUrl = "https://example.com/bar")
        assertSame(first, second)
        assertNotEquals(first, third)
    }

    @Test
    fun testTracerProviderSameAttributes() {
        val provider = createProvider()
        val first = provider.getTracer(name = "name") {
            setStringAttribute("key", "value")
        }
        val second = provider.getTracer(name = "name") {
            setStringAttribute("key", "value")
        }
        val third = provider.getTracer(name = "name") {
            setStringAttribute("foo", "bar")
        }
        assertSame(first, second)
        assertNotEquals(first, third)
    }

    @Test
    fun testTracerProviderSameByteArrayAttributes() {
        val provider = createProvider()
        val first = provider.getTracer(name = "name") {
            setByteArrayAttribute("key", byteArrayOf(1, 2, 3))
        }
        val second = provider.getTracer(name = "name") {
            setByteArrayAttribute("key", byteArrayOf(1, 2, 3))
        }
        val third = provider.getTracer(name = "name") {
            setByteArrayAttribute("key", byteArrayOf(4, 5, 6))
        }
        assertSame(first, second)
        assertNotEquals(first, third)
    }

    @Test
    fun testForceFlushEmptyProcessors() = runTest {
        val result = impl.forceFlush()
        assertEquals(OperationResultCode.Success, result)
    }

    @Test
    fun testShutdownEmptyProcessors() = runTest {
        val result = impl.shutdown()
        assertEquals(OperationResultCode.Success, result)
    }

    @Test
    fun testForceFlushProcessorDelegation() = runTest {
        var flushCalled = false
        val processor = FakeSpanProcessor(
            flushCode = {
                flushCalled = true
                OperationResultCode.Success
            }
        )
        val config = TracingConfig(
            processor,
            FakeResource(),
            NoopSdkErrorHandler,
        )
        val provider = TracerProviderImpl(
            clock = FakeClock(),
            tracingConfig = config,
            idGenerator = FakeIdGenerator(),
            attributeLimits = AttributeLimitsBehavior(),
            spanLimits = SpanLimitsBehavior(),
        )
        provider.getTracer(name = "test")

        val result = provider.forceFlush()
        assertEquals(OperationResultCode.Success, result)
        assertEquals(true, flushCalled)
    }

    @Test
    fun testShutdownProcessorDelegation() = runTest {
        var shutdownCalled = false
        val processor = FakeSpanProcessor(
            shutdownCode = {
                shutdownCalled = true
                OperationResultCode.Success
            }
        )
        val config = TracingConfig(
            processor,
            FakeResource(),
            NoopSdkErrorHandler,
        )
        val provider = TracerProviderImpl(
            clock = FakeClock(),
            tracingConfig = config,
            idGenerator = FakeIdGenerator(),
            attributeLimits = AttributeLimitsBehavior(),
            spanLimits = SpanLimitsBehavior(),
        )
        provider.getTracer(name = "test")

        val result = provider.shutdown()
        assertEquals(OperationResultCode.Success, result)
        assertEquals(true, shutdownCalled)
    }

    @Test
    fun testGetTracerAfterShutdownReturnsNoopTracer() = runTest {
        impl.shutdown()
        val tracer = impl.getTracer(name = "test")
        val span = tracer.startSpan("test-span")
        assertFalse(span.isRecording())
    }

    @Test
    fun testExistingTracerReturnsNoopSpanAfterShutdown() = runTest {
        val tracer = impl.getTracer(name = "test")
        impl.shutdown()
        val span = tracer.startSpan("test-span")
        assertFalse(span.isRecording())
        assertFalse(span.spanContext.isValid)
    }

    @Test
    fun testNoProcessorTracerIsNotEnabled() {
        val provider = createProvider(processor = null)
        val tracer = provider.getTracer(name = "test")
        assertFalse(tracer.enabled())
        assertFalse(tracer.startSpan("test-span").isRecording())
    }

    @Test
    fun testNoProcessorRootSpanGetsGeneratedIds() {
        val provider = createProvider(processor = null, idGenerator = IdGeneratorImpl())
        val span = provider.getTracer(name = "test").startSpan("root", parentContext = Context.root())

        assertFalse(span.isRecording())
        assertTrue(span.spanContext.isValid)
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun testNoProcessorChildSpanInheritsTraceIdWithNewSpanId() {
        val provider = createProvider(processor = null, idGenerator = IdGeneratorImpl())
        val tracer = provider.getTracer(name = "test")
        val parent = tracer.startSpan("parent", parentContext = Context.root())
        val child = tracer.startSpan("child", parentContext = Span.storeInContext(Context.root(), parent))

        assertTrue(child.spanContext.isValid)
        assertEquals(parent.spanContext.traceId, child.spanContext.traceId)
        assertNotEquals(parent.spanContext.spanId, child.spanContext.spanId)
    }

    @Test
    fun testNoProcessorQueriesSampler() {
        val sampler = FakeSampler(
            decision = SamplingResult.Decision.DROP,
            samplerTraceState = FakeTraceState(mapOf("vendor" to "value")),
        )
        val provider = createProvider(processor = null, samplerFactory = { sampler })
        val span = provider.getTracer(name = "test").startSpan("root", parentContext = Context.root())

        assertEquals(1, sampler.callCount)
        assertTrue(span.spanContext.isValid)
        assertFalse(span.spanContext.traceFlags.isSampled)
        assertEquals(mapOf("vendor" to "value"), span.spanContext.traceState.asMap())
    }

    @Test
    fun testNoProcessorDisabledTracerIsNoop() {
        val sampler = FakeSampler()
        val provider = createProvider(
            processor = null,
            samplerFactory = { sampler },
            tracerConfigurator = TracerConfigurator { TracerConfigImpl(false) },
        )
        val tracer = provider.getTracer(name = "test")
        val span = tracer.startSpan("root", parentContext = Context.root())

        assertIs<PropagatingNoopTracer>(tracer)
        assertFalse(span.spanContext.isValid)
        assertEquals(0, sampler.callCount)
    }

    @Test
    fun testNoProcessorTracerIsNoopAfterShutdown() = runTest {
        val sampler = FakeSampler()
        val provider = createProvider(processor = null, samplerFactory = { sampler })
        val tracer = provider.getTracer(name = "test")
        provider.shutdown()

        assertFalse(tracer.startSpan("root", parentContext = Context.root()).spanContext.isValid)
        assertFalse(provider.getTracer(name = "test").startSpan("root").spanContext.isValid)
        assertEquals(0, sampler.callCount)
    }

    @Test
    fun testThrowingAttributesReturnsNoopTracer() {
        val errorHandler = FakeSdkErrorHandler()
        val provider = createProvider(errorHandler = errorHandler)

        val tracer = provider.getTracer(name = "name") { error("boom") }

        assertFalse(tracer.startSpan("test-span").isRecording())
        val recorded = errorHandler.userCodeErrors.single()
        assertEquals("TracerProvider.getTracer failed", recorded.message)
        assertEquals("boom", recorded.cause.message)
    }

    @Test
    fun testThrowingSamplerFactoryFallsBackToDefaultSampler() {
        val errorHandler = FakeSdkErrorHandler()
        val provider = createProvider(errorHandler = errorHandler, samplerFactory = { error("boom") })

        assertTrue(provider.getTracer(name = "test").startSpan("test-span").isRecording())
        val recorded = errorHandler.userCodeErrors.single()
        assertEquals("Failed to create sampler, using default", recorded.message)
        assertEquals("boom", recorded.cause.message)
    }

    @Test
    fun testThrowingTracerConfiguratorFallsBackToDefaultConfig() {
        val errorHandler = FakeSdkErrorHandler()
        var calls = 0
        val provider = createProvider(
            errorHandler = errorHandler,
            tracerConfigurator = {
                calls++
                error("boom")
            },
        )

        val tracer = provider.getTracer(name = "test")

        assertTrue(tracer.startSpan("test-span").isRecording())
        assertSame(tracer, provider.getTracer(name = "test"))
        assertEquals(1, calls)
        val recorded = errorHandler.userCodeErrors.single()
        assertEquals("Failed to compute tracer config, using default", recorded.message)
        assertEquals("boom", recorded.cause.message)
    }

    @Test
    fun testInvalidComposableProbabilityFallsBackToDefaultSampler() {
        val errorHandler = FakeSdkErrorHandler()
        val provider = createProvider(errorHandler = errorHandler, samplerFactory = {
            SamplerConfigImpl().composite { composableProbability(1.5) }
        })

        assertTrue(provider.getTracer(name = "test").startSpan("test-span").isRecording())
        assertIs<IllegalArgumentException>(errorHandler.userCodeErrors.single().cause)
    }

    @Test
    fun testInvalidProbabilityFallsBackToDefaultSampler() {
        listOf(-0.1, 1.5, Double.NaN).forEach { ratio ->
            val errorHandler = FakeSdkErrorHandler()
            val provider = createProvider(errorHandler = errorHandler, samplerFactory = {
                SamplerConfigImpl().probability(ratio)
            })

            assertTrue(provider.getTracer(name = "test").startSpan("test-span").isRecording())
            assertIs<IllegalArgumentException>(errorHandler.userCodeErrors.single().cause)
        }
    }

    @Test
    fun testThrowingErrorHandlerDoesNotEscapeForceFlush() = runTest {
        val provider = createProvider(
            processor = FakeSpanProcessor(flushCode = { error("boom") }),
            errorHandler = ThrowingSdkErrorHandler(),
        )
        provider.getTracer(name = "test")

        assertEquals(OperationResultCode.Failure, provider.forceFlush())
    }

    @Test
    fun testThrowingErrorHandlerDoesNotEscapeShutdown() = runTest {
        val provider = createProvider(
            processor = FakeSpanProcessor(shutdownCode = { error("boom") }),
            errorHandler = ThrowingSdkErrorHandler(),
        )
        provider.getTracer(name = "test")

        assertEquals(OperationResultCode.Failure, provider.shutdown())
    }

    @Test
    fun testShutdownShutsDownSamplerAfterProcessor() = runTest {
        val order = mutableListOf<String>()
        val sampler = FakeSampler(shutdownCode = {
            order += "sampler"
            OperationResultCode.Success
        })
        val provider = createProvider(
            processor = FakeSpanProcessor(shutdownCode = {
                order += "processor"
                OperationResultCode.Success
            }),
            samplerFactory = { sampler },
        )

        assertEquals(OperationResultCode.Success, provider.shutdown())
        assertEquals(listOf("processor", "sampler"), order)
    }

    @Test
    fun testShutdownShutsDownSamplerOnlyOnce() = runTest {
        val sampler = FakeSampler()
        val provider = createProvider(samplerFactory = { sampler })

        provider.shutdown()
        provider.shutdown()
        assertEquals(1, sampler.shutdownCount)
    }

    @Test
    fun testForceFlushDoesNotShutDownSampler() = runTest {
        val sampler = FakeSampler()
        val provider = createProvider(samplerFactory = { sampler })

        assertEquals(OperationResultCode.Success, provider.forceFlush())
        assertEquals(0, sampler.shutdownCount)
    }

    @Test
    fun testSamplerShutdownFailureIsReturned() = runTest {
        val sampler = FakeSampler(shutdownCode = { OperationResultCode.Failure })
        val provider = createProvider(samplerFactory = { sampler })

        assertEquals(OperationResultCode.Failure, provider.shutdown())
    }

    @Test
    fun testThrowingSamplerShutdownIsReported() = runTest {
        var processorShutdown = false
        val errorHandler = FakeSdkErrorHandler()
        val provider = createProvider(
            processor = FakeSpanProcessor(shutdownCode = {
                processorShutdown = true
                OperationResultCode.Success
            }),
            errorHandler = errorHandler,
            samplerFactory = { FakeSampler(shutdownCode = { error("boom") }) },
        )

        assertEquals(OperationResultCode.Failure, provider.shutdown())
        assertTrue(processorShutdown)
        assertEquals("boom", errorHandler.userCodeErrors.single().cause.message)
    }

    private fun createProvider(
        processor: SpanProcessor? = FakeSpanProcessor(),
        errorHandler: SdkErrorHandler = NoopSdkErrorHandler,
        samplerFactory: () -> Sampler = { DefaultSampler },
        tracerConfigurator: TracerConfigurator = TracerConfigurator { TracerConfigImpl(true) },
        idGenerator: IdGenerator = FakeIdGenerator(),
    ) = TracerProviderImpl(
        clock = FakeClock(),
        tracingConfig = TracingConfig(
            processor,
            FakeResource(),
            errorHandler,
            samplerFactory = samplerFactory,
            tracerConfigurator = tracerConfigurator,
        ),
        idGenerator = idGenerator,
        attributeLimits = AttributeLimitsBehavior(),
        spanLimits = SpanLimitsBehavior(),
    )

    private class ThrowingSdkErrorHandler : SdkErrorHandler {
        override fun onError(error: SdkError): Unit = handlerBoom()
    }
}

private fun handlerBoom(): Nothing = error("handler boom")
