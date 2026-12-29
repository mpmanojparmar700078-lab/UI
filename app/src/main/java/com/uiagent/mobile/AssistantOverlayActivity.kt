package com.uiagent.mobile

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopCircle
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uiagent.mobile.model.MessageSender
import com.uiagent.mobile.ui.ApiKeysDialog
import com.uiagent.mobile.ui.components.AmbientDarkMeshBackground
import com.uiagent.mobile.ui.theme.ChatTheme
import com.uiagent.mobile.ui.theme.UiAgentTheme
import java.util.Locale

class AssistantOverlayActivity : ComponentActivity() {

    private val chatViewModel: ChatViewModel by viewModels()
    private val initialPromptState = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        initialPromptState.value = extractIncomingText(intent)
        setContent {
            val state by chatViewModel.uiState.collectAsStateWithLifecycle()
            UiAgentTheme(mode = state.themeMode) {
                AssistantOverlayScreen(
                    viewModel = chatViewModel,
                    incomingPrompt = initialPromptState.value,
                    onConsumePrompt = { initialPromptState.value = "" },
                    onExpandToFullApp = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                        finish()
                    },
                    onExternalHandoff = {
                        moveTaskToBack(true)
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        chatViewModel.refreshOnResume()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incoming = extractIncomingText(intent)
        if (incoming.isNotBlank()) {
            initialPromptState.value = incoming
        }
    }

    private fun extractIncomingText(intent: Intent?): String {
        if (intent == null) return ""
        return when (intent.action) {
            Intent.ACTION_PROCESS_TEXT ->
                intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim().orEmpty()
            Intent.ACTION_SEND ->
                intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            else -> ""
        }
    }
}

@Composable
private fun AssistantOverlayScreen(
    viewModel: ChatViewModel,
    incomingPrompt: String,
    onConsumePrompt: () -> Unit,
    onExpandToFullApp: () -> Unit,
    onExternalHandoff: () -> Unit,
    onDismiss: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = ChatTheme.colors
    val context = LocalContext.current
    var draftText by rememberSaveable { mutableStateOf("") }
    var lastInputWasVoice by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(incomingPrompt) {
        if (incomingPrompt.isNotBlank()) {
            draftText = incomingPrompt
            onConsumePrompt()
        }
    }

    val sendCommand: (String, Boolean) -> Unit = { text, fromVoice ->
        if (viewModel.sendMessage(
                rawText = text,
                speakReply = fromVoice,
                onExternalHandoff = onExternalHandoff,
            )
        ) {
            draftText = ""
            lastInputWasVoice = false
        }
    }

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
                    sendCommand(spoken, true)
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

    val startVoiceInput = {
        viewModel.startLiveVoice(
            onFinalResult = { spoken ->
                if (state.autoSendVoice) {
                    sendCommand(spoken, true)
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
        if (granted) startVoiceInput() else launchFallbackVoice()
    }

    val activeMessages = state.activeThread?.messages.orEmpty()
    val latestReply = activeMessages.lastOrNull {
        it.sender == MessageSender.ASSISTANT || it.sender == MessageSender.SYSTEM
    }

    val infiniteTransition = rememberInfiniteTransition(label = "aura")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "mic_pulse",
    )

    val quickChips = listOf(
        "YouTube kholo",
        "Torch ON",
        "7 baje alarm",
        "Battery kitni hai",
        "Screen par kya hai",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 14.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(colors.sheetSurface)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .border(
                    width = if (state.isListening || state.isSending) 2.dp else 1.5.dp,
                    brush = if (colors.useRainbow || state.isListening || state.isSending) {
                        colors.rainbowHorizontalBrush
                    } else {
                        Brush.linearGradient(listOf(colors.divider, colors.divider))
                    },
                    shape = RoundedCornerShape(28.dp),
                )
        ) {
            if (colors.useAmbientMesh) {
                AmbientDarkMeshBackground(modifier = Modifier.matchParentSize())
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(colors.rainbowSpectrumBrush),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.overlay_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .semantics { heading() },
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    // Screen Control active indicator chip
                    if (state.permissions.accessibilityEnabled) {
                        val chipLabel = state.activeForegroundApp.ifBlank { "Screen Ready" }
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (state.includeScreenContext) colors.accent.copy(alpha = 0.2f)
                                    else colors.subtleSurface
                                )
                                .border(
                                    1.dp,
                                    if (state.includeScreenContext) colors.accent else colors.divider,
                                    CircleShape,
                                )
                                .clickable { viewModel.setIncludeScreenContext(!state.includeScreenContext) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Smartphone,
                                contentDescription = null,
                                tint = if (state.includeScreenContext) colors.accent else colors.mutedInk,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = chipLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (state.includeScreenContext) colors.accent else colors.mutedInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = onExpandToFullApp,
                        modifier = Modifier.testTag("overlay_expand_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = stringResource(R.string.cd_open_full_chat),
                            tint = colors.mutedInk,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("overlay_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close_overlay),
                            tint = colors.primaryInk,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // Glowing Gemini aura bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (state.isListening || state.isSending) 3.dp else 1.5.dp)
                        .background(
                            if (colors.useRainbow || state.isListening || state.isSending) {
                                colors.rainbowHorizontalBrush
                            } else {
                                Brush.linearGradient(listOf(colors.divider, colors.divider))
                            }
                        )
                )

                // Live status / latest reply preview
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp, max = 230.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                ) {
                    when {
                        state.isListening -> {
                            Text(
                                text = state.partialVoiceText.ifBlank { "Sun raha hoon... boliye" },
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.accent,
                            )
                        }
                        state.isSending -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = state.agentStatus.currentStepText.ifBlank { "Working..." },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.primaryInk,
                                    )
                                    if (state.agentStatus.logs.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        state.agentStatus.logs.takeLast(3).forEach { log ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.padding(vertical = 2.dp),
                                            ) {
                                                Icon(
                                                    imageVector = if (log.success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                                    contentDescription = null,
                                                    tint = if (log.success) Color(0xFF10B981) else colors.danger,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                                Text(
                                                    text = log.label,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colors.mutedInk,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.danger)
                                        .clickable { viewModel.stopAgentTask() }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = stringResource(R.string.stop_agent),
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.stop_agent),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                        latestReply != null -> {
                            if (latestReply.actionLogs.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    latestReply.actionLogs.forEach { entry ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.subtleSurface)
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (entry.success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                                contentDescription = null,
                                                tint = if (entry.success) Color(0xFF10B981) else colors.danger,
                                                modifier = Modifier.size(13.dp),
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
                            if (latestReply.text.isNotBlank()) {
                                Text(
                                    text = latestReply.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (latestReply.sender == MessageSender.SYSTEM) colors.danger else colors.primaryInk,
                                )
                            }
                            if (latestReply.bullets.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                latestReply.bullets.forEach { bullet ->
                                    HorizontalDivider(thickness = 1.dp, color = colors.divider)
                                    Text(
                                        text = bullet,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.primaryInk,
                                        modifier = Modifier.padding(vertical = 6.dp),
                                    )
                                }
                            }
                            if (latestReply.sender == MessageSender.ASSISTANT) {
                                val isSpeaking = state.speakingMessageId == latestReply.id
                                Row(
                                    modifier = Modifier.padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = latestReply.time,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.mutedInk,
                                    )
                                    IconButton(
                                        onClick = { viewModel.toggleSpeakMessage(latestReply) },
                                        modifier = Modifier.testTag("overlay_speak_reply"),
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
                                }
                            }
                        }
                    }
                }

                // Quick action chips when idle & empty
                if (!state.isSending && !state.isListening && draftText.isBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickChips.forEach { chip ->
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (colors.useAmbientMesh) colors.glassSurface else colors.subtleSurface)
                                    .border(1.dp, colors.divider, CircleShape)
                                    .clickable { sendCommand(chip, false) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = chip,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.primaryInk,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // Compact composer pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(if (colors.useAmbientMesh) colors.glassSurface else colors.subtleSurface)
                        .then(
                            if (colors.useRainbow) {
                                Modifier.border(
                                    width = 1.5.dp,
                                    brush = colors.rainbowHorizontalBrush,
                                    shape = RoundedCornerShape(26.dp),
                                )
                            } else {
                                Modifier.border(1.dp, colors.divider, RoundedCornerShape(26.dp))
                            }
                        )
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 6.dp, vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (draftText.isEmpty()) {
                            Text(
                                text = if (state.isListening) {
                                    state.partialVoiceText.ifBlank { "Listening…" }
                                } else {
                                    stringResource(R.string.overlay_placeholder)
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (state.isListening) colors.listening else colors.mutedInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = draftText,
                            onValueChange = {
                                draftText = it
                                if (it.isEmpty()) lastInputWasVoice = false
                            },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.primaryInk),
                            cursorBrush = SolidColor(colors.accent),
                            maxLines = 3,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Send,
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = { if (draftText.isNotBlank() && !state.isSending) sendCommand(draftText, lastInputWasVoice) }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("overlay_text_input"),
                        )
                    }

                    if (draftText.isNotBlank()) {
                        IconButton(
                            onClick = { sendCommand(draftText, lastInputWasVoice) },
                            enabled = !state.isSending,
                            modifier = Modifier.testTag("overlay_send_button"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(if (state.isSending) Color.Gray else colors.accent)
                                    .then(
                                        if (!state.isSending && colors.useRainbow) {
                                            Modifier.background(colors.accentOrRainbowBrush)
                                        } else Modifier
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
                            onClick = {
                                if (state.isListening) {
                                    viewModel.stopLiveVoice()
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        startVoiceInput()
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            modifier = Modifier
                                .scale(if (state.isListening) pulseScale else 1f)
                                .testTag("overlay_mic_button"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            state.isListening -> colors.listening
                                            colors.useAmbientMesh -> colors.glassSurface
                                            else -> colors.background
                                        }
                                    )
                                    .border(
                                        1.dp,
                                        if (state.isListening) colors.listening else colors.divider,
                                        CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (state.isListening) Icons.Rounded.Stop else Icons.Outlined.Mic,
                                    contentDescription = stringResource(R.string.cd_voice_input),
                                    tint = if (state.isListening) Color.White else colors.primaryInk,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.isApiKeysDialogOpen) {
        val currentKeys = remember(state.isApiKeysDialogOpen) { viewModel.loadApiKeys() }
        ApiKeysDialog(
            initialKeys = currentKeys,
            onDismiss = { viewModel.setApiKeysDialogOpen(false) },
            onSave = { viewModel.saveApiKeys(it) },
        )
    }
}
