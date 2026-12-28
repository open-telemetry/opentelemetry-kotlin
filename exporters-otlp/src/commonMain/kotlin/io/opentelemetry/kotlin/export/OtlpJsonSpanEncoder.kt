package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.tracing.data.SpanData
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

internal class OtlpJsonSpanEncoder(
    private val sdkErrorHandler: SdkErrorHandler,
) {
    fun encode(span: SpanData): String = buildJsonObject {
        putJsonArray("resourceSpans") {
            add(
                buildJsonObject {
                    put("resource", span.resource.toOtlpResource(sdkErrorHandler))
                    val resourceSchemaUrl = span.resource.schemaUrl
                    if (!resourceSchemaUrl.isNullOrEmpty()) {
                        put("schemaUrl", resourceSchemaUrl)
                    }
                    putJsonArray("scopeSpans") {
                        add(
                            buildJsonObject {
                                put("scope", span.instrumentationScopeInfo.toOtlpScope(sdkErrorHandler))
                                val scopeSchemaUrl = span.instrumentationScopeInfo.schemaUrl
                                if (!scopeSchemaUrl.isNullOrEmpty()) {
                                    put("schemaUrl", scopeSchemaUrl)
                                }
                                put("spans", JsonArray(listOf(span.toOtlpSpan(sdkErrorHandler))))
                            }
                        )
                    }
                }
            )
        }
    }.toString()
}
