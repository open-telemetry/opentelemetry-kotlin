package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.CurrentContextStorage
import io.opentelemetry.kotlin.context.createSingleSlotCurrentContextStorage
import io.opentelemetry.kotlin.context.installContextStorage
import io.opentelemetry.kotlin.context.uninstallContextStorage
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.error.setProcessSdkErrorHandler
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.tracing.FakeSpan
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class ProcessWideContextInstallationTest {

    private val sdks = SdkTracker()
    private var preinstalled: CurrentContextStorage? = null

    @AfterTest
    fun tearDown() {
        sdks.shutdownAll()
        preinstalled?.let(::uninstallContextStorage)
    }

    @Test
    fun testCurrentContextReflectsAttachAfterInit() {
        createOpenTelemetry().also(sdks::track)
        val ctx = Span.storeInContext(Context.root(), FakeSpan())
        val scope = ctx.attach()
        try {
            assertSame(ctx, Context.current())
        } finally {
            scope.detach()
        }
        assertSame(Context.root(), Context.current())
    }

    @Test
    fun testSpanWithoutParentUsesAttachedContext() {
        val otel = createOpenTelemetry().also(sdks::track)
        val tracer = otel.tracerProvider.getTracer("test")
        val parent = tracer.startSpan("parent")
        val scope = Span.storeInContext(Context.root(), parent).attach()
        try {
            val child = tracer.startSpan("child")
            assertEquals(parent.spanContext.traceId, child.spanContext.traceId)
            assertSame(parent, Span.current())
        } finally {
            scope.detach()
        }
    }

    @Test
    fun testSecondConfiguredSdkWarnsAndSharesCurrentContext() {
        val first = createOpenTelemetry().also(sdks::track)
        val errorHandler = FakeSdkErrorHandler()
        val second = createOpenTelemetry {
            errorHandler(errorHandler)
            context { storage { createSingleSlotCurrentContextStorage() } }
        }.also(sdks::track)

        val error = errorHandler.apiMisuses.single()
        assertEquals("context", error.api)
        assertEquals(SdkErrorSeverity.WARNING, error.severity)

        val parent = second.tracerProvider.getTracer("test").startSpan("parent")
        val scope = Span.storeInContext(Context.root(), parent).attach()
        try {
            val child = first.tracerProvider.getTracer("test").startSpan("child")
            assertEquals(parent.spanContext.traceId, child.spanContext.traceId)
        } finally {
            scope.detach()
        }
    }

    @Test
    fun testSecondDefaultSdkDoesNotWarn() {
        createOpenTelemetry().also(sdks::track)
        val errorHandler = FakeSdkErrorHandler()
        createOpenTelemetry { errorHandler(errorHandler) }.also(sdks::track)
        assertFalse(errorHandler.hasErrors())
    }

    @Test
    fun testSecondSdkStillParentsSpansAfterFirstShutdown() = runTest {
        val first = createOpenTelemetry().also(sdks::track)
        val handler = FakeSdkErrorHandler()
        val second = createOpenTelemetry {
            errorHandler(handler)
            tracerProvider { export { FakeSpanProcessor() } }
        }.also(sdks::track)

        first.shutdown()

        val tracer = second.tracerProvider.getTracer("test")
        val parent = tracer.startSpan("parent")
        val context = Span.storeInContext(Context.root(), parent)
        val scope = context.attach()
        try {
            assertTrue(parent.spanContext.isValid)
            assertSame(context, Context.current())
            val child = tracer.startSpan("child")
            child.end()
            assertEquals(parent.spanContext.traceId, child.spanContext.traceId)
            assertEquals(parent.spanContext.spanId, child.parent.spanId)
        } finally {
            scope.detach()
            parent.end()
        }
        val error = SdkError.ApiMisuse("api", "message", SdkErrorSeverity.WARNING)
        reportError(error)
        assertSame(error, handler.errors.last())
        second.shutdown()
        assertSlotAndSinkFree()
    }

    @Test
    fun testOwnerShutdownPreservesAttachedContext() = runTest {
        val first = createOpenTelemetry().also(sdks::track)
        createOpenTelemetry().also(sdks::track)
        val context = Span.storeInContext(Context.root(), FakeSpan())
        val scope = context.attach()
        try {
            first.shutdown()
            assertSame(context, Context.current())
        } finally {
            scope.detach()
        }
        assertSame(Context.root(), Context.current())
    }

    @Test
    fun testApiErrorsGoOnlyToEarliestRunningSdk() = runTest {
        val firstHandler = FakeSdkErrorHandler()
        val secondHandler = FakeSdkErrorHandler()
        val thirdHandler = FakeSdkErrorHandler()
        val error = SdkError.ApiMisuse("api", "message", SdkErrorSeverity.WARNING)
        reportError(error)
        val first = createOpenTelemetry { errorHandler(firstHandler) }.also(sdks::track)
        val second = createOpenTelemetry { errorHandler(secondHandler) }.also(sdks::track)
        createOpenTelemetry { errorHandler(thirdHandler) }.also(sdks::track)

        assertSame(error, firstHandler.errors.last())
        reportError(error)
        assertFalse(secondHandler.hasErrors())
        first.shutdown()
        val firstCount = firstHandler.errors.size
        reportError(error)
        assertEquals(firstCount, firstHandler.errors.size)
        assertSame(error, secondHandler.errors.single())
        assertFalse(thirdHandler.hasErrors())

        second.shutdown()
        reportError(error)
        assertSame(error, thirdHandler.errors.single())
    }

    @Test
    fun testNextSdkClaimsErrorSinkAfterManualHandlerIsCleared() = runTest {
        val firstHandler = FakeSdkErrorHandler()
        val secondHandler = FakeSdkErrorHandler()
        assertTrue(setProcessSdkErrorHandler(FakeSdkErrorHandler()))
        val first = try {
            createOpenTelemetry { errorHandler(firstHandler) }.also(sdks::track)
        } finally {
            setProcessSdkErrorHandler(null)
        }

        val buffered = SdkError.ApiMisuse("api", "buffered", SdkErrorSeverity.WARNING)
        reportError(buffered)
        val second = createOpenTelemetry { errorHandler(secondHandler) }.also(sdks::track)
        assertSame(buffered, firstHandler.errors.single())
        assertFalse(secondHandler.hasErrors())

        first.shutdown()
        val error = SdkError.ApiMisuse("api", "message", SdkErrorSeverity.WARNING)
        reportError(error)
        assertSame(error, secondHandler.errors.single())
        second.shutdown()
        assertSlotAndSinkFree()
    }

    @Test
    fun testPreinstalledErrorHandlerSurvivesShutdown() = runTest {
        val handler = FakeSdkErrorHandler()
        assertTrue(setProcessSdkErrorHandler(handler))
        try {
            val sdk = createOpenTelemetry().also(sdks::track)
            sdk.shutdown()
            val error = SdkError.ApiMisuse("api", "message", SdkErrorSeverity.WARNING)
            reportError(error)
            assertSame(error, handler.errors.last())
        } finally {
            setProcessSdkErrorHandler(null)
        }
    }

    @Test
    fun testOwnerShutdownReleasesSlotAndErrorSink() = runTest {
        val owner = createOpenTelemetry().also(sdks::track)
        val other = createOpenTelemetry().also(sdks::track)

        other.shutdown()
        assertSlotAndSinkTaken()

        owner.shutdown()
        assertSlotAndSinkFree()
    }

    @Test
    fun testPreinstalledStorageWinsSilently() = runTest {
        val storage = createSingleSlotCurrentContextStorage().also { preinstalled = it }
        assertTrue(installContextStorage(storage))

        val errorHandler = FakeSdkErrorHandler()
        val otel = createOpenTelemetry { errorHandler(errorHandler) }.also(sdks::track)
        val ctx = Span.storeInContext(Context.root(), FakeSpan())
        val scope = ctx.attach()
        try {
            assertSame(ctx, storage.current())
        } finally {
            scope.detach()
        }
        assertFalse(errorHandler.hasErrors())

        otel.shutdown()
        assertFalse(installContextStorage(createSingleSlotCurrentContextStorage()))
    }

    @Test
    fun testOutOfOrderDetachReachesOwningSdkHandler() {
        val errorHandler = FakeSdkErrorHandler()
        val otel = createOpenTelemetry { errorHandler(errorHandler) }.also(sdks::track)
        val outer = Span.storeInContext(Context.root(), FakeSpan()).attach()
        val inner = Span.storeInContext(Context.current(), FakeSpan()).attach()

        outer.detach()
        inner.detach()

        val error = errorHandler.apiMisuses.first()
        assertEquals("Scope.detach", error.api)
    }

    @Test
    fun testReportErrorReachesSdkHandler() {
        val errorHandler = FakeSdkErrorHandler()
        createOpenTelemetry { errorHandler(errorHandler) }.also(sdks::track)
        val error = SdkError.ApiMisuse("api", "message", SdkErrorSeverity.WARNING)

        reportError(error)

        assertSame(error, errorHandler.errors.last())
    }

    private fun assertSlotAndSinkTaken() {
        assertFalse(installContextStorage(createSingleSlotCurrentContextStorage()))
        assertFalse(setProcessSdkErrorHandler(FakeSdkErrorHandler()))
    }

    private fun assertSlotAndSinkFree() {
        val storage = createSingleSlotCurrentContextStorage()
        assertTrue(installContextStorage(storage))
        assertTrue(uninstallContextStorage(storage))
        assertTrue(setProcessSdkErrorHandler(FakeSdkErrorHandler()))
        setProcessSdkErrorHandler(null)
    }
}
