package io.opentelemetry.kotlin.attributes

import io.opentelemetry.kotlin.OpenTelemetryDsl
import io.opentelemetry.kotlin.ThreadSafe

/**
 * Implementations of this interface hold 'attributes' as described in the OTel specification.
 *
 * https://opentelemetry.io/docs/specs/otel/common/#attribute
 */
@OpenTelemetryDsl
@ThreadSafe
public interface AttributesMutator {

    /**
     * Sets an attribute with a boolean value.
     */
    public fun setBooleanAttribute(key: String, value: Boolean)

    /**
     * Sets an attribute with a string value.
     */
    public fun setStringAttribute(key: String, value: String)

    /**
     * Sets an attribute with a long value.
     */
    public fun setLongAttribute(key: String, value: Long)

    /**
     * Sets an attribute with a double value.
     */
    public fun setDoubleAttribute(key: String, value: Double)

    /**
     * Sets an attribute with a list of boolean values.
     */
    public fun setBooleanListAttribute(key: String, value: List<Boolean>)

    /**
     * Sets an attribute with a list of string values.
     */
    public fun setStringListAttribute(key: String, value: List<String>)

    /**
     * Sets an attribute with a list of long values.
     */
    public fun setLongListAttribute(key: String, value: List<Long>)

    /**
     * Sets an attribute with a list of double values.
     */
    public fun setDoubleListAttribute(key: String, value: List<Double>)

    /**
     * Sets an attribute with a byte array value.
     */
    public fun setByteArrayAttribute(key: String, value: ByteArray)

    /**
     * Sets an attribute with an [AnyValue] value.
     */
    public fun setAnyValueAttribute(key: String, value: AnyValue)
}
