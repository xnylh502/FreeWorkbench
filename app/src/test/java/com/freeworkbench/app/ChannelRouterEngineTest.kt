package com.freeworkbench.app

import com.freeworkbench.app.data.model.ChannelFailureException
import com.freeworkbench.app.data.model.ChannelModality
import com.freeworkbench.app.data.model.FailureKind
import com.freeworkbench.app.data.model.FreeChannel
import com.freeworkbench.app.data.model.ProviderKind
import com.freeworkbench.app.data.model.RoutingStrategy
import com.freeworkbench.app.data.model.SwitchHop
import com.freeworkbench.app.data.model.SwitchHopStatus
import com.freeworkbench.app.data.network.ChannelRouterEngine
import com.freeworkbench.app.data.network.OpenAiCompatClient
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelRouterEngineTest {

    private fun fakeChannel(id: String, model: String, priority: Int, provider: String = "LLM7") = FreeChannel(
        id = id,
        modality = ChannelModality.CHAT,
        provider = ProviderKind.LLM7,
        providerDisplayName = provider,
        modelId = model,
        displayName = model,
        endpointUrl = "https://example.invalid/v1",
        priority = priority,
    )

    @Test
    fun `cascades automatically across 429 and 402 until third model succeeds and labels every hop`() = runTest {
        var fakeClock = 1_000_000L
        val router = ChannelRouterEngine(nowProvider = { fakeClock })

        val ch1 = fakeChannel("c1", "gemma4:31b", 10, "LLM7")
        val ch2 = fakeChannel("c2", "openai-fast", 20, "Pollinations")
        val ch3 = fakeChannel("c3", "koboldcpp/Qwen4-35B-A3B", 30, "AI Horde")

        val stateMap = mutableMapOf(ch1.id to ch1, ch2.id to ch2, ch3.id to ch3)
        val emittedAxes = mutableListOf<List<SwitchHop>>()

        val result = router.executeWithFailover(
            candidates = listOf(ch1, ch2, ch3),
            onAxisUpdated = { emittedAxes += it },
            onChannelStateChanged = { id, updater ->
                stateMap[id] = updater(stateMap.getValue(id))
            },
        ) { ch, _ ->
            fakeClock += 250L
            when (ch.id) {
                "c1" -> throw ChannelFailureException(FailureKind.RATE_LIMITED, "429 触发限流 (37s 后恢复)", 37, 429)
                "c2" -> throw ChannelFailureException(FailureKind.QUOTA_EXHAUSTED, "402 额度耗尽", 300, 402)
                else -> "Hello from Qwen4!" to "koboldcpp/Qwen4-35B-A3B"
            }
        }

        assertTrue(result is com.freeworkbench.app.data.network.RoutedResult.Success)
        val ok = result as com.freeworkbench.app.data.network.RoutedResult.Success
        assertEquals("Hello from Qwen4!", ok.value)
        assertEquals("koboldcpp/Qwen4-35B-A3B", ok.resolvedModelId)
        assertEquals(3, ok.switchAxis.size)

        // Verify EVERY hop on the Switch Axis explicitly names its exact model ID & status
        assertEquals("gemma4:31b", ok.switchAxis[0].modelId)
        assertEquals(SwitchHopStatus.RATE_LIMITED, ok.switchAxis[0].status)
        assertEquals(37, ok.switchAxis[0].cooldownSeconds)

        assertEquals("openai-fast", ok.switchAxis[1].modelId)
        assertEquals(SwitchHopStatus.QUOTA_EXHAUSTED, ok.switchAxis[1].status)

        assertEquals("koboldcpp/Qwen4-35B-A3B", ok.switchAxis[2].modelId)
        assertEquals(SwitchHopStatus.SUCCESS, ok.switchAxis[2].status)

        // Verify cooldown was recorded on failed channels and cleared on winner
        assertTrue(stateMap.getValue("c1").cooldownUntilMs > fakeClock)
        assertTrue(stateMap.getValue("c2").cooldownUntilMs > fakeClock)
        assertEquals(0L, stateMap.getValue("c3").cooldownUntilMs)
        assertEquals(1, stateMap.getValue("c3").successCount)
    }

    @Test
    fun `reports Exhausted only after literally every candidate fails`() = runTest {
        val router = ChannelRouterEngine(nowProvider = { 500_000L })
        val ch1 = fakeChannel("c1", "model-a", 10)
        val ch2 = fakeChannel("c2", "model-b", 20)

        val result = router.executeWithFailover<String>(
            candidates = listOf(ch1, ch2),
            onAxisUpdated = {},
            onChannelStateChanged = { _, _ -> },
        ) { ch, _ ->
            throw ChannelFailureException(FailureKind.RATE_LIMITED, "429 on ${ch.modelId}", 45, 429)
        }

        assertTrue(result is com.freeworkbench.app.data.network.RoutedResult.Exhausted)
        val exhausted = result as com.freeworkbench.app.data.network.RoutedResult.Exhausted
        assertEquals(2, exhausted.switchAxis.size)
        assertEquals(45, exhausted.earliestRetrySec)
        assertEquals(listOf("model-a", "model-b"), exhausted.switchAxis.map { it.modelId })
    }

    @Test
    fun `pinned channel runs first while keeping remaining ready channels as failover tail`() {
        val router = ChannelRouterEngine(nowProvider = { 10_000L })
        val ch1 = fakeChannel("c1", "m1", 10)
        val ch2 = fakeChannel("c2", "m2", 20)
        val ch3 = fakeChannel("c3", "m3", 30)

        val ordered = router.selectCandidates(
            allChannels = listOf(ch1, ch2, ch3),
            modality = ChannelModality.CHAT,
            strategy = RoutingStrategy.PRIORITY_CASCADE,
            pinnedChannelId = "c3",
        )
        assertEquals(listOf("c3", "c1", "c2"), ordered.map { it.id })
    }

    @Test
    fun `parses retry-after from both HTTP header and natural error body`() {
        assertEquals(42, OpenAiCompatClient.parseRetryAfterSeconds("42", ""))
        assertEquals(
            37,
            OpenAiCompatClient.parseRetryAfterSeconds(
                null,
                """{"error":{"message":"Your free token allowance has been reached. Please retry in 37 seconds."}}""",
            ),
        )
    }
}
