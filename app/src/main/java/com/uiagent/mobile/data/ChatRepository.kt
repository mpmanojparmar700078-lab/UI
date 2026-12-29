package com.uiagent.mobile.data

import android.content.Context
import com.uiagent.mobile.SecureStore
import com.uiagent.mobile.agent.ActionLogEntry
import com.uiagent.mobile.agent.GeminiModelOption
import com.uiagent.mobile.model.AttachmentType
import com.uiagent.mobile.model.ChatAttachment
import com.uiagent.mobile.model.ChatMessage
import com.uiagent.mobile.model.ChatThread
import com.uiagent.mobile.model.MessageRating
import com.uiagent.mobile.model.MessageSender
import com.uiagent.mobile.model.MessageStatus
import com.uiagent.mobile.model.VoiceLanguage
import com.uiagent.mobile.ui.theme.AppThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ParsedReply(
    val intro: String,
    val bullets: List<String>,
)

class ChatRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadThemeMode(): AppThemeMode =
        AppThemeMode.fromKey(prefs.getString(KEY_THEME, AppThemeMode.RAINBOW.storageKey))

    fun saveThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.storageKey).apply()
    }

    fun loadAutoSpeakReplies(): Boolean =
        prefs.getBoolean(KEY_AUTO_SPEAK, false)

    fun saveAutoSpeakReplies(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SPEAK, enabled).apply()
    }

    fun loadAutoSendVoice(): Boolean =
        prefs.getBoolean(KEY_AUTO_SEND_VOICE, true)

    fun saveAutoSendVoice(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SEND_VOICE, enabled).apply()
    }

    fun loadConfirmSensitiveActions(): Boolean =
        prefs.getBoolean(KEY_CONFIRM_SENSITIVE, true)

    fun saveConfirmSensitiveActions(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONFIRM_SENSITIVE, enabled).apply()
    }

    fun loadMaxAgentSteps(): Int =
        prefs.getInt(KEY_MAX_STEPS, 10).coerceIn(5, 15)

    fun saveMaxAgentSteps(steps: Int) {
        prefs.edit().putInt(KEY_MAX_STEPS, steps.coerceIn(5, 15)).apply()
    }

    fun loadModelOption(): GeminiModelOption =
        GeminiModelOption.fromId(prefs.getString(KEY_MODEL_ID, GeminiModelOption.FLASH_35_LITE.modelId))

    fun saveModelOption(option: GeminiModelOption) {
        prefs.edit().putString(KEY_MODEL_ID, option.modelId).apply()
    }

    fun loadVoiceLanguage(): VoiceLanguage =
        VoiceLanguage.fromKey(prefs.getString(KEY_VOICE_LANG, VoiceLanguage.AUTO.storageKey))

    fun saveVoiceLanguage(language: VoiceLanguage) {
        prefs.edit().putString(KEY_VOICE_LANG, language.storageKey).apply()
    }

    fun loadThreads(): List<ChatThread> {
        val raw = prefs.getString(KEY_THREADS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val messagesArray = obj.optJSONArray("messages") ?: JSONArray()
                    val messages = buildList {
                        for (j in 0 until messagesArray.length()) {
                            val m = messagesArray.getJSONObject(j)
                            val bulletsArr = m.optJSONArray("bullets") ?: JSONArray()
                            val bullets = buildList {
                                for (k in 0 until bulletsArr.length()) {
                                    add(bulletsArr.getString(k))
                                }
                            }
                            val logsArr = m.optJSONArray("actionLogs") ?: JSONArray()
                            val actionLogs = buildList {
                                for (k in 0 until logsArr.length()) {
                                    val lObj = logsArr.optJSONObject(k) ?: continue
                                    add(
                                        ActionLogEntry(
                                            id = lObj.optString("id", "$k"),
                                            label = lObj.optString("label", ""),
                                            detail = lObj.optString("detail", ""),
                                            success = lObj.optBoolean("success", true),
                                        )
                                    )
                                }
                            }
                            val attObj = m.optJSONObject("attachment")
                            val attachment = if (attObj != null) {
                                val type = runCatching {
                                    AttachmentType.valueOf(attObj.optString("type", "NOTE"))
                                }.getOrDefault(AttachmentType.NOTE)
                                ChatAttachment(
                                    type = type,
                                    label = attObj.optString("label", ""),
                                    detail = attObj.optString("detail", ""),
                                )
                            } else {
                                null
                            }
                            val sender = runCatching {
                                MessageSender.valueOf(m.optString("sender", "ASSISTANT"))
                            }.getOrDefault(MessageSender.ASSISTANT)
                            val status = runCatching {
                                MessageStatus.valueOf(m.optString("status", "SENT"))
                            }.getOrDefault(MessageStatus.SENT)
                            val rating = runCatching {
                                MessageRating.valueOf(m.optString("rating", "NONE"))
                            }.getOrDefault(MessageRating.NONE)
                            add(
                                ChatMessage(
                                    id = m.optString("id"),
                                    sender = sender,
                                    text = m.optString("text"),
                                    bullets = bullets,
                                    actionLogs = actionLogs,
                                    time = m.optString("time"),
                                    status = status,
                                    attachment = attachment,
                                    rating = rating,
                                )
                            )
                        }
                    }
                    add(
                        ChatThread(
                            id = obj.optString("id"),
                            title = obj.optString("title", "New Chat"),
                            updatedAt = obj.optString("updatedAt", ""),
                            dateLabel = obj.optString("dateLabel", ""),
                            messages = messages,
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveThreads(threads: List<ChatThread>) {
        val array = JSONArray()
        for (thread in threads) {
            val messagesArray = JSONArray()
            for (message in thread.messages) {
                val bulletsArr = JSONArray()
                message.bullets.forEach { bulletsArr.put(it) }
                val logsArr = JSONArray()
                message.actionLogs.forEach { entry ->
                    logsArr.put(
                        JSONObject()
                            .put("id", entry.id)
                            .put("label", entry.label)
                            .put("detail", entry.detail)
                            .put("success", entry.success)
                    )
                }
                val mObj = JSONObject()
                    .put("id", message.id)
                    .put("sender", message.sender.name)
                    .put("text", message.text)
                    .put("bullets", bulletsArr)
                    .put("actionLogs", logsArr)
                    .put("time", message.time)
                    .put("status", message.status.name)
                    .put("rating", message.rating.name)
                message.attachment?.let { att ->
                    mObj.put(
                        "attachment",
                        JSONObject()
                            .put("type", att.type.name)
                            .put("label", att.label)
                            .put("detail", att.detail)
                    )
                }
                messagesArray.put(mObj)
            }
            array.put(
                JSONObject()
                    .put("id", thread.id)
                    .put("title", thread.title)
                    .put("updatedAt", thread.updatedAt)
                    .put("dateLabel", thread.dateLabel)
                    .put("messages", messagesArray)
            )
        }
        prefs.edit().putString(KEY_THREADS, array.toString()).apply()
    }

    fun loadApiKeys(): List<String> = (1..4).map { SecureStore.load(context, it) }

    fun saveApiKeys(keys: List<String>) {
        (0 until 4).forEach { index ->
            val value = keys.getOrNull(index)?.trim().orEmpty()
            SecureStore.save(context, index + 1, value)
        }
    }

    fun configuredKeyCount(): Int = loadApiKeys().count { it.isNotBlank() }

    fun askGeminiAgent(history: List<ChatMessage>, runtimeContext: String): String {
        val keys = loadApiKeys().filter { it.isNotBlank() }
        if (keys.isEmpty()) {
            throw IllegalStateException("No Gemini API key configured.")
        }

        val contents = JSONArray()
        val recentHistory = history.takeLast(18)
        for (msg in recentHistory) {
            when (msg.sender) {
                MessageSender.USER -> {
                    val userText = buildString {
                        msg.attachment?.let { att ->
                            append("[Attached ${att.type.name.lowercase()}: ${att.label}")
                            if (att.detail.isNotBlank()) append(" — ${att.detail}")
                            append("]\n")
                        }
                        append(msg.text)
                    }.trim()
                    if (userText.isNotEmpty()) {
                        contents.put(
                            JSONObject()
                                .put("role", "user")
                                .put("parts", JSONArray().put(JSONObject().put("text", userText)))
                        )
                    }
                }
                MessageSender.ASSISTANT -> {
                    val assistantText = buildString {
                        if (msg.text.isNotBlank()) append(msg.text)
                        if (msg.bullets.isNotEmpty()) {
                            if (isNotEmpty()) append("\n")
                            msg.bullets.forEach { append("- ").append(it).append("\n") }
                        }
                        if (msg.actionLogs.isNotEmpty()) {
                            append("\n[Actions executed: ")
                            append(msg.actionLogs.joinToString("; ") { it.label })
                            append("]")
                        }
                    }.trim()
                    if (assistantText.isNotEmpty()) {
                        contents.put(
                            JSONObject()
                                .put("role", "model")
                                .put("parts", JSONArray().put(JSONObject().put("text", assistantText)))
                        )
                    }
                }
                MessageSender.SYSTEM -> Unit
            }
        }

        // Attach live device & screen state right onto the prompt turn
        if (runtimeContext.isNotBlank()) {
            contents.put(
                JSONObject()
                    .put("role", "user")
                    .put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put("text", "[LIVE DEVICE CONTEXT]\n$runtimeContext")
                        )
                    )
            )
        }

        val body = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", AGENT_SYSTEM_INSTRUCTION))
                )
            )
            .put("contents", contents)
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.35)
                    .put("maxOutputTokens", 2048)
                    .put("responseMimeType", "application/json")
            )

        val preferred = loadModelOption()
        val candidateModels = listOf(
            preferred.modelId,
            GeminiModelOption.FLASH_25.modelId,
            GeminiModelOption.FLASH_20.modelId,
        ).distinct()

        var lastError = "No Gemini API key worked"
        for (modelId in candidateModels) {
            for (key in keys) {
                var connection: HttpURLConnection? = null
                try {
                    val endpoint =
                        "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent"
                    connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 20000
                        readTimeout = 90000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("x-goog-api-key", key)
                    }
                    connection.outputStream.use {
                        it.write(body.toString().toByteArray(Charsets.UTF_8))
                    }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (status !in 200..299) {
                        lastError = "Gemini ($modelId) HTTP $status: ${raw.take(220)}"
                        // If model itself is missing/unsupported, break inner loop to try fallback model
                        if (status == 404) break
                        continue
                    }
                    val response = JSONObject(raw)
                    return response.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")
                        .trim()
                } catch (error: Exception) {
                    lastError = error.message ?: error.javaClass.simpleName
                } finally {
                    connection?.disconnect()
                }
            }
        }
        throw IllegalStateException(lastError)
    }

    companion object {
        private const val PREFS_NAME = "chat_store_prefs"
        private const val KEY_THREADS = "threads_json"
        private const val KEY_THEME = "theme_mode_v2"
        private const val KEY_AUTO_SPEAK = "auto_speak_replies"
        private const val KEY_AUTO_SEND_VOICE = "auto_send_voice"
        private const val KEY_CONFIRM_SENSITIVE = "confirm_sensitive_actions"
        private const val KEY_MAX_STEPS = "max_agent_steps"
        private const val KEY_MODEL_ID = "gemini_model_id"
        private const val KEY_VOICE_LANG = "voice_language"

        private val AGENT_SYSTEM_INSTRUCTION = """
You are UI Agent, a powerful personal AI mobile assistant like Gemini Assistant and Siri.
You understand Roman Hinglish, Hindi, and English seamlessly. Reply naturally, briefly, and helpfully in the same language style the user used.

Unlike a chat-only bot, you CAN operate the user's Android phone using structured JSON actions!
ALWAYS respond with ONLY a valid JSON object matching this exact schema:
{
  "thought": "brief internal reasoning",
  "reply": "short friendly reply shown/spoken to the user",
  "actions": [ ...optional list of action objects... ],
  "done": true
}

AVAILABLE ACTIONS:
1. {"type":"open_app", "app_name":"YouTube", "package_name":"optional"}
2. {"type":"youtube_search", "query":"lofi music"}
3. {"type":"web_search", "query":"weather today"}
4. {"type":"maps_search", "query":"nearest cafe"}
5. {"type":"open_url", "url":"https://example.com"}
6. {"type":"click", "index": 12}  (OR "text":"...", "desc":"...", "view_id":"...", "x":500, "y":900)
7. {"type":"long_click", "text":"...", "x":500, "y":900}
8. {"type":"type", "text":"hello", "target":"search", "clear_first":true, "submit":true}
9. {"type":"scroll", "direction":"down|up|left|right"}
10. {"type":"swipe", "start_x":540, "start_y":1500, "end_x":540, "end_y":500, "duration_ms":350}
11. {"type":"global_action", "action":"back|home|recents|notifications|quick_settings|screenshot|lock_screen|power_dialog"}
12. {"type":"wait", "duration_ms":1000}
13. {"type":"dial", "number":"9876543210", "call_directly":false}
14. {"type":"send_sms", "number":"9876543210", "message":"Hi"}
15. {"type":"send_whatsapp", "phone":"919876543210", "message":"Hi"}  (phone optional)
16. {"type":"set_alarm", "hour":7, "minute":30, "label":"Wake up"}
17. {"type":"set_timer", "seconds":300, "label":"Tea"}
18. {"type":"calendar_event", "title":"Meeting", "description":"optional"}
19. {"type":"open_settings", "section":"wifi|bluetooth|display|sound|battery|location|apps|accessibility|overlay|assistant|airplane|data|settings"}
20. {"type":"torch", "enabled":true}
21. {"type":"volume", "stream":"media|ring|alarm|notification", "level_percent":50, "direction":"up|down|mute"}
22. {"type":"media", "command":"play|pause|toggle|next|previous"}
23. {"type":"copy", "text":"copied text"}
24. {"type":"read_screen"}
25. {"type":"ask_user", "question":"Kya main ye message bhej doon?"}
26. {"type":"done", "reply":"Final answer"}

RULES:
- For pure questions / chat / explanations / screen summarization: set "actions": [] and "done": true, and give a clear helpful "reply" (use "- " bullet lines if listing items).
- For multi-step app tasks (e.g. open YouTube, search, and play the first video): emit the first action(s) with "done": false so you get the updated screen snapshot on the next step!
- Prefer element "index" from CURRENT SCREEN STATE when clicking buttons/results.
- Use "read_screen" if the user asks what's on their screen ("screen par kya hai", "summarize this screen").
- If Safety confirmation is YES, use "ask_user" before sending irreversible WhatsApp/SMS messages, placing direct phone calls, making payments, or deleting/uninstalling anything. (Opening a pre-filled draft or dialer is safe.)
- If ScreenControl(Accessibility) is OFF and the task requires clicking/typing inside another app, do the app-opening step if possible and politely tell the user to enable Screen Control in Settings → Accessibility.
- Never output markdown fences around JSON. Return clean raw JSON only.
        """.trimIndent()

        private val BULLET_REGEX = Regex("""^(?:[-*•]|\d+\.)\s+(.+)$""")

        fun parseReply(rawText: String): ParsedReply {
            val lines = rawText.lines()
            val introLines = mutableListOf<String>()
            val bullets = mutableListOf<String>()
            var seenBullet = false

            for (line in lines) {
                val trimmed = line.trim()
                val match = BULLET_REGEX.matchEntire(trimmed)
                if (match != null) {
                    seenBullet = true
                    bullets.add(match.groupValues[1].trim().replace("**", ""))
                } else if (!seenBullet) {
                    introLines.add(line)
                } else if (trimmed.isNotEmpty() && bullets.isNotEmpty()) {
                    bullets[bullets.lastIndex] = "${bullets.last()} ${trimmed.replace("**", "")}"
                }
            }

            val intro = introLines.joinToString("\n").trim().replace("**", "")
            return if (bullets.size >= 2) {
                ParsedReply(intro = intro, bullets = bullets)
            } else {
                ParsedReply(intro = rawText.trim().replace("**", ""), bullets = emptyList())
            }
        }
    }
}
