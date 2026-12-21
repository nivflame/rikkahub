package me.rerere.rikkahub.data.ai.tools.local

import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.data.datastore.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class SubagentModelsTest {
    private val defaultId = Uuid.random()
    private val extraId = Uuid.random()
    private val secondExtraId = Uuid.random()
    private val imageId = Uuid.random()
    private val blankNameId = Uuid.random()
    private val multilineId = Uuid.random()
    private val staleId = Uuid.random()

    private val models = listOf(
        Model(id = defaultId, modelId = "gpt-default", displayName = "GPT Default"),
        Model(id = extraId, modelId = "gpt-extra", displayName = "GPT Extra"),
        Model(id = secondExtraId, modelId = "gpt-second", displayName = "GPT Second"),
        Model(id = imageId, modelId = "gpt-image", displayName = "GPT Image", type = ModelType.IMAGE),
        Model(id = blankNameId, modelId = "gpt-blank", displayName = ""),
        Model(id = multilineId, modelId = "gpt-multiline", displayName = "GPT\r\nMultiline"),
    )

    private fun settings(
        subagentModelId: Uuid? = defaultId,
        subagentModelIds: List<Uuid> = emptyList(),
    ) = Settings(
        subagentModelId = subagentModelId,
        subagentModelIds = subagentModelIds,
        chatModelId = staleId,
        providers = listOf(ProviderSetting.OpenAI(models = models)),
    )

    @Test
    fun `extra models exclude the default model id`() {
        val extras = settings(subagentModelIds = listOf(defaultId, extraId)).subagentExtraModels()

        assertEquals(listOf(extraId), extras.map { it.id })
    }

    @Test
    fun `extra models exclude non-chat models`() {
        val extras = settings(subagentModelIds = listOf(imageId, extraId)).subagentExtraModels()

        assertEquals(listOf(extraId), extras.map { it.id })
    }

    @Test
    fun `stale ids are dropped`() {
        val extras = settings(subagentModelIds = listOf(staleId, extraId)).subagentExtraModels()

        assertEquals(listOf(extraId), extras.map { it.id })
    }

    @Test
    fun `duplicate ids resolve once`() {
        val extras = settings(subagentModelIds = listOf(extraId, extraId)).subagentExtraModels()

        assertEquals(listOf(extraId), extras.map { it.id })
    }

    @Test
    fun `default model resolves the configured id`() {
        assertEquals(defaultId, settings().subagentDefaultModel()?.id)
    }

    @Test
    fun `default model resolves by display name`() {
        assertEquals("GPT Default", settings(subagentModelId = defaultId).subagentDefaultModel()?.subagentDisplayName())
    }

    @Test
    fun `default model falls back to current chat model`() {
        val fallback = settings(subagentModelId = null).copy(chatModelId = extraId)

        assertEquals(extraId, fallback.subagentDefaultModel()?.id)
    }

    @Test
    fun `default model is null when nothing resolves`() {
        assertNull(settings(subagentModelId = null).subagentDefaultModel())
    }

    @Test
    fun `display name falls back to model id when blank`() {
        val name = models.first { it.id == blankNameId }.subagentDisplayName()

        assertEquals("gpt-blank", name)
    }

    @Test
    fun `display name is sanitized to a single line`() {
        val name = models.first { it.id == multilineId }.subagentDisplayName()

        assertEquals("GPT Multiline", name)
    }

    @Test
    fun `models section lists default and extras`() {
        val section = buildSubagentModelsSection(
            settings(subagentModelIds = listOf(extraId, blankNameId))
        )

        assertTrue(section.contains("Available models:"))
        assertTrue(section.contains("- GPT Default (default model)"))
        assertTrue(section.contains("- GPT Extra"))
        assertFalse(section.contains("{{modelsSection}}"))
    }

    @Test
    fun `models section omits default line when default is unset`() {
        val section = buildSubagentModelsSection(
            settings(subagentModelId = null, subagentModelIds = listOf(extraId, secondExtraId))
        )

        assertTrue(section.startsWith("Available models:\n- GPT Extra\n- GPT Second\n\n"))
        assertFalse(section.contains("default model)"))
    }

    @Test
    fun `models section is empty when nothing is configured`() {
        assertEquals("", buildSubagentModelsSection(settings(subagentModelId = null)))
    }

    @Test
    fun `tool description has no dangling header when nothing is configured`() {
        val description = buildSubagentTool(settings(subagentModelId = null)).description

        assertFalse(description.contains("{{modelsSection}}"))
        assertFalse(description.contains("Available models:"))
        assertFalse(description.contains("The model parameter is optional"))
        assertTrue(
            description.contains(
                "If omitted, the general subagent is used.\n\n## Usage notes"
            )
        )
    }

    @Test
    fun `tool description includes the models section when configured`() {
        val description = buildSubagentTool(settings(subagentModelIds = listOf(extraId))).description

        val expected = "If omitted, the general subagent is used.\n\n" +
            "Available models:\n- GPT Default (default model)\n- GPT Extra\n\n" +
            "The model parameter is optional."
        assertTrue(description.contains(expected))
    }
}
