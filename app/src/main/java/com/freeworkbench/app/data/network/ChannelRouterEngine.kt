package com.freeworkbench.app.data.network

import com.freeworkbench.app.data.model.ChannelFailureException
import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.ChatMessage
import com.freeworkbench.app.data.model.FailureKind
import com.freeworkbench.app.data.model.FreeChannel
import com.freeworkbench.app.data.model.ProviderKind
import com.freeworkbench.app.data.model.RoutingStrategy
import com.freeworkbench.app.data.model.SwitchHop
import com.freeworkbench.app.data.model.SwitchHopStatus
import com.freeworkbench.app.data.model.VideoGenerationMode
import kotlinx.coroutines.CancellationException
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

sealed class RoutedResult<out T> {
    data class Success<T>(
        val value: T,
        val winningChannel: FreeChannel,
        val resolvedModelId: String,
        val switchAxis: List<SwitchHop>,
    ) : RoutedResult<T>()

    data class Exhausted(
        val switchAxis: List<SwitchHop>,
        val earliestRetrySec: Int,
        val summaryMessage: String,
    ) : RoutedResult<Nothing>()
}

data class MediaGenerationPayload(
    val localFilePath: String,
    val remoteUrl: String,
)

/**
 * Core Auto-Failover Channel Router Engine.
 * Instead of surfacing single-provider rate limits or quota errors, automatically cascades across
 * all enabled keyless channels while emitting a live per-hop Switch Axis labeled with exact model IDs.
 */
