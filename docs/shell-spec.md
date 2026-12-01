# Player shell spec (v1.12.0) — source of truth

The packaged flash app's player shell is built **from source** in the
`shell/` Gradle module (Kotlin + WebView). It replaces the prebuilt binary
templates that `ApkPackager` used to patch (`template-sq.apk`,
`template-34/35/36.apk`, `template-h*.apk`, built from the `SQ.apk` /
`H.apk` binaries in `lingguang-APK-toolbox/apk_template/`).

This document is the behaviour contract. It is grounded in an
apktool decode of the old `SQ.apk` / `H.apk` / `template-34/35/36.apk`
(2026-11-30, `work/shell-inspect/decode-*`); where the new shell
deliberately differs, the difference is named below.

## Template-inspection findings (what the old binaries actually did)

- **H vs SQ differ ONLY in manifest meta-data** (`whole`/`level`):
  SQ `whole=true, level=false`; H `whole=false, level=true`. No smali,
  asset, or resource difference (verified by full decoded-tree diff).
  Semantics, from `mt/webapp/setwebapp.smali` `onCreate` (meta-data is
  read via `q(String)` → `Bundle.get(key).toString()`):
  - `whole == "true"` → `entire(true)` → immersive fullscreen on.
  - `level == "true"` → `screen(true)` → `setRequestedOrientation(0)`
    (landscape). `erect(true)` is the portrait twin
    (`setRequestedOrientation(1)`).
  - `serve` is parsed as an int (`parseInt("setphp")` throws and is
    caught; flag stays off) and `sign` is read but only used by the JS
    bridge (`ai()` / `decide()`). Neither affects the game load.
  - The `"null"` branches (`whole == "null"` → PiP 6:10, `level ==
    "null"` → `erect(true)`, `serve == "null"` → `e()`) are dead for
    these templates: the keys are always present, so `q()` never
    returns the string `"null"`.
  - **Consequence: the `-h` variants are gone.** Orientation is set at
    package time by `ApkPackager` as `android:screenOrientation` on the
    launcher activity (as before); the new shell always enters immersive
    fullscreen at startup, so landscape builds *gain* the fullscreen
    SQ used to have (see "Deliberately not replicated").
- **Start URL:** `onCreate` loads `aA`, which is the AES-decrypted
  contents of `res/raw/mtsza.web` (88-byte encrypted blob;
  `0x7f050000`; the other two blobs `mtszb`/`mtszc` feed other
  fields). If it starts with `http://` / `https://` / `file://` and
  contains no newline, it is `loadUrl()`-ed. For a packaged bundle
  that resolves to the asset URL below. The new shell loads the asset
  URL directly — no encrypted blobs, no `res/raw/*.web`.
- **WebView setup** (`fh.smali`, the `b()` initializer): JS enabled,
  DB enabled, file access on, content access on, multiple windows on,
  JS-can-open-windows on, loads-images on, file-access-from-file-URLs
  on, universal-access-from-file-URLs on, default encoding `utf-8`,
  built-in zoom + support zoom on, display-zoom-controls off,
  geolocation on, media-playback-requires-user-gesture off,
  block-network-image off, wide viewport + overview mode on,
  DOM storage on, layout `SINGLE_COLUMN`, WebContentsDebugging off,
  scrollbars + haptic feedback off, mixed-content mode `0`
  (`ALWAYS_ALLOW`), JS interface `setwebapp` exposed under the name
  **`webapp`**, `WebViewClient` (`fj`), `WebChromeClient` (`fp`),
  `DownloadListener` (`fy`) → `DownloadManager`, long-click and touch
  listeners. Cache mode is set to `LOAD_DEFAULT` in two places.
- **JS bridge surface:** `mt.webapp.setwebapp` exposes ~100
  `@JavascriptInterface` methods (file I/O, `fetch`, `notify`,
  floating window, PiP, shortcuts, vibrate, audio, …). The extracted
  games do **not** call it: the real-bundle fixture
  (`core/src/test/resources/bundle-meizhuangdian/`, a React app)
  contains zero `webapp.*` references in its HTML/JS, and bundles
  render in a plain desktop browser during extraction testing.
  v1.13.0: this is now enforced, not assumed — the packager scans
  every bundle for `webapp.*` (`WebappBridgeScan`) and warns, and
  the self-check fails the bundle on any hit.
