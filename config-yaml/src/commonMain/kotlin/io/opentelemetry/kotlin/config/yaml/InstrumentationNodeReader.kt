package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.ExperimentalApi
import okio.FileSystem
import okio.Path

/**
 * The mapping node returned by the ConfigProvider's get instrumentation config operation:
 * https://opentelemetry.io/docs/specs/otel/configuration/api/#get-instrumentation-config
 */
private const val INSTRUMENTATION_KEY = "instrumentation"

/**
 * Schema 1.2 names the node `instrumentation/development`. It is preferred when both keys are present.
 */
private const val INSTRUMENTATION_DEVELOPMENT_KEY = "instrumentation/development"

/**
 * Reads the raw `.instrumentation` mapping node out of the declarative config file at [path],
 * for later use as a [io.opentelemetry.kotlin.config.ConfigProperties] source. Returns `null`
 * if the document is not a mapping, the key is absent, or its value is not itself a mapping.
 *
 * Throws if the file cannot be read, or does not hold valid YAML.
 */
@OptIn(ExperimentalApi::class)
fun readInstrumentationNode(
    fileSystem: FileSystem,
    path: Path,
    parser: YamlConfigParser = YamlConfigParser(),
): Map<String, Any?>? = extractInstrumentationNode(parser.parse(fileSystem, path))

/**
 * Reads the raw `.instrumentation` mapping node out of a YAML document given as [yaml]. See
 * [readInstrumentationNode] for semantics.
 */
internal fun readInstrumentationNode(
    yaml: String,
    parser: YamlConfigParser = YamlConfigParser(),
): Map<String, Any?>? = extractInstrumentationNode(parser.parse(yaml))

private fun extractInstrumentationNode(document: Any?): Map<String, Any?>? {
    val root = document as? Map<*, *> ?: return null
    val node = if (root.containsKey(INSTRUMENTATION_DEVELOPMENT_KEY)) {
        root[INSTRUMENTATION_DEVELOPMENT_KEY]
    } else {
        root[INSTRUMENTATION_KEY]
    }
    val instrumentation = node as? Map<*, *> ?: return null
    return instrumentation.toStringKeyedMap()
}
