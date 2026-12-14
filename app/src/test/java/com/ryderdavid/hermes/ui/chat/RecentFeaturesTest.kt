package com.ryderdavid.hermes.ui.chat

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ViewKanban
import com.ryderdavid.hermes.core.model.CurrentModel
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.data.models.ModelPicker
import com.ryderdavid.hermes.ui.components.matchChatTopic
import com.ryderdavid.hermes.ui.pluginui.MockBoardWebView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentFeaturesTest {

    @Test fun providerIconMatchesProviderSlugAndModelName() {
        assertEquals("Gemini", providerImageVector("google-ai-ultra", "gemini-4-neon").name)
        assertEquals("Gemini", providerImageVector(null, "google/gemini-2.5-pro").name)
        assertEquals("Anthropic", providerImageVector("anthropic", "claude-sonnet-4-6").name)
        assertEquals("OpenAI", providerImageVector("openai", "gpt-4o-mini").name)
        assertEquals("xAI", providerImageVector("xai", "grok-3").name)
        assertEquals("Nous", providerImageVector("nous", "hermes-4").name)
        assertEquals("Meta", providerImageVector("meta", "llama-3.3-70b").name)
        assertEquals("Mistral", providerImageVector("mistral", "mistral-large").name)
        assertEquals("DeepSeek", providerImageVector("deepseek", "deepseek-r1").name)
        assertEquals(Icons.Rounded.AutoAwesome, providerImageVector("unknown", "custom-model"))
    }

    @Test fun pillProviderPrefersSelectedModelThenDefault() {
        val selected = ModelOption("gemini-4-neon", "gemini-4-neon", "google-ai-ultra")
        val default = CurrentModel("anthropic", "claude-sonnet-4-6", null)
        assertEquals("google-ai-ultra", ModelPicker.pillProvider(selected, default))
        assertEquals("anthropic", ModelPicker.pillProvider(null, default))
        assertEquals(null, ModelPicker.pillProvider(null, null))
    }

    @Test fun shortNameStripsPrefixesAndDates() {
        assertEquals("Neon", ModelPicker.shortName("google/gemini-4-neon"))
        assertEquals("Hydrogen", ModelPicker.shortName("gemini-4-hydrogen-20260501"))
        assertEquals("Sonnet 4.6", ModelPicker.shortName("anthropic/claude-sonnet-4-6:free"))
        assertEquals("R1", ModelPicker.shortName("deepseek-r1"))
    }

    @Test fun mockBoardDetectsFeedbackSubmitPostsOnly() {
        assertTrue(MockBoardWebView.isFeedbackSubmitRequest("POST", "/r/abc123/submit"))
        assertTrue(MockBoardWebView.isFeedbackSubmitRequest("POST", "/api/reviews/abc/rounds/1/submit"))
        assertTrue(MockBoardWebView.isFeedbackSubmitRequest("post", "/r/abc123/feedback"))
        assertFalse(MockBoardWebView.isFeedbackSubmitRequest("GET", "/r/abc123/submit"))
        assertFalse(MockBoardWebView.isFeedbackSubmitRequest("POST", "/r/abc123/events"))
        assertFalse(MockBoardWebView.isFeedbackSubmitRequest(null, null))
    }

    @Test fun topicalIconMatchesKanbanBoardChats() {
        val topic = matchChatTopic("Create Kanban board for project")
        assertNotEquals(null, topic)
        assertEquals(Icons.Rounded.ViewKanban, topic?.icon)
    }

    @Test fun selfImprovementNoticeParsesSkillAndAction() {
        val parsed = parseSelfImprovementNotice("💾 Self-improvement review: Skill 'mock-review-workflow' patched")
        assertEquals("mock-review-workflow", parsed.skillName)
        assertEquals("patched", parsed.action)
        assertTrue(parsed.why.contains("mock-review-workflow"))
    }
}
