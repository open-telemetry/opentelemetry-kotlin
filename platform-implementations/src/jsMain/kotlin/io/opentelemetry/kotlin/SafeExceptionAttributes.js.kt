package io.opentelemetry.kotlin

/**
 * Frames come from the JS error's `stack` property. V8 (Node.js, Chrome) frames look like
 * `at foo (file.js:10:5)`. SpiderMonkey and JavaScriptCore frames look like `foo@file.js:10:5`,
 * `global code@file.js:10:5` or `map@[native code]`. The header line with the type and message is
 * not treated as a frame.
 */
public actual fun safeExceptionAttributes(throwable: Throwable): SafeExceptionAttributes = try {
    safeExceptionAttributesWithFrames(throwable, ::jsStackFrames)
} catch (_: dynamic) {
    // A getter (such as `message` or `cause`) threw a value that is not a Throwable, such as
    // `throw 'boom'`. Kotlin's `catch (_: Throwable)` doesn't catch those, so they're caught here
    // and only the type, which doesn't run user code, is reported.
    val type = throwable::class.simpleName
    SafeExceptionAttributes(type = type, message = null, stacktrace = type ?: "Throwable")
}

private const val NATIVE_CODE = "[native code]"

/**
 * Only the first part of a stack is scanned, so a huge message or overridden `stack` can't make
 * exception formatting slow.
 */
private const val MAX_STACK_SCAN_CHARS = 128 * 1024

internal fun jsStackFrames(throwable: Throwable): List<String> {
    val stack = readStack(throwable) ?: return emptyList()
    return parseJsStackFrames(stack)
}

/**
 * Reads `stack`, catching anything a custom getter throws, including values that are not a
 * [Throwable], such as `throw 'boom'`.
 */
private fun readStack(throwable: Throwable): String? = try {
    throwable.asDynamic().stack as? String
} catch (_: dynamic) {
    null
}

/**
 * Parses at most [MAX_FRAMES] frames from the first [MAX_STACK_SCAN_CHARS] characters of [stack].
 * If the stack contains V8 frames, only V8 frames are accepted, so the V8 header line can't be
 * mistaken for an `@`-style frame. Each line is checked in linear time, without regular expressions.
 */
internal fun parseJsStackFrames(stack: String): List<String> {
    val lines = stack.take(MAX_STACK_SCAN_CHARS).lineSequence()
    val parse: (String) -> String? = when {
        lines.any { parseV8Frame(it) != null } -> ::parseV8Frame
        else -> ::parseAtSignFrame
    }
    return lines.mapNotNull(parse).take(MAX_FRAMES).toList()
}

private fun parseV8Frame(line: String): String? {
    if (line.isEmpty() || !line.first().isWhitespace()) {
        return null
    }
    val trimmed = line.trim()
    if (!trimmed.startsWith("at ")) {
        return null
    }
    return trimmed.removePrefix("at ").trim().takeIf { it.isNotEmpty() }
}

private fun parseAtSignFrame(line: String): String? {
    val trimmed = line.trim()
    val atSign = trimmed.lastIndexOf('@')
    if (atSign < 0) {
        return null
    }
    // a "Type: message" header is not a frame, even if the message ends in a location
    if (trimmed.substring(0, atSign).contains(": ")) {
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
