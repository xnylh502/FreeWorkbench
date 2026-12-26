package com.freeworkbench.app.data.network

import com.freeworkbench.app.data.model.ChannelFailureException
import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.FailureKind
import com.freeworkbench.app.data.model.FreeChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

data class GradioEndpointSpec(
    val apiName: String,
    val parameters: List<GradioParamSpec>,
    val returnComponents: List<String>,
)

data class GradioParamSpec(
    val name: String,
    val component: String,
    val hasDefault: Boolean,
    val defaultValue: JsonElement?,
)

data class GradioInvokeRequest(
    val modality: ChannelModality,
    val prompt: String,
    val negativePrompt: String = "",
    val width: Int = 768,
    val height: Int = 768,
    val durationSec: Int = 2,
    val uploadedImagePath: String? = null,
    val isImageToVideo: Boolean = false,
)

/**
 * Pure schema matching & positional argument builder for Gradio v4/v5 `/gradio_api/info` specs.
 * Allows calling arbitrary live Hugging Face Spaces (Chat, Image, Video T2V/I2V) dynamically.
 */
object GradioPayloadBuilder {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseInfoSpecs(rawJson: String): List<GradioEndpointSpec> = runCatching {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val named = root["named_endpoints"]?.jsonObject ?: return@runCatching emptyList()
        named.entries.map { (epName, specElem) ->
            val specObj = specElem.jsonObject
            val params = specObj["parameters"]?.jsonArray.orEmpty().map { pElem ->
                val pObj = pElem.jsonObject
                GradioParamSpec(
                    name = pObj["parameter_name"]?.jsonPrimitive?.content.orEmpty(),
                    component = pObj["component"]?.jsonPrimitive?.content.orEmpty(),
                    hasDefault = pObj["parameter_has_default"]?.jsonPrimitive?.booleanOrNull == true,
                    defaultValue = pObj["parameter_default"],
                )
            }
            val returns = specObj["returns"]?.jsonArray.orEmpty().mapNotNull { rElem ->
                rElem.jsonObject["component"]?.jsonPrimitive?.content
            }
            GradioEndpointSpec(apiName = epName, parameters = params, returnComponents = returns)
        }
    }.getOrDefault(emptyList())

    fun selectBestEndpoint(
        specs: List<GradioEndpointSpec>,
        preferredEndpoint: String,
        modality: ChannelModality,
    ): GradioEndpointSpec? {
        if (specs.isEmpty()) return null
        if (preferredEndpoint.isNotBlank()) {
            val normalized = if (preferredEndpoint.startsWith("/")) preferredEndpoint else "/$preferredEndpoint"
            specs.firstOrNull { it.apiName == normalized }?.let { return it }
        }
        return when (modality) {
            ChannelModality.IMAGE -> specs.firstOrNull { spec ->
                spec.returnComponents.any { it.equals("Image", ignoreCase = true) || it.equals("Gallery", ignoreCase = true) } &&
                    spec.parameters.any { it.component.equals("Textbox", ignoreCase = true) }
            }
            ChannelModality.VIDEO -> specs.firstOrNull { spec ->
                spec.returnComponents.any { it.equals("Video", ignoreCase = true) } &&
                    spec.parameters.any { it.component.equals("Textbox", ignoreCase = true) }
            }
            ChannelModality.CHAT -> specs.firstOrNull { spec ->
                spec.parameters.any { it.component.equals("Textbox", ignoreCase = true) } &&
                    spec.returnComponents.any {
                        it.equals("Textbox", ignoreCase = true) ||
                            it.equals("Markdown", ignoreCase = true) ||
                            it.equals("Chatbot", ignoreCase = true) ||
                            it.equals("Json", ignoreCase = true)
                    }
            }
        }
    }

