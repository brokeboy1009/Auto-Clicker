package com.example.autoclicker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import kotlin.random.Random

class AutoClickAccessibilityService : AccessibilityService() {

    companion object {
        var instance: AutoClickAccessibilityService? = null
            private set

        fun isServiceConnected(): Boolean = instance != null
    }

    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false
    private var currentIndex = 0
    private var completedCycles = 0

    private var actions: List<ClickActionModel> = emptyList()
    private var intervalMs: Long = 150L
    private var swipeDurationMs: Long = 350L
    private var maxCycles: Int = 0
    private var humanize: Boolean = true
    private var onStateChanged: ((Boolean) -> Unit)? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Gesture dispatching works directly via dispatchGesture()
    }

    override fun onInterrupt() {
        stopAutomation()
    }

    override fun onDestroy() {
        stopAutomation()
        instance = null
        super.onDestroy()
    }

    fun startAutomation(
        actionList: List<ClickActionModel>,
        clickIntervalMs: Long,
        defaultSwipeDurationMs: Long,
        cycleLimit: Int,
        enableHumanize: Boolean,
        stateCallback: (Boolean) -> Unit
    ) {
        if (actionList.isEmpty()) return
        stopAutomation()

        actions = actionList
        intervalMs = clickIntervalMs.coerceAtLeast(35L)
        swipeDurationMs = defaultSwipeDurationMs.coerceAtLeast(100L)
        maxCycles = cycleLimit.coerceAtLeast(0)
        humanize = enableHumanize
        onStateChanged = stateCallback

        currentIndex = 0
        completedCycles = 0
        isRunning = true
        onStateChanged?.invoke(true)

        scheduleNextStep(50L)
    }

    fun stopAutomation() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        onStateChanged?.invoke(false)
    }

    fun isAutomating(): Boolean = isRunning

    private fun scheduleNextStep(delayMs: Long) {
        if (!isRunning) return
        handler.postDelayed({ executeCurrentAction() }, delayMs)
    }

    private fun executeCurrentAction() {
        if (!isRunning || actions.isEmpty()) return

        if (currentIndex >= actions.size) {
            currentIndex = 0
            completedCycles++
            if (maxCycles > 0 && completedCycles >= maxCycles) {
                stopAutomation()
                return
            }
        }

        val action = actions[currentIndex]
        currentIndex++

        val jitterX = if (humanize) Random.nextInt(-5, 6) else 0
        val jitterY = if (humanize) Random.nextInt(-5, 6) else 0
        val jitterDelay = if (humanize) Random.nextLong(0, 25) else 0L

        if (action.type == ActionType.CLICK) {
            val tapX = (action.startX + jitterX).coerceAtLeast(1).toFloat()
            val tapY = (action.startY + jitterY).coerceAtLeast(1).toFloat()
            performTap(tapX, tapY)
            scheduleNextStep(intervalMs + jitterDelay)
        } else {
            val sx = (action.startX + jitterX).coerceAtLeast(1).toFloat()
            val sy = (action.startY + jitterY).coerceAtLeast(1).toFloat()
            val ex = (action.endX + jitterX).coerceAtLeast(1).toFloat()
            val ey = (action.endY + jitterY).coerceAtLeast(1).toFloat()
            val duration = action.swipeDurationMs.coerceAtLeast(swipeDurationMs)
            performSwipe(sx, sy, ex, ey, duration)
            scheduleNextStep(duration + intervalMs + jitterDelay)
        }
    }

    private fun performTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 25L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun performSwipe(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long) {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }
}
