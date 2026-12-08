package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class ConfigValidationTest {

    private val handler = FakeSdkErrorHandler()

    @Test
    fun limitOrWarnAcceptsValidLimitsSilently() {
        assertNull(handler.limitOrWarn(KEY, null))
        assertEquals(0, handler.limitOrWarn(KEY, 0))
        assertEquals(Int.MAX_VALUE, handler.limitOrWarn(KEY, Int.MAX_VALUE.toLong()))
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun limitOrWarnReportsInvalidLimits() {
        listOf(-1L, Int.MAX_VALUE.toLong() + 1).forEach { value ->
            assertNull(handler.limitOrWarn(KEY, value), "<$value> should be rejected")
        }
        assertWarnings(2)
    }

    @Test
    fun nonNegativeOrWarnAcceptsValidValuesSilently() {
        assertNull(handler.nonNegativeOrWarn(KEY, null))
        assertEquals(0, handler.nonNegativeOrWarn(KEY, 0))
        assertEquals(Long.MAX_VALUE, handler.nonNegativeOrWarn(KEY, Long.MAX_VALUE))
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun nonNegativeOrWarnReportsNegativeValues() {
        assertNull(handler.nonNegativeOrWarn(KEY, -1))
        assertWarnings(1)
    }

    @Test
    fun positiveIntOrWarnAcceptsValidValuesSilently() {
        assertNull(handler.positiveIntOrWarn(KEY, null))
        assertEquals(1, handler.positiveIntOrWarn(KEY, 1))
        assertEquals(Int.MAX_VALUE, handler.positiveIntOrWarn(KEY, Int.MAX_VALUE.toLong()))
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun positiveIntOrWarnReportsInvalidValues() {
        listOf(0L, -1L, Int.MAX_VALUE.toLong() + 1).forEach { value ->
            assertNull(handler.positiveIntOrWarn(KEY, value), "<$value> should be rejected")
        }
        assertWarnings(3)
    }

    @Test
    fun aThrowingHandlerDoesNotEscapeValidation() {
        val throwing = SdkErrorHandler { error("boom") }
        assertNull(throwing.limitOrWarn(KEY, -1))
        assertNull(throwing.nonNegativeOrWarn(KEY, -1))
        assertNull(throwing.positiveIntOrWarn(KEY, 0))
    }

    private fun assertWarnings(count: Int) {
        val misuses = handler.apiMisuses
        assertEquals(count, misuses.size)
        assertEquals(count, handler.errors.size)
        misuses.forEach {
            assertEquals(KEY, it.api)
            assertEquals(SdkErrorSeverity.WARNING, it.severity)
        }
    }

    private companion object {
        const val KEY = "some.key"
    }
}
