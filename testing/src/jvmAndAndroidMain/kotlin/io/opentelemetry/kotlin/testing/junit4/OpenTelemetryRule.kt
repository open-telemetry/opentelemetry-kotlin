package io.opentelemetry.kotlin.testing.junit4

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.testing.OpenTelemetryTestHarness
import io.opentelemetry.kotlin.testing.createOpenTelemetryTestHarness
import io.opentelemetry.kotlin.tracing.Tracer
import io.opentelemetry.kotlin.tracing.data.SpanData
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource

/**
 * A JUnit 4 rule that creates an [OpenTelemetryTestHarness] before each test and shuts it down after
 * the test. Used as a `@ClassRule`, it keeps one harness for the whole class and doesn't reset it
 * between tests. The harness doesn't exist before the rule runs, so don't use it in field initializers.
 *
 * Telemetry is exported asynchronously, so use [OpenTelemetryTestHarness.awaitSpans] rather than
 * reading [spans] straight after ending a span.
 *
 * ```kotlin
 * class CoolTest {
 *
 *   @get:Rule
 *   val otelTesting = OpenTelemetryRule()
 *
 *   @Test
 *   fun test() = runTest {
 *     otelTesting.getTracer("test").startSpan("hello").end()
 *     val spans = otelTesting.harness.awaitSpans(1)
 *     assertEquals("hello", spans.single().name)
 *   }
 * }
 * ```
 */
@ExperimentalApi
public class OpenTelemetryRule : ExternalResource() {

    private var current: OpenTelemetryTestHarness? = null

    /**
     * The harness for the running test. Only available while the rule is active.
     */
    public val harness: OpenTelemetryTestHarness
        get() = checkNotNull(current) { "OpenTelemetryRule is only available while a test is running" }

    public val openTelemetry: OpenTelemetry
        get() = harness.openTelemetry

    public val spans: List<SpanData>
        get() = harness.spans

    public fun getTracer(name: String): Tracer = openTelemetry.tracerProvider.getTracer(name)

    override fun before() {
        current = createOpenTelemetryTestHarness()
    }

    override fun after() {
        val sdk = harness.openTelemetry
        current = null
        runBlocking { sdk.shutdown() }
    }
}
