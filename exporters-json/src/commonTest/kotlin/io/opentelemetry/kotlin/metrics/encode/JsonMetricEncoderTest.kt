package io.opentelemetry.kotlin.metrics.encode

import io.opentelemetry.kotlin.framework.serialization.SerializableMetricData
import io.opentelemetry.kotlin.framework.serialization.conversion.toSerializable
import io.opentelemetry.kotlin.metrics.data.ExemplarData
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
    fun `should successfully encode metric data in JSON format`() {
        // given
        val encoder = JsonMetricEncoder()
        val value = FakeMetricData()

        // when
        val result = encoder.encode(value)

        // then
        assertTrue {
            result == Json.encodeToString(value.toSerializable())
        }
    }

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
}
