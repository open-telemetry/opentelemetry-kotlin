package io.opentelemetry.kotlin.semconv

import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor

/**
 * Compares the stability annotations on the generated semantic convention Kotlin sources with the
 * stability recorded in the semantic convention model.
 *
 * Only two kinds of declaration are checked, because those are the ones that cannot inherit the
 * annotation from an enclosing declaration:
 * - enum values of an attribute, e.g. `DbAttributes.DbSystemNameValues.REDIS`
 * - the properties of an event class, which are compared with the definition of the attribute they
 *   come from. A reference that overrides the stability of its attribute is not taken into account.
 *
 * Names are compared without case or separators, so `db.system.name` matches `DbSystemName` and
 * `dbSystemName`. When that makes two model entries indistinguishable (`feature_flag.provider.name`
 * and the deprecated `feature_flag.provider_name`), the code may match either of them.
 */
internal object SemconvAnnotations {

    enum class Expected(val annotation: String?) {
        STABLE(null),
        INCUBATING("IncubatingApi"),
        DEPRECATED("Deprecated"),
    }

    class Model(
        /** Enum values by enum attribute, then by value id. */
        val enumValues: Map<String, Map<String, Set<Expected>>>,
        /** Every attribute. */
        val attributes: Map<String, Set<Expected>>,
    )

    /**
     * Reads the attribute definitions from the model files. The model mixes two file formats: the
     * original one lists attributes as `id` entries under `groups`, and `definition/2` lists them
     * as `key` entries under a top-level `attributes`. Entries that only `ref` an attribute define nothing.
     */
    fun parseModel(yamlFiles: Collection<String>): Model {
        val yaml = Yaml(SafeConstructor(LoaderOptions()))
        val definitions = yamlFiles.flatMap { text ->
            val root = yaml.load<Any?>(text) as? Map<*, *> ?: return@flatMap emptyList()
            val grouped = (root["groups"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
                .filter { it["type"] == "attribute_group" }
                .flatMap { (it["attributes"] as? List<*>).orEmpty() }
            val flat = (root["attributes"] as? List<*>).orEmpty()
            (grouped + flat).filterIsInstance<Map<*, *>>().filter { it["id"] != null || it["key"] != null }
        }
        val attributes = mutableMapOf<String, MutableSet<Expected>>()
        val enums = mutableMapOf<String, MutableMap<String, MutableSet<Expected>>>()
        definitions.forEach { definition ->
            val id = normalise((definition["id"] ?: definition["key"]).toString())
            attributes.getOrPut(id) { mutableSetOf() }.add(expected(definition))
            val type = definition["type"] as? Map<*, *>
            (type?.get("members") as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().forEach { member ->
                enums.getOrPut(id) { mutableMapOf() }
                    .getOrPut(normalise(member["id"].toString())) { mutableSetOf() }
                    .add(expected(member))
            }
        }
        return Model(enums, attributes)
    }

    private fun expected(node: Map<*, *>): Expected = when {
        node["deprecated"] != null -> Expected.DEPRECATED
        node["stability"] == "stable" -> Expected.STABLE
        else -> Expected.INCUBATING
    }

    /**
     * Returns a description of every enum value and event property in [sources] (file name to
     * contents) whose annotations differ from [model]. The list is empty when everything matches.
     */
    fun check(model: Model, sources: Map<String, String>): List<String> {
        val mismatches = mutableListOf<String>()
        sources.toSortedMap().forEach { (file, text) ->
            parse(text).forEach { declaration ->
                val allowed = when (declaration.kind) {
                    Kind.ENUM_VALUE -> model.enumValues[normalise(declaration.owner)]?.get(normalise(declaration.name))
                    Kind.EVENT_PROPERTY -> model.attributes[normalise(declaration.name)]
                }
                val where = "$file: ${declaration.owner}.${declaration.name}"
                val needed = allowed?.map { setOfNotNull(it.annotation) }
                when {
                    needed == null -> mismatches += "$where is not in the semantic convention model"
                    declaration.annotations !in needed -> mismatches +=
                        "$where has ${describe(declaration.annotations)} but the model needs ${needed.joinToString(" or ") { describe(it) }}"
                }
            }
        }
        return mismatches
    }

    private fun describe(annotations: Set<String>) =
        if (annotations.isEmpty()) "no annotation" else annotations.joinToString { "@$it" }

    private enum class Kind { ENUM_VALUE, EVENT_PROPERTY }

    private class Declaration(
        val kind: Kind,
        /** The enum class (without its `Values` suffix) or the event class (without its `Event` suffix). */
        val owner: String,
        val name: String,
        val annotations: Set<String>,
    )

    private fun parse(text: String): List<Declaration> {
        val declarations = mutableListOf<Declaration>()
        var enumName: String? = null
        var eventName: String? = null
        val pending = mutableSetOf<String>()
        text.lineSequence().forEach { line ->
            val annotation = annotationRegex.find(line)?.groupValues?.get(1)
            // a class that is annotated already covers everything inside it, so only the others are read
            enumRegex.find(line)?.let { enumName = it.groupValues[1].takeIf { pending.isEmpty() } }
            eventRegex.find(line)?.let { eventName = it.groupValues[1].takeIf { pending.isEmpty() } }
            enumName?.let { owner ->
                enumValueRegex.find(line)?.let {
                    declarations += Declaration(Kind.ENUM_VALUE, owner, it.groupValues[1], pending.toSet())
                }
                if (line == "    }") enumName = null
            }
            eventName?.let { owner ->
                propertyRegex.find(line)?.let {
                    declarations += Declaration(Kind.EVENT_PROPERTY, owner, it.groupValues[1], pending.toSet())
                }
                if (line.startsWith(") :")) eventName = null
            }
            // annotations only count for the declaration that directly follows them and its comment
            val trimmed = line.trim()
            when {
                annotation != null -> pending.add(annotation)
                trimmed.isEmpty() || trimmed.startsWith("/**") || trimmed.startsWith("*") -> Unit
                else -> pending.clear()
            }
        }
        return declarations
    }

    private fun normalise(name: String) = name.filter { it.isLetterOrDigit() }.lowercase()

    private val annotationRegex = Regex("""^\s*@(Deprecated|IncubatingApi)\b""")
    private val enumRegex = Regex("""^\s+public enum class (\w+)Values\(""")
    private val enumValueRegex = Regex("""^\s+([A-Z0-9_]+)\(.+\),$""")
    private val eventRegex = Regex("""^public class (\w+)Event\($""")
    private val propertyRegex = Regex("""^\s+public val (\w+): """)
}