- **WebChromeClient `fp` (v1.13.0 audit — the v1.12.0 shell missed
  half of it):** `onCreateWindow` (creates a new WebView, adds it
  to a multi-window list, back switches windows),
  `onShowFileChooser` (launches a picker intent),
  `onReceivedSslError` is on the **client** `fj`, not `fp` (see
  below). `onGeolocationPermissionsShowPrompt` requests the runtime
  location permission and then invokes the callback with
  `(origin, true, true)` — it DOES grant (the v1.12.0 note saying
  "not verified to grant" was wrong). `onPermissionRequest` likewise
  requests camera/mic and grants all requested resources.
  `onJsAlert` / `onJsConfirm` / `onJsPrompt` build plain
  `AlertDialog`s. `onProgressChanged` / `getVideoLoadingProgressView`
  are progress UI only. `onCloseWindow` switches back to the
  previous window in the list.
- **WebViewClient `fj` (v1.13.0 audit):** `onReceivedSslError`
  calls `handler.proceed()` — SSL errors are IGNORED.
  `shouldInterceptRequest` checks whether the URL starts with a
  remote base string and serves/rewrites it (builder-platform
  serving; the packaged page is a file:// asset, so this path
  never fires for a packaged bundle). `onPageFinished` /
  `onPageStarted` / `onReceivedError` /
  `onReceivedHttpAuthRequest` run builder-platform post-load /
  install flows. `shouldOverrideUrlLoading` matches the contract
  (http/https/file/about stay, other schemes go external).
- **Long-click `fi` (v1.13.0 audit):** on long-press it fires a
  builder-platform JS hook (only when the hook string is non-empty
  — dead for packaged games) and returns `false`, i.e. the default
  long-press menu is NOT suppressed. The touch listener `ga` is
  pure pull-to-refresh machinery (coordinates the WebView scroll
  with the `SwipeRefreshLayout`).
- **Cache mode (v1.13.0 audit — the v1.12.0 note was imprecise):**
  it is NOT "LOAD_DEFAULT in two places". `el` sets `LOAD_NO_CACHE`
  (2) or `LOAD_DEFAULT` (-1) depending on a network-detection flag,
  and `setwebapp` sets `LOAD_DEFAULT` (-1) or
  `LOAD_CACHE_ELSE_NETWORK` (1) in two branches — the old template
  switched cache policy at runtime. The new shell is `LOAD_DEFAULT`
  always (see "Deliberately NOT replicated").
- **Back button** (`onKeyDown`, `KEYCODE_BACK` 0x4): if a floating
  view is showing → dismiss it; else if a JS back-hook string is set
  → `evaluateJavascript` it; else if `canGoBack()` → `goBack()`; else
  if the multi-window list has > 1 → switch window; else
  double-press-to-exit within 2000 ms (first press toasts
  `再按一次退出`, second press exits). Volume keys 0x18/0x19 are
  handled separately (volume UI, untouched by the back migration).
- **Downloads:** `DownloadListener` builds a `DownloadManager.Request`
  (notification visible on completion, media-scanner allowed, title +
  MIME set, all networks, roaming + metered allowed, visible in
  Downloads UI, destination `DIRECTORY_DOWNLOADS/<name>.apk`) and
  enqueues it. `mt.webapp.document` (receiver, `DOWNLOAD_COMPLETE` /
  `DOWNLOAD_NOTIFICATION_CLICKED`) reads `EXTRA_DOWNLOAD_ID`, resolves
  the URI + MIME via `DownloadManager`, and opens the file
  (`ACTION_VIEW`); if it cannot, it toasts.
- **`shouldOverrideUrlLoading`:** `http://`, `https://`, `file://`,
  `about:` stay in the WebView (falls through to super); other
  schemes are handed to an external intent.
- **Manifest (decoded `SQ.apk`):** package `com.template.lingguang`
  (the decoded manifest shows `com.template.lingguang.atrbfac` —
  that is the apktool `renameManifestPackage` quirk; the binary
  manifest package is `com.template.lingguang`, and the arsc package
  chunk is `com.template.lingguang.atrbfac`). minSdk 21, targetSdk 28,
  compileSdk 30, versionCode 1 / versionName `1.0`, label `项目模板`
  (literal string), launcher activity `mt.webapp.setwebapp`
  (`singleTask`, `configChanges`
  `keyboard|keyboardHidden|layoutDirection|orientation|screenLayout|screenSize|smallestScreenSize|uiMode`,
  `adjustResize`, `supportsPictureInPicture`), `VIEW` intent-filter
  for `http`/`https`/`scheme`, `android.max_aspect` = **4.0**,
  receiver `mt.webapp.document`, provider
  `android.support.v4.content.FileProvider` authority
  `com.template.lingguang.fileProvider` (`@xml/paths`, an
  `<external-path name="name" />` with no path), `uses-feature
  android.software.webview` (required), 18 permissions (the packager
  strips them to 4). Layouts: `main` (WebView in a
  `SwipeRefreshLayout`), `popup` (download-confirm dialog),
  `xmin` (floating-window icon), `xweb` (floating-window bar).
