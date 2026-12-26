package com.freeworkbench.app.data.network

import com.freeworkbench.app.data.model.ChannelFailureException
import com.freeworkbench.app.data.model.FailureKind
import com.freeworkbench.app.data.model.FreeChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Keyless community distributed image generator via AI Horde v2 async API (anonymous key 0000000000).
 * Clamps anonymous dimensions to <= 576px (multiple of 64) so requests never require paid Kudos,
 * and auto-bails to the next channel if the anonymous queue ETA exceeds the acceptable threshold.
 */
class AiHordeImageClient(
    private val client: OkHttpClient = HttpClients.mediaClient,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun generateImage(
        channel: FreeChannel,
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        outputFile: File,
        onQueueProgress: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val apiKey = channel.apiKeyOverride.ifBlank { "0000000000" }
        val base = channel.endpointUrl.trimEnd('/')
        val combinedPrompt = if (negativePrompt.isNotBlank()) "$prompt ### $negativePrompt" else prompt

        // Anonymous AI Horde requests must stay <= 576x576 and steps <= 25 to avoid Kudos rejection
        val safeW = clampMultipleOf64(width, maxVal = 576)
        val safeH = clampMultipleOf64(height, maxVal = 576)

        val payload = buildJsonObject {
            put("prompt", JsonPrimitive(combinedPrompt))
            put("models", buildJsonArray { add(JsonPrimitive(channel.modelId)) })
            put("nsfw", JsonPrimitive(false))
            put("censor_nsfw", JsonPrimitive(true))
            put("r2", JsonPrimitive(true))
            put(
                "params",
                buildJsonObject {
                    put("width", JsonPrimitive(safeW))
                    put("height", JsonPrimitive(safeH))
                    put("steps", JsonPrimitive(20))
                    put("n", JsonPrimitive(1))
                    put("cfg_scale", JsonPrimitive(7.0))
                },
            )
        }.toString()

        val submitReq = Request.Builder()
            .url("$base/generate/async")
            .header("User-Agent", HttpClients.USER_AGENT)
            .header("Client-Agent", "FreeWorkbench:1.0:android")
            .header("apikey", apiKey)
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        val jobId = try {
            client.newCall(submitReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw OpenAiCompatClient.classifyHttpFailure(resp.code, resp.header("Retry-After"), raw)
                }
                val obj = json.parseToJsonElement(raw).jsonObject
                obj["id"]?.jsonPrimitive?.content
                    ?: throw ChannelFailureException(FailureKind.SERVER_ERROR, "AI Horde 未返回任务 ID")
            }
        } catch (e: ChannelFailureException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw ChannelFailureException(FailureKind.TIMEOUT, "AI Horde 提交超时")
        } catch (e: IOException) {
            throw ChannelFailureException(FailureKind.NETWORK_ERROR, "AI Horde 网络异常")
        }

        // Poll queue up to ~70s; if queue wait time is huge (> 120s), failover immediately!
        val startMs = System.currentTimeMillis()
        while (isActive) {
            delay(2_800)
            val checkReq = Request.Builder()
                .url("$base/generate/check/$jobId")
                .header("User-Agent", HttpClients.USER_AGENT)
                .header("Client-Agent", "FreeWorkbench:1.0:android")
                .get()
                .build()

            val checkObj = try {
                client.newCall(checkReq).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw OpenAiCompatClient.classifyHttpFailure(resp.code, resp.header("Retry-After"), raw)
                    }
                    json.parseToJsonElement(raw).jsonObject
                }
            } catch (e: ChannelFailureException) {
                throw e
            } catch (e: IOException) {
                throw ChannelFailureException(FailureKind.NETWORK_ERROR, "轮询 AI Horde 队列中断")
            }

            val done = checkObj["done"]?.jsonPrimitive?.booleanOrNull == true
            val faulted = checkObj["faulted"]?.jsonPrimitive?.booleanOrNull == true
            val isPossible = checkObj["is_possible"]?.jsonPrimitive?.booleanOrNull ?: true
            val queuePos = checkObj["queue_position"]?.jsonPrimitive?.intOrNull ?: 0
            val waitSec = checkObj["wait_time"]?.jsonPrimitive?.intOrNull ?: 0

            if (faulted || !isPossible) {
                throw ChannelFailureException(FailureKind.QUEUE_BUSY, "当前无可用社区节点，切换下一通道", 90)
            }
            if (done) break

            onQueueProgress("队列 #$queuePos · 预计 ${waitSec}s")

            val elapsedSec = (System.currentTimeMillis() - startMs) / 1000L
            if (waitSec > 130 && elapsedSec > 8) {
                throw ChannelFailureException(FailureKind.QUEUE_BUSY, "排队预计 ${waitSec}s 过久，自动切换更快通道", 90)
            }
            if (elapsedSec > 75) {
                throw ChannelFailureException(FailureKind.TIMEOUT, "等待超时 (${elapsedSec}s)，切换下一通道", 60)
            }
        }

        val statusReq = Request.Builder()
            .url("$base/generate/status/$jobId")
            .header("User-Agent", HttpClients.USER_AGENT)
            .header("Client-Agent", "FreeWorkbench:1.0:android")
            .get()
            .build()

        val imageUrl = client.newCall(statusReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw OpenAiCompatClient.classifyHttpFailure(resp.code, resp.header("Retry-After"), raw)
            }
            val obj = json.parseToJsonElement(raw).jsonObject
            val gens = obj["generations"]?.jsonArray
            gens?.firstOrNull()?.jsonObject?.get("img")?.jsonPrimitive?.content
                ?: throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "AI Horde 未返回图片链接")
        }

        if (imageUrl.startsWith("http://") || imageUrl.startsWith("https://")) {
            val dlReq = Request.Builder().url(imageUrl).header("User-Agent", HttpClients.USER_AGENT).get().build()
            client.newCall(dlReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw ChannelFailureException(FailureKind.SERVER_ERROR, "下载生成图失败 HTTP ${resp.code}")
                }
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                if (bytes.size < 1024) throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "图片数据损坏")
                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(bytes)
            }
            imageUrl
        } else {
            val decoded = android.util.Base64.decode(imageUrl, android.util.Base64.DEFAULT)
            outputFile.parentFile?.mkdirs()
            outputFile.writeBytes(decoded)
            ""
        }
    }

    companion object {
        fun clampMultipleOf64(size: Int, minVal: Int = 384, maxVal: Int = 576): Int {
            val clamped = size.coerceIn(minVal, maxVal)
            return ((clamped / 64) * 64).coerceIn(minVal, maxVal)
        }
    }
}
