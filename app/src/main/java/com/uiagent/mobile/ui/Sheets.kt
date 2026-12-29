package com.uiagent.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon as AndroidIcon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Assistant
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uiagent.mobile.R
import com.uiagent.mobile.UiAgentTileService
import com.uiagent.mobile.agent.DevicePermissionsStatus
import com.uiagent.mobile.agent.GeminiModelOption
import com.uiagent.mobile.model.ChatScoreSummary
import com.uiagent.mobile.model.ChatThread
import com.uiagent.mobile.model.MessageSender
import com.uiagent.mobile.model.VoiceLanguage
import com.uiagent.mobile.ui.theme.AppThemeMode
import com.uiagent.mobile.ui.theme.ChatTheme
import com.uiagent.mobile.ui.theme.paletteFor

@Composable
private fun SheetDragHandle() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(40.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(ChatTheme.colors.divider)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    themeMode: AppThemeMode,
    autoSpeakReplies: Boolean,
    autoSendVoice: Boolean,
    voiceLanguage: VoiceLanguage,
    modelOption: GeminiModelOption,
    confirmSensitiveActions: Boolean,
    maxAgentSteps: Int,
    permissions: DevicePermissionsStatus,
    chatScore: ChatScoreSummary,
    configuredKeyCount: Int,
    threads: List<ChatThread>,
    activeThreadId: String,
    onDismiss: () -> Unit,
    onSelectTheme: (AppThemeMode) -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onToggleAutoSendVoice: (Boolean) -> Unit,
    onSelectVoiceLanguage: (VoiceLanguage) -> Unit,
    onSelectModel: (GeminiModelOption) -> Unit,
    onToggleConfirmSensitive: (Boolean) -> Unit,
    onSelectMaxSteps: (Int) -> Unit,
    onToggleFloatingBubble: (Boolean) -> Unit,
    onRefreshPermissions: () -> Unit,
    onOpenRecentChats: () -> Unit,
    onSelectThread: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenApiKeys: () -> Unit,
    onClearCurrentChat: () -> Unit,
    onDeleteAllHistory: () -> Unit,
) {
    val colors = ChatTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.sheetSurface,
        contentColor = colors.primaryInk,
        dragHandle = { SheetDragHandle() },
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.primaryInk,
                )
                val context = LocalContext.current
                val versionLabel = remember(context) {
                    runCatching {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName
                    }.getOrNull().orEmpty().ifBlank { "1.2.0" }
                }
                Text(
                    text = "UI Agent · v$versionLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedInk,
                )
            }

            HorizontalDivider(thickness = 1.dp, color = colors.divider)

            // Chat Score section (highlighted editorial metrics)
            SectionLabel(stringResource(R.string.chat_score_label))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.settingsHighlightSurface)
                    .then(
                        if (colors.useRainbow) {
                            Modifier.border(
                                width = 1.5.dp,
                                brush = colors.rainbowHorizontalBrush,
                                shape = RoundedCornerShape(14.dp),
                            )
                        } else {
                            Modifier.border(1.5.dp, colors.accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        }
                    )
                    .padding(16.dp)
                    .testTag("chat_score_section")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column {
                        Text(
                            text = "${chatScore.score} / 100",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFeatureSettings = "tnum",
                                fontSize = 26.sp,
                            ),
                            color = colors.primaryInk,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = chatScore.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accent,
                        )
                    }
                    Text(
                        text = "${chatScore.totalMessages} msgs · ${chatScore.totalThreads} chats",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mutedInk,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(colors.divider)
                ) {
                    val fraction = (chatScore.score / 100f).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (fraction == 0f) 0.04f else fraction)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (colors.useRainbow) colors.rainbowHorizontalBrush
                                else colors.accentOrRainbowBrush
                            )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(thickness = 1.dp, color = colors.divider)
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ScoreMetricItem(label = "Sent", value = "${chatScore.userMessages}", highlighted = true)
                    ScoreMetricItem(label = "Replies", value = "${chatScore.assistantReplies}")
                    ScoreMetricItem(label = "Avg words", value = "${chatScore.avgReplyWords}")
                    ScoreMetricItem(label = "Helpful", value = "${chatScore.helpfulRatings}")
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.divider)

            // Appearance / Theme presets
            SectionLabel(stringResource(R.string.appearance_label))
            val themeItems = listOf(
                Triple(AppThemeMode.RAINBOW, stringResource(R.string.theme_rainbow), "Ambient mesh + rainbow highlights"),
                Triple(AppThemeMode.DAYLIGHT, stringResource(R.string.theme_daylight), "Light crisp surface"),
                Triple(AppThemeMode.WARM_PAPER, stringResource(R.string.theme_warm_paper), "Warm reading tone"),
                Triple(AppThemeMode.NIGHT_SLATE, stringResource(R.string.theme_night_slate), "Dark ambient teal & indigo"),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
            ) {
                themeItems.forEachIndexed { idx, (mode, title, subtitle) ->
                    val swatch = paletteFor(mode)
                    val selected = themeMode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .background(if (selected) colors.settingsHighlightSurface else colors.sheetSurface)
                            .clickable { onSelectTheme(mode) }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("theme_option_${mode.storageKey}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .then(
                                    if (mode == AppThemeMode.RAINBOW) {
                                        Modifier.background(swatch.rainbowSpectrumBrush)
                                    } else {
                                        Modifier
                                            .background(swatch.background)
                                            .border(1.dp, swatch.divider, CircleShape)
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.primaryInk,
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mutedInk,
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.cd_active_theme),
                                tint = colors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    if (idx < themeItems.lastIndex) {
                        HorizontalDivider(thickness = 1.dp, color = colors.divider)
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.divider)

            // Voice input & output settings
            SectionLabel(stringResource(R.string.voice_section_label))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { onToggleAutoSpeak(!autoSpeakReplies) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("settings_auto_speak_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.auto_speak_title),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.primaryInk,
                        )
                        Text(
                            text = stringResource(R.string.auto_speak_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedInk,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = autoSpeakReplies,
                        onCheckedChange = onToggleAutoSpeak,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.mutedInk,
                            uncheckedTrackColor = colors.subtleSurface,
                            uncheckedBorderColor = colors.divider,
                        ),
                        modifier = Modifier.testTag("settings_auto_speak_switch"),
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = colors.divider)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { onToggleAutoSendVoice(!autoSendVoice) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("settings_auto_send_voice_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.auto_send_voice_title),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.primaryInk,
                        )
                        Text(
                            text = stringResource(R.string.auto_send_voice_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedInk,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = autoSendVoice,
                        onCheckedChange = onToggleAutoSendVoice,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.mutedInk,
                            uncheckedTrackColor = colors.subtleSurface,
                            uncheckedBorderColor = colors.divider,
                        ),
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = colors.divider)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.voice_language_title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.primaryInk,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val languages = listOf(
                            VoiceLanguage.AUTO to stringResource(R.string.voice_lang_auto),
                            VoiceLanguage.ENGLISH_IN to stringResource(R.string.voice_lang_english),
                            VoiceLanguage.HINDI_IN to stringResource(R.string.voice_lang_hindi),
                        )
                        languages.forEach { (lang, label) ->
                            val selected = voiceLanguage == lang
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) colors.settingsHighlightSurface else colors.subtleSurface
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) colors.accent else colors.divider,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onSelectVoiceLanguage(lang) }
                                    .testTag("voice_lang_${lang.storageKey}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) colors.accent else colors.primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.divider)

            // Assistant & Phone Control Hub (live status + 1-tap enable)
            val sheetContext = LocalContext.current
            val micLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { onRefreshPermissions() }
            val notifLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { onRefreshPermissions() }

            SectionLabel(stringResource(R.string.assistant_access_section))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
            ) {
                // 1. Floating Assistant Orb (live toggle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .clickable {
                            if (!permissions.overlayGranted) {
                                val overlayIntent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${sheetContext.packageName}"),
                                )
                                runCatching { sheetContext.startActivity(overlayIntent) }
                            } else {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissions.notificationsGranted) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                onToggleFloatingBubble(!permissions.floatingBubbleRunning)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("settings_floating_orb_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BubbleChart,
                        contentDescription = null,
                        tint = if (permissions.floatingBubbleRunning) colors.accent else colors.primaryInk,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.floating_bubble_title),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.primaryInk,
                        )
                        Text(
                            text = stringResource(R.string.floating_bubble_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedInk,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = permissions.floatingBubbleRunning,
                        onCheckedChange = { enable ->
                            if (enable && !permissions.overlayGranted) {
                                val overlayIntent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${sheetContext.packageName}"),
                                )
                                runCatching { sheetContext.startActivity(overlayIntent) }
                            } else {
                                if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissions.notificationsGranted) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                onToggleFloatingBubble(enable)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.mutedInk,
                            uncheckedTrackColor = colors.subtleSurface,
                            uncheckedBorderColor = colors.divider,
                        ),
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = colors.divider)

                // 2. Screen Control (AccessibilityService)
                PermissionStatusRow(
                    icon = Icons.Outlined.AccessibilityNew,
                    title = stringResource(R.string.screen_control_title),
                    subtitle = stringResource(
                        if (permissions.accessibilityEnabled) R.string.screen_control_enabled
                        else R.string.screen_control_disabled
                    ),
                    granted = permissions.accessibilityEnabled,
                    onClick = {
                        val accIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        runCatching { sheetContext.startActivity(accIntent) }
                            .onFailure {
                                runCatching { sheetContext.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                            }
                    },
                )

                HorizontalDivider(thickness = 1.dp, color = colors.divider)

                // 3. Display Over Other Apps permission
                PermissionStatusRow(
                    icon = Icons.Outlined.Layers,
                    title = stringResource(R.string.overlay_permission_title),
                    subtitle = stringResource(
                        if (permissions.overlayGranted) R.string.overlay_permission_enabled
                        else R.string.overlay_permission_disabled
                    ),
                    granted = permissions.overlayGranted,
                    onClick = {
                        val overlayIntent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${sheetContext.packageName}"),
                        )
                        runCatching { sheetContext.startActivity(overlayIntent) }
                    },
                )

                HorizontalDivider(thickness = 1.dp, color = colors.divider)

                // 4. Microphone (Live Voice)
                PermissionStatusRow(
                    icon = Icons.Outlined.Mic,
                    title = stringResource(R.string.mic_permission_title),
                    subtitle = stringResource(
                        if (permissions.micGranted) R.string.mic_permission_enabled
                        else R.string.mic_permission_disabled
                    ),
                    granted = permissions.micGranted,
                    onClick = {
                        if (!permissions.micGranted) {
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                )

                HorizontalDivider(thickness = 1.dp, color = colors.divider)

                // 5. Default digital assistant
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable {
                            val assistIntent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
                            runCatching { sheetContext.startActivity(assistIntent) }
                                .onFailure {
                                    runCatching { sheetContext.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                                }
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("settings_default_assistant_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Assistant,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.default_assistant_title),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.primaryInk,
                        )
                        Text(
                            text = stringResource(R.string.default_assistant_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedInk,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.mutedInk,
                        modifier = Modifier.size(20.dp),
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = colors.divider)

                // 6. Quick Settings Tile
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val sbm = sheetContext.getSystemService(StatusBarManager::class.java)
                                sbm?.requestAddTileService(
                                    ComponentName(sheetContext, UiAgentTileService::class.java),
                                    sheetContext.getString(R.string.app_name),
                                    AndroidIcon.createWithResource(sheetContext, R.drawable.ic_tile_assistant),
                                    sheetContext.mainExecutor,
                                ) { _ -> }
                            } else {
                                Toast.makeText(
                                    sheetContext,
                                    "Pull down Quick Settings, tap Edit, and drag UI Agent into your tiles.",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("settings_quick_tile_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GridView,
                        contentDescription = null,
                        tint = colors.primaryInk,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.quick_tile_title),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.primaryInk,
                        )
                        Text(
                            text = stringResource(R.string.quick_tile_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedInk,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.mutedInk,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.assistant_over_apps_tip),
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedInk,
            )

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.divider)

            // Agent Behavior settings
            SectionLabel(stringResource(R.string.agent_controls_section))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { onToggleConfirmSensitive(!confirmSensitiveActions) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.confirm_sensitive_title),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.primaryInk,
                        )
                        Text(
                            text = stringResource(R.string.confirm_sensitive_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedInk,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = confirmSensitiveActions,
                        onCheckedChange = onToggleConfirmSensitive,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.mutedInk,
                            uncheckedTrackColor = colors.subtleSurface,
                            uncheckedBorderColor = colors.divider,
                        ),
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = colors.divider)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.max_steps_title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.primaryInk,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(5, 10, 15).forEach { steps ->
                            val selected = maxAgentSteps == steps
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.settingsHighlightSurface else colors.subtleSurface)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) colors.accent else colors.divider,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onSelectMaxSteps(steps) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "$steps steps",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) colors.accent else colors.primaryInk,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.divider)

            // Recent Chats summary & quick switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.recent_chats_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.mutedInk,
                )
                TextButton(
                    onClick = onOpenRecentChats,
                    modifier = Modifier.testTag("settings_view_all_chats_button"),
                ) {
                    Text(
                        text = "View all (${threads.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
            ) {
                val previewThreads = threads.take(3)
                previewThreads.forEachIndexed { idx, thread ->
                    val count = thread.messages.count { it.sender != MessageSender.SYSTEM }
                    val isActive = thread.id == activeThreadId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable { onSelectThread(thread.id) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = null,
                            tint = if (isActive) colors.accent else colors.mutedInk,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = thread.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$count messages · ${thread.updatedAt}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedInk,
                            )
                        }
                        if (isActive) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.cd_active_thread),
                                tint = colors.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (idx < previewThreads.lastIndex) {
                        HorizontalDivider(thickness = 1.dp, color = colors.divider)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.subtleSurface)
                    .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
                    .clickable { onNewChat() }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("settings_new_chat_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = colors.primaryInk,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.new_chat_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primaryInk,
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.divider)

            // API Keys & Data controls
            SectionLabel(stringResource(R.string.api_keys_label))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { onOpenApiKeys() }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("settings_api_keys_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = null,
                        tint = colors.primaryInk,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Gemini API keys",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.primaryInk,
                        )
                        Text(
                            text = if (configuredKeyCount == 0) {
                                "No keys saved · tap to add"
                            } else {
                                "$configuredKeyCount of 4 encrypted keys saved"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedInk,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.mutedInk,
                        modifier = Modifier.size(20.dp),
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = colors.divider)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.model_selector_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.primaryInk,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        GeminiModelOption.entries.forEach { opt ->
                            val selected = modelOption == opt
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.settingsHighlightSurface else colors.subtleSurface)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) colors.accent else colors.divider,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onSelectModel(opt) }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) colors.accent else colors.primaryInk,
                                    )
                                    Text(
                                        text = opt.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.mutedInk,
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = colors.divider)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { confirmClear = true }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("settings_clear_chat_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = colors.mutedInk,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Clear current chat",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.primaryInk,
                        modifier = Modifier.weight(1f),
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = colors.divider)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { confirmDeleteAll = true }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("settings_delete_all_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = colors.danger,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Delete all chat history",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.danger,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = colors.sheetSurface,
            titleContentColor = colors.primaryInk,
            textContentColor = colors.mutedInk,
            title = { Text(stringResource(R.string.clear_chat_title), style = MaterialTheme.typography.titleMedium) },
            text = { Text(stringResource(R.string.clear_chat_message), style = MaterialTheme.typography.bodyMedium) },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.cancel), color = colors.mutedInk)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClearCurrentChat()
                    }
                ) {
                    Text(stringResource(R.string.clear), color = colors.danger)
                }
            },
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            containerColor = colors.sheetSurface,
            titleContentColor = colors.primaryInk,
            textContentColor = colors.mutedInk,
            title = { Text(stringResource(R.string.delete_all_title), style = MaterialTheme.typography.titleMedium) },
            text = { Text(stringResource(R.string.delete_all_message), style = MaterialTheme.typography.bodyMedium) },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) {
                    Text(stringResource(R.string.cancel), color = colors.mutedInk)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteAll = false
                        onDeleteAllHistory()
                    }
                ) {
                    Text(stringResource(R.string.delete), color = colors.danger)
                }
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = ChatTheme.colors.mutedInk,
        modifier = Modifier.padding(top = 16.dp, bottom = 10.dp),
    )
}

