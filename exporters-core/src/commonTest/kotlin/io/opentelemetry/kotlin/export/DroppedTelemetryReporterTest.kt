package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.TestTimeSource

internal class DroppedTelemetryReporterTest {

    @Test
    fun testDropCountedAfterCloseIsReported() {
        val errorHandler = FakeSdkErrorHandler()
        val reporter = DroppedTelemetryReporter(errorHandler, TestTimeSource())
        repeat(3) { reporter.onDropped() }
        reporter.close()

        // a producer that saw a full queue before shutdown, but only counts the drop afterwards
        reporter.onDropped()
        assertEquals(
            listOf(1, 2, 1).map { "$it item(s) dropped because the queue was full" },
            errorHandler.errors.map { it.message },
        )
    }
}
