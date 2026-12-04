package io.opentelemetry.kotlin.attributes

import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.ThreadSafe

/**
 * Implementations of this interface returns a read-only snapshot of the 'attributes' as described in the OTel specification.
 *
 * https://opentelemetry.io/docs/specs/otel/common/#attribute
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ThreadSafe
public interface AttributeContainer {

    /**
     * Returns a snapshot of the attributes as a map.
     */
    @ThreadSafe
    public val attributes: Map<String, Any>
}
