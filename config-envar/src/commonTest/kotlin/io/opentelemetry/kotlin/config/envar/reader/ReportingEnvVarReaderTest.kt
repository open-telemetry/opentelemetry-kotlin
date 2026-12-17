package io.opentelemetry.kotlin.config.envar.reader

import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Invalid
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Value
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class ReportingEnvVarReaderTest {

    private val name = "OTEL_TEST"

    @Test
    fun `should return parsed values and apply unset defaults`() {
        val warnings = mutableListOf<EnvVarReadWarning>()
        assertEquals("value", reader("value").readString(name))
        assertEquals(123, reader("123").readNonNegativeInt(name))
        assertEquals(456L, reader("456").readNonNegativeLong(name))
        assertTrue(reader("true").readBoolean(name))
        assertNull(reader(null, warnings::add).readString(name))
        assertFalse(reader(null, warnings::add).readBoolean(name))
        assertTrue(warnings.isEmpty())
    }

    @Test
    fun `should report invalid values and apply type defaults`() {
        val warnings = mutableListOf<EnvVarReadWarning>()

        assertFalse(reader("invalid", warnings::add).readBoolean(name))
        assertNull(reader("invalid", warnings::add).readNonNegativeInt(name))
        assertNull(reader("-1", warnings::add).readNonNegativeInt(name))
        assertNull(reader("-1", warnings::add).readNonNegativeLong(name))

        assertEquals(4, warnings.size)
        assertTrue(warnings.all { it.name == name })
        assertContains(warnings.first().message, "false")
    }

    @Test
    fun `should allow zero by default and report it when disallowed`() {
        val warnings = mutableListOf<EnvVarReadWarning>()
        val reader = reader("0", warnings::add)

        assertEquals(0, reader.readNonNegativeInt(name))
        assertNull(reader.readNonNegativeInt(name, acceptZero = false))
        assertEquals(name, warnings.single().name)
    }

    @Test
    fun `should resolve parsed results`() {
        val warnings = mutableListOf<EnvVarReadWarning>()
        assertEquals(5, reader("known").readStringAndTransform(name) { Value(it.length) })
        assertNull(
            reader("unknown", warnings::add).readStringAndTransform<Int>(
                name,
            ) {
                Invalid(EnvVarReadWarning(name, "Unknown value '$it'; ignoring"))
            }
        )
        assertEquals(name, warnings.single().name)
    }

    @Test
    fun `should split comma-separated lists and drop empty items`() {
        val read = { rawValue: String? -> reader(rawValue).readStringListAndTransform(name) { Value(it) } }
        assertEquals(listOf("otlp", "console"), read(" otlp , console "))
        assertEquals(listOf("otlp"), read("otlp,,"))
        assertEquals(emptyList<String>(), read(" , "))
        assertNull(read(null))
    }

    private fun reader(
        rawValue: String?,
        onWarning: (EnvVarReadWarning) -> Unit = {},
    ): ReportingEnvVarReader = ReportingEnvVarReader(EnvVarReader { rawValue }, onWarning)
}
