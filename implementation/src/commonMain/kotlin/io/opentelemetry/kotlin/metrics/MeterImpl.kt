package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.NoopOpenTelemetry
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import io.opentelemetry.kotlin.metrics.view.ViewRegistry
import io.opentelemetry.kotlin.resource.Resource

internal class MeterImpl(
    val instrumentationScopeInfo: InstrumentationScopeInfo,
    val resource: Resource,
    private val sdkErrorHandler: SdkErrorHandler,
    internal val callbackRegistry: CallbackRegistry = CallbackRegistry(sdkErrorHandler),
    private val viewRegistry: ViewRegistry,
) : Meter {
    override fun createLongGauge(
        name: String,
        unit: String?,
        description: String?,
    ): LongGauge {
        obtainNoopMeterIfInvalid(name)?.let { return it.createLongGauge(name, unit, description) }
        val descriptor = InstrumentDescriptor(
            name,
            unit,
            description,
            InstrumentKind.GAUGE,
            InstrumentValueType.LONG,
        )
        val metricDescriptors = viewRegistry.resolveMetricDescriptors(descriptor, instrumentationScopeInfo)
        return LongGaugeImpl(descriptor, metricDescriptors)
    }

    override fun createDoubleGauge(
        name: String,
        unit: String?,
        description: String?,
    ): DoubleGauge {
        obtainNoopMeterIfInvalid(name)?.let { return it.createDoubleGauge(name, unit, description) }
        val descriptor = InstrumentDescriptor(
            name,
            unit,
            description,
            InstrumentKind.GAUGE,
            InstrumentValueType.DOUBLE,
        )
        val metricDescriptors = viewRegistry.resolveMetricDescriptors(descriptor, instrumentationScopeInfo)
        return DoubleGaugeImpl(descriptor, metricDescriptors)
    }

    override fun createDoubleUpDownCounter(
        name: String,
        unit: String?,
        description: String?,
    ): DoubleUpDownCounter {
        obtainNoopMeterIfInvalid(name)?.let { return it.createDoubleUpDownCounter(name, unit, description) }
        val descriptor = InstrumentDescriptor(
            name,
            unit,
            description,
            InstrumentKind.UP_DOWN_COUNTER,
            InstrumentValueType.DOUBLE,
        )
        val metricDescriptors = viewRegistry.resolveMetricDescriptors(descriptor, instrumentationScopeInfo)
        return DoubleUpDownCounterImpl(descriptor, metricDescriptors)
    }

    override fun createLongUpDownCounter(
        name: String,
        unit: String?,
        description: String?,
    ): LongUpDownCounter {
        obtainNoopMeterIfInvalid(name)?.let { return it.createLongUpDownCounter(name, unit, description) }
        val descriptor = InstrumentDescriptor(
            name,
            unit,
            description,
            InstrumentKind.UP_DOWN_COUNTER,
            InstrumentValueType.LONG,
        )
        val metricDescriptors = viewRegistry.resolveMetricDescriptors(descriptor, instrumentationScopeInfo)
        return LongUpDownCounterImpl(descriptor, metricDescriptors)
    }

    override fun createObservableDoubleCounter(
        name: String,
        unit: String?,
        description: String?,
        vararg callbacks: (ObservableDoubleMeasurement) -> Unit,
    ): ObservableDoubleCounter {
        val noopMeter = obtainNoopMeterIfInvalid(name)
        if (noopMeter != null) {
            return noopMeter.createObservableDoubleCounter(name, unit, description, *callbacks)
        }
        val descriptor = InstrumentDescriptor(
            name,
            unit,
            description,
            InstrumentKind.OBSERVABLE_COUNTER,
            InstrumentValueType.DOUBLE,
        )
        val metricDescriptors = viewRegistry.resolveMetricDescriptors(descriptor, instrumentationScopeInfo)
        val instrument = ObservableDoubleCounterImpl(descriptor, metricDescriptors, callbackRegistry)
        for (callback in callbacks) {
            instrument.registerCallback(callback)
        }
        return instrument
    }

    override fun createObservableLongCounter(
        name: String,
        unit: String?,
        description: String?,
        vararg callbacks: (ObservableLongMeasurement) -> Unit,
    ): ObservableLongCounter {
        val noopMeter = obtainNoopMeterIfInvalid(name)
        if (noopMeter != null) {
            return noopMeter.createObservableLongCounter(name, unit, description, *callbacks)
        }
        val descriptor = InstrumentDescriptor(
            name,
            unit,
            description,
            InstrumentKind.OBSERVABLE_COUNTER,
            InstrumentValueType.LONG,
        )
        val metricDescriptors = viewRegistry.resolveMetricDescriptors(descriptor, instrumentationScopeInfo)
        val instrument = ObservableLongCounterImpl(descriptor, metricDescriptors, callbackRegistry)
        for (callback in callbacks) {
            instrument.registerCallback(callback)
        }
        return instrument
    }

    override fun createObservableLongUpDownCounter(
        name: String,
        unit: String?,
        description: String?,
        vararg callbacks: (ObservableLongMeasurement) -> Unit,
    ): ObservableLongUpDownCounter {
        val noopMeter = obtainNoopMeterIfInvalid(name)
        if (noopMeter != null) {
            return noopMeter.createObservableLongUpDownCounter(name, unit, description, *callbacks)
        }
        val descriptor = InstrumentDescriptor(
            name,
            unit,
            description,
            InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
            InstrumentValueType.LONG,
        )
        val metricDescriptors = viewRegistry.resolveMetricDescriptors(descriptor, instrumentationScopeInfo)
        val instrument = ObservableLongUpDownCounterImpl(descriptor, metricDescriptors, callbackRegistry)
        for (callback in callbacks) {
            instrument.registerCallback(callback)
        }
        return instrument
    }

    override fun createObservableDoubleUpDownCounter(
        name: String,
        unit: String?,
        description: String?,
        vararg callbacks: (ObservableDoubleMeasurement) -> Unit,
    ): ObservableDoubleUpDownCounter {
        val noopMeter = obtainNoopMeterIfInvalid(name)
        if (noopMeter != null) {
            return noopMeter.createObservableDoubleUpDownCounter(name, unit, description, *callbacks)
        }
        val descriptor = InstrumentDescriptor(
            name,
            unit,
            description,
            InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
            InstrumentValueType.DOUBLE,
        )
        val metricDescriptors = viewRegistry.resolveMetricDescriptors(descriptor, instrumentationScopeInfo)
        val instrument = ObservableDoubleUpDownCounterImpl(descriptor, metricDescriptors, callbackRegistry)
        for (callback in callbacks) {
            instrument.registerCallback(callback)
        }
        return instrument
    }

    override fun createObservableLongGauge(
        name: String,
        unit: String?,
        description: String?,
        vararg callbacks: (ObservableLongMeasurement) -> Unit,
    ): ObservableLongGauge {
        val noopMeter = obtainNoopMeterIfInvalid(name) ?: getNoopMeter()
        return noopMeter.createObservableLongGauge(name, unit, description, *callbacks)
    }

    override fun createObservableDoubleGauge(
        name: String,
        unit: String?,
        description: String?,
        vararg callbacks: (ObservableDoubleMeasurement) -> Unit,
    ): ObservableDoubleGauge {
        val noopMeter = obtainNoopMeterIfInvalid(name) ?: getNoopMeter()
        return noopMeter.createObservableDoubleGauge(name, unit, description, *callbacks)
    }

    override fun batchCallback(
        measurement: ObservableMeasurement,
        vararg additionalMeasurements: ObservableMeasurement,
        callback: () -> Unit,
    ): AutoCloseable {
        val noopMeter = getNoopMeter()
        return noopMeter.batchCallback(measurement, *additionalMeasurements, callback = callback)
    }

    /**
     * Returns a noop meter if [name] is not a valid
     * [instrument name](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax),
     * so callers fall back to a noop instrument rather than destabilizing the host or risking a
     * name collision from rewriting. Returns `null` when [name] is valid.
     */
    private fun obtainNoopMeterIfInvalid(name: String): Meter? = if (isValidInstrumentName(name)) {
        null
    } else {
        getNoopMeter()
    }

    private fun getNoopMeter(): Meter = NoopOpenTelemetry.meterProvider.getMeter("")

    /**
     * Checks [name] against the
     * [instrument name syntax](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax):
     * a non-empty ASCII string starting with a letter, followed by up to
     * [MAX_INSTRUMENT_NAME_CHARS] - 1 alphanumeric characters, `_`, `.`, `-`, or `/`.
     */
    private fun isValidInstrumentName(name: String): Boolean {
        if (INSTRUMENT_NAME.matches(name)) {
            return true
        }
        sdkErrorHandler.reportError(
            SdkError.ApiMisuse(
                api = "Instrument.name",
                message = "Instrument name is invalid; returning a noop instrument. " +
                    "Names must be 1-$MAX_INSTRUMENT_NAME_CHARS ASCII characters, start with a letter, " +
                    "and contain only alphanumeric characters, '_', '.', '-', and '/'.",
                severity = SdkErrorSeverity.WARNING,
            )
        )
        return false
    }

    private companion object {
        /**
         * The maximum length instrument names must support, per
         * https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax.
         */
        const val MAX_INSTRUMENT_NAME_CHARS = 255

        val INSTRUMENT_NAME = Regex("^[A-Za-z][A-Za-z0-9_./-]{0,254}$")
    }
}
