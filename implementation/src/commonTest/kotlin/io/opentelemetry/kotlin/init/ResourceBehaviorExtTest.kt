package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.behavior.ResourceBehavior
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.setProcessSdkErrorHandler
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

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
}
