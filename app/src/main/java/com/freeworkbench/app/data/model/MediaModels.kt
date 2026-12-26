package com.freeworkbench.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class AspectRatioOption(
    val label: String,
    val width: Int,
    val height: Int,
) {
    SQUARE("1:1", 768, 768),
    PORTRAIT_3_4("3:4", 768, 1024),
    LANDSCAPE_4_3("4:3", 1024, 768),
    WIDE_16_9("16:9", 1024, 576),
    TALL_9_16("9:16", 576, 1024),
}

enum class ImageStylePreset(val label: String, val promptSuffix: String) {
    NONE("原味提示词", ""),
    CINEMATIC("电影光影", "cinematic lighting, 35mm film grain, ultra detailed, dramatic atmosphere"),
    ANIME("日系二次元", "anime key visual, vibrant colors, crisp line art, studio quality illustration"),
    REALISTIC("写实摄影", "photorealistic, shot on 85mm lens, natural lighting, sharp focus, 8k"),
    WATERCOLOR("水彩插画", "delicate watercolor painting, soft brush strokes, artistic paper texture"),
    CYBERPUNK("赛博朋克", "cyberpunk neon city, rain reflections, futuristic synthwave aesthetic"),
    MINIMAL("极简设计", "minimalist editorial illustration, clean geometric composition, soft tones"),
}

@Serializable
enum class MediaJobStatus {
    GENERATING,
    COMPLETED,
    EXHAUSTED,
    CANCELLED,
}

@Serializable
data class GeneratedImageItem(
    val id: String,
    val prompt: String,
    val translatedPrompt: String = "",
    val negativePrompt: String = "",
    val styleLabel: String = "",
    val width: Int = 768,
    val height: Int = 768,
    val localFilePath: String = "",
    val remoteUrl: String = "",
    val status: MediaJobStatus = MediaJobStatus.GENERATING,
    val finalModelId: String = "",
    val finalProviderName: String = "",
    val switchAxis: List<SwitchHop> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Serializable
enum class VideoGenerationMode(val label: String) {
    TEXT_TO_VIDEO("文生视频"),
    IMAGE_TO_VIDEO("图生视频"),
}

@Serializable
enum class VideoResolutionOption(
    val label: String,
    val width: Int,
    val height: Int,
) {
    LANDSCAPE("横屏 704×512", 704, 512),
    SQUARE("方屏 512×512", 512, 512),
    WIDE("宽屏 896×512", 896, 512),
}

@Serializable
data class GeneratedVideoItem(
    val id: String,
    val prompt: String,
    val translatedPrompt: String = "",
    val negativePrompt: String = "",
    val mode: VideoGenerationMode = VideoGenerationMode.TEXT_TO_VIDEO,
    val sourceImagePath: String = "",
    val width: Int = 704,
    val height: Int = 512,
    val durationSec: Int = 2,
    val localFilePath: String = "",
    val remoteUrl: String = "",
    val status: MediaJobStatus = MediaJobStatus.GENERATING,
    val finalModelId: String = "",
    val finalProviderName: String = "",
    val switchAxis: List<SwitchHop> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
)
