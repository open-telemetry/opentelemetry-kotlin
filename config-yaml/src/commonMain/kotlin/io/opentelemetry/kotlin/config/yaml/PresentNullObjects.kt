package io.opentelemetry.kotlin.config.yaml

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import net.mamoe.yamlkt.Yaml
import net.mamoe.yamlkt.YamlElement
import net.mamoe.yamlkt.YamlList
import net.mamoe.yamlkt.YamlLiteral
import net.mamoe.yamlkt.YamlMap

private val NULL_MAPPING_VALUE = Regex(
    ":([ \\t]*(?:null|Null|NULL|~)?[ \\t]*)(?=#[^\\r\\n]*(?:\\r?$)|\\r?$|[,}])",
    RegexOption.MULTILINE,
)

/**
 * Makes explicitly null object configurations distinguishable from absent keys. Marker values let
 * the YAML parser identify component nodes without mistaking quoted text or block scalars for
 * configuration. Only those values are replaced in the original text, preserving scalar types.
 */
@OptIn(ExperimentalSerializationApi::class)
internal fun presentNullObjects(yaml: String, descriptor: SerialDescriptor): String {
    val candidates = NULL_MAPPING_VALUE.findAll(yaml).filter { match ->
        match.groupValues[1].isNotBlank() || !hasNestedValue(yaml, match)
    }.toList()
    if (candidates.isEmpty()) {
        return yaml
    }

    var prefix = "__otel_null_"
    while (prefix in yaml) {
        prefix += "_"
    }
    val markers = candidates.mapIndexed { index, match ->
        match.range.first to "$prefix$index"
    }.toMap()
    val marked = NULL_MAPPING_VALUE.replace(yaml) { match ->
        markers[match.range.first]?.let { ": $it " } ?: match.value
    }
    val components = mutableSetOf<String>()
    findNullObjects(Yaml.decodeYamlFromString(marked), descriptor, markers.values.toSet(), components)
    return NULL_MAPPING_VALUE.replace(yaml) { match ->
        if (markers[match.range.first] in components) {
            ": {} "
        } else {
            match.value
        }
    }
}

private fun hasNestedValue(yaml: String, match: MatchResult): Boolean {
    val after = match.range.last + 1
    if (after < yaml.length && yaml[after] in ",}") {
        return false
    }
    val lineStart = yaml.lastIndexOf('\n', match.range.first).let { it + 1 }
    val line = yaml.substring(lineStart, match.range.first)
    val indent = line.takeWhile { it == ' ' }.length
    val next = yaml.substring(after).lineSequence().drop(1)
        .firstOrNull { it.isNotBlank() && !it.trimStart().startsWith('#') } ?: return false
    if (next.trimStart().first() in ",}") {
        return false
    }
    val nextIndent = next.takeWhile { it == ' ' }.length
    return nextIndent > indent ||
        (nextIndent == indent && !line.trimStart().startsWith('-') && next.trimStart().startsWith('-'))
}

@OptIn(ExperimentalSerializationApi::class)
private fun findNullObjects(
    value: YamlElement,
    descriptor: SerialDescriptor,
    markers: Set<String>,
    components: MutableSet<String>,
) {
    when {
        value is YamlLiteral && value.content in markers && descriptor.kind == StructureKind.CLASS ->
            components.add(value.content)
        value is YamlMap && descriptor.kind == StructureKind.CLASS -> value.content.forEach { (key, child) ->
            val index = (key.content as? String)?.let(descriptor::getElementIndex) ?: -1
            if (index >= 0) {
                findNullObjects(child, descriptor.getElementDescriptor(index), markers, components)
            }
        }
        value is YamlList && descriptor.kind == StructureKind.LIST -> value.content.forEach {
            findNullObjects(it, descriptor.getElementDescriptor(0), markers, components)
        }
    }
}
