package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.logging.SimpleLogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.schema.model.SimpleLogRecordProcessor
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps a `simple` log record processor onto its behavior, including the exporter it feeds.
 */
@OptIn(ExperimentalApi::class)
fun SimpleLogRecordProcessor.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): SimpleLogRecordProcessorBehavior =
    SimpleLogRecordProcessorBehavior(
        exporter = exporter.toBehavior(sdkErrorHandler)
    )
