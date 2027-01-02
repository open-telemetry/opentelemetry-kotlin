package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.attributes.AttributeValue
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
import io.opentelemetry.kotlin.metrics.aggregation.Aggregator
import io.opentelemetry.kotlin.metrics.aggregation.newAggregator
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.Data
import io.opentelemetry.kotlin.metrics.data.DoubleGaugeDataImpl
import io.opentelemetry.kotlin.metrics.data.DoublePoint
import io.opentelemetry.kotlin.metrics.data.DoubleSumDataImpl
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramDataImpl
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramPoint
import io.opentelemetry.kotlin.metrics.data.HistogramDataImpl
import io.opentelemetry.kotlin.metrics.data.HistogramPoint
import io.opentelemetry.kotlin.metrics.data.LongGaugeDataImpl
import io.opentelemetry.kotlin.metrics.data.LongPoint
import io.opentelemetry.kotlin.metrics.data.LongSumDataImpl
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.data.MetricDataImpl
import io.opentelemetry.kotlin.metrics.data.PointData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import io.opentelemetry.kotlin.resource.Resource
import kotlin.concurrent.Volatile

/**
 * In-memory metric stream that filters attributes, aggregates measurements per attribute set, and
 * produces [MetricData] on collection.
 *
 * Cardinality limits use the synthetic `otel.metric.overflow` attribute set required by the
 * specification:
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#cardinality-limits
 */
