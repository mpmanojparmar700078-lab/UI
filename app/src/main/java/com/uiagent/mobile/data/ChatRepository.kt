package com.uiagent.mobile.data

import android.content.Context
import com.uiagent.mobile.SecureStore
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
                val mObj = JSONObject()
                    .put("id", message.id)
                    .put("sender", message.sender.name)
                    .put("text", message.text)
                    .put("bullets", bulletsArr)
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

    fun askGemini(history: List<ChatMessage>): String {
        val keys = loadApiKeys().filter { it.isNotBlank() }
        if (keys.isEmpty()) {
            throw IllegalStateException("No Gemini API key configured.")
        }

        val contents = JSONArray()
        for (msg in history) {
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

        val body = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", SYSTEM_INSTRUCTION))
                )
            )
            .put("contents", contents)
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.6)
                    .put("maxOutputTokens", 4096)
            )

        var lastError = "No Gemini API key worked"
        for (key in keys) {
            var connection: HttpURLConnection? = null
            try {
                val endpoint =
                    "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent"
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
                    lastError = "Gemini HTTP $status: ${raw.take(250)}"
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
        throw IllegalStateException(lastError)
    }

    companion object {
        private const val PREFS_NAME = "chat_store_prefs"
        private const val KEY_THREADS = "threads_json"
        private const val KEY_THEME = "theme_mode_v2"
        private const val KEY_AUTO_SPEAK = "auto_speak_replies"
        private const val KEY_VOICE_LANG = "voice_language"
        private const val MODEL_NAME = "gemini-3.5-flash-lite"
        private const val SYSTEM_INSTRUCTION =
            "You are UI Agent, a friendly conversational AI assistant. Understand Roman Hinglish, Hindi and English. Reply naturally and concisely. You are chat-only: you cannot access files, folders, shell, apps, contacts, location, microphone, camera or control the device. Never claim to perform actions outside chat. Do not output tool calls or JSON actions."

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
