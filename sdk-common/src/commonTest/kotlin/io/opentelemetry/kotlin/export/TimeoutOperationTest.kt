package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalApi::class)
internal class TimeoutOperationTest {

    @Test
    fun testReturnsActionResultWhenItCompletesInTime() = runTest {
        assertEquals(OperationResultCode.Success, runWithTimeout(10) { OperationResultCode.Success })
        assertEquals(OperationResultCode.Failure, runWithTimeout(10) { OperationResultCode.Failure })
    }

    @Test
    fun testTimeoutIsReturnedWhenTheTimeoutElapses() = runTest {
        val result = runWithTimeout(10) {
            delay(20)
            OperationResultCode.Success
        }
        assertEquals(OperationResultCode.Timeout, result)
    }

    @Test
    fun testDurationAndMillisecondOverloadsAgree() = runTest {
        assertEquals(
            runWithTimeout(10) { OperationResultCode.Success },
            runWithTimeout(10.milliseconds) { OperationResultCode.Success },
        )
        assertEquals(
            runWithTimeout(10) {
                delay(20)
                OperationResultCode.Success
            },
            runWithTimeout(10.milliseconds) {
                delay(20)
                OperationResultCode.Success
            },
        )
    }

    // Both of these fail if a sub-millisecond budget is carried as whole milliseconds: it becomes
    // zero, and `withTimeout(0)` times out before the action is given a chance to run.
    @Test
    fun testSubMillisecondTimeoutStillLetsTheActionRun() = runTest {
        assertEquals(
            OperationResultCode.Success,
            runWithTimeout(500.microseconds) { OperationResultCode.Success },
        )
    }

    @Test
    fun testShutdownTakesADurationAndKeepsItsPrecision() = runTest {
        val state = MutableShutdownState()
        assertEquals(
            OperationResultCode.Success,
            state.shutdown(500.microseconds) { OperationResultCode.Success },
        )
        assertTrue(state.isShutdown)
    }

    @Test
    fun testTimeoutIsAFailure() {
        assertIs<OperationResultCode.Failure>(OperationResultCode.Timeout)
        // widen to OperationResultCode: Failure's companion and Timeout are distinct object types
        assertNotEquals<OperationResultCode>(OperationResultCode.Failure, OperationResultCode.Timeout)
    }

    @Test
    fun testShutdownTimeoutIsDistinguishedFromFailure() = runTest {
        val state = MutableShutdownState()
        val result = state.shutdown(10) {
            delay(20)
            OperationResultCode.Success
        }
        assertEquals(OperationResultCode.Timeout, result)
        assertTrue(state.isShutdown)
    }

    @Test
    fun testCompositeFlushReportsTimeoutOverGenericFailure() = runTest {
        val composite = CompositeTelemetryCloseable(
            listOf(FailingCloseable, HangingCloseable),
            FakeSdkErrorHandler(),
        )
        assertEquals(OperationResultCode.Timeout, composite.forceFlush())
    }

    private object FailingCloseable : TelemetryCloseable {
        override suspend fun forceFlush(): OperationResultCode = OperationResultCode.Failure
        override suspend fun shutdown(): OperationResultCode = OperationResultCode.Failure
    }

    private object HangingCloseable : TelemetryCloseable {
        override suspend fun forceFlush(): OperationResultCode {
            delay(6000)
            return OperationResultCode.Success
        }

        override suspend fun shutdown(): OperationResultCode {
            delay(6000)
            return OperationResultCode.Success
        }
    }
}
