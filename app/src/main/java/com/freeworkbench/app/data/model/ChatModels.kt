package com.freeworkbench.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
}

@Serializable
enum class MessageStatus {
    SENDING,
    STREAMING,
    COMPLETED,
    EXHAUSTED,
    CANCELLED,
}

@Serializable
data class ChatMessage(
    val id: String,
    val role: MessageRole,
    val content: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val status: MessageStatus = MessageStatus.COMPLETED,
    val finalModelId: String = "",
    val finalProviderName: String = "",
    val switchAxis: List<SwitchHop> = emptyList(),
)

@Serializable
data class ChatConversation(
    val id: String,
    val title: String = "新对话",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val messages: List<ChatMessage> = emptyList(),
    val systemPrompt: String = "",
    val pinnedChannelId: String? = null,
)
