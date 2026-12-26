package com.freeworkbench.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.CustomChannelSource
import com.freeworkbench.app.data.model.CustomSourceKind
import com.freeworkbench.app.data.model.FreeChannel
import com.freeworkbench.app.ui.state.WorkbenchUiState
import com.freeworkbench.app.ui.theme.AmberSoftBg
import com.freeworkbench.app.ui.theme.AmberWarn
import com.freeworkbench.app.ui.theme.EmeraldAccent
import com.freeworkbench.app.ui.theme.EmeraldSoftBg
import com.freeworkbench.app.ui.theme.LocalWorkbenchColors

@Composable
fun ChannelRadarScreen(
    state: WorkbenchUiState,
    onOpenDrawer: () -> Unit,
    onDiscover: () -> Unit,
    onResetAllCooldowns: () -> Unit,
    onToggleChannel: (String) -> Unit,
    onResetChannelCooldown: (String) -> Unit,
    onBoostChannel: (String) -> Unit,
    onAddCustomSource: (name: String, kind: CustomSourceKind, url: String, modality: ChannelModality, modelId: String) -> Unit,
    onRemoveCustomSource: (String) -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }

    val totalOnline = state.channels.count { it.enabled && !it.isCoolingDown(state.nowTickMs) }
    val totalCooling = state.channels.count { it.enabled && it.isCoolingDown(state.nowTickMs) }

    val tabTitles = listOf(
        "对话 (${state.channelsFor(ChannelModality.CHAT).size})",
        "生图 (${state.channelsFor(ChannelModality.IMAGE).size})",
        "视频 (${state.channelsFor(ChannelModality.VIDEO).size})",
        "自定义 (${state.customSources.size})",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Rounded.Menu, contentDescription = "菜单", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                text = "全网免费通道雷达",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "添加免Key源", tint = EmeraldAccent)
            }
        }

        // Radar Hero Summary Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(18.dp),
            color = extras.cardBg,
            border = BorderStroke(0.75.dp, extras.hairlineBorder),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RadarStatBox("就绪通道", "$totalOnline", EmeraldAccent, Modifier.weight(1f))
                    RadarStatBox("冷却恢复中", "$totalCooling", AmberWarn, Modifier.weight(1f))
                    RadarStatBox("总池规模", "${state.channels.size}", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                }

                if (state.lastDiscovery.notes.isNotEmpty()) {
                    Text(
                        text = state.lastDiscovery.notes.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onDiscover,
                        enabled = !state.isDiscovering,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldAccent, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (state.isDiscovering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(17.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (state.isDiscovering) "正在全网探测..." else "一键全网探测")
                    }

                    OutlinedButton(
                        onClick = onResetAllCooldowns,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("清冷却")
                    }
                }
            }
        }

        // Modality Segmented Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tabTitles.forEachIndexed { idx, label ->
                val selected = selectedTabIndex == idx
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) EmeraldAccent else extras.cardBg,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { selectedTabIndex = idx },
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (selected) Color.White else extras.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }

        // Channel List or Custom Source List
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selectedTabIndex < 3) {
                val modality = when (selectedTabIndex) {
                    0 -> ChannelModality.CHAT
                    1 -> ChannelModality.IMAGE
                    else -> ChannelModality.VIDEO
                }
                val list = state.channelsFor(modality)
                items(list, key = { it.id }) { channel ->
                    ChannelRadarItemCard(
                        channel = channel,
                        nowMs = state.nowTickMs,
                        onToggle = { onToggleChannel(channel.id) },
                        onResetCooldown = { onResetChannelCooldown(channel.id) },
                        onBoost = { onBoostChannel(channel.id) },
                    )
                }
            } else {
                item(key = "custom_hint") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmeraldSoftBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAddDialog = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = EmeraldAccent)
                            Column {
                                Text(
                                    text = "添加任意免 Key 通道源",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "支持免 Key OpenAI 兼容接口（如局域网 Ollama / LM Studio）、HF Space ID 或远程 JSON 订阅源",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extras.textMuted,
                                )
                            }
                        }
                    }
                }
                items(state.customSources, key = { it.id }) { src ->
                    CustomSourceCard(source = src, onRemove = { onRemoveCustomSource(src.id) })
                }
            }
        }
    }

    if (showAddDialog) {
        AddCustomSourceDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, kind, url, modality, modelId ->
                onAddCustomSource(name, kind, url, modality, modelId)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun RadarStatBox(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    val extras = LocalWorkbenchColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = color,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = extras.textMuted,
        )
    }
}

