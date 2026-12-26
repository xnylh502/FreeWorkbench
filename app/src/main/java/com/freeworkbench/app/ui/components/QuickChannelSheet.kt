package com.freeworkbench.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.FreeChannel
import com.freeworkbench.app.ui.theme.AmberSoftBg
import com.freeworkbench.app.ui.theme.AmberWarn
import com.freeworkbench.app.ui.theme.EmeraldAccent
import com.freeworkbench.app.ui.theme.EmeraldSoftBg
import com.freeworkbench.app.ui.theme.LocalWorkbenchColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickChannelSheet(
    modality: ChannelModality,
    channels: List<FreeChannel>,
    pinnedChannelId: String?,
    nowMs: Long,
    isDiscovering: Boolean,
    onPinChannel: (String?) -> Unit,
    onDiscover: () -> Unit,
    onDismiss: () -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    val title = when (modality) {
        ChannelModality.CHAT -> "免 Key 聊天通道池"
        ChannelModality.IMAGE -> "免 Key 生图通道池"
        ChannelModality.VIDEO -> "免 Key 视频通道池"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "无论是否指定起点，限流/满额时均会自动顺延切换下一个免 Key 模型",
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.textMuted,
                    )
                }
                TextButton(onClick = onDiscover, enabled = !isDiscovering) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = EmeraldAccent,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(if (isDiscovering) "探测中" else "刷新池", color = EmeraldAccent)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Auto-Route Option
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onPinChannel(null)
                        onDismiss()
                    },
                shape = RoundedCornerShape(14.dp),
                color = if (pinnedChannelId == null) EmeraldSoftBg else extras.cardBg,
                border = BorderStroke(
                    1.dp,
                    if (pinnedChannelId == null) EmeraldAccent else extras.hairlineBorder,
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = EmeraldAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "全自动智能顺延（推荐）",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "按最优健康通道起跳，遇限流自动切换直至成功",
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.textMuted,
                        )
                    }
                    if (pinnedChannelId == null) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = EmeraldAccent,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(channels.filter { it.enabled }, key = { it.id }) { ch ->
                    val cooling = ch.isCoolingDown(nowMs)
                    val selected = pinnedChannelId == ch.id
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onPinChannel(ch.id)
                                onDismiss()
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) EmeraldSoftBg else extras.cardBg,
                        border = BorderStroke(
                            0.75.dp,
                            if (selected) EmeraldAccent else extras.hairlineBorder,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (cooling) AmberWarn else EmeraldAccent),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ch.modelId,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${ch.providerDisplayName}${if (ch.extraTag.isNotBlank()) " · ${ch.extraTag}" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extras.textMuted,
                                    maxLines = 1,
                                )
                            }
                            if (cooling) {
                                Surface(shape = RoundedCornerShape(999.dp), color = AmberSoftBg) {
                                    Text(
                                        text = "冷却 ${ch.remainingCooldownSec(nowMs)}s",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberWarn,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            } else if (ch.lastLatencyMs > 0) {
                                Text(
                                    text = "${ch.lastLatencyMs}ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldAccent,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}
