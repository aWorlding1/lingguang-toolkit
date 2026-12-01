# UI Redesign Plan — 灵光打包 v1.14.0

> PHASE 1 document (read-only audit, 2026-11-30). No code was changed to
> write this plan. The tree audited is the v1.12.0 tree plus v1.13.0
> changes already landed in it (`app/build.gradle.kts` already says
> versionCode 14 / 1.13.0; README's newest "Status" section is still
> v1.12.0 — v1.13.0 is wrapping up separately). **Re-check exact files
> at implementation time** (Phase 2): v1.13.0 may still land changes.
> Phase 2 implements v1.14.0 / versionCode 15 on top of whatever
> v1.13.0 lands.
>
> Source of truth for what to build: the user's brief (2026-11-30
> 12:24, "重做「灵光打包」安卓App的全部界面"). This plan maps that
> brief onto the actual tree and records the decisions the brief left
> to the implementer. No business logic changes — UI layer only —
> except the one functional bug the brief explicitly asks to fix
> (WebView false positive, §4).

## 0. Audit baseline (measured, not guessed)

| What | Result |
|---|---|
| UI stack | Traditional View/XML + programmatic Kotlin. `UiKit.kt` (408 lines) + `activity_main.xml` + 3 small layouts (`item_history`, `item_profile_app`, `widget_toolkit`). **No Jetpack Compose anywhere.** Stay on this stack; do not switch frameworks. |
| Material version | `com.google.android.material:material:1.12.0`, appcompat 1.7.0, recyclerview 1.3.2. No new dependency needed. |
| Theme today | `Theme.Material3.DayNight.NoActionBar`, violet + gold. Light: primary #6D28D9, onPrimary white; dark: primary #A78BFA, onPrimary #2E1065 (v1.9.0 fix). Gold/brown everywhere (`gold_secondary` #B97E0B, `gold_container`, `TintedGold` card style). |
| Screens (activities) | MainActivity (1961 lines), LibraryActivity (1741, hosts both 素材库 and 已安装 tabs), DriveSyncActivity (711), BatchActivity (236), ProfileActivity (394), PreviewActivity (190), SelfCheckActivity (332), TutorialActivity (133), FaqActivity (51), CompatibilityActivity (109), JobLogActivity (48), ScheduledBatchLogActivity (156). Plus `ToolkitWidget` (home-screen widget, 34 lines). |
| Shared components today | `UiKit.kt`: `column/scroll/row/divider`, `title/heading/sectionTitle/body/label`, `card/tintedCard`, `button/filledButton/ctaButton/tonalButton/outlinedButton/textButton/smallButton`, `statusChip/choiceChip`, `progressBar`, `emptyState`, `simpleScreen`, `bottomNav/wireBottomNav`. Styles in `res/values/styles.xml`. |
| Strings | 86 `<string>` entries in `res/values/strings.xml`. **42 .kt files contain hardcoded Chinese** (dialog titles like "定时批量时间", button labels, toasts, hints). Section 5 of the brief ("所有文字走字符串资源") is a large migration, not a tidy-up. |
| Hardcoded colours (code) | 5 hits, all in `AppCard.kt` (`Color.parseColor(model.…)`). Those colours come from `AppCardModel` — the shareable app-card PNG renderer, i.e. user-chosen card-template data, not UI chrome. Decision: keep, whitelisted explicitly in the enforcement test (§7). |
| Magic dp / px numbers (code) | 61 grep hits for `dp(…)` / `setPadding(…)` / `topMargin = …` / `textSize = …` literals in `app/src/main/java`. Baseline for the "zero after rewrite" rule. |
| Icons | 13 vector drawables, classic filled Material style (`ic_home`, `ic_folder`, `ic_phone`, `ic_sync`, `ic_back`, `ic_box`, `ic_check_circle`, `ic_download`, `ic_error`, `ic_history`, `ic_info`, `ic_play`, `ic_search`, `ic_tune`, `ic_upload`) + `app_icon.png`. None is Material Symbols rounded. |
| Edge-to-edge | None. Zero hits for `WindowCompat` / `WindowInsets` / `statusBarColor` in app sources. Status bar is the default theme surface — confirms complaint B. |
| Bottom nav labels | `BottomNavigationView` with default `labelVisibilityMode` (AUTO = unselected items show icon only when 4 items) — confirms complaint I. |
| Git | **No git repo** (`fatal: not a git repository`). Phase 2 backup must be a source ZIP, not a commit. |

## 1. Problem map — brief §2 (A–L) → concrete files

