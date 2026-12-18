package io.opentelemetry.kotlin

/**
 * Frames come from the JS error's `stack` property. V8 (Node.js, Chrome) frames look like
 * `at foo (file.js:10:5)` and SpiderMonkey/JavaScriptCore frames like `foo@file.js:10:5`. The
 * header line with the type and message is not treated as a frame.
 */
public actual fun safeExceptionAttributes(throwable: Throwable): SafeExceptionAttributes =
    safeExceptionAttributesWithFrames(throwable, ::jsStackFrames)

private val V8_FRAME = Regex("^\\s+at\\s+(.+)$")
private val AT_SIGN_FRAME = Regex("^\\S*@.*:\\d+:\\d+$")

internal fun jsStackFrames(throwable: Throwable): List<String> {
    val stack = throwable.asDynamic().stack
    if (stack !is String) {
        return emptyList()
    }
    return parseJsStackFrames(stack)
}

internal fun parseJsStackFrames(stack: String): List<String> =
    stack.lineSequence().mapNotNull { line ->
        V8_FRAME.find(line)?.groupValues?.get(1)?.trim()
            ?: line.trim().takeIf { AT_SIGN_FRAME.matches(it) }
    }.toList()
