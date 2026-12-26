package com.freeworkbench.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.GeneratedVideoItem
import com.freeworkbench.app.data.model.MediaJobStatus
import com.freeworkbench.app.data.model.VideoGenerationMode
import com.freeworkbench.app.data.model.VideoResolutionOption
import com.freeworkbench.app.ui.components.ChannelSwitchAxis
import com.freeworkbench.app.ui.components.QuickChannelSheet
import com.freeworkbench.app.ui.state.WorkbenchUiState
import com.freeworkbench.app.ui.theme.EmeraldAccent
import com.freeworkbench.app.ui.theme.EmeraldSoftBg
import com.freeworkbench.app.ui.theme.LocalWorkbenchColors
import com.freeworkbench.app.ui.theme.VioletSoftBg
import com.freeworkbench.app.ui.theme.VioletStudio
import com.freeworkbench.app.util.MediaSaver
import java.io.File

@Composable
fun VideoStudioScreen(
    state: WorkbenchUiState,
    onOpenDrawer: () -> Unit,
    onGenerate: (prompt: String, neg: String, mode: VideoGenerationMode, res: VideoResolutionOption, dur: Int, refImg: String?) -> Unit,
    onStop: () -> Unit,
    onImportSourceUri: (Uri) -> Unit,
    onClearSourceImage: () -> Unit,
    onSave: (GeneratedVideoItem) -> Unit,
    onDelete: (String) -> Unit,
    onPinChannel: (String?) -> Unit,
    onDiscover: () -> Unit,
    onToggleAutoTranslate: (Boolean) -> Unit,
    onCopyToast: (String) -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var prompt by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(VideoGenerationMode.TEXT_TO_VIDEO) }
    var resolution by rememberSaveable { mutableStateOf(VideoResolutionOption.LANDSCAPE) }
    var durationSec by rememberSaveable { mutableIntStateOf(2) }
    var showChannelSheet by remember { mutableStateOf(false) }

    LaunchedEffect(state.pendingVideoSourceImagePath) {
        if (!state.pendingVideoSourceImagePath.isNullOrBlank()) {
            mode = VideoGenerationMode.IMAGE_TO_VIDEO
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            onImportSourceUri(uri)
            mode = VideoGenerationMode.IMAGE_TO_VIDEO
        }
    }

    val onlineCount = state.onlineCountFor(ChannelModality.VIDEO)
    val enabledCount = state.enabledCountFor(ChannelModality.VIDEO)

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
                                .background(if (onlineCount > 0) VioletStudio else Color(0xFFF59E0B)),
                        )
                        Text(
                            text = "免 Key 生视频 · $onlineCount/$enabledCount",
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
            Spacer(modifier = Modifier.width(48.dp))
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "video_composer") {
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
                        // T2V vs I2V segmented toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VideoGenerationMode.entries.forEach { m ->
                                val selected = mode == m
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) VioletStudio else MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { mode = m },
                                ) {
                                    Text(
                                        text = m.label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    )
                                }
                            }
                        }

                        // Reference Image Picker for I2V
                        if (mode == VideoGenerationMode.IMAGE_TO_VIDEO) {
                            val refPath = state.pendingVideoSourceImagePath
                            if (!refPath.isNullOrBlank() && File(refPath).exists()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                ) {
                                    AsyncImage(
                                        model = File(refPath),
                                        contentDescription = "参考首帧",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    IconButton(
                                        onClick = onClearSourceImage,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.6f)),
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "移除参考图", tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { imagePicker.launch("image/*") },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("选择首帧参考图（或从生图工作台一键传入）")
                                }
                            }
                        } else if (state.settings.allowHybridVideoFallback) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = VioletSoftBg,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "已开启智能混合兜底：LTX-Video / CogVideoX / ModelScope 限流时，将自动先免费生成首帧并切换至 Wan2.1 / Wan2.2 图生视频",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VioletStudio,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                )
                            }
                        }

                        // Prompt box
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.65f))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            if (prompt.isEmpty()) {
                                Text(
                                    text = if (mode == VideoGenerationMode.TEXT_TO_VIDEO) {
                                        "用任意语言描述镜头与动作（如：一只橘猫在阳光草地上吃草，慢镜头特写；将自动转英文）"
                                    } else {
                                        "用任意语言描述让这张图动起来的效果（如：镜头缓慢推进，微风吹动发丝；将自动转英文）"
                                    },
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
                                maxLines = 4,
                                cursorBrush = SolidColor(VioletStudio),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        // Auto-translate toggle pill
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
                                        "自动多语言英译已开：任意语言自动润色为视频模型可懂英文镜头词"
                                    } else {
                                        "自动多语言英译已关（点击开启，避免中文直出跑题）"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (autoTranslate) EmeraldAccent else extras.textMuted,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        // Duration & Resolution Controls
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(2, 3, 4).forEach { sec ->
                                val selected = durationSec == sec
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) VioletStudio else MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
                                    modifier = Modifier.clickable { durationSec = sec },
                                ) {
                                    Text(
                                        text = "${sec}s",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            VideoResolutionOption.entries.forEach { res ->
                                val selected = resolution == res
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) EmeraldAccent else MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
                                    modifier = Modifier.clickable { resolution = res },
                                ) {
                                    Text(
                                        text = res.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }

                        val readyToRun = prompt.isNotBlank() &&
                            (mode == VideoGenerationMode.TEXT_TO_VIDEO || !state.pendingVideoSourceImagePath.isNullOrBlank())

                        Button(
                            onClick = {
                                if (state.isVideoBusy) {
                                    onStop()
                                } else {
                                    onGenerate(prompt, "", mode, resolution, durationSec, state.pendingVideoSourceImagePath)
                                }
                            },
                            enabled = state.isVideoBusy || readyToRun,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.isVideoBusy) Color(0xFFEF4444) else VioletStudio,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                imageVector = if (state.isVideoBusy) Icons.Rounded.Stop else Icons.Rounded.MovieCreation,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (state.isVideoBusy) "停止生成" else "免 Key 生成视频")
                        }
                    }
                }
            }

            if (state.videos.isEmpty()) {
                item(key = "empty_videos") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = extras.textMuted,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = "视频工作台准备就绪",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "支持任意语言输入并自动转英文镜头词，调度 LTX-Video / CogVideoX / ModelScope / Wan2.1 & Wan2.2 免费节点",
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.textMuted,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                }
            } else {
                items(state.videos, key = { it.id }) { item ->
                    GeneratedVideoCard(
                        item = item,
                        onSave = { onSave(item) },
                        onShare = {
                            if (item.localFilePath.isNotBlank()) {
                                MediaSaver.shareFile(context, File(item.localFilePath), "video/mp4")
                            }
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
            modality = ChannelModality.VIDEO,
            channels = state.channelsFor(ChannelModality.VIDEO),
            pinnedChannelId = state.pinnedVideoChannelId,
            nowMs = state.nowTickMs,
            isDiscovering = state.isDiscovering,
            onPinChannel = onPinChannel,
            onDiscover = onDiscover,
            onDismiss = { showChannelSheet = false },
        )
    }
}

@Composable
private fun GeneratedVideoCard(
    item: GeneratedVideoItem,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onCopyEnglishPrompt: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val extras = LocalWorkbenchColors.current
    val aspect = (item.width.toFloat() / item.height.toFloat()).coerceIn(0.8f, 1.85f)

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
                            .height(190.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(color = VioletStudio, strokeWidth = 2.6.dp)
                            Text(
                                text = "正在转换提示词并调度免 Key ZeroGPU 视频集群",
                                style = MaterialTheme.typography.bodySmall,
                                color = extras.textMuted,
                            )
                        }
                    }
                }
                MediaJobStatus.COMPLETED -> {
                    InlineVideoPlayer(
                        filePath = item.localFilePath,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(aspect)
                            .clip(RoundedCornerShape(14.dp)),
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
                            text = if (item.status == MediaJobStatus.CANCELLED) "已取消视频生成"
                            else "免费视频通道当前均处冷却或 ZeroGPU 配额繁忙，请稍后重试或在通道雷达中探测新 Space。",
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.textMuted,
                        )
                    }
                }
            }

            Text(
                text = "[${item.mode.label}] ${item.prompt}",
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (item.status == MediaJobStatus.COMPLETED) {
                        IconButton(onClick = onSave, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Download, contentDescription = "保存视频", tint = EmeraldAccent, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Share, contentDescription = "分享视频", tint = extras.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = extras.textMuted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun InlineVideoPlayer(
    filePath: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val player = remember(filePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(filePath))))
            repeatMode = Player.REPEAT_MODE_ONE
            prepare()
            playWhenReady = false
        }
    }

    DisposableEffect(player) {
        onDispose {
            player.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
            }
        },
        modifier = modifier.background(Color.Black),
    )
}
