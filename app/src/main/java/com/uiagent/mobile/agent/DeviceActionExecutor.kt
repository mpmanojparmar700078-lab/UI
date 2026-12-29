package com.uiagent.mobile.agent

import android.Manifest
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceActionExecutor(private val context: Context) {

    private val appContext = context.applicationContext
    private var torchEnabledState = false

    data class InstalledApp(val label: String, val packageName: String)

    fun listInstalledApps(): List<InstalledApp> {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == appContext.packageName) return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isBlank()) null else InstalledApp(label = label, packageName = pkg)
        }.distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun getDeviceContextSummary(): String {
        val time = SimpleDateFormat("EEE, d MMM yyyy h:mm a", Locale.getDefault()).format(Date())
        val battery = getBatteryPercent()
        val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val mediaVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val mediaMax = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val mediaPct = (mediaVol * 100) / mediaMax
        val accessEnabled = AssistantAccessibilityService.isEnabled(appContext)
        val overlayGranted = Settings.canDrawOverlays(appContext)
        return "Time: $time | Battery: ${if (battery >= 0) "$battery%" else "unknown"} | Media volume: $mediaPct% | ScreenControl(Accessibility): ${if (accessEnabled) "ON" else "OFF"} | OverlayPermission: ${if (overlayGranted) "ON" else "OFF"}"
    }

    fun getBatteryPercent(): Int {
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return -1
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return -1
        return (level * 100) / scale
    }

    suspend fun execute(action: AgentAction): ActionResult = when (action) {
        is AgentAction.OpenApp -> openApp(action.appName, action.packageName)
        is AgentAction.Click -> requireAccessibility {
            it.clickTarget(action.text, action.contentDesc, action.viewId, action.index, action.x, action.y)
        }
        is AgentAction.LongClick -> requireAccessibility {
            it.longClickTarget(action.text, action.contentDesc, action.x, action.y)
        }
        is AgentAction.TypeText -> requireAccessibility {
            it.typeText(action.text, action.target, action.clearFirst, action.submit)
        }
        is AgentAction.Scroll -> requireAccessibility { it.scroll(action.direction) }
        is AgentAction.Swipe -> requireAccessibility {
            it.swipe(action.startX, action.startY, action.endX, action.endY, action.durationMs)
        }
        is AgentAction.GlobalAction -> requireAccessibility { it.performGlobal(action.action) }
        is AgentAction.Wait -> {
            val ms = action.durationMs.coerceIn(200L, 6000L)
            delay(ms)
            ActionResult(true, "Waited ${ms / 1000.0}s")
        }
        is AgentAction.OpenUrl -> openUrl(action.url)
        is AgentAction.WebSearch -> webSearch(action.query)
        is AgentAction.YouTubeSearch -> youtubeSearch(action.query)
        is AgentAction.MapsSearch -> mapsSearch(action.query)
        is AgentAction.DialPhone -> dialPhone(action.number, action.callDirectly)
        is AgentAction.SendSms -> sendSms(action.number, action.message)
        is AgentAction.SendWhatsApp -> sendWhatsApp(action.phone, action.message)
        is AgentAction.SetAlarm -> setAlarm(action.hour, action.minute, action.label)
        is AgentAction.SetTimer -> setTimer(action.seconds, action.label)
        is AgentAction.CreateCalendarEvent -> createCalendarEvent(action.title, action.description, action.startMillis)
        is AgentAction.OpenSettings -> openSettings(action.section)
        is AgentAction.SetTorch -> setTorch(action.enabled)
        is AgentAction.SetVolume -> setVolume(action.stream, action.levelPercent, action.direction)
        is AgentAction.MediaControl -> mediaControl(action.command)
        is AgentAction.ClipboardCopy -> copyToClipboard(action.text)
        AgentAction.ReadScreen -> {
            val service = AssistantAccessibilityService.instance
            if (service == null) {
                ActionResult(false, "Enable Screen Control (Accessibility) to read the screen")
            } else {
                val snap = service.captureScreenState()
                ActionResult(true, "Read screen (${snap.appLabel})", "${snap.nodes.size} elements found")
            }
        }
        is AgentAction.AskUser -> ActionResult(true, "Waiting for confirmation", action.question)
        is AgentAction.Done -> ActionResult(true, "Done", action.reply)
    }

    private suspend fun requireAccessibility(block: suspend (AssistantAccessibilityService) -> ActionResult): ActionResult {
        val service = AssistantAccessibilityService.instance
            ?: return ActionResult(
                success = false,
                summary = "Screen Control is disabled",
                detail = "Enable UI Agent Screen Control in Settings → Accessibility to tap, type, scroll, and control apps.",
            )
        return block(service)
    }

    private fun openApp(appName: String, explicitPackage: String? = null): ActionResult {
        val pm = appContext.packageManager
        val cleanName = appName.trim()
        val normalized = normalizeAlias(cleanName)

        // 1. Explicit package name if valid
        if (!explicitPackage.isNullOrBlank()) {
            val launch = pm.getLaunchIntentForPackage(explicitPackage)
            if (launch != null) {
                return startExternal(launch, "Opened ${cleanName.ifBlank { explicitPackage }}")
            }
        }

        // 2. Dynamic fuzzy match across installed launcher apps
        val apps = listInstalledApps()
        val matched = apps.firstOrNull { it.label.equals(normalized, ignoreCase = true) }
            ?: apps.firstOrNull { it.label.equals(cleanName, ignoreCase = true) }
            ?: apps.firstOrNull { it.label.lowercase().contains(normalized) || normalized.contains(it.label.lowercase()) }
            ?: apps.firstOrNull { it.packageName.lowercase().contains(normalized.replace(" ", "")) }
            ?: findByKnownPackage(normalized)?.let { pkg -> apps.firstOrNull { it.packageName == pkg } }

        if (matched != null) {
            val launch = pm.getLaunchIntentForPackage(matched.packageName)
            if (launch != null) {
                return startExternal(launch, "Opened ${matched.label}", matched.packageName)
            }
        }

        // 3. Direct known package fallback even if not in launcher list
        findByKnownPackage(normalized)?.let { pkg ->
            pm.getLaunchIntentForPackage(pkg)?.let { launch ->
                return startExternal(launch, "Opened $cleanName", pkg)
            }
        }

        return ActionResult(false, "App \"$cleanName\" not found on this phone")
    }

    private fun normalizeAlias(name: String): String {
        val lower = name.lowercase().trim()
        return when (lower) {
            "yt", "you tube", "youtube app" -> "youtube"
            "wa", "whats app", "watsapp", "whtsapp" -> "whatsapp"
            "insta", "ig" -> "instagram"
            "fb" -> "facebook"
            "tg" -> "telegram"
            "cam", "camera app" -> "camera"
            "calc" -> "calculator"
            "sett", "setting", "phone settings" -> "settings"
            "gal", "gallery app", "photo", "photos app" -> "photos"
            "msg", "sms", "message" -> "messages"
            "dialer", "call", "phone app" -> "phone"
            "mail", "email" -> "gmail"
            "browser", "net", "internet" -> "chrome"
            "map", "google map", "google maps" -> "maps"
            "playstore", "play", "store" -> "play store"
            "yt music", "music" -> "youtube music"
            "pay", "gpay", "google pay" -> "gpay"
            else -> lower
        }
    }

    private fun findByKnownPackage(normalized: String): String? = when {
        normalized.contains("whatsapp") -> "com.whatsapp"
        normalized.contains("youtube music") -> "com.google.android.apps.youtube.music"
        normalized.contains("youtube") -> "com.google.android.youtube"
        normalized.contains("instagram") -> "com.instagram.android"
        normalized.contains("telegram") -> "org.telegram.messenger"
        normalized.contains("chrome") -> "com.android.chrome"
        normalized.contains("maps") -> "com.google.android.apps.maps"
        normalized.contains("gmail") -> "com.google.android.gm"
        normalized.contains("spotify") -> "com.spotify.music"
        normalized.contains("play store") -> "com.android.vending"
        normalized.contains("settings") -> "com.android.settings"
        else -> null
    }

    private fun openUrl(rawUrl: String): ActionResult {
        val url = rawUrl.trim().let {
            if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        return startExternal(intent, "Opened link", url)
    }

    private fun webSearch(query: String): ActionResult {
        val clean = query.trim()
        val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, clean)
        }
        if (searchIntent.resolveActivity(appContext.packageManager) != null) {
            return startExternal(searchIntent, "Searched \"$clean\"")
        }
        val encoded = URLEncoder.encode(clean, "UTF-8")
        return openUrl("https://www.google.com/search?q=$encoded")
    }

    private fun youtubeSearch(query: String): ActionResult {
        val clean = query.trim()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val ytIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
            setPackage("com.google.android.youtube")
        }
        return if (ytIntent.resolveActivity(appContext.packageManager) != null) {
            startExternal(ytIntent, "Searched YouTube for \"$clean\"")
        } else {
            openUrl("https://www.youtube.com/results?search_query=$encoded")
        }
    }

    private fun mapsSearch(query: String): ActionResult {
        val clean = query.trim()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
            setPackage("com.google.android.apps.maps")
        }
        return if (geoIntent.resolveActivity(appContext.packageManager) != null) {
            startExternal(geoIntent, "Opened Maps for \"$clean\"")
        } else {
            startExternal(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")), "Opened Maps for \"$clean\"")
        }
    }

    private fun dialPhone(number: String, callDirectly: Boolean): ActionResult {
        val sanitized = number.replace(Regex("[^0-9+*#]"), "")
        if (sanitized.isBlank()) return ActionResult(false, "Invalid phone number")
        val canCall = callDirectly && ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
        val action = if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:$sanitized"))
        val label = if (canCall) "Calling $sanitized" else "Opened dialer for $sanitized"
        return startExternal(intent, label)
    }

    private fun sendSms(number: String, message: String): ActionResult {
        val sanitized = number.replace(Regex("[^0-9+*#]"), "")
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$sanitized")).apply {
            putExtra("sms_body", message)
        }
        return startExternal(intent, "Prepared SMS${if (sanitized.isNotBlank()) " to $sanitized" else ""}")
    }

    private fun sendWhatsApp(phone: String?, message: String): ActionResult {
        val encodedMsg = URLEncoder.encode(message, "UTF-8")
        val cleanPhone = phone?.replace(Regex("[^0-9]"), "").orEmpty()
        val url = if (cleanPhone.isNotBlank()) {
            "https://api.whatsapp.com/send?phone=$cleanPhone&text=$encodedMsg"
        } else {
            "https://api.whatsapp.com/send?text=$encodedMsg"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage("com.whatsapp")
        }
        return if (intent.resolveActivity(appContext.packageManager) != null) {
            startExternal(intent, "Opened WhatsApp message")
        } else {
            openUrl(url)
        }
    }

    private fun setAlarm(hour: Int, minute: Int, label: String?): ActionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, label?.ifBlank { "UI Agent Alarm" } ?: "UI Agent Alarm")
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        val timeText = String.format(Locale.getDefault(), "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        return startExternal(intent, "Set alarm for $timeText")
    }

    private fun setTimer(seconds: Int, label: String?): ActionResult {
        val safeSeconds = seconds.coerceIn(1, 86400)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label?.ifBlank { "UI Agent Timer" } ?: "UI Agent Timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        val labelText = if (safeSeconds >= 60) "${safeSeconds / 60}m ${safeSeconds % 60}s".replace(" 0s", "") else "${safeSeconds}s"
        return startExternal(intent, "Set timer for $labelText")
    }

    private fun createCalendarEvent(title: String, description: String?, startMillis: Long?): ActionResult {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            if (!description.isNullOrBlank()) putExtra(CalendarContract.Events.DESCRIPTION, description)
            if (startMillis != null && startMillis > 0L) {
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMillis + 3600_000L)
            }
        }
        return startExternal(intent, "Opened Calendar to save \"$title\"")
    }

    private fun openSettings(section: String): ActionResult {
        val key = section.lowercase().trim()
        val intent = when (key) {
            "wifi", "internet" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_WIFI)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }
            "bluetooth", "bt" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "display", "brightness", "screen" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "sound", "volume" -> Intent(Settings.ACTION_SOUND_SETTINGS)
            "battery" -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            "location", "gps" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            "apps", "applications" -> Intent(Settings.ACTION_APPLICATION_SETTINGS)
            "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${appContext.packageName}"))
            "assistant" -> Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
            "airplane", "flight" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            "data", "mobile_data" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
                Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
            }
            else -> Intent(Settings.ACTION_SETTINGS)
        }
        return startExternal(intent, "Opened ${key.replaceFirstChar { it.uppercase() }} settings")
    }

    private fun setTorch(enabled: Boolean): ActionResult {
        return try {
            val manager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ActionResult(false, "Flashlight not available on this device")

            manager.setTorchMode(cameraId, enabled)
            torchEnabledState = enabled
            ActionResult(true, if (enabled) "Flashlight turned ON" else "Flashlight turned OFF")
        } catch (e: Exception) {
            ActionResult(false, "Could not toggle flashlight: ${e.message ?: "error"}")
        }
    }

    private fun setVolume(stream: String, levelPercent: Int?, direction: String?): ActionResult {
        return try {
            val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val streamType = when (stream.lowercase().trim()) {
                "ring", "ringer" -> AudioManager.STREAM_RING
                "alarm" -> AudioManager.STREAM_ALARM
                "notification", "notif" -> AudioManager.STREAM_NOTIFICATION
                "call", "voice" -> AudioManager.STREAM_VOICE_CALL
                else -> AudioManager.STREAM_MUSIC
            }
            val max = audio.getStreamMaxVolume(streamType).coerceAtLeast(1)
            when {
                levelPercent != null -> {
                    val target = ((levelPercent.coerceIn(0, 100) / 100f) * max).toInt()
                    audio.setStreamVolume(streamType, target, AudioManager.FLAG_SHOW_UI)
                    ActionResult(true, "Set ${stream.lowercase()} volume to ${levelPercent.coerceIn(0, 100)}%")
                }
                direction.equals("mute", ignoreCase = true) -> {
                    audio.setStreamVolume(streamType, 0, AudioManager.FLAG_SHOW_UI)
                    ActionResult(true, "Muted ${stream.lowercase()} volume")
                }
                direction.equals("up", ignoreCase = true) -> {
                    audio.adjustStreamVolume(streamType, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    ActionResult(true, "Increased ${stream.lowercase()} volume")
                }
                direction.equals("down", ignoreCase = true) -> {
                    audio.adjustStreamVolume(streamType, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    ActionResult(true, "Decreased ${stream.lowercase()} volume")
                }
                else -> ActionResult(false, "Specify volume level or direction (up/down/mute)")
            }
        } catch (e: Exception) {
            ActionResult(false, "Volume change blocked: ${e.message ?: "permission required"}")
        }
    }

    private fun mediaControl(command: String): ActionResult {
        val keyCode = when (command.lowercase().trim()) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause", "stop" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        return try {
            val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val eventTime = SystemClock.uptimeMillis()
            audio.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
            audio.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
            ActionResult(true, "Media: ${command.replaceFirstChar { it.uppercase() }}")
        } catch (e: Exception) {
            ActionResult(false, "Media control failed: ${e.message ?: "error"}")
        }
    }

    private fun copyToClipboard(text: String): ActionResult {
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("UI Agent", text))
        return ActionResult(true, "Copied to clipboard")
    }

    private fun startExternal(intent: Intent, successLabel: String, detail: String = ""): ActionResult {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            ActionResult(
                success = true,
                summary = successLabel,
                detail = detail,
                launchesExternalApp = true,
            )
        } catch (e: Exception) {
            ActionResult(false, "Could not execute: $successLabel", e.message.orEmpty())
        }
    }
}
