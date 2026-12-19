package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.error.SdkErrorHandler

private const val RESOURCE_KEY = "resource"
private const val DETECTION_DEVELOPMENT_KEY = "detection/development"
private const val DETECTORS_KEY = "detectors"

/**
 * Reads `resource.detection/development.detectors` from raw YAML so detector names outside
 * the fixed schema model (such as `device` and custom detectors) are preserved.
 *
 * Returns `null` when the `detectors` list is absent or not a list, or the parsed list of
 * detector names otherwise (reporting empty/multi-key entries to [sdkErrorHandler]).
 */
internal fun readResourceDetectorNames(
    yaml: String,
    sdkErrorHandler: SdkErrorHandler,
    parser: YamlConfigParser = YamlConfigParser(),
): List<String>? {
    val root = parser.parse(yaml) as? Map<*, *> ?: return null
    val resource = root[RESOURCE_KEY] as? Map<*, *> ?: return null
    val detection = resource[DETECTION_DEVELOPMENT_KEY] as? Map<*, *> ?: return null
    val detectors = detection[DETECTORS_KEY] as? List<*> ?: return null
    return detectors.mapNotNull { entry -> entry.toDetectorName(sdkErrorHandler) }
}

private fun Any?.toDetectorName(sdkErrorHandler: SdkErrorHandler): String? {
    val map = this as? Map<*, *>
    val configured = map?.entries?.filter { (_, value) -> value != null }.orEmpty()
    return when {
        map == null || configured.isEmpty() -> {
            sdkErrorHandler.reportDetectionError(
                "Resource detector entry is empty or unsupported; ignoring entry."
            )
            null
        }
        configured.size > 1 -> {
            val names = configured.joinToString { (key) -> key.toString() }
            sdkErrorHandler.reportDetectionError(
                "Resource detector entry configures multiple detectors ($names); ignoring entry."
            )
            null
        }
        else -> {
            val name = configured.single().key?.toString()?.takeIf(String::isNotBlank)
            if (name == null) {
                sdkErrorHandler.reportDetectionError(
                    "Resource detector entry is empty or unsupported; ignoring entry."
                )
            }
            name
        }
    }
}
