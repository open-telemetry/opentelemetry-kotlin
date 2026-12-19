package io.opentelemetry.kotlin.error

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.framework.ThrowingAttributesBlockCases
import org.junit.Test
import kotlin.test.AfterTest

/**
 * Runs [ThrowingAttributesBlockCases] against the compat SDK.
 */
@OptIn(ExperimentalApi::class)
internal class CompatThrowingAttributesBlockTest {

    private val cases = ThrowingAttributesBlockCases { errorHandler, spanProcessor, logProcessor ->
        createCompatOpenTelemetry {
            errorHandler(errorHandler)
            tracerProvider { export { spanProcessor } }
            loggerProvider { export { logProcessor } }
        }
    }

    @AfterTest
    fun tearDown() = cases.shutdown()

    @Test
    fun logEmitKeepsTheLogRecord() = cases.logEmitKeepsTheLogRecord()

    @Test
    fun addEventKeepsTheEvent() = cases.addEventKeepsTheEvent()

    @Test
    fun addLinkKeepsTheLink() = cases.addLinkKeepsTheLink()

    @Test
    fun throwingCreationBlockStillGivesARecordingSpan() = cases.throwingCreationBlockStillGivesARecordingSpan()

    @Test
    fun throwingLinkBlockInCreationBlockKeepsTheLink() = cases.throwingLinkBlockInCreationBlockKeepsTheLink()
}
