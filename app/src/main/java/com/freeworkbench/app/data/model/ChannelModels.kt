package com.freeworkbench.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class ChannelModality {
    CHAT,
    IMAGE,
    VIDEO,
}

@Serializable
enum class ProviderKind {
    LLM7,
    POLLINATIONS_TEXT,
    POLLINATIONS_IMAGE,
    AI_HORDE_TEXT,
    AI_HORDE_IMAGE,
    HF_GRADIO_CHAT,
    HF_GRADIO_IMAGE,
    HF_GRADIO_VIDEO_T2V,
    HF_GRADIO_VIDEO_I2V,
    CUSTOM_OPENAI,
}

@Serializable
data class FreeChannel(
    val id: String,
    val modality: ChannelModality,
    val provider: ProviderKind,
    val providerDisplayName: String,
    val modelId: String,
    val displayName: String,
    val endpointUrl: String,
    val apiKeyOverride: String = "",
    val gradioEndpoint: String = "",
    val extraTag: String = "",
    val priority: Int = 100,
    val enabled: Boolean = true,
    val discovered: Boolean = false,
    val workerCount: Int = 0,
    val estimatedEtaSec: Int = 0,
    val cooldownUntilMs: Long = 0L,
    val lastFailureReason: String = "",
    val lastLatencyMs: Long = 0L,
    val successCount: Int = 0,
    val failureCount: Int = 0,
) {
    fun isCoolingDown(nowMs: Long = System.currentTimeMillis()): Boolean = cooldownUntilMs > nowMs

    fun remainingCooldownSec(nowMs: Long = System.currentTimeMillis()): Int =
        ((cooldownUntilMs - nowMs).coerceAtLeast(0L) / 1000L).toInt()
}

@Serializable
enum class SwitchHopStatus {
    TRYING,
    QUEUED,
    STREAMING,
    SUCCESS,
    RATE_LIMITED,
    QUOTA_EXHAUSTED,
    TIMEOUT,
    FAILED,
}

@Serializable
data class SwitchHop(
    val channelId: String,
    val providerName: String,
    val modelId: String,
    val status: SwitchHopStatus,
    val detail: String = "",
    val latencyMs: Long = 0L,
    val cooldownSeconds: Int = 0,
    val timestampMs: Long = System.currentTimeMillis(),
)

@Serializable
data class DiscoverySummary(
    val scannedAtMs: Long = 0L,
    val chatAdded: Int = 0,
    val imageAdded: Int = 0,
    val videoAdded: Int = 0,
    val totalOnline: Int = 0,
    val notes: List<String> = emptyList(),
)

@Serializable
data class CustomChannelSource(
    val id: String,
    val name: String,
    val kind: CustomSourceKind,
    val url: String,
    val modality: ChannelModality = ChannelModality.CHAT,
    val optionalModelId: String = "",
    val enabled: Boolean = true,
)

@Serializable
enum class CustomSourceKind {
    OPENAI_COMPAT_URL,
    HF_SPACE_ID,
    REMOTE_MANIFEST_JSON,
}

enum class FailureKind(val label: String, val defaultCooldownSec: Int) {
    RATE_LIMITED("限流 429", 60),
    QUOTA_EXHAUSTED("额度耗尽", 180),
    QUEUE_BUSY("队列繁忙", 45),
    TIMEOUT("响应超时", 35),
    SERVER_ERROR("服务异常", 90),
    EMPTY_RESPONSE("空响应", 30),
    NETWORK_ERROR("网络波动", 25),
}

class ChannelFailureException(
    val kind: FailureKind,
    val detail: String,
    val suggestedCooldownSec: Int = kind.defaultCooldownSec,
    val httpCode: Int = 0,
) : Exception(detail)
