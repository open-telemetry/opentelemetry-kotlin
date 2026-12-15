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

private val NULL_SCALAR = Regex("^(null|Null|NULL|~)(?=[ \\t]*(?:#.*)?$|[ \\t]*[,}])")
private val MAPPING_KEY = Regex(
    """^(?:"(?:[^"\\]|\\.)*"|'(?:[^']|'')*')\s*:|^[^"'{}\[\],]+:(?:\s|$|[,}\]])"""
)

private data class NullCandidate(val start: Int, val end: Int, val suffix: String = "")
private data class ValueLine(val start: Int, val indent: Int, val text: String)

/**
 * Makes explicitly null object configurations distinguishable from absent keys. Marker values let
 * the YAML parser identify component nodes without mistaking quoted text or block scalars for
 * configuration. Only those values are replaced in the original text, preserving scalar types.
 */
@OptIn(ExperimentalSerializationApi::class)
internal fun presentNullObjects(yaml: String, descriptor: SerialDescriptor): String {
    val following = FollowingLines(yaml)
    val candidates = buildList {
        var covered = 0
        for (match in NULL_MAPPING_VALUE.findAll(yaml)) {
            if (match.range.first >= covered) {
                nullCandidate(yaml, match, following)?.let {
                    add(it)
                    covered = it.end
                }
            }
        }
    }
    if (candidates.isEmpty()) {
        return yaml
    }

    var prefix = "__otel_null_"
    while (prefix in yaml) {
        prefix += "_"
    }
    val markers = candidates.mapIndexed { index, candidate -> candidate.start to "$prefix$index" }.toMap()
    val marked = replaceCandidates(yaml, candidates) { markers.getValue(it.start) }
    val components = mutableSetOf<String>()
    findNullObjects(Yaml.decodeYamlFromString(marked), descriptor, markers.values.toSet(), components)
    return replaceCandidates(yaml, candidates) {
        if (markers[it.start] in components) {
            "{}"
        } else {
            null
        }
    }
}

private fun nullCandidate(yaml: String, match: MatchResult, following: FollowingLines): NullCandidate? {
    val inline = NullCandidate(match.range.first, match.range.last + 1)
    if (match.groupValues[1].isNotBlank() || yaml.getOrNull(inline.end) in listOf(',', '}')) {
        return inline
    }
    val next = following.after(inline.end) ?: return inline
    if (next.text.first() in ",}") {
        return inline
    }
    NULL_SCALAR.find(next.text)?.let {
        return NullCandidate(inline.start, next.start + it.value.length, yaml.substring(inline.end, next.start))
    }
    val lineStart = yaml.lastIndexOf('\n', match.range.first) + 1
    var contentStart = lineStart
    while (contentStart < match.range.first && yaml[contentStart] == ' ') {
        contentStart++
    }
    val compactSequence = yaml[contentStart] == '-' && yaml.getOrNull(contentStart + 1) == ' '
    while (contentStart < match.range.first && yaml[contentStart] == '-' &&
        yaml.getOrNull(contentStart + 1) == ' '
    ) {
        contentStart++
        while (contentStart < match.range.first && yaml[contentStart] == ' ') {
            contentStart++
        }
    }
    val indent = contentStart - lineStart
    val sequence = next.text.startsWith('-')
    val nested = next.indent > indent ||
        (next.indent == indent && !compactSequence && sequence) ||
        (!sequence && !MAPPING_KEY.containsMatchIn(next.text))
    return if (nested) {
        null
    } else {
        inline
    }
}

/** Caches significant following lines, including absent ones, so comment suffixes are scanned once. */
private class FollowingLines(private val yaml: String) {
    private val cache = mutableMapOf<Int, ValueLine?>()

    fun after(offset: Int): ValueLine? {
        var start = yaml.indexOf('\n', offset)
        if (start < 0) {
            return null
        }
        start++
        val visited = mutableListOf<Int>()
        var result: ValueLine? = null
        while (start < yaml.length && !cache.containsKey(start)) {
            visited.add(start)
            val end = yaml.indexOf('\n', start).takeIf { it >= 0 } ?: yaml.length
            var content = start
            while (content < end && yaml[content].isWhitespace()) {
                content++
            }
            if (content < end && yaml[content] != '#') {
                result = ValueLine(content, content - start, yaml.substring(content, end).trimEnd('\r'))
                break
            }
            start = end + 1
        }
        if (cache.containsKey(start)) {
            result = cache[start]
        }
        visited.forEach { cache[it] = result }
        return result
    }
}

private fun replaceCandidates(
    yaml: String,
    candidates: List<NullCandidate>,
    replacement: (NullCandidate) -> String?,
): String = buildString {
    var copied = 0
    candidates.forEach { candidate ->
        append(yaml, copied, candidate.start)
        val value = replacement(candidate)
        if (value == null) {
            append(yaml, candidate.start, candidate.end)
        } else {
            append(": ").append(value).append(' ').append(candidate.suffix)
        }
        copied = candidate.end
    }
    append(yaml, copied, yaml.length)
}

@OptIn(ExperimentalSerializationApi::class)
private fun findNullObjects(
    value: YamlElement,
    descriptor: SerialDescriptor,
    markers: Set<String>,
    components: MutableSet<String>,
) {
    when {
        value is YamlLiteral && value.content in markers &&
            descriptor.kind == StructureKind.CLASS && descriptor.isNullable ->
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
