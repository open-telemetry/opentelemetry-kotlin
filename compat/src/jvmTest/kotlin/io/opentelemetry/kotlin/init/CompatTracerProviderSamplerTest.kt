package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.tracing.SpanLimitsBehavior
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.factory.CompatIdGenerator
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.tracing.Tracer
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import io.opentelemetry.kotlin.tracing.export.compositeSpanProcessor
import io.opentelemetry.kotlin.tracing.sampling.FakeSampler
import io.opentelemetry.kotlin.tracing.sampling.Sampler
import io.opentelemetry.kotlin.tracing.sampling.SamplingResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.test.AfterTest

@OptIn(ExperimentalApi::class)
internal class CompatTracerProviderSamplerTest {

    private val sdks = SdkTracker()

    private val idGenerator = CompatIdGenerator()
    private val noSpanLimits = SpanLimitsBehavior()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `default sampler records and samples spans`() {
        val clock = FakeClock()
        val config = createConfig(clock)
        val provider = config.build(clock, idGenerator, spanLimits = noSpanLimits)
        val span = provider.getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `builtin ALWAYS_ON sampler records and samples spans`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { alwaysOn() }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `custom sampler DROP produces non-recording span`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { FakeSampler(SamplingResult.Decision.DROP) }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertFalse(span.isRecording())
    }

