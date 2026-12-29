package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe

/**
 * Immutable representation of a Status
 */
@ExperimentalApi
@ThreadSafe
public sealed class StatusData(
    public val statusCode: StatusCode,
    public val description: String?
) {

    /**
     * Default status.
     */
    public object Unset : StatusData(StatusCode.UNSET, null)

    /**
     * The operation completed successfully.
     */
    public object Ok : StatusData(StatusCode.OK, null)

    /**
     * The operation completed with an error. An optional description of the error may be provided.
     */
    public class Error(description: String?) : StatusData(StatusCode.ERROR, description) {

        override fun equals(other: Any?): Boolean = other is Error && description == other.description

        override fun hashCode(): Int = description.hashCode()

        override fun toString(): String = "Error(description=$description)"
    }
}