| # | Problem | Root cause (file) |
|---|---|---|
| A | Buttons are edge-hugging pale-purple strips, left-aligned text, no padding, short, inconsistent corners; pale grey-white text on pale purple (contrast); 「下一步」 half-width, misaligned | `styles.xml`: CTA is a 56dp **pill** (`cta_corner` 28dp), Filled/Tonal/Outlined/Text all `cornerRadius` 20dp; `UiKit.filledButton/ctaButton` use `MATCH_PARENT` but many call sites use `tonalButton/outlinedButton` with `WRAP_CONTENT` and ad-hoc `topMargin = 24`; light-theme `colorOnPrimary` is white on primary #6D28D9 — fine there, but every `MaterialButton` with a tonal/secondary background gets `colorOnSecondary`/`colorOnSurface` mismatches, and the pale strip is `Widget.Toolkit.Button.Tonal` (violet_container #E9D5FF bg + violet text at small sizes). The "pale strip" look is the Tonal style used as a full-width action. Fix at the shared-component level (§5), not per screen. |
| B | Fixed logo bar (surface colour ≠ page bg, square, non-scrolling, colour-difference border); solid purple status bar; help capsule row clipped/vertical-stretched/truncated | `activity_main.xml`: `MaterialToolbar` with `app:logo` + `app:subtitle`, `android:background="?attr/colorSurface"` while the page scrolls under it; no edge-to-edge; help row is 4 `WRAP_CONTENT` tonal buttons in a centred row — on a 360dp screen their total width overflows, so the row clips left/right and the last button wraps vertically. |
| C | Purple + brown/coffee + yellow mixed; 「提取成ZIP」 deep-purple card vs 「打包成APK」 brown card, same size, no hierarchy; brown looks dirty on dark purple | `colors.xml`: `gold_secondary` #B97E0B / `gold_container` #FFF3D6 / `gold_on_container` #4A2F00; `styles.xml`: `Widget.Toolkit.Card.TintedGold`; `activity_main.xml`: `cardPackage` uses `TintedGold`, `cardExtract` uses `TintedViolet`. Both removed in the redo (§6 home). |
| D | Home hierarchy: hero title orphans "App"; storage line `bundle 0个·0B \| 输出 0个·0B` prominent but meaningless; two big service cards duplicate the input card's 「提取成ZIP」「提取并打包」; floating input label truncated with "…"; permission state as a full-width red/green long button that stays after granting | `activity_main.xml` + `strings.xml` (`hero_title` = "把灵光闪应用变成手机 App", `hint_link` long); `MainActivity.refreshStorageStats()` (~line 725, `tvStorage`); `chipAllFiles` always visible (v1.12.0); hero card contains `btnPaste` + `btnExtract` + `btnExtractPackage` + `btnBatchPaste` while `cardExtract`/`cardPackage` sit above it. |
| E | Permission dialog is the system default grey dialog, wall of text, 「稍后/去授予」 as pale-purple text with no hierarchy | `MainActivity.maybePromptAllFilesAccess()` (~line 676, `AlertDialog` with `setTitle("先授予“全部文件访问权限”")` — hardcoded string) + `AllFilesGate.kt`. Rebuild as an M3 dialog per brief §4 home item 8. |
| F | Pro settings: weak selected/unselected distinction on choice capsules; 「预设：自定义」 giant brown capsule; 「输出文件夹」「自定义图标」 outlined button + trailing grey text looks misaligned; 「全部文件访问：已授予」 text + grey disabled button redundant; Switch off-state slider dark grey on dark track, invisible; switch labels up to 3 lines; 「工具」 three brown capsules uneven widths; 「批量队列」 card shows only "全部暂停/全部继续" text even when empty | `activity_main.xml` pro card: `ChipGroup` + `Widget.Toolkit.Chip.Choice` (Filter chip, 18dp radius); `btnPreset` is `Button.Tonal` (brown/gold tonal in light theme); the three output rows are outlined-button + `TextView` pairs; `SwitchMaterial` with default M3 colours on the dark surface; `btnLibrary/btnProfile` tonal + `btnDriveSync` tonal; `cardQueue` always in layout (visibility toggled by code — check `refreshQueueCard()` ~line 1576: card is `gone` when empty in Pro, but the brief's complaint is the empty text-only state; verify at implementation). |
| G | Sync page: no title bar; one ungrouped wall of text + long buttons; 32dp padding vs 16dp elsewhere; no top safe spacing; placeholder `xxx.apps.googleusercontent.com` oversized; 「退出登录」 nearly invisible grey; steps 1/2/3/4 are plain text, not a flow | `DriveSyncActivity.kt`: `setPadding(32, 32, 32, 32)` (line 99), local `text()`/`button()` helpers building raw `TextView`/`MaterialButton` (lines 123–125, 445–452), `title = "云同步（Google Drive）"` (line 96, no toolbar). |
| H | Library + Installed tabs both titled "素材库"; 「Bundle已安装」 meaningless purple block; empty state has icon + 2 lines, no guiding button; the five long buttons (import ZIP / import folder / backup / restore / sync) repeat on both pages and drown content | `LibraryActivity.kt`: `col.addView(UiKit.title(this, "素材库"))` (line ~266) — hardcoded, never changes per tab; `toggleTabs` (MaterialButtonToggleGroup, "Bundle"/"已安装"); `actionButton()` full-width tonal buttons (lines 248–267) added unconditionally; `tvStats`/`updateBadgeText()` (~line 447) renders the installed-count badge — the purple block the user means (confirm exact text at implementation; replace with the standard filter chip 「仅显示已安装」 per brief §4). |
| I | Bottom nav: unselected items icon-only, user can't tell folder/phone/sync apart; selected item's brown capsule blends with other brown elements | `res/menu/bottom_nav.xml` + `UiKit.bottomNav()`; default label visibility; selected indicator uses `colorSecondaryContainer` (gold) via M3 defaults. |
| J | Tutorial: content cramped in top half, bottom half empty; big circled numbers "①" with no illustration; dots-to-button spacing odd; 「下一步」 not at the bottom; extra 「常见问题」 long button; "CONTENT- 编号" jargon unfriendly to beginners | `TutorialActivity.kt`: `PAGES` with glyphs "①"–"④" (72sp `TextView`), dots as a "●○○○" text string, `prevButton`/`nextButton` in a mid-screen row, `faqButton` full-width below; content in a `UiKit.column` (top-aligned). No `ViewPager2`/swipe — pages change by button only. |
| K | FAQ is one wall of text, weak Q/A hierarchy, no folding, can't find anything | `FaqActivity.kt`: 7 Q/A pairs rendered as `heading` + `body` in a scroll column. |
| L | Compat page: 「系统 WebView 未找到」 red error on Android 13 (false positive — see §4); 4 identical big cards; a BAD item has no fix action; bottom 「返回」 long button redundant | `CompatibilityActivity.kt` (cards + summary + `UiKit.button("返回")`) + `DeviceCompat.evaluate()` (§4). |

## 2. Design-system mapping (brief §3 → theme attributes)

Decision: **single dark theme.** The brief gives exactly one palette (all dark
values) and says "现代、干净、深色"; the current `DayNight` split is what
produced the light/dark contrast bugs (v1.9.0). Phase 2 changes the theme
parent to a dark-only M3 theme (`Theme.Material3.NoActionBar`, Dynamic Color
off — no `DynamicColors.applyToActivities`, none exists today) and deletes
`res/values-night/` overrides, moving all colours into one `colors.xml`.
Light mode goes away deliberately; record it in README.

### Colours → attributes (all in `res/values/colors.xml`, referenced only via `?attr/`)

| Role | Hex | Theme attribute |
|---|---|---|
| Page background | #0F0B1E | `android:windowBackground`, `colorSurface` base |
| Card background | #1A1530 | `colorSurface` (cards), `colorSurfaceVariant` where M3 expects a variant |
| Nested layer / input background | #241C3D | `colorSurfaceContainerHigh` (M3 1.12 has container roles) or a custom `colorInputBackground` attr — decide at implementation; prefer the M3 container roles so `TextInputLayout`/`SwitchMaterial` pick them up |
| Divider / stroke | #3A3059 | `colorOutline`, `colorOutlineVariant` |
| Primary | #A78BFA | `colorPrimary` |
| onPrimary (dark text) | #1E0F4A | `colorOnPrimary` |
| Primary container | #3B2A78 | `colorPrimaryContainer` |
| Text on primary container | #E9E1FF | `colorOnPrimaryContainer` |
| Body text | #EDE7FF | `colorOnSurface` |
| Secondary text | #B8AED6 | `colorOnSurfaceVariant` |
| Disabled text | #6F6690 | `colorOnSurface` at 38% alpha via a disabled `ColorStateList` (see note below) |
| Success text / bg | #4ADE80 / #12301F | `status_success` / `status_success_bg` (keep the existing `status_*` names) |
| Error text / bg | #F87171 / #3A1414 | `status_error` / `status_error_bg` |
| Warning text / bg | #FBBF24 / #3A2C0A | `status_warning` / `status_warning_bg` |
| Info (keep existing) | — | `status_info` / `status_info_bg` re-mapped to a violet/blue that fits the palette (current light/dark blues do not fit; pick at implementation, must pass 4.5:1 on its bg) |
| Brown / gold | — | **Deleted.** `gold_secondary`, `gold_bright`, `gold_container`, `gold_on_container`, `colorSecondary*`, `colorTertiary`, `Widget.Toolkit.Card.TintedGold` all go. `colorSecondary` must not resolve to a brown anywhere. |

Contrast — computed (WCAG) from the brief's own hex values, Phase 1:

| Pair | Ratio | Verdict |
|---|---|---|
| Body #EDE7FF on bg #0F0B1E | 16.08:1 | pass (≥7) |
| Body on card #1A1530 | 14.64:1 | pass |
| Body on input #241C3D | 13.36:1 | pass |
| Secondary #B8AED6 on bg | 9.26:1 | pass (≥4.5) |
| Secondary on card | 8.43:1 | pass |
| onPrimary #1E0F4A on primary #A78BFA | 6.31:1 | pass (≥4.5) |
| Primary #A78BFA on bg (secondary-button text) | 7.10:1 | pass |
| Primary #A78BFA on card | 6.46:1 | pass |
| Container text #E9E1FF on #3B2A78 | 9.33:1 | pass |
| Success #4ADE80 on #12301F | 8.21:1 | pass |
| Error #F87171 on #3A1414 | 5.88:1 | pass |
| Warning #FBBF24 on #3A2C0A | 8.14:1 | pass |
| Disabled #6F6690 on bg / on card | 3.66:1 / 3.33:1 | **below 4.5:1 — documented exception:** WCAG exempts inactive/disabled text; the brief explicitly specifies this disabled pair, so keep it and put the "why disabled" helper text in full-contrast secondary colour (§5 button spec item 4). Do not silently change the specified hex. |

### Spacing (4dp grid) — `res/values/dimens.xml`, replace the 8dp grid

Page margin 16dp; card gap 12dp; card padding 16–20dp; in-card element gap
12dp; section-title top 24dp / bottom 8dp. Radii: card 20dp, button 14dp,
input 14dp, bottom sheet top 28dp. (Current `dimens.xml`: 8dp grid,
`card_corner` 20dp already, `cta_corner` 28dp, `cta_height` 56dp —
all change: primary button height 52dp, corner 14dp.)

### Type scale — `res/values/styles.xml`

Page title 22sp semibold; card title 18sp semibold; body 15sp / line-height
22sp; helper 13sp / 18sp in secondary colour; button text 15sp medium.
(All `TextAppearance.Toolkit.*` rewritten; current scale is 28/22/17/15/14/12 —
too many sizes, display 28sp unused by any page title.)
All text must survive 1.3× system font scale without clipping — use
`wrap_content` heights everywhere, no fixed-height text containers, and
verify with the font-scale emulator run (§8).

### Buttons — new shared components in `UiKit.kt` (replace the old ones)

Per brief §3, exactly three kinds, full-width by default (two side by side =
half each, 12dp gap), centred text, ≥48dp height, ripple, in-progress
spinner + no double-tap:

| Component | Spec |
|---|---|
| `PrimaryButton` | Primary bg #A78BFA, onPrimary #1E0F4A text, 52dp, 14dp radius, 20dp horizontal padding, 15sp medium, optional 20dp leading icon (8dp gap). Max one per page/card. |
| `SecondaryButton` | Outlined: 1dp stroke #3A3059, primary-coloured text, 48dp, 14dp radius, centred. |
| `TextAction` | Text only, primary-coloured text, 48dp min touch target. |
| Disabled | Bg #241C3D, text #6F6690, plus a helper line next to/under it explaining why it can't be tapped. |
| `smallButton` (existing) | Delete — list-row actions become `TextAction` or icon buttons; no more wrap-content tonal buttons. |

Old `UiKit` names (`button/filledButton/ctaButton/tonalButton/outlinedButton/
textButton`) are deleted and every call site is migrated — do not keep
aliases that preserve the old look.

### Shared components to build in `UiKit.kt` (new, per brief §3)

- `ScreenScaffold` — unified top bar (28dp logo or back arrow + title, stays
  on scroll, same colour as the page, hairline divider appears on scroll) +
  immersive status/nav bars (transparent, light icons) + 16dp page margin +
  content that avoids system bars (`WindowInsets`). Replaces `simpleScreen()`
  and the per-activity toolbars.
- `SectionCard` — titled grouping card (20dp radius, 16–20dp padding).
- `ListRow` — title + subtitle left, value/arrow/switch right, ≥56dp.
- `SettingSwitchRow` — title max 2 lines, explanation in the subtitle;
  standard M3 `SwitchMaterial` with the brief's switch colours (on: primary
  track + dark thumb; off: #2E2550 track + #8F85B3 thumb + stroke).
- `StatusBanner` — success/warning/error, left icon + text + optional action.
- `EmptyState` — 96dp circular light-purple icon background + title + one-line
  explanation + one primary action.
- `SegmentedChoice` — mutually exclusive options (portrait/landscape, 4/8/16):
  selected = primary-container bg + check, unselected = transparent.
  Replaces `ChipGroup` + `Widget.Toolkit.Chip.Choice` everywhere (target,
  orientation, concurrency, library tabs).
- `PrimaryButton` / `SecondaryButton` / `TextAction` (above).

## 3. WebView detection bug (§2 L) — root cause and fix plan

**Root cause (confirmed by reading the code, Phase 1).**
`CompatibilityActivity.collect()` (lines ~80–97) does
`packageManager.getPackageInfo("com.google.android.webview", 0)` inside
`runCatching { … }.getOrNull()`. On Android 11+ (API 30+) package-visibility
rules apply: an app can only see packages it declares in a `<queries>`
element (or that match an intent filter it queries). The manifest has **no
`<queries>` element at all** (`grep -c queries` = 0). So on Android 13,
`getPackageInfo` throws `NameNotFoundException` for the WebView package,
`getOrNull()` yields `null`, and `DeviceCompat.evaluate(webViewVersion =
null)` reports BAD "系统 WebView 未找到" — even though WebView is present.
The detection code is wrong, not the phone.

**Fix (Phase 2, the one allowed functional change).**
1. Primary detection: `WebView.getCurrentWebViewPackage()` (API 26+; the
   service app's minSdk is 26). It returns the actual WebView provider
   `PackageInfo` directly and is **not** subject to package visibility.
   It also fixes a second latent error: the provider is not always
   `com.google.android.webview` (Chrome-based WebView and Trichrome
   `com.google.android.trichrome` are common providers) — the old code
   only ever looked for one package name.
2. Fallback: keep `getPackageInfo("com.google.android.webview", 0)` as a
   fallback for the (rare) case `getCurrentWebViewPackage()` returns null,
   and add a `<queries>` declaration to the manifest for the WebView
   package so the fallback works on API 30+.
3. `DeviceCompat.evaluate()` itself is unchanged (pure logic, already
   correct: null → BAD, <90 → WARN, ≥90 → OK). Only the *collection* in
   `CompatibilityActivity.collect()` changes, plus a `WebView` version
   helper that is unit-testable (provider package name + versionName →
   the same `webViewVersion: String?` input).
4. Tests: extend `DeviceCompatTest` with the collection logic (mock
   provider present/absent/old version); add a test that the manifest
   contains the `<queries>` entry (extend `LayoutConsistencyTest`, which
   already parses app XML resources).

**Sibling bug in the same family (fix in the same change).**
`LibraryActivity` calls `packageManager.getInstalledPackages(0)` (lines
418, 461) and `getPackageInfo(pkg, …)` for arbitrary packages (lines 711,
738, 1254, 1654). On API 30+ without `<queries>` these return only the
app's own package — the 已安装 tab can silently show nothing installed on
Android 11+. Fix: add a `<queries>` intent filter for `MAIN` +
`LAUNCHER` (makes installed launcher apps visible to `getInstalledPackages`)
and verify the installed-tab query in the same test pass. Do not add
`QUERY_ALL_PACKAGES` (Play-policy-sensitive; the app is sideloaded but
there is no need for it).

## 4. Per-page plan (brief §4)

General rules for every page: immersive status/nav bars; unified top bar
(28dp logo or back arrow + title); 16dp margins everywhere; 200ms
fade/slide page transitions (note: today every navigation is a plain
`startActivity` — add a shared `UiKit.openActivity()` transition helper
and use it for all page opens, or set `overridePendingTransition` in a
base activity; decide at implementation, keep it one helper); bottom nav
4 items always labelled (`app:labelVisibilityMode="labeled"`, selected
indicator = primary container, never brown); all strings from resources;
all icons Material Symbols rounded 24dp with `contentDescription`.

### Home (`MainActivity` + `activity_main.xml`) — biggest page
- Delete the toolbar logo bar (`app:logo` + subtitle) and the help capsule
  row. Top bar: 28dp logo + "灵光打包"; right side three icon buttons
  (tutorial `?`, FAQ, compatibility check) with contentDescriptions.
- Mode switch becomes full-width `SegmentedChoice` （简便/专业）.
- Delete `cardExtract` + `cardPackage` (the two big tinted cards).
- "开始" card: title "粘贴灵光分享链接" (one line, no orphan — shorten the
  `hero_title` string); 13sp helper line; input `TextInputLayout` label
  "灵光分享链接", hint "粘贴整段分享文字、作者主页链接或 CONTENT-编号均可",
  with an inline "粘贴" icon button at the end (reads clipboard — reuse
  `onPasteClicked()`); below: `PrimaryButton` 「提取并打包 APK」 (full
  width), `SecondaryButton` 「只提取为 ZIP 源码」 (full width),
  `TextAction` 「批量粘贴多个链接」. One main action only.
- Permission: show the warning `StatusBanner` above the input card ONLY
  when all-files access is not granted (text + "去授予" button); when
  granted, show nothing on home — status moves to a `ListRow` in the
  Pro "输出" section (and keep the `AllFilesGate` pre-extraction gate
  behaviour unchanged).
- Delete the storage line (`tvStorage` / `refreshStorageStats()`) from
  home; storage stats move to the Library page top card (§4 library).
- Queue card: hidden when the queue is empty (`refreshQueueCard()` already
  toggles visibility — keep the logic, restyle the card: progress bar,
  per-item status, per-item retry, top-right 全部暂停/全部继续 as
  `TextAction`s). Verify at implementation that the empty state truly
  hides the card (the brief says it shows "全部暂停/全部继续" text when
  empty — check whether that is the `tvQueueEmpty` path).
- Pro mode: split the single `cardPro` into `SectionCard`s per brief §4
  home item 7: "打包参数" (orientation `SegmentedChoice`; targetSdk
  `ListRow` opening the existing picker dialog; preset `ListRow` showing
  current preset name + picker dialog, plus `TextAction` "保存为预设"),
  "下载" (concurrency `SegmentedChoice` 4/8/16), "输出" (custom icon
  `ListRow` with thumbnail / "未选，使用封面图"; output folder `ListRow`
  with path, default "应用私有目录"; all-files status `ListRow`),
  "工具" (素材库 / 作者主页 / 云同步 as `ListRow`s with arrow — delete
  `btnLibrary`/`btnProfile`/`btnDriveSync` tonal buttons), "关注作者自动
  检查" (master `SettingSwitchRow`; expands only when on: interval
  `ListRow` "每天 02:00",仅Wi-Fi / 仅Wi-Fi且充电 / 失败重试 as
  `SettingSwitchRow`s with one-line subtitles; 「立即运行」「查看运行记录」
  as two side-by-side `SecondaryButton`s; "失败提醒：连续失败3次提醒" as
  `ListRow`; "有可更新的已安装应用时推送提醒" as `SettingSwitchRow`).
  **All existing controls keep their ids and handlers** — only the
  containers/widgets change (RadioGroup `rgTarget`/`rgOrientation`/
  `rgConcurrency` chips → `SegmentedChoice` bound to the same
  `AppSettings` values; switches keep their ids). The scheduled-batch
  section (Pro) follows the same treatment: time `ListRow`, switches as
  `SettingSwitchRow`s, run-now/logs as `SecondaryButton`s.
- Result card (after extraction) + history `RecyclerView` + `tvLog`:
  restyle with the shared components (result card keeps its ids:
  `ivCover`, `etPackage`, `etVersion`, `btnPackage`, `btnPreview`,
  `btnShareZip`, `btnInstall`, `btnShareApk`, `tvVerify`; the button
  row becomes Primary (打包） + Secondary/TextAction for the rest).
  The monospace `tvLog` stays (it is a debug log, not user-facing UI —
  keep, do not restyle beyond the type colour).
- Permission dialog (E): rebuild `maybePromptAllFilesAccess()` as an M3
  dialog — title "需要文件访问权限", two-sentence body (purpose +
  consequence of declining), footer right-aligned: `TextAction` 「稍后」
  left, `PrimaryButton` 「去授予」 right. The grant flow itself
  (`AllFilesGate` / `AllFilesAccess`) is untouched.

### Tutorial (`TutorialActivity`) — rewrite
- Replace the "①"–"④" 72sp glyph `TextView`s with a 120dp circular
  light-purple container holding the step's large icon (paste / extract /
  package / install — new rounded icons). Content vertically centred
  (upper-middle), step title 22sp, explanation 15sp centred, max 4 lines,
  plain language; "CONTENT-编号" terms removed or moved into parentheses.
- Real swipe: `ViewPager2` with the 4 pages (today there is no swipe —
  buttons only). Bottom fixed zone: centred dot indicator, left
  `TextAction` 「跳过」, right `PrimaryButton` 「下一步」 (last step:
  「开始使用」). Delete the full-width 「常见问题」 button; replace with
  a tiny centred text link "遇到问题？看常见问题" at the very bottom.
- `PAGES` data moves to string resources (titles + captions).

### FAQ (`FaqActivity`) — rewrite as accordion
- Each of the 7 Q/A pairs becomes a card: question 16sp semibold + right
  chevron; tap expands the answer (14sp, secondary colour, 22sp line
  height, long answers split into short paragraphs/bullets). Default all
  collapsed, first expanded. Bottom line: "还没解决？先看任务日志里的具体错误".
- The Q/A text moves to string resources (currently hardcoded in code).

### Compatibility (`CompatibilityActivity`) — rewrite + §3 fix
- Top `StatusBanner`: all OK = green "你的手机完全兼容"; any problem =
  red "有 N 项需要处理".
- Each check becomes a `ListRow`: left status icon (green check / red
  exclamation), title + current value, subtitle advice; BAD items get an
  in-row action button (e.g. "去启用 WebView" → system settings / Play
  Store page for the WebView provider — the intent target is the *actual*
  provider package from `getCurrentWebViewPackage()`, not the hardcoded
  `com.google.android.webview`).
- Delete the bottom 「返回」 button (top bar already has back).
- Keep `collect()`'s inputs and `DeviceCompat.evaluate()`; only the
  WebView collection changes (§3) and the rendering.

### Library (`LibraryActivity`, bundles tab) — restructure
- Top bar title "素材库". Top stats card: three side-by-side numbers —
  "已提取 bundle X 个 / 输出 Y 个 / 共占用 Z" (data from the existing
  `tvStats` computation, moved here from home).
- Search box always visible, 14dp radius (keep `etSearch` + `tilSearch`
  ids and the live-filter behaviour).
- Two groups: "已提取的 bundle" / "输出文件（APK/ZIP）" — keep the
  existing `listBundles`/`listOutputs` containers and row rendering
  (`HistoryAdapter`/`QueueAdapter` rows restyled as cards: name, size,
  time, right "⋯" menu with 打包/安装/分享/删除; delete asks twice).
- Empty state: `EmptyState` with primary action "去提取第一个应用"
  (opens MainActivity and focuses the input — reuse the existing
  navigation; focusing the input is the only new interaction, and it is
  a UI affordance, not a behaviour change).
- "更多" overflow menu (top-right): 导入本地ZIP包 / 导入本地文件夹 /
  备份全部 / 恢复备份 — the ONLY entry point for these in the whole app;
  delete the five full-width buttons from this page and from every other
  page (the Drive sync entry `btnDriveSync` moves into the overflow menu
  too, or stays as the bottom-nav 同步 tab — decide at implementation;
  the bottom-nav 同步 tab already opens the sync page, so the duplicate
  in-page button goes).
- Delete the "Bundle已安装" purple badge block; if a filter is needed it
  becomes a standard filter chip "仅显示已安装".
- Lists stay `RecyclerView`-based (history already is; `listBundles` /
  `listOutputs` are `LinearLayout`s rebuilt on refresh — convert to
  `RecyclerView` + `ListAdapter` per brief §5, or keep the LinearLayout
  if the lists are provably small; decide at implementation and record
  the reason — the brief explicitly requires LazyColumn/RecyclerView for
  list pages).

### Installed (`LibraryActivity`, installed tab) — fix title + restyle
- Top bar title becomes "已安装的应用" (fix the hardcoded "素材库").
- Rows: app icon, name, version, update-available primary-colour mini
  label (existing `installedRow()` logic unchanged).
- 「更新全部并安装」 moves to the top bar's right side, visible only
  when updatable items exist (existing `btnUpdateAll` logic, relocated).
- Empty state: `EmptyState` "还没有安装过打包出的应用" + primary button
  「去打包」 (opens home).
- The tab switch itself becomes `SegmentedChoice` （素材库 / 已安装）.

### Sync (`DriveSyncActivity`) — restructure into 4 step cards
- Top bar title "云同步与备份".
- Top status card: dot (grey = not connected / green = connected) +
  "未连接 / 已连接 xxx@gmail.com", last-sync time, backup folder name
  (all from the existing `refreshStatus()` data).
- Four `SectionCard`s, each with a circular number badge at top-left:
  1. 填写客户端ID — standard input (label "客户端 ID", 13sp grey
     placeholder) + `PrimaryButton` 「保存」 + `TextAction` 「怎么获取客户端ID？」
     (opens a bottom sheet with the illustrated steps — reuse
     `showSetupSteps()` content, moved out of the main page).
  2. 连接 Google 账号 — `PrimaryButton` 「连接」; disabled with a
     subtitle explaining why until a client ID is saved; after connecting
     it becomes a `SecondaryButton` 「退出登录」.
  3. 同步 — two `SettingSwitchRow`s （每完成任务后自动同步；同步删除(双向)，
     subtitle states the risk plainly); below, side-by-side
     「立即同步到 Drive」 (`Primary`) and 「从 Drive 恢复」 (`Secondary`).
  4. 本地备份（不经过Drive) — side-by-side 「备份」「恢复」
     (`SecondaryButton`s).