@Composable
private fun PermissionStatusRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit,
) {
    val colors = ChatTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) Color(0xFF10B981) else colors.primaryInk,
            modifier = Modifier.size(19.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.primaryInk,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedInk,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(
                    if (granted) Color(0x2610B981) else colors.subtleSurface
                )
                .border(
                    width = 1.dp,
                    color = if (granted) Color(0xFF10B981) else colors.divider,
                    shape = CircleShape,
                )
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = if (granted) "ON" else "Enable",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) Color(0xFF10B981) else colors.accent,
            )
        }
    }
}

@Composable
private fun ScoreMetricItem(label: String, value: String, highlighted: Boolean = false) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFeatureSettings = "tnum",
                fontSize = if (highlighted) 16.sp else 14.sp,
            ),
            color = if (highlighted) ChatTheme.colors.accent else ChatTheme.colors.primaryInk,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) ChatTheme.colors.primaryInk else ChatTheme.colors.mutedInk,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentChatsBottomSheet(
    threads: List<ChatThread>,
    activeThreadId: String,
    onDismiss: () -> Unit,
    onNewChat: () -> Unit,
    onSelectThread: (String) -> Unit,
    onDeleteThread: (String) -> Unit,
) {
    val colors = ChatTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.sheetSurface,
        contentColor = colors.primaryInk,
        dragHandle = { SheetDragHandle() },
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.recent_chats_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primaryInk,
                )
                Button(
                    onClick = onNewChat,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("recent_chats_new_button"),
                ) {
                    Text(
                        text = stringResource(R.string.new_chat_title),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colors.divider)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                threads.forEachIndexed { index, thread ->
                    val count = thread.messages.count { it.sender != MessageSender.SYSTEM }
                    val isActive = thread.id == activeThreadId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable { onSelectThread(thread.id) }
                            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                            .testTag("recent_thread_row_${thread.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = thread.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "$count messages · ${thread.updatedAt}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedInk,
                            )
                        }
                        if (isActive) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.cd_active_thread),
                                tint = colors.accent,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp)
                                    .size(20.dp),
                            )
                        }
                        if (threads.size > 1) {
                            IconButton(
                                onClick = { onDeleteThread(thread.id) },
                                modifier = Modifier.testTag("delete_thread_${thread.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = stringResource(R.string.cd_delete_thread),
                                    tint = colors.mutedInk,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    if (index < threads.lastIndex) {
                        HorizontalDivider(thickness = 1.dp, color = colors.divider)
                    }
                }
            }
        }
    }
}

