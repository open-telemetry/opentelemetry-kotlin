package io.opentelemetry.kotlin.behavior.metrics

import io.opentelemetry.kotlin.metrics.ExemplarFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class MeterProviderBehaviorTest {

    @Test
    fun readersStartUnset() {
        assertNull(MeterProviderBehavior().readers)
        assertNull(MeterProviderBehavior().exemplarFilter)
    }

    @Test
    fun staysUnsetWhenNeitherLayerConfiguredReaders() {
        assertNull(MeterProviderBehavior().mergeWith(MeterProviderBehavior()).readers)
    }

    @Test
    fun adoptsReadersFromWhicheverLayerSuppliedThem() {
        val readers = listOf(MetricReaderBehavior())

        assertEquals(
            readers,
            MeterProviderBehavior().mergeWith(MeterProviderBehavior(readers = readers)).readers,
        )
        assertEquals(
            readers,
            MeterProviderBehavior(readers = readers).mergeWith(MeterProviderBehavior()).readers,
        )
    }

    @Test
    fun higherLayerReplacesTheReaderList() {
        val lower = listOf(MetricReaderBehavior(periodic = PeriodicMetricReaderBehavior(interval = 1_000)))
        val higher = listOf(MetricReaderBehavior(pull = PullMetricReaderBehavior()))

        assertEquals(
            higher,
            MeterProviderBehavior(readers = lower).mergeWith(MeterProviderBehavior(readers = higher)).readers,
        )
    }

    @Test
    fun explicitEmptyListClearsLowerReaders() {
        val lower = MeterProviderBehavior(readers = listOf(MetricReaderBehavior()))

        assertEquals(
            emptyList(),
            lower.mergeWith(MeterProviderBehavior(readers = emptyList())).readers,
        )
    }

    @Test
    fun higherExemplarFilterWinsWhileUnsetPreservesLower() {
        val lower = MeterProviderBehavior(exemplarFilter = ExemplarFilter.ALWAYS_ON)
        val higher = MeterProviderBehavior(exemplarFilter = ExemplarFilter.ALWAYS_OFF)
        val unset = MeterProviderBehavior()

        val preserved = lower.mergeWith(unset)
        val adopted = unset.mergeWith(higher)
        val overridden = lower.mergeWith(higher)

        assertEquals(lower, preserved)
        assertEquals(higher, adopted)
        assertEquals(higher, overridden)
    }
}