- **target-34/35/36 variants** (built by
  `tools/build_template_variants.py`): manifest gains
  `android:exported="true"` on the launcher activity + receiver;
  smali gains `FLAG_IMMUTABLE` (`0x8000000` → `0xc000000`,
  `FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE`) and the two
  `registerReceiver` calls rewritten to the 3-arg API-33 overload with
  `RECEIVER_EXPORTED` (0x2), guarded by `SDK_INT >= 33` (2-arg fallback
  below); 36 additionally gains `setwebapp$BackCallback` +
  `handleBack()` (the back handling extracted out of `onKeyDown`).
  35 vs 34 differ **only** in `targetSdkVersion`. 36 vs 34 differ only
  in the back-callback class + `setwebapp.smali`. Cosmetic
  apktool-rebuild artifacts: `popup.xml` style ref
  `?android:attr/buttonBarButtonStyle` →
  `?android:buttonBarButtonStyle`, `bsh/JavaCharStream.smali`
  `staticFlag` initializer, dummy `res/values/mipmaps.xml` removed +
  real 512×512 placeholder icon at `res/mipmap-xxxhdpi/icon.png`.

## The contract (what the source-built shell must satisfy)

- **Module:** `shell/`, `com.android.application`, namespace +
  `applicationId` `com.template.lingguang`, minSdk 21, compileSdk 36,
  `targetSdk` from Gradle property `-PshellTargetSdk=` (28 | 34 | 35 |
  36; default 28), versionCode 1 / versionName `1.0`. One module, four
  APKs from the same source. Deps minimal and offline-available:
  `androidx.core:core-ktx:1.13.0` (FileProvider only).
