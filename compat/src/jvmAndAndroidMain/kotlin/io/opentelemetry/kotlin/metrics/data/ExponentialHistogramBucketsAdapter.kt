package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaExponentialHistogramBuckets

internal class ExponentialHistogramBucketsAdapter(impl: OtelJavaExponentialHistogramBuckets) : ExponentialHistogramBuckets {
    override val offset: Int = impl.offset
    override val bucketCounts: List<Long> = impl.bucketCounts.toList()
}
