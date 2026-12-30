# Large Gradle projects in CodeFlash

CodeFlash does not run Gradle. It reads the build scripts statically
(`GradleImport`, a tolerant non-evaluating reader) and builds with its own
pipeline. For a large legacy multi-module Android project (the Flash X class
of build: Groovy scripts, an included build, imperative buildSrc plugins,
CMake native code, thousands of files), the importer now reads:

- `include` modules, including `project(':x').projectDir = file('…')` remaps.
- Included builds (`includeBuild('…')`, also inside `pluginManagement`):
  their modules join the project and a Maven coordinate naming one of them is
  substituted by the module, as Gradle's dependency substitution does.
  Bounded to two levels. An included build that is missing or empty on disk
  (an unfetched submodule) is named in the sync notes and its coordinates
  fall back to Maven — which may differ from the local fork the build
  expects, so fetch submodules before importing when you can.
- Identity values from `gradle.properties` variables
  (`defaultConfig.applicationId = APP_PACKAGE`, `versionCode APP_VERSION_CODE`).
- `sourceSets.<name> { manifest.srcFile … }` per variant. The model carries
  one manifest (release, then main, then debug); a per-variant split is
  noted in the sync report.
- `ndk { abiFilters … }` (mapped to packaging excludes for the other ABIs),
  `ndkVersion`, and `externalNativeBuild` entry points.
- Imperative buildSrc/build-logic plugins (Kotlin, Groovy, Java, and legacy
  `META-INF/gradle-plugins/*.properties` descriptors) are detected and named
  in the sync notes; their configuration cannot be read statically.

## Honest remaining gaps

- **No Gradle evaluation.** Custom tasks, variant filters, computed values
  and imperative plugin logic (e.g. a buildSrc plugin that rewrites version
  codes or source sets) do not run. What the reader cannot extract is
  collected into the sync notes rather than silently dropped.
- **No CMake/ndk-build.** Native libraries must already exist as prebuilt
  `.so` under `src/main/jniLibs/<abi>/` (they are packaged, ABI-filtered),
  or be built elsewhere. A project whose `.so` comes only from
  `externalNativeBuild` over git submodules will import and compile its
  Java/Kotlin, but the APK will miss the native libraries until they are
  supplied prebuilt. Building the native side on-device would need an
  NDK + CMake toolchain in the app (gigabytes with submodules) — not
  present today.
- **Settings plugins from included builds** (e.g. a media3-style
  `build-logic-settings` plugin that adds modules dynamically) are not
  executed; the included build's own `settings` includes are read instead.
- **Scale.** Thousands of source files index and compile on-device, but a
  low-RAM phone will be slow and may need the build daemon's memory headroom;
  there is no incremental Gradle daemon to lean on. Compile SDK platforms
  are downloaded on demand.
- Signing configs that read keystore passwords from `gradle.properties` are
  not imported; sign with CodeFlash's own signing flow.

Device proof for a full Flash X build inside CodeFlash is still owed: the
importer changes above are covered by a synthetic large-project fixture test
(`GradleLargeProjectImportTest`), not by building Flash X itself on a phone.

## Real Flash X build test (2026-12-30)

Tested with the headless engine (same pipeline as on-device) against the real
Flash X 13.4.31 archive (main + Admin, submodules not fetched):

- Import works: 5 modules (TMessagesProj, TMessagesProj_App,
  TMessagesProj_AppAdmin, jlatexmath, webrtc), assemble/bundle tasks per
  variant, sync notes naming every unread construct.
- Dependency resolution works: 49 declared coordinates in TMessagesProj,
  145 resolved with transitives (Firebase BOM applied).
- The build then fails, honestly, at three places:
  1. `processManifestDebug`: minSdk 23 vs a library declaring 24; the
     `tools:overrideLibrary` lives in the library module manifest and the
     per-variant app manifest is not the one being merged.
  2. `compileModuleResourcesDebug`: aapt2 rejects the raw `strings.xml`
     (non-positional substitutions, a stray backslash). In Gradle the
     imperative buildSrc `TelegramStringsTask` generates the strings that
     actually compile; CodeFlash does not run it.
  3. `jlatexmath:compileJava`: ECJ reports `java.util` accessible from more
     than one module, cascading to thousands of unresolved types.
- Still missing for a full build: Gradle evaluation of buildSrc tasks
  (strings generation, stable ids), CMake/NDK native libraries (no prebuilt
  `.so` in the archive), the media3 included-build submodule, and device
  proof on a low-RAM phone.
