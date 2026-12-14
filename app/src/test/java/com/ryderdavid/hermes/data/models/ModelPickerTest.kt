package com.ryderdavid.hermes.data.models

import com.ryderdavid.hermes.core.model.CurrentModel
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.core.model.ModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelPickerTest {
    private val opus = ModelOption("claude-opus-5-5", "Claude Opus 5.5", "anthropic")
    private val sonnet = ModelOption("claude-sonnet-5-5", "Claude Sonnet 5.5", "anthropic")
    private val gpt = ModelOption("gpt-5.5", "GPT-5.5", "openai")
    private val providers = listOf(
        ModelProvider("anthropic", "Anthropic", listOf(opus, sonnet), true, null),
        ModelProvider("openai", "OpenAI", listOf(gpt), false, "No key"),
    )

    @Test fun pinnedModelsLeadAndStayUnderTheirProvider() {
        val sections = ModelPicker.sections(providers, "", setOf(gpt.pinKey, sonnet.pinKey))
        assertEquals(listOf("pinned", "p-anthropic", "p-openai"), sections.map { it.key })
        assertEquals(listOf(sonnet, gpt), sections[0].rows.map { it.model })
        // An unavailable provider's pin stays disabled.
        assertFalse(sections[0].rows.last().available)
        assertTrue(sections[1].rows.single { it.model == sonnet }.pinned)
        assertEquals("No key", sections[2].note)
    }

    @Test fun noPinsNoPinnedSectionAndSearchFiltersBoth() {
        assertEquals(listOf("p-anthropic", "p-openai"), ModelPicker.sections(providers, "", emptySet()).map { it.key })
        val found = ModelPicker.sections(providers, "sonnet", setOf(sonnet.pinKey, opus.pinKey))
        assertEquals(listOf(listOf(sonnet), listOf(sonnet)), found.map { s -> s.rows.map { it.model } })
    }

    @Test fun pinStoreTogglesPerServer() {
        val store = MemoryModelPinStore()
        store.toggle("a", opus)
        store.toggle("b", gpt)
        store.toggle("b", gpt)
        assertEquals(setOf(opus.pinKey), store.pins.value["a"])
        assertEquals(emptySet<String>(), store.pins.value["b"])
    }

    @Test fun pillShowsTheDefaultModelByName() {
        val default = CurrentModel("anthropic", "claude-opus-5-5", null)
        assertEquals("Claude Opus 5.5 (default)", ModelPicker.pillLabel(null, ModelPicker.defaultName(default, providers)))
        // Before the model list loads, the id is shortened cleanly.
        assertEquals("Opus 5.5 (default)", ModelPicker.pillLabel(null, ModelPicker.defaultName(default, emptyList())))
        // The chat's own pick wins.
        assertEquals("GPT-5.5", ModelPicker.pillLabel(gpt, "Claude Opus 5.5"))
        assertNull(ModelPicker.pillLabel(null, ModelPicker.defaultName(null, providers)))
        assertTrue(ModelPicker.isDefault(opus, default))
        assertFalse(ModelPicker.isDefault(ModelOption("claude-opus-5-5", "x", "openrouter"), default))
    }

    @Test fun shortNameFormatsProviderModelsConcisely() {
        assertEquals("Neon", ModelPicker.shortName("gemini-4-neon"))
        assertEquals("Hydrogen", ModelPicker.shortName("gemini-4-hydrogen"))
        assertEquals("2.5 Pro", ModelPicker.shortName("gemini-2.5-pro"))
        assertEquals("Sonnet 4.6", ModelPicker.shortName("claude-sonnet-4-6"))
        assertEquals("4o Mini", ModelPicker.shortName("gpt-4o-mini"))
    }
}
