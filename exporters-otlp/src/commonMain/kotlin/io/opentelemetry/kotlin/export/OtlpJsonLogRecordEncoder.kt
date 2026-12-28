package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.logging.data.LogRecordData
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

internal class OtlpJsonLogRecordEncoder(
    private val sdkErrorHandler: SdkErrorHandler,
) {
    fun encode(logRecord: LogRecordData): String = buildJsonObject {
        putJsonArray("resourceLogs") {
            add(
                buildJsonObject {
                    put("resource", logRecord.resource.toOtlpResource(sdkErrorHandler))
                    val resourceSchemaUrl = logRecord.resource.schemaUrl
                    if (!resourceSchemaUrl.isNullOrEmpty()) {
                        put("schemaUrl", resourceSchemaUrl)
                    }
                    putJsonArray("scopeLogs") {
                        add(
                            buildJsonObject {
                                put("scope", logRecord.instrumentationScopeInfo.toOtlpScope(sdkErrorHandler))
                                val scopeSchemaUrl = logRecord.instrumentationScopeInfo.schemaUrl
                                if (!scopeSchemaUrl.isNullOrEmpty()) {
                                    put("schemaUrl", scopeSchemaUrl)
                                }
                                put("logRecords", JsonArray(listOf(logRecord.toOtlpLogRecord(sdkErrorHandler))))
                            }
                        )
                    }
                }
            )
        }
    }.toString()
}
