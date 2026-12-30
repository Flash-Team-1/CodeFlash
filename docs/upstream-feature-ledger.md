# CodeFlash — Upstream Ledger Re-audit (read-only)

Date: 2026-12-30. Scope: upstream `tyron12233/CodeAssist` 3.60.0 vs the local
CodeFlash working tree at `~/workspace/CodeFlash-fix/CodeFlash`, which represents
premium `af4230c` / versionName `3.56.9` (Stable) and `3.56.9-beta` (Beta) but is
dirty against the old local HEAD `cc6fd73` (413 modified tracked files plus
untracked additions at audit time). Nothing in the repo was edited, committed or
pushed for this audit; no upstream code was copied or downloaded. Naruto's
approval to process the repo despite the execution-safety warning is noted in
the tasking and in `PROGRESS.md`; it does not change the findings below.

## Honesty note — reconstructed vs verified

The prior ledger's names are lost. Only its counts survive, in
`~/workspace/CodeFlash-fix/PROGRESS.md` (2026-12-29): "ledger A22 present /
B47 missing-safe / C7 blocked / D5 incompatible", upstream 3.60.0 vs CodeFlash
3.55.0, followed by "All 47 missing-safe upstream features implemented our way
(no upstream code copied; clone blocked by security check, Naruto decision
pending)".

This report therefore **reconstructs** a named 22/47/7/5 = 81-item ledger that
fits those counts, from:

- Upstream README feature list and the 3.56.0–3.60.0 release notes (via the
  What's New index of the vendor's GitHub releases; original notes are the
  authoritative source: https://github.com/tyron12233/CodeAssist/releases/tag/v3.60.0
  and the equivalent v3.56.0–v3.59.0 tags). Release-note bullets were grouped
  (e.g. the whole RTL bundle is one item; Preview Match is one item), which is
  how ~93 raw bullets become 47 implemented items. The original grouping is
  **not** recovered and may have differed.
- Local evidence: `README.md`, `docs/`, `PROGRESS.md`, and the code structure /
  symbol search of the working tree.

Evidence tags per item:

- **[verified-in-tree]** — a named file/symbol/setting/migration was found.
- **[partial]** — related code found, but the exact upstream behaviour was not
  confirmed from the tree alone.
- **[reconstructed]** — name/grouping inferred from release notes + PROGRESS
  claim of implementation; not independently confirmed in the tree.
- **[not-found]** — searched and not found under the expected names; may exist
  under other names, or may be a genuine gap. Device proof is still owed for
  every implemented item: a green build is not a working app.

Only five original B-numbers are recoverable from code comments and are
**verified**: B1 Preview Match (`supabase/migrations/023_preview_match.sql`),
B11 multiple carets/column selection, B28 debugger, B41 agent
Git/GitHub/debugger/helpers, B44 plugins debugging their own Run entries.
All other numbering below is this audit's, not the original ledger's.

---

## A — Present already in CodeFlash 3.55.0 base (22)

Core upstream surface that CodeFlash already had before the 3.56–3.60 batches,
per local `README.md`/`docs/` and tree structure. [verified-in-tree as a group]

1. Kotlin/Java completion with auto-import, working on half-written code.
2. Errors/warnings as you type with quick fixes.
3. Go to definition / implementation / type, symbol search, library sources.
4. Reformat Code, Optimize Imports, code folding, word wrap.
5. Android XML completion/validation (layouts, manifest, values, drawables).
6. Compose `@Preview` live beside code, updating while editing.
7. XML layout preview including custom views, without a build.
8. On-device toolchain: aapt2, kotlinc, ecj, D8/R8, apksigner; incremental builds.
9. Debug APK plus signed release APK/AAB with the user's own key; install/launch + Logcat.
10. Multi-module projects, build variants, ViewBinding, AIDL, KSP (Room/Hilt), `google-services.json`.
11. Dependencies from Maven Central, Google Maven, local JAR/AAR.
12. Gradle project import and export (Gradle itself is not run — stated limitation both sides).
13. Git clone/commit/branch/merge/stash/push on device.
14. GitHub sign-in: private clone and pull requests.
15. AI coding agent with user's own key (Anthropic/Gemini/OpenAI/OpenRouter), diff/undo, attachments, `@` file mentions, saved sessions.
16. Plugin system: languages, build steps, tool windows, project templates; C/C++ (NDK) as separate plugin.
17. Block editor: Java file as Scratch-style blocks and back.
18. Learn: interactive Java/Kotlin lessons compiling/running on device.
19. Run Java/Kotlin console programs with interactive console and run sandbox (network/files/process prompts).
20. Desktop Windows/Linux build from the same codebase.
21. Projects Store with publisher pages and verification (CodeFlash's own server/accounts, not upstream's).
22. Editor symbol keyboard bar, pinch zoom, editor colour schemes, split editor.

