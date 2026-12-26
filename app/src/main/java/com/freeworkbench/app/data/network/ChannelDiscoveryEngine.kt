package com.freeworkbench.app.data.network

import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.CustomChannelSource
import com.freeworkbench.app.data.model.CustomSourceKind
import com.freeworkbench.app.data.model.DiscoverySummary
import com.freeworkbench.app.data.model.FreeChannel
import com.freeworkbench.app.data.model.ProviderKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

data class DiscoveryOutput(
    val mergedChannels: List<FreeChannel>,
    val summary: DiscoverySummary,
)

/**
 * Automatically probes public keyless AI networks and Hugging Face Spaces API to build a
 * constantly fresh pool of zero-key models across Chat, Image, and Video modalities.
 */
class ChannelDiscoveryEngine(
    private val client: OkHttpClient = HttpClients.probeClient,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun discoverAll(
        existingChannels: List<FreeChannel>,
        customSources: List<CustomChannelSource> = emptyList(),
        includeTinyModels: Boolean = true,
    ): DiscoveryOutput = withContext(Dispatchers.IO) {
        val notes = mutableListOf<String>()

        val discovered = coroutineScope {
            val jobs = listOf(
                async { probeLlm7FreeModels(notes) },
                async { probePollinationsText(notes) },
                async { probePollinationsImage(notes) },
                async { probeAiHordeText(includeTinyModels, notes) },
                async { probeAiHordeImage(notes) },
                async { probeHfSpaces(ChannelModality.IMAGE, listOf("flux-1-schnell", "sdxl-lightning"), notes) },
                async { probeHfSpaces(ChannelModality.VIDEO, listOf("ltx-video", "wan2", "text-to-video"), notes) },
                async { probeHfSpaces(ChannelModality.CHAT, listOf("llama-3.2", "qwen-chat"), notes) },
                async { probeCustomSources(customSources, notes) },
            )
            jobs.awaitAll().flatten()
        }

        val base = if (existingChannels.isEmpty()) ChannelCatalog.builtInSeedChannels() else existingChannels
        val existingIds = base.map { it.id }.toSet()
        val merged = mergeChannels(base, discovered)
        val newlyAdded = merged.filter { it.id !in existingIds }

        val summary = DiscoverySummary(
            scannedAtMs = System.currentTimeMillis(),
            chatAdded = newlyAdded.count { it.modality == ChannelModality.CHAT },
            imageAdded = newlyAdded.count { it.modality == ChannelModality.IMAGE },
            videoAdded = newlyAdded.count { it.modality == ChannelModality.VIDEO },
            totalOnline = merged.count { it.enabled && !it.isCoolingDown() },
            notes = notes.toList(),
        )
        DiscoveryOutput(mergedChannels = merged, summary = summary)
    }

    private fun fetchString(url: String, headers: Map<String, String> = emptyMap()): String? {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClients.USER_AGENT)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        return runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    private fun probeLlm7FreeModels(notes: MutableList<String>): List<FreeChannel> {
        val raw = fetchString("https://api.llm7.io/v1/models") ?: return emptyList()
        val list = parseLlm7Models(raw)
        if (list.isNotEmpty()) synchronized(notes) { notes += "LLM7 发现 ${list.size} 个免Key聊天模型" }
        return list
    }

    private fun probePollinationsText(notes: MutableList<String>): List<FreeChannel> {
        val raw = fetchString("https://text.pollinations.ai/models") ?: return emptyList()
        val list = parsePollinationsTextModels(raw)
        if (list.isNotEmpty()) synchronized(notes) { notes += "Pollinations 发现 ${list.size} 个免Key文本通道" }
        return list
    }

    private fun probePollinationsImage(notes: MutableList<String>): List<FreeChannel> {
        val raw = fetchString("https://image.pollinations.ai/models") ?: return emptyList()
        val list = parsePollinationsImageModels(raw)
        if (list.isNotEmpty()) synchronized(notes) { notes += "Pollinations 发现 ${list.size} 个免Key生图模型" }
        return list
    }

    private fun probeAiHordeText(includeTinyModels: Boolean, notes: MutableList<String>): List<FreeChannel> {
        val raw = fetchString(
            "https://oai.aihorde.net/v1/models",
            headers = mapOf("Authorization" to "Bearer 0000000000"),
        ) ?: return emptyList()
        val list = parseAiHordeTextModels(raw, includeTinyModels)
        if (list.isNotEmpty()) synchronized(notes) { notes += "AI Horde 在线社区聊天模型 ${list.size} 个" }
        return list
    }

    private fun probeAiHordeImage(notes: MutableList<String>): List<FreeChannel> {
        val raw = fetchString("https://aihorde.net/api/v2/status/models?type=image&model_state=known")
            ?: return emptyList()
        val list = parseAiHordeImageModels(raw, limit = 16)
        if (list.isNotEmpty()) synchronized(notes) { notes += "AI Horde 在线生图模型精选 ${list.size} 个" }
        return list
    }

    private fun probeHfSpaces(
        modality: ChannelModality,
        searchTerms: List<String>,
        notes: MutableList<String>,
    ): List<FreeChannel> {
        val collected = linkedMapOf<String, FreeChannel>()
        for (term in searchTerms) {
            val url = "https://huggingface.co/api/spaces?search=$term&sort=likes&direction=-1&limit=8" +
                "&expand[]=runtime&expand[]=subdomain&expand[]=sdk&expand[]=likes"
            val raw = fetchString(url) ?: continue
            val parsed = parseHfSpaces(raw, modality)
            for (ch in parsed) {
                collected.putIfAbsent(ch.id, ch)
            }
        }
        val list = collected.values.take(6)
        if (list.isNotEmpty()) {
            val label = when (modality) {
                ChannelModality.CHAT -> "聊天"
                ChannelModality.IMAGE -> "生图"
                ChannelModality.VIDEO -> "视频"
            }
            synchronized(notes) { notes += "Hugging Face Spaces 扫描到 ${list.size} 个运行中${label}节点" }
        }
        return list
    }

    private fun probeCustomSources(
        sources: List<CustomChannelSource>,
        notes: MutableList<String>,
    ): List<FreeChannel> {
        val results = mutableListOf<FreeChannel>()
        for (src in sources.filter { it.enabled }) {
            when (src.kind) {
                CustomSourceKind.OPENAI_COMPAT_URL -> {
                    val base = src.url.trimEnd('/')
                    val modelsUrl = if (base.endsWith("/v1")) "$base/models" else "$base/v1/models"
                    val raw = fetchString(modelsUrl)
                    val discoveredIds = if (raw != null) parseGenericOpenAiModelIds(raw) else emptyList()
                    val modelIds = when {
                        discoveredIds.isNotEmpty() -> discoveredIds.take(12)
                        src.optionalModelId.isNotBlank() -> listOf(src.optionalModelId)
                        else -> listOf("default")
                    }
                    modelIds.forEachIndexed { idx, modelId ->
                        results += FreeChannel(
                            id = "custom-oai::${src.id}::$modelId",
                            modality = ChannelModality.CHAT,
                            provider = ProviderKind.CUSTOM_OPENAI,
                            providerDisplayName = src.name.ifBlank { "自定义通道" },
                            modelId = modelId,
                            displayName = modelId,
                            endpointUrl = if (base.endsWith("/v1")) base else "$base/v1",
                            apiKeyOverride = "unused",
                            extraTag = "自定义免Key",
                            priority = 32 + idx,
                            discovered = true,
                        )
                    }
                }

                CustomSourceKind.HF_SPACE_ID -> {
                    val cleaned = src.url
                        .removePrefix("https://huggingface.co/spaces/")
                        .removePrefix("https://")
                        .removeSuffix(".hf.space")
                        .trim('/')
                    val sub = cleaned.lowercase().replace("/", "-").replace("_", "-").replace(".", "-")
                    val provider = when (src.modality) {
                        ChannelModality.CHAT -> ProviderKind.HF_GRADIO_CHAT
                        ChannelModality.IMAGE -> ProviderKind.HF_GRADIO_IMAGE
                        ChannelModality.VIDEO -> ProviderKind.HF_GRADIO_VIDEO_T2V
                    }
                    results += FreeChannel(
                        id = "custom-hf::$sub",
                        modality = src.modality,
                        provider = provider,
                        providerDisplayName = "HF Space",
                        modelId = src.name.ifBlank { cleaned },
                        displayName = src.name.ifBlank { cleaned },
                        endpointUrl = "https://$sub.hf.space",
                        extraTag = "自定义 Space",
                        priority = 28,
                        discovered = true,
                    )
                }

                CustomSourceKind.REMOTE_MANIFEST_JSON -> {
                    val raw = fetchString(src.url) ?: continue
                    runCatching {
                        val list = json.decodeFromString<List<FreeChannel>>(raw)
                        results += list.map { it.copy(discovered = true) }
                        synchronized(notes) { notes += "订阅源「${src.name}」同步 ${list.size} 个通道" }
                    }
                }
            }
        }
        return results
    }

    companion object {
        private val parserJson = Json { ignoreUnknownKeys = true; isLenient = true }

        fun parseLlm7Models(rawJson: String): List<FreeChannel> = runCatching {
            val root = parserJson.parseToJsonElement(rawJson).jsonObject
            val data = root["data"]?.jsonArray ?: return@runCatching emptyList()
            data.mapNotNull { elem ->
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val usageBasedOnly = obj["usage_based_only"]?.jsonPrimitive?.booleanOrNull ?: true
                val tier = obj["tier"]?.jsonPrimitive?.content.orEmpty()
                // Only keep genuine keyless free-tier models (turbo / non usage-based)
                if (usageBasedOnly) return@mapNotNull null
                if (tier.equals("pro", ignoreCase = true)) return@mapNotNull null
                FreeChannel(
                    id = "llm7::$id",
                    modality = ChannelModality.CHAT,
                    provider = ProviderKind.LLM7,
                    providerDisplayName = "LLM7",
                    modelId = id,
                    displayName = id,
                    endpointUrl = "https://api.llm7.io/v1",
                    apiKeyOverride = "unused",
                    extraTag = if (tier.isNotBlank()) "${tier.replaceFirstChar { it.uppercase() }} 免费" else "免Key",
                    priority = 18,
                    discovered = true,
                )
            }
        }.getOrDefault(emptyList())

        fun parsePollinationsTextModels(rawJson: String): List<FreeChannel> = runCatching {
            val arr = parserJson.parseToJsonElement(rawJson).jsonArray
            arr.mapIndexedNotNull { idx, elem ->
                val obj = elem.jsonObject
                val name = obj["name"]?.jsonPrimitive?.content ?: return@mapIndexedNotNull null
                val tier = obj["tier"]?.jsonPrimitive?.content.orEmpty()
                val desc = obj["description"]?.jsonPrimitive?.content.orEmpty()
                if (tier.isNotBlank() && !tier.equals("anonymous", ignoreCase = true) && !tier.equals("free", ignoreCase = true)) {
                    return@mapIndexedNotNull null
                }
                FreeChannel(
                    id = "pollinations-text::$name",
                    modality = ChannelModality.CHAT,
                    provider = ProviderKind.POLLINATIONS_TEXT,
                    providerDisplayName = "Pollinations",
                    modelId = name,
                    displayName = if (desc.isNotBlank()) "$name (${desc.take(28)})" else name,
                    endpointUrl = "https://text.pollinations.ai/openai",
                    extraTag = "匿名免费",
                    priority = 10 + idx,
                    discovered = true,
                )
            }
        }.getOrDefault(emptyList())

        fun parsePollinationsImageModels(rawJson: String): List<FreeChannel> = runCatching {
            val arr = parserJson.parseToJsonElement(rawJson).jsonArray
            arr.mapIndexedNotNull { idx, elem ->
                val name = elem.jsonPrimitive.content.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                FreeChannel(
                    id = "pollinations-image::$name",
                    modality = ChannelModality.IMAGE,
                    provider = ProviderKind.POLLINATIONS_IMAGE,
                    providerDisplayName = "Pollinations",
                    modelId = name,
                    displayName = "Pollinations ${name.uppercase()}",
                    endpointUrl = "https://image.pollinations.ai/prompt",
                    extraTag = "极速免Key",
                    priority = 10 + idx,
                    discovered = true,
                )
            }
        }.getOrDefault(emptyList())

        fun parseAiHordeTextModels(rawJson: String, includeTinyModels: Boolean = true): List<FreeChannel> = runCatching {
            val root = parserJson.parseToJsonElement(rawJson).jsonObject
            val data = root["data"]?.jsonArray ?: return@runCatching emptyList()
            data.mapNotNull { elem ->
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val ctx = obj["context_length"]?.jsonPrimitive?.intOrNull ?: 4096
                val lower = id.lowercase()
                val isTiny = lower.contains("0.5b") || lower.contains("0.6b") || lower.contains("1b") || lower.contains("1.5b")
                if (!includeTinyModels && isTiny) return@mapNotNull null
                val scorePriority = when {
                    lower.contains("qwen4") || lower.contains("qwen3.8") || lower.contains("70b") -> 40
                    lower.contains("24b") || lower.contains("26b") || lower.contains("27b") || lower.contains("32b") || lower.contains("35b") -> 48
                    lower.contains("12b") || lower.contains("14b") || lower.contains("8b") || lower.contains("9b") -> 58
                    lower.contains("3b") || lower.contains("4b") || lower.contains("7b") -> 68
                    else -> 88
                }
                val shortName = id.substringAfter('/')
                FreeChannel(
                    id = "aihorde-text::$id",
                    modality = ChannelModality.CHAT,
                    provider = ProviderKind.AI_HORDE_TEXT,
                    providerDisplayName = "AI Horde",
                    modelId = id,
                    displayName = shortName,
                    endpointUrl = "https://oai.aihorde.net/v1",
                    apiKeyOverride = "0000000000",
                    extraTag = if (isTiny) "超轻兜底 · ${ctx / 1024}K" else "社区算力 · ${ctx / 1024}K",
                    priority = scorePriority,
                    discovered = true,
                )
            }.sortedBy { it.priority }
        }.getOrDefault(emptyList())

        fun parseAiHordeImageModels(rawJson: String, limit: Int = 16): List<FreeChannel> = runCatching {
            val arr = parserJson.parseToJsonElement(rawJson).jsonArray
            arr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val name = obj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val workers = obj["count"]?.jsonPrimitive?.intOrNull ?: 0
                val eta = obj["eta"]?.jsonPrimitive?.intOrNull ?: 999
                if (workers <= 0) return@mapNotNull null
                val lower = name.lowercase()
                // Skip explicit NSFW-titled community models in default auto-discovery
                if (lower.contains("nsfw") || lower.contains("hentai") || lower.contains("porn")) {
                    return@mapNotNull null
                }
                Triple(name, workers, eta)
            }
                .sortedWith(compareBy<Triple<String, Int, Int>> { it.third }.thenByDescending { it.second })
                .take(limit)
                .mapIndexed { idx, (name, workers, eta) ->
                    FreeChannel(
                        id = "aihorde-img::$name",
                        modality = ChannelModality.IMAGE,
                        provider = ProviderKind.AI_HORDE_IMAGE,
                        providerDisplayName = "AI Horde",
                        modelId = name,
                        displayName = name,
                        endpointUrl = "https://aihorde.net/api/v2",
                        apiKeyOverride = "0000000000",
                        extraTag = "${workers}节点 · 约${eta}s",
                        priority = 35 + idx,
                        discovered = true,
                        workerCount = workers,
                        estimatedEtaSec = eta,
                    )
                }
        }.getOrDefault(emptyList())

        fun parseHfSpaces(rawJson: String, modality: ChannelModality): List<FreeChannel> = runCatching {
            val arr = parserJson.parseToJsonElement(rawJson).jsonArray
            arr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val sdk = obj["sdk"]?.jsonPrimitive?.content ?: return@mapNotNull null
                if (!sdk.equals("gradio", ignoreCase = true)) return@mapNotNull null
                val stage = (obj["runtime"] as? JsonObject)?.get("stage")?.jsonPrimitive?.content.orEmpty()
                if (stage != "RUNNING") return@mapNotNull null
                val subdomain = obj["subdomain"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val likes = obj["likes"]?.jsonPrimitive?.intOrNull ?: 0
                val lower = id.lowercase()

                // Basic relevance filter per modality to avoid unrelated tools (e.g. TTS/OCR/Upscaler)
                val provider = when (modality) {
                    ChannelModality.CHAT -> {
                        if (lower.contains("image") || lower.contains("video") || lower.contains("tts") || lower.contains("ocr") || lower.contains("edit")) {
                            return@mapNotNull null
                        }
                        ProviderKind.HF_GRADIO_CHAT
                    }
                    ChannelModality.IMAGE -> {
                        if (lower.contains("edit") || lower.contains("img2img") || lower.contains("video") || lower.contains("3d") || lower.contains("angles")) {
                            return@mapNotNull null
                        }
                        ProviderKind.HF_GRADIO_IMAGE
                    }
                    ChannelModality.VIDEO -> {
                        if (lower.contains("upscaler") || lower.contains("audio")) return@mapNotNull null
                        if (lower.contains("wan2") && !lower.contains("t2v")) {
                            ProviderKind.HF_GRADIO_VIDEO_I2V
                        } else {
                            ProviderKind.HF_GRADIO_VIDEO_T2V
                        }
                    }
                }
                val prefix = when (modality) {
                    ChannelModality.CHAT -> "hf-chat"
                    ChannelModality.IMAGE -> "hf-img"
                    ChannelModality.VIDEO -> "hf-vid"
                }
                val friendly = id.substringAfter('/')
                FreeChannel(
                    id = "$prefix::$subdomain",
                    modality = modality,
                    provider = provider,
                    providerDisplayName = "HF ZeroGPU",
                    modelId = friendly,
                    displayName = friendly,
                    endpointUrl = "https://$subdomain.hf.space",
                    extraTag = if (provider == ProviderKind.HF_GRADIO_VIDEO_I2V) "图生视频 · ${likes}★" else "ZeroGPU · ${likes}★",
                    priority = when (modality) {
                        ChannelModality.CHAT -> 78
                        ChannelModality.IMAGE -> 26
                        ChannelModality.VIDEO -> if (provider == ProviderKind.HF_GRADIO_VIDEO_T2V) 24 else 38
                    },
                    discovered = true,
                    workerCount = likes,
                )
            }
        }.getOrDefault(emptyList())

        fun parseGenericOpenAiModelIds(rawJson: String): List<String> = runCatching {
            val root = parserJson.parseToJsonElement(rawJson)
            val arr: JsonArray = when (root) {
                is JsonArray -> root
                is JsonObject -> root["data"]?.jsonArray ?: root["models"]?.jsonArray ?: return@runCatching emptyList()
                else -> return@runCatching emptyList()
            }
            arr.mapNotNull { elem ->
                when (elem) {
                    is JsonObject -> elem["id"]?.jsonPrimitive?.content ?: elem["name"]?.jsonPrimitive?.content
                    else -> elem.jsonPrimitive.content
                }
            }
        }.getOrDefault(emptyList())

        fun mergeChannels(existing: List<FreeChannel>, incoming: List<FreeChannel>): List<FreeChannel> {
            val byId = linkedMapOf<String, FreeChannel>()
            for (ch in existing) {
                byId[ch.id] = ch
            }
            for (inc in incoming) {
                val prev = byId[inc.id]
                if (prev == null) {
                    byId[inc.id] = inc
                } else {
                    // Preserve user enabled toggle, cooldown, stats, and custom gradio endpoint if already known
                    byId[inc.id] = prev.copy(
                        workerCount = if (inc.workerCount > 0) inc.workerCount else prev.workerCount,
                        estimatedEtaSec = if (inc.estimatedEtaSec > 0) inc.estimatedEtaSec else prev.estimatedEtaSec,
                        extraTag = if (inc.extraTag.isNotBlank() && prev.discovered) inc.extraTag else prev.extraTag,
                    )
                }
            }
            return byId.values.sortedWith(compareBy<FreeChannel> { it.modality.ordinal }.thenBy { it.priority }.thenBy { it.id })
        }
    }
}
