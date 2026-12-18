package io.opentelemetry.kotlin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class SafeExceptionAttributesTest {

    @Test
    fun fallbackBoundsUtf8MessageAndBuildsBoundedStackSummary() {
        val attributes = safeExceptionAttributesFallback(IllegalStateException("€".repeat(1024)))

        assertEquals(341, attributes.message?.length)
        assertEquals("${attributes.type}: ${"€".repeat(341)}", attributes.stacktrace)
    }

    @Test
    fun truncationPreservesCompleteCharacters() {
        assertEquals("a".repeat(1024), truncateUtf8("a".repeat(1025)))
        assertEquals("€".repeat(341), truncateUtf8("€".repeat(342)))
        assertEquals("😀".repeat(256), truncateUtf8("😀".repeat(257)))
    }

    @Test
    fun truncationReturnsUnchangedValueWithinLimit() {
        val message = "plain message"

        assertSame(message, truncateUtf8(message))
        assertEquals("é", truncateUtf8("é"))
    }

    @Test
    fun fallbackToleratesHostileMessageAccessor() {
        val attributes = safeExceptionAttributesFallback(HostileMessageThrowable())

        assertEquals(assertNotNull(attributes.type), attributes.message)
        assertEquals(attributes.type, attributes.stacktrace)
    }

    @Test
    fun stacktraceContainsFramesAndCauses() {
        val thrown = try {
            throwWithCause()
        } catch (e: IllegalStateException) {
            e
        }

        val stacktrace = assertNotNull(safeExceptionAttributes(thrown).stacktrace)

        assertTrue(stacktrace.lines().any { it.startsWith("\tat ") }, stacktrace)
        assertTrue(stacktrace.contains("Caused by: "), stacktrace)
        assertTrue(stacktrace.contains("outer"), stacktrace)
        assertTrue(stacktrace.contains("inner"), stacktrace)
    }

    @Test
    fun stacktraceToleratesHostileMessageAccessor() {
        val attributes = safeExceptionAttributes(HostileMessageThrowable())

        assertTrue(assertNotNull(attributes.stacktrace).isNotEmpty())
    }

    @Test
    fun framesAreBounded() {
        val attributes = safeExceptionAttributesWithFrames(IllegalStateException("boom")) {
            List(500) { index -> "frame$index" }
        }

        val frames = assertNotNull(attributes.stacktrace).lines().count { it.startsWith("\tat ") }
        assertEquals(200, frames)
    }

    @Test
    fun frameAccessorThatThrowsIsTolerated() {
        val attributes = safeExceptionAttributesWithFrames(IllegalStateException("boom")) {
            error("frames accessed")
        }

        assertEquals("${attributes.type}: boom\n", attributes.stacktrace)
    }

    @Test
    fun circularCauseIsBounded() {
        val attributes = safeExceptionAttributesWithFrames(CircularThrowable()) { emptyList() }

        assertTrue(assertNotNull(attributes.stacktrace).contains("[CIRCULAR REFERENCE: "))
    }

    @Test
    fun suppressedExceptionsAreBounded() {
        val throwable = IllegalStateException("outer")
        repeat(5) { throwable.addSuppressed(IllegalArgumentException("suppressed$it")) }

        val stacktrace = assertNotNull(
            safeExceptionAttributesWithFrames(throwable) { emptyList() }.stacktrace
        )

        assertEquals(3, stacktrace.lines().count { it.contains("Suppressed: ") }, stacktrace)
    }

    @Test
    fun causesAreBounded() {
        var throwable: Throwable = IllegalArgumentException("root")
        repeat(5) { throwable = IllegalStateException("level$it", throwable) }

        val stacktrace = assertNotNull(
            safeExceptionAttributesWithFrames(throwable) { emptyList() }.stacktrace
        )

        assertEquals(3, stacktrace.lines().count { it.startsWith("Caused by: ") }, stacktrace)
    }

    @Test
    fun hostileCauseAndSuppressedAccessorsAreTolerated() {
        val attributes = safeExceptionAttributesWithFrames(HostileRelationsThrowable()) { emptyList() }

        assertEquals("${attributes.type}: hostile\n", attributes.stacktrace)
    }

    private fun throwWithCause(): Nothing {
        try {
            throw IllegalArgumentException("inner")
        } catch (e: IllegalArgumentException) {
            throw IllegalStateException("outer", e)
        }
    }

    @Suppress("ExceptionRaisedInUnexpectedLocation")
    private class HostileRelationsThrowable : Throwable("hostile") {
        override val cause: Throwable
            get() = error("cause accessed")
    }

    private class CircularThrowable : Throwable("circular") {
        override val cause: Throwable
            get() = this
    }

    @Suppress("ExceptionRaisedInUnexpectedLocation")
    private class HostileMessageThrowable : Throwable() {
        override val message: String
            get() = error("message accessed")
    }
}
