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
    fun ignoresHeaderContainingAtSign() {
        assertEquals(emptyList(), parseJsStackFrames("Error: user@example.com not found"))
    }
}
