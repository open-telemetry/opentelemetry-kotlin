package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.attributes.AttributeContainer
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.setProcessSdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.model.SpanLink
import io.opentelemetry.kotlin.tracing.sampling.FakeSampler
import io.opentelemetry.kotlin.tracing.sampling.Sampler
import io.opentelemetry.kotlin.tracing.sampling.SamplingResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest

@OptIn(ExperimentalApi::class)
internal class CompatSamplerShutdownTest {

    private val sdks = SdkTracker()

    @BeforeTest
    fun setUp() {
        setProcessSdkErrorHandler(null)
    }

    @AfterTest
    fun tearDown() {
        try {
            sdks.shutdownAll()
        } finally {
            setProcessSdkErrorHandler(null)
        }
    }

    @Test
    fun `shutting down compat SDK shuts down configured Kotlin sampler`() = runBlocking {
        val kotlinSampler = FakeSampler()
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                sampler { kotlinSampler }
            }
        }.also(sdks::track)

        assertEquals(OperationResultCode.Success, sdk.shutdown())
        assertEquals(1, kotlinSampler.shutdownCount)
    }

    @Test
    fun `shutting down compat SDK shuts down wrapped Kotlin sampler inside built-in sampler`() =
        runBlocking {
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

            assertEquals(OperationResultCode.Success, sdk.shutdown())
            assertEquals(1, rootSampler.shutdownCount)
            assertEquals(1, delegateSampler.shutdownCount)
        }

    @Test
    fun `shutting down compat SDK shuts down alwaysRecord Kotlin sampler`() = runBlocking {
        val kotlinSampler = FakeSampler()
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                sampler { alwaysRecord(kotlinSampler) }
            }
        }.also(sdks::track)

        assertEquals(OperationResultCode.Success, sdk.shutdown())
        assertEquals(1, kotlinSampler.shutdownCount)
    }

    @Test
    fun `hanging sampler shutdown times out and reports error to SdkErrorHandler`() = runBlocking {
        val errors = CopyOnWriteArrayList<SdkError>()
        val errorReported = CompletableDeferred<Unit>()
        val hangingSampler = object : Sampler {
            override fun shouldSample(
                context: Context,
                traceIdBytes: ByteArray,
                name: String,
                spanKind: SpanKind,
                attributes: AttributeContainer,
                links: List<SpanLink>,
            ): SamplingResult = FakeSampler().shouldSample(
                context,
                traceIdBytes,
                name,
                spanKind,
                attributes,
                links,
            )

            override val description: String = "hanging"

            override suspend fun shutdown(): OperationResultCode {
                awaitCancellation()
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
        withTimeout(5000) { errorReported.await() }
        assertTrue(result is OperationResultCode.Failure)
        assertSamplerShutdownTimedOut(errors)
    }

    @Test
    fun `non-cancellable hanging sampler shutdown times out without hanging`() = runBlocking {
        val errors = CopyOnWriteArrayList<SdkError>()
        val errorReported = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val nonCancellableSampler = object : Sampler {
            override fun shouldSample(
                context: Context,
                traceIdBytes: ByteArray,
                name: String,
                spanKind: SpanKind,
                attributes: AttributeContainer,
                links: List<SpanLink>,
            ): SamplingResult = FakeSampler().shouldSample(
                context,
                traceIdBytes,
                name,
                spanKind,
                attributes,
                links,
            )

            override val description: String = "non-cancellable"

            override suspend fun shutdown(): OperationResultCode = withContext(NonCancellable) {
                withTimeout(5000) {
                    release.await()
                }
                OperationResultCode.Success
            }
        }
        val sdk = createCompatOpenTelemetry {
            shutdownTimeout(50)
            errorHandler {
                errors += it
                errorReported.complete(Unit)
            }
            tracerProvider {
                sampler { nonCancellableSampler }
            }
        }.also(sdks::track)

        val result = try {
            sdk.shutdown().also {
                withTimeout(5000) { errorReported.await() }
            }
        } finally {
            release.complete(Unit)
        }
        assertTrue(result is OperationResultCode.Failure)
        assertSamplerShutdownTimedOut(errors)
    }

    @Test
    fun `throwing sampler shutdown reports error and still shuts down healthy delegates`() = runBlocking {
        val errors = CopyOnWriteArrayList<SdkError>()
        val healthy = FakeSampler()
        val throwingSampler = object : Sampler {
            override fun shouldSample(
                context: Context,
                traceIdBytes: ByteArray,
                name: String,
                spanKind: SpanKind,
                attributes: AttributeContainer,
                links: List<SpanLink>,
            ): SamplingResult = FakeSampler().shouldSample(
                context,
                traceIdBytes,
                name,
                spanKind,
                attributes,
                links,
            )

            override val description: String = "throwing"

            override suspend fun shutdown(): OperationResultCode {
                error("boom")
            }
        }
        val sdk = createCompatOpenTelemetry {
            errorHandler { errors += it }
            tracerProvider {
                sampler {
                    parentBased(
                        root = throwingSampler,
                        remoteParentSampled = healthy,
                    )
                }
            }
        }.also(sdks::track)

        val result = sdk.shutdown()
        assertEquals(OperationResultCode.Failure, result)
        assertEquals(1, healthy.shutdownCount)
        assertSamplerShutdownError(errors) { it == "boom" }
    }

    @Test
    fun `shutting down compat SDK forwards shutdown through Kotlin decorator around built-in sampler`() =
        runBlocking {
            val leaf = FakeSampler()
            val sdk = createCompatOpenTelemetry {
                tracerProvider {
                    sampler {
                        object : Sampler by alwaysRecord(leaf) {}
                    }
                }
            }.also(sdks::track)

            assertEquals(OperationResultCode.Success, sdk.shutdown())
            assertEquals(1, leaf.shutdownCount)
        }

    @Test
    fun `shutting down compat SDK deduplicates shared Kotlin sampler across nesting levels`() =
        runBlocking {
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

            assertEquals(OperationResultCode.Success, sdk.shutdown())
            assertEquals(1, shared.shutdownCount)
        }

    @Test
    fun `shutting down compat SDK shuts down distinct but equal Kotlin samplers`() = runBlocking {
        val shutdownCount = AtomicInteger(0)
        data class EqualSampler(val id: String) : Sampler {
            override fun shouldSample(
                context: Context,
                traceIdBytes: ByteArray,
                name: String,
                spanKind: SpanKind,
                attributes: AttributeContainer,
                links: List<SpanLink>,
            ): SamplingResult = FakeSampler().shouldSample(
                context,
                traceIdBytes,
                name,
                spanKind,
                attributes,
                links,
            )

            override val description: String = "equal"

            override suspend fun shutdown(): OperationResultCode {
                shutdownCount.incrementAndGet()
                return OperationResultCode.Success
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

        assertEquals(OperationResultCode.Success, sdk.shutdown())
        assertEquals(2, shutdownCount.get())
    }

    @Test
    fun `shutting down compat SDK deduplicates shared sampler across decorated and direct branches`() =
        runBlocking {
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

            assertEquals(OperationResultCode.Success, sdk.shutdown())
            assertEquals(1, shared.shutdownCount)
        }

    private fun assertSamplerShutdownTimedOut(errors: List<SdkError>) {
        assertSamplerShutdownError(errors) { it?.contains("timed out") == true }
    }

    private fun assertSamplerShutdownError(
        errors: List<SdkError>,
        causeCheck: (String?) -> Boolean,
    ) {
        val snapshot = errors.toList()
        assertEquals(snapshot.toString(), 1, snapshot.size)
        val error = snapshot.single() as? SdkError.UserCodeError
            ?: throw AssertionError("Expected UserCodeError, got ${snapshot.single()}")
        assertEquals(SAMPLER_SHUTDOWN_OPERATION, error.message)
        assertTrue("Unexpected cause for $error", causeCheck(error.cause.message))
    }

    private companion object {
        const val SAMPLER_SHUTDOWN_OPERATION = "Sampler.shutdown"
    }
}
