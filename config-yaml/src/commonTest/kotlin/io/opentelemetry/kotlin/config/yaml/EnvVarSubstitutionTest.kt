package io.opentelemetry.kotlin.config.yaml

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Cases from the table in
 * https://opentelemetry.io/docs/specs/otel/configuration/data-model/#environment-variable-substitution
 *
 * yamlkt cannot read literal braces in plain scalars, so escaped references in the input are quoted.
 */
internal class EnvVarSubstitutionTest {

    private val envVars = mapOf(
        "STRING_VALUE" to "value",
        "BOOL_VALUE" to "true",
        "INT_VALUE" to "1",
        "FLOAT_VALUE" to "1.1",
        "INVALID_MAP_VALUE" to "value\nkey: value",
        "INVALID_LIST_VALUE" to "value\n  - value",
        "QUOTE_BREAKING_VALUE" to "value\", key: \"value",
        "DO_NOT_REPLACE_ME" to "Never use this value",
        "REPLACE_ME" to "\${DO_NOT_REPLACE_ME}",
        "VALUE_WITH_ESCAPE" to "value\$\$",
        "EMPTY_VALUE" to "",
        "WHITESPACE_VALUE" to " ",
    )
    private val parser = YamlConfigParser(envVars::get)

    @Test
    fun substitutesScalarValues() {
        val cases = listOf(
            "\${STRING_VALUE}" to "value",
            "\${BOOL_VALUE}" to true,
            "\${INT_VALUE}" to 1,
            "\${FLOAT_VALUE}" to 1.1,
            "\"\${STRING_VALUE}\"" to "value",
            "\"\${BOOL_VALUE}\"" to "true",
            "\"\${INT_VALUE}\"" to "1",
            "\"\${FLOAT_VALUE}\"" to "1.1",
            "\${env:STRING_VALUE}" to "value",
            "foo \${STRING_VALUE} \${FLOAT_VALUE}" to "foo value 1.1",
            "a \${STRING_VALUE}\n  b" to "a value b",
            "\${UNDEFINED_KEY}" to null,
            "\"\${UNDEFINED_KEY}\"" to "",
            "\${UNDEFINED_KEY:-fallback}" to "fallback",
            "\${EMPTY_VALUE:-fallback}" to "fallback",
            "\${UNDEFINED_KEY:-Shop: EU}" to "Shop: EU",
            "\${REPLACE_ME}" to "\${DO_NOT_REPLACE_ME}",
            "\"\${REPLACE_ME}\"" to "\${DO_NOT_REPLACE_ME}",
            "\"\${UNDEFINED_KEY:-\${STRING_VALUE}}\"" to "\${STRING_VALUE}",
            "\"\$\${STRING_VALUE}\"" to "\${STRING_VALUE}",
            "\$\$\${STRING_VALUE}" to "\$value",
            "\"\$\$\$\${STRING_VALUE}\"" to "\$\${STRING_VALUE}",
            "\"\$\${STRING_VALUE:-fallback}\"" to "\${STRING_VALUE:-fallback}",
            "\"\$\${STRING_VALUE:-\${STRING_VALUE}}\"" to "\${STRING_VALUE:-value}",
            "\"\${UNDEFINED_KEY:-\$\${UNDEFINED_KEY}}\"" to "\${UNDEFINED_KEY:-\${UNDEFINED_KEY}}",
            "\${VALUE_WITH_ESCAPE}" to "value\$\$",
            "a \$\$ b" to "a \$ b",
            "a \$ b" to "a \$ b",
            "\"\${}\"" to "\${}",
        )

        cases.forEach { (input, expected) ->
            assertEquals(mapOf("key" to expected), parser.parse("key: $input"), "substituting <$input>")
        }
    }

    @Test
    fun substitutesSequenceElements() {
        val yaml = "list:\n  - \${INT_VALUE}\n  - \${STRING_VALUE}"
        assertEquals(mapOf("list" to listOf(1, "value")), parser.parse(yaml))
    }

    @Test
    fun keepsUndefinedFlowMappingValue() {
        val yaml = "map: {key: \${UNDEFINED_KEY}, other: \${STRING_VALUE}}"
        assertEquals(mapOf("map" to mapOf("key" to null, "other" to "value")), parser.parse(yaml))
    }

    @Test
    fun ignoresReferencesInComments() {
        val yaml = "# \${STRING_VALUE:?required}\nkey: \"#\${STRING_VALUE}\" # example: \${1API_KEY}"
        assertEquals(mapOf("key" to "#value"), parser.parse(yaml))
    }