- **Manifest:** literal label `项目模板` (NOT a `@string` ref — the
  packager's AXML `setString` throws on a reference-typed label);
  `allowBackup=true`, `hardwareAccelerated=true`,
  `usesCleartextTraffic=true`, `resizeableActivity=true`,
  `roundIcon=@mipmap/icon`, `android.max_aspect=4.0` meta-data,
  `uses-feature android.software.webview` required, exactly the 4
  permissions the packager keeps (`INTERNET`,
  `ACCESS_NETWORK_STATE`, `MODIFY_AUDIO_SETTINGS`, `VIBRATE`).
  Launcher activity `com.template.lingguang.PlayerActivity`,
  `exported=true`, `singleTask`, the same `configChanges` set,
  `adjustResize`, `supportsPictureInPicture=true`, MAIN/LAUNCHER +
  VIEW (`http`/`https`/`scheme`) intent-filters, **no**
  `screenOrientation` (the packager sets it per build). Receiver
  `com.template.lingguang.DownloadReceiver`, `exported=true`,
  `DOWNLOAD_COMPLETE` / `DOWNLOAD_NOTIFICATION_CLICKED`. Provider
  `androidx.core.content.FileProvider`, authority
  `com.template.lingguang.fileProvider`, `exported=false`,
  `grantUriPermissions=true`, `@xml/paths`. `android:enableOnBackInvokedCallback`
  is `true` only when `targetSdk >= 36` (manifest placeholder).
  `resources.arsc` package is `com.template.lingguang` — no
  `.atrbfac` quirk. A real 512×512 placeholder icon ships at
  `res/mipmap/icon.png` — unqualified, deliberately: the packager
  replaces the icon at that exact path, and a density-qualified
  placeholder (e.g. `res/mipmap-xxxhdpi-v4/icon.png`) would win
  resource resolution and the bundle cover would never show.
- **Player:** `PlayerActivity` creates a `WebView` filling the screen,
  applies the settings above (except the deprecated no-ops:
  `setRenderPriority`, `setSavePassword`, `setSaveFormData`), loads
  `file:///android_asset/webapp/index.html`, enters immersive
  fullscreen at startup. `WebViewClient`: `http(s)`/`file`/`about:`
  URLs stay in the WebView; other schemes are opened with an external
  `ACTION_VIEW` intent when one resolves, otherwise ignored.
  `onReceivedSslError` calls `handler.proceed()` (v1.13.0,
  matching the old template — see the trade-off note at the call
  site: packaged apps are sideloaded, the main page is a local
  file:// asset, only https subresources are affected).
  `WebChromeClient`: fullscreen-video custom view supported;
  `onCreateWindow` opens `window.open()` popups as an overlay
  WebView (one at a time; back closes it — v1.13.0, the old
  multi-window list collapsed to close-and-return); `onCloseWindow`
  closes the popup; `onShowFileChooser` runs an
  `ACTION_GET_CONTENT` picker (v1.13.0); JS dialogs use the
  default handling (Chromium shows its own dialogs, functionally
  the same as the old template's plain `AlertDialog`s). Geolocation
  and media-permission prompts use the default handling (denied):
  the old client DID grant them after a runtime permission request,
  but the packaged manifest strips the location/camera/mic
  permissions, so no fix was ever available and both old and new
  end with the page's error callback — only the error code differs.
  `DownloadManager` (visible-on-completion notification, destination
  `DIRECTORY_DOWNLOADS/<guessed filename>`). `DownloadReceiver`
  opens a completed download with `ACTION_VIEW`
  (`FLAG_GRANT_READ_URI_PERMISSION`), toasting when nothing can open
  it. Back (v1.13.0): fullscreen-video custom view first, then the
  popup WebView (close it), then `canGoBack()` → `goBack()`; else
  double-press-to-exit within 2000 ms with the `再按一次退出`
  toast. The priority lives in `ShellBackPress` (pure, tested).
  Target 36:
  `OnBackInvokedCallback` registered on the `OnBackInvokedDispatcher`
  (API 33+) calling the same `handleBack()`; below 36 the
  `onBackPressed()` path is used (mirrors the old smali migration,
  which registered the callback only for target 36).
- **Packaging invariants (what `ApkPackager` + tests assert):**
  the shell APK must survive the existing zip-level surgery —
  manifest package rename, arsc package rename (same-length string
  pool edit: `com.template.lingguang` → new package), version/label
  rewrite, FileProvider authority rename, permission strip (no-op:
  the shell already declares exactly the 4), icon swap, bundle staged
  under `assets/webapp/` (media STORED, bookkeeping files excluded),
  then v1/v2/v3 signing + 4-byte alignment.

## Deliberately NOT replicated (and why)

- **The `webapp` JS bridge (~100 methods).** The games are
  self-contained H5 (see the fixture evidence above); the bridge is
  the old webapp-builder platform's chrome (floating windows, PiP
  control, shortcuts, file download-to-sdcard, `fetch`/`notify`
  helpers). Reimplementing it from obfuscated smali would be a large,
  unverifiable surface. If a real game proves to need a bridge method,
  add that method then (first candidates: `fetch`, `notify`).
- **Floating window (`xmin`/`xweb` layouts, `SwipeRefreshLayout`
  pull-to-refresh, `popup` download-confirm dialog).** Game chrome
  from the builder platform; pull-to-refresh risks accidental reloads
  in a game. Downloads go straight to `DownloadManager` with its own
  completion notification.
- **Meta-data `whole` / `level` / `serve` / `sign` and the
  `res/raw/*.web` encrypted blobs.** Their runtime effects are folded
  into the shell directly: fullscreen is always on (SQ behaviour;
  landscape builds gain it — the old H template simply never called
  `entire(true)`), orientation comes from the AXML attribute the
  packager already sets, `serve`/`sign` only fed the bridge.
- **Runtime cache-policy switching** (`LOAD_CACHE_ELSE_NETWORK`
  offline fallback, `LOAD_NO_CACHE` branch). The new shell is
  `LOAD_DEFAULT` always: the packaged page is a file:// asset, so
  cache mode only affects remote subresources, and `LOAD_DEFAULT`
  already serves fresh cache. The offline fallback is a nicety for
  remote assets, not a correctness issue for the game.
- **Geolocation / camera-mic grants.** See the `WebChromeClient`
  contract above: the old client granted after a runtime request,
  but the packaged manifest never declares those permissions, so
  the grant could never produce a location fix or a media stream.
- **Long-click returning `false` (default long-press menu).** The
  new shell consumes the long-press (`{ true }`): the old listener
  only fired a dead builder-platform JS hook, and a selection
  menu popping up mid-game is the worse behaviour.
- **Request interception for the remote base URL** (`fj`).
  Builder-platform serving for a remote webapp; packaged bundles
  load from file:// with localized assets, so the path never fires.
- **Post-load hooks** (`onPageFinished` install flow,
  `onReceivedError` / `onReceivedHttpAuthRequest` handling). The
  new shell shows the WebView's default error page instead.
- **`POST_NOTIFICATIONS` (33+) and scoped-storage writes.** Still
  not fixed — same as the old templates (see README). The
  `DownloadManager` path is unaffected (the system service writes the
  file); the JS `notify()` path has no runtime permission request, so
  its notifications are silently dropped on 33+.
- **The old template's exact `onKeyDown` volume-key handling.**
  Volume keys keep default system behaviour (the old code only
  adjusted an in-app volume UI tied to the bridge).
