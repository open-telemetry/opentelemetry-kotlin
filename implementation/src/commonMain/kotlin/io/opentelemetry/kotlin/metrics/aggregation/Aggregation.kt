package io.opentelemetry.kotlin.metrics.aggregation

/**
 * A decomposable operation and its configuration overrides for converting measurements into
 * metric points.
 *
 * Configuration is validated when an instance is created, so invalid settings fail fast during
 * SDK initialization rather than while telemetry is being recorded.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#aggregation
 */
internal sealed interface Aggregation {
    val name: String

    /**
     * Ignores every measurement for the stream.
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#drop-aggregation
     */
    data object Drop : Aggregation {
        override val name: String = "drop"
    }

    /**
     * Records the arithmetic sum of the measurements in the stream.
     *
     * The specification defines this aggregation without configuration parameters.
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#sum-aggregation
     */
    data object Sum : Aggregation {
        override val name: String = "sum"
    }

    /**
     * Records the most recent measurement in the stream.
     *
     * The specification defines this aggregation without configuration parameters.
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#last-value-aggregation
     */
    data object LastValue : Aggregation {
        override val name: String = "last_value"
    }

    /**
     * Compresses measurements into [boundaries], recording the count, sum and optionally the
     * minimum and maximum of the population.
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#explicit-bucket-histogram-aggregation
     */
    class ExplicitBucketHistogram private constructor(
        /**
         * Strictly increasing upper bounds for the histogram buckets. This is a snapshot of the
         * list supplied at construction, so later changes to that list cannot bypass validation.
         * Every value is finite because NaN and infinities cannot delimit a bucket.
         */
        val boundaries: List<Double>,
        /** Whether the aggregation collects the minimum and maximum measurements. */
        val recordMinMax: Boolean,
    ) : Aggregation {
        override val name: String = "explicit_bucket_histogram"

        override fun equals(other: Any?): Boolean =
            this === other ||
                other is ExplicitBucketHistogram &&
                boundaries == other.boundaries &&
                recordMinMax == other.recordMinMax

        override fun hashCode(): Int = 31 * boundaries.hashCode() + recordMinMax.hashCode()

        override fun toString(): String =
            "ExplicitBucketHistogram(boundaries=$boundaries, recordMinMax=$recordMinMax)"

        companion object {
            /** Snapshots and validates [boundaries] before exposing them. */
            operator fun invoke(
                boundaries: List<Double> = DEFAULT_EXPLICIT_BUCKET_BOUNDARIES,
                recordMinMax: Boolean = true,
            ): ExplicitBucketHistogram {
                val snapshot = boundaries.toList()
                require(snapshot.all(Double::isFinite)) {
                    "Explicit bucket histogram boundaries must be finite, got $snapshot"
                }
                require(snapshot.zipWithNext().all { (lower, upper) -> lower < upper }) {
                    "Explicit bucket histogram boundaries must be strictly increasing, got $snapshot"
                }
                return ExplicitBucketHistogram(snapshot, recordMinMax)
            }
        }
    }

    /**
     * Compresses measurements into base-2 exponential buckets, recording the count, sum and
     * optionally the minimum and maximum of the population.
     *
     * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#base2-exponential-bucket-histogram-aggregation
     */
    data class Base2ExponentialBucketHistogram(
        /** Maximum number of buckets in each of the positive and negative ranges. */
        val maxSize: Int = DEFAULT_MAX_SIZE,
        /** Maximum scale, controlling the resolution of the bucket boundaries. */
        val maxScale: Int = DEFAULT_MAX_SCALE,
        /** Whether the aggregation collects the minimum and maximum measurements. */
        val recordMinMax: Boolean = true,
    ) : Aggregation {
        override val name: String = "base2_exponential_bucket_histogram"

        init {
            require(maxSize >= MIN_MAX_SIZE) {
                "Base2 exponential histogram maxSize must be at least $MIN_MAX_SIZE, got $maxSize"
            }
            require(maxScale in MIN_MAX_SCALE..DEFAULT_MAX_SCALE) {
                "Base2 exponential histogram maxScale must be between $MIN_MAX_SCALE and " +
                    "$DEFAULT_MAX_SCALE, got $maxScale"
            }
        }
    }

    companion object {
        /**
         * Default explicit bucket boundaries, matching the specification.
         *
         * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#explicit-bucket-histogram-aggregation
         */
        val DEFAULT_EXPLICIT_BUCKET_BOUNDARIES: List<Double> = listOf(
            0.0,
            5.0,
            10.0,
            25.0,
            50.0,
            75.0,
            100.0,
            250.0,
            500.0,
            750.0,
            1000.0,
            2500.0,
            5000.0,
            7500.0,
            10000.0,
        )

        /**
         * Default maximum number of buckets in each of the positive and negative ranges for a
         * base-2 exponential histogram.
         */
        const val DEFAULT_MAX_SIZE: Int = 160

        /** Default maximum scale for a base-2 exponential histogram. */
        const val DEFAULT_MAX_SCALE: Int = 20

        /** Minimum scale supported by a base-2 exponential histogram. */
        const val MIN_MAX_SCALE: Int = -10

        /** A base-2 exponential histogram needs at least two buckets to be able to rescale. */
        const val MIN_MAX_SIZE: Int = 2
    }
}
