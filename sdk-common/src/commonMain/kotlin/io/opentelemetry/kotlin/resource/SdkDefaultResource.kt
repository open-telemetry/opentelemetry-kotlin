package io.opentelemetry.kotlin.resource

import io.opentelemetry.kotlin.SdkBuildKonfig
import io.opentelemetry.kotlin.factory.ResourceFactory
import io.opentelemetry.kotlin.getProcessExecutableName
import io.opentelemetry.kotlin.semconv.SemconvBuildKonfig
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import io.opentelemetry.kotlin.semconv.TelemetryAttributes

private const val UNKNOWN_SERVICE = "unknown_service"

/**
 * The fallback value for `service.name` when none is supplied: `unknown_service:` followed by the
 * process executable name, or `unknown_service` when that name is not available.
 *
 * https://opentelemetry.io/docs/specs/semconv/resource/service/
 */
public val SDK_DEFAULT_SERVICE_NAME: String by lazy { defaultServiceName(getProcessExecutableName()) }

internal fun defaultServiceName(executableName: String?): String =
    if (executableName.isNullOrBlank()) {
        UNKNOWN_SERVICE
    } else {
        "$UNKNOWN_SERVICE:$executableName"
    }

/**
 * Resource attribute key recording which [SdkMode] produced the telemetry.
 *
 * Uses the `sdk.` namespace rather than `telemetry.sdk.`: semantic conventions own `telemetry.*`,
 * so a custom attribute there would collide with a future convention. See the attribute naming
 * spec: https://opentelemetry.io/docs/specs/semconv/general/naming/
 */
public const val SDK_MODE: String = "sdk.mode"

/**
 * Deprecated. Use [SDK_MODE] instead. The value is unchanged, so a reader matching the old key
 * still works; only the name is wrong.
 */
@Deprecated("Renamed to `SDK_MODE`: `telemetry.*` is reserved for semantic conventions.")
public const val TELEMETRY_SDK_MODE: String = SDK_MODE

/**
 * The mode the SDK is running in.
 */
public enum class SdkMode(public val attributeValue: String) {

    /**
     * Uses opentelemetry-java under the hood.
     */
    COMPAT("compat"),

    /**
     * Uses the Kotlin Multiplatform implementation.
     */
    REGULAR("regular"),
}

/**
 * The base [Resource] that every SDK mode (compat and regular) uses.
 *
 * https://opentelemetry.io/docs/specs/otel/resource/sdk/#sdk-provided-resource-attributes
 */
public fun ResourceFactory.sdkDefaultResource(mode: SdkMode): Resource = create(SemconvBuildKonfig.SCHEMA_URL) {
    setStringAttribute(ServiceAttributes.SERVICE_NAME, SDK_DEFAULT_SERVICE_NAME)
    setStringAttribute(TelemetryAttributes.TELEMETRY_SDK_NAME, "opentelemetry")
    setStringAttribute(TelemetryAttributes.TELEMETRY_SDK_LANGUAGE, "kotlin")
    setStringAttribute(TelemetryAttributes.TELEMETRY_SDK_VERSION, SdkBuildKonfig.SDK_VERSION)
    setStringAttribute(SDK_MODE, mode.attributeValue)
}
