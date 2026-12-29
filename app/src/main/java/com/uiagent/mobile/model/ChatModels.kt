package com.uiagent.mobile.model

import androidx.compose.runtime.Immutable
import com.uiagent.mobile.agent.ActionLogEntry
import com.uiagent.mobile.agent.AgentRunStatus
import com.uiagent.mobile.agent.DevicePermissionsStatus
import com.uiagent.mobile.agent.GeminiModelOption
import com.uiagent.mobile.ui.theme.AppThemeMode

enum class MessageSender {
    USER,
    ASSISTANT,
    SYSTEM,
}

enum class MessageStatus {
    SENT,
    READ,
}

enum class AttachmentType {
    PHOTO,
    DOCUMENT,
    NOTE,
}

enum class MessageRating {
    NONE,
    HELPFUL,
    NOT_HELPFUL,
}

enum class VoiceLanguage(val storageKey: String, val bcp47: String?) {
    AUTO("auto", null),
    ENGLISH_IN("en_in", "en-IN"),
    HINDI_IN("hi_in", "hi-IN");

    companion object {
        fun fromKey(key: String?): VoiceLanguage =
            entries.firstOrNull { it.storageKey == key } ?: AUTO
    }
}

@Immutable
data class ChatAttachment(
    val type: AttachmentType,
    val label: String,
    val detail: String = "",
)

@Immutable
data class ChatMessage(
    val id: String,
    val sender: MessageSender,
    val text: String,
    val bullets: List<String> = emptyList(),
    val actionLogs: List<ActionLogEntry> = emptyList(),
    val time: String,
    val status: MessageStatus = MessageStatus.SENT,
    val attachment: ChatAttachment? = null,
    val rating: MessageRating = MessageRating.NONE,
)

@Immutable
data class ChatThread(
    val id: String,
    val title: String,
    val updatedAt: String,
    val dateLabel: String,
    val messages: List<ChatMessage>,
)

@Immutable
data class ChatScoreSummary(
    val score: Int,
    val label: String,
    val totalMessages: Int,
    val totalThreads: Int,
    val userMessages: Int,
    val assistantReplies: Int,
    val avgReplyWords: Int,
    val helpfulRatings: Int,
    val notHelpfulRatings: Int,
)

@Immutable
data class ChatUiState(
    val threads: List<ChatThread> = emptyList(),
    val activeThreadId: String = "",
    val themeMode: AppThemeMode = AppThemeMode.RAINBOW,
    val isSending: Boolean = false,
    val isAttachmentTrayOpen: Boolean = false,
    val isListening: Boolean = false,
    val partialVoiceText: String = "",
    val voiceRmsLevel: Float = 0f,
    val speakingMessageId: String? = null,
    val autoSpeakReplies: Boolean = false,
    val autoSendVoice: Boolean = true,
    val voiceLanguage: VoiceLanguage = VoiceLanguage.AUTO,
    val modelOption: GeminiModelOption = GeminiModelOption.FLASH_35_LITE,
    val confirmSensitiveActions: Boolean = true,
    val maxAgentSteps: Int = 10,
    val includeScreenContext: Boolean = true,
    val activeForegroundApp: String = "",
    val agentStatus: AgentRunStatus = AgentRunStatus(),
    val permissions: DevicePermissionsStatus = DevicePermissionsStatus(),
    val pendingAttachment: ChatAttachment? = null,
    val isSettingsSheetOpen: Boolean = false,
    val isRecentChatsSheetOpen: Boolean = false,
    val isApiKeysDialogOpen: Boolean = false,
    val isNoteDialogOpen: Boolean = false,
    val configuredKeyCount: Int = 0,
    val errorBanner: String? = null,
    val chatScore: ChatScoreSummary = ChatScoreSummary(
        score = 0,
        label = "Starter",
        totalMessages = 0,
        totalThreads = 0,
        userMessages = 0,
        assistantReplies = 0,
        avgReplyWords = 0,
        helpfulRatings = 0,
        notHelpfulRatings = 0,
    ),
) {
    val activeThread: ChatThread?
        get() = threads.firstOrNull { it.id == activeThreadId } ?: threads.firstOrNull()
}
