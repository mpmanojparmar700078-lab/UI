package com.uiagent.mobile.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uiagent.mobile.ChatViewModel
import com.uiagent.mobile.R
import com.uiagent.mobile.agent.ActionLogEntry
import com.uiagent.mobile.model.AttachmentType
import com.uiagent.mobile.model.ChatAttachment
import com.uiagent.mobile.model.ChatMessage
import com.uiagent.mobile.model.MessageRating
import com.uiagent.mobile.model.MessageSender
import com.uiagent.mobile.model.MessageStatus
import com.uiagent.mobile.ui.components.AmbientDarkMeshBackground
import com.uiagent.mobile.ui.theme.ChatTheme
import java.util.Locale

private val OutgoingBubbleShape = RoundedCornerShape(
    topStart = 20.dp,
    topEnd = 20.dp,
    bottomStart = 20.dp,
    bottomEnd = 6.dp,
)

@Composable
fun ChatScreen(viewModel: ChatViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = ChatTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    var draftText by rememberSaveable { mutableStateOf("") }
    var lastInputWasVoice by rememberSaveable { mutableStateOf(false) }

    val activeThread = state.activeThread
    val messages = activeThread?.messages.orEmpty()
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val isImeOpen = imeBottomPx > 0

    // Zero-permission Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val name = queryDisplayName(context, uri) ?: "Selected photo"
            viewModel.attachPending(ChatAttachment(type = AttachmentType.PHOTO, label = name))
        }
    }

    // Zero-permission SAF Document Picker
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val name = queryDisplayName(context, uri) ?: "Selected document"
            viewModel.attachPending(ChatAttachment(type = AttachmentType.DOCUMENT, label = name))
        }
    }

    // Voice input: live SpeechRecognizer with graceful RecognizerIntent fallback
    val voiceUnavailableMessage = stringResource(R.string.voice_unavailable)
    val fallbackSpeechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.setListening(false)
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                if (state.autoSendVoice) {
                    viewModel.sendMessage(spoken, speakReply = true)
                    draftText = ""
                    lastInputWasVoice = false
                } else {
                    draftText = if (draftText.isBlank()) spoken else "$draftText $spoken"
                    lastInputWasVoice = true
                }
            }
        }
    }

    val launchFallbackVoice = {
        val langTag = state.voiceLanguage.bcp47 ?: Locale.getDefault().toLanguageTag()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your command")
        }
        try {
            viewModel.setListening(true)
            fallbackSpeechLauncher.launch(intent)
        } catch (_: Exception) {
            viewModel.setListening(false)
            viewModel.showInfoMessage(voiceUnavailableMessage)
        }
    }

    val startLiveVoice = {
        viewModel.startLiveVoice(
            onFinalResult = { spoken ->
                if (state.autoSendVoice) {
                    viewModel.sendMessage(spoken, speakReply = true)
                    draftText = ""
                    lastInputWasVoice = false
                } else {
                    draftText = if (draftText.isBlank()) spoken else "$draftText $spoken"
                    lastInputWasVoice = true
                }
            },
            onFallbackNeeded = launchFallbackVoice,
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        if (granted) startLiveVoice() else launchFallbackVoice()
    }

    LaunchedEffect(messages.size, state.isSending, isImeOpen) {
        val lastIndex = messages.size + if (state.isSending) 1 else 0
        if (lastIndex > 0) {
            listState.animateScrollToItem(lastIndex)
        }
    }

    val sendCurrentDraft = {
        val speakReply = lastInputWasVoice
        if (viewModel.sendMessage(draftText, speakReply = speakReply)) {
            draftText = ""
            lastInputWasVoice = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        if (colors.useAmbientMesh) {
            AmbientDarkMeshBackground(modifier = Modifier.fillMaxSize())
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
        // 1. Sticky Top App Bar (56.dp, bottom 1.dp hairline divider)
        ChatTopAppBar(
            title = activeThread?.title ?: stringResource(R.string.new_chat_title),
            autoSpeakReplies = state.autoSpeakReplies,
            isSpeaking = state.speakingMessageId != null,
            onOpenSettings = { viewModel.setSettingsSheetOpen(true) },
            onToggleAutoSpeak = {
                if (state.speakingMessageId != null) {
                    viewModel.stopSpeaking()
                } else {
                    viewModel.setAutoSpeakReplies(!state.autoSpeakReplies)
                }
            },
            onNewChat = {
                draftText = ""
                lastInputWasVoice = false
                viewModel.startNewChat()
            },
        )

        // Compact live Assistant status strip (Screen Control & Floating Orb)
        AssistantStatusStrip(
            screenControlEnabled = state.permissions.accessibilityEnabled,
            floatingOrbRunning = state.permissions.floatingBubbleRunning,
            onTap = { viewModel.setSettingsSheetOpen(true) },
        )

        // Optional inline error notice (quiet unboxed row)
        AnimatedVisibility(visible = state.errorBanner != null) {
            state.errorBanner?.let { error ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.subtleSurface)
                            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.danger,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { viewModel.dismissError() }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss message",
                                tint = colors.mutedInk,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = colors.divider)
                }
            }
        }

        // 2. Scrollable Message List
        LazyColumn(
            state = listState,
            reverseLayout = false,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            item(key = "date_header") {
                Text(
                    text = activeThread?.dateLabel ?: "Today",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp),
                )
            }

            items(items = messages, key = { it.id }) { message ->
                when (message.sender) {
                    MessageSender.USER -> OutgoingMessageItem(message = message)
                    MessageSender.ASSISTANT -> IncomingMessageItem(
                        message = message,
                        isSpeaking = state.speakingMessageId == message.id,
                        showRatingControls = message.text != stringResource(R.string.initial_greeting),
                        onToggleSpeak = { viewModel.toggleSpeakMessage(message) },
                        onRate = { rating -> viewModel.rateMessage(message.id, rating) },
                    )
                    MessageSender.SYSTEM -> SystemNoticeItem(message = message)
                }
            }

            if (state.isSending) {
                item(key = "sending_indicator") {
                    LiveAgentProgressCard(
                        stepText = state.agentStatus.currentStepText.ifBlank { "Thinking..." },
                        logs = state.agentStatus.logs,
                        onStop = { viewModel.stopAgentTask() },
                    )
                }
            }
        }

        // Bottom anchored tray + composer with real IME & navigation bar padding
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (colors.useAmbientMesh) colors.glassSurface.copy(alpha = 0.36f) else colors.background)
                .imePadding()
                .navigationBarsPadding()
                .animateContentSize(animationSpec = tween(durationMillis = 150))
        ) {
            // 3. Quick Attachment Tray
            AnimatedVisibility(
                visible = state.isAttachmentTrayOpen,
                enter = expandVertically(tween(150)) + fadeIn(tween(150)),
                exit = shrinkVertically(tween(140)) + fadeOut(tween(120)),
            ) {
                QuickAttachmentTray(
                    onPhotoClick = {
                        viewModel.closeAttachmentTray()
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onDocumentClick = {
                        viewModel.closeAttachmentTray()
                        documentPickerLauncher.launch(arrayOf("*/*"))
                    },
                    onNoteClick = { viewModel.setNoteDialogOpen(true) },
                )
            }

            // Pending attachment strip above composer
            state.pendingAttachment?.let { pending ->
                HorizontalDivider(thickness = 1.dp, color = colors.divider)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.subtleSurface)
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = attachmentIcon(pending.type),
                        contentDescription = null,
                        tint = colors.mutedInk,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = pending.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.clearPendingAttachment() }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_remove_attachment),
                            tint = colors.mutedInk,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // 4. Bottom Message Composer
            MessageComposer(
                value = draftText,
                onValueChange = {
                    draftText = it
                    if (it.isEmpty()) lastInputWasVoice = false
                },
                hasAttachment = state.pendingAttachment != null,
                isSending = state.isSending,
                isTrayOpen = state.isAttachmentTrayOpen,
                isListening = state.isListening,
                partialVoiceText = state.partialVoiceText,
                onToggleTray = { viewModel.toggleAttachmentTray() },
                onSend = sendCurrentDraft,
                onVoiceClick = {
                    if (state.isListening) {
                        viewModel.stopLiveVoice()
                    } else {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            startLiveVoice()
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                },
            )
        }
        }
    }

    if (state.isSettingsSheetOpen) {
        SettingsBottomSheet(
            themeMode = state.themeMode,
            autoSpeakReplies = state.autoSpeakReplies,
            autoSendVoice = state.autoSendVoice,
            voiceLanguage = state.voiceLanguage,
            modelOption = state.modelOption,
            confirmSensitiveActions = state.confirmSensitiveActions,
            maxAgentSteps = state.maxAgentSteps,
            permissions = state.permissions,
            chatScore = state.chatScore,
            configuredKeyCount = state.configuredKeyCount,
            threads = state.threads,
            activeThreadId = state.activeThreadId,
            onDismiss = { viewModel.setSettingsSheetOpen(false) },
            onSelectTheme = { viewModel.setThemeMode(it) },
            onToggleAutoSpeak = { viewModel.setAutoSpeakReplies(it) },
            onToggleAutoSendVoice = { viewModel.setAutoSendVoice(it) },
            onSelectVoiceLanguage = { viewModel.setVoiceLanguage(it) },
            onSelectModel = { viewModel.setModelOption(it) },
            onToggleConfirmSensitive = { viewModel.setConfirmSensitiveActions(it) },
            onSelectMaxSteps = { viewModel.setMaxAgentSteps(it) },
            onToggleFloatingBubble = { enable -> viewModel.toggleFloatingBubble(enable) },
            onRefreshPermissions = { viewModel.refreshPermissions() },
            onOpenRecentChats = {
                viewModel.setSettingsSheetOpen(false)
                viewModel.setRecentChatsSheetOpen(true)
            },
            onSelectThread = { viewModel.selectThread(it) },
            onNewChat = {
                draftText = ""
                lastInputWasVoice = false
                viewModel.startNewChat()
            },
            onOpenApiKeys = {
                viewModel.setSettingsSheetOpen(false)
                viewModel.setApiKeysDialogOpen(true)
            },
            onClearCurrentChat = {
                viewModel.clearCurrentChat()
                viewModel.setSettingsSheetOpen(false)
            },
            onDeleteAllHistory = {
                viewModel.deleteAllHistory()
                viewModel.setSettingsSheetOpen(false)
            },
        )
    }

    if (state.isRecentChatsSheetOpen) {
        RecentChatsBottomSheet(
            threads = state.threads,
            activeThreadId = state.activeThreadId,
            onDismiss = { viewModel.setRecentChatsSheetOpen(false) },
            onNewChat = {
                draftText = ""
                viewModel.startNewChat()
            },
            onSelectThread = { viewModel.selectThread(it) },
            onDeleteThread = { viewModel.deleteThread(it) },
        )
    }

    if (state.isApiKeysDialogOpen) {
        val currentKeys = remember(state.isApiKeysDialogOpen) { viewModel.loadApiKeys() }
        ApiKeysDialog(
            initialKeys = currentKeys,
            onDismiss = { viewModel.setApiKeysDialogOpen(false) },
            onSave = { viewModel.saveApiKeys(it) },
        )
    }

    if (state.isNoteDialogOpen) {
        NoteAttachmentDialog(
            onDismiss = { viewModel.setNoteDialogOpen(false) },
            onAttach = { note ->
                val title = if (note.length <= 28) note else "${note.take(27).trimEnd()}…"
                viewModel.attachPending(
                    ChatAttachment(
                        type = AttachmentType.NOTE,
                        label = title,
                        detail = note,
                    )
                )
            },
        )
    }
}

