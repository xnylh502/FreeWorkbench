package com.freeworkbench.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.freeworkbench.app.data.model.AspectRatioOption
import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.GeneratedImageItem
import com.freeworkbench.app.data.model.ImageStylePreset
import com.freeworkbench.app.data.model.MediaJobStatus
import com.freeworkbench.app.ui.components.ChannelSwitchAxis
import com.freeworkbench.app.ui.components.QuickChannelSheet
import com.freeworkbench.app.ui.state.WorkbenchUiState
import com.freeworkbench.app.ui.theme.EmeraldAccent
import com.freeworkbench.app.ui.theme.EmeraldSoftBg
import com.freeworkbench.app.ui.theme.LocalWorkbenchColors
import com.freeworkbench.app.ui.theme.VioletStudio
import com.freeworkbench.app.util.MediaSaver
import java.io.File

@Composable
fun ImageStudioScreen(
    state: WorkbenchUiState,
    onOpenDrawer: () -> Unit,
    onGenerate: (prompt: String, neg: String, ratio: AspectRatioOption, style: ImageStylePreset, excludeIds: Set<String>) -> Unit,
    onStop: () -> Unit,
    onSave: (GeneratedImageItem) -> Unit,
    onDelete: (String) -> Unit,
    onSendToVideo: (String) -> Unit,
    onPinChannel: (String?) -> Unit,
    onDiscover: () -> Unit,
    onToggleAutoTranslate: (Boolean) -> Unit,
    onCopyToast: (String) -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var prompt by rememberSaveable { mutableStateOf("") }
    var negativePrompt by rememberSaveable { mutableStateOf("") }
    var showNegative by rememberSaveable { mutableStateOf(false) }
    var selectedRatio by rememberSaveable { mutableStateOf(AspectRatioOption.SQUARE) }
    var selectedStyle by rememberSaveable { mutableStateOf(ImageStylePreset.CINEMATIC) }
    var showChannelSheet by remember { mutableStateOf(false) }
    var fullscreenImage by remember { mutableStateOf<GeneratedImageItem?>(null) }

    val onlineCount = state.onlineCountFor(ChannelModality.IMAGE)
    val enabledCount = state.enabledCountFor(ChannelModality.IMAGE)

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
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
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
                            text = "免 Key 生图 · $onlineCount/$enabledCount",
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = extras.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            IconButton(onClick = { showNegative = !showNegative }) {
                Icon(
                    Icons.Rounded.Tune,
                    contentDescription = "反向提示词",
                    tint = if (showNegative) EmeraldAccent else MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Studio Prompt Composer Card
            item(key = "composer") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = extras.cardBg,
                    border = BorderStroke(0.75.dp, extras.hairlineBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.65f))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            if (prompt.isEmpty()) {
                                Text(
                                    text = "输入画面描述（中英文均可，例如：雨夜东京街头的一只宇航员橘猫，赛博霓虹倒影）",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = extras.textMuted,
                                )
                            }
                            BasicTextField(
                                value = prompt,
                                onValueChange = { prompt = it },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                minLines = 2,
                                maxLines = 5,
                                cursorBrush = SolidColor(EmeraldAccent),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        AnimatedVisibility(visible = showNegative) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.5f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                if (negativePrompt.isEmpty()) {
                                    Text(
                                        text = "可选反向提示词（如：blurry, low quality, watermark）",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extras.textMuted,
                                    )
                                }
                                BasicTextField(
                                    value = negativePrompt,
                                    onValueChange = { negativePrompt = it },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    maxLines = 2,
                                    cursorBrush = SolidColor(EmeraldAccent),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        // Auto-translate multi-language prompt toggle pill
                        val autoTranslate = state.settings.autoTranslateMediaPrompts
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (autoTranslate) EmeraldSoftBg else MaterialTheme.colorScheme.background.copy(alpha = 0.5f),
                            border = BorderStroke(0.75.dp, if (autoTranslate) EmeraldAccent.copy(alpha = 0.5f) else extras.hairlineBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleAutoTranslate(!autoTranslate) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Translate,
                                    contentDescription = null,
                                    tint = if (autoTranslate) EmeraldAccent else extras.textMuted,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = if (autoTranslate) {
                                        "自动多语言英译已开：中/日/韩等任意语言自动转为模型可懂英文画面词"
                                    } else {
                                        "自动多语言英译已关（点击开启，避免中文直出跑题）"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (autoTranslate) EmeraldAccent else extras.textMuted,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        // Style Presets
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ImageStylePreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = selectedStyle == preset,
                                    onClick = { selectedStyle = preset },
                                    label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }

                        // Aspect Ratios + Generate CTA
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                AspectRatioOption.entries.forEach { ratio ->
                                    val selected = selectedRatio == ratio
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (selected) EmeraldAccent else MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
                                        border = BorderStroke(0.75.dp, if (selected) EmeraldAccent else extras.hairlineBorder),
                                        modifier = Modifier.clickable { selectedRatio = ratio },
                                    ) {
                                        Text(
                                            text = ratio.label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    if (state.isImageBusy) {
                                        onStop()
                                    } else {
                                        onGenerate(prompt, negativePrompt, selectedRatio, selectedStyle, emptySet())
                                    }
                                },
                                enabled = state.isImageBusy || prompt.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (state.isImageBusy) Color(0xFFEF4444) else EmeraldAccent,
                                    contentColor = Color.White,
                                ),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(
                                    imageVector = if (state.isImageBusy) Icons.Rounded.Stop else Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(if (state.isImageBusy) "停止" else "免Key生成")
                            }
                        }
                    }
                }
            }

            if (state.images.isEmpty()) {
                item(key = "empty_gallery") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
                            tint = extras.textMuted,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = "生图画廊暂为空",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "输入任意语言描述，工作台将自动转为英文视觉词，并顺延调度 Pollinations / FLUX.1 / SDXL / AI Horde 免费通道",
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.textMuted,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                }
            } else {
                items(state.images, key = { it.id }) { item ->
                    GeneratedImageCard(
                        item = item,
                        isBusy = state.isImageBusy,
                        onOpenFullscreen = { fullscreenImage = item },
                        onSave = { onSave(item) },
                        onShare = {
                            if (item.localFilePath.isNotBlank()) {
                                MediaSaver.shareFile(context, File(item.localFilePath), "image/*")
                            }
                        },
                        onRetryNextChannel = {
                            val exclude = item.switchAxis.lastOrNull()?.channelId?.let { setOf(it) } ?: emptySet()
                            onGenerate(item.prompt, item.negativePrompt, selectedRatio, ImageStylePreset.NONE, exclude)
                        },
                        onSendToVideo = {
                            if (item.localFilePath.isNotBlank()) onSendToVideo(item.localFilePath)
                        },
                        onCopyEnglishPrompt = { en ->
                            clipboard.setText(AnnotatedString(en))
                            onCopyToast("已复制英译提示词")
                        },
                        onDelete = { onDelete(item.id) },
                    )
                }
            }
        }
    }

    if (showChannelSheet) {
        QuickChannelSheet(
            modality = ChannelModality.IMAGE,
            channels = state.channelsFor(ChannelModality.IMAGE),
            pinnedChannelId = state.pinnedImageChannelId,
            nowMs = state.nowTickMs,
            isDiscovering = state.isDiscovering,
            onPinChannel = onPinChannel,
            onDiscover = onDiscover,
            onDismiss = { showChannelSheet = false },
        )
    }

    fullscreenImage?.let { img ->
        Dialog(
            onDismissRequest = { fullscreenImage = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { fullscreenImage = null },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = File(img.localFilePath),
                    contentDescription = img.prompt,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                )
                IconButton(
                    onClick = { fullscreenImage = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f)),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun GeneratedImageCard(
    item: GeneratedImageItem,
    isBusy: Boolean,
    onOpenFullscreen: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onRetryNextChannel: () -> Unit,
    onSendToVideo: () -> Unit,
    onCopyEnglishPrompt: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    val aspect = (item.width.toFloat() / item.height.toFloat()).coerceIn(0.6f, 1.85f)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = extras.cardBg,
        border = BorderStroke(0.75.dp, extras.hairlineBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Live Channel Switch Axis with Exact Model ID
            if (item.switchAxis.isNotEmpty()) {
                ChannelSwitchAxis(
                    hops = item.switchAxis,
                    alwaysShowRail = item.status == MediaJobStatus.GENERATING || item.switchAxis.size > 1,
                )
            }

            when (item.status) {
                MediaJobStatus.GENERATING -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(color = EmeraldAccent, strokeWidth = 2.6.dp)
                            Text(
                                text = "正在转换提示词并调度免 Key 生图通道",
                                style = MaterialTheme.typography.bodySmall,
                                color = extras.textMuted,
                            )
                        }
                    }
                }
                MediaJobStatus.COMPLETED -> {
                    AsyncImage(
                        model = File(item.localFilePath),
                        contentDescription = item.prompt,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(aspect)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenFullscreen),
                    )
                }
                MediaJobStatus.EXHAUSTED, MediaJobStatus.CANCELLED -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.5f))
                            .padding(14.dp),
                    ) {
                        Text(
                            text = if (item.status == MediaJobStatus.CANCELLED) "已取消本次生图任务"
                            else "全部生图通道暂处限流或排队繁忙，点击下方可重试下一通道。",
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.textMuted,
                        )
                    }
                }
            }

            Text(
                text = item.prompt,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (item.translatedPrompt.isNotBlank() && item.translatedPrompt != item.prompt) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCopyEnglishPrompt(item.translatedPrompt) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Translate,
                            contentDescription = null,
                            tint = EmeraldAccent,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = item.translatedPrompt,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = extras.textMuted,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制英文提示词",
                            tint = extras.textMuted,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (item.status == MediaJobStatus.COMPLETED) {
                        IconButton(onClick = onSave, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Download, contentDescription = "保存相册", tint = EmeraldAccent, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Share, contentDescription = "分享", tint = extras.textMuted, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onSendToVideo, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.MovieCreation, contentDescription = "图生视频", tint = VioletStudio, modifier = Modifier.size(19.dp))
                        }
                    }
                    IconButton(onClick = onRetryNextChannel, enabled = !isBusy, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = "换下个生图模型重试", tint = extras.textMuted, modifier = Modifier.size(19.dp))
                    }
                }

                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = extras.textMuted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
