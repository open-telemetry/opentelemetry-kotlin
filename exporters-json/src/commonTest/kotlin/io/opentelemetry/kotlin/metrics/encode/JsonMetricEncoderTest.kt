package io.opentelemetry.kotlin.metrics.encode

import io.opentelemetry.kotlin.framework.serialization.SerializableMetricData
import io.opentelemetry.kotlin.metrics.data.ExemplarData
import io.opentelemetry.kotlin.metrics.data.FakeDoubleExemplarData
import io.opentelemetry.kotlin.metrics.data.FakeDoubleGaugeData
import io.opentelemetry.kotlin.metrics.data.FakeDoublePoint
import io.opentelemetry.kotlin.metrics.data.FakeDoubleSumData
import io.opentelemetry.kotlin.metrics.data.FakeExponentialHistogramData
import io.opentelemetry.kotlin.metrics.data.FakeHistogramData
import io.opentelemetry.kotlin.metrics.data.FakeHistogramPoint
import io.opentelemetry.kotlin.metrics.data.FakeLongExemplarData
import io.opentelemetry.kotlin.metrics.data.FakeLongGaugeData
import io.opentelemetry.kotlin.metrics.data.FakeLongPoint
import io.opentelemetry.kotlin.metrics.data.FakeLongSumData
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class JsonMetricEncoderTest {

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

    @Test
    fun `should record temporality and monotonicity for both sum types`() {
        // given
        val cases = listOf(
            FakeLongSumData() to Triple("LongSum", "CUMULATIVE", true),
            FakeDoubleSumData() to Triple("DoubleSum", "DELTA", false),
        )

        for ((data, expected) in cases) {
            // when
            val encoded = Json.decodeFromString<SerializableMetricData>(JsonMetricEncoder().encode(FakeMetricData(data = data)))

            // then
            assertEquals(expected, Triple(encoded.type, encoded.aggregationTemporality, encoded.isMonotonic))
        }
    }

    @Test
    fun `should carry histogram statistics and drop the absent ones`() {
        // given
        val points = listOf(FakeHistogramPoint(), FakeHistogramPoint(sum = null, min = null, max = null))

        // when
        val result = JsonMetricEncoder().encode(FakeMetricData(data = FakeHistogramData(points = points)))
        val encoded = Json.decodeFromString<SerializableMetricData>(result)

        // then
        assertEquals(Triple("Histogram", "DELTA", null), Triple(encoded.type, encoded.aggregationTemporality, encoded.isMonotonic))
        val expected = """"count":4,"sum":10.0,"min":1.0,"max":4.0,"boundaries":[2.0,3.0],"counts":[1,1,2]"""
        assertTrue(result.contains(expected), "missing $expected in $result")
        assertEquals(listOf(null, null, null), encoded.points.last().let { listOf(it.sum, it.min, it.max) })
    }

    @Test
    fun `should carry the buckets of an exponential histogram`() {
        // when
        val result = JsonMetricEncoder().encode(FakeMetricData(data = FakeExponentialHistogramData()))

        // then
        val encoded = Json.decodeFromString<SerializableMetricData>(result)
        assertEquals("ExponentialHistogram" to "CUMULATIVE", encoded.type to encoded.aggregationTemporality)
        val expected = """"count":5,"sum":12.5,"min":0.5,"max":8.0,"scale":3,"zeroCount":1,"zeroThreshold":0.25,""" +
            """"positiveBuckets":{"offset":2,"bucketCounts":[1,2]},"negativeBuckets":{"offset":-3,"bucketCounts":[1]}"""
        assertTrue(result.contains(expected), "missing $expected in $result")
    }
}