    @Test
    fun keepsReferencesInMappingKeys() {
        val yaml = "map: {\"\${STRING_VALUE}\": \"\${STRING_VALUE}\", \"\$\$\${1API_KEY}\": 1}"
        val expected = mapOf("\${STRING_VALUE}" to "value", "\$\$\${1API_KEY}" to 1)
        assertEquals(mapOf("map" to expected), parser.parse(yaml))
    }

    @Test
    fun undefinedReferenceIsNullOnlyAsWholePlainScalar() {
        assertEquals(mapOf("key" to "a\n\nb\n"), parser.parse("key: |\n  a\n  \${UNDEFINED_KEY}\n  b\n"))
        assertEquals(
            parser.parse("key: \"a\n  \n  b\""),
            parser.parse("key: \"a\n  \${UNDEFINED_KEY}\n  b\""),
        )
    }

    @Test
    fun substitutesAfterHashInScalars() {
        val cases = listOf(
            "'it''s # \${STRING_VALUE}'" to "it's # value",
            "\"a\n  # \${STRING_VALUE}\"" to "a # value",
            "|\n  # \${STRING_VALUE}\n" to "# value\n",
        )

        cases.forEach { (input, expected) ->
            assertEquals(mapOf("key" to expected), parser.parse("key: $input"), "substituting <$input>")
        }
    }

    @Test
    fun decodesQuotedDefaultLikeTheScalar() {
        assertEquals(mapOf("key" to "a\tb"), parser.parse("key: \"\${UNDEFINED_KEY:-a\\tb}\""))
    }

    @Test
    fun keepsWhitespaceValue() {
        assertEquals(mapOf("key" to " "), parser.parse("key: \"\${WHITESPACE_VALUE:-fallback}\""))
        // a plain scalar trims to empty, which YAML reads as null
        assertEquals(mapOf("key" to null), parser.parse("key: \${WHITESPACE_VALUE:-fallback}"))
        assertEquals(mapOf("key" to null), parser.parse("key: \${UNDEFINED_KEY:- }"))
    }

    @Test
    fun preservesSpecialCharactersInScalarValues() {
        val values = listOf(
            "Shop: EU",
            "a #1",
            "\"quoted\"",
            "it's 'quoted'",
            "line one\nline two",
            "\n",
            "value\nkey:value",
            "{nested: true}",
            "[one, two]",
            "C:\\new\\file",
            "first\r\nsecond\t\"quoted\"",
        )

        values.forEach { value ->
            val parser = YamlConfigParser { value }
            val expected = mapOf("key" to value)
            assertEquals(expected, parser.parse("key: \${SERVICE_NAME}"), "substituting <$value>")
            assertEquals(expected, parser.parse("key: '\${SERVICE_NAME}'"))
            assertEquals(expected, parser.parse("key: \"\${SERVICE_NAME}\""))
            assertEquals(mapOf("key" to "prefix-$value-suffix"), parser.parse("key: prefix-\${SERVICE_NAME}-suffix"))
        }
    }

    @Test
    fun preservesEscapedSingleQuotesAroundReference() {
        assertEquals(mapOf("key" to "'value'"), parser.parse("key: '''\${STRING_VALUE}'''"))
    }

    @Test
    fun preservesEscapedBackslashBeforeReference() {
        assertEquals(mapOf("key" to "\\server-value"), parser.parse("key: \"\\\\server-\${STRING_VALUE}\""))
    }

    @Test
    fun escapesEnvironmentValueIndependentlyOfSurroundingEscapes() {
        val value = "\"shop\"\nnew: true"
        val yaml = "key: \"with\\t\${VAR}\\\\end\""
        assertEquals(mapOf("key" to "with\t$value\\end"), YamlConfigParser { value }.parse(yaml))
    }

    @Test
    fun preservesQuotedValueNextToUnicodeEscapes() {
        val parser = YamlConfigParser { "\"shop\"" }
        assertEquals(mapOf("key" to "a\"shop\""), parser.parse("key: \"\\u0061\${VAR}\""))
        assertEquals(mapOf("key" to "\"shop\"a"), parser.parse("key: \"\${VAR}\\u0061\""))
    }

