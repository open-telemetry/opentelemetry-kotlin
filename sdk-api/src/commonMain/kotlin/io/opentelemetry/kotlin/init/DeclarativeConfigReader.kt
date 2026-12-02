package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted

/**
 * Reads declarative configuration files. Pass one to [ConfigFileDsl.configFile].
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
public interface DeclarativeConfigReader
