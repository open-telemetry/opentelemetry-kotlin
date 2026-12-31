package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ExperimentalApi
import okio.BufferedSource
import okio.FileSystem
import okio.Path
import okio.buffer

@OptIn(ExperimentalApi::class)
internal class TelemetryFileSystemImpl(
    private val fileSystem: FileSystem,
    private val directory: Path,
) : TelemetryFileSystem {

    init {
        fileSystem.createDirectories(directory)
        deleteInterruptedWrites()
    }

    override fun write(filename: String, source: BufferedSource): Boolean {
        // write under a temporary name so that a partial file is never read as telemetry
        val tmpName = filename + TMP_SUFFIX
        val tmpPath = directory / tmpName
        return try {
            fileSystem.write(tmpPath) {
                writeAll(gzipCompress(source))
            }
            fileSystem.atomicMove(tmpPath, directory / filename)
            true
        } catch (e: Exception) {
            delete(tmpName)
            false
        }
    }

    override fun list(): List<String> {
        return try {
            fileSystem.list(directory).map { it.name }
        } catch (e: Exception) {
            emptyList()
        }
    }

    override fun delete(filename: String) {
        val path = directory / filename
        try {
            fileSystem.delete(path)
        } catch (e: Exception) {
            // assume the file was already deleted
        }
    }

    override fun read(filename: String): BufferedSource? {
        val path = directory / filename
        return try {
            if (fileSystem.exists(path)) {
                val source = fileSystem.source(path).buffer()
                if (isGzipped(source)) {
                    gzipDecompress(source)
                } else {
                    source
                }
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun deleteInterruptedWrites() {
        // the directory is supplied by the host app, so only delete files that we named
        list()
            .filter { it.endsWith(TMP_SUFFIX) }
            .filter { isSdkFilename(it.removeSuffix(TMP_SUFFIX)) }
            .forEach(::delete)
    }

    private fun isSdkFilename(filename: String): Boolean {
        val record = PersistedTelemetryRecord.fromFilename(filename) ?: return false
        return record.filename == filename && record.uid.matches(SDK_UID)
    }

    private fun isGzipped(source: BufferedSource): Boolean {
        return source.request(2) &&
            source.buffer[0] == GZIP_MAGIC_1 &&
            source.buffer[1] == GZIP_MAGIC_2
    }

    private companion object {
        const val TMP_SUFFIX = ".tmp"

        // matches the uid that TelemetryRepositoryImpl generates
        val SDK_UID = Regex("[a-z0-9]{16}")
        const val GZIP_MAGIC_1: Byte = 0x1f
        const val GZIP_MAGIC_2: Byte = 0x8b.toByte()
    }
}
