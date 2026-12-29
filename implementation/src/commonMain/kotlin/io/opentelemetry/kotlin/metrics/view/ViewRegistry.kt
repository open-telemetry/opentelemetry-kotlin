package io.opentelemetry.kotlin.metrics.view

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.metrics.MetricDescriptor
import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
import io.opentelemetry.kotlin.metrics.export.DefaultAggregation
import io.opentelemetry.kotlin.metrics.export.MetricReader
import io.opentelemetry.kotlin.metrics.instrument.Advice
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

/**
 * The Views registered with a MeterProvider. The registry snapshots the Views at construction
 * and uses the provider's fixed reader order for stream conflict checks.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#view
 */
internal class ViewRegistry(
    views: List<View>,
    private val sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
    private val registeredReaders: List<MetricReader> = emptyList(),
) {
    private val namingConflictLock = ReentrantReadWriteLock()
    private val streamsByName =
        mutableMapOf<Triple<Int?, InstrumentationScopeInfo, String>, MutableList<MetricDescriptor>>()
    private val views: List<View> = views.toList()

    /**
     * Returns matching Views in DSL registration order. Warns and skips any matching View whose
     * aggregation is incompatible with the instrument.
     */
    fun findViews(instrument: InstrumentDescriptor, scope: InstrumentationScopeInfo): List<View> =
        views.filter { matches(it.selector, instrument, scope) && isAggregationCompatible(instrument, it) }

    /**
     * Resolves a MetricDescriptor for each matching View that does not drop measurements.
     * Returns the default descriptor only when no compatible View matches.
     */
    fun resolveMetricDescriptors(
        instrumentDescriptor: InstrumentDescriptor,
        scope: InstrumentationScopeInfo,
    ): List<MetricDescriptor> {
        val views = findViews(instrumentDescriptor, scope)
        val metricDescriptors =
            if (views.isEmpty()) {
                listOf(MetricDescriptor.create(instrumentDescriptor, view = null))
            } else {
                views
                    .filterNot { it.aggregation == Aggregation.Drop }
                    .map { view -> MetricDescriptor.create(instrumentDescriptor, view) }
            }
        if (views.isNotEmpty() && metricDescriptors.isNotEmpty()) {
            if (registeredReaders.isEmpty()) {
                checkStreamNames(instrumentDescriptor, scope, metricDescriptors, readerIndex = null, reader = null)
            } else {
                registeredReaders.forEachIndexed { index, reader ->
                    checkStreamNames(instrumentDescriptor, scope, metricDescriptors, index, reader)
                }
            }
        }
        return metricDescriptors
    }

    /** https://opentelemetry.io/docs/specs/otel/metrics/sdk/#instrument-selection-criteria */
    private fun matches(
        selector: InstrumentSelector,
        instrument: InstrumentDescriptor,
        scope: InstrumentationScopeInfo,
    ): Boolean =
        (selector.name == null || matchesWildcard(selector.name, instrument.name)) &&
            (selector.kind == null || selector.kind == instrument.kind) &&
            (selector.unit == null || selector.unit == instrument.unit.orEmpty()) &&
            (selector.meterName == null || selector.meterName == scope.name) &&
            (selector.meterVersion == null || selector.meterVersion == scope.version) &&
            (selector.meterSchemaUrl == null || selector.meterSchemaUrl == scope.schemaUrl)

    /**
     * Matches [value] against a wildcard [pattern], ignoring case: `*` matches any run of characters
     * including none, and `?` matches exactly one.
     *
     * [star] is the position of the most recent `*` in [pattern] and [resume] is how far into [value]
     * that `*` has matched. On a mismatch the `*` absorbs one more character and matching resumes
     * after it. The function is tail recursive, so it compiles to a loop.
     */
    private tailrec fun matchesWildcard(
        pattern: String,
        value: String,
        patternIndex: Int = 0,
        valueIndex: Int = 0,
        star: Int = -1,
        resume: Int = 0,
    ): Boolean {
        val current = pattern.getOrNull(patternIndex)
        return when {
            current == '*' ->
                matchesWildcard(pattern, value, patternIndex + 1, valueIndex, patternIndex, valueIndex)
            valueIndex == value.length -> current == null
            current == '?' || current?.equals(value[valueIndex], ignoreCase = true) == true ->
                matchesWildcard(pattern, value, patternIndex + 1, valueIndex + 1, star, resume)
            star != -1 -> matchesWildcard(pattern, value, star + 1, resume + 1, star, resume + 1)
            else -> false
        }
    }

    private fun isAggregationCompatible(instrument: InstrumentDescriptor, view: View): Boolean {
        val aggregation = view.aggregation
        if (aggregation != null && !aggregation.isCompatibleWith(instrument.kind)) {
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "MeterProviderConfigDsl.view",
                    message = "Ignoring View with aggregation '${aggregation.name}' because it is incompatible " +
                        "with instrument '${instrument.name}' of kind '${instrument.kind}'.",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
            return false
        }
        return true
    }

    private fun checkStreamNames(
        instrumentDescriptor: InstrumentDescriptor,
        scope: InstrumentationScopeInfo,
        metricDescriptors: List<MetricDescriptor>,
        readerIndex: Int?,
        reader: MetricReader?,
    ) {
        for (descriptor in metricDescriptors) {
            val aggregation =
                when (descriptor.aggregation) {
                    null -> resolveDefaultAggregation(instrumentDescriptor, reader)
                    Aggregation.Default -> resolveDefaultAggregation(instrumentDescriptor, reader = null)
                    else -> descriptor.aggregation
                }
            if (aggregation == Aggregation.Drop) {
                continue
            }
            val effective = MetricDescriptor.create(
                sourceInstrument = InstrumentDescriptor(
                    name = descriptor.sourceInstrument.name,
                    unit = descriptor.sourceInstrument.unit,
                    description = descriptor.description,
                    kind = descriptor.sourceInstrument.kind,
                    valueType = descriptor.sourceInstrument.valueType,
                    advice = descriptor.sourceInstrument.advice,
                ),
                view = descriptor.view,
                attributesProcessor = descriptor.attributesProcessor,
                aggregation = aggregation,
            )
            warnIfStreamNameConflicts(scope, readerIndex, effective)
        }
    }

    private fun resolveDefaultAggregation(instrument: InstrumentDescriptor, reader: MetricReader?): Aggregation {
        if (reader != null) {
            sdkErrorHandler
                .guardOrDefault(DefaultAggregation.DEFAULT, details = "MetricReader.defaultAggregation failed") {
                    reader.defaultAggregation(instrument.kind)
                }
                .let {
                    when (it) {
                        DefaultAggregation.DEFAULT -> Aggregation.Default
                        DefaultAggregation.DROP -> Aggregation.Drop
                        DefaultAggregation.SUM -> Aggregation.Sum
                        DefaultAggregation.LAST_VALUE -> Aggregation.LastValue
                        DefaultAggregation.EXPLICIT_BUCKET_HISTOGRAM -> Aggregation.ExplicitBucketHistogram()
                        DefaultAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM -> Aggregation.Base2ExponentialBucketHistogram()
                    }
                }
                .also { aggregation ->
                    if (aggregation != Aggregation.Default && aggregation.isCompatibleWith(instrument.kind)) {
                        return aggregation
                    }
                }
        }
        return when (instrument.kind) {
            InstrumentKind.GAUGE, InstrumentKind.OBSERVABLE_GAUGE -> Aggregation.LastValue
            InstrumentKind.HISTOGRAM -> (instrument.advice as? Advice.Histogram)?.explicitBucketBoundaries
                ?.let { boundaries ->
                    sdkErrorHandler.guardOrDefault(Aggregation.ExplicitBucketHistogram(), "Invalid histogram advice") {
                        Aggregation.ExplicitBucketHistogram(boundaries)
                    }
                }
                ?: Aggregation.ExplicitBucketHistogram()
            InstrumentKind.COUNTER,
            InstrumentKind.UP_DOWN_COUNTER,
            InstrumentKind.OBSERVABLE_COUNTER,
            InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER -> Aggregation.Sum
        }
    }

    private fun warnIfStreamNameConflicts(scope: InstrumentationScopeInfo, readerIndex: Int?, stream: MetricDescriptor) {
        val name = buildString(stream.name.length) {
            stream.name.forEach { char -> append(char.uppercaseChar().lowercaseChar()) }
        }
        val shouldWarn = namingConflictLock.write {
            val streams = streamsByName.getOrPut(Triple(readerIndex, scope, name), ::mutableListOf)
            if (stream in streams) {
                return@write false
            }
            val hasConflict = streams.isNotEmpty()
            streams.add(stream)
            hasConflict
        }
        if (shouldWarn) {
            val readerContext = readerIndex?.let { " for metric reader ${it + 1}" }.orEmpty()
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "MeterProviderConfigDsl.view",
                    message = "Metric stream '${stream.name}' has conflicting descriptors in scope '${scope.name}'" +
                        "$readerContext. Both streams are retained.",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
        }
    }
}