- All long explanatory text shrinks to 1–2 subtitle sentences; details go
  into a "了解更多" collapsible section. The 32dp padding goes to 16dp;
  the conflict-preview / sync-history / delete-confirm dialogs keep their
  logic and get the shared button treatment only.
- The sync-history, conflict-resolution and delete-confirmation flows keep
  their existing behaviour; only their buttons/dialog chrome change.

### Batch (`BatchActivity`) — restyle only
- Already has a checkbox `RecyclerView` (good structure). Apply the new
  components: `ScreenScaffold`, `PrimaryButton` for 批量提取， `TextAction`
  for 全选/全不选， `StatusBanner` for unparseable rows. No behaviour change.

### Deep screens (restyle with shared components, no behaviour change)
- `ProfileActivity` (author page): `ScreenScaffold` + `SectionCard` +
  shared buttons; per-app selection list stays `RecyclerView`.
- `PreviewActivity`: same treatment; the app-card style picker keeps its
  logic.
- `SelfCheckActivity`, `JobLogActivity`, `ScheduledBatchLogActivity`:
  `ScreenScaffold` + `StatusBanner` for results/errors + shared buttons.
  Their log/report rendering logic is untouched.
- `ToolkitWidget` (home-screen widget): **out of scope** — it is not a
  page; leave as-is and say so in the delivery notes.

