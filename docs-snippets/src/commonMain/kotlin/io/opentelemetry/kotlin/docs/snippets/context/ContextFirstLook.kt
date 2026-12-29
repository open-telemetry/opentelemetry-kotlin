package io.opentelemetry.kotlin.docs.snippets.context

import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.ContextKey

// region context-first-look
// A key names a value and fixes its type. Create it once and reuse it.
private val REQUEST_ID: ContextKey<String> = ContextKey.create("request.id")

fun contextFirstLook() {
    val root = Context.root() // the empty context
    val withId = root.set(REQUEST_ID, "req-42") // a new context. root is untouched.

    println(root.get(REQUEST_ID)) // null
    println(withId.get(REQUEST_ID)) // req-42
}
// end-region
