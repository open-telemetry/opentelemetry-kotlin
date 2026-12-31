package io.opentelemetry.kotlin.export

import okio.Buffer
import okio.BufferedSource
import okio.ForwardingFileSystem
import okio.ForwardingSource
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.fakefilesystem.FakeFileSystem
import okio.use
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class TelemetryFileSystemImplTest {

    private lateinit var fakeFileSystem: FakeFileSystem
    private lateinit var impl: TelemetryFileSystem
    private val directory = "/fake-telemetry".toPath()

    @BeforeTest
    fun setup() {
        fakeFileSystem = FakeFileSystem()
        impl = TelemetryFileSystemImpl(fakeFileSystem, directory)
    }

    @AfterTest
    fun tearDown() {
        fakeFileSystem.checkNoOpenFiles()
    }

    @Test
    fun testCreatesDirectoryOnInit() {
        assertTrue(fakeFileSystem.exists(directory))
    }

    @Test
    fun testWriteCreatesFile() {
        val content = "test content"
        val filename = "test.txt"
        val expectedPath = directory / filename

        val source = Buffer().writeUtf8(content)
        assertTrue(impl.write(filename, source))
        assertTrue(fakeFileSystem.exists(expectedPath))
    }

    @Test
    fun testWriteReturnsFalseOnError() {
        fakeFileSystem.delete(directory)

        val source = Buffer().writeUtf8("content")
        assertFalse(impl.write("test.txt", source))
    }

    @Test
    fun testListReturnsEmptyList() {
        val files = impl.list()
        assertTrue(files.isEmpty())
    }

    @Test
    fun testListDirectoryNotPresent() {
        fakeFileSystem.delete(directory)
        val files = impl.list()
        assertTrue(files.isEmpty())
    }

    @Test
    fun testListReturnsFilenames() {
        fakeFileSystem.write(directory / "file1.txt") { writeUtf8("1") }
        fakeFileSystem.write(directory / "file2.txt") { writeUtf8("2") }

        val files = impl.list()
        assertEquals(2, files.size)
        assertTrue(files.contains("file1.txt"))
        assertTrue(files.contains("file2.txt"))
    }

    @Test
    fun testDeleteRemovesFile() {
        val filename = "test.txt"
        fakeFileSystem.write(directory / filename) { writeUtf8("content") }
        assertTrue(fakeFileSystem.exists(directory / filename))

        impl.delete(filename)
        assertFalse(fakeFileSystem.exists(directory / filename))
    }

    @Test
    fun testDeleteIgnoresNonExistentFile() {
        impl.delete("nonexistent.txt")
    }

    @Test
    fun testReadNonExistentFile() {
        val source = impl.read("nonexistent.txt")
        assertNull(source)
    }

    @Test
    fun testWriteReadRoundTrip() {
        val content = "round trip content"
        val filename = "roundtrip.txt"
        val writeBuffer = Buffer().writeUtf8(content)
        assertTrue(impl.write(filename, writeBuffer))

        val observed = checkNotNull(impl.read(filename)).use {
            it.readUtf8()
        }
        assertEquals(content, observed)
    }

    @Test
    fun testOverwriteExistingFile() {
        val filename = "test.txt"

        val oldSource = Buffer().writeUtf8("old content")
        assertTrue(impl.write(filename, oldSource))

        val newContent = "new content"
        val source = Buffer().writeUtf8(newContent)
        assertTrue(impl.write(filename, source))

        val observed = checkNotNull(impl.read(filename)).use {
            it.readUtf8()
        }
        assertEquals(newContent, observed)
    }

    @Test
    fun testFileIsNotListedUntilFullyWritten() {
        var listedDuringWrite: List<String>? = null
        val source = onRead { listedDuringWrite = impl.list().filter { it.endsWith(".gz") } }

        assertTrue(impl.write("test.gz", source))

        assertEquals(emptyList(), listedDuringWrite)
        assertEquals(listOf("test.gz"), impl.list())
    }

    @Test
    fun testFailedWriteLeavesNoFile() {
        val source = onRead { throw IOException("disk full") }

        assertFalse(impl.write("test.gz", source))

        assertEquals(emptyList(), impl.list())
    }

    @Test
    fun testFailedRenameLeavesExistingFileUnchanged() {
        assertTrue(impl.write("test.gz", Buffer().writeUtf8("old content")))
        val failingRename = object : ForwardingFileSystem(fakeFileSystem) {
            override fun atomicMove(source: Path, target: Path): Unit = throw IOException("rename failed")
        }

        val written = TelemetryFileSystemImpl(failingRename, directory)
            .write("test.gz", Buffer().writeUtf8("new content"))

        assertFalse(written)
        assertEquals(listOf("test.gz"), impl.list())
        assertEquals("old content", checkNotNull(impl.read("test.gz")).use { it.readUtf8() })
    }

    @Test
    fun testInterruptedWritesAreRemovedOnInit() {
        fakeFileSystem.write(directory / "SPANS_1_abcdefgh12345678.gz.tmp") { writeUtf8("partial") }
        fakeFileSystem.write(directory / "SPANS_2_complete.gz") { writeUtf8("complete") }
        fakeFileSystem.write(directory / "host-app.tmp") { writeUtf8("not ours") }
        fakeFileSystem.write(directory / "SPANS_3_host-backup.gz.tmp") { writeUtf8("not ours") }
        fakeFileSystem.write(directory / "SPANS_04_abcdefgh12345678.gz.tmp") { writeUtf8("not ours") }

        TelemetryFileSystemImpl(fakeFileSystem, directory)

        assertEquals(
            setOf(
                "SPANS_2_complete.gz",
                "host-app.tmp",
                "SPANS_3_host-backup.gz.tmp",
                "SPANS_04_abcdefgh12345678.gz.tmp",
            ),
            impl.list().toSet(),
        )
    }

    private fun onRead(action: () -> Unit): BufferedSource =
        object : ForwardingSource(Buffer().writeUtf8("content")) {
            override fun read(sink: Buffer, byteCount: Long): Long {
                action()
                return super.read(sink, byteCount)
            }
        }.buffer()
}
