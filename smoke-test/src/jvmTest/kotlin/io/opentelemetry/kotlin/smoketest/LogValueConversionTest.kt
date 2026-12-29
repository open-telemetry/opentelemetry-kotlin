package io.opentelemetry.kotlin.smoketest

import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.attributes.AttributeValue
import io.opentelemetry.kotlin.attributes.setAttribute
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.createOpenTelemetry
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

internal class LogValueConversionTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `kotlin sdk preserves log body and attribute values`() {
        val processor = FakeLogRecordProcessor()
        val otel = createOpenTelemetry {
            loggerProvider { export { processor } }
        }.also(sdks::track)
        assertConversions(otel, processor)
    }

    @Test
    fun `compat preserves log body and attribute values`() {
        val processor = FakeLogRecordProcessor()
        val otel = createCompatOpenTelemetry {
            loggerProvider { export { processor } }
        }.also(sdks::track)
        assertConversions(otel, processor)
    }

    private fun assertConversions(otel: OpenTelemetry, processor: FakeLogRecordProcessor) {
        val logger = otel.loggerProvider.getLogger("test")
        val cases = logValueConversionCases()
        cases.forEach { case ->
            logger.emit(body = case.input) { setAttribute("value", case.input) }
            assertEquals(case.expectedAttribute, AttributeValue.fromPublic(case.input).toAny(), case.name)
        }
        val logs = processor.logs.map { it.toLogRecordData() }
        assertEquals(cases.size, logs.size)
        cases.zip(logs).forEach { (case, log) ->
            assertEquals(case.expectedBody, log.body, "${case.name}: body")
            assertEquals(case.expectedAttribute, log.attributes["value"], "${case.name}: attribute")
        }
    }
}
