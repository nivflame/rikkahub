package me.rerere.rikkahub.data.ai.tools.local

import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelType
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.getCurrentChatModel

internal fun Settings.subagentExtraModels(): List<Model> = subagentModelIds
    .mapNotNull { findModelById(it) }
    .filter { it.type == ModelType.CHAT }
    .filter { it.id != subagentModelId }
    .distinctBy { it.id }

internal fun Settings.subagentDefaultModel(): Model? = findModelById(subagentModelId) ?: getCurrentChatModel()

internal fun Model.subagentDisplayName(): String =
    displayName.ifBlank { modelId }.lines().joinToString(" ").trim()

internal fun Settings.resolveSubagentModel(modelName: String?): Model? {
    val defaultModel = subagentDefaultModel()
    if (modelName == null) return defaultModel
    if (defaultModel?.subagentDisplayName() == modelName) return defaultModel
    return subagentExtraModels().firstOrNull { it.subagentDisplayName() == modelName }
}

internal fun Settings.subagentModelNames(): List<String> = subagentExtraModels().map { it.subagentDisplayName() }
