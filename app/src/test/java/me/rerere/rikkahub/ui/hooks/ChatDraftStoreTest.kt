package me.rerere.rikkahub.ui.hooks

import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.uuid.Uuid

class ChatDraftStoreTest {
    @Test
    fun `draft key uses the sentinel for new chat`() {
        assertEquals(NEW_CHAT_DRAFT_KEY, draftKey(Uuid.random(), isNewConversation = true))
        assertEquals(NEW_CHAT_DRAFT_KEY, draftKey(null, isNewConversation = false))
    }

    @Test
    fun `draft key uses the id for an existing conversation`() {
        val id = Uuid.random()
        assertEquals(id.toString(), draftKey(id, isNewConversation = false))
    }

    @Test
    fun `codec round trips text and attachments`() {
        val drafts = mapOf(
            "a" to ChatDraft("hi", listOf(UIMessagePart.Image(url = "u"))),
            "b" to ChatDraft(""),
            "c" to ChatDraft("", listOf(UIMessagePart.Text("ignored"))),
        )
        assertEquals(drafts, ChatDraftCodec.decode(ChatDraftCodec.encode(drafts)))
    }

    @Test
    fun `codec returns empty for null, blank, or corrupt json`() {
        assertEquals(emptyMap<String, ChatDraft>(), ChatDraftCodec.decode(null))
        assertEquals(emptyMap<String, ChatDraft>(), ChatDraftCodec.decode(""))
        assertEquals(emptyMap<String, ChatDraft>(), ChatDraftCodec.decode("   "))
        assertEquals(emptyMap<String, ChatDraft>(), ChatDraftCodec.decode("{not json"))
    }

    @Test
    fun `blank text without attachments removes an existing draft`() {
        val drafts = mapOf("k" to ChatDraft("x"))
        assertEquals(emptyMap(), drafts.withDraft("k", "", emptyList()))
    }

    @Test
    fun `blank text with attachments keeps the draft`() {
        val drafts = mapOf("k" to ChatDraft("x"))
        val attachments = listOf(UIMessagePart.Image(url = "u"))
        assertEquals(attachments, drafts.withDraft("k", "", attachments)["k"]?.attachments)
    }

    @Test
    fun `text without attachments keeps the draft`() {
        val drafts = mapOf("k" to ChatDraft("x"))
        assertEquals(mapOf("k" to ChatDraft("t")), drafts.withDraft("k", "t", emptyList()))
    }

    @Test
    fun `text parts are stripped from attachments`() {
        val attachments = listOf(UIMessagePart.Text("x"))
        assertEquals(emptyList(), emptyMap<String, ChatDraft>().withDraft("k", "t", attachments)["k"]?.attachments)
    }

    @Test
    fun `removing an absent key returns the same map`() {
        assertEquals(emptyMap(), emptyMap<String, ChatDraft>().withDraft("k", "", emptyList()))
    }
}
