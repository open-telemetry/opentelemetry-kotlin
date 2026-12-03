package io.opentelemetry.kotlin.testing.junit5

import io.opentelemetry.kotlin.testing.OpenTelemetryTestHarness
import io.opentelemetry.kotlin.testing.assertShutDown
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.platform.engine.discovery.DiscoverySelectors.selectClass
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder
import org.junit.platform.launcher.core.LauncherFactory
import org.junit.platform.launcher.listeners.SummaryGeneratingListener
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test as JupiterTest

internal class OpenTelemetryExtensionTest {

    @Test
    fun testInstanceFieldCreatesHarnessPerTest() {
        InstanceFieldFixture.harnesses.clear()
        runFixture(InstanceFieldFixture::class.java, expectedTests = 2)

        val harnesses = InstanceFieldFixture.harnesses
        assertEquals(2, harnesses.size)
        assertEquals(2, harnesses.distinct().size)
        harnesses.forEach(::assertShutDown)
    }

    @Test
    fun testStaticFieldSharesHarnessAcrossClass() {
        StaticFieldFixture.harnesses.clear()
        runFixture(StaticFieldFixture::class.java, expectedTests = 3)

        val harnesses = StaticFieldFixture.harnesses
        assertEquals(3, harnesses.size)
        assertEquals(1, harnesses.distinct().size)
        assertTrue(StaticFieldFixture.activeAfterNestedClass)
        assertShutDown(harnesses.first())
    }

    @Test
    fun testPerClassInstanceFieldSharesHarnessAcrossClass() {
        PerClassInstanceFieldFixture.harnesses.clear()
        runFixture(PerClassInstanceFieldFixture::class.java, expectedTests = 2)

        val harnesses = PerClassInstanceFieldFixture.harnesses
        assertEquals(2, harnesses.size)
        assertEquals(1, harnesses.distinct().size)
        assertShutDown(harnesses.first())
    }

    private fun runFixture(fixture: Class<*>, expectedTests: Long) {
        val listener = SummaryGeneratingListener()
        val request = LauncherDiscoveryRequestBuilder.request().selectors(selectClass(fixture)).build()
        LauncherFactory.create().execute(request, listener)

        val summary = listener.summary
        summary.failures.firstOrNull()?.let { throw it.exception }
        assertEquals(expectedTests, summary.testsSucceededCount)
    }
}

// Checks that the harness starts empty, then collects one span.
private fun recordSpan(extension: OpenTelemetryExtension, harnesses: MutableList<OpenTelemetryTestHarness>) {
    harnesses.add(extension.harness)
    assertEquals(emptyList(), extension.spans)
    extension.getTracer("test").startSpan("hello").end()
    val spans = runBlocking { extension.harness.awaitSpans(1) }
    assertEquals(listOf("hello"), spans.map { it.name })
}

internal class InstanceFieldFixture {

    @JvmField
    @RegisterExtension
    val extension = OpenTelemetryExtension()

    @JupiterTest
    fun first() = recordSpan(extension, harnesses)

    @JupiterTest
    fun second() = recordSpan(extension, harnesses)

    companion object {
        val harnesses = mutableListOf<OpenTelemetryTestHarness>()
    }
}

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PerClassInstanceFieldFixture {

    @JvmField
    @RegisterExtension
    val extension = OpenTelemetryExtension()

    @JupiterTest
    fun first() = recordSpan(extension, harnesses)

    @JupiterTest
    fun second() = recordSpan(extension, harnesses)

    companion object {
        val harnesses = mutableListOf<OpenTelemetryTestHarness>()
    }
}

internal class StaticFieldFixture {

    @JupiterTest
    fun first() = recordSpan(extension, harnesses)

    @JupiterTest
    fun second() = recordSpan(extension, harnesses)

    @Nested
    inner class NestedClass {
        @JupiterTest
        fun nested() = recordSpan(extension, harnesses)
    }

    companion object {
        @JvmField
        @RegisterExtension
        val extension = OpenTelemetryExtension()

        val harnesses = mutableListOf<OpenTelemetryTestHarness>()
        var activeAfterNestedClass = false

        @JvmStatic
        @AfterAll
        fun checkActiveAfterNestedClass() {
            activeAfterNestedClass = runCatching { extension.harness }.isSuccess
        }
    }
}
