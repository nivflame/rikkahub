package me.rerere.rikkahub.data.ai.tools.local

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.rikkahub.data.datastore.Settings

private val WHITESPACE = Regex("\\s+")

internal fun buildSubagentModelsSection(settings: Settings): String {
    val lines = buildList {
        settings.subagentDefaultModel()?.let { add("- ${it.subagentDisplayName()} (default model)") }
        settings.subagentExtraModels().forEach { add("- ${it.subagentDisplayName()}") }
    }
    if (lines.isEmpty()) return ""
    return "\nAvailable models:\n${lines.joinToString("\n")}\n\n" +
        "The model parameter is optional. Omit it to use the default model. " +
        "Only set model when the user asks for a specific different model, " +
        "or when the task clearly fits a different model's strengths.\n"
}

internal fun buildSubagentProfileLine(
    prompt: SubagentPrompt,
    toolNames: List<String>,
): String {
    val name = prompt.name.replace(WHITESPACE, " ").trim()
    val description = prompt.description.replace(WHITESPACE, " ").trim()
    val tools = if (toolNames.isEmpty()) "" else " (Tools: ${toolNames.joinToString(", ")})"
    return "- $name: $description$tools"
}

internal fun buildSubagentDescription(
    settings: Settings,
    toolNamesByProfile: Map<String, List<String>> = emptyMap(),
): String = """
        Launch a new subagent to handle complex, multi-step tasks. Each subagent type has specific capabilities and tools available to it

        Available subagent types and the tools they have access to:
        {{subagents}}

        When using the Subagent, specify a subagent_type parameter to select which subagent type to use. If omitted, the general subagent is used.
        {{modelsSection}}
        ## Usage notes
        - When you launch multiple subagents for independent work, send them in a single message with multiple tool uses so they run concurrently (up to {{concurrency}} at a time)
        - Trust but verify: an subagent's summary describes what it intended to do, not necessarily what it did. When an subagent writes or edits code, check the actual changes before reporting the work as done.
        - Clearly tell the subagent whether you expect it to write code or just to do research (search, reads, web fetches, etc.), since it is not aware of the user's intent.
        - A subagent can launch its own subagents if its profile enables the Subagent tool.
        - Subagents running at the same time share one limit, and a subagent holds its slot while its own subagents run. Keep nesting shallow. Only delegate when it saves time or when the work would flood the subagent's own context with details it does not need to keep.

        ## Writing the prompt
        Brief the subagent like a smart colleague who just walked into the room it hasn't seen this conversation, doesn't know what you've tried, doesn't understand why this task matters:
        - Explain what you're trying to accomplish and why.
        - Describe what you've already learned or ruled out.
        - Give enough context about the surrounding problem that the subagent can make judgment calls rather than just following a narrow instruction.
        - Lookups: hand over the exact command. Investigations: hand over the question prescribed steps become dead weight when the premise is wrong.
        - Terse command-style prompts produce shallow, generic work.
        - Never delegate understanding. Don't write "based on your findings, fix the bug" or "based on the research, implement it." Those phrases push synthesis onto the subagent instead of doing it yourself. Write prompts that prove you understood: include file paths, line numbers, what specifically to change.
    """.trimIndent()
        .replace("{{subagents}}", settings.subagentPrompts.filter { it.enabled }.joinToString("\n") { prompt ->
            buildSubagentProfileLine(prompt, toolNamesByProfile[prompt.name].orEmpty())
        })
        .replace("{{concurrency}}", settings.subagentConcurrency.toString())
        .replace("{{modelsSection}}", buildSubagentModelsSection(settings))

internal fun buildSubagentTool(description: String): Tool = Tool(
    name = "Subagent",
    description = description,
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("description", buildJsonObject {
                    put("description", "A short (3-5 word) description of the task")
                    put("type", "string")
                })
                put("prompt", buildJsonObject {
                    put("description", "The task for the subagent to perform")
                    put("type", "string")
                })
                put("subagent_type", buildJsonObject {
                    put("description", "The type of specialized subagent to use for this task")
                    put("type", "string")
                })
                put("model", buildJsonObject {
                    put("description", "The model to use for this subagent. Optional; omit to use the default model")
                    put("type", "string")
                })
            },
            required = listOf("description", "prompt")
        )
    },
    execute = { error("Subagent tool execute is handled in ChatService") }
)
