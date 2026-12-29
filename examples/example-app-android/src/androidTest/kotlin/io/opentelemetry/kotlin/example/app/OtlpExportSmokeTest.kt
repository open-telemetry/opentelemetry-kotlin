package io.opentelemetry.kotlin.example.app

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the shared examples in the example app's minifiedTest build against a stub OTLP/HTTP server,
 * and checks that the SDK reported no problems and that spans and logs arrived. See the
 * example-app-android README for what this can and can't catch.
 */
@RunWith(AndroidJUnit4::class)
class OtlpExportSmokeTest {

    private val server = OtlpStubServer()

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun exportsSpansAndLogsOverOtlpHttp() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), SmokeTestActivity::class.java)
            .putExtra(SmokeTestActivity.EXTRA_OTLP_ENDPOINT, server.url)

        ActivityScenario.launch<SmokeTestActivity>(intent).use {
            assertTrue("Timed out waiting for the examples. ${diagnostics()}", SmokeTestRun.await(TIMEOUT_SECS))
        }

        assertEquals("Run failed. ${diagnostics()}", SmokeTestRun.SUCCESS, SmokeTestRun.outcome)
        assertEquals("SDK reported problems", emptyList<String>(), SmokeTestRun.sdkErrors)
        assertEquals("Stub server failed", emptyList<String>(), server.errors)

        val traceBody = bodyFor("/v1/traces")
        assertContains(traceBody, "otel-kotlin-example")
        assertContains(traceBody, "basic-span")
        assertContains(traceBody, "database-query")

        val logBody = bodyFor("/v1/logs")
        assertContains(logBody, "otel-kotlin-example")
        assertContains(logBody, "Application started successfully")
    }

    private fun diagnostics(): String =
        "Requests: ${server.requests.map { it.path }}. SDK reports: ${SmokeTestRun.sdkErrors}. " +
            "Stub server errors: ${server.errors}."

    /**
     * Checks every request to [path] is an OTLP/HTTP protobuf POST and joins their bodies, so the
     * assertions don't depend on how the batch processor split the telemetry into requests.
     */
    private fun bodyFor(path: String): String {
        val requests = server.requests.filter { it.path == path }
        assertTrue("No requests to $path. ${diagnostics()}", requests.isNotEmpty())
        requests.forEach {
            assertEquals("$path method", "POST", it.method)
            assertEquals("$path content type", "application/x-protobuf", it.headers["content-type"])
        }
        // ISO-8859-1 maps each byte to one char, so ASCII strings in the protobuf payload can be
        // found without parsing it
        return requests.joinToString("") { String(it.body, Charsets.ISO_8859_1) }
    }

    private fun assertContains(body: String, expected: String) {
        assertTrue("Expected request body to contain '$expected'", body.contains(expected))
    }

    private companion object {
        const val TIMEOUT_SECS = 60L
    }
}
