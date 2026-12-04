package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.ExperimentalApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(ExperimentalApi::class)
internal class ContextKeyTest {

    @Test
    fun `same named keys are distinct`() {
        assertNotEquals(ContextKey.create<String>("key"), ContextKey.create<String>("key"))
    }

    @Test
    fun `key is equal to itself`() {
        val key = ContextKey.create<String>("key")
        assertEquals(key, key)
    }

    @Test
    fun `name is used for debugging`() {
        assertEquals("my_key", ContextKey.create<String>("my_key").toString())
    }
}
