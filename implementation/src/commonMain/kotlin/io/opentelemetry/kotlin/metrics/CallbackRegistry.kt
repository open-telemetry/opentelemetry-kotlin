package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.ReportOnce
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.NO_ATTRIBUTE_LIMIT
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.error.userCode
import kotlin.concurrent.Volatile

/**
 * Registry for asynchronous metric callbacks and collection wiring.
 *
 * Ensures each callback runs once per collect, observations from one callback share a timestamp,
 * and callbacks are scoped to the reader that is collecting.
 */
internal class CallbackRegistry(
    private val sdkErrorHandler: SdkErrorHandler,
) {
    private val registrationLock = ReentrantReadWriteLock()
    private val collectionLock = ReentrantReadWriteLock()
    private var collecting = false
    private val reentrantCollectionReported = ReportOnce()
    private val registrations = mutableListOf<CallbackRegistration>()

    fun register(
        instruments: Set<SdkObservableInstrument>,
        callback: () -> Unit,
    ): AutoCloseable {
        val registration = CallbackRegistration(instruments, callback)
        registrationLock.write {
            registrations.add(registration)
        }
        return AutoCloseable {
            unregister(registration)
        }
    }

    fun unregisterAll(instrument: SdkObservableInstrument) {
        registrationLock.write {
            registrations.removeAll { instrument in it.instruments }
        }
    }

    private fun unregister(registration: CallbackRegistration) {
        registrationLock.write {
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
        // Measurements are shared across readers. Serialize whole rounds, but keep registration
        // and close independent so callbacks can change registrations from any thread.
        collectionLock.write {
            if (collecting) {
                reportRecursiveCollection()
                return
            }
            collecting = true
            try {
                runCallbacks(activeInstruments, timestampEpochNanos)
            } finally {
                collecting = false
            }
        }
    }

    private fun reportRecursiveCollection() {
        if (reentrantCollectionReported.tryAcquire()) {
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "CallbackRegistry.collect",
                    message = "Ignoring recursive collection from an observable callback.",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
        }
    }

    private fun runCallbacks(
        activeInstruments: Map<SdkObservableInstrument, ObservableStorageWriter>,
        timestampEpochNanos: Long,
    ) {
        val snapshot = registrationLock.read {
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

private class ActiveCollection(
    val writer: ObservableStorageWriter,
    val timestampEpochNanos: Long,
)

internal class SdkObservableLongMeasurement : ObservableLongMeasurement {
    @Volatile private var activeCollection: ActiveCollection? = null

    fun activate(writer: ObservableStorageWriter?, timestampEpochNanos: Long) {
        activeCollection = writer?.let { ActiveCollection(it, timestampEpochNanos) }
    }

    fun deactivate() {
        activeCollection = null
    }

    override fun record(value: Long, attributes: (AttributesMutator.() -> Unit)?) {
        val collection = activeCollection ?: return
        val attrs = AttributesModel(attributeLimit = NO_ATTRIBUTE_LIMIT)
        if (attributes != null) {
            attrs.attributes()
        }
        collection.writer.recordLong(value, attrs, collection.timestampEpochNanos)
    }
}

internal class SdkObservableDoubleMeasurement : ObservableDoubleMeasurement {
    @Volatile private var activeCollection: ActiveCollection? = null

    fun activate(writer: ObservableStorageWriter?, timestampEpochNanos: Long) {
        activeCollection = writer?.let { ActiveCollection(it, timestampEpochNanos) }
    }

    fun deactivate() {
        activeCollection = null
    }

    override fun record(value: Double, attributes: (AttributesMutator.() -> Unit)?) {
        val collection = activeCollection ?: return
        val attrs = AttributesModel(attributeLimit = NO_ATTRIBUTE_LIMIT)
        if (attributes != null) {
            attrs.attributes()
        }
        collection.writer.recordDouble(value, attrs, collection.timestampEpochNanos)
    }
}
