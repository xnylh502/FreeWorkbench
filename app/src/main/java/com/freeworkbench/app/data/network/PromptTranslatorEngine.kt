package com.freeworkbench.app.data.network

import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.ChatMessage
import com.freeworkbench.app.data.model.FreeChannel
import com.freeworkbench.app.data.model.MessageRole
import com.freeworkbench.app.data.model.RoutingStrategy
import com.freeworkbench.app.data.model.SwitchHop
import com.freeworkbench.app.data.model.SwitchHopStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

data class TranslatedPromptResult(
    val originalPrompt: String,
    val englishPrompt: String,
    val wasTranslated: Boolean,
    val translatorHop: SwitchHop? = null,
)

/**
 * Translates and refines user prompts from ANY language (Chinese, Japanese, Korean, Cyrillic,
 * Arabic, mixed slang, or command-style phrasing) into rich, model-native English visual prompts
 * that English-trained diffusion models (FLUX, SDXL, LTX-Video, CogVideoX, Wan) understand accurately.
 *
 * Uses a 2-tier keyless cascade:
 * 1. Built-in keyless Chat LLM pool (Pollinations -> LLM7 -> AI Horde) for intelligent visual
 *    prompt translation & pop-culture entity grounding (e.g. "豌豆射手" -> "Peashooter from Plants vs. Zombies").
 * 2. Keyless public machine-translation fallback (Google gtx -> MyMemory) if all LLMs are cooling down.
 */
