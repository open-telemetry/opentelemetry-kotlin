package io.opentelemetry.kotlin.behavior

import io.opentelemetry.kotlin.propagation.createNoopPropagator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

internal class PropagatorBehaviorTest {

    @Test
    fun higherCompositeReplacesLowerAsAWholeNode() {
        val lower = PropagatorBehavior.Composite(listOf(PropagatorType.TRACE_CONTEXT, PropagatorType.BAGGAGE))
        val higher = PropagatorBehavior.Composite(listOf(PropagatorType.B3))
        assertEquals(higher, lower.mergeWith(higher))
    }

    @Test
    fun emptyHigherCompositeDisablesLowerPropagators() {
        val lower = PropagatorBehavior.Composite(listOf(PropagatorType.TRACE_CONTEXT))
        val higher = PropagatorBehavior.Composite(emptyList())
        assertEquals(higher, lower.mergeWith(higher))
    }

    @Test
    fun higherCustomReplacesLowerComposite() {
        val lower = PropagatorBehavior.Composite(listOf(PropagatorType.TRACE_CONTEXT))
        val higher = PropagatorBehavior.Custom { createNoopPropagator() }
        assertSame(higher, lower.mergeWith(higher))
    }

    @Test
    fun higherCompositeReplacesLowerCustom() {
        val lower = PropagatorBehavior.Custom { createNoopPropagator() }
        val higher = PropagatorBehavior.Composite(listOf(PropagatorType.BAGGAGE))
        assertEquals(higher, lower.mergeWith(higher))
    }
}
