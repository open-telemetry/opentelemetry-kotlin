package io.opentelemetry.kotlin

import kotlin.test.Test
import kotlin.test.assertEquals

internal class JsStackFramesTest {

    @Test
    fun parsesV8Frames() {
        val stack = "IllegalStateException: boom\n" +
            "    at foo (file.js:10:5)\n" +
            "    at file.js:20:1"

        assertEquals(listOf("foo (file.js:10:5)", "file.js:20:1"), parseJsStackFrames(stack))
    }

    @Test
    fun parsesAtSignFrames() {
        val stack = "foo@file.js:10:5\n" +
            "@file.js:20:1\n"

        assertEquals(listOf("foo@file.js:10:5", "@file.js:20:1"), parseJsStackFrames(stack))
    }

    @Test
    fun parsesJavaScriptCoreFrames() {
        val stack = "global code@file.js:10:5\n" +
            "map@[native code]\n" +
            "foo@http://localhost:8080/file.js:3:7"

        assertEquals(
            listOf("global code@file.js:10:5", "map@[native code]", "foo@http://localhost:8080/file.js:3:7"),
            parseJsStackFrames(stack),
        )
    }

    @Test
    fun ignoresHeaderContainingAtSign() {
        assertEquals(emptyList(), parseJsStackFrames("Error: user@example.com not found"))
    }

    @Test
    fun ignoresLongLineOfAtSigns() {
        assertEquals(emptyList(), parseJsStackFrames("@".repeat(100_000)))
    }

    @Test
    fun stopsAtFrameLimit() {
        val stack = (0 until 1_000).joinToString("\n") { "    at frame$it (file.js:1:1)" }

        assertEquals(MAX_FRAMES, parseJsStackFrames(stack).size)
    }

    @Test
    fun ignoresV8HeaderEndingInLocation() {
        val stack = "Error: failed to load user@bundle.js:10:5\n" +
            "    at foo (file.js:10:5)"

        assertEquals(listOf("foo (file.js:10:5)"), parseJsStackFrames(stack))
    }

    @Test
    fun ignoresAtSignHeaderEndingInLocation() {
        val stack = "Error: failed to load user@bundle.js:10:5\n" +
            "foo@file.js:10:5"

        assertEquals(listOf("foo@file.js:10:5"), parseJsStackFrames(stack))
    }

    @Test
    fun stopsScanningAfterCharacterBudget() {
        val stack = "x\n".repeat(100_000) + "    at foo (file.js:1:1)"

        assertEquals(emptyList(), parseJsStackFrames(stack))
    }

    @Test
    fun toleratesStackGetterThatThrowsNonError() {
        val throwable = IllegalStateException("boom")
        js("Object").defineProperty(
            throwable.asDynamic(),
            "stack",
            js("({ get: function() { throw 'boom'; } })"),
        )

        assertEquals(emptyList(), jsStackFrames(throwable))
        val attributes = safeExceptionAttributes(throwable)
        assertEquals("${attributes.type}: boom\n", attributes.stacktrace)
    }

    @Test
    fun toleratesCauseGetterThatThrowsNonError() {
        val attributes = safeExceptionAttributes(NonErrorCauseThrowable())

        assertEquals("NonErrorCauseThrowable", attributes.type)
        assertEquals("NonErrorCauseThrowable", attributes.stacktrace)
    }

    @Suppress("ExceptionRaisedInUnexpectedLocation")
    private class NonErrorCauseThrowable : Throwable("boom") {
        override val cause: Throwable
            get() {
                js("throw 'boom'")
                error("unreachable")
            }
    }
}
