package me.rerere.rikkahub.service

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.SocketException
import java.util.Collections
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.core.Tool
import me.rerere.ai.core.InputSchema
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.canResumeToolExecution
import me.rerere.ai.ui.finishPendingTools
import me.rerere.ai.ui.InjectedNoticeMetadata
import me.rerere.ai.ui.toMetadata
import me.rerere.ai.ui.finishReasoning
import me.rerere.ai.ui.finishReasoning
import me.rerere.ai.ui.isEmptyInputMessage
import me.rerere.common.android.Logging
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID
import me.rerere.rikkahub.CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID
import me.rerere.rikkahub.R
import me.rerere.rikkahub.RouteActivity
import me.rerere.rikkahub.data.ai.GenerationChunk
import me.rerere.rikkahub.data.ai.GenerationHandler
import me.rerere.rikkahub.data.ai.mcp.McpManager
import me.rerere.rikkahub.data.ai.tools.createConversationTools
import me.rerere.rikkahub.data.ai.tools.local.LocalTools
import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import me.rerere.rikkahub.data.ai.tools.local.SubagentProgressStore
import me.rerere.rikkahub.data.ai.tools.local.SubagentRunner
import me.rerere.rikkahub.data.ai.tools.local.buildCodemodeTool
import me.rerere.rikkahub.data.ai.tools.local.buildSubagentDescription
import me.rerere.rikkahub.data.ai.tools.local.buildSubagentTool
import me.rerere.rikkahub.data.ai.tools.local.subagentDepth
import me.rerere.rikkahub.data.ai.tools.local.subagentToggleableToolNames
import me.rerere.rikkahub.data.ai.tools.local.subagentToolNamesByProfile
import me.rerere.rikkahub.data.ai.tools.local.toolCallId
import me.rerere.rikkahub.data.ai.tools.createSearchTools
import me.rerere.rikkahub.data.ai.tools.createSkillTools
import me.rerere.rikkahub.data.ai.tools.WorkspaceToolState
import me.rerere.rikkahub.data.ai.tools.createWorkspaceTools
import me.rerere.rikkahub.data.files.SkillManager
import me.rerere.rikkahub.data.ai.transformers.Base64ImageToLocalFileTransformer
import me.rerere.rikkahub.data.ai.transformers.DocumentAsPromptTransformer
import me.rerere.rikkahub.data.ai.transformers.OcrTransformer
import me.rerere.rikkahub.data.ai.transformers.PlaceholderTransformer
import me.rerere.rikkahub.data.ai.transformers.PromptInjectionTransformer
import me.rerere.rikkahub.data.ai.transformers.AgentsMdTransformer
import me.rerere.rikkahub.data.ai.transformers.RegexOutputTransformer
import me.rerere.rikkahub.data.ai.transformers.TemplateTransformer
import me.rerere.rikkahub.data.ai.transformers.ThinkTagTransformer
import me.rerere.rikkahub.data.ai.transformers.TimeReminderTransformer
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.event.AppEvent
import me.rerere.rikkahub.data.event.AppEventBus
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.data.ai.ProviderPoolSelector
import me.rerere.rikkahub.data.ai.resolve
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.datastore.getCurrentChatModel
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.replaceRegexes
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.FolderRepository
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.web.BadRequestException
import me.rerere.rikkahub.web.NotFoundException
import me.rerere.rikkahub.utils.applyPlaceholders
import me.rerere.rikkahub.utils.humanizeDuration
import me.rerere.rikkahub.utils.sendNotification
import me.rerere.rikkahub.utils.cancelNotification
import me.rerere.rikkahub.browser.HeadlessBrowserSession
import me.rerere.workspace.WorkspaceShellStatus
import java.time.Instant
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlin.uuid.Uuid

private const val TAG = "ChatService"
private const val KEEP_ALIVE_STOP_DELAY_MS = 1_500L
internal const val MAX_QUEUED_MESSAGES = 3
private const val SLOT_WAIT_ATTEMPTS = 20
private const val SLOT_WAIT_DELAY_MS = 50L

data class QueuedMessage(
    val id: Uuid = Uuid.random(),
    val text: String,
    val attachments: List<UIMessagePart> = emptyList(),
)

// Metadata kind for injected MCP background command notifications
const val INJECTED_NOTICE_BACKGROUND_COMMAND = "background_command"

internal fun backgroundTextGenerationParams(
    model: Model,
    reasoningLevel: ReasoningLevel = ReasoningLevel.AUTO,
    provider: ProviderSetting? = null,
): TextGenerationParams = TextGenerationParams(
    model = model,
    reasoningLevel = reasoningLevel,
    customHeaders = provider?.customHeaders ?: emptyList(),
    customBody = (provider?.customBodies ?: emptyList()) + model.customBodies,
)

data class ChatError(
    val id: Uuid = Uuid.random(),
    val title: String? = null,
    val error: Throwable,
    val conversationId: Uuid? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val solution: ChatErrorSolution? = null,
)

enum class ChatErrorSolution {
    CheckTitleModelSettings,
}

private val inputTransformers by lazy {
    listOf(
        TimeReminderTransformer,
        PromptInjectionTransformer,
        AgentsMdTransformer,
        PlaceholderTransformer,
        DocumentAsPromptTransformer,
        OcrTransformer,
    )
}

private val outputTransformers by lazy {
    listOf(
        ThinkTagTransformer,
        Base64ImageToLocalFileTransformer,
        RegexOutputTransformer,
    )
}

