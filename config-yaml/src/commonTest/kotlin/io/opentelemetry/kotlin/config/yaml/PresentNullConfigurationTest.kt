package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SamplerBehavior
import io.opentelemetry.kotlin.config.yaml.tracing.toBehavior
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

internal class PresentNullConfigurationTest {

    private val parser = OpenTelemetryConfigurationParser()

    @Test
    fun nullConsoleAndSamplerCreateConfiguredComponents() {
        for (nullValue in listOf("", "null", "Null", "NULL", "~")) {
            val config = parser.parse(
                """
                file_format: "1.0"
                tracer_provider:
                  processors:
                    - simple:
                        exporter:
                          console: $nullValue
                  sampler:
                    always_on: $nullValue
                """.trimIndent()
            )
            val provider = assertNotNull(config.tracerProvider)
            val exporter = assertNotNull(provider.processors.single().simple?.exporter)
            val sampler = assertNotNull(provider.sampler)

            assertEquals(ConsoleExporterBehavior(), exporter.toBehavior().console)
            assertEquals(SamplerBehavior.AlwaysOn, sampler.toBehavior())
        }
    }

    @Test
    fun multilineFlowValuesAtTheSameIndentationArePreserved() {
        val config = parser.parse(
            """
            file_format: "1.0"
            tracer_provider: {
              processors:
              []
            }
            """.trimIndent()
        )

        assertEquals(emptyList(), assertNotNull(config.tracerProvider).processors)
    }

    @Test
    fun multilineFlowCollectionsAndNullComponentsCanCoexist() {
        val config = parser.parse(
            """
            file_format: "1.0"
            tracer_provider: {
              processors:
              [],
              sampler:
              {always_on: null}
            }
            """.trimIndent()
        )

        assertEquals(emptyList(), assertNotNull(config.tracerProvider).processors)
        assertEquals(SamplerBehavior.AlwaysOn, config.tracerProvider?.sampler?.toBehavior())
    }

    @Test
    fun multilineFlowScalarsArePreserved() {
        val config = parser.parse(
            """
            {
            file_format:
            "1.0",
            tracer_provider: {processors: []}
            }
            """.trimIndent()
        )

        assertEquals("1.0", config.fileFormat)
        assertEquals(emptyList(), assertNotNull(config.tracerProvider).processors)
    }

    @Test
    fun indentedNullScalarsCreateComponents() {
        for (nullValue in listOf("null", "~")) {
            val config = parser.parse(
                """
                file_format: "1.0"
                tracer_provider:
                  processors: []
                  sampler:
                    always_on: # use the defaults
                      # Keep comments containing a mapping:
                      $nullValue # explicit null
                """.trimIndent()
            )

            assertEquals(SamplerBehavior.AlwaysOn, config.tracerProvider?.sampler?.toBehavior())
        }
    }

    @Test
    fun compactSequenceMappingsKeepNullSiblingComponents() {
        val config = parser.parse(
            """
            file_format: "1.0"
            propagator:
              composite:
                - tracecontext:
                  baggage: null
            """.trimIndent()
        )
        val propagator = assertNotNull(config.propagator?.composite?.single())

        assertNotNull(propagator.tracecontext)
        assertNotNull(propagator.baggage)
    }

    @Test
    fun requiredExporterCannotBeNull() {
        assertFailsWith<SerializationException> {
            parser.parse(
                """
                file_format: "1.0"
                tracer_provider:
                  processors:
                    - simple: {exporter: null}
                """.trimIndent()
            )
        }
    }

    @Test
    fun trailingMappingLikeCommentsRemainComments() {
        val yaml = "file_format: \"1.0\"\n" + "# console:\n".repeat(4096)

        assertEquals("1.0", parser.parse(yaml).fileFormat)
    }

    @Test
    fun absentComponentsStayUnset() {
        val config = parser.parse(
            """
            file_format: "1.0"
            tracer_provider:
              processors:
                - simple:
                    exporter: {}
              sampler: {}
            """.trimIndent()
        )
        val provider = assertNotNull(config.tracerProvider)

        assertNull(provider.processors.single().simple?.exporter?.console)
        assertNull(provider.sampler?.alwaysOn)
        assertNull(provider.sampler?.toBehavior())
        assertNull(config.loggerProvider)
    }

