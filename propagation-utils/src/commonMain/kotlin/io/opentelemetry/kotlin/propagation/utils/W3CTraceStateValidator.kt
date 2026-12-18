package io.opentelemetry.kotlin.propagation.utils

/**
 * Validates the keys and values of W3C `tracestate` entries, and caps the number of entries a
 * `tracestate` may hold.
 *
 * https://www.w3.org/TR/trace-context-2/#tracestate-header
 *
 * This complements [W3CTraceStateCodec], which handles the list structure and combined-header
 * size limits. This type validates key/value characters and whether a new entry may be put.
 */
public object W3CTraceStateValidator {

    public const val MAX_ENTRIES: Int = 32
    private const val MAX_KEY_LENGTH = 256
    private const val MAX_VALUE_LENGTH = 256
    private const val CHR_MIN = 0x20
    private const val CHR_MAX = 0x7E
    private const val NBLK_CHR_MIN = 0x21
    private val KEY_REGEX = Regex("^[a-z0-9][a-z0-9_*/@-]*$")

    /**
     * Whether [key] satisfies https://www.w3.org/TR/trace-context-2/#key
     */
    public fun isValidKey(key: String): Boolean {
        if (key.isEmpty() || key.length > MAX_KEY_LENGTH) {
            return false
        }

        return key.matches(KEY_REGEX)
    }

    /**
     * Whether [value] satisfies https://www.w3.org/TR/trace-context-2/#value
     */
    public fun isValidValue(value: String): Boolean {
        // Value must be max 256 characters, printable ASCII except comma and equals
        if (value.isEmpty() || value.length > MAX_VALUE_LENGTH) {
            return false
        }
        if (!value.all { it.isValidTraceStateChar() }) {
            return false
        }
        return value.last().isNonBlankTraceStateChar()
    }

    /**
     * Whether [key] and [value] may be added to [entries]: the key and value must both be valid,
     * and adding a new key must not exceed the maximum number of entries.
     */
    public fun canPut(entries: Map<String, String>, key: String, value: String): Boolean {
        if (!isValidKey(key) || !isValidValue(value)) {
            return false
        }
        return entries.containsKey(key) || entries.size < MAX_ENTRIES
    }

    private fun Char.isValidTraceStateChar(): Boolean {
        // Printable ASCII (0x20-0x7E) except comma (0x2C) and equals (0x3D)
        return this.code in CHR_MIN..CHR_MAX && this != ',' && this != '='
    }

    private fun Char.isNonBlankTraceStateChar(): Boolean {
        // nblk-chr = 0x21-0x7E except comma (0x2C) and equals (0x3D)
        return this.code in NBLK_CHR_MIN..CHR_MAX && this != ',' && this != '='
    }
}