## B — Missing-safe upstream 3.56.0–3.60.0 items, claimed implemented in CodeFlash's own code (47)

1. **Preview Match** — race to recreate a Compose screen, recorded-run "ghost" opponent, 25 targets / 3 tiers, hold-to-compare (side-by-side/tint/overlay), rating+rank, friend rounds by 6-character code unrated, easier early rounds, abandoned-round auto-end, translations. [verified-in-tree: B1, `PreviewMatchScreen.kt`, `PreviewMatchTargets.kt`, `PreviewMatchScoring.kt`, `SupabasePreviewMatchService.kt`, migration 023]
2. Closing-brace auto-indent of wrapped block + smart-paste indentation. [reconstructed]
3. **Current File** entry in the Run picker. [verified-in-tree: BuildService/MainClassDetection + strings]
4. Install refused over a differently-signed older copy: plain explanation + offer to uninstall old copy. [not-found under expected names]
5. Notification when a store project finishes/fails installing. [not-found under expected names]
6. OpenAI default moved to the current model family. [reconstructed]
7. **Overlay** paint layer for editor plugins, above sticky headers. [partial: editor layers exist; exact Overlay layer not confirmed]
8. Desktop app loads plugins published as APKs from its plugins folder. [verified-in-tree: `DesktopPluginSource.kt` + test]
9. Unit tests no longer fail at `processTestResources`; `processResources` failure reports what/which folders; Learn Compose previews re-download cleared libraries; fewer low-memory freezes while converting libraries. [partial]
10. Call hierarchy and type hierarchy views. [verified-in-tree: `HierarchyPanel.kt`]
11. Quick definition popup without leaving the file. [verified-in-tree: `QuickDefinition` in editor overlays]
12. Multiple carets and column selection. [verified-in-tree: B11, `MultiCaretTest.kt`]
13. Recent locations jump-back. [verified-in-tree: AppState + strings]
14. Usage counts per class/function at line end (Settings > Editor). [verified-in-tree: `usageCounts`]
15. Method separators, optional line above each function. [verified-in-tree: `methodSeparators` setting]
16. Documentation popups rendered (headings/lists/code), not raw comment text. [partial: EditorOverlays]
17. Pasting code adds the imports it needs. [partial: EditorSession/CodeEditor paste-import code]
18. New Kotlin intentions plus **Inline** and **Change signature** refactorings. [verified-in-tree: `KotlinRefactorActions.kt`, backend i18n strings]
19. Convert Java file to Kotlin. [verified-in-tree: `convert/JavaToKotlin.kt` + test]
20. Regex patterns and Room `@Query` SQL checked as you type. [verified-in-tree: `StringLiteralAnalyzer.kt` + test]
21. Java **Generate**: constructor, getters/setters, equals/hashCode, toString. [reconstructed; note Generate also appears in upstream 3.55.0 as "works again", so this may have been partly present]
22. C/C++ Gradle export as standard Native C++ project (`CMakeLists.txt`, `externalNativeBuild`, same ABIs/std/libs) + Gradle export carries NDK settings. [partial: `GradleProjectExport.kt` NDK handling found]
23. Agent images downscaled before sending (transparency kept); Free AI "conversation too long" after `/compact` fixed. [reconstructed]
24. Build fixes bundle: incremental D8 nest-mates failure; projects with >384 libraries dex reliably and convert faster; Room/generated Kotlin built into Java-only apps; source generators run for plain Java modules. [partial: `384`/dex code and Room handling found; exact behaviours not device-proven]
25. Destructive taps ask confirmation, drafts kept when leaving a screen, sign-in and agent mode chip describe what they do. [reconstructed]
26. **Debugger** for Java/Kotlin console programs: gutter breakpoints, Debug from run mark, paused-line highlight, Debug tab with location + variable inspection, step over/into/out, pause, resume. [verified-in-tree: B28, `Debugger.kt`, `DebugTab.kt`, `BreakpointsGutterLayer.kt`, `DebugBackend.kt`]
27. Delete-line key in symbol bar; symbol-bar extra keys wrap onto more rows on phones. [partial: delete-line strings found; wrap not confirmed]
28. Close button on completion list and parameter info on touch screens. [not-found under expected names]
29. **Clean project** in Run picker clearing every module's build output. [verified-in-tree: BuildService + strings]
30. Java 25 class-file support; D8/R8 updated to 9.5.29 for Kotlin 2.4; existing projects pick up newer Kotlin library/compiler plugins after update. [verified-in-tree in part: `gradle/libs.versions.toml` pins r8 9.5.29, kotlin 2.4.20, class-file 69 comment]
31. Editor works with TalkBack; unnamed buttons/switches/fields read out correctly. [partial: TalkBack references in editor/components]
32. Select and copy text/code from AI chat replies. [verified-in-tree: `SelectionContainer` in `ChatDrawer.kt`]
33. Closing/switching projects frees previous project's memory; background-thread console errors go to output instead of closing IDE; crash fixes (close-project, RTL selection drag, build panel/preview/console selection, block-editor undo); store uploads ~1.7 MB smaller; plugin install no longer reports success when permission denied. [reconstructed bundle]
34. Japanese language including lessons, selectable/following phone; recent features translated into all supported languages. [partial: `values-ja` resources + `backend-ja.json` verified; quality is machine-translated and needs native review before announcing — see C3]
35. RTL bundle: symbol bar stays LTR with correct bracket labels; punctuation in paths/project names/`C/C++` stays put; Settings titles one line; file-tree guides follow rows; console normal font; split/tab dragging follows finger; Structure view `onCreate(Bundle)` order. [reconstructed bundle]
36. Build console gets out of the way when typing (and keyboard hides when console opened while typing); reopens at last height; collapses on opening another file. [reconstructed]
37. Tapping an error opens the real `AndroidManifest.xml` at the right line (not a generated copy) and reuses the already-open tab. [reconstructed]
38. `-SNAPSHOT` dependency version resolution (unique timestamped snapshots via `maven-metadata.xml`). [verified-in-tree: `MavenDependencyResolver.kt` + tests]
39. Selecting code and typing a bracket/quote wraps the selection (hardware + on-screen keyboard); Tab on a finished call argument moves to next argument / past `)`. [partial: wrap-selection and Tab-argument code found in EditOps/EditorSession]
40. **Unwrap and Remove** (if/loop/try/lambda, Java+Kotlin); **Surround with** gains Kotlin if/else, finally, loops. [verified-in-tree in part: `JavaUnwrapActions.kt`, `KotlinRefactorActions.kt`, CodeActions tests]
41. Setting **Code Completion > Enter accepts a suggestion** (default on); smoother pinch-to-zoom. [verified-in-tree in part: setting found in BuiltInSettingsPages/IdeSettings; pinch smoothness is a feel claim, not tree-verifiable]
42. Compose preview edit appears in about half the time; layout designer indicates stale picture and reports failed render. [reconstructed; performance ratio not verified by this audit]
43. Choose model reasoning effort in chat; set fallback models when one is unavailable. [verified-in-tree: `reasoningEffort`, `fallbackModels` in `AgentBackend.kt`]
44. Assistant works with Git and GitHub, uses the debugger, hands research/side tasks to helper sub-agents. [verified-in-tree: B41, `delegate_task`, Git/GitHub/debugger tools in `BuiltinTools.kt`/`AgentWorkspaceImpl.kt`, test file]
45. Daily plugin-update check showing what changed. [verified-in-tree in part: PluginsScreen daily-check/changelog UI, migration `024_plugin_catalog_changelog.sql`]
46. Every built-in plugin has its own page: what it does and what turning it off loses. [verified-in-tree: PluginsScreen "what turning it off costs" section]
47. Plugins can debug their own Run entries in the Debug tab. [verified-in-tree: B44, `DebugBackend.kt`, `ProgramRun.kt`, `InterpretConfig.kt`]

