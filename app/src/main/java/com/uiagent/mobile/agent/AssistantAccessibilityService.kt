package com.uiagent.mobile.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class AssistantAccessibilityService : AccessibilityService() {

    private var lastCapturedNodes: List<CachedNode> = emptyList()
    private var lastForegroundPackage: String = ""

    private data class CachedNode(
        val info: UiNodeInfo,
        val rect: Rect,
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg.isNotBlank() && pkg != packageName && !isSystemUiOverlayPackage(pkg)) {
            lastForegroundPackage = pkg
            _foregroundPackage.value = pkg
        }
    }

    override fun onInterrupt() {
        // No continuous audio/feedback to interrupt.
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) {
            instance = null
            _isConnected.value = false
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
            _isConnected.value = false
        }
        super.onDestroy()
    }

    fun getScreenMetrics(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    /**
     * Captures the active app window underneath UI Agent (ignoring our own overlay window)
     * so Gemini can inspect and interact with whatever is currently on screen.
     */
    fun captureScreenState(maxNodes: Int = 80): ScreenSnapshot {
        val (width, height) = getScreenMetrics()
        val root = getExternalActiveRoot() ?: return ScreenSnapshot(
            packageName = lastForegroundPackage.ifBlank { "unknown" },
            appLabel = resolveAppLabel(lastForegroundPackage),
            widthPx = width,
            heightPx = height,
            nodes = emptyList(),
        )

        val pkg = root.packageName?.toString().orEmpty().ifBlank { lastForegroundPackage }
        if (pkg.isNotBlank() && pkg != packageName) {
            lastForegroundPackage = pkg
            _foregroundPackage.value = pkg
        }

        val collected = mutableListOf<CachedNode>()
        var nextIndex = 1

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 28 || collected.size >= maxNodes) return
            if (!node.isVisibleToUser) return

            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val viewId = node.viewIdResourceName?.trim().orEmpty()
            val className = node.className?.toString().orEmpty()
            val clickable = node.isClickable
            val editable = node.isEditable
            val scrollable = node.isScrollable

            val isInteresting = clickable || editable || scrollable || text.isNotBlank() || desc.isNotBlank()
            if (isInteresting) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                val validBounds = rect.width() > 4 && rect.height() > 4 &&
                    rect.right > 0 && rect.bottom > 0 &&
                    rect.left < width && rect.top < height

                if (validBounds) {
                    val info = UiNodeInfo(
                        index = nextIndex++,
                        text = text.take(120),
                        contentDesc = desc.take(100),
                        viewId = viewId.take(80),
                        className = className.ifBlank { "View" },
                        clickable = clickable,
                        editable = editable,
                        scrollable = scrollable,
                        centerX = rect.centerX(),
                        centerY = rect.centerY(),
                        boundsLabel = "${rect.left},${rect.top},${rect.right},${rect.bottom}",
                    )
                    collected.add(CachedNode(info = info, rect = Rect(rect)))
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (collected.size >= maxNodes) break
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                traverse(child, depth + 1)
            }
        }

        traverse(root, 0)
        lastCapturedNodes = collected
        return ScreenSnapshot(
            packageName = pkg.ifBlank { "unknown" },
            appLabel = resolveAppLabel(pkg),
            widthPx = width,
            heightPx = height,
            nodes = collected.map { it.info },
        )
    }

    suspend fun clickTarget(
        text: String? = null,
        contentDesc: String? = null,
        viewId: String? = null,
        index: Int? = null,
        x: Int? = null,
        y: Int? = null,
    ): ActionResult {
        val root = getExternalActiveRoot()

        // 1. Click by captured element index (most accurate when Gemini picks [N] from screen snapshot)
        if (index != null) {
            val cached = lastCapturedNodes.firstOrNull { it.info.index == index }
            if (cached != null) {
                val tapOk = performTap(cached.rect.centerX().toFloat(), cached.rect.centerY().toFloat())
                val name = cached.info.text.ifBlank { cached.info.contentDesc }.ifBlank { "element #$index" }
                return if (tapOk) {
                    ActionResult(true, "Tapped \"$name\"", "Index #$index at (${cached.rect.centerX()}, ${cached.rect.centerY()})")
                } else {
                    ActionResult(false, "Could not tap \"$name\"")
                }
            }
        }

        // 2. Click by viewId / text / contentDesc in live accessibility tree
        if (root != null) {
            val match = findNode(
                root = root,
                targetText = text,
                targetDesc = contentDesc,
                targetViewId = viewId,
            )
            if (match != null) {
                val clicked = clickNodeOrParent(match)
                val label = text ?: contentDesc ?: viewId ?: "element"
                if (clicked) {
                    return ActionResult(true, "Tapped \"$label\"")
                }
                val rect = Rect()
                match.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0) {
                    val tapOk = performTap(rect.centerX().toFloat(), rect.centerY().toFloat())
                    if (tapOk) {
                        return ActionResult(true, "Tapped \"$label\"", "Gesture at (${rect.centerX()}, ${rect.centerY()})")
                    }
                }
            }
        }

        // 3. Fallback to explicit coordinates
        if (x != null && y != null) {
            val tapOk = performTap(x.toFloat(), y.toFloat())
            return if (tapOk) {
                ActionResult(true, "Tapped screen ($x, $y)")
            } else {
                ActionResult(false, "Tap gesture failed at ($x, $y)")
            }
        }

        val label = text ?: contentDesc ?: viewId ?: index?.let { "#$it" } ?: "target"
        return ActionResult(false, "Could not find \"$label\" on screen")
    }

    suspend fun longClickTarget(
        text: String? = null,
        contentDesc: String? = null,
        x: Int? = null,
        y: Int? = null,
    ): ActionResult {
        val root = getExternalActiveRoot()
        if (root != null && (!text.isNullOrBlank() || !contentDesc.isNullOrBlank())) {
            val node = findNode(root, targetText = text, targetDesc = contentDesc)
            if (node != null) {
                var current: AccessibilityNodeInfo? = node
                repeat(4) {
                    if (current != null && current!!.isLongClickable) {
                        if (current!!.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
                            return ActionResult(true, "Long-pressed \"${text ?: contentDesc}\"")
                        }
                    }
                    current = current?.parent
                }
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0) {
                    val ok = performSwipe(
                        rect.centerX().toFloat(),
                        rect.centerY().toFloat(),
                        rect.centerX().toFloat(),
                        rect.centerY().toFloat(),
                        650L,
                    )
                    return ActionResult(ok, if (ok) "Long-pressed \"${text ?: contentDesc}\"" else "Long press failed")
                }
            }
        }
        if (x != null && y != null) {
            val ok = performSwipe(x.toFloat(), y.toFloat(), x.toFloat(), y.toFloat(), 650L)
            return ActionResult(ok, if (ok) "Long-pressed ($x, $y)" else "Long press failed")
        }
        return ActionResult(false, "Long-press target not found")
    }

    suspend fun typeText(
        text: String,
        target: String? = null,
        clearFirst: Boolean = true,
        submit: Boolean = false,
    ): ActionResult {
        val root = getExternalActiveRoot()
            ?: return ActionResult(false, "No active app screen to type into")

        val editableNode = findEditableNode(root, target)
            ?: return ActionResult(false, "No text input box found on screen")

        // Ensure focus before setting text
        editableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        editableNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)

        val finalValue = if (clearFirst) {
            text
        } else {
            val existing = editableNode.text?.toString().orEmpty()
            if (existing.isBlank()) text else "$existing$text"
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalValue)
        }
        var ok = editableNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        // Fallback via clipboard paste for apps that ignore ACTION_SET_TEXT
        if (!ok) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val prevClip = cm.primaryClip
            cm.setPrimaryClip(ClipData.newPlainText("ui_agent_input", finalValue))
            if (clearFirst) {
                val selectArgs = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, editableNode.text?.length ?: 0)
                }
                editableNode.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selectArgs)
            }
            ok = editableNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            if (prevClip != null && !ok) {
                runCatching { cm.setPrimaryClip(prevClip) }
            }
        }

        if (ok && submit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                editableNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }
        }

        return if (ok) {
            ActionResult(true, "Typed \"${text.take(40)}\"${if (submit) " and submitted" else ""}")
        } else {
            ActionResult(false, "Failed to type into input field")
        }
    }

    suspend fun scroll(direction: String): ActionResult {
        val dir = direction.lowercase().trim()
        val (width, height) = getScreenMetrics()
        val root = getExternalActiveRoot()

        // Try native accessibility scroll first
        if (root != null) {
            val scrollable = findScrollableNode(root)
            if (scrollable != null) {
                val action = when (dir) {
                    "up", "left" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                    else -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                }
                if (scrollable.performAction(action)) {
                    return ActionResult(true, "Scrolled $dir")
                }
            }
        }

        // Gesture swipe fallback
        val cx = width / 2f
        val cy = height / 2f
        val ok = when (dir) {
            "up" -> performSwipe(cx, height * 0.30f, cx, height * 0.78f, 380L)
            "left" -> performSwipe(width * 0.22f, cy, width * 0.80f, cy, 350L)
            "right" -> performSwipe(width * 0.80f, cy, width * 0.22f, cy, 350L)
            else -> performSwipe(cx, height * 0.75f, cx, height * 0.25f, 380L) // down
        }
        return if (ok) ActionResult(true, "Scrolled $dir") else ActionResult(false, "Scroll failed")
    }

    suspend fun swipe(
        startX: Int,
        startY: Int,
        endX: Int,
        endY: Int,
        durationMs: Long = 350L,
    ): ActionResult {
        val ok = performSwipe(
            startX.toFloat(),
            startY.toFloat(),
            endX.toFloat(),
            endY.toFloat(),
            durationMs.coerceIn(120L, 2000L),
        )
        return if (ok) {
            ActionResult(true, "Swiped screen")
        } else {
            ActionResult(false, "Swipe gesture failed")
        }
    }

    fun performGlobal(action: String): ActionResult {
        val normalized = action.lowercase().trim().replace(" ", "_")
        val (code, label) = when (normalized) {
            "back" -> GLOBAL_ACTION_BACK to "Went Back"
            "home" -> GLOBAL_ACTION_HOME to "Went Home"
            "recents", "recent", "recent_apps" -> GLOBAL_ACTION_RECENTS to "Opened Recent Apps"
            "notifications", "notification_shade" -> GLOBAL_ACTION_NOTIFICATIONS to "Opened Notifications"
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS to "Opened Quick Settings"
            "power", "power_dialog" -> GLOBAL_ACTION_POWER_DIALOG to "Opened Power Menu"
            "lock", "lock_screen" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    GLOBAL_ACTION_LOCK_SCREEN to "Locked Screen"
                } else {
                    return ActionResult(false, "Lock screen requires Android 9+")
                }
            }
            "screenshot", "take_screenshot" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    GLOBAL_ACTION_TAKE_SCREENSHOT to "Took Screenshot"
                } else {
                    return ActionResult(false, "Screenshot requires Android 9+")
                }
            }
            else -> return ActionResult(false, "Unknown global action: $action")
        }

        val ok = performGlobalAction(code)
        return ActionResult(ok, if (ok) label else "Action failed: $label")
    }

    fun resolveAppLabel(pkg: String?): String {
        if (pkg.isNullOrBlank() || pkg == "unknown") return "Screen"
        return runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))
    }

    private fun getExternalActiveRoot(): AccessibilityNodeInfo? {
        // Inspect interactive windows first so we read the app *underneath* our floating overlay
        val allWindows = runCatching { windows }.getOrNull().orEmpty()
        val candidateWindow = allWindows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .firstOrNull { win ->
                val pkg = win.root?.packageName?.toString().orEmpty()
                pkg.isNotBlank() && pkg != packageName
            }
            ?: allWindows.firstOrNull { win ->
                val pkg = win.root?.packageName?.toString().orEmpty()
                pkg.isNotBlank() && pkg != packageName && !isSystemUiOverlayPackage(pkg)
            }

        val windowRoot = candidateWindow?.root
        if (windowRoot != null) return windowRoot

        val activeRoot = rootInActiveWindow
        val activePkg = activeRoot?.packageName?.toString().orEmpty()
        return if (activeRoot != null && activePkg != packageName) activeRoot else null
    }

    private fun isSystemUiOverlayPackage(pkg: String): Boolean =
        pkg == "com.android.systemui" || pkg.contains("inputmethod") || pkg.contains("gboard")

    private fun findNode(
        root: AccessibilityNodeInfo,
        targetText: String? = null,
        targetDesc: String? = null,
        targetViewId: String? = null,
    ): AccessibilityNodeInfo? {
        val textQuery = targetText?.trim()?.lowercase().orEmpty()
        val descQuery = targetDesc?.trim()?.lowercase().orEmpty()
        val idQuery = targetViewId?.trim()?.lowercase().orEmpty()

        var bestMatch: AccessibilityNodeInfo? = null
        var bestScore = 0

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 28) return
            val nText = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val nDesc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val nId = node.viewIdResourceName?.trim()?.lowercase().orEmpty()

            var score = 0
            if (idQuery.isNotEmpty() && nId.isNotEmpty()) {
                score = maxOf(
                    score,
                    when {
                        nId == idQuery || nId.endsWith("/$idQuery") -> 100
                        nId.contains(idQuery) -> 70
                        else -> 0
                    }
                )
            }
            if (textQuery.isNotEmpty()) {
                score = maxOf(
                    score,
                    when {
                        nText == textQuery -> 95
                        nDesc == textQuery -> 90
                        nText.contains(textQuery) -> 65
                        nDesc.contains(textQuery) -> 60
                        else -> 0
                    }
                )
            }
            if (descQuery.isNotEmpty()) {
                score = maxOf(
                    score,
                    when {
                        nDesc == descQuery -> 92
                        nText == descQuery -> 85
                        nDesc.contains(descQuery) -> 62
                        nText.contains(descQuery) -> 55
                        else -> 0
                    }
                )
            }

            if (score > 0 && node.isClickable) score += 10
            if (score > bestScore) {
                bestScore = score
                bestMatch = node
            }

            for (i in 0 until node.childCount) {
                walk(runCatching { node.getChild(i) }.getOrNull(), depth + 1)
            }
        }

        walk(root, 0)
        return bestMatch
    }

    private fun findEditableNode(
        root: AccessibilityNodeInfo,
        targetHint: String?,
    ): AccessibilityNodeInfo? {
        val hint = targetHint?.trim()?.lowercase().orEmpty()
        val editables = mutableListOf<AccessibilityNodeInfo>()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 28) return
            if (node.isEditable || node.className?.toString()?.contains("EditText", ignoreCase = true) == true) {
                editables.add(node)
            }
            for (i in 0 until node.childCount) {
                walk(runCatching { node.getChild(i) }.getOrNull(), depth + 1)
            }
        }

        walk(root, 0)
        if (editables.isEmpty()) return null
        if (hint.isNotEmpty()) {
            editables.firstOrNull { node ->
                val t = node.text?.toString()?.lowercase().orEmpty()
                val d = node.contentDescription?.toString()?.lowercase().orEmpty()
                val h = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    node.hintText?.toString()?.lowercase().orEmpty()
                } else ""
                val id = node.viewIdResourceName?.lowercase().orEmpty()
                t.contains(hint) || d.contains(hint) || h.contains(hint) || id.contains(hint)
            }?.let { return it }
        }
        return editables.firstOrNull { it.isFocused } ?: editables.first()
    }

    private fun findScrollableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        fun walk(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
            if (node == null || depth > 24) return null
            if (node.isScrollable && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) {
                val found = walk(runCatching { node.getChild(i) }.getOrNull(), depth + 1)
                if (found != null) return found
            }
            return null
        }
        return walk(root, 0)
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        repeat(5) {
            val c = current ?: return false
            if (c.isClickable && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            current = c.parent
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private suspend fun performTap(x: Float, y: Float): Boolean =
        performSwipe(x, y, x + 1f, y + 1f, 80L)

    private suspend fun performSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long,
    ): Boolean = suspendCancellableCoroutine { cont ->
        val path = Path().apply {
            moveTo(startX.coerceAtLeast(1f), startY.coerceAtLeast(1f))
            lineTo(endX.coerceAtLeast(1f), endY.coerceAtLeast(1f))
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(40L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            },
            null,
        )
        if (!dispatched && cont.isActive) {
            cont.resume(false)
        }
    }

    companion object {
        @Volatile
        var instance: AssistantAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _foregroundPackage = MutableStateFlow("")
        val foregroundPackage: StateFlow<String> = _foregroundPackage.asStateFlow()

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val expected = "${context.packageName}/${AssistantAccessibilityService::class.java.name}"
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val component = splitter.next()
                if (component.equals(expected, ignoreCase = true) ||
                    component.contains(context.packageName, ignoreCase = true) &&
                    component.contains(AssistantAccessibilityService::class.java.simpleName, ignoreCase = true)
                ) {
                    return true
                }
            }
            return false
        }
    }
}
