package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.config.schema.model.OpenTelemetryConfiguration
import io.opentelemetry.kotlin.getEnvVarValue
import net.mamoe.yamlkt.Yaml
import okio.FileSystem
import okio.Path

/**
 * Parses declarative-configuration YAML into the [OpenTelemetryConfiguration] schema model.
 *
 * Unlike [YamlConfigParser], which returns the raw parsed value, this maps the document onto the
 * types generated from the `opentelemetry-configuration` JSON schema. Environment variable
 * references in scalar values are substituted from [getEnvVar] before the document is mapped.
 */
@OptIn(ExperimentalApi::class)
class OpenTelemetryConfigurationParser(
    private val getEnvVar: (String) -> String? = ::getEnvVarValue,
) {

    /**
     * Parses a single YAML document from [yaml] into an [OpenTelemetryConfiguration].
     */
    fun parse(yaml: String): OpenTelemetryConfiguration {
        val serializer = OpenTelemetryConfiguration.serializer()
        val substituted = substituteEnvVars(yaml, getEnvVar)
        return Yaml.decodeFromString(serializer, presentNullObjects(substituted, serializer.descriptor))
    }

    /**
     * Reads the file at [path] from [fileSystem] and parses it as a single YAML document.
     */
    fun parse(fileSystem: FileSystem, path: Path): OpenTelemetryConfiguration =
        parse(fileSystem.read(path) { readUtf8() })
}
