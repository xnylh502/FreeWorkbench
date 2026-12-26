package com.freeworkbench.app.ui.state

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.freeworkbench.app.data.model.AppSettings
import com.freeworkbench.app.data.model.AspectRatioOption
import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.ChatConversation
import com.freeworkbench.app.data.model.ChatMessage
import com.freeworkbench.app.data.model.CustomChannelSource
import com.freeworkbench.app.data.model.CustomSourceKind
import com.freeworkbench.app.data.model.DiscoverySummary
import com.freeworkbench.app.data.model.FreeChannel
import com.freeworkbench.app.data.model.GeneratedImageItem
import com.freeworkbench.app.data.model.GeneratedVideoItem
import com.freeworkbench.app.data.model.ImageStylePreset
import com.freeworkbench.app.data.model.MediaJobStatus
import com.freeworkbench.app.data.model.MessageRole
import com.freeworkbench.app.data.model.MessageStatus
import com.freeworkbench.app.data.model.RoutingStrategy
import com.freeworkbench.app.data.model.SwitchHop
import com.freeworkbench.app.data.model.ThemeMode
import com.freeworkbench.app.data.model.VideoGenerationMode
import com.freeworkbench.app.data.model.VideoResolutionOption
import com.freeworkbench.app.data.model.WorkbenchSnapshot
import com.freeworkbench.app.data.network.ChannelCatalog
import com.freeworkbench.app.data.network.ChannelDiscoveryEngine
import com.freeworkbench.app.data.network.ChannelRouterEngine
import com.freeworkbench.app.data.network.PromptTranslatorEngine
import com.freeworkbench.app.data.network.RoutedResult
import com.freeworkbench.app.data.storage.WorkbenchRepository
import com.freeworkbench.app.util.MediaSaver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class WorkspaceTab(val label: String) {
    CHAT("自由对话"),
    IMAGE("免Key生图"),
    VIDEO("免Key视频"),
    RADAR("通道雷达"),
}

data class WorkbenchUiState(
    val activeTab: WorkspaceTab = WorkspaceTab.CHAT,
    val conversations: List<ChatConversation> = emptyList(),
    val activeConversationId: String = "",
    val images: List<GeneratedImageItem> = emptyList(),
    val videos: List<GeneratedVideoItem> = emptyList(),
    val channels: List<FreeChannel> = ChannelCatalog.builtInSeedChannels(),
    val customSources: List<CustomChannelSource> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val lastDiscovery: DiscoverySummary = DiscoverySummary(),
    val isDiscovering: Boolean = false,
    val isChatBusy: Boolean = false,
    val isImageBusy: Boolean = false,
    val isVideoBusy: Boolean = false,
    val pinnedImageChannelId: String? = null,
    val pinnedVideoChannelId: String? = null,
    val pendingVideoSourceImagePath: String? = null,
    val nowTickMs: Long = System.currentTimeMillis(),
    val toastMessage: String? = null,
) {
    val activeConversation: ChatConversation?
        get() = conversations.firstOrNull { it.id == activeConversationId } ?: conversations.firstOrNull()

    fun channelsFor(modality: ChannelModality): List<FreeChannel> =
        channels.filter { it.modality == modality }.sortedBy { it.priority }

    fun onlineCountFor(modality: ChannelModality): Int =
        channels.count { it.modality == modality && it.enabled && !it.isCoolingDown(nowTickMs) }

    fun enabledCountFor(modality: ChannelModality): Int =
        channels.count { it.modality == modality && it.enabled }
}

class WorkbenchViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = WorkbenchRepository(application.applicationContext)
    private val discoveryEngine = ChannelDiscoveryEngine()
    private val router = ChannelRouterEngine()
    private val promptTranslator = PromptTranslatorEngine(router)

    private val _uiState = MutableStateFlow(WorkbenchUiState())
    val uiState: StateFlow<WorkbenchUiState> = _uiState.asStateFlow()

    private var chatJob: Job? = null
    private var imageJob: Job? = null
    private var videoJob: Job? = null
    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            val loaded = repo.load()
            val mergedChannels = ChannelDiscoveryEngine.mergeChannels(
                existing = ChannelCatalog.builtInSeedChannels(),
                incoming = loaded.channels,
            )
            val conversations = loaded.conversations.ifEmpty {
                listOf(ChatConversation(id = newId("conv"), title = "新对话"))
            }
            _uiState.update {
                it.copy(
                    conversations = conversations,
                    activeConversationId = conversations.first().id,
                    images = loaded.images,
                    videos = loaded.videos,
                    channels = mergedChannels,
                    customSources = loaded.customSources,
                    settings = loaded.settings,
                    lastDiscovery = loaded.lastDiscovery,
                )
            }
            if (loaded.settings.autoDiscoverOnLaunch) {
                discoverChannels(silent = true)
            }
        }

        // Live 1-second ticker so cooldown countdowns animate accurately in real time
        viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                _uiState.update { it.copy(nowTickMs = System.currentTimeMillis()) }
            }
        }
    }

    private fun schedulePersist() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(350L)
            val s = _uiState.value
            repo.save(
                WorkbenchSnapshot(
                    conversations = s.conversations,
                    images = s.images,
                    videos = s.videos,
                    channels = s.channels,
                    customSources = s.customSources,
                    settings = s.settings,
                    lastDiscovery = s.lastDiscovery,
                ),
            )
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    fun selectTab(tab: WorkspaceTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    // ==================== CONVERSATION MANAGEMENT ====================

    fun newConversation() {
        val current = _uiState.value.activeConversation
        if (current != null && current.messages.isEmpty()) {
            _uiState.update { it.copy(activeTab = WorkspaceTab.CHAT) }
            return
        }
        val conv = ChatConversation(id = newId("conv"), title = "新对话")
        _uiState.update {
            it.copy(
                conversations = listOf(conv) + it.conversations,
                activeConversationId = conv.id,
                activeTab = WorkspaceTab.CHAT,
            )
        }
        schedulePersist()
    }

    fun selectConversation(id: String) {
        _uiState.update { it.copy(activeConversationId = id, activeTab = WorkspaceTab.CHAT) }
    }

    fun deleteConversation(id: String) {
        _uiState.update { state ->
            val remaining = state.conversations.filterNot { it.id == id }
            val nextList = remaining.ifEmpty { listOf(ChatConversation(id = newId("conv"), title = "新对话")) }
            val nextActive = if (state.activeConversationId == id) nextList.first().id else state.activeConversationId
            state.copy(conversations = nextList, activeConversationId = nextActive)
        }
        schedulePersist()
    }

    fun pinChatChannel(channelId: String?) {
        val activeId = _uiState.value.activeConversation?.id ?: return
        _uiState.update { state ->
            state.copy(
                conversations = state.conversations.map { conv ->
                    if (conv.id == activeId) conv.copy(pinnedChannelId = channelId) else conv
                },
            )
        }
        schedulePersist()
    }

    fun pinImageChannel(channelId: String?) {
        _uiState.update { it.copy(pinnedImageChannelId = channelId) }
    }

    fun pinVideoChannel(channelId: String?) {
        _uiState.update { it.copy(pinnedVideoChannelId = channelId) }
    }

    fun stopChatGeneration() {
        chatJob?.cancel()
        chatJob = null
        val convId = _uiState.value.activeConversation?.id ?: return
        updateConversation(convId) { conv ->
            val updated = conv.messages.mapIndexed { idx, msg ->
                if (idx == conv.messages.lastIndex && msg.role == MessageRole.ASSISTANT && (msg.status == MessageStatus.SENDING || msg.status == MessageStatus.STREAMING)) {
                    msg.copy(status = MessageStatus.CANCELLED)
                } else msg
            }
            conv.copy(messages = updated)
        }
        _uiState.update { it.copy(isChatBusy = false) }
        schedulePersist()
    }

    fun sendChatMessage(rawInput: String) {
        val prompt = rawInput.trim()
        if (prompt.isEmpty() || _uiState.value.isChatBusy) return

        val conv = _uiState.value.activeConversation ?: ChatConversation(id = newId("conv")).also { created ->
            _uiState.update { it.copy(conversations = listOf(created) + it.conversations, activeConversationId = created.id) }
        }

        val userMsg = ChatMessage(
            id = newId("msg"),
            role = MessageRole.USER,
            content = prompt,
        )
        val assistantMsgId = newId("msg")
        val assistantPlaceholder = ChatMessage(
            id = assistantMsgId,
            role = MessageRole.ASSISTANT,
            content = "",
            status = MessageStatus.SENDING,
        )

        val autoTitle = if (conv.messages.isEmpty()) prompt.replace('\n', ' ').take(22) else conv.title
        val updatedMessages = conv.messages + userMsg + assistantPlaceholder

        updateConversation(conv.id) {
            it.copy(
                title = autoTitle,
                messages = updatedMessages,
                updatedAtMs = System.currentTimeMillis(),
            )
        }

        launchChatRouting(
            convId = conv.id,
            assistantMsgId = assistantMsgId,
            historyForApi = (conv.messages + userMsg).takeLast(_uiState.value.settings.maxContextMessages),
            pinnedChannelId = conv.pinnedChannelId,
            excludeChannelIds = emptySet(),
        )
    }

    fun regenerateAssistantMessage(messageId: String, avoidPreviousChannel: Boolean = true) {
        if (_uiState.value.isChatBusy) return
        val conv = _uiState.value.activeConversation ?: return
        val targetIndex = conv.messages.indexOfFirst { it.id == messageId }
        if (targetIndex <= 0) return

        val prevMsg = conv.messages[targetIndex]
        val excludeIds = if (avoidPreviousChannel) {
            prevMsg.switchAxis.lastOrNull()?.channelId?.let { setOf(it) } ?: emptySet()
        } else emptySet()

        val historyBefore = conv.messages.take(targetIndex).filter { it.content.isNotBlank() }
        updateMessage(conv.id, messageId) {
            it.copy(content = "", status = MessageStatus.SENDING, switchAxis = emptyList(), finalModelId = "", finalProviderName = "")
        }

        launchChatRouting(
            convId = conv.id,
            assistantMsgId = messageId,
            historyForApi = historyBefore.takeLast(_uiState.value.settings.maxContextMessages),
            pinnedChannelId = if (avoidPreviousChannel) null else conv.pinnedChannelId,
            excludeChannelIds = excludeIds,
        )
    }

    private fun launchChatRouting(
        convId: String,
        assistantMsgId: String,
        historyForApi: List<ChatMessage>,
        pinnedChannelId: String?,
        excludeChannelIds: Set<String>,
    ) {
        chatJob?.cancel()
        _uiState.update { it.copy(isChatBusy = true) }

        chatJob = viewModelScope.launch {
            val streamBuffer = StringBuilder()
            try {
                val state = _uiState.value
                val systemPrompt = state.activeConversation?.systemPrompt?.ifBlank { state.settings.defaultSystemPrompt }
                    ?: state.settings.defaultSystemPrompt

                val routed = router.routeChat(
                    channels = state.channels,
                    strategy = state.settings.routingStrategy,
                    pinnedChannelId = pinnedChannelId,
                    excludeChannelIds = excludeChannelIds,
                    history = historyForApi,
                    systemPrompt = systemPrompt,
                    onAxisUpdated = { hops ->
                        updateMessage(convId, assistantMsgId) { msg ->
                            msg.copy(
                                switchAxis = hops,
                                finalModelId = hops.lastOrNull()?.modelId ?: msg.finalModelId,
                                finalProviderName = hops.lastOrNull()?.providerName ?: msg.finalProviderName,
                            )
                        }
                    },
                    onStreamReset = {
                        streamBuffer.clear()
                        updateMessage(convId, assistantMsgId) { msg ->
                            msg.copy(content = "", status = MessageStatus.SENDING)
                        }
                    },
                    onStreamDelta = { delta ->
                        streamBuffer.append(delta)
                        val textNow = streamBuffer.toString()
                        updateMessage(convId, assistantMsgId) { msg ->
                            msg.copy(content = textNow, status = MessageStatus.STREAMING)
                        }
                    },
                    onChannelStateChanged = ::mutateChannel,
                )

                when (routed) {
                    is RoutedResult.Success -> {
                        updateMessage(convId, assistantMsgId) { msg ->
                            msg.copy(
                                content = routed.value.fullText,
                                status = MessageStatus.COMPLETED,
                                finalModelId = routed.resolvedModelId,
                                finalProviderName = routed.winningChannel.providerDisplayName,
                                switchAxis = routed.switchAxis,
                            )
                        }
                    }
                    is RoutedResult.Exhausted -> {
                        updateMessage(convId, assistantMsgId) { msg ->
                            msg.copy(
                                content = routed.summaryMessage,
                                status = MessageStatus.EXHAUSTED,
                                switchAxis = routed.switchAxis,
                            )
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Handled gracefully by stopChatGeneration()
            } finally {
                _uiState.update { it.copy(isChatBusy = false) }
                schedulePersist()
            }
        }
    }

    // ==================== IMAGE STUDIO ====================

    fun generateImage(
        rawPrompt: String,
        negativePrompt: String,
        ratio: AspectRatioOption,
        style: ImageStylePreset,
        excludeIds: Set<String> = emptySet(),
    ) {
        val cleanPrompt = rawPrompt.trim()
        if (cleanPrompt.isEmpty() || _uiState.value.isImageBusy) return

        val jobId = newId("img")
        val item = GeneratedImageItem(
            id = jobId,
            prompt = cleanPrompt,
            negativePrompt = negativePrompt.trim(),
            styleLabel = style.label,
            width = ratio.width,
            height = ratio.height,
            status = MediaJobStatus.GENERATING,
        )

        _uiState.update { it.copy(images = listOf(item) + it.images, isImageBusy = true) }

        imageJob?.cancel()
        imageJob = viewModelScope.launch {
            try {
                val state = _uiState.value
                var prefixHops = emptyList<SwitchHop>()
                val baseEnglishPrompt = if (state.settings.autoTranslateMediaPrompts) {
                    val tr = promptTranslator.translateForMedia(
                        rawPrompt = cleanPrompt,
                        targetModality = ChannelModality.IMAGE,
                        chatChannels = state.channels,
                        onHopUpdated = { hop ->
                            updateImageItem(jobId) {
                                it.copy(
                                    switchAxis = listOf(hop),
                                    finalModelId = hop.modelId,
                                    finalProviderName = hop.providerName,
                                )
                            }
                        },
                        onChannelStateChanged = ::mutateChannel,
                    )
                    if (tr.translatorHop != null) {
                        prefixHops = listOf(tr.translatorHop)
                    }
                    tr.englishPrompt
                } else {
                    cleanPrompt
                }

                val finalPrompt = if (style.promptSuffix.isNotBlank()) {
                    "$baseEnglishPrompt, ${style.promptSuffix}"
                } else {
                    baseEnglishPrompt
                }
                val finalNeg = if (state.settings.autoTranslateMediaPrompts) {
                    promptTranslator.translateNegativePromptIfNeeded(negativePrompt.trim())
                } else {
                    negativePrompt.trim()
                }

                if (finalPrompt != cleanPrompt) {
                    updateImageItem(jobId) { it.copy(translatedPrompt = finalPrompt) }
                }

                val latestState = _uiState.value
                val routed = router.routeImage(
                    channels = latestState.channels,
                    strategy = latestState.settings.routingStrategy,
                    pinnedChannelId = if (excludeIds.isEmpty()) latestState.pinnedImageChannelId else null,
                    excludeChannelIds = excludeIds,
                    prompt = finalPrompt,
                    negativePrompt = finalNeg,
                    width = ratio.width,
                    height = ratio.height,
                    newOutputFile = { repo.newMediaFile("img", "jpg") },
                    onAxisUpdated = { hops ->
                        val mergedAxis = prefixHops + hops
                        updateImageItem(jobId) {
                            it.copy(
                                switchAxis = mergedAxis,
                                finalModelId = mergedAxis.lastOrNull()?.modelId ?: it.finalModelId,
                                finalProviderName = mergedAxis.lastOrNull()?.providerName ?: it.finalProviderName,
                            )
                        }
                    },
                    onChannelStateChanged = ::mutateChannel,
                )

                when (routed) {
                    is RoutedResult.Success -> {
                        updateImageItem(jobId) {
                            it.copy(
                                localFilePath = routed.value.localFilePath,
                                remoteUrl = routed.value.remoteUrl,
                                status = MediaJobStatus.COMPLETED,
                                finalModelId = routed.resolvedModelId,
                                finalProviderName = routed.winningChannel.providerDisplayName,
                                switchAxis = prefixHops + routed.switchAxis,
                            )
                        }
                    }
                    is RoutedResult.Exhausted -> {
                        updateImageItem(jobId) {
                            it.copy(status = MediaJobStatus.EXHAUSTED, switchAxis = prefixHops + routed.switchAxis)
                        }
                    }
                }
            } catch (_: CancellationException) {
                updateImageItem(jobId) { it.copy(status = MediaJobStatus.CANCELLED) }
            } finally {
                _uiState.update { it.copy(isImageBusy = false) }
                schedulePersist()
            }
        }
    }

    fun stopImageGeneration() {
        imageJob?.cancel()
        imageJob = null
        _uiState.update { it.copy(isImageBusy = false) }
    }

    fun deleteImageItem(id: String) {
        val target = _uiState.value.images.firstOrNull { it.id == id }
        target?.localFilePath?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
        _uiState.update { it.copy(images = it.images.filterNot { img -> img.id == id }) }
        schedulePersist()
    }

    fun saveImageToGallery(item: GeneratedImageItem) {
        viewModelScope.launch {
            val res = MediaSaver.saveImageToGallery(getApplication(), File(item.localFilePath))
            showToast(res.getOrElse { "保存失败: ${it.message}" })
        }
    }

    fun sendImageToVideoStudio(imagePath: String) {
        _uiState.update {
            it.copy(
                pendingVideoSourceImagePath = imagePath,
                activeTab = WorkspaceTab.VIDEO,
                toastMessage = "已载入参考图，可直接在图生视频中使用",
            )
        }
    }

    // ==================== VIDEO STUDIO ====================

    fun importVideoSourceUri(uri: Uri) {
        viewModelScope.launch {
            val dest = repo.newMediaFile("ref", "png")
            val res = MediaSaver.copyUriToFile(getApplication(), uri, dest)
            res.onSuccess { file ->
                _uiState.update { it.copy(pendingVideoSourceImagePath = file.absolutePath) }
            }.onFailure {
                showToast("读取参考图失败: ${it.message}")
            }
        }
    }

    fun clearPendingVideoSourceImage() {
        _uiState.update { it.copy(pendingVideoSourceImagePath = null) }
    }

    fun generateVideo(
        rawPrompt: String,
        negativePrompt: String,
        mode: VideoGenerationMode,
        resolution: VideoResolutionOption,
        durationSec: Int,
        sourceImagePath: String?,
    ) {
        val cleanPrompt = rawPrompt.trim()
        if (cleanPrompt.isEmpty() || _uiState.value.isVideoBusy) return

        val jobId = newId("vid")
        val item = GeneratedVideoItem(
            id = jobId,
            prompt = cleanPrompt,
            negativePrompt = negativePrompt.trim(),
            mode = mode,
            sourceImagePath = sourceImagePath.orEmpty(),
            width = resolution.width,
            height = resolution.height,
            durationSec = durationSec,
            status = MediaJobStatus.GENERATING,
        )

        _uiState.update { it.copy(videos = listOf(item) + it.videos, isVideoBusy = true) }

        videoJob?.cancel()
        videoJob = viewModelScope.launch {
            try {
                val state = _uiState.value
                var prefixHops = emptyList<SwitchHop>()
                val finalPrompt = if (state.settings.autoTranslateMediaPrompts) {
                    val tr = promptTranslator.translateForMedia(
                        rawPrompt = cleanPrompt,
                        targetModality = ChannelModality.VIDEO,
                        isImageToVideo = mode == VideoGenerationMode.IMAGE_TO_VIDEO,
                        chatChannels = state.channels,
                        onHopUpdated = { hop ->
                            updateVideoItem(jobId) {
                                it.copy(
                                    switchAxis = listOf(hop),
                                    finalModelId = hop.modelId,
                                    finalProviderName = hop.providerName,
                                )
                            }
                        },
                        onChannelStateChanged = ::mutateChannel,
                    )
                    if (tr.translatorHop != null) {
                        prefixHops = listOf(tr.translatorHop)
                    }
                    tr.englishPrompt
                } else {
                    cleanPrompt
                }

                val finalNeg = if (state.settings.autoTranslateMediaPrompts) {
                    promptTranslator.translateNegativePromptIfNeeded(negativePrompt.trim())
                } else {
                    negativePrompt.trim()
                }

                if (finalPrompt != cleanPrompt) {
                    updateVideoItem(jobId) { it.copy(translatedPrompt = finalPrompt) }
                }

                val latestState = _uiState.value
                val refFile = sourceImagePath?.takeIf { it.isNotBlank() }?.let { File(it) }
                val routed = router.routeVideo(
                    channels = latestState.channels,
                    strategy = latestState.settings.routingStrategy,
                    pinnedChannelId = latestState.pinnedVideoChannelId,
                    mode = mode,
                    prompt = finalPrompt,
                    negativePrompt = finalNeg,
                    width = resolution.width,
                    height = resolution.height,
                    durationSec = durationSec,
                    sourceImageFile = refFile,
                    allowHybridFallback = latestState.settings.allowHybridVideoFallback,
                    newImageFile = { repo.newMediaFile("kf", "jpg") },
                    newVideoFile = { repo.newMediaFile("vid", "mp4") },
                    onAxisUpdated = { hops ->
                        val mergedAxis = prefixHops + hops
                        updateVideoItem(jobId) {
                            it.copy(
                                switchAxis = mergedAxis,
                                finalModelId = mergedAxis.lastOrNull()?.modelId ?: it.finalModelId,
                                finalProviderName = mergedAxis.lastOrNull()?.providerName ?: it.finalProviderName,
                            )
                        }
                    },
                    onChannelStateChanged = ::mutateChannel,
                )

                when (routed) {
                    is RoutedResult.Success -> {
                        updateVideoItem(jobId) {
                            it.copy(
                                localFilePath = routed.value.localFilePath,
                                remoteUrl = routed.value.remoteUrl,
                                status = MediaJobStatus.COMPLETED,
                                finalModelId = routed.resolvedModelId,
                                finalProviderName = routed.winningChannel.providerDisplayName,
                                switchAxis = prefixHops + routed.switchAxis,
                            )
                        }
                    }
                    is RoutedResult.Exhausted -> {
                        updateVideoItem(jobId) {
                            it.copy(status = MediaJobStatus.EXHAUSTED, switchAxis = prefixHops + routed.switchAxis)
                        }
                    }
                }
            } catch (_: CancellationException) {
                updateVideoItem(jobId) { it.copy(status = MediaJobStatus.CANCELLED) }
            } finally {
                _uiState.update { it.copy(isVideoBusy = false) }
                schedulePersist()
            }
        }
    }

    fun stopVideoGeneration() {
        videoJob?.cancel()
        videoJob = null
        _uiState.update { it.copy(isVideoBusy = false) }
    }

    fun deleteVideoItem(id: String) {
        val target = _uiState.value.videos.firstOrNull { it.id == id }
        target?.localFilePath?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
        _uiState.update { it.copy(videos = it.videos.filterNot { v -> v.id == id }) }
        schedulePersist()
    }

    fun saveVideoToGallery(item: GeneratedVideoItem) {
        viewModelScope.launch {
            val res = MediaSaver.saveVideoToGallery(getApplication(), File(item.localFilePath))
            showToast(res.getOrElse { "保存失败: ${it.message}" })
        }
    }

    // ==================== CHANNEL DISCOVERY & MANAGEMENT ====================

    fun discoverChannels(silent: Boolean = false) {
        if (_uiState.value.isDiscovering) return
        _uiState.update { it.copy(isDiscovering = true) }

        viewModelScope.launch {
            try {
                val state = _uiState.value
                val output = discoveryEngine.discoverAll(
                    existingChannels = state.channels,
                    customSources = state.customSources,
                    includeTinyModels = state.settings.includeTinyModels,
                )
                _uiState.update {
                    it.copy(
                        channels = output.mergedChannels,
                        lastDiscovery = output.summary,
                        isDiscovering = false,
                        toastMessage = if (silent) it.toastMessage else {
                            val totalNew = output.summary.chatAdded + output.summary.imageAdded + output.summary.videoAdded
                            "探测完成：当前 ${output.summary.totalOnline} 个可用通道（新增 $totalNew 个）"
                        },
                    )
                }
                schedulePersist()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isDiscovering = false,
                        toastMessage = if (silent) it.toastMessage else "通道探测遇到网络波动：${e.message?.take(40)}",
                    )
                }
            }
        }
    }

    fun toggleChannelEnabled(channelId: String) {
        mutateChannel(channelId) { it.copy(enabled = !it.enabled) }
        schedulePersist()
    }

    fun resetChannelCooldown(channelId: String) {
        mutateChannel(channelId) { it.copy(cooldownUntilMs = 0L, lastFailureReason = "") }
        schedulePersist()
    }

    fun resetAllCooldowns() {
        _uiState.update { state ->
            state.copy(
                channels = state.channels.map { it.copy(cooldownUntilMs = 0L, lastFailureReason = "") },
                toastMessage = "已重置全部通道冷却状态",
            )
        }
        schedulePersist()
    }

    fun boostChannelPriority(channelId: String) {
        _uiState.update { state ->
            val target = state.channels.firstOrNull { it.id == channelId } ?: return@update state
            val minPriority = state.channels.filter { it.modality == target.modality }.minOfOrNull { it.priority } ?: 10
            val next = state.channels.map {
                if (it.id == channelId) it.copy(priority = (minPriority - 5).coerceAtLeast(1)) else it
            }
            state.copy(channels = next, toastMessage = "已将 ${target.modelId} 设为优先起点")
        }
        schedulePersist()
    }

    fun addCustomSource(
        name: String,
        kind: CustomSourceKind,
        url: String,
        modality: ChannelModality,
        optionalModelId: String,
    ) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val source = CustomChannelSource(
            id = newId("src"),
            name = name.trim().ifBlank { cleanUrl.take(20) },
            kind = kind,
            url = cleanUrl,
            modality = modality,
            optionalModelId = optionalModelId.trim(),
        )
        _uiState.update { it.copy(customSources = listOf(source) + it.customSources) }
        schedulePersist()
        discoverChannels(silent = false)
    }

    fun removeCustomSource(sourceId: String) {
        _uiState.update { state ->
            state.copy(
                customSources = state.customSources.filterNot { it.id == sourceId },
                channels = state.channels.filterNot { it.id.contains(sourceId) },
            )
        }
        schedulePersist()
    }

    // ==================== SETTINGS ====================

    fun updateThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(settings = it.settings.copy(themeMode = mode)) }
        schedulePersist()
    }

    fun updateRoutingStrategy(strategy: RoutingStrategy) {
        _uiState.update { it.copy(settings = it.settings.copy(routingStrategy = strategy)) }
        schedulePersist()
    }

    fun updateDefaultSystemPrompt(prompt: String) {
        _uiState.update { it.copy(settings = it.settings.copy(defaultSystemPrompt = prompt)) }
        schedulePersist()
    }

    fun toggleHybridVideoFallback(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(allowHybridVideoFallback = enabled)) }
        schedulePersist()
    }

    fun toggleIncludeTinyModels(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(includeTinyModels = enabled)) }
        schedulePersist()
    }

    fun toggleAutoTranslateMediaPrompts(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(autoTranslateMediaPrompts = enabled)) }
        schedulePersist()
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val s = _uiState.value
                    val payload = repo.encodeSnapshot(
                        WorkbenchSnapshot(
                            conversations = s.conversations,
                            images = s.images,
                            videos = s.videos,
                            channels = s.channels,
                            customSources = s.customSources,
                            settings = s.settings,
                            lastDiscovery = s.lastDiscovery,
                        ),
                    )
                    val ctx = getApplication<Application>()
                    ctx.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("无法打开目标文件")
                    "已导出 ${s.conversations.size} 条对话与 ${s.customSources.size} 个自定义源"
                }
            }
            showToast(result.getOrElse { "导出备份失败: ${it.message}" })
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val ctx = getApplication<Application>()
                    val raw = ctx.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("无法读取备份文件")
                    repo.decodeSnapshot(raw).getOrThrow()
                }
            }
            result.onSuccess { imported ->
                _uiState.update { cur ->
                    val mergedConvs = (imported.conversations + cur.conversations)
                        .distinctBy { it.id }
                        .sortedByDescending { it.updatedAtMs }
                    val mergedSources = (imported.customSources + cur.customSources).distinctBy { it.id }
                    val mergedChannels = ChannelDiscoveryEngine.mergeChannels(cur.channels, imported.channels)
                    cur.copy(
                        conversations = mergedConvs.ifEmpty { cur.conversations },
                        activeConversationId = mergedConvs.firstOrNull()?.id ?: cur.activeConversationId,
                        customSources = mergedSources,
                        channels = mergedChannels,
                        settings = imported.settings,
                        toastMessage = "已无损合并 ${imported.conversations.size} 条历史对话与自定义通道",
                    )
                }
                schedulePersist()
            }.onFailure {
                showToast("导入失败：备份文件格式无效")
            }
        }
    }

    // ==================== INTERNAL STATE HELPERS ====================

    private fun mutateChannel(channelId: String, updater: (FreeChannel) -> FreeChannel) {
        _uiState.update { state ->
            state.copy(
                channels = state.channels.map { if (it.id == channelId) updater(it) else it },
            )
        }
    }

    private fun updateConversation(convId: String, updater: (ChatConversation) -> ChatConversation) {
        _uiState.update { state ->
            state.copy(
                conversations = state.conversations.map { if (it.id == convId) updater(it) else it },
            )
        }
    }

    private fun updateMessage(convId: String, msgId: String, updater: (ChatMessage) -> ChatMessage) {
        updateConversation(convId) { conv ->
            conv.copy(
                messages = conv.messages.map { if (it.id == msgId) updater(it) else it },
                updatedAtMs = System.currentTimeMillis(),
            )
        }
    }

    private fun updateImageItem(id: String, updater: (GeneratedImageItem) -> GeneratedImageItem) {
        _uiState.update { state ->
            state.copy(images = state.images.map { if (it.id == id) updater(it) else it })
        }
    }

    private fun updateVideoItem(id: String, updater: (GeneratedVideoItem) -> GeneratedVideoItem) {
        _uiState.update { state ->
            state.copy(videos = state.videos.map { if (it.id == id) updater(it) else it })
        }
    }

    private fun newId(prefix: String): String = "${prefix}_${UUID.randomUUID().toString().take(10)}"
}
