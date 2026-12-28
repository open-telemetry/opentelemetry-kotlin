package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.getFileSystem
import io.opentelemetry.kotlin.init.ConfigDsl
import okio.BufferedSink
import okio.Path.Companion.toPath
import okio.buffer

@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface OtlpFileExporterConfigDsl {

    /**
     * Receives exported telemetry, one OTLP JSON line per call (without a trailing newline).
     * Defaults to writing each line to stdout followed by a newline.
     * Ignored when [filePath] is set.
     */
    public var sink: (String) -> Unit

    /**
     * Optional path of a file to append exported telemetry to. Each line is written
     * separately and ends in a newline. When set, it takes precedence over [sink].
     * File output is not supported on JavaScript.
     */
    public var filePath: String?
}

internal class OtlpFileExporterConfig : OtlpFileExporterConfigDsl {
    override var sink: (String) -> Unit = { line -> print("$line\n") }
    override var filePath: String? = null
}

internal fun createOtlpFileExporter(
    block: (OtlpFileExporterConfigDsl.() -> Unit)?,
): OtlpFileExporter {
    val config = OtlpFileExporterConfig()
    block?.invoke(config)
    val filePath = config.filePath ?: return OtlpFileExporter(sink = config.sink)
    return createFileOutputExporter(filePath)
}

/**
 * Writes to [filePath] through a buffered sink that stays open across batches, so a batch of
 * records only opens the file once. The sink is opened on the first write and closed on shutdown.
 */
private fun createFileOutputExporter(filePath: String): OtlpFileExporter {
    val target = filePath.toPath()
    var output: BufferedSink? = null

    fun openOutput(): BufferedSink =
        output ?: getFileSystem().appendingSink(target).buffer().also { output = it }

    return OtlpFileExporter(
        sink = { line ->
            val sink = openOutput()
            sink.writeUtf8(line)
            sink.writeUtf8("\n")
        },
        flushSink = { output?.flush() },
        closeSink = {
            output?.close()
            output = null
        },
    )
}
