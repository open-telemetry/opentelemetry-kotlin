package io.opentelemetry.kotlin.attributes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class IdentitySetTest {

    @Test
    fun tracksMembershipByReferenceIdentityWithoutCallingEqualsOrHashCode() {
        val set = identitySet<HostileKey>()
        val first = HostileKey()
        val second = HostileKey()

        assertEquals(0, set.size)
        assertTrue(set.add(first))
        assertFalse(set.add(first))
        assertTrue(first in set)
        assertFalse(second in set)

        assertTrue(set.add(second))
        assertEquals(2, set.size)
        assertTrue(second in set)

        assertTrue(set.remove(first))
        assertFalse(set.remove(first))
        assertFalse(first in set)
        assertTrue(second in set)
        assertEquals(1, set.size)

        assertTrue(set.add(first))
        assertTrue(first in set)
        assertEquals(2, set.size)
    }

    @Test
    fun distinguishesStructurallyEqualContainers() {
        val set = identitySet<AnyValue>()
        val first = AnyValue.ListValue(listOf(AnyValue.LongValue(1L)))
        val second = AnyValue.ListValue(listOf(AnyValue.LongValue(1L)))

        assertTrue(set.add(first))
        assertFalse(second in set)
        assertTrue(set.add(second))
        assertEquals(2, set.size)
    }

    @Suppress("ExceptionRaisedInUnexpectedLocation")
    private class HostileKey {
        override fun equals(other: Any?): Boolean = throw AssertionError("equals must not be called")

        override fun hashCode(): Int = throw AssertionError("hashCode must not be called")
    }
}
