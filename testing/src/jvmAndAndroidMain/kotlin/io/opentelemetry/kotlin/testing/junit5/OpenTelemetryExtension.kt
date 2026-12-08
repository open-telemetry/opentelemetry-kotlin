package io.opentelemetry.kotlin.testing.junit5

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.testing.OpenTelemetryTestHarness
import io.opentelemetry.kotlin.testing.createOpenTelemetryTestHarness
import io.opentelemetry.kotlin.tracing.Tracer
import io.opentelemetry.kotlin.tracing.data.SpanData
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.extension.AfterAllCallback
import org.junit.jupiter.api.extension.AfterEachCallback
import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext

/**
 * A JUnit 5 extension that provides an [OpenTelemetryTestHarness] to tests.
 *
 * Registered on an instance field, it creates a harness before each test and shuts it down after
 * the test. Registered on a static field, or on an instance field with `@TestInstance(PER_CLASS)`, it
 * keeps one harness for the whole class, clears it before each test, and shuts it down after the
 * class. The harness doesn't exist before these callbacks run, so don't use it in field initializers.
 *
 * Telemetry is exported asynchronously, so use [OpenTelemetryTestHarness.awaitSpans] rather than
 * reading [spans] straight after ending a span.
 *
 * ```kotlin
 * class CoolTest {
 *
 *   @JvmField
 *   @RegisterExtension
 *   val extension = OpenTelemetryExtension()
 *
 *   @Test
 *   fun test() = runTest {
 *     extension.getTracer("test").startSpan("hello").end()
 *     val spans = extension.harness.awaitSpans(1)
 *     assertEquals("hello", spans.single().name)
 *   }
 * }
 * ```
 */
@ExperimentalApi
public class OpenTelemetryExtension :
    BeforeAllCallback,
    BeforeEachCallback,
    AfterEachCallback,
    AfterAllCallback {

    private var current: OpenTelemetryTestHarness? = null

    // The class whose beforeAll created the harness. Null when the harness is per test.
    private var owner: String? = null

    /**
     * The harness for the running test. Only available while the extension is active.
     */
    public val harness: OpenTelemetryTestHarness
        get() = checkNotNull(current) { "OpenTelemetryExtension is only available while a test is running" }

    public val openTelemetry: OpenTelemetry
        get() = harness.openTelemetry

    public val spans: List<SpanData>
        get() = harness.spans

    public fun getTracer(name: String): Tracer = openTelemetry.tracerProvider.getTracer(name)

    override fun beforeAll(context: ExtensionContext) {
        // Nested classes call this again. Keep the harness of the outermost class.
        if (owner == null) {
            owner = context.uniqueId
            current = createOpenTelemetryTestHarness()
        }
    }

    override fun beforeEach(context: ExtensionContext) {
        val harness = current
        if (harness == null) {
            current = createOpenTelemetryTestHarness()
        } else {
            harness.reset()
        }
    }

    override fun afterEach(context: ExtensionContext) {
        if (owner == null) {
            shutdown()
        }
    }

    override fun afterAll(context: ExtensionContext) {
        if (owner == context.uniqueId) {
            owner = null
            shutdown()
        }
    }

    private fun shutdown() {
        val harness = current ?: return
        current = null
        runBlocking { harness.openTelemetry.shutdown() }
    }
}
