package io.opentelemetry.kotlin

/**
 * Converts a number or unsigned integer to the [Long] or [Double] that represents it in telemetry.
 * The result's type depends only on the value's type (and range for [ULong]) so that an
 * attribute's type is stable:
 *
 * - [Byte], [Short], [Int], [Long], [UByte], [UShort], [UInt], and [ULong] up to
 *   [Long.MAX_VALUE] become a [Long]
 * - [Float] and [Double] become a [Double], even when whole. See [toDecimalDouble] for floats.
 * - null is returned for any other type (e.g. BigDecimal or a [ULong] exceeding [Long.MAX_VALUE]),
 *   as converting it could lose precision
 *
 * On JS, where number types can't be distinguished at runtime, any [Number] other than a [Long] is
 * a [Double].
 */
fun Any.toLongOrDoubleOrNull(): Number? = when (this) {
    is Long -> this
    is Double -> this // must precede the narrower types, which also match a Double on JS
    is Float -> toDecimalDouble()
    is Int -> toLong()
    is Short -> toLong()
    is Byte -> toLong()
    is UByte -> toLong()
    is UShort -> toLong()
    is UInt -> toLong()
    is ULong -> if (this <= Long.MAX_VALUE.toULong()) {
        toLong()
    } else {
        null
    }
    else -> null
}

/**
 * Converts to the double with the same decimal representation, so 1.1f becomes 1.1 rather than
 * 1.100000023841858.
 *
 * On JS this has no effect on a value read from a [FloatArray], as it has already been widened.
 */
fun Float.toDecimalDouble(): Double = when {
    isNaN() || isInfinite() -> toDouble()
    else -> toString().toDouble()
}
