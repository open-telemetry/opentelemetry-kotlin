package io.opentelemetry.kotlin.propagation.utils

private const val PERCENT_CHAR = '%'
private const val PERCENT = 0x25
private const val BYTE_MASK = 0xFF
private const val HEX_SHIFT = 4
private const val HEX_MASK = 0xF
private const val PERCENT_SEQUENCE_LENGTH = 3
private const val OCTET_EXCLAIM = 0x21
private const val OCTET_HASH = 0x23
private const val OCTET_PLUS = 0x2B
private const val OCTET_DASH = 0x2D
private const val OCTET_COLON = 0x3A
private const val OCTET_LT = 0x3C
private const val OCTET_LBRACKET = 0x5B
private const val OCTET_RBRACKET = 0x5D
private const val OCTET_TILDE = 0x7E

private val HEX_UPPER = charArrayOf(
    '0', '1', '2', '3', '4', '5', '6', '7',
    '8', '9', 'A', 'B', 'C', 'D', 'E', 'F',
)

/**
 * Percent-encode bytes outside `baggage-octet`. The `%` byte is also encoded so the
 * decoder can unambiguously distinguish literals from `%HH` sequences.
 *
 * baggage-octet = %x21 / %x23-2B / %x2D-3A / %x3C-5B / %x5D-7E
 */
public fun percentEncodeBaggageValue(value: String): String {
    val sb = StringBuilder(value.length)
    for (byte in value.encodeToByteArray()) {
        val b = byte.toInt() and BYTE_MASK
        if (b == PERCENT || !isBaggageOctet(b)) {
            sb.append(PERCENT_CHAR)
            sb.append(HEX_UPPER[b ushr HEX_SHIFT])
            sb.append(HEX_UPPER[b and HEX_MASK])
        } else {
            sb.append(b.toChar())
        }
    }
    return sb.toString()
}

/**
 * Decodes `%HH` sequences in [value], preserving raw UTF-8 characters.
 * Returns null if [value] contains a malformed `%` sequence.
 */
public fun percentDecodeBaggageValue(value: String): String? {
    if (!value.contains(PERCENT_CHAR)) {
        return value
    }
    val input = value.encodeToByteArray()
    val output = ByteArray(input.size)
    var pos = 0
    var i = 0
    while (i < input.size) {
        val b = input[i].toInt() and BYTE_MASK
        if (b == PERCENT) {
            val decoded = decodeHexPair(input, i) ?: return null
            output[pos++] = decoded.toByte()
            i += PERCENT_SEQUENCE_LENGTH
        } else {
            output[pos++] = input[i]
            i++
        }
    }
    return output.decodeToString(0, pos)
}

private fun decodeHexPair(bytes: ByteArray, start: Int): Int? {
    if (start + 2 >= bytes.size) {
        return null
    }
    val hi = (bytes[start + 1].toInt() and BYTE_MASK).toChar().hexDigitValue()
    val lo = (bytes[start + 2].toInt() and BYTE_MASK).toChar().hexDigitValue()
    if (hi < 0 || lo < 0) {
        return null
    }
    return (hi shl HEX_SHIFT) or lo
}

private fun isBaggageOctet(b: Int): Boolean = when (b) {
    OCTET_EXCLAIM -> true
    in OCTET_HASH..OCTET_PLUS -> true
    in OCTET_DASH..OCTET_COLON -> true
    in OCTET_LT..OCTET_LBRACKET -> true
    in OCTET_RBRACKET..OCTET_TILDE -> true
    else -> false
}
