package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals

internal class OtlpCompressionConfigTest {
    @Test
    fun defaultCompressionRemainsGzip() {
        assertEquals(OtlpHttpCompression.GZIP, config(emptyMap()).httpConfig.compression)
    }

    @Test
    fun signalSpecificChoiceOverridesCommonChoiceForEverySignal() {
        for (signal in OtlpEndpoint.entries) {
            val env = mapOf(
                "OTEL_EXPORTER_OTLP_COMPRESSION" to "gzip",
                "OTEL_EXPORTER_OTLP_${signal.name.uppercase()}_COMPRESSION" to "none",
            )
            assertEquals(OtlpHttpCompression.NONE, config(env, signal).httpConfig.compression)
        }
    }

    @Test
    fun commonChoiceAppliesWhenSignalChoiceIsEmpty() {
        val env = mapOf(
            "OTEL_EXPORTER_OTLP_COMPRESSION" to "none",
            "OTEL_EXPORTER_OTLP_TRACES_COMPRESSION" to "",
        )
        assertEquals(OtlpHttpCompression.NONE, config(env).httpConfig.compression)
    }

    @Test
    fun explicitChoiceOverridesEnvironment() {
        for (choice in OtlpHttpCompression.entries) {
            val config = buildOtlpHttpConfig(
                FakeSdkErrorHandler(),
                OtlpEndpoint.Traces,
                getEnvVar = {
                    if (it.endsWith("COMPRESSION")) {
                        "none"
                    } else {
                        null
                    }
                }
            ) {
                compression = choice
            }
            assertEquals(choice, config.httpConfig.compression)
        }
    }

    @Test
    fun invalidChoiceIsReportedAndUsesDefault() {
        val handler = FakeSdkErrorHandler()
        val config = buildOtlpHttpConfig(
            handler,
            OtlpEndpoint.Traces,
            getEnvVar = {
                if (it.endsWith("COMPRESSION")) {
                    "brotli"
                } else {
                    null
                }
            },
            block = null,
        )

        assertEquals(OtlpHttpCompression.GZIP, config.httpConfig.compression)
        assertEquals(1, handler.apiMisuses.size)
    }

    @Test
    fun compressionNamesIgnoreCaseAndWhitespace() {
        assertEquals(
            OtlpHttpCompression.NONE,
            config(mapOf("OTEL_EXPORTER_OTLP_COMPRESSION" to " NoNe ")).httpConfig.compression,
        )
    }

    private fun config(env: Map<String, String>, signal: OtlpEndpoint = OtlpEndpoint.Traces): OtlpHttpConfig =
        buildOtlpHttpConfig(FakeSdkErrorHandler(), signal, env::get, block = null)
}
