package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ThreadSafe

/**
 * Holds key-pairs that describe vendor-specific information about a given trace.
 * TraceState is immutable - all mutating operations return a new TraceState instance.
 *
 * https://opentelemetry.io/docs/specs/otel/trace/api/#tracestate
 */
@ThreadSafe
public interface TraceState {

    /**
     * Returns the value associated with the given key, or null if the key is not present.
     */
    public fun get(key: String): String?

    /**
     * Returns the trace state as a map of key-value pairs.
     */
    public fun asMap(): Map<String, String>

    /**
     * Returns a new TraceState with the given key-value pair added at the front (left) of the
     * list. If the key already exists, its value is updated and the entry moves to the front.
     *
     * A TraceState holds at most 32 entries. Adding a new key when 32 entries are already present
     * removes the last (right-most) entry.
     *
     * If the key or the value are invalid, the same TraceState instance is returned. The first invalid
     * entry in the process is reported to the SDK error handler as API misuse; later ones are not.
     *
     * Key requirements (according to https://www.w3.org/TR/trace-context-2/#key):
     * - Must not be blank
     * - Must be max 256 characters
     * - Must begin with a lowercase letter or digit
     * - Can contain a-z, 0-9, _, -, *, /, @, with no separate limits on parts around @
     *
     * Value requirements:
     * - Must be max 256 characters
     * - Must contain only printable ASCII characters (0x20-0x7E) except comma and equals
     */
    public fun put(key: String, value: String): TraceState

    /**
     * Returns a new TraceState with the given key removed.
     * If the key doesn't exist, returns the same TraceState.
     */
    public fun remove(key: String): TraceState
}