@Composable
private fun ChatTopAppBar(
    title: String,
    autoSpeakReplies: Boolean,
    isSpeaking: Boolean,
    onOpenSettings: () -> Unit,
    onToggleAutoSpeak: () -> Unit,
    onNewChat: () -> Unit,
) {
    val colors = ChatTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(if (colors.useAmbientMesh) colors.glassSurface.copy(alpha = 0.42f) else colors.background)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Highlighted Settings button (40.dp visual inside 48.dp touch target)
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("top_bar_settings_button"),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.settingsHighlightSurface)
                        .border(
                            width = 1.5.dp,
                            brush = colors.borderOrRainbowBrush,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.cd_settings),
                        tint = if (colors.useRainbow) colors.accent else colors.primaryInk,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.primaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
                    .semantics { heading() },
            )

            IconButton(
                onClick = onToggleAutoSpeak,
                modifier = Modifier.testTag("top_bar_voice_output_toggle"),
            ) {
                Icon(
                    imageVector = when {
                        isSpeaking -> Icons.Rounded.StopCircle
                        autoSpeakReplies -> Icons.AutoMirrored.Outlined.VolumeUp
                        else -> Icons.AutoMirrored.Outlined.VolumeOff
                    },
                    contentDescription = stringResource(
                        if (isSpeaking) R.string.cd_stop_speaking else R.string.cd_toggle_auto_speak
                    ),
                    tint = when {
                        isSpeaking -> colors.accent
                        autoSpeakReplies -> colors.accent
                        else -> colors.mutedInk
                    },
                    modifier = Modifier.size(21.dp),
                )
            }

            IconButton(
                onClick = onNewChat,
                modifier = Modifier.testTag("top_bar_new_chat_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.cd_new_chat),
                    tint = colors.primaryInk,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        if (colors.useRainbow) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(colors.rainbowHorizontalBrush)
            )
        } else {
            HorizontalDivider(thickness = 1.dp, color = colors.divider)
        }
    }
}

