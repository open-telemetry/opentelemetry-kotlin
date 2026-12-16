package io.opentelemetry.kotlin.integration.test

import io.opentelemetry.kotlin.aliases.OtelJavaBaggage
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaOpenTelemetry
import io.opentelemetry.kotlin.aliases.OtelJavaSpan
import io.opentelemetry.kotlin.baggage.Baggage
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.ContextKey
import io.opentelemetry.kotlin.context.createOtelJavaCurrentContextStorage
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.toOtelJavaApi
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Verifies that opting in to opentelemetry-java's context storage shares a single current
 * context between the Kotlin API and the static opentelemetry-java context APIs.
 */
internal class OtelJavaContextStorageTest {

    private lateinit var harness: IntegrationTestHarness
    private lateinit var errorHandler: FakeSdkErrorHandler
    private lateinit var javaApi: OtelJavaOpenTelemetry

    @BeforeTest
    fun setUp() = runTest {
        errorHandler = FakeSdkErrorHandler()
        harness = IntegrationTestHarness(testScheduler) {
            errorHandler(errorHandler)
            context { storage { createOtelJavaCurrentContextStorage() } }
        }
        javaApi = harness.kotlinApi.toOtelJavaApi()
    }

    @AfterTest
    fun tearDown() {
        try {
            assertSame(OtelJavaContext.root(), OtelJavaContext.current())
        } finally {
            OtelJavaContext.root().makeCurrent()
            harness.shutdown()
        }
    }

    @Test
    fun testNoWarningWhenOptedIn() {
        assertTrue(errorHandler.apiMisuses.isEmpty())
    }

    @Test
    fun testCurrentIsRootByDefault() {
        assertSame(Context.root(), Context.current())
    }

    @Test
    fun testKotlinAttachVisibleToJavaStaticApis() {
        val span = harness.tracer.startSpan("kotlin_span")
        val ctx = Baggage.storeInContext(
            Span.storeInContext(Context.current(), span),
            Baggage.create { put("key", "value") },
        )
        val scope = ctx.attach()
        try {
            assertEquals(span.spanContext.spanId, OtelJavaSpan.current().spanContext.spanId)
            assertEquals("value", OtelJavaBaggage.current().getEntryValue("key"))
        } finally {
            assertTrue(scope.detach())
        }
        span.end()
        assertSame(OtelJavaContext.root(), OtelJavaContext.current())
    }

    @Test
    fun testJavaMakeCurrentParentsKotlinSpan() = runTest {
        val javaSpan = javaApi.tracerProvider.get("tracer").spanBuilder("java_span").startSpan()
        OtelJavaContext.current().with(javaSpan).makeCurrent().use {
            assertEquals(javaSpan.spanContext.spanId, SpanContext.current().spanId)
            harness.tracer.startSpan("kotlin_span").end()
        }
        javaSpan.end()

        harness.assertSpans(2) { spans ->
            val child = spans.single { it.name == "kotlin_span" }
            assertEquals(javaSpan.spanContext.spanId, child.parent.spanId)
        }
    }

    @Test
    fun testJavaDerivedFromKotlinAttach() = runTest {
        val key = ContextKey.create<String>("key")
        val outer = harness.tracer.startSpan("outer")
        val javaSpan = javaApi.tracerProvider.get("tracer").spanBuilder("java_span").startSpan()
        val scope = Span.storeInContext(Context.current().set(key, "value"), outer).attach()
        try {
            OtelJavaContext.current().with(javaSpan).makeCurrent().use {
                val current = Context.current()
                assertEquals("value", current.get(key))
                assertEquals(javaSpan.spanContext.spanId, SpanContext.fromContext(current).spanId)
                assertTrue(current.set(key, "inner").attach().detach())
                harness.tracer.startSpan("kotlin_span").end()
            }
        } finally {
            assertTrue(scope.detach())
        }
        javaSpan.end()
        outer.end()
        assertTrue(errorHandler.apiMisuses.isEmpty())

        harness.assertSpans(3) { spans ->
            val child = spans.single { it.name == "kotlin_span" }
            assertEquals(javaSpan.spanContext.spanId, child.parent.spanId)
        }
    }

    @Test
    fun testJavaBaggageVisibleToKotlin() {
        OtelJavaBaggage.builder().put("key", "value").build().makeCurrent().use {
            assertEquals("value", Baggage.fromContext(Context.current()).asMap()["key"]?.value)
        }
        assertSame(Context.root(), Context.current())
    }

    @Test
    fun testNestedScopesRestoreInOrder() {
        val outer = harness.tracer.startSpan("outer")
        val inner = harness.tracer.startSpan("inner")
        val outerScope = Span.storeInContext(Context.root(), outer).attach()
        val innerScope = Span.storeInContext(Context.current(), inner).attach()

        assertEquals(inner.spanContext.spanId, OtelJavaSpan.current().spanContext.spanId)
        assertTrue(innerScope.detach())
        assertEquals(outer.spanContext.spanId, OtelJavaSpan.current().spanContext.spanId)
        assertTrue(outerScope.detach())
        inner.end()
        outer.end()
    }

    @Test
    fun testOutOfOrderDetachReportsMisuse() {
        val outer = Span.storeInContext(Context.root(), harness.tracer.startSpan("outer"))
        val outerScope = outer.attach()
        val inner = Span.storeInContext(Context.current(), harness.tracer.startSpan("inner"))
        val innerScope = inner.attach()

        assertFalse(outerScope.detach())
        assertEquals("Scope.detach", errorHandler.apiMisuses.single().api)
        assertSame(inner, Context.current())

        assertTrue(innerScope.detach())
        assertSame(outer, Context.current())
        OtelJavaContext.root().makeCurrent()
    }
}
