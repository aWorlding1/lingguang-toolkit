package com.lingguang.toolkit.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/* ───────────── 素材库 ───────────── */

enum class FileKind { Bundle, Apk, Zip }
enum class FileAction { Pack, Install, Share, Delete }

data class FileItemUi(
    val id: String,
    val name: String,
    val sizeText: String,
    val timeText: String,
    val kind: FileKind,
)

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

@Composable
fun LibraryScreen(s: LibraryUiState, a: LibraryActions, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard {
                Row(Modifier.fillMaxWidth()) {
                    Stat(s.bundleCount.toString(), "已提取", Modifier.weight(1f))
                    Stat(s.outputCount.toString(), "输出文件", Modifier.weight(1f))
                    Stat(s.totalSizeText, "共占用", Modifier.weight(1f))
                }
            }
        }
        item {
            OutlinedTextField(
                value = s.query,
                onValueChange = a.onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                placeholder = { Text("搜索名称") },
            )
        }
        item { GroupTitle("已提取的 bundle") }
        if (s.bundles.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Rounded.Folder,
                    title = "还没有提取过应用",
                    desc = "到首页粘贴链接提取一个，它会出现在这里",
                    actionLabel = "去提取",
                    onAction = a.onGoExtract,
                )
            }
        } else {
            items(s.bundles, key = { it.id }) { FileRow(it) { act -> a.onFileAction(it.id, act) } }
        }
        item { GroupTitle("输出文件") }
        if (s.outputs.isEmpty()) {
            item {
                Text(
                    "打包出的 APK 和 ZIP 会出现在这里",
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            }
        } else {
            items(s.outputs, key = { it.id }) { FileRow(it) { act -> a.onFileAction(it.id, act) } }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        Modifier.padding(top = 8.dp, start = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun FileRow(item: FileItemUi, onAction: (FileAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val icon = when (item.kind) {
        FileKind.Bundle -> Icons.Rounded.Inventory2
        FileKind.Apk -> Icons.Rounded.Android
        FileKind.Zip -> Icons.Rounded.Folder
    }
    val menu: List<Pair<String, FileAction>> = when (item.kind) {
        FileKind.Bundle -> listOf("打包成 APK" to FileAction.Pack, "分享" to FileAction.Share, "删除" to FileAction.Delete)
        FileKind.Apk -> listOf("安装" to FileAction.Install, "分享" to FileAction.Share, "删除" to FileAction.Delete)
        FileKind.Zip -> listOf("分享" to FileAction.Share, "删除" to FileAction.Delete)
    }
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Box(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
            LgListRow(
                title = item.name,
                subtitle = "${item.sizeText} · ${item.timeText}",
                leadingIcon = icon,
                onClick = { open = true },
                trailing = {
                    Box {
                        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, "更多") }
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            menu.forEach { (t, act) ->
                                DropdownMenuItem(text = { Text(t) }, onClick = { open = false; onAction(act) })
                            }
                        }
                    }
                },
            )
        }
    }
}

/* ───────────── 已安装 ───────────── */

data class InstalledUi(val id: String, val name: String, val version: String, val hasUpdate: Boolean)

class InstalledActions(val onUpdate: (String) -> Unit, val onGoPack: () -> Unit)

@Composable
fun InstalledScreen(items: List<InstalledUi>, a: InstalledActions, modifier: Modifier = Modifier) {
    if (items.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(
                icon = Icons.Rounded.PhoneAndroid,
                title = "还没有安装过打包出的应用",
                desc = "打包并安装一个应用后，它会出现在这里",
                actionLabel = "去打包",
                onAction = a.onGoPack,
            )
        }
        return
    }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.id }) { app ->
            Card(
                Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    LgListRow(
                        title = app.name,
                        subtitle = "版本 ${app.version}",
                        leadingIcon = Icons.Rounded.Android,
                        trailing = {
                            if (app.hasUpdate) FilledTonalButton(onClick = { a.onUpdate(app.id) }) { Text("更新") }
                        },
                    )
                }
            }
        }
    }
}
