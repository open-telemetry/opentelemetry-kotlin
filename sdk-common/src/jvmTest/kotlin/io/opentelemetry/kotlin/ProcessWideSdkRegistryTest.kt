package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.context.FakeCurrentContextStorage
import io.opentelemetry.kotlin.context.installContextStorage
import io.opentelemetry.kotlin.context.uninstallContextStorage
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.error.setProcessSdkErrorHandler
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class ProcessWideSdkRegistryTest {

    @Test
    fun testLastReleaseRacingWithRegistrationKeepsNewSdkActive() {
        val worker = Executors.newSingleThreadExecutor()
        val barrier = CyclicBarrier(2)
        val handler = FakeSdkErrorHandler()
        val storage = FakeCurrentContextStorage()
        var active = ProcessWideSdkRegistry.register(storage, handler)
        try {
            repeat(ITERATIONS) {
                val previous = active
                val release = worker.submit {
                    barrier.await(5, TimeUnit.SECONDS)
                    previous.release()
                }
                barrier.await(5, TimeUnit.SECONDS)
                active = ProcessWideSdkRegistry.register(storage, handler)
                release.get(5, TimeUnit.SECONDS)
                previous.release()

                assertFalse(installContextStorage(storage))
                val error = SdkError.ApiMisuse("api", "message", SdkErrorSeverity.WARNING)
                reportError(error)
                assertSame(error, handler.errors.last())
            }
        } finally {
            worker.shutdownNow()
            active.release()
        }
        assertTrue(installContextStorage(storage))
        assertTrue(uninstallContextStorage(storage))
        assertTrue(setProcessSdkErrorHandler(handler))
        setProcessSdkErrorHandler(null)
    }

    private companion object {
        const val ITERATIONS = 100
    }
}