class PromptTranslatorEngine(
    private val router: ChannelRouterEngine,
    private val client: OkHttpClient = HttpClients.probeClient,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun translateForMedia(
        rawPrompt: String,
        targetModality: ChannelModality,
        isImageToVideo: Boolean = false,
        chatChannels: List<FreeChannel>,
        onHopUpdated: (SwitchHop) -> Unit = {},
        onChannelStateChanged: (String, (FreeChannel) -> FreeChannel) -> Unit = { _, _ -> },
    ): TranslatedPromptResult {
        val trimmed = rawPrompt.trim()
        if (trimmed.isEmpty()) {
            return TranslatedPromptResult(trimmed, trimmed, wasTranslated = false)
        }
        if (!needsTranslationOrRefinement(trimmed)) {
            return TranslatedPromptResult(trimmed, trimmed, wasTranslated = false)
        }

        val startMs = System.currentTimeMillis()
        onHopUpdated(
            SwitchHop(
                channelId = "translator::auto",
                providerName = "提示词英译",
                modelId = "自动转英文视觉词",
                status = SwitchHopStatus.TRYING,
                detail = "正在转换模型可懂英文提示词...",
                timestampMs = startMs,
            ),
        )

        val systemPrompt = buildSystemPrompt(targetModality, isImageToVideo)
        val fastCandidates = router.selectCandidates(
            allChannels = chatChannels,
            modality = ChannelModality.CHAT,
            strategy = RoutingStrategy.PRIORITY_CASCADE,
        ).take(4)

        // Tier 1: Keyless LLM visual prompt engineer (best semantic & pop-culture accuracy)
        if (fastCandidates.isNotEmpty()) {
            val userMsg = ChatMessage(
                id = "tr_u",
                role = MessageRole.USER,
                content = trimmed,
            )
            val routed = router.routeChat(
                channels = fastCandidates,
                strategy = RoutingStrategy.PRIORITY_CASCADE,
                pinnedChannelId = null,
                history = listOf(userMsg),
                systemPrompt = systemPrompt,
                onAxisUpdated = {},
                onStreamReset = {},
                onStreamDelta = {},
                onChannelStateChanged = onChannelStateChanged,
            )
            if (routed is RoutedResult.Success) {
                val cleaned = sanitizeEnglishPrompt(routed.value.fullText)
                if (isUsableEnglishPrompt(cleaned)) {
                    val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    val hop = SwitchHop(
                        channelId = routed.winningChannel.id,
                        providerName = "英译·${routed.winningChannel.providerDisplayName}",
                        modelId = routed.resolvedModelId,
                        status = SwitchHopStatus.SUCCESS,
                        detail = "提示词英译 ${ChannelRouterEngine.formatLatency(latency)}",
                        latencyMs = latency,
                    )
                    onHopUpdated(hop)
                    return TranslatedPromptResult(
                        originalPrompt = trimmed,
                        englishPrompt = cleaned,
                        wasTranslated = true,
                        translatorHop = hop,
                    )
                }
            }
        }

        // Tier 2: Fast keyless machine translation fallback (if all LLMs are busy/cooling down)
        val stripped = stripCommandPrefixes(trimmed)
        val mtResult = translateViaGoogleGtx(stripped) ?: translateViaMyMemory(stripped)
        if (mtResult != null && isUsableEnglishPrompt(mtResult)) {
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val enriched = enrichMachineTranslatedPrompt(mtResult, targetModality)
            val hop = SwitchHop(
                channelId = "translator::mt",
                providerName = "英译兜底",
                modelId = "Keyless-Translate",
                status = SwitchHopStatus.SUCCESS,
                detail = "直译完成 ${ChannelRouterEngine.formatLatency(latency)}",
                latencyMs = latency,
            )
            onHopUpdated(hop)
            return TranslatedPromptResult(
                originalPrompt = trimmed,
                englishPrompt = enriched,
                wasTranslated = true,
                translatorHop = hop,
            )
        }

        // Ultimate fallback: pass stripped original text rather than blocking generation
        val fallbackLatency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val hop = SwitchHop(
            channelId = "translator::bypass",
            providerName = "提示词英译",
            modelId = "直通原词",
            status = SwitchHopStatus.FAILED,
            detail = "翻译通道暂忙，已直通原词",
            latencyMs = fallbackLatency,
        )
        onHopUpdated(hop)
        return TranslatedPromptResult(
            originalPrompt = trimmed,
            englishPrompt = stripped.ifBlank { trimmed },
            wasTranslated = false,
            translatorHop = hop,
        )
    }

    suspend fun translateNegativePromptIfNeeded(rawNegative: String): String {
        val trimmed = rawNegative.trim()
        if (trimmed.isEmpty() || !containsNonAscii(trimmed)) return trimmed
        return translateViaGoogleGtx(trimmed)?.takeIf { isUsableEnglishPrompt(it) } ?: trimmed
    }

    private suspend fun translateViaGoogleGtx(text: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(text.take(500), "UTF-8")
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=t&q=$encoded"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val raw = resp.body?.string() ?: return@runCatching null
                val outer = json.parseToJsonElement(raw).jsonArray
                val segments = outer.firstOrNull()?.jsonArray ?: return@runCatching null
                val joined = buildString {
                    segments.forEach { seg ->
                        val piece = seg.jsonArray.firstOrNull()?.jsonPrimitive?.content.orEmpty()
                        append(piece)
                    }
                }
                sanitizeEnglishPrompt(joined)
            }
        }.getOrNull()
    }

    private suspend fun translateViaMyMemory(text: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(text.take(400), "UTF-8")
            val url = "https://api.mymemory.translated.net/get?q=$encoded&langpair=zh-CN|en"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClients.USER_AGENT)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val raw = resp.body?.string() ?: return@runCatching null
                val obj = json.parseToJsonElement(raw).jsonObject
                val translated = obj["responseData"]?.jsonObject?.get("translatedText")?.jsonPrimitive?.content.orEmpty()
                sanitizeEnglishPrompt(translated)
            }
        }.getOrNull()
    }

    companion object {
        private val THINK_BLOCK_REGEX = Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE)
        private val LEADING_LABEL_REGEX = Regex("""^(?:prompt|english prompt|output|translation|result)\s*[:：]\s*""", RegexOption.IGNORE_CASE)
        private val CN_CMD_PREFIX_REGEX = Regex("""^(?:请|帮我|给我|麻烦)?(?:生成|画|绘制|创作|制作|拍|做一个|来一个|来张|来段)(?:一个|一张|一段|一只|一条|一幅|个|张|段|只)?\s*""")
        private val EN_CMD_PREFIX_REGEX = Regex("""^(?:please\s+)?(?:generate|draw|create|make|render|show\s+me)\s+(?:a\s+|an\s+)?(?:picture|image|photo|video|clip)\s+of\s+""", RegexOption.IGNORE_CASE)

        fun containsNonAscii(text: String): Boolean = text.any { it.code > 127 }

        fun needsTranslationOrRefinement(text: String): Boolean {
            if (containsNonAscii(text)) return true
            if (EN_CMD_PREFIX_REGEX.containsMatchIn(text.trim())) return true
            return false
        }

        fun stripCommandPrefixes(text: String): String {
            var s = text.trim()
            s = CN_CMD_PREFIX_REGEX.replaceFirst(s, "")
            s = EN_CMD_PREFIX_REGEX.replaceFirst(s, "")
            return s.trim().trimEnd('。', '！', '!', '.', '？', '?')
        }

        fun sanitizeEnglishPrompt(raw: String): String {
            var s = THINK_BLOCK_REGEX.replace(raw, " ")
            s = s.replace("\r\n", "\n")
                .lines()
                .map { it.trim() }
                .firstOrNull { it.isNotBlank() && !it.startsWith("```") }
                ?: s
            s = LEADING_LABEL_REGEX.replaceFirst(s.trim(), "")
            s = s.trim().trim('"', '\'', '“', '”', '`')
            s = s.replace(Regex("\\s+"), " ").trim()
            return s.take(420)
        }

        fun isUsableEnglishPrompt(text: String): Boolean {
            if (text.length < 3) return false
            val asciiLetters = text.count { it in 'a'..'z' || it in 'A'..'Z' }
            val nonAscii = text.count { it.code > 127 }
            if (asciiLetters < 3) return false
            // Reject if response is still predominantly non-English
            if (nonAscii > asciiLetters / 3) return false
            val lower = text.lowercase()
            if (lower.startsWith("i cannot") || lower.startsWith("i'm sorry") || lower.startsWith("sorry,")) {
                return false
            }
            return true
        }

        fun buildSystemPrompt(modality: ChannelModality, isImageToVideo: Boolean): String = when (modality) {
            ChannelModality.VIDEO -> if (isImageToVideo) {
                "You are an expert prompt engineer for English image-to-video AI models (Wan2.1, Wan2.2, LTX-Video). " +
                    "Translate the user's input from ANY language into ONE concise, vivid English motion description (15-45 words). " +
                    "Remove conversational prefixes like '生成一个', '让它'. Describe smooth subject movement, physics, lighting, and camera motion clearly. " +
                    "Output ONLY the final English prompt. No quotes, no explanations, no markdown, no non-English words."
            } else {
                "You are an expert prompt engineer for English text-to-video AI models (LTX-Video, CogVideoX, ModelScope). " +
                    "Translate the user's input from ANY language into ONE vivid English video scene & motion prompt (18-50 words). " +
                    "Remove command words like '生成一个', '帮我拍'. Accurately describe the main subject, concrete visible action, natural setting, lighting, and camera framing. " +
                    "Output ONLY the final English prompt. No quotes, no explanations, no markdown, no non-English words."
            }
            else -> {
                "You are an expert prompt engineer for English text-to-image diffusion models (FLUX.1, SDXL, Stable Diffusion). " +
                    "Translate the user's input from ANY language into ONE vivid, detailed English visual prompt (15-50 words). " +
                    "Remove command words like '生成一个', '帮我画'. Accurately translate pop-culture, game, and anime characters with recognizable visual details " +
                    "(for example, '豌豆射手' -> 'Peashooter green plant character from Plants vs. Zombies with a round cannon mouth and leafy stem'). " +
                    "Describe subject, appearance, pose, environment, and lighting clearly. " +
                    "Output ONLY the final English prompt. No quotes, no explanations, no markdown, no non-English words."
            }
        }

        private fun enrichMachineTranslatedPrompt(baseEn: String, modality: ChannelModality): String {
            val clean = stripCommandPrefixes(baseEn).ifBlank { baseEn }
            return when (modality) {
                ChannelModality.VIDEO -> "$clean, clear subject focus, smooth natural motion, cinematic lighting, high quality"
                else -> "$clean, clear subject focus, crisp details, balanced natural lighting, high quality"
            }
        }
    }
}
