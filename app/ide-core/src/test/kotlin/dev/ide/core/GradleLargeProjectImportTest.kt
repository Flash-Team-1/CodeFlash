package dev.ide.core

import dev.ide.core.gradle.GradleImport
import dev.ide.testkit.withTempDir
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The shape of a large legacy multi-module Android project (the Flash X class of build): Groovy scripts,
 * an included build providing a forked library, a `projectDir` remap, identity values in
 * `gradle.properties`, per-variant manifests under `sourceSets`, `abiFilters` + `externalNativeBuild`,
 * and an imperative buildSrc plugin. The fixture is synthetic; it pins the importer's reading of each
 * construct, not any real project's build.
 */
class GradleLargeProjectImportTest {

    @Test
    fun importsLargeLegacyShape() {
        withTempDir("gradle-large") { dir ->
            fun w(rel: String, text: String) {
                val f = dir.resolve(rel); Files.createDirectories(f.parent); f.writeText(text.trimIndent())
            }
            w("settings.gradle", """
                pluginManagement {
                    includeBuild('modules/media/build-logic-settings')
                }
                include ':app'
                include ':lib'
                include ':modules:latex'
                project(':modules:latex').projectDir = file('modules/latex/latex')
                includeBuild('modules/media')
                includeBuild('modules/missing-fork')
            """)
            w("build.gradle", "// top-level")
            w("gradle.properties", """
                APP_PACKAGE=org.example.messenger
                APP_VERSION_CODE=7445
                APP_VERSION_NAME=13.4.31
            """)
            // Included build: a forked media library, built from source.
            w("modules/media/settings.gradle", "include ':media3-exoplayer'\ninclude ':media3-common'")
            w("modules/media/build.gradle", "// media root")
            w("modules/media/media3-common/build.gradle", """
                apply plugin: 'com.android.library'
                android { namespace 'androidx.media3.common'; compileSdk 36 }
            """)
            w("modules/media/media3-exoplayer/build.gradle", """
                apply plugin: 'com.android.library'
                android { namespace 'androidx.media3.exoplayer'; compileSdk 36 }
                dependencies { api project(':media3-common') }
            """)
            // Imperative buildSrc plugin, registered the legacy way.
            w("buildSrc/build.gradle.kts", "plugins { `kotlin-dsl` }")
            w("buildSrc/src/main/resources/META-INF/gradle-plugins/org.example.build-plugin.properties",
                "implementation-class=org.example.BuildPlugin")
            w("lib/build.gradle", """
                apply plugin: 'com.android.library'
                apply plugin: 'org.example.build-plugin'
                android {
                    compileSdk 36
                    ndkVersion "27.2.12479018"
                    externalNativeBuild { cmake { path 'jni/CMakeLists.txt' } }
                    defaultConfig {
                        minSdk 23
                        ndk { abiFilters "armeabi-v7a", "arm64-v8a" }
                    }
                }
                dependencies {
                    def media3Version = '1.11.1'
                    api "androidx.media3:media3-exoplayer:$media3Version"
                    api project(':modules:latex')
                }
            """)
            w("modules/latex/latex/build.gradle", """
                apply plugin: 'com.android.library'
                android { namespace 'org.example.latex'; compileSdk 36 }
            """)
            w("app/build.gradle", """
                apply plugin: 'com.android.application'
                android {
                    compileSdk 36
                    flavorDimensions = ["minApi"]
                    defaultConfig {
                        minSdk 23
                        targetSdk 36
                    }
                    buildTypes {
                        debug { applicationIdSuffix ".beta" }
                        release { }
                    }
                }
                defaultConfig.applicationId = APP_PACKAGE
                android.defaultConfig.versionCode = APP_VERSION_CODE
                android.defaultConfig.versionName = APP_VERSION_NAME
                sourceSets.debug { manifest.srcFile '../lib/config/debug/AndroidManifest.xml' }
                sourceSets.release { manifest.srcFile '../lib/config/release/AndroidManifest.xml' }
                dependencies { implementation project(':lib') }
            """)
            Files.createDirectories(dir.resolve("app/src/main/java"))
            Files.createDirectories(dir.resolve("lib/src/main/java"))

            val spec = assertNotNull(GradleImport.parse(dir))
            val byName = spec.modules.associateBy { it.name }
            // Own modules + remapped module + included-build modules.
            assertTrue(byName.keys.containsAll(
                listOf("app", "lib", "latex", "media3-exoplayer", "media3-common")), byName.keys.toString())
            assertEquals("modules/latex/latex", byName.getValue("latex").dirRel)
            assertEquals("modules/media/media3-exoplayer", byName.getValue("media3-exoplayer").dirRel)
            // Dependency substitution: the media3 coordinate became the included module.
            val lib = byName.getValue("lib")
            assertTrue(lib.mavenDeps.none { "media3-exoplayer" in it.coordinate })
            assertTrue(lib.moduleDeps.any { it.name == "media3-exoplayer" })
            assertTrue(byName.getValue("media3-exoplayer").moduleDeps.any { it.name == "media3-common" })
            // Native declarations are read, with an honest note instead of silence.
            assertEquals(setOf("armeabi-v7a", "arm64-v8a"), lib.abiFilters)
            assertEquals("27.2.12479018", lib.ndkVersion)
            assertEquals("jni/CMakeLists.txt", lib.nativeBuildPath)
            // Identity from gradle.properties variables.
            val app = byName.getValue("app")
            assertEquals("org.example.messenger", app.applicationId)
            assertEquals(7445, app.versionCode)
            assertEquals("13.4.31", app.versionName)
            // Per-variant manifests: release wins for the single facet manifest, and the split is noted.
            assertEquals("../lib/config/release/AndroidManifest.xml", app.manifest)
            assertEquals(2, app.sourceSetManifests.size)
            val notes = spec.report.notes.joinToString("\n")
            assertTrue("missing-fork" in notes, notes)
            assertTrue("externalNativeBuild" in notes, notes)
            assertTrue("org.example.build-plugin" in notes, notes)
            assertTrue("different manifests" in notes, notes)
        }
    }
}