    @Test
    fun foldsDoubleQuotedSourceLinesWithoutFoldingTheValue() {
        val parser = YamlConfigParser { "\"shop\"" }
        assertEquals(mapOf("key" to "a \"shop\""), parser.parse("key: \"a\n  \${VAR}\""))
        assertEquals(mapOf("key" to "\"shop\" b"), parser.parse("key: \"\${VAR}\n  b\""))
    }

    @Test
    fun preservesApostrophesAndNewlinesInMultilineSingleQuotes() {
        val parser = YamlConfigParser { "O'Reilly\nnew: true" }
        val yaml = "key: 'it''s\n  \${VAR}'\nkeep: 1"
        assertEquals(mapOf("key" to "it's O'Reilly\nnew: true", "keep" to 1), parser.parse(yaml))
    }

    @Test
    fun keepsLeadingSpacesAfterQuotedLineBreaks() {
        val parser = YamlConfigParser { "  x" }
        val expected = mapOf("key" to "a   x")
        assertEquals(expected, parser.parse("key: \"a\n  \${VAR}\""))
        assertEquals(expected, parser.parse("key: 'a\n  \${VAR}'"))
        assertEquals(mapOf("key" to "a  x"), parser.parse("key: \"a\\\n  \${VAR}\""))
    }

    @Test
    fun keepsWhitespaceOnlyValuesBetweenFoldedLines() {
        val parser = YamlConfigParser { "  " }
        val expected = mapOf("key" to "a    b")
        assertEquals(expected, parser.parse("key: \"a\n  \${VAR}\n  b\""))
        assertEquals(expected, parser.parse("key: 'a\n  \${VAR}\n  b'"))
    }

    @Test
    fun foldsEmptyReferencesBeforeInsertingSingleQuotedValues() {
        val values = listOf("ok value", "  z", "x  ", "O'Reilly\nkey: true", "\${OTHER}")
        values.forEach { value ->
            val parser = YamlConfigParser(mapOf("VAR" to value)::get)
            assertEquals(mapOf("key" to "a\n$value"), parser.parse("key: 'a\n  \${NONE}\n  \${VAR}'"))
            assertEquals(mapOf("key" to "$value\nz"), parser.parse("key: '\${VAR}\n  \${NONE}\n  z'"))
        }
    }

    @Test
    fun preservesPrivateUseCharactersInQuotedDefaults() {
        assertEquals(mapOf("key" to "\uE002"), parser.parse("key: \"\${VAR:-\\uE002}\""))
        assertEquals(mapOf("key" to "x\uE002y"), parser.parse("key: \"x\${VAR:-\\uE002}y\""))
    }

    @Test
    fun keepsScalarBoundaries() {
        val value = "a #1"
        val parser = YamlConfigParser { value }
        assertEquals(mapOf("key" to value), parser.parse("key: \${VAR} # comment\n"))
        assertEquals(mapOf("key" to value), parser.parse("key: |-\n  \${VAR}\n"))
        assertEquals(mapOf("key" to value), parser.parse("key: >-\n  \${VAR}\n"))
        assertEquals(mapOf("key" to listOf(value, 1)), parser.parse("key: [\${VAR}, 1]"))
        assertEquals(mapOf("key" to "$value/$value"), parser.parse("key: \${VAR}/\${VAR}"))
    }

    @Test
    fun valueCannotInjectStructure() {
        val value = envVars.getValue("INVALID_MAP_VALUE")
        assertEquals(mapOf("key" to value), parser.parse("key: \${INVALID_MAP_VALUE}"))
        assertEquals(mapOf("key" to value), parser.parse("key: \"\${INVALID_MAP_VALUE}\""))
        assertEquals(mapOf("other" to value, "key" to 1), parser.parse("other: \${INVALID_MAP_VALUE}\nkey: 1"))
        assertEquals(
            mapOf("list" to listOf(envVars.getValue("INVALID_LIST_VALUE"))),
            parser.parse("list:\n  - \${INVALID_LIST_VALUE}"),
        )
        assertEquals(
            mapOf("key" to envVars.getValue("QUOTE_BREAKING_VALUE")),
            parser.parse("{key: \"\${QUOTE_BREAKING_VALUE}\"}"),
        )
    }

    @Test
    fun invalidReferenceFails() {
        val references = listOf("\${STRING_VALUE:?error}", "\${1API_KEY}", "\${API_\$KEY}", "\${sys:STRING_VALUE}")

        references.forEach { reference ->
            assertFailsWith<IllegalArgumentException>("parsing <$reference> should fail") {
                parser.parse("key: \"$reference\"")
            }
        }
    }
}
