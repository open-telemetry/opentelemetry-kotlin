package io.opentelemetry.kotlin

/** Exception fields extracted without allowing a hostile [Throwable] to escape. */
public data class SafeExceptionAttributes(
    val type: String?,
    val message: String?,
    val stacktrace: String?,
)

/** Extracts bounded exception fields without trusting accessors on [throwable]. */
public expect fun safeExceptionAttributes(throwable: Throwable): SafeExceptionAttributes

internal fun safeExceptionAttributesFallback(throwable: Throwable): SafeExceptionAttributes {
    val type = try {
        throwable.exceptionType()
    } catch (_: Throwable) {
        null
    }
    val fallback = type ?: "Throwable"
    val message = try {
        throwable.message?.let(::truncateUtf8)
    } catch (_: Throwable) {
        fallback
    }
    // Common Throwable APIs do not expose causes, suppressed exceptions, and frames consistently
    // enough to format them with bounded traversal. Build a bounded summary instead of invoking
    // the potentially hostile and unbounded stackTraceToString().
    val stacktrace = buildString {
        append(fallback)
        message?.takeIf { it.isNotEmpty() && it != fallback }?.let {
            append(": ").append(it)
        }
    }
    return SafeExceptionAttributes(type, message, stacktrace)
}

internal const val MAX_SAFE_EXCEPTION_MESSAGE_LENGTH: Int = 1024

private const val MAX_CAUSES = 3
private const val MAX_SUPPRESSED = 3
internal const val MAX_FRAMES: Int = 200

/**
 * Extracts exception fields like [safeExceptionAttributesFallback], but also writes the stack frames
 * returned by [frames], causes and suppressed exceptions into the stacktrace, in the same
 * `\tat <frame>` form as the JVM. Traversal is bounded and every accessor is guarded, so a hostile
 * [Throwable] can't crash the caller or produce unbounded output. If formatting fails, the
 * stacktrace falls back to the type and message.
 */
internal fun safeExceptionAttributesWithFrames(
    throwable: Throwable,
    frames: (Throwable) -> List<String>,
): SafeExceptionAttributes {
    val fallback = safeExceptionAttributesFallback(throwable)
    val stacktrace = try {
        buildString {
            BoundedStacktrace(frames).appendThrowable(this, throwable, knownMessage = fallback.message)
            append('\n')
        }
    } catch (_: Throwable) {
        fallback.stacktrace
    }
    return fallback.copy(stacktrace = stacktrace)
}

private class BoundedStacktrace(private val frames: (Throwable) -> List<String>) {
    private val seen = mutableListOf<Throwable>()
    private var causeCount = 0
    private var suppressedCount = 0
    private var frameCount = 0

    fun appendThrowable(
        output: StringBuilder,
        throwable: Throwable,
        caption: String = "",
        indent: String = "",
        knownMessage: String? = null,
    ) {
        val type = safeType(throwable)
        if (seen.any { it === throwable }) {
            output.append(indent).append(caption).append("[CIRCULAR REFERENCE: ").append(type).append(']')
            return
        }
        seen.add(throwable)

        output.append(indent).append(caption).append(type)
        val message = knownMessage ?: safeMessage(throwable)
        message?.takeIf { it.isNotEmpty() && it != type }?.let {
            output.append(": ").append(it)
        }

        for (frame in safeFrames(throwable)) {
            if (frameCount >= MAX_FRAMES) {
                break
            }
            output.append('\n').append(indent).append("\tat ").append(truncateUtf8(frame))
            frameCount++
        }

        for (suppressed in safeSuppressed(throwable)) {
            if (suppressedCount >= MAX_SUPPRESSED) {
                break
            }
            suppressedCount++
            output.append('\n')
            appendThrowable(output, suppressed, "Suppressed: ", "$indent\t")
        }

        if (causeCount < MAX_CAUSES) {
            safeCause(throwable)?.let { cause ->
                causeCount++
                output.append('\n')
                appendThrowable(output, cause, "Caused by: ", indent)
            }
        }
    }

    private fun safeFrames(throwable: Throwable): List<String> = try {
        frames(throwable)
    } catch (_: Throwable) {
        emptyList()
    }
}

private fun safeType(throwable: Throwable): String {
    val type = try {
        throwable.exceptionType()
    } catch (_: Throwable) {
        null
    }
    return type ?: "Throwable"
}

private fun safeMessage(throwable: Throwable): String? = try {
    throwable.message?.let(::truncateUtf8)
} catch (_: Throwable) {
    null
}

private fun safeSuppressed(throwable: Throwable): List<Throwable> = try {
    throwable.suppressedExceptions
} catch (_: Throwable) {
    emptyList()
}

private fun safeCause(throwable: Throwable): Throwable? = try {
    throwable.cause
} catch (_: Throwable) {
    null
}

internal fun truncateUtf8(value: String): String {
    var index = 0
    var byteCount = 0
    while (index < value.length) {
        val first = value[index].code
        val isSurrogatePair = first in 0xD800..0xDBFF &&
            index + 1 < value.length && value[index + 1].code in 0xDC00..0xDFFF
        val bytes = when {
            isSurrogatePair -> 4
            first <= 0x7F -> 1
            first <= 0x7FF -> 2
            else -> 3
        }
        if (byteCount + bytes > MAX_SAFE_EXCEPTION_MESSAGE_LENGTH) {
            break
        }
        byteCount += bytes
        index += when {
            isSurrogatePair -> 2
            else -> 1
        }
    }
    return when (index) {
        value.length -> value
        else -> value.substring(0, index)
    }
}