    fun buildPositionalData(spec: GradioEndpointSpec, req: GradioInvokeRequest): JsonArray {
        var promptAssigned = false
        val values = spec.parameters.map { param ->
            val lowerName = param.name.lowercase()
            val lowerComp = param.component.lowercase()
            when {
                lowerComp == "image" && req.uploadedImagePath != null -> {
                    buildJsonObject {
                        put("path", JsonPrimitive(req.uploadedImagePath))
                        put(
                            "meta",
                            buildJsonObject { put("_type", JsonPrimitive("gradio.FileData")) },
                        )
                    }
                }
                lowerName.contains("input_image") && lowerComp == "textbox" && req.uploadedImagePath != null -> {
                    JsonPrimitive(req.uploadedImagePath)
                }
                lowerName.contains("negative") && lowerComp == "textbox" -> {
                    if (req.negativePrompt.isNotBlank()) JsonPrimitive(req.negativePrompt)
                    else param.defaultValue ?: JsonPrimitive("")
                }
                (lowerName.contains("prompt") || lowerName == "message" || lowerName == "text" || (!promptAssigned && lowerComp == "textbox" && !lowerName.contains("filepath") && !lowerName.contains("path"))) -> {
                    promptAssigned = true
                    JsonPrimitive(req.prompt)
                }
                lowerName == "mode" && req.modality == ChannelModality.VIDEO -> {
                    JsonPrimitive(if (req.isImageToVideo) "image-to-video" else "text-to-video")
                }
                lowerName.contains("width") && (lowerComp == "slider" || lowerComp == "number") -> {
                    JsonPrimitive(req.width)
                }
                lowerName.contains("height") && (lowerComp == "slider" || lowerComp == "number") -> {
                    JsonPrimitive(req.height)
                }
                lowerName.contains("duration") && (lowerComp == "slider" || lowerComp == "number") -> {
                    JsonPrimitive(req.durationSec)
                }
                lowerName.contains("randomize") && lowerComp == "checkbox" -> {
                    JsonPrimitive(true)
                }
                param.defaultValue != null && param.defaultValue != JsonNull -> param.defaultValue
                lowerComp == "checkbox" -> JsonPrimitive(true)
                lowerComp == "slider" || lowerComp == "number" -> JsonPrimitive(0)
                lowerComp == "textbox" -> JsonNull
                else -> JsonNull
            }
        }
        return JsonArray(values)
    }

    fun extractMediaUrl(dataElement: JsonElement, baseUrl: String): String? {
        val cleanBase = baseUrl.trimEnd('/')
        fun resolve(raw: String): String = when {
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            raw.startsWith("/") -> "$cleanBase$raw"
            else -> "$cleanBase/gradio_api/file=$raw"
        }

        fun walk(el: JsonElement): String? = when (el) {
            is JsonPrimitive -> {
                val s = if (el.isString) el.content else ""
                if (s.startsWith("http://") || s.startsWith("https://") || s.endsWith(".mp4") || s.endsWith(".png") || s.endsWith(".webp") || s.endsWith(".jpg")) {
                    resolve(s)
                } else null
            }
            is JsonObject -> {
                // Gradio Video returns {"video": {"url": ..., "path": ...}}
                (el["video"]?.let { walk(it) })
                    ?: (el["image"]?.let { walk(it) })
                    ?: el["url"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }?.let { resolve(it) }
                    ?: el["path"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }?.let { resolve(it) }
            }
            is JsonArray -> el.firstNotNullOfOrNull { walk(it) }
            else -> null
        }
        return walk(dataElement)
    }

    fun extractChatText(dataElement: JsonElement): String? {
        fun walk(el: JsonElement): String? = when (el) {
            is JsonPrimitive -> if (el.isString && el.content.isNotBlank()) el.content else null
            is JsonObject -> {
                el["content"]?.let { walk(it) }
                    ?: el["text"]?.let { walk(it) }
                    ?: el["response"]?.let { walk(it) }
                    ?: el["generated_text"]?.let { walk(it) }
            }
            is JsonArray -> {
                // Handle Gradio Chatbot [[user, bot]] or direct [text]
                el.lastOrNull()?.let { walk(it) } ?: el.firstNotNullOfOrNull { walk(it) }
            }
            else -> null
        }
        return walk(dataElement)
    }
}

/**
 * Live Gradio v4/v5 REST + SSE client for public Hugging Face ZeroGPU Spaces (Chat, Image, Video).
 */
