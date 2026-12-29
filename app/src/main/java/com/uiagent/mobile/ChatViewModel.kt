package com.uiagent.mobile

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.uiagent.mobile.agent.AgentOrchestrator
import com.uiagent.mobile.agent.AgentRunStatus
import com.uiagent.mobile.agent.AssistantAccessibilityService
import com.uiagent.mobile.agent.GeminiModelOption
import com.uiagent.mobile.data.ChatRepository
import com.uiagent.mobile.model.ChatAttachment
import com.uiagent.mobile.model.ChatMessage
import com.uiagent.mobile.model.ChatScoreSummary
import com.uiagent.mobile.model.ChatThread
import com.uiagent.mobile.model.ChatUiState
import com.uiagent.mobile.model.MessageRating
import com.uiagent.mobile.model.MessageSender
import com.uiagent.mobile.model.MessageStatus
import com.uiagent.mobile.model.VoiceLanguage
import com.uiagent.mobile.overlay.FloatingBubbleService
import com.uiagent.mobile.ui.theme.AppThemeMode
import com.uiagent.mobile.voice.VoiceInputManager
import com.uiagent.mobile.voice.VoiceOutputManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = ChatRepository(appContext)
    private val voiceOutput = VoiceOutputManager(appContext)
    private val voiceInput = VoiceInputManager(appContext)
    private val orchestrator = AgentOrchestrator(appContext, repository)
    private val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val defaultGreeting = application.getString(R.string.initial_greeting)
    private val newChatTitle = application.getString(R.string.new_chat_title)

    private var activeAgentJob: Job? = null

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    init {
        val savedTheme = repository.loadThemeMode()
        val savedAutoSpeak = repository.loadAutoSpeakReplies()
        val savedAutoSendVoice = repository.loadAutoSendVoice()
        val savedConfirmSensitive = repository.loadConfirmSensitiveActions()
        val savedMaxSteps = repository.loadMaxAgentSteps()
        val savedModel = repository.loadModelOption()
        val savedVoiceLang = repository.loadVoiceLanguage()
        val savedThreads = repository.loadThreads()
        val initialThreads = if (savedThreads.isEmpty()) listOf(createEmptyThread()) else savedThreads
        val activeId = initialThreads.first().id
        val keyCount = repository.configuredKeyCount()
        val perms = orchestrator.getPermissionsStatus(FloatingBubbleService.isRunning.value)

        _uiState.value = ChatUiState(
            threads = initialThreads,
            activeThreadId = activeId,
            themeMode = savedTheme,
            autoSpeakReplies = savedAutoSpeak,
            autoSendVoice = savedAutoSendVoice,
            confirmSensitiveActions = savedConfirmSensitive,
            maxAgentSteps = savedMaxSteps,
            modelOption = savedModel,
            voiceLanguage = savedVoiceLang,
            configuredKeyCount = keyCount,
            permissions = perms,
            isApiKeysDialogOpen = false,
            chatScore = computeChatScore(initialThreads),
        )
        if (savedThreads.isEmpty()) {
            repository.saveThreads(initialThreads)
        }

        viewModelScope.launch {
            voiceOutput.speakingMessageId.collect { msgId ->
                _uiState.update { it.copy(speakingMessageId = msgId) }
            }
        }
        viewModelScope.launch {
            voiceOutput.lastError.collect { err ->
                if (err != null) {
                    _uiState.update { it.copy(errorBanner = err) }
                    voiceOutput.clearError()
                }
            }
        }
        viewModelScope.launch {
            voiceInput.isListening.collect { listening ->
                _uiState.update { it.copy(isListening = listening) }
            }
        }
        viewModelScope.launch {
            voiceInput.partialText.collect { partial ->
                _uiState.update { it.copy(partialVoiceText = partial) }
            }
        }
        viewModelScope.launch {
            voiceInput.rmsLevel.collect { rms ->
                _uiState.update { it.copy(voiceRmsLevel = rms) }
            }
        }
        viewModelScope.launch {
            AssistantAccessibilityService.isConnected.collect {
                refreshPermissions()
            }
        }
        viewModelScope.launch {
            AssistantAccessibilityService.foregroundPackage.collect { pkg ->
                val label = AssistantAccessibilityService.instance?.resolveAppLabel(pkg)
                    ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
                _uiState.update { it.copy(activeForegroundApp = if (pkg.isBlank()) "" else label) }
            }
        }
        viewModelScope.launch {
            FloatingBubbleService.isRunning.collect { running ->
                refreshPermissions(bubbleOverride = running)
            }
        }
        viewModelScope.launch {
            AgentOrchestrator.sharedStatus.collect { status ->
                _uiState.update { it.copy(agentStatus = status) }
            }
        }
    }

    fun refreshOnResume() {
        refreshPermissions()
        if (!_uiState.value.isSending) {
            val savedThreads = repository.loadThreads()
            if (savedThreads.isNotEmpty()) {
                val activeId = _uiState.value.activeThreadId
                val nextActive = if (savedThreads.any { it.id == activeId }) activeId else savedThreads.first().id
                _uiState.update {
                    it.copy(
                        threads = savedThreads,
                        activeThreadId = nextActive,
                        configuredKeyCount = repository.configuredKeyCount(),
                        chatScore = computeChatScore(savedThreads),
                    )
                }
            }
        }
    }

    fun refreshPermissions(bubbleOverride: Boolean? = null) {
        val bubble = bubbleOverride ?: FloatingBubbleService.isRunning.value
        val perms = orchestrator.getPermissionsStatus(bubble)
        _uiState.update { it.copy(permissions = perms) }
    }

    fun sendMessage(
        rawText: String,
        speakReply: Boolean = false,
        onExternalHandoff: () -> Unit = {},
    ): Boolean {
        val state = _uiState.value
        val trimmed = rawText.trim()
        val attachment = state.pendingAttachment
        if ((trimmed.isEmpty() && attachment == null) || state.isSending) return false

        // Allow unambiguous fast commands even without API key; otherwise prompt for key
        val isLikelySimpleLocal = isQuickLocalCandidate(trimmed)
        if (!isLikelySimpleLocal && repository.configuredKeyCount() == 0) {
            _uiState.update { it.copy(isApiKeysDialogOpen = true, errorBanner = null) }
            return false
        }

        voiceInput.stop()
        voiceOutput.stop()

        val activeThread = state.activeThread ?: createEmptyThread()
        val now = currentTimeLabel()
        val userMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            sender = MessageSender.USER,
            text = trimmed.ifEmpty { attachment?.label.orEmpty() },
            time = now,
            status = MessageStatus.SENT,
            attachment = attachment,
        )

        val updatedTitle = if (activeThread.title == newChatTitle) {
            buildThreadTitle(userMessage.text)
        } else {
            activeThread.title
        }

        val updatedThread = activeThread.copy(
            title = updatedTitle,
            updatedAt = now,
            messages = activeThread.messages + userMessage,
        )
        val updatedThreads = replaceOrPrependThread(state.threads, updatedThread)
        repository.saveThreads(updatedThreads)

        val initialRunStatus = AgentRunStatus(
            isRunning = true,
            goal = trimmed,
            currentStepText = "Thinking...",
            stepNumber = 1,
            maxSteps = state.maxAgentSteps,
            logs = emptyList(),
        )
        AgentOrchestrator.updateSharedStatus(initialRunStatus)
        AgentOrchestrator.registerStopHandler { stopAgentTask() }

        _uiState.update {
            it.copy(
                threads = updatedThreads,
                activeThreadId = updatedThread.id,
                isSending = true,
                isAttachmentTrayOpen = false,
                pendingAttachment = null,
                errorBanner = null,
                agentStatus = initialRunStatus,
                chatScore = computeChatScore(updatedThreads),
            )
        }

        val historySnapshot = updatedThread.messages
        val includeScreen = state.includeScreenContext
        val maxSteps = state.maxAgentSteps
        val confirmSensitive = state.confirmSensitiveActions

        activeAgentJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    orchestrator.runGoal(
                        userGoal = trimmed,
                        history = historySnapshot,
                        includeScreenContext = includeScreen,
                        maxSteps = maxSteps,
                        confirmSensitiveActions = confirmSensitive,
                        onStatusUpdate = { stepText, stepNumber, logs ->
                            val next = AgentRunStatus(
                                isRunning = true,
                                goal = trimmed,
                                currentStepText = stepText,
                                stepNumber = stepNumber,
                                maxSteps = maxSteps,
                                logs = logs,
                            )
                            AgentOrchestrator.updateSharedStatus(next)
                        },
                        onExternalHandoff = {
                            viewModelScope.launch(Dispatchers.Main) {
                                onExternalHandoff()
                            }
                        },
                    )
                }
            }

            AgentOrchestrator.registerStopHandler(null)
            AgentOrchestrator.updateSharedStatus(AgentRunStatus())

            result.fold(
                onSuccess = { outcome ->
                    val parsed = ChatRepository.parseReply(outcome.replyText)
                    val replyMsg = ChatMessage(
                        id = UUID.randomUUID().toString(),
                        sender = MessageSender.ASSISTANT,
                        text = parsed.intro,
                        bullets = parsed.bullets,
                        actionLogs = outcome.actionLogs,
                        time = currentTimeLabel(),
                        status = MessageStatus.READ,
                    )
                    updateThreadMessages(updatedThread.id) { currentMessages ->
                        currentMessages.map { msg ->
                            if (msg.id == userMessage.id) msg.copy(status = MessageStatus.READ) else msg
                        } + replyMsg
                    }
                    _uiState.update { it.copy(isSending = false) }
                    val currentState = _uiState.value
                    if (speakReply || currentState.autoSpeakReplies) {
                        voiceOutput.speak(
                            messageId = replyMsg.id,
                            rawText = formatMessageForSpeech(replyMsg),
                            voiceLanguage = currentState.voiceLanguage,
                        )
                    }
                },
                onFailure = { error ->
                    val message = error.message ?: "Request failed"
                    val errorMsg = ChatMessage(
                        id = UUID.randomUUID().toString(),
                        sender = MessageSender.SYSTEM,
                        text = message,
                        time = currentTimeLabel(),
                        status = MessageStatus.READ,
                    )
                    updateThreadMessages(updatedThread.id) { it + errorMsg }
                    _uiState.update { it.copy(isSending = false, errorBanner = message) }
                },
            )
        }
        return true
    }

    private fun isQuickLocalCandidate(text: String): Boolean {
        val t = text.trim().lowercase()
        val quickTerms = listOf(
            "torch on", "torch off", "flashlight on", "flashlight off",
            "volume up", "volume down", "mute", "battery", "battery kitni hai",
            "home", "back", "screenshot", "notifications", "recents",
        )
        return t in quickTerms ||
            t.startsWith("open ") ||
            t.endsWith(" kholo") ||
            t.endsWith(" open karo")
    }

    fun stopAgentTask() {
        orchestrator.requestCancel()
        activeAgentJob?.cancel()
        activeAgentJob = null
        AgentOrchestrator.registerStopHandler(null)
        AgentOrchestrator.updateSharedStatus(AgentRunStatus())
        _uiState.update { it.copy(isSending = false) }
    }

    fun startLiveVoice(
        onFinalResult: (String) -> Unit,
        onFallbackNeeded: () -> Unit,
    ) {
        voiceOutput.stop()
        val langTag = _uiState.value.voiceLanguage.bcp47 ?: Locale.getDefault().toLanguageTag()
        val started = voiceInput.startListening(
            languageTag = langTag,
            onFinalResult = { spoken ->
                onFinalResult(spoken)
            },
            onError = { err ->
                showInfoMessage(err)
            },
        )
        if (!started) {
            onFallbackNeeded()
        }
    }

    fun stopLiveVoice() {
        voiceInput.stop()
    }

    fun toggleFloatingBubble(enable: Boolean): Boolean {
        if (enable) {
            if (!Settings.canDrawOverlays(appContext)) {
                showInfoMessage("Please grant 'Display over other apps' permission first.")
                return false
            }
            FloatingBubbleService.start(appContext)
            refreshPermissions(bubbleOverride = true)
            return true
        } else {
            FloatingBubbleService.stop(appContext)
            refreshPermissions(bubbleOverride = false)
            return true
        }
    }

    fun startNewChat() {
        voiceOutput.stop()
        voiceInput.stop()
        val current = _uiState.value
        val existingEmpty = current.threads.firstOrNull { thread ->
            thread.messages.none { it.sender == MessageSender.USER }
        }
        if (existingEmpty != null) {
            _uiState.update {
                it.copy(
                    activeThreadId = existingEmpty.id,
                    isRecentChatsSheetOpen = false,
                    isSettingsSheetOpen = false,
                    isAttachmentTrayOpen = false,
                    pendingAttachment = null,
                    errorBanner = null,
                )
            }
            return
        }
        val fresh = createEmptyThread()
        val updated = listOf(fresh) + current.threads
        repository.saveThreads(updated)
        _uiState.update {
            it.copy(
                threads = updated,
                activeThreadId = fresh.id,
                isRecentChatsSheetOpen = false,
                isSettingsSheetOpen = false,
                isAttachmentTrayOpen = false,
                pendingAttachment = null,
                errorBanner = null,
                chatScore = computeChatScore(updated),
            )
        }
    }

    fun selectThread(threadId: String) {
        voiceOutput.stop()
        _uiState.update {
            it.copy(
                activeThreadId = threadId,
                isRecentChatsSheetOpen = false,
                isSettingsSheetOpen = false,
                isAttachmentTrayOpen = false,
                pendingAttachment = null,
                errorBanner = null,
            )
        }
    }

    fun deleteThread(threadId: String) {
        if (_uiState.value.activeThreadId == threadId) {
            voiceOutput.stop()
        }
        val remaining = _uiState.value.threads.filterNot { it.id == threadId }
        val finalThreads = if (remaining.isEmpty()) listOf(createEmptyThread()) else remaining
        val nextActiveId = if (_uiState.value.activeThreadId == threadId) {
            finalThreads.first().id
        } else {
            _uiState.value.activeThreadId
        }
        repository.saveThreads(finalThreads)
        _uiState.update {
            it.copy(
                threads = finalThreads,
                activeThreadId = nextActiveId,
                chatScore = computeChatScore(finalThreads),
            )
        }
    }

    fun clearCurrentChat() {
        voiceOutput.stop()
        val active = _uiState.value.activeThread ?: return
        val reset = createEmptyThread(existingId = active.id)
        val updated = replaceOrPrependThread(_uiState.value.threads, reset)
        repository.saveThreads(updated)
        _uiState.update {
            it.copy(
                threads = updated,
                activeThreadId = reset.id,
                errorBanner = null,
                chatScore = computeChatScore(updated),
            )
        }
    }

    fun deleteAllHistory() {
        voiceOutput.stop()
        val fresh = listOf(createEmptyThread())
        repository.saveThreads(fresh)
        _uiState.update {
            it.copy(
                threads = fresh,
                activeThreadId = fresh.first().id,
                errorBanner = null,
                chatScore = computeChatScore(fresh),
            )
        }
    }

    fun rateMessage(messageId: String, rating: MessageRating) {
        val activeId = _uiState.value.activeThreadId
        updateThreadMessages(activeId) { messages ->
            messages.map { msg ->
                if (msg.id == messageId) {
                    val toggled = if (msg.rating == rating) MessageRating.NONE else rating
                    msg.copy(rating = toggled)
                } else {
                    msg
                }
            }
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        repository.saveThemeMode(mode)
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setAutoSpeakReplies(enabled: Boolean) {
        repository.saveAutoSpeakReplies(enabled)
        if (!enabled) voiceOutput.stop()
        _uiState.update { it.copy(autoSpeakReplies = enabled) }
    }

    fun setAutoSendVoice(enabled: Boolean) {
        repository.saveAutoSendVoice(enabled)
        _uiState.update { it.copy(autoSendVoice = enabled) }
    }

    fun setConfirmSensitiveActions(enabled: Boolean) {
        repository.saveConfirmSensitiveActions(enabled)
        _uiState.update { it.copy(confirmSensitiveActions = enabled) }
    }

    fun setMaxAgentSteps(steps: Int) {
        val safe = steps.coerceIn(5, 15)
        repository.saveMaxAgentSteps(safe)
        _uiState.update { it.copy(maxAgentSteps = safe) }
    }

    fun setModelOption(option: GeminiModelOption) {
        repository.saveModelOption(option)
        _uiState.update { it.copy(modelOption = option) }
    }

    fun setIncludeScreenContext(include: Boolean) {
        _uiState.update { it.copy(includeScreenContext = include) }
    }

    fun setVoiceLanguage(language: VoiceLanguage) {
        repository.saveVoiceLanguage(language)
        _uiState.update { it.copy(voiceLanguage = language) }
    }

    fun toggleSpeakMessage(message: ChatMessage) {
        if (_uiState.value.speakingMessageId == message.id) {
            voiceOutput.stop()
        } else {
            voiceOutput.speak(
                messageId = message.id,
                rawText = formatMessageForSpeech(message),
                voiceLanguage = _uiState.value.voiceLanguage,
            )
        }
    }

    fun stopSpeaking() {
        voiceOutput.stop()
    }

    fun toggleAttachmentTray() {
        _uiState.update { it.copy(isAttachmentTrayOpen = !it.isAttachmentTrayOpen) }
    }

    fun closeAttachmentTray() {
        _uiState.update { it.copy(isAttachmentTrayOpen = false) }
    }

    fun attachPending(attachment: ChatAttachment) {
        _uiState.update {
            it.copy(
                pendingAttachment = attachment,
                isAttachmentTrayOpen = false,
                isNoteDialogOpen = false,
            )
        }
    }

    fun clearPendingAttachment() {
        _uiState.update { it.copy(pendingAttachment = null) }
    }

    fun setListening(listening: Boolean) {
        if (listening) voiceOutput.stop()
        _uiState.update { it.copy(isListening = listening) }
    }

    private fun formatMessageForSpeech(message: ChatMessage): String = buildString {
        if (message.text.isNotBlank()) append(message.text.trim())
        if (message.bullets.isNotEmpty()) {
            if (isNotEmpty()) append(". ")
            append(message.bullets.joinToString(". ") { it.trim().trimEnd('.') })
        }
    }

    override fun onCleared() {
        voiceInput.release()
        voiceOutput.release()
        super.onCleared()
    }

    fun setSettingsSheetOpen(open: Boolean) {
        if (open) refreshPermissions()
        _uiState.update { it.copy(isSettingsSheetOpen = open) }
    }

    fun setRecentChatsSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isRecentChatsSheetOpen = open) }
    }

    fun setApiKeysDialogOpen(open: Boolean) {
        _uiState.update { it.copy(isApiKeysDialogOpen = open) }
    }

    fun setNoteDialogOpen(open: Boolean) {
        _uiState.update {
            it.copy(
                isNoteDialogOpen = open,
                isAttachmentTrayOpen = if (open) false else it.isAttachmentTrayOpen,
            )
        }
    }

    fun loadApiKeys(): List<String> = repository.loadApiKeys()

    fun saveApiKeys(keys: List<String>) {
        repository.saveApiKeys(keys)
        val count = repository.configuredKeyCount()
        _uiState.update {
            it.copy(
                configuredKeyCount = count,
                isApiKeysDialogOpen = false,
                errorBanner = null,
            )
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun showInfoMessage(message: String) {
        _uiState.update { it.copy(errorBanner = message) }
    }

    private fun updateThreadMessages(
        threadId: String,
        transform: (List<ChatMessage>) -> List<ChatMessage>,
    ) {
        _uiState.update { state ->
            val target = state.threads.firstOrNull { it.id == threadId } ?: return@update state
            val nextMessages = transform(target.messages)
            val updatedThread = target.copy(
                updatedAt = nextMessages.lastOrNull()?.time ?: target.updatedAt,
                messages = nextMessages,
            )
            val updatedThreads = replaceOrPrependThread(state.threads, updatedThread)
            repository.saveThreads(updatedThreads)
            state.copy(
                threads = updatedThreads,
                chatScore = computeChatScore(updatedThreads),
            )
        }
    }

    private fun replaceOrPrependThread(
        threads: List<ChatThread>,
        updated: ChatThread,
    ): List<ChatThread> {
        val rest = threads.filterNot { it.id == updated.id }
        return listOf(updated) + rest
    }

    private fun createEmptyThread(existingId: String? = null): ChatThread {
        val now = currentTimeLabel()
        return ChatThread(
            id = existingId ?: UUID.randomUUID().toString(),
            title = newChatTitle,
            updatedAt = now,
            dateLabel = "Today · $now",
            messages = listOf(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sender = MessageSender.ASSISTANT,
                    text = defaultGreeting,
                    time = now,
                    status = MessageStatus.READ,
                )
            ),
        )
    }

    private fun buildThreadTitle(firstText: String): String {
        val singleLine = firstText.replace("\n", " ").trim()
        return if (singleLine.length <= 32) singleLine else "${singleLine.take(31).trimEnd()}…"
    }

    private fun currentTimeLabel(): String = timeFormat.format(Date())

    private fun computeChatScore(threads: List<ChatThread>): ChatScoreSummary {
        val allMessages = threads.flatMap { it.messages }
        val userMessages = allMessages.count { it.sender == MessageSender.USER }
        val assistantMsgs = allMessages.filter {
            it.sender == MessageSender.ASSISTANT && it.text != defaultGreeting
        }
        val assistantReplies = assistantMsgs.size
        val totalWords = assistantMsgs.sumOf { msg ->
            val introWords = msg.text.split(Regex("\\s+")).count { it.isNotBlank() }
            val bulletWords = msg.bullets.sumOf { b -> b.split(Regex("\\s+")).count { it.isNotBlank() } }
            introWords + bulletWords
        }
        val avgWords = if (assistantReplies > 0) totalWords / assistantReplies else 0
        val helpful = assistantMsgs.count { it.rating == MessageRating.HELPFUL }
        val notHelpful = assistantMsgs.count { it.rating == MessageRating.NOT_HELPFUL }
        val activeThreads = threads.count { t -> t.messages.any { it.sender == MessageSender.USER } }

        val rawScore = if (userMessages == 0) {
            0
        } else {
            val engagementPoints = (userMessages * 8).coerceAtMost(45)
            val continuityPoints = (activeThreads * 10).coerceAtMost(20)
            val depthPoints = when {
                avgWords >= 40 -> 20
                avgWords >= 18 -> 14
                avgWords >= 6 -> 8
                else -> 4
            }
            val ratingPoints = (helpful * 8) - (notHelpful * 6)
            (engagementPoints + continuityPoints + depthPoints + ratingPoints).coerceIn(10, 100)
        }

        val label = when {
            rawScore == 0 -> "Starter"
            rawScore >= 85 -> "Excellent"
            rawScore >= 65 -> "Strong"
            rawScore >= 40 -> "Active"
            else -> "Warming up"
        }

        return ChatScoreSummary(
            score = rawScore,
            label = label,
            totalMessages = userMessages + assistantReplies,
            totalThreads = threads.size,
            userMessages = userMessages,
            assistantReplies = assistantReplies,
            avgReplyWords = avgWords,
            helpfulRatings = helpful,
            notHelpfulRatings = notHelpful,
        )
    }
}