@Composable
private fun ChannelRadarItemCard(
    channel: FreeChannel,
    nowMs: Long,
    onToggle: () -> Unit,
    onResetCooldown: () -> Unit,
    onBoost: () -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    val cooling = channel.isCoolingDown(nowMs)
    val dotColor = when {
        !channel.enabled -> extras.textMuted.copy(alpha = 0.45f)
        cooling -> AmberWarn
        else -> EmeraldAccent
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = extras.cardBg,
        border = BorderStroke(0.75.dp, extras.hairlineBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel.modelId,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(channel.providerDisplayName)
                            if (channel.extraTag.isNotBlank()) append(" · ${channel.extraTag}")
                            if (channel.discovered) append(" · 雷达发现")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(checked = channel.enabled, onCheckedChange = { onToggle() })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (cooling) {
                        Surface(shape = RoundedCornerShape(999.dp), color = AmberSoftBg) {
                            Text(
                                text = "冷却 ${channel.remainingCooldownSec(nowMs)}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarn,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    } else if (channel.lastLatencyMs > 0) {
                        Surface(shape = RoundedCornerShape(999.dp), color = EmeraldSoftBg) {
                            Text(
                                text = "${channel.lastLatencyMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldAccent,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }

                    Text(
                        text = "成功 ${channel.successCount} · 切换 ${channel.failureCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.textMuted,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (cooling) {
                        IconButton(onClick = onResetCooldown, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "立即解除冷却", tint = AmberWarn, modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(onClick = onBoost, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.VerticalAlignTop, contentDescription = "置顶优先", tint = extras.textMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (channel.lastFailureReason.isNotBlank()) {
                Text(
                    text = "最近切换原因：${channel.lastFailureReason}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarn,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CustomSourceCard(source: CustomChannelSource, onRemove: () -> Unit) {
    val extras = LocalWorkbenchColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = extras.cardBg,
        border = BorderStroke(0.75.dp, extras.hairlineBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(source.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(source.url, style = MaterialTheme.typography.labelSmall, color = extras.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = extras.textMuted)
            }
        }
    }
}

@Composable
private fun AddCustomSourceDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, kind: CustomSourceKind, url: String, modality: ChannelModality, modelId: String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var modelId by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(CustomSourceKind.OPENAI_COMPAT_URL) }
    var modality by remember { mutableStateOf(ChannelModality.CHAT) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加自定义免 Key 源") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        CustomSourceKind.OPENAI_COMPAT_URL to "OpenAI接口",
                        CustomSourceKind.HF_SPACE_ID to "HF Space",
                        CustomSourceKind.REMOTE_MANIFEST_JSON to "JSON订阅",
                    ).forEach { (k, label) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (kind == k) EmeraldAccent else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { kind = k },
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (kind == k) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                if (kind == CustomSourceKind.HF_SPACE_ID) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            ChannelModality.CHAT to "对话",
                            ChannelModality.IMAGE to "生图",
                            ChannelModality.VIDEO to "视频",
                        ).forEach { (m, label) ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (modality == m) EmeraldAccent else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.clickable { modality = m },
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (modality == m) Color.White else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称（如：局域网 Ollama）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = {
                        Text(
                            when (kind) {
                                CustomSourceKind.OPENAI_COMPAT_URL -> "Base URL（如 http://192.168.1.5:11434/v1）"
                                CustomSourceKind.HF_SPACE_ID -> "Space ID（如 black-forest-labs/FLUX.1-schnell）"
                                CustomSourceKind.REMOTE_MANIFEST_JSON -> "订阅 JSON URL"
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (kind == CustomSourceKind.OPENAI_COMPAT_URL) {
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = { Text("可选模型名（留空将自动探测 /v1/models）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name, kind, url, modality, modelId) },
                enabled = url.isNotBlank(),
            ) {
                Text("添加并探测", color = EmeraldAccent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
