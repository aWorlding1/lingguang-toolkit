# 灵光打包 (com.lingguang.toolkit)

One native Android APK that itself provides two on-device services for
Lingguang （灵光） flash apps:

1. **提取成 ZIP** — paste a Lingguang share link (a single flash app, or a
   `USER_PROFILE-…` author-homepage token) → the app extracts the flash
   app into a local runnable bundle (same extraction logic as the desktop
   `lingguang_flash_extract` skill) and exports it as a **ZIP 源码** you can
   share/save.
2. **打包成 APK** — from an extracted bundle, the app builds an installable
   APK on the phone (portrait WebView player, distinct package name per
   app, signed, zipaligned) and offers it for **install / share**.

No apktool, no aapt, no server: everything runs on the phone.

<div align="center">

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-purple.svg)](https://kotlinlang.org/)
[![Android](https://img.shields.io/badge/Android-7.0%2B-green.svg)](https://developer.android.com/)

</div>

## 版本一览

| 版本 | 状态 | 说明 |
| --- | --- | --- |
| **v1.16.0** | 当前 main | 删除素材库 / 已安装双 tab，只剩首页 + 同步；release APK 为 debug key 签名（正式 release key 密码已丢失） |
| **v1.14.1 干净版** | 功能线基线 | 保留双 tab；仅含 PresetStore 空仓库 guard，**不含** SAF 修复、**不含** CrashLog |

## 已知限制

- 部分二进制文件（模板 APK、启动器图标、gradle-wrapper.jar 等）因 GitHub 推送限制不在仓库里，完整源码包见 Drive；按仓库说明补齐后才能构建。
- `LibraryActivity.kt` 与 `ui/LibraryScreens.kt` 在 main 上残留，需在 GitHub 网页上删除（v1.16.0 已删 tab，快照推送无法删除文件）。
- 项目已于 2026-12-01 停止继续开发，本仓库只做归档与展示。

---

## Status — v1.16.0 (2026-12-01)

**Delete the Library and Installed tabs.** On 2026-12-01 07:41 the
user ordered the two tabs cut: the 1.14.1 source still did not fix
their exits, so the feature is removed instead of fixed. This is a
one-off branch, NOT the feature line — per the user's 07:51 split,
the feature line keeps the tabs (v1.17.0+, base = v1.14.0 +
PresetStore guard) and the tab-exit fix goes to her other AI.

Base = the v1.14.0 tree + the one 1.14.1 change kept (PresetStore
empty-store guard: `presets.first()` → `firstOrNull() ?:
PackagingPreset.DEFAULTS.first()`). Everything else from 1.14.1 was
dropped after a full diff (7 changed files + 1 added): the exit-log
recorder (`CrashLog.kt` + `LingguangApp` manifest entry), the
clipboard read + crash-log viewer in MainActivity, the "上次闪退了"
banner in HomeScreen, the `enableEdgeToEdge()` status-bar change in
LibraryActivity, and the OutputDirs SAF `runCatching` guard (tied to
the tab exit). None of those are in this version.

- **Deleted:** `LibraryActivity.kt` (1,493 lines) and
  `ui/LibraryScreens.kt`; the Library/Installed entries in
  `MainTab` (bottom bar now Home + Sync only); their branches in
  MainActivity and DriveSyncActivity; the `.LibraryActivity`
  manifest entry. The update notification intent now points at
  MainActivity ("点开回到首页，重新提取打包即可更新").
  Stale comments fixed in OutputDirs, DriveSync,
  SessionInstaller (its `install()` is now uncalled dead code),
  core MetaJson.
- **Kept/moved:** the data layer is untouched
  (BundleLibrary/UpdateFlow/OutputDirs still serve
  BatchService/PreviewActivity/ProfileActivity/MainActivity).
  `InstallWatchdog` (the v1.11.0 pure liveness guard) lived at the
  bottom of the deleted LibraryActivity — moved out unchanged to
  its own file so InstallWatchdogTest still proves it.
- **Cost, stated plainly:** there is no in-app Library or
  Installed view anymore. Extracted bundles and packaged APKs
  still land in Downloads/灵光打包 and are reached through the
  system file manager. The Library share action (ZIP export) has
  no UI entry at all now — "只提取为 ZIP 源码" still saves a
  bundle dir; the ZIP comes from the file manager, not the app.
- **User guide:** `docs/user-guide.md` (also on Drive as
  `lingguang-toolkit-user-guide-v1.16.0.md`) covers install, the
  all-files grant, extraction, profile/batch, packaging, where
  outputs land, Drive sync, the A/B version lines, and FAQ —
  including the note that the in-app FAQ's "signature mismatch"
  answer is out of date (v1.16.0 release and debug share one
  signer, so updates install over the old build).
- **Build road (honest):** three builds. #1 failed on the
  LayoutConsistencyTest four-tab assertion (renamed to assert
  two tabs, Library/Installed absent). #2 failed on a syntax
  error I introduced editing the OutputDirs comment (dropped the
  `/**` opener). #3 failed on the missing InstallWatchdog
  reference + a test name containing dots. Final run: BUILD
  SUCCESSFUL in 8m 24s.

## Status — v1.14.0 (2026-11-30)

**UI redo — implement Claude's finished UI package, exactly as
instructed.** On 2026-11-30 14:17 the user brought a finished UI
package from Claude (her other AI) — 7 Compose Kotlin files +
`00_先读这个_施工指令.md` (`work/claude-ui-package/`) — and ordered
it followed exactly, no improvisation ("你自主发挥出来的UI好他妈
丑"). My own UI redo (v1.14.0 Phase 1 plan
`docs/ui-redesign-plan.md` + the Phase 2 implementation that had
started) is STOPPED and superseded; the Phase 2 agent was closed
mid-work. This wave is only: **copy → wire → delete old UI**, per
Claude's instruction file. No business-logic changes anywhere
(extract, package, sign, sync, backup behave exactly as before).

- **A. Copy + dependencies + demo (instruction steps 1–4).**
  Tree check on arrival: the stopped Phase 2 agent had modified
  54 files, deleted 2 (`values-night/colors.xml` +
  `themes.xml`), added 69 files (new View-based UiKit
  foundation). All reverted first (own pre-revert backup
  `work/ui-redo-claude-pre-revert-backup.zip`, SHA-256
  `6f3acc24…`; restored 56 files from the v1.13.0 backup,
  deleted 60 added files; re-diff vs v1.13.0: 0 modified, 0
  missing, 0 added). The 7 files were copied to
  `app/src/main/java/com/lingguang/toolkit/ui/` with only the
  first line changed (`package com.lingguang.toolkit.ui`;
  verified by diff: identical except line 1). Dependencies:
  Compose BOM 2024.06.00 + `material-icons-extended` (+
  `activity-compose`); the Compose compiler plugin id took three
  tries — `kotlin("compose")` unversioned and versioned both
  404 (the `org.jetbrains.kotlin.compose` marker 303-redirects
  from the Plugin Portal to a Maven Central 404, the same trap
  as AGP); the real id is
  `org.jetbrains.kotlin.plugin.compose` version 2.0.21 (marker
  200 on both). Demo: temporary `MainActivity` block rendering
  `LingguangTheme { DemoApp() }`; the demo build FAILED twice
  before passing — run 1 compiled a torn snapshot (the
  MainActivity wiring agent was mid-edit; `View`/`binding`
  unresolved), run 2 hit a REAL error in Claude's file:
  `TutorialScreen` uses `HorizontalPager` /
  `rememberPagerState` (`ExperimentalFoundationApi`) with no
  opt-in, a hard error in this Kotlin version — fixed per
  instruction §6 with `@OptIn(ExperimentalFoundationApi::class)`
  on `TutorialScreen` only (one annotation + one import, no
  visual change; deviation #1 below). `menuAnchor()`
  deprecation is a warning, ignored per §6. Compose artifacts
  fetch fine through the egress proxy (material3 1.2.1,
  material-icons-extended 1.6.8). On-device screenshots were
  impossible here (emulator track closed) — the demo APK was
  verified by compile only; never faked.
- **B. Wiring (instruction step 5; route A — keep 3 activities).**
  A wiring map was written first (`work/wiring-map.md`, read-only
  audit by a separate agent): the app has no ViewModel/LiveData/
  StateFlow anywhere — state is Activity fields +
  `SharedPreferences` singletons + the `BatchService.queue`
  singleton, observed via callback, not LiveData. Each activity
  holds its Compose state with `mutableStateOf` and renders its
  own page in `MainScaffold` (bottom-nav switches are the old
  intents). Home: mode / link (+ the old `TextWatcher`
  auto-clean verbatim) / all-files banner / foreground-only
  `busy` / in-memory `effectivePreset` orientation+targetSdk /
  custom-icon name / output label / queue (`JobRecord` →
  `TaskUi`: PAUSED → Waiting, CANCELLED filtered out, progress
  always null — no numeric source exists). Library + Installed:
  bundles/outputs, search (now filters outputs too — old code
  filtered bundles only), overflow menu with the 4
  import/backup/restore items (the app's ONLY entry for them
  now), update dispatch (normal update vs cert-mismatch
  uninstall→install chain). Sync: all 11 actions mapped;
  OAuth connect is async (browser → redirect → re-check on
  `onResume`); the 7-step OAuth guide moved verbatim into the
  `LgBottomSheet`. Tutorial/FAQ/Compat are thin hosts using the
  ORIGINAL texts (4 tutorial steps, 7 FAQs incl. "提取的东西
  存在哪？", which Claude's `DefaultFaq` lacks). AutoCheck is a
  NEW activity (`AutoCheckActivity`) wired ENTIRELY to the
  scheduled batch (see deviation #3). Screens Claude does not
  cover (Profile, Batch, Preview, SelfCheck, JobLog,
  ScheduledBatchLog, widget) keep working untouched on the old
  View stack.
- **C. Cuts (instruction §5 — UI only, backend keeps
  defaults/last values).** Presets UI gone (active preset
  remembered); concurrency fixed at 8 (backend still reads
  `AppSettings`, default 8); targetSdk is one Pro dropdown,
  default 28; home Tools section gone (bottom tabs cover it);
  home storage line moved to the Library stats card; the two
  big home cards merged into the main card's two buttons;
  sync-delete folded into Sync "高级选项", default off; all
  duplicate import/backup/restore buttons gone (Library
  overflow menu only); AutoCheck keeps 5 items (total switch,
  time, Wi-Fi-only, update reminders, run-now, run log) —
  charging constraint, retry-failed-first and failure-alert
  threshold keep last values/defaults (false / false / 3).
- **D. WebView fix + sibling (instruction step 7).**
  `CompatibilityActivity.collect()` now uses
  `WebView.getCurrentWebViewPackage()?.versionName` (API 26+,
  minSdk is 26, no version branch); null = missing.
  `DeviceCompat.evaluate` untouched. Manifest gained
  `<queries>`: `com.google.android.webview` by name + an
  intent query for `MAIN` + `LAUNCHER` (no
  `QUERY_ALL_PACKAGES`). The sibling bug with the same root
  cause — the Installed tab's `getInstalledPackages(0)` — is
  fixed the same way: the calls are kept, the intent query
  makes launchable `com.flashapp.*` apps visible on API 30+.
  Neither fix is verified on API 30+ hardware (no
  device/emulator here).
- **E. Delete old UI (instruction step 6).** Deleted after the
  wired build passed: `ui/DemoApp.kt`, `layout/activity_main.xml`,
  `layout/item_history.xml`, `menu/bottom_nav.xml`,
  `QueueAdapter.kt`, `HistoryAdapter.kt`, 9 orphaned drawables
  (`ic_box/info/play/search/error/history/tune/upload/home`),
  the dead `UiKit.bottomNav`/`wireBottomNav` (+ 2 unused
  imports); UiKit is now 350 lines (was 408). All deletions
  were verified unreferenced project-wide first (trashed,
  recoverable until 2026-12-30). Two things were deliberately
  KEPT: the old DayNight theme + styles + gold colors (the kept
  View screens still render on them — `LayoutConsistencyTest`
  now asserts the theme stays), and
  `layout/item_profile_app.xml` (see below). Global checks
  pass: no `Color(0xFF...)` in any ui/ page outside `Theme.kt`
  (the palette), no references to deleted files. Empty
  `res/anim/` + `res/color/` dirs (Phase 2 leftovers) removed.
  - **Restore incident:** `item_profile_app.xml` was deleted in
    step 6 and the next build failed in `ProfileAdapter.kt` —
    it uses the generated binding class
    `ItemProfileAppBinding`, which a layout-name grep cannot
    see. Restored from trash immediately; the build then
    passed. Lesson recorded in the test: binding-class names
    must be grepped too, not just layout names.
- **F. Deviations from Claude's file (iron rule 6 — all
  conservative, all reported).** (1) `GuideScreens.kt`:
  `@OptIn(ExperimentalFoundationApi::class)` on
  `TutorialScreen` (§6 compile fix, §A). (2) Old theme/styles/
  gold colors kept (§E — the kept View screens need them; the
  new Compose UI itself has zero brown/gold). (3)
  `AutoCheckScreen` wired to the SCHEDULED BATCH, not author
  auto-check: Claude's copy sounds like author auto-check but
  every control (time, Wi-Fi, run-now, run log) is scheduled
  batch; wiring `enabled` to author auto-check would have left
  4 controls with no behaviour. Consequence: the author
  auto-check master switch loses its UI entry — its value stays
  as-is and already-scheduled per-author checks keep running.
  (4) "只提取为 ZIP 源码" produces a bundle dir, not a ZIP
  file (pre-existing behaviour — ZIP export stays in Library's
  Share; the button does NOT export a ZIP at click time).
  (5) Foreground package flow (`onPackageClicked` /
  `doForegroundPackage`, package/version editing) kept in code
  with no UI entry — package/version now derive from meta.
  (6) Sync cancel button + sync history kept in code, no UI
  entry; per-file sync progress text dropped (busy spinner
  only). (7) Tutorial `"page"` intent extra accepted but no
  longer consumed (pager always starts at page 0). (8) History
  list + clipboard chip + Pro-hint row deleted with the old
  home (data still written: `HistoryStore.record`).
- **Deferred / still open.** On-phone install/run (see
  "Version verification — v1.14.0"); the phone-test fix loop
  stays P0. The v1.14.0 Phase 1 plan (`docs/ui-redesign-plan.md`)
  is now historical (superseded by Claude's package — kept in
  the tree as the audit record, incl. the WebView root-cause
  analysis).

## Status — v1.13.0 (2026-11-30)

**Hardening wave on the v1.12.0 feature set** (user "继续开发",
2026-11-30 11:36). No new features, no new screens, no new
settings. Three audits + cleanup; every fix carries a JVM test.
During this wave the user assigned the next wave as a **full UI
redo (v1.14.0, separate agent)** — v1.13.0 was wrapped up
immediately so the UI wave starts from a clean, building tree;
see "Deferred to v1.14.0" at the end of this section.

- **A. Static audit of the new shell vs `docs/shell-spec.md`.**
  The v1.12.0 shell was transcribed from the smali decodes, but
  the audit (apktool decodes in `work/shell-inspect/`) found
  three real gaps in the `WebChromeClient`/`WebViewClient`
  surface, all fixed in `PlayerActivity`:
  - `window.open()` popups: v1.12.0 set
    `setSupportMultipleWindows(true)` but had no
    `onCreateWindow`, so popups silently failed. Now a popup
    opens as an overlay WebView with the same settings/clients
    (one at a time; opening a second replaces the first); back
    closes it first.
  - `<input type=file>`: v1.12.0 had no `onShowFileChooser`, so
    file pickers did nothing. Now `ACTION_GET_CONTENT` +
    `startActivityForResult`/`onActivityResult` (deprecated API
    deliberately — the shell is a plain `Activity`; the
    Activity Result API would need a `ComponentActivity` base +
    a new dependency).
  - `onReceivedSslError`: v1.12.0 used the default (cancel), so
    https subresources with broken certs failed silently; the
    old template called `handler.proceed()`. Replicated, with
    the trade-off stated at the call site (weakens TLS for the
    game WebView only; packaged apps are sideloaded, the main
    page is a local file:// asset).
  - Back handling is now a pure decision object
    (`ShellBackPress`: custom view → popup → history →
    double-press-to-exit within 2000 ms; gap == 2000 → EXIT,
    same `>` check as the old template), with 7 JVM tests.
  - The audit also corrected the spec where v1.12.0 had it
    wrong: the old client **did** grant geolocation/media
    permissions after a runtime request (not "not verified") —
    but the packaged manifest strips those permissions, so no
    fix was ever available and both old and new end in the
    page's error callback; cache-mode switching is
    `LOAD_NO_CACHE`/`LOAD_CACHE_ELSE_NETWORK` at runtime (not
    "LOAD_DEFAULT in two places"); the long-click listener
    returns `false` (new shell deliberately consumes it to
    suppress the long-press selection menu); `shouldInterceptRequest`
    serves a builder-platform remote base (never fires for a
    file:// bundle). All of this is now written into
    `docs/shell-spec.md`, including the new contract lines
    (popup, file chooser, SSL proceed).
- **B. `webapp.*` reference guard.** The old shell's ~100-method
  `webapp` JS bridge is deliberately omitted from the new shell,
  so a bundle calling `webapp.*` would ship a broken game.
  New `WebappBridgeScan` (core): scans `.html`/`.htm`/`.js`/`.mjs`
  for `webapp.<method>` (negative lookbehind excludes
  `foo.webapp.bar` and `/webapp.foo`; a match inside a comment
  or string still counts — heuristic, fail-safe by design).
  The packager **warns** (named, with the count and the first 5
  call sites) and the self-check gained step (1b) 桥接检查, which
  **fails the bundle** without aborting the packaging steps
  (like the link step). The warning also lands in the batch job
  detail line and the foreground-package verify text. Tests: a
  synthetic bundle with `webapp.fetch`/`notify` (2 refs) and
  the recorded 美妆店 fixture as the negative case (zero refs,
  verified by grep and by the scan). 6 new tests.
- **C. Audit of the v1.12.0 workflow items (AllFilesGate).**
  - **Real gap, fixed:** `outputNeedsGrant` returned `false`
    below API 30, but `OutputDirs.publish` throws the typed
    `AllFilesAccessException` below API 30 too when the legacy
    read/write permissions are missing — Android 8–10 jobs
    still failed halfway. Now `writesToSharedDownloads &&
    !granted` (the `granted` check already abstracts the API
    difference). The gate dialogs are API-aware (below 30:
    "存储权限（读写外部存储）" + runtime permission flow;
    30+: "全部文件访问权限" + Settings page).
  - **Real gap, fixed:** the pre-extraction gate covered only
    MainActivity + BatchActivity. Ungated PACKAGE paths that
    started work and failed only at publish time are now
    gated: `PreviewActivity.packageThisApp()`,
    `ProfileActivity` 全部打包, `LibraryActivity` 卸载重装 /
    单个更新 / 全部更新 / 重新打包 / 更新. Extract-only paths
    stay ungated (correct — private bundle dir).
    Scheduled-batch enqueues cannot show dialogs; they fail
    loudly with a named error, unchanged.
  - **Nag fixed:** the first-run prompt fired on every
    `onResume` even for PRIVATE-output users (its own text
    conditioned on "选了下载/灵光打包时"). Now it returns early
    unless `AllFilesGate.needsGrant(this)`; the status chip
    still shows the grant state.
  - Verified OK, no change: chip logic (green/red, tap opens
    the grant flow), the `isPermissionError` message marker,
    BatchActivity empty-rows toggle (cosmetic no-op),
    `BatchSelection.displayName` regex.
- **D. Cleanup + reproducibility.**
  - Removed the typo'd empty `app/src/main/java/com/linguang/`
    tree and the empty `core/util/` dir (verified beforehand:
    0 files, 0 references).
  - Shell APK byte-reproducibility: **cause found, not fixed.**
    Two clean builds of identical input (target 34) gave
    2,099,087 B vs 2,090,600 B (Δ 8,487 B, different SHA-256).
    All 105 real entries are byte-identical (same SHA-256 per
    entry, same 1981-01-01 timestamps, same central directory);
    the only difference is ZIP structure — entry order differs
    and run 1 contains 2 extra local-only padding entries
    (empty filename, extra fields 2,526 + 5,902 B) that run 2
    lacks. Cause: AGP's packaging orders entries
    nondeterministically and inserts order-dependent
    alignment-padding entries. Fixing it would mean re-packing
    + re-signing the template APKs in the build pipeline — not
    a simple deterministic-zip change — so it is left as is.
    Impact is cosmetic: template *content* is fully
    reproducible; only the zip framing varies, and the app's
    own APKs are verified by SHA per build anyway.
- **Deferred to v1.14.0 (not dropped).** The user assigned
  v1.14.0 as a full UI redo (dark Material 3, single purple
  accent, shared components, per-page redo, plus fixing the
  compatibility page's "系统 WebView 未找到" false positive on
  Android 13) — a separate agent, two phases (Phase 1 audit
  `docs/ui-redesign-plan.md` already landed in this tree;
  Phase 2 implementation after v1.13.0). Nothing in this wave
  touches UI/theme files. The phone-test fix loop (P0) is still
  open — no phone feedback has arrived; the emulator retry
  (quiet-window TCG boot) is still pending from the parallel
  track.
## Status — v1.12.0 (2026-11-30)

**User-directed wave — native shell rebuilt from source + the three
restated workflow requirements.** On 2026-11-30 10:06 the user chose
this direction from three options ("先做原生壳，从源码重建") over
finishing multi-target/device verification and over tutorials/video
scripts, and restated three workflow requirements in the same
message: (1) 操作要简便；(2) all-files management permission must
be granted, otherwise files can't be put in specified paths; (3)
profile-homepage link extraction, batch extraction,
select-which-then-extract, parse multiple links. The v1.11.0
verification-only proposal is superseded by this user direction.
The "认真对待每一个版本" rule still stands: nothing in this wave
beyond A + B below.

- **A. Native shell rebuilt from source (P0).** The packager no
  longer patches a prebuilt binary template (SQ.apk + 8 embedded
  variants). The template was first decoded (apktool + dex/smali;
  evidence in `work/shell-inspect/`, not shipped) and its
  behaviour written down as `docs/shell-spec.md`, then rebuilt as
  source in the new `shell/` Gradle module:
  - **Inspection findings.** H vs SQ differ ONLY in manifest
    meta-data (`whole`/`level`: SQ `whole=true`, H `level=true`);
    zero smali/asset/res differences — `whole` means immersive
    fullscreen, `level` means landscape, `serve`/`sign` only feed
    the JS bridge. The start URL is the AES-decrypted
    `res/raw/mtsza.web` blob (the new shell loads
    `file:///android_asset/webapp/index.html` directly, no
    encrypted blobs). WebView setup transcribed from the smali
    (JS on, DOM storage, file-access-from-file-URLs, mixed-content
    always allowed, JS interface `webapp`, DownloadListener →
    DownloadManager, back = history then double-press-to-exit).
    34/35/36 vs SQ: `exported=true` on activity+receiver,
    `FLAG_IMMUTABLE` + guarded 3-arg `registerReceiver`; 36 adds
    the back callback. 35 vs 34 differ only in `targetSdkVersion`.
    Two brief facts corrected: `android.max_aspect` is **4.0**
    (not 2.0), and the manifest package is
    `com.template.lingguang` while only the arsc chunk was
    `….atrbfac`.
  - **`shell/` module.** Kotlin + WebView `PlayerActivity`
    (`com.template.lingguang.PlayerActivity`) + `DownloadReceiver`,
    minSdk 21, compileSdk 36, targetSdk from `-PshellTargetSdk=
    28|34|35|36` (one source, four APKs); literal label 项目模板，
    exactly the 4 KEEP permissions, `enableOnBackInvokedCallback`
    only for target 36; placeholder icon at `res/mipmap/icon.png`
    (unqualified, so the packager replaces it in place — the
    first build put it at `mipmap-xxxhdpi` and badging then
    resolved the launcher icon to the placeholder at every
    density, so the packager-added cover would never show; fixed).
    Only dependency `androidx.core:core-ktx:1.13.0` (already in
    the offline cache). `./build.sh build-shell-templates`
    builds all four and copies them into `app/src/main/assets/`
    as `template-sq.apk` / `template-34/35/36.apk`.
  - **Pipeline wiring.** `ApkPackager`: `TEMPLATE_ARSC_PACKAGE`
    is now `com.template.lingguang` (no `.atrbfac` quirk — a
    from-source build has none), the orientation surgery targets
    the new `TEMPLATE_ACTIVITY` constant, `templateAssetFor`
    returns one asset per targetSdk (the `-h` variants are gone:
    orientation is the packager-set `screenOrientation`, and the
    new shell always enters fullscreen). `IntegrityCheck` uses
    the new activity constant. `settings.gradle.kts` includes
    `:shell`. `tools/build_template_variants.py` is marked
    RETIRED (kept for rebuilding legacy variants only).
  - **Old templates.** All 8 moved to `shell/legacy-templates/`
    (with a SHA-256 list in its `README.md`) as fallback
    reference — NOT under `app/src/main/assets/`, so they do not
    ship in the app APK. The app shrank 29.9 MB → 21.1 MB
    (debug). The legacy templates are excluded from the source
    ZIP (17 MB of reference binaries; the ZIP rebuilds from
    source without them — the original SQ.apk also survives at
    `lingguang-extraction/lingguang-APK-toolbox/apk_template/`).
  - **Deliberately NOT replicated** (see `docs/shell-spec.md`):
    the `webapp` JS bridge (~100 methods — the real-bundle
    fixture contains zero `webapp.*` references; games are
    self-contained H5), floating window, pull-to-refresh, the
    `whole`/`level`/`serve`/`sign` meta-data, `POST_NOTIFICATIONS`
    / scoped storage. The new shell has never run on hardware —
    these are proven only by static inspection + fixture
    packaging, not by running a game.
- **B1. Simple operation — 1 tap after paste, always.** The audit
  found the flow was already 1 tap on a healthy device, but 2
  taps whenever `CompatibilityActivity.preflightWarning()` was
  non-null (old WebView / Android < 28): a blocking "兼容性提醒
  → 继续" dialog in `enqueueBatch()` and `onPackageClicked()`.
  The warning never blocked anything, so both dialogs are gone;
  the warning is now an inline status line + a log line. No
  screens or settings added. The duplicate dialog (re-extracting
  an already-extracted app) and the one-time first-run tutorial
  stay — they are genuine decisions, not friction.
- **B2. All-files permission — unmissable grant flow.** First-run
  prompt (`MainActivity.maybePromptAllFilesAccess`, on every
  `onResume` while missing, once per session) with a direct
  [去授予] button into the grant flow; pre-extraction gate (new
  `AllFilesGate.ensure`, shared by MainActivity + BatchActivity)
  that prompts BEFORE any file operation needing the grant
  (extract+package, package, share-ZIP, batch enqueue) — the work
  never starts half-way (extract-only is deliberately not gated:
  it writes to the private bundle dir and never needs the grant);
  a permission status chip (`chipAllFiles`) in the hero card in
  both modes (green 已授予 / red 未授予，点此授予， tap opens
  the grant flow); no silent failures — `OutputDirs.publish`
  throws a typed `AllFilesAccessException` (core) and every such
  failure surfaces a named dialog with a [去设置授予] button
  (foreground package/ZIP, failed background jobs, batch
  summary). The core decision table (`DeviceCompat.AllFilesAccess`)
  gained `grantAction`/`grantDataUri`, `outputNeedsGrant`,
  `shouldShowFirstRunPrompt`, `isPermissionError`; the system
  settings UI itself cannot be tested on this VM.
- **B3. Multi-link parsing + selection + batch extraction — new
  `BatchActivity`.** Entry: a "批量粘贴多个链接" button under the
  CTA; a multi-link share from another app also routes here.
  Paste box → [解析链接] → `BatchLinks.parse` →
  `BatchSelection.rowsFor` → checkbox list (default ALL
  selected), [全选/全不选] toggle, [批量提取（N 个）] enqueues
  the selected SINGLE links via `BatchService`
  (`EXTRACT_AND_PACKAGE`, active preset), gated by
  `AllFilesGate`. Profile rows are never enqueued — tapping one
  opens `ProfileActivity` per-app selection. Unparseable lines
  appear as "无法识别" rows with their raw text, checkbox
  disabled — never silently dropped. Duplicates collapse to one
  row. New core model `BatchSelection` (`rowsFor`/`toggle`/
  `toggleAll`/`selectedSingleLinks`/`selectedProfileLinks`/
  `displayName`). No new settings.
- **Phone-test fix loop (P0) — still open.** No phone feedback
  has arrived, so nothing was invented for it; the one-pass
  checklist below is still the open test. The emulator retry
  (quiet-window TCG boot) is still pending from the parallel
  track.
## Version verification — v1.16.0 (2026-12-01)

What is proven for this version, and what remains open. The rule
going forward: **each version closes its verification loop (phone
test) before the next feature wave starts.**

### Proven on the JVM (this VM)

- `./build.sh test assembleDebug assembleRelease` — **BUILD
  SUCCESSFUL in 8m 24s** (191 actionable tasks, 47 executed, 144
  up-to-date). The road was three builds (see Status — v1.16.0):
  test assertion, a comment I broke, a guard that lived in the
  deleted file.
- Tests: **330 unique, 0 failures** (app 58, core 294, shell 14 —
  the verify script prints 366 because it sums the debug and
  release variant runs of the same 330).
- `work/v1.14.0-verify.sh` with `EXPECTED_VERSION_CODE=17
  EXPECTED_VERSION_NAME=1.16.0` — **13 passed, 0 failed**. Badging:
  package com.lingguang.toolkit, versionCode 17, versionName
  1.16.0, minSdk 26, targetSdk 34, label 灵光打包， both APKs.
  apksigner debug verifies v2+v3 true, v1 false (expected at
  minSdk 26); release-unsigned DOES NOT VERIFY (expected —
  unsigned; the release keystore password is still unrecoverable).
  zipalign -c -v 4 passes on both. Source ZIP 279 entries:
  no LibraryActivity, no LibraryScreens, no CrashLog;
  InstallWatchdog present. Credential scan 0 matches (the two
  F38 template lines the scanner first flagged read their values
  from env vars, no literals; they are annotated
  `// placeholder: value from env, never a literal`, which is
  what the scanner's allowlist is for).
- Artifacts (all three uploaded to the Drive payload folder and
  download-back SHA verified):
  - debug APK 33,612,323 B, SHA-256
    `267d8d1afda07e0412823436e0f201d6c2f2197fab18d4b9beb83417f9d55242`,
    Drive id `1GjtJgf24dPKXrCeobbHtD59CUmbUkhzq`
  - release-unsigned APK 27,244,030 B, SHA-256
    `b0807cf4a4d34db7dda08e812c042090e00fe87407a48a4f79c370c6c378a19f`,
    Drive id `1N48eM_dAxqg636HVankF_Mib7WYstH5S`
  - release APK (signed post-build, 2026-12-01 08:15) 27,253,334 B,
    SHA-256
    `ff141d28714aba8c81316aaf7ad88b954a951e9fcf3903a5001a659be3a799a6`,
    Drive id `1zQWEhAuy8decpgDS5d9fDyECUBGmBbnl` — signed with the
    AGP debug key (`/root/.android/debug.keystore`, CN=Android
    Debug, cert SHA-256 `8e4cb04a…`), because the release keystore
    password is still unrecoverable. apksigner verifies v2+v3
    true, v1 false; zipalign passes; the signer cert is identical
    to the debug APK's, so this installs as an update over the
    debug v1.16.0 without uninstall. Caveat: a future release
    signed with a proper new release key (F38 rotation) will
    need an uninstall first, because the signer changes.
  - source ZIP 279 entries, Drive id
    `1kzWYOz-UblYbu0N_kmhwP2avtkJEK_bW` (SHA recorded in the
    delivery message, not here — the ZIP contains this README,
    so its own hash cannot live inside it)

### Not verified

- On-phone install/run (standing limitation — no emulator, no
  device in this VM; the user's phone test is opportunistic).
- The two deleted tabs are gone by design, not fixed — the
  tab-exit fix is the other AI's job now (user 2026-12-01 07:51).

## Version verification — v1.14.0 (2026-11-30)

What is proven for this version, and what remains open. The rule
going forward: **each version closes its verification loop (phone
test) before the next feature wave starts.**

### Proven on the JVM (this VM)

- `./build.sh :core:test :app:testDebugUnitTest assembleDebug
  assembleRelease` — **BUILD SUCCESSFUL in 17m 9s** (173
  actionable tasks, 40 executed, 133 up-to-date). The road here
  was bumpy and is recorded honestly: the demo build failed
  twice (run 1 compiled a torn snapshot — the MainActivity
  wiring agent was mid-edit; run 2 hit the real
  `ExperimentalFoundationApi` error in Claude's file, fixed with
  one annotation); the wired debug build then passed
  (BUILD SUCCESSFUL in 28m 54s); the first full run failed at
  `:app:compileDebugKotlin` (ProfileAdapter — the
  `item_profile_app.xml` deletion, restored from trash) and the
  second full run failed 1 app test (my own
  `QUERY_ALL_PACKAGES` assertion tripped on the manifest's own
  comment — fixed to assert the permission string); the final
  run is green. Test counts: **330/330, 0 failures** — core
  **294/294** (50 suites), app **29/29** (4 suites, was 23 in
  v1.13.0: the `LayoutConsistencyTest` rewrite removed 6
  obsolete View tests and added 12 Compose-structure tests),
  shell **7/7** (1 suite) — counted independently from the
  test-result XMLs on disk. Provenance note: the on-disk XMLs
  were a mix of runs when counted (app from the green run
  itself; core from the earlier same-tree attempt; shell from
  the v1.13.0 era — the shell module is untouched in v1.14.0),
  so core + shell were re-executed fresh after the green build
  to give the whole set single-round provenance; the verify
  script below re-counts the fresh set with
  `EXPECTED_TEST_TOTAL=330`.
- Debug APK `app/build/outputs/apk/debug/app-debug.apk` —
  33,722,763 B, SHA-256
  `5f5716917bdeff66bc98746bd09ca9e660f62fb9d09c056a7106c62b5788a68c`.
  `aapt dump badging`: package `com.lingguang.toolkit`,
  versionCode 15, versionName 1.14.0, minSdk 26, targetSdk 34,
  compileSdk 36, label 灵光打包; `MANAGE_EXTERNAL_STORAGE` and
  `POST_NOTIFICATIONS` present. `apksigner verify`: v2+v3 true
  (v1 false — expected at minSdk 26, same as v1.1.0–v1.13.0 debug
  builds), 1 signer. `zipalign -c`: Verification successful.
  (Size grew from 21.1 MB: Compose runtime +
  material-icons-extended.)
- Release APK (unsigned, parent signs post-build as in v1.0.0)
  `app/build/outputs/apk/release/app-release-unsigned.apk` —
  27,293,542 B, SHA-256
  `69bfe973d73666dd5d4b8ca38837ce45a1adea055fb10b837f508b53a611b3fc`
  (`apksigner verify`: DOES NOT VERIFY, "Missing
  META-INF/MANIFEST.MF" — genuinely unsigned).
  `zipalign -c`: Verification successful.
- Source ZIP `lingguang-service-app-1.14.0-src.zip` — 270 files /
  344 entries (v1.13.0: 277 files / 350 entries). File list
  diffed against the v1.13.0 ZIP: **added 7 files** (the 6 ui/
  files + `AutoCheckActivity.kt`, plus the new `ui/` directory
  entry — the verify script counts 8 added entries),
  **removed 14** (QueueAdapter,
  HistoryAdapter, `activity_main.xml`, `item_history.xml`,
  `menu/bottom_nav.xml`, 9 orphaned drawables),
  **changed 11** (`app/build.gradle.kts`, `AndroidManifest.xml`,
  MainActivity, LibraryActivity, DriveSyncActivity,
  CompatibilityActivity, TutorialActivity, FaqActivity,
  UiKit.kt, `LayoutConsistencyTest.kt`, README.md).
  Excluded by design: `shell/legacy-templates/` files (the
  empty dir entry is kept, as in v1.13.0), `work/`, `dist/`,
  `out/` (compiled `.class` files from a kotlinc spike run),
  build caches/logs, `local.properties`, old `*.zip` files.
  README in the ZIP matches the disk copy; `versionCode = 15` /
  `versionName = "1.14.0"` confirmed inside the ZIP. (The ZIP's
  size, SHA-256, and file count are recorded in the delivery
  report, not here — a README that states its own ZIP's hash can
  never be self-consistent.) Credential scan over the ZIP: 0
  non-allowlisted secret-like matches — the verify script's
  patterns; the only grep hits anywhere in the tree were
  `app/build/` `stableIds.txt` M3 password-toggle drawable
  names, which are build outputs excluded from the ZIP.
- Packaged verification script `work/v1.14.0-verify.sh` (13
  checks: SHA-256s, baseline v1.13.0 ZIP hash, badging on both
  APKs, apksigner debug/release, zipalign on both, test counts
  with `EXPECTED_TEST_TOTAL=330`, source-ZIP diff, credential
  scan) — run against the final artifacts; outcome in the
  delivery report.
- Shell/packager untouched this wave: no fixture-packaging
  re-proof was needed (shell + packager code unchanged since
  v1.13.0; shell tests 7/7 pass; the v1.13.0 fixture proof —
  美妆店 packaged for all four targets, v1/v2/v3 true, zipalign
  pass — stands).

### Still NOT verified

- **On-phone install/run.** The new Compose UI has NEVER run
  on hardware. Rendering, navigation, dark theme, bottom tabs,
  dialogs, and the WebView/Installed fixes are proven only by
  compile + JVM tests + static checks. The emulator track is
  closed; the phone-test fix loop stays P0 whenever feedback
  arrives.
- WebView fix + Installed-tab fix not verified on API 30+
  hardware (no device/emulator here); live Drive OAuth
  end-to-end (no Google sign-in on this VM); demo screenshots
  were impossible here (compile-only proof); target-36
  back-button migration on a real Android 16 device.

## Version verification — v1.13.0 (2026-11-30)

What is proven for this version, and what remains open. The rule
going forward: **each version closes its verification loop (phone
test) before the next feature wave starts.**

### Proven on the JVM (this VM)

- `./build.sh build-shell-templates` + `./build.sh :core:test
  :app:testDebugUnitTest :shell:testDebugUnitTest assembleDebug
  assembleRelease` — the record says honestly how it got there:
  run 1 **FAILED** at `:core:test` (2 `SelfCheckTest` failures —
  my own test-index errors: the new 桥接检查 step moved
  素材完整性 from index 6 to 7 and the step count from 8 to 9,
  and two assertions still used the old indices; production code
  was correct — the bridge test itself passed in run 1); run 2
  **BUILD SUCCESSFUL in 32m 13s** (179 actionable tasks, 98
  executed, 81 up-to-date) after the two one-line fixes. Test
  counts: **294/294 core** (285 from v1.12.0 + 9 new:
  WebappBridgeScanTest 6, SelfCheckTest +1, ShellPackageTest +1,
  DeviceCompatTest +1) **plus 23/23 app tests** (unchanged)
  **plus 7/7 shell tests** (new `ShellBackPressTest`), 0 failures
  — counted independently from the test-result XMLs on disk
  (core 50 suites, app 4 suites, shell 1 suite; 324 total).
- Debug APK `app/build/outputs/apk/debug/app-debug.apk` —
  21,160,382 B, SHA-256
  `f5818cd886efbcd9cb4785e2262673ea3bd5781b6005a1fcbb7c9699d94aa3da`.
  `aapt dump badging`: package `com.lingguang.toolkit`,
  versionCode 14, versionName 1.13.0, minSdk 26, targetSdk 34,
  compileSdk 36, label 灵光打包. `apksigner verify`: v2+v3 true (v1
  false — expected at minSdk 26, same as v1.1.0–v1.12.0 debug
  builds), 1 signer. `zipalign -c`: Verification successful.
- Release APK (unsigned, parent signs post-build as in v1.0.0)
  `app/build/outputs/apk/release/app-release-unsigned.apk` —
  18,970,979 B, SHA-256
  `bdb9ee1cd043619bf7a810a0c2a51f1a69a17954189cfc55c9658245a0f22156`
  (`apksigner verify`: DOES NOT VERIFY, "Missing
  META-INF/MANIFEST.MF" — genuinely unsigned).
  `zipalign -c`: Verification successful.
- Source ZIP `lingguang-service-app-1.13.0-src.zip` — 277 files /
  350 entries (v1.12.0: 272 files / 332 entries). File list diffed
  against the v1.12.0 ZIP: **only additions** — 5 new files
  (WebappBridgeScan, WebappBridgeScanTest, ShellBackPress,
  ShellBackPressTest, `docs/ui-redesign-plan.md` — the last is the
  v1.14.0 Phase 1 audit document, finished and landed in this
  tree during the v1.13.0 wrap-up; it is included because the ZIP
  is the exact tree that was built). Dropped: nothing (the 2
  removed empty-dir entries from v1.12.0 were already gone from
  the v1.12.0 ZIP's file list — they were empty dirs, no files
  lost). Excluded by design: `shell/legacy-templates/` (17 MB of
  reference binaries), `work/shell-inspect/` (apktool decode
  evidence), `work/`/`dist/`/`out/`/`spike-out/`, build
  caches/logs, `local.properties`, old `*.zip` files. README in
  the ZIP matches the disk copy; `versionCode = 14` /
  `versionName = "1.13.0"` confirmed inside the ZIP. (The ZIP's
  size, SHA-256, and file count are recorded in the delivery
  report, not here — a README that states its own ZIP's hash can
  never be self-consistent.) Credential scan over the ZIP:
  0 real secrets — only the pre-existing benign placeholders (fake
  `ya29.a` / `ya29.b` tokens in DriveAuthTest, fake
  `xxx.apps.googleusercontent.com` /
  `CLIENT.apps.googleusercontent.com` in docs, test fixtures and UI
  hints; `build.sh` reads the egress-proxy password live from
  `$https_proxy` and never writes it; the JDK default truststore
  password `changeit`; the app-private keystore password
  `"lingguang-toolkit"` in BatchService/SelfCheckActivity,
  unchanged since v1.0.0).
- New-shell proof: the fixture bundle (美妆店， com.flashapp.
  meizhuangdian, v33/1.0.33) packaged with the source-built shell
  for every targetSdk and verified independently (`core/build/
  shellpackage-work/`): badging correct on all four (package,
  label 美妆店模拟器， targetSdk 28/34/35/36; portrait + landscape
  for 28 and 36), `apksigner verify` v1+v2+v3 true on all six,
  `zipalign -c` Verification successful on all six. The synthetic
  webapp bundle (com.flashapp.webapptest, 桥接测试， target 28)
  also packages to a valid APK (v1/v2/v3 true, zipalign pass) —
  the guard warns, it does not block. The embedded templates in
  the debug APK were extracted and badged: all four are
  `com.template.lingguang`, targetSdk 28/34/35/36. Shell template
  APKs rebuilt this wave: template-sq 2,097,830 B SHA
  `466b6ba2…`, template-34 2,095,987 B SHA `1d6d9459…`,
  template-35 2,091,899 B SHA `a2fb6e53…`, template-36 2,094,253 B
  SHA `5a15d1f4…`.
- Shell reproducibility (see Status D): two clean builds of
  identical input (target 34) gave 2,099,087 B vs 2,090,600 B;
  all 105 entries byte-identical, difference is ZIP structure
  only (entry order + 2 local-only padding entries in run 1).
  Cause identified (AGP nondeterministic entry order +
  order-dependent alignment padding); no simple fix; left as
  is — cosmetic only.

### Still NOT verified

- **On-phone install/run.** The new shell (and its v1.13.0 fixes:
  popups, file chooser, SSL proceed, back handling) has NEVER run
  on hardware. WebView rendering, fullscreen, back button,
  downloads, and the deliberate `webapp` bridge omission are
  proven only by static inspection + fixture packaging + JVM
  tests. The emulator quiet-window retry is still pending from
  the parallel track; the phone-test fix loop stays P0 whenever
  feedback arrives.
- Live Drive OAuth end-to-end (no Google sign-in on this VM);
  target-36 back-button migration on a real Android 16 device.
## Version verification — v1.12.0 (2026-11-30)

What is proven for this version, and what remains open. The rule
going forward: **each version closes its verification loop (phone
test) before the next feature wave starts.**

### Proven on the JVM (this VM)

- `./build.sh build-shell-templates` + `./build.sh :core:test
  :app:testDebugUnitTest assembleDebug assembleRelease` — the
  record says honestly how it got there: run 1 **FAILED by
  interruption** (VM/runtime restart ~4 minutes in, SIGTERM,
  after the four shell templates had rebuilt successfully; the
  full build had just started); run 2 **BUILD SUCCESSFUL in
  9m 49s** (173 actionable tasks, 96 executed, 77 up-to-date).
  The egress CA rotated again during run 2 and `build.sh`
  auto-rebuilt `hatch-cacerts.jks` (120 entries). Test counts:
  **285/285 core** (268 from v1.11.0 + 17 new: BatchSelectionTest
  7, ShellPackageTest 6, DeviceCompatTest +4) **plus 23/23 app
  tests** (19 from v1.11.0 + 4 new LayoutConsistencyTest checks),
  0 failures — counted independently from the test-result XMLs
  on disk (core 49 suites, app 4 suites).
- Debug APK `app/build/outputs/apk/debug/app-debug.apk` —
  21,133,410 B, SHA-256
  `1635f289c57f38d5441d96116733e2e63308629ea02f146b5d6a1af660f7ffd8`.
  `aapt dump badging`: package `com.lingguang.toolkit`,
  versionCode 13, versionName 1.12.0, minSdk 26, targetSdk 34,
  compileSdk 36, label 灵光打包. `apksigner verify`: v2+v3 true (v1
  false — expected at minSdk 26, same as v1.1.0–v1.11.0 debug
  builds), 1 signer. `zipalign -c`: Verification successful. The
  APK shrank from 29.9 MB (v1.11.0) because it now embeds 4 shell
  templates (8.6 MB) instead of 8 binary templates.
- Release APK (unsigned, parent signs post-build as in v1.0.0)
  `app/build/outputs/apk/release/app-release-unsigned.apk` —
  18,943,663 B, SHA-256
  `d9f5f6b2078117f6e9b27461f6eb9c8da1803b1ea575fe5d9b1b887121ded812`
  (`apksigner verify`: DOES NOT VERIFY, "Missing
  META-INF/MANIFEST.MF" — genuinely unsigned).
  `zipalign -c`: Verification successful.
- Source ZIP `lingguang-service-app-1.12.0-src.zip` — 272 files /
  332 entries (v1.11.0: 263 files / 317 entries). File list diffed
  against the v1.11.0 ZIP: **only additions** — 13 new files
  (AllFilesGate, BatchActivity, AllFilesAccessException,
  BatchSelection, BatchSelectionTest, ShellPackageTest,
  docs/shell-spec.md, shell/build.gradle.kts, PlayerActivity,
  DownloadReceiver, shell AndroidManifest.xml, paths.xml, shell
  icon.png) + 9 new `shell/` directory entries. Dropped: the 4
  old `-h` template APKs (deliberate — the landscape variants
  are gone) and 3 empty-directory entries (a typo'd empty
  `com/linguang/` tree from 2026-11-29 and an empty `core/util/`
  dir — no files lost). Excluded by design:
  `shell/legacy-templates/` (17 MB of reference binaries; the ZIP
  rebuilds from source without them), `work/shell-inspect/`
  (34 MB apktool decode evidence), build caches/logs,
  `local.properties`, old `*.zip` files. The two `提取报告.md`
  files are stored with the UTF-8 flag set (verified). README in
  the ZIP matches the disk copy; `versionCode = 13` /
  `versionName = "1.12.0"` confirmed inside the ZIP. (The ZIP's
  size, SHA-256, and file count are recorded in the delivery
  report, not here — a README that states its own ZIP's hash can
  never be self-consistent.) Credential scan over the ZIP:
  0 real secrets — only the pre-existing benign placeholders (fake
  `ya29.a` / `ya29.b` tokens in DriveAuthTest, fake
  `xxx.apps.googleusercontent.com` /
  `CLIENT.apps.googleusercontent.com` in docs, test fixtures and UI
  hints; `build.sh` reads the egress-proxy password live from
  `$https_proxy` and never writes it; the JDK default truststore
  password `changeit`; the app-private keystore password
  `"lingguang-toolkit"` in BatchService/SelfCheckActivity,
  unchanged since v1.0.0).
- New-shell proof: the fixture bundle (美妆店， com.flashapp.
  meizhuangdian, v33/1.0.33) packaged with the source-built shell
  for every targetSdk and verified independently (`core/build/
  shellpackage-work/`): badging correct on all four (package,
  label 美妆店模拟器， targetSdk 28/34/35/36), `apksigner verify`
  v1/v2/v3 all true, `zipalign -c` pass on all four (sizes
  8,718,035 / 8,718,032 / 8,718,032 / 8,718,034 B; landscape
  28/36 also built and verified by the shell track). Self-check
  harness needs no code change — `SelfCheck.run` is parameterized
  on the template and `SelfCheckActivity` passes
  `templateAssetFor(...)`, which now resolves to the shell;
  `SelfCheckTest` 6/6 and `SelfCheckRealBundleTest` 2/2 pass
  against it. `ShellPackageTest` 6/6 asserts the manifest/zip
  invariants (package, label, targetSdk, 4 permissions, icon
  bytes equal the cover PNG, webapp set matches the bundle,
  media STORED, no bookkeeping files).
- Workflow proof: `BatchSelectionTest` 7/7 — 墨痕武道 paste mixed
  with a profile link (title "墨痕武道", profile row excluded from
  enqueue), duplicates collapse to one row, garbage lines reported
  as unparseable rows, toggle/toggle-all semantics, bare-URL id
  fallback, empty input, two URLs on one line. `DeviceCompatTest`
  9/9 — grant-intent construction, pre-extraction gate matrix,
  first-run prompt, permission-error recognition.
  `LayoutConsistencyTest` 12/12 — chip + batch button in layout,
  MainActivity wiring/gate/surfacing/no-blocking-dialog,
  BatchActivity parser/queue/profile/gate wiring + manifest
  registration.

### NOT verified here (open — the phone test must close these)

- Install and run on a real phone — in particular, the new
  source-built shell has NEVER run on hardware. The WebView
  settings, fullscreen, back handling, and the decision to omit
  the JS bridge are proven only by static inspection + fixture
  packaging, not by running a game. The eight self-check steps
  have never run on hardware with the new shell. The emulator
  retry (quiet-window TCG boot) is still pending from the
  parallel track.
- The settings-page deep link actually opening, the first-run
  prompt's on-screen appearance, the checkbox list on a real
  screen, and end-to-end batch extraction on a device.
- The 美妆店 share is dead upstream (SHARE_CONTENT_INVALID since
  the 2026-11-28 extraction), so a live re-extraction of that
  share can no longer be tested anywhere — the offline fixture is
  the proof that remains. The Drive live flow in particular cannot
  be end-to-end tested on this VM (no Google account sign-in
  here). The phone-test fix loop is still open, awaiting user
  feedback; nothing was invented for it.

## Version verification — v1.11.0 (2026-11-30)

What is proven for this version, and what remains open. The rule
going forward: **each version closes its verification loop (phone
test) before the next feature wave starts.**

### Proven on the JVM (this VM)

- `./build.sh :core:test :app:testDebugUnitTest assembleDebug
  assembleRelease` — **BUILD SUCCESSFUL in 32m** (96 actionable
  tasks, 40 executed, 56 up-to-date). The record says honestly how
  it got there: run 1 (targeted tests only) **FAILED** (`:core:test`,
  13 tests, 2 failed — my own assertions in
  `SyncManifestPartialTest`, not production code: `diff()` is
  symmetric, so a path that differs between local and remote shows
  up on BOTH the upload and download sides; the assertions assumed
  the download side was empty. Fixed the assertions and documented
  the semantics in the test); run 2 **FAILED** at
  `:core:compileTestKotlin` (my `decideConflict(next)` call used a
  signature that does not exist — it takes
  `(local, remote, lastSynced)` and returns a `ConflictInfo`;
  fixed, no production code changed); run 3 (the full command
  above) **BUILD SUCCESSFUL**. Test counts: **268/268 core**
  (259 from v1.10.0 + 9 new: ExtractorFixtureTest 4,
  SyncManifestPartialTest 5) **plus 19/19 app tests** (8 from
  v1.10.0 + 11 new: SessionInstallerTest 4, InstallWatchdogTest 4,
  ScheduledBatchSchedulerTest 3), 0 failures.
- Debug APK `app/build/outputs/apk/debug/app-debug.apk` —
  29,891,956 B, SHA-256
  `dcceb6e9fd09d66f32435c1c7e39e37dfeb2762056984a48410d6de376a3722a`.
  `aapt dump badging`: package `com.lingguang.toolkit`,
  versionCode 12, versionName 1.11.0, minSdk 26, targetSdk 34,
  compileSdk 36, label 灵光打包. `apksigner verify`: v2+v3 true (v1
  false — expected at minSdk 26, same as v1.1.0–v1.10.0 debug
  builds), 1 signer. `zipalign -c`: Verification successful.
- Release APK (unsigned, parent signs post-build as in v1.0.0)
  `app/build/outputs/apk/release/app-release-unsigned.apk` —
  27,716,744 B, SHA-256
  `d287f51a8a035fc61cdd0a46d7f5761242f84c4cacbd7237a3fd40d69967e176`
  (`apksigner verify`: DOES NOT VERIFY, "Missing
  META-INF/MANIFEST.MF" — genuinely unsigned).
  `zipalign -c`: Verification successful.
- Source ZIP `lingguang-service-app-1.11.0-src.zip` — 263 files /
  317 entries (v1.10.0: 257 files / 317 entries). File list diffed
  against the v1.10.0 ZIP: **only additions** — 4 new test files
  (SessionInstallerTest, InstallWatchdogTest,
  ScheduledBatchSchedulerTest, ExtractorFixtureTest), 1 new fixture
  (`queryShareInfo-meizhuangdian-invalid.json`, the dead-share
  response), and `docs/emulator-runbook.md` (landed in the tree
  during this wave from the parallel emulator track, not from this
  wave's code). The two `提取报告.md` files show as
  added-in-new/dropped-in-old in a naive name diff only because
  the v1.10.0 ZIP stored their Chinese names as raw UTF-8 bytes
  without the UTF-8 flag (this ZIP stores them with the flag set);
  the files themselves are unchanged. Nothing dropped. (The ZIP's
  size, SHA-256, and file count are recorded in the delivery
  report, not here — a README that states its own ZIP's hash can
  never be self-consistent.) Credential scan over the ZIP:
  0 real secrets — only the pre-existing benign placeholders (fake
  `ya29.a` / `ya29.b` tokens in DriveAuthTest, fake
  `xxx.apps.googleusercontent.com` /
  `CLIENT.apps.googleusercontent.com` in docs, test fixtures and UI
  hints; `build.sh` reads the egress-proxy password live from
  `$https_proxy` and never writes it; the JDK default truststore
  password `changeit`; the app-private keystore password
  `"lingguang-toolkit"` in BatchService/SelfCheckActivity, unchanged
  since v1.0.0).
- Regression proof per v1.10.0 fix: (a) SessionInstallerTest 4/4
  — commit failure abandons the created session exactly once;
  (b) InstallWatchdogTest 4/4 — the guard's truth table;
  (c) ScheduledBatchSchedulerTest 3/3 — REPLACE policy, unique
  name, initial delays; (d) SyncManifestPartialTest 9/9 — the
  retry leg, including the new download-leg test that caught the
  v1.10.0 gap (see "Status — v1.11.0"). Offline extraction:
  ExtractorFixtureTest 4/4 — dead share rejected, recorded
  wanglian response parses to the full meta, offline extract of
  the real 美妆店 bundle reproduces the recorded bundle,
  ZipExport is a valid relative-path ZIP.

### NOT verified here (open — the phone test must close these)

- Install and run on a real phone (no emulator or device in this
  environment yet — the emulator track is separate and its
  runbook landed in `docs/` this wave; until it boots, the phone
  test is still the only on-device proof). In particular: the
  eight self-check steps have never run on hardware; the three
  v1.10.0 FIXED items' on-phone behaviour is now
  regression-tested on the JVM but still unproven on a phone —
  (a/b) a failed session install leaves no orphan session and the
  120 s watchdog does not fire on a rotated/destroyed activity;
  (c) changing the nightly batch time moves the next run to the
  new time; (d) a sync interrupted mid-transfer reports the exact
  failed files and the next sync retries them (they are NOT marked
  已是最新）.
- The 美妆店 share is dead upstream (SHARE_CONTENT_INVALID since
  the 2026-11-28 extraction), so a live re-extraction of that
  share can no longer be tested anywhere — the offline fixture is
  the proof that remains. The Drive live flow in particular cannot
  be end-to-end tested on this VM (no Google account sign-in
  here). The phone-test fix loop (item 1) is still open, awaiting
  user feedback; nothing was invented for it.

## Version verification — v1.10.0 (2026-11-30)

What is proven for this version, and what remains open. The rule
going forward: **each version closes its verification loop (phone
test) before the next feature wave starts.**

### Proven on the JVM (this VM)

- `./build.sh :core:test :app:testDebugUnitTest assembleDebug
  assembleRelease` — the full command did NOT complete in one
  invocation, and the record says so honestly: run 1 **FAILED**
  (`:core:test`, 259 tests, 1 failed — my own count assertion in
  `SelfCheckTest`: the real bundle fixture has 31 files, not 28,
  so 22 shippable files, not 19; fixed, no production code
  changed); run 2 was **interrupted by a VM/runtime restart** after
  the tests and the debug APK had finished (core **259/259 pass**,
  app **8/8 pass**, from the test-result XMLs left on disk; debug
  APK built 16:40); run 3 (`./build.sh assembleRelease` only)
  **BUILD SUCCESSFUL in 7m 16s** (50 actionable tasks, 7 executed,
  43 up-to-date). Test counts: **259/259 core** (251 from v1.9.0 +
  8 new: SelfCheckTest 3 — link step, material step, enriched
  sample fixture; SyncManifestPartialTest 4; SigningProviderScanTest
  1) **plus 8/8 app tests** (unchanged — no app-test changes this
  wave).
- Debug APK `app/build/outputs/apk/debug/app-debug.apk` —
  29,888,863 B, SHA-256
  `d7489041d2b5711c2d29d21c0493f4550b155a8cc378f2b2e0bd9b5ffc37f469`.
  `aapt dump badging`: package `com.lingguang.toolkit`,
  versionCode 11, versionName 1.10.0, minSdk 26, targetSdk 34,
  compileSdk 36, label 灵光打包. `apksigner verify`: v2+v3 true (v1
  false — expected at minSdk 26, same as v1.1.0–v1.9.0 debug
  builds), 1 signer. `zipalign -c`: Verification successful.
- Release APK (unsigned, parent signs post-build as in v1.0.0)
  `app/build/outputs/apk/release/app-release-unsigned.apk` —
  27,715,144 B, SHA-256
  `149b3efa92730a2eacf6cfea4daec7cfbfe8c639d65e12c375c14956e08088d2`
  (`apksigner verify`: DOES NOT VERIFY, "Missing
  META-INF/MANIFEST.MF" — genuinely unsigned).
- Source ZIP `lingguang-service-app-1.10.0-src.zip` — 257 files /
  317 entries (v1.9.0: 237 files / 296 entries). File list diffed
  against the v1.9.0 ZIP: **only additions** — 18 new self-check
  fixture files + 2 new test files; nothing dropped. (The ZIP's
  size, SHA-256, and file count are recorded in the delivery
  report, not here — a README that states its own ZIP's hash can
  never be self-consistent.) Credential scan over the ZIP:
  0 real secrets — only the pre-existing benign placeholders (fake
  `ya29.a` / `ya29.b` tokens in DriveAuthTest, fake
  `xxx.apps.googleusercontent.com` /
  `CLIENT.apps.googleusercontent.com` in docs, test fixtures and UI
  hints; `build.sh` reads the egress-proxy password live from
  `$https_proxy` and never writes it; the JDK default truststore
  password `changeit`; the app-private keystore password
  `"lingguang-toolkit"` in BatchService/SelfCheckActivity, unchanged
  since v1.0.0). One encoding quirk, same as v1.9.0: Chinese
  filenames (e.g. `提取报告.md`) are stored as raw UTF-8 bytes
  without the ZIP UTF-8 flag — a UTF-8-aware extractor recovers
  them; a POSIX-locale one shows mojibake.
- Audit results per path: see the table in "Status — v1.10.0"
  above — (a) PROVEN-OK, (b) PROVEN-OK (+ label assertion), (c)
  FIXED ×2, (d) FIXED, (e) PROVEN-OK (OAuth) + FIXED (partial
  sync), (f) PROVEN-OK, (g) PROVEN-OK. Self-check: eight steps,
  sample fixture now real-bundle-shaped (12 shippable files),
  real-bundle material step asserts 22.

### NOT verified here (open — the phone test must close these)

- Install and run on a real phone (no emulator or device in this
  environment). In particular: the eight self-check steps have
  never run on hardware; the first real-bundle self-check tap; the
  first per-APK "验证这个包" tap is unchanged from v1.9.0 but the
  self-check it leans on is new.
- The three FIXED items' on-phone behaviour: (c) a failed session
  install leaves no orphan session and the 120 s watchdog does not
  fire on a rotated/destroyed activity; (d) changing the nightly
  batch time moves the next run to the new time; (e) a sync
  interrupted mid-transfer reports the exact failed files and the
  next sync retries them (they are NOT marked 已是最新).
- The dark-mode fix (night `colorOnPrimary` #2E1065) plus the 360dp
  audit are verified only as computed ratios and layout-XML checks
  — whether the redesigned screens actually LOOK right at 360dp in
  dark mode still needs eyes on a phone. The phone-test fix loop
  (item 1) is still open, awaiting user feedback; nothing was
  invented for it. The Drive live flow in particular cannot be
  end-to-end tested on this VM (no Google account sign-in here).

## Status — v1.9.0 (2026-11-29)

Built and verified on this VM. **Install/run on a real phone is NOT
verified here** (no emulator, no device in this environment) — that step
still needs a real phone. See "What is / isn't verified" below.

v1.9.0 changes, in brief order:

- **Phone-test fix loop (P0) — still awaiting user feedback.** No
  phone feedback has arrived, so (as in every wave since v1.5.0)
  nothing was invented for it: no layout, contrast, or touch-target
  "fix" was guessed from the desktop. The 5-minute phone test from
  the v1.8.0 README (install → paste 墨痕武道 → 提取并打包 → install
  the produced APK → open) plus "look at every redesigned screen"
  is still the open item, and it is item 1 of the phone-run
  checklist below.
- **Self-check expansion (P1)** — the 自检 harness now runs against
  a REAL extracted bundle, not just the embedded sample: the
  SelfCheckActivity gains "用素材包自检…" (pick a bundle from the
  library; the same six steps run with that bundle's package name /
  version from its `_meta.json` and the active preset's targetSdk,
  the template asset follows the targetSdk, the bundle is used
  as-is and never modified, and the report is labelled with the
  bundle's name). Core `SelfCheck.run` gains a `bundleLabel`
  parameter (default "样例包", so the sample flow is unchanged).
  And the library's output rows gain a per-APK "验证这个包" action
  (core `ApkVerifier`: the same manifest / signature / alignment
  checks on ANY packaged APK on demand, with no expected values —
  "is this a well-formed signed APK?"; a file that is not an APK at
  all fails all three checks with a cause instead of throwing).
  The result shows in the row ("验证：通过/未通过 — 清单检查通过；
  签名检查通过；对齐检查通过", plus the failing check's detail) and
  is shareable as text ("分享验证"). The self-check still works
  fully offline and still uses the REAL on-device signing key.
- **UI polish round 2 (P1)** — (a) **dark-mode contrast audit**:
  every text/background color pair the app actually renders was
  computed (WCAG contrast, from the real `colors.xml` /
  `themes.xml` files) in both themes — see the table below. ONE
  real failure was found and fixed in code: the light theme sets
  `colorOnPrimary` to white, which is correct on the light primary
  #6D28D9 (7.10:1) but in dark mode the primary becomes #A78BFA
  and white text on it is only **2.72:1** — every filled button and
  the hero CTA were unreadable in dark mode. The fix is a new
  `res/values-night/themes.xml` overriding `colorOnPrimary` to
  #2E1065 (5.60:1, the standard dark-M3 pattern of dark text on the
  light dark-theme primary); `colorOnSecondary` gets the same
  treatment (#FFFBEB on #FBBF24 was 1.61:1 → #3D2A00 on #FBBF24 is
  8.22:1 — no component currently renders that pair, but it is safe
  now if one ever does). The audit is a JVM test
  (`LayoutConsistencyTest`: it parses the XML and asserts ≥ 4.5:1
  for every rendered pair), so a future palette change that breaks
  contrast fails the build. The pairs that do NOT meet 4.5:1 are
  listed in the table with the reason they are left alone (they are
  never used as text). (b) **360dp small-width clipping audit**:
  the test now asserts what CAN be checked on the JVM (no layout
  sets a fixed width over 360dp, every `@dimen` reference resolves,
  the CTA is 56dp, cards use the 20dp corner) and the README records
  what cannot be checked without a phone (whether a `wrap_content`
  row's CONTENT fits in 328dp, real touch targets). No layout file
  needed a change — the audit found no fixed width over 360dp. (c)
  **Queue/history are RecyclerViews now**: MainActivity's queue
  (was a LinearLayout rebuilt on every refresh, rows built by the
  `queueRow` function) is a `QueueAdapter` (ListAdapter + DiffUtil,
  same v1.8.0 card + status chip + action-row style, action row in
  a HorizontalScrollView so it scrolls instead of clipping at
  360dp), and `HistoryAdapter` is a ListAdapter with DiffUtil too
  (was a plain adapter rebuilt on every refresh).
- **Conflict preview v2 (P2)** — each preview line now shows the
  file's size AND both mtimes ("↑ path（本地 12 KB · 2026-11-29
  10:00 / Drive 10 KB · 2026-11-28 09:00）", core
  `PerFileConflict.PreviewLine`, pure and unit-tested). Files that
  are new on Drive (present remotely, no local copy — "new on
  Drive" means exactly that) get their own section in the conflict
  dialog, each with [用 Drive 的] (download — the merge default,
  recorded explicitly) / [这次跳过] (defer: not downloaded this
  sync, still flagged as new next time), plus a "新文件全部用 Drive
  的" bulk rule (core `PerFileConflict.bulkDriveNew`: sets REMOTE
  for exactly the new-on-Drive paths and leaves every conflicted
  file's pick untouched). The same preview now extends to
  delete-propagation plans: the confirmation dialog shows what the
  plan would do via the plan's own pure preview text (core
  `DeletePropagation.Plan.formatPreviewText` — which files deleted
  on each side, each with size + mtime, per-side totals, grand
  total, and the never-deleted conflicts; unit-tested), and
  `DeleteEntry` now carries the surviving copy's mtime.
- **Failure alerts v2 + preset v2 part 2 (P2)** — per-author alert
  threshold: GLOBAL, not per-author, by design (one number for
  every author is simpler to explain and to change, and the
  per-author case is already covered by "知道了", which silences
  that streak for good). Default 3 (the v1.8.0 behaviour),
  adjustable 2–5 in Pro settings ("失败提醒：连续失败 N 次时提醒",
  takes effect on the next run). The failure-alert notification now
  has action buttons (core `FailureAlertAck`, app
  `FailureAlertStore` + `FailureAlertReceiver`): "知道了" dismisses
  this streak's alert for good (recorded; a genuinely NEW streak
  after a success still alerts), "稍后提醒" re-alerts on the next
  scheduled run if the author is still failing (one snooze buys
  exactly one re-alert; if the author recovered the snooze lapses
  silently). Weekly digest: a WorkManager periodic job every 7
  days (`FailureDigestWorker`, scheduled alongside the daily batch
  and cancelled with it) posts ONE notification summarising the
  authors still failing, with counts — and stays silent when nobody
  is failing (core `AuthorFailureHistory.formatDigestText` returns
  null then). minVersion is now ENFORCED, not just warned (core
  `PresetIndex.enforceMinVersion`): a preset whose minVersion
  exceeds the running app is BLOCKED by default; only the explicit
  [仍要导入] override lets it through, and the override is RECORDED
  — it appears in the import dialog and in the success toast
  ("已导入预设：X（已越过最低版本要求）"). The preset diff dialog
  now shows the index entry's author + updated lines at the top
  when present (core `PresetDiff.formatText`).

- `./build.sh :core:test :app:testDebugUnitTest assembleDebug
  assembleRelease` — **BUILD SUCCESSFUL in 6m 59s** (the final run;
  an earlier run in this wave failed at `:app:compileDebugKotlin`
  on a syntax error in LibraryActivity.kt — a v1.9.0 edit had
  swallowed the `private val uninstallLauncher =` header, leaving
  an orphaned `registerForActivityResult` block; fixed, rebuilt
  clean). **251/251 core tests pass, 0 failures** (221 from v1.8.0
  + 30 new: ApkVerifierTest 4, SelfCheckRealBundleTest 2,
  PerFileConflictPreviewV2Test 5, DeletePropagationPreviewTest 5,
  FailureAlertAckTest 9, PresetMinVersionTest 5) **plus 8/8 app
  tests pass** (5 from v1.8.0 + 3 new in LayoutConsistencyTest: the
  dark-mode contrast audit, the 360dp audit, and the queue/history
  RecyclerView + ListAdapter check). Two core-test failures were
  caught and fixed during this wave before the final run (the
  ApkVerifier dead-report condition — a non-APK file now fails all
  three checks with a cause instead of throwing — and a
  DeletePropagationPreviewTest fixture that had a file missing from
  both sides). A Gradle note from the final run (not a failure):
  the daemon expired after the build for running out of JVM
  Metaspace (max heap 1 GiB, metaspace 384 MiB) — the next build
  restarts the daemon and may be slower.
- Debug APK `app/build/outputs/apk/debug/app-debug.apk` —
  29,874,993 B, SHA-256
  `2b158ad667e7e084db784511b9cb646acef94c1b65eda24f5ed7fae49f88d6e9`.
  Release APK (unsigned, parent signs post-build as in v1.0.0)
  `app/build/outputs/apk/release/app-release-unsigned.apk` —
  27,704,795 B, SHA-256
  `7da9d76d85d23ac08adfd59d89399b093b74cf5df17e9ed5a419d523cc75a2be`
  (`apksigner verify`: DOES NOT VERIFY, "Missing
  META-INF/MANIFEST.MF" — genuinely unsigned). `aapt dump badging`
  on the debug APK: package `com.lingguang.toolkit`, versionCode 10,
  versionName 1.9.0, minSdk 26, targetSdk 34, compileSdk 36, label
  灵光打包. `apksigner verify` on the debug APK: v2+v3 true (v1
  false — expected at minSdk 26, same as v1.1.0–v1.8.0 debug
  builds), 1 signer. `zipalign -c`: Verification successful.
  Copies in `dist/`: `lingguang-toolkit-1.9.0-debug.apk` and
  `lingguang-toolkit-1.9.0-release-unsigned.apk` (same hashes).
- Source ZIP `lingguang-service-app-1.9.0-src.zip` — generated from
  the exact tree that was built (including this README), same file
  set as the v1.8.0 ZIP plus the 13 new v1.9.0 files, minus
  `local.properties` and build caches/logs; nothing dropped (the
  file lists were diffed: zero files present in the v1.8.0 ZIP and
  missing here). (The ZIP's size, SHA-256, and file count are
  recorded in the delivery report, not here — a README that states
  its own ZIP's hash can never be self-consistent.) Credential scan
  over the ZIP: 0 real secrets — no `.jks` / `.keystore` / `.pem` /
  `.key` files, no passwords, API keys, or tokens; only the
  pre-existing benign placeholders (fake
  `xxx.apps.googleusercontent.com` /
  `CLIENT.apps.googleusercontent.com` in docs, test fixtures and UI
  hints; `build.sh` reads the egress-proxy password live from
  `$https_proxy` and never writes it; the JDK default truststore
  password `changeit`; the app-private keystore password
  `"lingguang-toolkit"` in BatchService/SelfCheckActivity, unchanged
  since v1.0.0).

Still deliberately NOT done (recorded, not attempted): the new
v1.9.0 flows (the self-check on a real bundle on a phone, the first
per-APK verification of a packaged APK, the first failure-alert
acknowledge/snooze tap, the first weekly digest, the first
minVersion block + override, the first Drive-new bulk rule on a
real two-phone conflict) cannot be end-to-end tested on this VM (no
Google account sign-in here, no device) — the core decisions are
unit-tested and the activities are code-reviewed, but the first real
run of each must happen on a phone. The dark-mode fix (night
`colorOnPrimary`) and the 360dp audit are verified as far as the JVM
can verify them (ratios computed from the real XML, layout widths
checked); whether the redesigned screens actually LOOK right at
360dp in dark mode still needs eyes on a phone. See "What is / isn't
verified" below.

### Dark-mode contrast audit (v1.9.0 — WCAG ratios, computed from the real XML)

AA for normal text is ≥ 4.5:1. M3's `onSurface` /
`onSurfaceVariant` defaults (#1C1B1F / #49454F light, #E6E1E5 /
#CAC4D0 dark) live in the library, not in our XML — the test
hardcodes them as documented defaults. Every pair below is asserted
in `LayoutConsistencyTest` except the two listed as not rendered.

| Pair (text on background) | Light | Dark |
|---|---|---|
| Body text (`onSurface` on `app_surface`) | 17.13 | 13.71 |
| Label text (`onSurfaceVariant` on `app_surface`) | 9.34 | 10.38 |
| Body text on `app_background` | 15.74 | 14.80 |
| Filled button (`onPrimary` on `violet_primary`) | 7.10 | **2.72 → 5.60 (FIXED: night `colorOnPrimary` #2E1065)** |
| Violet card title (`violet_on_container` on `violet_container`) | 11.19 | 9.23 |
| Gold card title (`gold_on_container` on `gold_container`) | 11.22 | 8.36 |
| Status success chip (fg on bg) | 4.57 | 5.23 |
| Status warning chip (fg on bg) | 4.51 | 8.97 |
| Status error chip (fg on bg) | 5.30 | 5.84 |
| Status info chip (fg on bg) | 5.49 | 5.78 |
| Status success text on surface | 5.02 | 10.16 |
| Status warning text on surface | 5.02 | 10.60 |
| Status error text on surface | 6.47 | 6.40 |
| Status info text on surface | 6.70 | 6.96 |
| Secondary text (`onSecondary` on `gold_secondary`) | 3.56 (not rendered — no component puts `onSecondary` text on a secondary background; light theme left as-is) | **1.61 → 8.22 (FIXED preventively: night `colorOnSecondary` #3D2A00)** |

Not rendered as text, left alone (listed, not fixed): `gold_bright`
#F2A007 on white is 2.14:1 and `gold_secondary` #B97E0B on white is
3.47:1 — neither is ever used as a text color (a grep over the app
sources finds no `colorTertiary` / `gold_secondary` text usage; the
gold is only ever a container / accent). The divider still uses
`android.R.color.darker_gray` at 0.35 alpha — decorative, not text.

### 360dp clipping audit (v1.9.0 — what the JVM can and cannot check)

Checked on the JVM (in `LayoutConsistencyTest`, all passing): no
layout XML sets a fixed `layout_width` over 360dp (the narrowest
common phone width); every `@dimen` reference in a layout resolves
in `dimens.xml`; the CTA is 56dp tall; cards use the 20dp corner;
the queue's action row is inside a HorizontalScrollView. No layout
file needed a change — the audit found no fixed width over 360dp.
The queue/history migration to RecyclerView + ListAdapter is part
of the same item (DiffUtil rebinds only changed rows).

NOT checkable without a phone (needs eyes on hardware, added to the
phone-run checklist): whether a `wrap_content` row's CONTENT fits
in 328dp of content width (360 − 2×16 padding) — the four help
buttons in one row (入门教程 / 常见问题 / 兼容性检查 / 自检), the
preset + save-preset row, the three share/install buttons in the
result card, and long bundle names in library rows; real touch
targets (the 56dp CTA is by construction, the small action buttons
are not measured); and dark-mode rendering at 360dp.

## Status — v1.8.0 (2026-11-29)

Built and verified on this VM. **Install/run on a real phone is NOT
verified here** (no emulator, no device in this environment) — that step
still needs a real phone. See "What is / isn't verified" below.

v1.8.0 changes — this wave's TOP priority is the UI redesign (the user
said the UI was garbage: "你这个东西简直太垃圾了，这UI"), then the
four items from the original v1.8.0 brief, in order:

- **UI redesign — UiKit 2.0 (P0, the big one)** — honest diagnosis:
  every screen was a stack of default gray Buttons in programmatic
  LinearLayouts; v1.1.0's "Material 3" was mostly a color change, the
  structure never changed — that is why it looked cheap. Rebuilt
  properly, Views only (no Compose rewrite): a real design system in
  one place (`UiKit.kt` + `res/values/styles.xml` + `dimens.xml` +
  semantic status colors in `colors.xml` / `values-night/colors.xml`
  that are intentional in dark mode, not inverted) — MaterialCardView
  cards (20dp corners, real elevation), MaterialButton filled / tonal /
  outlined / CTA (56dp pill), choice Chips, LinearProgressIndicator,
  MaterialToolbar app bars with back, a display/headline/title/section/
  body/label type scale, an 8dp spacing grid, 16dp screen padding,
  violet #6D28D9 primary + gold accent (the icon's palette), and
  green/amber/red/blue status colors used the same way everywhere.
  **Main screen restructured**: toolbar with logo + name, a segmented
  简便/专业 control (MaterialButtonToggleGroup), ONE hero card in
  Simple mode (headline + paste field + one big full-width 提取并打包
  CTA), Pro mode keeps the same hero plus the pro settings split into
  titled sub-cards (打包设置 / 输出与权限 / 工具 / 自动检查 /
  定时批量） with targetSdk/orientation/concurrency as Chips instead
  of RadioGroups, and bottom navigation (首页 / 素材库 / 已安装 /
  同步） replacing the "open activity" button pile (LibraryActivity
  and DriveSyncActivity carry the same nav; deep screens — profile,
  preview, logs, tutorial, FAQ, compat, self-check — are pushed
  screens with an app bar + back). **Lists are real lists**: library
  bundle/installed/output rows, queue jobs, profile apps and history
  are cards with cover thumbnails where they exist, status chips
  （可更新 / 已是最新 / 签名不一致 / 完成 / 失败）, and horizontally
  scrollable action rows (seven tiny buttons in one row used to clip
  on narrow screens). **States designed, not blank**: empty states
  (icon + one line + hint) for history, queue, bundles, outputs and
  installed apps; a real progress indicator while self-check runs.
  13 new Material vector icons (no emoji as UI icons). No feature
  changed, no API changed, no behavior changed — presentation and
  navigation structure only. A JVM layout-consistency smoke test
  (`app/.../LayoutConsistencyTest.kt`, plain JUnit — no Robolectric,
  no new framework) checks that every id MainActivity binds exists in
  the layout, every @drawable/@string in the main layout exists, the
  UiKit 2.0 styles exist, the bottom-nav menu has all four sections,
  and the status colors exist in light + dark.
- **On-device verification harness "自检" (P1)** — the phone proves
  the packager works, offline: `core/apk/SelfCheck.kt` runs six timed
  steps (sample bundle ready → package with the embedded shell
  template (v1.12.0: the source-built shell, not the old SQ binary)
  → manifest check → signature check → alignment check → install
  session dry run), each catching its own exceptions and reporting
  the exact cause ("ClassName: message"); a failed step's dependents
  report "前一步失败，未执行" instead of crashing. The sample bundle
  ships in `assets/selfcheck/` (index.html + base.js + _meta.json,
  _meta.json never ships in the APK). `SessionInstaller.dryRun`
  creates a PackageInstaller session, streams the APK in, then
  abandons it — NEVER commits, nothing installs. `SelfCheckActivity`
  runs it on a background thread with the REAL on-device signing key
  (the same key production packaging uses), shows one card row per
  step with a 通过/失败 chip, and shares the report as text. The
  entry point is a 自检 button on the main screen.
- **Sync conflict preview for per-file picks (P1)** — the conflict
  dialog now shows, above the apply button, what the current picks
  would do ("应用后：上传 N 个文件（大小），下载 M 个文件（大小），
  待定 K 个；合并后共 Z 个文件" + one line per file: ↑ upload / ↓
  download / ？ deferred). It refreshes on EVERY pick change from the
  manifests already cached in the dialog — the preview is pure
  (`PerFileConflict.preview`, unit-tested), so flipping a pick never
  re-runs a diff or a Drive fetch. `DriveSync.IncrementalResult`
  carries the three manifests for the BOTH-conflict return.
- **Scheduled-batch failure alerts (P1)** — when an author JUST
  reaches 3 consecutive failures, one notification fires ("作者 X
  已连续失败 3 次", with the last error, opening that run's log);
  a streak that stays at 3+ never re-alerts, and a success resets the
  streak so the next 3-streak alerts again. Core rule is
  `AuthorFailureHistory.newlyAtThreshold` (unit-tested: 2→3 alerts,
  3→4 does not, fresh 0→3 alerts, reset then re-reach alerts,
  threshold parameter respected). The worker now loads the history
  once, accumulates, and saves once (same data as before).
  Notifications denied → silent return (the in-app failure dashboard
  already shows it).
- **Preset index v2 follow-ups (P2)** — index entries gain `author`
  and `updated` (optional strings, parsed exactly like description:
  null counts as absent, non-string → invalid entry listed with the
  reason "作者不是字符串" / "更新时间不是字符串"). The index list
  shows name + description + 作者/更新/最低版本 lines, and tapping
  an entry whose minVersion exceeds the running app warns first
  ("这个预设要求应用版本 vX 以上，当前是 vY…") with [仍要导入] /
  [取消] (core `PresetIndex.minVersionCheck`, unit-tested). The
  add-index dialog mentions the new fields; the User-Agent is now
  `lingguang-toolkit/1.8.0`.

Item 1 (phone-test fix loop) is SKIPPED this wave — no user feedback
has arrived yet; it stays open as "awaiting user feedback". No fixes
were invented for it.

Still deliberately NOT done (recorded, not attempted): the redesigned
UI has NOT been seen on a real phone (no emulator/device here — the
layout-consistency test only checks that ids/drawables/strings/styles
line up; it cannot see clipping, contrast, or touch targets), and the
new v1.8.0 flows (the self-check run on a phone, the first failure
alert, the first minVersion warning, the conflict preview on a real
two-phone conflict) cannot be end-to-end tested on this VM (no Google
account sign-in here, no device) — the core decisions are unit-tested
and the activities are code-reviewed, but the phone-run checklist
must include "look at every redesigned screen" (main in both modes,
library both tabs, installed tab, sync, profile, preview, self-check,
compat, tutorial, logs) plus the first self-check run and the first
failure alert. See "What is / isn't verified" below.

## Status — v1.7.0 (2026-11-29)

Built and verified on this VM. **Install/run on a real phone is NOT
verified here** (no emulator, no device in this environment) — that step
still needs a real phone. See "What is / isn't verified" below.

v1.7.0 changes (the next wave after v1.6.0's update prompts,
cert-mismatch reinstall, auto-merge + sync history, retry-failed-only,
preset indexes + versioning):

- **Per-file conflict resolution UI (P0)** — the manual sync screen no
  longer offers only one whole-sync three-way choice for a
  both-sides-changed sync: it now lists the conflicted files
  INDIVIDUALLY, each with its own [用本地的] / [用 Drive 的] pick
  (sizes + mtimes shown per side; same-mtime/different-SHA files are
  flagged "时间相同、内容不同，必须你选一边"), plus [全部用本地的] /
  [全部用 Drive 的] shortcuts. The decision logic is a pure core
  function (`core/drive/PerFileConflict.kt`, unit-tested): inputs are
  the file's local/remote/last-synced manifest entries; output is the
  chosen side per file plus the resulting merged manifest; a file the
  user picks neither side for stays deferred — it is never silently
  resolved, and the merged manifest keeps it at its last-synced state
  so the next sync still flags it. The whole-sync buttons are kept
  below the list for when one choice fits everything. Sync history
  gained a detail view: tapping a history event opens its full file
  list (which files changed, direction, sizes — `SyncHistory` already
  carried the full list; the list screen only showed one-line
  summaries).
- **Batch reinstall-all for cert-mismatch apps (P1)** — [更新全部] now
  also covers cert-mismatch apps: `ReinstallPlan.planAll` (core,
  unit-tested) plans a reinstall per mismatched app (same inputs as
  `UpdateAll.plan`, so an app is covered by exactly one plan), all
  mismatched apps are packaged first, then the chain runs uninstall →
  install PER APP (one app fully done before the next starts), with a
  single data-loss warning up front listing every app about to be
  uninstalled. Installs now go through **PackageInstaller sessions**
  (`SessionInstaller.kt`): create a session, stream the APK bytes in,
  commit with an IntentSender, and read the definitive install result
  from the session callback (STATUS_SUCCESS vs the exact failure
  status/reason, e.g. STATUS_FAILURE_INCOMPATIBLE) instead of relying
  on ACTION_VIEW's resultCode, which is unreliable. If sessions are
  unavailable on the device, the exact cause is logged and ACTION_VIEW
  runs as the fallback (and the summary says the resultCode is
  unreliable). A session whose callback never arrives is treated as
  abandoned after 120 s so a chain can never stall forever. Every
  install outcome (success / exact session failure / fallback cause)
  is logged into the packaging job's per-job log (JobLogStore).
- **Scheduled-batch failure dashboard (P1)** — per-author failure
  history (core `jobs/AuthorFailureHistory.kt`, unit-tested,
  persisted as JSON in `files/author-failure-history.json`): for each
  followed author, consecutive failures, total failures, the last
  error (with its cause), and the last failure/success times. The
  run-log viewer shows it as a "失败" section per author. Auto-retry
  of failed authors at the next scheduled run: an opt-in setting
  (default OFF, switch in Pro settings) — when ON, the next scheduled
  run re-checks transient-failed authors first (before the normal
  due-author pass), reusing `BatchRetry`'s transient/permanent
  classification so permanent failures are never retried. Run-log
  export to Drive: a button on each run's row uploads that run's log
  file to the user's Drive backup folder (reusing DriveSync's upload
  path — `DriveSync.uploadLogFile`); if Drive is not set up, it says
  so and offers the existing share-as-text.
- **Preset discovery v2 (P2)** — the default index list ships EMPTY
  with an "add an index link" entry (user-pasted only, NOTHING
  invented — same as v1.5.0's discovery list). Index format v2:
  entries gain `description` (string, optional) and `minVersion`
  (integer, optional, default 1) on top of v1.6.0's {name, url};
  v1-format indexes (no new fields) still parse. `PresetIndex.kt`
  validation covers the v2 fields (description must be a string,
  minVersion a non-negative integer; invalid entries listed and
  skipped, never silently dropped — unit-tested, including the
  null-counts-as-absent case). Preset diff view: before applying an
  imported preset, the confirm dialog shows WHAT CHANGES vs the
  active preset (targetSdk, orientation, concurrency, icon choice,
  package prefix — each field marked 相同 / → 新值； core
  `jobs/PresetDiff.kt`, unit-tested), and the preset is only applied
  on confirm.
- **Cross-cutting: exact failures with causes in the per-job log** —
  wherever a step can fail on-device, the log now carries the
  exception class + message, not a bare message: BatchService job
  failures, scheduled-batch author-check failures, Drive sync
  failures (which also land in the sync history as failed events),
  and install outcomes (exact PackageInstaller status/reason).

Item 1 (phone-test fix loop) is SKIPPED this wave — no user feedback
has arrived yet; it stays open as "awaiting user feedback". No fixes
were invented for it.

Still deliberately NOT done (recorded, not attempted): the new v1.7.0
flows (per-file conflict picks on a real two-phone conflict, the
reinstall-all chain, the first PackageInstaller session install, the
failed-first run, the Drive run-log export, the preset diff) cannot be
end-to-end tested on this VM (no Google account sign-in here, no
device) — the core decisions are unit-tested and the activities are
code-reviewed, but the first real per-file resolution, the first
session install, the first failed-first run, and the first Drive
export must happen on a phone. See "What is / isn't verified" below.

## Status — v1.6.0 (2026-11-29)

Built and verified on this VM. **Install/run on a real phone is NOT
verified here** (no emulator, no device in this environment) — that step
still needs a real phone. See "What is / isn't verified" below.

v1.6.0 changes (the next wave after v1.5.0's sync progress, delete
propagation, batch hardening, update badges, card templates, preset
discovery):

- **Installed-apps: proactive update prompts + cert-mismatch
  one-tap reinstall** — when a new bundle lands (after an
  extract/package job completes — BatchService's job-completion path)
  for an app that is already installed on the phone, the app posts a
  notification "N 个应用可更新" that opens the library's 已安装 tab /
  更新全部并安装 flow (`UpdatePromptNotifier.kt`). It uses the v1.3.0
  POST_NOTIFICATIONS pattern (requested when enabling; if denied,
  the updatable count shows in-app only — the v1.5.0 tab badge
  already does this). A Pro setting turns the prompts on/off
  (default ON, switch in Pro settings). Cert mismatch: the 已安装
  tab rows and the bundle rows now offer 卸载重装. It shows a
  confirmation dialog stating PLAINLY that uninstalling deletes the
  app's data ("卸载会清除该应用的数据，无法恢复"), then packages
  the new APK FIRST (same package name, versionCode per
  UpdateFlow.decide) and only then chains uninstall intent → (on
  result) install intent of the new APK — reusing the ChainedInstall
  chaining pattern (one intent at a time, failures named, never
  silently skipped; if the uninstall is cancelled the old app stays
  and nothing is installed; if the install then fails, the status
  says so and points at the packaged APK in the outputs). The
  reinstall plan is a pure function in
  `core/library/ReinstallPlan.kt` (unit-tested: bundle-newer →
  bundle versionCode, stale bundle → installed + 1, no bundle →
  skip, matching cert → plain update, no reinstall).
- **Drive sync: auto-merge for auto-sync + sync history** — the
  auto-sync-after-job path no longer stops on a both-sides-changed
  conflict: it applies the per-file merge (newer-mtime wins) instead
  (core `drive/AutoMerge.kt`, unit-tested). It STILL never
  auto-deletes — deletions only happen through the manual
  delete-propagation confirmation from v1.5.0. Conflicts the merge
  cannot resolve (same mtime, different SHA) are left for the manual
  screen and logged (the merged manifest keeps them at their
  last-synced state so the next sync still flags them). Manual sync
  is unchanged: it still stops and shows the three-way conflict
  dialog. A sync-history view is added: the last 50 sync events
  (which files changed, when, in which direction up/down, plus
  merges and conflicts deferred), stored locally as JSON in
  `files/sync-history/` (`SyncHistoryStore`, core record in
  `drive/SyncHistory.kt`, unit-tested), written by BOTH manual and
  auto syncs, viewable from the sync screen ("查看同步历史") and
  shareable as text.
- **Scheduled batch: retry failed only + richer notifications** —
  a run-log detail screen now offers "仅重试失败的": it re-runs ONLY
  the failed authors/apps from that run (pure selection in
  `core/jobs/BatchRetry.kt`, unit-tested — successes are never
  re-run; an app failure under a failed author is covered by that
  author's re-check). Per-author retry with backoff inside the
  worker: 2 retries, exponential backoff (30s then 2min) when an
  author's re-check fails transiently; a permanent failure (4xx,
  bad link) fails fast without retries (`BatchRetry.isTransient`,
  unit-tested). The retry attempts are recorded in the run log
  (AuthorCheck.attempts, shown in the detail text; AppFailure now
  also carries the share URL so a failed app can be re-enqueued).
  The summary notification now carries an action that opens the run
  log directly (PendingIntent to ScheduledBatchLogActivity for that
  run id). POST_NOTIFICATIONS denied → the run still happens and
  the log is saved in-app (unchanged graceful degradation).
- **Preset discovery: index files + versioning** — a second
  discovery source in 发现预设： a user-pasted preset-index JSON
  (paste a URL to an index file; fetched over OkHttp; validated).
  Index format: `{"presets": [{"name": "...", "url":
  "https://...preset.json"}, ...]}` — every entry must have a
  non-blank name and a valid http(s) URL; invalid entries are LISTED
  on screen and skipped, never silently dropped (core
  `jobs/PresetIndex.kt`, unit-tested, including the 5-bad-entries
  case). Tapping an index entry imports that preset with the same
  validator as URL import and shows it before applying. A `version`
  field (integer, default 1) is added to the preset JSON codec
  (backward compatible: presets without the field decode as version
  1; `describe` now shows the version). On import, if a preset with
  the same name already exists with a HIGHER version, the app warns
  before overwriting ("已有更新的版本 vX，确定用 vY 覆盖吗？") and
  only overwrites on confirm; same-or-newer version imports without
  the warning (core `PresetGallery.importDecision`, unit-tested).

Item 1 (phone-test fix loop) is SKIPPED this wave — no user feedback
has arrived yet; it stays open as "awaiting user feedback". No fixes
were invented for it.

Still deliberately NOT done (recorded, not attempted): the new v1.6.0
flows (update-prompt notification, the uninstall → install chain, the
auto-merge on a real two-phone conflict, the retry-only run, the
preset-index fetch) cannot be end-to-end tested on this VM (no Google
account sign-in here, no device) — the core decisions are unit-tested
and the activities are code-reviewed, but the first real prompt, the
first real reinstall, the first auto-merged sync, the first retry-only
run, and the first index import must happen on a phone. See "What is
/ isn't verified" below.

## Status — v1.5.0 (2026-11-29)

Built and verified on this VM. **Install/run on a real phone is NOT
verified here** (no emulator, no device in this environment) — that step
still needs a real phone. See "What is / isn't verified" below.

v1.5.0 changes (the next wave after v1.4.0's incremental sync,
nightly batch, installed-apps tab, preview + app card, preset gallery):

- **Sync progress + opt-in delete propagation** — the sync screen now
  shows per-file progress while a sync runs (current file name, count
  e.g. 3/12, bytes uploaded/downloaded so far) and a 取消 button that
  aborts the sync cleanly: the in-flight upload is aborted mid-stream
  (the partial upload is discarded, never a half file on Drive), a
  download cancelled mid-stream is never written locally, files that
  already finished stay synced, and the local last-synced manifest is
  updated ONLY for the completed files — the next sync continues where
  this one stopped. `DriveSync.syncNow()` takes a progress callback
  (file, index, total, bytesDone, bytesTotal) and a cancellation
  check; the auto-sync-after-job path keeps working with no callback
  (and never deletes — see below). Delete propagation is a new setting
  in the sync screen, OFF by default: when ON, the next sync deletes
  the other side's copy of a file deleted on one side — but only after
  a confirmation dialog lists exactly what will be deleted on each
  side (file names + sizes) with [确认删除] / [取消]. The decision is
  a pure function in `core/drive/DeletePropagation.kt` (unit-tested):
  local-only deletion → delete on Drive, remote-only deletion →
  delete locally, deleted on both sides → no action, modified on one
  side + deleted on the other → conflict (no deletion, reported);
  setting OFF → empty plan. Only real files propagate (bundles/ +
  profiles/) — the presets/history/authors/settings blobs are settings
  snapshots and are never deleted by a sync.
- **Scheduled batch hardening (Pro)** — a new "仅 Wi-Fi 且充电时"
  option in Pro settings: when on, the WorkManager job requires
  NetworkType.UNMETERED + charging (when off, the v1.4.0 rule applies:
  unmetered-only by default, metered only via "任何网络都可运行");
  changing the option re-schedules the worker, and the worker
  double-checks the network + charging state at runtime
  (BatteryManager). A 立即运行 button runs the same worker one-shot
  (same run logic, same constraints; the run log says 手动）. Every
  run now writes a structured per-run detail log (which authors were
  checked, which apps were new, which packaged, which failed and why,
  start/end time, duration — core `jobs/ScheduledBatchRunLog.kt`,
  unit-tested for build/parse/summary counts) to
  `files/scheduled-batch-logs/` (last 20 runs kept), viewable from Pro
  settings (list screen with one-line summaries, tap for detail) and
  shareable as text.
- **Installed-apps: update badges + chained install** — the 已安装 tab
  now carries the updatable count ("已安装 (3 可更新)") computed from
  the same UpdateAll plan as the list (cert-mismatch apps are excluded
  from the count and keep the uninstall-first warning). [更新全部并安装]
  packages all due updates and then chains the install intents one
  after another — each install returns before the next starts, and
  failures (user declined / install error / packaging produced no
  APK) are named in the end summary, never silently skipped. The
  chaining plan (ordered APK list, skip rules) is a pure function in
  `core/library/ChainedInstall.kt` (unit-tested); the activity stages
  each APK into cacheDir and shares it via FileProvider, so it works
  whether the packaged APK landed in private storage, Downloads, or
  SAF.
- **App-card templates + preset discovery** — three card styles
  (深色 / 浅色 / 极简） selectable in the PreviewActivity share flow,
  each a distinct background/text treatment of the same composed view
  (cover + name + version + size + package); the choice is remembered.
  The style inputs are a pure core model
  (`core/library/AppCardModel.kt`, unit-tested: all fields present per
  style, styles visibly distinct, the dark style is the v1.4.0 card
  unchanged). The preset picker gains "发现预设": the four built-in
  presets' own JSON export as the first entries (exported through the
  existing `PackagingPreset.toJson` codec, bundled locally — no
  external dependency, no invented URLs), then preset links the user
  added (starts empty, "添加预设链接" pastes a URL, persisted in
  SharedPreferences). Tapping an entry imports it with the same
  validator as URL import and shows the preset before applying.

Item 1 (phone-test fix loop) is SKIPPED this wave — no user feedback
has arrived yet; it stays open as "awaiting user feedback".

Still deliberately NOT done (recorded, not attempted): the Drive
incremental sync's live flow, the nightly batch, the chained install,
and the delete-propagation confirmation cannot be end-to-end tested on
this VM (no Google account sign-in here, no device) — the progress /
cancel / delete-plan / run-log / chaining logic is unit-tested at the
core level and code-reviewed, but the first real sync, the first
scheduled run, and the first chained install must happen on a phone.
See "What is / isn't verified" below.

## Status — v1.4.0 (2026-11-29)

Built and verified on this VM. **Install/run on a real phone is NOT
verified here** (no emulator, no device in this environment) — that step
still needs a real phone. See "What is / isn't verified" below.

v1.4.0 changes (the next wave after v1.3.0's re-check, updates, cloud
sync, preset sharing):

- **Drive sync hardening — incremental sync** — the backup is no
  longer one whole ZIP per sync. A per-file manifest
  (`sync-manifest.json`: relative path + SHA-256 + size + mtime for
  the same backup set DriveBackup zips) lives in the Drive backup
  folder next to the per-file uploads (folders mirror `bundles/` /
  `profiles/`), and a copy of the last-synced manifest is kept
  locally. Each sync diffs local vs remote vs last-synced and
  uploads/downloads ONLY the files whose SHA-256 differs. When both
  sides changed since the last sync, the sync stops and the screen
  shows both timestamps/sizes with three choices: [用 Drive 的] /
  [用本地的] / [合并：保留两边的新文件] (per-file newer-mtime wins).
  The manifest-diff + conflict-decision + merge logic is pure Kotlin
  in `core/drive/SyncManifest.kt` (unit-tested); the OAuth flow is
  unchanged (same client ID + PKCE — see `docs/drive-sync-setup.md`,
  updated for the incremental flow + conflict + legacy-ZIP
  migration). A v1.3.0 whole-ZIP backup is migrated on first sync
  (empty local set → restore it, then re-upload per-file; non-empty
  local set → conflict prompt). Deletions are never applied by a
  sync — a file deleted on one side is left alone on the other.
  Auto-sync after a job now uses the incremental sync too, and never
  picks a conflict side by itself.
- **Scheduled batch (Pro)** — a WorkManager daily job at a chosen
  time (default 02:00, time picker in Pro settings): re-checks every
  followed author whose last check is older than their own re-check
  interval (same rule as the 15-min re-check — core
  `jobs/ScheduledBatch.kt`), extracts any new apps, packages them
  with the active preset (via the same BatchService queue, so the
  download-concurrency setting applies), and posts ONE summary
  notification ("X 个新应用，Y 个已打包，Z 个失败"). The WorkManager
  constraint is UNMETERED by default — it must NOT run on metered
  data unless the user enables "任何网络都可运行" (the worker
  double-checks at runtime). POST_NOTIFICATIONS handling matches the
  v1.3.0 pattern: requested when enabling, and when denied the run
  still happens and the summary is saved in-app (shown in Pro
  settings).
- **Installed-apps management** — the library gains a 已安装 tab
  listing installed `com.flashapp.*` apps (PackageManager): name,
  installed version/versionCode, [打开] (launch), [卸载] (uninstall
  intent), and [更新全部] (packages the newest bundle for each
  installed app that has a newer one — same package + same key,
  `UpdateFlow.decide`'s versionCode rule, core
  `library/UpdateAll.kt`; up-to-date apps are never re-packaged, and
  a cert mismatch shows the same uninstall-first warning as v1.3.0's
  update flow).
- **Pre-install preview + shareable app card** — the preview now
  shows the exact packaging settings it stands for (targetSdk /
  orientation / package name / version / size) so the user sees the
  bundle as it will be packaged, with [打包这个应用] (same preset)
  and [分享应用卡片]: cover + name + version + size + package name
  composed into one PNG from a View measured/laid out off-screen
  (`AppCard.kt`) and shared via the share sheet. Reachable from the
  result card and from each library bundle row (new 预览 button).
- **Built-in preset gallery + link import** — the preset picker now
  lists the four built-in presets alongside the user's saved ones:
  极速 (concurrency 16, targetSdk 28, portrait), 最兼容 (targetSdk
  28, portrait, cover icon), 横屏大屏 (landscape, targetSdk 34),
  老年机 (targetSdk 28, portrait, cover icon) — each with a one-line
  description of what it sets. Applying a gallery preset never
  writes to the user's saved presets (only the active name is
  remembered; a user preset of the same name wins). 导入预设… now
  offers 从链接导入…: the JSON is fetched over OkHttp, validated
  with the SAME codec as file import
  (`PresetGallery.parsePresetFromText` — `PackagingPreset.fromJson`
  plus targetSdk ∈ {28,34,35,36}, known icon choice, valid package
  prefix), and the preset's settings are shown on screen before
  applying.

Still deliberately NOT done (recorded, not attempted): the Drive
incremental sync's live flow cannot be end-to-end tested on this VM
(no Google account sign-in here) — the manifest diff, conflict
decision, merge plan, and per-file upload/download plumbing are
unit-tested at the core level and code-reviewed, but the first real
sync must happen on a phone. See "What is / isn't verified" below.

## Status — v1.3.0 (2026-11-29)

Built and verified on this VM. **Install/run on a real phone is NOT
verified here** (no emulator, no device in this environment) — that step
still needs a real phone. See "What is / isn't verified" below.

v1.3.0 changes (the next wave after v1.2.0's breadth/speed/professional
push — re-check, updates, cloud sync, preset sharing):

- **Followed-author auto re-check (Pro)** — WorkManager periodic work
  (per-author interval, 15 min minimum — the WorkManager floor; choices
  15/30/60/180/720/1440) re-fetches each followed author's profile and
  posts a notification when a NEW app appears (contentId compare
  against the last snapshot, `core/extract/Recheck.kt`). The first check
  after following seeds silently — an author's existing apps never
  trigger a notification. Master switch + interval picker in the Pro
  card; following/unfollowing schedules/cancels that author's work.
  **POST_NOTIFICATIONS (Android 13+) is requested when the user
  enables auto re-check; if denied, the worker still updates the
  snapshot and new apps show as NEW badges in the app — no push.**
- **Packaged-app update flow** — the library shows, per bundle,
  installed version vs new bundle version, and an 更新 button when the
  bundle is newer. It packages with the SAME package name as the
  installed app and the SAME on-device signing key, so Android accepts
  it as a clean update install (no uninstall). versionCode rule:
  resolved = bundle versionCode when higher, else installed + 1
  (`core/library/UpdateFlow.kt`). If the installed app's signing cert
  differs from the toolkit's key, the row warns that the update will be
  refused and the user must uninstall first.
- **In-app Drive sync (Pro)** — the app itself syncs bundles +
  profiles + presets + history + followed authors + settings to the
  user's Google Drive (Drive v3 REST over OkHttp, OAuth2 + PKCE, no
  Google API client libraries, no google-services.json). Manual sync
  button + optional auto-sync after each completed job. The backup is
  one manifest ZIP (`lingguang-toolkit-backup.zip`) in the user's own
  backup folder ("灵光打包备份", created on first sync, or a folder ID
  the user pastes). **Setup needed (one-time, ~5 min): the user creates
  an Android OAuth client ID in Google Cloud Console (package
  com.lingguang.toolkit + the install's SHA-1) and pastes it into the
  app — see `docs/drive-sync-setup.md`.** No account, client ID, or
  folder is hardcoded. Scope is `drive.file` (the app only sees files
  it created itself); tokens live in EncryptedSharedPreferences. If
  Drive is not set up, the same full-set backup ZIP is available
  locally (export/restore in the library and the sync screen) — Drive
  is an extra location, not a requirement.
- **Preset sharing + per-app package-name editing (Pro)** — preset
  picker gains 分享当前预设 (JSON via the system share sheet) and
  导入预设… (validates the JSON, rejects anything that isn't a preset).
  The package-name field in Pro now uses one shared validator
  (`core/jobs/PackageNameValidator.kt`: ≥2 lowercase segments, no
  clash with the service app's own package or the template prefix);
  the same validator runs in the batch service, so a bad override
  fails the job instead of silently packaging under another name.
- **Scoped-storage rough edges** — the outputs file view now falls
  back to MediaStore.Downloads (RELATIVE_PATH `Download/灵光打包/`)
  when the Downloads folder is unreadable via File without the
  all-files grant, and says so in the empty-state hint instead of
  silently showing nothing.

Still deliberately NOT done (recorded, not attempted): the Drive sync
live OAuth flow cannot be end-to-end tested on this VM (no Google
account sign-in here, no device) — the PKCE math, token parsing, and
backup ZIP round-trip are unit-tested, the browser redirect plumbing is
wired, but the first real sign-in must happen on a phone. See
"What is / isn't verified" below.

## Status — v1.2.0 (2026-11-29)

Built and verified on this VM. **Install/run on a real phone is NOT
verified here** (no emulator, no device in this environment) — that step
still needs a real phone. See "What is / isn't verified" below.

v1.2.0 changes (the user asked for breadth, speed, and professionalism —
"功能不够丰富" / "速度还这么慢，不够批量不够专业需求" / "有两种需求，
一个是简便想自己留着玩的普通用户，还有就是大规模制造应用的专业用户"):

- **Dual mode** — one-tap switch in the top bar （简便 / 专业）,
  persisted in SharedPreferences, default 简便. 简便模式 is one screen:
  paste + one big 提取并打包 button + progress + result; no presets,
  no targetSdk, no concurrency, no queue, no logs visible. 专业模式 has
  everything else in one place. Switching never loses jobs or history.
  First launch opens in Simple mode with the 3–4 screen tutorial; a
  one-time "你是批量做应用的？试试专业模式" hint appears for users who
  paste multiple links or open a profile link.
- **Tutorials + FAQ** — in-app first-run tutorial (4 swipeable pages,
  brand drawables only), permanent 入门教程 entry, 常见问题 (link
  formats, unknown-sources install, signature-mismatch uninstall-first,
  extraction/packaging failures), and `docs/video-guides.md`: shot-by-shot
  scripts + narration for 3 videos (60–90s each) for the user's
  video-generation account (this account cannot generate video).
- **Multi-target packaging** — packaged APK targetSdk selectable as
  28 (default, max compatibility) / 34 / 35 / 36. One source-built
  shell APK per target is embedded as an asset (`shell/`, Kotlin +
  WebView; `./build.sh build-shell-templates` rebuilds all four from
  source — see `docs/shell-spec.md`); the Kotlin packager picks the
  variant. The old binary templates (apktool-rebuilt `SQ.apk`/`H.apk`,
  `tools/build_template_variants.py`) are retired; the 8 old APKs are
  kept as fallback reference in `shell/legacy-templates/`. 36 is
  labelled 需真机验证 (back-button migration implemented in the
  shell's `OnBackInvokedCallback` path, NOT verified on a real
  Android 16 device). The service app itself stays at targetSdk 34.
- **Orientation choice** — portrait vs landscape; the packaged APK's
  `android:screenOrientation` is set by AXML surgery on the launcher
  activity (`com.template.lingguang.PlayerActivity`) and verified by
  badging. There is one shell template per targetSdk (no `-h`
  variants: the old H template differed from SQ only in the
  `whole`/`level` meta-data, and the shell always enters immersive
  fullscreen).
- **Device compatibility** — in-app 兼容性检查 screen (Android version,
  system WebView version, screen size/density, green/amber/red verdict
  per item with advice) + the same checks as a pre-flight warning (not
  a block) before packaging. See the compatibility table below.
- **All-files access (P0)** — `MANAGE_EXTERNAL_STORAGE` (API 30+:
  Settings intent + onResume re-check; below 11: runtime storage
  permissions). Unlocks: output-folder chooser (default
  Downloads/灵光打包）, importing a local bundle folder/ZIP, and an
  outputs file view. SAF is the fallback when the permission is denied.
  Play-policy note: a Play declaration would be needed if this app were
  ever published on Play; it is sideloaded, so none is filed.
- **One-tap combined flow** — 提取并打包 is the primary button: extract
  then immediately package, one progress chain, one result card with
  both ZIP + APK actions. **Share-intent** — `ACTION_SEND` (text/plain)
  opens the toolkit with the link filled in and auto-cleaned (was
  already registered in v1.1.0; now it starts the one-tap flow).
- **Real batch** — a proper job queue (`core/jobs/JobQueue.kt`, pure
  state machine) driven by a foreground service (`BatchService`,
  progress notification + cancel): extracts run up to 2 in parallel,
  packages serialised, pause/resume/cancel per job and for the whole
  queue, individual retry of failed jobs, batch summary report
  (X succeeded / Y failed, each failure with its reason, total time,
  total size, shareable). Jobs survive the screen going off.
- **Profile homepage = first-class feature** — dedicated author screen
  (avatar, name, fans, app count, cover thumbnails, per-item extract +
  package state), 全部提取 + 全部打包， full skill parity on export
  (`apps.json` with `rawCard`, 灵光闪应用链接清单.md, `apps.csv`,
  `index.html`, `covers/`, whole profile package as one ZIP), and saved
  authors with NEW-app detection on revisit (contentId compare).
- **Bundle library** — all extracted bundles (name, size, date) with
  search, open/preview, re-package with the active preset, share ZIP,
  delete; storage used by bundles + outputs; bundle version history
  (re-extracts keep the old bundle as `_v2`/`_v3`, never overwrite);
  import a local ZIP/folder; backup/restore (one ZIP of bundles +
  profile manifests). Home-screen widget (paste link → extract).
- **Speed** — parallel asset downloads (OkHttp Dispatcher, concurrency
  4/8/16, default 8; scan rounds overlap downloads as URLs are found;
  retry with exponential backoff, 2 retries; HTTP 4xx fails fast
  instead of burning the backoff). Per-phase timing logs
  (queryShareInfo, index, downloads, scan, localise, package, sign)
  shown in the result card and job log. Measured on a synthetic bundle
  over a local server (43 files, 33 downloads, 100 ms/request):
  sequential 4,304 ms vs parallel 677 ms — **6.4× faster**, identical
  output; see "What is / isn't verified" for the numbers and the
  diagnostic that found them.
- **Professional-grade** — named packaging presets (默认 / 高兼容 /
  最新 Target / 横屏， plus user-saved), per-job detailed logs (viewable
  + shareable as text), duplicate detection (paste an already-extracted
  app → [重新提取] / [直接打包已有包] / [跳过]), on-device post-package
  verification (badging + signature + zipalign, shown in the job card).

Still deliberately NOT done (recorded, not attempted): see
"Deliberately NOT in v1" below. (`POST_NOTIFICATIONS` + the
scoped-storage outputs fallback were both done in v1.3.0.)

## Status — v1.1.0 (2026-11-29, history)

Built and verified on this VM. **Install/run on a real phone is NOT
verified here** (no emulator, no device in this environment) — that step
still needs a real phone. See "What is / isn't verified" below.

v1.1.0 changes (user feedback on v1.0.0):
- **Material 3 UI redesign** — TopAppBar-style header with the new icon,
  two service cards, a proper paste card (paste button + clipboard
  auto-detect chip + progress), a result card (cover, version, file
  count, size, share/install actions), and a local history list.
- **New launcher icon** — golden open box + light burst on deep violet
  (AI-generated, `icon-source/`), wired as adaptive + legacy icons and
  reused in the app header.
- **Link auto-cleaning** — `LinkCleaner` normalises any pasted share
  text to `https://www.lingguang.com/share/<id>` before anything else
  happens (paste auto-clean + clipboard auto-detect chip).
- **Real profile flow** — author header, cover thumbnails, per-item
  提取 with its own progress/result, 全部提取.
- **Bug A fixed** — raw pasted text no longer reaches any HTTP header
  (Referer is rebuilt from the cleaned id; all header values sanitised).
- **Bug B fixed** — on-device signing no longer names provider "BC"
  (see "Signing on Android" below).

Real-phone test of v1.0.0 by the user (2026-11-29, 墨痕武道 v2,
author 乐观的懒惰猫咪feibo_cat): extraction WORKED on the phone (29
files, 10,928 KB, ZIP 9,469,893 B) — the extraction service is proven on
hardware. Packaging failed on the phone (Bug B, signing) and the first
extract attempt failed (Bug A, Referer); both are fixed in v1.1.0, but
the fixes themselves are NOT yet verified on a real phone.

## How it works

```
app/  (Android app, Kotlin + Views + ViewBinding)
  MainActivity      dual mode (简便 default / 专业）: paste → one-tap
                    提取并打包 (foreground service queue) → result card
                    (install/share); profile links open ProfileActivity;
                    v1.8.0 (UiKit 2.0): toolbar + segmented mode control +
                    hero card + bottom navigation (首页 / 素材库 / 已安装 /
                    同步）; targetSdk/orientation/concurrency are Chips;
                    queue jobs are cards with status chips; history has
                    a designed empty state
  UiKit             v1.8.0 design system (UiKit 2.0): cards (20dp,
                    elevation), filled/tonal/outlined/CTA buttons, type
                    scale, 8dp grid, status chips (OK/WARN/BAD/INFO),
                    empty states, progress, app-bar screens
                    (simpleScreen), bottom navigation (bottomNav /
                    wireBottomNav); styles live in res/values/styles.xml
  SelfCheckActivity v1.8.0 "自检": packages the embedded sample bundle
                    on the phone with the real signing key, verifies
                    it (manifest/signature/alignment), dry-runs a
                    PackageInstaller session (never installs), one card
                    row per step with a 通过/失败 chip, shareable report;
                    v1.9.0: "用素材包自检…" runs the same six steps
                    against a REAL bundle the user picks from the
                    library (package name/version from its _meta.json,
                    template follows the active preset's targetSdk,
                    the bundle is never modified, the report is
                    labelled with the bundle's name)
  BatchService      foreground service owning the JobQueue singleton
                    (2 parallel extracts, serialised packages, progress
                    notification + cancel, per-job logs); v1.6.0: on a
                    completed package job it prompts when the packaged
                    app is already installed (UpdatePromptNotifier)
  ProfileActivity   dedicated author screen: header, app list with
                    covers + per-item extract/package state, 全部提取 /
                    全部打包， export profile ZIP, follow + new-app badges;
                    v1.8.0: toolbar with back, UiKit 2.0 buttons, card
                    rows (ProfileAdapter, 16dp corners)
  LibraryActivity   bundle library (search, re-package, share ZIP,
                    delete, version rows), outputs file view, import
                    ZIP/folder, backup/restore; v1.4.0: 已安装 tab
                    (installed com.flashapp.* apps, open/uninstall/
                    update-all) + per-bundle 预览 button; v1.5.0: 已安装
                    tab badge ("已安装 (N 可更新)") + [更新全部并安装]
                    (package all due updates, then chain the install
                    intents one by one, end summary names failures);
                    v1.6.0: 卸载重装 on cert-mismatch rows (package
                    first, then uninstall → install, data-loss warning)
                    + opens on the 已安装 tab from the update prompt;
                    v1.7.0: [更新全部] also covers cert-mismatch apps
                    (batch reinstall-all, one app fully done before
                    the next, one data-loss warning up front) and
                    installs go through PackageInstaller sessions
                    (SessionInstaller) with ACTION_VIEW as fallback;
                    v1.8.0: tabs are a segmented toggle, rows are cards
                    with status chips + scrollable action rows, search
                    is an outlined field, bottom navigation, empty
                    states for bundles/outputs/installed;
                    v1.9.0: each output row gains a "验证" button
                    (ApkVerifier — manifest/signature/alignment on
                    demand for any packaged APK, result in the row
                    plus "分享验证" as text; a non-APK file fails all
                    three checks with a cause instead of throwing)
  SessionInstaller  v1.7.0 install via PackageInstaller sessions
                    (create session → stream APK → commit →
                    definitive STATUS_* callback result); falls back
                    to ACTION_VIEW with the exact cause logged when
                    sessions are unavailable; abandoned sessions
                    time out after 120 s so a chain never stalls;
                    v1.8.0: dryRun() (create → stream → abandon,
                    NEVER commit) for the 自检 screen
  AuthorFailureHistoryStore v1.7.0 per-author failure history as one
                    JSON file (files/author-failure-history.json),
                    updated by the batch worker after every run
  ScheduledBatchWorker v1.4.0 nightly batch (WorkManager daily at
                    the user's time): re-check due authors, extract +
                    package new apps via BatchService, one summary
                    notification; unmetered-only by default; v1.5.0:
                    "仅 Wi-Fi 且充电时" constraint, 立即运行 (one-shot,
                    same worker), per-run detail log
                    (ScheduledBatchLogStore, last 20 runs); v1.6.0:
                    per-author retry with backoff (2 retries, 30s/2min,
                    permanent failures fail fast), "仅重试失败的"
                    mode, summary notification opens the run log;
                    v1.7.0: opt-in failed-first pass at the next run
                    (transient failures first, permanent never
                    retried) + per-author failure history update +
                    exact failure causes (class + message) in the
                    run log; v1.8.0: history loaded once + saved once
                    per run, and authors that JUST hit 3 consecutive
                    failures get one alert notification each
                    (ScheduledBatchNotifier.notifyFailureAlert);
                    v1.9.0: the alert threshold is a Pro setting
                    (global, default 3, adjustable 2–5), the alert
                    notification has "知道了" (silences this streak)
                    and "稍后提醒" (re-alerts on the next run if
                    still failing) actions (FailureAlertAck +
                    FailureAlertStore + FailureAlertReceiver), and a
                    weekly digest (FailureDigestWorker, every 7 days,
                    one notification only when someone is still
                    failing)
  ScheduledBatchLogActivity v1.5.0 run-log viewer (summary list +
                    detail + share); v1.6.0: detail offers 仅重试失败的,
                    opens on one run from the notification action;
                    v1.7.0: per-author failure dashboard ("失败" section
                    with consecutive failures + last error + last time)
                    + 导出到 Drive per run (falls back to share-as-text
                    when Drive is not set up)
  PresetLinkStore   v1.5.0 user-added preset-JSON links for 发现预设;
                    v1.6.0: also stores preset-index links
  SyncHistoryStore  v1.6.0 last 50 sync events (files, direction,
                    merges, deferred conflicts) as JSON in
                    files/sync-history/, written by manual + auto syncs;
                    v1.7.0: tapping an event opens its full file list
  UpdatePromptNotifier v1.6.0 "N 个应用可更新" notification after a
                    package job lands for an installed app (Pro
                    setting on/off, default on; denied → tab badge only)
  AppCard           v1.4.0 shareable app card (cover + name + version
                    + size + package → one PNG via an off-screen View);
                    v1.5.0: three styles (dark / light / minimal,
                    core AppCardModel)
  DriveSync         v1.4.0 incremental sync (syncNow): per-file
                    upload/download by SHA-256, conflict prompt,
                    legacy whole-ZIP migration; v1.3.0 whole-ZIP
                    syncUp/syncDown kept as the legacy operations;
                    v1.5.0: progress callback + cancellation (partial
                    uploads discarded, last-synced manifest only for
                    completed files) + opt-in delete propagation
                    (previewDeletePlan → user confirms the exact list);
                    v1.6.0: auto-merge for auto-sync (newer-mtime wins,
                    same-mtime/different-SHA deferred, never
                    auto-deletes) + sync-history recording (manual +
                    auto); v1.7.0: per-file conflict decisions
                    (perFileDecisions → PerFileConflict.apply) +
                    uploadLogFile (run-log export to the backup
                    folder) + sync failures recorded with their exact
                    cause (class + message) in the history;
                    v1.8.0: IncrementalResult carries the three
                    manifests behind a BOTH conflict (for the preview);
                    v1.9.0: preview lines carry per-file size + both
                    mtimes, Drive-new files get their own section with
                    per-file [用 Drive 的]/[这次跳过] plus a "新文件
                    全部用 Drive 的" bulk rule, and the delete-plan
                    confirmation shows the plan's own pure preview
                    text (files, sizes, mtimes, per-side + grand
                    totals)
  TutorialActivity  first-run 4-page tutorial (brand drawables only);
                    v1.8.0: toolbar with back, UiKit 2.0 type + buttons
  FaqActivity       常见问题
  CompatibilityActivity  device check screen + pre-flight warning
  JobLogActivity    per-job log viewer + share
  ToolkitWidget     home-screen widget (paste link → extract)
  AppSettings       SharedPreferences: mode, concurrency, output choice,
                    preset, custom icon, tutorial/hint flags;
                    v1.9.0: failure-alert threshold (global, default 3,
                    2–5) in Pro settings
  AllFilesAccess    MANAGE_EXTERNAL_STORAGE flow (API 30+ Settings
                    intent + onResume re-check; <11 runtime permissions)
  OutputDirs        user-chosen output folder (private / Downloads /
                    SAF) + publish + outputs listing
  PresetStore       packaging presets (SharedPreferences JSON)
  FollowedAuthorsStore  saved authors + last-seen app ids
  JobLogStore       per-job timestamped log files
  ProfileAdapter    author-homepage app list
  IconUtil          512×512 launcher icon from the bundle cover (Bitmap)
  LocalPreviewServer tiny 127.0.0.1 HTTP server for in-app bundle preview
  PreviewActivity   WebView preview (same settings as the packaged player)
                    v1.4.0: shows the exact packaging settings
                    (targetSdk/orientation/package/version/size) +
                    分享应用卡片 + 打包这个应用
  res/…             layouts, strings, FileProvider paths, launcher icons
  assets/           template-sq.apk (28), template-34/35/36.apk —
                    the source-built player shell (shell/); rebuilt
                    by ./build.sh build-shell-templates

shell/ (v1.12.0: the packaged flash app's player shell, built from
  source — Kotlin + WebView; PlayerActivity + DownloadReceiver;
  one module, targetSdk via -PshellTargetSdk=28|34|35|36)
  legacy-templates/ the 8 retired binary templates (fallback ref)

core/ (pure JVM Kotlin — no Android APIs, unit-tested)
  extract/Extractor.kt       OkHttp port of extract_curl.py: queryShareInfo
                             → packageUrl → download → 2-round asset scan
                             (imports, new URL(…, import.meta.url), url(),
                             poster/srcset) → magic-byte sniffing → HTML-404
                             drop → localise → rebuild index.html.
                             v1.2.0: one shared download pool per run,
                             streaming scan→download overlap, exponential
                             retry backoff, per-phase timings.
  extract/BatchLinks.kt      multi-link / multi-message paste parsing
  extract/ProfileExport.kt   full profile-export parity (apps.json with
                             rawCard, 清单.md, apps.csv, index.html,
                             covers/, follow new-app diff)
  extract/MetaJson.kt        read a bundle's _meta.json / find by contentId
  jobs/JobQueue.kt           pure batch state machine (enqueue, pause/
                             resume/cancel/retry, summary report)
  jobs/Presets.kt            named packaging presets + JSON codec;
                             v1.6.0: `version` field (default 1,
                             backward compatible)
  jobs/PresetGallery.kt      v1.4.0 built-in gallery (极速/最兼容/
                             横屏大屏/老年机) + preset-JSON-from-URL
                             validation (same codec as file import);
                             v1.6.0: importDecision (higher-version
                             warning) + describe shows the version
  jobs/PresetIndex.kt        v1.6.0 preset-index JSON parse + validate
                             (valid entries + invalid entries listed,
                             never silently dropped); v1.7.0: format v2
                             (optional description + minVersion, v1
                             indexes still parse); v1.8.0: optional
                             author + updated fields + minVersionCheck
                             (warns when the app is older than the
                             preset's minVersion)
  jobs/PresetDiff.kt         v1.7.0 preset diff vs the active preset
                             (targetSdk / orientation / concurrency /
                             icon / package prefix, each 相同 or → 新值)
  jobs/AuthorFailureHistory.kt v1.7.0 per-author failure history
                             (consecutive/total failures, last error +
                             cause, last times) + failed-first ordering
                             (transient only, permanent never retried)
                             + encode/decode + dashboard text;
                             v1.8.0: newlyAtThreshold (authors that
                             JUST crossed N consecutive failures —
                             exactly one alert per author per streak)
  jobs/BatchRetry.kt         v1.6.0 retry-failed-only selection (failed
                             authors/apps only, successes never re-run)
                             + backoff (30s, 2min) + transient vs
                             permanent failure classification
  jobs/ScheduledBatch.kt     v1.4.0 nightly-batch decisions: due authors
                             (per-author interval), metered/unmetered
                             gate, next-run delay, summary line;
                             v1.5.0: charging gate (shouldRun overload)
  jobs/ScheduledBatchRunLog.kt v1.5.0 per-run detail log record
                             (authors checked / new / packaged / failed
                             + why / start/end / duration), encode/decode
                             + one-line summary + full text; v1.6.0:
                             AuthorCheck.attempts + token, AppFailure
                             .shareUrl (for retry-only)
  library/UpdateAll.kt       v1.4.0 installed-apps update-all plan
                             (newest bundle per package, UpdateFlow
                             rule, cert-mismatch skip)
  library/ReinstallPlan.kt   v1.6.0 cert-mismatch one-tap reinstall
                             plan (package first, same package +
                             UpdateFlow versionCode; no bundle /
                             matching cert → skip with a reason);
                             v1.7.0: planAll (every mismatch app at
                             once) + chain (ordered uninstall →
                             install steps, missing APK skipped with
                             a reason, old app untouched)
  library/ChainedInstall.kt  v1.5.0 chained-install plan (ordered APK
                             list, skip rules — no APK, no install)
  library/AppCardModel.kt    v1.5.0 app-card templates (dark / light /
                             minimal: colours + footer flag per style)
  drive/SyncManifest.kt      v1.4.0 incremental-sync manifest (per-file
                             SHA-256/size/mtime), diff, conflict
                             decision, per-file merge plan; v1.7.0:
                             ConflictInfo carries the conflicted files
                             individually (sizes + mtimes + same-mtime
                             flag) for the per-file screen
  drive/PerFileConflict.kt   v1.7.0 per-file conflict decisions
                             (local/remote/last-synced entries in,
                             chosen side per file + merged manifest
                             out; undecided stays deferred, never
                             silently resolved); v1.8.0: preview()
                             (upload/download/deferred + byte totals +
                             merged file count, pure — the dialog
                             refreshes it on every pick without a
                             re-diff or Drive fetch)
  drive/AutoMerge.kt         v1.6.0 auto-merge decision for auto-sync
                             (only-one-side-changed wins, both-changed
                             newer-mtime wins, same-mtime/different-SHA
                             deferred, deletions never auto-applied)
  drive/SyncHistory.kt       v1.6.0 sync-history event record
                             (changes + direction, merges, deferred
                             conflicts, skipped deletions), encode/decode
                             + summary + shareable text
  drive/DeletePropagation.kt v1.5.0 delete-propagation plan (local-only
                             → delete on Drive, remote-only → delete
                             locally, both → nothing, modified+deleted
                             → conflict; settings blobs never propagate)
  apk/IntegrityCheck.kt      on-device APK verification (manifest parse,
                             apksig v1/v2/v3, zip alignment) — in-JVM only
  apk/SelfCheck.kt           v1.8.0 on-device verification harness
                             ("自检"): six timed steps (bundle ready →
                             package → manifest → signature → alignment
                             → session dry run), each with its exact
                             failure cause; dependents of a failed step
                             report "前一步失败，未执行"; formatText()
                             renders the shareable Chinese report
  library/BundleLibrary.kt   bundle scan, versioned dirs, storage stats
  compat/DeviceCompat.kt     pure device evaluation (verdicts + advice)
                             + all-files policy table
  extract/Models.kt          queryShareInfo / profile response parsing
  extract/PackageNaming.kt   com.flashapp.<segment> + version + ZIP export
  apk/Axml.kt                minimal binary-XML (AXML) reader/writer
                             (+ addAttribute for screenOrientation)
  apk/Arsc.kt                resources.arsc package-name patch
  apk/ApkPackager.kt         template surgery: swap assets/webapp/, rename
                             package, strip permissions to 4, replace icon,
                             aligned write, sign; picks the template variant
                             for (targetSdk, orientation)
  apk/ZipIO.kt               4-byte-aligned ZIP writer (zipalign equivalent)
  apk/Signing.kt             on-device keystore (first run, app-private) +
                             apksig v1+v2+v3 sign / verify
```

Packaged APKs: `com.flashapp.<segment>`, versionCode/versionName from the
bundle `_meta.json` version (e.g. version `"33"` → versionCode 33,
versionName `1.0.33`), minSdk 21, targetSdk selectable 28 (default) /
34 / 35 / 36 (pre-built template variants in `assets/`; 36 needs a real
Android 16 device to verify), 4 permissions (INTERNET,
ACCESS_NETWORK_STATE, MODIFY_AUDIO_SETTINGS, VIBRATE), launcher icon
generated from the bundle cover (`image.jpg` → `assets/cover.jpg` →
largest image under `assets/`), or a user-picked image in Pro mode.

## Compatibility table (v1.2.0 — from what the code actually does)

| Item | Requirement | Note |
|---|---|---|
| Service app (灵光打包 itself) | minSdk 26 (Android 8.0), targetSdk 34 | Runs on Android 8+; no emulator/device test run here yet. |
| Packaged APKs | minSdk 21 (Android 5.0) | Same as the desktop default; the template's own minSdk. |
| Packaged APK targetSdk | 28 / 34 / 35 / 36 selectable | 28 = max compatibility (default). 34/35/36 = source-built shell variants (exported flags ≥31, OnBackInvokedCallback migration ≥36; the old smali patches are now native Kotlin in `shell/`). |
| Target 36 | **需真机验证** | Back-button migration is implemented in the shell but NOT verified on a real Android 16 device (no device here). |
| System WebView | as new as possible; old WebView → amber warning with "update Android System WebView" advice | Packaged games run in the system WebView; an old one can fail to render. The in-app check reads the WebView package version. |
| Android 16 (API 36) orientation | Landscape is requested via `screenOrientation` on the player activity; on Android 16 the system may ignore it on wide screens | The compatibility check warns on wide screens (≥600dp) at API 36. |
| Storage / output | Private dir always works; Downloads/灵光打包 needs all-files access (API 30+) or SAF | Without the grant, Downloads writes fail loudly and the app offers SAF per-file save. |
| Install | "Install unknown apps" permission for 灵光打包 | First install only; the FAQ explains the flow. |
| Notifications | The batch service uses a foreground notification; `POST_NOTIFICATIONS` (33+) is NOT requested | Foreground-service notifications are shown by the system without it; the app deliberately does not request the permission. |
| Scoped storage | NOT implemented | The app writes its private dir, the user-chosen folder (all-files access), or SAF — no MediaStore path. |

No device test results are claimed anywhere in this table: the
verdicts come from `DeviceCompat.evaluate` (unit-tested on synthetic
inputs), and the targetSdk/orientation claims come from aapt badging
of the built variants (see "What is / isn't verified").

## Build

### On this VM (offline toolchain + sandbox proxy)

```sh
./build.sh :core:test
./build.sh assembleDebug assembleRelease
```

`build.sh` uses the offline toolchain and works around this VM's network
quirks (see below). Outputs:

- `app/build/outputs/apk/debug/app-debug.apk` — signed (debug key, v1+v2+v3)
- `app/build/outputs/apk/release/app-release-unsigned.apk` — unsigned
  (AGP produces it unsigned; no release key lives in this source tree)

Sign the release APK as a post-build step (keystore kept outside the
source tree at `~/workspace/tools/lingguang-release.jks`, alias
`lingguang-release`, RSA 2048, cert SHA-256 `A7:BA:DF:26:…` — the password
is recorded in the project capsule, not in this repo):

```sh
BT=~/workspace/tools/AndroidToolchainOffline/payload/Android/Sdk/build-tools/36.0.0
$BT/apksigner sign --ks ~/workspace/tools/lingguang-release.jks \
  --ks-key-alias lingguang-release \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out app/build/outputs/apk/release/app-release.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
```

### On a normal machine

```sh
./gradlew :core:test assembleDebug assembleRelease
```

Requires JDK 21 + Android SDK (compileSdk 36, build-tools 36.0.0) +
Gradle 8.14.6 (wrapper). If your network needs a proxy, set it in
`$GRADLE_USER_HOME/gradle.properties` as `systemProp.http/https.proxy*`.

## Toolchain (this VM)

- Gradle **8.14.6** — `~/workspace/tools/AndroidToolchainOffline/payload/gradle/gradle-8.14.6/`
- Android SDK — `~/workspace/tools/AndroidToolchainOffline/payload/Android/Sdk/`
  (build-tools 36.0.0, cmdline-tools, platform-tools, platforms android-36 only)
- JDK 21 — `~/workspace/tools/AndroidToolchainOffline/payload/jdk-21/`
  (JDK 17 alongside; the source zip is kept at
  `~/workspace/tools/dl/android-toolchain-offline-full-linux-x86_64-2026-11-18.zip`)
- `local.properties`: `sdk.dir=…/payload/Android/Sdk`

### Environment quirks found while building (all verified 2026-11-29)

1. **Gradle daemon vs loopback.** This VM intercepts loopback TCP to
   dual-stack Java listeners (`::ffff:127.0.0.1`): the client connects,
   the write gets `Connection reset by peer`, the daemon never sees it.
   Fix: `-Djava.net.preferIPv4Stack=true` on the launcher JVM
   (`GRADLE_OPTS`) and the daemon (`org.gradle.jvmargs`).
2. **Java TLS 1.3 vs the egress proxy.** The proxy stalls Java's TLS 1.3
   ClientHello (`SocketTimeoutException` in the handshake); curl/Python
   (OpenSSL) work fine. Fix: `-Djdk.tls.client.protocols=TLSv1.2`.
3. **TLS interception.** The proxy MITMs TLS with the "Hatch Sandbox
   Egress CA". Java doesn't trust it → `PKIX path building failed`.
   Fix: truststore `~/workspace/tools/hatch-cacerts.jks` (JDK cacerts +
   that CA) via `-Djavax.net.ssl.trustStore`.
   **The CA itself rotates** (like the proxy password): on 2026-11-29
   the truststore held the old CA cert under the same DN and Java
   failed new downloads with `PKIX … signature check failed /
   Signature does not match` while curl kept working (system bundle
   has the current CA). Fix: rebuild the truststore from
   `/etc/ssl/certs/hatch-egress-ca.pem` (`tools/rebuild-truststore.java`);
   `build.sh` does this automatically whenever the system CA file is
   newer than the truststore. The stale file is kept as
   `hatch-cacerts.jks.v1-stale`.
4. **Proxy password rotates.** Read it live from `$https_proxy` on every
   run; never write it to a file. (`JAVA_TOOL_OPTIONS` is used so every
   JVM in the build gets the same flags — `gradle.properties`
   `systemProp`/`org.gradle.jvmargs` alone did not reliably reach the
   daemon.)
5. **Gradle Plugin Portal 303 → 404 for AGP.** The portal redirects the
   `com.android.application` plugin marker to Maven Central, where it
   404s — portal resolution of AGP can never succeed from here. Fix:
   the root `build.gradle.kts` resolves AGP + the Kotlin Gradle plugin
   via the `buildscript` classpath (AGP from Google Maven, Kotlin from
   Maven Central).
6. **Chinese filenames need a UTF-8 locale.** Under the POSIX locale the
   JVM's filename encoding is ASCII and Gradle can't stat the test
   fixture's `提取报告.md`. `build.sh` exports `LC_ALL=C.UTF-8`.

## What is / isn't verified

### v1.9.0 (2026-11-29)

- `./build.sh :core:test :app:testDebugUnitTest assembleDebug
  assembleRelease` — **BUILD SUCCESSFUL in 6m 59s**. **251/251 core
  tests pass** (221 from v1.8.0 + 30 new: ApkVerifierTest 4,
  SelfCheckRealBundleTest 2, PerFileConflictPreviewV2Test 5,
  DeletePropagationPreviewTest 5, FailureAlertAckTest 9,
  PresetMinVersionTest 5) **plus 8/8 app tests pass** (5 from v1.8.0
  + 3 new in LayoutConsistencyTest: dark-mode contrast audit, 360dp
  audit, queue/history RecyclerView + ListAdapter). Two core-test
  failures and one compile error were caught and fixed during this
  wave (see the v1.9.0 Status section above).
- Debug APK `app/build/outputs/apk/debug/app-debug.apk` —
  29,874,993 B, SHA-256
  `2b158ad667e7e084db784511b9cb646acef94c1b65eda24f5ed7fae49f88d6e9`.
  Release APK (unsigned, parent signs post-build as in v1.0.0)
  `app/build/outputs/apk/release/app-release-unsigned.apk` —
  27,704,795 B, SHA-256
  `7da9d76d85d23ac08adfd59d89399b093b74cf5df17e9ed5a419d523cc75a2be`
  (`apksigner verify`: DOES NOT VERIFY, "Missing
  META-INF/MANIFEST.MF" — genuinely unsigned). `aapt dump badging`
  on the debug APK: package `com.lingguang.toolkit`, versionCode 10,
  versionName 1.9.0, minSdk 26, targetSdk 34, compileSdk 36, label
  灵光打包. `apksigner verify` on the debug APK: v2+v3 true (v1
  false — expected at minSdk 26, same as v1.1.0–v1.8.0 debug
  builds), 1 signer. `zipalign -c`: Verification successful.
- Source ZIP `lingguang-service-app-1.9.0-src.zip` — generated from
  the exact tree that was built (including this README), same file
  set as the v1.8.0 ZIP plus the 13 new v1.9.0 files, minus
  `local.properties` (excluded this wave); nothing else dropped.
  (The ZIP's size, SHA-256, and file count are recorded in the
  delivery report, not here — a README that states its own ZIP's
  hash can never be self-consistent.) Credential scan over the ZIP:
  0 real secrets — only the pre-existing benign placeholders (fake
  `xxx.apps.googleusercontent.com` /
  `CLIENT.apps.googleusercontent.com` in docs, test fixtures and UI
  hints; `build.sh` reads the egress-proxy password live from
  `$https_proxy` and never writes it; the JDK default truststore
  password `changeit`; the app-private keystore password
  `"lingguang-toolkit"` in BatchService/SelfCheckActivity, unchanged
  since v1.0.0).

**NOT verified here:** install and run on a real phone (no emulator
or device in this environment). Everything new in v1.9.0 is proven
only as far as the JVM can prove it: the self-check on a REAL
bundle has never run on a phone (the core steps are the same ones
the sample self-check already runs, but the real-bundle path —
picking a bundle, reading its `_meta.json`, packaging with the
active preset's targetSdk — has never executed on hardware); the
first per-APK "验证这个包" tap on a packaged output; the first
failure-alert "知道了" / "稍后提醒" tap; the first weekly digest;
the first minVersion block + [仍要导入] override on a real import;
the first "新文件全部用 Drive 的" bulk rule on a real two-phone
conflict; and the dark-mode fix (night `colorOnPrimary` #2E1065)
plus the 360dp audit are verified only as computed ratios and
layout-XML checks — whether the redesigned screens actually LOOK
right at 360dp in dark mode still needs eyes on a phone. The
phone-test fix loop (item 1) is still open, awaiting user feedback;
nothing was invented for it. The Drive live flow in particular
cannot be end-to-end tested on this VM (no Google account sign-in
here).

### v1.8.0 (2026-11-29)

- `./build.sh :core:test :app:testDebugUnitTest assembleDebug
  assembleRelease` — **BUILD SUCCESSFUL** (5m 19s for the final
  run). **221/221 core tests pass** (200 from v1.7.0 + 21 new:
  SelfCheckTest 3, PerFileConflictPreviewTest 4,
  AuthorFailureHistoryTest 13 total incl. 7 new `newlyAtThreshold`
  tests, PresetIndexV2Test 12 total incl. 7 new author/updated +
  minVersionCheck tests) **plus 5/5 app tests pass** (new
  LayoutConsistencyTest — no Robolectric, it parses the XML
  resources). Two failures were caught and fixed during this wave
  (a byte-arithmetic error in PerFileConflictPreviewTest's flip
  test — "v2-remote" is 9 bytes, not 10 — and the consistency test
  flagging `ActivityMainBinding` from `*.inflate` as a missing view
  id). Three build errors were caught and fixed (a mismatched
  `MaterialButtonToggleGroup` closing tag; two M3 style parents that
  do not exist in material 1.12.0 — `Widget.Material3.Chip.Choice`
  → `Widget.Material3.Chip.Filter`, and the dotted
  `ShapeAppearance.Material3.Medium` chain → flat
  `ToolkitRounded12`).
- Debug APK `app/build/outputs/apk/debug/app-debug.apk` —
  29,845,655 B, SHA-256
  `e755ba60dddc9060a45d52face1ceaecd1770f192933026075fbeb58e286a8c0`.
  Release APK (unsigned, parent signs post-build as in v1.0.0)
  `app/build/outputs/apk/release/app-release-unsigned.apk` —
  27,681,955 B, SHA-256
  `c587b3a4cbc0615ae7eacbb4c43731da2820f8bc15ba3b76a7c39afa39a75142`
  (`apksigner verify`: DOES NOT VERIFY, "Missing
  META-INF/MANIFEST.MF" — genuinely unsigned). `aapt dump badging`
  on the debug APK: package `com.lingguang.toolkit`, versionCode 9,
  versionName 1.8.0, minSdk 26, targetSdk 34, compileSdk 36, label
  灵光打包. `apksigner verify` on the debug APK: v2+v3 true (v1
  false — expected at minSdk 26, same as v1.1.0–v1.7.0 debug
  builds), 1 signer. `zipalign -c`: Verification successful.
- Source ZIP `lingguang-service-app-1.8.0-src.zip` — generated from
  the exact tree that was built (including this README), same file
  set as the v1.7.0 ZIP plus the new v1.8.0 files, minus
  `local.properties` (excluded this wave); nothing else dropped.
  (The ZIP's size, SHA-256, and file count are recorded in the
  delivery report, not here — a README that states its own ZIP's
  hash can never be self-consistent.) Credential scan over the ZIP:
  0 real secrets — only the pre-existing benign placeholders (fake
  `xxx.apps.googleusercontent.com` /
  `CLIENT.apps.googleusercontent.com` in docs, test fixtures and UI
  hints; `build.sh` reads the egress-proxy password live from
  `$https_proxy` and never writes it; the JDK default truststore
  password `changeit`; the app-private keystore password
  `"lingguang-toolkit"` in BatchService/SelfCheckActivity, unchanged
  since v1.0.0).

**NOT verified here:** install and run on a real phone (no emulator
or device in this environment) — the redesigned UI has NOT been seen
on a real phone at all: the layout-consistency test only proves the
ids/drawables/strings/styles line up, it cannot see clipping,
contrast, dark-mode rendering, or touch targets. The phone-run
checklist must include "look at every redesigned screen" (main in
both modes, library both tabs, installed tab, sync, profile,
preview, self-check, compat, tutorial, logs) plus the first
self-check run on a phone (does the session dry run succeed there,
and does the report share?), the first failure alert (does the
notification fire at exactly 3 consecutive failures and open the
right run log?), the first minVersion warning, and the first
conflict preview on a real two-phone conflict. The Drive live flow
in particular cannot be end-to-end tested on this VM (no Google
account sign-in here).

### v1.7.0 (2026-11-29)

- `./build.sh :core:test assembleDebug assembleRelease` — **BUILD
  SUCCESSFUL** (10m 28s). **200/200 tests pass** (173 from v1.6.0 +
  27 new: PerFileConflictTest 8, ReinstallAllTest 4,
  AuthorFailureHistoryTest 6, PresetIndexV2Test 5, PresetDiffTest 4).
  One test failure was caught and fixed during this wave
  (PresetDiffTest's concurrency line — the test expected the
  "保持当前" text inside the rendered line, but an unchanged field
  renders as "（相同）"; the test now asserts the field's newText
  directly). One compile error was caught and fixed (a missing closing
  brace in DriveSync.syncNow's BOTH branch after adding the
  per-file-decisions path — the whole cascade of errors came from
  that one brace).
- Debug APK `dist/lingguang-toolkit-1.7.0-debug.apk` — 29,791,346 B,
  SHA-256 `30649197…`. Release APK (unsigned, parent signs post-build
  as in v1.0.0) `dist/lingguang-toolkit-1.7.0-release-unsigned.apk` —
  27,643,627 B, SHA-256 `fed8c321…` (`apksigner verify`: DOES NOT
  VERIFY, "Missing META-INF/MANIFEST.MF" — genuinely unsigned).
  `aapt dump badging` on the debug APK: package
  `com.lingguang.toolkit`, versionCode 8, versionName 1.7.0, minSdk 26,
  targetSdk 34, compileSdk 36, label 灵光打包. `apksigner verify` on
  the debug APK: v2+v3 true (v1 false — expected at minSdk 26, same
  as v1.1.0–v1.6.0 debug builds), 1 signer (Android Debug cert).
  `zipalign -c`: Verification successful on both APKs. APK grew 29.8
  → 29.8 MB (debug, +40 KB).
- Source ZIP `lingguang-service-app-1.7.0-src.zip` — generated from
  the exact tree that was built (including this README), same file
  set as the v1.6.0 ZIP plus the new v1.7.0 files; no build caches /
  logs, no credentials. (The ZIP's size, SHA-256, and file count are
  recorded in the delivery report, not here — a README that states
  its own ZIP's hash can never be self-consistent.)

**NOT verified here:** install and run on a real phone (no emulator
or device in this environment) — the v1.7.0 UI (per-file conflict
list + shortcuts, reinstall-all data-loss dialog, failure dashboard,
retry-failed-first switch, Drive export button, preset diff dialog),
the first per-file conflict resolution on a real two-phone conflict,
the first PackageInstaller session install (including a real
STATUS_FAILURE_* reason), the first failed-first run, the first
Drive run-log export, and the first v2 index import are
code-reviewed and unit-tested at the core level but unexercised on
hardware. The Drive live flow in particular cannot be end-to-end
tested on this VM (no Google account sign-in here). The v1.7.0 phone
run is: in 云同步， simulate a both-sides conflict (edit a bundle on
the phone and the same file on Drive web) and confirm the conflict
screen lists the files one by one — pick 本地 for one, Drive for
another, leave one unpicked, and confirm the unpicked file is still
flagged as a conflict on the next sync; tap a sync-history event and
confirm its full file list (files, direction, sizes) opens; in 素材库
→ 已安装， on a cert-mismatch app (installed from another key), tap
更新全部并安装 and confirm the data-loss dialog lists every
mismatched app before anything uninstalls, each app uninstalls then
installs in turn, and a failed install names the exact
PackageInstaller status in the summary and the per-job log; in Pro
settings → 查看运行记录， confirm the 失败 section lists a failed
author with its consecutive-failure count + last error + last time,
turn on 下次先重试失败的作者， and confirm the next scheduled run
re-checks that author first; tap 导出到 Drive on a run and confirm
the log file lands in the Drive backup folder; in the preset picker
→ 更多… → 发现预设 → 添加预设索引， paste a v2 index (entries
with description + minVersion) and confirm the entries show them
and a bad minVersion is listed as skipped, then import a preset and
confirm the diff dialog shows each field as 相同 / → 新值 before
applying.

### v1.6.0 (2026-11-29)

- `./build.sh :core:test assembleDebug assembleRelease` — **BUILD
  SUCCESSFUL** (20m 32s for the final invocation; the run before it
  established the test result and was interrupted by a VM runtime
  restart after the tests, before assembling — its APKs were never
  produced, so the build was re-run from the same tree). **173/173
  tests pass** (144 from v1.5.0 + 29 new: AutoMergeTest 8,
  SyncHistoryTest 5, ReinstallPlanTest 4, BatchRetryTest 4,
  PresetIndexTest 4, PresetVersionTest 4). Two compile errors were
  caught and fixed during this wave (missing `PendingIntent` /
  `Intent` imports in ScheduledBatchWorker, a non-exhaustive `when`
  in DriveSync's BOTH branch) and one test failure (PresetIndex
  `jsonArray` throwing on a non-array value — now a safe cast).
- Debug APK `dist/lingguang-toolkit-1.6.0-debug.apk` — 29,751,179 B,
  SHA-256 `7e9b877e…`. Release APK (unsigned, parent signs post-build
  as in v1.0.0) `dist/lingguang-toolkit-1.6.0-release-unsigned.apk` —
  27,613,863 B, SHA-256 `82040d93…` (`apksigner verify`: DOES NOT
  VERIFY, "Missing META-INF/MANIFEST.MF" — genuinely unsigned).
  `aapt dump badging` on the debug APK: package
  `com.lingguang.toolkit`, versionCode 7, versionName 1.6.0, minSdk 26,
  targetSdk 34, compileSdk 36, label 灵光打包， including
  `POST_NOTIFICATIONS` and `MANAGE_EXTERNAL_STORAGE`, plus the
  WorkManager permissions. `apksigner verify` on the debug APK:
  v2+v3 true (v1 false — expected at minSdk 26, same as v1.1.0–v1.5.0
  debug builds), 1 signer (Android Debug cert). `zipalign -c`:
  Verification successful on both APKs. APK grew 29.7 → 29.8 MB
  (debug, +41 KB).
- Source ZIP `lingguang-service-app-1.6.0-src.zip` — generated from
  the exact tree that was built (including this README), same file
  set as the v1.5.0 ZIP plus the new v1.6.0 files; no build caches /
  logs, no credentials. (The ZIP's size, SHA-256, and file count are
  recorded in the delivery report, not here — a README that states
  its own ZIP's hash can never be self-consistent.)

**NOT verified here:** install and run on a real phone (no emulator
or device in this environment) — the v1.6.0 UI (update-prompts
switch, 卸载重装 button + data-loss dialog, sync-history viewer,
仅重试失败的 button, preset-index add/list), the first real
update-prompt notification, the first uninstall → install chain,
the first auto-merged sync (including a same-mtime/different-SHA
conflict deferred to the manual screen), the first retry-only run
(including the 30s/2min backoff waits), and the first preset-index
import are code-reviewed and unit-tested at the core level but
unexercised on hardware. The Drive live flow in particular cannot
be end-to-end tested on this VM (no Google account sign-in here).
The v1.6.0 phone run is: install a packaged APK, re-extract a newer
bundle and package it, confirm the "N 个应用可更新" notification
appears and opens the 已安装 tab (and that turning the Pro switch
off stops the prompts while the tab badge still counts); on a
cert-mismatch app (installed from another key), tap 卸载重装，
confirm the dialog says data will be deleted, and confirm the new
APK installs after the uninstall; in 云同步， turn on auto-sync,
make a both-sides change (edit a bundle on the phone and the same
file on Drive web), finish a job and confirm the auto-sync merges
(newer wins) and the history (查看同步历史） lists the files and
directions; in Pro settings → 查看运行记录， open a run with
failures, tap 仅重试失败的 and confirm only the failed items re-run,
then tap the batch summary notification and confirm it opens that
run's detail; in the preset picker → 更多… → 发现预设 → 添加预设
索引， paste an index URL and confirm valid entries list and an
invalid entry is shown as skipped, then import one and confirm a
same-name higher-version preset warns before overwriting.

### v1.5.0 (2026-11-29)

- `./build.sh :core:test assembleDebug assembleRelease` — **BUILD
  SUCCESSFUL** (6m 32s). **144/144 tests pass** (119 from v1.4.0 + 25
  new: DeletePropagationTest 8, ScheduledBatchRunLogTest 5,
  ChainedInstallTest 5, AppCardModelTest 5, ScheduledBatchTest +2
  charging-gate cases).
- Debug APK `dist/lingguang-toolkit-1.5.0-debug.apk` — 29,710,346 B,
  SHA-256 `4212e69e…`. Release APK (unsigned, parent signs post-build
  as in v1.0.0) `dist/lingguang-toolkit-1.5.0-release-unsigned.apk` —
  27,589,559 B, SHA-256 `f8492e2d…` (`apksigner verify`: DOES NOT
  VERIFY, "Missing META-INF/MANIFEST.MF" — genuinely unsigned).
  `aapt dump badging` on the debug APK: package
  `com.lingguang.toolkit`, versionCode 6, versionName 1.5.0, minSdk 26,
  targetSdk 34, compileSdk 36, label 灵光打包， including
  `POST_NOTIFICATIONS` and `MANAGE_EXTERNAL_STORAGE`, plus the
  WorkManager permissions. `apksigner verify` on the debug APK:
  v2+v3 true (v1 false — expected at minSdk 26, same as v1.1.0–v1.4.0
  debug builds), 1 signer (Android Debug cert). `zipalign -c`:
  Verification successful on both APKs. APK grew 29.7 → 29.7 MB
  (debug, +47 KB).
- Source ZIP `lingguang-service-app-1.5.0-src.zip` — 230 files, no
  build caches/logs, no credentials, generated from the exact tree
  that was built (including this README). (The ZIP's size and SHA-256
  are recorded in the delivery report, not here — a README that
  states its own ZIP's hash can never be self-consistent.)

**NOT verified here:** install and run on a real phone (no emulator
or device in this environment) — the v1.5.0 UI (sync progress + cancel
button, delete-propagation switch + confirmation dialog, charging
switch + 立即运行 + run-log viewer, installed-tab badge, card-style
picker, 发现预设 list), the first real incremental sync with a cancel
mid-way, the first delete-propagation run, the nightly batch under the
charging constraint, the one-shot 立即运行， and the chained
update-all install are code-reviewed and unit-tested at the core level
but unexercised on hardware. The Drive live flow in particular cannot
be end-to-end tested on this VM (no Google account sign-in here). The
v1.5.0 phone run is: in 云同步， start a sync of several bundles and
watch the per-file progress, hit 取消 mid-file and confirm the next
sync continues from the finished files; delete one bundle locally,
turn on 同步删除， sync and confirm the dialog lists exactly that file
on the Drive side before confirming; enable 定时批量 with 仅 Wi-Fi 且
充电时， tap 立即运行 and check the run log (Pro settings → 查看运行记录）;
in 素材库 → 已安装， confirm the tab badge counts the updatable apps,
tap 更新全部并安装 and confirm each update installs in turn with a
summary at the end; preview a bundle, share its card in each of the
three styles; in the preset picker → 更多… → 发现预设， confirm the
four built-ins list first and one imports cleanly.

### v1.4.0 (2026-11-29)

- `./build.sh :core:test assembleDebug assembleRelease` — **BUILD
  SUCCESSFUL** (6m 36s). **119/119 tests pass** (85 from v1.3.0 + 34
  new: SyncManifestTest 12, ScheduledBatchTest 8, UpdateAllTest 6,
  PresetGalleryTest 8).
- Debug APK `dist/lingguang-toolkit-1.4.0-debug.apk` — 29,663,435 B,
  SHA-256 `cd98650f…`. Release APK (unsigned, parent signs post-build
  as in v1.0.0) `dist/lingguang-toolkit-1.4.0-release-unsigned.apk` —
  27,555,191 B, SHA-256 `5bac0487…` (`apksigner verify`: DOES NOT
  VERIFY, "Missing META-INF/MANIFEST.MF" — genuinely unsigned).
  `aapt dump badging` on the debug APK: package
  `com.lingguang.toolkit`, versionCode 5, versionName 1.4.0, minSdk 26,
  targetSdk 34, compileSdk 36, label 灵光打包， including
  `POST_NOTIFICATIONS` and `MANAGE_EXTERNAL_STORAGE`, plus the
  WorkManager permissions (`WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`).
  `apksigner verify` on the debug APK: v1+v2+v3 true (1 signer,
  Android Debug cert). `zipalign -c`: Verification successful on both
  APKs. APK grew 29.6 → 29.7 MB (debug).
- Source ZIP `lingguang-service-app-1.4.0-src.zip` — 219 files, no
  build caches/logs, no credentials, generated from the exact tree
  that was built (including this README). (The ZIP's size and SHA-256
  are recorded in the delivery report, not here — a README that
  states its own ZIP's hash can never be self-consistent.)

**NOT verified here:** install and run on a real phone (no emulator
or device in this environment) — the v1.4.0 UI (incremental sync
screen + conflict dialog, scheduled-batch settings, 已安装 tab,
preview header + app card, preset gallery + URL import), the
nightly WorkManager batch, the update-all install, and the Drive
incremental sync are code-reviewed and unit-tested at the core level
but unexercised on hardware. The Drive live flow in particular
cannot be end-to-end tested on this VM (no Google account sign-in
here): the manifest diff, conflict decision, merge plan, and
per-file upload/download code paths are unit-tested, but the first
real sync must happen on a phone (see `docs/drive-sync-setup.md`).
The v1.4.0 phone run is: in 云同步， sync once (first sync uploads
per-file + manifest), change one bundle, sync again and confirm
only that file uploads; simulate a conflict (edit on a second phone
or via Drive web) and confirm the three-way prompt; enable 定时批量
(grant notifications), set the time a few minutes ahead, confirm
one summary notification; in 素材库 → 已安装， confirm an installed
app lists with 打开/卸载， and 更新全部 packages only the due ones;
preview a bundle, share its card, tap 打包这个应用.

### v1.3.0 (2026-11-29)

- `./build.sh :core:test assembleDebug assembleRelease` — **BUILD
  SUCCESSFUL** (7m 7s). **85/85 tests pass** (57 from v1.2.0 + 28
  new: UpdateFlowTest 5, PackageNameValidatorTest 6, DriveBackupTest
  3, DriveAuthTest 7 — including the RFC 7636 PKCE test vector
  (`dBjftJeZ4…` → `E9Melhoa2O…`), RecheckTest 4, PresetShareTest 3).
- Debug APK `dist/lingguang-toolkit-1.3.0-debug.apk` — 29,604,429 B,
  SHA-256 `43fbe69e…`. Release APK (unsigned, parent signs post-build
  as in v1.0.0) `dist/lingguang-toolkit-1.3.0-release-unsigned.apk` —
  27,513,875 B, SHA-256 `65a08b5e…` (`apksigner verify`: DOES NOT
  VERIFY, "Missing META-INF/MANIFEST.MF" — genuinely unsigned).
  `aapt dump badging` on the debug APK: package
  `com.lingguang.toolkit`, versionCode 4, versionName 1.3.0, minSdk 26,
  targetSdk 34, compileSdk 36, label 灵光打包， including
  `POST_NOTIFICATIONS` and `MANAGE_EXTERNAL_STORAGE`.
  `apksigner verify` on the debug APK: v2+v3 true (v1 false — same as
  v1.1.0/v1.2.0 debug builds), 1 signer (Android Debug cert).
  `zipalign -c`: Verification successful. `aapt dump xmltree` on the
  manifest confirms `DriveSyncActivity` is registered and the OAuth
  redirect intent-filter (`com.lingguang.toolkit` /
  `oauth2redirect`) is on MainActivity. APK grew 28.2 → 29.6 MB
  (WorkManager + security-crypto).
- Source ZIP `lingguang-service-app-1.3.0-src.zip` — 211 files, no
  build caches/logs, no credentials, generated from the exact tree
  that was built (including this README). (The ZIP's size and SHA-256
  are recorded in the delivery report, not here — a README that
  states its own ZIP's hash can never be self-consistent.)

**NOT verified here:** install and run on a real phone (no emulator
or device in this environment) — the v1.3.0 UI (re-check switch,
Drive sync screen, library update rows, preset share/import), the
WorkManager re-check, the update install, and the Drive OAuth flow
are code-reviewed and unit-tested but unexercised on hardware. The
Drive live flow in particular cannot be end-to-end tested on this VM
(no Google account sign-in here): the PKCE math, token parsing, and
backup ZIP round-trip are unit-tested and the browser redirect
plumbing is wired, but the first real sign-in must happen on a phone
(see `docs/drive-sync-setup.md`). The v1.3.0 phone run is: enable
auto re-check in Pro (grant notifications) → follow an author →
confirm a new app notifies; in the library, install a packaged APK,
re-extract a newer bundle, tap 更新 → confirm it installs as an
update without uninstalling; in 云同步， paste the OAuth client ID
→ connect → 同步到 Drive → on a second phone, 从 Drive 恢复.

### v1.2.0 (2026-11-29)

- `./build.sh :core:test assembleDebug assembleRelease` — **BUILD
  SUCCESSFUL**. **57/57 tests pass** (BatchLinksTest 7, BundleLibraryTest
  4, DeviceCompatTest 5, JobQueueTest 5, LinkCleanerTest 11,
  MultiTargetTest 8, PresetsTest 3, ProfileExportTest 7,
  SigningRegressionTest 1, SpikeTest 5, TimingTest 1).
- **Speed (TimingTest, synthetic bundle over a local server, 100 ms /
  request, 43 files, 33 downloads):** sequential (threads=1) 4,304 ms
  (downloads phase 3,650 ms) vs parallel (threads=8) 677 ms (downloads
  phase 546 ms) — **6.4× faster**, identical output (43 files, 0
  failures in both runs). Diagnostic note: the first timing run measured
  29.6 s sequential because the synthetic fixture's JS referenced the
  round-1 images with a wrong relative path (`img/…` instead of
  `../img/…`), so 8 assets 404'd and each burned the 1 s + 2 s retry
  backoff — that run's numbers were retry time, not download time. Two
  fixes came out of it: the fixture path, and fail-fast on HTTP 4xx
  (a 404 is permanent; retrying it only burns the backoff). The numbers
  above are from the fixed run. Real Lingguang downloads will be
  faster/slower depending on the network; the ratio is what the
  parallel pool buys.
- **Per-target packaged APKs** (美妆店 bundle, `core/build/
  multitarget-work/`): 28 portrait, 28 landscape, 34, 35, 36 portrait,
  36 landscape — all `com.flashapp.meizhuangdian` versionCode 33
  versionName 1.0.33, minSdk 21, exactly the 4 permissions,
  `apksigner verify` v1+v2+v3 true, `zipalign -c` pass. `aapt2 dump
  xmltree` confirms `screenOrientation=1 portrait` on portrait builds
  and `=0 landscape` on landscape builds, and `android:exported`
  present on the launcher activity + receiver (target 34). The
  MultiTargetTest asserts all of this (badging targetSdk, dex markers
  for FLAG_IMMUTABLE / 3-arg registerReceiver / BackCallback on 36,
  AXML re-parse, apksigner, zipalign, IntegrityCheck).
- Debug APK `dist/lingguang-toolkit-1.2.0-debug.apk` — 28,260,803 B,
  SHA-256 `4b3d33d3…`. Release APK (unsigned, parent signs post-build
  as in v1.0.0) `dist/lingguang-toolkit-1.2.0-release-unsigned.apk` —
  26,370,586 B, SHA-256 `19dc9b79…`. `aapt dump badging` on both:
  package `com.lingguang.toolkit`, versionCode 3, versionName 1.2.0,
  minSdk 26, targetSdk 34, compileSdk 36, label 灵光打包， including
  `MANAGE_EXTERNAL_STORAGE`. `apksigner verify` on the debug APK:
  v2+v3 true (v1 false — same as v1.1.0's debug build). `zipalign -c`:
  Verification successful on both APKs. All 8 template variants are
  embedded (`assets/template-sq/-34/-35/-36`, `template-h/-h-34/-h-35/
  -h-36`) — that is why the APK grew from 13.3 MB (v1.1.0) to 28.2 MB.
- Source ZIP `lingguang-service-app-1.2.0-src.zip` — 192 files, no
  build caches/logs, no credentials, generated from the exact tree
  that was built (including this README). (The ZIP's size and SHA-256
  are recorded in the delivery report, not here — a README that
  states its own ZIP's hash can never be self-consistent.)

**NOT verified here:** install and run on a real phone (no emulator
or device in this environment). The v1.2.0 UI (dual mode, queue card,
profile screen, library, tutorial), the foreground service, the
all-files permission flow, the widget, and the Bug A/B fixes are
code-reviewed and unit-tested but unexercised on hardware. The
extraction service itself was proven on a real phone by the user in
v1.0.0 (墨痕武道）; the v1.2.0 phone run is: paste the 墨痕武道 share
text → 提取并打包 in Simple mode → install the produced APK → open
it; then switch to Pro mode and try a batch + a profile 全部提取.
Target 36 additionally needs a real Android 16 device.

### v1.1.0 (2026-11-29)

- `./build.sh :core:test assembleDebug assembleRelease` — **BUILD
  SUCCESSFUL** (18m 45s). **17/17 tests pass** (SpikeTest 5/5,
  LinkCleanerTest 11/11 — including the user's exact 墨痕武道 paste —
  SigningRegressionTest 1/1 under a stub cut-down "BC" provider).
- Debug APK `dist/lingguang-toolkit-1.1.0-debug.apk` — 13,318,742 B,
  SHA-256 `3d55db06…`. Release APK (unsigned, parent signs post-build
  as in v1.0.0) `dist/lingguang-toolkit-1.1.0-release-unsigned.apk` —
  11,554,461 B, SHA-256 `6a8cdc57…`. `aapt dump badging` on the
  release APK: package `com.lingguang.toolkit`, versionCode 2,
  versionName 1.1.0, minSdk 26, targetSdk 34, compileSdk 36, label
  灵光打包. `apksigner verify` on the debug APK: v2+v3 true (v1 as in
  v1.0.0 — present, reported only with `--min-sdk-version 21`).
  `zipalign -c`: Verification successful on both APKs.
- New icon confirmed in the built APK (`unzip -l`): adaptive
  `mipmap-anydpi-v26/ic_launcher.xml` + `ic_launcher_round.xml`,
  foreground/background PNGs, legacy icons at all five densities,
  plus `res/drawable/app_icon.png` used by the header. The adaptive
  and round previews were visually inspected (no seam, box intact).
- Source ZIP `lingguang-service-app-1.1.0-src.zip` — 142 files, no
  build caches/logs, no credentials, generated from the exact tree
  that was built (including this README). (The ZIP's size and SHA-256
  are recorded in the delivery report, not here — a README that
  states its own ZIP's hash can never be self-consistent.) A
  clean-room rebuild from the source ZIP alone was verified for
  v1.0.0; it was not re-run for v1.1.0.
- Environment fix found during this build: the Hatch egress CA
  rotates; the v1.0 truststore went stale (`PKIX … Signature does not
  match` on new downloads while curl kept working). Rebuilt from the
  system bundle; `build.sh` now auto-rebuilds when the system CA file
  is newer. See quirk 3 above and `tools/rebuild-truststore.java`.

**NOT verified here:** install and run on a real phone (no emulator
or device in this environment). The v1.1.0 UI, clipboard auto-detect,
profile list, and the Bug A/B fixes are code-reviewed and unit-tested
but unexercised on hardware. The extraction service itself was proven
on a real phone by the user in v1.0.0 (墨痕武道）; the v1.1.0 fixes
still need a phone run: paste the 墨痕武道 share text → extract →
package → install the produced APK → open it.

### v1.0.0 (2026-11-29)

- `./build.sh :core:test` — **5/5 pass** under Gradle (BUILD SUCCESSFUL).
  AXML round-trip, arsc patch, extraction parsing against the recorded
  `_api.json` fixture （网恋模拟器 v51, author 巴黎）, package naming,
  full package+sign+verify end-to-end.
- End-to-end packaging on the 美妆店 bundle: produced
  `美妆店模拟器_1.0.33.apk` (7,093,416 B, webapp 22 files, 14 permissions
  removed). `aapt2 dump badging`: package `com.flashapp.meizhuangdian`,
  versionCode 33, versionName 1.0.33, minSdk 21, targetSdk 28, exactly
  4 permissions, icon `res/mipmap/icon.png`. `apksigner verify`:
  v1+v2+v3 true. `zipalign -c`: Verification successful. The packaged
  webapp was rendered offline (`test_offline.py`): 0 blocked external
  requests, 0 failed files, interactive shop-setup screen renders.
- `./build.sh assembleDebug assembleRelease` — **BUILD SUCCESSFUL**.
  Debug APK 10,412,525 B, release APK 9,064,887 B (signed post-build).
  `aapt2 dump badging` on the release APK: package
  `com.lingguang.toolkit`, versionCode 1, versionName 1.0.0, compileSdk
  36, minSdk 26, targetSdk 34, label 灵光打包， launcher activity
  `MainActivity`, template APK embedded as `assets/template-sq.apk`.
  `apksigner verify`: v2+v3 true; v1 signature present and verifies
  when checked with `--min-sdk-version 21` (apksigner skips v1 reporting
  at minSdk 26 because v1 is only needed below API 24). `zipalign -c`:
  Verification successful on both APKs.

**NOT verified here:** install and run on a real phone (no emulator or
device in this environment). The MainActivity / install-intent /
FileProvider / preview flows are code-reviewed but unexercised on
hardware. First thing to do on a phone: paste a share link, extract,
package, install the produced APK, and open it.

## Link cleaning (v1.1.0)

`core/.../extract/LinkCleaner.kt` takes arbitrary pasted text and
returns `{ kind: single|profile, id, cleanUrl }` where cleanUrl is
always exactly `https://www.lingguang.com/share/<id>` — no query
string, no fragment, no wrapper text. Handles: the full share message
(Chinese wrapper text, emoji, quoted app name, `?sharemedium=others`),
a bare share URL, a bare `CONTENT-…` token, a bare `USER_PROFILE-…`
token, a profile homepage URL, and surrounding whitespace/newlines.

Note the id format is **not a strict UUID**: live ids are 8-4-4-4-**14**
(e.g. `CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319` — the last group
has 14 hex chars). A strict `{12}` truncated the id; the spec test
(the user's exact 墨痕武道 paste) caught it.

The paste field auto-cleans on paste (TextWatcher — hand-typed tokens
are left alone so typing is not disturbed) and a clipboard auto-detect
chip appears on foreground when the clipboard holds a link. The
MainActivity always runs `LinkCleaner.clean()` before any network call,
and `Extractor` also cleans its input — so a raw paste can never reach
an API call or a header. `HttpHeaders.sanitize()` drops everything
outside visible ASCII + tab from header values (defense in depth).

## Signing on Android (Bug B, v1.1.0)

v1.0.0 named provider `"BC"` when building the self-signed certificate
(`JcaContentSignerBuilder.setProvider("BC")`) and registered
BouncyCastle at startup. On a real phone that fails with "cannot create
signer: no such algorithm: SHA256WITHRSA for provider BC": Android
ships its own cut-down `"BC"` provider without that signer, and
`Security.addProvider()` cannot replace it (same name already
installed → returns -1). The JVM spike test never caught it because
desktop BouncyCastle is full.

Fix: never name a provider. BouncyCastle classes are used only as
builders (X500Name, JcaX509v3CertificateBuilder,
JcaContentSignerBuilder); with no provider set they use the JCA
default — Conscrypt on Android, SunRsaSign on the JVM — both offer
SHA256withRSA. `SigningRegressionTest` reproduces the Android
condition on the JVM (a stub `"BC"` provider offering nothing) and
asserts key generation + sign + verify still succeed.

## Deliberately NOT in v1 (desktop-only / not attempted)

- Bundle optimisation (WebP/pngquant/MP3 re-encode) — needs binaries not
  on a phone.
- `POST_NOTIFICATIONS` (33+) — not requested; the batch foreground
  service's notification is shown by the system without it.
- Scoped storage / MediaStore — the app uses its private dir, the
  user-chosen folder via all-files access, or SAF instead.
- The desktop localise step that downloads an unrelated AMap label icon
  when the bundle doesn't use AMap is not ported (known wart).

(Superseded in v1.2.0: targetSdk switching and the target-36
back-callback migration are now in — pre-built template variants in
`assets/`, built by `tools/build_template_variants.py`. The H template
differs from SQ only in manifest meta-data (`whole`/`level`); neither
template manifest sets `screenOrientation` — the packager adds it by
AXML surgery on the launcher activity.)

(Superseded in v1.12.0: the binary templates are retired. The player
shell is built from source in `shell/` (one module, four APKs via
`-PshellTargetSdk=`); the `-h` variants are gone — orientation is
purely the packager-set `screenOrientation`, and the shell always
enters immersive fullscreen. The old APKs are kept in
`shell/legacy-templates/` for reference. See `docs/shell-spec.md`.)

## NSH verdict (checked 2026-11-29 — NOT adopted for v1)

NSH = 长桥开源 Native Shell (`nsh.dev`, `longbridge/nsh`, Apache-2.0,
Rust-first, Android views, min API 28). It makes an app's **own UI**
native instead of H5, but it **cannot run HTML/JS flash apps** — those
still need a web engine, and NSH can only embed a WebView as a
component. It is also very new (Oct 2026, frequent breaking API changes,
reviews say not production-ready). Verdict: v1 is pure Kotlin + Android
Views for the service UI, WebView only as the game player inside
packaged APKs (and optionally an in-app preview). Revisit NSH if it
matures and the service UI itself ever needs to be non-View-based.

## Two hardest parts (evidence)

- **AXML package rename.** The template manifest's string pool is
  UTF-16 (not UTF-8), the old binary template's `resources.arsc`
  package name was `com.template.lingguang.atrbfac` (not the manifest
  package; v1.12.0's source-built shell uses `com.template.lingguang`
  for both), and the old template had 18 permissions (not 17 —
  BLUETOOTH_ADMIN was missed in the skill doc; the shell declares
  exactly the 4 the packager keeps, plus one AGP auto-adds which the
  packager strips). All three were found by parsing the template and are
  handled in `Axml.kt` / `Arsc.kt` / `ApkPackager.kt`. A one-letter typo
  (`linguang`) in the expected package constant cost a debug round; the
  fix was verified by re-parse, not by eyeballing.
- **Signing + zipalign on-device.** `AlignedZipWriter` must keep its
  byte-offset accounting in exactly one place (an early version
  double-counted header bytes and apksig rejected the APK with "Central
  Directory overlaps with End of Central Directory"). Signing is done
  with the apksig library (same code as the `apksigner` CLI) against a
  BouncyCastle-generated key persisted in app-private storage.