Items B4, B5, B28 are **[not-found]** under expected names and B2, B6, B25, B33,
B35–B37, B42 are **[reconstructed]** only: PROGRESS claims all 47 implemented,
but this audit could not confirm those from the tree alone. They need a
code-level check by name or Naruto's device test before being called done.

## C — Blocked (7) [reconstructed list; reasons are this audit's]

1. **Install with** external installer + CodeAssist Wireless Install companion (Shizuku / Wireless debugging, no prompt each time). Reason: not found in tree (`installWith`/installer-package search empty); needs a companion app with its own identity/signing and a decision on Shizuku/wireless-debugging permissions — not a client-only change.
2. Claude connector link staying on the server at the address given to Claude. Reason: needs CodeFlash's own relay server/domain and security review; the client alone cannot provide the upstream relay behaviour.
3. Native-quality Japanese, including lessons. Reason: JA resources exist but are machine-translated (per project record) and need native review before announcing; lesson content parity not verified in tree.
4. Cross-play with upstream Preview Match players / shared rating pool. Reason: separate accounts and server (CodeFlash Supabase); own-pool Preview Match is implemented (B1), upstream pool is unreachable without upstream cooperation.
5. Upstream plugin catalogue/update feed used as-is. Reason: access terms, branding and trust/signing of the upstream feed are not established; CodeFlash has its own catalog changelog migration (024) instead.
6. Upstream Free AI credits/quota entitlement. Reason: tied to upstream backend, keys and cost; CodeFlash would need its own funded backend — the `/compact` fix (B23) does not create credits.
7. "Keeps working under Android's developer verification in 2027" installer claim. Reason: external platform policy plus the blocked companion in C1; cannot be verified in tree or on current devices.

