package io.opentelemetry.kotlin.smoketest

import io.opentelemetry.kotlin.attributes.AnyValue

internal data class LogValueConversionCase(
    val name: String,
    val input: Any,
    val expectedBody: Any,
    val expectedAttribute: Any = expectedBody,
)

internal fun logValueConversionCases(): List<LogValueConversionCase> {
    val arrays = listOf(
        LogValueConversionCase(
            "ints",
            intArrayOf(1, 2),
            AnyValue.ListValue(listOf(AnyValue.LongValue(1), AnyValue.LongValue(2))),
            listOf(1L, 2L),
        ),
        LogValueConversionCase(
            "longs",
            longArrayOf(Long.MIN_VALUE, Long.MAX_VALUE),
            AnyValue.ListValue(listOf(AnyValue.LongValue(Long.MIN_VALUE), AnyValue.LongValue(Long.MAX_VALUE))),
            listOf(Long.MIN_VALUE, Long.MAX_VALUE),
        ),
        LogValueConversionCase(
            "shorts",
            shortArrayOf(-1, 2),
            AnyValue.ListValue(listOf(AnyValue.LongValue(-1), AnyValue.LongValue(2))),
            listOf(-1L, 2L),
        ),
        LogValueConversionCase(
            "doubles",
            doubleArrayOf(1.1, 42.0),
            AnyValue.ListValue(listOf(AnyValue.DoubleValue(1.1), AnyValue.DoubleValue(42.0))),
            listOf(1.1, 42.0),
        ),
        LogValueConversionCase(
            "floats",
            floatArrayOf(1.1f, 42.0f),
            AnyValue.ListValue(listOf(AnyValue.DoubleValue(1.1), AnyValue.DoubleValue(42.0))),
            listOf(1.1, 42.0),
        ),
        LogValueConversionCase(
            "booleans",
            booleanArrayOf(true, false),
            AnyValue.ListValue(listOf(AnyValue.BoolValue(true), AnyValue.BoolValue(false))),
            listOf(true, false),
        ),
        LogValueConversionCase(
            "chars",
            charArrayOf('a', '\u03bb'),
            AnyValue.ListValue(listOf(AnyValue.StringValue("a"), AnyValue.StringValue("\u03bb"))),
            listOf("a", "\u03bb"),
        ),
        LogValueConversionCase("bytes", byteArrayOf(1, 2), AnyValue.BytesValue(byteArrayOf(1, 2))),
        LogValueConversionCase("empty bytes", byteArrayOf(), AnyValue.BytesValue(byteArrayOf())),
    )
    val emptyArrays = listOf(
        "empty ints" to intArrayOf(),
        "empty longs" to longArrayOf(),
        "empty shorts" to shortArrayOf(),
        "empty doubles" to doubleArrayOf(),
        "empty floats" to floatArrayOf(),
        "empty booleans" to booleanArrayOf(),
        "empty chars" to charArrayOf(),
    ).map { (name, input) ->
        LogValueConversionCase(name, input, AnyValue.ListValue(emptyList()), emptyList<Any>())
    }
    val floats = listOf(
        LogValueConversionCase("decimal float", 1.1f, 1.1),
        LogValueConversionCase("negative float", -1.1f, -1.1),
        LogValueConversionCase("whole float", 42.0f, 42.0),
        LogValueConversionCase("negative zero", -0.0f, -0.0),
        LogValueConversionCase("positive infinity", Float.POSITIVE_INFINITY, Double.POSITIVE_INFINITY),
        LogValueConversionCase("negative infinity", Float.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY),
    )
    return (arrays + emptyArrays + floats).flatMap { case ->
        val structured = case.expectedBody as? AnyValue ?: AnyValue.DoubleValue(case.expectedBody as Double)
        val listBody = AnyValue.ListValue(listOf(structured))
        val listAttribute = if (case.expectedBody is AnyValue) {
            listBody
        } else {
            listOf(case.expectedAttribute)
        }
        listOf(
            case,
            LogValueConversionCase(
                "${case.name} in map",
                mapOf("value" to case.input),
                AnyValue.MapValue(mapOf("value" to structured)),
            ),
            LogValueConversionCase(
                "${case.name} in list",
                listOf(case.input),
                listBody,
                listAttribute,
            ),
            LogValueConversionCase(
                "${case.name} in object array",
                arrayOf(case.input),
                listBody,
                listAttribute,
            ),
        )
    }
}