    @Test
    fun `custom sampler RECORD_AND_SAMPLE produces recording and sampled span`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { FakeSampler(SamplingResult.Decision.RECORD_AND_SAMPLE) }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `builtin ALWAYS_OFF sampler drops spans`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { alwaysOff() }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertFalse(span.isRecording())
        assertFalse(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `builtin ALWAYS_ON sampler exports span`() {
        val processor = FakeSpanProcessor()
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                sampler { alwaysOn() }
                export { compositeSpanProcessor(processor) }
            }
        }.also(sdks::track)
        sdk.tracerProvider.getTracer("test").startSpan("span").end()
        assertEquals(1, processor.endCalls.size)
    }

    @Test
    fun `parentBased samples root spans with alwaysOn`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { parentBased(root = alwaysOn()) }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `parentBased drops root spans with alwaysOff`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { parentBased(root = alwaysOff()) }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertFalse(span.isRecording())
        assertFalse(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `custom sampler DROP produces non-recording span and nothing is exported`() {
        val processor = FakeSpanProcessor()
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                sampler { FakeSampler(SamplingResult.Decision.DROP) }
                export { compositeSpanProcessor(processor) }
            }
        }.also(sdks::track)
        val span = sdk.tracerProvider.getTracer("test").startSpan("span")
        assertFalse(span.isRecording())
        span.end()
        assertEquals(0, processor.endCalls.size)
    }

    @Test
    fun `composite with composableAlwaysOn samples spans`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { composite { composableAlwaysOn() } }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `composite with composableAlwaysOff drops spans`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { composite { composableAlwaysOff() } }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertFalse(span.isRecording())
        assertFalse(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `composite with composableProbability 1_0 samples spans`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { composite { composableProbability(1.0) } }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `composite with composableProbability 0_0 drops spans`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { composite { composableProbability(0.0) } }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertFalse(span.isRecording())
        assertFalse(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `probability 1_0 samples spans`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { probability(1.0) }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `probability 0_0 drops spans`() {
        listOf(0.0, 1e-20).forEach { ratio ->
            val clock = FakeClock()
            val config = createConfig(clock).apply {
                sampler { probability(ratio) }
            }
            val span = config.build(
                clock,
                idGenerator,
                spanLimits = noSpanLimits
            ).getTracer("test").startSpan("span")
            assertFalse(span.isRecording())
            assertFalse(span.spanContext.traceFlags.isSampled)
        }
    }

    @Test
    fun `invalid probability falls back to default sampler`() {
        val clock = FakeClock()
        val errorHandler = FakeSdkErrorHandler()
        val config = createConfig(clock, errorHandler).apply {
            sampler { probability(1.5) }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
        assertTrue(errorHandler.userCodeErrors.single().cause is IllegalArgumentException)
    }

    @Test
    fun `invalid composableProbability falls back to default sampler`() {
        val clock = FakeClock()
        val errorHandler = FakeSdkErrorHandler()
        val config = createConfig(clock, errorHandler).apply {
            sampler { composite { composableProbability(1.5) } }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
        assertTrue(errorHandler.userCodeErrors.single().cause is IllegalArgumentException)
    }

    @Test
    fun `throwing sampler action falls back to default sampler`() {
        val clock = FakeClock()
        val errorHandler = FakeSdkErrorHandler()
        val config = createConfig(clock, errorHandler).apply {
            sampler { error("boom") }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertEquals("boom", errorHandler.userCodeErrors.single().cause.message)
    }

    @Test
    fun `composite with composableParentThreshold falls back to root on root spans`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { composite { composableParentThreshold(root = composableAlwaysOn()) } }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `composite with composableParentThreshold drops root spans when root is composableAlwaysOff`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { composite { composableParentThreshold(root = composableAlwaysOff()) } }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertFalse(span.isRecording())
        assertFalse(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `composite with composableAnnotating samples and attaches attributes`() {
        val processor = FakeSpanProcessor()
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                sampler {
                    composite {
                        composableAnnotating(composableAlwaysOn()) {
                            setStringAttribute("sampling.rule", "on")
                        }
                    }
                }
                export { compositeSpanProcessor(processor) }
            }
        }.also(sdks::track)
        sdk.tracerProvider.getTracer("test").startSpan("span").end()
        assertEquals(1, processor.endCalls.size)
        assertEquals("on", processor.endCalls.single().attributes["sampling.rule"])
    }

    @Test
    fun `sampler attributes override span attributes with the same key`() {
        val processor = FakeSpanProcessor()
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                sampler { FakeSampler(samplerAttributes = mapOf("shared.key" to "sampler.value")) }
                export { compositeSpanProcessor(processor) }
            }
        }.also(sdks::track)
        sdk.tracerProvider.getTracer("test").startSpan("span") {
            setStringAttribute("shared.key", "span.value")
        }.end()
        assertEquals("sampler.value", processor.endCalls.single().attributes["shared.key"])
    }

    @Test
    fun `composite with composableAnnotating does not annotate dropped spans`() {
        val processor = FakeSpanProcessor()
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                sampler {
                    composite {
                        composableAnnotating(composableAlwaysOff()) {
                            setStringAttribute("sampling.rule", "off")
                        }
                    }
                }
                export { compositeSpanProcessor(processor) }
            }
        }.also(sdks::track)
        val span = sdk.tracerProvider.getTracer("test").startSpan("span")
        assertFalse(span.isRecording())
        span.end()
        assertEquals(0, processor.endCalls.size)
    }

    @Test
    fun `composite with composableRuleBased samples when a rule matches`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler {
                composite {
                    composableRuleBased {
                        rule({ _, name, _, _, _ -> name == "span" }) { composableAlwaysOn() }
                    }
                }
            }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `composite with composableRuleBased drops when no rule matches`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler {
                composite {
                    composableRuleBased {
                        rule({ _, name, _, _, _ -> name == "other" }) { composableAlwaysOn() }
                    }
                }
            }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertFalse(span.isRecording())
        assertFalse(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `composite with composableRuleBased drops when there are no rules`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler { composite { composableRuleBased { } } }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertFalse(span.isRecording())
        assertFalse(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `composite with composableRuleBased first matching rule wins`() {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler {
                composite {
                    composableRuleBased {
                        rule({ _, _, _, _, _ -> true }) { composableAlwaysOn() }
                        rule({ _, _, _, _, _ -> true }) { composableAlwaysOff() }
                    }
                }
            }
        }
        val span = config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test").startSpan("span")
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `composite with composableRuleBased observes links set at creation time`() {
        val tracer = tracerWith {
            composite {
                composableRuleBased {
                    rule({ _, _, _, _, links -> links.singleOrNull()?.spanContext?.isValid == true }) {
                        composableAlwaysOn()
                    }
                }
            }
        }
        val linked = tracer.startSpan("linked")

        val span = tracer.startSpan("span") { addLink(linked.spanContext) }

        assertTrue(span.isRecording())
        assertTrue(span.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `sampler observes attributes and links set in the span creation lambda`() {
        val sampler = FakeSampler()
        val tracer = tracerWith { sampler }
        val linked = tracer.startSpan("linked")

        tracer.startSpan("span") {
            setStringAttribute("user.key", "user.value")
            addLink(linked.spanContext) { setStringAttribute("link.key", "link.value") }
        }

        assertEquals("user.value", sampler.lastAttributes["user.key"])
        val observed = sampler.lastLinks.single()
        assertEquals(linked.spanContext.spanId, observed.spanContext.spanId)
        assertEquals("link.value", observed.attributes["link.key"])
    }

    @Test
    fun `attribute based sampler drops spans using attributes set at creation time`() {
        val tracer = tracerWith {
            composite {
                composableRuleBased {
                    rule({ _, _, _, attributes, _ -> attributes.attributes["keep"] == true }) {
                        composableAlwaysOn()
                    }
                }
            }
        }

        val kept = tracer.startSpan("kept") { setBooleanAttribute("keep", true) }
        val dropped = tracer.startSpan("dropped") { setBooleanAttribute("keep", false) }

        assertTrue(kept.isRecording())
        assertTrue(kept.spanContext.traceFlags.isSampled)
        assertFalse(dropped.isRecording())
        assertFalse(dropped.spanContext.traceFlags.isSampled)
    }

    @Test
    fun `attributes returned by a custom sampler are applied to the span`() {
        val processor = FakeSpanProcessor()
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                sampler {
                    FakeSampler(
                        SamplingResult.Decision.RECORD_AND_SAMPLE,
                        samplerAttributes = mapOf("sampler.key" to "sampler.value"),
                    )
                }
                export { compositeSpanProcessor(processor) }
            }
        }.also(sdks::track)
        sdk.tracerProvider.getTracer("test").startSpan("span").end()
        assertEquals("sampler.value", processor.endCalls.single().attributes["sampler.key"])
    }

    @Test
    fun `shutting down compat SDK shuts down configured Kotlin sampler`() = kotlinx.coroutines.runBlocking {
        val kotlinSampler = FakeSampler()
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                sampler { kotlinSampler }
            }
        }.also(sdks::track)

        assertEquals(io.opentelemetry.kotlin.export.OperationResultCode.Success, sdk.shutdown())
        assertEquals(1, kotlinSampler.shutdownCount)
    }

    @Test
    fun `shutting down compat SDK shuts down wrapped Kotlin sampler inside built-in sampler`() =
        kotlinx.coroutines.runBlocking {
            val rootSampler = FakeSampler()
            val delegateSampler = FakeSampler()
            val sdk = createCompatOpenTelemetry {
                tracerProvider {
                    sampler {
                        parentBased(
                            root = rootSampler,
                            remoteParentSampled = delegateSampler,
                            localParentSampled = delegateSampler,
                        )
                    }
                }
            }.also(sdks::track)

            assertEquals(io.opentelemetry.kotlin.export.OperationResultCode.Success, sdk.shutdown())
            assertEquals(1, rootSampler.shutdownCount)
            assertEquals(1, delegateSampler.shutdownCount)
        }

    @Test
    fun `shutting down compat SDK shuts down alwaysRecord Kotlin sampler`() = kotlinx.coroutines.runBlocking {
        val kotlinSampler = FakeSampler()
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                sampler { alwaysRecord(kotlinSampler) }
            }
        }.also(sdks::track)

        assertEquals(io.opentelemetry.kotlin.export.OperationResultCode.Success, sdk.shutdown())
        assertEquals(1, kotlinSampler.shutdownCount)
    }

    @Test
    fun `hanging sampler shutdown times out and reports error to SdkErrorHandler`() =
        kotlinx.coroutines.runBlocking {
            val errors = mutableListOf<io.opentelemetry.kotlin.error.SdkError>()
            val errorReported = kotlinx.coroutines.CompletableDeferred<Unit>()
            val hangingSampler = object : Sampler {
                override fun shouldSample(
                    context: io.opentelemetry.kotlin.context.Context,
                    traceIdBytes: ByteArray,
                    name: String,
                    spanKind: io.opentelemetry.kotlin.tracing.SpanKind,
                    attributes: io.opentelemetry.kotlin.attributes.AttributeContainer,
                    links: List<io.opentelemetry.kotlin.tracing.model.SpanLink>,
                ): SamplingResult = FakeSampler().shouldSample(
                    context,
                    traceIdBytes,
                    name,
                    spanKind,
                    attributes,
                    links,
                )

                override val description: String = "hanging"

                override suspend fun shutdown(): io.opentelemetry.kotlin.export.OperationResultCode {
                    kotlinx.coroutines.awaitCancellation()
                }
            }
            val sdk = createCompatOpenTelemetry {
                shutdownTimeout(50)
                errorHandler {
                    errors += it
                    errorReported.complete(Unit)
                }
                tracerProvider {
                    sampler { hangingSampler }
                }
            }.also(sdks::track)

            val result = sdk.shutdown()
            kotlinx.coroutines.withTimeout(5000) { errorReported.await() }
            assertTrue(result is io.opentelemetry.kotlin.export.OperationResultCode.Failure)
            assertEquals(1, errors.size)
        }

    @Test
    fun `shutting down compat SDK forwards shutdown through Kotlin decorator around built-in sampler`() =
        kotlinx.coroutines.runBlocking {
            val leaf = FakeSampler()
            val sdk = createCompatOpenTelemetry {
                tracerProvider {
                    sampler {
                        object : Sampler by alwaysRecord(leaf) {}
                    }
                }
            }.also(sdks::track)

            assertEquals(io.opentelemetry.kotlin.export.OperationResultCode.Success, sdk.shutdown())
            assertEquals(1, leaf.shutdownCount)
        }

    @Test
    fun `shutting down compat SDK deduplicates shared Kotlin sampler across nesting levels`() =
        kotlinx.coroutines.runBlocking {
            val shared = FakeSampler()
            val sdk = createCompatOpenTelemetry {
                tracerProvider {
                    sampler {
                        parentBased(
                            root = alwaysRecord(shared),
                            remoteParentSampled = shared,
                        )
                    }
                }
            }.also(sdks::track)

            assertEquals(io.opentelemetry.kotlin.export.OperationResultCode.Success, sdk.shutdown())
            assertEquals(1, shared.shutdownCount)
        }

    @Test
    fun `shutting down compat SDK shuts down distinct but equal Kotlin samplers`() =
        kotlinx.coroutines.runBlocking {
            var shutdownCount = 0
            data class EqualSampler(val id: String) : Sampler {
                override fun shouldSample(
                    context: io.opentelemetry.kotlin.context.Context,
                    traceIdBytes: ByteArray,
                    name: String,
                    spanKind: io.opentelemetry.kotlin.tracing.SpanKind,
                    attributes: io.opentelemetry.kotlin.attributes.AttributeContainer,
                    links: List<io.opentelemetry.kotlin.tracing.model.SpanLink>,
                ): SamplingResult = FakeSampler().shouldSample(
                    context,
                    traceIdBytes,
                    name,
                    spanKind,
                    attributes,
                    links,
                )

                override val description: String = "equal"

                override suspend fun shutdown(): io.opentelemetry.kotlin.export.OperationResultCode {
                    shutdownCount++
                    return io.opentelemetry.kotlin.export.OperationResultCode.Success
                }

                override fun equals(other: Any?): Boolean = other is EqualSampler
                override fun hashCode(): Int = 0
            }

            val first = EqualSampler("first")
            val second = EqualSampler("second")
            val sdk = createCompatOpenTelemetry {
                tracerProvider {
                    sampler {
                        parentBased(
                            root = first,
                            remoteParentSampled = second,
                        )
                    }
                }
            }.also(sdks::track)

            assertEquals(io.opentelemetry.kotlin.export.OperationResultCode.Success, sdk.shutdown())
            assertEquals(2, shutdownCount)
        }

    @Test
    fun `shutting down compat SDK deduplicates shared sampler across decorated and direct branches`() =
        kotlinx.coroutines.runBlocking {
            val shared = FakeSampler()
            val sdk = createCompatOpenTelemetry {
                tracerProvider {
                    sampler {
                        parentBased(
                            root = object : Sampler by alwaysRecord(shared) {},
                            remoteParentSampled = shared,
                        )
                    }
                }
            }.also(sdks::track)

            assertEquals(io.opentelemetry.kotlin.export.OperationResultCode.Success, sdk.shutdown())
            assertEquals(1, shared.shutdownCount)
        }

    private fun createConfig(
        clock: FakeClock,
        errorHandler: SdkErrorHandler = NoopSdkErrorHandler,
    ): CompatTracerProviderConfig = CompatTracerProviderConfig(clock, errorHandler).apply {
        export { FakeSpanProcessor() }
    }

    private fun tracerWith(action: SamplerConfigDsl.() -> Sampler): Tracer {
        val clock = FakeClock()
        val config = createConfig(clock).apply {
            sampler(action)
        }
        return config.build(
            clock,
            idGenerator,
            spanLimits = noSpanLimits
        ).getTracer("test")
    }
}
