package com.freeworkbench.app

import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.network.ChannelDiscoveryEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelDiscoveryParserTest {

    @Test
    fun `filters LLM7 free turbo models and excludes usage-based pro models`() {
        val raw = """
            {
              "data": [
                {"id": "claude-opus-4-8", "tier": "pro", "usage_based_only": true},
                {"id": "gpt-oss:120b", "tier": "pro", "usage_based_only": false},
                {"id": "gemma4:31b", "tier": "turbo", "usage_based_only": false},
                {"id": "gpt-oss:20b", "tier": "turbo", "usage_based_only": false}
              ]
            }
        """.trimIndent()

        val parsed = ChannelDiscoveryEngine.parseLlm7Models(raw)
        assertEquals(listOf("gemma4:31b", "gpt-oss:20b"), parsed.map { it.modelId })
    }

    @Test
    fun `ranks AI Horde image models by fastest ETA and filters NSFW models`() {
        val raw = """
            [
              {"name": "WAI-NSFW-XL", "count": 8, "eta": 5},
              {"name": "Slow-Model", "count": 4, "eta": 600},
              {"name": "Fast-Photo", "count": 3, "eta": 18},
              {"name": "Offline-Model", "count": 0, "eta": 1}
            ]
        """.trimIndent()

        val parsed = ChannelDiscoveryEngine.parseAiHordeImageModels(raw, limit = 5)
        assertEquals(listOf("Fast-Photo", "Slow-Model"), parsed.map { it.modelId })
        assertEquals(18, parsed.first().estimatedEtaSec)
    }

    @Test
    fun `merges discovered channels while preserving existing enabled toggles and cooldowns`() {
        val existing = ChannelDiscoveryEngine.parseLlm7Models(
            """{"data":[{"id":"gemma4:31b","tier":"turbo","usage_based_only":false}]}""",
        ).map { it.copy(enabled = false, cooldownUntilMs = 999_999L) }

        val incoming = ChannelDiscoveryEngine.parseLlm7Models(
            """{"data":[{"id":"gemma4:31b","tier":"turbo","usage_based_only":false},{"id":"gpt-oss:20b","tier":"turbo","usage_based_only":false}]}""",
        )

        val merged = ChannelDiscoveryEngine.mergeChannels(existing, incoming)
        assertEquals(2, merged.size)
        val gemma = merged.first { it.modelId == "gemma4:31b" }
        assertFalse(gemma.enabled)
        assertEquals(999_999L, gemma.cooldownUntilMs)
        assertTrue(merged.any { it.modelId == "gpt-oss:20b" && it.modality == ChannelModality.CHAT })
    }
}