class ChannelRouterEngine(
    private val openAiClient: OpenAiCompatClient = OpenAiCompatClient(),
    private val pollinationsImageClient: PollinationsImageClient = PollinationsImageClient(),
    private val aiHordeImageClient: AiHordeImageClient = AiHordeImageClient(),
    private val gradioClient: GradioSpaceClient = GradioSpaceClient(),
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val roundRobinCursor = AtomicInteger(0)

    fun selectCandidates(
        allChannels: List<FreeChannel>,
        modality: ChannelModality,
        strategy: RoutingStrategy,
        pinnedChannelId: String? = null,
        excludeIds: Set<String> = emptySet(),
        providerFilter: ((ProviderKind) -> Boolean)? = null,
    ): List<FreeChannel> {
        val now = nowProvider()
        val matching = allChannels.filter { ch ->
            ch.enabled &&
                ch.modality == modality &&
                ch.id !in excludeIds &&
                (providerFilter == null || providerFilter(ch.provider))
        }
        if (matching.isEmpty()) return emptyList()

        val ready = matching.filter { !it.isCoolingDown(now) }
        val cooling = matching.filter { it.isCoolingDown(now) }.sortedBy { it.cooldownUntilMs }

        val orderedReady = when (strategy) {
            RoutingStrategy.PRIORITY_CASCADE -> ready.sortedWith(
                compareBy<FreeChannel> { it.priority }
                    .thenBy { it.failureCount - it.successCount }
                    .thenBy { it.id },
            )
            RoutingStrategy.FASTEST_FIRST -> ready.sortedWith(
                compareBy<FreeChannel> { if (it.lastLatencyMs > 0) it.lastLatencyMs else 8_000L + it.priority * 100L }
                    .thenBy { it.priority },
            )
            RoutingStrategy.ROUND_ROBIN -> {
                val sorted = ready.sortedBy { it.priority }
                if (sorted.size <= 1) sorted
                else {
                    val shift = Math.floorMod(roundRobinCursor.getAndIncrement(), sorted.size)
                    sorted.drop(shift) + sorted.take(shift)
                }
            }
        }

        val combined = if (orderedReady.isNotEmpty()) {
            orderedReady
        } else {
            // If all channels are cooling down, still give the ones closest to recovery a chance
            cooling.take(3)
        }

        if (pinnedChannelId != null) {
            val pinned = matching.firstOrNull { it.id == pinnedChannelId }
            if (pinned != null) {
                return listOf(pinned) + combined.filterNot { it.id == pinned.id }
            }
        }
        return combined
    }

    /**
     * Generic cascading failover loop (testable with arbitrary lambdas).
     */
    suspend fun <T> executeWithFailover(
        candidates: List<FreeChannel>,
        initialHops: List<SwitchHop> = emptyList(),
        onAxisUpdated: (List<SwitchHop>) -> Unit,
        onChannelStateChanged: (channelId: String, updater: (FreeChannel) -> FreeChannel) -> Unit,
        block: suspend (
            channel: FreeChannel,
            updateActiveHop: (status: SwitchHopStatus, detail: String, resolvedModelId: String?) -> Unit,
        ) -> Pair<T, String>,
    ): RoutedResult<T> {
        val hops = initialHops.toMutableList()

        if (candidates.isEmpty()) {
            onAxisUpdated(hops.toList())
            return RoutedResult.Exhausted(
                switchAxis = hops.toList(),
                earliestRetrySec = 30,
                summaryMessage = "当前没有已启用的免 Key 通道，请在「通道雷达」中启用或探测新通道。",
            )
        }

        var earliestCooldownSec = Int.MAX_VALUE

        for (channel in candidates) {
            val attemptStart = nowProvider()
            val hopIndex = hops.size
            hops += SwitchHop(
                channelId = channel.id,
                providerName = channel.providerDisplayName,
                modelId = channel.modelId,
                status = SwitchHopStatus.TRYING,
                detail = "正在连接通道...",
                timestampMs = attemptStart,
            )
            onAxisUpdated(hops.toList())

            try {
                val (value, resolvedModel) = block(channel) { status, detail, maybeModel ->
                    val current = hops[hopIndex]
                    hops[hopIndex] = current.copy(
                        modelId = maybeModel?.takeIf { it.isNotBlank() } ?: current.modelId,
                        status = status,
                        detail = detail,
                        latencyMs = (nowProvider() - attemptStart).coerceAtLeast(1L),
                    )
                    onAxisUpdated(hops.toList())
                }

                val latency = (nowProvider() - attemptStart).coerceAtLeast(1L)
                val finalModel = resolvedModel.ifBlank { hops[hopIndex].modelId }
                hops[hopIndex] = hops[hopIndex].copy(
                    modelId = finalModel,
                    status = SwitchHopStatus.SUCCESS,
                    detail = formatLatency(latency),
                    latencyMs = latency,
                )
                onAxisUpdated(hops.toList())

                onChannelStateChanged(channel.id) { prev ->
                    prev.copy(
                        cooldownUntilMs = 0L,
                        lastFailureReason = "",
                        lastLatencyMs = latency,
                        successCount = prev.successCount + 1,
                    )
                }

                return RoutedResult.Success(
                    value = value,
                    winningChannel = channel,
                    resolvedModelId = finalModel,
                    switchAxis = hops.toList(),
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (fe: ChannelFailureException) {
                val latency = (nowProvider() - attemptStart).coerceAtLeast(1L)
                val cooldownSec = fe.suggestedCooldownSec.coerceIn(15, 900)
                earliestCooldownSec = minOf(earliestCooldownSec, cooldownSec)
                val status = when (fe.kind) {
                    FailureKind.RATE_LIMITED -> SwitchHopStatus.RATE_LIMITED
                    FailureKind.QUOTA_EXHAUSTED -> SwitchHopStatus.QUOTA_EXHAUSTED
                    FailureKind.TIMEOUT -> SwitchHopStatus.TIMEOUT
                    else -> SwitchHopStatus.FAILED
                }
                hops[hopIndex] = hops[hopIndex].copy(
                    status = status,
                    detail = fe.detail,
                    latencyMs = latency,
                    cooldownSeconds = cooldownSec,
                )
                onAxisUpdated(hops.toList())

                val until = nowProvider() + cooldownSec * 1000L
                onChannelStateChanged(channel.id) { prev ->
                    prev.copy(
                        cooldownUntilMs = until,
                        lastFailureReason = fe.detail,
                        failureCount = prev.failureCount + 1,
                    )
                }
            } catch (t: Throwable) {
                val latency = (nowProvider() - attemptStart).coerceAtLeast(1L)
                val cooldownSec = 45
                earliestCooldownSec = minOf(earliestCooldownSec, cooldownSec)
                val msg = t.message?.take(60) ?: "未知异常"
                hops[hopIndex] = hops[hopIndex].copy(
                    status = SwitchHopStatus.FAILED,
                    detail = msg,
                    latencyMs = latency,
                    cooldownSeconds = cooldownSec,
                )
                onAxisUpdated(hops.toList())
                val until = nowProvider() + cooldownSec * 1000L
                onChannelStateChanged(channel.id) { prev ->
                    prev.copy(
                        cooldownUntilMs = until,
                        lastFailureReason = msg,
                        failureCount = prev.failureCount + 1,
                    )
                }
            }
        }

        val waitSec = if (earliestCooldownSec == Int.MAX_VALUE) 30 else earliestCooldownSec
        return RoutedResult.Exhausted(
            switchAxis = hops.toList(),
            earliestRetrySec = waitSec,
            summaryMessage = "已顺延尝试全部 ${candidates.size} 个免 Key 通道，均暂处限流或繁忙状态（预计 ${waitSec}s 后陆续恢复，可点击「探测新通道」或稍后一键重试）。",
        )
    }

    suspend fun routeChat(
        channels: List<FreeChannel>,
        strategy: RoutingStrategy,
        pinnedChannelId: String?,
        excludeChannelIds: Set<String> = emptySet(),
        history: List<ChatMessage>,
        systemPrompt: String,
        onAxisUpdated: (List<SwitchHop>) -> Unit,
        onStreamReset: () -> Unit,
        onStreamDelta: (String) -> Unit,
        onChannelStateChanged: (String, (FreeChannel) -> FreeChannel) -> Unit,
    ): RoutedResult<ChatCompletionResult> {
        val candidates = selectCandidates(
            allChannels = channels,
            modality = ChannelModality.CHAT,
            strategy = strategy,
            pinnedChannelId = pinnedChannelId,
            excludeIds = excludeChannelIds,
        )

        return executeWithFailover(
            candidates = candidates,
            onAxisUpdated = onAxisUpdated,
            onChannelStateChanged = onChannelStateChanged,
        ) { channel, updateHop ->
            onStreamReset()
            val result = when (channel.provider) {
                ProviderKind.HF_GRADIO_CHAT -> {
                    val userText = history.lastOrNull()?.content.orEmpty()
                    updateHop(SwitchHopStatus.QUEUED, "排队请求 HF Space...", null)
                    gradioClient.generateChat(channel, userText) { chunk ->
                        updateHop(SwitchHopStatus.STREAMING, "正在输出...", null)
                        onStreamDelta(chunk)
                    }
                }
                else -> {
                    openAiClient.streamChat(
                        channel = channel,
                        history = history,
                        systemPrompt = systemPrompt,
                        onResolvedModel = { realModel ->
                            updateHop(SwitchHopStatus.STREAMING, "已连接 · 流式输出中", realModel)
                        },
                        onDelta = { delta ->
                            updateHop(SwitchHopStatus.STREAMING, "流式输出中...", null)
                            onStreamDelta(delta)
                        },
                    )
                }
            }
            result to result.resolvedModelId
        }
    }

    suspend fun routeImage(
        channels: List<FreeChannel>,
        strategy: RoutingStrategy,
        pinnedChannelId: String?,
        excludeChannelIds: Set<String> = emptySet(),
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        newOutputFile: () -> File,
        onAxisUpdated: (List<SwitchHop>) -> Unit,
        onChannelStateChanged: (String, (FreeChannel) -> FreeChannel) -> Unit,
    ): RoutedResult<MediaGenerationPayload> {
        val candidates = selectCandidates(
            allChannels = channels,
            modality = ChannelModality.IMAGE,
            strategy = strategy,
            pinnedChannelId = pinnedChannelId,
            excludeIds = excludeChannelIds,
        )

        return executeWithFailover(
            candidates = candidates,
            onAxisUpdated = onAxisUpdated,
            onChannelStateChanged = onChannelStateChanged,
        ) { channel, updateHop ->
            val outFile = newOutputFile()
            val remoteUrl = when (channel.provider) {
                ProviderKind.POLLINATIONS_IMAGE -> {
                    updateHop(SwitchHopStatus.STREAMING, "Pollinations 渲染中...", null)
                    pollinationsImageClient.generateImage(channel, prompt, width, height, outFile)
                }
                ProviderKind.HF_GRADIO_IMAGE -> {
                    gradioClient.generateImage(
                        channel = channel,
                        prompt = prompt,
                        negativePrompt = negativePrompt,
                        width = width,
                        height = height,
                        outputFile = outFile,
                    ) { status -> updateHop(SwitchHopStatus.QUEUED, status, null) }
                }
                ProviderKind.AI_HORDE_IMAGE -> {
                    aiHordeImageClient.generateImage(
                        channel = channel,
                        prompt = prompt,
                        negativePrompt = negativePrompt,
                        width = width,
                        height = height,
                        outputFile = outFile,
                    ) { status -> updateHop(SwitchHopStatus.QUEUED, status, null) }
                }
                else -> throw ChannelFailureException(FailureKind.SERVER_ERROR, "不支持的生图通道类型")
            }
            MediaGenerationPayload(localFilePath = outFile.absolutePath, remoteUrl = remoteUrl) to channel.modelId
        }
    }

    suspend fun routeVideo(
        channels: List<FreeChannel>,
        strategy: RoutingStrategy,
        pinnedChannelId: String?,
        mode: VideoGenerationMode,
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        durationSec: Int,
        sourceImageFile: File?,
        allowHybridFallback: Boolean,
        newImageFile: () -> File,
        newVideoFile: () -> File,
        onAxisUpdated: (List<SwitchHop>) -> Unit,
        onChannelStateChanged: (String, (FreeChannel) -> FreeChannel) -> Unit,
    ): RoutedResult<MediaGenerationPayload> {
        if (mode == VideoGenerationMode.IMAGE_TO_VIDEO && sourceImageFile != null && sourceImageFile.exists()) {
            val i2vCandidates = selectCandidates(
                allChannels = channels,
                modality = ChannelModality.VIDEO,
                strategy = strategy,
                pinnedChannelId = pinnedChannelId,
                providerFilter = { it == ProviderKind.HF_GRADIO_VIDEO_I2V || it == ProviderKind.HF_GRADIO_VIDEO_T2V },
            )
            return executeWithFailover(
                candidates = i2vCandidates,
                onAxisUpdated = onAxisUpdated,
                onChannelStateChanged = onChannelStateChanged,
            ) { channel, updateHop ->
                val outFile = newVideoFile()
                val remoteUrl = gradioClient.generateVideo(
                    channel = channel,
                    prompt = prompt,
                    negativePrompt = negativePrompt,
                    width = width,
                    height = height,
                    durationSec = durationSec,
                    sourceImageFile = sourceImageFile,
                    outputFile = outFile,
                ) { status -> updateHop(SwitchHopStatus.QUEUED, status, null) }
                MediaGenerationPayload(outFile.absolutePath, remoteUrl) to channel.modelId
            }
        }

        // Primary pass: pure Text-to-Video channels
        val t2vCandidates = selectCandidates(
            allChannels = channels,
            modality = ChannelModality.VIDEO,
            strategy = strategy,
            pinnedChannelId = pinnedChannelId,
            providerFilter = { it == ProviderKind.HF_GRADIO_VIDEO_T2V },
        )

        val primaryResult = executeWithFailover(
            candidates = t2vCandidates,
            onAxisUpdated = onAxisUpdated,
            onChannelStateChanged = onChannelStateChanged,
        ) { channel, updateHop ->
            val outFile = newVideoFile()
            val remoteUrl = gradioClient.generateVideo(
                channel = channel,
                prompt = prompt,
                negativePrompt = negativePrompt,
                width = width,
                height = height,
                durationSec = durationSec,
                sourceImageFile = null,
                outputFile = outFile,
            ) { status -> updateHop(SwitchHopStatus.QUEUED, status, null) }
            MediaGenerationPayload(outFile.absolutePath, remoteUrl) to channel.modelId
        }

        if (primaryResult is RoutedResult.Success || !allowHybridFallback) {
            return primaryResult
        }

        // Hybrid Failover: synthesize a keyframe via free Image Studio -> feed into Wan2.1 / Wan2.2 I2V!
        val primaryHops = (primaryResult as RoutedResult.Exhausted).switchAxis
        val i2vCandidates = selectCandidates(
            allChannels = channels,
            modality = ChannelModality.VIDEO,
            strategy = strategy,
            providerFilter = { it == ProviderKind.HF_GRADIO_VIDEO_I2V },
        )
        if (i2vCandidates.isEmpty()) return primaryResult

        val keyframeResult = routeImage(
            channels = channels,
            strategy = RoutingStrategy.PRIORITY_CASCADE,
            pinnedChannelId = null,
            prompt = prompt,
            negativePrompt = negativePrompt,
            width = width.coerceAtLeast(512),
            height = height.coerceAtLeast(512),
            newOutputFile = newImageFile,
            onAxisUpdated = { imgHops ->
                onAxisUpdated(
                    primaryHops + imgHops.map {
                        it.copy(detail = "混合首帧 · ${it.detail}")
                    },
                )
            },
            onChannelStateChanged = onChannelStateChanged,
        )

        if (keyframeResult !is RoutedResult.Success) {
            return RoutedResult.Exhausted(
                switchAxis = primaryHops + (keyframeResult as RoutedResult.Exhausted).switchAxis,
                earliestRetrySec = minOf(primaryResult.earliestRetrySec, keyframeResult.earliestRetrySec),
                summaryMessage = "纯文生视频与混合首帧图生视频通道均已耗尽，请稍后重试或刷新免费通道雷达。",
            )
        }

        val combinedHopsSoFar = primaryHops + keyframeResult.switchAxis.map {
            it.copy(detail = "首帧生成 · ${it.detail}")
        }
        val keyframeFile = File(keyframeResult.value.localFilePath)

        return executeWithFailover(
            candidates = i2vCandidates,
            initialHops = combinedHopsSoFar,
            onAxisUpdated = onAxisUpdated,
            onChannelStateChanged = onChannelStateChanged,
        ) { channel, updateHop ->
            val outFile = newVideoFile()
            val remoteUrl = gradioClient.generateVideo(
                channel = channel,
                prompt = prompt,
                negativePrompt = negativePrompt,
                width = width,
                height = height,
                durationSec = durationSec,
                sourceImageFile = keyframeFile,
                outputFile = outFile,
            ) { status -> updateHop(SwitchHopStatus.QUEUED, "混合I2V · $status", null) }
            MediaGenerationPayload(outFile.absolutePath, remoteUrl) to "${keyframeResult.resolvedModelId} → ${channel.modelId}"
        }
    }

    companion object {
        fun formatLatency(ms: Long): String = when {
            ms < 1000L -> "${ms}ms"
            else -> String.format("%.1fs", ms / 1000.0)
        }
    }
}
