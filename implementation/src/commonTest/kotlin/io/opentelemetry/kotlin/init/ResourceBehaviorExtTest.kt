package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.ResourceBehavior
import io.opentelemetry.kotlin.behavior.ResourceDetectionBehavior
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.setProcessSdkErrorHandler
import io.opentelemetry.kotlin.factory.ResourceFactoryImpl
import io.opentelemetry.kotlin.resource.FakeResourceDetector
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

internal class ResourceBehaviorExtTest {

    private val errors = mutableListOf<SdkError>()

    @BeforeTest
    fun setUp() {
        setProcessSdkErrorHandler(null)
        check(setProcessSdkErrorHandler(SdkErrorHandler { errors += it }))
    }

    @AfterTest
    fun tearDown() {
        setProcessSdkErrorHandler(null)
    }

    @Test
    fun testToResourceDropsEmptyKey() {
        val behavior = ResourceBehavior(attributes = mapOf("" to "ignored", "key" to "value"))
        assertEquals(mapOf("key" to "value"), behavior.toResource().attributes)

        val error = assertIs<SdkError.ApiMisuse>(errors.single())
        assertEquals("resource.attributes", error.api)
        assertEquals(SdkErrorSeverity.WARNING, error.severity)
    }

    @Test
    fun testToResourceWithValidKeysReportsNothing() {
        val behavior = ResourceBehavior(serviceName = "svc", attributes = mapOf("key" to "value"))
        assertEquals(
            mapOf("key" to "value", ServiceAttributes.SERVICE_NAME to "svc"),
            behavior.toResource().attributes,
        )
        assertEquals(emptyList(), errors)
    }

    @OptIn(ExperimentalApi::class)
    @Test
    fun testDetectConfiguredResourceSelectsDetectorsAndFiltersAttributes() {
        val handler = FakeSdkErrorHandler()
        val factory = ResourceFactoryImpl(handler)
        val detectors = listOf(
            FakeResourceDetector(
                name = "host",
                attributes = mapOf(
                    "host.name" to "my-host",
                    "host.id" to "secret-id",
                    "os.type" to "linux",
                ),
            ),
            FakeResourceDetector(
                name = "process",
                attributes = mapOf("process.pid" to "123"),
            ),
        )
        val detection = ResourceDetectionBehavior(
            includedAttributes = listOf("host.*", "os.t?pe"),
            excludedAttributes = listOf("host.id"),
            detectorNames = listOf("host"),
        )

        val result = detectConfiguredResource(detectors, detection, factory, handler)

        assertEquals(
            mapOf("host.name" to "my-host", "os.type" to "linux"),
            result.attributes,
        )
        assertTrue(handler.errors.isEmpty())
    }

    @OptIn(ExperimentalApi::class)
    @Test
    fun testDetectConfiguredResourceWarnsOnUnregisteredDetector() {
        val handler = FakeSdkErrorHandler()
        val factory = ResourceFactoryImpl(handler)
        val detection = ResourceDetectionBehavior(detectorNames = listOf("container"))

        val result = detectConfiguredResource(emptyList(), detection, factory, handler)

        assertTrue(result.attributes.isEmpty())
        assertEquals(1, handler.apiMisuses.size)
        assertEquals("resource.detection/development.detectors", handler.apiMisuses.single().api)
    }

    @Test
    fun testMatchesGlobIsCaseSensitiveAndSupportsWildcards() {
        assertTrue(matchesGlob("host.*", "host.name"))
        assertTrue(matchesGlob("os.t?pe", "os.type"))
        assertFalse(matchesGlob("os.t?pe", "os.typpe"))
        assertFalse(matchesGlob("HOST.*", "host.name"))
    }
}
