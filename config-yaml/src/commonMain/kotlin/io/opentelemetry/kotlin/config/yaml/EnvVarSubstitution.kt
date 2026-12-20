package io.opentelemetry.kotlin.config.yaml

import kotlinx.serialization.builtins.serializer
import net.mamoe.yamlkt.Yaml
import net.mamoe.yamlkt.YamlBuilder
import net.mamoe.yamlkt.YamlElement
import net.mamoe.yamlkt.YamlList
import net.mamoe.yamlkt.YamlLiteral
import net.mamoe.yamlkt.YamlMap
import net.mamoe.yamlkt.YamlNull

/**
 * Matches an escape sequence or a substitution reference, scanning from left to right so that the
 * `$` an escape resolves to never starts a reference.
 */
private val ESCAPE_OR_REFERENCE = Regex("""\$\$|\$\{((?:[^}\n$]|\$(?!\$))+)\}""")

// yamlkt does not expose the scalar style. Only single quotes decode a doubled apostrophe,
// and only double quotes decode a backslash escape. Keep the probe inside the marker.
private const val QUOTE_PROBE = "''\\t"
private const val SINGLE_QUOTED = "'\\t"
private const val DOUBLE_QUOTED = "''\t"

// Match the whole terminator: a default may itself decode to a private-use character.
private val PROBES = listOf(QUOTE_PROBE, SINGLE_QUOTED, DOUBLE_QUOTED).joinToString("|") { Regex.escape(it) }
private val MARKER = Regex("\uE000(\\d+)\uE001([\\s\\S]*?)\uE002($PROBES)\uE003")
private const val HIDDEN = 0xF000
private const val ASCII = 128
private val WHITESPACE = Regex("""\s+""")
private val NULL_VALUES = setOf("", "~", "null", "NULL")
private val quotedYaml = Yaml { stringSerialization = YamlBuilder.StringSerialization.DOUBLE_QUOTATION }
private val ENV_SUBSTITUTION = Regex("""(?:env:)?([a-zA-Z_][a-zA-Z0-9_]*)(?::-([\s\S]*))?""")

private fun mark(index: Int, reference: String = ""): String =
    "\uE000$index\uE001${reference.hidePunctuation()}\uE002$QUOTE_PROBE\uE003"

/**
 * Substitutes environment variable references in the scalar values of [yaml], so that node types
 * are interpreted after substitution:
 * https://opentelemetry.io/docs/specs/otel/configuration/data-model/#environment-variable-substitution
 *
 * Throws if a reference is invalid, or if a substituted value would change anything in the
 * document other than the scalar it was substituted into.
 */
// shortcut: yamlkt hides scalar nodes and cannot read `${` in a plain scalar. Each match is replaced
// by a marker, and the parsed marker document tells which matches sit in values, keys or comments.
// The values are then substituted into the text, so a reference alone on a line of a multi-line
// flow scalar leaves an empty line, and an unset reference that is a whole `|-` block reads as null.
// yamlkt also cannot read a null flow sequence item, so an unset reference that is a whole item fails.
// Needs a parser that exposes scalar nodes.
internal fun substituteEnvVars(yaml: String, getEnvVar: (String) -> String?): String {
    val matches = mutableListOf<MatchResult>()
    val marked = ESCAPE_OR_REFERENCE.replace(yaml) { match ->
        val index = matches.size
        matches.add(match)
        mark(index, match.groupValues[1])
    }
    if (matches.isEmpty()) {
        return yaml
    }
    val expected = Yaml.decodeYamlFromString(marked)
    val values = mutableMapOf<Int, String>()
    val replacements = mutableListOf<Replacement>()
    expected.forEachValue { scalar ->
        val markers = MARKER.findAll(scalar).toList()
        if (markers.isEmpty()) {
            return@forEachValue
        }
        val style = markers.first().groupValues[3]
        val raw = markers.map { marker ->
            val index = marker.groupValues[1].toInt()
            val match = matches[index]
            if (match.value == "$$") {
                values[index] = "$"
                return@map Replacement(match.range, "$")
            }
            val envVar = requireNotNull(ENV_SUBSTITUTION.matchEntire(marker.groupValues[2].showPunctuation())) {
                "Invalid environment variable reference '${match.value}'"
            }
            // the platform lookup is hostile, so a failure reads as unset
            val value = runCatching { getEnvVar(envVar.groupValues[1]) }.getOrNull().orEmpty()
            val resolved = value.ifEmpty { envVar.groupValues[2] }
            values[index] = resolved
            val rawText = when {
                style == DOUBLE_QUOTED -> resolved.escapedValue()
                style == SINGLE_QUOTED && resolved.isEmpty() -> ""
                style == SINGLE_QUOTED -> mark(index)
                resolved.isBlank() && marker.value == scalar -> "null"
                else -> value.ifEmpty { match.groupValues[1].substringAfter(":-", "") }
            }
            Replacement(match.range, rawText)
        }
        val replacement = when (style) {
            QUOTE_PROBE -> yaml.plainScalar(scalar, matches, scalar.resolve(values))
            SINGLE_QUOTED -> yaml.singleQuotedScalar(raw, scalar, values)
            else -> null
        }
        if (replacement != null) {
            replacements.add(replacement)
        } else {
            replacements.addAll(raw)
        }
    }
    val substituted = yaml.replace(replacements.sortedBy { it.range.first })
    require(expected.matches(Yaml.decodeYamlFromString(substituted), matches, values)) {
        "Environment variables may only be substituted into scalar values"
    }
    return substituted
}

private data class Replacement(val range: IntRange, val text: String)

private fun String.resolve(values: Map<Int, String>): String =
    replace(MARKER) { values.getValue(it.groupValues[1].toInt()) }

