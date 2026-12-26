package com.freeworkbench.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.ChatMessage
import com.freeworkbench.app.data.model.MessageRole
import com.freeworkbench.app.data.model.MessageStatus
import com.freeworkbench.app.ui.components.ChannelSwitchAxis
import com.freeworkbench.app.ui.components.MarkdownText
import com.freeworkbench.app.ui.components.QuickChannelSheet
import com.freeworkbench.app.ui.state.WorkbenchUiState
import com.freeworkbench.app.ui.state.WorkspaceTab
import com.freeworkbench.app.ui.theme.EmeraldAccent
import com.freeworkbench.app.ui.theme.EmeraldSoftBg
import com.freeworkbench.app.ui.theme.LocalWorkbenchColors

@Composable
fun ChatScreen(
    state: WorkbenchUiState,
    onOpenDrawer: () -> Unit,
    onNewChat: () -> Unit,
    onSendMessage: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onRegenerate: (String, Boolean) -> Unit,
    onPinChannel: (String?) -> Unit,
    onDiscover: () -> Unit,
    onResetCooldowns: () -> Unit,
    onSelectTab: (WorkspaceTab) -> Unit,
    onCopyToast: (String) -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    val clipboard = LocalClipboardManager.current
    var inputText by rememberSaveable { mutableStateOf("") }
    var showChannelSheet by remember { mutableStateOf(false) }

    val conv = state.activeConversation
    val messages = conv?.messages.orEmpty()
    val onlineCount = state.onlineCountFor(ChannelModality.CHAT)
    val enabledCount = state.enabledCountFor(ChannelModality.CHAT)
    val pinnedChannel = conv?.pinnedChannelId?.let { id -> state.channels.firstOrNull { it.id == id } }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
    ) {
        // ChatGPT-style Clean Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = "菜单",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = extras.cardBg.copy(alpha = 0.7f),
                    modifier = Modifier.clickable { showChannelSheet = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (onlineCount > 0) EmeraldAccent else Color(0xFFF59E0B)),
                        )
                        Text(
                            text = pinnedChannel?.displayName ?: "免费工作台 · $onlineCount/$enabledCount",
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 200.dp),
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = extras.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            IconButton(onClick = onNewChat) {
                Icon(
                    imageVector = Icons.Rounded.EditNote,
                    contentDescription = "新对话",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // Main Chat Content Area
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                ChatEmptyWelcome(
                    chatOnline = onlineCount,
                    imageOnline = state.onlineCountFor(ChannelModality.IMAGE),
                    videoOnline = state.onlineCountFor(ChannelModality.VIDEO),
                    onPickPrompt = { onSendMessage(it) },
                    onSwitchTab = onSelectTab,
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(messages, key = { it.id }) { msg ->
                        if (msg.role == MessageRole.USER) {
                            UserMessageBubble(message = msg)
                        } else {
                            AssistantMessageBlock(
                                message = msg,
                                isBusy = state.isChatBusy,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(msg.content))
                                    onCopyToast("已复制回复内容")
                                },
                                onRetryNextChannel = { onRegenerate(msg.id, true) },
                                onResetAndRetry = {
                                    onResetCooldowns()
                                    onRegenerate(msg.id, false)
                                },
                                onDiscover = onDiscover,
                            )
                        }
                    }
                }
            }
        }

        // Floating ChatGPT-style Capsule Composer
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            shape = RoundedCornerShape(28.dp),
            color = extras.userBubbleBg,
            border = BorderStroke(0.75.dp, extras.hairlineBorder),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp),
                ) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = "发消息给免费工作台（限流自动切通道）",
                            style = MaterialTheme.typography.bodyLarge,
                            color = extras.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        maxLines = 6,
                        cursorBrush = SolidColor(EmeraldAccent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                val canSend = inputText.isNotBlank() && !state.isChatBusy
                Box(
                    modifier = Modifier
                        .padding(bottom = 2.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                state.isChatBusy -> MaterialTheme.colorScheme.primary
                                canSend -> MaterialTheme.colorScheme.primary
                                else -> extras.hairlineBorder
                            },
                        )
                        .clickable(enabled = state.isChatBusy || canSend) {
                            if (state.isChatBusy) {
                                onStopGeneration()
                            } else {
                                val text = inputText
                                inputText = ""
                                onSendMessage(text)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.isChatBusy) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                        contentDescription = if (state.isChatBusy) "停止生成" else "发送",
                        tint = if (state.isChatBusy || canSend) MaterialTheme.colorScheme.onPrimary else extras.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }

    if (showChannelSheet) {
        QuickChannelSheet(
            modality = ChannelModality.CHAT,
            channels = state.channelsFor(ChannelModality.CHAT),
            pinnedChannelId = conv?.pinnedChannelId,
            nowMs = state.nowTickMs,
            isDiscovering = state.isDiscovering,
            onPinChannel = onPinChannel,
            onDiscover = onDiscover,
            onDismiss = { showChannelSheet = false },
        )
    }
}

