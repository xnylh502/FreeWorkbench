package com.freeworkbench.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.ChatConversation
import com.freeworkbench.app.ui.state.WorkbenchUiState
import com.freeworkbench.app.ui.state.WorkspaceTab
import com.freeworkbench.app.ui.theme.EmeraldAccent
import com.freeworkbench.app.ui.theme.EmeraldSoftBg
import com.freeworkbench.app.ui.theme.LocalWorkbenchColors

@Composable
fun AppDrawerContent(
    state: WorkbenchUiState,
    onSelectTab: (WorkspaceTab) -> Unit,
    onNewChat: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    var query by remember { mutableStateOf("") }

    val filteredConvs = remember(state.conversations, query) {
        if (query.isBlank()) state.conversations
        else state.conversations.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.messages.any { m -> m.content.contains(query, ignoreCase = true) }
        }
    }

    ModalDrawerSheet(
        drawerContainerColor = extras.sidebarBg,
        modifier = Modifier.width(304.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            // Search & New Chat row (ChatGPT mobile drawer aesthetic)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(extras.cardBg)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = extras.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "搜索对话记录",
                                style = MaterialTheme.typography.bodyMedium,
                                color = extras.textMuted,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(EmeraldAccent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                IconButton(
                    onClick = onNewChat,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(extras.cardBg),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddComment,
                        contentDescription = "新对话",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Workbench Studio Switcher
            Text(
                text = "免费工作台",
                style = MaterialTheme.typography.labelSmall,
                color = extras.textMuted,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )

            DrawerWorkspaceRow(
                icon = Icons.Rounded.ChatBubbleOutline,
                title = "自由对话",
                badge = "${state.onlineCountFor(ChannelModality.CHAT)} 通道",
                selected = state.activeTab == WorkspaceTab.CHAT,
                onClick = { onSelectTab(WorkspaceTab.CHAT) },
            )
            DrawerWorkspaceRow(
                icon = Icons.Rounded.Image,
                title = "免 Key 生图工作台",
                badge = "${state.onlineCountFor(ChannelModality.IMAGE)} 通道",
                selected = state.activeTab == WorkspaceTab.IMAGE,
                onClick = { onSelectTab(WorkspaceTab.IMAGE) },
            )
            DrawerWorkspaceRow(
                icon = Icons.Rounded.Videocam,
                title = "免 Key 生视频工作台",
                badge = "${state.onlineCountFor(ChannelModality.VIDEO)} 通道",
                selected = state.activeTab == WorkspaceTab.VIDEO,
                onClick = { onSelectTab(WorkspaceTab.VIDEO) },
            )
            DrawerWorkspaceRow(
                icon = Icons.Rounded.Radar,
                title = "全网免费通道雷达",
                badge = "${state.channels.count { it.enabled }} 总池",
                selected = state.activeTab == WorkspaceTab.RADAR,
                onClick = { onSelectTab(WorkspaceTab.RADAR) },
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = extras.hairlineBorder)
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "最近对话",
                style = MaterialTheme.typography.labelSmall,
                color = extras.textMuted,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(filteredConvs, key = { it.id }) { conv ->
                    ConversationDrawerItem(
                        conv = conv,
                        selected = state.activeTab == WorkspaceTab.CHAT && conv.id == state.activeConversation?.id,
                        onClick = { onSelectConversation(conv.id) },
                        onDelete = { onDeleteConversation(conv.id) },
                    )
                }
            }

            HorizontalDivider(color = extras.hairlineBorder)
            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(EmeraldSoftBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = EmeraldAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "工作台设置",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "免 Key 自动顺延 · ${state.settings.themeMode.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerWorkspaceRow(
    icon: ImageVector,
    title: String,
    badge: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) extras.cardBg else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) EmeraldAccent else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(19.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (selected) EmeraldSoftBg else extras.cardBg,
        ) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) EmeraldAccent else extras.textMuted,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun ConversationDrawerItem(
    conv: ChatConversation,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) extras.cardBg else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = conv.title.ifBlank { "新对话" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(30.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "删除对话",
                tint = extras.textMuted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