// A literal space after a folded line break would be consumed as indentation.
private fun String.escapedValue(): String =
    doubleQuoted().removeSurrounding("\"").replace(" ", "\\u0020")

// Single quotes cannot escape whitespace. Resolve after folding, then encode the whole scalar.
private fun String.singleQuotedScalar(raw: List<Replacement>, scalar: String, values: Map<Int, String>): Replacement {
    val start = singleQuote(raw.first().range.first - 1, -1)
    val end = singleQuote(raw.last().range.last + 1, 1)
    // An empty reference can turn its line into a blank line. Let yamlkt fold the original
    // source again with only those references removed and the other values still marked.
    val folded = if (raw.any { it.text.isEmpty() }) {
        Yaml.decodeFromString(String.serializer(), replace(raw, start, end + 1))
    } else {
        scalar
    }
    return Replacement(start..end, folded.resolve(values).doubleQuoted())
}

// Walk outwards from a reference inside a single-quoted scalar, skipping doubled apostrophes.
private fun String.singleQuote(from: Int, step: Int): Int {
    var i = from
    while (i in indices) {
        if (this[i] == '\'') {
            if (getOrNull(i + step) != '\'') {
                return i
            }
            i += step
        }
        i += step
    }
    throw IllegalArgumentException("Missing single quote around environment variable reference")
}

private fun String.plainScalar(scalar: String, matches: List<MatchResult>, resolved: String): Replacement? {
    val first = MARKER.find(scalar) ?: return null
    val start = matches[first.groupValues[1].toInt()].range.first - first.range.first
    val source = scalar.replace(MARKER) { matches[it.groupValues[1].toInt()].value }
    if (start < 0 || '\n' in source || !startsWith(source, start)) {
        return null
    }
    val end = start + source.length
    if (!isScalarStart(start) || (end < length && this[end] !in " \t\r\n,]}#")) {
        return null
    }
    return Replacement(start until end, resolved.asPlainScalar())
}

private fun String.isScalarStart(start: Int): Boolean {
    var previous = start - 1
    while (previous >= 0 && this[previous].isWhitespace()) {
        previous--
    }
    return when (getOrNull(previous)) {
        null, ':', '[', ',' -> true
        // A list item starts with a dash, but quotes in stripped blocks are literal.
        '-' -> getOrNull(previous - 1) != '|' && getOrNull(previous - 1) != '>'
        else -> false
    }
}

private fun String.doubleQuoted(): String = quotedYaml.encodeToString(String.serializer(), this)

// Leave simple tokens unquoted for YAML's boolean, number and null resolution. Encode anything
// containing YAML syntax as one string so the value cannot introduce a comment, key or list item.
private fun String.asPlainScalar(): String = when {
    isBlank() && '\n' !in this && '\r' !in this -> "null"
    this != "-" && all { it.isLetterOrDigit() || it in "+-._~" } -> this
    else -> doubleQuoted()
}

private fun String.replace(replacements: List<Replacement>, start: Int = 0, endExclusive: Int = length): String =
    buildString {
        var end = start
        replacements.forEach { (range, text) ->
            append(this@replace, end, range.first).append(text)
            end = range.last + 1
        }
        append(this@replace, end, endExclusive)
    }

// yamlkt cannot read punctuation such as `:` or `{` in a plain scalar, so it is moved out of ASCII.
// Backslashes and quotes stay, so a quoted scalar still decodes its escapes.
private fun String.hidePunctuation(): String =
    map {
        when {
            it.code < ASCII && !it.isLetterOrDigit() && it !in " _\\'\"" -> it + HIDDEN
            else -> it
        }
    }.joinToString("")

private fun String.showPunctuation(): String =
    map {
        when (it.code) {
            in HIDDEN until HIDDEN + ASCII -> it - HIDDEN
            else -> it
        }
    }.joinToString("")

private fun YamlElement.forEachValue(action: (String) -> Unit) {
    when (this) {
        is YamlMap -> content.values.forEach { it.forEachValue(action) }
        is YamlList -> content.forEach { it.forEachValue(action) }
        is YamlLiteral -> action(content)
        YamlNull -> Unit
    }
}

/**
 * Whether [actual] has the same keys, nesting and scalars as this marker document once each
 * marker in a key is restored to its match and each marker in a value is replaced by its value.
 */
private fun YamlElement.matches(actual: YamlElement, matches: List<MatchResult>, values: Map<Int, String>): Boolean =
    when (this) {
        is YamlMap -> content.mapKeys { (key) -> key.restoreKey(matches) }.let { restored ->
            actual is YamlMap && restored.keys == actual.content.keys &&
                restored.all { (key, value) -> value.matches(actual.content.getValue(key), matches, values) }
        }
        is YamlList ->
            actual is YamlList && content.size == actual.content.size &&
                content.zip(actual.content).all { (value, actualValue) -> value.matches(actualValue, matches, values) }
        is YamlLiteral -> content.resolve(values).matches(actual)
        YamlNull -> actual == YamlNull
    }

// Mapping keys are not substituted, so each marker in a key is restored to the match it replaced.
private fun YamlElement.restoreKey(matches: List<MatchResult>): YamlElement = when (this) {
    is YamlLiteral -> YamlLiteral(
        content.replace(MARKER) {
            when (matches[it.groupValues[1].toInt()].value) {
                "$$" -> "$$"
                else -> "\${${it.groupValues[2].showPunctuation()}}"
            }
        }
    )
    else -> this
}

private fun String.matches(actual: YamlElement): Boolean = when (actual) {
    is YamlLiteral -> folded() == actual.content.folded()
    YamlNull -> folded() in NULL_VALUES
    else -> false
}

// YAML folds line breaks in a flow scalar and trims it, which cannot change the structure.
private fun String.folded(): String = replace(WHITESPACE, " ").trim()
