package me.rerere.rikkahub.data.ai.tools.local

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.GenerationChunk
import me.rerere.rikkahub.data.ai.GenerationHandler
import me.rerere.rikkahub.data.ai.transformers.InputMessageTransformer
import me.rerere.rikkahub.data.ai.transformers.PromptInjectionTransformer
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.utils.JsonInstant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.uuid.Uuid

private const val SUBAGENT_MAX_STEPS = 128

internal const val SUBAGENT_MAX_DEPTH = 1

internal fun subagentDepthRejection(depth: Int): String? =
    if (depth >= SUBAGENT_MAX_DEPTH) "This subagent cannot start more subagents. Do the work directly." else null

internal fun Settings.subagentToggleableToolNames(): Set<String> =
    (SUBAGENT_LOCAL_TOOL_NAMES + ALL_BROWSER_TOOL_NAMES + mcpServers.flatMap { server ->
        server.commonOptions.tools.map { "mcp__${server.commonOptions.name}__${it.name}" }
    }).toSet()

internal fun subagentToolEnabled(def: SubagentPrompt, toolName: String, toggleableNames: Set<String>): Boolean =
    !isSubagentToolLocked(def, toolName) &&
        (toolName in def.enabledTools || toolName !in toggleableNames)

internal fun filterSubagentTools(
    parentTools: List<Tool>,
    def: SubagentPrompt,
    toggleableNames: Set<String>,
): List<Tool> = parentTools.filter { subagentToolEnabled(def, it.name, toggleableNames) }

internal fun Settings.subagentToolNamesByProfile(
    parentTools: List<Tool>,
    toggleableNames: Set<String>,
): Map<String, List<String>> = subagentPrompts.filter { it.enabled }.associate { prompt ->
    val storedOrder = prompt.enabledTools
        .withIndex()
        .associate { (index, name) -> name to index }
    prompt.name to filterSubagentTools(parentTools, prompt, toggleableNames)
        .sortedBy { storedOrder[it.name] ?: Int.MAX_VALUE }
        .map { it.name }
}

class SubagentRunner(
    private val generationHandler: GenerationHandler,
    private val settingsStore: SettingsStore,
    private val progressStore: SubagentProgressStore,
) {
    private val running = AtomicInteger(0)

    suspend fun runSync(
        parentTools: List<Tool>,
        subagentType: String,
        prompt: String,
        modelName: String?,
        depth: Int,
        toolCallId: String,
        conversationId: Uuid,
    ): String {
        val settings = settingsStore.settingsFlow.value
        val def = settings.subagentPrompts.firstOrNull { it.name == subagentType }
            ?: return "Subagent type '$subagentType' not found. Available types: " +
                settings.subagentPrompts.joinToString(", ") { it.name } + "."
        subagentDepthRejection(depth)?.let { return it }
        if (running.get() >= settings.subagentConcurrency) {
            return "Subagent concurrent limit reached (${settings.subagentConcurrency}). " +
                "Wait for a running subagent to finish before launching another."
        }
        val resolvedModel = settings.resolveSubagentModel(modelName)
            ?: return if (modelName == null) {
                "Subagent model is not configured. Set it in Settings, Subagent."
            } else {
                "Model '$modelName' is not available. Available models: " +
                    settings.subagentModelNames().joinToString(", ") +
                    ". Omit the model parameter to use the default model."
            }

        running.incrementAndGet()
        progressStore.start(toolCallId)
        try {
            return runSubagent(def, prompt, resolvedModel, parentTools, settings, depth, toolCallId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return "error: ${e.message}"
        } finally {
            running.decrementAndGet()
            progressStore.markFinished(toolCallId)
        }
    }

    private suspend fun runSubagent(
        def: SubagentPrompt,
        prompt: String,
        model: Model,
        parentTools: List<Tool>,
        settings: Settings,
        depth: Int,
        toolCallId: String,
    ): String {
        val toggleableNames = settings.subagentToggleableToolNames()
        val subTools = filterSubagentTools(parentTools, def, toggleableNames)
        val subAssistant = Assistant(
            name = def.name,
            systemPrompt = def.systemPrompt,
            enableMemory = false,
            modeInjectionIds = def.modeInjectionIds,
        )
        val messages = listOf(
            UIMessage(
                role = MessageRole.USER,
                parts = listOf(UIMessagePart.Text(prompt)),
            )
        )
        var lastMessages: List<UIMessage> = emptyList()
        val inputTransformers = if (def.modeInjectionIds.isNotEmpty()) {
            listOf<InputMessageTransformer>(PromptInjectionTransformer)
        } else {
            emptyList()
        }
        withContext(SubagentDepthContextElement(depth + 1)) {
            generationHandler.generateText(
                settings = settings,
                model = model,
                messages = messages,
                inputTransformers = inputTransformers,
                assistant = subAssistant,
                tools = subTools,
                maxSteps = SUBAGENT_MAX_STEPS,
            ).collect { chunk ->
                if (chunk is GenerationChunk.Messages) {
                    lastMessages = chunk.messages
                    val lastAssistant = chunk.messages.lastOrNull { it.role == MessageRole.ASSISTANT }
                    val latestThinking = lastAssistant
                        ?.parts?.filterIsInstance<UIMessagePart.Reasoning>()
                        ?.joinToString("") { it.reasoning }
                        ?.takeIf { it.isNotBlank() }
                        ?: ""
                    val currentTool = lastAssistant
                        ?.getTools()
                        ?.lastOrNull { !it.isExecuted }
                        ?.toolName
                    progressStore.update(
                        toolCallId,
                        SubagentProgress(
                            currentTool = currentTool,
                            latestThinking = latestThinking,
                        ),
                    )
                }
            }
        }
        val resultText = lastMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
            ?.parts?.filterIsInstance<UIMessagePart.Text>()
            ?.joinToString("") { it.text }
            ?.takeIf { it.isNotBlank() }
            ?: "(subagent finished with no text output)"
        return JsonInstant.encodeToString(
            buildJsonObject {
                put("result", JsonPrimitive(resultText))
            }
        )
    }
}
