package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.init.ViewAggregation
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class AggregationTest {
    class IsCompatibleWith {
        @Test
        fun `returns true for DEFAULT with any instrument kind`() {
            val aggregation = Aggregation.Configured(ViewAggregation.DEFAULT)

            assertTrue(aggregation.isCompatibleWith(InstrumentKind.COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.UP_DOWN_COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.HISTOGRAM))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.GAUGE))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_GAUGE))
        }

        @Test
        fun `returns true for DROP with any instrument kind`() {
            val aggregation = Aggregation.Configured(ViewAggregation.DROP)

            assertTrue(aggregation.isCompatibleWith(InstrumentKind.COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.UP_DOWN_COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.HISTOGRAM))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.GAUGE))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_GAUGE))
        }

        @Test
        fun `returns true for SUM with counters and histograms`() {
            val aggregation = Aggregation.Configured(ViewAggregation.SUM)

            assertTrue(aggregation.isCompatibleWith(InstrumentKind.COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.UP_DOWN_COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.HISTOGRAM))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER))
        }

        @Test
        fun `returns false for SUM with gauges`() {
            val aggregation = Aggregation.Configured(ViewAggregation.SUM)

            assertFalse(aggregation.isCompatibleWith(InstrumentKind.GAUGE))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_GAUGE))
        }

        @Test
        fun `returns true for LAST_VALUE with gauges`() {
            val aggregation = Aggregation.Configured(ViewAggregation.LAST_VALUE)

            assertTrue(aggregation.isCompatibleWith(InstrumentKind.GAUGE))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_GAUGE))
        }

        @Test
        fun `returns false for LAST_VALUE with non-gauge instruments`() {
            val aggregation = Aggregation.Configured(ViewAggregation.LAST_VALUE)

            assertFalse(aggregation.isCompatibleWith(InstrumentKind.COUNTER))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.UP_DOWN_COUNTER))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.HISTOGRAM))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_COUNTER))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER))
        }

        @Test
        fun `returns true for EXPLICIT_BUCKET_HISTOGRAM with counters and histograms`() {
            val aggregation = Aggregation.Configured(ViewAggregation.EXPLICIT_BUCKET_HISTOGRAM)

            assertTrue(aggregation.isCompatibleWith(InstrumentKind.COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.HISTOGRAM))
        }

        @Test
        fun `returns false for EXPLICIT_BUCKET_HISTOGRAM with unsupported instruments`() {
            val aggregation = Aggregation.Configured(ViewAggregation.EXPLICIT_BUCKET_HISTOGRAM)

            assertFalse(aggregation.isCompatibleWith(InstrumentKind.UP_DOWN_COUNTER))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.GAUGE))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_COUNTER))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_GAUGE))
        }

        @Test
        fun `returns true for BASE2_EXPONENTIAL_BUCKET_HISTOGRAM with counters and histograms`() {
            val aggregation = Aggregation.Configured(ViewAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM)

            assertTrue(aggregation.isCompatibleWith(InstrumentKind.COUNTER))
            assertTrue(aggregation.isCompatibleWith(InstrumentKind.HISTOGRAM))
        }

        @Test
        fun `returns false for BASE2_EXPONENTIAL_BUCKET_HISTOGRAM with unsupported instruments`() {
            val aggregation = Aggregation.Configured(ViewAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM)

            assertFalse(aggregation.isCompatibleWith(InstrumentKind.UP_DOWN_COUNTER))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.GAUGE))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_COUNTER))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER))
            assertFalse(aggregation.isCompatibleWith(InstrumentKind.OBSERVABLE_GAUGE))
        }
    }
}
