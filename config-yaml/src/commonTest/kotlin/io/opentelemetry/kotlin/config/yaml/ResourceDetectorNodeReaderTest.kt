package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class ResourceDetectorNodeReaderTest {

    @Test
    fun readsBuiltInDeviceAndCustomDetectorNames() {
        val handler = FakeSdkErrorHandler()
        val yaml = """
            file_format: "1.0"
            resource:
              detection/development:
                detectors:
                  - host: {}
                  - device: {}
                  - custom_detector:
                      option: true
        """.trimIndent()

        val names = readResourceDetectorNames(yaml, handler)

        assertEquals(listOf("host", "device", "custom_detector"), names)
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun returnsNullWhenDetectorsAreOmitted() {
        val handler = FakeSdkErrorHandler()
        val yaml = """
            file_format: "1.0"
            resource:
              detection/development:
                attributes:
                  included:
                    - host.*
        """.trimIndent()

        assertNull(readResourceDetectorNames(yaml, handler))
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun reportsEmptyAndMultiKeyEntries() {
        val handler = FakeSdkErrorHandler()
        val yaml = """
            file_format: "1.0"
            resource:
              detection/development:
                detectors:
                  - {}
                  - host: {}
                    process: {}
                  - device: {}
        """.trimIndent()

        val names = readResourceDetectorNames(yaml, handler)

        assertEquals(listOf("device"), names)
        assertEquals(2, handler.apiMisuses.size)
        assertTrue(handler.apiMisuses.all { it.api == "resource.detection/development.detectors" })
    }

    @Test
    fun ignoresNullValuedDetectorConfigurations() {
        val handler = FakeSdkErrorHandler()
        val yaml = """
            file_format: "1.0"
            resource:
              detection/development:
                detectors:
                  - host: null
                  - host: null
                    device: {}
        """.trimIndent()

        val names = readResourceDetectorNames(yaml, handler)

        assertEquals(listOf("device"), names)
        assertEquals(1, handler.apiMisuses.size)
        assertEquals("resource.detection/development.detectors", handler.apiMisuses.single().api)
    }
}
