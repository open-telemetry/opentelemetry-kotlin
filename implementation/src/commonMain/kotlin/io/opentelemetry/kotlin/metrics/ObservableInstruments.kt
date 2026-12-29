package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ReentrantReadWriteLock

internal abstract class BaseObservableLongInstrument(
    override val name: String,
    override val unit: String?,
    override val description: String?,
    private val callbackRegistry: CallbackRegistry,
) : AsynchronousInstrument<ObservableLongMeasurement>, SdkObservableInstrument {

    private val lifecycleLock = ReentrantReadWriteLock()
    private var closed: Boolean = false
    override val measurement: SdkObservableLongMeasurement = SdkObservableLongMeasurement()

    override fun registerCallback(callback: (ObservableLongMeasurement) -> Unit): AutoCloseable {
        return lifecycleLock.write {
            if (closed) {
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
    override val name: String,
    override val unit: String?,
    override val description: String?,
    private val callbackRegistry: CallbackRegistry,
) : AsynchronousInstrument<ObservableDoubleMeasurement>, SdkObservableInstrument {

    private val lifecycleLock = ReentrantReadWriteLock()
    private var closed: Boolean = false
    override val measurement: SdkObservableDoubleMeasurement = SdkObservableDoubleMeasurement()

    override fun registerCallback(callback: (ObservableDoubleMeasurement) -> Unit): AutoCloseable {
        return lifecycleLock.write {
            if (closed) {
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
    name: String,
    unit: String?,
    description: String?,
    callbackRegistry: CallbackRegistry,
) : BaseObservableLongInstrument(name, unit, description, callbackRegistry), ObservableLongCounter

internal class ObservableDoubleCounterImpl(
    name: String,
    unit: String?,
    description: String?,
    callbackRegistry: CallbackRegistry,
) : BaseObservableDoubleInstrument(name, unit, description, callbackRegistry), ObservableDoubleCounter

internal class ObservableLongUpDownCounterImpl(
    name: String,
    unit: String?,
    description: String?,
    callbackRegistry: CallbackRegistry,
) : BaseObservableLongInstrument(name, unit, description, callbackRegistry), ObservableLongUpDownCounter

internal class ObservableDoubleUpDownCounterImpl(
    name: String,
    unit: String?,
    description: String?,
    callbackRegistry: CallbackRegistry,
) : BaseObservableDoubleInstrument(name, unit, description, callbackRegistry), ObservableDoubleUpDownCounter
