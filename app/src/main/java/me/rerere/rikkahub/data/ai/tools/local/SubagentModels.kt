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

internal fun Model.subagentDisplayName(): String {
    val name = displayName.ifBlank { modelId }
        .replace('\r', ' ')
        .replace('\n', ' ')
        .trim()
    return name.ifBlank { modelId }
}
