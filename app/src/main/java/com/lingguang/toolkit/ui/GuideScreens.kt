package com.lingguang.toolkit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/* ───────────── 入门教程（可左右滑动的 4 步引导） ───────────── */

data class TutorialStep(val icon: ImageVector, val title: String, val desc: String)

val DefaultTutorialSteps = listOf(
    TutorialStep(Icons.Rounded.ContentPaste, "粘贴分享链接",
        "在灵光里点分享，复制整段分享文字（带中文和表情也没关系），粘贴到首页。链接、CONTENT- 编号、作者主页链接都能认。"),
    TutorialStep(Icons.Rounded.Download, "提取应用",
        "点「提取并打包 APK」，应用会自动下载全部文件；只想要源码就点「只提取为 ZIP 源码」。"),
    TutorialStep(Icons.Rounded.Inventory2, "打包成 APK",
        "提取完成后自动在本机打包并签名，全程离线。需要改屏幕方向或图标，就切到「专业」模式。"),
    TutorialStep(Icons.Rounded.PhoneAndroid, "安装使用",
        "打包完成后点「安装」。已安装的应用可以在「已安装」页统一更新。"),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TutorialScreen(
    onBack: () -> Unit,
    onOpenFaq: () -> Unit,
    onFinish: () -> Unit,
    steps: List<TutorialStep> = DefaultTutorialSteps,
) {
    val cs = MaterialTheme.colorScheme
    val pager = rememberPagerState(pageCount = { steps.size })
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == steps.lastIndex
    Scaffold(
        containerColor = cs.surface,
        topBar = { LgTopBar("入门教程", onBack = onBack) },
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    repeat(steps.size) { i ->
                        Box(
                            Modifier.padding(4.dp).size(if (i == pager.currentPage) 10.dp else 8.dp).clip(CircleShape)
                                .background(if (i == pager.currentPage) cs.primary else cs.outlineVariant),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!last) TextButton(onClick = onFinish) { Text("跳过") }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { if (last) onFinish() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text(if (last) "开始使用" else "下一步") }
                }
                TextButton(onClick = onOpenFaq, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("遇到问题？看常见问题", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
    ) { inner ->
        HorizontalPager(state = pager, modifier = Modifier.padding(inner).fillMaxSize()) { page ->
            val st = steps[page]
            Column(
                Modifier.fillMaxSize().padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier.size(120.dp).clip(CircleShape).background(cs.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) { Icon(st.icon, null, Modifier.size(56.dp), tint = cs.onPrimaryContainer) }
                Spacer(Modifier.height(32.dp))
                Text("第 ${page + 1} 步", style = MaterialTheme.typography.labelLarge, color = cs.primary)
                Spacer(Modifier.height(4.dp))
                Text(st.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(
                    st.desc, style = MaterialTheme.typography.bodyLarge,
                    color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/* ───────────── 常见问题（折叠列表，一次只展开一条） ───────────── */

data class FaqItem(val q: String, val a: String)

val DefaultFaq = listOf(
    FaqItem("哪些链接能用？", "整段分享文字（含中文、表情）、裸分享链接、裸 CONTENT- 编号、作者主页链接或 USER_PROFILE- 编号都可以。粘贴后会自动清理成干净的分享链接。"),
    FaqItem("安装时提示“未知来源”被阻止？", "这是 Android 的“安装未知应用”权限。点提示里的“去设置”，或到「设置 → 应用 → 灵光打包 → 安装未知应用」打开允许，再点一次安装。"),
    FaqItem("更新时提示“签名不一致”，装不上？", "先卸载旧版再装新版。调试版和正式版签名不同，互相覆盖会被系统拒绝。卸载重装即可，数据在应用内不受影响。"),
    FaqItem("提取失败：链接过期 / 网络错误？", "先确认链接在灵光里还能打开（被删除或下架的内容提不出来），再检查网络重试。批量任务里失败的单项可以单独重试。"),
    FaqItem("打包失败？", "常见原因：提取时有文件失败、手机存储不足、或选了横屏/高版本但模板还在准备。先看任务里的具体错误，重新提取一次通常能解决。"),
    FaqItem("打包出的应用要什么系统版本？", "Android 5.0 及以上都能安装。游戏用系统 WebView 运行，WebView 太旧会打不开，请更新 Android System WebView。"),
)

@Composable
fun FaqScreen(onBack: () -> Unit, items: List<FaqItem> = DefaultFaq) {
    val cs = MaterialTheme.colorScheme
    var opened by remember { mutableStateOf(0) }
    Scaffold(containerColor = cs.surface, topBar = { LgTopBar("常见问题", onBack = onBack) }) { inner ->
        LazyColumn(
            Modifier.padding(inner).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(items) { i, it ->
                val isOpen = opened == i
                Card(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable { opened = if (isOpen) -1 else i },
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(it.q, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Icon(Icons.Rounded.ExpandMore, null, Modifier.rotate(if (isOpen) 180f else 0f), tint = cs.onSurfaceVariant)
                        }
                        AnimatedVisibility(isOpen) {
                            Text(
                                it.a, Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    "还没解决？先看任务里的具体错误提示",
                    Modifier.fillMaxWidth().padding(top = 12.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
        }
    }
}

/* ───────────── 兼容性检查 ───────────── */

data class CompatItem(
    val title: String,
    val value: String,
    val hint: String,
    val ok: Boolean,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

@Composable
fun CompatScreen(onBack: () -> Unit, items: List<CompatItem>) {
    val cs = MaterialTheme.colorScheme
    val bad = items.count { !it.ok }
    Scaffold(containerColor = cs.surface, topBar = { LgTopBar("兼容性检查", onBack = onBack) }) { inner ->
        Column(
            Modifier.padding(inner).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (bad == 0) StatusBanner(BannerKind.Success, "你的手机完全兼容")
            else StatusBanner(BannerKind.Error, "有 $bad 项需要处理")
            SectionCard {
                items.forEachIndexed { i, it ->
                    if (i > 0) HorizontalDivider(color = cs.outlineVariant)
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            if (it.ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning, null,
                            tint = if (it.ok) LgPalette.SuccessFg else LgPalette.ErrFg,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(it.title, style = MaterialTheme.typography.titleMedium)
                            Text(it.value, style = MaterialTheme.typography.bodyMedium)
                            Text(it.hint, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            if (!it.ok && it.actionLabel != null && it.onAction != null) {
                                Spacer(Modifier.height(6.dp))
                                FilledTonalButton(onClick = it.onAction) { Text(it.actionLabel) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ───────────── 自动检查（关注作者）：只保留 5 个真正有用的选项 ───────────── */

data class AutoCheckState(
    val enabled: Boolean = false,
    val timeText: String = "每天 02:00",
    val wifiOnly: Boolean = true,
    val notifyUpdates: Boolean = true,
)

class AutoCheckActions(
    val onEnabled: (Boolean) -> Unit,
    val onPickTime: () -> Unit,
    val onWifiOnly: (Boolean) -> Unit,
    val onNotifyUpdates: (Boolean) -> Unit,
    val onRunNow: () -> Unit,
    val onShowLog: () -> Unit,
)

@Composable
fun AutoCheckScreen(onBack: () -> Unit, s: AutoCheckState, a: AutoCheckActions) {
    val cs = MaterialTheme.colorScheme
    Scaffold(containerColor = cs.surface, topBar = { LgTopBar("自动检查", onBack = onBack) }) { inner ->
        Column(
            Modifier.padding(inner).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard {
                SwitchRow(
                    title = "每天自动检查关注的作者",
                    subtitle = "有新应用就自动提取并打包",
                    checked = s.enabled, onChecked = a.onEnabled,
                )
                LgListRow(
                    title = "检查时间", subtitle = s.timeText, leadingIcon = Icons.Rounded.Schedule,
                    trailing = { Chevron() }, onClick = a.onPickTime,
                )
                SwitchRow(title = "仅在 Wi-Fi 下运行", checked = s.wifiOnly, onChecked = a.onWifiOnly)
                SwitchRow(
                    title = "已安装的应用有更新时提醒我",
                    checked = s.notifyUpdates, onChecked = a.onNotifyUpdates,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TonalButton("立即运行", a.onRunNow, Modifier.weight(1f))
                OutlineButton("运行记录", a.onShowLog, Modifier.weight(1f))
            }
        }
    }
}
