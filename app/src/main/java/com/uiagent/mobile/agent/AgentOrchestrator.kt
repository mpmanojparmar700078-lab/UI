package com.uiagent.mobile.agent

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.uiagent.mobile.data.ChatRepository
import com.uiagent.mobile.model.ChatMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class AgentOutcome(
    val replyText: String,
    val actionLogs: List<ActionLogEntry>,
    val launchedExternalApp: Boolean = false,
    val needsUserConfirmation: Boolean = false,
)

class AgentOrchestrator(
    private val context: Context,
    private val repository: ChatRepository,
) {
    private val appContext = context.applicationContext
    val executor = DeviceActionExecutor(appContext)

    @Volatile
    private var cancelRequested = false

    fun requestCancel() {
        cancelRequested = true
    }

    fun getPermissionsStatus(bubbleRunning: Boolean): DevicePermissionsStatus {
        val micGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return DevicePermissionsStatus(
            accessibilityEnabled = AssistantAccessibilityService.isEnabled(appContext),
            overlayGranted = Settings.canDrawOverlays(appContext),
            micGranted = micGranted,
            notificationsGranted = notifGranted,
            floatingBubbleRunning = bubbleRunning,
        )
    }

    /**
     * Runs a user request either via the fast local intent router (for instant zero-latency simple commands)
     * or via the multi-step Gemini AI agent loop that can read & operate the active screen.
     */
    suspend fun runGoal(
        userGoal: String,
        history: List<ChatMessage>,
        includeScreenContext: Boolean,
        maxSteps: Int,
        confirmSensitiveActions: Boolean,
        onStatusUpdate: (stepText: String, stepNumber: Int, logs: List<ActionLogEntry>) -> Unit,
        onExternalHandoff: () -> Unit,
    ): AgentOutcome {
        cancelRequested = false
        val logs = mutableListOf<ActionLogEntry>()

        // 1. Instant local execution for unambiguous single-step phone commands
        tryFastLocalCommand(userGoal)?.let { (action, friendlyReply) ->
            onStatusUpdate("Executing: ${friendlyReply.take(40)}", 1, logs)
            val result = executor.execute(action)
            logs.add(
                ActionLogEntry(
                    id = UUID.randomUUID().toString(),
                    label = result.summary,
                    detail = result.detail,
                    success = result.success,
                )
            )
            if (result.launchesExternalApp) {
                onExternalHandoff()
            }
            val finalReply = if (result.success) friendlyReply else "${result.summary}. ${result.detail}".trim()
            return AgentOutcome(
                replyText = finalReply,
                actionLogs = logs.toList(),
                launchedExternalApp = result.launchesExternalApp,
            )
        }

        // 2. Full Gemini AI Planning & Autonomous Multi-Step Loop
        val installedApps = runCatching { executor.listInstalledApps() }.getOrDefault(emptyList())
        val appNamesList = installedApps.take(65).joinToString(", ") { it.label }
        val stepFeedback = mutableListOf<String>()
        var launchedExternal = false
        var handoffDone = false
        var lastReply = ""
        val safeMaxSteps = maxSteps.coerceIn(1, 15)

        for (step in 1..safeMaxSteps) {
            if (cancelRequested) {
                return AgentOutcome(
                    replyText = lastReply.ifBlank { "Task ruk gaya (stopped by you)." },
                    actionLogs = logs.toList(),
                    launchedExternalApp = launchedExternal,
                )
            }

            val accessService = AssistantAccessibilityService.instance
            val screenSnapshot = if (accessService != null && (includeScreenContext || step > 1)) {
                accessService.captureScreenState(maxNodes = 75)
            } else {
                null
            }

            onStatusUpdate(
                if (step == 1) "Thinking..." else "Step $step/$safeMaxSteps · Checking screen...",
                step,
                logs.toList(),
            )

            val runtimeContext = buildString {
                appendLine(executor.getDeviceContextSummary())
                if (appNamesList.isNotBlank()) {
                    appendLine("Installed apps: $appNamesList")
                }
                appendLine("Safety confirmation required for sensitive actions (sending messages/calls/deleting/payments): ${if (confirmSensitiveActions) "YES" else "NO"}")
                appendLine("Current step: $step of $safeMaxSteps")
                if (screenSnapshot != null) {
                    appendLine()
                    appendLine("CURRENT SCREEN STATE:")
                    appendLine(screenSnapshot.toPromptSummary(maxNodes = 70))
                } else if (includeScreenContext && accessService == null) {
                    appendLine("Screen content unavailable because Accessibility Screen Control is OFF.")
                }
                if (stepFeedback.isNotEmpty()) {
                    appendLine()
                    appendLine("PREVIOUS STEP RESULTS:")
                    stepFeedback.takeLast(8).forEach { appendLine("- $it") }
                }
            }.trim()

            val rawModelResponse = repository.askGeminiAgent(
                history = history,
                runtimeContext = runtimeContext,
            )

            val plan = AgentActionParser.parsePlan(rawModelResponse)
            if (plan.reply.isNotBlank()) {
                lastReply = plan.reply
            }

            // No actions -> pure conversational response or final reply
            if (plan.actions.isEmpty()) {
                return AgentOutcome(
                    replyText = lastReply.ifBlank { rawModelResponse },
                    actionLogs = logs.toList(),
                    launchedExternalApp = launchedExternal,
                )
            }

            var shouldContinueLoop = !plan.done
            var hitFailure = false

            for (action in plan.actions) {
                if (cancelRequested) break

                when (action) {
                    is AgentAction.Done -> {
                        if (action.reply.isNotBlank()) lastReply = action.reply
                        shouldContinueLoop = false
                        break
                    }
                    is AgentAction.AskUser -> {
                        logs.add(
                            ActionLogEntry(
                                id = UUID.randomUUID().toString(),
                                label = "Confirmation needed",
                                detail = action.question,
                                success = true,
                            )
                        )
                        return AgentOutcome(
                            replyText = action.question,
                            actionLogs = logs.toList(),
                            launchedExternalApp = launchedExternal,
                            needsUserConfirmation = true,
                        )
                    }
                    else -> {
                        val actionDesc = describeAction(action)
                        onStatusUpdate("Step $step · $actionDesc", step, logs.toList())

                        // If launching an external app or doing screen control, dismiss/minimize overlay so it doesn't block taps
                        if (!handoffDone && (action is AgentAction.OpenApp || action is AgentAction.YouTubeSearch ||
                                action is AgentAction.WebSearch || action is AgentAction.MapsSearch ||
                                action is AgentAction.OpenUrl || action is AgentAction.SendWhatsApp ||
                                action is AgentAction.SendSms || action is AgentAction.DialPhone ||
                                action is AgentAction.OpenSettings || action is AgentAction.Click ||
                                action is AgentAction.TypeText || action is AgentAction.Scroll ||
                                action is AgentAction.Swipe || action is AgentAction.GlobalAction)
                        ) {
                            handoffDone = true
                            onExternalHandoff()
                            if (action is AgentAction.Click || action is AgentAction.TypeText ||
                                action is AgentAction.Scroll || action is AgentAction.Swipe
                            ) {
                                delay(350L)
                            }
                        }

                        val result = executor.execute(action)
                        logs.add(
                            ActionLogEntry(
                                id = UUID.randomUUID().toString(),
                                label = result.summary,
                                detail = result.detail,
                                success = result.success,
                            )
                        )
                        stepFeedback.add("${actionDesc} => ${if (result.success) "OK" else "FAILED"}: ${result.summary}")
                        if (result.launchesExternalApp) {
                            launchedExternal = true
                            // Allow target app time to open before inspecting its UI
                            delay(1300L)
                        } else if (action is AgentAction.Click || action is AgentAction.TypeText ||
                            action is AgentAction.Scroll || action is AgentAction.Swipe ||
                            action is AgentAction.GlobalAction
                        ) {
                            delay(750L)
                        }
                        if (!result.success) {
                            hitFailure = true
                            if (result.summary.contains("Screen Control is disabled", ignoreCase = true)) {
                                shouldContinueLoop = false
                                lastReply = "Is app ke andar tap/type karne ke liye Settings mein jaakar **Screen Control (Accessibility)** ON karein. Tab main seedha screen ke upar se ye kaam kar dunga!"
                                break
                            }
                        }
                    }
                }
            }

            if (cancelRequested) {
                return AgentOutcome(
                    replyText = lastReply.ifBlank { "Task stopped." },
                    actionLogs = logs.toList(),
                    launchedExternalApp = launchedExternal,
                )
            }

            // If Gemini wants another turn and Accessibility is connected, continue loop!
            if (!shouldContinueLoop || (accessService == null && !hitFailure)) {
                return AgentOutcome(
                    replyText = lastReply.ifBlank {
                        logs.lastOrNull()?.label ?: "Ho gaya!"
                    },
                    actionLogs = logs.toList(),
                    launchedExternalApp = launchedExternal,
                )
            }

            // Brief pause before capturing next screen state
            delay(550L)
        }

        return AgentOutcome(
            replyText = lastReply.ifBlank { "Steps limit ($safeMaxSteps) tak kaam kar diya. Aage kuch aur karna hai?" },
            actionLogs = logs.toList(),
            launchedExternalApp = launchedExternal,
        )
    }

    private fun tryFastLocalCommand(rawText: String): Pair<AgentAction, String>? {
        val t = rawText.trim().lowercase()
        // Skip fast path if it looks like a multi-step command ("aur", "and", "karke", "search", "bhejo", "message", "type", "click", "play")
        val multiStepKeywords = listOf(" aur ", " and ", " then ", " karke ", " search ", " bhejo", " message ", " type ", " likho", " click ", " tap ", " play ", " chalao", " call ", " send ")
        if (multiStepKeywords.any { t.contains(it) }) return null

        // Flashlight / Torch
        if (t.matches(Regex(""".*(torch|flashlight|flash light).*(on|jalao|chalu|enable|start).*""")) ||
            t in setOf("torch on", "flashlight on", "torch", "flash on")
        ) {
            return AgentAction.SetTorch(true) to "Flashlight ON kar di!"
        }
        if (t.matches(Regex(""".*(torch|flashlight|flash light).*(off|band|bujhao|disable|stop).*""")) ||
            t in setOf("torch off", "flashlight off", "flash off")
        ) {
            return AgentAction.SetTorch(false) to "Flashlight OFF kar di!"
        }

        // Volume
        if (t in setOf("volume up", "volume badhao", "awaaz badhao", "sound badhao", "increase volume")) {
            return AgentAction.SetVolume("media", direction = "up") to "Volume badha diya!"
        }
        if (t in setOf("volume down", "volume kam karo", "awaaz kam karo", "sound kam karo", "decrease volume")) {
            return AgentAction.SetVolume("media", direction = "down") to "Volume kam kar diya!"
        }
        if (t in setOf("mute", "volume mute", "awaaz band karo", "silent karo", "mute volume")) {
            return AgentAction.SetVolume("media", direction = "mute") to "Media volume mute kar diya!"
        }

        // Global navigation (only if accessibility active)
        if (AssistantAccessibilityService.instance != null) {
            if (t in setOf("home", "go home", "home screen", "home jao", "home par jao")) {
                return AgentAction.GlobalAction("home") to "Home screen par aa gaye!"
            }
            if (t in setOf("back", "go back", "piche jao", "peeche jao", "back jao")) {
                return AgentAction.GlobalAction("back") to "Back kar diya!"
            }
            if (t in setOf("screenshot", "take screenshot", "screenshot lo", "ss lo")) {
                return AgentAction.GlobalAction("screenshot") to "Screenshot le liya!"
            }
            if (t in setOf("notifications", "open notifications", "notification kholo")) {
                return AgentAction.GlobalAction("notifications") to "Notifications panel khol diya!"
            }
            if (t in setOf("recents", "recent apps", "recent apps kholo")) {
                return AgentAction.GlobalAction("recents") to "Recent apps khol diye!"
            }
        }

        // Simple "open <app>" / "<app> kholo" / "<app> open karo"
        val openPrefix = Regex("""^(?:open|launch|start)\s+([a-z0-9 .]+)$""").matchEntire(t)
        val openSuffix = Regex("""^([a-z0-9 .]+?)\s+(?:kholo|khol do|open karo|open|chalu karo)$""").matchEntire(t)
        val appTarget = (openPrefix ?: openSuffix)?.groupValues?.getOrNull(1)?.trim()
        if (!appTarget.isNullOrBlank() && appTarget.length <= 24) {
            return when (appTarget) {
                "wifi", "wi-fi" -> AgentAction.OpenSettings("wifi") to "Wi-Fi settings khol di!"
                "bluetooth" -> AgentAction.OpenSettings("bluetooth") to "Bluetooth settings khol di!"
                "display", "brightness" -> AgentAction.OpenSettings("display") to "Display settings khol di!"
                "accessibility" -> AgentAction.OpenSettings("accessibility") to "Accessibility settings khol di!"
                "battery" -> AgentAction.OpenSettings("battery") to "Battery settings khol di!"
                else -> AgentAction.OpenApp(appTarget) to "${appTarget.replaceFirstChar { it.uppercase() }} open kar raha hoon!"
            }
        }

        // Battery info
        if (t in setOf("battery", "battery percentage", "battery kitni hai", "battery status", "charge kitna hai")) {
            val pct = executor.getBatteryPercent()
            if (pct >= 0) {
                return AgentAction.Done("Abhi phone ki battery $pct% hai.") to "Abhi phone ki battery $pct% hai."
            }
        }

        return null
    }

    private fun describeAction(action: AgentAction): String = when (action) {
        is AgentAction.OpenApp -> "Opening ${action.appName}..."
        is AgentAction.Click -> "Tapping ${action.text ?: action.contentDesc ?: action.index?.let { "#$it" } ?: "screen"}..."
        is AgentAction.LongClick -> "Long pressing..."
        is AgentAction.TypeText -> "Typing \"${action.text.take(25)}\"..."
        is AgentAction.Scroll -> "Scrolling ${action.direction}..."
        is AgentAction.Swipe -> "Swiping screen..."
        is AgentAction.GlobalAction -> "Running ${action.action}..."
        is AgentAction.Wait -> "Waiting..."
        is AgentAction.OpenUrl -> "Opening link..."
        is AgentAction.WebSearch -> "Searching \"${action.query.take(25)}\"..."
        is AgentAction.YouTubeSearch -> "Searching YouTube..."
        is AgentAction.MapsSearch -> "Opening Maps..."
        is AgentAction.DialPhone -> "Opening dialer..."
        is AgentAction.SendSms -> "Preparing SMS..."
        is AgentAction.SendWhatsApp -> "Opening WhatsApp..."
        is AgentAction.SetAlarm -> "Setting alarm..."
        is AgentAction.SetTimer -> "Setting timer..."
        is AgentAction.CreateCalendarEvent -> "Creating calendar event..."
        is AgentAction.OpenSettings -> "Opening ${action.section} settings..."
        is AgentAction.SetTorch -> if (action.enabled) "Turning torch ON..." else "Turning torch OFF..."
        is AgentAction.SetVolume -> "Adjusting volume..."
        is AgentAction.MediaControl -> "Media ${action.command}..."
        is AgentAction.ClipboardCopy -> "Copying text..."
        AgentAction.ReadScreen -> "Reading screen..."
        is AgentAction.AskUser -> "Asking you..."
        is AgentAction.Done -> "Finishing..."
    }

    companion object {
        private val _sharedStatus = MutableStateFlow(AgentRunStatus())
        val sharedStatus: StateFlow<AgentRunStatus> = _sharedStatus.asStateFlow()

        @Volatile
        private var activeStopHandler: (() -> Unit)? = null

        fun updateSharedStatus(status: AgentRunStatus) {
            _sharedStatus.value = status
        }

        fun registerStopHandler(handler: (() -> Unit)?) {
            activeStopHandler = handler
        }

        fun stopActiveTask() {
            activeStopHandler?.invoke()
        }
    }
}
