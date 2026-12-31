package com.uiagent.mobile

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uiagent.mobile.overlay.FloatingBubbleService
import com.uiagent.mobile.ui.components.AmbientDarkMeshBackground
import com.uiagent.mobile.ui.theme.ChatTheme
import com.uiagent.mobile.ui.theme.UiAgentTheme

class AssistantOverlayActivity : ComponentActivity() {

    private val chatViewModel: ChatViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by chatViewModel.uiState.collectAsStateWithLifecycle()
            UiAgentTheme(mode = state.themeMode) {
                AssistantOverlayScreen(
                    viewModel = chatViewModel,
                    onExpandToFullApp = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                        finish()
                    },
                    onTurnOffFloatingWindow = {
                        FloatingBubbleService.stop(this)
                        finish()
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
}

@Composable
private fun AssistantOverlayScreen(
    viewModel: ChatViewModel,
    onExpandToFullApp: () -> Unit,
    onTurnOffFloatingWindow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isBubbleRunning by FloatingBubbleService.isRunning.collectAsStateWithLifecycle()
    val colors = ChatTheme.colors

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp),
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
                    width = 1.5.dp,
                    brush = if (colors.useRainbow) {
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
                    .padding(bottom = 18.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(start = 14.dp, end = 6.dp),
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
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(modifier = Modifier.width(10.dp))

                    // Live floating bubble ON/OFF pill
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isBubbleRunning) Color(0xFF10B981).copy(alpha = 0.16f)
                                else colors.subtleSurface
                            )
                            .border(
                                width = 1.dp,
                                color = if (isBubbleRunning) Color(0xFF10B981).copy(alpha = 0.6f) else colors.divider,
                                shape = CircleShape,
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isBubbleRunning) Color(0xFF10B981) else colors.mutedInk)
                        )
                        Text(
                            text = stringResource(
                                if (isBubbleRunning) R.string.overlay_bubble_active
                                else R.string.overlay_bubble_inactive
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isBubbleRunning) Color(0xFF34D399) else colors.mutedInk,
                            maxLines = 1,
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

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

                // Glowing accent bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.5.dp)
                        .background(
                            if (colors.useRainbow) {
                                colors.rainbowHorizontalBrush
                            } else {
                                Brush.linearGradient(listOf(colors.divider, colors.divider))
                            }
                        )
                )

                // Notice: floating chat is currently turned off
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (colors.useAmbientMesh) colors.glassSurface else colors.subtleSurface)
                            .border(1.dp, colors.divider, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChatBubbleOutline,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.overlay_chat_disabled_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.primaryInk,
                            )
                            Text(
                                text = stringResource(R.string.overlay_chat_disabled_message),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mutedInk,
                            )
                        }
                    }

                    if (isBubbleRunning) {
                        Text(
                            text = stringResource(R.string.overlay_drag_dismiss_tip),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedInk,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }

                    // Keep emergency Stop button visible if an agent task is active
                    if (state.isSending || state.agentStatus.isRunning) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.danger.copy(alpha = 0.12f))
                                .border(1.dp, colors.danger.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = state.agentStatus.currentStepText.ifBlank { "Task running..." },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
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

                    Spacer(modifier = Modifier.height(2.dp))

                    // Direct Turn Off Floating Window button (shown when floating orb is active)
                    if (isBubbleRunning) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.danger.copy(alpha = 0.16f))
                                .border(1.5.dp, colors.danger.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                                .clickable(onClick = onTurnOffFloatingWindow)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("overlay_turn_off_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PowerSettingsNew,
                                contentDescription = stringResource(R.string.cd_turn_off_bubble),
                                tint = colors.danger,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.overlay_turn_off_bubble),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.danger,
                            )
                        }
                    }

                    // Open Full Chat button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.accent)
                            .then(
                                if (colors.useRainbow) {
                                    Modifier.background(colors.accentOrRainbowBrush)
                                } else {
                                    Modifier
                                }
                            )
                            .clickable(onClick = onExpandToFullApp)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("overlay_expand_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = stringResource(R.string.cd_open_full_chat),
                            tint = colors.onAccent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.overlay_open_full_chat),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onAccent,
                        )
                    }
                }
            }
        }
    }
}
