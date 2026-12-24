package io.opentelemetry.kotlin.metrics.encode

import io.opentelemetry.kotlin.framework.serialization.SerializableMetricData
import io.opentelemetry.kotlin.framework.serialization.conversion.toSerializable
import io.opentelemetry.kotlin.metrics.data.ExemplarData
import io.opentelemetry.kotlin.metrics.data.FakeDoubleExemplarData
import io.opentelemetry.kotlin.metrics.data.FakeDoubleGaugeData
import io.opentelemetry.kotlin.metrics.data.FakeDoublePoint
import io.opentelemetry.kotlin.metrics.data.FakeLongExemplarData
import io.opentelemetry.kotlin.metrics.data.FakeLongGaugeData
import io.opentelemetry.kotlin.metrics.data.FakeLongPoint
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class JsonMetricEncoderTest {

    @Test
    fun `should successfully decode metric data in JSON format`() {
        // given
        val encoder = JsonMetricEncoder()
        val value = FakeMetricData()

        // when
        val result = encoder.encode(value)

        // then
        assertEquals(
            expected = value.toSerializable(),
            actual = Json.decodeFromString<SerializableMetricData>(result)
        )
    }

    @Test
    fun `should record the data shape and carry exemplars`() {
        // given
        val exemplars: List<ExemplarData> = listOf(FakeLongExemplarData(value = 7))
        val value = FakeMetricData(
            data = FakeLongGaugeData(
                points = listOf(FakeLongPoint(value = 42, exemplars = exemplars))
            )
        )

        // when
        val encoded = Json.decodeFromString<SerializableMetricData>(JsonMetricEncoder().encode(value))

        // then
        assertEquals("LongGauge", encoded.type)
        assertEquals(42, encoded.points.single().longValue)
        assertEquals(null, encoded.points.single().doubleValue)
        assertEquals(7, encoded.points.single().exemplars.single().longValue)
    }

    @Test
    fun `should carry a double point and a double exemplar`() {
        // given
        val exemplars: List<ExemplarData> = listOf(FakeDoubleExemplarData(value = 0.5))
        val value = FakeMetricData(
            data = FakeDoubleGaugeData(
                points = listOf(FakeDoublePoint(value = 2.5, exemplars = exemplars))
            )
        )

        // when
        val encoded = Json.decodeFromString<SerializableMetricData>(JsonMetricEncoder().encode(value))

        // then
        assertEquals("DoubleGauge", encoded.type)
        assertEquals(2.5, encoded.points.single().doubleValue)
        assertEquals(null, encoded.points.single().longValue)
        assertEquals(0.5, encoded.points.single().exemplars.single().doubleValue)
        assertEquals(null, encoded.points.single().exemplars.single().longValue)
    }

    @Test
    fun `should keep a long value that a double cannot hold`() {
        // given
        val big = 9_007_199_254_740_993L // 2^53 + 1, the first long a double rounds
        val value = FakeMetricData(
            data = FakeLongGaugeData(points = listOf(FakeLongPoint(value = big)))
        )

        // when
        val encoded = Json.decodeFromString<SerializableMetricData>(JsonMetricEncoder().encode(value))

        // then
        assertEquals(big, encoded.points.single().longValue)
    }

    @Test
    fun `should match a known JSON sample`() {
        // given
        val expected = """
            {"resource":{"schemaUrl":"schemaUrl","attributes":{"foo":"bar"}},
            "instrumentationScopeInfo":{"name":"name","version":"version",
            "schemaUrl":"schemaUrl","attributes":{"key":"value"}},
            "name":"metric","description":"description","unit":"1",
            "type":"LongGauge","points":[{"attributes":{"key":"value"},
            "startEpochNanos":1000,"epochNanos":2000,"longValue":1}]}
        """.trimIndent().replace("\n", "")

        // when
        val result = JsonMetricEncoder().encode(FakeMetricData())

        // then
        assertEquals(expected, result)
    }

    @Test
    fun `should encode a non-finite double as a string`() {
        // given
        val cases = listOf(
            Double.NaN to """"NaN"""",
            Double.POSITIVE_INFINITY to """"Infinity"""",
            Double.NEGATIVE_INFINITY to """"-Infinity"""",
            1.5 to "1.5", // a finite double stays a JSON number
        )

        for ((value, expected) in cases) {
            // when
            val result = JsonMetricEncoder().encode(
                FakeMetricData(
                    data = FakeDoubleGaugeData(points = listOf(FakeDoublePoint(value = value)))
                )
            )

            // then
            assertTrue(result.contains(""""doubleValue":$expected"""), result)
        }
    }

    @Test
    fun `should read a non-finite double back`() {
        // given
        val value = FakeMetricData(
            data = FakeDoubleGaugeData(
                points = listOf(
                    FakeDoublePoint(value = Double.NEGATIVE_INFINITY),
                    FakeDoublePoint(value = 1.5),
                )
            )
        )

        // when
        val encoded = Json.decodeFromString<SerializableMetricData>(JsonMetricEncoder().encode(value))

        // then
        assertEquals(Double.NEGATIVE_INFINITY, encoded.points.first().doubleValue)
        assertEquals(1.5, encoded.points.last().doubleValue)
    }
}
