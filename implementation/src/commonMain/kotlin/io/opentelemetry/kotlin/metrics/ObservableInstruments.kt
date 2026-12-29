package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor

internal abstract class BaseObservableLongInstrument(
    override val descriptor: InstrumentDescriptor,
    override val metricDescriptors: List<MetricDescriptor>,
    private val callbackRegistry: CallbackRegistry,
) : AsynchronousInstrument<ObservableLongMeasurement>, SdkObservableInstrument {

    private val lifecycleLock = ReentrantReadWriteLock()
    private var closed: Boolean = false
    override val measurement: SdkObservableLongMeasurement = SdkObservableLongMeasurement()

    override fun registerCallback(callback: (ObservableLongMeasurement) -> Unit): AutoCloseable {
        return lifecycleLock.write {
            if (closed || metricDescriptors.isEmpty()) {
                AutoCloseable { }
            } else {
                callbackRegistry.register(setOf(this)) {
                    callback(measurement)
                }
            }
        }
    }

    override fun activate(writer: ObservableStorageWriter?, timestampEpochNanos: Long) {
        measurement.activate(writer, timestampEpochNanos)
    }

    override fun deactivate() {
        measurement.deactivate()
    }

    override fun close() {
        lifecycleLock.write {
            if (!closed) {
                closed = true
                callbackRegistry.unregisterAll(this)
            }
        }
    }
}

internal abstract class BaseObservableDoubleInstrument(
    override val descriptor: InstrumentDescriptor,
    override val metricDescriptors: List<MetricDescriptor>,
    private val callbackRegistry: CallbackRegistry,
) : AsynchronousInstrument<ObservableDoubleMeasurement>, SdkObservableInstrument {

    private val lifecycleLock = ReentrantReadWriteLock()
    private var closed: Boolean = false
    override val measurement: SdkObservableDoubleMeasurement = SdkObservableDoubleMeasurement()

    override fun registerCallback(callback: (ObservableDoubleMeasurement) -> Unit): AutoCloseable {
        return lifecycleLock.write {
            if (closed || metricDescriptors.isEmpty()) {
                AutoCloseable { }
            } else {
                callbackRegistry.register(setOf(this)) {
                    callback(measurement)
                }
            }
        }
    }

    override fun activate(writer: ObservableStorageWriter?, timestampEpochNanos: Long) {
        measurement.activate(writer, timestampEpochNanos)
    }

    override fun deactivate() {
        measurement.deactivate()
    }

    override fun close() {
        lifecycleLock.write {
            if (!closed) {
                closed = true
                callbackRegistry.unregisterAll(this)
            }
        }
    }
}

internal class ObservableLongCounterImpl(
    descriptor: InstrumentDescriptor,
    metricDescriptors: List<MetricDescriptor>,
    callbackRegistry: CallbackRegistry,
) : BaseObservableLongInstrument(descriptor, metricDescriptors, callbackRegistry), ObservableLongCounter

internal class ObservableDoubleCounterImpl(
    descriptor: InstrumentDescriptor,
    metricDescriptors: List<MetricDescriptor>,
    callbackRegistry: CallbackRegistry,
) : BaseObservableDoubleInstrument(descriptor, metricDescriptors, callbackRegistry), ObservableDoubleCounter

internal class ObservableLongUpDownCounterImpl(
    descriptor: InstrumentDescriptor,
    metricDescriptors: List<MetricDescriptor>,
    callbackRegistry: CallbackRegistry,
) : BaseObservableLongInstrument(descriptor, metricDescriptors, callbackRegistry), ObservableLongUpDownCounter

internal class ObservableDoubleUpDownCounterImpl(
    descriptor: InstrumentDescriptor,
    metricDescriptors: List<MetricDescriptor>,
    callbackRegistry: CallbackRegistry,
) : BaseObservableDoubleInstrument(descriptor, metricDescriptors, callbackRegistry), ObservableDoubleUpDownCounter