@Composable
private fun OutgoingMessageItem(message: ChatMessage) {
    val colors = ChatTheme.colors
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterEnd,
    ) {
        val bubbleMaxWidth = maxWidth * 0.82f
        Column(
            modifier = Modifier.widthIn(max = bubbleMaxWidth),
            horizontalAlignment = Alignment.End,
        ) {
            Column(
                modifier = Modifier
                    .clip(OutgoingBubbleShape)
                    .background(colors.accentOrRainbowBrush)
                    .padding(horizontal = 15.dp, vertical = 10.dp),
            ) {
                message.attachment?.let { att ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 6.dp),
                    ) {
                        Icon(
                            imageVector = attachmentIcon(att.type),
                            contentDescription = null,
                            tint = colors.onAccent.copy(alpha = 0.85f),
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = att.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onAccent.copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onAccent,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = message.time,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedInk,
                )
                Spacer(modifier = Modifier.width(4.dp))
                val isRead = message.status == MessageStatus.READ
                Icon(
                    imageVector = if (isRead) Icons.Rounded.DoneAll else Icons.Rounded.Check,
                    contentDescription = stringResource(
                        if (isRead) R.string.cd_message_read else R.string.cd_message_sent
                    ),
                    tint = if (isRead) colors.accent else colors.mutedInk,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun IncomingMessageItem(
    message: ChatMessage,
    isSpeaking: Boolean,
    showRatingControls: Boolean,
    onToggleSpeak: () -> Unit,
    onRate: (MessageRating) -> Unit,
) {
    val colors = ChatTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .then(
                if (colors.useAmbientMesh) {
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.glassSurface)
                        .border(1.dp, colors.divider, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                } else {
                    Modifier
                }
            ),
        horizontalAlignment = Alignment.Start,
    ) {
        if (message.actionLogs.isNotEmpty()) {
            ActionLogList(logs = message.actionLogs)
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (message.text.isNotBlank()) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.primaryInk,
            )
        }

        if (message.bullets.isNotEmpty()) {
            if (message.text.isNotBlank()) Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.divider)
            message.bullets.forEach { bullet ->
                Text(
                    text = bullet,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.primaryInk,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                )
                HorizontalDivider(thickness = 1.dp, color = colors.divider)
            }
        }

        Row(
            modifier = Modifier.padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message.time,
                style = MaterialTheme.typography.labelSmall,
                color = colors.mutedInk,
            )

            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = onToggleSpeak,
                modifier = Modifier.testTag("speak_reply_${message.id}"),
            ) {
                Icon(
                    imageVector = if (isSpeaking) Icons.Rounded.StopCircle else Icons.AutoMirrored.Outlined.VolumeUp,
                    contentDescription = stringResource(
                        if (isSpeaking) R.string.cd_stop_speaking else R.string.cd_speak_reply
                    ),
                    tint = if (isSpeaking) colors.accent else colors.mutedInk,
                    modifier = Modifier.size(18.dp),
                )
            }

            if (showRatingControls) {
                IconButton(
                    onClick = { onRate(MessageRating.HELPFUL) },
                    modifier = Modifier.testTag("rate_helpful_${message.id}"),
                ) {
                    val active = message.rating == MessageRating.HELPFUL
                    Icon(
                        imageVector = if (active) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                        contentDescription = stringResource(R.string.cd_helpful),
                        tint = if (active) colors.accent else colors.mutedInk,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(
                    onClick = { onRate(MessageRating.NOT_HELPFUL) },
                    modifier = Modifier.testTag("rate_not_helpful_${message.id}"),
                ) {
                    val active = message.rating == MessageRating.NOT_HELPFUL
                    Icon(
                        imageVector = if (active) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown,
                        contentDescription = stringResource(R.string.cd_not_helpful),
                        tint = if (active) colors.danger else colors.mutedInk,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemNoticeItem(message: ChatMessage) {
    val colors = ChatTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        HorizontalDivider(thickness = 1.dp, color = colors.divider)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message.text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.danger,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = message.time,
            style = MaterialTheme.typography.labelSmall,
            color = colors.mutedInk,
        )
    }
}

@Composable
private fun QuickAttachmentTray(
    onPhotoClick: () -> Unit,
    onDocumentClick: () -> Unit,
    onNoteClick: () -> Unit,
) {
    val colors = ChatTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.subtleSurface)
    ) {
        HorizontalDivider(thickness = 1.dp, color = colors.divider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AttachmentTrayButton(
                label = stringResource(R.string.attachment_photo),
                icon = Icons.Outlined.Image,
                modifier = Modifier
                    .weight(1f)
                    .testTag("attach_photo_button"),
                onClick = onPhotoClick,
            )
            AttachmentTrayButton(
                label = stringResource(R.string.attachment_document),
                icon = Icons.Outlined.Description,
                modifier = Modifier
                    .weight(1f)
                    .testTag("attach_document_button"),
                onClick = onDocumentClick,
            )
            AttachmentTrayButton(
                label = stringResource(R.string.attachment_note),
                icon = Icons.AutoMirrored.Outlined.StickyNote2,
                modifier = Modifier
                    .weight(1f)
                    .testTag("attach_note_button"),
                onClick = onNoteClick,
            )
        }
    }
}

@Composable
private fun AttachmentTrayButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = ChatTheme.colors
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (colors.useAmbientMesh) colors.glassSurface else colors.background)
            .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.primaryInk,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
            color = colors.primaryInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MessageComposer(
    value: String,
    onValueChange: (String) -> Unit,
    hasAttachment: Boolean,
    isSending: Boolean,
    isTrayOpen: Boolean,
    isListening: Boolean,
    partialVoiceText: String,
    onToggleTray: () -> Unit,
    onSend: () -> Unit,
    onVoiceClick: () -> Unit,
) {
    val colors = ChatTheme.colors
    val hasInput = value.isNotBlank() || hasAttachment
    val plusRotation by animateFloatAsState(
        targetValue = if (isTrayOpen) 45f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "plus_rotation",
    )

    val sendInteraction = remember { MutableInteractionSource() }
    val sendPressed by sendInteraction.collectIsPressedAsState()
    val sendScale by animateFloatAsState(
        targetValue = if (sendPressed) 0.92f else 1f,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioNoBouncy,
        ),
        label = "send_scale",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (colors.useAmbientMesh) androidx.compose.ui.graphics.Color.Transparent else colors.background)
    ) {
        if (colors.useRainbow) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.5.dp)
                    .background(colors.rainbowHorizontalBrush)
            )
        } else {
            HorizontalDivider(thickness = 1.dp, color = colors.divider)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.subtleSurface)
                    .then(
                        if (colors.useRainbow) {
                            Modifier.border(
                                width = 1.5.dp,
                                brush = colors.rainbowHorizontalBrush,
                                shape = RoundedCornerShape(26.dp),
                            )
                        } else {
                            Modifier.border(
                                width = 1.dp,
                                color = colors.divider,
                                shape = RoundedCornerShape(26.dp),
                            )
                        }
                    )
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                // Left circular '+' toggle (40.dp visual, 48.dp touch target)
                IconButton(
                    onClick = onToggleTray,
                    modifier = Modifier.testTag("composer_attach_toggle"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (colors.useAmbientMesh) colors.glassSurface else colors.background)
                            .border(1.dp, colors.divider, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.cd_toggle_attachments),
                            tint = colors.primaryInk,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate(plusRotation),
                        )
                    }
                }

                // Middle BasicTextField
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = if (isListening) {
                                partialVoiceText.ifBlank { "Sun raha hoon… boliye" }
                            } else {
                                stringResource(R.string.composer_placeholder)
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isListening) colors.listening else colors.mutedInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.primaryInk),
                        cursorBrush = SolidColor(colors.accent),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Send,
                        ),
                        keyboardActions = KeyboardActions(
                            onSend = { if (hasInput && !isSending) onSend() }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("composer_text_input"),
                    )
                }

                // Right contextual action: Mic (empty) or Accent Send Arrow (has text)
                if (hasInput) {
                    IconButton(
                        onClick = onSend,
                        enabled = !isSending,
                        interactionSource = sendInteraction,
                        modifier = Modifier
                            .scale(sendScale)
                            .testTag("composer_send_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .then(
                                    if (isSending) {
                                        Modifier.background(colors.mutedInk)
                                    } else {
                                        Modifier.background(colors.accentOrRainbowBrush)
                                    }
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = stringResource(R.string.cd_send_message),
                                tint = colors.onAccent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                } else {
                    IconButton(
                        onClick = onVoiceClick,
                        modifier = Modifier.testTag("composer_mic_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isListening -> colors.listening
                                        colors.useAmbientMesh -> colors.glassSurface
                                        else -> colors.background
                                    }
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isListening) colors.listening else colors.divider,
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Mic,
                                contentDescription = stringResource(R.string.cd_voice_input),
                                tint = if (isListening) colors.onAccent else colors.primaryInk,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun attachmentIcon(type: AttachmentType): ImageVector = when (type) {
    AttachmentType.PHOTO -> Icons.Outlined.Image
    AttachmentType.DOCUMENT -> Icons.Outlined.Description
    AttachmentType.NOTE -> Icons.AutoMirrored.Outlined.StickyNote2
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String? =
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    } catch (_: Exception) {
        null
    }

@Composable
private fun AssistantStatusStrip(
    screenControlEnabled: Boolean,
    floatingOrbRunning: Boolean,
    onTap: () -> Unit,
) {
    val colors = ChatTheme.colors
    val allReady = screenControlEnabled && floatingOrbRunning
    val statusText = when {
        allReady -> "Screen Control ON · Floating Orb Active"
        screenControlEnabled -> "Screen Control ON · Tap to enable Floating Orb"
        floatingOrbRunning -> "Floating Orb Active · Tap to enable Screen Control"
        else -> "Setup Screen Control & Floating Orb in Settings"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (colors.useAmbientMesh) colors.glassSurface.copy(alpha = 0.55f) else colors.subtleSurface)
            .clickable(onClick = onTap)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(
                    when {
                        allReady -> Color(0xFF10B981)
                        screenControlEnabled || floatingOrbRunning -> Color(0xFFF59E0B)
                        else -> colors.mutedInk
                    }
                )
        )
        Icon(
            imageVector = Icons.Outlined.AutoAwesome,
            contentDescription = null,
            tint = if (screenControlEnabled || floatingOrbRunning) colors.accent else colors.mutedInk,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall,
            color = if (screenControlEnabled || floatingOrbRunning) colors.primaryInk else colors.mutedInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (allReady) "Manage" else "Enable",
            style = MaterialTheme.typography.labelSmall,
            color = colors.accent,
        )
    }
    HorizontalDivider(thickness = 1.dp, color = colors.divider)
}

@Composable
private fun ActionLogList(logs: List<ActionLogEntry>) {
    val colors = ChatTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        logs.forEach { entry ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.subtleSurface)
                    .border(1.dp, colors.divider, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Icon(
                    imageVector = if (entry.success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = if (entry.success) Color(0xFF10B981) else colors.danger,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = entry.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LiveAgentProgressCard(
    stepText: String,
    logs: List<ActionLogEntry>,
    onStop: () -> Unit,
) {
    val colors = ChatTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth(0.94f)
            .clip(RoundedCornerShape(16.dp))
            .background(if (colors.useAmbientMesh) colors.glassSurface else colors.subtleSurface)
            .border(
                width = 1.dp,
                brush = colors.borderOrRainbowBrush,
                shape = RoundedCornerShape(16.dp),
            )
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stepText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.primaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.danger)
                    .clickable(onClick = onStop)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = stringResource(R.string.stop_agent),
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = stringResource(R.string.stop_agent),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }
        if (logs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            ActionLogList(logs = logs.takeLast(4))
        }
    }
}

