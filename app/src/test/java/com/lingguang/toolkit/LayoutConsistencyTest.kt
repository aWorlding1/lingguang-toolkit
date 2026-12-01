package com.lingguang.toolkit

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Layout-consistency smoke test (v1.8.0 UiKit 2.0, rewritten v1.14.0
 * for the Compose UI) — the redesigned UI cannot run on this VM (no
 * emulator), but a broken reference WOULD crash on a phone. This JVM
 * test parses the sources and XML resources and checks they line up,
 * without Robolectric or any new framework:
 *
 *  - v1.14.0: MainActivity renders the Compose home (no view
 *    binding at all); the Compose pages carry no hardcoded colors
 *    (the palette lives only in ui/Theme.kt); the demo app, the old
 *    main layout, the old bottom-nav menu and the old queue adapters
 *    are deleted; the manifest declares the package-visibility
 *    <queries> the WebView + Installed checks depend on; the WebView
 *    check uses WebView.getCurrentWebViewPackage();
 *  - kept from v1.8.0–v1.9.0 (the kept View screens — Profile,
 *    Batch, Preview, SelfCheck, JobLog, ScheduledBatchLog — still
 *    render on the old DayNight theme + UiKit 2.0 styles, so those
 *    resources must stay and keep passing the contrast audit);
 *  - the workflow-track tests (BatchActivity, AllFilesGate) are
 *    behaviour checks and are unchanged.
 *
 * It reads the source tree (several candidate roots, like
 * MultiTargetTest's template lookup), so it works from the :app
 * test working directory and from the project root.
 */
class LayoutConsistencyTest {

    private fun resRoot(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res"),
            File("../app/src/main/res"),
            File(System.getProperty("user.dir"), "src/main/res"),
            File(System.getProperty("user.dir"), "app/src/main/res"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("res dir not found (tried $candidates)")
    }

    private fun srcRoot(): File {
        val candidates = listOf(
            File("src/main/java"),
            File("app/src/main/java"),
            File("../app/src/main/java"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("app src dir not found (tried $candidates)")
    }

    private fun uiFile(name: String): File =
        File(srcRoot(), "com/lingguang/toolkit/ui/$name")

    private fun mainKt(): String =
        File(srcRoot(), "com/lingguang/toolkit/MainActivity.kt").readText()

    // ------------------------------------------------------- v1.14.0: Compose home

    @Test fun `main activity renders the compose home`() {
        val main = mainKt()
        assertTrue("MainActivity must use setContent", "setContent" in main)
        assertTrue("MainActivity must render LingguangTheme", "LingguangTheme" in main)
        assertTrue("MainActivity must render HomeScreen", "HomeScreen(" in main)
        assertTrue("MainActivity must render MainScaffold", "MainScaffold" in main)
        assertFalse("MainActivity must not use view binding any more", "binding." in main)
        assertFalse("MainActivity must not keep the TEMP DEMO", "DemoApp()" in main)
    }

    @Test fun `compose pages carry no hardcoded colors`() {
        // Iron rule 4: colours live only in the palette (Theme.kt).
        // Every other ui/ page must use MaterialTheme.colorScheme.*
        // or LgPalette.* — never Color(0xFF...).
        val pages = uiFile(".").listFiles { f -> f.name.endsWith(".kt") }.orEmpty()
        assertTrue("no Compose ui files found", pages.isNotEmpty())
        for (file in pages) {
            if (file.name == "Theme.kt") continue
            val text = file.readText()
            assertFalse(
                "${file.name} must not hardcode Color(0xFF...) (use the palette)",
                "Color(0xFF" in text,
            )
        }
        assertTrue(
            "Theme.kt must define the palette (LgPalette)",
            "object LgPalette" in uiFile("Theme.kt").readText(),
        )
    }

    @Test fun `demo app is deleted`() {
        assertFalse(
            "DemoApp.kt must be deleted after wiring (step 6)",
            uiFile("DemoApp.kt").isFile,
        )
    }

    @Test fun `old main layout is deleted`() {
        assertFalse(
            "activity_main.xml must be deleted after wiring (step 6)",
            File(resRoot(), "layout/activity_main.xml").isFile,
        )
    }

    @Test fun `old queue adapters are deleted`() {
        for (name in listOf("QueueAdapter.kt", "HistoryAdapter.kt")) {
            assertFalse(
                "$name must be deleted after wiring (step 6)",
                File(srcRoot(), "com/lingguang/toolkit/$name").isFile,
            )
        }
    }

    @Test fun `queue is wired through batchservice to taskui`() {
        val main = mainKt()
        assertTrue("MainActivity must read the queue", "BatchService.queue.all()" in main)
        assertTrue("MainActivity must map jobs to TaskUi", "toTaskUi()" in main)
        assertTrue("MainActivity must retry failed jobs", "BatchService.queue.retry(id)" in main)
    }

    @Test fun `home permission banner and batch entry exist in compose home`() {
        val home = uiFile("HomeScreen.kt").readText()
        assertTrue("HomeScreen must show the all-files banner", "缺少“全部文件访问”权限" in home)
        assertTrue("HomeScreen must keep the batch-paste entry", "批量粘贴多个链接" in home)
        assertTrue("HomeScreen must have the single main CTA", "提取并打包 APK" in home)
    }

    @Test fun `main activity wires the all-files gate and batch entry`() {
        val main = mainKt()
        assertTrue("MainActivity must prompt for all-files on resume", "maybePromptAllFilesAccess" in main)
        assertTrue("MainActivity must gate extract+package on the grant", "AllFilesGate.ensure" in main)
        assertTrue("MainActivity must surface permission failures with a settings button",
            "AllFilesGate.showPermissionFailure" in main)
        assertTrue("MainActivity must open BatchActivity", "BatchActivity::class.java" in main)
        assertTrue("MainActivity must not block on the compat warning dialog any more",
            "showCompatWarningInline" in main)
        assertTrue("MainActivity must not show the blocking compat dialog in enqueueBatch",
            "setTitle(\"兼容性提醒\")" !in main)
    }

    @Test fun `compose bottom nav has two tabs after Library and Installed removed`() {
        val components = uiFile("Components.kt").readText()
        for (tab in listOf("Home(\"首页\"", "Sync(\"同步\"")) {
            assertTrue("MainTab is missing $tab", tab in components)
        }
        for (tab in listOf("Library(\"素材库\"", "Installed(\"已安装\"")) {
            assertFalse("MainTab must not contain $tab (removed in v1.16.0)", tab in components)
        }
        assertFalse(
            "menu/bottom_nav.xml must be deleted after wiring (step 6)",
            File(resRoot(), "menu/bottom_nav.xml").isFile,
        )
    }

    // ------------------------------------------------------- v1.14.0: package visibility

    @Test fun `manifest declares package visibility queries`() {
        val manifest = File(resRoot().parentFile, "AndroidManifest.xml").readText()
        assertTrue("manifest must declare <queries>", "<queries>" in manifest)
        assertTrue("manifest must query com.google.android.webview by name",
            "com.google.android.webview" in manifest)
        assertTrue("manifest must query the MAIN/LAUNCHER intent",
            "android.intent.action.MAIN" in manifest && "android.intent.category.LAUNCHER" in manifest)
        assertTrue("manifest must register AutoCheckActivity", "AutoCheckActivity" in manifest)
        assertFalse("manifest must not declare the QUERY_ALL_PACKAGES permission",
            "android.permission.QUERY_ALL_PACKAGES" in manifest)
    }

    @Test fun `webview check uses getcurrentwebviewpackage`() {
        val compat = File(
            srcRoot(), "com/lingguang/toolkit/CompatibilityActivity.kt",
        ).readText()
        assertTrue("CompatibilityActivity must use WebView.getCurrentWebViewPackage()",
            "getCurrentWebViewPackage()" in compat)
        assertFalse("CompatibilityActivity must not look up com.google.android.webview by getPackageInfo",
            "getPackageInfo(\"com.google.android.webview\"" in compat)
    }

    // ------------------------------------------------------- kept: old theme still serves kept View screens

    @Test fun `old theme still exists for the kept view screens`() {
        // Profile / Batch / Preview / SelfCheck / JobLog /
        // ScheduledBatchLog still render Views on the DayNight
        // theme, so Theme.LingguangToolkit must stay until those
        // screens are rewritten too — do NOT delete it in step 6.
        val manifest = File(resRoot().parentFile, "AndroidManifest.xml").readText()
        assertTrue("manifest application theme must still exist",
            "Theme.LingguangToolkit" in manifest)
        assertTrue("themes.xml must still define Theme.LingguangToolkit",
            "Theme.LingguangToolkit" in File(resRoot(), "values/themes.xml").readText())
    }

    @Test fun `uikit 2 0 styles exist`() {
        val styles = File(resRoot(), "values/styles.xml").readText()
        for (name in listOf(
            "Widget.Toolkit.Card", "Widget.Toolkit.Card.TintedViolet",
            "Widget.Toolkit.Card.TintedGold", "Widget.Toolkit.Button.Cta",
            "Widget.Toolkit.Button.Filled", "Widget.Toolkit.Button.Tonal",
            "Widget.Toolkit.Button.Outlined", "Widget.Toolkit.Chip.Choice",
            "TextAppearance.Toolkit.Display", "TextAppearance.Toolkit.Headline",
            "TextAppearance.Toolkit.Title", "TextAppearance.Toolkit.Section",
            "TextAppearance.Toolkit.Body", "TextAppearance.Toolkit.Label",
            "ToolkitRounded12",
        )) {
            assertTrue("styles.xml is missing $name", "name=\"$name\"" in styles)
        }
    }

    @Test fun `status colors exist in light and dark`() {
        for (path in listOf("values/colors.xml", "values-night/colors.xml")) {
            val colors = File(resRoot(), path).readText()
            for (name in listOf(
                "status_success", "status_success_bg", "status_warning",
                "status_warning_bg", "status_error", "status_error_bg",
                "status_info", "status_info_bg",
            )) {
                assertTrue("$path is missing $name", "name=\"$name\"" in colors)
            }
        }
    }

    // ------------------------------------------------------- v1.9.0: dark-mode contrast audit

    /**
     * Dark-mode contrast audit (v1.9.0) — every text/background
     * color pair the app actually renders, in both themes, must
     * meet WCAG AA for normal text (≥ 4.5:1). The ratios are
     * computed here from the real colors.xml / themes.xml files
     * (so a future palette change that breaks contrast fails the
     * build), not copied from a table:
     *
     * - body/label text: M3's own onSurface / onSurfaceVariant
     *   (#1C1B1F / #49454F light, #E6E1E5 / #CAC4D0 dark — the
     *   Theme.Material3.DayNight defaults, documented here because
     *   they live in the library, not in our XML) on app_surface /
     *   app_background;
     * - filled buttons: colorOnPrimary on colorPrimary — the pair
     *   that FAILED before this wave (white on #A78BFA was 2.72:1
     *   in dark mode; values-night/themes.xml now overrides
     *   colorOnPrimary to #2E1065, 5.60:1);
     * - tinted cards: onPrimaryContainer / onSecondaryContainer on
     *   their containers;
     * - status chips: each status color on its chip background AND
     *   on the plain surface (chips sit on cards; the verdict text
     *   in SelfCheckActivity sits on the surface).
     *
     * Pairs that are NOT rendered as text are NOT asserted here
     * (gold_bright #F2A007 on white is 2.14:1 and gold_secondary
     * #B97E0B on white is 3.47:1 — but neither is ever used as a
     * text color; see README for the full table).
     */
    private fun parseColors(path: String): Map<String, String> {
        val text = File(resRoot(), path).readText()
        return Regex("""<color name="([A-Za-z0-9_]+)">(#[0-9A-Fa-f]{6})</color>""")
            .findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun luminance(hex: String): Double {
        val r = hex.substring(1, 3).toInt(16) / 255.0
        val g = hex.substring(3, 5).toInt(16) / 255.0
        val b = hex.substring(5, 7).toInt(16) / 255.0
        fun lin(c: Double) = if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
    }

    private fun contrast(fg: String, bg: String): Double {
        val (hi, lo) = maxOf(luminance(fg), luminance(bg)) to minOf(luminance(fg), luminance(bg))
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test fun `dark mode contrast audit all rendered text pairs meet AA`() {
        val light = parseColors("values/colors.xml")
        val dark = parseColors("values-night/colors.xml")
        val nightThemes = File(resRoot(), "values-night/themes.xml").readText()
        // The night theme MUST override colorOnPrimary (the v1.9.0
        // fix): white-on-#A78BFA was 2.72:1.
        assertTrue(
            "values-night/themes.xml must override colorOnPrimary (dark filled-button text)",
            "colorOnPrimary" in nightThemes,
        )
        val nightOnPrimary = Regex("""<item name="colorOnPrimary">(#[0-9A-Fa-f]{6})</item>""")
            .find(nightThemes)?.groupValues?.get(1)
            ?: throw AssertionError("night themes.xml has no colorOnPrimary hex")
        val nightOnSecondary = Regex("""<item name="colorOnSecondary">(#[0-9A-Fa-f]{6})</item>""")
            .find(nightThemes)?.groupValues?.get(1)
            ?: throw AssertionError("night themes.xml has no colorOnSecondary hex")
        // M3 DayNight defaults (library values, not our XML).
        val lightOnSurface = "#1C1B1F"
        val lightOnSurfaceVariant = "#49454F"
        val darkOnSurface = "#E6E1E5"
        val darkOnSurfaceVariant = "#CAC4D0"
        val lightOnPrimary = "#FFFFFF" // values/themes.xml sets @android:color/white
        val pairs = listOf(
            // label, fg, bg, theme
            Triple("light body on surface", lightOnSurface, light["app_surface"]!!),
            Triple("light label on surface", lightOnSurfaceVariant, light["app_surface"]!!),
            Triple("light body on background", lightOnSurface, light["app_background"]!!),
            Triple("light filled button", lightOnPrimary, light["violet_primary"]!!),
            Triple("light violet container title", light["violet_on_container"]!!, light["violet_container"]!!),
            Triple("light gold container title", light["gold_on_container"]!!, light["gold_container"]!!),
            Triple("dark body on surface", darkOnSurface, dark["app_surface"]!!),
            Triple("dark label on surface", darkOnSurfaceVariant, dark["app_surface"]!!),
            Triple("dark body on background", darkOnSurface, dark["app_background"]!!),
            Triple("dark filled button", nightOnPrimary, dark["violet_primary"]!!),
            Triple("dark secondary text", nightOnSecondary, dark["gold_secondary"]!!),
            Triple("dark violet container title", dark["violet_on_container"]!!, dark["violet_container"]!!),
            Triple("dark gold container title", dark["gold_on_container"]!!, dark["gold_container"]!!),
        )
        for ((label, fg, bg) in pairs) {
            val ratio = contrast(fg, bg)
            assertTrue("$label: $fg on $bg is %.2f:1, below WCAG AA 4.5".format(ratio), ratio >= 4.5)
        }
        for ((theme, colors) in listOf("light" to light, "dark" to dark)) {
            for (kind in listOf("success", "warning", "error", "info")) {
                val fg = colors["status_$kind"]!!
                val chipRatio = contrast(fg, colors["status_${kind}_bg"]!!)
                assertTrue(
                    "$theme status_$kind chip: $fg on ${colors["status_${kind}_bg"]} is %.2f:1".format(chipRatio),
                    chipRatio >= 4.5,
                )
                val surfaceRatio = contrast(fg, colors["app_surface"]!!)
                assertTrue(
                    "$theme status_$kind on surface: $fg on ${colors["app_surface"]} is %.2f:1".format(surfaceRatio),
                    surfaceRatio >= 4.5,
                )
            }
        }
    }

    // ------------------------------------------------------- v1.9.0: 360dp clipping audit

    /**
     * 360dp small-width clipping audit (v1.9.0) — what CAN be
     * checked on the JVM (no emulator, no rendering):
     *
     * - no layout sets a fixed width wider than 360dp (the
     *   narrowest common phone width);
     * - every @dimen reference in a layout resolves in dimens.xml;
     * - the CTA is 56dp tall (touch target) and cards use the 20dp
     *   corner from the design system;
     * - (v1.14.0) the queue/history RecyclerViews are gone with the
     *   old home UI — the queue is now a Compose list, so the
     *   ListAdapter assertions are removed; only the layout-width
     *   and dimen checks remain, over whatever layouts are left.
     *
     * What this CANNOT check (recorded in README, needs a phone):
     * whether a wrap_content row's CONTENT actually fits in 328dp
     * (360 − 2×16 padding) — e.g. the four help buttons in one row,
     * or a long German-style label — and real touch-target sizes.
     */
    @Test fun `360dp audit no fixed width over 360dp and all dimens resolve`() {
        val dimens = File(resRoot(), "values/dimens.xml").readText()
        val dimenNames = Regex("""<dimen name="([A-Za-z0-9_]+)">""").findAll(dimens)
            .map { it.groupValues[1] }.toSet()
        val layoutDir = File(resRoot(), "layout")
        val layouts = layoutDir.listFiles { f -> f.name.endsWith(".xml") }.orEmpty()
        assertTrue("no layout files found", layouts.isNotEmpty())
        for (file in layouts) {
            val xml = file.readText()
            for (m in Regex("""android:layout_width="(\d+)dp"""").findAll(xml)) {
                val w = m.groupValues[1].toInt()
                assertTrue(
                    "${file.name}: fixed layout_width ${w}dp exceeds the 360dp narrowest phone",
                    w <= 360,
                )
            }
            val missing = Regex("""@dimen/([A-Za-z0-9_]+)""").findAll(xml)
                .map { it.groupValues[1] }.toSet() - dimenNames
            assertTrue("${file.name}: missing dimens: $missing", missing.isEmpty())
        }
        assertTrue("cta_height must be 56dp", "name=\"cta_height\">56dp<" in dimens)
        assertTrue("card_corner must be 20dp", "name=\"card_corner\">20dp<" in dimens)
    }

    // ------------------------------------------------------- v1.12.0: workflow track

    @Test fun `batch activity parses with BatchLinks and enqueues through BatchService`() {
        val batch = File(srcRoot(), "com/lingguang/toolkit/BatchActivity.kt").readText()
        assertTrue("BatchActivity must parse with BatchLinks", "BatchLinks.parse" in batch)
        assertTrue("BatchActivity must build rows with BatchSelection", "BatchSelection.rowsFor" in batch)
        assertTrue("BatchActivity must enqueue through BatchService", "BatchService.enqueue" in batch)
        assertTrue("BatchActivity must open ProfileActivity for profile rows",
            "ProfileActivity::class.java" in batch)
        assertTrue("BatchActivity must gate on the all-files grant", "AllFilesGate.ensure" in batch)
        assertTrue("BatchActivity must use the active preset", "PresetStore.active" in batch)
        assertTrue("BatchActivity must be registered in the manifest",
            "BatchActivity" in File(
                resRoot().parentFile, "AndroidManifest.xml",
            ).readText())
    }

    @Test fun `all files gate never lets a permission failure go silent`() {
        val gate = File(srcRoot(), "com/lingguang/toolkit/AllFilesGate.kt").readText()
        assertTrue("AllFilesGate must check the grant first", "needsGrant" in gate)
        assertTrue("AllFilesGate must prompt before starting work", "fun ensure" in gate)
        assertTrue("AllFilesGate must surface the named failure", "showPermissionFailure" in gate)
        val outputDirs = File(srcRoot(), "com/lingguang/toolkit/OutputDirs.kt").readText()
        assertTrue("OutputDirs must throw the typed permission failure",
            "AllFilesAccessException" in outputDirs)
    }
}
