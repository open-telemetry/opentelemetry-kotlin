package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.view.AttributesProcessor
import io.opentelemetry.kotlin.metrics.view.InstrumentSelector
import io.opentelemetry.kotlin.metrics.view.View

internal class ViewConfigImpl : ViewConfigDsl {
    private val selector = Selector()
    private val stream = Stream()

    override fun selector(action: InstrumentSelectorConfigDsl.() -> Unit) {
        selector.action()
    }

    override fun stream(action: ViewStreamConfigDsl.() -> Unit) {
        stream.action()
    }

    /** Snapshot the completed DSL block without retaining its mutable receivers. */
    fun toView() = View(
        selector = InstrumentSelector(
            name = selector.name,
            kind = selector.kind,
            unit = selector.unit,
            meterName = selector.meterName,
            meterVersion = selector.meterVersion,
            meterSchemaUrl = selector.meterSchemaUrl,
        ),
        name = stream.name,
        description = stream.description,
        aggregation = stream.aggregation?.let { Aggregation.Configured(it) },
        attributesProcessor = stream.attributeKeys?.let { AttributesProcessor.AllowList(it) },
        cardinalityLimit = stream.cardinalityLimit,
    )

    private class Selector : InstrumentSelectorConfigDsl {
        override var kind: InstrumentKind? = null
        override var meterName: String? = null
        override var meterSchemaUrl: String? = null
        override var meterVersion: String? = null
        override var name: String? = null
        override var unit: String? = null
    }

    private class Stream : ViewStreamConfigDsl {
        override var aggregation: ViewAggregation? = null
        override var attributeKeys: Set<String>? = null
            set(value) {
                field = value?.toSet()
            }
        override var cardinalityLimit: Int? = null
        override var description: String? = null
        override var name: String? = null
    }
}
