package com.example.autoclicker

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat

class OverlayFloatingService : Service() {

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_INTERVAL_MS = "extra_interval_ms"
        const val EXTRA_SWIPE_DURATION_MS = "extra_swipe_duration_ms"
        const val EXTRA_MAX_CYCLES = "extra_max_cycles"
        const val EXTRA_HUMANIZE = "extra_humanize"
        const val EXTRA_SCREEN_OFF_STOP = "extra_screen_off_stop"

        const val MODE_SINGLE = "single"
        const val MODE_MULTI = "multi"
        const val MODE_SWIPE = "swipe"
        const val MODE_COMBO = "combo"

        private const val CHANNEL_ID = "auto_clicker_overlay_channel"
        private const val NOTIF_ID = 1001
    }

    private lateinit var windowManager: WindowManager
    private var controlBarView: View? = null
    private lateinit var controlBarParams: WindowManager.LayoutParams

    private val actions = mutableListOf<ClickActionModel>()
    private var nextIdCounter = 1

    private var mode = MODE_SINGLE
    private var intervalMs = 150L
    private var swipeDurationMs = 350L
    private var maxCycles = 0
    private var humanize = true
    private var stopOnScreenOff = true

    private var btnPlayPause: TextView? = null

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF && stopOnScreenOff) {
                AutoClickAccessibilityService.instance?.stopAutomation()
                updatePlayButtonUI(false)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundNotification()
        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.let {
            mode = it.getStringExtra(EXTRA_MODE) ?: MODE_SINGLE
            intervalMs = it.getLongExtra(EXTRA_INTERVAL_MS, 150L)
            swipeDurationMs = it.getLongExtra(EXTRA_SWIPE_DURATION_MS, 350L)
            maxCycles = it.getIntExtra(EXTRA_MAX_CYCLES, 0)
            humanize = it.getBooleanExtra(EXTRA_HUMANIZE, true)
            stopOnScreenOff = it.getBooleanExtra(EXTRA_SCREEN_OFF_STOP, true)
        }

        clearAllTargets()
        if (controlBarView == null) {
            setupFloatingControlBar()
        }
        spawnInitialTargetsForMode()

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        AutoClickAccessibilityService.instance?.stopAutomation()
        try {
            unregisterReceiver(screenOffReceiver)
        } catch (_: Exception) {
        }
        clearAllTargets()
        controlBarView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        controlBarView = null
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Auto Clicker Controls",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Auto Clicker Active")
            .setContentText("Floating controller is ready on screen")
            .setSmallIcon(R.drawable.ic_clicker_hand)
            .setOngoing(true)
            .build()

        startForeground(NOTIF_ID, notification)
    }

    private fun overlayLayoutType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun setupFloatingControlBar() {
        controlBarView = LayoutInflater.from(this).inflate(R.layout.overlay_control_bar, null)
        controlBarParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 220
        }

        val view = controlBarView!!
        val dragHandle = view.findViewById<TextView>(R.id.btnDragBar)
        btnPlayPause = view.findViewById(R.id.btnPlayPause)
        val btnAddClick = view.findViewById<TextView>(R.id.btnAddClick)
        val btnAddSwipe = view.findViewById<TextView>(R.id.btnAddSwipe)
        val btnRemoveLast = view.findViewById<TextView>(R.id.btnRemoveLast)
        val btnClose = view.findViewById<TextView>(R.id.btnCloseOverlay)

        // Make floating bar draggable
        dragHandle.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = controlBarParams.x
                        initialY = controlBarParams.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        controlBarParams.x = initialX + (event.rawX - initialTouchX).toInt()
                        controlBarParams.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager.updateViewLayout(view, controlBarParams)
                        return true
                    }
                }
                return false
            }
        })

        btnPlayPause?.setOnClickListener {
            val service = AutoClickAccessibilityService.instance
            if (service == null) {
                Toast.makeText(this, "Enable Accessibility Service first!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (service.isAutomating()) {
                service.stopAutomation()
                updatePlayButtonUI(false)
            } else {
                if (actions.isEmpty()) {
                    Toast.makeText(this, "Add at least one target first", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                setTargetsTouchable(false)
                service.startAutomation(
                    actionList = actions.toList(),
                    clickIntervalMs = intervalMs,
                    defaultSwipeDurationMs = swipeDurationMs,
                    cycleLimit = maxCycles,
                    enableHumanize = humanize
                ) { running ->
                    updatePlayButtonUI(running)
                    if (!running) {
                        setTargetsTouchable(true)
                    }
                }
            }
        }

        btnAddClick.setOnClickListener {
            if (AutoClickAccessibilityService.instance?.isAutomating() == true) return@setOnClickListener
            if (mode == MODE_SINGLE && actions.isNotEmpty()) {
                Toast.makeText(this, "Single mode uses 1 target (switch to Multi/Combo for more)", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            addClickTarget(360 + (actions.size * 35), 750 + (actions.size * 35))
        }

        btnAddSwipe.setOnClickListener {
            if (AutoClickAccessibilityService.instance?.isAutomating() == true) return@setOnClickListener
            addSwipeTarget(480, 1150, 480, 550)
        }

        btnRemoveLast.setOnClickListener {
            if (AutoClickAccessibilityService.instance?.isAutomating() == true) return@setOnClickListener
            removeLastTarget()
        }

        btnClose.setOnClickListener {
            stopSelf()
        }

        windowManager.addView(view, controlBarParams)
    }

    private fun updatePlayButtonUI(running: Boolean) {
        btnPlayPause?.text = if (running) "❚❚" else "▶"
    }

    private fun setTargetsTouchable(touchable: Boolean) {
        val flags = if (touchable) {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }

        for (action in actions) {
            action.startView?.let { v ->
                action.startParams?.let { p ->
                    p.flags = flags
                    windowManager.updateViewLayout(v, p)
                }
            }
            action.endView?.let { v ->
                action.endParams?.let { p ->
                    p.flags = flags
                    windowManager.updateViewLayout(v, p)
                }
            }
        }
    }

    private fun spawnInitialTargetsForMode() {
        when (mode) {
            MODE_SINGLE -> addClickTarget(450, 850)
            MODE_MULTI -> {
                addClickTarget(360, 750)
                addClickTarget(580, 950)
            }
            MODE_SWIPE -> addSwipeTarget(500, 1200, 500, 550)
            MODE_COMBO -> {
                addClickTarget(420, 750)
                addSwipeTarget(500, 1200, 500, 550)
            }
        }
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun addClickTarget(xPos: Int, yPos: Int) {
        val id = nextIdCounter++
        val targetView = LayoutInflater.from(this).inflate(R.layout.overlay_target_point, null)
        targetView.findViewById<TextView>(R.id.tvTargetNumber).text = id.toString()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = xPos
            y = yPos
        }

        val action = ClickActionModel(
            id = id,
            type = ActionType.CLICK,
            startX = xPos + 65,
            startY = yPos + 65,
            delayAfterMs = intervalMs,
            startView = targetView,
            startParams = params
        )

        attachDragListener(targetView, params) { newX, newY ->
            action.startX = newX + 65
            action.startY = newY + 65
        }

        actions.add(action)
        windowManager.addView(targetView, params)
    }

    @SuppressLint("InflateParams")
    private fun addSwipeTarget(startX: Int, startY: Int, endX: Int, endY: Int) {
        val id = nextIdCounter++
        val startView = LayoutInflater.from(this).inflate(R.layout.overlay_swipe_point, null)
        startView.findViewById<TextView>(R.id.tvSwipeLabel).text = "S$id"

        val endView = LayoutInflater.from(this).inflate(R.layout.overlay_swipe_point, null)
        endView.findViewById<TextView>(R.id.tvSwipeLabel).text = "E$id"

        val startParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
        }

        val endParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = endX
            y = endY
        }

        val action = ClickActionModel(
            id = id,
            type = ActionType.SWIPE,
            startX = startX + 65,
            startY = startY + 65,
            endX = endX + 65,
            endY = endY + 65,
            swipeDurationMs = swipeDurationMs,
            startView = startView,
            startParams = startParams,
            endView = endView,
            endParams = endParams
        )

        attachDragListener(startView, startParams) { nx, ny ->
            action.startX = nx + 65
            action.startY = ny + 65
        }
        attachDragListener(endView, endParams) { nx, ny ->
            action.endX = nx + 65
            action.endY = ny + 65
        }

        actions.add(action)
        windowManager.addView(startView, startParams)
        windowManager.addView(endView, endParams)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragListener(
        view: View,
        params: WindowManager.LayoutParams,
        onMoved: (Int, Int) -> Unit
    ) {
        view.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = initialX + (event.rawX - initialTouchX).toInt()
                        params.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager.updateViewLayout(view, params)
                        onMoved(params.x, params.y)
                        return true
                    }
                }
                return false
            }
        })
    }

    private fun removeLastTarget() {
        if (actions.isEmpty()) return
        val last = actions.removeAt(actions.lastIndex)
        last.startView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        last.endView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        if (actions.isEmpty()) {
            nextIdCounter = 1
        }
    }

    private fun clearAllTargets() {
        while (actions.isNotEmpty()) {
            removeLastTarget()
        }
        nextIdCounter = 1
    }
}
