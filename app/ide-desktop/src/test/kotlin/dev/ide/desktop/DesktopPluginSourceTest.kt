package dev.ide.desktop

import dev.ide.plugin.external.DiscoveredPlugin
import dev.ide.plugin.external.RejectedPlugin
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Desktop plugins-folder discovery: APK with embedded jar loads, dex-only APK is reported, junk is reported. */
class DesktopPluginSourceTest {

    private val manifest = """
        [plugin]
        id = "com.example.hello"
        name = "Hello"
        version = "1.0.0"
        entryPoints = ["com.example.HelloPlugin"]
    """.trimIndent()

    private fun archive(dir: Path, name: String, entries: Map<String, ByteArray>): Path {
        val file = dir.resolve(name)
        ZipOutputStream(Files.newOutputStream(file)).use { zip ->
            entries.forEach { (entry, bytes) ->
                zip.putNextEntry(ZipEntry(entry)); zip.write(bytes); zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun discoversApkWithEmbeddedJarAndReportsDexOnly() {
        val dir = Files.createTempDirectory("plugins")
        archive(dir, "hello.apk", mapOf(
            "res/raw/codeassist_plugin.toml" to manifest.toByteArray(),
            "classes.jar" to byteArrayOf(0x50, 0x4b, 3, 4),
            "classes.dex" to byteArrayOf(1, 2, 3),
        ))
        archive(dir, "dexonly.apk", mapOf(
            "res/raw/codeassist_plugin.toml" to manifest.replace("hello", "dexonly").toByteArray(),
            "classes.dex" to byteArrayOf(1, 2, 3),
        ))
        archive(dir, "junk.apk", mapOf("classes.dex" to byteArrayOf(1)))
        Files.writeString(dir.resolve("notes.txt"), "ignored")

        val found = DesktopPluginSource(dir).discover()
        assertEquals(3, found.size)
        val loaded = found.filterIsInstance<DiscoveredPlugin>()
        assertEquals(listOf("com.example.hello"), loaded.map { it.manifest.id })
        assertTrue(loaded.single().classLoader() is java.net.URLClassLoader)
        val rejected = found.filterIsInstance<RejectedPlugin>()
        assertEquals(2, rejected.size)
        assertTrue(rejected.any { "dex-only" in it.reason }, rejected.toString())
    }

    @Test
    fun missingFolderIsEmpty() {
        assertTrue(DesktopPluginSource(Path.of("/nonexistent-codeflash-plugins")).discover().isEmpty())
    }
}