@Composable
fun ApiKeysDialog(
    initialKeys: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    val colors = ChatTheme.colors
    val values = remember(initialKeys) {
        mutableStateListOf(
            initialKeys.getOrElse(0) { "" },
            initialKeys.getOrElse(1) { "" },
            initialKeys.getOrElse(2) { "" },
            initialKeys.getOrElse(3) { "" },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.sheetSurface,
        titleContentColor = colors.primaryInk,
        textContentColor = colors.mutedInk,
        title = {
            Text(
                text = stringResource(R.string.api_keys_dialog_title),
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.api_keys_dialog_message),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedInk,
                )
                (0 until 4).forEach { index ->
                    OutlinedTextField(
                        value = values[index],
                        onValueChange = { values[index] = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        placeholder = {
                            Text(
                                text = "Gemini API key ${index + 1} (optional)",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("api_key_input_${index + 1}"),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = colors.mutedInk)
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(values.toList()) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent,
                ),
                modifier = Modifier.testTag("save_api_keys_button"),
            ) {
                Text(stringResource(R.string.save))
            }
        },
    )
}

@Composable
fun NoteAttachmentDialog(
    onDismiss: () -> Unit,
    onAttach: (String) -> Unit,
) {
    val colors = ChatTheme.colors
    var noteText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.sheetSurface,
        titleContentColor = colors.primaryInk,
        textContentColor = colors.mutedInk,
        title = {
            Text(
                text = stringResource(R.string.note_dialog_title),
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.note_dialog_placeholder),
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("note_attachment_input"),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = colors.mutedInk)
            }
        },
        confirmButton = {
            Button(
                onClick = { onAttach(noteText.trim()) },
                enabled = noteText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent,
                ),
                modifier = Modifier.testTag("attach_note_confirm_button"),
            ) {
                Text(stringResource(R.string.attach))
            }
        },
    )
}
