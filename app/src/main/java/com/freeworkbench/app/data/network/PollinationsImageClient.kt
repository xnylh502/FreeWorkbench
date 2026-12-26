package com.freeworkbench.app.data.network

import com.freeworkbench.app.data.model.ChannelFailureException
import com.freeworkbench.app.data.model.FailureKind
import com.freeworkbench.app.data.model.FreeChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder

class PollinationsImageClient(
    private val client: OkHttpClient = HttpClients.mediaClient,
) {
    suspend fun generateImage(
        channel: FreeChannel,
        prompt: String,
        width: Int,
        height: Int,
        outputFile: File,
    ): String = withContext(Dispatchers.IO) {
        val safePrompt = URLEncoder.encode(prompt.take(600), "UTF-8").replace("+", "%20")
        val seed = (100_000..9_999_999).random()
        val clampedW = width.coerceIn(512, 1024)
        val clampedH = height.coerceIn(512, 1024)
        val base = channel.endpointUrl.trimEnd('/')
        val url = "$base/$safePrompt?width=$clampedW&height=$clampedH&seed=$seed&nologo=true" +
            if (channel.modelId.isNotBlank()) "&model=${URLEncoder.encode(channel.modelId, "UTF-8")}" else ""

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClients.USER_AGENT)
            .header("Accept", "image/*")
            .get()
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errText = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    throw OpenAiCompatClient.classifyHttpFailure(resp.code, resp.header("Retry-After"), errText)
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                if (!contentType.startsWith("image/") || bytes.size < 2_048) {
                    val preview = bytes.decodeToString().take(80)
                    if (preview.contains("limit", ignoreCase = true) || preview.contains("rate", ignoreCase = true)) {
                        throw ChannelFailureException(FailureKind.RATE_LIMITED, "Pollinations 冷却中 (45s/次)", 48)
                    }
                    throw ChannelFailureException(FailureKind.EMPTY_RESPONSE, "返回非有效图像数据", 45)
                }
                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(bytes)
                url
            }
        } catch (e: ChannelFailureException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw ChannelFailureException(FailureKind.TIMEOUT, "生图响应超时", 45)
        } catch (e: IOException) {
            throw ChannelFailureException(FailureKind.NETWORK_ERROR, "网络异常: ${e.message?.take(50) ?: "IO"}", 30)
        }
    }
}