internal class AggregatingMetricStorage(
    override val descriptor: MetricDescriptor,
    private val aggregation: Aggregation,
    private val temporality: AggregationTemporality,
    private val clock: Clock,
) : MetricStorage, WritableMetricStorage {

    init {
        require(!descriptor.sourceInstrument.kind.isObservable()) {
            "AggregatingMetricStorage requires a synchronous instrument, got " +
                descriptor.sourceInstrument.kind
        }
    }

    @Volatile
    override var isEnabled: Boolean = aggregation !is Aggregation.Drop

    private val lock = ReentrantReadWriteLock()
    private val series: MutableMap<AttributesModel, Aggregator> = linkedMapOf()
    private val lastSampleEpochNanos: MutableMap<AttributesModel, Long> = mutableMapOf()
    private val creationEpochNanos: Long = clock.now()
    private var lastCollectionEpochNanos: Long = creationEpochNanos

    private val valueType: InstrumentValueType = descriptor.sourceInstrument.valueType
    private val isMonotonic: Boolean = descriptor.sourceInstrument.kind.isMonotonic()
    private val recordSum: Boolean = descriptor.sourceInstrument.kind.recordsSum()
    private val overflowAttributes = AttributesModel(
        attrs = mutableMapOf(OVERFLOW_ATTRIBUTE to AttributeValue.Bool(true)),
    )

    override fun recordLong(
        value: Long,
        attributes: AttributesModel,
        context: Context,
    ) = record(attributes) { it.recordLong(value) }

    override fun recordDouble(
        value: Double,
        attributes: AttributesModel,
        context: Context,
    ) {
        if (value.isFinite()) {
            record(attributes) { it.recordDouble(value) }
        }
    }

    override fun collect(
        resource: Resource,
        instrumentationScopeInfo: InstrumentationScopeInfo,
        timestampEpochNanos: Long,
    ): MetricData = lock.write {
        val keys = series.keys.toList()
        val startEpochNanos = if (temporality == AggregationTemporality.DELTA) {
            lastCollectionEpochNanos
        } else {
            creationEpochNanos
        }
        val points = keys.mapNotNull { key ->
            val epochNanos = if (aggregation is Aggregation.LastValue) {
                lastSampleEpochNanos[key] ?: timestampEpochNanos
            } else {
                timestampEpochNanos
            }
            series[key]?.collect(key, startEpochNanos, epochNanos)
        }
        val data = data(points)

        if (temporality == AggregationTemporality.DELTA) {
            series.clear()
            lastSampleEpochNanos.clear()
        }
        lastCollectionEpochNanos = timestampEpochNanos

        MetricDataImpl(
            resource = resource,
            instrumentationScopeInfo = instrumentationScopeInfo,
            name = descriptor.name,
            description = descriptor.description,
            unit = descriptor.unit,
            data = data,
        )
    }

    private inline fun record(attributes: AttributesModel, action: (Aggregator) -> Unit) {
        if (!isEnabled) {
            return
        }
        lock.write {
            // Read the sample time before mutating the series so a failing clock cannot mix a
            // new value with the previous sample's timestamp.
            val sampleEpochNanos = if (aggregation is Aggregation.LastValue) {
                clock.now()
            } else {
                null
            }
            val processed = descriptor.attributesProcessor.process(attributes)
            val key = stripOverflowMarker(processed)
            val (resolvedKey, aggregator) = if (key in series) {
                key to series.getValue(key)
            } else {
                aggregatorFor(key)
            }
            action(aggregator)
            if (sampleEpochNanos != null) {
                lastSampleEpochNanos[resolvedKey] = sampleEpochNanos
            }
        }
    }

    private fun aggregatorFor(attributes: AttributesModel): Pair<AttributesModel, Aggregator> {
        if (attributes == overflowAttributes) {
            val aggregator = series.getOrPut(overflowAttributes) { newAggregator() }
            return overflowAttributes to aggregator
        }
        // The overflow series occupies one of the cardinality limit's slots, so at most
        // `limit - 1` ordinary attribute sets may exist before overflow starts.
        val maxOrdinarySeries = (descriptor.cardinalityLimit - 1).coerceAtLeast(0)
        val overflowExists = series.containsKey(overflowAttributes)
        val ordinarySeries = series.size - if (overflowExists) {
            1
        } else {
            0
        }
        if (ordinarySeries < maxOrdinarySeries) {
            val aggregator = newAggregator()
            val key = attributes.snapshot()
            series[key] = aggregator
            return key to aggregator
        }
        val aggregator = series.getOrPut(overflowAttributes) { newAggregator() }
        return overflowAttributes to aggregator
    }

    private fun newAggregator(): Aggregator = aggregation.newAggregator(valueType, recordSum)

    private fun data(points: List<PointData>): Data<PointData> = when (aggregation) {
        Aggregation.Drop -> LongGaugeDataImpl(emptyList())
        Aggregation.Sum -> if (valueType == InstrumentValueType.LONG) {
            LongSumDataImpl(points.filterIsInstance<LongPoint>(), isMonotonic, temporality)
        } else {
            DoubleSumDataImpl(points.filterIsInstance<DoublePoint>(), isMonotonic, temporality)
        }
        Aggregation.LastValue -> if (valueType == InstrumentValueType.LONG) {
            LongGaugeDataImpl(points.filterIsInstance<LongPoint>())
        } else {
            DoubleGaugeDataImpl(points.filterIsInstance<DoublePoint>())
        }
        is Aggregation.ExplicitBucketHistogram ->
            HistogramDataImpl(points.filterIsInstance<HistogramPoint>(), temporality)
        is Aggregation.Base2ExponentialBucketHistogram ->
            ExponentialHistogramDataImpl(
                points.filterIsInstance<ExponentialHistogramPoint>(),
                temporality,
            )
    }

    private fun AttributesModel.snapshot(): AttributesModel =
        AttributesModel(attrs = typedAttributes.mapValues { it.value.deepCopy() }.toMutableMap())

    private fun InstrumentKind.isObservable(): Boolean = when (this) {
        InstrumentKind.OBSERVABLE_COUNTER,
        InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
        InstrumentKind.OBSERVABLE_GAUGE,
        -> true
        InstrumentKind.COUNTER,
        InstrumentKind.UP_DOWN_COUNTER,
        InstrumentKind.HISTOGRAM,
        InstrumentKind.GAUGE,
        -> false
    }

    private fun InstrumentKind.isMonotonic(): Boolean = when (this) {
        InstrumentKind.COUNTER,
        InstrumentKind.OBSERVABLE_COUNTER,
        InstrumentKind.HISTOGRAM,
        -> true
        InstrumentKind.UP_DOWN_COUNTER,
        InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
        InstrumentKind.GAUGE,
        InstrumentKind.OBSERVABLE_GAUGE,
        -> false
    }

    private fun InstrumentKind.recordsSum(): Boolean = when (this) {
        InstrumentKind.UP_DOWN_COUNTER,
        InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
        InstrumentKind.GAUGE,
        InstrumentKind.OBSERVABLE_GAUGE,
        -> false
        InstrumentKind.COUNTER,
        InstrumentKind.OBSERVABLE_COUNTER,
        InstrumentKind.HISTOGRAM,
        -> true
    }

    private fun stripOverflowMarker(attributes: AttributesModel): AttributesModel {
        if (!attributes.containsAttribute(OVERFLOW_ATTRIBUTE)) {
            return attributes
        }
        return AttributesModel(
            attrs = attributes.typedAttributes
                .filterKeys { it != OVERFLOW_ATTRIBUTE }
                .mapValues { it.value.deepCopy() }
                .toMutableMap(),
        )
    }

    private fun AttributeValue.deepCopy(): AttributeValue = when (this) {
        is AttributeValue.Str -> AttributeValue.Str(value, -1)
        is AttributeValue.Bool -> this
        is AttributeValue.Long -> this
        is AttributeValue.Double -> this
        is AttributeValue.StrList -> AttributeValue.StrList(value, -1)
        is AttributeValue.BoolList -> AttributeValue.BoolList(value)
        is AttributeValue.LongList -> AttributeValue.LongList(value)
        is AttributeValue.DoubleList -> AttributeValue.DoubleList(value)
        is AttributeValue.Value -> AttributeValue.Value(value)
    }

    private companion object {
        const val OVERFLOW_ATTRIBUTE: String = "otel.metric.overflow"
    }
}
