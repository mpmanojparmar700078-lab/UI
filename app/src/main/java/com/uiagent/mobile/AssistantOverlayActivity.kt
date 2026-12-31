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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.text.font.FontWeight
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
import kotlin.math.sin

class AssistantOverlayActivity : ComponentActivity() {

    private val chatViewModel: ChatViewModel by viewModels()
    private val initialPromptState = mutableStateOf("")
    private val autoListenState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val incoming = extractIncomingText(intent)
        initialPromptState.value = incoming
        autoListenState.value = incoming.isBlank() &&
            intent.getBooleanExtra(EXTRA_AUTO_LISTEN, true)

        setContent {
            val state by chatViewModel.uiState.collectAsStateWithLifecycle()
            UiAgentTheme(mode = state.themeMode) {
                GeminiOverlayScreen(
                    viewModel = chatViewModel,
                    incomingPrompt = initialPromptState.value,
                    shouldAutoListen = autoListenState.value,
                    onConsumePrompt = { initialPromptState.value = "" },
                    onConsumeAutoListen = { autoListenState.value = false },
                    onExpandToFullApp = {
                        chatViewModel.stopLiveVoice()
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
                    onDismiss = {
                        chatViewModel.stopLiveVoice()
                        finish()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        chatViewModel.refreshOnResume()
    }

    override fun onDestroy() {
        chatViewModel.stopLiveVoice()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incoming = extractIncomingText(intent)
        if (incoming.isNotBlank()) {
            initialPromptState.value = incoming
            autoListenState.value = false
        } else if (intent.getBooleanExtra(EXTRA_AUTO_LISTEN, false)) {
            autoListenState.value = true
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

    companion object {
        const val EXTRA_AUTO_LISTEN = "com.uiagent.mobile.extra.AUTO_LISTEN"
    }
}

private val GeminiCyan = Color(0xFF22D3EE)
private val GeminiBlue = Color(0xFF3B82F6)
private val GeminiViolet = Color(0xFF8B5CF6)
private val GeminiPink = Color(0xFFEC4899)
private val GeminiTeal = Color(0xFF14B8A6)

@Composable
private fun GeminiOverlayScreen(
    viewModel: ChatViewModel,
    incomingPrompt: String,
    shouldAutoListen: Boolean,
    onConsumePrompt: () -> Unit,
    onConsumeAutoListen: () -> Unit,
    onExpandToFullApp: () -> Unit,
    onExternalHandoff: () -> Unit,
    onDismiss: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = ChatTheme.colors
    val context = LocalContext.current
    var draftText by rememberSaveable { mutableStateOf("") }
    var lastInputWasVoice by rememberSaveable { mutableStateOf(false) }

    val activeMessages = state.activeThread?.messages.orEmpty()
    val latestReply = activeMessages.lastOrNull {
        it.sender == MessageSender.ASSISTANT || it.sender == MessageSender.SYSTEM
    }
    val isSpeaking = state.speakingMessageId != null
    val isVoiceActive = state.isListening || state.isSending || isSpeaking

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
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Boliye…")
        }
        try {
            viewModel.setListening(true)
            fallbackSpeechLauncher.launch(intent)
        } catch (_: Exception) {
            viewModel.setListening(false)
            viewModel.showInfoMessage(voiceUnavailableMessage)
        }
    }

    val startVoiceInput: (Boolean) -> Unit = { allowFallbackDialog ->
        viewModel.startLiveVoice(
            onFinalResult = { spoken ->
                if (state.autoSendVoice) {
                    sendCommand(spoken, true)
                } else {
                    draftText = if (draftText.isBlank()) spoken else "$draftText $spoken"
                    lastInputWasVoice = true
                }
            },
            onFallbackNeeded = {
                if (allowFallbackDialog) launchFallbackVoice()
            },
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        if (granted) startVoiceInput(true) else launchFallbackVoice()
    }

    LaunchedEffect(incomingPrompt) {
        if (incomingPrompt.isNotBlank()) {
            draftText = incomingPrompt
            onConsumePrompt()
        }
    }

    // Gemini-style: automatically start listening when summoned from the edge orb
    LaunchedEffect(shouldAutoListen) {
        if (shouldAutoListen) {
            onConsumeAutoListen()
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic && !state.isSending && !state.isListening && !isSpeaking) {
                startVoiceInput(false)
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "gemini_aura")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave_phase",
    )

    val auraBrush = remember(state.isListening, state.isSending, isSpeaking) {
        when {
            state.isListening -> Brush.horizontalGradient(listOf(GeminiCyan, GeminiBlue, GeminiViolet, GeminiPink))
            state.isSending -> Brush.horizontalGradient(listOf(GeminiViolet, GeminiPink, GeminiBlue, GeminiCyan))
            isSpeaking -> Brush.horizontalGradient(listOf(GeminiTeal, GeminiCyan, GeminiBlue, GeminiViolet))
            else -> Brush.horizontalGradient(listOf(GeminiCyan.copy(alpha = 0.7f), GeminiBlue.copy(alpha = 0.7f), GeminiViolet.copy(alpha = 0.7f)))
        }
    }

    val quickChips = remember {
        listOf(
            "YouTube kholo",
            "Torch ON",
            "Battery kitni hai",
            "Screen par kya hai",
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.28f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 14.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(colors.sheetSurface.copy(alpha = 0.96f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .border(
                    width = if (isVoiceActive) 2.2.dp else 1.4.dp,
                    brush = auraBrush,
                    shape = RoundedCornerShape(30.dp),
                )
        ) {
            if (colors.useAmbientMesh) {
                AmbientDarkMeshBackground(modifier = Modifier.matchParentSize())
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
            ) {
                // Minimal Gemini Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(start = 14.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .scale(if (isVoiceActive) pulseScale else 1f)
                            .clip(CircleShape)
                            .background(auraBrush),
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
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (state.permissions.accessibilityEnabled) {
                        Spacer(modifier = Modifier.width(8.dp))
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
                                    if (state.includeScreenContext) colors.accent.copy(alpha = 0.7f) else colors.divider,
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
                        .height(if (isVoiceActive) 3.dp else 1.2.dp)
                        .background(auraBrush),
                )

                // Voice Stage / Live Reply Area
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 84.dp, max = 230.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when {
                        state.isListening -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                GeminiWaveformBars(
                                    level = state.voiceRmsLevel,
                                    phase = wavePhase,
                                    colors = listOf(GeminiCyan, GeminiBlue, GeminiViolet, GeminiPink),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = state.partialVoiceText.ifBlank {
                                            stringResource(R.string.overlay_listening)
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (state.partialVoiceText.isBlank()) GeminiCyan else colors.primaryInk,
                                    )
                                    Text(
                                        text = stringResource(R.string.overlay_voice_hint),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.mutedInk,
                                    )
                                }
                            }
                        }

                        state.isSending -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    GeminiWaveformBars(
                                        level = 0.5f,
                                        phase = wavePhase * 1.4f,
                                        colors = listOf(GeminiViolet, GeminiPink, GeminiBlue, GeminiCyan),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = state.agentStatus.currentStepText.ifBlank {
                                                stringResource(R.string.overlay_thinking)
                                            },
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = colors.primaryInk,
                                        )
                                        if (state.agentStatus.logs.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            state.agentStatus.logs.takeLast(2).forEach { log ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = if (log.success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                                        contentDescription = null,
                                                        tint = if (log.success) Color(0xFF10B981) else colors.danger,
                                                        modifier = Modifier.size(13.dp),
                                                    )
                                                    Text(
                                                        text = log.label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = colors.mutedInk,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Row(
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .clip(CircleShape)
                                        .background(colors.danger)
                                        .clickable { viewModel.stopAgentTask() }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .testTag("overlay_stop_task_button"),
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
                            val replyIsSpeaking = state.speakingMessageId == latestReply.id
                            if (replyIsSpeaking) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(bottom = 2.dp),
                                ) {
                                    GeminiWaveformBars(
                                        level = 0.65f,
                                        phase = wavePhase * 1.3f,
                                        colors = listOf(GeminiTeal, GeminiCyan, GeminiBlue, GeminiViolet),
                                        barCount = 5,
                                    )
                                    Text(
                                        text = stringResource(R.string.overlay_speaking),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = GeminiTeal,
                                    )
                                }
                            }

                            if (latestReply.actionLogs.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    latestReply.actionLogs.forEach { entry ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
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
                                latestReply.bullets.forEach { bullet ->
                                    HorizontalDivider(thickness = 1.dp, color = colors.divider)
                                    Text(
                                        text = bullet,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.primaryInk,
                                        modifier = Modifier.padding(vertical = 2.dp),
                                    )
                                }
                            }

                            if (latestReply.sender == MessageSender.ASSISTANT) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .heightIn(min = 38.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (replyIsSpeaking) GeminiTeal.copy(alpha = 0.2f)
                                                else colors.subtleSurface
                                            )
                                            .border(
                                                1.dp,
                                                if (replyIsSpeaking) GeminiTeal else colors.divider,
                                                CircleShape,
                                            )
                                            .clickable { viewModel.toggleSpeakMessage(latestReply) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                            .testTag("overlay_speak_reply"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (replyIsSpeaking) Icons.Rounded.StopCircle else Icons.AutoMirrored.Outlined.VolumeUp,
                                            contentDescription = stringResource(
                                                if (replyIsSpeaking) R.string.cd_stop_speaking else R.string.cd_replay_voice
                                            ),
                                            tint = if (replyIsSpeaking) GeminiTeal else colors.primaryInk,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = if (replyIsSpeaking) stringResource(R.string.stop_agent) else "Listen",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (replyIsSpeaking) GeminiTeal else colors.primaryInk,
                                        )
                                    }
                                    Text(
                                        text = latestReply.time,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.mutedInk,
                                    )
                                }
                            }
                        }

                        else -> {
                            Text(
                                text = stringResource(R.string.overlay_greeting),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.primaryInk,
                            )
                        }
                    }
                }

                // Quick voice/action chips when idle
                if (!state.isSending && !state.isListening && draftText.isBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp)
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickChips.forEach { chip ->
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(CircleShape)
                                    .background(if (colors.useAmbientMesh) colors.glassSurface else colors.subtleSurface)
                                    .border(1.dp, colors.divider, CircleShape)
                                    .clickable { sendCommand(chip, true) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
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

                // Gemini-style Voice-First Bottom Pill
                val micContainerColor by animateColorAsState(
                    targetValue = when {
                        state.isListening -> GeminiBlue
                        isSpeaking -> GeminiTeal
                        colors.useAmbientMesh -> colors.glassSurface
                        else -> colors.background
                    },
                    label = "mic_bg",
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(if (colors.useAmbientMesh) colors.glassSurface else colors.subtleSurface)
                        .border(
                            width = if (state.isListening) 1.8.dp else 1.dp,
                            brush = if (state.isListening || colors.useRainbow) auraBrush
                            else Brush.linearGradient(listOf(colors.divider, colors.divider)),
                            shape = RoundedCornerShape(28.dp),
                        )
                        .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (draftText.isEmpty()) {
                            Text(
                                text = when {
                                    state.isListening -> state.partialVoiceText.ifBlank {
                                        stringResource(R.string.overlay_listening)
                                    }
                                    isSpeaking -> stringResource(R.string.overlay_speaking)
                                    else -> stringResource(R.string.overlay_placeholder)
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = when {
                                    state.isListening -> GeminiCyan
                                    isSpeaking -> GeminiTeal
                                    else -> colors.mutedInk
                                },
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
                            cursorBrush = SolidColor(GeminiCyan),
                            maxLines = 3,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Send,
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (draftText.isNotBlank() && !state.isSending) {
                                        sendCommand(draftText, lastInputWasVoice)
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("overlay_text_input"),
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    if (draftText.isNotBlank()) {
                        IconButton(
                            onClick = { sendCommand(draftText, lastInputWasVoice) },
                            enabled = !state.isSending,
                            modifier = Modifier.testTag("overlay_send_button"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(if (state.isSending) Color.Gray else GeminiBlue)
                                    .then(
                                        if (!state.isSending) Modifier.background(auraBrush) else Modifier
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = stringResource(R.string.cd_send_message),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    } else {
                        IconButton(
                            onClick = {
                                when {
                                    state.isListening -> viewModel.stopLiveVoice()
                                    isSpeaking -> {
                                        viewModel.stopSpeaking()
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO,
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) startVoiceInput(true) else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                    else -> {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO,
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) startVoiceInput(true) else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            modifier = Modifier
                                .scale(if (state.isListening || isSpeaking) pulseScale else 1f)
                                .testTag("overlay_mic_button"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (state.isListening) Brush.linearGradient(listOf(GeminiCyan, GeminiBlue, GeminiViolet))
                                        else Brush.linearGradient(listOf(micContainerColor, micContainerColor))
                                    )
                                    .border(
                                        width = if (state.isListening || isSpeaking) 1.5.dp else 1.dp,
                                        brush = if (state.isListening || isSpeaking) auraBrush
                                        else Brush.linearGradient(listOf(colors.divider, colors.divider)),
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = when {
                                        state.isListening -> Icons.Rounded.Stop
                                        isSpeaking -> Icons.Rounded.StopCircle
                                        else -> Icons.Outlined.Mic
                                    },
                                    contentDescription = stringResource(
                                        when {
                                            state.isListening -> R.string.cd_stop_listening
                                            isSpeaking -> R.string.cd_stop_speaking
                                            else -> R.string.cd_voice_input
                                        }
                                    ),
                                    tint = if (state.isListening || isSpeaking) Color.White else colors.primaryInk,
                                    modifier = Modifier.size(21.dp),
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

@Composable
private fun GeminiWaveformBars(
    level: Float,
    phase: Float,
    colors: List<Color>,
    barCount: Int = 7,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.height(34.dp),
    ) {
        for (i in 0 until barCount) {
            val offset = i * 0.85f
            val wave = ((sin((phase + offset).toDouble()) + 1.0) / 2.0).toFloat()
            val clamped = (0.25f + wave * (0.4f + level.coerceIn(0f, 1f) * 0.6f)).coerceIn(0.22f, 1f)
            val heightFraction by animateFloatAsState(
                targetValue = clamped,
                animationSpec = tween(durationMillis = 120),
                label = "bar_$i",
            )
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height((30f * heightFraction).dp)
                    .clip(CircleShape)
                    .background(colors[i % colors.size]),
            )
        }
    }
}