### Bottom nav + transitions (global)
- `app:labelVisibilityMode="labeled"` on both `BottomNavigationView`
  instances (XML in `activity_main.xml`, programmatic in `UiKit.bottomNav()`);
  selected indicator = `colorPrimaryContainer`; icons are the new rounded set.
- One shared transition helper (200ms fade/slide) for every page open.

## 5. Cross-cutting work

- **Strings migration.** Move every hardcoded Chinese string in the 42
  `.kt` files into `res/values/strings.xml` (dialog titles, toasts,
  hints, button labels, FAQ/Tutorial content, sync-page copy). Target:
  `grep -rln '[一-鿿]' app/src/main/java` returns only files with a
  documented exemption (none expected after the migration, except
  `AppCard.kt` template data if any). Add the check to the enforcement
  test.
- **Icons.** Replace all 13 existing drawables with Material Symbols
  rounded equivalents and author the new ones needed (paste/content_paste,
  help, more_vert, close, chevron_right/expand_more, check, warning,
  delete, share, settings, refresh, visibility, install/download,
  folder_open, person, play/install, link, storage). All 24dp, one
  stroke weight, tinted via `?attr/colorOnSurface` / primary. This is
  the largest asset risk: the vectors must be hand-authored (no offline
  icon dependency exists in the toolchain cache) — verify each renders
  by including them in the layout test / screenshot pass.