class GradioSpaceClient(
    private val client: OkHttpClient = HttpClients.mediaClient,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val specCache = ConcurrentHashMap<String, Pair<String, List<GradioEndpointSpec>>>()

    private fun resolveApiInfo(baseUrl: String): Pair<String, List<GradioEndpointSpec>> {
        val cleanBase = baseUrl.trimEnd('/')
        specCache[cleanBase]?.let { return it }

        for (prefix in listOf("/gradio_api", "")) {
            val req = Request.Builder()
                .url("$cleanBase$prefix/info")
                .header("User-Agent", HttpClients.USER_AGENT)
                .get()
                .build()
            val result = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null else resp.body?.string()
                }
            }.getOrNull()
            if (!result.isNullOrBlank()) {
                val specs = GradioPayloadBuilder.parseInfoSpecs(result)
                if (specs.isNotEmpty()) {
                    val entry = prefix to specs
                    specCache[cleanBase] = entry
                    return entry
                }
            }
        }
        throw ChannelFailureException(FailureKind.SERVER_ERROR, "Space 休眠或无法读取 Gradio API", 120)
    }

    private fun uploadImageFile(baseUrl: String, prefix: String, file: File): String {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "files",
                file.name,
                file.asRequestBody("image/png".toMediaType()),
            )
            .build()
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}$prefix/upload")
            .header("User-Agent", HttpClients.USER_AGENT)
            .post(body)
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw OpenAiCompatClient.classifyHttpFailure(resp.code, resp.header("Retry-After"), raw)
            }
            val arr = json.parseToJsonElement(raw).jsonArray
            return arr.firstOrNull()?.jsonPrimitive?.content
                ?: throw ChannelFailureException(FailureKind.SERVER_ERROR, "上传参考图到 HF Space 失败")
        }
    }

    private suspend fun invokeGradioSse(
        channel: FreeChannel,
        invokeRequest: GradioInvokeRequest,
        sourceImageFile: File? = null,
        onProgress: (String) -> Unit = {},
    ): JsonElement = withContext(Dispatchers.IO) {
        val baseUrl = channel.endpointUrl.trimEnd('/')
        val (prefix, specs) = resolveApiInfo(baseUrl)
        val spec = GradioPayloadBuilder.selectBestEndpoint(specs, channel.gradioEndpoint, invokeRequest.modality)
            ?: throw ChannelFailureException(FailureKind.SERVER_ERROR, "未匹配到可用的 Gradio 端点", 180)

        val uploadedPath = if (sourceImageFile != null && sourceImageFile.exists()) {
            onProgress("正在上传参考图至 ZeroGPU...")
            uploadImageFile(baseUrl, prefix, sourceImageFile)
        } else null

        val finalReq = invokeRequest.copy(uploadedImagePath = uploadedPath)
        val dataArray = GradioPayloadBuilder.buildPositionalData(spec, finalReq)
        val epSlug = spec.apiName.trimStart('/')
        val payload = buildJsonObject { put("data", dataArray) }.toString()

        val postReq = Request.Builder()
            .url("$baseUrl$prefix/call/$epSlug")
            .header("User-Agent", HttpClients.USER_AGENT)
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        val eventId = try {
            client.newCall(postReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw OpenAiCompatClient.classifyHttpFailure(resp.code, resp.header("Retry-After"), raw)
                }
                json.parseToJsonElement(raw).jsonObject["event_id"]?.jsonPrimitive?.content
                    ?: throw ChannelFailureException(FailureKind.SERVER_ERROR, "Gradio 未返回 event_id")
            }
        } catch (e: ChannelFailureException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw ChannelFailureException(FailureKind.TIMEOUT, "HF Space 提交超时")
        } catch (e: IOException) {
            throw ChannelFailureException(FailureKind.NETWORK_ERROR, "HF Space 网络异常")
        }

        onProgress("已提交 ZeroGPU 队列，等待推理...")

        val sseReq = Request.Builder()
            .url("$baseUrl$prefix/call/$epSlug/$eventId")
            .header("User-Agent", HttpClients.USER_AGENT)
            .header("Accept", "text/event-stream")
            .get()
            .build()

        try {
            client.newCall(sseReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val raw = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    throw OpenAiCompatClient.classifyHttpFailure(resp.code, resp.header("Retry-After"), raw)
                }
                val reader = resp.body?.charStream()?.buffered()
                    ?: throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "Gradio SSE 空响应")

                var currentEvent = ""
                var latestGenerating: JsonElement? = null

                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    when {
                        trimmed.startsWith("event:") -> {
                            currentEvent = trimmed.removePrefix("event:").trim()
                        }
                        trimmed.startsWith("data:") -> {
                            val dataStr = trimmed.removePrefix("data:").trim()
                            when (currentEvent) {
                                "complete" -> {
                                    val parsed = runCatching { json.parseToJsonElement(dataStr) }.getOrNull()
                                    if (parsed != null) return@withContext parsed
                                }
                                "generating" -> {
                                    val parsed = runCatching { json.parseToJsonElement(dataStr) }.getOrNull()
                                    if (parsed != null) {
                                        latestGenerating = parsed
                                        onProgress("ZeroGPU 正在生成中...")
                                    }
                                }
                                "error" -> {
                                    val msg = dataStr.trim('"').ifBlank { "ZeroGPU 免费匿名配额暂满或节点忙" }
                                    val kind = if (msg.contains("quota", ignoreCase = true) || msg == "null") {
                                        FailureKind.QUOTA_EXHAUSTED
                                    } else {
                                        FailureKind.SERVER_ERROR
                                    }
                                    val readable = if (msg == "null") "ZeroGPU 匿名配额受限，切换下一通道" else msg.take(80)
                                    throw ChannelFailureException(kind, readable, 180)
                                }
                            }
                        }
                    }
                }
                latestGenerating ?: throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "HF Space 流结束未产出结果", 90)
            }
        } catch (e: ChannelFailureException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw ChannelFailureException(FailureKind.TIMEOUT, "HF Space 推理超时", 90)
        } catch (e: IOException) {
            throw ChannelFailureException(FailureKind.NETWORK_ERROR, "HF Space 流中断", 45)
        }
    }

    suspend fun generateChat(
        channel: FreeChannel,
        prompt: String,
        onDelta: (String) -> Unit,
    ): ChatCompletionResult {
        val resultEl = invokeGradioSse(
            channel = channel,
            invokeRequest = GradioInvokeRequest(
                modality = ChannelModality.CHAT,
                prompt = prompt,
            ),
        )
        val text = GradioPayloadBuilder.extractChatText(resultEl)?.trim()
            ?: throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "HF Chat Space 未返回文本")
        onDelta(text)
        return ChatCompletionResult(fullText = text, resolvedModelId = channel.modelId)
    }

    suspend fun generateImage(
        channel: FreeChannel,
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        outputFile: File,
        onProgress: (String) -> Unit,
    ): String {
        val resultEl = invokeGradioSse(
            channel = channel,
            invokeRequest = GradioInvokeRequest(
                modality = ChannelModality.IMAGE,
                prompt = prompt,
                negativePrompt = negativePrompt,
                width = width,
                height = height,
            ),
            onProgress = onProgress,
        )
        val remoteUrl = GradioPayloadBuilder.extractMediaUrl(resultEl, channel.endpointUrl)
            ?: throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "HF Image Space 未返回图片地址")
        downloadBinary(remoteUrl, outputFile, minBytes = 1_500)
        return remoteUrl
    }

    suspend fun generateVideo(
        channel: FreeChannel,
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        durationSec: Int,
        sourceImageFile: File?,
        outputFile: File,
        onProgress: (String) -> Unit,
    ): String {
        val resultEl = invokeGradioSse(
            channel = channel,
            invokeRequest = GradioInvokeRequest(
                modality = ChannelModality.VIDEO,
                prompt = prompt,
                negativePrompt = negativePrompt,
                width = width,
                height = height,
                durationSec = durationSec,
                isImageToVideo = sourceImageFile != null,
            ),
            sourceImageFile = sourceImageFile,
            onProgress = onProgress,
        )
        val remoteUrl = GradioPayloadBuilder.extractMediaUrl(resultEl, channel.endpointUrl)
            ?: throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "HF Video Space 未返回视频地址")
        onProgress("正在下载生成的视频文件...")
        downloadBinary(remoteUrl, outputFile, minBytes = 8_000)
        return remoteUrl
    }

    private suspend fun downloadBinary(url: String, outputFile: File, minBytes: Int) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClients.USER_AGENT)
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw ChannelFailureException(FailureKind.SERVER_ERROR, "下载媒体产物失败 HTTP ${resp.code}")
            }
            val bytes = resp.body?.bytes() ?: ByteArray(0)
            if (bytes.size < minBytes) {
                throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "媒体产物过小或损坏")
            }
            outputFile.parentFile?.mkdirs()
            outputFile.writeBytes(bytes)
        }
    }
}
