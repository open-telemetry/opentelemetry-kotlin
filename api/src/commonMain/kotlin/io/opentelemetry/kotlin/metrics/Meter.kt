package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe

/**
 * Provides instruments used to record measurements which are aggregated to metrics.
 *
 * Instruments are obtained through methods provided by this interface.
 *
 * See the [instrument selection guidelines](https://opentelemetry.io/docs/specs/otel/metrics/supplementary-guidelines/#instrument-selection)
 * for help choosing the right instrument.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/api/#meter
 */
@ExperimentalApi
@ThreadSafe
public interface Meter {

    /**
     * Creates a [LongGauge] for recording current integer values.
     *
     * [name] is required and should conform to the
     * [instrument name syntax](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax).
     * [unit] and [description] are optional.
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/api/#gauge-creation
     */
    public fun createLongGauge(
        name: String,
        unit: String? = null,
        description: String? = null,
    ): LongGauge

    /**
     * Creates a [DoubleGauge] for recording current floating-point values.
     *
     * [name] is required and should conform to the
     * [instrument name syntax](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax).
     * [unit] and [description] are optional.
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/api/#gauge-creation
     */
    public fun createDoubleGauge(
        name: String,
        unit: String? = null,
        description: String? = null,
    ): DoubleGauge

    /**
     * Creates a [DoubleUpDownCounter] for recording signed floating-point increments and decrements.
     *
     * [name] is required and should conform to the
     * [instrument name syntax](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax).
     * [unit] and [description] are optional.
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/api/#updowncounter-creation
     */
    public fun createDoubleUpDownCounter(
        name: String,
        unit: String? = null,
        description: String? = null,
    ): DoubleUpDownCounter

    /**
     * Creates a [LongUpDownCounter] for recording signed integer increments and decrements.
     *
     * [name] is required and should conform to the
     * [instrument name syntax](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax).
     * [unit] and [description] are optional.
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/api/#updowncounter-creation
     */
    public fun createLongUpDownCounter(
        name: String,
        unit: String? = null,
        description: String? = null,
    ): LongUpDownCounter

    /**
     * Creates an [ObservableDoubleCounter] for reporting monotonically increasing values during
     * metric collection.
     *
     * [name] is required and should conform to the
     * [instrument name syntax](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax).
     * [unit] and [description] are optional. [callbacks] are registered with the instrument at
     * creation and remain registered until the instrument is closed.
     * Callbacks should follow the rules described in [AsynchronousInstrument.registerCallback].
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/api/#asynchronous-counter-creation
     */
    public fun createObservableDoubleCounter(
        name: String,
        unit: String? = null,
        description: String? = null,
        vararg callbacks: (ObservableDoubleMeasurement) -> Unit,
    ): ObservableDoubleCounter

    /**
     * Creates an [ObservableLongCounter] for reporting monotonically increasing values during
     * metric collection.
     *
     * [name] is required and should conform to the
     * [instrument name syntax](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax).
     * [unit] and [description] are optional. [callbacks] are registered with the instrument at
     * creation and remain registered until the instrument is closed.
     * Callbacks should follow the rules described in [AsynchronousInstrument.registerCallback].
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/api/#asynchronous-counter-creation
     */
    public fun createObservableLongCounter(
        name: String,
        unit: String? = null,
        description: String? = null,
        vararg callbacks: (ObservableLongMeasurement) -> Unit,
    ): ObservableLongCounter

    /**
     * Creates an [ObservableLongUpDownCounter] for reporting additive values during metric
     * collection.
     *
     * [name] is required and should conform to the
     * [instrument name syntax](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax).
     * [unit] and [description] are optional. [callbacks] are registered with the instrument at
     * creation and remain registered until the instrument is closed.
     * Callbacks should follow the rules described in [AsynchronousInstrument.registerCallback].
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/api/#asynchronous-updowncounter-creation
     */
    public fun createObservableLongUpDownCounter(
        name: String,
        unit: String? = null,
        description: String? = null,
        vararg callbacks: (ObservableLongMeasurement) -> Unit,
    ): ObservableLongUpDownCounter

    /**
     * Creates an [ObservableDoubleUpDownCounter] for reporting additive values during metric
     * collection.
     *
     * [name] is required and should conform to the
     * [instrument name syntax](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax).
     * [unit] and [description] are optional. [callbacks] are registered with the instrument at
     * creation and remain registered until the instrument is closed.
     * Callbacks should follow the rules described in [AsynchronousInstrument.registerCallback].
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/api/#asynchronous-updowncounter-creation
     */
    public fun createObservableDoubleUpDownCounter(
        name: String,
        unit: String? = null,
        description: String? = null,
        vararg callbacks: (ObservableDoubleMeasurement) -> Unit,
    ): ObservableDoubleUpDownCounter

    /**
     * Creates an [ObservableLongGauge] for reporting non-additive values during metric collection.
     *
     * [name] is required and should conform to the
     * [instrument name syntax](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax).
     * [unit] and [description] are optional. [callbacks] are registered with the instrument at
     * creation and remain registered until the instrument is closed.
     * Callbacks should follow the rules described in [AsynchronousInstrument.registerCallback].
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/api/#asynchronous-gauge-creation
     */
    public fun createObservableLongGauge(
        name: String,
        unit: String? = null,
        description: String? = null,
        vararg callbacks: (ObservableLongMeasurement) -> Unit,
    ): ObservableLongGauge

    /**
     * Creates an [ObservableDoubleGauge] for reporting non-additive values during metric collection.
     *
     * [name] is required and should conform to the
     * [instrument name syntax](https://opentelemetry.io/docs/specs/otel/metrics/api/#instrument-name-syntax).
     * [unit] and [description] are optional. [callbacks] are registered with the instrument at
     * creation and remain registered until the instrument is closed.
     * Callbacks should follow the rules described in [AsynchronousInstrument.registerCallback].
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/api/#asynchronous-gauge-creation
     */
    public fun createObservableDoubleGauge(
        name: String,
        unit: String? = null,
        description: String? = null,
        vararg callbacks: (ObservableDoubleMeasurement) -> Unit,
    ): ObservableDoubleGauge

    /**
     * Registers one [callback] to observe several asynchronous instruments during collection.
     * [measurement] and [additionalMeasurements] declare which measurements the callback may record.
     * They must belong to this [Meter]. SDK implementations ignore observations on undeclared measurements.
     *
     * The callback should finish promptly and be safe to invoke repeatedly, including from different threads.
     * Closing the returned registration prevents the callback from running on future collections.
     *
     * Callbacks should follow the rules described in [AsynchronousInstrument.registerCallback].
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/api/#multiple-instrument-callbacks
     */
    public fun batchCallback(
        measurement: ObservableMeasurement,
        vararg additionalMeasurements: ObservableMeasurement,
        callback: () -> Unit,
    ): AutoCloseable
}
