package com.freeworkbench.app.data.network

import com.freeworkbench.app.data.model.ChannelFailureException
import com.freeworkbench.app.data.model.ChatMessage
import com.freeworkbench.app.data.model.FailureKind
import com.freeworkbench.app.data.model.FreeChannel
import com.freeworkbench.app.data.model.MessageRole
import com.freeworkbench.app.data.model.ProviderKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder

data class ChatCompletionResult(
    val fullText: String,
    val resolvedModelId: String,
)

class OpenAiCompatClient(
    private val client: OkHttpClient = HttpClients.chatClient,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun streamChat(
        channel: FreeChannel,
        history: List<ChatMessage>,
        systemPrompt: String,
        onResolvedModel: (String) -> Unit = {},
        onDelta: (String) -> Unit,
    ): ChatCompletionResult = withContext(Dispatchers.IO) {
        val targetUrl = buildChatEndpointUrl(channel)
        val bodyJson = buildJsonObject {
            put("model", JsonPrimitive(channel.modelId))
            put("stream", JsonPrimitive(true))
            put("temperature", JsonPrimitive(0.7))
            put(
                "messages",
                buildJsonArray {
                    if (systemPrompt.isNotBlank()) {
                        add(
                            buildJsonObject {
                                put("role", JsonPrimitive("system"))
                                put("content", JsonPrimitive(systemPrompt))
                            },
                        )
                    }
                    history.forEach { msg ->
                        if (msg.content.isNotBlank()) {
                            add(
                                buildJsonObject {
                                    put(
                                        "role",
                                        JsonPrimitive(
                                            when (msg.role) {
                                                MessageRole.USER -> "user"
                                                MessageRole.ASSISTANT -> "assistant"
                                                MessageRole.SYSTEM -> "system"
                                            },
                                        ),
                                    )
                                    put("content", JsonPrimitive(msg.content))
                                },
                            )
                        }
                    }
                },
            )
        }.toString()

        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", HttpClients.USER_AGENT)
            .header("Accept", "text/event-stream, application/json")
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(jsonMediaType))

        val bearer = when {
            channel.apiKeyOverride.isNotBlank() -> channel.apiKeyOverride
            channel.provider == ProviderKind.AI_HORDE_TEXT -> "0000000000"
            channel.provider == ProviderKind.LLM7 -> "unused"
            else -> ""
        }
        if (bearer.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $bearer")
        }

        val sb = StringBuilder()
        var resolvedModel = channel.modelId

        try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    // Pollinations GET text fallback if POST /openai returns 405/500
                    if (channel.provider == ProviderKind.POLLINATIONS_TEXT && resp.code in listOf(404, 405, 500, 502, 503)) {
                        val lastUser = history.lastOrNull { it.role == MessageRole.USER }?.content.orEmpty()
                        if (lastUser.isNotBlank()) {
                            return@withContext pollinationsGetFallback(channel, lastUser, onDelta)
                        }
                    }
                    throw classifyHttpFailure(resp.code, resp.header("Retry-After"), errBody)
                }

                val body = resp.body ?: throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "上游未返回内容")
                val contentType = resp.header("Content-Type").orEmpty().lowercase()

                if (contentType.contains("application/json") && !contentType.contains("event-stream")) {
                    val raw = body.string()
                    val parsed = parseNonStreamingResponse(raw)
                    if (parsed.resolvedModelId.isNotBlank()) {
                        resolvedModel = parsed.resolvedModelId
                        onResolvedModel(resolvedModel)
                    }
                    if (parsed.fullText.isBlank()) {
                        throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "模型返回空内容")
                    }
                    onDelta(parsed.fullText)
                    return@withContext ChatCompletionResult(parsed.fullText, resolvedModel)
                }

                val reader = body.charStream().buffered()
                var rawFallbackBuffer = StringBuilder()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    if (trimmed.isEmpty() || trimmed.startsWith(":")) continue

                    if (trimmed.startsWith("data:")) {
                        val payload = trimmed.removePrefix("data:").trim()
                        if (payload == "[DONE]") break
                        if (payload.isEmpty()) continue

                        val chunk = parseSseChunk(payload)
                        if (chunk.errorMessage != null) {
                            throw classifyTextError(chunk.errorMessage)
                        }
                        if (chunk.modelId.isNotBlank() && chunk.modelId != resolvedModel) {
                            resolvedModel = chunk.modelId
                            onResolvedModel(resolvedModel)
                        }
                        if (chunk.deltaText.isNotEmpty()) {
                            sb.append(chunk.deltaText)
                            onDelta(chunk.deltaText)
                        }
                    } else if (sb.isEmpty() && rawFallbackBuffer.length < 16_000) {
                        rawFallbackBuffer.append(line)
                    }
                }

                // Some OpenAI-compat servers ignore stream=true and send raw JSON without content-type header
                if (sb.isEmpty() && rawFallbackBuffer.isNotEmpty()) {
                    val raw = rawFallbackBuffer.toString().trim()
                    if (raw.startsWith("{")) {
                        val parsed = parseNonStreamingResponse(raw)
                        if (parsed.resolvedModelId.isNotBlank()) {
                            resolvedModel = parsed.resolvedModelId
                            onResolvedModel(resolvedModel)
                        }
                        if (parsed.fullText.isNotBlank()) {
                            sb.append(parsed.fullText)
                            onDelta(parsed.fullText)
                        }
                    } else if (raw.isNotBlank() && !raw.startsWith("<!DOCTYPE") && !raw.startsWith("<html")) {
                        sb.append(raw)
                        onDelta(raw)
                    }
                }
            }
        } catch (e: ChannelFailureException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw ChannelFailureException(FailureKind.TIMEOUT, "连接或流式输出超时")
        } catch (e: IOException) {
            throw ChannelFailureException(FailureKind.NETWORK_ERROR, "网络中断: ${e.message?.take(60) ?: "IO"}")
        }

        val finalText = sb.toString().trim()
        if (finalText.isEmpty()) {
            throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "模型未生成有效文本")
        }
        ChatCompletionResult(fullText = finalText, resolvedModelId = resolvedModel)
    }

    private fun pollinationsGetFallback(
        channel: FreeChannel,
        userPrompt: String,
        onDelta: (String) -> Unit,
    ): ChatCompletionResult {
        val encoded = URLEncoder.encode(userPrompt.take(800), "UTF-8").replace("+", "%20")
        val url = "https://text.pollinations.ai/$encoded?model=${URLEncoder.encode(channel.modelId, "UTF-8")}"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClients.USER_AGENT)
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw classifyHttpFailure(resp.code, resp.header("Retry-After"), raw)
            }
            val cleaned = raw.trim()
            if (cleaned.isEmpty() || cleaned.startsWith("<!DOCTYPE", ignoreCase = true)) {
                throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "Pollinations 文本接口返回空响应")
            }
            onDelta(cleaned)
            return ChatCompletionResult(fullText = cleaned, resolvedModelId = channel.modelId)
        }
    }

    private fun buildChatEndpointUrl(channel: FreeChannel): String {
        val base = channel.endpointUrl.trimEnd('/')
        return when {
            channel.provider == ProviderKind.POLLINATIONS_TEXT && base.endsWith("/openai") -> base
            base.endsWith("/chat/completions") -> base
            base.endsWith("/v1") -> "$base/chat/completions"
            else -> "$base/v1/chat/completions"
        }
    }

    internal data class ParsedSseChunk(
        val deltaText: String = "",
        val modelId: String = "",
        val errorMessage: String? = null,
    )

    internal fun parseSseChunk(payload: String): ParsedSseChunk {
        val obj = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull()
            ?: return ParsedSseChunk()

        val errObj = obj["error"]
        if (errObj != null) {
            val msg = (errObj as? JsonObject)?.get("message")?.jsonPrimitive?.content ?: errObj.toString()
            return ParsedSseChunk(errorMessage = msg)
        }

        val modelId = obj["model"]?.jsonPrimitive?.content.orEmpty()
        val choices = obj["choices"]?.jsonArray ?: return ParsedSseChunk(modelId = modelId)
        val first = choices.firstOrNull()?.jsonObject ?: return ParsedSseChunk(modelId = modelId)
        val delta = first["delta"] as? JsonObject
        val message = first["message"] as? JsonObject

        val content = delta?.get("content")?.let {
            if (it is JsonPrimitive && it.isString) it.content else ""
        } ?: message?.get("content")?.let {
            if (it is JsonPrimitive && it.isString) it.content else ""
        } ?: first["text"]?.let {
            if (it is JsonPrimitive && it.isString) it.content else ""
        } ?: ""

        return ParsedSseChunk(deltaText = content, modelId = modelId)
    }

    internal fun parseNonStreamingResponse(raw: String): ChatCompletionResult {
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "响应格式无法解析")
        val errObj = obj["error"]
        if (errObj != null) {
            val msg = (errObj as? JsonObject)?.get("message")?.jsonPrimitive?.content ?: errObj.toString()
            throw classifyTextError(msg)
        }
        val modelId = obj["model"]?.jsonPrimitive?.content.orEmpty()
        val first = obj["choices"]?.jsonArray?.firstOrNull()?.jsonObject
        val text = (first?.get("message") as? JsonObject)?.get("content")?.jsonPrimitive?.content
            ?: first?.get("text")?.jsonPrimitive?.content
            ?: ""
        return ChatCompletionResult(fullText = text, resolvedModelId = modelId)
    }

    companion object {
        private val RETRY_SECONDS_REGEX = Regex("""(?:retry|try again|wait)\s+(?:in|after)\s+(\d+)\s*(?:s|sec|second)""", RegexOption.IGNORE_CASE)

        fun parseRetryAfterSeconds(retryAfterHeader: String?, body: String): Int? {
            retryAfterHeader?.trim()?.toIntOrNull()?.let { if (it > 0) return it.coerceAtMost(900) }
            val match = RETRY_SECONDS_REGEX.find(body)
            return match?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(10, 900)
        }

        fun classifyHttpFailure(code: Int, retryAfterHeader: String?, body: String): ChannelFailureException {
            val parsedRetry = parseRetryAfterSeconds(retryAfterHeader, body)
            val snippet = extractReadableError(body)
            return when (code) {
                429 -> ChannelFailureException(
                    kind = FailureKind.RATE_LIMITED,
                    detail = buildString {
                        append("429 触发限流")
                        if (parsedRetry != null) append(" (${parsedRetry}s 后恢复)")
                    },
                    suggestedCooldownSec = parsedRetry ?: 60,
                    httpCode = code,
                )
                402 -> ChannelFailureException(
                    kind = FailureKind.QUOTA_EXHAUSTED,
                    detail = "402 免费额度已用尽",
                    suggestedCooldownSec = parsedRetry ?: 600,
                    httpCode = code,
                )
                401, 403 -> ChannelFailureException(
                    kind = FailureKind.QUOTA_EXHAUSTED,
                    detail = "$code 通道需鉴权或暂限匿名访问",
                    suggestedCooldownSec = 600,
                    httpCode = code,
                )
                503, 502, 504, 500 -> ChannelFailureException(
                    kind = FailureKind.SERVER_ERROR,
                    detail = "HTTP $code 上游繁忙${if (snippet.isNotBlank()) " · $snippet" else ""}",
                    suggestedCooldownSec = parsedRetry ?: 75,
                    httpCode = code,
                )
                else -> ChannelFailureException(
                    kind = FailureKind.SERVER_ERROR,
                    detail = "HTTP $code${if (snippet.isNotBlank()) " · $snippet" else ""}",
                    suggestedCooldownSec = parsedRetry ?: 60,
                    httpCode = code,
                )
            }
        }

        fun classifyTextError(msg: String): ChannelFailureException {
            val lower = msg.lowercase()
            val retry = parseRetryAfterSeconds(null, msg)
            return when {
                lower.contains("rate") || lower.contains("429") || lower.contains("too many") || lower.contains("allowance") ->
                    ChannelFailureException(FailureKind.RATE_LIMITED, "限流: ${msg.take(60)}", retry ?: 60)
                lower.contains("quota") || lower.contains("credit") || lower.contains("fund") || lower.contains("billing") ->
                    ChannelFailureException(FailureKind.QUOTA_EXHAUSTED, "额度耗尽: ${msg.take(60)}", retry ?: 300)
                else ->
                    ChannelFailureException(FailureKind.SERVER_ERROR, msg.take(70), retry ?: 60)
            }
        }

        private fun extractReadableError(body: String): String {
            if (body.isBlank()) return ""
            val clean = body.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
            return clean.take(64)
        }
    }
}