class ChatService(
    private val context: Application,
    private val appScope: AppScope,
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val memoryRepository: MemoryRepository,
    private val generationHandler: GenerationHandler,
    private val templateTransformer: TemplateTransformer,
    private val providerManager: ProviderManager,
    private val poolSelector: ProviderPoolSelector,
    private val localTools: LocalTools,
    val mcpManager: McpManager,
    private val filesManager: FilesManager,
    private val skillManager: SkillManager,
    private val workspaceRepository: WorkspaceRepository,
    private val folderRepository: FolderRepository,
    private val subagentProgressStore: SubagentProgressStore,
    private val appEventBus: AppEventBus,
) {
    private val subagentRunner by lazy { SubagentRunner(generationHandler, settingsStore, subagentProgressStore) }

    // 统一会话管理
    private val sessions = ConcurrentHashMap<Uuid, ConversationSession>()
    private val _sessionsVersion = MutableStateFlow(0L)

    private val _generatingIds = MutableStateFlow<Set<Uuid>>(emptySet())
    private var keepAliveStopJob: Job? = null

    // 工作区工具状态 (workspaceId -> state), 跨生成保持, 使 Read 记录在后续 Write 中可用
    private val workspaceToolStates = ConcurrentHashMap<String, WorkspaceToolState>()

    // 错误状态
    private val _errors = MutableStateFlow<List<ChatError>>(emptyList())
    val errors: StateFlow<List<ChatError>> = _errors.asStateFlow()

    fun addError(
        error: Throwable,
        conversationId: Uuid? = null,
        title: String? = null,
        solution: ChatErrorSolution? = null,
    ) {
        if (error is CancellationException) return
        _errors.update {
            it + ChatError(title = title, error = error, conversationId = conversationId, solution = solution)
        }
    }

    fun dismissError(id: Uuid) {
        _errors.update { list -> list.filter { it.id != id } }
    }

    fun clearAllErrors() {
        _errors.value = emptyList()
    }

    // 生成完成流
    private val _generationDoneFlow = MutableSharedFlow<Uuid>()
    val generationDoneFlow: SharedFlow<Uuid> = _generationDoneFlow.asSharedFlow()

    // 前台状态管理
    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    private val lifecycleObserver = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_START -> _isForeground.value = true
            Lifecycle.Event.ON_STOP -> _isForeground.value = false
            else -> {}
        }
    }

    init {
        // 添加生命周期观察者
        ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycleObserver)

        // Background command completion from MCP: inject a message and start a
        // new generation turn when appropriate
        appScope.launch {
            appEventBus.events.collect { event ->
                if (event !is AppEvent.McpBackgroundCommand) return@collect
                runCatching { handleMcpBackgroundCommand(event) }
                    .onFailure { it.printStackTrace() }
            }
        }

        // Drain queued notifications after a turn ends; injecting mid-generation
        // shifts messageNodes indexes and corrupts the in-flight streamed response
        appScope.launch {
            generationDoneFlow.collect { conversationId ->
                runCatching { drainPendingBackgroundNotifications(conversationId) }
                    .onFailure { it.printStackTrace() }
                runCatching { drainQueuedMessages(conversationId) }
                    .onFailure { it.printStackTrace() }
            }
        }
    }

    // Conversation -> queued background notification texts, injected at turn boundaries
    private val pendingBackgroundTexts = ConcurrentHashMap<Uuid, MutableList<String>>()

    private val queuedMessages = ConcurrentHashMap<Uuid, MutableList<QueuedMessage>>()
    private val _queuedMessagesFlow = MutableStateFlow<Map<Uuid, List<QueuedMessage>>>(emptyMap())
    val queuedMessagesFlow: StateFlow<Map<Uuid, List<QueuedMessage>>> = _queuedMessagesFlow.asStateFlow()

    private suspend fun handleMcpBackgroundCommand(event: AppEvent.McpBackgroundCommand) {
        val conversationId = event.conversationId ?: run {
            stopWaitServiceIfIdle()
            return
        }
        val text = buildBackgroundNotificationText(event)
        if (conversationId in _generatingIds.value || !claimGenerationSlot(conversationId)) {
            queueBackgroundText(conversationId, text)
            return
        }
        startBackgroundTurn(conversationId, listOf(text))
    }

    private suspend fun drainPendingBackgroundNotifications(conversationId: Uuid) {
        while (true) {
            val queued = pendingBackgroundTexts[conversationId]?.takeIf { it.isNotEmpty() } ?: return
            val texts = mutableListOf<String>()
            synchronized(queued) {
                while (queued.isNotEmpty()) texts.add(queued.removeAt(0))
            }
            // The done event is emitted before the finished job releases its
            // generation slot, so wait briefly for release. If a new turn started
            // instead, requeue and let that turn's completion re-drain
            if (!awaitGenerationSlot(conversationId, attempts = SLOT_WAIT_ATTEMPTS, delayMs = SLOT_WAIT_DELAY_MS)) {
                synchronized(queued) {
                    for (i in texts.indices.reversed()) queued.add(0, texts[i])
                }
                return
            }
            startBackgroundTurn(conversationId, texts)
        }
    }

    private fun publishQueuedMessages() {
        _queuedMessagesFlow.value = queuedMessages.mapValues { (_, list) ->
            synchronized(list) { list.toList() }
        }.filterValues { it.isNotEmpty() }
    }

    fun queueMessage(conversationId: Uuid, text: String, attachments: List<UIMessagePart> = emptyList()): Boolean {
        if (text.isBlank()) return false
        val queue = queuedMessages.getOrPut(conversationId) { Collections.synchronizedList(mutableListOf()) }
        val added = synchronized(queue) {
            if (queue.size >= MAX_QUEUED_MESSAGES) {
                false
            } else {
                queue.add(QueuedMessage(Uuid.random(), text, attachments))
                true
            }
        }
        if (added) publishQueuedMessages()
        return added
    }

    fun removeQueuedMessage(conversationId: Uuid, messageId: Uuid) {
        val queue = queuedMessages[conversationId] ?: return
        synchronized(queue) {
            queue.removeAll { it.id == messageId }
        }
        publishQueuedMessages()
    }

    fun moveQueuedMessage(conversationId: Uuid, messageId: Uuid, up: Boolean) {
        val queue = queuedMessages[conversationId] ?: return
        synchronized(queue) {
            val index = queue.indexOfFirst { it.id == messageId }
            if (index < 0) return
            val target = if (up) index - 1 else index + 1
            if (target in queue.indices) {
                Collections.swap(queue, index, target)
            }
        }
        publishQueuedMessages()
    }

    fun peekQueuedMessage(conversationId: Uuid, messageId: Uuid): QueuedMessage? {
        val queue = queuedMessages[conversationId] ?: return null
        return synchronized(queue) { queue.firstOrNull { it.id == messageId } }
    }

    fun updateQueuedMessage(conversationId: Uuid, messageId: Uuid, text: String, attachments: List<UIMessagePart> = emptyList()): Boolean {
        if (text.isBlank()) return false
        val queue = queuedMessages[conversationId] ?: return false
        val updated = synchronized(queue) {
            val index = queue.indexOfFirst { it.id == messageId }
            if (index >= 0) {
                queue[index] = QueuedMessage(messageId, text, attachments)
                true
            } else {
                false
            }
        }
        if (updated) publishQueuedMessages()
        return updated
    }

    // Sends one queued message per turn; the sent message's own generation-done
    // event re-triggers this drain for the next entry
    private suspend fun drainQueuedMessages(conversationId: Uuid) {
        val queue = queuedMessages[conversationId] ?: return
        val queued = synchronized(queue) { queue.firstOrNull() } ?: return
        val conversation = getConversationFlow(conversationId).value
        if (conversation.messageNodes.any { node ->
                node.currentMessage.parts.any { it is UIMessagePart.Tool && it.isPending }
            }
        ) return
        if (!awaitGenerationSlot(conversationId, attempts = SLOT_WAIT_ATTEMPTS, delayMs = SLOT_WAIT_DELAY_MS)) return
        val removed = synchronized(queue) {
            val stillHead = queue.firstOrNull()?.id == queued.id
            if (stillHead) queue.removeAt(0)
            stillHead
        }
        if (!removed) return
        publishQueuedMessages()
        sendMessage(conversationId, listOf(UIMessagePart.Text(queued.text)) + queued.attachments)
    }

    private fun claimGenerationSlot(conversationId: Uuid): Boolean {
        val current = _generatingIds.value
        if (conversationId in current) return false
        return _generatingIds.compareAndSet(current, current + conversationId)
    }

    private suspend fun awaitGenerationSlot(conversationId: Uuid, attempts: Int, delayMs: Long): Boolean {
        repeat(attempts) {
            if (claimGenerationSlot(conversationId)) return true
            delay(delayMs)
        }
        return false
    }

    private fun startBackgroundTurn(conversationId: Uuid, texts: List<String>) {
        // The generation slot must already be claimed by the caller
        val job = appScope.launch {
            try {
                injectBackgroundNotifications(conversationId, texts)
                handleMessageComplete(conversationId)
                _generationDoneFlow.emit(conversationId) // chain: drain anything queued during this turn
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Texts are already injected into history, so the model sees them
                // on its next turn; nothing to requeue
                e.printStackTrace()
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
            } finally {
                // Keep the wait service alive until the follow-up turn (own keep-alive)
                // finished and nothing is queued, so the process never loses
                // foreground status in between while backgrounded
                stopWaitServiceIfIdle()
            }
        }
        setGenerationJob(conversationId, job)
    }

    private fun stopWaitServiceIfIdle() {
        if (!mcpManager.hasPendingBackgroundCommands() && pendingBackgroundTexts.values.none { it.isNotEmpty() }) {
            BackgroundCommandWaitService.stop(context)
        }
    }

    private fun queueBackgroundText(conversationId: Uuid, text: String) {
        pendingBackgroundTexts.getOrPut(conversationId) { Collections.synchronizedList(mutableListOf()) }.add(text)
    }

    private fun buildBackgroundNotificationText(event: AppEvent.McpBackgroundCommand): String {
        val tail = event.tail.take(2000).trim().ifEmpty { "(no output)" }
        val header = when {
            event.timedOut -> "Background command TIMED OUT, killed after ${humanizeDuration(event.durationMs)} (exit ${event.exitCode})"
            event.exitCode == 0 -> "Background command COMPLETED (exit 0, ${humanizeDuration(event.durationMs)})"
            else -> "Background command FAILED (exit ${event.exitCode}, ${humanizeDuration(event.durationMs)})"
        }
        return "<system_reminder>\n$header\n$ ${event.command}\n$tail\nFull log: ${event.logPath}\n</system_reminder>"
    }

    private suspend fun injectBackgroundNotifications(conversationId: Uuid, texts: List<String>) {
        if (texts.isEmpty()) return
        updateConversationState(conversationId) { conversation ->
            conversation.copy(
                messageNodes = conversation.messageNodes + texts.map { text ->
                    UIMessage(
                        role = MessageRole.USER,
                        parts = listOf(
                            UIMessagePart.Text(
                                text = text,
                                metadata = InjectedNoticeMetadata(
                                    kind = INJECTED_NOTICE_BACKGROUND_COMMAND,
                                ).toMetadata(),
                            )
                        ),
                    ).toMessageNode()
                },
            )
        }
        saveConversation(conversationId, getConversationFlow(conversationId).value)
    }

    fun cleanup() = runCatching {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(lifecycleObserver)
        sessions.values.forEach { it.cleanup() }
        sessions.clear()
        workspaceToolStates.clear()
    }

    // ---- Session 管理 ----

    private fun getOrCreateSession(conversationId: Uuid): ConversationSession {
        return sessions.computeIfAbsent(conversationId) { id ->
            val settings = settingsStore.settingsFlow.value
            ConversationSession(
                id = id,
                initial = Conversation.ofId(
                    id = id,
                    assistantId = settings.getCurrentAssistant().id
                ),
                scope = appScope,
                onIdle = { removeSession(it) }
            ).also {
                _sessionsVersion.value++
                Log.i(TAG, "createSession: $id (total: ${sessions.size + 1})")
            }
        }
    }

    private fun removeSession(conversationId: Uuid) {
        val session = sessions[conversationId] ?: return
        if (session.isInUse) {
            Log.d(TAG, "removeSession: skipped $conversationId (still in use)")
            return
        }
        if (sessions.remove(conversationId, session)) {
            session.cleanup()
            _sessionsVersion.value++
            Log.i(TAG, "removeSession: $conversationId (remaining: ${sessions.size})")
        }
    }

    // ---- 引用管理 ----

    fun addConversationReference(conversationId: Uuid) {
        getOrCreateSession(conversationId).acquire()
    }

    fun removeConversationReference(conversationId: Uuid) {
        sessions[conversationId]?.release()
    }

    private fun launchWithConversationReference(
        conversationId: Uuid,
        block: suspend () -> Unit
    ): Job = appScope.launch {
        addConversationReference(conversationId)
        try {
            block()
        } finally {
            removeConversationReference(conversationId)
        }
    }

    // ---- 对话状态访问 ----

    fun getConversationFlow(conversationId: Uuid): StateFlow<Conversation> {
        return getOrCreateSession(conversationId).state
    }

    fun getGenerationJobStateFlow(conversationId: Uuid): Flow<Job?> {
        val session = sessions[conversationId] ?: return flowOf(null)
        return session.generationJob
    }

    fun getProcessingStatusFlow(conversationId: Uuid): StateFlow<String?> {
        val session = sessions[conversationId] ?: return MutableStateFlow(null)
        return session.processingStatus
    }

    fun getGenerationStartedAtFlow(conversationId: Uuid): StateFlow<Long?> {
        val session = sessions[conversationId] ?: return MutableStateFlow(null)
        return session.generationStartedAt
    }

    fun getConversationJobs(): Flow<Map<Uuid, Job?>> {
        return _generatingIds.map { ids -> ids.associateWith { null } }
    }

    private fun setGenerationJob(conversationId: Uuid, job: Job?) {
        sessions[conversationId]?.setJob(job)
        _generatingIds.update { ids ->
            if (job == null || job.isCompleted) ids - conversationId else ids + conversationId
        }
        if (job != null) {
            job.invokeOnCompletion {
                // Only drop the id if no newer job took over the session meanwhile
                val current = sessions[conversationId]?.getJob()
                if (current == null || current === job) {
                    _generatingIds.update { ids -> ids - conversationId }
                }
            }
        }
    }

    // ---- 初始化对话 ----

    suspend fun initializeConversation(conversationId: Uuid, folderId: Uuid? = null) {
        val session = getOrCreateSession(conversationId) // 确保 session 存在
        if (session.isGenerating) return
        val conversation = conversationRepo.getConversationById(conversationId)
        if (conversation != null) {
            updateConversation(conversationId, conversation)
            settingsStore.updateAssistant(conversation.assistantId)
        } else {
            // 新建对话, 并添加预设消息
            val currentSettings = settingsStore.settingsFlowRaw.first()
            val assistant = currentSettings.getCurrentAssistant()
            val newConversation = Conversation.ofId(
                id = conversationId,
                assistantId = assistant.id,
                newConversation = true
            ).updateCurrentMessages(assistant.presetMessages).copy(folderId = folderId)
            updateConversation(conversationId, newConversation)
        }
    }

    // ---- 发送消息 ----

    fun sendMessage(conversationId: Uuid, content: List<UIMessagePart>, answer: Boolean = true) {
        if (content.isEmptyInputMessage()) return

        val session = getOrCreateSession(conversationId)
        val previousJob = session.getJob()
        previousJob?.cancel()

        val job = appScope.launch {
            try {
                runCatching { previousJob?.join() }
                finishInterruptedPendingTools(conversationId)

                val currentConversation = session.state.value
                val settings = settingsStore.settingsFlow.first()
                val assistant = settings.getAssistantById(currentConversation.assistantId)
                    ?: settings.getCurrentAssistant()
                val processedContent = preprocessUserInputParts(content, assistant)

                // Slash command interception for disable-model-invocation skills.
                val firstText = processedContent.firstNotNullOfOrNull { it as? UIMessagePart.Text }
                val interception = firstText?.text?.let { interceptSkillSlashCommand(it, assistant) }
                val userContent = interception?.second ?: processedContent
                val skillSystemMessage = interception?.first

                // 添加消息到列表
                val newConversation = currentConversation.copy(
                    messageNodes = currentConversation.messageNodes + buildList {
                        if (skillSystemMessage != null) {
                            add(UIMessage.system(skillSystemMessage).toMessageNode())
                        }
                        add(UIMessage(role = MessageRole.USER, parts = userContent).toMessageNode())
                    },
                )
                saveConversation(conversationId, newConversation)

                // 开始补全
                if (answer) {
                    handleMessageComplete(conversationId)
                }

                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                e.printStackTrace()
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
            }
        }
        setGenerationJob(conversationId, job)
    }

    private fun preprocessUserInputParts(parts: List<UIMessagePart>, assistant: Assistant): List<UIMessagePart> {
        return parts.map { part ->
            when (part) {
                is UIMessagePart.Text -> {
                    part.copy(
                        text = part.text.replaceRegexes(
                            assistant = assistant,
                            scope = AssistantAffectScope.USER,
                            visual = false
                        )
                    )
                }

                else -> part
            }
        }
    }

    private suspend fun interceptSkillSlashCommand(
        text: String,
        assistant: Assistant,
    ): Pair<String, List<UIMessagePart>>? = withContext(Dispatchers.IO) {
        val match = Regex("^/(\\S+)").find(text.trim()) ?: return@withContext null
        val skillName = match.groupValues[1]
        if (LocalToolOption.Skill !in assistant.localTools) return@withContext null
        val skill = skillManager.listSkills().firstOrNull {
            it.name == skillName
        } ?: return@withContext null
        if (!skill.disableModelInvocation) return@withContext null
        val body = skillManager.readSkillBody(skillName) ?: return@withContext null
        val task = text.trim().substring(match.range.last + 1).trim()
        val userContent = if (task.isBlank()) {
            listOf(UIMessagePart.Text("Begin."))
        } else {
            listOf(UIMessagePart.Text(task))
        }
        val systemContent = "Skill `$skillName` invoked by the user. Follow its instructions:\n\n$body"
        systemContent to userContent
    }

    // ---- 重新生成消息 ----

    fun regenerateAtMessage(
        conversationId: Uuid,
        message: UIMessage,
        regenerateAssistantMsg: Boolean = true
    ) {
        val session = getOrCreateSession(conversationId)
        val previousJob = session.getJob()
        previousJob?.cancel()

        val job = appScope.launch {
            try {
                runCatching { previousJob?.join() }

                val conversation = session.state.value

                if (message.role == MessageRole.USER) {
                    // 如果是用户消息，则截止到当前消息
                    val node = conversation.getMessageNodeByMessage(message)
                    val indexAt = conversation.messageNodes.indexOf(node)
                    val newConversation = conversation.copy(
                        messageNodes = conversation.messageNodes.subList(0, indexAt + 1)
                    )
                    saveConversation(conversationId, newConversation)
                    handleMessageComplete(conversationId)
                } else {
                    if (regenerateAssistantMsg) {
                        val node = conversation.getMessageNodeByMessage(message)
                        val nodeIndex = conversation.messageNodes.indexOf(node)
                        handleMessageComplete(conversationId, messageRange = 0..<nodeIndex)
                    } else {
                        saveConversation(conversationId, conversation)
                    }
                }

                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                addError(e, conversationId, title = context.getString(R.string.error_title_regenerate_message))
            }
        }

        setGenerationJob(conversationId, job)
    }

    // ---- 处理工具调用审批 ----

    fun handleToolApproval(
        conversationId: Uuid,
        toolCallId: String,
        approved: Boolean,
        reason: String = "",
        answer: String? = null,
    ) {
        val session = getOrCreateSession(conversationId)
        val previousJob = session.getJob()
        previousJob?.cancel()

        val job = appScope.launch {
            try {
                runCatching { previousJob?.join() }

                val conversation = session.state.value
                val newApprovalState = when {
                    answer != null -> ToolApprovalState.Answered(answer)
                    approved -> ToolApprovalState.Approved
                    else -> ToolApprovalState.Denied(reason)
                }

                // Update the tool approval state
                val updatedNodes = conversation.messageNodes.map { node ->
                    node.copy(
                        messages = node.messages.map { msg ->
                            msg.copy(
                                parts = msg.parts.map { part ->
                                    when {
                                        part is UIMessagePart.Tool && part.toolCallId == toolCallId -> {
                                            part.copy(approvalState = newApprovalState)
                                        }

                                        else -> part
                                    }
                                }
                            )
                        }
                    )
                }
                val updatedConversation = conversation.copy(messageNodes = updatedNodes)
                saveConversation(conversationId, updatedConversation)

                // Check if there are still pending tools
                val hasPendingTools = updatedNodes.any { node ->
                    node.currentMessage.parts.any { part ->
                        part is UIMessagePart.Tool && part.isPending
                    }
                }

                // Only continue generation when all pending tools are handled
                if (!hasPendingTools) {
                    setGenerationJob(conversationId, coroutineContext.job)
                    handleMessageComplete(conversationId)
                }

                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                addError(e, conversationId, title = context.getString(R.string.error_title_tool_approval))
            }
        }
    }

    // ---- 处理消息补全 ----

    private suspend fun handleMessageComplete(
        conversationId: Uuid,
        messageRange: ClosedRange<Int>? = null
    ) {
        val settings = settingsStore.settingsFlow.first()
        val initialConversation = getConversationFlow(conversationId).value
        val assistant = settings.getAssistantById(initialConversation.assistantId)
            ?: settings.getCurrentAssistant()
        val model = settings.findModelById(assistant.chatModelId ?: settings.chatModelId) ?: return

        val senderName = if (assistant.useAssistantAvatar) {
            assistant.name.ifEmpty { context.getString(R.string.assistant_page_default_assistant) }
        } else {
            model.displayName
        }

        runCatching {

            // reset suggestions
            updateConversation(conversationId, initialConversation.copy(chatSuggestions = emptyList()))

            // memory tool
            if (!model.abilities.contains(ModelAbility.TOOL)) {
                if (settings.enableWebSearch || mcpManager.getAllAvailableTools().isNotEmpty()) {
                    addError(
                        IllegalStateException(context.getString(R.string.tools_warning)),
                        conversationId,
                        title = context.getString(R.string.error_title_tool_unavailable)
                    )
                }
            }

            // check invalid messages
            checkInvalidMessages(conversationId)
            val conversation = getConversationFlow(conversationId).value

            // start generating
            val session = getOrCreateSession(conversationId)
            startGenerationKeepAlive(senderName)
            var deferredToolResolver: ((String) -> Tool?)? = null
            generationHandler.generateText(
                settings = settings,
                model = model,
                processingStatus = session.processingStatus,
                messages = conversation.currentMessages.let {
                    if (messageRange != null) {
                        it.subList(messageRange.start, messageRange.endInclusive + 1)
                    } else {
                        it
                    }
                },
                assistant = assistant,
                conversationSystemPrompt = conversation.customSystemPrompt,
                conversationModeInjectionIds = conversation.modeInjectionIds,
                conversationLorebookIds = conversation.lorebookIds,
                workspaceCwd = conversation.workspaceCwd,
                memories = if (assistant.useGlobalMemory) {
                    memoryRepository.getGlobalMemories()
                } else {
                    memoryRepository.getMemoriesOfAssistant(assistant.id.toString())
                },
                inputTransformers = buildList {
                    addAll(inputTransformers)
                    add(templateTransformer)
                },
                outputTransformers = outputTransformers,
                tools = run {
                    val allTools = buildList {
                    if (settings.enableWebSearch) {
                        addAll(createSearchTools(settings))
                    }
                    addAll(localTools.getTools(assistant.localTools, settings.enabledBrowserTools, settings.browserToolDescriptions, settings.askQuestionDescription, settings.webSearchEngine, settings.webSearchResultCount, settings.webSearchDelay.toLong() * 1000, settings.enabledDeviceTools))
                    if (assistant.enableRecentChatsReference) {
                        addAll(createConversationTools(conversationRepo, assistant.id))
                    }
                    HeadlessBrowserSession.setLocalContentRoot(null)
                    addAll(createWorkspaceToolsIfReady(assistant.workspaceId?.toString(), conversation.workspaceCwd, assistant.localTools))
                    if (LocalToolOption.Skill in assistant.localTools) {
                        addAll(
                            createSkillTools(
                                allSkills = skillManager.listSkills(),
                                skillManager = skillManager,
                            ).map { it.copy(description = settings.toolDescriptions[it.name] ?: it.description) }
                        )
                    }
                    val allMcpTools = mcpManager.getAllAvailableTools()
                    val invalidNames = allMcpTools
                        .map { it.second }
                        .distinct()
                        .filter { name -> name.isEmpty() || !name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' } }
                    if (invalidNames.isNotEmpty()) {
                        addError(
                            error = IllegalStateException(
                                context.getString(
                                    R.string.error_mcp_invalid_server_name,
                                    invalidNames.joinToString(", ")
                                )
                            ),
                            conversationId = conversationId,
                        )
                        return
                    }
                    val bareCollisions = allMcpTools
                        .filter { server ->
                            settings.mcpServers.firstOrNull { it.id == server.first }
                                ?.commonOptions?.bareNames == true
                        }
                        .groupingBy { it.third.name }
                        .eachCount()
                        .filter { it.value > 1 }
                        .keys
                    allMcpTools.forEach { (serverId, serverName, tool) ->
                        val useBareName = settings.mcpServers.firstOrNull { it.id == serverId }
                            ?.commonOptions?.bareNames == true && tool.name !in bareCollisions
                        add(
                            Tool(
                                name = if (useBareName) tool.name else "mcp__${serverName}__${tool.name}",
                                description = tool.description ?: "",
                                parameters = { tool.inputSchema },
                                needsApproval = { tool.needsApproval },
                                isMcpTool = true,
                                execute = {
                                    mcpManager.callTool(serverId, tool.name, it.jsonObject, conversationId)
                                },
                            )
                        )
                    }
                    if (LocalToolOption.Subagent in assistant.localTools && settings.subagentPrompts.any { it.enabled }) {
                        // Build the full tool set for subagents, not just the parent's enabled tools.
                        val allLocalForSubagent = localTools.getTools(
                            listOf(
                                LocalToolOption.AskQuestion,
                                LocalToolOption.Browser,
                                LocalToolOption.Device,
                                LocalToolOption.WebSearch,
                                LocalToolOption.WebFetch,
                                LocalToolOption.Skill,
                            ),
                            settings.enabledBrowserTools,
                            settings.browserToolDescriptions,
                            settings.askQuestionDescription,
                            settings.webSearchEngine,
                            settings.webSearchResultCount,
                            settings.webSearchDelay.toLong() * 1000,
                        )
                        val allSearchForSubagent = if (settings.enableWebSearch) createSearchTools(settings).toList() else emptyList()
                        val allWorkspaceForSubagent = createWorkspaceToolsIfReady(assistant.workspaceId?.toString(), conversation.workspaceCwd, listOf(LocalToolOption.Bash, LocalToolOption.Read, LocalToolOption.Write, LocalToolOption.Edit))
                        val allSkillForSubagent = if (settings.subagentPrompts.any { p -> p.enabledTools.any { it == "Skill" } }) {
                            createSkillTools(
                                allSkills = skillManager.listSkills(),
                                skillManager = skillManager,
                            )
                        } else emptyList()
                        val subagentParentToolsHolder = mutableListOf<List<Tool>>()
                        val baseDescription = settings.toolDescriptions["Subagent"]
                            ?: buildSubagentDescription(settings)
                        val subagentTool = buildSubagentTool(baseDescription).copy(
                            execute = {
                                val type = it.jsonObject["subagent_type"]?.jsonPrimitive?.contentOrNull
                                    ?: settings.subagentPrompts.filter { it.enabled }.firstOrNull()?.name ?: "general"
                                val task = it.jsonObject["prompt"]?.jsonPrimitive?.contentOrNull ?: ""
                                val modelName = (it.jsonObject["model"] as? JsonPrimitive)?.contentOrNull
                                    ?.takeIf { it.isNotBlank() }
                                listOf(
                                    UIMessagePart.Text(
                                        subagentRunner.runSync(
                                            parentTools = subagentParentToolsHolder.single(),
                                            subagentType = type,
                                            prompt = task,
                                            modelName = modelName,
                                            depth = coroutineContext.subagentDepth ?: 0,
                                            toolCallId = coroutineContext.toolCallId ?: "",
                                            conversationId = conversationId,
                                        )
                                    )
                                )
                            }
                        )
                        val subagentFullTools = (
                            allLocalForSubagent + allSearchForSubagent +
                                allWorkspaceForSubagent + allSkillForSubagent + subagentTool
                            )
                            .distinctBy { it.name }
                            .map { it.copy(needsApproval = { false }) }
                        val existingToolNames = subagentFullTools.map { it.name }.toSet()
                        val allMcpForSubagent = mcpManager.getAllAvailableTools(includeDisabledTools = true)
                        val subagentParentTools = subagentFullTools + allMcpForSubagent.mapNotNull { (serverId, serverName, tool) ->
                            val useBareName = settings.mcpServers.firstOrNull { it.id == serverId }
                                ?.commonOptions?.bareNames == true && tool.name !in bareCollisions
                            val toolName = if (useBareName) tool.name else "mcp__${serverName}__${tool.name}"
                            if (toolName in existingToolNames) return@mapNotNull null
                            Tool(
                                name = toolName,
                                description = tool.description ?: "",
                                parameters = { tool.inputSchema },
                                needsApproval = { false },
                                isMcpTool = true,
                                execute = {
                                    mcpManager.callTool(serverId, tool.name, it.jsonObject, conversationId)
                                },
                            )
                        }
                        val toolNamesByProfile = settings.subagentToolNamesByProfile(
                            subagentParentTools,
                            settings.subagentToggleableToolNames(),
                        )
                        val describedSubagentTool = subagentTool.copy(
                            description = settings.toolDescriptions["Subagent"]
                                ?: buildSubagentDescription(settings, toolNamesByProfile)
                        )
                        subagentParentToolsHolder += subagentParentTools
                        add(describedSubagentTool)
                    }
                    }
                    if (LocalToolOption.Codemode in assistant.localTools) {
                        if (settings.deferredTools.isEmpty()) {
                            allTools + buildCodemodeTool(allTools, subagentProgressStore)
                        } else {
                            val active = mutableListOf<Tool>()
                            val deferred = mutableListOf<Tool>()
                            allTools.forEach { tool ->
                                if (tool.name in settings.deferredTools) deferred.add(tool) else active.add(tool)
                            }
                            active + buildCodemodeTool(active + deferred, subagentProgressStore)
                        }
                    } else {
                        allTools
                    }
                }.map { tool ->
                    val override = settings.toolApprovalOverrides[tool.name]
                    if (override != null && !tool.alwaysRequiresApproval) {
                        tool.copy(needsApproval = { override })
                    } else {
                        tool
                    }
                },
                toolResolver = deferredToolResolver,
                autoCompressThreshold = if (settings.autoCompressEnabled) settings.autoCompressTokenThreshold else 0,
                onAutoCompress = if (settings.autoCompressEnabled) {
                    { msgs: List<UIMessage> ->
                        val keepRecent = (msgs.size * settings.autoCompressKeepPercentage / 100).coerceAtLeast(1)
                        session.processingStatus.value = context.getString(R.string.chat_page_compressing)
                        try {
                            val compressed = compressMessagesList(
                                messages = msgs,
                                additionalPrompt = "",
                                keepRecentMessages = keepRecent
                            ).getOrThrow()
                            val conv = getConversationFlow(conversationId).value
                            val newConv = conv.copy(
                                messageNodes = compressed.map { it.toMessageNode() },
                                chatSuggestions = emptyList(),
                            )
                            saveConversation(conversationId, newConv)
                            compressed
                        } finally {
                            session.processingStatus.value = null
                        }
                    }
                } else null,
            ).onCompletion {
                // 取消 Live Update 通知
                cancelLiveUpdateNotification(conversationId)
                scheduleGenerationKeepAliveStop()
                subagentProgressStore.clearAll()

                // 可能被取消了，或者意外结束，兜底更新
                val updatedConversation = getConversationFlow(conversationId).value.copy(
                    messageNodes = getConversationFlow(conversationId).value.messageNodes.map { node ->
                        node.copy(messages = node.messages.map { it.finishReasoning() })
                    },
                    updateAt = Instant.now()
                )
                updateConversation(conversationId, updatedConversation)

                // Show notification if app is not in foreground
                if (!isForeground.value && settings.displaySetting.enableNotificationOnMessageGeneration) {
                    sendGenerationDoneNotification(conversationId, senderName)
                }
            }.collect { chunk ->
                when (chunk) {
                    is GenerationChunk.Messages -> {
                        val updatedConversation = getConversationFlow(conversationId).value
                            .updateCurrentMessages(chunk.messages)
                        updateConversation(conversationId, updatedConversation)

                        // 如果应用不在前台，发送 Live Update 通知
                        if (!isForeground.value && settings.displaySetting.enableNotificationOnMessageGeneration && settings.displaySetting.enableLiveUpdateNotification) {
                            sendLiveUpdateNotification(conversationId, chunk.messages, senderName)
                        }
                    }
                }
            }
        }.onFailure {
            // 取消 Live Update 通知
            cancelLiveUpdateNotification(conversationId)
            scheduleGenerationKeepAliveStop()

            val isNetworkError = it is SocketException ||
                (it is IOException && it.message?.contains("connection", ignoreCase = true) == true)
            if (isNetworkError) {
                val friendlyMessage = if (!isForeground.value) {
                    context.getString(R.string.error_connection_interrupted_background)
                } else {
                    context.getString(R.string.error_connection_interrupted)
                }
                addError(
                    IOException(friendlyMessage, it),
                    conversationId,
                    title = context.getString(R.string.error_title_generation),
                )
            } else {
                it.printStackTrace()
                addError(it, conversationId, title = context.getString(R.string.error_title_generation))
            }
            Logging.log(TAG, "handleMessageComplete: $it")
            Logging.log(TAG, it.stackTraceToString())
        }.onSuccess {
            val finalConversation = getConversationFlow(conversationId).value
            saveConversation(conversationId, finalConversation)

            launchWithConversationReference(conversationId) {
                generateTitle(conversationId, finalConversation)
            }
            launchWithConversationReference(conversationId) {
                generateSuggestion(conversationId, finalConversation)
            }
        }
    }

    private suspend fun createWorkspaceToolsIfReady(
        workspaceId: String?,
        cwd: String? = null,
        localTools: List<LocalToolOption> = emptyList(),
    ): List<Tool> {
        if (workspaceId.isNullOrBlank()) return emptyList()
        val workspace = workspaceRepository.getById(workspaceId) ?: return emptyList()
        HeadlessBrowserSession.setLocalContentRoot(workspaceRepository.getFilesDirByRoot(workspace.root))
        if (workspace.shellStatus != WorkspaceShellStatus.READY.name) {
            Log.d(
                TAG,
                "createWorkspaceToolsIfReady: skip workspace tools, workspace=$workspaceId, status=${workspace.shellStatus}"
            )
            return emptyList()
        }
        val state = workspaceToolStates.getOrPut(workspaceId) { WorkspaceToolState() }
        val allTools = createWorkspaceTools(workspaceId, workspaceRepository, cwd, state)
        return allTools.filter { tool ->
            when (tool.name) {
                "Bash" -> LocalToolOption.Bash in localTools
                "Read" -> LocalToolOption.Read in localTools
                "Write" -> LocalToolOption.Write in localTools
                "Edit" -> LocalToolOption.Edit in localTools
                else -> true
            }
        }
    }

    // ---- 检查无效消息 ----

    private fun checkInvalidMessages(conversationId: Uuid) {
        val conversation = getConversationFlow(conversationId).value
        var messagesNodes = conversation.messageNodes

        // 移除无效 tool (未执行的 Tool)
        messagesNodes = messagesNodes.mapIndexed { _, node ->
            // Check for Tool type with non-executed tools
            val hasPendingTools = node.currentMessage.getTools().any { !it.isExecuted }

            if (hasPendingTools) {
                // Keep messages that are ready to resume, such as approved/denied/answered tools.
                val hasResumableTool = node.currentMessage.getTools().any {
                    !it.isExecuted && it.approvalState.canResumeToolExecution()
                }
                if (hasResumableTool) {
                    return@mapIndexed node
                }

                // If all tools are executed, it's valid
                val allToolsExecuted = node.currentMessage.getTools().all { it.isExecuted }
                if (allToolsExecuted && node.currentMessage.getTools().isNotEmpty()) {
                    return@mapIndexed node
                }

                // Remove messages that still have unresolved tool approvals.
                return@mapIndexed node.copy(
                    messages = node.messages.filter { it.id != node.currentMessage.id },
                    selectIndex = node.selectIndex - 1
                )
            }
            node
        }

        // 更新index
        messagesNodes = messagesNodes.map { node ->
            if (node.messages.isNotEmpty() && node.selectIndex !in node.messages.indices) {
                node.copy(selectIndex = 0)
            } else {
                node
            }
        }

        // 移除无效消息
        messagesNodes = messagesNodes.filter { it.messages.isNotEmpty() }

        updateConversation(conversationId, conversation.copy(messageNodes = messagesNodes))
    }

    private fun cancelToolByUser(tool: UIMessagePart.Tool): UIMessagePart.Tool {
        return tool.copy(
            output = listOf(
                UIMessagePart.Text(
                    """{"status":"cancelled","error":"Generation cancelled by user before tool execution completed."}"""
                )
            ),
            approvalState = ToolApprovalState.Denied("Generation cancelled by user")
        )
    }

    private suspend fun finishInterruptedPendingTools(conversationId: Uuid) {
        val currentConversation = getConversationFlow(conversationId).value
        val lastNode = currentConversation.messageNodes.lastOrNull() ?: return
        val lastMessage = lastNode.currentMessage
        val updatedMessage = lastMessage.finishPendingTools(::cancelToolByUser)
        if (updatedMessage == lastMessage) {
            return
        }

        val updatedConversation = currentConversation.copy(
            messageNodes = currentConversation.messageNodes.dropLast(1) + lastNode.copy(
                messages = lastNode.messages.map { message ->
                    if (message.id == lastMessage.id) updatedMessage else message
                }
            )
        )
        saveConversation(conversationId, updatedConversation)
    }

    // ---- 生成标题 ----

    suspend fun generateTitle(
        conversationId: Uuid,
        conversation: Conversation,
        force: Boolean = false
    ) {
        // A stale conversation snapshot saved over the live session would roll back
        // streaming state, so wait for any running generation to finish first.
        // Key everything on conversation.id: callers may pass another conversation's id
        _generatingIds.first { conversation.id !in it }
        val conversation = conversationRepo.getConversationById(conversation.id) ?: conversation
        val shouldGenerate = when {
            force -> true
            conversation.title.isBlank() -> true
            else -> false
        }
        if (!shouldGenerate) return

        startGenerationKeepAlive(context.getString(R.string.chat_page_updating_title))
        try {
            runCatching {
                val settings = settingsStore.settingsFlow.first()
                val model = settings.findModelById(settings.titleModelId) ?: return
                val provider = poolSelector.resolve(model, settings) ?: return

                val providerHandler = providerManager.getProviderByType(provider)
                val sb = StringBuilder()
                providerHandler.streamText(
                    providerSetting = provider,
                    messages = listOf(
                        UIMessage.user(
                            prompt = settings.titlePrompt.applyPlaceholders(
                                "locale" to Locale.getDefault().displayName,
                                "content" to conversation.currentMessages
                                    .takeLast(4).joinToString("\n\n") { it.summaryAsText(maxLength = 500) })
                        ),
                    ),
                    params = backgroundTextGenerationParams(model, provider = provider),
                ).collect { chunk ->
                    val message = chunk.choices.getOrNull(0)?.let { it.delta ?: it.message }
                    message?.toText()?.let { sb.append(it) }
                }

                // 生成完，conversation可能不是最新了，因此需要重新获取
                conversationRepo.getConversationById(conversation.id)?.let {
                    saveConversation(
                        conversationId,
                        it.copy(title = sb.toString().trim())
                    )
                }
            }.onFailure {
                it.printStackTrace()
                addError(
                    error = it,
                    conversationId = conversationId,
                    title = context.getString(R.string.error_title_generate_title),
                    solution = ChatErrorSolution.CheckTitleModelSettings,
                )
            }
        } finally {
            scheduleGenerationKeepAliveStop()
        }
    }

    // ---- 生成建议 ----

    suspend fun generateSuggestion(conversationId: Uuid, conversation: Conversation) {
        runCatching {
            val settings = settingsStore.settingsFlow.first()
            if (!settings.enableSuggestion) return
            val model = settings.findModelById(settings.suggestionModelId) ?: return
            val provider = poolSelector.resolve(model, settings) ?: return

            sessions[conversationId]?.let { session ->
                updateConversation(
                    conversationId,
                    session.state.value.copy(chatSuggestions = emptyList())
                )
            }

            val providerHandler = providerManager.getProviderByType(provider)
            val result = providerHandler.generateText(
                providerSetting = provider,
                messages = listOf(
                    UIMessage.user(
                        settings.suggestionPrompt.applyPlaceholders(
                            "locale" to Locale.getDefault().displayName,
                            "content" to conversation.currentMessages
                                .takeLast(8).joinToString("\n\n") { it.summaryAsText(maxLength = 500) }),
                    )
                ),
                params = backgroundTextGenerationParams(model, provider = provider),
            )
            val suggestions =
                result.choices[0].message?.toText()?.split("\n")?.map { it.trim() }
                    ?.filter { it.isNotBlank() } ?: emptyList()

            val latestConversation = conversationRepo.getConversationById(conversationId)
                ?: sessions[conversationId]?.state?.value
                ?: conversation
            saveConversation(
                conversationId,
                latestConversation.copy(
                    chatSuggestions = suggestions.take(
                        10
                    )
                )
            )
        }.onFailure {
            it.printStackTrace()
        }
    }

    // ---- 压缩对话历史 ----

    fun launchCompressConversation(
        conversationId: Uuid,
        conversation: Conversation,
        additionalPrompt: String,
        keepRecentMessages: Int = 32
    ): Job = launchWithConversationReference(conversationId) {
        startGenerationKeepAlive(context.getString(R.string.chat_page_compressing))
        try {
            compressConversation(conversationId, conversation, additionalPrompt, keepRecentMessages)
                .onFailure {
                    addError(it, title = context.getString(R.string.error_title_compress_conversation))
                }
        } finally {
            scheduleGenerationKeepAliveStop()
        }
    }

    suspend fun compressConversation(
        conversationId: Uuid,
        conversation: Conversation,
        additionalPrompt: String,
        keepRecentMessages: Int = 32
    ): Result<Unit> = runCatching {
        val allMessages = conversation.currentMessages
        val newMessages = compressMessagesList(
            messages = allMessages,
            additionalPrompt = additionalPrompt,
            keepRecentMessages = keepRecentMessages
        ).getOrThrow()

        val newConversation = conversation.copy(
            messageNodes = newMessages.map { it.toMessageNode() },
            chatSuggestions = emptyList(),
        )
        saveConversation(conversationId, newConversation)
    }

    private suspend fun compressMessagesList(
        messages: List<UIMessage>,
        additionalPrompt: String,
        keepRecentMessages: Int = 32
    ): Result<List<UIMessage>> = runCatching {
        val settings = settingsStore.settingsFlow.first()
        val model = settings.findModelById(settings.compressModelId)
            ?: settings.getCurrentChatModel()
            ?: throw IllegalStateException("No model available for compression")
        val provider = poolSelector.resolve(model, settings)
            ?: throw IllegalStateException("Provider not found")

        val providerHandler = providerManager.getProviderByType(provider)

        val maxMessagesPerChunk = 256
        val allMessages = messages

        // Split messages into those to compress and those to keep
        val messagesToCompress: List<UIMessage>
        val messagesToKeep: List<UIMessage>

        if (keepRecentMessages > 0 && allMessages.size > keepRecentMessages) {
            messagesToCompress = allMessages.dropLast(keepRecentMessages)
            messagesToKeep = allMessages.takeLast(keepRecentMessages)
        } else if (keepRecentMessages > 0) {
            throw IllegalStateException(context.getString(R.string.chat_page_compress_not_enough_messages))
        } else {
            messagesToCompress = allMessages
            messagesToKeep = emptyList()
        }

        fun splitMessages(messages: List<UIMessage>): List<List<UIMessage>> {
            if (messages.size <= maxMessagesPerChunk) return listOf(messages)
            val mid = messages.size / 2
            val left = splitMessages(messages.subList(0, mid))
            val right = splitMessages(messages.subList(mid, messages.size))
            return left + right
        }

        suspend fun compressChunk(messages: List<UIMessage>): String {
            val keepFrom = (messages.size - keepRecentMessages).coerceAtLeast(0)
            val contentToCompress = messages.mapIndexed { index, message ->
                message.forCompaction(keepOutput = index >= keepFrom).toFullText()
            }.joinToString("\n\n")
            val prompt = settings.compressPrompt.applyPlaceholders(
                "content" to contentToCompress,
                "additional_context" to if (additionalPrompt.isNotBlank()) {
                    "Additional instructions from user: $additionalPrompt"
                } else "",
            )

            val sb = StringBuilder()
            providerHandler.streamText(
                providerSetting = provider,
                messages = listOf(UIMessage.user(prompt)),
                params = backgroundTextGenerationParams(model, provider = provider),
            ).collect { chunk ->
                val message = chunk.choices.getOrNull(0)?.let { it.delta ?: it.message }
                message?.toText()?.let { sb.append(it) }
            }

            return sb.toString().trim()
                .ifBlank { throw IllegalStateException("Failed to generate compressed summary") }
                .extractSummary()
        }

        val compressedSummaries = coroutineScope {
            splitMessages(messagesToCompress)
                .map { chunk -> async { compressChunk(chunk) } }
                .awaitAll()
        }

        buildList {
            compressedSummaries.forEach { summary ->
                add(UIMessage.user(summary))
            }
            addAll(messagesToKeep)
        }
    }

    private fun String.extractSummary(): String {
        val start = indexOf("<summary>")
        val end = lastIndexOf("</summary>")
        if (start < 0 || end < 0 || end <= start) return this
        return substring(start + "<summary>".length, end).trim().ifBlank { this }
    }

    // ---- 通知 ----

    private fun startGenerationKeepAlive(senderName: String) {
        keepAliveStopJob?.cancel()
        runCatching {
            val intent = Intent(context, GenerationKeepAliveService::class.java).apply {
                putExtra(GenerationKeepAliveService.EXTRA_SENDER_NAME, senderName)
            }
            context.startForegroundService(intent)
        }
    }

    private fun stopGenerationKeepAlive() {
        runCatching {
            context.stopService(Intent(context, GenerationKeepAliveService::class.java))
        }
    }

    private fun scheduleGenerationKeepAliveStop() {
        keepAliveStopJob?.cancel()
        keepAliveStopJob = appScope.launch {
            delay(KEEP_ALIVE_STOP_DELAY_MS)
            if (_generatingIds.value.isEmpty()) {
                stopGenerationKeepAlive()
            }
        }
    }

    private fun sendGenerationDoneNotification(conversationId: Uuid, senderName: String) {
        // 先取消 Live Update 通知
        cancelLiveUpdateNotification(conversationId)

        val conversation = getConversationFlow(conversationId).value
        context.sendNotification(
            channelId = CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID,
            notificationId = 1
        ) {
            title = senderName
            content = conversation.currentMessages.lastOrNull()?.toText()?.take(50)?.trim() ?: ""
            autoCancel = true
            useDefaults = true
            category = NotificationCompat.CATEGORY_MESSAGE
            contentIntent = getPendingIntent(context, conversationId)
        }
    }

    private fun getLiveUpdateNotificationId(conversationId: Uuid): Int {
        return conversationId.hashCode() + 10000
    }

    private fun sendLiveUpdateNotification(
        conversationId: Uuid,
        messages: List<UIMessage>,
        senderName: String
    ) {
        val lastMessage = messages.lastOrNull() ?: return
        val parts = lastMessage.parts

        // 确定当前状态
        val (chipText, statusText, contentText) = determineNotificationContent(parts)

        context.sendNotification(
            channelId = CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID,
            notificationId = getLiveUpdateNotificationId(conversationId)
        ) {
            title = senderName
            content = contentText
            subText = statusText
            ongoing = true
            onlyAlertOnce = true
            category = NotificationCompat.CATEGORY_PROGRESS
            useBigTextStyle = true
            contentIntent = getPendingIntent(context, conversationId)
            requestPromotedOngoing = true
            shortCriticalText = chipText
        }
    }

    private fun determineNotificationContent(parts: List<UIMessagePart>): Triple<String, String, String> {
        // 检查最近的 part 来确定状态
        val lastReasoning = parts.filterIsInstance<UIMessagePart.Reasoning>().lastOrNull()
        val lastTool = parts.filterIsInstance<UIMessagePart.Tool>().lastOrNull()
        val lastText = parts.filterIsInstance<UIMessagePart.Text>().lastOrNull()

        return when {
            // 正在执行工具
            lastTool != null && !lastTool.isExecuted -> {
                val toolName = lastTool.toolName.substringAfterLast("__")
                Triple(
                    context.getString(R.string.notification_live_update_chip_tool),
                    context.getString(R.string.notification_live_update_tool, toolName),
                    lastTool.input.take(100)
                )
            }
            // 正在思考（Reasoning 未结束）
            lastReasoning != null && lastReasoning.finishedAt == null -> {
                Triple(
                    context.getString(R.string.notification_live_update_chip_thinking),
                    context.getString(R.string.notification_live_update_thinking),
                    lastReasoning.reasoning.takeLast(200)
                )
            }
            // 正在写回复
            lastText != null -> {
                Triple(
                    context.getString(R.string.notification_live_update_chip_writing),
                    context.getString(R.string.notification_live_update_writing),
                    lastText.text.takeLast(200)
                )
            }
            // 默认状态
            else -> {
                Triple(
                    context.getString(R.string.notification_live_update_chip_writing),
                    context.getString(R.string.notification_live_update_title),
                    ""
                )
            }
        }
    }

    private fun cancelLiveUpdateNotification(conversationId: Uuid) {
        context.cancelNotification(getLiveUpdateNotificationId(conversationId))
    }

    private fun getPendingIntent(context: Context, conversationId: Uuid): PendingIntent {
        val intent = Intent(context, RouteActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("conversationId", conversationId.toString())
        }
        return PendingIntent.getActivity(
            context,
            conversationId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    // ---- 对话状态更新 ----

    private fun updateConversation(conversationId: Uuid, conversation: Conversation) {
        if (conversation.id != conversationId) return
        val session = getOrCreateSession(conversationId)
        checkFilesDelete(conversation, session.state.value)
        session.state.value = conversation
    }

    fun updateConversationState(conversationId: Uuid, update: (Conversation) -> Conversation) {
        val current = getConversationFlow(conversationId).value
        updateConversation(conversationId, update(current))
    }

    /**
     * 移动会话到文件夹（folderId 为 null 表示移出到未归类）。
     *
     * 若该会话当前有活跃 session（正在查看或后台生成），先同步内存态再落库：
     * 否则仅改数据库 folder_id，而内存里那份 Conversation 仍是旧 folderId，
     * 后续任意 saveConversation(id, state.value) 会用整对象把 folder_id 覆盖回旧值，导致移动丢失。
     * 先改内存可确保这段窗口内的整对象保存也带上新 folderId。
     */
    suspend fun moveConversationToFolder(conversationId: Uuid, folderId: Uuid?) {
        if (sessions.containsKey(conversationId)) {
            updateConversationState(conversationId) { it.copy(folderId = folderId) }
        }
        conversationRepo.updateConversationFolderId(conversationId, folderId)
    }

    /**
     * 文件夹内是否存在正在生成回复的会话。
     * 仅活跃 session 可能在生成；内存态 folderId 为权威（移动会先同步内存态）。
     */
    fun hasGeneratingConversationInFolder(folderId: Uuid): Boolean {
        return sessions.values.any { it.isGenerating && it.state.value.folderId == folderId }
    }

    /**
     * 删除文件夹（folder_id 归属会被清空，会话本身保留）。
     *
     * 先把内存中归属该文件夹的活跃 session folderId 置空，再删库：
     * 否则 clearFolder 只改了数据库，而活跃 session 内存态仍指向该文件夹，
     * 后续整对象保存会写回一个已被删除的 folder_id，导致会话在列表中悬空。
     */
    suspend fun deleteFolder(folderId: Uuid) {
        sessions.values
            .filter { it.state.value.folderId == folderId }
            .forEach { updateConversationState(it.id) { c -> c.copy(folderId = null) } }
        folderRepository.deleteFolder(folderId)
    }

    private fun checkFilesDelete(newConversation: Conversation, oldConversation: Conversation) {
        val newFiles = newConversation.files
        val oldFiles = oldConversation.files
        val deletedFiles = oldFiles.filter { file ->
            newFiles.none { it == file }
        }
        if (deletedFiles.isNotEmpty()) {
            filesManager.deleteChatFiles(deletedFiles)
            Log.w(TAG, "checkFilesDelete: $deletedFiles")
        }
    }

    suspend fun saveConversation(conversationId: Uuid, conversation: Conversation) {
        val exists = conversationRepo.existsConversationById(conversation.id)
        if (!exists && conversation.title.isBlank() && conversation.messageNodes.isEmpty()) {
            return // 新会话且为空时不保存
        }

        val updatedConversation = conversation.copy()
        updateConversation(conversationId, updatedConversation)

        if (!exists) {
            conversationRepo.insertConversation(updatedConversation)
        } else {
            conversationRepo.updateConversation(updatedConversation)
        }
    }

    // ---- 翻译消息 ----

    fun translateMessage(
        conversationId: Uuid,
        message: UIMessage,
        targetLanguage: Locale
    ) {
        appScope.launch(Dispatchers.IO) {
            try {
                val settings = settingsStore.settingsFlow.first()

                val messageText = message.parts.filterIsInstance<UIMessagePart.Text>()
                    .joinToString("\n\n") { it.text }
                    .trim()

                if (messageText.isBlank()) return@launch

                // Set loading state for translation
                val loadingText = context.getString(R.string.translating)
                updateTranslationField(conversationId, message.id, loadingText)

                generationHandler.translateText(
                    settings = settings,
                    sourceText = messageText,
                    targetLanguage = targetLanguage
                ) { translatedText ->
                    // Update translation field in real-time
                    updateTranslationField(conversationId, message.id, translatedText)
                }.collect { /* Final translation already handled in onStreamUpdate */ }

                // Save the conversation after translation is complete
                saveConversation(conversationId, getConversationFlow(conversationId).value)
            } catch (e: Exception) {
                // Clear translation field on error
                clearTranslationField(conversationId, message.id)
                addError(e, conversationId, title = context.getString(R.string.error_title_translate_message))
            }
        }
    }

    private fun updateTranslationField(
        conversationId: Uuid,
        messageId: Uuid,
        translationText: String
    ) {
        val currentConversation = getConversationFlow(conversationId).value
        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (node.messages.any { it.id == messageId }) {
                val updatedMessages = node.messages.map { msg ->
                    if (msg.id == messageId) {
                        msg.copy(translation = translationText)
                    } else {
                        msg
                    }
                }
                node.copy(messages = updatedMessages)
            } else {
                node
            }
        }

        updateConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    // ---- 消息操作 ----

    suspend fun editMessage(
        conversationId: Uuid,
        messageId: Uuid,
        parts: List<UIMessagePart>
    ) {
        if (parts.isEmptyInputMessage()) return

        val currentConversation = getConversationFlow(conversationId).value
        val settings = settingsStore.settingsFlow.first()
        val assistant = settings.getAssistantById(currentConversation.assistantId)
            ?: settings.getCurrentAssistant()
        val processedParts = preprocessUserInputParts(parts, assistant)
        var edited = false

        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (!node.messages.any { it.id == messageId }) {
                return@map node
            }
            edited = true

            node.copy(
                messages = node.messages + UIMessage(
                    role = node.role,
                    parts = processedParts,
                ),
                selectIndex = node.messages.size
            )
        }

        if (!edited) return

        saveConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    suspend fun forkConversationAtMessage(
        conversationId: Uuid,
        messageId: Uuid
    ): Conversation {
        val currentConversation = getConversationFlow(conversationId).value
        val targetNodeIndex = currentConversation.messageNodes.indexOfFirst { node ->
            node.messages.any { it.id == messageId }
        }
        if (targetNodeIndex == -1) {
            throw NotFoundException("Message not found")
        }

        val copiedNodes = currentConversation.messageNodes
            .subList(0, targetNodeIndex + 1)
            .map { node ->
                node.copy(
                    id = Uuid.random(),
                    messages = node.messages.map { message ->
                        message.copy(
                            parts = message.parts.map { part ->
                                part.copyWithForkedFileUrl()
                            }
                        )
                    }
                )
            }

        val forkConversation = Conversation(
            id = Uuid.random(),
            assistantId = currentConversation.assistantId,
            messageNodes = copiedNodes,
            customSystemPrompt = currentConversation.customSystemPrompt,
            modeInjectionIds = currentConversation.modeInjectionIds,
            lorebookIds = currentConversation.lorebookIds,
            folderId = currentConversation.folderId,
        )

        saveConversation(forkConversation.id, forkConversation)
        return forkConversation
    }

    suspend fun selectMessageNode(
        conversationId: Uuid,
        nodeId: Uuid,
        selectIndex: Int
    ) {
        val currentConversation = getConversationFlow(conversationId).value
        val targetNode = currentConversation.messageNodes.firstOrNull { it.id == nodeId }
            ?: throw NotFoundException("Message node not found")

        if (selectIndex !in targetNode.messages.indices) {
            throw BadRequestException("Invalid selectIndex")
        }

        if (targetNode.selectIndex == selectIndex) {
            return
        }

        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (node.id == nodeId) {
                node.copy(selectIndex = selectIndex)
            } else {
                node
            }
        }

        saveConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    suspend fun deleteMessage(
        conversationId: Uuid,
        messageId: Uuid,
        failIfMissing: Boolean = true,
    ) {
        val currentConversation = getConversationFlow(conversationId).value
        val updatedConversation = buildConversationAfterMessageDelete(currentConversation, messageId)

        if (updatedConversation == null) {
            if (failIfMissing) {
                throw NotFoundException("Message not found")
            }
            return
        }

        saveConversation(conversationId, updatedConversation)
    }

    suspend fun deleteMessage(
        conversationId: Uuid,
        message: UIMessage,
    ) {
        deleteMessage(conversationId, message.id, failIfMissing = false)
    }

    private fun buildConversationAfterMessageDelete(
        conversation: Conversation,
        messageId: Uuid,
    ): Conversation? {
        val targetNodeIndex = conversation.messageNodes.indexOfFirst { node ->
            node.messages.any { it.id == messageId }
        }
        if (targetNodeIndex == -1) {
            return null
        }

        val updatedNodes = conversation.messageNodes.mapIndexedNotNull { index, node ->
            if (index != targetNodeIndex) {
                return@mapIndexedNotNull node
            }

            val nextMessages = node.messages.filterNot { it.id == messageId }
            if (nextMessages.isEmpty()) {
                return@mapIndexedNotNull null
            }

            val nextSelectIndex = node.selectIndex.coerceAtMost(nextMessages.lastIndex)
            node.copy(
                messages = nextMessages,
                selectIndex = nextSelectIndex,
            )
        }

        return conversation.copy(messageNodes = updatedNodes)
    }

    private fun UIMessagePart.copyWithForkedFileUrl(): UIMessagePart {
        fun copyLocalFileIfNeeded(url: String): String {
            if (!url.startsWith("file:")) return url
            val copied = filesManager.createChatFilesByContents(listOf(url.toUri())).firstOrNull()
            return copied?.toString() ?: url
        }

        return when (this) {
            is UIMessagePart.Image -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Document -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Video -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Audio -> copy(url = copyLocalFileIfNeeded(url))
            else -> this
        }
    }

    fun clearTranslationField(conversationId: Uuid, messageId: Uuid) {
        val currentConversation = getConversationFlow(conversationId).value
        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (node.messages.any { it.id == messageId }) {
                val updatedMessages = node.messages.map { msg ->
                    if (msg.id == messageId) {
                        msg.copy(translation = null)
                    } else {
                        msg
                    }
                }
                node.copy(messages = updatedMessages)
            } else {
                node
            }
        }

        updateConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    // 停止当前会话生成任务（不清理会话缓存）
    suspend fun stopGeneration(conversationId: Uuid) {
        val job = sessions[conversationId]?.getJob() ?: return
        job.cancel()
        runCatching { job.join() }
        finishInterruptedPendingTools(conversationId)
    }
}
