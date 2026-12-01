package com.lingguang.toolkit.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

enum class Mode { Simple, Pro }
enum class Orientation { Portrait, Landscape }
enum class TaskStatus { Waiting, Running, Done, Failed }

data class TaskUi(
    val id: String,
    val title: String,
    val status: TaskStatus,
    val progress: Float? = null,   // null = 不确定进度
    val message: String? = null,
)

data class HomeUiState(
    val mode: Mode = Mode.Simple,
    val link: String = "",
    val hasAllFilesAccess: Boolean = true,
    val busy: Boolean = false,
    val orientation: Orientation = Orientation.Portrait,
    val targetSdk: Int = 28,
    val customIconName: String? = null,
    val outputDirLabel: String = "应用私有目录",
    val queue: List<TaskUi> = emptyList(),
)

class HomeActions(
    val onModeChange: (Mode) -> Unit,
    val onLinkChange: (String) -> Unit,
    val onPaste: () -> Unit,
    val onExtractAndPack: () -> Unit,
    val onExtractZip: () -> Unit,
    val onBatchPaste: () -> Unit,
    val onGrantAllFiles: () -> Unit,
    val onOrientationChange: (Orientation) -> Unit,
    val onTargetSdkChange: (Int) -> Unit,
    val onPickIcon: () -> Unit,
    val onPickOutputDir: () -> Unit,
    val onRetryTask: (String) -> Unit,
    val onPauseAll: () -> Unit,
    val onResumeAll: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(s: HomeUiState, a: HomeActions, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1) 简便 / 专业
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = s.mode == Mode.Simple,
                onClick = { a.onModeChange(Mode.Simple) },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
            ) { Text("简便") }
            SegmentedButton(
                selected = s.mode == Mode.Pro,
                onClick = { a.onModeChange(Mode.Pro) },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
            ) { Text("专业") }
        }

        // 2) 权限提示：只有缺权限时才出现，授予后整条消失
        if (!s.hasAllFilesAccess) {
            StatusBanner(
                kind = BannerKind.Warning,
                text = "缺少“全部文件访问”权限，提取到一半会失败",
                actionLabel = "去授予",
                onAction = a.onGrantAllFiles,
            )
        }

        // 3) 主操作卡：全 App 唯一的“开始”入口
        SectionCard {
            Text("粘贴灵光分享链接", style = MaterialTheme.typography.titleLarge)
            Text(
                "整段分享文字、作者主页链接、CONTENT- 编号都能识别",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
            OutlinedTextField(
                value = s.link,
                onValueChange = a.onLinkChange,
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 6,
                shape = MaterialTheme.shapes.medium,
                placeholder = { Text("长按粘贴，或点右侧按钮") },
                trailingIcon = {
                    IconButton(onClick = a.onPaste) { Icon(Icons.Rounded.ContentPaste, "从剪贴板粘贴") }
                },
            )
            PrimaryButton(
                text = "提取并打包 APK",
                icon = Icons.Rounded.Inventory2,
                enabled = s.link.isNotBlank(),
                loading = s.busy,
                onClick = a.onExtractAndPack,
            )
            TonalButton(
                text = "只提取为 ZIP 源码",
                icon = Icons.Rounded.Download,
                enabled = s.link.isNotBlank() && !s.busy,
                onClick = a.onExtractZip,
            )
            TextButton(onClick = a.onBatchPaste, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("批量粘贴多个链接")
            }
        }

        // 4) 专业模式才出现的打包选项（只有 4 项，其余参数全部不在界面出现）
        if (s.mode == Mode.Pro) {
            SectionCard(title = "打包选项") {
                Text("屏幕方向", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = s.orientation == Orientation.Portrait,
                        onClick = { a.onOrientationChange(Orientation.Portrait) },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("竖屏") }
                    SegmentedButton(
                        selected = s.orientation == Orientation.Landscape,
                        onClick = { a.onOrientationChange(Orientation.Landscape) },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("横屏") }
                }
                SdkDropdown(s.targetSdk, a.onTargetSdkChange)
                LgListRow(
                    title = "自定义图标",
                    subtitle = s.customIconName ?: "未选择，使用封面图",
                    leadingIcon = Icons.Rounded.Image,
                    trailing = { Chevron() },
                    onClick = a.onPickIcon,
                )
                LgListRow(
                    title = "输出文件夹",
                    subtitle = s.outputDirLabel,
                    leadingIcon = Icons.Rounded.Folder,
                    trailing = { Chevron() },
                    onClick = a.onPickOutputDir,
                )
            }
        }

        // 5) 任务队列：为空时整张卡片不显示
        if (s.queue.isNotEmpty()) {
            SectionCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("任务队列", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = a.onPauseAll) { Text("全部暂停") }
                    TextButton(onClick = a.onResumeAll) { Text("全部继续") }
                }
                s.queue.forEach { TaskRow(it, a.onRetryTask) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SdkDropdown(value: Int, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val options = listOf(
        28 to "Android 9（推荐，兼容性最好）",
        34 to "Android 14",
        35 to "Android 15",
        36 to "Android 16（实验）",
    )
    val label = options.firstOrNull { it.first == value }?.second ?: "API $value"
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = label,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text("目标系统版本") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.menuAnchor().fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (v, t) ->
                DropdownMenuItem(text = { Text(t) }, onClick = { onChange(v); open = false })
            }
        }
    }
}

@Composable
private fun TaskRow(t: TaskUi, onRetry: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val (statusText, statusColor) = when (t.status) {
        TaskStatus.Waiting -> "等待中" to cs.onSurfaceVariant
        TaskStatus.Running -> "进行中" to cs.primary
        TaskStatus.Done -> "已完成" to LgPalette.SuccessFg
        TaskStatus.Failed -> "失败" to LgPalette.ErrFg
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                t.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.width(8.dp))
            Text(statusText, color = statusColor, style = MaterialTheme.typography.labelLarge)
        }
        if (t.status == TaskStatus.Running) {
            if (t.progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth())
        }
        if (t.message != null) {
            Text(t.message, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        if (t.status == TaskStatus.Failed) {
            TextButton(onClick = { onRetry(t.id) }) { Text("重试") }
        }
    }
}
