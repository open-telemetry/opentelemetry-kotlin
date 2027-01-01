package io.opentelemetry.kotlin.framework.serialization

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * JSON has no token for a non-finite number, so protobuf JSON writes one as the
 * string `"NaN"`, `"Infinity"` or `"-Infinity"`. The default [kotlinx.serialization.json.Json]
 * throws on them instead, which would lose a whole batch over one measurement.
 */
object OtlpDoubleSerializer : KSerializer<Double> {

    private const val NAN = "NaN"
    private const val POSITIVE_INFINITY = "Infinity"
    private const val NEGATIVE_INFINITY = "-Infinity"

    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("io.opentelemetry.kotlin.OtlpDouble", PrimitiveKind.DOUBLE)

    override fun serialize(encoder: Encoder, value: Double) {
        when {
            value.isNaN() -> encoder.encodeString(NAN)
            value == Double.POSITIVE_INFINITY -> encoder.encodeString(POSITIVE_INFINITY)
            value == Double.NEGATIVE_INFINITY -> encoder.encodeString(NEGATIVE_INFINITY)
            else -> encoder.encodeDouble(value)
        }
    }

    override fun deserialize(decoder: Decoder): Double {
        val primitive = (decoder as? JsonDecoder)?.decodeJsonElement() as? JsonPrimitive
            ?: return decoder.decodeDouble()
        primitive.doubleOrNull?.let { return it }
        return when (primitive.content) {
            NAN -> Double.NaN
            POSITIVE_INFINITY -> Double.POSITIVE_INFINITY
            NEGATIVE_INFINITY -> Double.NEGATIVE_INFINITY
            else -> throw SerializationException("Not a double: ${primitive.content}")
        }
    }
}