    @Test
    fun nullComponentsWithDefaultsArePresent() {
        val config = parser.parse(
            """
            file_format: "1.0"
            logger_provider:
              processors:
                - simple:
                    exporter:
                      console:
                - batch:
                    exporter:
                      otlp_http:
            """.trimIndent()
        )
        val processors = assertNotNull(config.loggerProvider).processors

        assertNotNull(processors[0].simple?.exporter?.console)
        assertNotNull(processors[1].batch?.exporter?.otlpHttp)
    }

    @Test
    fun nullComponentsInNestedSamplersArePresent() {
        val config = parser.parse(
            """
            file_format: "1.0"
            tracer_provider:
              processors: []
              sampler:
                parent_based:
                  root:
                    always_on:
                  remote_parent_not_sampled:
                    always_off:
            """.trimIndent()
        )
        val sampler = assertNotNull(config.tracerProvider?.sampler?.parentBased)

        assertNotNull(sampler.root?.alwaysOn)
        assertNotNull(sampler.remoteParentNotSampled?.alwaysOff)
    }

    @Test
    fun flowMappingsAndQuotedKeysPreserveNullComponents() {
        val config = parser.parse(
            """
            file_format: "1.0"
            tracer_provider: {processors: [], sampler: {"always_on": null}}
            logger_provider: {processors: [{simple: {exporter: {console: }}}]}
            """.trimIndent()
        )

        assertNotNull(config.tracerProvider?.sampler?.alwaysOn)
        assertNotNull(config.loggerProvider?.processors?.single()?.simple?.exporter?.console)
    }

    @Test
    fun commentsAndIndentlessSequencesPreserveNullComponents() {
        val config = parser.parse(
            """
            file_format: "1.0"
            logger_provider:
              processors:
              - simple:
                  exporter:
                    console: # enable the console exporter
                    # This is not a nested value.
            """.trimIndent()
        )

        assertNotNull(config.loggerProvider?.processors?.single()?.simple?.exporter?.console)
    }

    @Test
    fun componentNamesInsideBlockStringsAreNotReplaced() {
        val config = parser.parse(
            """
            file_format: "1.0"
            resource:
              attributes:
                - name: text
                  value: |-
                    console:
                    always_on: null
            """.trimIndent()
        )

        assertEquals("console:\nalways_on: null", config.resource?.attributes?.single()?.value)
    }

    @Test
    fun flowNullBeforeClosingBraceOnNextLineIsPresent() {
        val config = parser.parse(
            """
            file_format: "1.0"
            tracer_provider: {processors: [], sampler: {always_on:
            }}
            """.trimIndent()
        )

        assertNotNull(config.tracerProvider?.sampler?.alwaysOn)
    }

    @Test
    fun nullComponentsStillParticipateInConflictValidation() {
        val config = parser.parse(
            """
            file_format: "1.0"
            tracer_provider:
              processors: []
              sampler: {always_on: null, always_off: null}
            """.trimIndent()
        )
        val handler = FakeSdkErrorHandler()
        val sampler = assertNotNull(config.tracerProvider?.sampler)

        assertNull(sampler.toBehavior(handler))
        assertEquals(1, handler.apiMisuses.size)
    }

    @Test
    fun existingMarkerTextDoesNotCollideWithComponents() {
        val config = parser.parse(
            """
            file_format: "1.0"
            resource:
              attributes_list: key=__otel_null_0
            tracer_provider:
              processors: []
              sampler:
                always_on:
            """.trimIndent()
        )

        assertEquals("key=__otel_null_0", config.resource?.attributesList)
        assertNotNull(config.tracerProvider?.sampler?.alwaysOn)
    }

    @Test
    fun scalarNullsAndDynamicValuesArePreserved() {
        val config = parser.parse(
            """
            file_format: "1.0"
            disabled: null
            resource:
              attributes:
                - name: absent
                  value: null
                - name: literal
                  value: "null"
                - name: numeric
                  value: "0123"
                - name: number
                  value: 42
                - name: boolean
                  value: true
            """.trimIndent()
        )
        val attributes = assertNotNull(config.resource?.attributes)

        assertNull(config.disabled)
        assertNull(attributes[0].value)
        assertEquals("null", attributes[1].value)
        assertEquals("0123", attributes[2].value)
        assertEquals(42, attributes[3].value)
        assertEquals(true, attributes[4].value)
    }
}
