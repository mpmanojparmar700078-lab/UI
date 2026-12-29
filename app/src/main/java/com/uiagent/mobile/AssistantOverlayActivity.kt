package com.uiagent.mobile

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
                    onDismiss = { finish() },
                )
            }
        }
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
    onDismiss: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = ChatTheme.colors
    var draftText by rememberSaveable { mutableStateOf("") }
    var lastInputWasVoice by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(incomingPrompt) {
        if (incomingPrompt.isNotBlank()) {
            draftText = incomingPrompt
            onConsumePrompt()
        }
    }

    val voiceUnavailableMessage = stringResource(R.string.voice_unavailable)
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.setListening(false)
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                draftText = if (draftText.isBlank()) spoken else "$draftText $spoken"
                lastInputWasVoice = true
            }
        }
    }

    val activeMessages = state.activeThread?.messages.orEmpty()
    val latestReply = activeMessages.lastOrNull {
        it.sender == MessageSender.ASSISTANT || it.sender == MessageSender.SYSTEM
    }

    val sendDraft = {
        val speakReply = lastInputWasVoice
        if (viewModel.sendMessage(draftText, speakReply = speakReply)) {
            draftText = ""
            lastInputWasVoice = false
        }
    }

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
            .padding(horizontal = 16.dp, vertical = 16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.sheetSurface)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .then(
                    if (colors.useRainbow) {
                        Modifier.border(
                            width = 1.5.dp,
                            brush = colors.rainbowHorizontalBrush,
                            shape = RoundedCornerShape(24.dp),
                        )
                    } else {
                        Modifier.border(1.dp, colors.divider, RoundedCornerShape(24.dp))
                    }
                )
        ) {
            if (colors.useAmbientMesh) {
                AmbientDarkMeshBackground(modifier = Modifier.matchParentSize())
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.overlay_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() },
                    )
                    IconButton(
                        onClick = onExpandToFullApp,
                        modifier = Modifier.testTag("overlay_expand_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = stringResource(R.string.cd_open_full_chat),
                            tint = colors.mutedInk,
                            modifier = Modifier.size(20.dp),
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

                // Latest reply preview
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp, max = 220.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                ) {
                    when {
                        state.isSending -> Text(
                            text = "Replying…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.mutedInk,
                        )
                        latestReply != null -> {
                            if (latestReply.text.isNotBlank()) {
                                Text(
                                    text = latestReply.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (latestReply.sender == MessageSender.SYSTEM) colors.danger else colors.primaryInk,
                                )
                            }
                            if (latestReply.bullets.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                latestReply.bullets.forEach { bullet ->
                                    HorizontalDivider(thickness = 1.dp, color = colors.divider)
                                    Text(
                                        text = bullet,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.primaryInk,
                                        modifier = Modifier.padding(vertical = 8.dp),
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
                                text = stringResource(R.string.overlay_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.mutedInk,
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
                                onSend = { if (draftText.isNotBlank() && !state.isSending) sendDraft() }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("overlay_text_input"),
                        )
                    }

                    if (draftText.isNotBlank()) {
                        IconButton(
                            onClick = sendDraft,
                            enabled = !state.isSending,
                            modifier = Modifier.testTag("overlay_send_button"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (state.isSending) Color.Gray else colors.accent
                                    )
                                    .then(
                                        if (!state.isSending && colors.useRainbow) {
                                            Modifier.background(colors.accentOrRainbowBrush)
                                        } else {
                                            Modifier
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
                            onClick = {
                                val langTag = state.voiceLanguage.bcp47 ?: Locale.getDefault().toLanguageTag()
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(
                                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                                    )
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your message")
                                }
                                try {
                                    viewModel.setListening(true)
                                    speechLauncher.launch(intent)
                                } catch (_: Exception) {
                                    viewModel.setListening(false)
                                    viewModel.showInfoMessage(voiceUnavailableMessage)
                                }
                            },
                            modifier = Modifier.testTag("overlay_mic_button"),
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
                                    imageVector = Icons.Outlined.Mic,
                                    contentDescription = stringResource(R.string.cd_voice_input),
                                    tint = colors.primaryInk,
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
