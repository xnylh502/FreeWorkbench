package com.freeworkbench.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.freeworkbench.app.BuildConfig
import com.freeworkbench.app.data.model.AppSettings
import com.freeworkbench.app.data.model.RoutingStrategy
import com.freeworkbench.app.data.model.ThemeMode
import com.freeworkbench.app.ui.theme.EmeraldAccent
import com.freeworkbench.app.ui.theme.EmeraldSoftBg
import com.freeworkbench.app.ui.theme.LocalWorkbenchColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: AppSettings,
    onUpdateTheme: (ThemeMode) -> Unit,
    onUpdateStrategy: (RoutingStrategy) -> Unit,
    onToggleAutoTranslate: (Boolean) -> Unit,
    onToggleHybridVideo: (Boolean) -> Unit,
    onToggleTinyModels: (Boolean) -> Unit,
    onUpdateSystemPrompt: (String) -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    var sysPrompt by remember(settings.defaultSystemPrompt) { mutableStateOf(settings.defaultSystemPrompt) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) onExportBackup(uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportBackup(uri)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "免费工作台设置",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = extras.textMuted,
                )
            }

            // Theme selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("外观美学", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = settings.themeMode == mode
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) EmeraldAccent else extras.cardBg,
                            border = BorderStroke(0.75.dp, if (selected) EmeraldAccent else extras.hairlineBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onUpdateTheme(mode) },
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
            }

            // Failover strategy selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("免 Key 通道调度策略", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                RoutingStrategy.entries.forEach { strat ->
                    val selected = settings.routingStrategy == strat
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) EmeraldSoftBg else extras.cardBg,
                        border = BorderStroke(0.75.dp, if (selected) EmeraldAccent else extras.hairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onUpdateStrategy(strat) },
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                text = strat.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) EmeraldAccent else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = strat.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = extras.textMuted,
                            )
                        }
                    }
                }
            }

            // Switches
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("自动将任意语言转英文提示词", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text("生图/生视频前自动把中/日/韩等语种润色为扩散模型可懂的英文视觉词", style = MaterialTheme.typography.labelSmall, color = extras.textMuted)
                }
                Switch(checked = settings.autoTranslateMediaPrompts, onCheckedChange = onToggleAutoTranslate)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("收录超轻 / 小参数兜底模型", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text("如 0.5B / 0.6B 模型，哪怕回答简单也确保不断链", style = MaterialTheme.typography.labelSmall, color = extras.textMuted)
                }
                Switch(checked = settings.includeTinyModels, onCheckedChange = onToggleTinyModels)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("视频工作台混合首帧兜底", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text("纯文生视频全满时，自动生成首帧并切换至 Wan2.1/2.2 图生视频", style = MaterialTheme.typography.labelSmall, color = extras.textMuted)
                }
                Switch(checked = settings.allowHybridVideoFallback, onCheckedChange = onToggleHybridVideo)
            }

            HorizontalDivider(color = extras.hairlineBorder)

            // Lossless history backup & restore
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("历史记录备份与覆盖升级保障", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = "自 v1.1.0 起已锁定固定发布签名，后续版本可直接覆盖安装保留全部记录；也可随时手动导出/合并备份。",
                    style = MaterialTheme.typography.labelSmall,
                    color = extras.textMuted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { exportLauncher.launch("FreeWorkbench_backup.json") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("导出备份")
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("导入合并")
                    }
                }
            }

            // Default system prompt
            OutlinedTextField(
                value = sysPrompt,
                onValueChange = {
                    sysPrompt = it
                    onUpdateSystemPrompt(it)
                },
                label = { Text("默认系统提示词 (System Prompt)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}
