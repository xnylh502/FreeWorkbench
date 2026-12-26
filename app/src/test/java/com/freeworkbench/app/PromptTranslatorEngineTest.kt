package com.freeworkbench.app

import com.freeworkbench.app.data.network.PromptTranslatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptTranslatorEngineTest {

    @Test
    fun `detects non-English and command-style prompts that need translation or refinement`() {
        assertTrue(PromptTranslatorEngine.needsTranslationOrRefinement("生成一个豌豆射手。"))
        assertTrue(PromptTranslatorEngine.needsTranslationOrRefinement("生成一个猫在吃草。"))
        assertTrue(PromptTranslatorEngine.needsTranslationOrRefinement("青い海の上を飛ぶドラゴン"))
        assertTrue(PromptTranslatorEngine.needsTranslationOrRefinement("Please generate a picture of a cyber cat"))
        assertFalse(PromptTranslatorEngine.needsTranslationOrRefinement("A bright green Peashooter plant on sunny green grass"))
    }

    @Test
    fun `strips conversational command wrappers across Chinese and English`() {
        assertEquals("豌豆射手", PromptTranslatorEngine.stripCommandPrefixes("生成一个豌豆射手。"))
        assertEquals("猫在吃草", PromptTranslatorEngine.stripCommandPrefixes("帮我画一只猫在吃草！"))
        assertEquals("a futuristic city", PromptTranslatorEngine.stripCommandPrefixes("Please draw a picture of a futuristic city."))
    }

    @Test
    fun `sanitizes LLM reasoning tags, prefixes, and quotes while rejecting non-English or refusals`() {
        val rawWithThink = "<think>User wants a peashooter.</think>\nPrompt: \"A vibrant green Peashooter plant from Plants vs Zombies on a sunny lawn\""
        val cleaned = PromptTranslatorEngine.sanitizeEnglishPrompt(rawWithThink)
        assertEquals("A vibrant green Peashooter plant from Plants vs Zombies on a sunny lawn", cleaned)
        assertTrue(PromptTranslatorEngine.isUsableEnglishPrompt(cleaned))

        assertFalse(PromptTranslatorEngine.isUsableEnglishPrompt("这是一只豌豆射手"))
        assertFalse(PromptTranslatorEngine.isUsableEnglishPrompt("Sorry, I cannot assist with that."))
    }
}
