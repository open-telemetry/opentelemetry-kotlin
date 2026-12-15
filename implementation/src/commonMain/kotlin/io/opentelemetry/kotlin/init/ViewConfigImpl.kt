package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

internal class ViewConfigImpl : ViewConfigDsl {
    val selector: InstrumentSelectorConfigDsl = Selector()
    val stream: ViewStreamConfigDsl = Stream()

    override fun selector(action: InstrumentSelectorConfigDsl.() -> Unit) {
        selector.action()
    }

    override fun stream(action: ViewStreamConfigDsl.() -> Unit) {
        stream.action()
    }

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
