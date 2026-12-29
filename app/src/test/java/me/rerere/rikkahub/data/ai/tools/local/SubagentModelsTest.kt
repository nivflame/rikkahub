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
    fun `default model falls back to current chat model`() {
        val fallback = settings(subagentModelId = null).copy(chatModelId = extraId)

        assertEquals(extraId, fallback.subagentDefaultModel()?.id)
    }

    @Test
    fun `default model is null when nothing resolves`() {
        assertNull(settings(subagentModelId = null).subagentDefaultModel())
    }

    @Test
    fun `resolve returns default when name is null`() {
        assertEquals(defaultId, settings().resolveSubagentModel(null)?.id)
    }

    @Test
    fun `resolve accepts the default by name`() {
        assertEquals(defaultId, settings().resolveSubagentModel("GPT Default")?.id)
    }

    @Test
    fun `resolve accepts an extra by name`() {
        assertEquals(extraId, settings(subagentModelIds = listOf(extraId)).resolveSubagentModel("GPT Extra")?.id)
    }

    @Test
    fun `resolve rejects an unknown name`() {
        assertNull(settings(subagentModelIds = listOf(extraId)).resolveSubagentModel("nope"))
    }

    @Test
    fun `resolve rejects an unlisted model even if it exists`() {
        assertNull(settings(subagentModelIds = listOf(extraId)).resolveSubagentModel("GPT Second"))
    }

    @Test
    fun `model names list only extras`() {
        assertEquals(listOf("GPT Extra"), settings(subagentModelIds = listOf(defaultId, extraId)).subagentModelNames())
    }

    @Test
    fun `models section is fully dedented and wrapped in blank lines`() {
        val section = buildSubagentModelsSection(settings(subagentModelIds = listOf(extraId)))

        assertTrue(section.startsWith("\nAvailable models:\n- GPT Default (default model)\n- GPT Extra\n\n"))
        assertTrue(section.endsWith("\n"))
        assertFalse(section.contains("\n - "))
        assertFalse(section.contains("\n- - "))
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
    }

    @Test
    fun `models section omits default line when default is unset`() {
        val section = buildSubagentModelsSection(
            settings(subagentModelId = null, subagentModelIds = listOf(extraId, secondExtraId))
        )

        assertTrue(section.startsWith("\nAvailable models:\n- GPT Extra\n- GPT Second\n\n"))
        assertFalse(section.contains("default model)"))
    }

    @Test
    fun `models section is empty when nothing is configured`() {
        assertEquals("", buildSubagentModelsSection(settings(subagentModelId = null)))
    }

    @Test
    fun `tool description has no dangling header when nothing is configured`() {
        val description = buildSubagentDescription(settings(subagentModelId = null))

        assertFalse(description.contains("{{modelsSection}}"))
        assertFalse(description.contains("Available models:"))
        assertFalse(description.contains("The model parameter is optional"))
        assertTrue(
            description.contains(
                "If omitted, the general subagent is used.\n\n## Usage notes"
            )
        )
        assertFalse(description.contains("\n\n\n"))
    }

    @Test
    fun `tool description includes the models section when configured`() {
        val description = buildSubagentDescription(settings(subagentModelIds = listOf(extraId)))

        val expected = "If omitted, the general subagent is used.\n\n" +
            "Available models:\n- GPT Default (default model)\n- GPT Extra\n\n" +
            "The model parameter is optional."
        assertTrue(description.contains(expected))
        assertTrue(description.contains("different model's strengths.\n\n## Usage notes"))
    }

    @Test
    fun `tool description appends the tool list to an enabled profile line`() {
        val prompts = listOf(
            SubagentPrompt(
                id = Uuid.random(),
                name = "scout",
                description = "looks around",
                enabledTools = listOf("Bash", "Read"),
            ),
        )
        val description = buildSubagentDescription(
            settings(subagentModelId = null).copy(subagentPrompts = prompts),
            mapOf("scout" to listOf("Bash", "Read")),
        )

        val line = description.lines().single { it.startsWith("- scout:") }

        assertEquals("- scout: looks around (Tools: Bash, Read)", line)
        assertFalse(description.contains("\n- scout: looks around\n"))
    }

    @Test
    fun `tool description omits a disabled profile`() {
        val prompts = listOf(
            SubagentPrompt(id = Uuid.random(), name = "scout", description = "looks around", enabled = false),
            SubagentPrompt(
                id = Uuid.random(),
                name = "general",
                description = "does things",
                enabledTools = listOf("Read"),
            ),
        )
        val description = buildSubagentDescription(
            settings(subagentModelId = null).copy(subagentPrompts = prompts),
            mapOf("scout" to listOf("Read")),
        )

        assertFalse(description.contains("scout"))
        assertTrue(description.contains("- general: does things"))
        assertFalse(description.contains("(Tools: )"))
    }

    @Test
    fun `built tool carries the description and the subagent schema`() {
        val description = buildSubagentDescription(settings(subagentModelId = null))
        val tool = buildSubagentTool(description)

        assertEquals("Subagent", tool.name)
        assertEquals(description, tool.description)
        assertTrue(tool.description.contains("Available subagent types and the tools they have access to:"))
    }
}
