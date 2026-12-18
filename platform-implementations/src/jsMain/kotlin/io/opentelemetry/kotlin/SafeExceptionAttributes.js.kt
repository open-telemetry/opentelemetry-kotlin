package io.opentelemetry.kotlin

/**
 * Frames come from the JS error's `stack` property. V8 (Node.js, Chrome) frames look like
 * `at foo (file.js:10:5)`. SpiderMonkey and JavaScriptCore frames look like `foo@file.js:10:5`,
 * `global code@file.js:10:5` or `map@[native code]`. The header line with the type and message is
 * not treated as a frame.
 */
public actual fun safeExceptionAttributes(throwable: Throwable): SafeExceptionAttributes =
    safeExceptionAttributesWithFrames(throwable, ::jsStackFrames)

private const val NATIVE_CODE = "[native code]"

internal fun jsStackFrames(throwable: Throwable): List<String> {
    val stack = throwable.asDynamic().stack
    if (stack !is String) {
        return emptyList()
    }
    return parseJsStackFrames(stack)
}

/**
 * Parses at most [MAX_FRAMES] frames from [stack]. Each line is checked in linear time, without
 * regular expressions, so a long or hostile exception message can't stall the caller.
 */
internal fun parseJsStackFrames(stack: String): List<String> =
    stack.lineSequence()
        .mapNotNull(::parseJsStackFrame)
        .take(MAX_FRAMES)
        .toList()

private fun parseJsStackFrame(line: String): String? {
    val trimmed = line.trim()
    if (trimmed.isEmpty()) {
        return null
    }
    if (line.first().isWhitespace() && trimmed.startsWith("at ")) {
        return trimmed.removePrefix("at ").trim().takeIf { it.isNotEmpty() }
    }
    val atSign = trimmed.lastIndexOf('@')
    if (atSign < 0) {
        return null
    }
    val location = trimmed.substring(atSign + 1)
    return trimmed.takeIf { location == NATIVE_CODE || endsWithLineAndColumn(location) }
}

/**
 * Whether [location] ends with `:<line>:<column>`, as in `file.js:10:5`.
 */
private fun endsWithLineAndColumn(location: String): Boolean {
    val columnStart = location.lastIndexOf(':') + 1
    if (columnStart <= 0) {
        return false
    }
    val lineStart = location.lastIndexOf(':', columnStart - 2) + 1
    if (lineStart <= 0) {
        return false
    }
    return location.isDigits(columnStart, location.length) && location.isDigits(lineStart, columnStart - 1)
}

private fun String.isDigits(start: Int, end: Int): Boolean =
    start < end && (start until end).all { this[it].isDigit() }