## D — Incompatible with CodeFlash as constituted (5) [reconstructed list]

1. CodeAssist name/icon/package identity (`com.tyron.code`) and `codeassist://` as primary deep-link identity. Reason: CodeFlash ships as `org.flash.codeflash` / `.beta` with its own branding; the legacy scheme is kept only for auth-callback compatibility.
2. Upstream store accounts, listings, verification/premium entitlements imported as-is. Reason: CodeFlash accounts live on its own Supabase project; importing upstream entitlements would cross account systems and trust boundaries.
3. Upstream ads / ad-free state tied to the upstream app and account. Reason: CodeFlash has its own ads configuration and verification-based ad-free; upstream ad state has no meaning here.
4. Literal copy of upstream code/assets/screens as the implementation method. Reason: the downloaded-copy route stopped at the security check and Naruto's literal-copy decision is still open (separate from his approval to process/build the CodeFlash repo); the delivered route is own implementation in CodeFlash's spirit with GPL attribution kept. This is a process/decision incompatibility, not a claim about GPL licensing.
5. Upstream server endpoints/keys (Claude relay, Free AI, store/analytics backends) baked into CodeFlash. Reason: would send CodeFlash users and data to the upstream backend under upstream terms; each needs a CodeFlash-owned endpoint (see C2/C6).

---

## Bottom line

- Counts 22/47/7/5 are reproduced as a **reconstructed** named ledger; the
  original names/grouping are not recoverable from surviving records, except
  B1, B11, B28, B41, B44 which are verified from code comments.
- Strongest verified implemented items: Preview Match (B1), multiple
  carets/column selection (B11), debugger (B28), agent Git/GitHub/debugger/
  helpers (B41), plugin Run debugging (B44), hierarchy, quick definition,
  Java→Kotlin, string-literal checks, SNAPSHOT resolution, reasoning/fallback
  models, built-in plugin pages, daily plugin-update UI, Japanese resources,
  D8/R8 9.5.29 pin.
- Weakest: B4, B5, B28 not found by name; several fix/perf bundles
  reconstructed only. None of the 47 is device-proven by this audit.
- Blocked/incompatible items are dominated by server/companion/identity
  boundaries (wireless-install companion, Claude relay, upstream pools/feeds/
  entitlements, literal-copy decision), not by editor/build code.