- **Edge-to-edge.** `WindowCompat.setDecorFitsSystemWindows(window,
  false)` in a shared base activity (or `ScreenScaffold` setup),
  transparent status + navigation bars, light status-bar icons
  (`WindowInsetsControllerCompat.isAppearanceLightStatusBars = false`),
  content padded by system-bar insets. Every screen, including dialogs
  and bottom sheets (28dp top radius).
- **Switches.** M3 `SwitchMaterial` with a custom `thumbTint`/
  `trackTint` `ColorStateList` from the brief (on: primary track + dark
  thumb; off: #2E2550 track + #8F85B3 thumb + stroke) — one style in
  `styles.xml`, used by every `SettingSwitchRow`.
- **Font scale / small screens / landscape.** No fixed-height text
  containers; `wrap_content` everywhere; test at 1.3× font scale, 320dp
  width, and landscape (§8).
- **Loading / errors.** Skeleton or progress indicator while loading;
  errors as `StatusBanner` with a "重试" action (keep the existing
  retry logic, only the presentation changes).
- **No new dependencies, no new permissions** (no new network permission;
  the `<queries>` manifest additions are declarations, not permissions).
  No feature entry point removed — relocation map (for the delivery
  notes): import/backup/restore → Library overflow menu only; Drive sync
  entry → bottom nav; storage stats → Library top card; all-files status
  → Pro "输出" ListRow; tutorial/FAQ/compat entries → home top-bar icons.
- **Enforcement test (new, app tests).** Extend `LayoutConsistencyTest`
  (or add `UiRedesignEnforcementTest`): (1) scan `app/src/main/java` +
  `app/src/main/res/layout` for hardcoded colour literals (`#RRGGBB`,
  `Color.parseColor`, `0xFF…`) outside the allow-list (`AppCard.kt`
  model-driven colours, `colors.xml` itself); (2) scan UI sources for
  magic dp literals outside `dimens.xml` / `UiKit` constants; (3) scan
  `.kt` files for hardcoded Chinese outside string resources; (4) assert
  no `gold`/`brown`/`coffee` colour resource or style name remains;
  (5) assert the manifest contains the `<queries>` entries (§3). This
  test is what makes "zero after rewrite" stick.

## 6. Phase 2 work order

1. Back up the tree first: full source ZIP (same recipe as the release
   source ZIPs) under `work/ui-redo-backup-v1.13.0-<date>.zip` + SHA-256
   recorded in the plan file's appendix. No git repo exists, so the ZIP
   is the rollback.
2. Foundation: `colors.xml` (single dark palette, delete `values-night/`,
   delete all gold/brown), `themes.xml` (dark-only, Dynamic Color off),
   `dimens.xml` (4dp grid), `styles.xml` (type scale, button styles,
   switch style, card styles), `UiKit.kt` (new shared components,
   delete old button/card helpers), icon set (new rounded drawables),
   `ScreenScaffold` + edge-to-edge base.
3. Pages, in order: Home → Tutorial → FAQ → Compatibility (+ §3 fix) →
   Library → Installed → Sync → Batch → deep screens → bottom nav +
   transitions → permission dialog.
4. Strings migration runs alongside each page (move that page's strings
   as it is rewritten; do not leave a separate "strings pass" for the end).
5. Enforcement test written with the foundation, run green at every step.
6. Verification (§8).

## 7. Verification plan (Phase 2)

- `./build.sh :core:test :app:testDebugUnitTest assembleDebug
  assembleRelease` — BUILD SUCCESSFUL; all existing tests pass + the new
  enforcement/component tests.
- Emulator screenshot self-check: attempt `docs/emulator-runbook.md` +
  `~/workspace/tools/emu-test.sh`. A separate retry agent is still
  waiting for a quiet window — do not fight it for the emulator;
  coordinate through the parent if the emulator is busy. If the emulator
  will not boot, say so honestly and verify statically (JVM
  layout/theme tests + the acceptance-checklist items checkable without a
  device). Never fake screenshots; never claim a page was seen on a
  device when it was not.
- Work through the user's §6 acceptance checklist item by item, reporting
  each as PASS / FAIL / NOT-VERIFIED-ON-DEVICE with evidence:
  no edge-hugging left-aligned long buttons (enforcement test + layout
  inspection); no brown anywhere (resource grep = 0); uniform 16dp
  margins, nothing clipped/overflowing (layout tests + screenshots if
  available); home has no fixed logo bar, no broken capsule row, one
  primary action; permission banner hidden after granting; every page
  has a title bar, Installed title correct; bottom nav always labelled;
  switches distinguishable at a glance; tutorial swipeable with bottom
  buttons and no dead space; FAQ foldable; compat no longer misreports
  WebView and BAD items have fix actions; import/backup/restore have a
  single entry; 1.3× font and landscape do not break; zero hardcoded
  colours / magic dp (enforcement test).
- Deliverables: debug + release-unsigned APKs, source ZIP, README
  "Status — v1.14.0" + "Version verification — v1.14.0", and the
  plain-language summary for the user (no code).

## 8. Risks and open points (for implementation time)

- **Emulator availability.** The TCG emulator did not boot in 30 min on
  2026-11-30 (no KVM; VM busy). Screenshot self-check may be impossible;
  the honest fallback is static verification. Do not let the lack of
  screenshots block the wave — but do not claim them either.
- **Rounded icons.** ~20 new vector drawables must be hand-authored from
  Material Symbols rounded path data. If a path cannot be sourced
  reliably, fall back to the closest existing filled icon redrawn with
  rounded joins — record any such substitution in the delivery notes.
- **1.3× font / 320dp / landscape.** Cannot be fully proven without a
  device; the layout rules (wrap_content, no fixed heights, 16dp margins)
  are the mitigation, plus the font-scale Robolectric-free checks where
  feasible.
- **Home top-bar icons vs. the old help row.** The brief replaces the
  capsule row with three icon buttons (tutorial / FAQ / compat). The
  自检 entry (4th button today) is not in the brief's top bar — keep it
  reachable from the Pro "工具" section or the overflow; record the
  choice at implementation (do not drop the entry).
- **Dark-only theme.** Deliberately removes light mode. If the user later
  wants light mode back, it is a new decision, not a revert — the old
  palette is preserved in the Phase 2 backup ZIP.
- **v1.13.0 landing mid-wave.** Re-check `MainActivity`, `LibraryActivity`,
  `DeviceCompat`, `ShellBackPress`, `WebappBridgeScan` and the README
  before editing; v1.13.0's webapp-guard and back-press changes touch
  the same files.
