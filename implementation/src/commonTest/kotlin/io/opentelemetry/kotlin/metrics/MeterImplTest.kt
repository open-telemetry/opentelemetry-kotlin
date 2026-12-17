package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.NoopOpenTelemetry
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import io.opentelemetry.kotlin.metrics.instrument.SdkInstrument
import io.opentelemetry.kotlin.metrics.view.AttributesProcessor
import io.opentelemetry.kotlin.metrics.view.InstrumentSelector
import io.opentelemetry.kotlin.metrics.view.View
import io.opentelemetry.kotlin.metrics.view.ViewRegistry
import io.opentelemetry.kotlin.resource.ResourceImpl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

internal class MeterImplTest {
    class CreateLongGauge {
        @Test
        fun `returns a gauge with the configured instrument and metric descriptors`() {
            val actual = meter().createLongGauge(NAME, UNIT, DESCRIPTION)

            assertDescriptors(actual, InstrumentKind.GAUGE, InstrumentValueType.LONG)
        }

        @Test
        fun `returns a noop gauge when the instrument name is invalid`() {
            val actual = meter().createLongGauge(INVALID_NAME)

            assertSame(noopMeter.createLongGauge(INVALID_NAME), actual)
        }
    }

    class CreateDoubleGauge {
        @Test
        fun `returns a gauge with the configured instrument and metric descriptors`() {
            val actual = meter().createDoubleGauge(NAME, UNIT, DESCRIPTION)

            assertDescriptors(actual, InstrumentKind.GAUGE, InstrumentValueType.DOUBLE)
        }

        @Test
        fun `returns a noop gauge when the instrument name is invalid`() {
            val actual = meter().createDoubleGauge(INVALID_NAME)

            assertSame(noopMeter.createDoubleGauge(INVALID_NAME), actual)
        }
    }

    class CreateLongUpDownCounter {
        @Test
        fun `returns a counter with the configured instrument and metric descriptors`() {
            val actual = meter().createLongUpDownCounter(NAME, UNIT, DESCRIPTION)

            assertDescriptors(actual, InstrumentKind.UP_DOWN_COUNTER, InstrumentValueType.LONG)
        }

        @Test
        fun `returns a noop counter when the instrument name is invalid`() {
            val actual = meter().createLongUpDownCounter(INVALID_NAME)

            assertSame(noopMeter.createLongUpDownCounter(INVALID_NAME), actual)
        }
    }

    class CreateDoubleUpDownCounter {
        @Test
        fun `returns a counter with the configured instrument and metric descriptors`() {
            val actual = meter().createDoubleUpDownCounter(NAME, UNIT, DESCRIPTION)

            assertDescriptors(actual, InstrumentKind.UP_DOWN_COUNTER, InstrumentValueType.DOUBLE)
        }

        @Test
        fun `returns a noop counter when the instrument name is invalid`() {
            val actual = meter().createDoubleUpDownCounter(INVALID_NAME)

            assertSame(noopMeter.createDoubleUpDownCounter(INVALID_NAME), actual)
        }
    }

    private companion object {
        const val DESCRIPTION = "Queue size"
        const val INVALID_NAME = "1.invalid"
        const val NAME = "queue.size"
        const val UNIT = "{item}"

        val byQueue = View(
            selector = InstrumentSelector(meterName = "worker"),
            attributesProcessor = AttributesProcessor.AllowList(setOf("queue")),
        )
        val noopMeter = NoopOpenTelemetry.meterProvider.getMeter("")
        val renamed = View(InstrumentSelector(name = NAME), name = "queue.depth")

        fun meter() = MeterImpl(
            instrumentationScopeInfo = FakeInstrumentationScopeInfo(name = "worker"),
            resource = ResourceImpl(AttributesModel(), null),
            sdkErrorHandler = NoopSdkErrorHandler,
            viewRegistry = ViewRegistry(listOf(renamed, byQueue)),
        )

        fun assertDescriptors(actual: Instrument, expectedKind: InstrumentKind, expectedValueType: InstrumentValueType) {
            val instrument = assertIs<SdkInstrument>(actual)
            val expected = InstrumentDescriptor(NAME, UNIT, DESCRIPTION, expectedKind, expectedValueType)
            assertEquals(expected, instrument.descriptor)
            assertEquals(
                listOf(MetricDescriptor.create(expected, renamed), MetricDescriptor.create(expected, byQueue)),
                instrument.metricDescriptors,
            )
        }
    }
}