## Addendum — 3.57.0 implementation round (2026-12-30)

The four previously missing/unproven 3.60.0 items were implemented in
CodeFlash's own code for 3.57.0 (versionCode 189), without removing existing
features: (1) once-a-day plugin catalog update check with updates-first
section, count badge and per-plugin changelog/what-changed text, wired at app
start and on the Plugins screen; (2) pinch-zoom smoothing (critically damped
spring on the scale factor, focal point anchored, exact settle at gesture
end); (3) Compose Preview speed (content-hash detection cache, 16 ms
debounce, render cache keyed by source hash); (4) mixed-direction selection
geometry hardening (clamped offsets, non-finite guards) so bidi selection
cannot crash. Unit tests cover the daily-check decision, zoom smoothing,
preview caching and bidi selection geometry. Device proof on Naruto's phone
is still owed; a green build is not a working app.

## Addendum — 3.57.1 "everything ours" round (2026-12-30)

Naruto's clarification: missing features only; identity, accounts, server,
catalog, ads, code and endpoints are CodeFlash's own, never upstream's.
What was implemented/verified in this round, and what is genuinely external:

### Ours, implemented or verified

- **Published endpoints (C2/D5, client+server half).** Migration
  `032_app_endpoints.sql` applied live to the CodeFlash Supabase project
  (`codeflash_032_app_endpoints`): owner-controlled `app_endpoint_config`
  table (RLS on, no anon/authenticated table privileges) plus
  `app_endpoints()` RPC returning only plain-https URLs or null.
  Verified live: `{"mcp_relay": null, "ai_proxy":
  "https://jbfzbfwrljsmaflkelfv.supabase.co/functions/v1/smooth-function"}`.
  No fake relay URL is seeded. The client no longer derives a relay host
  from the AI proxy host (the old `codeassist-ai-proxy` ->
  `codeassist-mcp-relay` string replacement is deleted); the relay address
  comes only from `app_endpoints` or a developer override
  (`codeflash.mcpRelayUrl`, legacy property still honoured).
- **Free AI quota is ours (C6, enforcement half).** Verified live on our
  project: `ai_settings` enabled, 20 free points/day, 200 daily cap,
  5 ad points, 5 ads/day cap; `ai_my_wallet`/`ai_my_usage` are
  authenticated-only, `ai_grant`/`ai_grant_ad`/`ai_spend` are
  service-role-only (clients cannot grant or spend for themselves).
  Caps are enforced server-side; the client limits nothing. The provider
  class is renamed `CodeFlashFreeProvider` (user-visible name was already
  "CodeFlash Free AI"); its persisted provider id and the model-names
  header name are kept deliberately for settings/proxy compatibility and
  are never user-visible.
- **Install with (C1, client half).** Built APKs now open an explicit
  "Install with" chooser (EN/AR/JA strings) listing the system installer
  and any other APK installer on the device. Shizuku
  (`moe.shizuku.privileged.api`, declared in manifest `<queries>`) and
  wireless-debugging (`adb_wifi_enabled`) presence are detected and
  surfaced with honest guidance in the existing flow: CodeFlash has no
  companion app yet, so Android may still ask to confirm. No new screen.
- **Plugin catalog is ours (C5).** The daily check reads our
  `plugin_catalog` (SupabasePluginDownloads -> our project). Live row:
  NDK (C/C++) 1.4.0, publisher CodeFlash, download/page on
  Flash-Team-1/CodeFlash releases. Its changelog was null live; migration
  032 fills honest metadata text only (no invented APK link).
- **Preview Match pool is ours (C4).** Queue/rating/friend-code/ghost RPCs
  (`preview_match_*`) all go to our Supabase project; tables exist live
  with RLS. No upstream endpoint references found in the service.
- **Japanese (C3, parity half).** values-ja vs values: 3624/3624 keys,
  no missing/extra; backend-ja 2175 keys, only code samples identical.
  Fixed the remaining untranslated/corrupted strings
  (`learn_module_meta`, `colors_builtin_notice`, `pm_new_badge`,
  `codestyle_before_parens_desc`). AR parity also 3624/3624.
