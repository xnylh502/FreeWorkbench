package com.freeworkbench.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("纯净浅色"),
    DARK_CHARCOAL("ChatGPT 深灰"),
    DARK_OLED("纯黑 OLED"),
}

@Serializable
enum class RoutingStrategy(val label: String, val description: String) {
    PRIORITY_CASCADE("智能优先顺延", "按综合质量与速度排序，限流或失败时自动顺延至下一个免 Key 模型"),
    FASTEST_FIRST("低延迟优先", "优先调度近期响应最快的可用通道，限流自动切换"),
    ROUND_ROBIN("轮询均衡分流", "每次请求轮流分散到不同免费通道，降低单通道触发限流概率"),
}

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK_CHARCOAL,
    val routingStrategy: RoutingStrategy = RoutingStrategy.PRIORITY_CASCADE,
    val defaultSystemPrompt: String = "你是一个简洁、真诚、乐于助人的 AI 助手，默认使用与用户相同的语言回复。",
    val autoDiscoverOnLaunch: Boolean = true,
    val autoTranslateMediaPrompts: Boolean = true,
    val allowHybridVideoFallback: Boolean = true,
    val includeTinyModels: Boolean = true,
    val maxContextMessages: Int = 14,
)

@Serializable
data class WorkbenchSnapshot(
    val conversations: List<ChatConversation> = emptyList(),
    val images: List<GeneratedImageItem> = emptyList(),
    val videos: List<GeneratedVideoItem> = emptyList(),
    val channels: List<FreeChannel> = emptyList(),
    val customSources: List<CustomChannelSource> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val lastDiscovery: DiscoverySummary = DiscoverySummary(),
)
