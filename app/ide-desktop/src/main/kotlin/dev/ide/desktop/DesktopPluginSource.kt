package dev.ide.desktop

import dev.ide.core.plugins.PluginManifestToml
import dev.ide.plugin.PluginManifest
import dev.ide.plugin.external.DiscoveredPlugin
import dev.ide.plugin.external.PluginCandidate
import dev.ide.plugin.external.PluginOrigin
import dev.ide.plugin.external.PluginSource
import dev.ide.plugin.external.RejectedPlugin
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile

/**
 * Desktop plugin discovery: every `.apk` (and plain `.jar`) dropped in the plugins folder
 * (`~/.codeassist/plugins` by default, `-Dcodeassist.plugins.dir` to override) is a candidate.
 *
 * An APK is a zip, so its packaged manifest (`res/raw/codeassist_plugin.toml`, the same file the
 * Android host reads through the package manager) is read straight out of the archive with no code
 * loaded. The code itself is the honest limit: an APK's classes are dex, which a desktop JVM cannot
 * load, so a plugin loads here when the APK also carries its JVM bytecode as an embedded jar
 * (`classes.jar` or `assets/classes.jar`, as a dual-target plugin build produces), or when the file
 * in the folder is a plain jar carrying the manifest at `codeassist_plugin.toml`. A dex-only APK is
 * reported as a [RejectedPlugin] with that reason rather than silently skipped, so the Plugins
 * screen shows the IDE saw it and why it cannot run it.
 */
class DesktopPluginSource(
    private val dir: Path,
    private val parent: ClassLoader? = DesktopPluginSource::class.java.classLoader,
) : PluginSource {

    override val id: String get() = SOURCE_ID

    override fun discover(): List<PluginCandidate> {
        if (!Files.isDirectory(dir)) return emptyList()
        val files = runCatching {
            Files.list(dir).use { s ->
                s.filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().lowercase().let { n -> n.endsWith(".apk") || n.endsWith(".jar") } }
                    .sorted().toList()
            }
        }.getOrDefault(emptyList())
        return files.map { read(it) }
    }

    private fun read(file: Path): PluginCandidate {
        val label = file.fileName.toString()
        val origin = PluginOrigin(SOURCE_ID, label)
        return try {
            ZipFile(file.toFile()).use { zip ->
                val manifestEntry = zip.entries().asSequence().firstOrNull { e ->
                    e.name == MANIFEST_ENTRY || e.name.endsWith("/$MANIFEST_NAME") || e.name == MANIFEST_NAME
                } ?: return RejectedPlugin(origin, "no $MANIFEST_NAME packaged in the archive", label)
                val manifest = PluginManifestToml.parse(
                    zip.getInputStream(manifestEntry).use { it.readBytes().toString(Charsets.UTF_8) },
                )
                val jars = zip.entries().asSequence()
                    .filter { it.name == "classes.jar" || it.name == "assets/classes.jar" }
                    .map { it.name }.toList()
                val isJar = label.lowercase().endsWith(".jar")
                when {
                    isJar -> FolderPlugin(manifest, origin, file, emptyList(), parent)
                    jars.isNotEmpty() -> FolderPlugin(manifest, origin, file, jars, parent)
                    else -> RejectedPlugin(
                        origin,
                        "dex-only APK: desktop cannot load Android dex bytecode; " +
                            "ship the plugin with an embedded classes.jar to run it here",
                        manifest.name,
                    )
                }
            }
        } catch (t: Throwable) {
            RejectedPlugin(origin, t.message ?: t::class.java.name, label)
        }
    }

    private class FolderPlugin(
        override val manifest: PluginManifest,
        override val origin: PluginOrigin,
        private val file: Path,
        private val embeddedJars: List<String>,
        private val parent: ClassLoader?,
    ) : DiscoveredPlugin {
        override fun classLoader(): ClassLoader {
            val urls = if (embeddedJars.isEmpty()) {
                listOf(file.toUri().toURL())
            } else {
                // Extract the embedded jar(s) beside the plugin, content-named so an updated APK
                // never serves a stale extraction.
                val cache = file.resolveSibling(".extracted")
                Files.createDirectories(cache)
                ZipFile(file.toFile()).use { zip ->
                    embeddedJars.map { name ->
                        val bytes = zip.getInputStream(zip.getEntry(name)).use { it.readBytes() }
                        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
                            .joinToString("") { "%02x".format(it) }.take(16)
                        val out = cache.resolve("${file.fileName}-$digest.jar")
                        if (!Files.isRegularFile(out)) Files.write(out, bytes)
                        out.toUri().toURL()
                    }
                }
            }
            // Parent is the host's loader: SPI/stdlib/Compose bind to the IDE's copies, as on Android.
            return URLClassLoader(urls.toTypedArray(), parent)
        }
    }

    companion object {
        const val SOURCE_ID = "desktop-folder"
        const val MANIFEST_NAME = "codeassist_plugin.toml"
        const val MANIFEST_ENTRY = "res/raw/codeassist_plugin.toml"

        /** The plugins folder: `-Dcodeassist.plugins.dir`, else beside the projects root. */
        fun defaultDir(projectsRoot: Path): Path =
            System.getProperty("codeassist.plugins.dir")?.let { Path.of(it) }
                ?: (projectsRoot.parent ?: projectsRoot).resolve("plugins")
    }
}
