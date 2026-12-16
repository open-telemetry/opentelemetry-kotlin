package io.opentelemetry.kotlin.metrics.view

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.init.ViewAggregation
import io.opentelemetry.kotlin.metrics.MetricDescriptor
import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor

/**
 * The Views registered with a MeterProvider. Registration only happens at initialization, so the
 * supplied list is copied and later changes to it are ignored.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#view
 */
internal class ViewRegistry(
    views: List<View>,
    private val sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
) {
    private val firstMatches = mutableMapOf<View, Pair<InstrumentDescriptor, InstrumentationScopeInfo>>()
    private val namingConflictLock = ReentrantReadWriteLock()
    private val views: List<View> = views.toList()
    private val viewsWithReportedConflicts = mutableSetOf<View>()

    /**
     * Returns matching Views in registration order. Warns and skips any matching View whose
     * aggregation is incompatible with the instrument.
     */
    fun findViews(instrument: InstrumentDescriptor, scope: InstrumentationScopeInfo): List<View> =
        views.filter { matches(it.selector, instrument, scope) && isAggregationCompatible(instrument, it) }

    /**
     * Resolves a `MetricDescriptor` for each matching `View` that does not drop measurements.
     * Returns the default descriptor only when no compatible `View` matches.
     * Warns once when a `View` assigns the same stream name to distinct instruments.
     */
    fun resolveMetricDescriptors(instrument: InstrumentDescriptor, scope: InstrumentationScopeInfo) =
        findViews(instrument, scope)
            .takeIf(List<View>::isNotEmpty)
            ?.let { views ->
                views.mapNotNull { view ->
                    val aggregation = view.aggregation
                    if (aggregation is Aggregation.Configured && aggregation.strategy == ViewAggregation.DROP) {
                        null
                    } else {
                        warnIfMultipleMatches(view, instrument, scope)
                        MetricDescriptor.create(instrument, view)
                    }
                }
            }
            ?: listOf(MetricDescriptor.create(instrument, view = null))

    private fun isAggregationCompatible(instrument: InstrumentDescriptor, view: View): Boolean {
        val aggregation = view.aggregation
        if (aggregation is Aggregation.Configured && !aggregation.isCompatibleWith(instrument.kind)) {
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

    private fun warnIfMultipleMatches(view: View, instrument: InstrumentDescriptor, scope: InstrumentationScopeInfo) {
        if (view.name != null) {
            val shouldWarn = namingConflictLock.write {
                val match = instrument to scope
                firstMatches.getOrPut(view) { match } != match && viewsWithReportedConflicts.add(view)
            }
            if (shouldWarn) {
                sdkErrorHandler.reportError(
                    SdkError.ApiMisuse(
                        api = "MeterProviderConfigDsl.view",
                        message = "View with stream name '${view.name}' matches multiple instruments. " +
                            "Narrow the selector or omit the stream name.",
                        severity = SdkErrorSeverity.WARNING,
                    )
                )
            }
        }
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
}
