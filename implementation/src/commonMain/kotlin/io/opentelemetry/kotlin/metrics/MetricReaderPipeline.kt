package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.ReportOnce
import io.opentelemetry.kotlin.ThreadLocal
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.error.sdkGuardOrDefaultSuspend
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.export.MetricCollectionRegistration
import io.opentelemetry.kotlin.metrics.export.MetricReader
import io.opentelemetry.kotlin.resource.Resource
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One reader's streams across all meters. Each storage owns its own aggregation state and
 * collection interval, even when another reader selects the same temporality.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#metricreader
 */
internal class MetricReaderPipeline(
    val reader: MetricReader,
    private val resource: Resource,
    private val clock: Clock,
    private val sdkErrorHandler: SdkErrorHandler,
) : MetricCollectionRegistration {
    private data class Stream(val scope: InstrumentationScopeInfo, val descriptor: MetricDescriptor)

    private val storageLock = ReentrantReadWriteLock()
    private val storages = mutableMapOf<Stream, MetricStorage>()
    private var closed = false
    private val collectionMutex = Mutex()
    private val collectingOnThisThread = ThreadLocal<Boolean>()
    private val recursiveCollectionReported = ReportOnce()

    fun getOrCreateStorage(
        scope: InstrumentationScopeInfo,
        descriptor: MetricDescriptor,
        create: (AggregationTemporality, Long) -> MetricStorage,
    ): MetricStorage? = sdkErrorHandler.sdkGuardOrDefault(null, "Failed to register metric storage") {
        val stream = Stream(scope, descriptor)
        storageLock.read {
            if (closed) {
                return null
            }
            storages[stream]?.let { return it }
        }

        // Reader and clock implementations may call back into the SDK.
        val temporality = sdkErrorHandler.guardOrDefault(
            AggregationTemporality.CUMULATIVE,
            "MetricReader.aggregationTemporality failed",
        ) {
            reader.aggregationTemporality(descriptor.sourceInstrument.kind)
        }
        val start = clock.now()
        // The storage factory runs under the write lock and must not invoke user code.
        storageLock.write {
            if (closed) {
                return null
            }
            storages.getOrPut(stream) { create(temporality, start) }
        }
    }

    override suspend fun collectAllMetrics(): List<MetricData> =
        sdkErrorHandler.sdkGuardOrDefaultSuspend(emptyList(), "Metric collection failed") {
            currentCoroutineContext().ensureActive()
            if (collectingOnThisThread.get() == true) {
                reportRecursiveCollection()
                return@sdkGuardOrDefaultSuspend emptyList()
            }
            collectionMutex.withLock {
                currentCoroutineContext().ensureActive()
                // Only mark the synchronous snapshot. A waiter can resume on a different thread.
                collectingOnThisThread.set(true)
                try {
                    collectSnapshot()
                } finally {
                    collectingOnThisThread.set(null)
                }
            }
        }

    private fun reportRecursiveCollection() {
        if (recursiveCollectionReported.tryAcquire()) {
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "MetricCollectionRegistration.collectAllMetrics",
                    message = "Ignoring recursive collection on the same reader.",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
        }
    }

    private fun collectSnapshot(): List<MetricData> {
        val snapshot = storageLock.read { storages.toList() }
        if (snapshot.isEmpty()) {
            return emptyList()
        }
        val timestamp = clock.now()
        return snapshot.mapNotNull { (stream, storage) ->
            sdkErrorHandler.sdkGuardOrDefault(null, "MetricStorage.collect failed") {
                if (!storage.isEnabled) {
                    return@sdkGuardOrDefault null
                }
                storage.collect(resource, stream.scope, timestamp).takeUnless { it.isEmpty }
            }
        }
    }

    suspend fun shutdown(): OperationResultCode = try {
        reader.shutdown()
    } finally {
        // Keep storage available until the reader finishes its final collection.
        close()
    }

    // In-flight collections may finish using their existing snapshot.
    fun close() {
        storageLock.write {
            closed = true
            storages.clear()
        }
    }
}
