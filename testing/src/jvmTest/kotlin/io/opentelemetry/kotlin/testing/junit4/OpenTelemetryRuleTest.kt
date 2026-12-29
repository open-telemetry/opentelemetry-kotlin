package io.opentelemetry.kotlin.testing.junit4

import io.opentelemetry.kotlin.testing.OpenTelemetryTestHarness
import io.opentelemetry.kotlin.testing.assertShutDown
import kotlinx.coroutines.runBlocking
import org.junit.runner.Description
import org.junit.runners.model.Statement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

internal class OpenTelemetryRuleTest {

    private val rule = OpenTelemetryRule()

    @Test
    fun testCollectsSpansAndShutsDownAfterTest() {
        var harness: OpenTelemetryTestHarness? = null
        evaluate {
            harness = rule.harness
            rule.getTracer("test").startSpan("hello").end()
            val spans = runBlocking { rule.harness.awaitSpans(1) }
            assertEquals("hello", spans.single().name)
        }
        assertShutDown(checkNotNull(harness))
        assertFailsWith<IllegalStateException> { rule.harness }
    }

    @Test
    fun testShutsDownWhenTestFails() {
        var harness: OpenTelemetryTestHarness? = null
        assertFailsWith<AssertionError> {
            evaluate {
                harness = rule.harness
                throw AssertionError("test failed")
            }
        }
        assertShutDown(checkNotNull(harness))
    }

    private fun evaluate(test: () -> Unit) {
        val statement = object : Statement() {
            override fun evaluate() = test()
        }
        rule.apply(statement, Description.EMPTY).evaluate()
    }
}
