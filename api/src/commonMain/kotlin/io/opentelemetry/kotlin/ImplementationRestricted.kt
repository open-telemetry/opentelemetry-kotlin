package io.opentelemetry.kotlin

/**
 * Marks DSL receiver interfaces that opentelemetry-kotlin implements but that are not intended to be implemented
 * elsewhere.
 *
 * Calling members on these interfaces is fully supported. Implementing them requires opting in, because new members
 * may be added to them in any release, which would break third-party implementations.
 */
@RequiresOptIn(
    message = "This interface is not intended to be implemented outside opentelemetry-kotlin.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS)
public annotation class ImplementationRestricted
