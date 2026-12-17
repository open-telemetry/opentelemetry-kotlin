package io.opentelemetry.kotlin

/**
 * Converts a number to the [Long] or [Double] that represents it in telemetry. The result's type
 * depends only on the number's type and never on its value, so that an attribute's type is stable:
 *
 * - [Byte], [Short], [Int] and [Long] become a [Long]
 * - [Float] and [Double] become a [Double], even when whole. See [toDecimalDouble] for floats.
 * - null is returned for any other type (e.g. BigDecimal), as converting it could lose precision
 *
 * On JS, where number types can't be distinguished at runtime, any number other than a [Long] is
 * a [Double].
 */
fun Number.toLongOrDoubleOrNull(): Number? = when (this) {
    is Long -> this
    is Double -> this // must precede the narrower types, which also match a Double on JS
    is Float -> toDecimalDouble()
    is Int -> toLong()
    is Short -> toLong()
    is Byte -> toLong()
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
