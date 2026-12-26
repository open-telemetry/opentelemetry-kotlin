package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.NoopOpenTelemetry
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.init.ViewAggregation
import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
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
import kotlin.test.assertTrue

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

    class CreateObservableLongCounter {
        @Test
        fun `returns an observable counter with the configured instrument and metric descriptors`() {
            val actual = meter().createObservableLongCounter(NAME, UNIT, DESCRIPTION)

            assertDescriptors(actual, InstrumentKind.OBSERVABLE_COUNTER, InstrumentValueType.LONG)
        }

        @Test
        fun `returns a noop observable counter when the instrument name is invalid`() {
            val actual = meter().createObservableLongCounter(INVALID_NAME)

            assertSame(noopMeter.createObservableLongCounter(INVALID_NAME), actual)
        }

        @Test
        fun `returns an observable counter without metric descriptors when all matching views drop`() {
            val drop = View(InstrumentSelector(), aggregation = Aggregation.Configured(ViewAggregation.DROP))

            val actual = meter(listOf(drop)).createObservableLongCounter(NAME)

            assertTrue(assertIs<SdkObservableInstrument>(actual).metricDescriptors.isEmpty())
        }
    }

    class CreateObservableDoubleCounter {
        @Test
        fun `returns an observable counter with the configured instrument and metric descriptors`() {
            val actual = meter().createObservableDoubleCounter(NAME, UNIT, DESCRIPTION)

            assertDescriptors(actual, InstrumentKind.OBSERVABLE_COUNTER, InstrumentValueType.DOUBLE)
        }

        @Test
        fun `returns a noop observable counter when the instrument name is invalid`() {
            val actual = meter().createObservableDoubleCounter(INVALID_NAME)

            assertSame(noopMeter.createObservableDoubleCounter(INVALID_NAME), actual)
        }
    }

    class CreateObservableLongUpDownCounter {
        @Test
        fun `returns an observable counter with the configured instrument and metric descriptors`() {
            val actual = meter().createObservableLongUpDownCounter(NAME, UNIT, DESCRIPTION)

            assertDescriptors(actual, InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER, InstrumentValueType.LONG)
        }

        @Test
        fun `returns a noop observable counter when the instrument name is invalid`() {
            val actual = meter().createObservableLongUpDownCounter(INVALID_NAME)

            assertSame(noopMeter.createObservableLongUpDownCounter(INVALID_NAME), actual)
        }
    }

    class CreateObservableDoubleUpDownCounter {
        @Test
        fun `returns an observable counter with the configured instrument and metric descriptors`() {
            val actual = meter().createObservableDoubleUpDownCounter(NAME, UNIT, DESCRIPTION)

            assertDescriptors(actual, InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER, InstrumentValueType.DOUBLE)
        }

        @Test
        fun `returns a noop observable counter when the instrument name is invalid`() {
            val actual = meter().createObservableDoubleUpDownCounter(INVALID_NAME)

            assertSame(noopMeter.createObservableDoubleUpDownCounter(INVALID_NAME), actual)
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

        fun meter(views: List<View> = listOf(renamed, byQueue)) = MeterImpl(
            instrumentationScopeInfo = FakeInstrumentationScopeInfo(name = "worker"),
            resource = ResourceImpl(AttributesModel(), null),
            sdkErrorHandler = NoopSdkErrorHandler,
            viewRegistry = ViewRegistry(views),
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
