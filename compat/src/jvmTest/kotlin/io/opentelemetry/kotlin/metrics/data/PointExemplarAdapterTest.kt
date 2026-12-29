package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaAttributeKey
import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaDoubleExemplarData
import io.opentelemetry.kotlin.aliases.OtelJavaDoublePointData
import io.opentelemetry.kotlin.aliases.OtelJavaExponentialHistogramBuckets
import io.opentelemetry.kotlin.aliases.OtelJavaExponentialHistogramPointData
import io.opentelemetry.kotlin.aliases.OtelJavaHistogramPointData
import io.opentelemetry.kotlin.aliases.OtelJavaLongExemplarData
import io.opentelemetry.kotlin.aliases.OtelJavaLongPointData
import io.opentelemetry.kotlin.aliases.OtelJavaSpanContext
import io.opentelemetry.kotlin.aliases.OtelJavaTraceFlags
import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class PointExemplarAdapterTest {
    private val attributes = OtelJavaAttributes.of(OtelJavaAttributeKey.stringKey("request.id"), "abc")
    private val spanContext = OtelJavaSpanContext.createFromRemoteParent(
        "12345678901234567890123456789012",
        "1234567890123456",
        OtelJavaTraceFlags.fromByte(0b11),
        OtelJavaTraceState.builder().put("vendor", "value").build(),
    )

    @Test
    fun `long points preserve exemplars without losing integer precision`() {
        for (values in listOf(emptyList(), listOf(Long.MIN_VALUE, Long.MAX_VALUE))) {
            val exemplars = values.map { OtelJavaLongExemplarData.create(attributes, 15, spanContext, it) }.toMutableList()
            val point = object : OtelJavaLongPointData by OtelJavaLongPointData.create(10, 20, OtelJavaAttributes.empty(), -1) {
                override fun getExemplars(): List<OtelJavaLongExemplarData> = exemplars
            }

            val converted = LongPointAdapter(point)
            exemplars.clear()

            assertEquals(values, converted.exemplars.map { it.value })
            converted.exemplars.forEach(::assertMetadata)
        }
    }

    @Test
    fun `double points and histograms preserve exemplars`() {
        for (values in listOf(emptyList(), listOf(1.25, 2.5))) {
            val exemplars = values.map { OtelJavaDoubleExemplarData.create(attributes, 15, spanContext, it) }.toMutableList()
            val doublePoint = OtelJavaDoublePointData.create(10, 20, OtelJavaAttributes.empty(), 2.5, exemplars)
            val histogramPoint = object : OtelJavaHistogramPointData by OtelJavaHistogramPointData.create(
                10,
                20,
                OtelJavaAttributes.empty(),
                3.75,
                true,
                1.25,
                true,
                2.5,
                listOf(2.0),
                listOf(1L, 1L),
            ) {
                override fun getExemplars(): List<OtelJavaDoubleExemplarData> = exemplars
            }
            val exponentialHistogramPoint = OtelJavaExponentialHistogramPointData.create(
                0,
                3.75,
                0,
                true,
                1.25,
                true,
                2.5,
                OtelJavaExponentialHistogramBuckets.create(0, 0, listOf(1L, 1L)),
                OtelJavaExponentialHistogramBuckets.create(0, 0, emptyList()),
                10,
                20,
                OtelJavaAttributes.empty(),
                exemplars,
            )

            val convertedExemplars = listOf(
                DoublePointAdapter(doublePoint).exemplars,
                HistogramPointAdapter(histogramPoint).exemplars,
                ExponentialHistogramPointAdapter(exponentialHistogramPoint).exemplars,
            )
            exemplars.clear()

            for (converted in convertedExemplars) {
                assertEquals(values, converted.map { it.value })
                converted.forEach(::assertMetadata)
            }
        }
    }

    @Test
    fun `exemplars without trace correlation preserve invalid span context`() {
        val longExemplar = OtelJavaLongExemplarData.create(OtelJavaAttributes.empty(), 15, OtelJavaSpanContext.getInvalid(), 1)
        val doubleExemplar = OtelJavaDoubleExemplarData.create(
            OtelJavaAttributes.empty(),
            15,
            OtelJavaSpanContext.getInvalid(),
            1.25,
        )

        val exemplars = listOf(
            LongExemplarDataAdapter(longExemplar),
            DoubleExemplarDataAdapter(doubleExemplar),
        )

        for (exemplar in exemplars) {
            assertFalse(exemplar.spanContext.isValid)
            assertTrue(exemplar.filteredAttributes.isEmpty())
            assertEquals(15L, exemplar.epochNanos)
        }
    }

    private fun assertMetadata(exemplar: ExemplarData) {
        assertEquals(mapOf("request.id" to "abc"), exemplar.filteredAttributes)
        assertEquals(15L, exemplar.epochNanos)
        assertEquals(spanContext.traceId, exemplar.spanContext.traceId)
        assertEquals(spanContext.spanId, exemplar.spanContext.spanId)
        assertTrue(exemplar.spanContext.isValid)
        assertTrue(exemplar.spanContext.isRemote)
        assertTrue(exemplar.spanContext.isSampled)
        assertTrue(exemplar.spanContext.traceFlags.isRandom)
        assertEquals(mapOf("vendor" to "value"), exemplar.spanContext.traceState.asMap())
    }
}
