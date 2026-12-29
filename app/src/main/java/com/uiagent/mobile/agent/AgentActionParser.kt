package com.uiagent.mobile.agent

import org.json.JSONArray
import org.json.JSONObject

object AgentActionParser {

    fun parsePlan(rawText: String): AgentPlanResponse {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            return AgentPlanResponse(reply = "Sorry, koi response nahi aaya.", done = true)
        }

        val jsonCandidate = extractJsonObject(trimmed)
        if (jsonCandidate != null) {
            runCatching {
                val obj = JSONObject(jsonCandidate)
                val thought = obj.optString("thought", "").trim()
                val reply = obj.optString("reply", "").trim()
                val done = if (obj.has("done")) obj.optBoolean("done", true) else true
                val actionsArr = obj.optJSONArray("actions") ?: JSONArray()
                val actions = buildList {
                    for (i in 0 until actionsArr.length()) {
                        val item = actionsArr.optJSONObject(i) ?: continue
                        parseSingleAction(item)?.let { add(it) }
                    }
                }
                if (reply.isNotBlank() || actions.isNotEmpty()) {
                    return AgentPlanResponse(
                        thought = thought,
                        reply = reply,
                        actions = actions,
                        done = done || actions.isEmpty(),
                    )
                }
            }
        }

        // Plain conversational fallback (if Gemini responded naturally without JSON)
        return AgentPlanResponse(
            reply = trimmed,
            actions = emptyList(),
            done = true,
        )
    }

    private fun extractJsonObject(text: String): String? {
        // 1. Check fenced ```json ... ``` block
        val fenceRegex = Regex("```(?:json)?\\s*(\\{[\\s\\S]*?\\})\\s*```", RegexOption.IGNORE_CASE)
        fenceRegex.find(text)?.groupValues?.getOrNull(1)?.let { return it }

        // 2. Direct JSON object
        if (text.startsWith("{") && text.endsWith("}")) return text

        // 3. First balanced { ... } substring
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1)
        }
        return null
    }

    private fun parseSingleAction(obj: JSONObject): AgentAction? {
        val type = obj.optString("type", "").trim().lowercase()
        return when (type) {
            "open_app", "launch_app" -> {
                val appName = obj.optString("app_name", obj.optString("app", obj.optString("name", ""))).trim()
                val pkg = obj.optString("package_name", obj.optString("package", "")).trim().ifBlank { null }
                if (appName.isNotBlank() || pkg != null) AgentAction.OpenApp(appName.ifBlank { pkg.orEmpty() }, pkg) else null
            }

            "click", "tap" -> AgentAction.Click(
                text = obj.optString("text", "").trim().ifBlank { null },
                contentDesc = obj.optString("desc", obj.optString("content_desc", "")).trim().ifBlank { null },
                viewId = obj.optString("view_id", obj.optString("id", "")).trim().ifBlank { null },
                index = if (obj.has("index") && !obj.isNull("index")) obj.optInt("index") else null,
                x = if (obj.has("x") && !obj.isNull("x")) obj.optInt("x") else null,
                y = if (obj.has("y") && !obj.isNull("y")) obj.optInt("y") else null,
            )

            "long_click", "long_press" -> AgentAction.LongClick(
                text = obj.optString("text", "").trim().ifBlank { null },
                contentDesc = obj.optString("desc", obj.optString("content_desc", "")).trim().ifBlank { null },
                x = if (obj.has("x") && !obj.isNull("x")) obj.optInt("x") else null,
                y = if (obj.has("y") && !obj.isNull("y")) obj.optInt("y") else null,
            )

            "type", "type_text", "input" -> {
                val text = obj.optString("text", "").trim()
                if (text.isEmpty()) return null
                AgentAction.TypeText(
                    text = text,
                    target = obj.optString("target", "").trim().ifBlank { null },
                    clearFirst = obj.optBoolean("clear_first", true),
                    submit = obj.optBoolean("submit", false),
                )
            }

            "scroll" -> AgentAction.Scroll(obj.optString("direction", "down").trim().lowercase())

            "swipe" -> AgentAction.Swipe(
                startX = obj.optInt("start_x", 540),
                startY = obj.optInt("start_y", 1500),
                endX = obj.optInt("end_x", 540),
                endY = obj.optInt("end_y", 600),
                durationMs = obj.optLong("duration_ms", 350L),
            )

            "global_action", "system_action" -> {
                val act = obj.optString("action", "").trim()
                if (act.isNotBlank()) AgentAction.GlobalAction(act) else null
            }

            "back" -> AgentAction.GlobalAction("back")
            "home" -> AgentAction.GlobalAction("home")
            "recents" -> AgentAction.GlobalAction("recents")
            "screenshot" -> AgentAction.GlobalAction("screenshot")
            "notifications" -> AgentAction.GlobalAction("notifications")
            "quick_settings" -> AgentAction.GlobalAction("quick_settings")
            "lock_screen" -> AgentAction.GlobalAction("lock_screen")

            "wait", "sleep" -> AgentAction.Wait(obj.optLong("duration_ms", obj.optLong("ms", 1000L)))

            "open_url", "browse" -> {
                val url = obj.optString("url", "").trim()
                if (url.isNotBlank()) AgentAction.OpenUrl(url) else null
            }

            "web_search", "search" -> {
                val q = obj.optString("query", obj.optString("q", "")).trim()
                if (q.isNotBlank()) AgentAction.WebSearch(q) else null
            }

            "youtube_search", "play_youtube" -> {
                val q = obj.optString("query", obj.optString("q", "")).trim()
                if (q.isNotBlank()) AgentAction.YouTubeSearch(q) else null
            }

            "maps_search", "navigate" -> {
                val q = obj.optString("query", obj.optString("destination", "")).trim()
                if (q.isNotBlank()) AgentAction.MapsSearch(q) else null
            }

            "dial", "call", "dial_phone" -> {
                val number = obj.optString("number", obj.optString("phone", "")).trim()
                if (number.isNotBlank()) {
                    AgentAction.DialPhone(number, obj.optBoolean("call_directly", false))
                } else null
            }

            "send_sms", "sms" -> {
                val number = obj.optString("number", obj.optString("phone", "")).trim()
                val msg = obj.optString("message", obj.optString("text", "")).trim()
                AgentAction.SendSms(number, msg)
            }

            "send_whatsapp", "whatsapp" -> {
                val phone = obj.optString("phone", obj.optString("number", "")).trim().ifBlank { null }
                val msg = obj.optString("message", obj.optString("text", "")).trim()
                AgentAction.SendWhatsApp(phone, msg)
            }

            "set_alarm", "alarm" -> AgentAction.SetAlarm(
                hour = obj.optInt("hour", 7),
                minute = obj.optInt("minute", 0),
                label = obj.optString("label", "").trim().ifBlank { null },
            )

            "set_timer", "timer" -> AgentAction.SetTimer(
                seconds = obj.optInt("seconds", obj.optInt("minutes", 1) * 60),
                label = obj.optString("label", "").trim().ifBlank { null },
            )

            "calendar_event", "create_event" -> {
                val title = obj.optString("title", "").trim()
                if (title.isNotBlank()) {
                    AgentAction.CreateCalendarEvent(
                        title = title,
                        description = obj.optString("description", "").trim().ifBlank { null },
                        startMillis = if (obj.has("start_millis")) obj.optLong("start_millis") else null,
                    )
                } else null
            }

            "open_settings", "settings" ->
                AgentAction.OpenSettings(obj.optString("section", "settings").trim())

            "torch", "flashlight", "set_torch" ->
                AgentAction.SetTorch(obj.optBoolean("enabled", true))

            "volume", "set_volume" -> AgentAction.SetVolume(
                stream = obj.optString("stream", "media").trim(),
                levelPercent = if (obj.has("level_percent") && !obj.isNull("level_percent")) obj.optInt("level_percent") else null,
                direction = obj.optString("direction", "").trim().ifBlank { null },
            )

            "media", "media_control" ->
                AgentAction.MediaControl(obj.optString("command", "toggle").trim())

            "copy", "clipboard_copy" -> {
                val t = obj.optString("text", "").trim()
                if (t.isNotBlank()) AgentAction.ClipboardCopy(t) else null
            }

            "read_screen" -> AgentAction.ReadScreen

            "ask_user", "confirm" -> {
                val q = obj.optString("question", obj.optString("message", "")).trim()
                if (q.isNotBlank()) AgentAction.AskUser(q) else null
            }

            "done" -> AgentAction.Done(obj.optString("reply", "Done!").trim())

            else -> null
        }
    }
}