@Composable
private fun UserMessageBubble(message: ChatMessage) {
    val extras = LocalWorkbenchColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = extras.userBubbleBg,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
            )
        }
    }
}

@Composable
private fun AssistantMessageBlock(
    message: ChatMessage,
    isBusy: Boolean,
    onCopy: () -> Unit,
    onRetryNextChannel: () -> Unit,
    onResetAndRetry: () -> Unit,
    onDiscover: () -> Unit,
) {
    val extras = LocalWorkbenchColors.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Signature Live Switch Axis with EVERY tried model ID explicitly shown
        if (message.switchAxis.isNotEmpty()) {
            ChannelSwitchAxis(
                hops = message.switchAxis,
                alwaysShowRail = message.status != MessageStatus.COMPLETED || message.switchAxis.size > 1,
            )
        }

        when {
            message.status == MessageStatus.SENDING && message.content.isBlank() -> {
                Text(
                    text = "正在调度免 Key 通道并等待首字响应...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extras.textMuted,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
            message.status == MessageStatus.EXHAUSTED -> {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = extras.cardBg,
                    border = BorderStroke(0.75.dp, extras.hairlineBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "全部免 Key 通道暂时耗尽",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.textMuted,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onResetAndRetry,
                                enabled = !isBusy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldAccent,
                                    contentColor = Color.White,
                                ),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("重置冷却并重试")
                            }
                            OutlinedButton(
                                onClick = onDiscover,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("探测新通道")
                            }
                        }
                    }
                }
            }
            else -> {
                MarkdownText(
                    markdown = message.content,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }

        // Subtle ChatGPT-style footer action icons once completed/cancelled
        if (message.status == MessageStatus.COMPLETED || message.status == MessageStatus.CANCELLED) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "复制",
                        tint = extras.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(
                    onClick = onRetryNextChannel,
                    enabled = !isBusy,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = "换下个模型通道重生成",
                        tint = extras.textMuted,
                        modifier = Modifier.size(17.dp),
                    )
                }
                if (message.finalModelId.isNotBlank()) {
                    Text(
                        text = "由 ${message.finalProviderName} · ${message.finalModelId} 生成",
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatEmptyWelcome(
    chatOnline: Int,
    imageOnline: Int,
    videoOnline: Int,
    onPickPrompt: (String) -> Unit,
    onSwitchTab: (WorkspaceTab) -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    val starters = listOf(
        "写一段极简风格的自我介绍" to "快速体验免 Key 自动路由",
        "用通俗的语言解释量子纠缠" to "看看哪个免费模型抢先回复",
        "帮我写一个 Kotlin 协程防抖函数" to "带代码高亮与一键复制",
        "策划一份 3 天京都小众旅行路线" to "完整结构化 Markdown 排版",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Minimalist vector emblem matching the adaptive icon
        Surface(
            shape = CircleShape,
            color = extras.cardBg,
            border = BorderStroke(1.dp, extras.hairlineBorder),
            modifier = Modifier.size(58.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                val midY = size.height / 2f
                drawLine(
                    color = EmeraldAccent,
                    start = Offset(2f, midY),
                    end = Offset(size.width - 2f, midY),
                    strokeWidth = 5f,
                    cap = StrokeCap.Round,
                )
                drawCircle(color = EmeraldAccent, radius = 7f, center = Offset(size.width / 2f, midY))
                drawCircle(color = Color(0xFF9CA3AF), radius = 5f, center = Offset(5f, midY))
                drawCircle(color = Color(0xFF9CA3AF), radius = 5f, center = Offset(size.width - 5f, midY))
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "今天想免费用点什么？",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "零 API Key 直连全网免费模型池 · 遇限流无感顺延切换",
            style = MaterialTheme.typography.bodySmall,
            color = extras.textMuted,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Live Studio Jump Pills
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = EmeraldSoftBg,
            ) {
                Text(
                    text = "对话 $chatOnline 通道",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldAccent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = extras.cardBg,
                border = BorderStroke(0.75.dp, extras.hairlineBorder),
                modifier = Modifier.clickable { onSwitchTab(WorkspaceTab.IMAGE) },
            ) {
                Text(
                    text = "生图 $imageOnline 通道 →",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = extras.cardBg,
                border = BorderStroke(0.75.dp, extras.hairlineBorder),
                modifier = Modifier.clickable { onSwitchTab(WorkspaceTab.VIDEO) },
            ) {
                Text(
                    text = "视频 $videoOnline 通道 →",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // 2x2 ChatGPT Suggestion Cards
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            starters.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { (title, sub) ->
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onPickPrompt(title) },
                            shape = RoundedCornerShape(16.dp),
                            color = extras.cardBg.copy(alpha = 0.72f),
                            border = BorderStroke(0.75.dp, extras.hairlineBorder),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extras.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
