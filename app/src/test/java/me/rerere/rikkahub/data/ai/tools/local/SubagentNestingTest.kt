package me.rerere.rikkahub.data.ai.tools.local

import me.rerere.ai.core.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class SubagentNestingTest {
    private fun fakeTool(name: String) = Tool(
        name = name,
        description = "",
        execute = { emptyList() },
    )

    private val parentTools = listOf(fakeTool("Subagent"), fakeTool("Read"))

    private val toggleableNames = SUBAGENT_LOCAL_TOOL_NAMES.toSet()

    private fun builtIn(id: Uuid, name: String, enabledTools: List<String>) = SubagentPrompt(
        id = id,
        name = name,
        enabledTools = enabledTools,
        isBuiltIn = true,
    )

    @Test
    fun `depth below the cap is allowed and depth at or beyond it is rejected`() {
        assertNull(subagentDepthRejection(0))

        val rejection = subagentDepthRejection(SUBAGENT_MAX_DEPTH)
        val beyond = subagentDepthRejection(SUBAGENT_MAX_DEPTH + 1)

        assertNotNull(rejection)
        assertTrue(rejection!!.contains("cannot start more subagents"))
        assertNotNull(beyond)
    }

    @Test
    fun `built-in explore loses the Subagent tool but keeps Read`() {
        val explore = builtIn(EXPLORE_PROMPT_ID, "explore", listOf("Subagent", "Read"))

        val names = filterSubagentTools(parentTools, explore, toggleableNames).map { it.name }

        assertEquals(listOf("Read"), names)
    }

    @Test
    fun `built-in general keeps both tools`() {
        val general = builtIn(GENERAL_PROMPT_ID, "general", listOf("Subagent", "Read"))

        val names = filterSubagentTools(parentTools, general, toggleableNames).map { it.name }

        assertEquals(listOf("Subagent", "Read"), names)
    }

    @Test
    fun `custom profile named explore is not locked by name`() {
        val custom = SubagentPrompt(
            id = Uuid.random(),
            name = "explore",
            enabledTools = listOf("Subagent", "Read"),
            isBuiltIn = false,
        )

        val names = filterSubagentTools(parentTools, custom, toggleableNames).map { it.name }

        assertEquals(listOf("Subagent", "Read"), names)
    }

    @Test
    fun `renamed explore is still locked by id`() {
        val renamed = builtIn(EXPLORE_PROMPT_ID, "scout", listOf("Subagent", "Read"))

        val names = filterSubagentTools(parentTools, renamed, toggleableNames).map { it.name }

        assertEquals(listOf("Read"), names)
    }

    @Test
    fun `filter still honors enabledTools for non-toggleable and disabled tools`() {
        val general = builtIn(GENERAL_PROMPT_ID, "general", listOf("Read"))
        val tools = parentTools + fakeTool("Untoggleable")

        val names = filterSubagentTools(tools, general, toggleableNames + "Untoggleable").map { it.name }

        assertEquals(listOf("Read"), names)
        assertEquals(listOf("Read", "Untoggleable"), filterSubagentTools(tools, general, toggleableNames).map { it.name })
    }

    @Test
    fun `migration removes Subagent from built-in explore`() {
        val explore = builtIn(EXPLORE_PROMPT_ID, "explore", listOf("Subagent", "Read"))

        val migrated = listOf(explore).migrateLegacySubagentPrompts().single()

        assertFalse("Subagent" in migrated.enabledTools)
        assertEquals(listOf("Read"), migrated.enabledTools)
    }

    @Test
    fun `migration never touches built-in general`() {
        val withSubagent = builtIn(GENERAL_PROMPT_ID, "general", listOf("Subagent", "Read"))
        val withoutSubagent = builtIn(GENERAL_PROMPT_ID, "general", listOf("Read"))

        val migrated = listOf(withSubagent, withoutSubagent).migrateLegacySubagentPrompts()

        assertEquals(listOf("Subagent", "Read"), migrated[0].enabledTools)
        assertEquals(listOf("Read"), migrated[1].enabledTools)
    }

    @Test
    fun `migration leaves custom profiles alone`() {
        val custom = SubagentPrompt(
            id = Uuid.random(),
            name = "explore",
            enabledTools = listOf("Subagent", "Read"),
            isBuiltIn = false,
        )

        val migrated = listOf(custom).migrateLegacySubagentPrompts().single()

        assertEquals(custom, migrated)
    }

    @Test
    fun `migration is idempotent`() {
        val explore = builtIn(EXPLORE_PROMPT_ID, "explore", listOf("Subagent", "Read"))

        val once = listOf(explore).migrateLegacySubagentPrompts()
        val twice = once.migrateLegacySubagentPrompts()

        assertEquals(once, twice)
    }

    @Test
    fun `default prompts ship general with Subagent and explore without it`() {
        val general = DEFAULT_SUBAGENT_PROMPTS.first { it.id == GENERAL_PROMPT_ID }
        val explore = DEFAULT_SUBAGENT_PROMPTS.first { it.id == EXPLORE_PROMPT_ID }

        assertTrue("Subagent" in general.enabledTools)
        assertFalse("Subagent" in explore.enabledTools)
        assertTrue(explore.enabledTools.containsAll(listOf("Read", "Bash")))
        assertFalse(explore.enabledTools.any { it == "Edit" || it == "Write" })
    }
}
