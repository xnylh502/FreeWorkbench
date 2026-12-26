package com.freeworkbench.app

import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.network.GradioInvokeRequest
import com.freeworkbench.app.data.network.GradioPayloadBuilder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class GradioPayloadBuilderTest {

    @Test
    fun `builds exact positional payload for LTX-Video text-to-video Gradio schema`() {
        val infoJson = """
            {
              "named_endpoints": {
                "/text_to_video": {
                  "parameters": [
                    {"parameter_name": "prompt", "component": "Textbox", "parameter_has_default": true, "parameter_default": "default"},
                    {"parameter_name": "negative_prompt", "component": "Textbox", "parameter_has_default": true, "parameter_default": "blurry"},
                    {"parameter_name": "input_image_filepath", "component": "Textbox", "parameter_has_default": true, "parameter_default": null},
                    {"parameter_name": "height_ui", "component": "Slider", "parameter_has_default": true, "parameter_default": 512},
                    {"parameter_name": "width_ui", "component": "Slider", "parameter_has_default": true, "parameter_default": 704},
                    {"parameter_name": "mode", "component": "Dropdown", "parameter_has_default": true, "parameter_default": "image-to-video"},
                    {"parameter_name": "duration_ui", "component": "Slider", "parameter_has_default": true, "parameter_default": 2}
                  ],
                  "returns": [{"component": "Video"}, {"component": "Number"}]
                }
              }
            }
        """.trimIndent()

        val specs = GradioPayloadBuilder.parseInfoSpecs(infoJson)
        val best = GradioPayloadBuilder.selectBestEndpoint(specs, "/text_to_video", ChannelModality.VIDEO)
        assertNotNull(best)

        val payload = GradioPayloadBuilder.buildPositionalData(
            best!!,
            GradioInvokeRequest(
                modality = ChannelModality.VIDEO,
                prompt = "a cat surfing ocean waves",
                width = 704,
                height = 512,
                durationSec = 3,
                isImageToVideo = false,
            ),
        )

        assertEquals(7, payload.size)
        assertEquals("a cat surfing ocean waves", payload[0].jsonPrimitive.content)
        assertEquals("512", payload[3].jsonPrimitive.content)
        assertEquals("704", payload[4].jsonPrimitive.content)
        assertEquals("text-to-video", payload[5].jsonPrimitive.content)
        assertEquals("3", payload[6].jsonPrimitive.content)
    }

    @Test
    fun `extracts media URL from both Gradio Video nested object and direct Image object`() {
        val videoData = Json.parseToJsonElement(
            """[{"video":{"url":"https://demo.hf.space/gradio_api/file=/tmp/out.mp4","path":"/tmp/out.mp4"},"subtitles":null}, 42]""",
        )
        assertEquals(
            "https://demo.hf.space/gradio_api/file=/tmp/out.mp4",
            GradioPayloadBuilder.extractMediaUrl(videoData, "https://demo.hf.space"),
        )

        val relativeImageData = Json.parseToJsonElement(
            """[{"url":"/gradio_api/file=/tmp/image.webp"}]""",
        )
        assertEquals(
            "https://flux.hf.space/gradio_api/file=/tmp/image.webp",
            GradioPayloadBuilder.extractMediaUrl(relativeImageData, "https://flux.hf.space"),
        )
    }
}
