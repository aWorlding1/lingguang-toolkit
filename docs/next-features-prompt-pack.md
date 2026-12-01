# 下一版功能提示词包（准备稿，不写代码）

用途：给执行 AI（或以后的我）用的功能提示词。标准是**完全不用思考、照搬就行**：每条写清改哪个文件、在哪几行定位、贴什么代码、跑什么命令、看到什么输出算过。执行者不做任何决定；凡是读代码定不下来的，写 [待用户定]，不猜。
只做到这一步：等用户说“写”时，才按某一条真正改代码；现在只改本文档，不动源码树。
共 42 条，全部写好：F1–F42 按编号排齐；另有「版本排期与决策清单」一节（42 条分到 v1.17.0–v1.22.0 + 待拍板的事约 79 处汇总 + 什么叫“够了”的三条标准）。v1.16.0 已被删页签版占用（2026-12-01 交付，见排期表首行），功能线从 v1.17.0 起。
落地前第 0 步：先把 `app/build.gradle.kts` 第 23–24 行改成 `versionCode = 17` / `versionName = "1.17.0"`，再做各节；核对命令前加 `EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0`。
测试总数对照：基线 330；单节 F7 334、F8 334、F9 336、F10 335、F11 335、F12 336；成对 F7+F8 338、F9+F10 341、F11+F12 341；六节同批 360。
版本口径：下一版干净版本号建议 **v1.17.0 / versionCode 18**，避开已被占用的 1.14.1、1.15.0 与 1.16.0（删页签版）。
基准：v1.14.0 源码（`lingguang-service-app-1.14.0-src.zip`，已在网盘 payload 夹）。本文档引用的类名/方法名/文件名全部已在 v1.14.0 树里核实过。
不碰范围：本次各条都不改 Library / Installed 页的进入逻辑与整体视觉。

---

## F1 作者自动检查恢复入口

**目标：** 把“作者自动检查”总开关与每位作者的间隔设置加回自动检查页（v1.14.0 把整页接到了定时批量，总开关丢了界面入口，值还在、已排程的检查还在跑）。

**改动 1——`app/src/main/java/com/lingguang/toolkit/ui/GuideScreens.kt`：给 `AutoCheckState` 加两个字段。**
定位锚点（原样存在）：
```kotlin
data class AutoCheckState(
    val enabled: Boolean = false,
    val timeText: String = "每天 02:00",
    val wifiOnly: Boolean = true,
    val notifyUpdates: Boolean = true,
)
```
改成：
```kotlin
data class AutoCheckState(
    val enabled: Boolean = false,
    val timeText: String = "每天 02:00",
    val wifiOnly: Boolean = true,
    val notifyUpdates: Boolean = true,
    val authorAutoCheckEnabled: Boolean = false,
    val authors: List<AuthorRow> = emptyList(),
)

data class AuthorRow(
    val token: String,
    val title: String,
    val subtitle: String,
)
```

**改动 2——同一文件：给 `AutoCheckActions` 加两个回调。**
定位锚点（原样存在）：
```kotlin
class AutoCheckActions(
    val onEnabled: (Boolean) -> Unit,
    val onPickTime: () -> Unit,
    val onWifiOnly: (Boolean) -> Unit,
    val onNotifyUpdates: (Boolean) -> Unit,
    val onRunNow: () -> Unit,
    val onShowLog: () -> Unit,
)
```
改成（只在末尾加两行，其余不动）：
```kotlin
class AutoCheckActions(
    val onEnabled: (Boolean) -> Unit,
    val onPickTime: () -> Unit,
    val onWifiOnly: (Boolean) -> Unit,
    val onNotifyUpdates: (Boolean) -> Unit,
    val onRunNow: () -> Unit,
    val onShowLog: () -> Unit,
    val onAuthorAutoCheck: (Boolean) -> Unit,
    val onAuthorInterval: (String) -> Unit,
)
```

**改动 3——同一文件：`AutoCheckScreen` 里在第一个 `SectionCard` 之后加第二个卡片。**
定位锚点：`AutoCheckScreen` 函数体内，第一个 `SectionCard { ... }` 闭合后、`Row(horizontalArrangement = ...)` 之前，插入以下整段（原样粘贴）：
```kotlin
SectionCard {
    SwitchRow(
        title = "作者自动检查",
        subtitle = "关注的作者有新应用就提醒",
        checked = s.authorAutoCheckEnabled, onChecked = a.onAuthorAutoCheck,
    )
    s.authors.forEach { row ->
        LgListRow(
            title = row.title, subtitle = row.subtitle,
            leadingIcon = Icons.Rounded.Person,
            trailing = { Chevron() }, onClick = { a.onAuthorInterval(row.token) },
        )
    }
}
```
注意：`Icons.Rounded.Person` 需确认已 import；若编译报未解析，按同一文件里 `Icons.Rounded.Schedule` 的 import 方式补一行 `import androidx.compose.material.icons.rounded.Person`。

**改动 4——`app/src/main/java/com/lingguang/toolkit/AutoCheckActivity.kt`：接线。**
定位锚点：`onCreate` 里 `val actions = AutoCheckActions(` 一行，在 `onShowLog = { ... },` 之后、右括号之前，插入以下两段（原样粘贴）：
```kotlin
onAuthorAutoCheck = { checked ->
    AppSettings.setAutoRecheckEnabled(this, checked)
    if (checked) {
        AuthorRecheck.scheduleAllEnabled(this)
        requestNotificationPermissionIfNeeded()
    } else {
        AuthorRecheck.cancelAll(this)
    }
    refreshState()
},
onAuthorInterval = { token ->
    showAuthorIntervalPicker(token)
},
```
定位锚点：`refreshState()` 函数体，把 `state = AutoCheckState(` 一段改成：
```kotlin
state = AutoCheckState(
    enabled = AppSettings.isScheduledBatchEnabled(this),
    timeText = "每天 ${ScheduledBatch.timeLabel(hour, minute)}",
    wifiOnly = AppSettings.isScheduledBatchRequireUnmetered(this),
    notifyUpdates = AppSettings.isUpdatePromptsEnabled(this),
    authorAutoCheckEnabled = AppSettings.isAutoRecheckEnabled(this),
    authors = FollowedAuthorsStore.load(this).map { author ->
        val last = if (author.lastCheckMillis == 0L) "还没检查过"
            else "上次 ${java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(author.lastCheckMillis))}"
        AuthorRow(
            token = author.token,
            title = author.nickName ?: author.token,
            subtitle = "${AuthorRecheck.intervalLabel(author.checkIntervalMinutes)} · $last",
        )
    },
)
```
定位锚点：`showScheduledBatchTimePicker()` 函数之后，插入以下新函数（原样粘贴，需 `import com.lingguang.toolkit.ui.AuthorRow` 与 `import androidx.appcompat.app.AlertDialog`）：
```kotlin
private fun showAuthorIntervalPicker(token: String) {
    val labels = AuthorRecheck.INTERVAL_CHOICES_MINUTES.map { AuthorRecheck.intervalLabel(it) }.toTypedArray()
    val current = FollowedAuthorsStore.load(this).firstOrNull { it.token == token }?.checkIntervalMinutes ?: 60
    val checked = AuthorRecheck.INTERVAL_CHOICES_MINUTES.indexOf(current).coerceAtLeast(0)
    AlertDialog.Builder(this)
        .setTitle("检查间隔")
        .setSingleChoiceItems(labels, checked) { dialog, which ->
            val minutes = AuthorRecheck.INTERVAL_CHOICES_MINUTES[which]
            FollowedAuthorsStore.updateInterval(this, token, minutes)
            if (AppSettings.isAutoRecheckEnabled(this)) {
                val author = FollowedAuthorsStore.load(this).firstOrNull { it.token == token }
                if (author != null) AuthorRecheck.schedule(this, author)
            }
            refreshState()
            dialog.dismiss()
        }
        .setNegativeButton("取消", null)
        .show()
}
```
复用的现成方法（不改）：`AuthorRecheck.scheduleAllEnabled`（内部先判 `isAutoRecheckEnabled`）、`AuthorRecheck.cancelAll`（按 tag `author-recheck` 全取消）、`AuthorRecheck.schedule`（`ExistingPeriodicWorkPolicy.UPDATE`，重排不叠加）、`FollowedAuthorsStore.updateInterval`（内部 `coerceIn(15, 1440)`）。

**构建与测试命令（依次跑，看到括号里的输出才算过）：**
1. `./build.sh`（预期：BUILD SUCCESSFUL，测试 330 通过 0 失败——v1.14.0 基线；新增测试后数字会变，以命令实际输出为准）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/jobs/AuthorRecheckIntervalTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.jobs
// 说明：只测纯逻辑，不碰 Android API。
// 1. INTERVAL_CHOICES_MINUTES 首项是 15（WorkManager 最小值），末项是 1440。
// 2. intervalLabel(15) 返回 "每 15 分钟"，intervalLabel(60) 返回 "每小时"。
// 3. updateInterval 的钳制逻辑等价于 minutes.coerceIn(15, 1440)：10→15，2000→1440。
// 用 JUnit 断言逐条写，方法名：intervalChoicesStartAt15、intervalLabels、intervalClamping。
```
跑 `./build.sh` 后在测试报告里确认这 3 个方法名出现且通过。

**验收清单：**
- [ ] 自动检查页出现“作者自动检查”开关与作者列表行。
- [ ] 开关关→开：`adb shell dumpsys jobscheduler | grep author-recheck` 在关时无输出、开时有输出（每位作者一条）。
- [ ] 改一位作者间隔为“每天”，`adb shell dumpsys jobscheduler` 里该作者任务周期变为 1440 分钟。
- [ ] 旋转屏幕后开关与列表不变。

**涉及文件：** `app/.../ui/GuideScreens.kt`、`app/.../AutoCheckActivity.kt`。只改这两处；`AuthorRecheck.kt`、`FollowedAuthorsStore.kt`、`AppSettings.kt` 一个字不动。

---

## F2 “只提取为 ZIP 源码”真正输出 ZIP 文件

**目标：** 点“只提取为 ZIP 源码”后直接生成一个真正的 `.zip` 文件（现在只存包目录，ZIP 要去素材库分享时才生成）。

**改动 1——新增文件 `core/src/main/java/com/lingguang/toolkit/core/apk/ZipBundle.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit.core.apk

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 把一个应用包目录打成一个真正的 ZIP 文件（F2）。
 * [onProgress] 每写完一个文件调一次；[isCancelled] 返回 true 时删半截文件并抛 CancellationException。
 */
fun zipBundle(
    dir: File,
    outFile: File,
    onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    isCancelled: () -> Boolean = { false },
): File {
    val files = dir.walkTopDown().filter { it.isFile }.toList()
    outFile.parentFile?.mkdirs()
    ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zip ->
        files.forEachIndexed { i, f ->
            if (isCancelled()) {
                outFile.delete()
                throw java.util.concurrent.CancellationException("打包已取消")
            }
            zip.putNextEntry(ZipEntry(f.relativeTo(dir).path))
            f.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
            onProgress(i + 1, files.size)
        }
    }
    return outFile
}
```

**改动 2——`app/src/main/java/com/lingguang/toolkit/OutputDirs.kt`：加一个算 ZIP 输出路径的方法。**
定位锚点：`fun downloadsDir(): File =` 一行之后，插入：
```kotlin
/** F2：ZIP 导出路径。Downloads/灵光打包/<包名>_<yyyyMMdd-HHmm>.zip，同名加时间后缀防覆盖。 */
fun zipOutputFile(bundleName: String): File {
    val safe = bundleName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.CHINA).format(java.util.Date())
    return File(downloadsDir(), "${safe}_$stamp.zip")
}
```
注意：`downloadsDir()` 已存在（`Downloads/灵光打包`），直接复用；不要自己拼路径。

**改动 3——调用点：提取完成分支调 `zipBundle`。**
定位命令（执行者先跑，确认行号再动手）：
```
grep -n "markDone\|bundleDir =" app/src/main/java/com/lingguang/toolkit/BatchService.kt | head
```
在 `BatchService` 里提取任务成功、已拿到 `bundleDir` 的那一处，`markDone` 之前插入以下整段（`job` 是当时的 `JobRecord`，`bundleDir` 是当时的包目录 `File`，变量名以定位到的实际代码为准）：
```kotlin
// F2：提取完成即出 ZIP；失败只记错误，不删包目录。
runCatching {
    val zipFile = zipBundle(
        dir = bundleDir,
        outFile = OutputDirs.zipOutputFile(bundleDir.name),
        onProgress = { done, total -> jobQueue.updateProgress(job.id, "正在打包 $done/$total") },
        isCancelled = { jobQueue.isCancelled(job.id) },
    )
    val published = OutputDirs.publish(this@BatchService, zipFile, zipFile.name)
    job.detail = "ZIP：${published.file?.absolutePath ?: published.uri.toString()}"
}.onFailure { e ->
    job.detail = "ZIP 导出失败（包目录已保留）：${e.message}"
}
```
注意：`OutputDirs.publish` 的 DOWNLOADS 分支在没有全部文件访问权限时会抛 `AllFilesAccessException`；这里 `runCatching` 已经接住，只记错误、不中断任务。

**改动 4——完成页加两个按钮。**
定位命令：
```
grep -n "fun.*[Rr]esult\|JobRecord.*detail\|outputPath" app/src/main/java/com/lingguang/toolkit/LibraryActivity.kt | head
```
在显示任务结果的那一处（以定位到的实际代码为准），当 `job.detail` 以 `ZIP：` 开头时，显示两个按钮：“打开所在文件夹”（`Intent.ACTION_VIEW` + 该路径的 `FileProvider` Uri，走文件现有的分享通道拿 Uri）与“分享”（复用 `FileAction.Share` 的现有分享调用）。按钮文案与点击行为按本段写，不另发挥。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/apk/ZipBundleTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.apk
// 用美妆店夹具目录（core/src/test/resources/bundle-meizhuangdian/）做输入：
// 1. zipBundle 打出来的 ZIP，解压后文件清单与原目录逐个相同（名字+字节）。
// 2. isCancelled 在第 2 个文件时返回 true：抛 CancellationException，且 outFile 不存在。
// 3. 同一目录打两次，第二次 outFile 换一个名字（zipOutputFile 的时间后缀不同），不覆盖第一次。
// 方法名：zipRoundTrip、cancelDeletesPartial、secondZipDoesNotOverwrite。
```
跑 `./build.sh` 后在测试报告里确认这 3 个方法名出现且通过。

**验收清单：**
- [ ] 点一次“只提取为 ZIP 源码”，`Downloads/灵光打包` 里多一个 `<包名>_<时间>.zip`。
- [ ] 提一个 50MB 以上的包，通知栏进度条走到 100%；中途取消后该 ZIP 不存在、包目录还在。
- [ ] 关闭全部文件访问权限再提，任务仍成功，`detail` 里写着 ZIP 导出失败原因，包目录完整。

**涉及文件：** 新增 `core/.../apk/ZipBundle.kt`；改 `app/.../OutputDirs.kt`、`app/.../BatchService.kt`、`app/.../LibraryActivity.kt`。其余不动。

---

## F3 Shell APK 字节可复现打包

**目标：** 同一个应用包 + 同一个壳模板打两次，APK 字节必须完全相同（现在两次不一样；原因已知：条目顺序与对齐填充不固定）。

**前置核实（已读过代码，直接引用）：** `core/apk/ZipIO.kt` 里 `AlignedZipWriter.addEntry(name, data, method = ZipEntry.DEFLATED, time = FIXED_TIME)`，`FIXED_TIME = 1577836800000L`（2020-01-01 UTC）；`readZipEntries(file): List<ZipEntryData>`；`ZipEntryData(name, bytes, method, time)`。`SelfCheck.StepResult(name, passed, detail, millis)`、`Report(steps, apkSizeBytes, packageName, versionName, bundleLabel)`、`timed(name, block)`、`fail(name, detail)` 均已存在。

**改动 1——`core/src/main/java/com/lingguang/toolkit/core/apk/ZipIO.kt`：`AlignedZipWriter` 加一个确定性入口。**
定位锚点：`fun finish() {` 一行之前，插入以下整段（原样粘贴）：
```kotlin
/** F3：确定性打包——调用方先把条目按名字排好序再调 addEntry；时间戳与压缩等级已由 addEntry 的默认值固定。 */
fun addEntriesDeterministic(entries: List<ZipEntryData>) {
    entries.sortedBy { it.name }.forEach { e ->
        addEntry(e.name, e.bytes, e.method, FIXED_TIME)
    }
}
```
注意：`addEntry` 的 `method` 参数原样传（STORED 的保持 STORED，DEFLATED 的保持 DEFLATED）；不要统一改成一种。

**改动 2——定位打包调用点并改成先排序。**
定位命令（执行者先跑，确认行号再动手）：
```
grep -rn "AlignedZipWriter\|addEntry" core/src/main/java/com/lingguang/toolkit/core/apk/ApkPackager.kt
```
在 `ApkPackager.kt` 里所有调 `addEntry` 的地方，改成：先把要写的条目收成 `List<ZipEntryData>`，按 `name` 排序，再调 `addEntriesDeterministic`。只改调用方式，不改条目内容、不改签名、不改对齐逻辑。

**改动 3——`core/src/main/java/com/lingguang/toolkit/core/apk/SelfCheck.kt`：加一步“打两次比哈希”。**
定位命令：
```
grep -n "timed(" core/src/main/java/com/lingguang/toolkit/core/apk/SelfCheck.kt
```
在 `run()` 的步骤列表里、最后一个打包相关步骤之后，插入以下一步（`packOnce` 是 `run()` 里已有的打包调用，照原样复用两次；变量名以定位到的实际代码为准）：
```kotlin
timed("可复现打包") {
    val first = packOnce(templateApk, bundleDir, File(workDir, "repro-a.apk"))
    val second = packOnce(templateApk, bundleDir, File(workDir, "repro-b.apk"))
    val ha = sha256Hex(first)
    val hb = sha256Hex(second)
    if (ha == hb) true to "两次哈希一致 $ha"
    else false to "两次哈希不同：$ha vs $hb，首个差异条目=${firstDiffEntry(first, second)}"
},
```
定位命令（确认现成的哈希工具）：
```
grep -rn "fun sha256\|MessageDigest" core/src/main/java/com/lingguang/toolkit/core/apk/*.kt | head
```
若没有现成的 `sha256Hex` 与 `firstDiffEntry`，在 `SelfCheck.kt` 同文件内补这两个 `private fun`（用 `java.security.MessageDigest.getInstance("SHA-256")` 算哈希；`firstDiffEntry` 用 `readZipEntries` 逐条目比名字+字节，返回第一个不同的条目名，找不到返回 `"（条目清单不同）"`）。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/apk/ReproduciblePackTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.apk
// 输入：美妆店夹具目录（core/src/test/resources/bundle-meizhuangdian/）+ 测试模板 APK（沿用 SelfCheck 测试里已有的模板加载方式）。
// 1. 同一输入打三次，三次 SHA-256 全同。
// 2. 把输入条目顺序打乱再打，哈希仍与第 1 条相同。
// 3. 改夹具里一个字节再打，哈希不同，且 firstDiffEntry 指出的就是被改的条目。
// 方法名：threePacksSameHash、shuffledInputSameHash、oneByteChangeDetected。
```

**验收清单：**
- [ ] 同一输入连打三次，`sha256sum` 三次输出完全相同。
- [ ] 自检新步骤“可复现打包”在样例包与美妆店夹具上都显示通过。
- [ ] 打出的包过 `apksigner verify` 与 `zipalign -c 4`，且能安装打开。

**涉及文件：** `core/.../apk/ZipIO.kt`、`core/.../apk/ApkPackager.kt`、`core/.../apk/SelfCheck.kt`。其余不动。

---

## F4 素材库批量操作

**目标：** 素材库一次能对多个应用包操作：批量分享为 ZIP、批量重新打包、批量删除。

**前置条件：** F2 已完成（`zipBundle` 已存在，批量分享复用它）。**前置核实（已读过代码）：** `ui/LibraryScreens.kt` 里 `LibraryScreen(s: LibraryUiState, a: LibraryActions, ...)`，`LazyColumn`，`items(s.bundles, key = { it.id }) { FileRow(it) { act -> a.onFileAction(it.id, act) } }`，`FileRow(item: FileItemUi, onAction: (FileAction) -> Unit)`；`LibraryActivity.repackageBundle(dir)`、`shareBundleZip(dir)`、`refreshLibrary()`、`FileAction.Share` 已存在。

**改动 1——`app/src/main/java/com/lingguang/toolkit/ui/LibraryScreens.kt`：状态与动作加字段。**
定位命令（执行者先跑，确认行号再动手）：
```
grep -n "data class LibraryUiState\|data class FileItemUi\|class LibraryActions" app/src/main/java/com/lingguang/toolkit/ui/LibraryScreens.kt
```
- 在 `LibraryUiState` 里加一个字段：`val selected: Set<String> = emptySet()`（存 bundleDir 绝对路径）。
- 在 `LibraryActions` 里加两个回调：`val onToggleSelect: (String) -> Unit`、`val onBatchAction: (String) -> Unit`（参数取 `"share"` / `"repackage"` / `"delete"` 三个值之一）。
- 在 `FileRow` 里，行首加一个 `Checkbox`（`androidx.compose.material3.Checkbox`，`checked = item.id in s.selected`，`onCheckedChange = { a.onToggleSelect(item.id) }`，仅当 `s.selected` 非空或长按进入多选后才显示——显示条件写死：`if (s.selected.isNotEmpty())` 显示，否则不显示；进入多选的入口见改动 3）。
- 在 `LibraryScreen` 的 `LazyColumn` 之后（`Scaffold` 的 `bottomBar` 槽位，若没有则在 `Column` 末尾）加底部栏，仅当 `s.selected.isNotEmpty()` 时显示，内容照搬：
```kotlin
Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    TonalButton("分享 (${s.selected.size})", { a.onBatchAction("share") }, Modifier.weight(1f))
    TonalButton("重新打包", { a.onBatchAction("repackage") }, Modifier.weight(1f))
    OutlineButton("删除", { a.onBatchAction("delete") }, Modifier.weight(1f))
}
```
`TonalButton` 与 `OutlineButton` 的签名以 `GuideScreens.kt` 里现成的用法为准（`TonalButton("立即运行", a.onRunNow, Modifier.weight(1f))`）。

**改动 2——`app/src/main/java/com/lingguang/toolkit/LibraryActivity.kt`：批量逻辑。**
定位锚点：`refreshLibrary()` 函数体内，在 `selected` 字段定义处——先在类顶加字段（与 `state` 同级）：
```kotlin
private var selectedDirs = mutableSetOf<String>()
```
在 `onSaveInstanceState` 里加一行（若该方法不存在则新建，签名照抄 `override fun onSaveInstanceState(outState: Bundle)`）：
```kotlin
outState.putStringArrayList("selectedDirs", ArrayList(selectedDirs))
```
在 `onCreate` 里 `refreshState()`/`refreshLibrary()` 调用之前加恢复：
```kotlin
selectedDirs = savedInstanceState?.getStringArrayList("selectedDirs")?.toMutableSet() ?: mutableSetOf()
```
在 `onFileAction` 附近加三个函数（原样粘贴）：
```kotlin
private fun onBatchShare() {
    val dirs = selectedDirs.map { File(it) }.filter { it.isDirectory }
    if (dirs.isEmpty()) { toast("没有可分享的包"); return }
    val zipFile = zipBundleMulti(dirs) // 见下：先打成一个 ZIP
    shareFile(zipFile) // 复用现有的分享调用（与 shareBundleZip 里调的同一个分享方法）
}

private fun onBatchRepackage() {
    val dirs = selectedDirs.map { File(it) }.filter { it.isDirectory }
    if (dirs.isEmpty()) { toast("没有可重新打包的包"); return }
    dirs.forEach { repackageBundle(it) } // 复用现成方法，一个失败只记日志、不中断其余
    toast("已加入打包队列 ${dirs.size} 个")
}

private fun onBatchDelete() {
    val dirs = selectedDirs.map { File(it) }.filter { it.exists() }
    if (dirs.isEmpty()) return
    val totalBytes = dirs.sumOf { it.walkTopDown().filter { f -> f.isFile }.sumOf { f -> f.length() } }
    AlertDialog.Builder(this)
        .setTitle("删除 ${dirs.size} 个包")
        .setMessage("共 ${totalBytes / 1024} KB，删除后无法恢复。")
        .setPositiveButton("删除") { _, _ ->
            dirs.forEach { it.deleteRecursively() }
            selectedDirs.clear()
            refreshLibrary()
        }
        .setNegativeButton("取消", null)
        .show()
}
```
`zipBundleMulti`：新建 `core` 函数（放在 F2 的 `ZipBundle.kt` 同文件内，原样粘贴）：
```kotlin
/** F4：把多个包目录打成一个 ZIP（每个目录一个顶层文件夹）。 */
fun zipBundleMulti(dirs: List<File>, outFile: File): File {
    ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zip ->
        dirs.forEach { dir ->
            dir.walkTopDown().filter { it.isFile }.forEach { f ->
                zip.putNextEntry(ZipEntry("${dir.name}/${f.relativeTo(dir).path}"))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
    return outFile
}
```
`shareFile`：定位命令 `grep -n "fun share\|shareFile\|FileProvider" LibraryActivity.kt`，用定位到的现有分享方法，不要新写分享逻辑。

**改动 3——进入多选的入口：** `FileRow` 长按进入多选。定位命令：`grep -n "combinedClickable\|longClick\|onLongClick" ui/LibraryScreens.kt`；若已有 `combinedClickable`，在 `onLongClick` 里调 `a.onToggleSelect(item.id)`；若没有，在 `FileRow` 的根 `Modifier` 上加 `.combinedClickable(onClick = { 默认点击行为不动 }, onLongClick = { a.onToggleSelect(item.id) })`，默认点击行为照原样保留。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/apk/ZipBundleMultiTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.apk
// 1. 两个夹具目录打成一个 ZIP，解压后顶层是两个目录名，各自文件齐全。
// 2. 其中一个目录为空，ZIP 里仍有该目录名、不报错。
// 方法名：twoDirsOneZip、emptyDirIncluded。
```

**验收清单：**
- [ ] 长按一个包进多选，再点 4 个，共 5 个被勾；底部栏显示“分享 (5)”。
- [ ] 点“分享 (5)”，收到的 ZIP 解压后 5 个目录都在。
- [ ] 点“重新打包”，3 个好包出包、1 个坏目录（提前删掉）只在汇总里记失败，其余照常。
- [ ] 旋转屏幕后勾选还在；点删除，确认框显示个数与总 KB，确认后包消失、勾选清空。

**涉及文件：** `app/.../ui/LibraryScreens.kt`、`app/.../LibraryActivity.kt`、F2 的 `core/.../apk/ZipBundle.kt`（追加 `zipBundleMulti`）。其余不动。

---

## F5 提取失败自动重试与断点续传

**目标：** 单文件下载失败自动重试 3 次（1 秒、2 秒、4 秒），3 次都失败只记该文件、不杀整个任务；任务队列落盘，应用被杀、手机重启后未完成的任务自动续跑。

**前置核实（已读过代码）：** `JobQueue.JobSpec(label, kind, input, presetName?, packageNameOverride?, versionCodeOverride?)`；`JobRecord(id, spec, state, progress, detail, error?, startedMillis?, finishedMillis?, outputBytes, bundleDir, outputPath)`；`State` 有 QUEUED/RUNNING/PAUSED/DONE/FAILED/CANCELLED；`enqueue/markRunning/markDone/markFailed/updateProgress/pause/resume/cancel/retry/pauseAll/resumeAll/isCancelled/isPaused/summary/hasActive` 已存在；`BatchRetry.isTransient(message)`（4xx/404/not found/分享链接解析失败/malformed/invalid token → false，其余 true）、`backoffMillis`、`MAX_RETRIES = 2` 已存在；`BatchService` 里 `queue = JobQueue()`（第 62 行）、`queue.enqueue(spec)`（第 72 行）、5 处 `queue.markDone(`（第 213/295/363/398/487 行）。

**改动 1——下载层包一层重试。**
定位命令（执行者先跑，确认下载函数的真名再动手）：
```
grep -rn "fun .*download\|suspend fun fetch" core/src/main/java/com/lingguang/toolkit/core/extract/*.kt | head
```
在定位到的下载函数外包一层新函数（放在同一文件内，原样粘贴；`downloadOnce` 指定位到的原函数名，以实际为准）：
```kotlin
suspend fun downloadWithRetry(url: String, dest: File, onRetry: (attempt: Int, error: String) -> Unit): Boolean {
    var delayMs = 1000L
    repeat(3) { attempt ->
        try {
            downloadOnce(url, dest)
            return true
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            if (!BatchRetry.isTransient(msg)) return false // 永久失败不重试
            onRetry(attempt + 1, msg)
            if (attempt == 2) return false
            delay(delayMs)
            delayMs *= 2
        }
    }
    return false
}
```
调用点：原来调 `downloadOnce` 的地方改调 `downloadWithRetry`，返回 false 时只把该文件记进任务的失败清单（`job.detail` 追加一行 `"失败文件：$url"`），继续下一个文件，不抛、不杀任务。

**改动 2——新增文件 `core/src/main/java/com/lingguang/toolkit/core/jobs/JobQueueStore.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit.core.jobs

import java.io.File

/**
 * 任务队列落盘（F5）：一行一个任务，字段用 \t 分隔；字段里的 \、\t、\n 先转义成 \\、\t、\n。
 * 格式：id \t kind \t state \t label \t input \t progress \t detail \t error \t bundleDir \t outputPath \t outputBytes
 */
object JobQueueStore {
    fun save(file: File, jobs: List<JobQueue.JobRecord>) {
        file.parentFile?.mkdirs()
        file.writeText(jobs.joinToString("\n") { r ->
            listOf(
                r.id, r.spec.kind.name, r.state.name, r.spec.label, r.spec.input,
                r.progress, r.detail, r.error ?: "", r.bundleDir, r.outputPath,
                r.outputBytes.toString(),
            ).joinToString("\t") { esc(it) }
        })
    }

    fun load(file: File): List<JobQueue.JobRecord> {
        if (!file.exists()) return emptyList()
        return runCatching {
            file.readLines().filter { it.isNotBlank() }.mapNotNull { line ->
                val p = line.split("\t").map { unesc(it) }
                if (p.size != 11) return@mapNotNull null
                JobQueue.JobRecord(
                    id = p[0],
                    spec = JobQueue.JobSpec(label = p[3], kind = JobQueue.Kind.valueOf(p[1]), input = p[4]),
                    state = JobQueue.State.valueOf(p[2]),
                    progress = p[5], detail = p[6], error = p[7].ifBlank { null },
                    bundleDir = p[8], outputPath = p[9], outputBytes = p[10].toLongOrNull() ?: 0L,
                )
            }
        }.getOrElse { emptyList() } // 队列文件损坏：清空重建，不抛
    }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun unesc(s: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                when (s[i + 1]) { '\\' -> out.append('\\'); 't' -> out.append('\t'); 'n' -> out.append('\n'); else -> out.append(s[i + 1]) }
                i += 2
            } else { out.append(s[i]); i++ }
        }
        return out.toString()
    }
}
```

**改动 3——`JobQueue` 加一个恢复入口。**
定位锚点：`fun all(): List<JobRecord> = jobs.toList()` 一行之后，插入：
```kotlin
/** F5：从落盘数据恢复队列；RUNNING 的改回 QUEUED 续跑，其余状态不动。 */
fun restore(records: List<JobRecord>) {
    jobs.clear()
    jobs.addAll(records.map {
        if (it.state == State.RUNNING) it.copy(state = State.QUEUED) else it
    })
}
```

**改动 4——`BatchService` 接线。**
定位锚点：第 62 行 `val queue = JobQueue()` 附近，`onCreate()`（第 103 行）内第一行插入：
```kotlin
queue.restore(JobQueueStore.load(File(filesDir, "job-queue.json")))
```
在同一文件内加一个私有方法（放在 `onCreate` 之后）：
```kotlin
private fun persistQueue() {
    JobQueueStore.save(File(filesDir, "job-queue.json"), queue.all())
}
```
然后：找到全部 5 处 `queue.markDone(`（第 213/295/363/398/487 行），每处之后加一行 `persistQueue()`；找到 `queue.enqueue(`（第 72 行），之后加一行 `persistQueue()`；找到 `queue.markFailed(`，之后同样加一行 `persistQueue()`。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/jobs/JobQueueStoreTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.jobs
// 1. 造 3 条 JobRecord（QUEUED、RUNNING、DONE 各一，label 里含中文与 \t），save 再 load：
//    RUNNING 的变 QUEUED，QUEUED 与 DONE 不变，label 原样。
// 2. 往队列文件里写一行乱码再 load：返回空列表，不抛。
// 3. outputBytes 与 bundleDir、outputPath 往返一致。
// 方法名：roundTripRestoresStates、corruptFileLoadsEmpty、fieldsRoundTrip。
```

**验收清单：**
- [ ] 模拟下载前 2 次抛 `IOException`、第 3 次成功：任务最终成功，`detail` 里有 2 条重试记录。
- [ ] 模拟 404：不重试，直接进失败清单，任务继续做别的、最终成功。
- [ ] 杀掉应用重进：QUEUED/RUNNING 的任务自动续跑，DONE 的不重复做；队列文件损坏时应用正常打开、队列为空。

**涉及文件：** 新增 `core/.../jobs/JobQueueStore.kt`；改 `core/.../jobs/JobQueue.kt`、`core/.../extract/` 下载函数所在文件（以定位命令为准）、`app/.../BatchService.kt`。其余不动。

---

## F6 打包前兼容自检卡

**目标：** 在“预览”页打包按钮上方加一张自检卡，打包前先跑四项，硬失败禁掉打包按钮、软失败给一键修复。

**前置核实（已读过代码）：** `PreviewActivity` 里 `btnPackage = UiKit.filledButton(this, "打包这个应用") { packageThisApp() }`（第 56 行），`btns.addView(btnPackage)`（第 62 行）；`CompatibilityActivity` 里 `DeviceCompat.collect(context)` 与 `WebView.getCurrentWebViewPackage()?.versionName`（第 66 行）；`AllFilesGate.needsGrant(context)`、`ensure(activity, action)`、`showPermissionFailure(activity, detail)` 已存在；`IntegrityCheck.kt` 里 `minSdk: Int?`（第 30 行）、`sdk.attribute("minSdkVersion", ns)?.data`（第 71 行）——包的 minSdk 有现成读取路径。

**改动 1——`PreviewActivity.kt` 顶部加数据类（`class PreviewActivity` 之前粘贴）：**
```kotlin
data class CompatItem(
    val name: String,
    val hard: Boolean,
    val ok: Boolean,
    val fix: (() -> Unit)?,
)
```

**改动 2——同一文件加检查函数（放在 `packageThisApp()` 之前粘贴）：**
```kotlin
private fun prePackageCheck(bundleDir: File, targetSdk: Int): List<CompatItem> {
    val minSdk = runCatching { IntegrityCheck.check(bundleDir).minSdk }.getOrNull()
    val webViewOk = runCatching { DeviceCompat.collect(this).webViewVersion != null }.getOrDefault(false)
    return listOf(
        CompatItem("目标 SDK 在壳支持列表", hard = true, ok = targetSdk in listOf(28, 34, 35, 36), fix = null),
        CompatItem("应用包最低 SDK ≤ 目标", hard = true, ok = (minSdk == null || minSdk <= targetSdk), fix = null),
        CompatItem("WebView 可用", hard = false, ok = webViewOk, fix = { openWebViewSettings() }),
        CompatItem("全部文件访问权限", hard = false, ok = !AllFilesGate.needsGrant(this), fix = { AllFilesGate.ensure(this) { refreshCompatCard() } }),
    )
}
```
注意两处要先定位再定稿（执行者按定位命令确认，确认后把本段对应行改成实际符号，不猜）：
- 定位命令：`grep -n "fun check\|fun.*(" core/src/main/java/com/lingguang/toolkit/core/apk/IntegrityCheck.kt | head`——`IntegrityCheck.check(bundleDir)` 的真名与返回值以定位结果为准；返回值里取 `minSdk` 字段。
- 定位命令：`grep -n "webView\|data class Report" core/src/main/java/com/lingguang/toolkit/core/compat/DeviceCompat.kt | head`——`DeviceCompat.collect(context)` 返回值里 WebView 版本字段的真名以定位结果为准；`openWebViewSettings()` 若树里没有现成方法，改成跳应用详情页的固定写法：
```kotlin
startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
```
（需 `import android.provider.Settings` 与 `import android.net.Uri`。）

**改动 3——同一文件画卡片并控制按钮。**
定位锚点：第 62 行 `btns.addView(btnPackage)` 之前，插入以下整段（`bundleDir` 与 `targetSdk` 用 `onCreate` 里已有的实际变量名，以定位到的为准）：
```kotlin
val compatItems = prePackageCheck(bundleDir, targetSdk)
val compatCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
compatItems.forEach { item ->
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    row.addView(UiKit.label(this, "${if (item.ok) "✓" else "✗"} ${item.name}"))
    if (!item.ok && item.fix != null) {
        row.addView(UiKit.tonalButton(this, "修复") { item.fix.invoke() })
    }
    compatCard.addView(row)
}
btns.addView(compatCard, 0)
val hardFailed = compatItems.any { it.hard && !it.ok }
btnPackage.isEnabled = !hardFailed
if (hardFailed) {
    val first = compatItems.first { it.hard && !it.ok }
    btns.addView(UiKit.label(this, "无法打包：${first.name}"), 1)
}
```
`refreshCompatCard()`：把上面整段抽成一个方法（方法名就叫 `refreshCompatCard()`），`onResume()` 里调一次（修复回来重跑检查）；`AllFilesGate.ensure` 的回调里调 `refreshCompatCard()`。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/apk/CompatCheckTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.apk
// 1. targetSdk 28 + 夹具 minSdk：minSdk ≤ 28 时第二项过；人为把夹具 minSdk 改成 29 再测，第二项不过。
// 2. targetSdk 33：第一项不过（不在 28/34/35/36 里）。
// 3. IntegrityCheck 在 manifest 缺失时 minSdk 返回 null，不抛。
// 方法名：target28Passes、target33Fails、missingManifestNullMinSdk。
```
（minSdk 的读取以改动 2 定位到的实际函数为准；测试里直接调它。）

**验收清单：**
- [ ] 目标 28 打最低 29 的包：打包按钮是灰的，下方写着无法打包的原因。
- [ ] 目标 33：第一项失败，按钮灰的。
- [ ] 关掉全部文件访问权限进预览页：该项失败，点“修复”跳授权页，回来变通过。
- [ ] 四项全过：按钮可用，点打包正常开始。

**涉及文件：** `app/.../PreviewActivity.kt`；`core/.../apk/IntegrityCheck.kt` 与 `core/.../compat/DeviceCompat.kt` 只读不改。其余不动。


---

## F7 提取历史一键重提

### 1. 目标

按应用记提取历史，一键重提：历史页按应用分组，每组显示上次版本，点“查新版”显示上次版本与新版本对比，点“重新提取”把该应用重新提一次。

### 2. 改哪几个文件

**改动 1——`app/src/main/java/com/lingguang/toolkit/MainActivity.kt`：溢出菜单加“提取历史”入口。**
定位锚点（原样存在）：
```kotlin
                                "自动检查（关注作者）" to {
                                    startActivity(Intent(this@MainActivity, AutoCheckActivity::class.java))
                                },
```
改成（在该项之后加一项，其余不动）：
```kotlin
                                "自动检查（关注作者）" to {
                                    startActivity(Intent(this@MainActivity, AutoCheckActivity::class.java))
                                },
                                "提取历史" to {
                                    startActivity(Intent(this@MainActivity, HistoryActivity::class.java))
                                },
```

**改动 2——`app/src/main/AndroidManifest.xml`：注册新 Activity。**
定位锚点（原样存在）：
```xml
        <activity
            android:name=".ScheduledBatchLogActivity"
            android:exported="false"
            android:label="定时批量运行记录" />
```
改成（在该块之后加一块，其余不动）：
```xml
        <activity
            android:name=".ScheduledBatchLogActivity"
            android:exported="false"
            android:label="定时批量运行记录" />
        <activity
            android:name=".HistoryActivity"
            android:exported="false"
            android:label="提取历史" />
```

复用的现成方法（不改）：`HistoryStore.load(context): List<Entry>`、`HistoryStore.metaOf(entry): ShareMeta?`、`HistoryStore.remove(context, bundleDir: String)`、`BatchService.enqueue(context, spec): JobQueue.JobRecord`、`JobQueue.JobSpec(label, kind, input)`、`Extractor.queryShareInfo(shareUrlOrToken): ShareMeta`、`MainActivity.EXTRA_OPEN_BUNDLE`（`ProfileActivity.selectApp` 已用同样方式回主界面打开包目录）。

不改的文件：`HistoryStore.kt`（`MAX = 10`、`PREFS = "lingguang_history"`、`record` 去重逻辑一字不动）、`BatchService.kt`、`JobQueue.kt`。重提成功后新记录由 `BatchService.runExtract` 里现成的 `HistoryStore.record(this, meta, outDir)` 写回；新版本进新目录（`BundleLibrary.versionedBundleDir` 按 `段_版本` 建目录），同版本进同一目录并去重。

### 3. 新增文件

**新增 1——`core/src/main/java/com/lingguang/toolkit/core/extract/HistorySummary.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit.core.extract

/**
 * F7：提取历史的纯逻辑（无 Android API，可 JVM 测试）。
 * 历史记录本身仍由 app 模块的 HistoryStore 管（SharedPreferences，
 * MAX = 10）；这里只做分组与版本比较，输入是 HistoryActivity 从
 * HistoryStore.Entry + HistoryStore.metaOf(entry) 拼出来的记录。
 */
data class HistoryRecord(
    val appName: String,
    val version: String?,
    val timeMillis: Long,
    val shareId: String,
    val contentId: String,
    val shareUrl: String,
    val bundleDir: String,
)

data class AppHistoryGroup(
    val key: String,
    val appName: String,
    /** 最新在前。 */
    val entries: List<HistoryRecord>,
) {
    val latest: HistoryRecord get() = entries.first()
    val count: Int get() = entries.size
}

enum class VersionCompare { NEWER, SAME, OLDER, UNKNOWN }

object HistorySummary {

    /** 分组键：单链用 shareId，主页来源用 contentId，都没有用 shareUrl，最后用包目录。 */
    fun groupKeyOf(record: HistoryRecord): String =
        record.shareId.ifBlank { record.contentId }
            .ifBlank { record.shareUrl }
            .ifBlank { record.bundleDir }

    /** 按应用分组；组内最新在前；组按最新一条的时间倒序。 */
    fun groupByApp(records: List<HistoryRecord>): List<AppHistoryGroup> =
        records.groupBy { groupKeyOf(it) }
            .map { (key, list) ->
                val sorted = list.sortedByDescending { it.timeMillis }
                AppHistoryGroup(key = key, appName = sorted.first().appName, entries = sorted)
            }
            .sortedByDescending { it.latest.timeMillis }

    /** 版本比较：两边都是数字按数字比；字符串相等算 SAME；其余算 UNKNOWN。 */
    fun compareVersions(oldVersion: String?, newVersion: String?): VersionCompare {
        if (oldVersion == newVersion) return VersionCompare.SAME
        val oldNum = oldVersion?.toIntOrNull()
        val newNum = newVersion?.toIntOrNull()
        if (oldNum != null && newNum != null) {
            return when {
                newNum > oldNum -> VersionCompare.NEWER
                newNum < oldNum -> VersionCompare.OLDER
                else -> VersionCompare.SAME
            }
        }
        return VersionCompare.UNKNOWN
    }

    /**
     * 重提 / 查新版用的输入：优先用存下来的分享链接；主页来源的
     * 条目 shareUrl 为空时，用 contentId 拼分享链接——与
     * ProfileActivity.extractOne 用的输入形状相同
     * （"https://www.lingguang.com/share/<contentId>"）。
     */
    fun recheckInput(record: HistoryRecord): String? {
        if (record.shareUrl.isNotBlank()) return record.shareUrl
        val id = record.contentId.ifBlank { record.shareId }
        if (id.isNotBlank()) return LinkCleaner.shareUrl(id)
        return null
    }
}
```

**新增 2——`app/src/main/java/com/lingguang/toolkit/HistoryActivity.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.lingguang.toolkit.core.extract.AppHistoryGroup
import com.lingguang.toolkit.core.extract.Extractor
import com.lingguang.toolkit.core.extract.HistoryRecord
import com.lingguang.toolkit.core.extract.HistorySummary
import com.lingguang.toolkit.core.extract.VersionCompare
import com.lingguang.toolkit.core.jobs.JobQueue
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executors

/**
 * F7：提取历史页（新增；v1.14.0 没有历史界面——HistoryStore.load
 * 在 app 代码里没有任何调用处，HistoryAdapter 已被删）。
 * 按应用分组；每组一行上次版本 + “查新版 / 重新提取 / 打开 / 删除”。
 * 只用 UiKit 现成组件（ProfileActivity 同款写法），不改任何已有页面。
 */
class HistoryActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var col: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val toolbar = MaterialToolbar(this).apply {
            title = "提取历史"
            setNavigationIcon(R.drawable.ic_back)
            setNavigationOnClickListener { finish() }
        }
        col = UiKit.column(this)
        val scrollRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addView(toolbar)
            val scroll = UiKit.scroll(this@HistoryActivity, col)
            scroll.layoutParams = LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                0, 1f,
            )
            addView(scroll)
        }
        setContentView(scrollRoot)
    }

    override fun onResume() {
        super.onResume()
        refreshList()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun versionLabel(version: String?): String =
        version?.let { "v$it" } ?: "未知版本"

    private fun timeLabel(timeMillis: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(java.util.Date(timeMillis))

    private fun refreshList() {
        val records = HistoryStore.load(this).map { entry ->
            val meta = HistoryStore.metaOf(entry)
            HistoryRecord(
                appName = entry.appName,
                version = entry.version ?: meta?.version,
                timeMillis = entry.timeMillis,
                shareId = meta?.shareId ?: "",
                contentId = meta?.contentId ?: "",
                shareUrl = meta?.shareUrl ?: "",
                bundleDir = entry.bundleDir,
            )
        }
        val groups = HistorySummary.groupByApp(records)
        col.removeAllViews()
        col.addView(UiKit.title(this, "提取历史"))
        if (groups.isEmpty()) {
            col.addView(UiKit.label(this, "还没有提取记录。提取一次应用后，这里会按应用记下来。"))
            return
        }
        col.addView(UiKit.label(this, "共 ${groups.size} 个应用，${records.size} 条记录"))
        for (group in groups) {
            col.addView(groupCard(group))
        }
    }

    private fun groupCard(group: AppHistoryGroup): android.view.View {
        val latest = group.latest
        val card = UiKit.card(this)
        val inner = UiKit.column(this).apply {
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        inner.addView(UiKit.title(this, latest.appName))
        inner.addView(UiKit.label(this,
            "上次 ${versionLabel(latest.version)} · 共 ${group.count} 次 · 上次 ${timeLabel(latest.timeMillis)}"))
        val statusView = UiKit.label(this, "")
        inner.addView(statusView)
        val btnCheck = UiKit.smallButton(this, "查新版", true) {
            checkNewVersion(group, statusView)
        }
        val btnReextract = UiKit.smallButton(this, "重新提取", false) {
            reextract(group)
        }
        inner.addView(UiKit.row(this, btnCheck, btnReextract))
        val btnOpen = UiKit.smallButton(this, "打开", true) {
            openBundle(group)
        }
        val btnDelete = UiKit.smallButton(this, "删除", true) {
            deleteGroup(group)
        }
        inner.addView(UiKit.row(this, btnOpen, btnDelete))
        card.addView(inner)
        return card
    }

    private fun checkNewVersion(group: AppHistoryGroup, statusView: TextView) {
        val record = group.latest
        val url = HistorySummary.recheckInput(record)
        if (url == null) {
            statusView.text = "这条历史没有可查的链接"
            return
        }
        statusView.text = "正在查询新版本…"
        executor.execute {
            try {
                val ex = Extractor(
                    client = Extractor.defaultClient(AppSettings.getConcurrency(this)),
                    progress = {},
                )
                val fresh = ex.queryShareInfo(url)
                val cmp = HistorySummary.compareVersions(record.version, fresh.version)
                runOnUiThread {
                    statusView.text = when (cmp) {
                        VersionCompare.NEWER -> "最新 ${versionLabel(fresh.version)}（有更新，上次 ${versionLabel(record.version)}）"
                        VersionCompare.SAME -> "已是最新 ${versionLabel(record.version)}"
                        VersionCompare.OLDER -> "最新 ${versionLabel(fresh.version)}（比上次 ${versionLabel(record.version)} 还旧）"
                        VersionCompare.UNKNOWN -> "最新 ${versionLabel(fresh.version)}（版本号格式无法比较）"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { statusView.text = "查新版失败：${e.message}" }
            }
        }
    }

    private fun reextract(group: AppHistoryGroup) {
        val record = group.latest
        val url = HistorySummary.recheckInput(record)
        if (url == null) {
            Toast.makeText(this, "这条历史没有可重提的链接", Toast.LENGTH_SHORT).show()
            return
        }
        BatchService.enqueue(
            this,
            JobQueue.JobSpec(
                label = record.appName,
                kind = JobQueue.Kind.EXTRACT,
                input = url,
            ),
        )
        Toast.makeText(this, "已加入批量队列：${record.appName}", Toast.LENGTH_SHORT).show()
    }

    private fun openBundle(group: AppHistoryGroup) {
        val dir = File(group.latest.bundleDir)
        if (!dir.isDirectory) {
            Toast.makeText(this, "包目录已不在：${group.latest.bundleDir}", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(this, MainActivity::class.java)
        intent.putExtra(MainActivity.EXTRA_OPEN_BUNDLE, dir.absolutePath)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivity(intent)
    }

    private fun deleteGroup(group: AppHistoryGroup) {
        for (entry in group.entries) {
            HistoryStore.remove(this, entry.bundleDir)
        }
        Toast.makeText(this, "已删除 ${group.latest.appName} 的 ${group.count} 条记录", Toast.LENGTH_SHORT).show()
        refreshList()
    }
}
```

**新增 3——JVM 测试 `core/src/test/java/com/lingguang/toolkit/core/extract/HistorySummaryTest.kt`（完整内容，照搬；写法照 `RecheckTest.kt` 的 JUnit 4 风格）：**
```kotlin
package com.lingguang.toolkit.core.extract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistorySummaryTest {

    private fun rec(
        name: String,
        version: String?,
        time: Long,
        shareId: String = "",
        contentId: String = "",
        shareUrl: String = "",
    ) = HistoryRecord(
        appName = name, version = version, timeMillis = time,
        shareId = shareId, contentId = contentId, shareUrl = shareUrl,
        bundleDir = "/bundles/${name}_$version",
    )

    @Test fun `groups by shareId and latest first`() {
        val groups = HistorySummary.groupByApp(listOf(
            rec("甲", "1", 1000L, shareId = "CONTENT-A"),
            rec("甲", "2", 2000L, shareId = "CONTENT-A"),
            rec("乙", "1", 1500L, shareId = "CONTENT-B"),
        ))
        assertEquals(2, groups.size)
        assertEquals("甲", groups[0].appName) // 最新一条是甲 v2（2000）
        assertEquals("2", groups[0].latest.version)
        assertEquals(2, groups[0].count)
        assertEquals("1", groups[0].entries[1].version)
    }

    @Test fun `profile entries group by contentId when shareId is blank`() {
        val groups = HistorySummary.groupByApp(listOf(
            rec("丙", "5", 1000L, contentId = "FLASH_APP-1"),
            rec("丙", "6", 2000L, contentId = "FLASH_APP-1"),
        ))
        assertEquals(1, groups.size)
        assertEquals("6", groups[0].latest.version)
    }

    @Test fun `version compare numeric`() {
        assertEquals(VersionCompare.NEWER, HistorySummary.compareVersions("33", "35"))
        assertEquals(VersionCompare.SAME, HistorySummary.compareVersions("33", "33"))
        assertEquals(VersionCompare.OLDER, HistorySummary.compareVersions("35", "33"))
        assertEquals(VersionCompare.UNKNOWN, HistorySummary.compareVersions("1.0a", "1.0b"))
        assertEquals(VersionCompare.SAME, HistorySummary.compareVersions(null, null))
    }

    @Test fun `recheck input prefers stored shareUrl`() {
        val single = rec("甲", "1", 1000L, shareId = "CONTENT-A",
            shareUrl = "https://www.lingguang.com/share/CONTENT-A")
        assertEquals("https://www.lingguang.com/share/CONTENT-A",
            HistorySummary.recheckInput(single))
        val profile = rec("丙", "5", 1000L, contentId = "FLASH_APP-1")
        assertEquals("https://www.lingguang.com/share/FLASH_APP-1",
            HistorySummary.recheckInput(profile))
        assertNull(HistorySummary.recheckInput(rec("丁", "1", 1000L)))
    }
}
```

### 4. 构建与测试命令

1. `cd ~/workspace/lingguang-service-app && ./build.sh`（预期：BUILD SUCCESSFUL）。
2. 本节新增 JVM 测试 4 个（上文新增 3 的 4 个 `@Test` 方法），v1.14.0 基线 330 通过 0 失败，本节落地后总数为 **334**（只计本节单独落在 v1.14.0 基线上的情况；若 F8 同批落地，总数是 330 + 4 + 4 = 338）。
3. `EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 EXPECTED_TEST_TOTAL=334 bash work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>`（预期：14/14 PASS）。

### 5. 验收清单

- [ ] `./build.sh` 输出 BUILD SUCCESSFUL；`EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 EXPECTED_TEST_TOTAL=334 bash work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>` 输出 14/14 PASS。
- [ ] 真机：主界面右上角溢出菜单出现“提取历史”，点开进历史页；无记录时显示“还没有提取记录”。
- [ ] 真机：先提取一个单链应用一次，历史页出现该应用一组，显示“上次 v<版本> · 共 1 次”；再提一次同一应用（同版本），组内计数变 2 次（同目录去重后仍为 1 条记录时以实际显示为准，见 [待用户定] 第 3 条——验收时只核对组存在、不闪退）。
- [ ] 真机：点“查新版”，行内出现“已是最新 v<版本>”或“最新 v<新版本>（有更新，上次 v<旧版本>）”；断网时行内出现“查新版失败：…”且不闪退。
- [ ] 真机：点“重新提取”，批量队列出现该应用任务，跑完 DONE；历史页刷新后仍有该应用组。
- [ ] 真机：点“打开”，回到主界面并选中该应用包；点“删除”，该应用组消失。
- [ ] 红线核对：`grep -rn "clipboard\|ClipboardManager" app/src/main/java/com/lingguang/toolkit/HistoryActivity.kt` 无输出；点 Library / Installed 页签仍进 LibraryActivity，页面视觉无变化；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **MAX = 10 是否放宽**：现状 `HistoryStore.MAX = 10` 是写死的私有常量，按应用分组后 10 条记录可能只覆盖 3–4 个应用；是否放宽到 30 / 50，还是保持 10。
2. **主页来源条目的重提路径**：`BatchService.runProfileExtract` 记的条目 `shareUrl` 为空、`shareId` 是 `FLASH_APP-…` 形态；`LinkCleaner.clean` 的正则（`CONTENT-…` / `USER_PROFILE-…`）解析不到 `FLASH_APP-…` 前缀，本节代码对这类条目仍用与 `ProfileActivity.extractOne` 相同的输入形状（`https://www.lingguang.com/share/<contentId>`）进 `Kind.EXTRACT`，查新版失败时行内显示原因、重提失败时队列卡片显示原因。需先在真机上核实 `extractOne` 同款输入是否能跑通；若跑不通，重提改为走“用存下来的 `packageUrl` 直接提取”的新 JobKind，还是跳转作者主页重提。
3. **重提后旧版本条目是否保留**：现状是新版本进新目录、旧条目仍占 1 个 MAX 名额；重提同版本时同一目录去重、时间刷新。是否在重提成功后删除同一应用的旧版本条目。
4. **历史入口位置**：本节只在主界面右上角溢出菜单加“提取历史”一项；是否还要在素材库页或首页另放入口。

---

## F8 关注作者新作每日汇总推送

### 1. 目标

每天汇总一次关注作者的新作推送：只发一条通知，列出各作者与新作数，点开进作者主页，每位作者行附“全部提取”入口。

### 2. 改哪几个文件

**改动 1——`app/src/main/java/com/lingguang/toolkit/ScheduledBatchWorker.kt`：在 `ScheduledBatchScheduler` 里加每日汇总的排程（照 `scheduleDigest` 的范式）。**
定位锚点（原样存在）：
```kotlin
    /** v1.9.0: the weekly failure digest's unique work name. */
    private const val UNIQUE_DIGEST_NAME = "failure-digest-weekly"
```
改成（只加一行，其余不动）：
```kotlin
    /** v1.9.0: the weekly failure digest's unique work name. */
    private const val UNIQUE_DIGEST_NAME = "failure-digest-weekly"
    /** F8: the daily author digest's unique work name. */
    private const val UNIQUE_DAILY_DIGEST_NAME = "daily-digest"
```
定位锚点（原样存在）：
```kotlin
    fun cancelDigest(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_DIGEST_NAME)
    }
```
改成（在该函数之后加两个函数，其余不动；`PeriodicWorkRequestBuilder`、`ExistingPeriodicWorkPolicy`、`Constraints`、`NetworkType`、`TimeUnit`、`WorkManager` 均已在该文件 import，直接用）：
```kotlin
    fun cancelDigest(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_DIGEST_NAME)
    }

    /**
     * F8: (re)schedule the daily author digest (every 24 hours,
     * DailyDigestWorker). Mirrors scheduleDigest: UPDATE policy, no
     * initial delay — the first run lands soon after scheduling.
     */
    fun scheduleDailyDigest(context: Context) {
        val request = PeriodicWorkRequestBuilder<DailyDigestWorker>(24, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .addTag("daily-digest")
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_DAILY_DIGEST_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun cancelDailyDigest(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_DAILY_DIGEST_NAME)
    }
```

**改动 2——`app/src/main/java/com/lingguang/toolkit/AuthorRecheck.kt`：汇总排程跟随“作者自动检查”总开关。**
定位锚点（原样存在）：
```kotlin
    /** (Re)schedule every followed author — called when the master switch is turned on. */
    fun scheduleAllEnabled(context: Context) {
        if (!AppSettings.isAutoRecheckEnabled(context)) return
        for (author in FollowedAuthorsStore.load(context)) {
            schedule(context, author)
        }
    }
```
改成（循环之后加一行，其余不动；`ScheduledBatchScheduler` 与 `AuthorRecheck` 同包，不用 import）：
```kotlin
    /** (Re)schedule every followed author — called when the master switch is turned on. */
    fun scheduleAllEnabled(context: Context) {
        if (!AppSettings.isAutoRecheckEnabled(context)) return
        for (author in FollowedAuthorsStore.load(context)) {
            schedule(context, author)
        }
        ScheduledBatchScheduler.scheduleDailyDigest(context)
    }
```
定位锚点（原样存在）：
```kotlin
    fun cancelAll(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag("author-recheck")
    }
```
改成（加一行，其余不动）：
```kotlin
    fun cancelAll(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag("author-recheck")
        ScheduledBatchScheduler.cancelDailyDigest(context)
    }
```

**改动 3——`app/src/main/AndroidManifest.xml`：注册新 Receiver。**
定位锚点（原样存在）：
```xml
        <!-- v1.9.0: failure-alert notification actions ("知道了" /
             "稍后提醒") — explicit PendingIntents from
             ScheduledBatchNotifier, no intent-filter needed. -->
        <receiver
            android:name=".FailureAlertReceiver"
            android:exported="false" />
```
改成（在该块之后加一块，其余不动）：
```xml
        <!-- v1.9.0: failure-alert notification actions ("知道了" /
             "稍后提醒") — explicit PendingIntents from
             ScheduledBatchNotifier, no intent-filter needed. -->
        <receiver
            android:name=".FailureAlertReceiver"
            android:exported="false" />
        <!-- F8: daily-digest notification actions ("全部提取：作者") —
             explicit PendingIntents from DailyDigestNotifier,
             no intent-filter needed. -->
        <receiver
            android:name=".DailyDigestReceiver"
            android:exported="false" />
```

复用的现成方法（不改）：`FollowedAuthorsStore.load(context)`、`FollowedAuthorsStore.updateKnown(context, token, knownIds, nowMillis)`、`Recheck.evaluate(knownIds, fetched): Outcome(newApps, shouldNotify, mergedKnownIds)`、`Extractor.fetchProfile(shareUrlOrToken): ProfileData`、`AuthorRecheck.canPostNotifications(context)`、`ProfileActivity.EXTRA_TOKEN`（`AuthorRecheck.notifyNewApps` 已用同样方式点开进作者主页）、`BatchService.enqueue(context, spec)` + `JobQueue.JobSpec(label, kind = JobQueue.Kind.PROFILE_EXTRACT, input = LinkCleaner.shareUrl(token))`（与 `ProfileActivity.enqueueProfileJob` 的“全部提取”入队方式相同，`PROFILE_EXTRACT` 不走 `AllFilesGate`）。

不改的文件：`AuthorRecheckWorker`（即时通知逻辑一字不动，见 [待用户定] 第 2 条）、`FailureDigestWorker.kt`、`UpdatePromptNotifier.kt`、`ProfileActivity.kt`、`ScheduledBatchWorker` 的 Worker 本体（只改 `ScheduledBatchScheduler`）。

### 3. 新增文件

**新增 1——`core/src/main/java/com/lingguang/toolkit/core/extract/DailyDigest.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit.core.extract

/**
 * F8：每日汇总的纯逻辑（无 Android API，可 JVM 测试）。
 * Worker 逐位作者拉主页、Recheck.evaluate 比出新作、更新 knownIds；
 * 这里只负责把“有新作的作者”拼成一条通知的文本。
 */
data class AuthorDigest(
    val token: String,
    val name: String,
    val newApps: List<ProfileApp>,
)

object DailyDigest {

    /** 一条汇总通知的正文；没有新作时返回 null（Worker 保持静默）。 */
    fun formatDigestText(digests: List<AuthorDigest>): String? {
        val nonEmpty = digests.filter { it.newApps.isNotEmpty() }
        if (nonEmpty.isEmpty()) return null
        return buildString {
            nonEmpty.forEach { d ->
                val names = d.newApps.take(3).mapNotNull { it.appName ?: it.contentId }
                appendLine(
                    "${d.name}：${d.newApps.size} 个新应用" +
                        if (names.isNotEmpty()) "（${names.joinToString("、")}）" else "",
                )
            }
        }.trimEnd()
    }

    fun totalNewApps(digests: List<AuthorDigest>): Int =
        digests.sumOf { it.newApps.size }
}
```

**新增 2——`app/src/main/java/com/lingguang/toolkit/DailyDigestWorker.kt`（完整内容，照搬；Worker + 通知器同文件，照 `ScheduledBatchWorker.kt` 一文件多声明的写法）：**
```kotlin
package com.lingguang.toolkit

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lingguang.toolkit.core.extract.AuthorDigest
import com.lingguang.toolkit.core.extract.DailyDigest
import com.lingguang.toolkit.core.extract.Extractor
import com.lingguang.toolkit.core.extract.Recheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * F8：每日作者新作汇总（24 小时周期，ScheduledBatchScheduler
 * .scheduleDailyDigest 排程，照 FailureDigestWorker 的范式）。
 * 逐位关注作者拉主页，用 core Recheck 比出新作并更新 knownIds；
 * 有新作才发一条汇总通知，没有新作保持静默（与 FailureDigestWorker
 * 的“无事不推”规则相同）。单个作者拉主页失败时跳过该作者，不
 * 中断整轮汇总、不更新该作者的 knownIds。
 */
class DailyDigestWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        if (!AppSettings.isAutoRecheckEnabled(ctx)) return@withContext Result.success()
        val extractor = Extractor(
            client = Extractor.defaultClient(AppSettings.getConcurrency(ctx)),
            progress = {},
        )
        val digests = ArrayList<AuthorDigest>()
        for (author in FollowedAuthorsStore.load(ctx)) {
            val profile = try {
                extractor.fetchProfile(author.token)
            } catch (e: Exception) {
                continue
            }
            val outcome = Recheck.evaluate(author.knownIds, profile.apps)
            FollowedAuthorsStore.updateKnown(
                ctx, author.token, outcome.mergedKnownIds,
                System.currentTimeMillis(),
            )
            if (outcome.newApps.isNotEmpty()) {
                digests.add(
                    AuthorDigest(
                        token = author.token,
                        name = author.nickName?.takeIf { it.isNotBlank() } ?: author.token,
                        newApps = outcome.newApps,
                    ),
                )
            }
        }
        DailyDigestNotifier.notifyDigest(ctx, digests)
        Result.success()
    }
}

object DailyDigestNotifier {

    private const val CHANNEL_ID = "daily_digest"
    private const val CHANNEL_NAME = "每日新作汇总"
    private const val NOTIF_ID = 4001

    /**
     * 只发一条汇总通知：标题是“今日新作：X 位作者共 Y 个新应用”，
     * 正文用 BigTextStyle 列出各作者与新作数，每位作者一个
     * “全部提取：<作者>”动作（点后走 DailyDigestReceiver 入队）。
     * 点开通知：恰好 1 位作者有新作时进该作者主页（与
     * AuthorRecheck.notifyNewApps 相同的 PendingIntent 写法）；
     * 多位作者有新作时不设点击跳转（见 [待用户定] 第 1 条）。
     */
    fun notifyDigest(context: Context, digests: List<AuthorDigest>) {
        val nonEmpty = digests.filter { it.newApps.isNotEmpty() }
        val text = DailyDigest.formatDigestText(nonEmpty) ?: return
        if (!AuthorRecheck.canPostNotifications(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = "每天汇总一次关注作者的新作" },
            )
        }
        val total = DailyDigest.totalNewApps(nonEmpty)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("今日新作：${nonEmpty.size} 位作者共 $total 个新应用")
            .setContentText(text.lines().firstOrNull() ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
        // [待用户定：多位作者有新作时，点开通知去哪] —— 只有恰好
        // 1 位作者时设点击跳转进该作者主页；多位时不设 content intent。
        if (nonEmpty.size == 1) {
            val only = nonEmpty.single()
            val intent = Intent(context, ProfileActivity::class.java).apply {
                putExtra(ProfileActivity.EXTRA_TOKEN, only.token)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                context, only.token.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setContentIntent(pending)
        }
        for (d in nonEmpty) {
            val intent = Intent(context, DailyDigestReceiver::class.java).apply {
                action = DailyDigestReceiver.ACTION_EXTRACT_ALL
                putExtra(DailyDigestReceiver.EXTRA_TOKEN, d.token)
                putExtra(DailyDigestReceiver.EXTRA_NOTIFICATION_ID, NOTIF_ID)
            }
            val pending = PendingIntent.getBroadcast(
                context, ("digest-extract:" + d.token).hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "全部提取：${d.name}", pending)
        }
        nm.notify(NOTIF_ID, builder.build())
    }
}
```

**新增 3——`app/src/main/java/com/lingguang/toolkit/DailyDigestReceiver.kt`（完整内容，照搬；写法照 `FailureAlertReceiver.kt`）：**
```kotlin
package com.lingguang.toolkit

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lingguang.toolkit.core.extract.LinkCleaner
import com.lingguang.toolkit.core.jobs.JobQueue

/**
 * F8：汇总通知上的“全部提取：<作者>”动作。
 * 入队方式与 ProfileActivity.enqueueProfileJob 的“全部提取”相同
 * （Kind.PROFILE_EXTRACT，input = LinkCleaner.shareUrl(token)）；
 * 入队后取消本条汇总通知。
 */
class DailyDigestReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_EXTRACT_ALL = "com.lingguang.toolkit.DAILY_DIGEST_EXTRACT_ALL"
        const val EXTRA_TOKEN = "token"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_EXTRACT_ALL) return
        val token = intent.getStringExtra(EXTRA_TOKEN) ?: return
        val author = FollowedAuthorsStore.load(context).firstOrNull { it.token == token }
        BatchService.enqueue(
            context,
            JobQueue.JobSpec(
                label = "${author?.nickName ?: "作者"}：全部提取",
                kind = JobQueue.Kind.PROFILE_EXTRACT,
                input = LinkCleaner.shareUrl(token),
            ),
        )
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(notificationId)
    }
}
```

**新增 4——JVM 测试 `core/src/test/java/com/lingguang/toolkit/core/extract/DailyDigestTest.kt`（完整内容，照搬；`ProfileApp` 构造写法照 `RecheckTest.kt` 的 `app()` 辅助函数）：**
```kotlin
package com.lingguang.toolkit.core.extract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DailyDigestTest {

    private fun app(id: String, name: String) = ProfileApp(
        index = 1, contentId = id, contentType = "FLASH_APP",
        relatedBizId = null, appName = name, title = name,
        artifactId = null, instanceId = null, version = "1",
        packageUrl = "https://example.invalid/$id", coverImage = null,
        summary = null, createTimeMillis = null, createTimeText = null,
        praiseCount = null, favoriteCount = null, replyCount = null,
        remixCount = null, status = null, coverLocal = null, rawCard = null,
    )

    @Test fun `empty digest is null`() {
        assertNull(DailyDigest.formatDigestText(emptyList()))
        assertNull(DailyDigest.formatDigestText(listOf(
            AuthorDigest(token = "USER_PROFILE-A", name = "甲", newApps = emptyList()),
        )))
    }

    @Test fun `single author lines`() {
        val text = DailyDigest.formatDigestText(listOf(
            AuthorDigest(token = "USER_PROFILE-A", name = "甲",
                newApps = listOf(app("FLASH_APP-1", "应用一"), app("FLASH_APP-2", "应用二"))),
        ))
        assertEquals("甲：2 个新应用（应用一、应用二）", text)
    }

    @Test fun `multi author lines`() {
        val text = DailyDigest.formatDigestText(listOf(
            AuthorDigest(token = "USER_PROFILE-A", name = "甲",
                newApps = listOf(app("FLASH_APP-1", "应用一"))),
            AuthorDigest(token = "USER_PROFILE-B", name = "乙",
                newApps = listOf(app("FLASH_APP-2", "应用二"))),
        ))
        assertEquals("甲：1 个新应用（应用一）\n乙：1 个新应用（应用二）", text)
        assertEquals(2, DailyDigest.totalNewApps(listOf(
            AuthorDigest(token = "USER_PROFILE-A", name = "甲",
                newApps = listOf(app("FLASH_APP-1", "应用一"))),
            AuthorDigest(token = "USER_PROFILE-B", name = "乙",
                newApps = listOf(app("FLASH_APP-2", "应用二"))),
        )))
    }

    @Test fun `app names truncated to three`() {
        val text = DailyDigest.formatDigestText(listOf(
            AuthorDigest(token = "USER_PROFILE-A", name = "甲", newApps = listOf(
                app("FLASH_APP-1", "一"), app("FLASH_APP-2", "二"),
                app("FLASH_APP-3", "三"), app("FLASH_APP-4", "四"),
            )),
        ))
        assertEquals("甲：4 个新应用（一、二、三）", text)
    }
}
```

### 4. 构建与测试命令

1. `cd ~/workspace/lingguang-service-app && ./build.sh`（预期：BUILD SUCCESSFUL）。
2. 本节新增 JVM 测试 4 个（上文新增 4 的 4 个 `@Test` 方法），v1.14.0 基线 330 通过 0 失败，本节落地后总数为 **334**（只计本节单独落在 v1.14.0 基线上的情况；若 F7 同批落地，总数是 330 + 4 + 4 = 338）。
3. `EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 EXPECTED_TEST_TOTAL=334 bash work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>`（预期：14/14 PASS）。

### 5. 验收清单

- [ ] `./build.sh` 输出 BUILD SUCCESSFUL；`EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 EXPECTED_TEST_TOTAL=334 bash work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>` 输出 14/14 PASS。
- [ ] 真机：打开“作者自动检查”总开关后，`adb shell dumpsys jobscheduler | grep daily-digest` 有输出；关闭总开关后无输出。
- [ ] 真机：关注一位当天有新作的作者，24 小时内收到一条标题为“今日新作：1 位作者共 N 个新应用”的通知，正文列出该作者与新作数；点开通知进该作者主页。
- [ ] 真机：点通知上的“全部提取：<作者>”动作，批量队列出现“<作者>：全部提取”任务（`Kind.PROFILE_EXTRACT`），通知随之消失。
- [ ] 真机：没有新作的一天不收到汇总通知（Worker 保持静默）。
- [ ] 红线核对：`grep -rn "clipboard\|ClipboardManager" app/src/main/java/com/lingguang/toolkit/DailyDigestWorker.kt app/src/main/java/com/lingguang/toolkit/DailyDigestReceiver.kt` 无输出；Library / Installed 页签进入逻辑与视觉无变化；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **多位作者有新作时，点开汇总通知去哪**：代码现状是只有恰好 1 位作者时点开进该作者主页，多位时不设点击跳转。候选去向：关注作者列表（`ProfileActivity` 不带 extra 时显示的列表）、新作最多的那位作者主页、新增一个汇总页——由用户定。
2. **汇总是否替代 `AuthorRecheckWorker` 的即时通知**：现状不替代——`AuthorRecheckWorker` 仍在每次检查时立即发“作者 X 发布了 N 个新应用”并更新 `knownIds`；汇总 Worker 后跑时新作已被合并，汇总常常为空。是否改成：即时检查只更新快照、不发通知，新作统一由每日汇总推；还是两者并存。
3. **汇总推送是否需要独立开关**：代码现状是跟随“作者自动检查”总开关（`AppSettings.isAutoRecheckEnabled`），开关关则汇总不跑也不排程；是否另设一个独立开关。
4. **超过 3 位作者有新作时，“全部提取”入口放哪**：通知动作栏通常只显示前 3 个动作，第 4 位起的作者的“全部提取”入口点不到；是否把动作收进汇总页，还是只给前 3 位作者加动作。
5. **汇总推送的发送时间**：代码现状是 24 小时周期、无初始延迟（照 `scheduleDigest` 的范式，首次运行在排程后不久）；是否固定每天某个时刻（例如每天 08:00）推送。
6. **应用启动时是否补排程**：代码现状只在总开关打开时（`AuthorRecheck.scheduleAllEnabled`）排程；升级安装后用户若不开关总开关，汇总一直不排程。是否在应用启动时补一次排程。

---

## F9 预设分享与导入

### 1. 目标

预设能分享成一条链接，别人粘贴链接就能导入，导入时做版本与最低版本校验。

### 2. 改哪几个文件

#### 改动 1——`app/src/main/java/com/lingguang/toolkit/MainActivity.kt`：“更多…”菜单加两项

定位锚点（原样存在，约 765 行，`showPresetPicker` 内）：
```kotlin
.setItems(arrayOf("发现预设…", "从文件导入…", "从链接导入…")) { _, which ->
    when (which) {
        0 -> showPresetDiscovery()
        1 -> pickPresetFile.launch("application/json")
        2 -> showPresetUrlImport()
    }
}
```
改成（只改这一处，其余不动）：
```kotlin
.setItems(arrayOf("发现预设…", "从文件导入…", "从链接导入…", "从分享链接导入…", "分享当前预设为链接…")) { _, which ->
    when (which) {
        0 -> showPresetDiscovery()
        1 -> pickPresetFile.launch("application/json")
        2 -> showPresetUrlImport()
        3 -> showPresetLinkImport()
        4 -> sharePresetAsLink()
    }
}
```

#### 改动 2——同一文件：`showPresetUrlImport` 之后插入两个新函数

定位锚点：`showPresetUrlImport` 函数的闭合大括号之后、`showImportedPresetConfirm` 的注释之前，插入以下两个完整函数（原样粘贴；用到的 `EditText`、`AlertDialog`、`Intent`、`BuildConfig` 均已在文件内 import 或同包可用，不新增 import）：

```kotlin
/** F9：从分享链接导入预设。粘贴链接 → 解出 JSON → PresetGallery.parsePresetFromText
 * → importDecision（同名高版本警告）→ 最低版本校验 → PresetStore.addOrReplace。
 * 最低版本校验复用现成的 PresetIndex.enforceMinVersion（见 PresetIndex.kt），
 * 用一个合成的 IndexEntry（name 取预设名，url 为空串，minVersion 取链接里的值）
 * 承载最低版本；不新造校验方法。 */
private fun showPresetLinkImport() {
    val input = EditText(this).apply {
        hint = "lingguang://preset/v1/…"
        setText("")
    }
    AlertDialog.Builder(this)
        .setTitle("从分享链接导入预设")
        .setMessage("粘贴别人分享的预设链接（以 lingguang://preset/v1/ 开头）。链接里带预设内容和最低版本要求。")
        .setView(input)
        .setPositiveButton("导入") { _, _ ->
            val decoded = com.lingguang.toolkit.core.jobs.PresetLink.decode(input.text.toString())
            if (decoded == null) {
                toast("不是有效的预设分享链接")
                return@setPositiveButton
            }
            val preset = decoded.preset
            val entry = com.lingguang.toolkit.core.jobs.PresetIndex.IndexEntry(
                name = preset.name, url = "", minVersion = decoded.minVersion,
            )
            val enforcement = com.lingguang.toolkit.core.jobs.PresetIndex
                .enforceMinVersion(entry, BuildConfig.VERSION_CODE)
            if (!enforcement.allowed) {
                AlertDialog.Builder(this)
                    .setTitle("预设需要更新的应用")
                    .setMessage("${enforcement.message}\n\n默认不导入这个预设——点「仍要导入」才会继续（导入后可能缺少它用到的功能）。")
                    .setPositiveButton("仍要导入") { _, _ ->
                        showImportedPresetConfirm(preset, entry, minVersionOverride = true)
                    }
                    .setNegativeButton("取消", null)
                    .show()
            } else {
                showImportedPresetConfirm(preset, entry)
            }
        }
        .setNegativeButton("取消", null)
        .show()
}

/** F9：把当前预设分享为一条链接（走系统分享，不写剪贴板、不读剪贴板）。 */
private fun sharePresetAsLink() {
    val link = com.lingguang.toolkit.core.jobs.PresetLink.encode(
        effectivePreset,
        minVersion = BuildConfig.VERSION_CODE,
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "灵光打包预设 ${effectivePreset.name}")
        putExtra(Intent.EXTRA_TEXT, link)
    }
    startActivity(Intent.createChooser(intent, "分享预设链接 ${effectivePreset.name}"))
}
```

说明（不改代码，只说明复用关系，执行者照此理解）：
- `showImportedPresetConfirm(preset, indexEntry, minVersionOverride)` 是现成函数（约 1104 行）：内部先调 `PresetGallery.importDecision(existing, preset)`——同名且已有版本更高时弹“仍要覆盖”警告；无警告时直接进 `applyImportedPreset`，后者用现成的 `PresetDiff.diff` 显示差异、确认后调 `PresetStore.addOrReplace`。F9 不改这两个函数。
- `applyImportedPreset` 里“已越过最低版本要求”的提示行只在 `minVersionOverride && indexEntry != null` 时显示；F9 传入的合成 `entry` 非空，所以越过导入时提示行正常出现。
- 现成的“分享当前预设”按钮（`showPresetPicker` 里 `setPositiveButton("分享当前预设")`，发原始 JSON 文本）**不动**，F9 只新增链接分享入口。

#### 改动 3——不改的文件（明确列出，执行者不要动）

- `core/.../jobs/PresetGallery.kt`：`parsePresetFromText`、`importDecision`、`describe` 复用原样。
- `core/.../jobs/PresetIndex.kt`：`IndexEntry`、`minVersionCheck`、`enforceMinVersion` 复用原样。最低版本校验的现有落点就是这里——`enforceMinVersion(entry, appVersionCode, userOverride = false)`，`allowed == false` 时默认拒绝、`userOverride == true` 时放行并记 `overrideRecorded = true`。
- `app/.../PresetStore.kt`、`app/.../PresetLinkStore.kt`：不动。导入成功后是否把该分享链接存入 `PresetLinkStore`（进“发现预设”列表），见末尾 [待用户定]。

### 3. 新增文件

#### 新增文件 1——`core/src/main/java/com/lingguang/toolkit/core/jobs/PresetLink.kt`（完整内容，照搬）

分享链接格式（新增，由本节定义；此前代码里不存在任何分享链接格式，grep `lingguang://`、`preset://` 无结果）：

```
lingguang://preset/v1/<Base64URL 无填充(UTF-8 JSON)>
```

其中 JSON 是预设的 6 个字段（与 `PackagingPreset.toJson()` 的字段名一致）加一个 `minVersion`（非负整数，缺省为 1）：

```json
{"name":"…","targetSdk":28,"orientation":"PORTRAIT","iconChoice":"COVER","packagePrefix":"com.flashapp","version":1,"minVersion":1}
```

`minVersion` 语义与 `PresetIndex.IndexEntry.minVersion` 一致：链接里的预设要求导入方的应用版本不低于该值。

```kotlin
package com.lingguang.toolkit.core.jobs

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Preset share links (F9) — pure JVM logic, no Android APIs.
 *
 * Link format (NEW, defined by this section — no share-link format
 * existed before; the old share path sends raw preset JSON text via
 * ACTION_SEND from MainActivity.showPresetPicker):
 *   lingguang://preset/v1/<Base64URL without padding (UTF-8 JSON)>
 * The JSON carries the same six fields as PackagingPreset.toJson()
 * plus "minVersion" (non-negative integer, default 1 when absent —
 * same meaning as PresetIndex.IndexEntry.minVersion: the lowest app
 * version the preset is meant for). The preset itself is validated
 * by the SAME codec as every other import path
 * (PresetGallery.parsePresetFromText); minVersion follows the SAME
 * rule as PresetIndex.parse (present-but-wrong-typed or negative
 * is invalid).
 */
object PresetLink {

    const val SCHEME = "lingguang://preset/v1/"

    data class Decoded(
        val preset: PackagingPreset,
        val minVersion: Int,
    )

    /** Encode a preset + its minimum app version into a share link. */
    fun encode(preset: PackagingPreset, minVersion: Int = 1): String {
        val payload = buildJsonObject {
            put("name", preset.name)
            put("targetSdk", preset.targetSdk)
            put("orientation", preset.orientation.name)
            put("iconChoice", preset.iconChoice)
            put("packagePrefix", preset.packagePrefix)
            put("version", preset.version)
            put("minVersion", minVersion.coerceAtLeast(0))
        }
        val b64 = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(payload.toString().toByteArray(Charsets.UTF_8))
        return SCHEME + b64
    }

    /**
     * Decode a pasted share link. Returns null when the text is not
     * a preset share link, the Base64 is bad, the JSON is not a valid
     * preset, or minVersion is present-but-wrong-typed / negative.
     * Leading/trailing whitespace is ignored; when the link is
     * embedded in surrounding text, decoding starts at the first
     * occurrence of the scheme and stops at the first whitespace.
     */
    fun decode(text: String): Decoded? {
        val trimmed = text.trim()
        val start = trimmed.indexOf(SCHEME)
        if (start < 0) return null
        val payload = trimmed.substring(start + SCHEME.length)
            .trim().split(Regex("\\s+")).firstOrNull().orEmpty()
        if (payload.isEmpty()) return null
        val jsonText = runCatching {
            String(Base64.getUrlDecoder().decode(payload), Charsets.UTF_8)
        }.getOrNull() ?: return null
        val obj = runCatching {
            Json.parseToJsonElement(jsonText) as? JsonObject
        }.getOrNull() ?: return null
        val minVersionEl = obj["minVersion"]
        val minVersion = when {
            minVersionEl == null || minVersionEl is JsonNull -> 1
            minVersionEl !is JsonPrimitive || minVersionEl.intOrNull == null ||
                minVersionEl.intOrNull!! < 0 -> return null
            else -> minVersionEl.intOrNull!!
        }
        val preset = PresetGallery.parsePresetFromText(jsonText) ?: return null
        return Decoded(preset, minVersion)
    }
}
```

### 4. 构建与测试命令

依次跑，看到括号里的输出才算过：

1. `cd ~/workspace/lingguang-service-app && ./build.sh`（预期：BUILD SUCCESSFUL，测试 336 通过 0 失败——v1.14.0 基线 330 + 本节新增 6）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/PresetLinkTest.kt`（新文件，内容照搬）：

```kotlin
package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.jobs.PackagingPreset
import com.lingguang.toolkit.core.jobs.PresetLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PresetLinkTest {

    private fun linkOf(jsonText: String): String {
        val b64 = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(jsonText.toByteArray(Charsets.UTF_8))
        return PresetLink.SCHEME + b64
    }

    @Test fun `encode then decode round-trips preset and minVersion`() {
        val preset = PackagingPreset(
            name = "我的横屏",
            targetSdk = 35,
            orientation = ApkPackager.Orientation.LANDSCAPE,
            iconChoice = "CUSTOM",
            packagePrefix = "com.example",
            version = 3,
        )
        val decoded = PresetLink.decode(PresetLink.encode(preset, minVersion = 17))!!
        assertEquals(preset, decoded.preset)
        assertEquals(17, decoded.minVersion)
    }

    @Test fun `raw preset JSON without the scheme is rejected`() {
        val preset = PackagingPreset("默认", 28, ApkPackager.Orientation.PORTRAIT)
        assertNull(PresetLink.decode(preset.toJson().toString()))
    }

    @Test fun `bad Base64 after the scheme is rejected`() {
        assertNull(PresetLink.decode(PresetLink.SCHEME + "!!!not-base64!!!"))
    }

    @Test fun `Base64 of invalid preset JSON is rejected`() {
        assertNull(PresetLink.decode(linkOf("""{"name":"","targetSdk":99}""")))
    }

    @Test fun `minVersion defaults to 1 when absent`() {
        val decoded = PresetLink.decode(
            linkOf("""{"name":"精简","targetSdk":34,"orientation":"PORTRAIT","iconChoice":"COVER","packagePrefix":"com.flashapp","version":2}"""),
        )
        assertNotNull(decoded)
        assertEquals(1, decoded!!.minVersion)
        assertEquals("精简", decoded.preset.name)
    }

    @Test fun `negative minVersion is rejected`() {
        assertNull(
            PresetLink.decode(
                linkOf("""{"name":"精简","targetSdk":34,"orientation":"PORTRAIT","iconChoice":"COVER","packagePrefix":"com.flashapp","version":1,"minVersion":-1}"""),
            ),
        )
    }
}
```

跑 `./build.sh` 后在测试报告里确认以上 6 个方法名出现且通过。
3. 核对命令：`EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 EXPECTED_TEST_TOTAL=336 bash work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>`（预期：14/14 PASS；其中含 `tests total=336 matches EXPECTED_TEST_TOTAL=336` 一行；`<debug-apk>` 等三个参数是 `./build.sh` 产出的三个文件，按 `work/v1.14.0-verify.sh` 头部的用法传入）。

### 5. 验收清单

- [ ] 预设选择页 → “更多…” → 出现“从分享链接导入…”与“分享当前预设为链接…”两项。
- [ ] 点“分享当前预设为链接…”，系统分享框弹出的文本以 `lingguang://preset/v1/` 开头；把该文本粘贴回“从分享链接导入…”，显示预设差异确认框，确认后预设出现在选择列表里。
- [ ] 粘贴一条 `minVersion` 高于当前应用版本的链接（如本机 v1.17.0/versionCode 18 上粘贴 `minVersion` 为 99 的链接），默认弹出“预设需要更新的应用”拦截框；点“仍要导入”才能继续，且确认框里出现“已越过最低版本要求”一行。
- [ ] 粘贴同名、但已有版本更高的预设链接，出现“已有更新的版本 vX，确定用 vY 覆盖吗？”警告；点取消则不覆盖。
- [ ] 粘贴普通预设 JSON 文本（无 `lingguang://preset/v1/` 前缀）、乱码、空文本，均只提示“不是有效的预设分享链接”，不崩溃、不导入。
- [ ] 分享出的链接在另一台装有旧版应用的手机上粘贴导入时，按链接里的 `minVersion` 被拦截（或按该旧版的实际行为提示）。

### 6. [待用户定]

- [待用户定] 分享链接的默认 `minVersion`：本节代码暂定 `BuildConfig.VERSION_CODE`（即分享时本机的应用版本，分享方版本即最低版本）。是否改成固定值 1（不限最低版本）、或由分享方在分享前自选，请用户定；改动只涉及 `sharePresetAsLink` 里 `minVersion = …` 这一行。
- [待用户定] 导入成功后，是否把该分享链接存入 `PresetLinkStore`（进“发现预设”列表，下次一点即导入）？本节暂定不存（导入即完成，不留痕迹）。如要存，在 `applyImportedPreset` 成功分支后加 `PresetLinkStore.add(this, link)`，需把 `link` 文本一路传进 `showImportedPresetConfirm`。

---

## F10 已安装应用更新检测

### 1. 目标

作者页复查发现已安装的打包应用有新版本时，发通知提示，点通知进已安装页，一键更新重装。

### 2. 改哪几个文件

#### 改动 1——`app/src/main/java/com/lingguang/toolkit/AuthorRecheck.kt`：`AuthorRecheckWorker.doWork` 加检查后钩子

触发点定为**复用 `AuthorRecheckWorker` 的检查后钩子**（已读 `doWork` 全文：先 `extractor.fetchProfile(token)` 拿作者页，再 `Recheck.evaluate` 比对新应用、更新已知集合、发新应用通知；F10 的检测挂在同一轮检查的最后，不新增 Worker、不新增定时任务，检测频率与作者检查间隔一致）。

定位锚点（原样存在，`doWork` 末尾）：
```kotlin
        val outcome = Recheck.evaluate(author.knownIds, profile.apps)
        FollowedAuthorsStore.updateKnown(
            applicationContext, token, outcome.mergedKnownIds,
            System.currentTimeMillis(),
        )
        if (outcome.shouldNotify) {
            AuthorRecheck.notifyNewApps(applicationContext, author, outcome.newApps)
        }
        Result.success()
```
改成（只在 `if (outcome.shouldNotify) { ... }` 之后、`Result.success()` 之前插 3 行，其余不动）：
```kotlin
        val outcome = Recheck.evaluate(author.knownIds, profile.apps)
        FollowedAuthorsStore.updateKnown(
            applicationContext, token, outcome.mergedKnownIds,
            System.currentTimeMillis(),
        )
        if (outcome.shouldNotify) {
            AuthorRecheck.notifyNewApps(applicationContext, author, outcome.newApps)
        }
        // F10：作者页有新版本时，检查已安装应用是否可更新（本地 bundle 能打出新版才提示）。
        InstalledUpdatePrompt.checkAndNotify(applicationContext, profile.apps)
        Result.success()
```

说明：`profile.apps` 是 `List<ProfileApp>`；`ProfileApp.version` 是作者页卡片上的版本字符串（`core/.../extract/Models.kt` 的 `ProfileApp` data class 有 `val version: String?` 字段）。版本比较用现成的 `PackageNaming.versionFromMeta(ProfileApp.version)` 取 versionCode（`version "33" -> (33, "1.0.33")`；非数字返回 `(1, "1.0")`），与已安装的 versionCode 比大小。

#### 改动 2——`app/src/main/java/com/lingguang/toolkit/LibraryActivity.kt`：把私有的证书比对抽成可复用的新文件

定位锚点（原样存在，约 1401 行）：
```kotlin
    /** v1.3.0: the installed app's signing cert vs the toolkit's own
     * on-device key. A mismatch means Android will refuse the update
     * (INSTALL_FAILED_UPDATE_INCOMPATIBLE) — the user must uninstall
     * first. True = mismatch, false = same key (or not checkable). */
    private fun installedCertMismatch(pkg: String): Boolean {
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull() ?: return false
        val installedCerts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.map { it.toByteArray() }
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.map { it.toByteArray() }
        } ?: return false
        val ownCert = runCatching {
            Signing.loadOrCreateKeystore(
                File(filesDir, "keystore.p12"),
                "lingguang-toolkit".toCharArray(),
            ).certificates.firstOrNull()?.encoded
        }.getOrNull() ?: return false
        val ownSha = sha256Hex(ownCert)
        return installedCerts.none { sha256Hex(it) == ownSha }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
```
改成（只把这两个函数替换为一行委托，行为、文案、调用点全不动；`sha256Hex` 在本文件内只被 `installedCertMismatch` 用到，grep 全文件仅 1422、1423 两处引用，移走后无残留引用）：
```kotlin
    /** v1.3.0: the installed app's signing cert vs the toolkit's own
     * on-device key. Implementation moved to CertCheck (F10) so the
     * author-recheck worker can use the same check; behaviour unchanged. */
    private fun installedCertMismatch(pkg: String): Boolean =
        CertCheck.installedCertMismatch(this, pkg)
```
注意：本改动只搬运私有辅助函数，不改 Library / Installed 页的进入逻辑与整体视觉。

#### 改动 3——不改的文件（明确列出，执行者不要动）

- `app/.../UpdatePromptNotifier.kt`：`notifyIfInstalled(context, packageNames: List<String>): Int` 复用原样——内部已判断 `AppSettings.isUpdatePromptsEnabled`、已安装数、通知权限；通知点开进 `LibraryActivity`（`EXTRA_OPEN_INSTALLED_TAB = true`，该常量在 `LibraryActivity` 约 79 行）。F10 只把“可更新的包名”传进去，不改通知文案与通道。
- `app/.../LibraryActivity.kt` 的其余部分：`installedAppsAndBundles()`、`computeUpdatePlan()`、`onInstalledUpdate(pkg)`、`enqueueUpdate(update)`、`startReinstall(pkg, installedVersionCode)`、`newestBundleRef(pkg)` 全部复用原样。一键更新走现有分发：`onInstalledUpdate` 里有 `UpdatePlan` 就 `enqueueUpdate`，否则走 `startReinstall`（证书不一致分支，含“卸载会清除该应用的数据，无法恢复”确认框与卸载→安装链）。F10 不另写安装流程。
- `core/.../extract/Recheck.kt`：`Recheck.evaluate(knownIds, fetched)` 不动；F10 不用它判断版本新旧（它只比 contentId 新旧），版本比较另走 `InstalledUpdateCheck.detect`。
- `core/.../library/UpdateAll.kt`、`core/.../library/ReinstallPlan.kt`、`core/.../library/BundleLibrary.kt`、`core/.../extract/PackageNaming.kt`、`core/.../extract/MetaJson.kt`：不动，只调用。

### 3. 新增文件

#### 新增文件 1——`core/src/main/java/com/lingguang/toolkit/core/library/InstalledUpdateCheck.kt`（完整内容，照搬）

```kotlin
package com.lingguang.toolkit.core.library

/**
 * Installed-app update detection from an author's page (F10) — pure
 * logic, no Android APIs, so the rule is unit-testable.
 *
 * Inputs: the author-page versions just fetched ([AuthorVersion],
 * package name + versionCode from PackageNaming.versionFromMeta
 * (ProfileApp.version)), the installed apps, and the local bundle
 * refs (same two lists LibraryActivity.installedAppsAndBundles()
 * builds). A package is reported ONLY when all three hold:
 *   1. the author page has a HIGHER versionCode than the installed one;
 *   2. a local bundle can actually deliver a newer build — the
 *      newest local bundle's versionCode is higher than the installed
 *      one (UpdateAll.plan covers cert-matching apps; ReinstallPlan
 *      .planAll covers cert-mismatch apps, but ReinstallPlan.plan
 *      plans a reinstall even for a stale bundle — resolved code
 *      installed+1 — so the bundle-newer filter below is applied
 *      explicitly and is what keeps a stale local bundle from
 *      triggering a "new version" prompt);
 *   3. the package is installed on this phone.
 * Cert-mismatch apps are included (they surface through
 * ReinstallPlan.planAll and, on tap, go through LibraryActivity
 * .onInstalledUpdate → startReinstall, the existing uninstall →
 * install chain — no new install flow is written here).
 */
object InstalledUpdateCheck {

    /** One author-page app, already resolved to its package name. */
    data class AuthorVersion(
        val packageName: String,
        val versionCode: Int,
    )

    /** Package names with an author-page update that can be installed now. Sorted, distinct. */
    fun detect(
        authorVersions: List<AuthorVersion>,
        installed: List<UpdateAll.InstalledApp>,
        bundles: List<UpdateAll.BundleRef>,
    ): List<String> {
        val installedByPackage = installed.associateBy { it.packageName }
        val newestBundleCode = bundles
            .groupBy { it.packageName }
            .mapValues { (_, refs) -> refs.maxOf { it.bundleVersionCode } }
        val plannable = UpdateAll.plan(installed, bundles).updates
            .map { it.packageName }.toSet() +
            ReinstallPlan.planAll(installed, bundles).plans
                .map { it.packageName }.toSet()
        return authorVersions
            .filter { av ->
                val inst = installedByPackage[av.packageName] ?: return@filter false
                val bundleCode = newestBundleCode[av.packageName] ?: return@filter false
                av.versionCode > inst.versionCode &&
                    bundleCode > inst.versionCode &&
                    av.packageName in plannable
            }
            .map { it.packageName }
            .distinct()
            .sorted()
    }
}
```

#### 新增文件 2——`app/src/main/java/com/lingguang/toolkit/CertCheck.kt`（完整内容，照搬）

从 `LibraryActivity` 原样搬出的证书比对（函数体逐字照搬，只把 `packageManager` / `filesDir` 改成经 `context` 取）：

```kotlin
package com.lingguang.toolkit

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.lingguang.toolkit.core.apk.Signing
import java.io.File
import java.security.MessageDigest

/**
 * Installed-app signing-cert check (moved verbatim from
 * LibraryActivity.installedCertMismatch, F10 — so the
 * author-recheck worker can use the same check without duplicating
 * it). A mismatch means Android will refuse the update
 * (INSTALL_FAILED_UPDATE_INCOMPATIBLE) — the user must uninstall
 * first. True = mismatch, false = same key (or not checkable).
 */
object CertCheck {

    fun installedCertMismatch(context: Context, pkg: String): Boolean {
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull() ?: return false
        val installedCerts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.map { it.toByteArray() }
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.map { it.toByteArray() }
        } ?: return false
        val ownCert = runCatching {
            Signing.loadOrCreateKeystore(
                File(context.filesDir, "keystore.p12"),
                "lingguang-toolkit".toCharArray(),
            ).certificates.firstOrNull()?.encoded
        }.getOrNull() ?: return false
        val ownSha = sha256Hex(ownCert)
        return installedCerts.none { sha256Hex(it) == ownSha }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
```

#### 新增文件 3——`app/src/main/java/com/lingguang/toolkit/InstalledUpdatePrompt.kt`（完整内容，照搬）

把作者页应用解析成包名、组装 `detect` 的输入、复用 `UpdatePromptNotifier` 发提示。包名解析规则（与 `LibraryActivity.installedAppsAndBundles()` 的候选集逐字一致）：

```kotlin
package com.lingguang.toolkit

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat
import com.lingguang.toolkit.core.extract.MetaJson
import com.lingguang.toolkit.core.extract.PackageNaming
import com.lingguang.toolkit.core.extract.ProfileApp
import com.lingguang.toolkit.core.library.BundleLibrary
import com.lingguang.toolkit.core.library.InstalledUpdateCheck
import com.lingguang.toolkit.core.library.UpdateAll
import java.io.File

/**
 * Author-page → installed-update prompt (F10). Called from
 * AuthorRecheckWorker.doWork after the new-app check. No new install
 * flow: the notification reuses UpdatePromptNotifier (opens the
 * library's 已安装 tab), and the one-tap update there reuses
 * LibraryActivity.onInstalledUpdate → enqueueUpdate / startReinstall.
 */
object InstalledUpdatePrompt {

    /**
     * Check the fetched author-page apps against the installed apps
     * and local bundles; notify when at least one installed app has
     * an author-page update that a local bundle can deliver.
     * Returns the number UpdatePromptNotifier reported (0 = nothing posted).
     */
    fun checkAndNotify(context: Context, fetched: List<ProfileApp>): Int {
        val bundlesDir = File(context.filesDir, "bundles")
        val presetPrefix = PresetStore.active(context).packagePrefix
        // Same bundle refs as LibraryActivity.installedAppsAndBundles().
        val bundleRefs = BundleLibrary.scanBundles(bundlesDir).flatMap { info ->
            val meta = MetaJson.read(info.dir)
            val (code, _) = PackageNaming.versionFromMeta(meta?.version ?: info.version)
            val candidates = setOf(
                "$presetPrefix.${info.name}",
                PackageNaming.packageFor(info.name, 0),
                "com.flashapp.${info.name}",
            )
            candidates.map { pkg ->
                UpdateAll.BundleRef(pkg, code, info.dir.absolutePath)
            }
        }
        // Same installed-apps list as LibraryActivity.installedAppsAndBundles()
        // (Package visibility: getInstalledPackages only returns packages
        // visible through the manifest <queries> — v1.14.0 declares an
        // intent query (MAIN + LAUNCHER), so launchable com.flashapp.*
        // apps qualify. Do NOT switch to QUERY_ALL_PACKAGES.)
        @Suppress("DEPRECATION")
        val installed = context.packageManager.getInstalledPackages(0)
            .filter { it.packageName.startsWith("com.flashapp.") }
            .map { info ->
                UpdateAll.InstalledApp(
                    packageName = info.packageName,
                    versionCode = PackageInfoCompat.getLongVersionCode(info).toInt(),
                    certMatches = !CertCheck.installedCertMismatch(context, info.packageName),
                )
            }
        val installedNames = installed.map { it.packageName }.toSet()
        val authorVersions = fetched.mapNotNull { app ->
            val versionText = app.version
            // [待用户定] version 为空/非数字时的处理（本节暂定：跳过该应用，见 F10 末尾）。
            if (versionText.isNullOrBlank()) return@mapNotNull null
            val (code, _) = PackageNaming.versionFromMeta(versionText)
            val pkg = resolvePackage(app, bundlesDir, presetPrefix, installedNames)
                ?: return@mapNotNull null
            InstalledUpdateCheck.AuthorVersion(pkg, code)
        }
        val updatable = InstalledUpdateCheck.detect(authorVersions, installed, bundleRefs)
        if (updatable.isEmpty()) return 0
        return UpdatePromptNotifier.notifyIfInstalled(context, updatable)
    }

    /**
     * Resolve one author-page app to the installed package name, or
     * null when it is not installed. Prefer the contentId → local
     * bundle match (MetaJson.findByContentId); without a contentId,
     * fall back to the name-derived segment. Among the candidate
     * package names (same set as installedAppsAndBundles), take the
     * first one that is actually installed.
     */
    private fun resolvePackage(
        app: ProfileApp,
        bundlesDir: File,
        presetPrefix: String,
        installedNames: Set<String>,
    ): String? {
        val segment: String? = app.contentId
            ?.let { MetaJson.findByContentId(bundlesDir, it) }
            ?.let { BundleLibrary.splitName(it.name).first }
            ?: PackageNaming.deriveSegment(app.appName)
        if (segment.isNullOrBlank()) return null
        val candidates = listOf(
            "$presetPrefix.$segment",
            PackageNaming.packageFor(segment, 0),
            "com.flashapp.$segment",
        )
        return candidates.firstOrNull { it in installedNames }
    }
}
```

### 4. 构建与测试命令

依次跑，看到括号里的输出才算过：

1. `cd ~/workspace/lingguang-service-app && ./build.sh`（预期：BUILD SUCCESSFUL，测试 341 通过 0 失败——v1.14.0 基线 330 + F9 新增 6 + 本节新增 5；若 F10 单独合入而不合 F9，预期 335 通过 0 失败）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/InstalledUpdateCheckTest.kt`（新文件，内容照搬；只测 core 的 `detect`，不碰 Android API；`dirPath` 填任意占位路径，`detect` 不读文件系统）：

```kotlin
package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.library.InstalledUpdateCheck
import com.lingguang.toolkit.core.library.UpdateAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InstalledUpdateCheckTest {

    private fun installed(pkg: String, code: Int, cert: Boolean = true) =
        UpdateAll.InstalledApp(pkg, code, cert)

    private fun bundle(pkg: String, code: Int) =
        UpdateAll.BundleRef(pkg, code, "/tmp/bundle-$pkg")

    @Test fun `author newer and bundle newer is detected`() {
        val found = InstalledUpdateCheck.detect(
            listOf(InstalledUpdateCheck.AuthorVersion("com.flashapp.meizhuangdian", 34)),
            listOf(installed("com.flashapp.meizhuangdian", 33)),
            listOf(bundle("com.flashapp.meizhuangdian", 34)),
        )
        assertEquals(listOf("com.flashapp.meizhuangdian"), found)
    }

    @Test fun `author newer but bundle stale is not detected`() {
        val found = InstalledUpdateCheck.detect(
            listOf(InstalledUpdateCheck.AuthorVersion("com.flashapp.meizhuangdian", 34)),
            listOf(installed("com.flashapp.meizhuangdian", 33)),
            listOf(bundle("com.flashapp.meizhuangdian", 33)),
        )
        assertTrue(found.isEmpty())
    }

    @Test fun `author same version is not detected`() {
        val found = InstalledUpdateCheck.detect(
            listOf(InstalledUpdateCheck.AuthorVersion("com.flashapp.meizhuangdian", 33)),
            listOf(installed("com.flashapp.meizhuangdian", 33)),
            listOf(bundle("com.flashapp.meizhuangdian", 34)),
        )
        assertTrue(found.isEmpty())
    }

    @Test fun `cert mismatch with newer bundle is detected for reinstall`() {
        val found = InstalledUpdateCheck.detect(
            listOf(InstalledUpdateCheck.AuthorVersion("com.flashapp.meizhuangdian", 34)),
            listOf(installed("com.flashapp.meizhuangdian", 33, cert = false)),
            listOf(bundle("com.flashapp.meizhuangdian", 34)),
        )
        assertEquals(listOf("com.flashapp.meizhuangdian"), found)
    }

    @Test fun `app not installed is not detected`() {
        val found = InstalledUpdateCheck.detect(
            listOf(InstalledUpdateCheck.AuthorVersion("com.flashapp.meizhuangdian", 34)),
            emptyList(),
            listOf(bundle("com.flashapp.meizhuangdian", 34)),
        )
        assertTrue(found.isEmpty())
    }
}
```

跑 `./build.sh` 后在测试报告里确认以上 5 个方法名出现且通过。
3. 核对命令：`EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 EXPECTED_TEST_TOTAL=341 bash work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>`（预期：14/14 PASS；其中含 `tests total=341 matches EXPECTED_TEST_TOTAL=341` 一行；F10 单独合入时改用 `EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 EXPECTED_TEST_TOTAL=335`；三个 apk/zip 参数是 `./build.sh` 的产物，按 `work/v1.14.0-verify.sh` 头部的用法传入）。

### 5. 验收清单

- [ ] 手机上装一个已打包应用（如 `com.flashapp.meizhuangdian` v33），本地 `bundles/` 里有该应用 v34 的包目录；作者复查跑完一轮后，收到“N 个应用可更新”通知（通知权限已允许；权限未允许时不发通知，只在已安装页徽标里体现——沿用 `UpdatePromptNotifier` 的现有降级行为）。
- [ ] 点通知，进素材库已安装页，对应应用行显示可更新；点“更新”，走现有打包队列，打包好后安装新版；安装后版本号变为 v34。
- [ ] 作者页版本与已安装相同、或本地 bundle 仍是旧版时，复查后不发通知。
- [ ] 证书不一致的应用（签名与本机打包密钥不同）：作者页有新版且本地有新 bundle 时，通知照常发；点进已安装页点“更新”，走现有 `startReinstall` 分支——先弹“卸载会清除该应用的数据，无法恢复”确认框，确认后打包→卸载→安装；旧应用数据被清除（按现有行为，不新写提示）。
- [ ] 作者页无新应用、复查本身失败重试时，`doWork` 的原有行为不变（`Recheck.evaluate` 仍更新已知集合；网络失败仍 `Result.retry()`，非法 token 仍 `Result.failure()`）。
- [ ] `LibraryActivity` 的已安装列表、更新按钮、徽标计数在改动前后一致（`installedCertMismatch` 只是搬运，行为不变）。

### 6. [待用户定]

- [待用户定] 作者页有新版本、但本地 bundle 仍是旧版时怎么办：本节 `detect` 暂定**不提示**（本地打不出新版，提示了也点不出更新）。备选：提示“作者发布了新版，去重新提取”并跳转提取页；或复查时自动把该应用排队重新提取。请用户定；改动只涉及 `InstalledUpdateCheck.detect` 的第 2 条判断与 `InstalledUpdatePrompt` 的提示分支。
- [待用户定] `ProfileApp.version` 为空或非数字时的处理：本节代码暂定**跳过该应用**（`versionFromMeta` 对非数字返回 versionCode 1，直接比较会误判为“无更新”或在旧版上误判，本节选择不猜、直接跳过）。备选：按 `versionFromMeta` 的返回值 1 参与比较。请用户定；改动只涉及 `InstalledUpdatePrompt.checkAndNotify` 里 `versionText.isNullOrBlank()` 的分支。

---

## F11 提取产物校验与一键修复

### 1. 目标

提取完成后对应用包目录出一份完整性报告（缺失 / 0 字节 / 大小不符的文件清单 + 封面是否缺失），一键把缺失文件重新下载回来，修完后对已打包的 APK 再跑一遍 IntegrityCheck.verify + ApkVerifier.verify 并出报告。

### 2. 改哪几个文件

不碰范围：不改 Library / Installed 页的进入逻辑，不改任何页面的整体视觉与排版，不写退出记录器，不读剪贴板。`LibraryActivity.verifyOutput()`（v1.9.0 已有、无 UI 入口）本节一个字不动。

**改动 1——`core/src/main/java/com/lingguang/toolkit/core/extract/Extractor.kt`：提取结束时写期望文件清单 `_files.json`。**

定位锚点（原样存在，`extractInternal()` 末尾）：
```kotlin
        saveState()
        writeCoverage(threads)
        val report = BundleFinishing.buildReport(outDir, meta, structure, downloadedCount, downloadedBytes, skippedCount, sniffed, sniffFailed)
        File(outDir, "提取报告.md").writeText(report, Charsets.UTF_8)
```
改成（只在 `writeText` 之后加一行，其余不动）：
```kotlin
        saveState()
        writeCoverage(threads)
        val report = BundleFinishing.buildReport(outDir, meta, structure, downloadedCount, downloadedBytes, skippedCount, sniffed, sniffFailed)
        File(outDir, "提取报告.md").writeText(report, Charsets.UTF_8)
        writeFilesManifest()
```
注意：`writeFilesManifest()` 必须放在 `提取报告.md` 写完之后调——清单里的“本地生成文件”要记 `提取报告.md` 在内，它在这行之前还不存在。

定位锚点（原样存在，同一文件内 `writeCoverage()` 函数之后），插入以下两个新函数（原样粘贴）：

```kotlin
    /**
     * F11：写期望文件清单 _files.json。
     * 清单来源是 [state]（url → StateEntry(dest 相对路径, size)）：它是本轮
     * 每一笔下载/嗅探成功后由 download()/sniffDownload() 写入的权威记录，
     * 断点续跑时 loadState() 会先从 .extract_state.json 把它补全。
     * 注意：不要用 destToUrl——它只在 loadState() 里填充，新鲜提取一轮
     * 跑下来它是空的（dl() 只写 downloaded，不写 destToUrl）。清单的
     * “相对路径→源 URL→期望字节数”三项，全部从 state 取。
     * 本地生成文件（index.html 等）不在 state 里，只记“写清单时在磁盘上
     * 存在”的名字，校验时只查存在性，不比大小。
     */
    private fun writeFilesManifest() {
        val entries = synchronized(state) {
            state.entries.map { (url, e) ->
                BundleIntegrity.ManifestEntry(e.dest, url, e.size)
            }
        }
        val generated = listOf("index.html", "index-original.html", "_meta.json", "提取报告.md", "_coverage.json")
            .filter { File(outDir, it).isFile }
        BundleIntegrity.writeManifest(outDir, entries, generated)
    }

    /**
     * F11：一键修复——按 _files.json 把缺失 / 0 字节 / 大小不符的文件重新下载回来。
     * 复用私有的 download(url, dest)，不要另写下载逻辑：缺失文件直接拉取；
     * 0 字节文件走 httpGetBytes 覆盖写；大小不符的文件先删掉再下（否则
     * download() 的“本地大小等于远端大小就跳过”分支会把它当已下载跳过）。
     * 每下一完一个文件都比一次实际长度与期望字节数，不符的删掉并记为未修复。
     * 失败的文件不抛异常，收进 RepairResult.stillMissing；修完调 saveState() 落盘。
     * 调用前必须先 loadState()（.extract_state.json 是 download() 的跳过/重下判断依据）。
     * 在后台线程调，不要在主线程调（有网络 I/O）。
     */
    fun repairMissing(bundleDir: File): BundleIntegrity.RepairResult {
        val manifest = BundleIntegrity.readManifest(bundleDir)
            ?: throw IllegalStateException("该包没有 _files.json（F11 之前提取的旧包），无法校验修复")
        outDir = bundleDir
        bundleDir.mkdirs()
        loadState()
        val report = BundleIntegrity.verifyBundle(bundleDir)
            ?: throw IllegalStateException("该包没有 _files.json（F11 之前提取的旧包），无法校验修复")
        val repaired = ArrayList<String>()
        val still = ArrayList<BundleIntegrity.Problem>()
        val reasons = LinkedHashMap<String, String>()
        for (problem in report.problems) {
            val entry = manifest.entries.firstOrNull { it.relPath == problem.relPath } ?: continue
            val dest = File(bundleDir, entry.relPath)
            if (dest.exists() && problem.kind == BundleIntegrity.ProblemKind.SIZE_MISMATCH) {
                dest.delete()
            }
            val ok = runCatching { download(entry.url, dest) }.getOrDefault(false)
            if (ok && dest.isFile && dest.length() == entry.expectedSize) {
                repaired.add(entry.relPath)
            } else {
                if (ok && dest.isFile && dest.length() != entry.expectedSize) {
                    dest.delete()
                }
                still.add(problem)
                reasons[entry.relPath] =
                    "重新下载失败或大小仍不符（本地 ${if (dest.isFile) dest.length() else "缺失"} / 期望 ${entry.expectedSize}）"
            }
        }
        saveState()
        return BundleIntegrity.RepairResult(repaired, still, reasons)
    }
```
两层校验写清楚：应用包目录层是新增的文件级校验（`BundleIntegrity.verifyBundle`，拿 `_files.json` 逐项比对磁盘）；已打包 APK 层复用 `IntegrityCheck.verify(apk: File)`（入参是 APK 文件，不是应用包目录）+ `ApkVerifier.verify(apk, …)`（内部已调 `IntegrityCheck.verify`，见 `ApkVerifier.kt` 的 `val verified = runCatching { IntegrityCheck.verify(apk) }.getOrNull()`，但按本节要求两者仍显式各调一次、两份报告都展示）。

**改动 2——`app/src/main/java/com/lingguang/toolkit/BatchService.kt`：单链提取完成后在任务日志里写一行完整性摘要。**

定位锚点（原样存在，`runExtract()` 内）：
```kotlin
        val result = ex.extract(meta, outDir, threads = AppSettings.getConcurrency(this))
        log(job, "提取完成：${result.fileCount} 个文件，${result.totalBytes / 1024} KB，" +
            "耗时 ${result.phaseMillis}，下载 ${result.downloaded} 个")
```
改成（只在 `log` 之后加一段，其余不动；并在文件顶部 import 区、`import com.lingguang.toolkit.core.extract.Extractor` 之前加一行 `import com.lingguang.toolkit.core.extract.BundleIntegrity`）：
```kotlin
        val result = ex.extract(meta, outDir, threads = AppSettings.getConcurrency(this))
        log(job, "提取完成：${result.fileCount} 个文件，${result.totalBytes / 1024} KB，" +
            "耗时 ${result.phaseMillis}，下载 ${result.downloaded} 个")
        // F11：完整性摘要进任务日志（verifyBundle 返回 null = 旧包无清单，不记）。
        BundleIntegrity.verifyBundle(outDir)?.let { integrity ->
            log(job, "完整性：${integrity.summaryLine()}")
        }
```
注意：`runProfileExtract()` 不走 `runExtract()`，作者主页批量提取时每个应用不逐个出完整性行——清单本身照写（`writeFilesManifest()` 在 `extractInternal()` 里，两条提取路径共用），缺的是日志行，见第 6 节 [待用户定]。

### 3. 新增文件

**新增 1——`core/src/main/java/com/lingguang/toolkit/core/extract/BundleIntegrity.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit.core.extract

import com.lingguang.toolkit.core.apk.ApkPackager
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 提取产物完整性校验（F11）——纯 JVM，不碰 Android API。
 *
 * 两层分工：
 *  - 应用包目录层（本文件）：提取时 [Extractor] 把期望写进 _files.json，
 *    校验时拿清单逐项比对磁盘。清单只含下载/嗅探来的资产（相对路径→源 URL→
 *    期望字节数）；本地生成文件（index.html、_meta.json、提取报告.md 等）
 *    只记名字，校验时只查存在性。
 *  - 已打包 APK 层（不在本文件）：对 APK 文件调 IntegrityCheck.verify +
 *    ApkVerifier.verify，见 BundleIntegrityActivity。
 */
object BundleIntegrity {

    /** 清单里的一条：包内相对路径、源 URL、期望字节数。 */
    data class ManifestEntry(val relPath: String, val url: String, val expectedSize: Long)

    /** _files.json 的内容：资产条目 + 写清单时在磁盘上的本地生成文件名。 */
    data class Manifest(val entries: List<ManifestEntry>, val generatedFiles: List<String>)

    enum class ProblemKind { MISSING, ZERO_BYTE, SIZE_MISMATCH }

    data class Problem(
        val relPath: String,
        val url: String?,
        val kind: ProblemKind,
        val localSize: Long?,
        val expectedSize: Long?,
    ) {
        fun describe(): String = when (kind) {
            ProblemKind.MISSING -> "$relPath 缺失（期望 $expectedSize 字节）"
            ProblemKind.ZERO_BYTE -> "$relPath 是 0 字节文件（期望 $expectedSize 字节）"
            ProblemKind.SIZE_MISMATCH -> "$relPath 大小不符（本地 $localSize / 期望 $expectedSize）"
        }
    }

    data class Report(
        val bundleName: String,
        val total: Int,
        val problems: List<Problem>,
        val generatedMissing: List<String>,
        val coverMissing: Boolean,
    ) {
        val ok: Boolean get() = problems.isEmpty() && generatedMissing.isEmpty()
        fun summaryLine(): String = buildString {
            append("共 $total 个文件")
            if (problems.isEmpty() && generatedMissing.isEmpty()) {
                append("，全部完整")
            } else {
                if (problems.isNotEmpty()) append("，${problems.size} 个有问题")
                if (generatedMissing.isNotEmpty()) append("，本地生成文件缺失 ${generatedMissing.size} 个")
            }
            if (coverMissing) append("，封面缺失")
        }

        /** 可分享的中文报告全文。 */
        fun formatText(): String = buildString {
            appendLine("灵光打包 · 提取完整性报告：$bundleName")
            appendLine(summaryLine())
            for (p in problems) appendLine("✗ ${p.describe()}")
            for (g in generatedMissing) appendLine("✗ 本地生成文件缺失：$g")
            if (coverMissing) appendLine("✗ 封面缺失（找不到 image.jpg / assets/cover.jpg）")
            appendLine(if (ok) "结论：产物完整。" else "结论：产物不完整，点“重新下载缺失文件”修复。")
        }
    }

    data class RepairResult(
        val repaired: List<String>,
        val stillMissing: List<Problem>,
        val failedReasons: Map<String, String>,
    ) {
        fun summaryLine(): String = buildString {
            append("修好 ${repaired.size} 个")
            if (stillMissing.isNotEmpty()) append("，仍有 ${stillMissing.size} 个未修复")
        }
    }

    /** _files.json 文件名（包目录根目录下）。 */
    const val MANIFEST_NAME = "_files.json"

    fun writeManifest(bundleDir: File, entries: List<ManifestEntry>, generatedFiles: List<String>) {
        val obj = buildJsonObject {
            put("version", 1)
            put("files", buildJsonObject {
                for (e in entries.sortedBy { it.relPath }) {
                    put(e.relPath, buildJsonObject {
                        put("url", e.url)
                        put("size", e.expectedSize)
                    })
                }
            })
            put("generated", buildJsonArray {
                for (g in generatedFiles.sorted()) add(JsonPrimitive(g))
            })
        }
        File(bundleDir, MANIFEST_NAME).writeText(
            Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), obj),
            Charsets.UTF_8,
        )
    }

    /** 读不到 _files.json（F11 之前提取的旧包）或解析失败时返回 null。 */
    fun readManifest(bundleDir: File): Manifest? {
        val f = File(bundleDir, MANIFEST_NAME)
        if (!f.isFile) return null
        return runCatching {
            val obj = Json.parseToJsonElement(f.readText(Charsets.UTF_8)).jsonObject
            val filesObj = obj["files"]?.jsonObject ?: return null
            val entries = filesObj.entries.map { (rel, v) ->
                val o = v.jsonObject
                ManifestEntry(
                    relPath = rel,
                    url = o["url"]?.jsonPrimitive?.contentOrNull ?: "",
                    expectedSize = o["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                )
            }
            val generated = obj["generated"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
            Manifest(entries, generated)
        }.getOrNull()
    }

    /**
     * 拿清单逐项比对磁盘。缺失 / 0 字节 / 大小不符的列出来；本地生成文件只查
     * 存在性；封面用 ApkPackager.findCover(bundleDir) 判（返回 null 即缺失；
     * 找封面的顺序已核实：image.jpg → assets/cover.jpg → assets/ 下最大的图片）。
     * 没有 _files.json 时返回 null（调用方提示“旧包无法校验”，不要当成“完整”）。
     */
    fun verifyBundle(bundleDir: File): Report? {
        val manifest = readManifest(bundleDir) ?: return null
        val problems = ArrayList<Problem>()
        for (e in manifest.entries) {
            val f = File(bundleDir, e.relPath)
            when {
                !f.isFile -> problems.add(
                    Problem(e.relPath, e.url, ProblemKind.MISSING, null, e.expectedSize)
                )
                f.length() == 0L -> problems.add(
                    Problem(e.relPath, e.url, ProblemKind.ZERO_BYTE, 0L, e.expectedSize)
                )
                f.length() != e.expectedSize -> problems.add(
                    Problem(e.relPath, e.url, ProblemKind.SIZE_MISMATCH, f.length(), e.expectedSize)
                )
            }
        }
        val generatedMissing = manifest.generatedFiles.filter { !File(bundleDir, it).isFile }
        val coverMissing = ApkPackager.findCover(bundleDir) == null
        return Report(bundleDir.name, manifest.entries.size, problems, generatedMissing, coverMissing)
    }
}
```

**新增 2——`app/src/main/java/com/lingguang/toolkit/BundleIntegrityActivity.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.lingguang.toolkit.UiKit.simpleScreen
import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.apk.ApkVerifier
import com.lingguang.toolkit.core.apk.IntegrityCheck
import com.lingguang.toolkit.core.extract.BundleIntegrity
import com.lingguang.toolkit.core.extract.Extractor
import java.io.File

/**
 * 提取产物完整性报告页（F11）。
 *
 * 入口：[待用户定]——本页完整写好，只差一行 startActivity 接线（从哪一页、
 * 哪个按钮进，见第 6 节）。启动时传 EXTRA_BUNDLE_DIR（包目录绝对路径，
 * 必填）；EXTRA_APK_PATH（已打包 APK 绝对路径，选填——传了才跑 APK 层再验，
 * 没传只出包目录层报告）。
 *
 * 封面说明：CoverLoader.load(url: String?, imageView: ImageView) 只接远程
 * URL，本地封面文件传不进去，所以这里不用它——本地封面用
 * BitmapFactory.decodeFile 直接解码 findCover() 找到的文件；封面缺失时
 * 用 R.drawable.app_icon 占位，这正是 CoverLoader.load 在 url 为空时的
 * 行为（已核实 CoverLoader.kt：url 为空时 setImageResource(R.drawable.app_icon)）。
 */
class BundleIntegrityActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_BUNDLE_DIR = "bundle_dir"
        const val EXTRA_APK_PATH = "apk_path"
    }

    private lateinit var bundleDir: File
    private var apkPath: String? = null
    private lateinit var tvReport: TextView
    private lateinit var ivCover: ImageView
    private lateinit var btnRepair: MaterialButton
    @Volatile private var running = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dirPath = intent.getStringExtra(EXTRA_BUNDLE_DIR).orEmpty()
        bundleDir = File(dirPath)
        apkPath = intent.getStringExtra(EXTRA_APK_PATH)?.takeIf { it.isNotBlank() }
        val col = simpleScreen("完整性报告")
        col.addView(UiKit.body(this, "校验应用包目录里的每个文件是否完整，缺失的可以一键重新下载。"))
        ivCover = ImageView(this).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(320, 240)
        }
        col.addView(ivCover)
        tvReport = UiKit.label(this, "正在校验…")
        col.addView(tvReport)
        btnRepair = UiKit.filledButton(this, "重新下载缺失文件") { repair() }.apply {
            isEnabled = false
        }
        col.addView(btnRepair)
        refreshReport()
    }

    /** 校验（后台线程）→ 刷新报告文本、封面图、修复按钮。 */
    private fun refreshReport() {
        Thread {
            val report = BundleIntegrity.verifyBundle(bundleDir)
            val text = buildString {
                if (report == null) {
                    appendLine("这个包没有 _files.json（F11 之前提取的旧包），无法校验。")
                    appendLine("重新提取一次就会生成清单。")
                } else {
                    append(report.formatText())
                    appendApkReport(this)
                }
            }
            runOnUiThread {
                tvReport.text = text
                showCover()
                btnRepair.isEnabled = report != null && report.problems.isNotEmpty()
            }
        }.start()
    }

    /** 封面：本地文件直接解码；缺失时占位图。 */
    private fun showCover() {
        val cover = ApkPackager.findCover(bundleDir)
        if (cover != null) {
            val bmp = BitmapFactory.decodeFile(cover.absolutePath)
            if (bmp != null) {
                ivCover.setImageBitmap(bmp)
                return
            }
        }
        ivCover.setImageResource(R.drawable.app_icon)
    }

    /** 一键修复（后台线程）：修完刷新报告，再对已打包 APK 跑一遍两层校验。 */
    private fun repair() {
        if (running) return
        running = true
        btnRepair.isEnabled = false
        tvReport.text = "正在重新下载缺失文件…"
        Thread {
            try {
                val extractor = Extractor(
                    client = Extractor.defaultClient(AppSettings.getConcurrency(this@BundleIntegrityActivity)),
                    progress = {},
                )
                val result = extractor.repairMissing(bundleDir)
                val report = BundleIntegrity.verifyBundle(bundleDir)
                val text = buildString {
                    appendLine("修复结果：${result.summaryLine()}")
                    for (rel in result.repaired) appendLine("✓ 已修好：$rel")
                    for ((rel, reason) in result.failedReasons) appendLine("✗ $rel：$reason")
                    if (report != null) {
                        appendLine()
                        append(report.formatText())
                        appendApkReport(this)
                    }
                }
                runOnUiThread {
                    tvReport.text = text
                    btnRepair.isEnabled = report?.problems?.isNotEmpty() == true
                    Toast.makeText(this@BundleIntegrityActivity, result.summaryLine(), Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tvReport.text = "修复失败：${e.javaClass.simpleName}: ${e.message ?: "未知错误"}"
                    btnRepair.isEnabled = true
                }
            } finally {
                running = false
            }
        }.start()
    }

    /** APK 层再验：apkPath 没传或文件不存在时跳过，只出包目录层报告。 */
    private fun appendApkReport(sb: StringBuilder) {
        val apkFile = apkPath?.let { File(it) }?.takeIf { it.isFile } ?: return
        sb.appendLine()
        sb.appendLine("—— 已打包 APK 再验 ——")
        val integrity = IntegrityCheck.verify(apkFile)
        sb.appendLine("IntegrityCheck：${integrity.summaryLine()}")
        sb.appendLine(ApkVerifier.verify(apkFile).formatText())
    }
}
```

### 4. 构建与测试命令

依次跑，看到括号里的输出才算过：

1. `cd ~/workspace/lingguang-service-app && ./build.sh`（预期：BUILD SUCCESSFUL；F11 单独上版时测试 335 通过 0 失败——v1.14.0 基线 330 + 本节新增 5 个；F12 同上时 341 通过 0 失败）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/extract/BundleIntegrityTest.kt`（新文件，完整内容，照搬）：

```kotlin
package com.lingguang.toolkit.core.extract

import com.lingguang.toolkit.core.extract.BundleIntegrity.ManifestEntry
import java.io.File
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BundleIntegrityTest {

    private fun resource(name: String): File {
        val url = javaClass.classLoader.getResource(name)
            ?: throw AssertionError("missing test resource: $name")
        return File(url.toURI())
    }

    private fun tempDir(name: String): File =
        File("build/bundle-integrity-test-$name").apply { deleteRecursively(); mkdirs() }

    /** 手工包目录：index.js、assets/a.css 存在，assets/missing.png 只在清单里；_meta.json 只在清单里。 */
    private fun fakeBundle(): File {
        val dir = tempDir("fake")
        File(dir, "assets").mkdirs()
        File(dir, "index.js").writeText("console.log(1);", Charsets.UTF_8)
        File(dir, "assets/a.css").writeText("body{}", Charsets.UTF_8)
        val entries = listOf(
            ManifestEntry("index.js", "https://example.com/index.js", File(dir, "index.js").length()),
            ManifestEntry("assets/a.css", "https://example.com/a.css", File(dir, "assets/a.css").length()),
            ManifestEntry("assets/missing.png", "https://example.com/missing.png", 1234L),
        )
        BundleIntegrity.writeManifest(dir, entries, listOf("index.html", "_meta.json"))
        File(dir, "index.html").writeText("<html></html>", Charsets.UTF_8)
        // _meta.json 故意不建：generatedMissing 里必须出现它。
        return dir
    }

    @Test fun `manifest round-trips entries and generated list`() {
        val dir = fakeBundle()
        val manifest = BundleIntegrity.readManifest(dir)
            ?: throw AssertionError("manifest unreadable")
        assertEquals(3, manifest.entries.size)
        assertEquals("https://example.com/index.js", manifest.entries.first { it.relPath == "index.js" }.url)
        assertEquals(listOf("_meta.json", "index.html"), manifest.generatedFiles)
    }

    @Test fun `missing files are reported, present files are not`() {
        val dir = fakeBundle()
        val report = BundleIntegrity.verifyBundle(dir)
            ?: throw AssertionError("report null")
        assertTrue(report.problems.any { it.relPath == "assets/missing.png" && it.kind == BundleIntegrity.ProblemKind.MISSING })
        assertTrue(report.problems.none { it.relPath == "index.js" })
        assertEquals(listOf("_meta.json"), report.generatedMissing)
        File(dir, "assets/a.css").delete()
        val report2 = BundleIntegrity.verifyBundle(dir)!!
        assertTrue(report2.problems.any { it.relPath == "assets/a.css" && it.kind == BundleIntegrity.ProblemKind.MISSING })
    }

    @Test fun `zero-byte and size-mismatch files are reported with sizes`() {
        val dir = fakeBundle()
        File(dir, "index.js").writeBytes(ByteArray(0))
        File(dir, "assets/a.css").appendText("x")
        val report = BundleIntegrity.verifyBundle(dir)!!
        val zero = report.problems.first { it.relPath == "index.js" }
        assertEquals(BundleIntegrity.ProblemKind.ZERO_BYTE, zero.kind)
        assertEquals(0L, zero.localSize)
        val mismatch = report.problems.first { it.relPath == "assets/a.css" }
        assertEquals(BundleIntegrity.ProblemKind.SIZE_MISMATCH, mismatch.kind)
        assertEquals(7L, mismatch.localSize)
        assertEquals(6L, mismatch.expectedSize)
    }

    @Test fun `cover missing flag follows findCover`() {
        val dir = fakeBundle()
        assertTrue(BundleIntegrity.verifyBundle(dir)!!.coverMissing)
        File(dir, "image.jpg").writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(!BundleIntegrity.verifyBundle(dir)!!.coverMissing)
    }

    // 离线夹具客户端（照 ExtractorFixtureTest.fixtureClient 的做法抄过来）：
    // packageUrl 返回 index-original.html，其余 URL 按文件名最长后缀匹配夹具文件，未命中返回 404。
    private fun fixtureClient(fixtureDir: File, packageUrl: String): OkHttpClient {
        val byRel = fixtureDir.walkTopDown().filter { it.isFile }
            .associateBy { it.relativeTo(fixtureDir).invariantSeparatorsPath }
        fun resolve(url: String): File? {
            if (url == packageUrl) return File(fixtureDir, "index-original.html")
            val path = url.substringBefore('?').substringBefore('#')
            val segs = path.substringAfter("://").substringAfter("/").split("/").filter { it.isNotEmpty() }
            for (n in segs.size downTo 1) {
                byRel[segs.takeLast(n).joinToString("/")]?.let { return it }
            }
            return null
        }
        return OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val file = resolve(req.url.toString())
            if (req.method == "HEAD") {
                val b = Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                    .code(if (file != null) 200 else 404)
                    .message(if (file != null) "OK" else "Not Found")
                if (file != null) b.header("Content-Length", file.length().toString())
                b.body(ByteArray(0).toResponseBody(null)).build()
            } else if (file != null) {
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .body(file.readBytes().toResponseBody("application/octet-stream".toMediaType()))
                    .build()
            } else {
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                    .code(404).message("Not Found")
                    .body(ByteArray(0).toResponseBody(null)).build()
            }
        }.build()
    }

    @Test fun `repair restores a deleted asset from the recorded bundle`() {
        val fixtureDir = resource("bundle-meizhuangdian")
        val meta = MetaJson.read(fixtureDir) ?: throw AssertionError("fixture _meta.json unreadable")
        val outDir = tempDir("repair")
        val extractor = Extractor(client = fixtureClient(fixtureDir, meta.packageUrl!!), progress = {})
        extractor.extract(meta, outDir, threads = 2)
        val target = File(outDir, "assets/index-zZSfa9OP.js")
        assertTrue("fixture extract should produce the js", target.isFile)
        val expectedSize = target.length()
        target.delete()
        val before = BundleIntegrity.verifyBundle(outDir)!!
        assertTrue(before.problems.any { it.relPath == "assets/index-zZSfa9OP.js" && it.kind == BundleIntegrity.ProblemKind.MISSING })
        val result = extractor.repairMissing(outDir)
        assertEquals(listOf("assets/index-zZSfa9OP.js"), result.repaired)
        assertTrue(result.stillMissing.isEmpty())
        assertTrue(target.isFile)
        assertEquals(expectedSize, target.length())
        assertTrue(BundleIntegrity.verifyBundle(outDir)!!.ok)
    }
}
```
跑 `./build.sh` 后在测试报告里确认这 5 个方法名出现且通过：`manifest round-trips entries and generated list`、`missing files are reported, present files are not`、`zero-byte and size-mismatch files are reported with sizes`、`cover missing flag follows findCover`、`repair restores a deleted asset from the recorded bundle`。

3. 核对命令：`EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 EXPECTED_TEST_TOTAL=335 bash work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>`（预期：14/14 PASS；F12 同上时把 335 换成 341）。注意：该脚本无参数时直接报用法 FAIL 退出（已核实脚本开头的 `[ -f … ] || { echo "FAIL: usage…"; exit 1; }`），三个文件按 `./build.sh` 的实际产物路径填。

### 5. 验收清单

- [ ] `./build.sh` 输出 BUILD SUCCESSFUL，测试 335 通过 0 失败（F11 单独；F12 同上时 341）。
- [ ] `EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 EXPECTED_TEST_TOTAL=335 bash work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>` 输出 14/14 PASS。
- [ ] 美妆店夹具离线提取后，包目录里有 `_files.json`，其中每条相对路径在磁盘上存在、size 与文件长度一致。
- [ ] 手动删掉包里一个 asset 文件后打开报告页，该文件列为“缺失”；点“重新下载缺失文件”后文件回来、报告变全通过，任务日志里出现“完整性：共 N 个文件，全部完整”。
- [ ] 手动把一个文件截成 0 字节、另一个多写一个字节，报告里分别列为“0 字节文件”与“大小不符（本地 X / 期望 Y）”。
- [ ] 删掉封面文件（image.jpg / assets/cover.jpg 都没有）后报告里出现“封面缺失”，封面区显示占位图；放回后“封面缺失”消失、封面图正常显示。
- [ ] 打包过的包：修复后报告页里 IntegrityCheck.summaryLine 与 ApkVerifier.formatText 都显示通过。
- [ ] F11 之前提取的旧包（没有 `_files.json`）打开报告页时明确提示“没有 _files.json，无法校验”，不崩溃、不出空报告。

### 6. [待用户定]

1. `BundleIntegrityActivity` 的启动入口：从哪一页、哪个按钮进（例如素材库包行上加一个“校验”按钮，还是包详情页里加）。Activity 本身已完整写好，只差一行 `startActivity` 接线。
2. 未打包过的包修复后是否自动打包：当前实现是只修文件、只出包目录层报告；APK 层只在调用方传了 `EXTRA_APK_PATH` 时才跑。没打过包的包，修完是自动打一个 APK 出来再验，还是只出文件层报告，由用户定。
3. 连续多次修复失败的文件（源站 404 / 已下线）怎么处理：当前实现是保留在 `_files.json` 里，每次校验都报、每次修复都重试。是否要给一个“放弃该文件并从清单移除”的操作，由用户定。

## F12 批量粘贴解析增强

### 1. 目标

一次粘贴的混合文本解析出的每一行，都实时显示待处理 / 进行中 / 完成 / 失败四种状态，失败的行可以单独点“重试本行”重跑。

### 2. 改哪几个文件

不碰范围：不改 Library / Installed 页的进入逻辑，不改任何页面的整体视觉与排版，不写退出记录器，不读剪贴板。混合文本解析、去重、无法解析行列出这三点现状已有（`BatchLinks.parse` + `findAllLinks`），本节只补状态流转与重试，不重写解析；裸 CONTENT 编号与同一编号的 URL 去重走现有 `cleanUrl` 去重，不另造去重逻辑。

**改动 1——`core/src/main/java/com/lingguang/toolkit/core/extract/BatchSelection.kt`：给 `Row` 加状态字段与状态流转函数。**

定位锚点（原样存在）：
```kotlin
    data class Row(val item: BatchLinks.Item, val selected: Boolean) {
```
改成（只加一个带默认值的字段，其余不动；默认待处理，老调用 `Row(it, selected = it.ok)` 不用改）：
```kotlin
    /** F12 新增：每行在批量队列里的处理状态，默认待处理。 */
    enum class RowStatus(val label: String) {
        PENDING("待处理"),
        RUNNING("进行中"),
        DONE("完成"),
        FAILED("失败"),
    }

    data class Row(val item: BatchLinks.Item, val selected: Boolean, val status: RowStatus = RowStatus.PENDING) {
```
定位锚点（原样存在，同一文件内 `selectedProfileLinks` 函数）：
```kotlin
    /** Selected PROFILE links — opened in ProfileActivity, never enqueued. */
    fun selectedProfileLinks(rows: List<Row>): List<LinkCleaner.CleanLink> =
        rows.filter { it.selected && it.isProfile }.map { it.link!! }
```
改成（原函数不动，在其后插入以下三段；并在文件顶部加一行 `import com.lingguang.toolkit.core.jobs.JobQueue`）：
```kotlin
    /** Selected PROFILE links — opened in ProfileActivity, never enqueued. */
    fun selectedProfileLinks(rows: List<Row>): List<LinkCleaner.CleanLink> =
        rows.filter { it.selected && it.isProfile }.map { it.link!! }

    /** F12 新增：JobQueue.State → RowStatus。 */
    fun statusFor(state: JobQueue.State): RowStatus = when (state) {
        JobQueue.State.QUEUED -> RowStatus.PENDING
        JobQueue.State.RUNNING -> RowStatus.RUNNING
        JobQueue.State.PAUSED -> RowStatus.RUNNING
        JobQueue.State.DONE -> RowStatus.DONE
        JobQueue.State.FAILED -> RowStatus.FAILED
        // [待用户定]：已取消的行显示什么（待处理 / 失败 / 单独“已取消”）由用户定；先暂按待处理，改一行即可。
        JobQueue.State.CANCELLED -> RowStatus.PENDING
    }

    /**
     * F12 新增：按任务状态刷新每行状态。
     * 匹配键：job.spec.input == row.link.cleanUrl——extractSelected() 入队时
     * input 传的就是 link.cleanUrl（BatchActivity.kt 已核实）；label（= link.id）
     * 只做显示，不做匹配键。裸 CONTENT 编号与同一编号的 URL 在解析时已经
     * 按 cleanUrl 去重（BatchLinks.parse + findAllLinks，已核实），这里不另造
     * 去重逻辑。无法解析的行（link == null）永远匹配不到任务，保持待处理。
     * 作者主页行不入队，同样保持待处理（见第 6 节 [待用户定]）。
     * 状态流转：入队 QUEUED → 待处理；开始 RUNNING → 进行中；DONE → 完成；
     * FAILED → 失败。toggle / toggleAll 只改 selected（copy 时 status 原样保留），
     * 不动状态。
     */
    fun applyJobStates(rows: List<Row>, jobs: List<JobQueue.JobRecord>): List<Row> {
        val byInput = jobs.associateBy { it.spec.input }
        return rows.map { row ->
            val link = row.link ?: return@map row
            val job = byInput[link.cleanUrl] ?: return@map row
            row.copy(status = statusFor(job.state))
        }
    }

    /** F12 新增：只有失败的行能“重试本行”。 */
    fun isRetryable(row: Row): Boolean = row.status == RowStatus.FAILED
```

**改动 2——`app/src/main/java/com/lingguang/toolkit/BatchActivity.kt`：入队后留在本页看状态，失败行给“重试本行”。**

定位锚点（原样存在，`extractSelected()` 函数）：
```kotlin
    private fun extractSelected() {
        val singles = BatchSelection.selectedSingleLinks(rows)
        if (singles.isEmpty()) {
            toast("先勾选要提取的分享链接（作者主页链接要点开单独选应用）")
            return
        }
        // Pre-extraction gate: prompt for the all-files grant FIRST
        // when the chosen output needs it; never start and fail halfway.
        AllFilesGate.ensure(this) {
            val presetName = PresetStore.active(this).name
            for (link in singles) {
                BatchService.enqueue(
                    this,
                    JobQueue.JobSpec(
                        label = link.id,
                        kind = JobQueue.Kind.EXTRACT_AND_PACKAGE,
                        input = link.cleanUrl,
                        presetName = presetName,
                    ),
                )
            }
            toast("已加入批量队列：${singles.size} 个，后台继续执行")
            finish()
        }
    }
```
改成（`finish()` 删掉——F12 要求在本页看每行状态，退了就看不到了；`enqueue()` 的返回值记下来做重试的键；其余不动）：
```kotlin
    private fun extractSelected() {
        val singles = BatchSelection.selectedSingleLinks(rows)
        if (singles.isEmpty()) {
            toast("先勾选要提取的分享链接（作者主页链接要点开单独选应用）")
            return
        }
        // Pre-extraction gate: prompt for the all-files grant FIRST
        // when the chosen output needs it; never start and fail halfway.
        AllFilesGate.ensure(this) {
            val presetName = PresetStore.active(this).name
            val ids = LinkedHashMap<String, String>()
            for (link in singles) {
                val rec = BatchService.enqueue(
                    this,
                    JobQueue.JobSpec(
                        label = link.id,
                        kind = JobQueue.Kind.EXTRACT_AND_PACKAGE,
                        input = link.cleanUrl,
                        presetName = presetName,
                    ),
                )
                ids[link.cleanUrl] = rec.id
            }
            jobIds = ids
            toast("已加入批量队列：${singles.size} 个，状态在本页实时更新")
            refreshRowStatuses()
        }
    }
```
定位锚点（原样存在，`BatchActivity` 类内的字段区）：
```kotlin
    private var rows: List<BatchSelection.Row> = emptyList()
```
改成（加一个字段，其余不动）：
```kotlin
    private var rows: List<BatchSelection.Row> = emptyList()
    /** F12：cleanUrl → 任务 id（enqueue() 的返回值），失败行“重试本行”用。 */
    private var jobIds: Map<String, String> = emptyMap()
```
定位锚点（原样存在，`parseLinks()` 函数内创建 adapter 的那一段）：
```kotlin
        adapter = BatchLinkAdapter(
            rows,
            onToggle = { index ->
                rows = BatchSelection.toggle(rows, index)
                adapter?.submit(rows)
                refreshCta()
            },
            onOpenProfile = { row ->
                val link = row.link ?: return@BatchLinkAdapter
                val intent = Intent(this, ProfileActivity::class.java)
                intent.putExtra(ProfileActivity.EXTRA_LINK, link.cleanUrl)
                startActivity(intent)
            },
        )
```
改成（只加 `onRetry` 一个参数，其余不动）：
```kotlin
        adapter = BatchLinkAdapter(
            rows,
            onToggle = { index ->
                rows = BatchSelection.toggle(rows, index)
                adapter?.submit(rows)
                refreshCta()
            },
            onOpenProfile = { row ->
                val link = row.link ?: return@BatchLinkAdapter
                val intent = Intent(this, ProfileActivity::class.java)
                intent.putExtra(ProfileActivity.EXTRA_LINK, link.cleanUrl)
                startActivity(intent)
            },
            onRetry = { index -> retryRow(index) },
        )
```
定位锚点（原样存在，`refreshCta()` 函数之后），插入以下三个新函数（原样粘贴）：
```kotlin
    private val queueListener = { refreshRowStatuses() }

    override fun onResume() {
        super.onResume()
        BatchService.addListener(queueListener)
        refreshRowStatuses()
    }

    override fun onDestroy() {
        BatchService.removeListener(queueListener)
        super.onDestroy()
    }

    /**
     * F12：按 BatchService.queue 的实时状态刷新每行状态。
     * BatchService.addListener/removeListener/notifyListeners 已存在（BatchService.kt 已核实），
     * 监听器是无参 () -> Unit，回调里重读 BatchService.queue.all() 再映射。
     * 只在状态真的变了时才 submit，避免每次进度通知都刷新列表。
     * 失败行的 detail 行会带上任务的 error 文本（JobRecord.error 已存在，BatchService 在
     * markFailed 时写入，例如 "IllegalStateException: …"）。
     */
    private fun refreshRowStatuses() {
        if (!::rvLinks.isInitialized || !::tvStatus.isInitialized) return
        val newRows = BatchSelection.applyJobStates(rows, BatchService.queue.all())
        if (newRows != rows) {
            rows = newRows
            adapter?.submit(rows)
        }
        val done = rows.count { it.status == BatchSelection.RowStatus.DONE }
        val failed = rows.count { it.status == BatchSelection.RowStatus.FAILED }
        if (done > 0 || failed > 0) {
            tvStatus.text = "完成 $done 个，失败 $failed 个（失败的行点“重试本行”可单独重跑）"
        }
    }

    /**
     * F12：失败行单独重跑。复用 JobQueue.retry(id)（已核实：只接受 FAILED 状态的任务，
     * 保留原任务 id 与原 preset，移回队尾重排；MainActivity.kt 已有 BatchService.queue.retry(id)
     * 的用法）。重试后状态经监听器流转：QUEUED → 待处理 → 进行中 → 完成/失败。
     */
    private fun retryRow(index: Int) {
        val row = rows.getOrNull(index) ?: return
        if (!BatchSelection.isRetryable(row)) return
        val jobId = jobIds[row.link?.cleanUrl] ?: return
        if (BatchService.queue.retry(jobId)) {
            toast("已重新加入队列：${row.displayName}")
            refreshRowStatuses()
        } else {
            toast("重试失败：该任务已不在失败状态")
        }
    }
```
定位锚点（原样存在，文件末尾 `BatchLinkAdapter` 类的声明与 `ViewHolder`）：
```kotlin
private class BatchLinkAdapter(
    private var rows: List<BatchSelection.Row>,
    private val onToggle: (Int) -> Unit,
    private val onOpenProfile: (BatchSelection.Row) -> Unit,
) : RecyclerView.Adapter<BatchLinkAdapter.ViewHolder>() {

    class ViewHolder(val root: LinearLayout, val check: CheckBox, val title: TextView, val detail: TextView) :
        RecyclerView.ViewHolder(root)
```
改成（只加状态文本与重试按钮，其余不动；不改整体视觉与排版，只在现有行里多一行状态文本与一个仅失败时可见的按钮；文件顶部加两行 import：`import android.view.View` 与 `import android.widget.Button`）：
```kotlin
private class BatchLinkAdapter(
    private var rows: List<BatchSelection.Row>,
    private val onToggle: (Int) -> Unit,
    private val onOpenProfile: (BatchSelection.Row) -> Unit,
    private val onRetry: (Int) -> Unit,
) : RecyclerView.Adapter<BatchLinkAdapter.ViewHolder>() {

    class ViewHolder(
        val root: LinearLayout,
        val check: CheckBox,
        val title: TextView,
        val detail: TextView,
        val status: TextView,
        val retry: Button,
    ) : RecyclerView.ViewHolder(root)
```
定位锚点（原样存在，`onCreateViewHolder` 内创建 `textCol` 与 `root` 的那一段）：
```kotlin
        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(title)
            addView(detail)
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 16 }
            addView(check)
            addView(textCol)
            setPadding(0, 8, 0, 8)
        }
        return ViewHolder(root, check, title, detail)
```
改成（只加状态文本与重试按钮，其余不动）：
```kotlin
        val status = TextView(context).apply {
            setTextAppearance(R.style.TextAppearance_Toolkit_Label)
        }
        val retry = Button(context).apply {
            text = "重试本行"
            visibility = View.GONE
        }
        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(title)
            addView(detail)
            addView(status)
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 16 }
            addView(check)
            addView(textCol)
            addView(retry)
            setPadding(0, 8, 0, 8)
        }
        return ViewHolder(root, check, title, detail, status, retry)
```
定位锚点（原样存在，`onBindViewHolder` 函数）：
```kotlin
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val row = rows[position]
        holder.title.text = "${row.displayName}（${row.kindLabel}）"
        holder.detail.text = row.detailLine
        holder.check.isChecked = row.selected
        holder.check.isEnabled = row.selectable
        holder.check.setOnClickListener { onToggle(position) }
        holder.root.setOnClickListener {
            if (row.isProfile) onOpenProfile(row)
            else if (row.selectable) onToggle(position)
        }
    }
```
改成（只加三行状态绑定，其余不动）：
```kotlin
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val row = rows[position]
        holder.title.text = "${row.displayName}（${row.kindLabel}）"
        holder.detail.text = row.detailLine
        holder.check.isChecked = row.selected
        holder.check.isEnabled = row.selectable
        holder.check.setOnClickListener { onToggle(position) }
        holder.root.setOnClickListener {
            if (row.isProfile) onOpenProfile(row)
            else if (row.selectable) onToggle(position)
        }
        holder.status.text = row.status.label
        holder.retry.visibility =
            if (BatchSelection.isRetryable(row)) View.VISIBLE else View.GONE
        holder.retry.setOnClickListener { onRetry(position) }
    }
```

### 3. 新增文件

本节无新增产品文件，只有新增测试文件（见第 4 节第 2 条）。

### 4. 构建与测试命令

依次跑，看到括号里的输出才算过：

1. `cd ~/workspace/lingguang-service-app && ./build.sh`（预期：BUILD SUCCESSFUL；F12 单独上版时测试 336 通过 0 失败——v1.14.0 基线 330 + 本节新增 6 个；F11 同上时 341 通过 0 失败）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/extract/BatchRowStatusTest.kt`（新文件，完整内容，照搬）：

```kotlin
package com.lingguang.toolkit.core.extract

import com.lingguang.toolkit.core.jobs.JobQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchRowStatusTest {

    private val id1 = "CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319"
    private val id2 = "CONTENT-11111111-2222-3333-4444-55555555555555"
    private val url1 = "https://www.lingguang.com/share/$id1"
    private val url2 = "https://www.lingguang.com/share/$id2"

    private fun rows() = BatchSelection.rowsFor(BatchLinks.parse("$url1\n\n$url2\n\n这行没有链接"))

    private fun job(id: String, input: String, state: JobQueue.State): JobQueue.JobRecord =
        JobQueue.JobRecord(
            id = id,
            spec = JobQueue.JobSpec(
                label = "x",
                kind = JobQueue.Kind.EXTRACT_AND_PACKAGE,
                input = input,
            ),
        ).also { it.state = state }

    @Test fun `default status is pending for every row`() {
        val rs = rows()
        assertEquals(3, rs.size)
        assertTrue(rs.all { it.status == BatchSelection.RowStatus.PENDING })
    }

    @Test fun `job states map to row statuses by cleanUrl`() {
        val jobs = listOf(
            job("job-1", url1, JobQueue.State.RUNNING),
            job("job-2", url2, JobQueue.State.DONE),
        )
        val mapped = BatchSelection.applyJobStates(rows(), jobs)
        assertEquals(BatchSelection.RowStatus.RUNNING, mapped[0].status)
        assertEquals(BatchSelection.RowStatus.DONE, mapped[1].status)
        assertEquals(BatchSelection.RowStatus.PENDING, mapped[2].status)
        assertEquals(BatchSelection.RowStatus.PENDING, BatchSelection.statusFor(JobQueue.State.QUEUED))
        assertEquals(BatchSelection.RowStatus.RUNNING, BatchSelection.statusFor(JobQueue.State.PAUSED))
        assertEquals(BatchSelection.RowStatus.FAILED, BatchSelection.statusFor(JobQueue.State.FAILED))
    }

    @Test fun `matching uses cleanUrl, never the label`() {
        // label 碰巧等于第一行的 id，但 input 是另一个 URL：必须匹配不到。
        val jobs = listOf(job("job-9", "https://www.lingguang.com/share/CONTENT-99999999-8888-7777-6666-55555555555555", JobQueue.State.DONE))
        val mapped = BatchSelection.applyJobStates(rows(), jobs)
        assertTrue(mapped.all { it.status == BatchSelection.RowStatus.PENDING })
        // 反过来：input 是 url1 但 label 是别的，照样匹配。
        val jobs2 = listOf(job("job-9", url1, JobQueue.State.DONE))
        assertEquals(BatchSelection.RowStatus.DONE, BatchSelection.applyJobStates(rows(), jobs2)[0].status)
    }

    @Test fun `toggle and toggleAll preserve status`() {
        val withDone = BatchSelection.applyJobStates(
            rows(), listOf(job("job-1", url1, JobQueue.State.DONE)),
        )
        val toggled = BatchSelection.toggle(withDone, 0)
        assertFalse(toggled[0].selected)
        assertEquals(BatchSelection.RowStatus.DONE, toggled[0].status)
        val allOff = BatchSelection.toggleAll(withDone, false)
        assertEquals(BatchSelection.RowStatus.DONE, allOff[0].status)
        assertEquals(BatchSelection.RowStatus.PENDING, allOff[1].status)
    }

    @Test fun `only failed rows are retryable`() {
        val rs = rows()
        assertFalse(BatchSelection.isRetryable(rs[0]))
        val failed = BatchSelection.applyJobStates(
            rs, listOf(job("job-1", url1, JobQueue.State.FAILED)),
        )
        assertTrue(BatchSelection.isRetryable(failed[0]))
        assertFalse(BatchSelection.isRetryable(failed[1]))
        assertFalse(BatchSelection.isRetryable(failed[2]))
    }

    @Test fun `bad rows never change status`() {
        val jobs = listOf(job("job-1", "这行没有链接", JobQueue.State.DONE))
        val mapped = BatchSelection.applyJobStates(rows(), jobs)
        assertEquals(BatchSelection.RowStatus.PENDING, mapped[2].status)
        assertTrue(mapped[2].isBad)
    }
}
```
跑 `./build.sh` 后在测试报告里确认这 6 个方法名出现且通过：`default status is pending for every row`、`job states map to row statuses by cleanUrl`、`matching uses cleanUrl, never the label`、`toggle and toggleAll preserve status`、`only failed rows are retryable`、`bad rows never change status`。注意：`statusFor(CANCELLED)` 不进测试——已取消的行最终显示什么见第 6 节 [待用户定]，不要把暂定值锁进测试。

3. 核对命令：`EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 EXPECTED_TEST_TOTAL=336 bash work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>`（预期：14/14 PASS；F11 同上时把 336 换成 341）。注意：该脚本无参数时直接报用法 FAIL 退出（已核实脚本开头的 `[ -f … ] || { echo "FAIL: usage…"; exit 1; }`），三个文件按 `./build.sh` 的实际产物路径填。

### 5. 验收清单

- [ ] `./build.sh` 输出 BUILD SUCCESSFUL，测试 336 通过 0 失败（F12 单独；F11 同上时 341）。
- [ ] `EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 EXPECTED_TEST_TOTAL=336 bash work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>` 输出 14/14 PASS。
- [ ] 粘贴 3 条分享链接 + 1 行垃圾文字：解析出 3 行链接 + 1 行“无法识别”，其中两条重复链接只出现一行（现有去重不变）。
- [ ] 点“批量提取”后页面不退出：每行先显示“待处理”，任务开始后变“进行中”，完成后变“完成”。
- [ ] 其中一行失败时该行显示“失败”并出现“重试本行”按钮，点后该行重新变“进行中”，再变“完成”或“失败”；重试沿用原 preset，不新建重复任务。
- [ ] 作者主页行始终显示“待处理”、无重试按钮；点它仍打开作者主页选应用页（现有行为不变）。
- [ ] 勾选/全选/全不选后各行状态不变（状态不受选择操作影响）。
- [ ] 旋转屏幕后各行状态不变（Activity 重建后 onResume 重读队列重新映射）。

### 6. [待用户定]

1. 已取消（`JobQueue.State.CANCELLED`）的行显示什么：待处理 / 失败 / 单独一个“已取消”。代码里先暂按待处理（`statusFor` 内已标注），测试不锁这个值。
2. 作者主页行是否也要状态：当前实现是作者主页行不入队、永远“待处理”、无重试。用户点开 `ProfileActivity` 选完应用回来后，本页是否要回填那些应用的状态，由用户定。
3. 批量页停留期间用户按返回键退出后重进，之前各行的状态是否保留：当前实现是不保留——重进要重新粘贴解析，状态从头开始。是否要持久化上一次的粘贴内容与行状态，由用户定。

---

---

---

---

---

## F13 关注作者分组与备注

### 1. 目标

关注的作者可以分组、可以写备注：每位作者归到一个分组（不填就是“未分组”），每位作者可写一句话备注；自动检查页的作者列表按分组显示，分组内按昵称排；点一位作者可改分组与备注。

### 2. 改哪几个文件

**前置核实（已读过代码）：** `FollowedAuthorsStore.Author(token, nickName, userId, avatar, knownIds, lastCheckMillis, checkIntervalMinutes = 60)`；`load/follow/unfollow/isFollowed/updateKnown/updateInterval/raw/restoreRaw` 已存在；`save()` 是私有的；JSON 用 `kotlinx.serialization.json`，`Json { ignoreUnknownKeys = true }`，老保存缺字段时读默认值。`AuthorRecheck.schedule` 与 `AuthorRecheckWorker` 只读 `token/knownIds/checkIntervalMinutes`，加字段不影响它们。**前置依赖：F1 已完成**（自动检查页已有作者列表行 `AuthorRow`，见主文件 F1 改动 1–3）。

**改动 1——`app/src/main/java/com/lingguang/toolkit/FollowedAuthorsStore.kt`：Author 加两个字段。**
定位锚点（原样存在）：
```kotlin
    data class Author(
        val token: String, // USER_PROFILE-… id
        val nickName: String?,
        val userId: String?,
        val avatar: String?,
        val knownIds: Set<String>,
        val lastCheckMillis: Long,
        /** v1.3.0: per-author auto re-check interval (minutes, ≥15 — the
         * WorkManager periodic minimum). Default 60. */
        val checkIntervalMinutes: Int = 60,
    )
```
改成（只在末尾加两行，其余不动）：
```kotlin
    data class Author(
        val token: String, // USER_PROFILE-… id
        val nickName: String?,
        val userId: String?,
        val avatar: String?,
        val knownIds: Set<String>,
        val lastCheckMillis: Long,
        /** v1.3.0: per-author auto re-check interval (minutes, ≥15 — the
         * WorkManager periodic minimum). Default 60. */
        val checkIntervalMinutes: Int = 60,
        /** F13: 分组名，空串 = 未分组。备注，一句话。 */
        val group: String = "",
        val note: String = "",
    )
```

**改动 2——同一文件：`load()` 读两个新字段。**
定位锚点（原样存在）：
```kotlin
                    // Older saves have no interval field — default 60.
                    checkIntervalMinutes = o["checkIntervalMinutes"]?.jsonPrimitive
                        ?.let { runCatching { it.content.toInt() }.getOrNull() }
                        ?.coerceIn(15, 1440) ?: 60,
```
改成（只在末尾加两行，其余不动）：
```kotlin
                    // Older saves have no interval field — default 60.
                    checkIntervalMinutes = o["checkIntervalMinutes"]?.jsonPrimitive
                        ?.let { runCatching { it.content.toInt() }.getOrNull() }
                        ?.coerceIn(15, 1440) ?: 60,
                    group = o["group"]?.jsonPrimitive?.contentOrNull ?: "",
                    note = o["note"]?.jsonPrimitive?.contentOrNull ?: "",
```

**改动 3——同一文件：`save()` 写两个新字段。**
定位锚点（原样存在）：
```kotlin
                put("lastCheckMillis", a.lastCheckMillis)
                put("checkIntervalMinutes", a.checkIntervalMinutes)
```
改成（只在末尾加两行，其余不动）：
```kotlin
                put("lastCheckMillis", a.lastCheckMillis)
                put("checkIntervalMinutes", a.checkIntervalMinutes)
                put("group", a.group)
                put("note", a.note)
```

**改动 4——同一文件：`updateInterval()` 之后加两个方法（原样粘贴）。**
```kotlin
    /** F13: 改一位作者的分组（空串 = 未分组）。 */
    fun updateGroup(context: Context, token: String, group: String) {
        save(context, load(context).map {
            if (it.token == token) it.copy(group = group.trim()) else it
        })
    }

    /** F13: 改一位作者的备注。 */
    fun updateNote(context: Context, token: String, note: String) {
        save(context, load(context).map {
            if (it.token == token) it.copy(note = note.trim()) else it
        })
    }
```

**改动 5——同一文件：加一个纯分组函数（供列表与测试用，原样粘贴，放在 `updateNote` 之后）。**
```kotlin
    data class AuthorGroup(val name: String, val authors: List<Author>)

    /**
     * F13：把作者按分组排好。分组名空串显示为“未分组”，排最前；
     * 其余分组按名字排；组内按（昵称 ?: token）排。纯函数，不碰存储。
     */
    fun groupAuthors(authors: List<Author>): List<AuthorGroup> {
        val grouped = authors.groupBy { it.group.trim() }
        val names = grouped.keys.sortedWith(compareBy({ it.isNotEmpty() }, { it }))
        return names.map { name ->
            AuthorGroup(
                name = name,
                authors = grouped.getValue(name).sortedBy { it.nickName ?: it.token },
            )
        }
    }
```

**改动 6——`app/src/main/java/com/lingguang/toolkit/ui/GuideScreens.kt`：作者行加分组与备注。**
定位锚点：F1 改动 1 加的 `AuthorRow`（原样存在）：
```kotlin
data class AuthorRow(
    val token: String,
    val title: String,
    val subtitle: String,
)
```
改成：
```kotlin
data class AuthorRow(
    val token: String,
    val title: String,
    val subtitle: String,
    val group: String = "",
    val note: String = "",
)
```
定位锚点：F1 改动 3 加的作者卡片里 `s.authors.forEach { row ->` 一段，把循环体改成按分组显示（原样粘贴，替换整个 `s.authors.forEach` 块）：
```kotlin
val grouped = s.authors.groupBy { it.group }.toSortedMap(compareBy({ it.isNotEmpty() }, { it }))
grouped.forEach { (groupName, rows) ->
    Text(
        text = if (groupName.isBlank()) "未分组" else groupName,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
    )
    rows.forEach { row ->
        LgListRow(
            title = row.title,
            subtitle = if (row.note.isNotBlank()) row.note else row.subtitle,
            leadingIcon = Icons.Rounded.Person,
            trailing = { Chevron() }, onClick = { a.onAuthorGroup(row.token) },
        )
    }
}
```
注意：`Text`、`MaterialTheme`、`Modifier.padding` 在该文件里已有用法，照抄；不要新 import 除非编译报错。

**改动 7——同一文件：`AutoCheckActions` 加一个回调。**
定位锚点：F1 改动 2 加的末尾两行，在 `val onAuthorInterval: (String) -> Unit,` 之后加一行：
```kotlin
    val onAuthorGroup: (String) -> Unit,
```

**改动 8——`app/src/main/java/com/lingguang/toolkit/AutoCheckActivity.kt`：接线。**
定位锚点：`refreshState()` 里 F1 加的 `authors = FollowedAuthorsStore.load(this).map { author ->` 一段，把 `AuthorRow(` 构造改成：
```kotlin
        AuthorRow(
            token = author.token,
            title = author.nickName ?: author.token,
            subtitle = "${AuthorRecheck.intervalLabel(author.checkIntervalMinutes)} · $last",
            group = author.group,
            note = author.note,
        )
```
定位锚点：`val actions = AutoCheckActions(` 里 F1 加的 `onAuthorInterval = { token ->` 一段之后，插入：
```kotlin
onAuthorGroup = { token ->
    showAuthorGroupDialog(token)
},
```
定位锚点：F1 加的 `showAuthorIntervalPicker()` 函数之后，插入以下新函数（原样粘贴，需 `import android.widget.EditText` 与 `import android.widget.LinearLayout`）：
```kotlin
private fun showAuthorGroupDialog(token: String) {
    val author = FollowedAuthorsStore.load(this).firstOrNull { it.token == token } ?: return
    val groupInput = EditText(this).apply {
        setText(author.group)
        hint = "分组名，留空为未分组"
    }
    val noteInput = EditText(this).apply {
        setText(author.note)
        hint = "备注，一句话"
    }
    val col = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(48, 24, 48, 0)
        addView(groupInput)
        addView(noteInput)
    }
    AlertDialog.Builder(this)
        .setTitle(author.nickName ?: author.token)
        .setView(col)
        .setPositiveButton("保存") { _, _ ->
            FollowedAuthorsStore.updateGroup(this, token, groupInput.text.toString())
            FollowedAuthorsStore.updateNote(this, token, noteInput.text.toString())
            refreshState()
        }
        .setNegativeButton("取消", null)
        .show()
}
```

### 3. 新增文件

无。本节只改 `FollowedAuthorsStore.kt`、`ui/GuideScreens.kt`、`AutoCheckActivity.kt` 三处，不新增文件。

### 4. 构建与测试命令

1. `./build.sh`（预期：BUILD SUCCESSFUL；全量测试 333 通过 0 失败——基线 330 + 本节 3 个新方法）。
2. 新增 JVM 测试文件 `app/src/test/java/com/lingguang/toolkit/FollowedAuthorsGroupTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit

import org.junit.Assert.assertEquals
import org.junit.Test

class FollowedAuthorsGroupTest {
    private fun author(token: String, nick: String?, group: String, note: String = "") =
        FollowedAuthorsStore.Author(
            token = token, nickName = nick, userId = null, avatar = null,
            knownIds = emptySet(), lastCheckMillis = 0L, group = group, note = note,
        )

    @Test fun groupSortOrder() {
        val groups = FollowedAuthorsStore.groupAuthors(listOf(
            author("t1", "乙", "漫画"),
            author("t2", "甲", ""),
            author("t3", "丙", "小说"),
            author("t4", "丁", "漫画"),
        ))
        assertEquals(listOf("", "小说", "漫画"), groups.map { it.name })
        assertEquals(listOf("t2"), groups[0].authors.map { it.token })
        assertEquals(listOf("t1", "t4"), groups[2].authors.map { it.token })
    }

    @Test fun groupFilterEmpty() {
        assertEquals(emptyList<FollowedAuthorsStore.AuthorGroup>(), FollowedAuthorsStore.groupAuthors(emptyList()))
    }

    @Test fun notePreserved() {
        val groups = FollowedAuthorsStore.groupAuthors(listOf(author("t1", "甲", "", "常更美妆")))
        assertEquals("常更美妆", groups.single().authors.single().note)
    }
}
```
跑 `./build.sh` 后在测试报告里确认这 3 个方法名出现且通过。
3. 核对命令（预期：14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
其中三个位置参数按实际产物路径填（`./build.sh` 产物在 `app/build/outputs/apk/` 下，源码 ZIP 在项目根目录）。

### 5. 验收清单

- [ ] 自动检查页作者列表出现“未分组”标题行，分组名按名字排，未分组在最前。
- [ ] 点一位作者，弹窗里分组与备注是该作者当前值；改完保存，列表立即按新分组显示，备注替代原来的副标题。
- [ ] 分组名留空保存后，该作者回到“未分组”。
- [ ] 杀掉应用重进，分组与备注都在（老保存无这两个字段时读默认值，不丢作者）。
- [ ] 红线核对：`grep -rn "ClipboardManager\|getPrimaryClip\|CrashLog\|last_crash" app/src/main/java/com/lingguang/toolkit/FollowedAuthorsStore.kt app/src/main/java/com/lingguang/toolkit/AutoCheckActivity.kt app/src/main/java/com/lingguang/toolkit/ui/GuideScreens.kt` 无输出；Library / Installed 页签进入逻辑与视觉无变化；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **分组要不要上限**：分组名长度、分组个数现在都不限；是否限制分组名最多 10 个字、分组最多 20 个。
2. **备注显示长度**：备注超过一行时列表行只显示一行省略，还是展开显示全文。
3. **作者能不能多分组**：现在一位作者只属于一个分组；是否要支持一位作者同时进多个分组。

---

## F14 提取任务定时开始

### 1. 目标

用户选一个未来时间，到点自动跑一次批量提取（不是每天重复，只跑一次）。到点后即使每天定时批量是关的，这一次也要跑；跑完自动清除预约。

### 2. 改哪几个文件

**前置核实（已读过代码）：** `ScheduledBatchScheduler`（`app/.../ScheduledBatchWorker.kt` 第 525–676 行）：`UNIQUE_NAME = "scheduled-batch"`、`UNIQUE_NOW_NAME = "scheduled-batch-now"`、`constraints(context)`、`runNow()`（`OneTimeWorkRequestBuilder<ScheduledBatchWorker>()` + `.setConstraints(constraints(context))` + `.setInputData(workDataOf("manual" to true))` + `.addTag("scheduled-batch")` + `enqueueUniqueWork(UNIQUE_NOW_NAME, ExistingWorkPolicy.REPLACE, request)`）、`cancel()`、`runRetryOnly()` 已存在；没有“未来某时跑一次”的方法。Worker 第 74 行读 `inputData.getBoolean("manual", false)`，第 91 行放行条件是 `AppSettings.isScheduledBatchEnabled(ctx) || manual || retryMode`——`manual = true` 时每天开关关着也能跑，不用改 Worker。`ScheduledBatch.initialDelayMillis(nowMillis, hour, minute)` 是纯函数（core）。`AutoCheckActivity` 第 125 行有 `TimePickerDialog` 的现成用法。`AutoCheckState/AutoCheckActions/AutoCheckScreen` 见 F1。

**改动 0——`core/src/main/java/com/lingguang/toolkit/core/jobs/ScheduledBatch.kt`：加一个纯函数（供排程与测试共用）。**
定位锚点：`fun timeLabel(hour: Int, minute: Int): String =` 一行之前，插入以下整段（原样粘贴）：
```kotlin
    /** F14：到目标时间的延迟毫秒数；目标时间已过时返回 0（由调用方按“必须在未来”拒绝）。 */
    fun onceDelayMillis(nowMillis: Long, targetMillis: Long): Long =
        (targetMillis - nowMillis).coerceAtLeast(0L)
```

**改动 1——`app/src/main/java/com/lingguang/toolkit/ScheduledBatchWorker.kt`：`ScheduledBatchScheduler` 里加一次性预约。**
定位锚点：`runNow()` 函数的右花括号之后、`fun cancel(context: Context) {` 之前，插入以下整段（原样粘贴）：
```kotlin
    /** F14：一次性预约跑一次批量提取。目标时间必须在未来，否则抛错不排程。 */
    private const val UNIQUE_ONCE_NAME = "scheduled-batch-once"

    fun scheduleOnce(context: Context, targetMillis: Long) {
        val delay = com.lingguang.toolkit.core.jobs.ScheduledBatch
            .onceDelayMillis(System.currentTimeMillis(), targetMillis)
        require(delay > 0) { "预约时间必须在未来" }
        val request = OneTimeWorkRequestBuilder<ScheduledBatchWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(constraints(context))
            .setInputData(workDataOf("manual" to true))
            .addTag("scheduled-batch")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_ONCE_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
        OneTimeBatchStore.save(context, targetMillis)
    }

    /** F14：取消一次性预约（排程 + 保存的目标时间一起清掉）。 */
    fun cancelOnce(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_ONCE_NAME)
        OneTimeBatchStore.clear(context)
    }
```
注意：`TimeUnit`、`OneTimeWorkRequestBuilder`、`workDataOf`、`ExistingWorkPolicy`、`WorkManager` 在该文件里已有 import，照用；不要重复 import。

**改动 2——`app/src/main/java/com/lingguang/toolkit/ui/GuideScreens.kt`：自动检查页加预约行。**
定位锚点：F1 改动 1 的 `AutoCheckState`，在 `val authors: List<AuthorRow> = emptyList(),` 之后加两行：
```kotlin
    val onceText: String = "未预约",
    val onceScheduled: Boolean = false,
```
定位锚点：F1 改动 2 的 `AutoCheckActions`，在 `val onAuthorGroup: (String) -> Unit,` 之后加两行：
```kotlin
    val onPickOnce: () -> Unit,
    val onCancelOnce: () -> Unit,
```
定位锚点：`AutoCheckScreen` 里第一个 `SectionCard` 的末尾（`SwitchRow(title = "已安装的应用有更新时提醒我", ...)` 之后、`}` 闭合之前），插入以下整段（原样粘贴）：
```kotlin
LgListRow(
    title = "预约一次批量提取", subtitle = s.onceText, leadingIcon = Icons.Rounded.Schedule,
    trailing = { Chevron() }, onClick = a.onPickOnce,
)
if (s.onceScheduled) {
    LgListRow(
        title = "取消预约", subtitle = "这次不跑了", leadingIcon = Icons.Rounded.Schedule,
        trailing = { Chevron() }, onClick = a.onCancelOnce,
    )
}
```

**改动 3——`app/src/main/java/com/lingguang/toolkit/AutoCheckActivity.kt`：接线。**
定位锚点：`val actions = AutoCheckActions(` 里 F13 加的 `onAuthorGroup = { token ->` 一段之后，插入：
```kotlin
onPickOnce = { showOncePicker() },
onCancelOnce = {
    ScheduledBatchScheduler.cancelOnce(this)
    refreshState()
    toast("已取消预约")
},
```
定位锚点：`refreshState()` 里 `state = AutoCheckState(` 一段，在 `authors = ...` 之后加两行（`onceText` 的格式与 `last` 的格式写法一致）：
```kotlin
    onceText = run {
        val target = OneTimeBatchStore.loadMillis(this) ?: return@run "未预约"
        if (target <= System.currentTimeMillis()) "已执行（可重新预约）"
        else "已预约：" + java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(target))
    },
    onceScheduled = (OneTimeBatchStore.loadMillis(this) ?: 0L) > System.currentTimeMillis(),
```
定位锚点：`showScheduledBatchTimePicker()` 函数之后，插入以下新函数（原样粘贴，需 `import android.app.DatePickerDialog` 与 `import java.util.Calendar`）：
```kotlin
private fun showOncePicker() {
    val now = Calendar.getInstance()
    DatePickerDialog(
        this,
        { _, year, month, day ->
            TimePickerDialog(
                this,
                { _, hour, minute ->
                    val target = Calendar.getInstance().apply {
                        set(year, month, day, hour, minute, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    if (target <= System.currentTimeMillis()) {
                        toast("选一个未来的时间")
                        return@TimePickerDialog
                    }
                    ScheduledBatchScheduler.scheduleOnce(this, target)
                    refreshState()
                    toast("已预约：" + ScheduledBatch.timeLabel(hour, minute))
                },
                now.get(Calendar.HOUR_OF_DAY),
                now.get(Calendar.MINUTE),
                true,
            ).apply { setTitle("预约时间") }.show()
        },
        now.get(Calendar.YEAR),
        now.get(Calendar.MONTH),
        now.get(Calendar.DAY_OF_MONTH),
    ).show()
}
```
注意：`ScheduledBatch.timeLabel(hour, minute)` 返回 `"HH:mm"`；日期部分写在 `onceText` 里，不写进 toast。

### 3. 新增文件

**新增文件 1——`app/src/main/java/com/lingguang/toolkit/OneTimeBatchStore.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.content.Context

/**
 * F14：一次性预约的保存。只存目标时间（毫秒）；排程本身在
 * WorkManager 里（ScheduledBatchScheduler.UNIQUE_ONCE_NAME）。
 * 目标时间已过时视为已执行，界面显示“已执行（可重新预约）”，
 * 不自动删，等用户重新预约（覆盖）或取消（清空）。
 */
object OneTimeBatchStore {
    private const val PREFS = "lingguang_once_batch"
    private const val KEY_TARGET_MILLIS = "target_millis"

    fun save(context: Context, targetMillis: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_TARGET_MILLIS, targetMillis).apply()
    }

    fun loadMillis(context: Context): Long? {
        val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_TARGET_MILLIS, 0L)
        return if (v == 0L) null else v
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_TARGET_MILLIS).apply()
    }
}
```

### 4. 构建与测试命令

1. `./build.sh`（预期：BUILD SUCCESSFUL；全量测试 333 通过 0 失败——基线 330 + 本节 3 个新方法）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/jobs/ScheduledBatchOnceTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.jobs

import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduledBatchOnceTest {
    @Test fun onceDelayFuture() {
        assertEquals(3_600_000L, ScheduledBatch.onceDelayMillis(1_000_000L, 4_600_000L))
    }

    @Test fun onceDelayPastZero() {
        assertEquals(0L, ScheduledBatch.onceDelayMillis(4_600_000L, 1_000_000L))
    }

    @Test fun onceDelayExactlyNow() {
        assertEquals(0L, ScheduledBatch.onceDelayMillis(1_000_000L, 1_000_000L))
    }
}
```
跑 `./build.sh` 后在测试报告里确认这 3 个方法名出现且通过。
3. 核对命令（预期：14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
其中三个位置参数按实际产物路径填（`./build.sh` 产物在 `app/build/outputs/apk/` 下，源码 ZIP 在项目根目录）。

### 5. 验收清单

- [ ] 自动检查页出现“预约一次批量提取”行，点开先选日期、再选时间。
- [ ] 选一个未来 2 分钟的时间，`adb shell dumpsys jobscheduler | grep scheduled-batch-once` 有输出；到点后批量跑一次，运行记录里多一条（触发显示“手动”——Worker 的 `manual` 输入就是这么记的）。
- [ ] 选一个过去的时间，弹“选一个未来的时间”，不排程。
- [ ] 每天定时批量关着时预约一次，到点照样跑（Worker 第 91 行 `manual` 放行）。
- [ ] 预约后点“取消预约”，`dumpsys jobscheduler` 里 `scheduled-batch-once` 消失，界面回“未预约”。
- [ ] 红线核对：`grep -rn "ClipboardManager\|getPrimaryClip\|CrashLog\|last_crash" app/src/main/java/com/lingguang/toolkit/ScheduledBatchWorker.kt app/src/main/java/com/lingguang/toolkit/OneTimeBatchStore.kt app/src/main/java/com/lingguang/toolkit/AutoCheckActivity.kt` 无输出；Library / Installed 页签进入逻辑与视觉无变化；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **预约能不能改时间**：现在改时间要先取消再重新约；是否要加“改时间”直接覆盖。
2. **到点提醒**：预约跑完后要不要单独推一条“预约的批量已跑完”通知，还是只记运行记录。
3. **预约上限**：一次只能约一个；是否允许同时约多个（比如明天 8 点与后天 8 点各一次）。

---

## F15 素材库搜索与筛选

### 1. 目标

素材库加类型筛选：搜索框下面加四个筛选项——全部、应用包、APK、ZIP；点一个只显示该类型，配合搜索框一起用；筛选状态旋转屏幕后不丢。

### 2. 改哪几个文件

**前置核实（已读过代码）：** `ui/LibraryScreens.kt` 全文：`FileKind { Bundle, Apk, Zip }`；`FileItemUi(id, name, sizeText, timeText, kind)`；`LibraryUiState(query = "", bundleCount, outputCount, totalSizeText, bundles, outputs)`；`LibraryActions(onQueryChange, onFileAction, onGoExtract)`；`LibraryScreen` 里搜索框是 `OutlinedTextField(value = s.query, onValueChange = a.onQueryChange, ...)`，列表是 `LazyColumn` + `items(s.bundles, key = { it.id })` 与 `items(s.outputs, key = { it.id })`。`LibraryActivity.refreshLibrary()`（第 318–356 行）：两处过滤都是 `.filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }`；输出文件的 kind 在 map 里按后缀算（`.apk` → `FileKind.Apk`，其余 → `FileKind.Zip`）；`libraryState = LibraryUiState(query = query, ...)`（第 350 行）；`private var query: String = ""`（第 83 行）；**`LibraryActivity` 里没有 `onSaveInstanceState`**（只查到 `onCreate` 第 219 行）——搜索词现在旋转就丢，本节一起修。

**改动 1——`app/src/main/java/com/lingguang/toolkit/ui/LibraryScreens.kt`：状态与动作加筛选。**
定位锚点（原样存在）：
```kotlin
data class LibraryUiState(
    val query: String = "",
    val bundleCount: Int = 0,
    val outputCount: Int = 0,
    val totalSizeText: String = "0 B",
    val bundles: List<FileItemUi> = emptyList(),
    val outputs: List<FileItemUi> = emptyList(),
)

class LibraryActions(
    val onQueryChange: (String) -> Unit,
    val onFileAction: (id: String, action: FileAction) -> Unit,
    val onGoExtract: () -> Unit,
)
```
改成（只加两行，其余不动）：
```kotlin
data class LibraryUiState(
    val query: String = "",
    val kindFilter: FileKind? = null,
    val bundleCount: Int = 0,
    val outputCount: Int = 0,
    val totalSizeText: String = "0 B",
    val bundles: List<FileItemUi> = emptyList(),
    val outputs: List<FileItemUi> = emptyList(),
)

class LibraryActions(
    val onQueryChange: (String) -> Unit,
    val onKindFilter: (FileKind?) -> Unit,
    val onFileAction: (id: String, action: FileAction) -> Unit,
    val onGoExtract: () -> Unit,
)
```

**改动 2——同一文件：`LibraryScreen` 里搜索框下面加四个筛选项。**
定位锚点：搜索框的 `OutlinedTextField(` 一段闭合后、`item { GroupTitle("已提取的 bundle") }` 之前，插入以下整段（原样粘贴；`FilterChip` 在 `androidx.compose.material3.*` 里，该文件已整包 import）：
```kotlin
item {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val chips = listOf(
            "全部" to null,
            "应用包" to FileKind.Bundle,
            "APK" to FileKind.Apk,
            "ZIP" to FileKind.Zip,
        )
        chips.forEach { (label, kind) ->
            FilterChip(
                selected = s.kindFilter == kind,
                onClick = { a.onKindFilter(kind) },
                label = { Text(label) },
            )
        }
    }
}
```

**改动 3——同一文件末尾加两个纯函数（供列表过滤与测试用，原样粘贴）。**
```kotlin
/** F15：输出文件名按后缀算类型（与 LibraryActivity 里 map 的算法同一份）。 */
internal fun outputKindForName(name: String): FileKind =
    if (name.endsWith(".apk")) FileKind.Apk else FileKind.Zip

/** F15：类型筛选谓词；filter 为 null = 全部。 */
internal fun kindMatches(kind: FileKind, filter: FileKind?): Boolean =
    filter == null || filter == kind
```

**改动 4——`app/src/main/java/com/lingguang/toolkit/LibraryActivity.kt`：过滤接线 + 旋转保存。**
定位锚点：`refreshLibrary()` 里两处过滤（原样存在）：
```kotlin
        val bundles = BundleLibrary.scanBundles(bundlesDir)
            .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
```
改成：
```kotlin
        val bundles = BundleLibrary.scanBundles(bundlesDir)
            .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
            .filter { kindMatches(FileKind.Bundle, kindFilter) }
```
定位锚点：
```kotlin
        val outputs = OutputDirs.listOutputs(this)
            .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
```
改成：
```kotlin
        val outputs = OutputDirs.listOutputs(this)
            .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
            .filter { kindMatches(outputKindForName(it.name), kindFilter) }
```
定位锚点：`libraryState = LibraryUiState(` 一段里 `query = query,` 之后加一行：
```kotlin
            kindFilter = kindFilter,
```
定位锚点：`private var query: String = ""`（第 83 行）之后加一行：
```kotlin
    private var kindFilter: FileKind? = null
```
定位锚点：`onCreate(savedInstanceState: Bundle?)`（第 219 行）函数体内，`super.onCreate(savedInstanceState)` 之后、`setContent` 之前，插入以下整段（原样粘贴）：
```kotlin
        query = savedInstanceState?.getString("query") ?: ""
        kindFilter = savedInstanceState?.getString("kindFilter")?.let { runCatching { FileKind.valueOf(it) }.getOrNull() }
```
定位锚点：`onCreate` 函数之后，插入以下新函数（原样粘贴）：
```kotlin
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("query", query)
        kindFilter?.let { outState.putString("kindFilter", it.name) }
    }
```
定位锚点：`LibraryActions` 的构造处（定位命令 `grep -n "LibraryActions(" app/src/main/java/com/lingguang/toolkit/LibraryActivity.kt`，确认行号再动手），在 `onQueryChange = ...` 一行之后加一行：
```kotlin
            onKindFilter = { kind -> kindFilter = kind; refreshLibrary() },
```

### 3. 新增文件

无。本节只改 `ui/LibraryScreens.kt`、`LibraryActivity.kt` 两处，不新增文件。

### 4. 构建与测试命令

1. `./build.sh`（预期：BUILD SUCCESSFUL；全量测试 335 通过 0 失败——基线 330 + 本节 5 个新方法）。
2. 新增 JVM 测试文件 `app/src/test/java/com/lingguang/toolkit/LibraryKindFilterTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit

import com.lingguang.toolkit.ui.FileKind
import com.lingguang.toolkit.ui.kindMatches
import com.lingguang.toolkit.ui.outputKindForName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryKindFilterTest {
    @Test fun kindBundleOnly() {
        assertTrue(kindMatches(FileKind.Bundle, FileKind.Bundle))
        assertFalse(kindMatches(FileKind.Apk, FileKind.Bundle))
        assertFalse(kindMatches(FileKind.Zip, FileKind.Bundle))
    }

    @Test fun kindApkOnly() {
        assertTrue(kindMatches(FileKind.Apk, FileKind.Apk))
        assertFalse(kindMatches(FileKind.Bundle, FileKind.Apk))
    }

    @Test fun kindZipOnly() {
        assertTrue(kindMatches(FileKind.Zip, FileKind.Zip))
        assertFalse(kindMatches(FileKind.Apk, FileKind.Zip))
    }

    @Test fun kindNullAll() {
        assertTrue(kindMatches(FileKind.Bundle, null))
        assertTrue(kindMatches(FileKind.Apk, null))
        assertTrue(kindMatches(FileKind.Zip, null))
    }

    @Test fun outputKindBySuffix() {
        assertEquals(FileKind.Apk, outputKindForName("美妆店_1.0.33.apk"))
        assertEquals(FileKind.Zip, outputKindForName("美妆店_1.0.33.zip"))
        assertEquals(FileKind.Zip, outputKindForName("美妆店_1.0.33"))
    }
}
```
跑 `./build.sh` 后在测试报告里确认这 5 个方法名出现且通过。
3. 核对命令（预期：14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
其中三个位置参数按实际产物路径填（`./build.sh` 产物在 `app/build/outputs/apk/` 下，源码 ZIP 在项目根目录）。

### 5. 验收清单

- [ ] 搜索框下面出现四个筛选项：全部、应用包、APK、ZIP；点“APK”只剩 APK，点“应用包”只剩应用包。
- [ ] 搜索框填“美妆”再点“APK”，只剩名字含美妆的 APK（搜索与筛选同时生效）。
- [ ] 搜索框填字、筛选项点“ZIP”后旋转屏幕，搜索词与筛选项都在，列表不变。
- [ ] 点“全部”恢复两组全量。
- [ ] 红线核对：`grep -rn "ClipboardManager\|getPrimaryClip\|CrashLog\|last_crash" app/src/main/java/com/lingguang/toolkit/ui/LibraryScreens.kt app/src/main/java/com/lingguang/toolkit/LibraryActivity.kt` 无输出；Library / Installed 页签进入逻辑无变化（只加了筛选行，不改进入方式）；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **筛选项要不要记个数**：比如“APK (12)”这样在筛选项上显示该类型的数量，还是只显示名字。
2. **搜索要不要搜版本号**：现在只搜名字；是否同时搜版本号（如“1.0.33”）。
3. **筛选要不要持久化**：现在旋转不丢、退出应用丢；是否退出后下次打开还保持上次的筛选。

---

## F16 已安装应用一键导出 APK

### 1. 目标

已安装页每个打包出的应用加一个“导出”按钮，点一下把该应用的原 APK 文件复制到下载目录的灵光打包文件夹里，并弹一行字告诉放哪了。只导主 APK；找不到应用或找不到文件时弹原因，不闪退。

### 2. 改哪几个文件

**前置核实（已读过代码）：** `InstalledActions(onUpdate, onGoPack)`（`LibraryActivity.kt` 第 214–217 行：`onUpdate = { pkg -> onInstalledUpdate(pkg) }`、`onGoPack = { goHome() }`）；`InstalledUi(id, name, version, hasUpdate)`；`refreshInstalled()` 里 `InstalledUi(id = info.packageName, name = label, version = info.versionName ?: "", ...)`；`InstalledScreen` 行尾只在 `hasUpdate` 时显示 `FilledTonalButton("更新")`；`installedAppsAndBundles()` 用 `packageManager.getInstalledPackages(0)` + `com.flashapp.` 前缀过滤（<queries> 限制见该函数注释，不改）；`OutputDirs.publish(context, staged, name)` 已存在；`FileProvider` 分享范式见 `JobLogActivity`（`"$packageName.fileprovider"`）。`UpdateAll.InstalledApp(packageName, versionCode, certMatches)`。

**改动 1——`app/src/main/java/com/lingguang/toolkit/ui/LibraryScreens.kt`：`InstalledActions` 加导出回调。**
定位锚点（原样存在）：
```kotlin
class InstalledActions(val onUpdate: (String) -> Unit, val onGoPack: () -> Unit)
```
改成：
```kotlin
class InstalledActions(
    val onUpdate: (String) -> Unit,
    val onExport: (String) -> Unit,
    val onGoPack: () -> Unit,
)
```

**改动 2——同一文件：`InstalledScreen` 行尾加“导出”按钮。**
定位锚点（原样存在）：
```kotlin
                        trailing = {
                            if (app.hasUpdate) FilledTonalButton(onClick = { a.onUpdate(app.id) }) { Text("更新") }
                        },
```
改成：
```kotlin
                        trailing = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(onClick = { a.onExport(app.id) }) { Text("导出") }
                                if (app.hasUpdate) FilledTonalButton(onClick = { a.onUpdate(app.id) }) { Text("更新") }
                            }
                        },
```
注意：`Row`、`Arrangement`、`Alignment`、`OutlinedButton`、`Text` 在该文件里已有 import（`foundation.layout.*`、`material3.*`、`ui.Alignment`、`dp`），照用。

**改动 3——同一文件末尾加一个纯函数（供命名与测试用，原样粘贴）。**
```kotlin
/** F16：导出 APK 的文件名。非法字符改下划线；版本号空时不加后缀。 */
internal fun exportApkFileName(label: String, versionName: String): String {
    val safe = label.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "app" }
    val ver = versionName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
    return if (ver.isBlank()) "$safe.apk" else "${safe}_$ver.apk"
}
```

**改动 4——`app/src/main/java/com/lingguang/toolkit/LibraryActivity.kt`：接线。**
定位锚点（原样存在，第 214–217 行）：
```kotlin
    private val installedActions = InstalledActions(
        onUpdate = { pkg -> onInstalledUpdate(pkg) },
        onGoPack = { goHome() },
    )
```
改成（只加一行，其余不动）：
```kotlin
    private val installedActions = InstalledActions(
        onUpdate = { pkg -> onInstalledUpdate(pkg) },
        onExport = { pkg -> exportInstalledApk(pkg) },
        onGoPack = { goHome() },
    )
```
定位锚点：`onInstalledUpdate(pkg)` 函数之后，插入以下新函数（原样粘贴）：
```kotlin
    /**
     * F16：一键导出已安装应用的原 APK。只导主 APK（sourceDir）；
     * 打包器出的都是单 APK，没有分包，所以不读 splitSourceDirs。
     */
    @Suppress("DEPRECATION")
    private fun exportInstalledApk(pkg: String) {
        val info = runCatching { packageManager.getPackageInfo(pkg, 0) }.getOrNull()
        if (info == null) {
            toast("找不到该应用，可能已被卸载")
            return
        }
        val src = info.applicationInfo?.sourceDir
        if (src.isNullOrBlank() || !File(src).isFile) {
            toast("找不到该应用的安装包文件")
            return
        }
        val label = runCatching {
            info.applicationInfo?.loadLabel(packageManager)?.toString()
        }.getOrNull()?.ifBlank { null } ?: pkg
        val staged = File(cacheDir, exportApkFileName(label, info.versionName ?: ""))
        runCatching {
            File(src).copyTo(staged, overwrite = true)
            val published = OutputDirs.publish(this, staged, staged.name)
            toast("已导出到 ${published.file?.absolutePath ?: published.uri.toString()}")
        }.onFailure { e ->
            toast("导出失败：${e.message}")
        }
    }
```
注意：`toast(...)` 与 `File`、`cacheDir` 在该文件里已有用法，照抄；`@Suppress("DEPRECATION")` 是因为 `getPackageInfo(pkg, 0)` 与该文件里 `getInstalledPackages(0)` 同款旧写法。

### 3. 新增文件

无。本节只改 `ui/LibraryScreens.kt`、`LibraryActivity.kt` 两处，不新增文件。

### 4. 构建与测试命令

1. `./build.sh`（预期：BUILD SUCCESSFUL；全量测试 333 通过 0 失败——基线 330 + 本节 3 个新方法）。
2. 新增 JVM 测试文件 `app/src/test/java/com/lingguang/toolkit/ExportApkFileNameTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit

import com.lingguang.toolkit.ui.exportApkFileName
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportApkFileNameTest {
    @Test fun fileNameBasic() {
        assertEquals("美妆店_1.0.33.apk", exportApkFileName("美妆店", "1.0.33"))
    }

    @Test fun fileNameSanitized() {
        assertEquals("a_b_1.0.apk", exportApkFileName("a/b", "1.0"))
    }

    @Test fun fileNameEmptyVersion() {
        assertEquals("美妆店.apk", exportApkFileName("美妆店", ""))
    }
}
```
跑 `./build.sh` 后在测试报告里确认这 3 个方法名出现且通过。
3. 核对命令（预期：14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
其中三个位置参数按实际产物路径填（`./build.sh` 产物在 `app/build/outputs/apk/` 下，源码 ZIP 在项目根目录）。

### 5. 验收清单

- [ ] 已安装页每个应用行都有“导出”按钮，有更新的应用行同时有“导出”与“更新”。
- [ ] 点“导出”，`Downloads/灵光打包` 里多一个 `<应用名>_<版本>.apk`，大小与已安装的原 APK 一致（`adb shell ls -l` 对比）。
- [ ] 导出的 APK 能在另一台手机上安装打开。
- [ ] 卸载该应用后点“导出”（列表已刷新、行已消失——以防万一从旧状态点到），弹“找不到该应用”，不闪退。
- [ ] 红线核对：`grep -rn "ClipboardManager\|getPrimaryClip\|CrashLog\|last_crash" app/src/main/java/com/lingguang/toolkit/ui/LibraryScreens.kt app/src/main/java/com/lingguang/toolkit/LibraryActivity.kt` 无输出；Installed 页签进入逻辑无变化（只在行尾加按钮）；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **导出后要不要直接分享**：现在只存到下载目录并弹路径；是否导出完直接弹分享框。
2. **分包应用怎么办**：打包器出的都是单 APK；如果哪天遇到分包应用（split APK），是只导主包、还是把分包也一起导。
3. **导出命名要不要加包名**：现在文件名是 `<应用名>_<版本>.apk`；同名不同包的应用会互相覆盖（后导的盖掉先导的），是否改成 `<应用名>_<包名>_<版本>.apk`。

---

## F17 Drive 同步冲突解决界面

### 1. 目标

本地与云端同一文件都改过时，现在只能整批选一边；改成逐个文件三种选法——保留本地、保留云端、两个都留（云端那份改名另存）。选完再同步；没选的文件下次再问，不悄悄定下来。

### 2. 改哪几个文件

**前置核实（已读过代码）：** `DriveSync.ConflictChoice { USE_REMOTE, USE_LOCAL, MERGE }`（没有 KEEP_BOTH）；`PerFileConflict.Side { LOCAL, REMOTE, UNDECIDED }`、`ConflictedFile(path, localSize, localMtimeMillis, remoteSize, remoteMtimeMillis, sameMtime)`、`ApplyResult(upload, download, deferred, skippedDeletions, mergedManifest)`、`conflictedFiles(local, remote, lastSynced)`、`apply(local, remote, lastSynced, decisions)`（分支：`LOCAL -> upload.add(l[path]!!)`、`REMOTE -> download.add(r[path]!!)`、`UNDECIDED -> deferred.add(path)`）、`Preview(upload, download, deferred, uploadBytes, downloadBytes, mergedFileCount, uploadLines, downloadLines, deferredLines, driveNew)`、`preview(local, remote, lastSynced, decisions)`、`PreviewLine(path, localSize, remoteSize, localMtimeMillis, remoteMtimeMillis)`；`SyncManifest.Entry(path, sha256, size, mtimeMillis)`、`Manifest(appVersion, createdMillis, entries)`（data class，有 `byPath()`）、`AutoMerge.mergedManifest(local, remote, lastSynced, result)`；`DriveSync` 里 `Transfer(uploads, downloads, resultManifest, note, mergedPaths = emptyList(), deferredPaths = emptyList(), skippedDeletionPaths = emptyList())`，逐文件分支在第 799 行调 `PerFileConflict.apply`，执行在第 917 行调 `downloadEntries(...)`；`downloadEntries` 里远端按 `e.path` 找文件、本机按 `e.path` 写文件（`writeLocalEntry(filesDir, onExtraFile, path, bytes)`；4 个 json（presets/history/authors/settings.json）走 `onExtraFile`，其余写文件，路径越界直接丢弃）；`SyncProgressTracker(totalFiles, totalBytes, onProgress, isCancelled)`，`fileStarted(path: String)`、`downloadDone(e: Entry)`、`downloadFailed(e: Entry)`；`DriveSyncActivity.showConflictDialog`（每行 `btnLocal/btnRemote` + `refreshRow()` 改按钮文案为“✓ 用本地的”/“✓ 用 Drive 的”，`rowButtons: ArrayList<Pair<Button, Button>>`，快捷键“全部用本地的”/“全部用 Drive 的”，应用按钮 `applyBtn` → `startSyncWithDeleteCheck(null, decisions)`，整批按钮 → `applyConflictChoice(choice)` → `startSyncWithDeleteCheck(choice)`）；`UiKit.tonalButton`。

**改动 1——`core/src/main/java/com/lingguang/toolkit/core/drive/PerFileConflict.kt`：Side 加 BOTH。**
定位锚点（原样存在）：
```kotlin
    enum class Side { LOCAL, REMOTE, UNDECIDED }
```
改成：
```kotlin
    enum class Side { LOCAL, REMOTE, UNDECIDED, BOTH }
```

**改动 2——同一文件：`ApplyResult` 加改名下载字段。**
定位锚点（原样存在）：
```kotlin
    data class ApplyResult(
        /** Local files to upload (local copy is newer / only local / user picked local). */
        val upload: List<SyncManifest.Entry>,
        /** Remote files to download (remote copy is newer / only remote / user picked remote). */
        val download: List<SyncManifest.Entry>,
        /** Paths the user left undecided — still conflicting after this sync. */
        val deferred: List<String>,
        /** Paths deleted on one side — never auto-deleted, only reported. */
        val skippedDeletions: List<String>,
        /** The manifest to record as last-synced after the transfers. */
        val mergedManifest: SyncManifest.Manifest,
    ) {
```
改成（只加两段，其余不动）：
```kotlin
    /** 一份远端文件另存到本机新路径（两个都留时用）。 */
    data class RenamedDownload(val entry: SyncManifest.Entry, val destPath: String)

    data class ApplyResult(
        /** Local files to upload (local copy is newer / only local / user picked local). */
        val upload: List<SyncManifest.Entry>,
        /** Remote files to download (remote copy is newer / only remote / user picked remote). */
        val download: List<SyncManifest.Entry>,
        /** Paths the user left undecided — still conflicting after this sync. */
        val deferred: List<String>,
        /** Paths deleted on one side — never auto-deleted, only reported. */
        val skippedDeletions: List<String>,
        /** The manifest to record as last-synced after the transfers. */
        val mergedManifest: SyncManifest.Manifest,
        /** F17：“两个都留”的改名下载（远端文件 + 本机新路径）。 */
        val renamedDownloads: List<RenamedDownload> = emptyList(),
    ) {
```

**改动 3——同一文件：加两个纯函数（放在 `conflictedFiles()` 之前粘贴）。**
```kotlin
    /**
     * F17：“两个都留”的改名规则：最后一段的最后一个点前插入（云端）；
     * 没有点（或点在开头，如 .gitignore）则追加。只算名字，不碰目录。
     */
    fun keepBothName(path: String): String {
        val slash = path.lastIndexOf('/')
        val name = if (slash >= 0) path.substring(slash + 1) else path
        val dir = if (slash >= 0) path.substring(0, slash + 1) else ""
        val dot = name.lastIndexOf('.')
        return if (dot > 0) dir + name.substring(0, dot) + "（云端）" + name.substring(dot)
        else dir + name + "（云端）"
    }

    /**
     * F17：改名去重。候选路径已被占时，在“（云端）”后加空格 + 数字
     * （presets（云端） 2.json、presets（云端） 3.json……），直到不重。
     * [existingPaths] 是本机已有的全部路径 + 本次已分出去的改名路径。
     */
    fun resolveKeepBothName(path: String, existingPaths: Set<String>): String {
        val base = keepBothName(path)
        if (base !in existingPaths) return base
        val slash = base.lastIndexOf('/')
        val name = if (slash >= 0) base.substring(slash + 1) else base
        val dir = if (slash >= 0) base.substring(0, slash + 1) else ""
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 2
        while (true) {
            val cand = "$dir$stem $n$ext"
            if (cand !in existingPaths) return cand
            n++
        }
    }
```

**改动 4——同一文件：`apply()` 里 BOTH 分支 + 改名清单 + 合并清单。**
定位锚点（原样存在）：
```kotlin
        for (file in conflicted) {
            when (decisions[file.path] ?: Side.UNDECIDED) {
                Side.LOCAL -> upload.add(l[file.path]!!)
                Side.REMOTE -> download.add(r[file.path]!!)
                Side.UNDECIDED -> deferred.add(file.path)
            }
        }
```
改成：
```kotlin
        val renamed = ArrayList<RenamedDownload>()
        val taken = local.byPath().keys.toMutableSet()
        for (file in conflicted) {
            when (decisions[file.path] ?: Side.UNDECIDED) {
                Side.LOCAL -> upload.add(l[file.path]!!)
                Side.REMOTE -> download.add(r[file.path]!!)
                Side.BOTH -> {
                    val dest = resolveKeepBothName(file.path, taken)
                    taken.add(dest)
                    renamed.add(RenamedDownload(r[file.path]!!, dest))
                }
                Side.UNDECIDED -> deferred.add(file.path)
            }
        }
```
定位锚点：`apply()` 末尾的 `return ApplyResult(` 一段（原样存在）：
```kotlin
        return ApplyResult(
            upload = adjusted.upload,
            download = adjusted.download,
            deferred = adjusted.deferred,
            skippedDeletions = adjusted.skippedDeletions,
            mergedManifest = AutoMerge.mergedManifest(local, remote, lastSynced, adjusted),
        )
```
改成：
```kotlin
        val baseMerged = AutoMerge.mergedManifest(local, remote, lastSynced, adjusted)
        val renamedEntries = renamed.map { (e, dest) -> e.copy(path = dest) }
        val merged = baseMerged.copy(
            entries = (baseMerged.entries + renamedEntries).sortedBy { it.path },
        )
        return ApplyResult(
            upload = adjusted.upload,
            download = adjusted.download,
            deferred = adjusted.deferred,
            skippedDeletions = adjusted.skippedDeletions,
            mergedManifest = merged,
            renamedDownloads = renamed,
        )
```
注意：`renamedEntries` 里远端条目只改 `path`，`sha256/size/mtimeMillis` 原样保留——下次同步按新路径认这份文件，不会重复下载。

**改动 5——同一文件：`Preview` 加改名行。**
定位锚点（原样存在）：
```kotlin
        /** v1.9.0: files new on Drive (remote-only), with sizes. */
        val driveNew: List<SyncManifest.Entry> = emptyList(),
    ) {
```
改成（只加一行，其余不动）：
```kotlin
        /** v1.9.0: files new on Drive (remote-only), with sizes. */
        val driveNew: List<SyncManifest.Entry> = emptyList(),
        /** F17：“两个都留”的改名下载（远端文件 + 本机新路径）。 */
        val renamedDownloads: List<RenamedDownload> = emptyList(),
    ) {
```
定位锚点：`preview()` 里 `return Preview(` 一段，在 `driveNew = newOnDriveFiles(local, remote),` 之后加一行：
```kotlin
            renamedDownloads = applied.renamedDownloads,
```
定位锚点：`Preview` 的 `val driveNewBytes` 之后，加一个派生值（放在 `val driveNewBytes` 那一行之后）：
```kotlin
        val renamedBytes: Long get() = renamedDownloads.sumOf { it.entry.size }
```

**改动 6——`app/src/main/java/com/lingguang/toolkit/DriveSync.kt`：`ConflictChoice` 加 KEEP_BOTH。**
定位锚点（原样存在，第 404–405 行附近）：
```kotlin
    /** How the user resolves a both-sides-changed conflict. */
    enum class ConflictChoice { USE_REMOTE, USE_LOCAL, MERGE }
```
改成：
```kotlin
    /** How the user resolves a both-sides-changed conflict. */
    enum class ConflictChoice { USE_REMOTE, USE_LOCAL, MERGE, KEEP_BOTH }
```

**改动 7——同一文件：`Transfer` 加改名下载字段。**
定位锚点（原样存在）：
```kotlin
            data class Transfer(
                val uploads: List<SyncManifest.Entry>,
                val downloads: List<SyncManifest.Entry>,
                val resultManifest: SyncManifest.Manifest,
                val note: String,
                /** v1.6.0: files resolved by the auto-merge (both sides changed). */
                val mergedPaths: List<String> = emptyList(),
                /** v1.6.0: conflicts the auto-merge deferred. */
                val deferredPaths: List<String> = emptyList(),
                /** v1.6.0: deletions seen but never auto-applied. */
                val skippedDeletionPaths: List<String> = emptyList(),
            )
```
改成（只加一行，其余不动）：
```kotlin
            data class Transfer(
                val uploads: List<SyncManifest.Entry>,
                val downloads: List<SyncManifest.Entry>,
                val resultManifest: SyncManifest.Manifest,
                val note: String,
                /** v1.6.0: files resolved by the auto-merge (both sides changed). */
                val mergedPaths: List<String> = emptyList(),
                /** v1.6.0: conflicts the auto-merge deferred. */
                val deferredPaths: List<String> = emptyList(),
                /** v1.6.0: deletions seen but never auto-applied. */
                val skippedDeletionPaths: List<String> = emptyList(),
                /** F17：“两个都留”的改名下载（远端文件 + 本机新路径）。 */
                val renamedDownloads: List<com.lingguang.toolkit.core.drive.PerFileConflict.RenamedDownload> = emptyList(),
            )
```

**改动 8——同一文件：逐文件分支传改名清单 + 整批 KEEP_BOTH 分支。**
定位锚点：逐文件分支里 `Transfer(` 一段（原样存在）：
```kotlin
                            Transfer(
                                uploads = resolved.upload,
                                downloads = resolved.download,
                                resultManifest = resolved.mergedManifest,
                                note = note,
                                mergedPaths = decided,
                                deferredPaths = resolved.deferred,
                                skippedDeletionPaths = resolved.skippedDeletions,
                            )
```
改成（只加一行，其余不动）：
```kotlin
                            Transfer(
                                uploads = resolved.upload,
                                downloads = resolved.download,
                                renamedDownloads = resolved.renamedDownloads,
                                resultManifest = resolved.mergedManifest,
                                note = note,
                                mergedPaths = decided,
                                deferredPaths = resolved.deferred,
                                skippedDeletionPaths = resolved.skippedDeletions,
                            )
```
定位锚点：`} else when (choice) {` 之后、`ConflictChoice.USE_REMOTE -> Transfer(` 之前，插入以下整段（原样粘贴）：
```kotlin
                        ConflictChoice.KEEP_BOTH -> {
                            val decisions = com.lingguang.toolkit.core.drive.PerFileConflict
                                .conflictedFiles(local, remote!!, lastSynced)
                                .associate { it.path to com.lingguang.toolkit.core.drive.PerFileConflict.Side.BOTH }
                            val resolved = com.lingguang.toolkit.core.drive.PerFileConflict
                                .apply(local, remote, lastSynced, decisions)
                            Transfer(
                                uploads = resolved.upload,
                                downloads = resolved.download,
                                renamedDownloads = resolved.renamedDownloads,
                                resultManifest = resolved.mergedManifest,
                                note = "已两个都留：${resolved.renamedDownloads.size} 个文件各留一份",
                                mergedPaths = decisions.keys.toList(),
                                deferredPaths = resolved.deferred,
                                skippedDeletionPaths = resolved.skippedDeletions,
                            )
                        }
```

**改动 9——同一文件：执行改名下载。**
定位锚点：`val tracker = SyncProgressTracker(` 一段（原样存在）：
```kotlin
            val tracker = SyncProgressTracker(
                totalFiles = transfer.uploads.size + transfer.downloads.size,
                totalBytes = transfer.uploads.sumOf { it.size } + transfer.downloads.sumOf { it.size },
                onProgress = onProgress,
                isCancelled = isCancelled,
            )
```
改成：
```kotlin
            val tracker = SyncProgressTracker(
                totalFiles = transfer.uploads.size + transfer.downloads.size + transfer.renamedDownloads.size,
                totalBytes = transfer.uploads.sumOf { it.size } + transfer.downloads.sumOf { it.size } +
                    transfer.renamedDownloads.sumOf { it.entry.size },
                onProgress = onProgress,
                isCancelled = isCancelled,
            )
```
定位锚点：`downloadEntries(` 调用闭合后（第 917 行附近）、`// v1.10.0 hardening` 注释之前，插入以下整段（原样粘贴；`folderForPath`、`findFileInfo`、`downloadFileBytes`、`readLocalEntry` 都是本文件已有的 private 方法，照用）：
```kotlin
                // F17：改名下载——远端按原路径找文件，本机按新路径写文件。
                // 进度按新路径记：成功记 completedDownloads（新路径），失败记
                // failedPaths（新路径），与 v1.10.0 的部分同步规则一致。
                for ((remoteEntry, destPath) in transfer.renamedDownloads) {
                    val renamedEntry = remoteEntry.copy(path = destPath)
                    tracker.fileStarted(destPath)
                    val bytes: ByteArray? = if (legacyTempDir != null) {
                        readLocalEntry(legacyTempDir, legacyExtras, remoteEntry.path)
                    } else {
                        val parentId = folderForPath(client, token, folderId, remoteEntry.path)
                        val info = findFileInfo(client, token, parentId, remoteEntry.path.substringAfterLast('/'))
                        if (info == null) null else downloadFileBytes(client, token, info.id)
                    }
                    if (bytes == null) {
                        tracker.downloadFailed(renamedEntry)
                        continue
                    }
                    tracker.checkCancelled()
                    writeLocalEntry(filesDir, onExtraFile, destPath, bytes)
                    tracker.downloadDone(renamedEntry)
                }
```
注意：`writeLocalEntry` 里 4 个 json（presets/history/authors/settings.json）按精确路径走 `onExtraFile`——改名后的 `presets（云端）.json` 不匹配，落成普通文件，不会被当成设置加载。这是故意的：改名那份只留着看，不覆盖当前设置。

**改动 10——`app/src/main/java/com/lingguang/toolkit/DriveSyncActivity.kt`：冲突页加第三个选项。**
定位锚点：每行三个按钮的声明处（原样存在）：
```kotlin
            val rowButtons = ArrayList<Pair<Button, Button>>()
```
改成：
```kotlin
            val rowButtons = ArrayList<Triple<Button, Button, Button>>()
```
定位锚点：每行 `refreshRow()`（原样存在）：
```kotlin
            fun refreshRow() {
                val picked = decisions[file.path]
                btnLocal.text = if (picked == com.lingguang.toolkit.core.drive.PerFileConflict.Side.LOCAL) "✓ 用本地的" else "用本地的"
                btnRemote.text = if (picked == com.lingguang.toolkit.core.drive.PerFileConflict.Side.REMOTE) "✓ 用 Drive 的" else "用 Drive 的"
            }
```
改成：
```kotlin
            lateinit var btnBoth: Button
            fun refreshRow() {
                val picked = decisions[file.path]
                btnLocal.text = if (picked == com.lingguang.toolkit.core.drive.PerFileConflict.Side.LOCAL) "✓ 用本地的" else "用本地的"
                btnRemote.text = if (picked == com.lingguang.toolkit.core.drive.PerFileConflict.Side.REMOTE) "✓ 用 Drive 的" else "用 Drive 的"
                btnBoth.text = if (picked == com.lingguang.toolkit.core.drive.PerFileConflict.Side.BOTH) "✓ 两个都留" else "两个都留"
            }
```
定位锚点：`btnRemote = button("用 Drive 的") {` 一段闭合后、`row.addView(btnLocal)` 之前，插入以下整段（原样粘贴）：
```kotlin
            btnBoth = button("两个都留") {
                decisions[file.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.BOTH
                refreshRow()
                refreshPreview()
            }
```
定位锚点：`row.addView(btnLocal)` 与 `row.addView(btnRemote)` 两行之间，插入一行：
```kotlin
            row.addView(btnBoth)
```
定位锚点：`rowButtons.add(btnLocal to btnRemote)` 一行，改成：
```kotlin
            rowButtons.add(Triple(btnLocal, btnRemote, btnBoth))
```
定位锚点：快捷键两段（原样存在）：
```kotlin
        shortcuts.addView(button("全部用本地的") {
            for (f in conflict.conflictedFiles) decisions[f.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.LOCAL
            for ((b, _) in rowButtons) b.text = "✓ 用本地的"
            for ((_, b) in rowButtons) b.text = "用 Drive 的"
            refreshPreview()
        })
        shortcuts.addView(button("全部用 Drive 的") {
            for (f in conflict.conflictedFiles) decisions[f.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.REMOTE
            for ((b, _) in rowButtons) b.text = "用本地的"
            for ((_, b) in rowButtons) b.text = "✓ 用 Drive 的"
            refreshPreview()
        })
```
改成：
```kotlin
        shortcuts.addView(button("全部用本地的") {
            for (f in conflict.conflictedFiles) decisions[f.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.LOCAL
            for ((b, _, _) in rowButtons) b.text = "✓ 用本地的"
            for ((_, b, _) in rowButtons) b.text = "用 Drive 的"
            for ((_, _, b) in rowButtons) b.text = "两个都留"
            refreshPreview()
        })
        shortcuts.addView(button("全部用 Drive 的") {
            for (f in conflict.conflictedFiles) decisions[f.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.REMOTE
            for ((b, _, _) in rowButtons) b.text = "用本地的"
            for ((_, b, _) in rowButtons) b.text = "✓ 用 Drive 的"
            for ((_, _, b) in rowButtons) b.text = "两个都留"
            refreshPreview()
        })
        shortcuts.addView(button("全部两个都留") {
            for (f in conflict.conflictedFiles) decisions[f.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.BOTH
            for ((b, _, _) in rowButtons) b.text = "用本地的"
            for ((_, b, _) in rowButtons) b.text = "用 Drive 的"
            for ((_, _, b) in rowButtons) b.text = "✓ 两个都留"
            refreshPreview()
        })
```
定位锚点：`refreshPreview()` 里 `for (line in preview.deferredLines) append("\n${line.lineText("？")}")` 一行之后，插入一行：
```kotlin
                for ((e, dest) in preview.renamedDownloads) append("\n⧉ ${e.path} → $dest（另存 Drive 的副本）")
```
定位锚点：整批按钮 `col.addView(button("整批合并：保留两边的新文件") {` 一段闭合后、`dialog.show()` 之前，插入以下整段（原样粘贴）：
```kotlin
        col.addView(button("整批两个都留：每个文件各留一份") {
            dialog.dismiss()
            applyConflictChoice(DriveSync.ConflictChoice.KEEP_BOTH)
        })
```

### 3. 新增文件

无。本节只改 `core/.../drive/PerFileConflict.kt`、`app/.../DriveSync.kt`、`app/.../DriveSyncActivity.kt` 三处，不新增文件。

### 4. 构建与测试命令

1. `./build.sh`（预期：BUILD SUCCESSFUL；全量测试 336 通过 0 失败——基线 330 + 本节 6 个新方法）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/drive/PerFileConflictBothTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerFileConflictBothTest {
    private fun entry(path: String, sha: String, size: Long = 10L, mtime: Long = 1000L) =
        SyncManifest.Entry(path = path, sha256 = sha, size = size, mtimeMillis = mtime)

    private fun manifest(vararg entries: SyncManifest.Entry) =
        SyncManifest.Manifest(appVersion = "1.17.0", createdMillis = 0L, entries = entries.toList())

    @Test fun keepBothNameWithExt() {
        assertEquals("bundles/x（云端）.json", PerFileConflict.keepBothName("bundles/x.json"))
    }

    @Test fun keepBothNameNoExt() {
        assertEquals("presets（云端）", PerFileConflict.keepBothName("presets"))
    }

    @Test fun keepBothNameNested() {
        assertEquals("a/b/c.tar（云端）.gz", PerFileConflict.keepBothName("a/b/c.tar.gz"))
    }

    @Test fun applyBothKeepsLocalAndRenamesRemote() {
        val local = manifest(entry("presets.json", "aaa"))
        val remote = manifest(entry("presets.json", "bbb"))
        val base = manifest(entry("presets.json", "000"))
        val result = PerFileConflict.apply(local, remote, base, mapOf("presets.json" to PerFileConflict.Side.BOTH))
        assertTrue(result.upload.none { it.path == "presets.json" })
        assertTrue(result.download.none { it.path == "presets.json" })
        assertEquals(listOf("presets（云端）.json"), result.renamedDownloads.map { it.destPath })
        assertEquals("bbb", result.renamedDownloads.single().entry.sha256)
        assertTrue(result.deferred.isEmpty())
    }

    @Test fun applyBothManifestHasRenamed() {
        val local = manifest(entry("presets.json", "aaa"))
        val remote = manifest(entry("presets.json", "bbb"))
        val base = manifest(entry("presets.json", "000"))
        val result = PerFileConflict.apply(local, remote, base, mapOf("presets.json" to PerFileConflict.Side.BOTH))
        val renamed = result.mergedManifest.byPath()["presets（云端）.json"]
        assertEquals("bbb", renamed?.sha256)
        assertEquals("aaa", result.mergedManifest.byPath()["presets.json"]?.sha256)
    }

    @Test fun previewShowsRenamed() {
        val local = manifest(entry("presets.json", "aaa"))
        val remote = manifest(entry("presets.json", "bbb"))
        val base = manifest(entry("presets.json", "000"))
        val preview = PerFileConflict.preview(local, remote, base, mapOf("presets.json" to PerFileConflict.Side.BOTH))
        assertEquals(1, preview.renamedDownloads.size)
        assertEquals("presets（云端）.json", preview.renamedDownloads.single().destPath)
    }
}
```
跑 `./build.sh` 后在测试报告里确认这 6 个方法名出现且通过。
3. 核对命令（预期：14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
其中三个位置参数按实际产物路径填（`./build.sh` 产物在 `app/build/outputs/apk/` 下，源码 ZIP 在项目根目录）。

### 5. 验收清单

- [ ] 造一个双边冲突（本机与 Drive 各改 `presets.json`），冲突页每行出现三个按钮：用本地的、用 Drive 的、两个都留。
- [ ] 点“两个都留”再点“应用选择”，同步完本机同时有 `presets.json`（本地内容）与 `presets（云端）.json`（Drive 内容）；再同步一次，不再报冲突。
- [ ] 点“全部两个都留”，3 个冲突文件各留一份，改名都不重。
- [ ] 点“整批两个都留”，同上，一步完成。
- [ ] 没选的文件点“应用选择”后仍是冲突，下次同步继续问。
- [ ] 红线核对：`grep -rn "ClipboardManager\|getPrimaryClip\|CrashLog\|last_crash" app/src/main/java/com/lingguang/toolkit/DriveSync.kt app/src/main/java/com/lingguang/toolkit/DriveSyncActivity.kt core/src/main/java/com/lingguang/toolkit/core/drive/PerFileConflict.kt` 无输出；Library / Installed 页签进入逻辑与视觉无变化；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **改名后缀要不要可改**：现在固定“（云端）”；是否让用户在冲突页改后缀文字。
2. **改名那份要不要进下次同步**：现在改名文件进合并清单，下次同步按新路径认；是否改成改名文件不同步、只留本机。
3. **整批两个都留要不要确认**：现在点完直接执行；文件多时是否先弹一次汇总确认。

---

## F18 应用内反馈与日志导出

### 1. 目标

应用里加一个反馈导出：把应用版本、机型、系统版本、全部任务日志打成一个文本文件，一键分享出去。文件里只含版本、机型与任务日志，绝不含 Drive 账号、令牌、密钥。

### 2. 改哪几个文件

**前置核实（已读过代码）：** `JobLogStore`（`dir/file/append/read/list/delete`；日志在 `<files>/joblogs/<jobId>.log`；`list()` 按修改时间倒序）；`JobLogActivity`（`EXTRA_JOB_ID = "job_id"`、`EXTRA_TITLE = "title"`；`UiKit.simpleScreen("任务日志：$title")`；分享按钮用 `FileProvider.getUriForFile(this, "$packageName.fileprovider", file)` + `ACTION_SEND` + `text/plain` + chooser `"分享任务日志"`；删除按钮调 `JobLogStore.delete`）；**`JobLogActivity` 现在没有入口**（全树 grep `JobLogActivity` 只剩它自己与 `JobLogStore.kt` 的注释，没有任何 `Intent(..., JobLogActivity::class.java)`——旧 View 界面删干净后丢了入口，本节不修它，另开反馈页）；`MainActivity` 溢出菜单（第 195–214 行）：`OverflowMenu(listOf("入门教程" to {...}, "常见问题" to {...}, "兼容性检查" to {...}, "自动检查（关注作者）" to {...}))`，每项是 `"文案" to { startActivity(Intent(this@MainActivity, XxxActivity::class.java)) }`；`BuildConfig.VERSION_NAME` / `VERSION_CODE`（`MainActivity.kt` 第 913/1274 行在用）；`UiKit.button(context, text, onClick)`（第 161 行）、`UiKit.simpleScreen`；`app/src/main/res/xml/file_paths.xml`：`<cache-path name="shared" path="." />`、`<files-path name="bundles" path="bundles/" />`、`<files-path name="output" path="output/" />`——**注意：`filesDir/joblogs/` 不在分享路径里**，所以 `JobLogActivity` 现在的“分享日志”按钮在真机上会抛错，这是已发现的旧问题，本节不动它；反馈文件放 `cacheDir/feedback/`，走已覆盖的 `cache-path`。`AndroidManifest` 里 Activity 注册范式：`<activity android:name=".ScheduledBatchLogActivity" android:exported="false" android:label="定时批量运行记录" />`（F7 核实过）。

**改动 1——新增文件 `app/src/main/java/com/lingguang/toolkit/FeedbackExport.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * F18：反馈包导出。文件里只含：应用版本、机型、系统版本、任务日志。
 * 绝不含：Drive 账号、令牌（access/refresh token）、OAuth client ID、
 * 密钥、设置原文。只读 JobLogStore，不读 DriveSync 的任何存储。
 */
object FeedbackExport {
    /** 反馈包正文上限 512KB；超出的丢最旧的日志，见 selectLogs。 */
    const val MAX_BYTES = 512 * 1024

    fun dir(context: Context): File = File(context.cacheDir, "feedback").also { it.mkdirs() }

    fun header(context: Context): String = buildString {
        appendLine("灵光打包反馈包")
        appendLine("应用版本：${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）")
        appendLine("机型：${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("系统：Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）")
        appendLine("时间：${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())}")
    }

    /**
     * 纯逻辑：日志已按新到旧排好；从新往旧取，总字节不超 maxBytes；
     * 一条都取不下时取最新一条截断到 maxBytes；丢掉的记数返回。
     * 每条占的字节 = "===== <名> =====\n" + 正文 + "\n" 的 UTF-8 长度。
     */
    fun selectLogs(
        logs: List<Pair<String, String>>,
        maxBytes: Int = MAX_BYTES,
    ): Pair<List<Pair<String, String>>, Int> {
        if (logs.isEmpty()) return emptyList<Pair<String, String>>() to 0
        var used = 0
        val kept = ArrayList<Pair<String, String>>()
        for ((name, text) in logs) {
            val bytes = ("===== $name =====\n$text\n").toByteArray(Charsets.UTF_8).size
            if (used + bytes > maxBytes) break
            kept.add(name to text)
            used += bytes
        }
        if (kept.isEmpty()) {
            val (name, text) = logs.first()
            val head = text.toByteArray(Charsets.UTF_8).take(maxBytes).toByteArray()
            return listOf(name to String(head, Charsets.UTF_8)) to (logs.size - 1)
        }
        return kept to (logs.size - kept.size)
    }

    /** 打包：头 + 全部任务日志（新到旧），写到 cacheDir/feedback/ 下。 */
    fun buildFeedbackFile(context: Context): File {
        val logs = JobLogStore.list(context).map { f ->
            f.name to JobLogStore.read(context, f.nameWithoutExtension)
        }
        val (kept, dropped) = selectLogs(logs)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date())
        val out = File(dir(context), "feedback-$stamp.txt")
        out.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write(header(context))
            w.write("\n")
            for ((name, text) in kept) {
                w.write("===== $name =====\n")
                w.write(text)
                w.write("\n")
            }
            if (dropped > 0) w.write("（其余 $dropped 个日志因大小略去）\n")
        }
        return out
    }

    /** 分享：FileProvider + ACTION_SEND（与 JobLogActivity 的分享按钮同一写法）。 */
    fun shareFeedback(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "灵光打包反馈")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "分享反馈包"))
    }

    fun deleteOldFeedback(context: Context) {
        dir(context).deleteRecursively()
    }
}
```
注意：`JobLogStore.list()` 返回的文件名是 `<jobId>.log`，`f.nameWithoutExtension` 就是 jobId，与 `JobLogStore.read(context, jobId)` 的参数一致。

**改动 2——新增文件 `app/src/main/java/com/lingguang/toolkit/FeedbackActivity.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.lingguang.toolkit.UiKit.simpleScreen

/** F18：反馈页。预览头信息，一键导出并分享反馈包。 */
class FeedbackActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = simpleScreen("反馈与日志导出")
        val preview = TextView(this).apply {
            text = FeedbackExport.header(this@FeedbackActivity) +
                "\n任务日志共 ${JobLogStore.list(this@FeedbackActivity).size} 个，" +
                "导出时按新到旧取，最多 ${FeedbackExport.MAX_BYTES / 1024}KB。\n" +
                "文件里只有版本、机型与任务日志，不含账号与令牌。"
            textSize = 13f
            setTextIsSelectable(true)
            setPadding(0, 16, 0, 0)
        }
        col.addView(preview)
        col.addView(UiKit.button(this, "导出并分享反馈包") {
            val file = FeedbackExport.buildFeedbackFile(this)
            FeedbackExport.shareFeedback(this, file)
        })
        col.addView(UiKit.button(this, "删除旧反馈包") {
            FeedbackExport.deleteOldFeedback(this)
            toast("旧反馈包已删除")
        })
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }
}
```

**改动 3——`app/src/main/AndroidManifest.xml`：注册新 Activity。**
定位锚点（原样存在）：
```xml
        <activity
            android:name=".ScheduledBatchLogActivity"
            android:exported="false"
            android:label="定时批量运行记录" />
```
在该段之后加一段（原样粘贴）：
```xml
        <activity
            android:name=".FeedbackActivity"
            android:exported="false"
            android:label="反馈与日志导出" />
```

**改动 4——`app/src/main/java/com/lingguang/toolkit/MainActivity.kt`：溢出菜单加入口。**
定位锚点（原样存在，第 210–212 行）：
```kotlin
                                "自动检查（关注作者）" to {
                                    startActivity(Intent(this@MainActivity, AutoCheckActivity::class.java))
                                },
```
在该段之后、右括号 `),` 之前加一段（原样粘贴）：
```kotlin
                                "反馈与日志导出" to {
                                    startActivity(Intent(this@MainActivity, FeedbackActivity::class.java))
                                },
```

### 3. 新增文件

- `app/src/main/java/com/lingguang/toolkit/FeedbackExport.kt`（见改动 1 全文）。
- `app/src/main/java/com/lingguang/toolkit/FeedbackActivity.kt`（见改动 2 全文）。

### 4. 构建与测试命令

1. `./build.sh`（预期：BUILD SUCCESSFUL；全量测试 334 通过 0 失败——基线 330 + 本节 4 个新方法）。
2. 新增 JVM 测试文件 `app/src/test/java/com/lingguang/toolkit/FeedbackExportTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackExportTest {
    @Test fun truncateKeepsAllUnderCap() {
        val logs = listOf("a.log" to "aaa", "b.log" to "bbb")
        val (kept, dropped) = FeedbackExport.selectLogs(logs, maxBytes = 10_000)
        assertEquals(2, kept.size)
        assertEquals(0, dropped)
    }

    @Test fun truncateDropsOldest() {
        val logs = listOf("new.log" to "n".repeat(100), "old.log" to "o".repeat(100))
        val (kept, dropped) = FeedbackExport.selectLogs(logs, maxBytes = 150)
        assertEquals(listOf("new.log"), kept.map { it.first })
        assertEquals(1, dropped)
    }

    @Test fun truncateEmpty() {
        val (kept, dropped) = FeedbackExport.selectLogs(emptyList(), maxBytes = 100)
        assertTrue(kept.isEmpty())
        assertEquals(0, dropped)
    }

    @Test fun truncateBoundary() {
        val one = "x".repeat(50)
        val logs = listOf("a.log" to one, "b.log" to one)
        val single = ("===== a.log =====\n$one\n").toByteArray(Charsets.UTF_8).size
        val (kept, _) = FeedbackExport.selectLogs(logs, maxBytes = single)
        assertEquals(listOf("a.log"), kept.map { it.first })
    }
}
```
跑 `./build.sh` 后在测试报告里确认这 4 个方法名出现且通过。
3. 核对命令（预期：14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
其中三个位置参数按实际产物路径填（`./build.sh` 产物在 `app/build/outputs/apk/` 下，源码 ZIP 在项目根目录）。

### 5. 验收清单

- [ ] 首页右上角菜单出现“反馈与日志导出”，点开是反馈页，预览里有机型与版本号。
- [ ] 点“导出并分享反馈包”，弹出分享框；分享出的文件第一行是“灵光打包反馈包”，含版本号、机型、系统版本，后面是任务日志。
- [ ] 反馈文件里 `grep -i "client_id\|access_token\|refresh_token" <文件>` 无输出（绝不含 Drive 账号与令牌）。
- [ ] 日志超过 512KB 时，文件末尾有“其余 N 个日志因大小略去”，最新日志都在。
- [ ] 点“删除旧反馈包”，`cacheDir/feedback/` 被清空。
- [ ] 红线核对：`grep -rn "ClipboardManager\|getPrimaryClip\|CrashLog\|last_crash" app/src/main/java/com/lingguang/toolkit/FeedbackExport.kt app/src/main/java/com/lingguang/toolkit/FeedbackActivity.kt app/src/main/java/com/lingguang/toolkit/MainActivity.kt` 无输出；Library / Installed 页签进入逻辑与视觉无变化；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **反馈发给谁**：现在只弹出系统分享框、用户自己选；是否固定发到指定邮箱或指定聊天。
2. **要不要带截图**：现在只有文字；是否在反馈页加“附一张当前页截图”选项。
3. **JobLogActivity 旧分享按钮**：它分享的 `filesDir/joblogs/` 不在 `file_paths.xml` 的分享路径里，真机上会抛错；是否顺手修（把 joblogs 移到 `cacheDir` 或把路径加进 `file_paths.xml`）。

---

## F19 提取速度与流量统计

### 1. 目标

每任务显示下载速度与流量，批量结束出汇总：提取任务卡片实时显示已下载流量，任务完成时记下平均速度与总流量，整批跑完后写一条汇总（成功/失败/取消/共计、总流量）进任务日志并弹通知。

### 2. 改哪几个文件

**改动 1——新增 core 文件（见第 3 节 `SpeedFormat.kt`）：** 格式化函数，不改现有文件。

**改动 2——`app/src/main/java/com/lingguang/toolkit/BatchService.kt`：任务卡片实时显示流量。**
定位锚点（原样存在，第 262–268 行）：
```kotlin
    private fun extractor(job: JobQueue.JobRecord): Extractor {
        val threads = AppSettings.getConcurrency(this)
        return Extractor(
            client = Extractor.defaultClient(threads),
            progress = { msg -> JobLogStore.append(this, job.id, msg) },
        )
    }
```
改成（只改这一处，其余不动）：
```kotlin
    private val downloadedBytes = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicLong>()

    private fun extractor(job: JobQueue.JobRecord): Extractor {
        val threads = AppSettings.getConcurrency(this)
        downloadedBytes[job.id] = java.util.concurrent.atomic.AtomicLong(0L)
        return Extractor(
            client = Extractor.defaultClient(threads),
            progress = { msg ->
                JobLogStore.append(this, job.id, msg)
                val done = downloadedBytes[job.id]?.get() ?: 0L
                queue.updateProgress(job.id, "$msg · 已下载 ${SpeedFormat.formatBytes(done)}")
            },
            onBytes = { n -> downloadedBytes[job.id]?.addAndGet(n) },
        )
    }
```
注意：`SpeedFormat` 在 core（`com.lingguang.toolkit.core.jobs.SpeedFormat`），按 `JobQueue` 的 import 方式加一行 import。

**改动 3——同一文件：提取完成记速度。**
定位锚点（原样存在，`runExtract` 内）：
```kotlin
        val result = ex.extract(meta, outDir, threads = AppSettings.getConcurrency(this))
        log(job, "提取完成：${result.fileCount} 个文件，${result.totalBytes / 1024} KB，" +
            "耗时 ${result.phaseMillis}，下载 ${result.downloaded} 个")
        HistoryStore.record(this, meta, outDir)
        queue.find(job.id)?.bundleDir = outDir.absolutePath
        if (finish) {
            queue.markDone(job.id, System.currentTimeMillis(),
                outputBytes = result.totalBytes,
                detail = "${meta.appName}：${result.fileCount} 个文件")
        }
```
改成（只改 `log` 与 `detail` 两处，其余不动）：
```kotlin
        val result = ex.extract(meta, outDir, threads = AppSettings.getConcurrency(this))
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000
        val speed = SpeedFormat.averageSpeedBytesPerSec(result.totalBytes, elapsedMs)
        log(job, "提取完成：${result.fileCount} 个文件，${SpeedFormat.formatBytes(result.totalBytes)}，" +
            "耗时 ${elapsedMs}ms，下载 ${result.downloaded} 个，平均速度 ${SpeedFormat.formatSpeed(speed)}")
        HistoryStore.record(this, meta, outDir)
        queue.find(job.id)?.bundleDir = outDir.absolutePath
        if (finish) {
            queue.markDone(job.id, System.currentTimeMillis(),
                outputBytes = result.totalBytes,
                detail = "${meta.appName}：${result.fileCount} 个文件，${SpeedFormat.formatBytes(result.totalBytes)}，${SpeedFormat.formatSpeed(speed)}")
        }
```
注意：`t0` 是 `runExtract` 里已有的 `val t0 = System.nanoTime()`（`log(job, "查询应用信息…")` 之前那一行），直接复用，不新建。

**改动 4——同一文件：作者主页提取同样记速度。**
定位命令（执行者先跑，确认行号再动手）：
```
grep -n "runProfileExtract" -A 70 app/src/main/java/com/lingguang/toolkit/BatchService.kt | grep -n "markDone\|totalBytes\|log(job" | head
```
在 `runProfileExtract` 里找到与改动 3 相同的 `log(job, "提取完成…")` 与 `markDone(..., outputBytes = totalBytes, ...)` 两处，按改动 3 的写法照改（`t0` 以定位到的实际变量为准；若该函数里没有 `t0`，在函数第一行加 `val t0 = System.nanoTime()`）。

**改动 5——同一文件：批量结束写汇总。**
定位锚点（原样存在，`dispatchLoop` 的 `finally` 块）：
```kotlin
        } finally {
            dispatcherRunning = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
```
改成（只在 `stopForeground` 之前插三行，其余不动）：
```kotlin
        } finally {
            dispatcherRunning = false
            val s = queue.summary()
            JobLogStore.append(this, "batch-summary", s.format())
            updateNotification("批量完成：成功 ${s.succeeded} / 失败 ${s.failed} / 取消 ${s.cancelled} / 共 ${s.total}，${SpeedFormat.formatBytes(s.totalBytes)}")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
```
复用的现成方法（不改）：`JobQueue.summary()`（返回 `Summary(total, succeeded, failed, cancelled, totalMillis, totalBytes, failures)`）、`Summary.format()`（第一行“批量任务汇总”，第二行“成功 X / 失败 Y / 取消 Z / 共 N”）、`JobLogStore.append(context, jobId, line)`（写 `filesDir/joblogs/batch-summary.log`）、`queue.updateProgress(id, line)`。

**改动 6——`core/src/main/java/com/lingguang/toolkit/core/extract/Extractor.kt`：加 `onBytes` 回调。**
定位命令（执行者先跑，确认构造器与下载函数的真名再动手）：
```
grep -n "class Extractor" -A 8 core/src/main/java/com/lingguang/toolkit/core/extract/Extractor.kt
grep -n "fun .*download\|private fun dl\|suspend fun " core/src/main/java/com/lingguang/toolkit/core/extract/Extractor.kt | head
```
- 在构造器参数里、`progress` 之后加一个参数（默认值空实现，不影响现有调用处）：`onBytes: (Long) -> Unit = {}`。
- 在下载函数（以定位到的真名为准）成功拿到字节数组后、返回之前，加一行 `onBytes(bytes.size.toLong())`；嗅探下载成功处（`[SNIFF-OK]` 那一行附近）同样加一行 `onBytes(dest.length())`。

### 3. 新增文件

**新增文件 1——`core/src/main/java/com/lingguang/toolkit/core/jobs/SpeedFormat.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit.core.jobs

/** 流量与速度格式化（F19）：纯函数，无 Android API。 */
object SpeedFormat {

    fun formatBytes(bytes: Long): String = when {
        bytes < 0 -> "0 B"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024 * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        else -> "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    }

    fun formatSpeed(bytesPerSec: Double): String = formatBytes(bytesPerSec.toLong()) + "/s"

    /** 平均速度（字节/秒）；耗时 ≤0 时返回 0.0，不抛。 */
    fun averageSpeedBytesPerSec(totalBytes: Long, elapsedMillis: Long): Double {
        if (elapsedMillis <= 0) return 0.0
        return totalBytes * 1000.0 / elapsedMillis
    }
}
```

### 4. 构建与测试命令

1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/jobs/SpeedFormatTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.jobs
// 1. formatBytes：0→"0 B"，1023→"1023 B"，1024→"1.0 KB"，1536→"1.5 KB"，1048576→"1.0 MB"，1073741824→"1.0 GB"。
// 2. formatSpeed：0.0→"0 B/s"，1024.0→"1.0 KB/s"，1536.0→"1.5 KB/s"。
// 3. averageSpeedBytesPerSec：(2048, 1000)→2048.0；(1024, 0)→0.0；(1024, -5)→0.0。
// 4. formatBytes(1536) 与 formatSpeed(1536.0) 的数值部分一致（"1.5 KB" 与 "1.5 KB/s"）。
// 方法名：formatBytesBoundaries、formatSpeedValues、averageSpeedComputation、bytesAndSpeedAgree。
```
跑 `./build.sh` 后在测试报告里确认这 4 个方法名出现且通过（单节总数 334）。
3. 核对命令（依次跑，预期 14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
三个位置参数按实际产物路径填。

### 5. 验收清单

- [ ] 提取一个 20MB 以上的应用，任务卡片在下载中显示“已下载 X KB”字样，且数字会变。
- [ ] 任务完成时卡片详情写着“共 X MB，Y KB/s”；`adb shell` 进 `filesDir/joblogs/<jobId>.log` 能看到同一行。
- [ ] 批量跑 3 个任务全结束后，`filesDir/joblogs/batch-summary.log` 里有“批量任务汇总”与“成功 3 / 失败 0”；通知栏显示同样的汇总。
- [ ] 红线核对：`grep -rn "clipboard\|ClipboardManager" app/src/main/java/com/lingguang/toolkit/BatchService.kt` 无输出；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **速度口径**：本节速度 = 任务总流量 / 任务总耗时（含查询应用信息的时间）；是否改成只算下载阶段耗时（去掉查询时间）。
2. **汇总入口**：汇总只写进 `batch-summary.log` 并弹通知；是否还要在任务队列页单独开一个“批量汇总”入口。
3. **失败任务的速度**：失败任务的 `detail` 里是否也写已下载流量与平均速度（现状：只写成功任务）。

---

## F20 封面图缓存与离线占位

### 1. 目标

封面图落磁盘缓存（LRU 上限写死 50MB），离线时显示占位图不报错：封面先查内存、再查磁盘、最后才联网；离线或下载失败时保持占位图，绝不闪退、不转圈。

### 2. 改哪几个文件

**改动 1——新增 core 文件（见第 3 节 `CoverDiskCache.kt`）：** 磁盘缓存纯逻辑，不改现有文件。

**改动 2——`app/src/main/java/com/lingguang/toolkit/CoverLoader.kt`：整文件替换。**
定位锚点（原文件全文共约 60 行，`object CoverLoader`，内存 `LruCache<String, Bitmap>(8 * 1024 * 1024)`，`load(url: String?, imageView: ImageView)`，占位图 `R.drawable.app_icon`，3 线程 `executor`，tag 防复用——原文照录在第 3 节新文件里，改动处只标在注释里）。把整个文件替换成第 3 节给出的完整新内容（照搬，一字不改）。替换后行为对照：
- 内存命中：直接 `setImageBitmap`，不变。
- 磁盘命中：`executor` 线程读盘，`imageView.post` 回主线程设置，不变 tag 检查。
- 联网成功：`cache.put` 内存 + `disk.put` 磁盘，tag 检查后设置。
- 联网失败/离线/空 URL：保持 `R.drawable.app_icon` 占位图，不抛、不重试、不转圈。
- 磁盘缓存目录：`File(imageView.context.filesDir, "covers")`；上限写死 `50L * 1024 * 1024`（50MB），在 `CoverDiskCache` 的默认值里，不在调用处改。

### 3. 新增文件

**新增文件 1——`core/src/main/java/com/lingguang/toolkit/core/cover/CoverDiskCache.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit.core.cover

import java.io.File
import java.security.MessageDigest

/**
 * 封面图磁盘缓存（F20）：纯 JVM，无 Android API。
 * 文件名 = URL 的 SHA-256 十六进制 + ".bin"；上限 50MB，超了按最后修改时间从旧到新删。
 */
class CoverDiskCache(
    private val dir: File,
    private val maxBytes: Long = 50L * 1024 * 1024,
) {

    fun fileFor(url: String): File {
        val hex = MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$hex.bin")
    }

    fun get(url: String): ByteArray? {
        val f = fileFor(url)
        if (!f.isFile) return null
        return runCatching { f.readBytes() }.getOrNull()
    }

    fun put(url: String, bytes: ByteArray) {
        runCatching {
            dir.mkdirs()
            fileFor(url).writeBytes(bytes)
            prune()
        }
    }

    fun totalBytes(): Long =
        dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun prune() {
        var total = totalBytes()
        if (total <= maxBytes) return
        dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.lastModified() }
            ?.forEach { f ->
                if (total <= maxBytes) return
                val size = f.length()
                if (f.delete()) total -= size
            }
    }
}
```

**新增文件 2——`app/src/main/java/com/lingguang/toolkit/CoverLoader.kt`（完整替换内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import com.lingguang.toolkit.core.cover.CoverDiskCache
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 封面图加载（F20 改后）：内存 8MB → 磁盘 50MB → 联网，三级。
 * 离线或下载失败保持占位图（R.drawable.app_icon），不抛、不重试。
 */
object CoverLoader {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val executor = Executors.newFixedThreadPool(3)
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun load(url: String?, imageView: ImageView) {
        if (url.isNullOrBlank()) {
            imageView.setImageResource(R.drawable.app_icon)
            return
        }
        cache.get(url)?.let {
            imageView.setImageBitmap(it)
            return
        }
        imageView.setImageResource(R.drawable.app_icon)
        imageView.tag = url
        val disk = CoverDiskCache(File(imageView.context.filesDir, "covers"))
        executor.execute {
            try {
                disk.get(url)?.let { bytes ->
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bmp != null) {
                        cache.put(url, bmp)
                        imageView.post { if (imageView.tag == url) imageView.setImageBitmap(bmp) }
                        return@execute
                    }
                }
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@execute
                    val bytes = resp.body?.bytes() ?: return@execute
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: return@execute
                    disk.put(url, bytes)
                    cache.put(url, bmp)
                    imageView.post {
                        if (imageView.tag == url) imageView.setImageBitmap(bmp)
                    }
                }
            } catch (_: Exception) {
                // 离线/失败：保持占位图。
            }
        }
    }
}
```

### 4. 构建与测试命令

1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/cover/CoverDiskCacheTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.cover
// 用临时目录（createTempDir）做 dir，maxBytes 传小值（如 100）方便触发清理：
// 1. fileFor：同一 URL 两次结果相同；文件名是 64 位十六进制 + ".bin"。
// 2. put 后 get：写 3 个字节数组，读回逐字节相同；没写过的 URL 返回 null。
// 3. prune：maxBytes=100，先后 put 60 字节、60 字节、60 字节，totalBytes() ≤ 100，且最早那份已被删。
// 4. put 一个损坏文件后 get：直接往 fileFor(url) 写 3 个随机字节，get 返回这 3 个字节（本类只管字节，不管解码）。
// 方法名：fileNameIsSha256、putGetRoundTrip、pruneKeepsUnderCap、rawBytesRoundTrip。
```
跑 `./build.sh` 后在测试报告里确认这 4 个方法名出现且通过（单节总数 334）。
3. 核对命令（依次跑，预期 14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
三个位置参数按实际产物路径填。

### 5. 验收清单

- [ ] 联网打开作者主页，封面正常显示；杀掉应用重进同一页，封面秒出（走磁盘，不重新下载）。
- [ ] 开飞行模式打开作者主页：有缓存的封面正常显示，没缓存的显示占位图，不闪退、不转圈。
- [ ] `adb shell` 进 `filesDir/covers`，文件总数 ≤ 50MB；反复刷不同作者主页后总数仍 ≤ 50MB。
- [ ] 红线核对：`grep -rn "clipboard\|ClipboardManager" app/src/main/java/com/lingguang/toolkit/CoverLoader.kt` 无输出；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **上限数值**：本节写死 50MB；是否改成 20MB / 100MB，还是做成设置项。
2. **占位图**：离线占位沿用 `R.drawable.app_icon`；是否换一张专门的灰色占位图。
3. **缓存清理入口**：是否在设置里加一个“清除封面缓存”按钮（现状：只靠 LRU 自动清）。

---

## F21 预设发现与导入增强

### 1. 目标

从粘贴的文本里解析预设并导入，带版本与最低版本校验：粘贴一段含一个或多个预设 JSON 的文本，逐块解析，列出有效与无效，逐个按版本警告与最低版本拦截导入；被最低版本拦住的给“仍要导入”二次确认。

### 2. 改哪几个文件

**改动 1——`core/src/main/java/com/lingguang/toolkit/core/jobs/PresetGallery.kt`：加两个函数。**
定位锚点（原样存在）：
```kotlin
    fun parsePresetFromText(text: String): PackagingPreset? {
        val obj = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(text) as? JsonObject
        }.getOrNull() ?: return null
        val preset = PackagingPreset.fromJson(obj) ?: return null
        if (preset.name.isBlank()) return null
        if (preset.targetSdk !in ALLOWED_TARGET_SDKS) return null
        if (preset.iconChoice !in ALLOWED_ICON_CHOICES) return null
        if (!PackageNameValidator.validate(preset.packagePrefix).ok) return null
        return preset
    }
```
改成：先把函数体里的校验抽成一个私有函数，再加两个新函数（原样粘贴，放在 `parsePresetFromText` 之后）：
```kotlin
    fun parsePresetFromText(text: String): PackagingPreset? {
        val obj = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(text) as? JsonObject
        }.getOrNull() ?: return null
        return validatePreset(obj)
    }

    private fun validatePreset(obj: JsonObject): PackagingPreset? {
        val preset = PackagingPreset.fromJson(obj) ?: return null
        if (preset.name.isBlank()) return null
        if (preset.targetSdk !in ALLOWED_TARGET_SDKS) return null
        if (preset.iconChoice !in ALLOWED_ICON_CHOICES) return null
        if (!PackageNameValidator.validate(preset.packagePrefix).ok) return null
        return preset
    }

    /** F21：把一段文本切成若干个顶层 JSON 对象块（大括号配对，字符串内的大括号不算）。 */
    fun splitPresetJsonBlocks(text: String): List<String> {
        val blocks = ArrayList<String>()
        var depth = 0
        var inString = false
        var escaped = false
        var start = -1
        for (i in text.indices) {
            val c = text[i]
            if (inString) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') inString = false
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> {
                    if (depth == 0) start = i
                    depth++
                }
                '}' -> {
                    depth--
                    if (depth == 0 && start >= 0) {
                        blocks.add(text.substring(start, i + 1))
                        start = -1
                    }
                    if (depth < 0) depth = 0
                }
            }
        }
        return blocks
    }

    /**
     * F21：解析一个预设 JSON 文本，同时读出可选的 "minVersion" 字段（缺省为 1）。
     * 校验与 parsePresetFromText 完全相同；minVersion 不是 PackagingPreset 的字段，只随结果返回。
     */
    fun parsePresetWithMinVersion(text: String): Pair<PackagingPreset, Int>? {
        val obj = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(text) as? JsonObject
        }.getOrNull() ?: return null
        val preset = validatePreset(obj) ?: return null
        val minVersion = obj["minVersion"]?.jsonPrimitive?.intOrNull?.coerceAtLeast(1) ?: 1
        return preset to minVersion
    }
```
注意：`intOrNull` 需 import（同一文件顶部已有 `kotlinx.serialization.json.intOrNull` 的 import 方式，按 `Presets.kt` 的写法补一行 `import kotlinx.serialization.json.intOrNull`）。

**改动 2——`app/src/main/java/com/lingguang/toolkit/MainActivity.kt`：加“从文本导入预设”入口。**
定位命令（执行者先跑，确认行号再动手）：
```
grep -n "showPresetUrlImport\|showImportedPresetConfirm\|fun fetchPresetFromUrl" app/src/main/java/com/lingguang/toolkit/MainActivity.kt
```
- 在调用 `showPresetUrlImport()` 的菜单项旁边，加一个菜单项“从文本导入预设”，点开调新函数 `showPresetTextImport()`（放在 `showPresetUrlImport()` 之后，原样粘贴）：
```kotlin
    private fun showPresetTextImport() {
        val input = EditText(this).apply {
            hint = "粘贴一个或多个预设 JSON，多个之间空一行"
            setText("")
            minLines = 6
        }
        AlertDialog.Builder(this)
            .setTitle("从文本导入预设")
            .setView(input)
            .setPositiveButton("解析") { _, _ -> parsePastedPresets(input.text.toString()) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun parsePastedPresets(text: String) {
        val blocks = com.lingguang.toolkit.core.jobs.PresetGallery.splitPresetJsonBlocks(text)
        if (blocks.isEmpty()) { toast("没找到预设 JSON"); return }
        val parsed = blocks.map { com.lingguang.toolkit.core.jobs.PresetGallery.parsePresetWithMinVersion(it) }
        val valid = parsed.filterNotNull()
        val invalidCount = parsed.size - valid.size
        if (valid.isEmpty()) { toast("这 $invalidCount 块都不是有效预设"); return }
        val lines = valid.map { (preset, _) ->
            com.lingguang.toolkit.core.jobs.PresetGallery.describe(preset)
        }
        AlertDialog.Builder(this)
            .setTitle("找到 ${valid.size} 个预设" + if (invalidCount > 0) "（${invalidCount} 块无效，已跳过）" else "")
            .setItems(lines.toTypedArray()) { _, which ->
                val (preset, minVersion) = valid[which]
                importPastedPreset(preset, minVersion)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun importPastedPreset(preset: PackagingPreset, minVersion: Int) {
        val entry = com.lingguang.toolkit.core.jobs.PresetIndex.IndexEntry(
            name = preset.name, url = "", minVersion = minVersion,
        )
        val enforcement = com.lingguang.toolkit.core.jobs.PresetIndex.enforceMinVersion(
            entry, BuildConfig.VERSION_CODE, userOverride = false,
        )
        if (!enforcement.allowed) {
            AlertDialog.Builder(this)
                .setTitle("版本不够")
                .setMessage(enforcement.message)
                .setPositiveButton("仍要导入") { _, _ -> importPastedPresetConfirmed(preset, entry) }
                .setNegativeButton("取消", null)
                .show()
            return
        }
        importPastedPresetConfirmed(preset, entry)
    }

    private fun importPastedPresetConfirmed(
        preset: PackagingPreset,
        entry: com.lingguang.toolkit.core.jobs.PresetIndex.IndexEntry,
    ) {
        showImportedPresetConfirm(preset, entry, minVersionOverride = false)
    }
```
注意：`showImportedPresetConfirm(preset, indexEntry, minVersionOverride)` 是已存在的方法（`fetchPresetFromUrl` 里调过），签名以定位结果为准；`PackagingPreset` 需 import（`com.lingguang.toolkit.core.jobs.PackagingPreset`，按文件里现成的全限定写法可直接用全限定名，不用 import）；`EditText` 与 `AlertDialog` 的 import 方式按 `showPresetUrlImport()` 里的写法照抄。

**改动 3——版本警告复用现成逻辑，不新写：** `showImportedPresetConfirm` 内部已调 `PresetGallery.importDecision(existing, preset)` 做同名高版本警告（v1.6.0），直接复用；本节不另加警告逻辑。

### 3. 新增文件

无新增文件。本节只改 `PresetGallery.kt` 与 `MainActivity.kt`。

### 4. 构建与测试命令

1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/jobs/PresetTextImportTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.jobs
// 预设 JSON 夹具用 PackagingPreset("测试", 28, ApkPackager.Orientation.PORTRAIT).toJson().toString() 现场生成：
// 1. splitPresetJsonBlocks：两段 JSON 中间夹一行废话，返回 2 块；每块都能被 parsePresetFromText 解析。
// 2. splitPresetJsonBlocks：description 里含 "}" 与 "{" 的 JSON（字符串内的大括号），不切错，仍为 1 块。
// 3. parsePresetWithMinVersion：JSON 里加 "minVersion": 99，返回 Pair 的第二项是 99；不加该字段返回 1；targetSdk 改成 99 返回 null。
// 4. enforceMinVersion：entry minVersion=99、appVersionCode=15 时 allowed=false；userOverride=true 时 allowed=true 且 overrideRecorded=true；minVersion=1 时 allowed=true 且 message=null。
// 方法名：splitBlocksFindsTwo、splitIgnoresBracesInStrings、minVersionParsedOrDefault、enforceBlocksWithoutOverride。
```
跑 `./build.sh` 后在测试报告里确认这 4 个方法名出现且通过（单节总数 334）。
3. 核对命令（依次跑，预期 14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
三个位置参数按实际产物路径填。

### 5. 验收清单

- [ ] 粘贴两段预设 JSON（中间空一行），解析后列表出 2 个，逐个点“导入”都能进确认框。
- [ ] 粘贴一段 minVersion=99 的预设：弹“版本不够”，点“仍要导入”才能进确认框，点“取消”不导入。
- [ ] 粘贴一段 targetSdk=99 的 JSON：解析后显示“1 块无效，已跳过”，不导入。
- [ ] 同名已有 v3 预设、粘贴 v2 的：确认框出现“已有更新的版本 v3，确定用 v2 覆盖吗？”警告。
- [ ] 红线核对：`grep -rn "clipboard\|ClipboardManager" app/src/main/java/com/lingguang/toolkit/MainActivity.kt` 无输出；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **批量导入**：本节列表是逐个点开导入；是否加一个“全部导入”按钮（有警告或拦截的逐个弹确认）。
2. **minVersion 字段归属**：本节 `minVersion` 只在导入时读，不存进 `PackagingPreset`；是否给 `PackagingPreset` 加一个 `minVersion` 字段持久化。
3. **文本来源**：本节只处理粘贴文本；是否同时支持从文件（.json/.txt）里读入。

---

## F22 壳模板多版本管理

### 1. 目标

壳模板可存多个版本，打包时按应用选版本，默认最新：模板资产按 `template-<sdk>-v<N>.apk` 命名多版本共存，预览页可挑版本（默认最新），打包时用选中的版本；构建脚本一次只产一个版本，旧版本原样保留。

### 2. 改哪几个文件

**改动 1——新增 core 文件（见第 3 节 `TemplateVersions.kt`）：** 版本号解析纯逻辑。

**改动 2——`core/src/main/java/com/lingguang/toolkit/core/apk/ApkPackager.kt`：`templateAssetFor` 加版本参数。**
定位锚点（原样存在，第 99–101 行）：
```kotlin
    fun templateAssetFor(targetSdk: Int, orientation: Orientation): String {
        require(targetSdk in TARGET_SDKS) { "unsupported targetSdk: $targetSdk" }
        return if (targetSdk == 28) "template-sq.apk" else "template-$targetSdk.apk"
    }
```
改成：
```kotlin
    fun templateAssetFor(targetSdk: Int, orientation: Orientation, version: String = "v1"): String {
        require(targetSdk in TARGET_SDKS) { "unsupported targetSdk: $targetSdk" }
        return if (targetSdk == 28) "template-sq-$version.apk" else "template-$targetSdk-$version.apk"
    }
```
注意：`orientation` 参数保留（签名不动，只加带默认值的 `version`），名字里一直不体现 orientation（v1.12.0 起横竖屏共用一个模板）。

**改动 3——`app/src/main/java/com/lingguang/toolkit/BatchService.kt`：`copyTemplateAsset` 传版本。**
定位锚点（原样存在，第 498–510 行）：
```kotlin
    private fun copyTemplateAsset(
        targetSdk: Int,
        orientation: ApkPackager.Orientation,
    ): File {
        val assetName = ApkPackager.templateAssetFor(targetSdk, orientation)
        val out = File(cacheDir, assetName)
        if (!out.exists()) {
            assets.open(assetName).use { input ->
                out.outputStream().use { input.copyTo(it) }
            }
        }
        return out
    }
```
改成：
```kotlin
    private fun copyTemplateAsset(
        targetSdk: Int,
        orientation: ApkPackager.Orientation,
        version: String,
    ): File {
        val assetName = ApkPackager.templateAssetFor(targetSdk, orientation, version)
        val out = File(cacheDir, assetName)
        if (!out.exists()) {
            assets.open(assetName).use { input ->
                out.outputStream().use { input.copyTo(it) }
            }
        }
        return out
    }
```
定位锚点：`runPackageOnDir` 里 `val template = copyTemplateAsset(preset.targetSdk, preset.orientation)` 一行，改成：
```kotlin
        val templateVersion = TemplateStore.resolve(this, preset.targetSdk, job.spec.templateVersion)
        val template = copyTemplateAsset(preset.targetSdk, preset.orientation, templateVersion)
```

**改动 4——`core/src/main/java/com/lingguang/toolkit/core/jobs/JobQueue.kt`：`JobSpec` 加模板版本字段。**
定位锚点（原样存在，第 25–42 行 `data class JobSpec`，字段为 `label`、`kind`、`input`、`presetName: String? = null`、`packageNameOverride: String? = null`、`versionCodeOverride: Int? = null`），在 `versionCodeOverride` 之后加一行：
```kotlin
        /** F22：壳模板版本（"v1" / "v2" / null = 最新）。null = 打包时按最新版解析。 */
        val templateVersion: String? = null,
```

**改动 5——新增 app 文件（见第 3 节 `TemplateStore.kt`）：** 版本解析与选择。

**改动 6——`app/src/main/java/com/lingguang/toolkit/AppSettings.kt`：全局默认模板版本。**
定位命令（执行者先跑，确认现有 getter/setter 的写法再动手）：
```
grep -n "fun getPresetName\|fun setPresetName" app/src/main/java/com/lingguang/toolkit/AppSettings.kt
```
按定位到的 `getPresetName` / `setPresetName` 的写法，在同一文件内照抄一对（键名 `"template_version"`，默认 `"latest"`）：
```kotlin
    fun getTemplateVersion(context: Context): String =
        prefs(context).getString("template_version", "latest") ?: "latest"

    fun setTemplateVersion(context: Context, version: String) {
        prefs(context).edit().putString("template_version", version).apply()
    }
```

**改动 7——`app/src/main/java/com/lingguang/toolkit/PreviewActivity.kt`：预览页挑版本。**
定位锚点（原样存在）：`btns` 的 `LinearLayout` 定义处与 `btns.addView(btnShareCard)` / `btns.addView(btnPackage)` 两行、`root.addView(btns)` 一行。在 `root.addView(btns)` 之前插入以下整段（原样粘贴）：
```kotlin
        val templateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(32, 8, 32, 8)
        }
        val templateLabel = UiKit.label(this, "壳模板版本：${templateVersion ?: "最新"}")
        val templateBtn = UiKit.tonalButton(this, "选择版本") { showTemplateVersionPicker() }
        templateRow.addView(templateLabel)
        templateRow.addView(templateBtn)
        root.addView(templateRow)
```
在类里加两个成员（放在 `private fun packageThisApp()` 之前粘贴）：
```kotlin
    private var templateVersion: String? = null

    private fun showTemplateVersionPicker() {
        val targetSdk = intent.getIntExtra(EXTRA_TARGET_SDK, 28)
        val versions = TemplateStore.versions(this, targetSdk)
        if (versions.isEmpty()) {
            Toast.makeText(this, "没有可用的壳模板版本", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = versions.toTypedArray()
        val checked = versions.indexOf(templateVersion ?: TemplateStore.latest(this, targetSdk)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("壳模板版本")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                templateVersion = versions[which]
                dialog.dismiss()
                Toast.makeText(this, "已选模板版本 ${versions[which]}", Toast.LENGTH_SHORT).show()
                recreate()
            }
            .setNegativeButton("取消", null)
            .show()
    }
```
注意：`recreate()` 是为了让行首的版本文案刷新；`templateVersion` 在 `recreate()` 后会丢——接受此行为（选完即打，不跨页保留），不要另存状态。
定位锚点：`packageThisApp()` 里 `JobQueue.JobSpec(` 一段，在 `presetName = intent.getStringExtra(EXTRA_PRESET_NAME),` 之后加一行：
```kotlin
                    templateVersion = templateVersion,
```

**改动 8——资产改名（文件操作，不写代码）：**
```
git mv app/src/main/assets/template-sq.apk app/src/main/assets/template-sq-v1.apk
git mv app/src/main/assets/template-34.apk app/src/main/assets/template-34-v1.apk
git mv app/src/main/assets/template-35.apk app/src/main/assets/template-35-v1.apk
git mv app/src/main/assets/template-36.apk app/src/main/assets/template-36-v1.apk
```
改名后 `templateAssetFor(28, PORTRAIT)` 默认值 `"v1"` 仍能定位到改名后的文件；不要留旧名字的文件。

**改动 9——`build.sh`：`build-shell-templates` 接受版本号。**
定位命令（执行者先跑，确认整块原文再动手）：
```
grep -n "build-shell-templates" -A 12 build.sh | head -20
```
按定位到的原文，把 `DEST=` 两行改成带版本的写法（`VERSION` 取第二个参数，缺省 `v1`）：
```bash
VERSION="${2:-v1}"
if [ "$T" = "28" ]; then DEST="app/src/main/assets/template-sq-$VERSION.apk"
else DEST="app/src/main/assets/template-$T-$VERSION.apk"; fi
```
注意：其余行一字不动；旧版本资产文件不要删。

### 3. 新增文件

**新增文件 1——`core/src/main/java/com/lingguang/toolkit/core/apk/TemplateVersions.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit.core.apk

/** 壳模板多版本（F22）：纯函数，无 Android API。资产名形如 template-sq-v1.apk / template-34-v2.apk。 */
object TemplateVersions {

    private val NAME_RE = Regex("""template-(sq|34|35|36)-v(\d+)\.apk""")

    private fun sdkOf(token: String): Int = if (token == "sq") 28 else token.toInt()

    /** 资产名列表 → {targetSdk: 版本列表}，版本按数字从大到小排（"v10" 在 "v2" 前面）。 */
    fun parseTemplateVersions(assetNames: List<String>): Map<Int, List<String>> {
        val grouped = mutableMapOf<Int, MutableList<Pair<Int, String>>>()
        for (name in assetNames) {
            val m = NAME_RE.matchEntire(name) ?: continue
            val sdk = sdkOf(m.groupValues[1])
            val n = m.groupValues[2].toInt()
            grouped.getOrPut(sdk) { mutableListOf() }.add(n to "v$n")
        }
        return grouped.mapValues { (_, pairs) ->
            pairs.sortedByDescending { it.first }.map { it.second }
        }
    }

    /** 最新版本（数字最大的那个），没有返回 null。 */
    fun latestVersion(versions: List<String>): String? =
        versions.mapNotNull { Regex("""v(\d+)""").matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }
            .maxOrNull()?.let { "v$it" }

    fun templateAssetName(targetSdk: Int, version: String): String =
        if (targetSdk == 28) "template-sq-$version.apk" else "template-$targetSdk-$version.apk"
}
```

**新增文件 2——`app/src/main/java/com/lingguang/toolkit/TemplateStore.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.content.Context
import com.lingguang.toolkit.core.apk.TemplateVersions

/** 壳模板版本选择（F22）：读 assets 里的 template-*-v<N>.apk 列表。 */
object TemplateStore {

    /** 某 targetSdk 的全部版本（从新到旧）；没有返回空列表。 */
    fun versions(context: Context, targetSdk: Int): List<String> {
        val names = runCatching { context.assets.list("")?.toList() ?: emptyList() }.getOrElse { emptyList() }
        return TemplateVersions.parseTemplateVersions(names)[targetSdk] ?: emptyList()
    }

    fun latest(context: Context, targetSdk: Int): String? =
        TemplateVersions.latestVersion(versions(context, targetSdk))

    /**
     * 解析用户要的版本：null 或 "latest" → 最新版；指定版本存在就用它；
     * 指定版本不存在 → 回落到最新版（不抛，由调用方在日志里记一行）。
     */
    fun resolve(context: Context, targetSdk: Int, requested: String?): String {
        val available = versions(context, targetSdk)
        if (requested.isNullOrBlank() || requested == "latest") {
            return latest(context, targetSdk) ?: "v1"
        }
        if (requested in available) return requested
        return latest(context, targetSdk) ?: "v1"
    }
}
```

### 4. 构建与测试命令

1. `./build.sh build-shell-templates v1`（预期：四行 `build-shell-templates: targetSdk <N> -> app/src/main/assets/template-...-v1.apk`，四文件大小与改名前一致）。
2. `./build.sh`（预期：BUILD SUCCESSFUL）。
3. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/apk/TemplateVersionsTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.apk
// 1. parseTemplateVersions：输入 ["template-sq-v1.apk", "template-sq-v2.apk", "template-sq-v10.apk", "template-34-v1.apk", "README.md"]，
//    返回 {28=["v10", "v2", "v1"], 34=["v1"]}（v10 排在 v2 前面；README.md 被忽略）。
// 2. latestVersion：["v2", "v10", "v1"] 返回 "v10"；空列表返回 null。
// 3. templateAssetName：(28, "v2") 返回 "template-sq-v2.apk"；(34, "v1") 返回 "template-34-v1.apk"。
// 方法名：parseGroupsBySdkAndSortsDesc、latestPicksMaxNumber、assetNameForVersion。
```
跑 `./build.sh` 后在测试报告里确认这 3 个方法名出现且通过（单节总数 333）。
4. 核对命令（依次跑，预期 14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
三个位置参数按实际产物路径填。

### 5. 验收清单

- [ ] 预览页显示“壳模板版本：最新”，点“选择版本”列出 v1；选 v1 后打包成功，包内壳版本与 v1 资产一致（`sha256sum` 比对 `cacheDir/template-sq-v1.apk` 与资产文件）。
- [ ] 手动放一个 `template-sq-v2.apk`（复制 v1 改名）进 assets 后重编：版本列表出现 v1、v2，默认选中 v2。
- [ ] `./build.sh build-shell-templates v2` 后 `template-*-v2.apk` 四个文件出现，v1 四个文件还在。
- [ ] 红线核对：`grep -rn "clipboard\|ClipboardManager" app/src/main/java/com/lingguang/toolkit/TemplateStore.kt app/src/main/java/com/lingguang/toolkit/BatchService.kt` 无输出；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **v2 及以后从哪来**：本节只管“多版本共存与选择”，v2 模板本身从哪产出（从某个 tag 的壳源码重编，还是保留历史构建产物）未定。
2. **旧版本保留多久**：v1 资产是否随版本增多一直保留，还是只保留最近两个版本。
3. **按应用记忆版本**：本节版本选择只在当次预览有效；是否按应用记住上次选的版本（下次预览同一应用自动选中）。

---

## F23 提取前预览与选择

### 1. 目标

打包前先列出包内文件清单，可勾掉不需要的文件再打包：预览页加一个“选择打包文件”入口，列出包内全部文件（带大小），勾掉的文件不进 APK；`_meta.json` 与 `index.html` 始终包含，不可勾掉。

### 2. 改哪几个文件

**改动 1——`core/src/main/java/com/lingguang/toolkit/core/jobs/JobQueue.kt`：`JobSpec` 加排除清单字段。**
定位锚点（原样存在，第 25–42 行 `data class JobSpec`，字段为 `label`、`kind`、`input`、`presetName: String? = null`、`packageNameOverride: String? = null`、`versionCodeOverride: Int? = null`），在 `versionCodeOverride` 之后加一行：
```kotlin
        /** F23：打包时排除的包内相对路径（相对包根目录，如 "assets/big.mp4"）。空 = 全打。 */
        val excludedPaths: List<String> = emptyList(),
```

**改动 2——`core/src/main/java/com/lingguang/toolkit/core/apk/ApkPackager.kt`：`Request` 加排除字段 + 过滤函数。**
定位锚点（原样存在，`Request` 数据类字段：`packageName`、`versionCode`、`versionName`、`appLabel`、`bundleDir`、`iconPng: ByteArray?`、`targetSdk: Int = 28`、`orientation: Orientation = Orientation.PORTRAIT`），在 `orientation` 之后加一行：
```kotlin
        /** F23：不打进 APK 的包内相对路径（与 collectBundleFiles 返回的 rel 一致）。 */
        val excludedPaths: Set<String> = emptySet(),
```
定位锚点（原样存在，第 187–188 行）：
```kotlin
        // --- 2. stage the bundle under assets/webapp/ ---
        val bundleFiles = collectBundleFiles(request.bundleDir)
```
改成：
```kotlin
        // --- 2. stage the bundle under assets/webapp/ ---
        val bundleFiles = applyExclusions(collectBundleFiles(request.bundleDir), request.excludedPaths)
```
定位锚点：`collectBundleFiles` 函数（第 228 行起，`fun collectBundleFiles(bundleDir: File): List<Pair<String, File>>`），在其之后插入以下函数（原样粘贴）：
```kotlin
    /** F23：按相对路径排除文件（精确匹配，不含通配符）。 */
    fun applyExclusions(files: List<Pair<String, File>>, excluded: Set<String>): List<Pair<String, File>> {
        if (excluded.isEmpty()) return files
        return files.filter { (rel, _) -> rel !in excluded }
    }
```

**改动 3——`app/src/main/java/com/lingguang/toolkit/BatchService.kt`：把排除清单传进打包请求。**
定位锚点（原样存在，`runPackageOnDir` 里构造 `ApkPackager.Request(` 一段，字段为 `packageName`、`versionCode`、`versionName`、`appLabel`、`bundleDir`、`iconPng`、`targetSdk`、`orientation`），在 `orientation = preset.orientation,` 之后加一行：
```kotlin
                excludedPaths = job.spec.excludedPaths.toSet(),
```

**改动 4——`app/src/main/java/com/lingguang/toolkit/PreviewActivity.kt`：预览页加文件选择。**
定位锚点（原样存在）：`btns` 的 `LinearLayout` 定义处与 `btns.addView(btnShareCard)` / `btns.addView(btnPackage)` 两行、`root.addView(btns)` 一行。在 `root.addView(btns)` 之前插入以下整段（原样粘贴）：
```kotlin
        val fileRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(32, 8, 32, 8)
        }
        val fileLabel = UiKit.label(this, "打包文件：全部")
        val fileBtn = UiKit.tonalButton(this, "选择打包文件") { showFilePicker() }
        fileRow.addView(fileLabel)
        fileRow.addView(fileBtn)
        root.addView(fileRow)
```
在类里加两个成员（放在 `private fun packageThisApp()` 之前粘贴）：
```kotlin
    private val excludedPaths = mutableSetOf<String>()

    private fun showFilePicker() {
        val bundleDir = intent.getStringExtra(EXTRA_BUNDLE_DIR)?.let { File(it) } ?: return
        val allFiles = bundleDir.walkTopDown().filter { it.isFile }
            .map { it.relativeTo(bundleDir).invariantSeparatorsPath }
            .sorted()
        val pickable = allFiles.filter { it != "_meta.json" && it != "index.html" }
        val labels = pickable.map { rel ->
            val size = File(bundleDir, rel).length()
            "$rel (${if (size < 1024) "$size B" else "${size / 1024} KB"})"
        }.toTypedArray()
        val checked = pickable.map { it !in excludedPaths }.toBooleanArray()
        AlertDialog.Builder(this)
            .setTitle("选择打包文件（_meta.json、index.html 始终包含）")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                if (isChecked) excludedPaths.remove(pickable[which])
                else excludedPaths.add(pickable[which])
            }
            .setPositiveButton("确定", null)
            .setNegativeButton("取消", null)
            .show()
    }
```
定位锚点：`packageThisApp()` 里 `JobQueue.JobSpec(` 一段，在 `presetName = intent.getStringExtra(EXTRA_PRESET_NAME),` 之后加一行：
```kotlin
                    excludedPaths = excludedPaths.toList(),
```
注意：`UiKit.label` 与 `UiKit.tonalButton` 的签名以本文件里现成的 `meta` 与 `btnShareCard` 用法为准；`AlertDialog` 已 import（本文件顶部有 `import androidx.appcompat.app.AlertDialog`）。

### 3. 新增文件

无新增文件。本节只改 `JobQueue.kt`、`ApkPackager.kt`、`BatchService.kt`、`PreviewActivity.kt`。

### 4. 构建与测试命令

1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/apk/ApplyExclusionsTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.apk
// 用临时目录造 4 个文件（a.js、assets/big.mp4、index.html、_meta.json），collectBundleFiles 后调 applyExclusions：
// 1. excluded 为空：4 个全在。
// 2. excluded = {"assets/big.mp4"}：剩下 3 个，big.mp4 不在。
// 3. excluded = {"nope.txt"}（不存在的路径）：4 个全在，不报错。
// 4. excluded 同时含 "_meta.json" 与 "index.html"：函数本身不过滤（界面层不让勾），两者仍被排除——测的是函数按传入集合精确过滤，不测界面。
// 方法名：emptyExclusionKeepsAll、excludedFileRemoved、unknownPathIgnored、exclusionIsExactMatch。
```
跑 `./build.sh` 后在测试报告里确认这 4 个方法名出现且通过（单节总数 334）。
3. 核对命令（依次跑，预期 14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
三个位置参数按实际产物路径填。

### 5. 验收清单

- [ ] 预览页点“选择打包文件”，列出包内文件（带大小）；勾掉一个 5MB 的视频文件再打包，打出的 APK 比全打小约 5MB，且能正常打开。
- [ ] 列表里没有 `_meta.json` 与 `index.html` 两行（始终包含）。
- [ ] 勾掉全部可选文件再打包：APK 只有 `_meta.json` 与 `index.html`，仍能打包成功。
- [ ] 不点“选择打包文件”直接打包：行为与原来完全一致（排除清单为空）。
- [ ] 红线核对：`grep -rn "clipboard\|ClipboardManager" app/src/main/java/com/lingguang/toolkit/PreviewActivity.kt` 无输出；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **排除后省多少**：本节只在打包时排除；是否在选择界面实时显示“排除后可省 X MB”。
2. **排除清单记忆**：本节排除只在当次预览有效；是否按应用记住上次的排除清单。
3. **必备文件范围**：本节强制包含 `_meta.json` 与 `index.html`；是否还要强制包含封面图（`image.jpg` / `assets/cover.jpg`）。

---

## F24 新版本提醒

### 1. 目标

启动时查网盘 payload 夹有没有更新的版本号，有就弹提示、一点下载：应用启动后（每天最多查一次）用已登录的 Drive 账号查 payload 夹里的安装包文件名，发现比当前版本新的就弹框，点“下载”把安装包下到下载目录并打开系统安装器。

### 2. 改哪几个文件

**改动 1——`app/src/main/java/com/lingguang/toolkit/DriveSync.kt`：加版本检查与下载。**
定位锚点（原样存在，第 81–84 行）：
```kotlin
    private fun prefs(context: Context): SharedPreferences =
```
在 `DriveSync` 对象内、任意 `fun` 之后插入以下整段（原样粘贴；`driveGet`、`downloadFileBytes`、`accessToken`、`prefs` 均为本文件已有的私有方法，直接复用）：
```kotlin
    /** F24：网盘 payload 夹（开发版发布目录）。[待用户定：写死还是做成设置项] */
    const val PAYLOAD_FOLDER_ID = "1a65e-zHFHZGR0WGHOy4mVjp1yCGVEZPF"

    private const val KEY_LAST_UPDATE_CHECK = "last_update_check"
    private const val KEY_SKIPPED_UPDATE_VERSION = "skipped_update_version"

    fun getLastUpdateCheckMillis(context: Context): Long =
        prefs(context).getLong(KEY_LAST_UPDATE_CHECK, 0L)

    fun setLastUpdateCheckMillis(context: Context, millis: Long) {
        prefs(context).edit().putLong(KEY_LAST_UPDATE_CHECK, millis).apply()
    }

    fun getSkippedUpdateVersion(context: Context): String =
        prefs(context).getString(KEY_SKIPPED_UPDATE_VERSION, "") ?: ""

    fun setSkippedUpdateVersion(context: Context, version: String) {
        prefs(context).edit().putString(KEY_SKIPPED_UPDATE_VERSION, version).apply()
    }

    data class UpdateInfo(
        val versionName: String,
        val fileId: String,
        val fileName: String,
        val size: Long,
        val modifiedMillis: Long,
    )

    /** 从安装包文件名里解析版本号；不是安装包返回 null。 */
    fun parseUpdateVersion(fileName: String): String? {
        val m = Regex("""lingguang-toolkit-([0-9]+\.[0-9]+\.[0-9]+)-debug\.apk""").find(fileName)
            ?: return null
        return m.groupValues[1]
    }

    /** 版本比较：a < b 返回负数，相等返回 0，a > b 返回正数；缺失的段按 0 算。 */
    fun compareVersions(a: String, b: String): Int {
        val pa = a.split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.split(".").map { it.toIntOrNull() ?: 0 }
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val d = (pa.getOrNull(i) ?: 0) - (pb.getOrNull(i) ?: 0)
            if (d != 0) return d
        }
        return 0
    }

    /** 在候选文件名里挑一个比当前版本新的、版本号最大的；没有返回 null（跳过的版本不算）。 */
    fun pickNewestInfo(
        candidates: List<UpdateInfo>,
        currentVersionName: String,
        skippedVersion: String,
    ): UpdateInfo? {
        return candidates
            .filter { it.versionName != skippedVersion }
            .filter { compareVersions(it.versionName, currentVersionName) > 0 }
            .maxByOrNull { it.versionName.split(".").map { p -> p.toIntOrNull() ?: 0 } }
    }

    /**
     * F24：查 payload 夹里有没有比当前版本新的安装包。
     * 未登录返回 null；网络失败返回 null（不弹错、不重试）；一天只查一次由调用方控制。
     */
    fun checkForUpdate(context: Context, currentVersionName: String): UpdateInfo? {
        val token = accessToken(context) ?: return null
        val client = OkHttpClient.Builder().build()
        val q = "'$PAYLOAD_FOLDER_ID' in parents and name contains 'lingguang-toolkit-' " +
            "and name contains '-debug.apk' and trashed = false"
        val url = "https://www.googleapis.com/drive/v3/files?q=${java.net.URLEncoder.encode(q, "UTF-8")}" +
            "&fields=files(id,name,size,modifiedTime)&pageSize=20"
        val body = driveGet(client, token, url) ?: return null
        val files = runCatching {
            json.parseToJsonElement(body).jsonObject["files"]?.jsonArray ?: return null
        }.getOrNull() ?: return null
        val candidates = files.mapNotNull { el ->
            val obj = el.jsonObject
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val version = parseUpdateVersion(name) ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val size = obj["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            val modified = obj["modifiedTime"]?.jsonPrimitive?.contentOrNull?.let { parseRfc3339(it) } ?: 0L
            UpdateInfo(version, id, name, size, modified)
        }
        return pickNewestInfo(candidates, currentVersionName, getSkippedUpdateVersion(context))
    }

    /** F24：把安装包下载到 destFile；成功返回 true。 */
    fun downloadUpdate(context: Context, fileId: String, destFile: File): Boolean {
        val token = accessToken(context) ?: return false
        val client = OkHttpClient.Builder().build()
        val bytes = downloadFileBytes(client, token, fileId) ?: return false
        return runCatching {
            destFile.parentFile?.mkdirs()
            destFile.writeBytes(bytes)
            true
        }.getOrDefault(false)
    }
```
注意：`json`、`parseRfc3339` 均为本文件已有的私有成员，直接复用；`contentOrNull`、`jsonObject`、`jsonArray`、`jsonPrimitive` 的 import 方式按本文件顶部照抄。

**改动 2——`app/src/main/java/com/lingguang/toolkit/MainActivity.kt`：启动时查一次。**
定位命令（执行者先跑，确认 `onCreate` 的结尾与 `executor` 的存在再动手）：
```
grep -n "override fun onCreate" -A 5 app/src/main/java/com/lingguang/toolkit/MainActivity.kt
grep -n "private val executor\|val executor =" app/src/main/java/com/lingguang/toolkit/MainActivity.kt | head -3
```
在 `onCreate` 的最后一行（`setContent` / 界面初始化完成之后）加一行：
```kotlin
        checkForAppUpdate()
```
在类里加一个函数（放在 `onCreate` 之后粘贴）：
```kotlin
    private fun checkForAppUpdate() {
        if (!DriveSync.isSignedIn(this)) return
        val last = DriveSync.getLastUpdateCheckMillis(this)
        if (System.currentTimeMillis() - last < 24 * 60 * 60 * 1000L) return
        DriveSync.setLastUpdateCheckMillis(this, System.currentTimeMillis())
        executor.execute {
            val info = DriveSync.checkForUpdate(this, BuildConfig.VERSION_NAME) ?: return@execute
            runOnUiThread { showUpdateDialog(info) }
        }
    }

    private fun showUpdateDialog(info: DriveSync.UpdateInfo) {
        AlertDialog.Builder(this)
            .setTitle("发现新版本 v${info.versionName}")
            .setMessage("安装包 ${info.fileName}（${info.size / 1024} KB），要现在下载吗？")
            .setPositiveButton("下载") { _, _ -> downloadAndInstall(info) }
            .setNeutralButton("不再提醒该版本") { _, _ ->
                DriveSync.setSkippedUpdateVersion(this, info.versionName)
            }
            .setNegativeButton("以后再说", null)
            .show()
    }

    private fun downloadAndInstall(info: DriveSync.UpdateInfo) {
        executor.execute {
            val dest = File(OutputDirs.downloadsDir(), info.fileName)
            val ok = DriveSync.downloadUpdate(this, info.fileId, dest)
            runOnUiThread {
                if (!ok) { toast("下载新版本失败，请检查网络后重试"); return@runOnUiThread }
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    this, "com.lingguang.toolkit.fileprovider", dest,
                )
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { startActivity(intent) }
                    .onFailure { toast("无法打开安装器，请去下载目录手动安装：${dest.absolutePath}") }
            }
        }
    }
```
注意：`executor` 以定位结果为准——若 `MainActivity` 里没有 `executor`，把两处 `executor.execute` 改成 `Thread { ... }.start()`；`AlertDialog`、`BuildConfig`、`OutputDirs`、`File` 的 import 方式按本文件现成的写法照抄；`FileProvider` 的 authority 是 `AndroidManifest.xml` 里已声明的 `com.lingguang.toolkit.fileprovider`，一字不改。

### 3. 新增文件

无新增文件。本节只改 `DriveSync.kt` 与 `MainActivity.kt`。

### 4. 构建与测试命令

1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `app/src/test/java/com/lingguang/toolkit/DriveUpdateCheckTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit
// 1. parseUpdateVersion："lingguang-toolkit-1.14.0-debug.apk"→"1.14.0"；
//    "lingguang-toolkit-1.14.0-release-unsigned.apk"→null；"README.md"→null。
// 2. compareVersions：("1.9.0", "1.10.0")<0；("1.14.0", "1.14.0")==0；("2.0.0", "1.99.99")>0；("1.14", "1.14.0")==0。
// 3. pickNewestInfo：候选 [1.13.0, 1.15.0, 1.14.1]、当前 1.14.0、跳过 "" → 1.15.0；
//    跳过 "1.15.0" → 1.14.1；候选全比当前旧 → null。
// 4. pickNewestInfo：候选为空 → null；当前版本比所有候选都新 → null。
// 方法名：parseVersionFromName、compareVersionsOrdersCorrectly、pickNewestAboveCurrent、noNewerReturnsNull。
```
跑 `./build.sh` 后在测试报告里确认这 4 个方法名出现且通过（单节总数 334）。
3. 核对命令（依次跑，预期 14/14 PASS）：
```
EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0 work/v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>
```
三个位置参数按实际产物路径填。

### 5. 验收清单

- [ ] 手动把 `last_update_check` 清零（清应用数据或等 24 小时），重进应用：payload 夹有 1.14.0、当前是 1.14.0 时不弹框；把当前版本改成 1.13.0 重编后进应用，弹“发现新版本 v1.14.0”。
- [ ] 点“下载”：`Downloads/灵光打包/` 里出现安装包，系统安装器自动打开；点“以后再说”：当天不再弹；点“不再提醒该版本”：该版本以后永不弹。
- [ ] 未登录 Drive 时进应用：不弹框、不报错。
- [ ] 断网进应用：不弹框、不报错、不重试刷屏。
- [ ] 红线核对：`grep -rn "clipboard\|ClipboardManager" app/src/main/java/com/lingguang/toolkit/DriveSync.kt app/src/main/java/com/lingguang/toolkit/MainActivity.kt` 无输出；`git diff --stat` 只涉及本节列出的文件。

### 6. [待用户定]

1. **payload 夹 ID**：本节把 `1a65e-zHFHZGR0WGHOy4mVjp1yCGVEZPF` 写死成常量；是否改成设置项（可填任意文件夹 ID）。
2. **检查频率**：本节一天最多查一次；是否改成每次启动都查，还是加一个“检查更新”手动入口。
3. **release 包**：本节只认 `-debug.apk`（能直接装）；是否也提示 release-unsigned 包（装不了，只下载）。

---

## F25 提取任务备注与标签

**目标：** 每个提取/打包任务能写一句备注、打一两个标签，之后在任务记录里能按标签找到它。

**前置核实（已读过代码）：** `JobQueue.JobRecord` 有 `detail: String` 字段；`HistoryStore.load/record/remove/raw` 已存在（`PREFS = "lingguang_history"`，`MAX = 10`）；任务记录的显示入口以定位命令为准。

**改动 1——新增文件 `app/src/main/java/com/lingguang/toolkit/JobNotesStore.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.content.Context
import java.io.File

/**
 * 任务备注与标签（F25）：不改 JobRecord，单独存一份 jobId -> 备注 + 标签。
 * 文件：filesDir/job-notes.txt，一行一个任务，格式：jobId \t 备注 \t 标签1,标签2（备注里的 \t \n 先转义，见 JobQueueStore 同款 esc/unesc）。
 */
object JobNotesStore {
    data class Note(val text: String, val tags: List<String>)

    /** 标签白名单，写死，不让用户自造（避免标签爆炸）。 */
    val ALLOWED_TAGS = listOf("想玩", "待打包", "已发", "待修")

    fun file(context: Context): File = File(context.filesDir, "job-notes.txt")

    fun load(context: Context): Map<String, Note> {
        val f = file(context)
        if (!f.exists()) return emptyMap()
        return runCatching {
            f.readLines().filter { it.isNotBlank() }.mapNotNull { line ->
                val p = line.split("\t")
                if (p.size != 3) return@mapNotNull null
                p[0] to Note(unesc(p[1]), p[2].split(",").filter { it in ALLOWED_TAGS })
            }.toMap()
        }.getOrElse { emptyMap() }
    }

    fun saveNote(context: Context, jobId: String, text: String, tags: List<String>) {
        val all = load(context).toMutableMap()
        all[jobId] = Note(text, tags.filter { it in ALLOWED_TAGS }.distinct().take(2))
        file(context).writeText(all.entries.joinToString("\n") { (id, n) ->
            "$id\t${esc(n.text)}\t${n.tags.joinToString(",")}"
        })
    }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun unesc(s: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                when (s[i + 1]) { '\\' -> out.append('\\'); 't' -> out.append('\t'); 'n' -> out.append('\n'); else -> out.append(s[i + 1]) }
                i += 2
            } else { out.append(s[i]); i++ }
        }
        return out.toString()
    }
}
```

**改动 2——任务详情卡加备注与标签。**
定位命令（执行者先跑，确认行号再动手）：
```
grep -rn "JobRecord.*detail\|\.detail" app/src/main/java/com/lingguang/toolkit/JobLogActivity.kt app/src/main/java/com/lingguang/toolkit/LibraryActivity.kt | head
```
在定位到的任务详情显示处加两行（原样粘贴，`job` 是当时的 `JobRecord`，`context` 是当时可用的 Context）：
```kotlin
val note = JobNotesStore.load(context)[job.id]
Text("备注：${note?.text ?: "（无）"}")           // 有备注显示备注，无备注显示“（无）”
Text("标签：${note?.tags?.joinToString("、") ?: "（无）"}")
```
再加一个“写备注”按钮，点开一个对话框（`AlertDialog.Builder`，一个输入框 + 四个标签复选框，最多勾 2 个），确认后调：
```kotlin
JobNotesStore.saveNote(context, job.id, 输入框文字, 勾中的标签)
```

**改动 3——按标签筛选。**
定位命令：`grep -n "fun.*[Ff]ilter\|Chip\|Row(" app/src/main/java/com/lingguang/toolkit/ui/LibraryScreens.kt | head`。在任务记录列表顶部加一行标签筛选条（四个标签 + “全部”），点某个标签只显示带该标签的任务，点“全部”恢复；筛选状态只存内存，切页即恢复成“全部”。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/jobs/JobNotesStoreTest.kt`——注意：`JobNotesStore` 在 app 模块用到了 `Context`，纯 JVM 测不了；改为测转义函数：把 `esc/unesc` 抽到 `core` 的 `TextEscape` object（新文件 `core/src/main/java/com/lingguang/toolkit/core/jobs/TextEscape.kt`，两个函数原样搬过去，`JobNotesStore` 改调它），测试文件测 `TextEscape`：
```kotlin
// 1. esc("a\tb\nc\\d") 再 unesc 回来等于原文。
// 2. unesc("x\\ty") == "x\ty"。
// 方法名：escapeRoundTrip、unescapeTab。
```

**验收清单：**
- [ ] 给一个任务写备注“先玩这个”+ 标签“想玩”，重进应用后备注与标签还在。
- [ ] 标签勾 3 个只存 2 个；备注里写换行与制表符，存取后不变。
- [ ] 点标签“想玩”，列表只剩带该标签的任务；点“全部”恢复。

**涉及文件：** 新增 `app/.../JobNotesStore.kt`、新增 `core/.../jobs/TextEscape.kt`；改任务详情显示处（以定位命令为准）与 `ui/LibraryScreens.kt`。其余不动。

---

## F26 首页快捷操作

**目标：** 首页加一行快捷操作：一键进素材库、一键进已安装、一键看未完成任务、一键看关注作者。不读剪贴板，不加新权限。

**前置核实（已读过代码）：** `ui/HomeScreen.kt` 里 `HomeUiState`（第 31 行）、`HomeActions`（第 43 行）、`HomeScreen(s: HomeUiState, a: HomeActions, modifier)`（第 62 行）、`TaskUi`、`TaskRow`、`SdkDropdown` 已存在；`MainActivity` 已有到各页的跳转（以定位命令为准）。

**改动 1——`ui/HomeScreen.kt`：状态与动作加字段。**
定位命令：
```
grep -n "data class HomeUiState\|class HomeActions" -A 12 app/src/main/java/com/lingguang/toolkit/ui/HomeScreen.kt | head -30
```
- 在 `HomeUiState` 里加一个字段：`val unfinishedCount: Int = 0`（未完成任务数）。
- 在 `HomeActions` 里加一个回调：`val onQuickAction: (String) -> Unit`（参数取 `"library"` / `"installed"` / `"queue"` / `"authors"` 四个值之一）。
- 在 `HomeScreen` 的主 `Column` 顶部（标题下方、任务列表上方）插入以下整段（原样粘贴，`TonalButton` 与 `OutlineButton` 签名以 `GuideScreens.kt` 现成用法为准）：
```kotlin
Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    TonalButton("素材库", { a.onQuickAction("library") }, Modifier.weight(1f))
    TonalButton("已安装", { a.onQuickAction("installed") }, Modifier.weight(1f))
    TonalButton("未完成 (${s.unfinishedCount})", { a.onQuickAction("queue") }, Modifier.weight(1f))
    OutlineButton("关注作者", { a.onQuickAction("authors") }, Modifier.weight(1f))
}
```

**改动 2——`MainActivity.kt`：接线。**
定位命令：`grep -n "LibraryActivity\|Installed\|startActivity" app/src/main/java/com/lingguang/toolkit/MainActivity.kt | head -20`。在构造 `HomeActions` 的地方加：
```kotlin
onQuickAction = { id ->
    when (id) {
        "library" -> startActivity(Intent(this, LibraryActivity::class.java))
        "installed" -> startActivity(Intent(this, LibraryActivity::class.java).apply {
            putExtra(LibraryActivity.EXTRA_OPEN_INSTALLED_TAB, true)
        })
        "queue" -> startActivity(Intent(this, LibraryActivity::class.java))
        "authors" -> startActivity(Intent(this, ProfileActivity::class.java))
    }
},
```
注意：`EXTRA_OPEN_INSTALLED_TAB` 以定位结果为准——若 `LibraryActivity` 里没有这个常量，`"installed"` 改成与 `"library"` 同样的跳转（只进素材库），并在 [待用户定] 里记一笔。已定（2026-12-01 定位）：常量存在——`LibraryActivity.kt:79`，`const val EXTRA_OPEN_INSTALLED_TAB = "open_installed_tab"`；`MainActivity.kt:186` 已在用它，正文代码照搬，不用改。`unfinishedCount` 的值在构造 `HomeUiState` 处取 `JobQueue` 的 `hasActive()` 计数——`MainActivity` 若拿不到 `JobQueue` 实例，改成从 `BatchService` 的公开 `queue` 字段读（以定位命令 `grep -n "companion\|val queue" BatchService.kt` 为准）。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 不新增 JVM 测试（本条全是界面跳转）；验收全走手动清单。

**验收清单：**
- [ ] 首页出现四个按钮；“未完成 (n)”的数字与任务队列里未完成数一致。
- [ ] 四个按钮各点一次，进的页面都对；“已安装”直接落在已安装页。
- [ ] 旋转屏幕后四个按钮还在，数字不变。

**涉及文件：** `app/.../ui/HomeScreen.kt`、`app/.../MainActivity.kt`。其余不动。

---

## F27 存储空间管理

**目标：** 加一个存储页：显示应用占了多少空间（输出文件、应用包目录、任务日志、缓存），一键清理日志与缓存，删除 30 天前的输出文件。

**前置核实（已读过代码）：** `OutputDirs.listOutputs()`、`fileOutputDir(context)`、`downloadsDir()` 已存在；`JobLogStore.dir(context)` 是 `filesDir/joblogs`，`list(context)`、`delete(context, jobId)` 已存在。

**改动 1——新增文件 `app/src/main/java/com/lingguang/toolkit/StorageActivity.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.app.Activity
import android.os.Bundle
import android.os.StatFs
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** 存储空间管理（F27）：只读数、只删本应用自己的文件，绝不碰系统目录。 */
class StorageActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(root)
        refresh(root)
    }

    private fun refresh(root: LinearLayout) {
        root.removeAllViews()
        val outputs = OutputDirs.listOutputs(this).sumOf { it.size }
        val logs = JobLogStore.list(this).sumOf { it.length() }
        val cache = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val free = StatFs(filesDir.absolutePath).run { availableBytes }
        root.addView(TextView(this).apply { text = "输出文件：${outputs / 1024} KB" })
        root.addView(TextView(this).apply { text = "任务日志：${logs / 1024} KB" })
        root.addView(TextView(this).apply { text = "缓存：${cache / 1024} KB" })
        root.addView(TextView(this).apply { text = "本机剩余空间：${free / 1024 / 1024} MB" })
        root.addView(Button(this).apply {
            text = "清理全部任务日志"
            setOnClickListener {
                JobLogStore.list(this@StorageActivity).forEach { JobLogStore.delete(this@StorageActivity, it.nameWithoutExtension) }
                toast("已清理任务日志")
                refresh(root)
            }
        })
        root.addView(Button(this).apply {
            text = "清理缓存"
            setOnClickListener {
                cacheDir.deleteRecursively()
                toast("已清理缓存")
                refresh(root)
            }
        })
        root.addView(Button(this).apply {
            text = "删除 30 天前的输出文件"
            setOnClickListener {
                val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
                var n = 0
                OutputDirs.listOutputs(this@StorageActivity).forEach { out ->
                    if (out.modifiedMillis < cutoff) {
                        out.file?.delete()
                        n++
                    }
                }
                toast("已删除 $n 个旧文件")
                refresh(root)
            }
        })
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
```

**改动 2——`app/src/main/AndroidManifest.xml`：注册。**
定位锚点：`<activity android:name=".ScheduledBatchLogActivity" ... />` 一行之后，插入：
```xml
<activity
    android:name=".StorageActivity"
    android:exported="false"
    android:label="存储空间" />
```

**改动 3——入口：主界面溢出菜单加“存储空间”一项。**
定位命令：`grep -n "自动检查（关注作者）" app/src/main/java/com/lingguang/toolkit/MainActivity.kt`。在定位到的菜单项列表里（F7 已加过“提取历史”的同一处），再加一项：
```kotlin
"存储空间" to {
    startActivity(Intent(this@MainActivity, StorageActivity::class.java))
},
```

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 不新增 JVM 测试（本条是界面 + 文件操作）；验收全走手动清单。

**验收清单：**
- [ ] 存储页四行数字与实际相符（输出文件大小与 `Downloads/灵光打包` 里加总一致）。
- [ ] 点“清理全部任务日志”，`filesDir/joblogs` 为空，数字变 0。
- [ ] 放一个 31 天前改过的输出文件，点删除旧文件，它消失；29 天前的不动。

**涉及文件：** 新增 `app/.../StorageActivity.kt`；改 `app/src/main/AndroidManifest.xml`、`app/.../MainActivity.kt`。其余不动。

---

## F28 通知渠道管理

**目标：** 设置页列出三类通知（作者新作、定时批量完成、打包完成），各给一个开关；关掉哪类，哪类就不推送，只在应用内显示。

**前置核实（已读过代码）：** `AuthorRecheck` 里通知频道 `CHANNEL_ID = "author_updates"`（私有常量，频道已存在）；`AppSettings` 是 `object`，用 `getSharedPreferences("lingguang_settings")` 存取（`getMode/setMode`、`getConcurrency/setConcurrency` 是现成范式）；`AuthorRecheck.canPostNotifications` 已存在。

**改动 1——`AppSettings.kt`：加三个开关。**
定位锚点：`fun setConcurrency(context: Context, value: Int) { ... }` 一段之后，插入以下三组（原样粘贴，键名写死）：
```kotlin
fun isNotifyAuthorEnabled(context: Context): Boolean =
    prefs(context).getBoolean("notify_author", true)

fun setNotifyAuthorEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean("notify_author", enabled).apply()
}

fun isNotifyBatchEnabled(context: Context): Boolean =
    prefs(context).getBoolean("notify_batch", true)

fun setNotifyBatchEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean("notify_batch", enabled).apply()
}

fun isNotifyPackageEnabled(context: Context): Boolean =
    prefs(context).getBoolean("notify_package", true)

fun setNotifyPackageEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean("notify_package", enabled).apply()
}
```

**改动 2——三处通知调用点加开关判断。**
定位命令（执行者先跑，确认三处真名再动手）：
```
grep -rn "notifyNewApps\|notifyFailureDigest\|notifyIfInstalled" app/src/main/java/com/lingguang/toolkit/*.kt | grep -v "fun \|//" | head
```
- 作者新作那处（`AuthorRecheck.notifyNewApps` 被调的地方）：调用前加 `if (!AppSettings.isNotifyAuthorEnabled(context)) return`（放在 `notifyNewApps` 函数体第一行，`canPostNotifications` 检查之前）。
- 定时批量完成那处：调用前加 `if (!AppSettings.isNotifyBatchEnabled(context)) return`。
- 打包完成那处：调用前加 `if (!AppSettings.isNotifyPackageEnabled(context)) return`。
三处只加判断，不改通知内容、不改频道。

**改动 3——设置页加三行开关。**
定位命令：`grep -rn "SwitchRow" app/src/main/java/com/lingguang/toolkit/ui/GuideScreens.kt | head -3`。在自动检查页的 `SectionCard` 里（F1 加的卡片之后）再加一个卡片，三行 `SwitchRow`，标题分别是“作者新作提醒”“定时批量完成提醒”“打包完成提醒”，`checked` 与 `onChecked` 分别接改动 1 的六个方法；改完调 `refreshState()`。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 不新增 JVM 测试（开关是 SharedPreferences 读写 + 界面）；验收全走手动清单。

**验收清单：**
- [ ] 三个开关默认全开；关掉“作者新作提醒”，作者出新应用后无推送、应用内仍有 NEW 标记。
- [ ] 关掉“打包完成提醒”，打包完成后无推送、素材库里仍有成品。
- [ ] 重进应用后三个开关状态不变。

**涉及文件：** `app/.../AppSettings.kt`、`app/.../ui/GuideScreens.kt`、`app/.../AutoCheckActivity.kt`、三处通知调用点（以定位命令为准）。其余不动。

---

## F29 提取源站切换

**目标：** 提取用的接口地址可切换：默认 `cognihome.lingguang.com`，备用的域名由用户定；备用失败时自动回默认站一次并记日志。

**前置核实（已读过代码）：** `core/.../extract/Extractor.kt` 第 42 行 `const val API_URL = "https://cognihome.lingguang.com/share/queryShareInfo.json"`；`defaultClient(threads: Int = 8)`；`queryShareInfo(shareUrlOrToken)`。

**改动 1——`AppSettings.kt`：加源站设置。**
定位锚点：改动 1 的位置同 F28（三组开关之后），插入：
```kotlin
/** F29：提取源站 host，默认 cognihome.lingguang.com；备用 host 由用户在设置页填。 */
fun getApiHost(context: Context): String =
    prefs(context).getString("api_host", "cognihome.lingguang.com") ?: "cognihome.lingguang.com"

fun setApiHost(context: Context, host: String) {
    prefs(context).edit().putString("api_host", host.trim()).apply()
}
```

**改动 2——`Extractor.kt`：接口地址可传入。**
定位锚点：第 42 行 `const val API_URL = ...` 不动，在它下面加一行：
```kotlin
const val DEFAULT_HOST = "cognihome.lingguang.com"
```
定位命令：`grep -n "fun queryShareInfo" core/src/main/java/com/lingguang/toolkit/core/extract/Extractor.kt`。把 `queryShareInfo(shareUrlOrToken: String)` 的签名改成：
```kotlin
fun queryShareInfo(shareUrlOrToken: String, apiHost: String = DEFAULT_HOST): ShareMeta
```
函数体内把原来拼 `API_URL` 的地方改成用 `apiHost` 拼（`https://$apiHost/share/queryShareInfo.json`）；其余逻辑一字不动。

**改动 3——调用点传 host + 失败回退。**
定位命令：`grep -rn "queryShareInfo(" app/src/main/java core/src/main/java --include=*.kt | grep -v "fun queryShareInfo" | head`。在每个调用点，把 `queryShareInfo(x)` 改成以下固定写法（`context` 是当时可用的 Context）：
```kotlin
val host = AppSettings.getApiHost(context)
val meta = try {
    extractor.queryShareInfo(x, host)
} catch (e: Exception) {
    if (host == Extractor.DEFAULT_HOST) throw e
    // 备用站失败：回默认站再试一次，只试一次。
    extractor.queryShareInfo(x, Extractor.DEFAULT_HOST)
}
```
设置页加一行“提取源站”输入框（复用 `LgListRow` 的点击弹输入框写法，以 `GuideScreens.kt` 现成用法为准），填完调 `setApiHost`。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/extract/ExtractorHostTest.kt`（新文件，内容照搬）：
```kotlin
package com.lingguang.toolkit.core.extract
// 1. queryShareInfo 的请求 URL 用传入的 apiHost 拼（用测试替身 OkHttpClient 拦截请求，断言 host 等于传入值；沿用本模块已有的测试替身写法，见 Extractor 测试）。
// 2. 不传 apiHost 时默认走 DEFAULT_HOST。
// 方法名：customHostUsed、defaultHostUsed。
```

**验收清单：**
- [ ] 默认站提一次成功；把源站改成一个不存在的域名再提，第一次失败后自动回默认站、最终成功。
- [ ] 源站填空字符串保存后读回来仍是默认站。
- [ ] [待用户定] 备用域名定下来之前，设置页该行显示默认站、不可为空保存。

**涉及文件：** `app/.../AppSettings.kt`、`core/.../extract/Extractor.kt`、各 `queryShareInfo` 调用点（以定位命令为准）、设置页（以定位命令为准）。其余不动。

---

## F30 导出全部数据备份与恢复

**目标：** 一键把全部用户数据（关注作者、预设、提取历史、设置）打成一个备份 ZIP；换手机后一键恢复。

**前置核实（已读过代码）：** `FollowedAuthorsStore.raw(context)` / `restoreRaw(context, raw)` 已存在（`PREFS = "lingguang_authors"`，`KEY = "authors"`）；`HistoryStore.raw(context)` 已存在（`PREFS = "lingguang_history"`）；`OutputDirs.publish(context, staged, name)` 已存在；`PresetStore` 有 `raw/restoreRaw`（以定位命令为准）。

**改动 1——新增文件 `app/src/main/java/com/lingguang/toolkit/BackupStore.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.content.Context
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** 全部数据备份与恢复（F30）：只备份本应用自己的 SharedPreferences 原始串，不碰账号密码。 */
object BackupStore {
    /** 备份里的文件清单：文件名 -> 该份原始串。 */
    fun collect(context: Context): Map<String, String> = mapOf(
        "authors.json" to FollowedAuthorsStore.raw(context),
        "history.json" to HistoryStore.raw(context),
        "presets.json" to PresetStore.raw(context),
        "settings.json" to AppSettings.raw(context),
    )

    fun exportZip(context: Context, outFile: File): File {
        ZipOutputStream(outFile.outputStream().buffered()).use { zip ->
            collect(context).forEach { (name, raw) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(raw.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return outFile
    }

    fun importZip(context: Context, zipFile: File): List<String> {
        val restored = mutableListOf<String>()
        ZipFile(zipFile).use { zf ->
            zf.entries().toList().filter { !it.isDirectory }.forEach { e ->
                val raw = zf.getInputStream(e).readBytes().toString(Charsets.UTF_8)
                when (e.name) {
                    "authors.json" -> { FollowedAuthorsStore.restoreRaw(context, raw); restored += "关注作者" }
                    "history.json" -> { HistoryStore.restoreRaw(context, raw); restored += "提取历史" }
                    "presets.json" -> { PresetStore.restoreRaw(context, raw); restored += "预设" }
                    "settings.json" -> { AppSettings.restoreRaw(context, raw); restored += "设置" }
                }
            }
        }
        return restored
    }
}
```
注意三处要先定位再定稿（执行者按定位命令确认，确认后把本段对应行改成实际符号，不猜）：
- 定位命令：`grep -n "fun raw\|fun restoreRaw\|PREFS\|KEY" app/src/main/java/com/lingguang/toolkit/PresetStore.kt app/src/main/java/com/lingguang/toolkit/HistoryStore.kt | head -20`——`PresetStore.raw/restoreRaw` 与 `HistoryStore.restoreRaw` 的真名以定位结果为准；若某一家没有 `restoreRaw`，在该 Store 文件里按 `FollowedAuthorsStore.restoreRaw` 的写法补一个（`edit().putString(KEY, raw).apply()`）。
- 定位命令：`grep -n "fun raw\|fun restoreRaw" app/src/main/java/com/lingguang/toolkit/AppSettings.kt`——`AppSettings.raw/restoreRaw` 若不存在，在 `AppSettings.kt` 里补两个方法：`raw` 返回 `prefs(context).all` 的 JSON（键值直写），`restoreRaw` 按 JSON 写回；格式与 `FollowedAuthorsStore` 的单键写法不同，单独写、不复用。

**改动 2——设置页加两个按钮。**
定位命令：`grep -n "fun.*[Ss]ettings\|设置" app/src/main/java/com/lingguang/toolkit/MainActivity.kt | head`。在设置页（或同步页，以定位结果为准）加两个按钮：
- “导出备份”：`BackupStore.exportZip` 打到缓存目录，再 `OutputDirs.publish(context, staged, "灵光打包备份_<yyyyMMdd-HHmm>.zip")`，完成弹“备份已存到下载目录”。
- “恢复备份”：调系统文件选择器（`ACTION_GET_CONTENT`，`application/zip`），选完调 `BackupStore.importZip`，完成弹“已恢复：关注作者、提取历史、预设、设置”（只列实际恢复的几项），并提示重启应用。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/jobs/BackupRoundTripTest.kt`——注意：`BackupStore` 在 app 模块用到了 `Context`，纯 JVM 测不了；改为测 ZIP 往返逻辑：把 `exportZip/importZip` 里不依赖 Context 的部分抽到 `core` 的 `BackupZip` object（`pack(files: Map<String, String>): ByteArray` 与 `unpack(bytes: ByteArray): Map<String, String>`，新文件 `core/src/main/java/com/lingguang/toolkit/core/jobs/BackupZip.kt`），测试文件测它：
```kotlin
// 1. pack 再 unpack，四个文件名与内容原样。
// 2. 内容含中文与换行，往返不变。
// 方法名：packUnpackRoundTrip、chineseContentRoundTrip。
```

**验收清单：**
- [ ] 关注 2 位作者、存 1 个预设、提 1 个应用后导出备份，ZIP 里有 4 个文件。
- [ ] 清空应用数据后恢复备份，关注作者、预设、提取历史、设置全回来。
- [ ] 恢复一个缺了 `presets.json` 的备份，只恢复有的三项、提示缺的那项，不报错。

**涉及文件：** 新增 `app/.../BackupStore.kt`、新增 `core/.../jobs/BackupZip.kt`；改 `app/.../AppSettings.kt`（仅当 `raw/restoreRaw` 不存在时补）、各 Store 的 `restoreRaw`（仅当不存在时补）、设置页/同步页（以定位命令为准）。其余不动。

---

---

## F31 回归测试套件扩展

**目标：** 给 v1.10.0 与 v1.11.0 修过的四个毛病各补一条回归测试：修过的东西以后再改坏，测试立刻报出来。

**前置核实（已读过代码）：** 测试目录 `core/src/test/java/com/lingguang/toolkit/core/` 已有 50+ 个测试文件（含 `JobQueueTest.kt`、`BatchRetryTest.kt`、`SelfCheckTest.kt`、`SigningRegressionTest.kt`、`SyncManifestPartialTest.kt`、`SyncManifestTest.kt`）；夹具在 `core/src/test/resources/`（`bundle-meizhuangdian`、`queryShareInfo-meizhuangdian-invalid.json`、`queryShareInfo-wanglian.json`、`template-sq.apk`）。

**改动 1——新增测试文件（四个文件，各写一个方法，方法名照搬）：**
- `core/src/test/java/com/lingguang/toolkit/core/jobs/ScheduledBatchReplaceTest.kt`，方法 `rescheduleReplacesNotDuplicates`：背景 v1.10.0 修过 WorkManager 调度 `UPDATE→REPLACE`。断言：同一作者调两次 `schedule`，WorkManager 里只剩一条 periodic work（用 `WorkManager.getInstance(context).getWorkInfosByTag("author-recheck")` 查，数量为 1）。
- `core/src/test/java/com/lingguang/toolkit/core/apk/SessionLeakTest.kt`，方法 `destroyedActivityCancelsSession`：背景 v1.10.0 修过孤儿 PackageInstaller 会话泄漏与看门狗。断言：Activity 销毁后，未完成的安装会话被取消（调 `SessionInstaller` 的取消入口，断言会话列表为空；入口名以定位命令为准）。
- `core/src/test/java/com/linguang/toolkit/core/drive/SyncPartialManifestTest.kt`，方法 `partialSyncKeepsFullManifest`：背景 v1.10.0 修过“部分同步记成完整清单”。断言：一次同步只成功一半文件，写盘的清单仍标记未完成的那几个为待同步（读回清单文件核对）。
- `core/src/test/java/com/lingguang/toolkit/core/drive/SyncFailedEntriesTest.kt`，方法 `failedDownloadsStayInManifest`：背景 v1.11.0 修过“部分同步丢掉下载失败的远端条目”。断言：一个文件下载失败后，远端清单里该条目仍在，下次同步会重试它。
定位命令（执行者先跑，确认入口真名再写断言）：
```
grep -rn "fun.*[Ss]ession\|abandonSession\|cancelSession" app/src/main/java/com/lingguang/toolkit/SessionInstaller.kt | head
grep -rn "fun.*manifest\|Manifest" core/src/main/java/com/lingguang/toolkit/core/drive/DriveBackup.kt | head
```

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL；测试总数 = 基线 330 + 新增 4 = 334，通过 0 失败）。
2. 故意改坏验证：把 `schedule` 的 `ExistingPeriodicWorkPolicy` 临时改回 `KEEP`，跑 `rescheduleReplacesNotDuplicates`，预期失败；改回 `UPDATE`，再跑，预期通过。改坏验证做完必须还原。

**验收清单：**
- [ ] 四个新测试文件都在，方法名与上面一致，全部通过。
- [ ] 改坏验证做过且已还原（git diff 只剩四个新文件）。
- [ ] 全量测试 334 通过 0 失败。

**涉及文件：** 新增四个测试文件；生产代码一个字不动。`[待用户定]`：四个断言里涉及的入口真名若与定位结果不符，以定位结果为准。已定（2026-12-01 定位）：入口真名与正文一致——`SessionInstaller.kt` 有 `createSession()`、`installIntoSession(sessionId, apkFile)`、`abandonSession(sessionId)`（第 93–95 行接口，第 104/111/135 行实现）；`DriveBackup.kt` 有 `Manifest` 数据类（第 53 行）与 `readManifest(zipFile)`（第 113 行）。正文照搬。

---

## F32 离线提取夹具扩展

**目标：** 再加三个离线夹具，让提取逻辑不用联网就能测：一个作者主页响应、一个多应用包、一个已失效分享响应。

**前置核实（已读过代码）：** `core/src/test/resources/` 已有 `bundle-meizhuangdian`、`queryShareInfo-meizhuangdian-invalid.json`、`queryShareInfo-wanglian.json`、`template-sq.apk`；`ExtractorFixtureTest.kt` 已存在。

**改动 1——加三个夹具文件（内容来源写死，不许现编）：**
- `core/src/test/resources/profile-xiaosuishixue.json`：用真接口返回。取法命令（执行者跑，输出直接存文件，不改内容）：
```
curl -s "https://cognihome.lingguang.com/share/queryShareInfo.json" --data-urlencode "shareId=USER_PROFILE-2099002264394079" -o core/src/test/resources/profile-xiaosuishixue.json
```
若接口返回 `SHARE_CONTENT_INVALID`，改用已提取过的作者主页数据（`~/workspace/linguang-extraction/profile-xiaosuishixue-outputs/` 里任选一个 `apps.json` 的原始响应，若也没有，记 [待用户定]，不编数据）。已核实（2026-12-01）：live 接口已返回 `SHARE_CONTENT_INVALID`（小穗时雪主页已失效，JSON POST + Referer 实测）；`profile-xiaosuishixue-outputs/` 里没有 `apps.json`，只有 10 个单应用 `.profile-meta-*.json`（拼不出 contentCardList 响应）；参考文档只有字段表，无真实响应。结论：此夹具目前无真实数据来源，[待用户定] 保留，不编数据。
- `core/src/test/resources/bundle-wanglian/`：从已提取的网恋模拟器包复制（`~/workspace/lingguang-extraction/` 里找 `wanglian` 相关目录；找不到记 [待用户定]）。已定（2026-12-01）：来源存在——`~/workspace/linguang-extraction/outputs/01-网恋模拟器/`（有 `_api.json`、`_meta.json`、`assets`、`base.js`；空目录 `wanglian-tongzhuo` 不是它）。从该目录复制。
- `core/src/test/resources/queryShareInfo-dead.json`：内容照搬 `queryShareInfo-meizhuangdian-invalid.json` 的结构，把 `shareId` 换成一个已失效的编号，预期 `queryShareInfo` 抛 `SHARE_CONTENT_INVALID`。

**改动 2——`ExtractorFixtureTest.kt` 加三个方法（方法名照搬）：**
- `profileFixtureParsesTenApps`：读 `profile-xiaosuishixue.json`，断言解析出 10 个应用（小穗时雪实测 10 个）。
- `wanglianBundleExtractsOffline`：用 `bundle-wanglian` 跑离线提取，断言产物文件数与 `bundle-meizhuangdian` 的离线测试一致（只比数量与名字，不比内容）。
- `deadShareThrowsInvalid`：读 `queryShareInfo-dead.json`，断言抛错信息含 `SHARE_CONTENT_INVALID`。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL；测试总数 = 基线 330 + 新增 3 = 333）。
2. 夹具文件不许含真实账号密码；跑 `grep -rn "password\|token" core/src/test/resources/profile-xiaosuishixue.json`，预期无输出（token 指账号令牌；`USER_PROFILE-` 编号本身不是密码，可留）。

**验收清单：**
- [ ] 三个夹具文件都在，来源命令或复制路径已记进文件头注释。
- [ ] 三个新方法全部通过；断网跑测试仍通过（证明真离线）。
- [ ] 夹具里无账号密码。

**涉及文件：** 新增三个夹具 + 改 `ExtractorFixtureTest.kt`。其余不动。

---

## F33 错误提示统一

**目标：** 所有报给用户的错误走同一个出口：标题 + 一句话原因 + 一个修复按钮。不再有光秃秃的报错字。

**前置核实（已读过代码）：** `core/.../compat/AllFilesAccessException.kt` 第 13 行 `class AllFilesAccessException(message: String) : IllegalStateException(message)`；`FailureAlertStore`（`file/load/save/acknowledge/snooze`，文件 `failure-alert-state.json`）已存在；`AppSettings` 是 `object`。

**改动 1——新增文件 `app/src/main/java/com/lingguang/toolkit/ErrorDisplay.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.app.Activity
import android.widget.Toast

/** 错误提示统一出口（F33）：调用方只传异常，标题/原因/修复按钮由这里定。 */
object ErrorDisplay {
    data class Shown(val title: String, val message: String, val fixLabel: String?, val onFix: (() -> Unit)?)

    fun describe(e: Throwable): Shown = when (e) {
        is AllFilesAccessException -> Shown(
            "没有全部文件访问权限", "没有这个权限，文件放不到你指定的位置。",
            "去授权", null, // onFix 由调用方填 AllFilesGate.ensure（见改动 2）
        )
        is java.net.UnknownHostException -> Shown(
            "没联网", "请检查网络后重试。", "重试", null,
        )
        else -> {
            val msg = e.message ?: e.javaClass.simpleName
            if (msg.contains("SHARE_CONTENT_INVALID")) Shown(
                "这个分享已失效", "对方可能删了它或改了权限，换个链接再试。", null, null,
            ) else Shown("出错了", msg, null, null)
        }
    }

    fun show(activity: Activity, e: Throwable, onFix: (() -> Unit)? = null) {
        val shown = describe(e)
        Toast.makeText(activity, "${shown.title}：${shown.message}", Toast.LENGTH_LONG).show()
        // 修复按钮由调用方在界面上另画（Toast 放不下按钮）；本函数只负责提示文案统一。
    }
}
```

**改动 2——三个调用点接修复按钮。**
定位命令（执行者先跑，确认三处真名再动手）：
```
grep -rn "AllFilesAccessException\|UnknownHostException\|SHARE_CONTENT_INVALID" app/src/main/java/com/lingguang/toolkit/*.kt | grep -v "ErrorDisplay" | head
```
- 全部文件权限报错处：`catch (e: AllFilesAccessException)` 的分支改成 `ErrorDisplay.show(this, e)`，并在该页加一个“去授权”按钮，点调 `AllFilesGate.ensure(this) { 重新执行上一步 }`。
- 联网失败处：`catch` 里改成 `ErrorDisplay.show(this, e)`，并在该页加一个“重试”按钮，点调原来的重试入口（以定位到的实际方法为准）。
- 分享失效处：`catch` 里改成 `ErrorDisplay.show(this, e)`，不加按钮。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/jobs/ErrorDisplayTest.kt`——注意：`ErrorDisplay` 在 app 模块用到了 `Activity`；改为测 `describe` 的纯逻辑部分：把 `describe` 抽到 `core` 的 `ErrorText` object（新文件 `core/src/main/java/com/lingguang/toolkit/core/jobs/ErrorText.kt`，`describe` 原样搬过去，`ErrorDisplay.show` 改调它），测试文件测它：
```kotlin
// 1. AllFilesAccessException → title 是“没有全部文件访问权限”。
// 2. UnknownHostException → title 是“没联网”。
// 3. message 含 SHARE_CONTENT_INVALID → title 是“这个分享已失效”。
// 方法名：allFilesAccessTitle、noNetworkTitle、deadShareTitle。
```

**验收清单：**
- [ ] 关掉全部文件权限提一次，提示标题是“没有全部文件访问权限”，点“去授权”跳授权页。
- [ ] 断网提一次，提示标题是“没联网”，点“重试”重新跑。
- [ ] 贴一个已失效分享，提示标题是“这个分享已失效”，没有修复按钮。

**涉及文件：** 新增 `app/.../ErrorDisplay.kt`、新增 `core/.../jobs/ErrorText.kt`；改三个调用点（以定位命令为准）。其余不动。

---

## F34 大包提取性能

**目标：** 提大包时速度可调、内存有上限：下载并发数跟 Pro 设置走，单个文件不整块读进内存。

**前置核实（已读过代码）：** `Extractor.defaultClient(threads: Int = 8)`（`maxRequests = threads`，`maxRequestsPerHost = threads`）；`extract(meta: ShareMeta, outDir: File, threads: Int = 8)`；`JobQueue.MAX_PARALLEL_EXTRACTS = 2`；`AppSettings.getConcurrency(context)`（4–16，默认 8）已存在。

**改动 1——并发数跟设置走。**
定位命令：
```
grep -rn "defaultClient(\|extract(meta" app/src/main/java/com/lingguang/toolkit/BatchService.kt app/src/main/java/com/lingguang/toolkit/MainActivity.kt | head
```
在定位到的构造 `Extractor` 与调 `extract` 的地方，把写死的 `8` 改成 `AppSettings.getConcurrency(context)`（`context` 是当时可用的 Context）；`BatchService` 里 `JobQueue.MAX_PARALLEL_EXTRACTS = 2` 不动（打包串行、提取并行各 2 的策略不变）。

**改动 2——下载不整块读内存。**
定位命令：
```
grep -rn "readBytes()\|readByteArray" core/src/main/java/com/lingguang/toolkit/core/extract/Extractor.kt | head
```
在定位到的下载函数里，把“整块读进内存再写盘”改成流式写盘（原样粘贴，`responseBody` 与 `dest` 以定位到的实际变量名为准）：
```kotlin
responseBody.byteStream().use { input ->
    dest.outputStream().buffered().use { output ->
        input.copyTo(output)
    }
}
```
改完删掉原来的 `readBytes()` 调用，不留两份。

**改动 3——大包自动降并发。**
在 `extract` 入口加三行（原样粘贴，`meta` 是当时的参数名）：
```kotlin
val totalBytes = meta.totalBytesOrNull() ?: 0L   // 若 ShareMeta 没有该字段，改成从 bundle 清单估算，见 [待用户定]
val threads = if (totalBytes > 100L * 1024 * 1024) 4 else threads
```
注意：`meta.totalBytesOrNull()` 若不存在，执行者先跑定位命令 `grep -n "totalBytes\|size" core/.../extract/ShareMeta.kt | head`，有就用它，没有就记 [待用户定]（不编字段）。已定（2026-12-01 定位）：`ShareMeta` 没有总字节数字段（定义在 `Models.kt:16–32`，只有 String 字段；根本没有 `ShareMeta.kt` 这个文件，定位命令里的路径是错的）。入口处也拿不到总字节数——包是 HTML 页（`extractInternal` 用 `httpGetString` 拉取），不是落盘的 ZIP；清单由 `extractInternal` 在下载后才写。所以正文的三行不能放在 `extract` 入口：改到清单写出后，清单写出时各文件大小已知，在该处汇总字节数再定线程数；入口那三行删除。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/extract/ConcurrencyTest.kt`（新文件，内容照搬）：
```kotlin
// 1. defaultClient(4).dispatcher.maxRequests == 4；defaultClient(16).dispatcher.maxRequests == 16。
// 2. getConcurrency 的钳制：1→4，99→16（AppSettings 是 app 模块，纯 JVM 测不了；改为测 core 里新抽的钳制函数 coerceConcurrency，见改动 1 的配套——把钳制逻辑抽成 core 函数，AppSettings 改调它）。
// 方法名：clientThreads、concurrencyClamping。
```

**验收清单：**
- [ ] Pro 设置里并发改成 4 再提，下载并发数为 4（抓日志里的线程数核对）。
- [ ] 提一个 100MB 以上的包，全程内存不超 512MB（`adb shell dumpsys meminfo` 看峰值）。
- [ ] 改动前后同一包提两次，产物文件逐个相同。

**涉及文件：** `core/.../extract/Extractor.kt`、`app/.../BatchService.kt`、`app/.../MainActivity.kt`（以定位命令为准）、`app/.../AppSettings.kt`（仅钳制抽取）。其余不动。

---

## F35 启动耗时打点与懒加载

**目标：** 应用启动时给关键步骤打时间点，非关键的 store 加载挪出主线程；启动超过 2 秒的步骤在日志里标出来。

**前置核实（已读过代码）：** v1.14.0 没有 Application 子类（`AndroidManifest.xml` 与 app 模块里无 `Application` 子类）；`MainActivity.onCreate` 已存在；`FollowedAuthorsStore.load`、`PresetStore.load`、`HistoryStore.load` 都是同步读 SharedPreferences。

**改动 1——`MainActivity.kt`：启动打点。**
定位命令：`grep -n "override fun onCreate" -A 15 app/src/main/java/com/lingguang/toolkit/MainActivity.kt | head -25`。在 `onCreate` 开头加一行：
```kotlin
val bootStart = android.os.SystemClock.elapsedRealtime()
```
在 `onCreate` 末尾（`setContent` 之后）加以下整段（原样粘贴）：
```kotlin
val bootMs = android.os.SystemClock.elapsedRealtime() - bootStart
android.util.Log.i("BootTime", "onCreate 耗时 ${bootMs}ms")
if (bootMs > 2000) {
    android.util.Log.w("BootTime", "启动超过 2 秒，需看上面各步骤的打点")
}
```
在 `onCreate` 里每个 store 加载处（`FollowedAuthorsStore.load` / `PresetStore.load` / `HistoryStore.load`，以定位到的实际调用为准），调用前后各加一行：
```kotlin
val t0 = android.os.SystemClock.elapsedRealtime()
// 原来的 load 调用不动
android.util.Log.i("BootTime", "<Store名> load 耗时 ${android.os.SystemClock.elapsedRealtime() - t0}ms")
```

**改动 2——非关键加载挪出主线程。**
定位到的三个 `load` 调用里，只有首页首屏必须的那一个留在主线程；其余两个改成：
```kotlin
lifecycleScope.launch(Dispatchers.IO) {
    val data = <Store>.load(this@MainActivity)
    withContext(Dispatchers.Main) { /* 原来用 data 的那几行，原样搬进来 */ }
}
```
需要 `import androidx.lifecycle.lifecycleScope`、`import kotlinx.coroutines.Dispatchers`、`import kotlinx.coroutines.launch`、`import kotlinx.coroutines.withContext`（缺哪个补哪个）。哪一个留主线程由定位结果定：首屏直接用的留主线程，其余两个挪走；若三个都是首屏用的，三个都留主线程，只打点、不挪，记 [待用户定]。已定（2026-12-01 定位，1.14.1-clean 树）：三个 load 只有一个在启动路径上——`PresetStore.load` 经 `PresetStore.active(this)` 在 `MainActivity.onCreate` 里同步读，结果 `effectivePreset` 直接喂 `refreshHomeState()` 首屏渲染，留主线程；`FollowedAuthorsStore.load` 只在 `BatchService`/`ProfileActivity`/`AuthorRecheck`/`ScheduledBatchWorker` 里，不在 onCreate；`HistoryStore.load` 在 app 模块里没有任何调用。不用挪任何一个，只加打点。

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 不新增 JVM 测试（本条是启动时序）；验收全走手动清单。

**验收清单：**
- [ ] 冷启动看 logcat，`BootTime` 有 `onCreate 耗时` 一行与每个 store 的一行。
- [ ] 冷启动三次，`onCreate 耗时` 均 < 2000ms；超了的那次有 warning 行。
- [ ] 关注作者列表与预设列表内容与改动前一致（挪线程后数据仍能显示）。

**涉及文件：** `app/.../MainActivity.kt`。其余不动。

---

## F36 数据迁移与升级

**目标：** 应用升级时老数据自动迁到新格式：加一个版本号 + 按顺序跑的迁移函数，迁坏了不丢数据（先备份再迁）。

**前置核实（已读过代码）：** `FollowedAuthorsStore` 用 `Json { ignoreUnknownKeys = true }`，缺字段有默认值（如 `checkIntervalMinutes` 缺了默认 60）；`AppSettings` 用 `getSharedPreferences("lingguang_settings")`；`JobQueueStore`（F5）是一行一任务的文本格式。

**改动 1——新增文件 `app/src/main/java/com/lingguang/toolkit/MigrationRunner.kt`（完整内容，照搬）：**
```kotlin
package com.lingguang.toolkit

import android.content.Context

/** 数据迁移（F36）：版本号存在 lingguang_settings 的 "schema_version" 里，默认 0。 */
object MigrationRunner {
    const val CURRENT_SCHEMA = 1

    fun run(context: Context) {
        val prefs = context.getSharedPreferences("lingguang_settings", Context.MODE_PRIVATE)
        val from = prefs.getInt("schema_version", 0)
        if (from >= CURRENT_SCHEMA) return
        // 先备份：把三家原始串各存一份带时间戳的备份键，迁坏了能回来。
        prefs.edit()
            .putString("backup_authors_v$from", FollowedAuthorsStore.raw(context))
            .putString("backup_history_v$from", HistoryStore.raw(context))
            .putString("backup_presets_v$from", PresetStore.raw(context))
            .apply()
        if (from < 1) migrateTo1(context)
        prefs.edit().putInt("schema_version", CURRENT_SCHEMA).apply()
    }

    /** v0 → v1：作者缺 checkIntervalMinutes 的补 60（FollowedAuthorsStore.load 已默认 60，这里只做一次显式落盘）。 */
    private fun migrateTo1(context: Context) {
        val authors = FollowedAuthorsStore.load(context)
        authors.forEach { a ->
            if (a.checkIntervalMinutes !in 15..1440) {
                FollowedAuthorsStore.updateInterval(context, a.token, 60)
            }
        }
    }
}
```
注意：`PresetStore.raw(context)` 以定位命令为准（`grep -n "fun raw" PresetStore.kt`）；若不存在，在 `PresetStore.kt` 里按 `FollowedAuthorsStore.raw` 的写法补一个。

**改动 2——`MainActivity.kt`：启动时先跑迁移。**
定位锚点：`override fun onCreate` 的第一行（`super.onCreate` 之后），插入一行：
```kotlin
MigrationRunner.run(this)
```

**构建与测试命令：**
1. `./build.sh`（预期：BUILD SUCCESSFUL）。
2. 新增 JVM 测试文件 `core/src/test/java/com/lingguang/toolkit/core/jobs/MigrationTest.kt`——注意：`MigrationRunner` 在 app 模块用到了 `Context`，纯 JVM 测不了；改为测迁移的纯逻辑：把 `migrateTo1` 的判断抽到 `core` 的 `MigrationRules` object（新文件 `core/src/main/java/com/lingguang/toolkit/core/jobs/MigrationRules.kt`，函数 `fun needsIntervalFix(minutes: Int): Boolean = minutes !in 15..1440`），测试文件测它：
```kotlin
// 1. needsIntervalFix(60) == false；needsIntervalFix(0) == true；needsIntervalFix(2000) == true；needsIntervalFix(15) == false。
// 方法名：intervalFixCases。
```

**验收清单：**
- [ ] 装一个老版本（v1.13.0 的包）关注 1 位作者，再装新版打开，`schema_version` 变 1，作者还在、间隔是 60。
- [ ] 备份键 `backup_authors_v0` 等三个键存在（`adb shell run-as com.lingguang.toolkit cat` 或设置页看不到则用日志核对）。
- [ ] 再次打开不重复迁移（`schema_version` 已是 1，`run` 直接返回）。

**涉及文件：** 新增 `app/.../MigrationRunner.kt`、新增 `core/.../jobs/MigrationRules.kt`；改 `app/.../MainActivity.kt`、`app/.../PresetStore.kt`（仅当 `raw` 不存在时补）。其余不动。

---

---

## F37 发布检查清单

**目标：** 一次发版从改版本号到交付消息的完整检查单，一步不漏：改版本号、打壳模板、跑测试、打三个包、跑核对脚本、传网盘、回读校验、写版本记录、发交付消息。

**做哪几步：**

**第 0 步——定版本号。**
定位锚点（`app/build.gradle.kts` 第 23–24 行，原样存在）：
```kotlin
        versionCode = 15
        versionName = "1.14.0"
```
操作：把两行改成新版本号（下一版干净号：`versionCode = 17` / `versionName = "1.17.0"`）。只改这两行。

**第 1 步——壳模板（只有改了 `shell/` 才做，没改跳过）。**
定位锚点（`build.sh` 末尾的分支，原样存在）：`if [ "${1:-}" = "build-shell-templates" ]`，循环 `for T in 28 34 35 36`，分别打 `:shell:assembleDebug "-PshellTargetSdk=$T"`，28 拷到 `app/src/main/assets/template-sq.apk`，其余拷到 `app/src/main/assets/template-$T.apk`。
命令（在 `~/workspace/lingguang-service-app` 里跑）：
```
./build.sh build-shell-templates
```
预期输出：四行 `build-shell-templates: targetSdk <N> -> app/src/main/assets/template-*.apk (<字节数> bytes)`。

**第 2 步——全量构建 + 测试。**
定位锚点（`README.md` “Version verification — v1.14.0” 一节，原样存在）：`./build.sh :core:test :app:testDebugUnitTest assembleDebug assembleRelease`。
命令：
```
./build.sh :core:test :app:testDebugUnitTest assembleDebug assembleRelease
```
预期输出：`BUILD SUCCESSFUL`；测试总数按本包对照表（v1.14.0 基线 330：core 294 + app 29 + shell 7，0 失败；新版总数以各条对照表为准）。构建耗时 11–29 分钟是正常的（本机 CPU 被另一条线占满），不要中途杀掉。

**第 3 步——把两个 APK 拷到 `dist/` 并改名。**
定位锚点（`README.md` 第 476 行与 `dist/` 目录，原样存在）：`app/build/outputs/apk/debug/app-debug.apk` 与 `app/build/outputs/apk/release/app-release-unsigned.apk`；`dist/` 里已有 `lingguang-toolkit-1.14.0-debug.apk` / `lingguang-toolkit-1.14.0-release-unsigned.apk` 同款命名。
命令（`<VER>` 换成新版本号，如 `1.17.0`）：
```
cp app/build/outputs/apk/debug/app-debug.apk dist/lingguang-toolkit-<VER>-debug.apk
cp app/build/outputs/apk/release/app-release-unsigned.apk dist/lingguang-toolkit-<VER>-release-unsigned.apk
ls -l dist/lingguang-toolkit-<VER>-*.apk
```
预期输出：两个文件都在，大小非零（debug 约 20–35MB，release-unsigned 约 19–28MB，以实际为准）。

**第 4 步——打源码 ZIP。**
定位锚点（`README.md` 第 495–497 行，原样存在）：源码 ZIP 排除 `work/`、`dist/`、`out/`、编译缓存/日志、`local.properties`、旧 `*.zip` 文件；v1.14.0 是 344 条目 / 270 文件；ZIP 里的 README 与磁盘一致；`versionCode` / `versionName` 在 ZIP 内可确认。
命令：
```
cd ~/workspace/lingguang-service-app
zip -r ../lingguang-service-app-<VER>-src.zip . \
  -x 'work/*' 'dist/*' 'out/*' '*/build/*' '.gradle-home/*' \
  'local.properties' '*.zip' '.gradle/*'
mv ../lingguang-service-app-<VER>-src.zip ./lingguang-service-app-<VER>-src.zip
unzip -l lingguang-service-app-<VER>-src.zip | tail -2
unzip -p lingguang-service-app-<VER>-src.zip app/build.gradle.kts | grep -E "versionCode|versionName"
unzip -l lingguang-service-app-<VER>-src.zip | grep -iE '\.(jks|keystore|pem|key|env)$|/\.env$' || echo "no forbidden files"
```
预期输出：`unzip -l` 尾行给出条目总数；`grep versionCode/versionName` 显示新版本号；最后一行输出 `no forbidden files`（ZIP 里不许有 keystore/私钥/env 文件）。

**第 5 步——跑核对脚本。**
定位锚点（`work/v1.14.0-verify.sh` 文件头，原样存在）：用法 `./v1.14.0-verify.sh <debug-apk> <release-unsigned-apk> <source-zip>`；环境变量 `EXPECTED_VERSION_CODE`（默认 15）、`EXPECTED_VERSION_NAME`（默认 1.14.0）、`EXPECTED_MIN_SDK`（默认 26）、`EXPECTED_TARGET_SDK`（默认 34）、`EXPECTED_TEST_TOTAL`、`V113_SRC_ZIP`、`V113_SRC_SHA`。
操作：先把脚本复制一份改名（不要改原脚本）：
```
cp work/v1.14.0-verify.sh work/v<VER>-verify.sh
```
把新脚本里的默认值改成新版期望值：`EXPECTED_VERSION_CODE` 默认改成新 versionCode，`EXPECTED_VERSION_NAME` 默认改成新 versionName，`V113_SRC_ZIP` 默认改成上一版的源码 ZIP 路径，`V113_SRC_SHA` 默认改成上一版源码 ZIP 的 SHA-256（上一版的 SHA 在 README 的版本记录里）。
命令：
```
EXPECTED_TEST_TOTAL=<新版测试总数> ./work/v<VER>-verify.sh \
  dist/lingguang-toolkit-<VER>-debug.apk \
  dist/lingguang-toolkit-<VER>-release-unsigned.apk \
  lingguang-service-app-<VER>-src.zip
```
预期输出：末尾一行 `RESULT: 14 passed, 0 failed`，退出码 0。14 项是：3 个 SHA-256、基线 ZIP 哈希、两个 badging、debug apksigner（v2+v3 true、v1 false）、release-unsigned DOES NOT VERIFY、两个 zipalign、测试计数（+总数对照）、源码 ZIP diff、凭据扫描。有一项 FAIL 就停下修，不许带着 FAIL 发版。

**第 6 步——传网盘 + 回读校验。**
定位锚点（`work/v1.14.0-drive-upload.txt`，原样存在）：payload 夹 `https://drive.google.com/drive/folders/1a65e-zHFHZGR0WGHOy4mVjp1yCGVEZPF`，夹 id `1a65e-zHFHZGR0WGHOy4mVjp1yCGVEZPF`；上传命令模板与下载回读命令模板见该文件；`hatch_gws_cli` 在 `/opt/hatch/bin/hatch_gws_cli`（`drive` 别名已废）。
命令（`<VER>` 换成新版本号；每条上传命令打印出的文件 id 记下来，填进对应的下载命令）：
```
hatch_gws_cli drive files create --params '{"ignoreDefaultVisibility":true}' --json '{"name":"lingguang-toolkit-<VER>-debug.apk","parents":["1a65e-zHFHZGR0WGHOy4mVjp1yCGVEZPF"]}' --upload /home/hatch/workspace/lingguang-service-app/dist/lingguang-toolkit-<VER>-debug.apk
hatch_gws_cli drive files create --params '{"ignoreDefaultVisibility":true}' --json '{"name":"lingguang-toolkit-<VER>-release-unsigned.apk","parents":["1a65e-zHFHZGR0WGHOy4mVjp1yCGVEZPF"]}' --upload /home/hatch/workspace/lingguang-service-app/dist/lingguang-toolkit-<VER>-release-unsigned.apk
hatch_gws_cli drive files create --params '{"ignoreDefaultVisibility":true}' --json '{"name":"lingguang-service-app-<VER>-src.zip","parents":["1a65e-zHFHZGR0WGHOy4mVjp1yCGVEZPF"]}' --upload /home/hatch/workspace/lingguang-service-app/lingguang-service-app-<VER>-src.zip
```
回读校验（`<FILE_ID_*>` 换成上面三条返回的 id）：
```
hatch_gws_cli drive files get --params '{"fileId":"<FILE_ID_DEBUG>","alt":"media"}' -o /tmp/lingguang-toolkit-<VER>-debug.apk && sha256sum /tmp/lingguang-toolkit-<VER>-debug.apk
hatch_gws_cli drive files get --params '{"fileId":"<FILE_ID_RELEASE>","alt":"media"}' -o /tmp/lingguang-toolkit-<VER>-release-unsigned.apk && sha256sum /tmp/lingguang-toolkit-<VER>-release-unsigned.apk
hatch_gws_cli drive files get --params '{"fileId":"<FILE_ID_SRC>","alt":"media"}' -o /tmp/lingguang-service-app-<VER>-src.zip && sha256sum /tmp/lingguang-service-app-<VER>-src.zip
```
预期输出：三个下载回读的 SHA-256 与第 5 步核对脚本输出的三个 SHA-256 逐个相同。有一个不同就不算发完，只许报“已上传 / 未同步 / 失败”并点名是哪个文件。

**第 7 步——写 README 版本记录。**
定位锚点（`README.md` 第 17 行与第 429 行，原样存在）：`## Status — v1.14.0 (2026-11-30)` 在文件顶部；`## Version verification — v1.14.0 (2026-11-30)` 在后部；每版两节，Status 在前、Verification 在后。
操作：
1. 在 `## Status — v1.14.0` 之前插入新的一节 `## Status — v<VER> (YYYY-MM-DD)`，按第 3 节的模板写（见“产出物模板”）。
2. 在 `## Version verification — v1.14.0` 之前插入新的一节 `## Version verification — v<VER> (YYYY-MM-DD)`，按第 3 节的模板写。
3. 两节写完后 `grep -n "## Status — v<VER>\|## Version verification — v<VER>" README.md`，确认各出现一次。

**第 8 步——发交付消息。**
定位锚点（历版交付口径）：白话、不贴代码；debug APK 随消息发 + 网盘 payload 夹链接；写清这一版改了什么、已知偏差、没验过什么；提醒用户装前检查手机存储。
操作：按第 3 节的模板写，逐项填实数（大小、SHA-256 前 8 位、测试数、网盘文件 id），不许写没核实过的数字。

**产出物模板：**

**模板 A——README Status 节（照搬格式，逐项填实数）：**
```markdown
## Status — v<VER> (YYYY-MM-DD)

**一句话说明这一版是什么**（如：硬化波 / 功能波：F1 作者自动检查恢复入口）。

- **改了什么：** 每条一句话，带文件路径。
- **测试：** <总数>/<总数>，0 失败（core <n> + app <n> + shell <n>，从测试结果 XML 独立数过）。
- **核对脚本：** 14/14 PASS（`work/v<VER>-verify.sh`，`EXPECTED_TEST_TOTAL=<总数>`）。
- **产物：** debug APK <字节数> B，SHA-256 <完整值>；release-unsigned <字节数> B，SHA-256 <完整值>；源码 ZIP <字节数> B，SHA-256 <完整值>。网盘：debug id <id>，release id <id>，src id <id>，三件下载回读 SHA 已验证。
- **已知偏差（用户可见）：** 有就逐条写，没有就写“无”。
- **没验过：** 真机安装/运行一律写在这里，不许写“已验证”。
```

**模板 B——README Version verification 节（照搬格式，逐项填实数）：**
```markdown
## Version verification — v<VER> (YYYY-MM-DD)

What is proven for this version, and what remains open.

### Proven on the JVM (this VM)

- `./build.sh :core:test :app:testDebugUnitTest assembleDebug assembleRelease` — **BUILD SUCCESSFUL in <用时>**。测试计数：**<总数>/<总数>，0 失败** — core **<n>/<n>**，app **<n>/<n>**，shell **<n>/<n>** — 从测试结果 XML 独立数过。
- Debug APK `app/build/outputs/apk/debug/app-debug.apk` — <字节数> B，SHA-256 `<完整值>`。`aapt dump badging`：package `com.lingguang.toolkit`，versionCode <n>，versionName <VER>，minSdk 26，targetSdk 34，label 灵光打包；`MANAGE_EXTERNAL_STORAGE` 与 `POST_NOTIFICATIONS` present。`apksigner verify`：v2+v3 true，v1 false（minSdk 26 下的预期值）。
- Release-unsigned `app/build/outputs/apk/release/app-release-unsigned.apk` — <字节数> B，SHA-256 `<完整值>`。`apksigner verify`：DOES NOT VERIFY（未签名，预期行为）。
- Source ZIP `lingguang-service-app-<VER>-src.zip` — <文件数> 文件 / <条目数> 条目；与上一版 diff：新增 <n> / 删除 <n> / 改动 <n>。凭据扫描：0 非白名单匹配。
- 核对脚本 `work/v<VER>-verify.sh` 14/14 PASS。

### Still NOT verified

- **On-phone install/run.**（真机没装过就必须留这一条，一字不改。）
- （其余没验过的逐条列出。）
```

**模板 C——交付消息（照搬格式，逐项填实数）：**
```
v<VER> 好了，装这个：<网盘 payload 夹链接>

这一版改了：
- <一句话一条>

debug APK（可直接装）：<文件名>，<大小>，SHA-256 前 8 位 <xxxx>
网盘三件：debug / release-unsigned / 源码 ZIP，下载回读都对过了。

注意：
- <已知偏差，有就写，没有不写>
- 还没在真机上装过，装前先看一眼手机存储够不够。
```

**执行命令：** 见“做哪几步”第 0–8 步的逐条命令；按顺序跑，不许跳步，不许并行跑第 2 步与第 5 步（第 5 步要等第 2 步的产物）。

**验收清单：**
- [ ] `grep -n "versionCode\|versionName" app/build.gradle.kts` 显示新版本号。
- [ ] `./build.sh` 输出 `BUILD SUCCESSFUL`，测试 0 失败。
- [ ] 核对脚本输出 `RESULT: 14 passed, 0 failed`，退出码 0。
- [ ] 三个下载回读 SHA-256 与核对脚本输出逐个相同。
- [ ] README 里新 Status 节与新 Verification 节各出现一次。
- [ ] `unzip -l` 源码 ZIP：无 `.jks/.keystore/.pem/.key/.env` 文件。

**[待用户定]：**
1. **发版节奏**：下一版是 v1.17.0 一次性上，还是 F1–F12 每条单独发一版（版本号怎么排）。
2. **源码 ZIP 的基线**：核对脚本的基线 ZIP 以后是否一直锚定上一版，还是定期改锚到某个固定版。

---

## F38 签名密钥轮换

**目标：** 把发布签名换成新密钥库，让 release APK 真正带签名，不再一直发未签名的 release。旧密钥的密码找不回来，轮换只能走“新建库、归档旧库、改构建配置、验签”这条路。

**做哪几步：**

**第 0 步——先确认现状（只读，不改任何东西）。**
定位锚点（已核实）：
- 密钥库文件存在：`~/workspace/tools/lingguang-release.jks`，2,686 字节，2026-11-29 生成。
- 构建期密码无处可查：`keytool -list -keystore ~/workspace/tools/lingguang-release.jks -storepass changeit` 实测返回 `keytool error: java.io.IOException: keystore password was incorrect`——“changeit”不是它的密码，旧密码找不回来。
- 构建配置现状（`app/build.gradle.kts` 第 36–43 行，原样存在）：
```kotlin
    // AGP's default debug signing is v2-only; the brief requires the
    // service APK to verify v1/v2/v3, so turn all three on for debug.
    // Release is signed as a post-build step (see README.md) so no release
    // key material lives in this source tree.
    signingConfigs {
        getByName("debug") {
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }
```
即：只有 debug 的 signingConfigs，release 没有；release 自 v1.1.0 起一直是未签名的（`apksigner verify` 显示 DOES NOT VERIFY）。
- 旧证书指纹（v1.0.0 交付记录里记的，**本次无法重验**——没密码就列不出证书）：别名 `lingguang-release`，RSA 2048，证书 SHA-256 `A7:BA:DF:26:21:61:58:26:FC:7B:A9:36:71:7E:3F:4A:CD:02:56:44:31:8F:69:71:28:5A:36:BC:12:1C:16:05`。
- 唯一用旧密钥签过的 release 是 v1.0.0（`lingguang-toolkit-1.0.0-release.apk`，9,064,887 B，SHA-256 `7c41bd7c…`）。
操作：跑下面两条只读命令，把输出记下来，不改文件：
```
ls -l ~/workspace/tools/lingguang-release.jks
~/workspace/tools/jdk-21/bin/keytool -list -keystore ~/workspace/tools/lingguang-release.jks -storepass changeit 2>&1 | head -3
```
预期输出：第一条显示文件存在；第二条显示 `keystore password was incorrect`（这正是要轮换的原因，不是故障）。

**第 1 步——用户定新密码（安全入口，不许在聊天里问、不许写进任何文件）。**
操作：给用户发安全入口卡片（Secure Vault 密码采集页），让用户自己在页面上定新密钥库密码。密码规则写死在卡片说明里：至少 12 位，含大小写字母 + 数字 + 符号；不要用生日、手机号、跟旧密码相同。
验收：卡片回执显示“已采集”，不显示密码本身。执行者全程看不到密码明文；若卡片失败，停下报“采集页失败”，不许换聊天里问密码。

**第 2 步——生成新密钥库。**
定位锚点：JDK 在 `~/workspace/tools/jdk-21/bin/keytool`（build.sh 同款路径）。
命令（`[STOREPASS]` 与 `[KEYPASS]` 两处填第 1 步采集到的密码——执行者从安全入口取值，不许贴进聊天、不许写进文件；`[DNAME]` 见 [待用户定] 第 1 条）：
```
~/workspace/tools/jdk-21/bin/keytool -genkeypair -v \
  -keystore ~/workspace/tools/lingguang-release-v2.jks \
  -alias lingguang-release \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass '[STOREPASS]' -keypass '[KEYPASS]' \
  -dname '[DNAME]'
```
预期输出：`Generating 2,048 bit RSA key pair and self-signed certificate (SHA256withRSA)`，退出码 0。新库文件名写死 `lingguang-release-v2.jks`，别名写死 `lingguang-release`（与旧库同名，好接线）。

**第 3 步——归档旧库。**
命令：
```
cp ~/workspace/tools/lingguang-release.jks ~/workspace/tools/lingguang-release-v1-retired.jks
ls -l ~/workspace/tools/lingguang-release*.jks
```
预期输出：三个文件都在：`lingguang-release.jks`（旧库原地不动）、`lingguang-release-v1-retired.jks`（旧库副本）、`lingguang-release-v2.jks`（新库）。
然后把旧库副本传网盘归档（payload 夹 id `1a65e-zHFHZGR0WGHOy4mVjp1yCGVEZPF`，上传命令模板见 F37 第 6 步；v1.0.0 的密钥库已在网盘有归档，文件 id `1uWJsEiammGmZIOmPTBoXIYMbplfUG5_6`，新归档与它放同一夹）：
```
hatch_gws_cli drive files create --params '{"ignoreDefaultVisibility":true}' --json '{"name":"lingguang-release-v1-retired.jks","parents":["1a65e-zHFHZGR0WGHOy4mVjp1yCGVEZPF"]}' --upload /home/hatch/workspace/tools/lingguang-release-v1-retired.jks
```
回读校验：下载回读 SHA-256 与本地 `lingguang-release-v1-retired.jks` 一致。

**第 4 步——构建配置接新库（密码不进源码树）。**
定位锚点：`app/build.gradle.kts` 第 38–43 行的 `signingConfigs` 块（上面已照录）。
操作：在 `signingConfigs {` 内、`getByName("debug") { ... }` 之后，插入以下整段（原样粘贴；密码从环境变量读，不许写死）：
```kotlin
        create("release") {
            storeFile = file(System.getenv("LINGGUANG_KEYSTORE_FILE")
                ?: "${System.getProperty("user.home")}/workspace/tools/lingguang-release-v2.jks")
            storePassword = System.getenv("LINGGUANG_KEYSTORE_PASSWORD") // placeholder: value from env, never a literal
            keyAlias = "lingguang-release"
            keyPassword = System.getenv("LINGGUANG_KEY_PASSWORD") // placeholder: value from env, never a literal
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
```
再在 `buildTypes { release { ... } }` 块里（第 28–31 行，原样存在）加一行：
```kotlin
            signingConfig = signingConfigs.getByName("release")
```
注意：`build.sh` 里加三行环境变量导出（放在 `export GRADLE_OPTS` 之后，密码从安全入口取值，不许写明文）：
```bash
export LINGGUANG_KEYSTORE_FILE="$HOME/workspace/tools/lingguang-release-v2.jks"
export LINGGUANG_KEYSTORE_PASSWORD="<从安全入口取值>"
export LINGGUANG_KEY_PASSWORD="<从安全入口取值>"
```
[待用户定] 第 2 条：密码到底放 build.sh（本机构建机专用）还是改走 `~/.gradle/gradle.properties`（用户家目录，不进源码树）——先按 build.sh 写，定下来再改。

**第 5 步——构建并验签。**
命令：
```
./build.sh :app:assembleRelease
~/workspace/tools/AndroidToolchainOffline/payload/Android/Sdk/build-tools/36.0.0/apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```
预期输出：`apksigner verify` 退出码 0，`v1 scheme: true`，`v2 scheme: true`，`v3 scheme: true`；`--print-certs` 打印的新证书 SHA-256 与第 2 步生成时记录的指纹一致，且与旧指纹 `A7:BA:DF:26:…:05` 不同。
再跑一次 zipalign 核对（build-tools 同目录）：
```
~/workspace/tools/AndroidToolchainOffline/payload/Android/Sdk/build-tools/36.0.0/zipalign -c -v 4 app/build/outputs/apk/release/app-release.apk
```
预期输出：退出码 0。

**第 6 步——写进 README 与交付说明。**
操作：在 README 的 `## Status — v<VER>` 里加两行（照搬）：
```markdown
- **签名密钥已轮换：** release 自本版起用新密钥库 `lingguang-release-v2.jks`（别名 `lingguang-release`，RSA 2048）签名，v1/v2/v3 均 true；新证书 SHA-256 `<完整值>`。
- **升级注意：** 旧版（v1.0.0 release 与全部 debug 版）与新版签名不同，老用户须先卸载旧版再装新版（FAQ“签名不一致”一条已写清）。
```
交付消息里加一句（照搬）：“这次 release 是带签名的正式版；以前装过的 debug 版要先卸载再装，数据在应用内不受影响。”

**产出物模板：**

**模板 A——轮换记录（写进 README Status 节，照搬格式）：**
```markdown
- **签名密钥轮换（F38）：** 旧库 `lingguang-release.jks`（2026-11-29 建，密码已不可查）归档为 `lingguang-release-v1-retired.jks`（网盘文件 id <id>，下载回读 SHA 已验证）；新库 `lingguang-release-v2.jks`（别名 `lingguang-release`，RSA 2048，有效期 10000 天），新证书 SHA-256 `<完整值>`；构建配置已接新库（密码走环境变量，不进源码树）；release 构建 `apksigner verify` v1/v2/v3 全 true，zipalign 通过。
```

**模板 B——新库交接单（存 `~/workspace/tools/lingguang-release-v2-README.md`，照搬格式）：**
```markdown
# 发布密钥库 v2 交接单

- 文件：`~/workspace/tools/lingguang-release-v2.jks`
- 别名：`lingguang-release`
- 算法：RSA 2048，有效期 10000 天
- 证书 SHA-256：<完整值>
- 证书 SHA-1：<完整值>
- 密码：不在本文件里。密码只在 Secure Vault 采集页，由用户本人持有；构建时从环境变量 LINGGUANG_KEYSTORE_PASSWORD / LINGGUANG_KEY_PASSWORD 取。
- 旧库：`lingguang-release-v1-retired.jks`（已归档，网盘文件 id <id>）；旧库密码已不可查，旧库只留作归档，不再用于签名。
- 注意：换了密钥，老用户升级须先卸载旧版（FAQ“签名不一致”一条）。
```

**执行命令：** 见“做哪几步”第 0–6 步的逐条命令；第 1 步（密码采集）必须在第 2 步之前；第 4 步改完配置先跑 `./build.sh :app:assembleRelease` 再继续。

**验收清单：**
- [ ] `keytool -list -keystore ~/workspace/tools/lingguang-release-v2.jks` 能列出别名 `lingguang-release`（用新密码）。
- [ ] `apksigner verify --verbose app/build/outputs/apk/release/app-release.apk`：v1/v2/v3 全 true，退出码 0。
- [ ] 新证书 SHA-256 与旧指纹 `A7:BA:DF:26:…:05` 不同，且已写进 README 与交接单。
- [ ] `grep -rn "LINGGUANG_KEYSTORE_PASSWORD\|LINGGUANG_KEY_PASSWORD" app/ core/ shell/ --include=*.kt --include=*.kts` 无输出（密码没进源码树）；`git diff --stat` 只涉及 `app/build.gradle.kts` 与 `build.sh`。
- [ ] 旧库副本已传网盘且下载回读 SHA 一致。

**[待用户定]：**
1. **证书持有人（DNAME）**：`keytool -dname` 里填什么（CN/OU/O/L/ST/C 六项）——现在没有可用的值，不许编。
2. **密码存放位置**：放 `build.sh`（本机构建机专用）还是 `~/.gradle/gradle.properties`（用户家目录）。
3. **轮换时机**：是下一版（v1.17.0）就换，还是等一个不赶时间的版本再换（换了以后所有老用户升级都要先卸载）。

---

## F39 版本升级迁移测试

**目标：** 老版本数据升新版本时不丢、不崩：给每一次跨版本升级准备一套迁移测试——用真实旧版数据做的夹具 + 逐项核对清单。

**做哪几步：**

**第 0 步——先确认现状：哪些数据要迁移，哪些不用。**
定位锚点（已核实）：
- 要迁移的（存在 SharedPreferences 里的 JSON 串）：
  - 关注作者：`FollowedAuthorsStore`，`PREFS = "lingguang_authors"`，`KEY = "authors"`；`Author` 字段：`token`、`nickName`、`userId`、`avatar`、`knownIds`、`lastCheckMillis`、`checkIntervalMinutes`（默认 60）；读时 `checkIntervalMinutes` 缺失默认 60、越界钳到 15–1440（`?.coerceIn(15, 1440) ?: 60`）；解析失败整份返回空列表（`.getOrElse { emptyList() }`）。
  - 提取历史：`HistoryStore`，`PREFS = "lingguang_history"`，`MAX = 10`；`raw(context)` / `restoreRaw(context, raw)` 已存在。
  - 预设：`PresetStore`，`raw(context)` / `restoreRaw(context, raw)` 已存在。
  - 设置：`AppSettings`，`PREFS = "lingguang_settings"`；键名示例：`mode`（默认 `"simple"`）、`output_choice`（默认 `OUTPUT_PRIVATE`）、`saf_tree_uri`、`preset_name`、`custom_icon_uri`、`tutorial_seen`（默认 false）、`auto_recheck_enabled`（默认 false）。`AppSettings` 没有 `raw/restoreRaw`——导出设置要逐键读（见改动 2）。
- 不用迁移的：任务队列 `JobQueue` 是纯内存状态机（“The queue itself never does I/O”），应用被杀队列就没了，升级不保留、不迁移、不测试。
- 兼容性现状（已核实，全树 10 处 `ignoreUnknownKeys = true`）：`DriveSync.kt:73`、`FollowedAuthorsStore.kt:35`、`PresetLinkStore.kt:22`、`DriveAuth.kt:39`、`DriveBackup.kt:51`、`SyncHistory.kt:66`、`SyncManifest.kt:52`、`Models.kt:112`、`AuthorFailureHistory.kt:128`、`FailureAlertAck.kt:94`。即：新版多出来的 JSON 字段，旧版读的时候直接忽略，不会崩。
- 版本标记现状：`BuildConfig.VERSION_NAME` 被用作备份 ZIP 的 `appVersion`（`app/build.gradle.kts` 注释原样存在）。

**第 1 步——做迁移夹具（用真实旧版数据的形状）。**
定位锚点（上面第 0 步列出的字段与默认值）。
操作：在 `core/src/test/resources/migration/` 下建三个夹具文件（完整内容照搬，字段名与上面一致）：
- `authors-v1.14.0.json`：v1.14.0 的关注作者原始串，含 3 位作者——一位全字段齐全；一位缺 `checkIntervalMinutes`（老版本存的）；一位 `checkIntervalMinutes` 写成 `5`（越界值）。
- `history-v1.14.0.json`：v1.14.0 的提取历史原始串，含 2 条记录。
- `settings-v1.14.0.json`：v1.14.0 的设置键值表，含 `mode=pro`、`output_choice=downloads`、`auto_recheck_enabled=true`，再加一个新版没有的旧键 `legacy_key=1`（测旧键被忽略）。
夹具里的人名、token、链接全部用占位值（`USER_PROFILE-TEST-001`、`CONTENT-TEST-001` 这类），不许用真实作者与真实链接。

**第 2 步——写迁移测试（JVM 测试，不碰真机）。**
操作：新建测试文件 `core/src/test/java/com/lingguang/toolkit/core/migration/MigrationTest.kt`（新文件，内容照搬骨架，断言按下面逐条写）：
```kotlin
package com.lingguang.toolkit.core.migration
// 夹具：core/src/test/resources/migration/ 下的三个文件。
// 1. testAuthorsMissingIntervalDefaults60：读 authors-v1.14.0.json，缺 checkIntervalMinutes 的那位读出来是 60。
// 2. testAuthorsIntervalClamped：checkIntervalMinutes 写 5 的那位读出来是 15。
// 3. testAuthorsUnknownFieldIgnored：往作者 JSON 里加一个新版没有的字段 "future_field": 123，照常读出，不抛。
// 4. testCorruptAuthorsLoadsEmpty：把 authors JSON 截断一半，load 返回空列表，不抛。
// 5. testSettingsUnknownKeyIgnored：settings 里的 legacy_key 读设置时不影响已知键的值。
// 6. testHistoryRoundTrip：history 夹具 raw -> restoreRaw -> raw，往返字符串一致。
// 方法名按上面写，一个方法只断言一件事。
```
注意：`FollowedAuthorsStore`、`HistoryStore`、`PresetStore` 都在 app 模块、用 `Context`，纯 JVM 测不了——测试里不直接调它们，改为测 `core` 里同款解析逻辑的等价行为：用 `kotlinx.serialization.json.Json { ignoreUnknownKeys = true }` 解析夹具 JSON，断言字段缺失默认值与越界钳制（把 `?: 60` 与 `coerceIn(15, 1440)` 两行逻辑原样搬进测试的解析代码里，不许改语义）。

**第 3 步——真机升级演练（手动，按单子做）。**
操作（在真机上，没有真机就写 [待用户定]，不许编结果）：
1. 真机装旧版 debug APK（上一版的 `dist/lingguang-toolkit-<旧版>-debug.apk`）：关注 1 位作者、提 1 个应用、设 1 个预设、开 1 个开关（定时批量开）。
2. 不卸载，直接装新版 debug APK 覆盖（debug 签名相同才能覆盖；若提示签名不一致，先核对两个 APK 是不是都是 debug 版）。
3. 打开新版，逐项核对：关注作者还在（`FollowedAuthorsStore.load` 的条数与旧版一致）；提取历史还在；预设还在；设置里的开关状态与旧版一致；再跑一次自检（`SelfCheckActivity`），9 步全过。
4. 把核对结果逐条写进 README 的版本记录（见 F37 模板 B 的“Still NOT verified”改成已验项）。

**第 4 步——写进发版检查单。**
操作：从下一版起，F37 的第 2 步（全量构建 + 测试）之后加一步：跑 `MigrationTest`（随 `./build.sh` 一起跑，不用单独命令），并在 README 的版本记录里加一行（照搬）：
```markdown
- **迁移测试：** `MigrationTest` <n>/<n> 通过；真机升级演练：旧版 <旧版本号> 数据升新版，关注作者/历史/预设/设置逐项核对通过（或写“本次未做真机演练”）。
```

**产出物模板：**

**模板 A——迁移测试清单（每次发版前逐项打勾，照搬）：**
```markdown
## 迁移测试清单 v<旧版> → v<新版>（YYYY-MM-DD）

- [ ] JVM：MigrationTest <n>/<n> 通过（缺失间隔默认 60、越界钳 15、未知字段忽略、损坏 JSON 返回空、旧键忽略、历史往返一致）。
- [ ] 夹具：authors/history/settings 三个文件与旧版原始串一致（字段名逐个对过）。
- [ ] 真机：旧版装好并造好数据（1 位作者、1 个应用、1 个预设、1 个开关）。
- [ ] 真机：覆盖安装新版成功（未提示签名不一致）。
- [ ] 真机：关注作者条数一致；提取历史一致；预设一致；开关状态一致。
- [ ] 真机：自检 9 步全过。
- [ ] README 版本记录已写迁移结果。
```

**模板 B——夹具作者 JSON（照搬格式，字段名不许改）：**
```json
[
  {
    "token": "USER_PROFILE-TEST-001",
    "nickName": "测试作者甲",
    "userId": "1000000000000001",
    "avatar": null,
    "knownIds": "CONTENT-TEST-001,CONTENT-TEST-002",
    "lastCheckMillis": 1764518400000,
    "checkIntervalMinutes": 60
  },
  {
    "token": "USER_PROFILE-TEST-002",
    "nickName": "测试作者乙",
    "userId": "1000000000000002",
    "avatar": null,
    "knownIds": "",
    "lastCheckMillis": 0
  },
  {
    "token": "USER_PROFILE-TEST-003",
    "nickName": "测试作者丙",
    "userId": "1000000000000003",
    "avatar": null,
    "knownIds": "CONTENT-TEST-003",
    "lastCheckMillis": 1764518400000,
    "checkIntervalMinutes": 5
  }
]
```
（第二位缺 `checkIntervalMinutes`，第三位写 5——分别对应测试 1 与测试 2。）

**执行命令：**
1. `./build.sh :core:test`（预期：BUILD SUCCESSFUL，`MigrationTest` 的 6 个方法全过）。
2. 真机演练无命令，全是手动核对，按模板 A 逐项打勾。

**验收清单：**
- [ ] 三个夹具文件在 `core/src/test/resources/migration/` 里，字段名与第 0 步一致。
- [ ] `MigrationTest` 6 个方法全过。
- [ ] `grep -rn "ignoreUnknownKeys" app/src/main/java/com/lingguang/toolkit/FollowedAuthorsStore.kt` 有输出（兼容性现状没被改坏）。
- [ ] README 版本记录里有迁移结果那一行。

**[待用户定]：**
1. **真机演练的旧版来源**：真机上没有旧版可装时，是先装上一版 debug APK 现造数据，还是用 adb 往手机里写一份旧版原始串（`run-as` 方式只对 debug 版有效）。
2. **JobQueue 的升级语义**：现在是应用被杀队列就没了；要不要给队列也做落盘迁移（与 F5 的 JobQueueStore 是同一件事，先做 F5 还是先做 F39）。

---

## F40 Drive 同步首次配置向导

**目标：** 手把手带用户走完 Drive 同步的第一次配置：建 OAuth 客户端、填 ID、授权、选文件夹、首次同步验证。每一步写清在哪点、填什么、看到什么算过。

**做哪几步：**

**第 0 步——先确认现状（只读）。**
定位锚点（已核实）：
- 同步方式：OAuth2 + PKCE，浏览器里登录，令牌存在 EncryptedSharedPreferences；只申请 `drive.file` 权限（只能看到它自己创建的备份文件）；客户端 ID 与文件夹 ID 都不硬编码。
- 关键方法（`app/src/main/java/com/lingguang/toolkit/DriveSync.kt`，行号已核实）：`getClientId`（95 行）、`setClientId`（98 行）、`isConfigured`（102 行：`getClientId(...).isNotBlank()`）、`getFolderId`（104 行）、`setFolderId`（107 行）、`getFolderName`（111 行）、`isAutoSyncEnabled`（115 行）、`getLastSyncMillis`（122 行）、`getLastSyncResult`（125 行）、`getAccountEmail`（128 行）、`isSignedIn`（131 行）、`signOut`（136 行）、`beginAuth`（153 行）、`handleAuthRedirect`（166 行）、`ensureBackupFolder`（296 行）、`syncUp`（307 行）、`syncDown`（367 行）、`ConflictChoice { USE_REMOTE, USE_LOCAL, MERGE }`（405 行）。
- 界面现状（`DriveSyncActivity.kt`，已核实）：`clientIdEdit` 是客户端 ID 输入框的进行中文字（82 行）；`onCreate` 里 `clientIdEdit = DriveSync.getClientId(this)`（118 行）；保存后弹“已保存”（123 行）；没填就点同步弹“请先填写并保存 OAuth 客户端 ID”（130 行）；有“怎么获取客户端 ID”入口（184 行）；冲突弹窗 `showConflictDialog`（411 行）；`applyConflictChoice`（615 行）；`refreshStatus`（636 行）。
- 首次同步自动在 Drive 根目录新建「灵光打包备份」文件夹（`ensureBackupFolder`）；已有的文件夹可在云同步屏填文件夹 ID（从 Drive 网址里复制）。

**第 1 步——建 Google Cloud 项目（浏览器里做，约 1 分钟）。**
操作（照 `docs/drive-sync-setup.md` 原文，一字不改）：
1. 打开 [Google Cloud Console](https://console.cloud.google.com/)，新建一个项目（名字随意，例如「灵光打包」）。
2. 左侧「API 和服务」→「库」，搜 **Google Drive API**，点「启用」。
验收：项目列表里出现新建的项目；库页面显示 Google Drive API 已启用。

**第 2 步——OAuth 同意屏幕（浏览器里做，约 1 分钟）。**
操作（照原文）：
1. 「API 和服务」→「OAuth 同意屏幕」：用户类型选 **外部**；应用名称填「灵光打包」。
2. 在「测试用户」里加上你自己的 Google 账号（未验证的应用只能给测试用户登录，够用了）。
验收：同意屏幕显示应用名称「灵光打包」；测试用户列表里有你的账号。

**第 3 步——建 OAuth 客户端 ID（浏览器里做，约 2 分钟）。**
操作（照原文）：
1. 「API 和服务」→「凭据」→「创建凭据」→「OAuth 客户端 ID」：应用类型选 **Android**；软件包名称填 `com.lingguang.toolkit`。
2. SHA-1 证书指纹填本应用签名证书的 SHA-1：
   - 调试版：`keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android`
   - 正式版：用你自己的发布 keystore 查（`keytool -list -v -keystore <你的 keystore>`）。
   - 注意：调试版和正式版的 SHA-1 不一样——要给哪个版本用，就填哪个版本的指纹；两个都想用就建两个客户端 ID。
验收：凭据列表里出现 Android 客户端 ID，点开能看到一串 `xxx.apps.googleusercontent.com`。

**第 4 步——把客户端 ID 填进应用（手机上做，约 30 秒）。**
操作：打开灵光打包 → 切到**专业模式** → **云同步（Google Drive）** → **客户端 ID** 输入框，粘贴第 3 步得到的 `xxx.apps.googleusercontent.com` → 点**保存**。
验收：弹“已保存”；`DriveSync.isConfigured(context)` 返回 true（没配好时同步按钮会明说原因，不会静默失败）。

**第 5 步——连接 Google 账号（手机上做，约 1 分钟）。**
操作：点「连接 Google 账号」，浏览器里登录并点「允许」。登录页会提示「Google 尚未验证此应用」→ 点「高级」→「前往」，这是你自己的应用，正常。
验收：云同步屏显示已登录的账号邮箱（`DriveSync.getAccountEmail`）；`DriveSync.isSignedIn(context)` 返回 true。

**第 6 步——选文件夹（手机上做，约 30 秒）。**
操作：不填就用默认：首次同步自动在 Drive 根目录新建「灵光打包备份」文件夹。想用已有文件夹时，在云同步屏填它的文件夹 ID（从 Drive 网址里复制，`DriveSync.setFolderId`）。
验收：`DriveSync.getFolderName(context)` 显示文件夹名；Drive 网页里能看到该文件夹。

**第 7 步——首次同步验证（手机上做，约 1 分钟）。**
操作：点「立即同步到 Drive」（双向增量同步：本机变过的文件上传，Drive 上变过的文件下载，只动变过的文件）。
验收（三项全过才算配好）：
1. `DriveSync.getLastSyncMillis(context)` 不为 0；`DriveSync.getLastSyncResult(context)` 显示成功。
2. Drive 网页里打开「灵光打包备份」文件夹，能看到 `sync-manifest.json`（每个文件的相对路径 + SHA-256 + 大小 + 修改时间）与 bundle/、profiles/ 下的文件。
3. 手机上改一个设置（如切一次模式），再点一次同步，`sync-manifest.json` 里的对应文件 SHA 变了、其余文件没动（增量同步的证明）。

**第 8 步——冲突与退出（教用户一次，以后不用教）。**
操作（照 `docs/drive-sync-setup.md` 原文）：
- 同步冲突（本地和 Drive 两边都变了）：同步停下来让用户选——**用 Drive 的**（下载覆盖本机）、**用本地的**（上传覆盖 Drive）、**合并：保留两边的新文件**（每个变过的文件取修改时间较新的那一份，两边独有的文件都保留）。
- 退出登录：云同步屏点「退出登录」，令牌立即清除；Drive 里的备份文件不受影响，需要的话自己去 Drive 里删。
- 删除不同步：某一边删掉的文件，同步不会去另一边删，只会在同步结果里提一句；删文件请两边手动删。

**产出物模板：**

**模板 A——首次配置向导卡片（给用户看的文字版，照搬，逐项填空）：**
```markdown
## Drive 同步首次配置（约 5 分钟，一次性）

第 1 步（浏览器）：Google Cloud Console 新建项目「灵光打包」，启用 Google Drive API。
第 2 步（浏览器）：OAuth 同意屏幕，用户类型选外部，应用名称填「灵光打包」，测试用户加上你自己的 Google 账号。
第 3 步（浏览器）：凭据 → 创建凭据 → OAuth 客户端 ID，应用类型选 Android，软件包名称填 com.lingguang.toolkit，SHA-1 填本应用签名证书的指纹。
  调试版查指纹：keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android
  正式版查指纹：keytool -list -v -keystore <你的 keystore>
  得到的客户端 ID 形如：xxx.apps.googleusercontent.com
第 4 步（手机）：灵光打包 → 专业模式 → 云同步 → 客户端 ID → 粘贴 → 保存（弹“已保存”）。
第 5 步（手机）：点「连接 Google 账号」，浏览器登录并点「允许」；看到「Google 尚未验证此应用」点「高级」→「前往」。
第 6 步（手机）：不填文件夹就用默认的「灵光打包备份」；想用已有的就填文件夹 ID。
第 7 步（手机）：点「立即同步到 Drive」，Drive 网页里看到 sync-manifest.json 就算配好了。

配好后：每次打包/提取任务完成可自动同步一次（打开「每完成一个任务后自动同步」）。
退出登录：云同步屏点「退出登录」，令牌立即清除。
```

**模板 B——配置失败排查表（照搬，按顺序查）：**
```markdown
## Drive 同步配不通时，按顺序查

1. 点同步弹“请先填写并保存 OAuth 客户端 ID” → 第 4 步没做：客户端 ID 没填或没点保存。
2. 登录页报 redirect_uri_mismatch → 第 3 步的软件包名称或 SHA-1 填错了（调试版与正式版指纹不一样）。
3. 登录页报 access_blocked → 第 2 步的测试用户里没有当前登录的 Google 账号。
4. 同步后 Drive 里看不到文件 → 第 6 步的文件夹 ID 填错了，或在看另一个账号的 Drive。
5. 同步卡住不动 → 看云同步屏的同步记录（最近一次同步结果），按里面的错误提示处理；先确认手机有网。
6. 以上都对但还是不行 → 云同步屏点「退出登录」重登一次，再走第 5–7 步。
```

**执行命令：** 本条无构建命令；第 3 步的两个 `keytool` 命令照搬上面第 3 步的写法；其余全是浏览器与手机上的手动操作。

**验收清单：**
- [ ] `DriveSync.isConfigured(context)` 为 true。
- [ ] `DriveSync.isSignedIn(context)` 为 true，账号邮箱显示正确。
- [ ] Drive 网页里「灵光打包备份」文件夹中有 `sync-manifest.json`。
- [ ] 改一次设置再同步，只有变过的文件 SHA 变了（增量同步的证明）。
- [ ] 退出登录后令牌清除，再进云同步屏显示未登录。

**[待用户定]：**
1. **SHA-1 指纹的取法**：正式版的 SHA-1 要等 F38 密钥轮换落地后才能查（新库的指纹）；轮换前配正式版客户端 ID 时填哪个指纹。
2. **向导放哪**：这份向导是只放 `docs/drive-sync-setup.md`（已有文件，更新它），还是同时在应用内“怎么获取客户端 ID”入口（`DriveSyncActivity.kt` 第 184 行）也放一份。

---

## F41 用户指南与 FAQ 扩充

**目标：** 在现有 7 条问答之后再加 20 条，覆盖用户真正会问的问题。每条给问题、答案、操作路径；答案只写 v1.14.0 已有的行为，没做的功能不写进去。

已定（2026-12-01）：用户指南已单独写好——`docs/user-guide.md`（网盘 `lingguang-toolkit-user-guide-v1.16.0.md`，Drive id `1tA3l-3Wu17w_dkuWRgm3RU8OEwitTiIf`），覆盖安装、授权、提取、作者主页、批量、打包、产物位置、同步、两个版本线与常见问题；FAQ 扩充时可直接取用其中的问答。注意一条已过时：第 3 条“签名不一致”的答案说 debug 与 release 签名不同——v1.16.0 起 Release 版改用调试密钥签名，两者签名相同、可直接覆盖安装；扩充时按 v1.16.0 的现状写，不要照抄旧答案。

**做哪几步：**

**第 0 步——先确认现状（只读）。**
定位锚点（已核实）：
- 现有 7 条在 `app/src/main/java/com/lingguang/toolkit/FaqActivity.kt` 的 `qa` 列表里（原样存在，见下）；`FaqActivity` 用 `qa.map { (q, a) -> FaqItem(q, a)}` 传给 `FaqScreen`；`FaqScreen`（`ui/GuideScreens.kt` 第 130 行）默认展开第 1 条（`opened = 0`），末尾固定一行“还没解决？先看任务里的具体错误提示”。
- `DefaultFaq`（`GuideScreens.kt` 第 120 行）是 Claude 的 6 条，缺第 7 条。v1.14.0 的规则：`FaqActivity` 的 7 条原文优先，`DefaultFaq` 不动。
- 现有 7 条（不许改、不许重复）：
1. 哪些链接能用？
2. 安装时提示“未知来源”被阻止？
3. 更新安装提示“签名不一致”，装不上？
4. 提取失败：链接过期 / 网络错误？
5. 打包失败？
6. 打包出的应用要什么系统版本？
7. 提取的东西存在哪？

**第 1 步——把 20 条新问答追加到 `qa` 列表末尾。**
定位锚点：`FaqActivity.kt` 里 `qa` 列表的最后一项（第 7 条“提取的东西存在哪？”的闭合处）。
操作：在第 7 条之后、列表闭合括号之前，按下面“产出物模板 A”的 20 条原样追加（问题与答案一字不改，只改标点错误）。顺序就是模板里的顺序（从常用到不常用）。
注意：答案里提到的每个操作路径必须是真实存在的页面：主界面、专业模式、素材库、已安装、云同步屏、自动检查页、设置、任务日志、教程页、自检页、兼容性检查页——这些页面在 v1.14.0 里都有；凡是模板里写了 [待用户定] 的地方，追加时原样保留标记，不许自己填。

**第 2 步——核对。**
命令：
```
grep -c '" to' app/src/main/java/com/lingguang/toolkit/FaqActivity.kt
./build.sh:app:testDebugUnitTest
```
预期输出：第一条命令输出 `27`（7 条旧的 + 20 条新的）；第二条 `BUILD SUCCESSFUL`（`LayoutConsistencyTest` 仍通过——FAQ 条数变化不影响它；若测试断言了 FAQ 条数，按测试报错改，不许改答案内容）。

**产出物模板：**

**模板 A——20 条新问答（照搬追加，问题与答案一字不改）：**

**1. 简便模式和专业模式有什么区别，怎么切换？**
答案：简便模式是默认模式：粘贴链接，点一个大按钮就提取并打包，target 默认 28、竖屏、输出到下载目录，什么都不用选。专业模式多出批量队列、预设、target 选择（28/34/35/36）、横竖屏、自定义图标、下载并发数、输出文件夹、作者主页、素材库、任务日志、批量报告、重复检测、本机自检。切换在主界面顶栏点一下就行，切换不丢任务和历史。
操作路径：主界面顶栏 → 简便 / 专业。

**2. 全部文件访问权限是干什么的，不给行不行？**
答案：这个权限是让应用把成品写到“下载/灵光打包”文件夹，并让素材库看到里面的文件。不给也能用：应用会退回私有目录，成品仍在应用内、素材库里照样看得到；想改输出到下载目录时，应用会再请你给一次，点去授权就行。
操作路径：首次打开时的授权提示；专业模式 → 设置 → 输出文件夹。

**3. 提取时一张图失败了，整个任务会失败吗？**
答案：不会。单张图或单个文件失败只记在任务日志里，任务继续做别的；批量任务里失败的单项可以单独重试。整包提完后如果 bundle 不完整，打包那一步会报错，这时重新提取一次通常能解决。
操作路径：任务卡片 → 任务日志（看具体是哪个文件失败）→ 失败项点重试。

**4. 素材库里“应用包”和“输出文件”有什么区别？**
答案：“应用包”是提取出来的源码目录（index.html + 素材），可以重新打包、分享成 ZIP；“输出文件”是已经打出来的成品（APK 或 ZIP），可以直接安装或分享。两个页签都在素材库里。
操作路径：素材库 → 应用包 / 输出文件。

**5. 打包时 target 28/34/35/36 怎么选？**
答案：默认 28，兼容性最好，老手机新手机都能装。34/35/36 是给新系统准备的，只有你的手机系统版本够新、且应用要求新特性时才用；选错了装不上时，改回 28 重新打包就行。
操作路径：专业模式 → 打包时选 target。

**6. 横屏应用怎么打包？**
答案：专业模式里打包前选横屏或竖屏，应用会用对应的壳模板打包；默认竖屏。已经打好的包改不了方向，要改方向就重新打包一次。
操作路径：专业模式 → 打包设置 → 横屏 / 竖屏。

**7. 关注作者后，新应用怎么知道？**
答案：关注后每次打开这位作者的主页，新出的应用会标 NEW；自动检查开着时，系统会定期去看一眼，有新应用就提醒（安卓 13 以上要先允许通知，不然只在应用内标 NEW，不推送）。
操作路径：作者主页 → 关注作者；自动检查页看检查状态。

**8. 定时批量是干什么的，怎么设置？**
答案：每天到你定的时间，自动跑一次批量任务（比如每天凌晨 2 点把关注作者的新应用都提了）。可以设只在 Wi-Fi 下跑。时间、开关都在自动检查页。
操作路径：自动检查页 → 每天自动检查关注的作者 → 检查时间。

**9. 云同步第一次怎么配？**
答案：要先在 Google Cloud Console 建一个 OAuth 客户端 ID，填进应用，再登录 Google 账号。完整步骤见 F40 的首次配置向导（5 分钟，一次性）。
操作路径：专业模式 → 云同步（Google Drive）→ 客户端 ID。

**10. 同步冲突了怎么办？**
答案：本地和 Drive 两边都变过时，同步会停下来让你选：用 Drive 的（下载覆盖本机）、用本地的（上传覆盖 Drive）、合并（每个变过的文件取修改时间较新的那一份，两边独有的文件都保留）。自动同步遇到冲突不会自己选边，只会提示你去云同步屏选。
操作路径：云同步屏 → 冲突提示 → 选一边。

**11. 换手机怎么搬数据？**
答案：两种办法。办法一：旧手机上导出本地备份 ZIP（素材库 → 备份，或云同步屏 → 导出本地备份 ZIP），新手机上导入。办法二：旧手机开 Drive 同步传上去，新手机登录同一账号点「从 Drive 恢复」（恢复前先在新手机上做一次本地备份）。
操作路径：素材库 → 备份；云同步屏 → 从 Drive 恢复。

**12. 手机存储不够了怎么办？**
答案：先看素材库里输出文件占了多少：不用的 APK 和 ZIP 可以在素材库里直接删；提取出来的应用包目录也可以删（删了就只能重新提取）。删完再看手机设置里的剩余空间，装新应用前先确认够不够。
操作路径：素材库 → 输出文件 → 删除；手机设置 → 存储。

**13. 打包好的应用能更新吗？**
答案：能。作者出了新版后，重新提取再打包一次就行，装的时候如果提示签名不一致，先卸载旧版再装新版（调试版和正式版签名不同，不能直接覆盖）。已安装页会提示哪些应用有更新。
操作路径：已安装页 → 有更新提示的应用 → 重新打包 → 安装。

**14. 通知收不到怎么办？**
答案：安卓 13 以上要先允许通知：去手机设置 → 应用 → 灵光打包 → 通知，打开允许。没允许时作者新应用、定时批量完成这些事只在应用内显示，不推送。
操作路径：手机设置 → 应用 → 灵光打包 → 通知。

**15. 自检是干什么的？**
答案：自检是让手机自己证明打包链路是好的：它在手机上离线跑 9 步——用真模板、真签名把内置的样例包打成 APK，再验签名、对齐、完整性，全过就说明打包在本机上可用。打包出问题时先跑一次自检，看哪一步红了。
操作路径：自检页 → 运行自检。

**16. 提取显示内容无效是什么意思？**
答案：意思是这个链接对应的内容在灵光里已经打不开了——被作者删了或下架了。先去灵光里点开原链接确认：打不开就是提不出来；能打开就重试一次。
操作路径：回灵光打开原链接确认。

**17. 粘贴的文字识别不出来怎么办？**
答案：整段分享文字（含中文、表情、?sharemedium= 参数）、裸分享链接、裸 CONTENT-… 编号、作者主页链接或 USER_PROFILE-… 编号都可以直接粘贴，应用会自动清理。还认不出来时，检查两点：链接里有没有 `lingguang.com/share/`；链接在灵光里能不能打开。
操作路径：主界面粘贴框 → 粘贴整段分享文字。

**18. 预设是干什么的？**
答案：预设就是一套打包选项（target、横竖屏、图标这些）存成一个名字，打包时一键套用，不用每次重选。专业模式里可以新建、改名、删除预设。
操作路径：专业模式 → 预设。

**19. WebView 太旧会怎样？怎么更新？**
答案：打包出的应用是用系统 WebView 跑的，WebView 太旧会打不开或白屏。去应用商店搜「Android System WebView」更新到最新就行；兼容性检查页会显示当前 WebView 的版本。
操作路径：兼容性检查页看 WebView 版本；应用商店搜 Android System WebView 更新。

**20. 视频教程在哪看？**
答案：应用里「教程」页有图文步骤，按着做就行。视频版正在制作，做好后发布位置见 [待用户定]。
操作路径：教程页。

**执行命令：**
1. `./build.sh:app:testDebugUnitTest`（预期：BUILD SUCCESSFUL）。
2. `grep -c '" to' app/src/main/java/com/lingguang/toolkit/FaqActivity.kt`（预期：输出 `27`）。

**验收清单：**
- [] `FaqActivity` 的 `qa` 列表共 27 条，旧 7 条一字未动（`git diff` 只显示新增行）。
- [] `DefaultFaq`（`GuideScreens.kt` 第 120 行）一字未动。
- [] 20 条新问答里没有提到没做的功能（逐条核对：答案里每个操作路径在 v1.14.0 里真实存在）。
- [] 应用内打开常见问题页，27 条都能点开、收起，末尾仍有“还没解决？先看任务里的具体错误提示”。

**[待用户定]：**
1. **视频教程发布位置**：第 20 条答案里的发布位置填什么（应用内链接、网盘、还是别的）。
2. **问答排序**：20 条是按模板顺序追加，还是把最常用的几条（模式区别、权限、存储）挪到前面。

---

## F42 视频教程制作

**目标：** 把 `docs/video-guides.md` 里的 3 个脚本（各 60–90 秒）切成视频生成账号能直接做的分镜头：每支 ≤10 秒，每批 ≤6 支，每支给一条照搬就能发的生成提示词。

**做哪几步：**

**第 0 步——先确认现状与硬约束（只读）。**
定位锚点（已核实，`docs/video-guides.md` 原文）：
- 3 个脚本：① 提取成 ZIP（60–90 秒，7 个镜头）、② 打包成 APK（60–90 秒，8 个镜头）、③ 主页批量提取（60–90 秒，9 个镜头）。
- 统一要求：竖屏 9:16，1080×1920，画面为手机录屏 + 字幕条；旁白按每条给出的台词录，不要即兴改词；演示用的应用名统一用「美妆店模拟器」，链接统一用占位画面（录屏时把真实链接打码，只留 `lingguang.com/share/…` 的形状）。
- 制作要求（原文）：全程竖屏录屏，手指操作放慢半拍，关键按钮停留 1 秒再点；每句旁白配同义字幕条（不要只放旁白文字，要放屏幕文字栏里的短句）；真实链接、真实作者名一律打码或用占位名；不要把测试账号的个人信息录进去；背景音乐轻、不要盖过旁白；三个视频片头片尾样式统一。
- 本账号无法生成视频（403，lasting restriction），只写脚本——生成提示词是给视频生成账号用的。
- 硬约束（用户定的，写死）：**每支 ≤10 秒；每批 ≤6 支。**

**第 1 步——按 10 秒切分镜头（切分规则写死，不许即兴）。**
切分规则（照搬执行）：
1. 原镜头 ≤10 秒：原样成一支，旁白一字不动。
2. 原镜头 >10 秒：在句号或逗号处切成两支，每支 ≤10 秒；旁白按标点切成两半，一字不动（只断句，不改词）；画面按切分点前后分开写。
3. 切完的支数：视频 ① 9 支、视频 ② 10 支、视频 ③ 12 支，共 31 支。
4. 分批规则：按视频顺序排队，每 6 支一批，共 6 批（第 6 批只剩 1 支，照样单独发一批，不许并进上一批）。
切分结果表（照搬，支 ID 不许改）：
| 批 | 支 ID | 原镜头 | 时长 | 旁白（切分后） |
|---|---|---|---|---|
| 1 | ①-1 | ①-1 | 5s | 「在灵光里找到想留下的应用，点分享，复制链接。」 |
| 1 | ①-2 | ①-2 | 7s | 「打开灵光打包，粘贴就行——整段分享文字也能认，不用手动挑链接。」 |
| 1 | ①-3 | ①-3 | 8s | 「点提取，应用自己去下载全部素材，封面、脚本、图片一个不少。」 |
| 1 | ①-4 | ①-4 | 10s | 「提取完了，29 个文件都在手机里，离线也能看。」 |
| 1 | ①-5a | ①-5 前半 | 8s | 「点分享 ZIP，就能把整份源码发给朋友，」 |
| 1 | ①-5b | ①-5 后半 | 7s | 「或者自己存一份备用。」 |
| 2 | ①-6a | ①-6 前半 | 8s | 「解开就是一份能直接跑的网页应用，」 |
| 2 | ①-6b | ①-6 后半 | 7s | 「以后想重新打包随时可以。」 |
| 2 | ①-7 | ①-7 | 5s | 「灵光打包，粘贴一下，应用就是你的了。」 |
| 2 | ②-1 | ②-1 | 5s | 「应用已经提取好了，现在把它变成一个能安装的 APK。」 |
| 2 | ②-2 | ②-2 | 10s | 「最简单的一步：点提取并打包，提取和打包一次做完，不用分两次点。」 |
| 2 | ②-3 | ②-3 | 10s | 「打包全在本机完成，还会自动校验签名和对齐，没通过会直接告诉你。」 |
| 3 | ②-4 | ②-4 | 10s | 「第一次安装会问一次：去设置里允许灵光打包安装未知应用，只开一次。」 |
| 3 | ②-5a | ②-5 前半 | 8s | 「装好点打开，游戏直接跑起来，」 |
| 3 | ②-5b | ②-5 后半 | 7s | 「不用再开灵光。」 |
| 3 | ②-6a | ②-6 前半 | 8s | 「离线也能玩，」 |
| 3 | ②-6b | ②-6 后半 | 7s | 「封面图标就是你自己的应用。」 |
| 3 | ②-7 | ②-7 | 10s | 「想一次做几十个，或者换 target、换横屏，去专业模式，简便模式永远只有这一个按钮。」 |
| 4 | ②-8 | ②-8 | 5s | 「灵光打包，粘贴一下，装上就能玩。」 |
| 4 | ③-1 | ③-1 | 6s | 「喜欢一个作者？不用一个一个找，复制他的主页链接。」 |
| 4 | ③-2 | ③-2 | 8s | 「粘贴主页链接，整个作者的作品列表就出来了，带封面。」 |
| 4 | ③-3 | ③-3 | 8s | 「点关注，以后他出了新应用会标出来。再点全部提取。」 |
| 4 | ③-4a | ③-4 前半 | 8s | 「批量任务在后台接着跑，锁屏也不停。」 |
| 4 | ③-4b | ③-4 后半 | 8s | 「哪个失败了单独重试就行。」 |
| 5 | ③-5a | ③-5 前半 | 6s | 「跑完有汇总报告：成功几个、失败几个、」 |
| 5 | ③-5b | ③-5 后半 | 6s | 「失败原因写得清清楚楚。」 |
| 5 | ③-6a | ③-6 前半 | 6s | 「再点全部打包，一次出十个 APK，」 |
| 5 | ③-6b | ③-6 后半 | 6s | 「装哪个随你。」 |
| 5 | ③-7 | ③-7 | 10s | 「还能把整个主页导出成一个包：应用清单、封面、全部源码都在里面。」 |
| 5 | ③-8 | ③-8 | 8s | 「下次再打开这个作者，新出的应用会标出来，不会漏。」 |
| 6 | ③-9 | ③-9 | 5s | 「灵光打包，一个作者，全部带走。」 |

**第 2 步——给每支写生成提示词（格式写死，31 支逐条写）。**
提示词格式（每支照搬这个结构填空，不许换顺序、不许省字段）：
```

画面：竖屏 9:16 手机录屏，1080×1920。<画面描述>
屏幕文字：<屏幕文字栏短句，一字不动>
旁白：<旁白，一字不动>
要求：手指操作放慢半拍，关键按钮停留 1 秒再点；字幕条用屏幕文字栏的短句；真实链接与真实作者名打码，只留 lingguang.com/share/… 的形状；不要出现测试账号的个人信息；背景音乐轻，不要盖过旁白。
```
31 支的“画面 / 屏幕文字 / 旁白”逐条如下（画面与屏幕文字照 `docs/video-guides.md` 原表，旁白按第 1 步切分表）：
- ①-1（5s）：画面：灵光 App 里点开「美妆店模拟器」，点分享，复制链接。屏幕文字：「第一步：复制分享链接」。旁白：「在灵光里找到想留下的应用，点分享，复制链接。」
- ①-2（7s）：画面：切换到灵光打包，主界面，点粘贴。屏幕文字：「粘贴到这里」。旁白：「打开灵光打包，粘贴就行——整段分享文字也能认，不用手动挑链接。」
- ①-3（8s）：画面：点「提取成 ZIP」，进度条走，日志滚动。屏幕文字：「正在下载素材…」。旁白：「点提取，应用自己去下载全部素材，封面、脚本、图片一个不少。」
- ①-4（10s）：画面：结果卡片出现：应用名、29 个文件、大小。屏幕文字：「29 个文件 · 已提取」。旁白：「提取完了，29 个文件都在手机里，离线也能看。」
- ①-5a（8s）：画面：点「分享 ZIP 源码」，弹出分享面板。屏幕文字：「ZIP 源码可以分享保存」。旁白：「点分享 ZIP，就能把整份源码发给朋友，」
- ①-5b（7s）：画面：分享面板停留，手指不点。屏幕文字：「ZIP 源码可以分享保存」。旁白：「或者自己存一份备用。」
- ①-6a（8s）：画面：文件管理器里打开 ZIP，看到 index.html、base.js。屏幕文字：「源码结构：index.html + 素材」。旁白：「解开就是一份能直接跑的网页应用，」
- ①-6b（7s）：画面：文件管理器里 ZIP 内容停留。屏幕文字：「源码结构：index.html + 素材」。旁白：「以后想重新打包随时可以。」
- ①-7（5s）：画面：尾屏：灵光打包图标 + 「简便模式：粘贴 → 提取」。屏幕文字：「灵光打包 · 提取成 ZIP」。旁白：「灵光打包，粘贴一下，应用就是你的了。」
- ②-1（5s）：画面：灵光打包主界面，已提取的「美妆店模拟器」结果卡片。屏幕文字：「已经提取好了」。旁白：「应用已经提取好了，现在把它变成一个能安装的 APK。」
- ②-2（10s）：画面：点大按钮「提取并打包」，进度走完。屏幕文字：「一键：提取并打包」。旁白：「最简单的一步：点提取并打包，提取和打包一次做完，不用分两次点。」
- ②-3（10s）：画面：打包过程特写：日志行「打包完成」「校验：签名通过 对齐通过」。屏幕文字：「本机打包 · 签名 · 对齐校验」。旁白：「打包全在本机完成，还会自动校验签名和对齐，没通过会直接告诉你。」
- ②-4（10s）：画面：点「安装 APK」，弹出安装未知应用提示。屏幕文字：「第一次要允许安装未知应用」。旁白：「第一次安装会问一次：去设置里允许灵光打包安装未知应用，只开一次。」
- ②-5a（8s）：画面：系统安装界面，点安装。屏幕文字：「安装完成 · 打开」。旁白：「装好点打开，游戏直接跑起来，」
- ②-5b（7s）：画面：装完点打开，游戏启动。屏幕文字：「安装完成 · 打开」。旁白：「不用再开灵光。」
- ②-6a（8s）：画面：游戏画面：美妆店模拟器正常游玩。屏幕文字：「离线能玩」。旁白：「离线也能玩，」
- ②-6b（7s）：画面：游戏画面停留，封面图标特写。屏幕文字：「离线能玩」。旁白：「封面图标就是你自己的应用。」
- ②-7（10s）：画面：回到灵光打包，点「专业模式」切一下再切回。屏幕文字：「专业模式：批量、预设、高 Target」。旁白：「想一次做几十个，或者换 target、换横屏，去专业模式，简便模式永远只有这一个按钮。」
- ②-8（5s）：画面：尾屏：灵光打包图标。屏幕文字：「灵光打包 · 打包成 APK」。旁白：「灵光打包，粘贴一下，装上就能玩。」
- ③-1（6s）：画面：灵光作者主页，点分享复制主页链接。屏幕文字：「复制作者主页链接」。旁白：「喜欢一个作者？不用一个一个找，复制他的主页链接。」
- ③-2（8s）：画面：灵光打包里粘贴主页链接，进入作者主页。屏幕文字：「作者主页 · 10 个应用」。旁白：「粘贴主页链接，整个作者的作品列表就出来了，带封面。」
- ③-3（8s）：画面：点「关注作者」，再点「全部提取」。屏幕文字：「关注作者 · 全部提取」。旁白：「点关注，以后他出了新应用会标出来。再点全部提取。」
- ③-4a（8s）：画面：批量队列滚动：逐个完成。屏幕文字：「后台批量跑 · 锁屏也不停」。旁白：「批量任务在后台接着跑，锁屏也不停。」
- ③-4b（8s）：画面：批量队列里一个失败项，点重试。屏幕文字：「后台批量跑 · 锁屏也不停」。旁白：「哪个失败了单独重试就行。」
- ③-5a（6s）：画面：全部完成，批量报告：成功 10 / 失败 0。屏幕文字：「批量报告：成功 10 / 失败 0」。旁白：「跑完有汇总报告：成功几个、失败几个、」
- ③-5b（6s）：画面：批量报告停留。屏幕文字：「批量报告：成功 10 / 失败 0」。旁白：「失败原因写得清清楚楚。」
- ③-6a（6s）：画面：点「全部打包」，队列里逐个出 APK。屏幕文字：「全部打包 · 一次出 10 个 APK」。旁白：「再点全部打包，一次出十个 APK，」
- ③-6b（6s）：画面：队列里 APK 逐个完成。屏幕文字：「全部打包 · 一次出 10 个 APK」。旁白：「装哪个随你。」
- ③-7（10s）：画面：点「导出主页包」，分享出一个 ZIP。屏幕文字：「主页包：清单 + 封面 + 全部源码」。旁白：「还能把整个主页导出成一个包：应用清单、封面、全部源码都在里面。」
- ③-8（8s）：画面：回访同一作者，列表里新应用带「🆕」标记。屏幕文字：「回访作者 · 新应用有标记」。旁白：「下次再打开这个作者，新出的应用会标出来，不会漏。」
- ③-9（5s）：画面：尾屏：灵光打包图标。屏幕文字：「灵光打包 · 主页批量提取」。旁白：「灵光打包，一个作者，全部带走。」

**第 3 步——按批发给视频生成账号（一次一批，不许超 6 支）。**
操作：每批发一条消息，一条消息里只放该批的 6 支（第 6 批 1 支），每支用第 2 步的格式原样贴；消息开头加一行约束（照搬）：
```
本批 6 支，竖屏 9:16，1080×1920，手机录屏风格；每支 ≤10 秒；旁白与屏幕文字一字不改；真实链接与作者名打码。
```
发完一批等回执（6 支全到齐）再发下一批；有一支不合格只重发那一支，不重发整批。

**产出物模板：**

**模板 A——单批请求消息（照搬格式，逐支填第 2 步的内容）：**
```
本批 6 支，竖屏 9:16，1080×1920，手机录屏风格；每支 ≤10 秒；旁白与屏幕文字一字不改；真实链接与作者名打码。


画面：竖屏 9:16 手机录屏，1080×1920。灵光 App 里点开「美妆店模拟器」，点分享，复制链接。
屏幕文字：「第一步：复制分享链接」
旁白：「在灵光里找到想留下的应用，点分享，复制链接。」
要求：手指操作放慢半拍，关键按钮停留 1 秒再点；字幕条用屏幕文字栏的短句；真实链接与真实作者名打码，只留 lingguang.com/share/… 的形状；不要出现测试账号的个人信息；背景音乐轻，不要盖过旁白。

（以下照同样格式贴本批其余 5 支。）
```

**模板 B——收片核对表（每批到齐后逐项打勾，照搬）：**
```markdown
## 收片核对表 第 <n> 批（<支 ID 列表>）

- [] 支数：收到 <n> 支，不多不少。
- [] 每支 ≤10 秒（逐支看时长）。
- [] 每支竖屏 9:16，1080×1920。
- [] 旁白与脚本一字不差（逐支听一遍）。
- [] 屏幕文字与脚本一致。
- [] 真实链接与作者名已打码，无测试账号个人信息。
- [] 三个视频片头片尾样式统一（只在第 6 批核对）。
- [] 不合格的支：<支 ID>，原因：<一句话>，已重发。
```

**执行命令：** 本条无构建命令；核对用手机相册或文件管理器逐支看时长与画面。文件命名写死：`视频①-01.mp4` … `视频③-12.mp4`（支 ID 里的数字就是文件名序号，如 ①-5a → `视频①-05a.mp4`）。

**验收清单：**
- [] 切分表 31 支，每支 ≤10 秒（逐支核对第 1 步的表）。
- [] 6 批每批 ≤6 支（第 1–5 批各 6 支，第 6 批 1 支）。
- [] 31 支的旁白拼起来与 `docs/video-guides.md` 的 3 个脚本旁白一字不差（逐字对过）。
- [] 31 支的屏幕文字与原表一致。
- [] 6 批全部收齐且核对表打满勾。

**[待用户定]：**
1. **成片去哪**：31 支收齐后是拼成 3 个完整视频（每支按顺序接起来）还是就按 31 支散着用；拼的话用什么工具拼。
2. **视频发布位置**：成片放在哪（应用内教程页链接、网盘、还是别的）——与 F41 第 20 条是同一件事，定一次就行。

---

---

## 版本排期与决策清单

**这一节是干什么的：** 前面 42 条只是一堆条子，没有先后、没有哪版做哪几条，拍板的事也散在各条里。这一节把 42 条排进版本，把依赖写清，把全部要用户拍板的事汇总到一处。排期是我定的（执行者照搬，不改顺序）；排期本身若要改，等用户发话。

### 排期表

| 版本 | 做哪几条 | 为什么这个顺序 |
|---|---|---|
| v1.16.0（已发，2026-12-01） | 删页签：Library/Installed 两个组件删除 | 用户改令：1.14.1 依然解决不了两个页签退出，裁剪该功能；此版与功能线分叉——**不**是功能线的基线，功能线从下面 v1.17.0 起，基线是不删页签的 v1.14.0 + PresetStore 空库守卫 |
| v1.17.0 | F1–F6 + F31 + F33 | 先把已知的毛病修完：作者自动检查、真出 ZIP、壳可复现、素材库批量、重试断点、自检卡；回归测试（F31）与错误提示统一（F33）同批，防改坏 |
| v1.18.0 | F7–F12 | 历史、推送、预设、更新检测、校验修复、粘贴解析——都是 v1.14.0 缺的功能，不动已有逻辑 |
| v1.19.0 | F13–F18 | 作者分组、定时开始、素材库搜索、导出已安装 APK、Drive 冲突、反馈导出；F13 前置 F1（v1.17.0 已做） |
| v1.20.0 | F19–F24 | 速度统计、封面缓存、预设发现、壳多版本、提取前预览、新版本提醒 |
| v1.21.0 | F25–F30 + F36 + F39 | 备注标签、快捷操作、存储管理、通知开关、源站切换、备份恢复；迁移（F36）与迁移测试（F39）同批 |
| v1.22.0 | F32 + F34 + F35 | 离线夹具、大包性能、启动打点——都是质量项，放最后 |
| 不占版本号（随版工具） | F37 发布清单、F38 密钥轮换、F40 Drive 配置向导、F41 用户指南、F42 视频教程 | F37 每版都用；F38 等用户定密码与时机；F40 等用户建 OAuth 客户端；F41 随功能更新；F42 等用户视频账号分批 |

**分叉说明（2026-12-01 用户定）：** 删页签的 v1.16.0 是一条单独的线，功能线不删页签——F4（素材库批量）、F15（素材库搜索）、F16（导出已安装 APK）、F18（反馈导出）都假定 Library/Installed 还在，只在功能线（v1.17.0 起）上做。功能线的基线 = v1.14.0 源码 + PresetStore 空库守卫（1.14.1 里唯一保留的那处），不要拿 v1.16.0 的源码当功能线基线（页签已删，F4/F15/F16 没地方挂）。**Track B 的干净底子已备好（2026-12-01）：** `lingguang-service-app-1.14.1-clean-src.zip`，Drive id `1F_sMDuAWM9N5LnNOenJ1oM7FhHUrrhg3`，SHA-256 `aed44668…`，270 条目，本地在 `~/workspace/lingguang-service-app-1141-clean/`；v1.14.0 + PresetStore 守卫，版本 16/1.14.1，页签都在，无记录器/剪贴板/横幅，构建通过（测试 330/330，verify 13/13）。Track B 下一版叫 **1.14.2**，别叫 1.17.0（撞 A 线）；排期表的版本号按 A 线写，B 线读的时候顺延一档（F1–F6+F31+F33 先做，顺序不变）。

### 依赖关系（先做谁，后做谁）

1. F13（作者分组）前置 F1（自动检查入口恢复）：F1 没做，F13 的分组行没地方挂。
2. F26（首页快捷操作）里的“提取历史”入口前置 F7（提取历史页）：F7 没做，该按钮先不接线，只留占位并在验收里注明。
3. F39（迁移测试）与 F5（JobQueue 落盘）的顺序未定：F5 落盘后队列也有格式要迁，见 F39 的 [待用户定] 第 2 条；排期上 F39 放在 v1.21.0，与 F5（v1.17.0）隔开，执行时先读那条再定。
4. F15（素材库搜索）顺带修“搜索词旋转就丢”：`LibraryActivity` 现在没有 `onSaveInstanceState`，本节一起补，不另立条目。
5. F18（反馈导出）不碰 `JobLogActivity`：它现在没有入口，且分享按钮在真机上会抛错（`joblogs/` 不在 `file_paths.xml` 分享路径里）；修不修旧按钮见 F18 的 [待用户定] 第 3 条。

### 待用户拍板的事（[待用户定] 汇总）

总数约 79 处，按条目来源计数（各条第 6 节里的条目数，格式有编号/短横/行内三种，未统一——下次整理时统一成编号条目）：

| 来源 | 处数 |
|---|---|
| F1–F6 | 2 |
| F7–F12 | 22 |
| F13–F18 | 18 |
| F19–F24 | 18 |
| F25–F30 | 2（F26 已安装页签常量、F29 备用域名） |
| F31–F36 | 5（F31 入口真名、F32 夹具来源×2、F34 字段、F35 主线程留哪个） |
| F37–F42 | 12 |
| **合计** | **约 79** |

拍板规则（照搬，不改）：执行到某条的 [待用户定] 就停下问用户，不要猜；其余一律照搬。拍板完一项，把决定写回该条的第 6 节（原条目后加“已定：……”），不要只记在聊天里。

### 什么叫“够了”

三条同时满足才算这本手册做完：

1. 排期表里最后一版（v1.22.0）发完，42 条全部落地。
2. 上面 79 处 [待用户定] 全部有“已定”记录。
3. 至少一条（建议 F2，真出 ZIP）按手册从头到尾真跑通过一遍，证明手册照搬就能干；跑通的记录写进该条验收备注。

---

## 执行约定（给执行 AI）

1. 先做第 0 步改版本号（`app/build.gradle.kts` 第 23–24 行改成 `versionCode = 17` / `versionName = "1.17.0"`），再一次做一条（F1–F12 各自独立，可并行分给不同执行者）。
2. 只改该条“涉及文件”/“改哪几个文件”列出的文件；不动别的。定位命令先跑，确认行号与符号真名再动手；定位结果与本文档不一致时，以定位结果为准并把差异记进该条的验收备注。
3. 每条做完跑全量测试（`./build.sh`；单节总数按各节对照表，六节同批 360），再跑 `work/v1.14.0-verify.sh` 同款核对（核对命令前加 `EXPECTED_VERSION_CODE=18 EXPECTED_VERSION_NAME=1.17.0`，并带三个位置参数 `<debug-apk> <release-unsigned-apk> <source-zip>`）。
4. 每条完成后只交付三件：debug APK、release-unsigned APK、源码 ZIP，同步到网盘 payload 夹并下载回读 SHA 校验。
5. 不确定就停下问用户，不要猜。凡是本文档写了 [待用户定] 的地方，执行前必须先问；其余一律照搬，不要改写。
6. 每条提示词都已写到“照搬就行”的程度；执行时仍以“验收清单”为准，验收不过不算做完。
