package com.uiagent.mobile.model

import androidx.compose.runtime.Immutable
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
