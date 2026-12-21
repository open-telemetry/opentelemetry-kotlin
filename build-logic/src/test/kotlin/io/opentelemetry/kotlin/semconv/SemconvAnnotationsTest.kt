package io.opentelemetry.kotlin.semconv

import kotlin.test.Test
import kotlin.test.assertEquals

class SemconvAnnotationsTest {

    private val model = SemconvAnnotations.parseModel(
        listOf(
            """
            groups:
              - id: registry.db
                type: attribute_group
                attributes:
                  - id: db.system.name
                    stability: stable
                    type:
                      members:
                        - {id: postgresql, value: postgresql, stability: stable}
                        - {id: redis, value: redis, stability: development}
                        - id: intersystems.cache
                          value: intersystems.cache
                          stability: development
                          deprecated: {reason: renamed}
                  - {id: exception.escaped, type: boolean, stability: stable, deprecated: {reason: obsoleted}}
                  - {id: exception.hint, type: string, stability: development}
                  - {id: exception.type, type: string, stability: stable}
                  - {id: flag.provider.name, type: string, stability: development}
                  - {id: flag.provider_name, type: string, stability: development, deprecated: {reason: renamed}}
            """.trimIndent(),
            """
            file_format: definition/2
            attributes:
              - key: network.transport
                stability: stable
                type:
                  members:
                    - {id: tcp, value: tcp, stability: stable}
                    - {id: pipe, value: pipe, stability: development}
            """.trimIndent(),
        ),
    )

    private fun enumSource(owner: String, entries: String, annotation: String = "") =
        "$annotation\n    public enum class ${owner}Values(public val value: String) {\n" +
            entries.prependIndent("        ") + "\n    }\n"

    private val dbEnum = """
        POSTGRESQL("postgresql"),

        /** Redis. */
        @IncubatingApi
        REDIS("redis"),

        @Deprecated("Replaced by `intersystems_cache`.")
        INTERSYSTEMS_CACHE("intersystems.cache"),
    """.trimIndent()

    private fun enumMismatches(entries: String, annotation: String = "") =
        SemconvAnnotations.check(model, mapOf("Db.kt" to enumSource("DbSystemName", entries, annotation)))

    @Test
    fun `accepts enum values whose annotations match the model`() {
        assertEquals(emptyList(), enumMismatches(dbEnum))
    }

    @Test
    fun `rejects an unstable enum value without IncubatingApi`() {
        assertEquals(
            listOf("Db.kt: DbSystemName.REDIS has no annotation but the model needs @IncubatingApi"),
            enumMismatches(dbEnum.replace("@IncubatingApi\n", "")),
        )
    }

    @Test
    fun `rejects a stable enum value that is annotated`() {
        assertEquals(
            listOf("Db.kt: DbSystemName.POSTGRESQL has @IncubatingApi but the model needs no annotation"),
            enumMismatches("@IncubatingApi\n" + dbEnum),
        )
    }

    @Test
    fun `requires Deprecated rather than IncubatingApi on a deprecated enum value`() {
        val mismatches = enumMismatches(dbEnum.replace(Regex("@Deprecated.*"), "@IncubatingApi"))
        assertEquals(
            listOf("Db.kt: DbSystemName.INTERSYSTEMS_CACHE has @IncubatingApi but the model needs @Deprecated"),
            mismatches,
        )
    }

    @Test
    fun `rejects an enum value that is not in the model`() {
        assertEquals(
            listOf("Db.kt: DbSystemName.MYSQL is not in the semantic convention model"),
            enumMismatches("MYSQL(\"mysql\"),"),
        )
    }

    @Test
    fun `reads enums from definition 2 files`() {
        val source = enumSource("NetworkTransport", "TCP(\"tcp\"),\n@IncubatingApi\nPIPE(\"pipe\"),")
        assertEquals(emptyList(), SemconvAnnotations.check(model, mapOf("Network.kt" to source)))
    }

    @Test
    fun `does not read the values of an enum that is annotated as a whole`() {
        assertEquals(emptyList(), enumMismatches("MYSQL(\"mysql\"),", annotation = "    @IncubatingApi"))
    }

    @Test
    fun `does not let the annotation of a preceding constant leak into an enum`() {
        val constant = "    @IncubatingApi\n    public const val DB_SYSTEM_NAME: String = \"db.system.name\"\n"
        val source = constant + enumSource("DbSystemName", dbEnum)
        assertEquals(emptyList(), SemconvAnnotations.check(model, mapOf("Db.kt" to source)))
        val leaked = source.replace("@IncubatingApi\n        REDIS", "REDIS")
        assertEquals(1, SemconvAnnotations.check(model, mapOf("Db.kt" to leaked)).size)
    }

    private fun eventSource(annotation: String, escaped: String, hint: String, vararg more: String) =
        "$annotation\npublic class ExceptionEvent(\n    public val exceptionType: String,\n" +
            "    $escaped\n    public val exceptionEscaped: Boolean? = null,\n" +
            "    $hint\n    public val exceptionHint: String? = null,\n" +
            more.joinToString("") { "    public val $it: String? = null,\n" } +
            ") : OpenTelemetryEvent {\n"

    private fun eventMismatches(source: String) = SemconvAnnotations.check(model, mapOf("ExceptionEvent.kt" to source))

    @Test
    fun `accepts event properties whose annotations match the model`() {
        assertEquals(emptyList(), eventMismatches(eventSource("", "@Deprecated(\"Obsolete.\")", "@IncubatingApi")))
    }

    @Test
    fun `rejects event properties without the annotations the model needs`() {
        assertEquals(
            listOf(
                "ExceptionEvent.kt: Exception.exceptionEscaped has no annotation but the model needs @Deprecated",
                "ExceptionEvent.kt: Exception.exceptionHint has no annotation but the model needs @IncubatingApi",
            ),
            eventMismatches(eventSource("", "", "")),
        )
    }

    @Test
    fun `does not read the properties of an event class that is annotated as a whole`() {
        assertEquals(emptyList(), eventMismatches(eventSource("@IncubatingApi", "", "")))
    }

    @Test
    fun `accepts either annotation when two attributes only differ by separators`() {
        val withoutAnnotation = eventSource("", "@Deprecated(\"Obsolete.\")", "@IncubatingApi", "flagProviderName")
        assertEquals(1, eventMismatches(withoutAnnotation).size)
        assertEquals(emptyList(), eventMismatches(withoutAnnotation.replace("    public val flagProviderName", "    @IncubatingApi\n    public val flagProviderName")))
        assertEquals(emptyList(), eventMismatches(withoutAnnotation.replace("    public val flagProviderName", "    @Deprecated(\"Renamed.\")\n    public val flagProviderName")))
    }
}
