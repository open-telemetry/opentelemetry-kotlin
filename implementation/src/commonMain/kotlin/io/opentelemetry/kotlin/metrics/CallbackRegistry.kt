package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.error.userCode

/**
 * Registry for asynchronous metric callbacks and collection wiring.
 *
 * Ensures each callback runs once per collect, observations from one callback share a timestamp,
 * and callbacks are scoped to the reader that is collecting.
 */
internal class CallbackRegistry(
    private val sdkErrorHandler: SdkErrorHandler,
) {
    private val lock = ReentrantReadWriteLock()
    private val registrations = mutableListOf<CallbackRegistration>()

    fun register(
        instruments: Set<SdkObservableInstrument>,
        callback: () -> Unit,
    ): AutoCloseable {
        val registration = CallbackRegistration(instruments, callback)
        lock.write {
            registrations.add(registration)
        }
        return AutoCloseable {
            unregister(registration)
        }
    }

    fun unregisterAll(instrument: SdkObservableInstrument) {
        lock.write {
            registrations.removeAll { instrument in it.instruments }
        }
    }

    private fun unregister(registration: CallbackRegistration) {
        lock.write {
            registrations.remove(registration)
        }
    }

    /**
     * Runs all callbacks that observe at least one instrument in [activeInstruments] for the
     * collecting reader, using [timestampEpochNanos] for all observations made within each callback.
     */
    fun collect(
        activeInstruments: Map<SdkObservableInstrument, ObservableStorageWriter>,
        timestampEpochNanos: Long,
    ) {
        val snapshot = lock.read {
            registrations.filter { reg -> reg.instruments.any { it in activeInstruments } }
        }
        for (registration in snapshot) {
            for (instrument in registration.instruments) {
                val writer = activeInstruments[instrument]
                instrument.activate(writer, timestampEpochNanos)
            }
            try {
                sdkErrorHandler.sdkGuard("Observable callback failed") {
                    userCode { registration.callback() }
                }
            } finally {
                for (instrument in registration.instruments) {
                    instrument.deactivate()
                }
            }
        }
    }

    private class CallbackRegistration(
        val instruments: Set<SdkObservableInstrument>,
        val callback: () -> Unit,
    )
}

internal interface ObservableStorageWriter {
    fun recordLong(value: Long, attributes: AttributesModel, timestampEpochNanos: Long)
    fun recordDouble(value: Double, attributes: AttributesModel, timestampEpochNanos: Long)
}

internal interface SdkObservableInstrument : Instrument {
    fun activate(writer: ObservableStorageWriter?, timestampEpochNanos: Long)
    fun deactivate()
}

internal class SdkObservableLongMeasurement : ObservableLongMeasurement {
    private var activeWriter: ObservableStorageWriter? = null
    private var activeTimestamp: Long = 0L

    fun activate(writer: ObservableStorageWriter?, timestampEpochNanos: Long) {
        activeWriter = writer
        activeTimestamp = timestampEpochNanos
    }

    fun deactivate() {
        activeWriter = null
        activeTimestamp = 0L
    }

    override fun record(value: Long, attributes: (AttributesMutator.() -> Unit)?) {
        val writer = activeWriter ?: return
        val attrs = AttributesModel()
        if (attributes != null) {
            attrs.attributes()
        }
        writer.recordLong(value, attrs, activeTimestamp)
    }
}

internal class SdkObservableDoubleMeasurement : ObservableDoubleMeasurement {
    private var activeWriter: ObservableStorageWriter? = null
    private var activeTimestamp: Long = 0L

    fun activate(writer: ObservableStorageWriter?, timestampEpochNanos: Long) {
        activeWriter = writer
        activeTimestamp = timestampEpochNanos
    }

    fun deactivate() {
        activeWriter = null
        activeTimestamp = 0L
    }

    override fun record(value: Double, attributes: (AttributesMutator.() -> Unit)?) {
        val writer = activeWriter ?: return
        val attrs = AttributesModel()
        if (attributes != null) {
            attrs.attributes()
        }
        writer.recordDouble(value, attrs, activeTimestamp)
    }
}
