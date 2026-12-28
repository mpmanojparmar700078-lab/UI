package com.uiagent.mobile

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Typeface
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val conversation = JSONArray()
    private lateinit var chatText: TextView
    private lateinit var messageInput: EditText
    private lateinit var sendButton: Button
    private lateinit var scroll: ScrollView
    private val model = "gemini-3.5-flash-lite"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildChatScreen()
        appendMessage("UI Agent", "Namaste! Main sirf chat assistant hoon. Koi file, shell ya device-control access enabled nahi hai.")
        if ((1..4).none { SecureStore.load(this, it).isNotBlank() }) showApiSettings()
    }

    private fun buildChatScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 14)
            setBackgroundColor(0xFFF6F7FB.toInt())
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "UI Agent"
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF182230.toInt())
        }
        val settings = Button(this).apply {
            text = "API Keys"
            setOnClickListener { showApiSettings() }
        }
        top.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(settings)
        chatText = TextView(this).apply {
            textSize = 15f
            setTextColor(0xFF202939.toInt())
            setPadding(12, 12, 12, 12)
        }
        scroll = ScrollView(this).apply {
            addView(chatText)
            isFillViewport = true
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        messageInput = EditText(this).apply {
            hint = "Message likhein..."
            minLines = 2
            maxLines = 5
            setPadding(12, 8, 12, 8)
        }
        sendButton = Button(this).apply {
            text = "Send"
            setOnClickListener { sendMessage() }
        }
        root.addView(top)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            topMargin = 10
            bottomMargin = 10
        })
        root.addView(messageInput, LinearLayout.LayoutParams(-1, -2))
        root.addView(sendButton)
        setContentView(root)
    }

    private fun appendMessage(sender: String, message: String) {
        chatText.append("\n\n$sender\n$message")
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun showApiSettings() {
        val fields = (1..4).map { index ->
            EditText(this).apply {
                hint = "Gemini API key $index (optional)"
                inputType = 129
                setText(SecureStore.load(this@MainActivity, index))
            }
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 4, 18, 4)
            fields.forEach { addView(it) }
        }
        AlertDialog.Builder(this)
            .setTitle("Gemini API keys")
            .setMessage("Keys is phone par encrypted save hongi. Kam se kam ek key add karein.")
            .setView(panel)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                fields.forEachIndexed { index, field -> SecureStore.save(this, index + 1, field.text.toString().trim()) }
                appendMessage("System", "API key settings save ho gayi.")
            }.show()
    }

    private fun sendMessage() {
        val text = messageInput.text.toString().trim()
        if (text.isEmpty()) return
        if ((1..4).none { SecureStore.load(this, it).isNotBlank() }) {
            showApiSettings()
            return
        }
        messageInput.setText("")
        appendMessage("You", text)
        conversation.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", text))))
        sendButton.isEnabled = false
        sendButton.text = "..."
        executor.execute {
            try {
                val answer = askGemini()
                runOnUiThread {
                    appendMessage("UI Agent", answer)
                    conversation.put(JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", answer))))
                    sendButton.isEnabled = true
                    sendButton.text = "Send"
                }
            } catch (error: Exception) {
                runOnUiThread {
                    appendMessage("Error", error.message ?: "Request failed")
                    sendButton.isEnabled = true
                    sendButton.text = "Send"
                }
            }
        }
    }

    private fun askGemini(): String {
        val keys = (1..4).map { SecureStore.load(this, it) }.filter { it.isNotBlank() }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put(
                "text",
                "You are UI Agent, a friendly conversational AI assistant. Understand Roman Hinglish, Hindi and English. Reply naturally and concisely. You are chat-only: you cannot access files, folders, shell, apps, contacts, location, microphone, camera or control the device. Never claim to perform actions outside chat. Do not output tool calls or JSON actions."
            ))))
            .put("contents", conversation)
            .put("generationConfig", JSONObject().put("temperature", 0.6).put("maxOutputTokens", 4096))
        var lastError = "No Gemini API key worked"
        for (key in keys) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 90000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-goog-api-key", key)
                }
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val raw = stream.bufferedReader().use { it.readText() }
                if (status !in 200..299) {
                    lastError = "Gemini HTTP $status: " + raw.take(250)
                    continue
                }
                val response = JSONObject(raw)
                return response.getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
            } catch (error: Exception) {
                lastError = error.message ?: error.javaClass.simpleName
            } finally {
                connection?.disconnect()
            }
        }
        throw IllegalStateException(lastError)
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
