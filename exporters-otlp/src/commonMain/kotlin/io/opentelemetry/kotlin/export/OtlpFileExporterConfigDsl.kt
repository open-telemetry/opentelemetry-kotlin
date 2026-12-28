package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.getFileSystem
import io.opentelemetry.kotlin.init.ConfigDsl
import okio.Path.Companion.toPath
import okio.buffer
import okio.use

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
    val sink = config.filePath?.let(::fileSink) ?: config.sink
    return OtlpFileExporter(sink = sink)
}

private fun fileSink(filePath: String): (String) -> Unit {
    val target = filePath.toPath()
    return { line ->
        getFileSystem().appendingSink(target).buffer().use { output ->
            output.writeUtf8(line)
            output.writeUtf8("\n")
        }
    }
}
