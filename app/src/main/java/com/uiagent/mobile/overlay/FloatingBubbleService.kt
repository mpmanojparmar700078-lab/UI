package com.uiagent.mobile.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.uiagent.mobile.AssistantOverlayActivity
import com.uiagent.mobile.MainActivity
import com.uiagent.mobile.R
import com.uiagent.mobile.agent.AgentOrchestrator
import com.uiagent.mobile.agent.AgentRunStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

class FloatingBubbleService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var closeTargetView: View? = null
    private var closeTargetCircle: FrameLayout? = null
    private var closeTargetBg: GradientDrawable? = null
    private var closeTargetLabel: TextView? = null
    private var statusPillView: View? = null
    private var statusPillText: TextView? = null
    private var bubbleBgDrawable: GradientDrawable? = null
    private var pulseAnimator: ValueAnimator? = null
    private var isStoppingFromDismiss = false

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForegroundSafely()
        _isRunning.value = true

        if (Settings.canDrawOverlays(this)) {
            showBubble()
            observeAgentStatus()
        } else {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_TASK -> {
                AgentOrchestrator.stopActiveTask()
                return START_STICKY
            }
        }
        if (Settings.canDrawOverlays(this) && bubbleView == null) {
            showBubble()
            observeAgentStatus()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _isRunning.value = false
        pulseAnimator?.cancel()
        pulseAnimator = null
        removeCloseTarget()
        removeViewSafe(bubbleView)
        bubbleView = null
        removeViewSafe(statusPillView)
        statusPillView = null
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafely() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val askIntent = PendingIntent.getActivity(
            this,
            11,
            Intent(this, AssistantOverlayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            12,
            Intent(this, FloatingBubbleService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_orb_assistant)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setContentIntent(askIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Open App", openIntent)
            .addAction(0, getString(R.string.action_stop_bubble), stopIntent)
            .build()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        val sizePx = dp(56)
        val iconSizePx = dp(26)
        val metrics = resources.displayMetrics
        val marginPx = dp(10)

        val bg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor("#EC4899"),
                Color.parseColor("#8B5CF6"),
                Color.parseColor("#2563EB"),
                Color.parseColor("#0D9488"),
            ),
        ).apply {
            shape = GradientDrawable.OVAL
            setStroke(dp(2), Color.parseColor("#AAFFFFFF"))
        }
        bubbleBgDrawable = bg

        val container = FrameLayout(this).apply {
            background = bg
            elevation = dp(8).toFloat()
            contentDescription = getString(R.string.ask_ui_agent)
        }

        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_orb_assistant)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        container.addView(
            icon,
            FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER),
        )

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = metrics.widthPixels - sizePx - marginPx
            y = (metrics.heightPixels * 0.42f).toInt()
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false
        var overCloseTarget = false

        container.setOnTouchListener { _, event ->
            if (isStoppingFromDismiss) return@setOnTouchListener true
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    overCloseTarget = false
                    container.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (!moved && (abs(dx) > dp(6) || abs(dy) > dp(6))) {
                        moved = true
                        showCloseTarget()
                    }
                    params.x = (initialX + dx).coerceIn(0, (metrics.widthPixels - sizePx).coerceAtLeast(0))
                    params.y = (initialY + dy).coerceIn(dp(24), (metrics.heightPixels - sizePx - dp(16)).coerceAtLeast(dp(24)))
                    runCatching { windowManager.updateViewLayout(container, params) }

                    if (moved) {
                        val hovering = isPointOverCloseTarget(event.rawX, event.rawY)
                        if (hovering != overCloseTarget) {
                            overCloseTarget = hovering
                            updateCloseTargetHighlight(hovering)
                            if (hovering) {
                                triggerHaptic(durationMs = 18L)
                                container.animate().scaleX(0.84f).scaleY(0.84f).setDuration(110).start()
                            } else {
                                container.animate().scaleX(0.92f).scaleY(0.92f).setDuration(110).start()
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved && overCloseTarget) {
                        dismissBubbleAndStop(container)
                    } else {
                        hideCloseTarget()
                        container.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                        if (!moved) {
                            openAssistantOverlay()
                        } else {
                            val centerX = params.x + sizePx / 2
                            val targetX = if (centerX < metrics.widthPixels / 2) {
                                marginPx
                            } else {
                                (metrics.widthPixels - sizePx - marginPx).coerceAtLeast(marginPx)
                            }
                            snapBubbleToX(container, params, targetX)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    hideCloseTarget()
                    container.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                    true
                }
                else -> false
            }
        }

        bubbleParams = params
        bubbleView = container
        runCatching { windowManager.addView(container, params) }
    }

    private fun showCloseTarget() {
        if (closeTargetView != null) return

        val circleSize = dp(60)
        val circleBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#E60F172A"))
            setStroke(dp(2), Color.parseColor("#88FFFFFF"))
        }

        val circle = FrameLayout(this).apply {
            background = circleBg
            elevation = dp(12).toFloat()
            contentDescription = getString(R.string.cd_dismiss_bubble)
        }

        val closeIcon = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setColorFilter(Color.WHITE)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        circle.addView(
            closeIcon,
            FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER),
        )

        val label = TextView(this).apply {
            text = getString(R.string.dismiss_bubble_label)
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }

        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            alpha = 0f
            translationY = dp(48).toFloat()
            addView(circle, LinearLayout.LayoutParams(circleSize, circleSize))
            addView(
                label,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(48)
        }

        closeTargetView = wrapper
        closeTargetCircle = circle
        closeTargetBg = circleBg
        closeTargetLabel = label
        runCatching { windowManager.addView(wrapper, params) }

        wrapper.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun updateCloseTargetHighlight(hovering: Boolean) {
        val circle = closeTargetCircle ?: return
        val bg = closeTargetBg ?: return
        val label = closeTargetLabel ?: return

        if (hovering) {
            bg.setColor(Color.parseColor("#EF4444"))
            bg.setStroke(dp(2), Color.WHITE)
            label.setTextColor(Color.parseColor("#FCA5A5"))
            circle.animate().scaleX(1.22f).scaleY(1.22f).setDuration(120L).start()
        } else {
            bg.setColor(Color.parseColor("#E60F172A"))
            bg.setStroke(dp(2), Color.parseColor("#88FFFFFF"))
            label.setTextColor(Color.parseColor("#E2E8F0"))
            circle.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
        }
    }

    private fun isPointOverCloseTarget(rawX: Float, rawY: Float): Boolean {
        val circle = closeTargetCircle ?: return false
        val loc = IntArray(2)
        circle.getLocationOnScreen(loc)
        val centerX: Float
        val centerY: Float
        if (circle.width > 0 && circle.height > 0) {
            centerX = loc[0] + circle.width / 2f
            centerY = loc[1] + circle.height / 2f
        } else {
            val metrics = resources.displayMetrics
            centerX = metrics.widthPixels / 2f
            centerY = metrics.heightPixels - dp(98).toFloat()
        }
        return hypot(rawX - centerX, rawY - centerY) <= dp(78)
    }

    private fun hideCloseTarget() {
        val target = closeTargetView ?: return
        closeTargetView = null
        closeTargetCircle = null
        closeTargetBg = null
        closeTargetLabel = null
        target.animate()
            .alpha(0f)
            .translationY(dp(40).toFloat())
            .setDuration(140L)
            .withEndAction { removeViewSafe(target) }
            .start()
    }

    private fun removeCloseTarget() {
        val target = closeTargetView ?: return
        closeTargetView = null
        closeTargetCircle = null
        closeTargetBg = null
        closeTargetLabel = null
        target.animate().cancel()
        removeViewSafe(target)
    }

    private fun dismissBubbleAndStop(view: View) {
        isStoppingFromDismiss = true
        triggerHaptic(durationMs = 30L)
        view.animate()
            .alpha(0f)
            .scaleX(0.2f)
            .scaleY(0.2f)
            .setDuration(150L)
            .withEndAction {
                removeCloseTarget()
                stopSelf()
            }
            .start()
    }

    private fun triggerHaptic(durationMs: Long) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            }
        }
    }

    private fun snapBubbleToX(view: View, params: WindowManager.LayoutParams, targetX: Int) {
        val startX = params.x
        ValueAnimator.ofInt(startX, targetX).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                runCatching { windowManager.updateViewLayout(view, params) }
            }
            start()
        }
    }

    private fun observeAgentStatus() {
        scope.launch {
            AgentOrchestrator.sharedStatus.collect { status ->
                updateStatusPill(status)
                updateOrbPulse(status.isRunning)
            }
        }
    }

    private fun updateOrbPulse(running: Boolean) {
        val view = bubbleView ?: return
        if (running) {
            if (pulseAnimator == null) {
                pulseAnimator = ValueAnimator.ofFloat(1f, 1.12f).apply {
                    duration = 650L
                    repeatMode = ValueAnimator.REVERSE
                    repeatCount = ValueAnimator.INFINITE
                    addUpdateListener { anim ->
                        val s = anim.animatedValue as Float
                        view.scaleX = s
                        view.scaleY = s
                    }
                    start()
                }
            }
        } else {
            pulseAnimator?.cancel()
            pulseAnimator = null
            view.scaleX = 1f
            view.scaleY = 1f
        }
    }

    private fun updateStatusPill(status: AgentRunStatus) {
        if (!status.isRunning) {
            removeViewSafe(statusPillView)
            statusPillView = null
            statusPillText = null
            return
        }

        val textLabel = status.currentStepText.ifBlank { "Working..." }
        if (statusPillView == null) {
            val pillBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(Color.parseColor("#E60D1322"))
                setStroke(dp(1), Color.parseColor("#AA8B5CF6"))
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = pillBg
                elevation = dp(10).toFloat()
                setPadding(dp(12), dp(8), dp(8), dp(8))
            }

            val spark = ImageView(this).apply {
                setImageResource(R.drawable.ic_orb_assistant)
            }
            row.addView(spark, LinearLayout.LayoutParams(dp(18), dp(18)))

            val tv = TextView(this).apply {
                text = textLabel
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(8), 0, dp(10), 0)
            }
            val tvParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            row.addView(tv, tvParams)

            val stopBtnBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#EF4444"))
            }
            val stopBtn = TextView(this).apply {
                text = getString(R.string.stop_agent)
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = stopBtnBg
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setOnClickListener {
                    AgentOrchestrator.stopActiveTask()
                }
            }
            row.addView(stopBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

            val maxPillWidth = (resources.displayMetrics.widthPixels - dp(32)).coerceAtLeast(dp(220))
            val params = WindowManager.LayoutParams(
                maxPillWidth,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(42)
            }

            statusPillView = row
            statusPillText = tv
            runCatching { windowManager.addView(row, params) }
        } else {
            statusPillText?.text = textLabel
        }
    }

    private fun openAssistantOverlay() {
        val intent = Intent(this, AssistantOverlayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { startActivity(intent) }
    }

    private fun removeViewSafe(view: View?) {
        if (view != null) {
            runCatching { windowManager.removeView(view) }
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()

    companion object {
        const val CHANNEL_ID = "ui_agent_floating_channel"
        const val NOTIFICATION_ID = 4041
        const val ACTION_STOP = "com.uiagent.mobile.action.STOP_BUBBLE"
        const val ACTION_STOP_TASK = "com.uiagent.mobile.action.STOP_TASK"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, FloatingBubbleService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingBubbleService::class.java))
        }
    }
}
