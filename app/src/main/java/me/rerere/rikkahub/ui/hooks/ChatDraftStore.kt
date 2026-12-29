package me.rerere.rikkahub.ui.hooks

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.utils.JsonInstant
import kotlin.uuid.Uuid

@Serializable
data class ChatDraft(
    val text: String,
    val attachments: List<UIMessagePart> = emptyList()
)

const val NEW_CHAT_DRAFT_KEY = "__new__"

internal fun draftKey(conversationId: Uuid?, isNewConversation: Boolean): String =
    if (conversationId == null || isNewConversation) NEW_CHAT_DRAFT_KEY else conversationId.toString()

internal object ChatDraftCodec {
    fun encode(drafts: Map<String, ChatDraft>): String = JsonInstant.encodeToString(drafts)

    fun decode(json: String?): Map<String, ChatDraft> = json
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { JsonInstant.decodeFromString<Map<String, ChatDraft>>(it) }.getOrNull() }
        ?: emptyMap()
}

internal fun Map<String, ChatDraft>.withDraft(
    key: String,
    text: String,
    attachments: List<UIMessagePart>
): Map<String, ChatDraft> {
    val draft = ChatDraft(text, attachments.filterNot { it is UIMessagePart.Text })
    return if (text.isBlank() && draft.attachments.isEmpty()) this - key else this + (key to draft)
}

class ChatDraftStore(context: Context, private val persistScope: CoroutineScope) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var drafts: Map<String, ChatDraft> = ChatDraftCodec.decode(prefs.getString(PREF_KEY, null))

    private fun persist() {
        val json = ChatDraftCodec.encode(drafts)
        persistScope.launch(Dispatchers.IO) { prefs.edit { putString(PREF_KEY, json) } }
    }

    fun get(key: String): ChatDraft? = drafts[key]

    fun save(key: String, text: String, attachments: List<UIMessagePart>) {
        val next = drafts.withDraft(key, text, attachments)
        if (next == drafts) return
        drafts = next
        persist()
    }

    fun clear(key: String) {
        if (key !in drafts) return
        drafts = drafts - key
        persist()
    }

    fun clearConversation(conversationId: Uuid) = clear(conversationId.toString())

    private companion object {
        const val PREF_KEY = "chat_input_drafts"
    }
}
