package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaContextKey
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.toOtelJavaContext
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class LongGaugeAdapterTest {

    @Test
    fun javaGaugeAdapterRecordsAttributes() {
        val fake = RecordingLongGauge("queue.depth")
        val adapter = OtelJavaLongGaugeAdapter(fake)

        adapter.set(9, OtelJavaAttributes.builder().put("queue", "secondary").build())

        assertEquals(
            listOf(9L to mapOf<String, Any>("queue" to "secondary")),
            fake.records,
        )
    }

    @Test
    fun javaGaugeAdapterDelegatesValueAndContext() {
        val fake = RecordingLongGauge("queue.depth")
        val adapter = OtelJavaLongGaugeAdapter(fake)

        adapter.set(3)
        adapter.set(4, OtelJavaAttributes.empty())
        adapter.set(5, OtelJavaAttributes.empty(), io.opentelemetry.kotlin.aliases.OtelJavaContext.root())

        assertTrue(adapter.isEnabled)
        assertEquals(listOf(3L to emptyMap(), 4L to emptyMap(), 5L to emptyMap()), fake.records)
    }

    @Test
    fun kotlinGaugeAdapterBuildsAndForwardsMetadata() {
        val meter = FakeMeter("test")
        val builder = OtelJavaLongGaugeBuilderAdapter(meter, "queue.depth")

        assertSame(builder, builder.setUnit("{item}"))
        assertSame(builder, builder.setDescription("Current queue depth"))
        val gauge = builder.build()

        assertTrue(gauge.isEnabled)
        assertEquals("{item}", meter.longGauges.single().unit)
        assertEquals("Current queue depth", meter.longGauges.single().description)
    }

    @Test
    fun kotlinGaugeAdapterReportsUserAndSdkErrors() {
        val errors = FakeSdkErrorHandler()
        val throwing = ThrowingJavaLongGauge()
        val adapter = LongGaugeAdapter(throwing, "queue.depth", null, null, errors)

        adapter.record(1) { error("user") }
        adapter.record(1)
        assertFalse(adapter.enabled())

        assertEquals(
            listOf("LongGauge.record failed"),
            errors.userCodeErrors.map { it.message },
        )
        assertEquals(
            listOf("LongGauge.record failed", "LongGauge.enabled failed"),
            errors.sdkCodeErrors.map { it.message },
        )
    }

    @Test
    fun javaGaugeAdapterForwardsContext() {
        val fake = RecordingLongGauge("queue.depth")
        val adapter = OtelJavaLongGaugeAdapter(fake)
        val javaContext = OtelJavaContext.root().with(OtelJavaContextKey.named<String>("test"), "value")

        adapter.set(5L, OtelJavaAttributes.empty())
        adapter.set(7L, OtelJavaAttributes.builder().put("queue", "primary").build(), javaContext)

        assertNull(fake.contexts[0])
        assertSame(javaContext, fake.contexts[1]?.toOtelJavaContext())
        assertEquals(
            listOf(5L to emptyMap(), 7L to mapOf<String, Any>("queue" to "primary")),
            fake.records,
        )
    }

    @Test
    fun kotlinGaugeAdapterForwardsContext() {
        val java = RecordingJavaLongGauge()
        val adapter = LongGaugeAdapter(java, "queue.depth", null, null, FakeSdkErrorHandler())

        adapter.record(5L)
        adapter.record(5L) { setStringAttribute("queue", "primary") }
        adapter.record(7L, Context.root())
        adapter.record(7L, Context.root()) { setStringAttribute("queue", "primary") }

        assertEquals(listOf(false, false, true, true), java.contexts.map { it != null })
        assertEquals(
            listOf(
                5L to emptyMap(),
                5L to mapOf<String, Any>("queue" to "primary"),
                7L to emptyMap(),
                7L to mapOf<String, Any>("queue" to "primary"),
            ),
            java.calls,
        )
    }

    private class RecordingLongGauge(
        override val name: String,
    ) : LongGauge {
        val records = mutableListOf<Pair<Long, Map<String, Any>>>()
        val contexts = mutableListOf<Context?>()

        override val unit: String? = null
        override val description: String? = null

        override fun enabled(): Boolean = true

        override fun record(value: Long, context: Context?, attributes: (AttributesMutator.() -> Unit)?) {
            val container = CompatAttributesModel().apply { attributes?.invoke(this) }
            records += value to container.attributes
            contexts += context
        }
    }

    private class RecordingJavaLongGauge : io.opentelemetry.kotlin.aliases.OtelJavaLongGauge {
        val calls = mutableListOf<Pair<Long, Map<String, Any>>>()
        val contexts = mutableListOf<OtelJavaContext?>()

        override fun isEnabled(): Boolean = true

        override fun set(value: Long) {
            calls += value to emptyMap()
            contexts += null
        }

        override fun set(value: Long, attributes: OtelJavaAttributes) {
            calls += value to attributes.asMap().mapKeys { it.key.key }
            contexts += null
        }

        override fun set(value: Long, attributes: OtelJavaAttributes, context: OtelJavaContext) {
            calls += value to attributes.asMap().mapKeys { it.key.key }
            contexts += context
        }
    }

    private class ThrowingJavaLongGauge : io.opentelemetry.kotlin.aliases.OtelJavaLongGauge {
        override fun isEnabled(): Boolean = error("sdk")
        override fun set(value: Long): Unit = error("sdk")
        override fun set(value: Long, attributes: OtelJavaAttributes): Unit = error("sdk")
        override fun set(
            value: Long,
            attributes: OtelJavaAttributes,
            context: io.opentelemetry.kotlin.aliases.OtelJavaContext,
        ): Unit = error("sdk")
    }
}
