package com.uiagent.mobile.agent

import androidx.compose.runtime.Immutable

@Immutable
data class ActionLogEntry(
    val id: String,
    val label: String,
    val detail: String = "",
    val success: Boolean = true,
)

@Immutable
data class UiNodeInfo(
    val index: Int,
    val text: String,
    val contentDesc: String,
    val viewId: String,
    val className: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val centerX: Int,
    val centerY: Int,
    val boundsLabel: String,
) {
    fun toPromptLine(): String = buildString {
        append("[").append(index).append("] ")
        append(className.substringAfterLast('.'))
        if (text.isNotBlank()) append(" text=\"").append(text.replace("\n", " ").take(80)).append("\"")
        if (contentDesc.isNotBlank()) append(" desc=\"").append(contentDesc.replace("\n", " ").take(60)).append("\"")
        if (viewId.isNotBlank()) append(" id=\"").append(viewId.substringAfterLast("/").take(40)).append("\"")
        val flags = buildList {
            if (clickable) add("click")
            if (editable) add("edit")
            if (scrollable) add("scroll")
        }
        if (flags.isNotEmpty()) append(" (").append(flags.joinToString(",")).append(")")
        append(" @").append(centerX).append(",").append(centerY)
    }
}

@Immutable
data class ScreenSnapshot(
    val packageName: String,
    val appLabel: String,
    val widthPx: Int,
    val heightPx: Int,
    val nodes: List<UiNodeInfo>,
    val timestampMs: Long = System.currentTimeMillis(),
) {
    fun toPromptSummary(maxNodes: Int = 70): String {
        if (nodes.isEmpty()) {
            return "Foreground app: $appLabel ($packageName) | Screen: ${widthPx}x${heightPx} | No interactive UI elements detected."
        }
        return buildString {
            appendLine("Foreground app: $appLabel ($packageName) | Screen: ${widthPx}x${heightPx}")
            appendLine("Visible elements (${minOf(nodes.size, maxNodes)} of ${nodes.size}):")
            nodes.take(maxNodes).forEach { node ->
                appendLine(node.toPromptLine())
            }
        }.trim()
    }
}

@Immutable
data class ActionResult(
    val success: Boolean,
    val summary: String,
    val detail: String = "",
    val launchesExternalApp: Boolean = false,
)

@Immutable
data class DevicePermissionsStatus(
    val accessibilityEnabled: Boolean = false,
    val overlayGranted: Boolean = false,
    val micGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val floatingBubbleRunning: Boolean = false,
)

@Immutable
data class AgentRunStatus(
    val isRunning: Boolean = false,
    val goal: String = "",
    val currentStepText: String = "",
    val stepNumber: Int = 0,
    val maxSteps: Int = 10,
    val logs: List<ActionLogEntry> = emptyList(),
)

sealed interface AgentAction {
    data class OpenApp(val appName: String, val packageName: String? = null) : AgentAction
    data class Click(
        val text: String? = null,
        val contentDesc: String? = null,
        val viewId: String? = null,
        val index: Int? = null,
        val x: Int? = null,
        val y: Int? = null,
    ) : AgentAction

    data class LongClick(
        val text: String? = null,
        val contentDesc: String? = null,
        val x: Int? = null,
        val y: Int? = null,
    ) : AgentAction

    data class TypeText(
        val text: String,
        val target: String? = null,
        val clearFirst: Boolean = true,
        val submit: Boolean = false,
    ) : AgentAction

    data class Scroll(val direction: String) : AgentAction
    data class Swipe(
        val startX: Int,
        val startY: Int,
        val endX: Int,
        val endY: Int,
        val durationMs: Long = 350L,
    ) : AgentAction

    data class GlobalAction(val action: String) : AgentAction
    data class Wait(val durationMs: Long = 1000L) : AgentAction
    data class OpenUrl(val url: String) : AgentAction
    data class WebSearch(val query: String) : AgentAction
    data class YouTubeSearch(val query: String) : AgentAction
    data class MapsSearch(val query: String) : AgentAction
    data class DialPhone(val number: String, val callDirectly: Boolean = false) : AgentAction
    data class SendSms(val number: String, val message: String) : AgentAction
    data class SendWhatsApp(val phone: String? = null, val message: String) : AgentAction
    data class SetAlarm(val hour: Int, val minute: Int, val label: String? = null) : AgentAction
    data class SetTimer(val seconds: Int, val label: String? = null) : AgentAction
    data class CreateCalendarEvent(
        val title: String,
        val description: String? = null,
        val startMillis: Long? = null,
    ) : AgentAction

    data class OpenSettings(val section: String) : AgentAction
    data class SetTorch(val enabled: Boolean) : AgentAction
    data class SetVolume(
        val stream: String = "media",
        val levelPercent: Int? = null,
        val direction: String? = null,
    ) : AgentAction

    data class MediaControl(val command: String) : AgentAction
    data class ClipboardCopy(val text: String) : AgentAction
    data object ReadScreen : AgentAction
    data class AskUser(val question: String) : AgentAction
    data class Done(val reply: String) : AgentAction
}

data class AgentPlanResponse(
    val thought: String = "",
    val reply: String = "",
    val actions: List<AgentAction> = emptyList(),
    val done: Boolean = true,
)

enum class GeminiModelOption(val modelId: String, val label: String, val subtitle: String) {
    FLASH_35_LITE("gemini-3.5-flash-lite", "Gemini 3.5 Flash Lite", "Default · Fast & balanced"),
    FLASH_25("gemini-2.5-flash", "Gemini 2.5 Flash", "Stronger multi-step reasoning"),
    FLASH_20("gemini-2.0-flash", "Gemini 2.0 Flash", "Reliable fallback model");

    companion object {
        fun fromId(id: String?): GeminiModelOption =
            entries.firstOrNull { it.modelId == id } ?: FLASH_35_LITE
    }
}