- **Identity/accounts/ads/endpoints audit (D1-D3, D5).** User-visible
  strings carry no CodeAssist branding; `codeassist://` remains only as
  the legacy auth-callback scheme beside `codeflash://` /
  `codeflash-beta://`, and GPL attribution stays. Ads: no real ad id is
  in the repo; release ids are owner-supplied from outside
  (`ads.properties`/env) with Google test ids as the only default, and a
  signed release without real ids fails unless explicitly overridden.
  **Audit findings fixed this round** (borrowed upstream endpoints that
  were still defaults): daily-challenge judge
  (`codeassist-judge(s).vercel.app`) -> blank/disabled on Android,
  desktop and embedded; AI proxy and store-files mirror Workers on the
  upstream account (`*.lucena-tyronscott.workers.dev`) -> our Supabase
  `smooth-function` proxy / blank mirror (Supabase Storage fallback) on
  Android, desktop and iOS; Discord invite of unverified ownership ->
  blank, entry hidden until the owner provides our own invite;
  User-Agent strings -> CodeFlash.

### Truly external — exact decision/cost needed from Naruto

1. **Companion installer app (C1 rest, C7).** A prompt-free install needs
   a separate CodeFlash companion (own package, e.g.
   `org.flash.codeflash.installer`, own signing key, Shizuku/wireless-
   debugging permission flow) plus Play-policy review for the permissions
   it declares, and Android's 2027 developer-verification rules are
   platform policy we cannot verify today. Decision needed: approve
   creating the companion package + signing identity (key custody is
   Naruto's, never chat) and its distribution route (Play vs direct APK).
   Cost: a second app to sign, publish and maintain.
2. **MCP relay server (C2 rest).** The client+config half is done; a
   public relay needs hosting (a small always-on server/Worker), a domain
   (e.g. under flash.deltadev.me), TLS, abuse/rate-limit and a security
   review, because it exposes the user's project tools to a web AI.
   Decision needed: approve hosting + monthly cost ceiling; then the
   owner writes the https URL into `app_endpoint_config.mcp_relay` and
   every install picks it up without a release.
3. **Funded AI provider keys (C6 rest).** Quota enforcement is ours and
   live, but the points buy real model calls: someone pays the provider.
   Decision needed: which provider/key funds Free AI and the monthly
   budget; caps (20/day, 200 cap) may need retuning to that budget.
   No key is invented or borrowed meanwhile.
4. **Native Japanese review (C3 rest).** Parity is complete and leftovers
   fixed, but the translation is machine-quality. Decision/cost: a native
   reviewer pass before announcing Japanese support.
5. **Own judge / store-files mirror / Discord (audit fallout).** Daily
   challenges submit only when `JUDGE_URL` points at a CodeFlash judge
   (needs a sandboxed compile/run server: hosting + security review);
   store files read from Supabase Storage until a CodeFlash mirror is
   deployed (egress cost trade-off); the Discord entry returns when
   Naruto provides an invite to a server CodeFlash owns.
6. **Literal upstream copy (D4)** remains Naruto's open decision,
   unchanged by this round; everything above is our own code.

### Large-project build support (same 3.57.1 round)

Toward building a Flash X-class project inside CodeFlash: the Gradle
importer now reads `projectDir` remaps, included builds (modules imported,
Maven coordinates substituted; a missing/unfetched included build is named
in sync notes with Maven fallback), `gradle.properties` identity variables,
per-variant `sourceSets` manifests, `abiFilters` (mapped to packaging
excludes), `ndkVersion`/`externalNativeBuild` (recorded + honest note), and
imperative buildSrc plugins in Kotlin/Groovy/Java/legacy-descriptor form
(detected + named). Covered by `GradleLargeProjectImportTest` (synthetic
fixture). Remaining gaps, documented in `docs/large-gradle-projects.md`:
no Gradle evaluation (custom tasks/variant filters/imperative plugin logic
do not run), no CMake/ndk-build (native `.so` must be supplied prebuilt
under `jniLibs/<abi>/`), settings plugins from included builds are not
executed, and low-RAM on-device scale is unproven. Building Flash X itself
inside CodeFlash on Naruto's phone is still owed device proof; this round
did not extract or build the Flash X archive.
