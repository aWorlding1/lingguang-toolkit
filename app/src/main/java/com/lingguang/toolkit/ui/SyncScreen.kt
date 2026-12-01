package com.lingguang.toolkit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

data class SyncUiState(
    val connected: Boolean = false,
    val accountText: String? = null,
    val clientId: String = "",
    val clientIdSaved: Boolean = false,
    val lastSyncText: String = "从未同步",
    val folderText: String = "首次同步时新建「灵光打包备份」",
    val autoSync: Boolean = false,
    val syncDelete: Boolean = false,
    val busy: Boolean = false,
)

class SyncActions(
    val onClientIdChange: (String) -> Unit,
    val onSaveClientId: () -> Unit,
    val onShowGuide: () -> Unit,
    val onConnect: () -> Unit,
    val onDisconnect: () -> Unit,
    val onAutoSync: (Boolean) -> Unit,
    val onSyncDelete: (Boolean) -> Unit,
    val onSyncNow: () -> Unit,
    val onRestore: () -> Unit,
    val onLocalBackup: () -> Unit,
    val onLocalRestore: () -> Unit,
)

@Composable
fun SyncScreen(s: SyncUiState, a: SyncActions, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    var advanced by remember { mutableStateOf(false) }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 状态卡
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(10.dp).clip(CircleShape)
                        .background(if (s.connected) LgPalette.SuccessFg else cs.outline),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (s.connected) "已连接 ${s.accountText.orEmpty()}" else "未连接 Google Drive",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Text("上次同步：${s.lastSyncText}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            Text("备份位置：${s.folderText}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }

        // 第 1 步
        StepCard(1, "填写客户端 ID") {
            OutlinedTextField(
                value = s.clientId,
                onValueChange = a.onClientIdChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("客户端 ID") },
                placeholder = { Text("xxx.apps.googleusercontent.com", style = MaterialTheme.typography.bodyMedium) },
                shape = MaterialTheme.shapes.medium,
            )
            PrimaryButton("保存", a.onSaveClientId, enabled = s.clientId.isNotBlank())
            TextButton(onClick = a.onShowGuide, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("怎么获取客户端 ID？")
            }
        }

        // 第 2 步
        StepCard(2, "连接 Google 账号") {
            if (!s.connected) {
                PrimaryButton("连接 Google 账号", a.onConnect, enabled = s.clientIdSaved)
                if (!s.clientIdSaved) {
                    Text("先完成第 1 步", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            } else {
                OutlineButton("退出登录", a.onDisconnect)
            }
        }

        // 第 3 步
        StepCard(3, "同步") {
            SwitchRow(
                title = "每完成一个任务后自动同步",
                checked = s.autoSync,
                onChecked = a.onAutoSync,
                enabled = s.connected,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryButton("立即同步", a.onSyncNow, Modifier.weight(1f), icon = Icons.Rounded.CloudSync,
                    enabled = s.connected, loading = s.busy)
                OutlineButton("从云端恢复", a.onRestore, Modifier.weight(1f), icon = Icons.Rounded.Restore,
                    enabled = s.connected && !s.busy)
            }
            TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "收起高级选项" else "高级选项") }
            if (advanced) {
                SwitchRow(
                    title = "同步删除（双向）",
                    subtitle = "一边删除的文件，另一边也删除；每次同步前会先让你确认清单",
                    checked = s.syncDelete,
                    onChecked = a.onSyncDelete,
                    enabled = s.connected,
                )
            }
        }

        // 本地备份
        SectionCard(title = "本地备份（不经过 Drive）") {
            Text(
                "把素材、作者主页、预设、历史和设置打成一个 ZIP",
                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlineButton("备份到文件", a.onLocalBackup, Modifier.weight(1f), icon = Icons.Rounded.Backup)
                OutlineButton("从文件恢复", a.onLocalRestore, Modifier.weight(1f), icon = Icons.Rounded.Restore)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StepCard(n: Int, title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepBadge(n)
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}
