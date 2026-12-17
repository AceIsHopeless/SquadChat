package com.squadchat.app.overlay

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
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.squadchat.app.AppContainer
import com.squadchat.app.MainActivity
import com.squadchat.app.R
import com.squadchat.app.SquadChatApplication
import com.squadchat.app.core.model.AppSettings
import com.squadchat.app.core.model.ConnectionState
import com.squadchat.app.core.model.ConnectionStatus
import com.squadchat.app.core.model.MAX_MESSAGE_LENGTH
import com.squadchat.app.core.model.Message
import com.squadchat.app.core.model.OverlayMode
import com.squadchat.app.ui.util.formatTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Foreground service that draws the SquadChat overlay above other apps.
 *
 * - Compact mode (default): latest 3 messages, no input, each message fades
 *   out on its own timer.
 * - Expanded mode: more messages plus a text box. The keyboard only opens
 *   when the user taps the text box.
 * - Draggable, minimizable into a bubble, position is remembered.
 *
 * The overlay is built with plain Android views (not Compose) so it stays
 * light while a game is running. Android may still stop the service when the
 * system needs memory; the service asks to be restarted (START_STICKY).
 */
class OverlayService : Service() {

    private lateinit var container: AppContainer
    private lateinit var windowManager: WindowManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var settings = AppSettings()
    private var mode = OverlayMode.COMPACT
    private var lastConnection = ConnectionStatus(ConnectionState.OFFLINE)

    private var screenW = 0
    private var screenH = 0

    // Panel
    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var panelMoveAnimator: ValueAnimator? = null
    private var compactContainer: LinearLayout? = null
    private var expandedContainer: LinearLayout? = null
    private var compactMessages: LinearLayout? = null
    private var expandedMessages: LinearLayout? = null
    private var expandedScroll: ScrollView? = null
    private var compactEmpty: TextView? = null
    private var expandedError: TextView? = null
    private var inputEditText: EditText? = null
    private var sendButton: ImageView? = null
    private var statusDot: View? = null
    private var expandButton: ImageView? = null
    private var collapseButton: ImageView? = null

    // Bubble (minimized state)
    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleBadge: TextView? = null
    private var minimized = false
    private var unreadCount = 0

    // Messages
    private var latestMessages: List<Message> = emptyList()
    private val knownIds = HashSet<String>()
    private var firstMessagesHandled = false

    private class CompactRow(val view: View) {
        var fadeJob: Job? = null
    }

    private val compactRows = LinkedHashMap<String, CompactRow>()

    // Keyboard handling
    private var keyboardShifted = false
    private var panelBaseX = 0
    private var panelBaseY = 0
    private var imeVisible = false
    private var wantKeyboard = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        container = (application as SquadChatApplication).container
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        settings = container.settingsRepository.settings.value
        mode = settings.overlayMode

        createNotificationChannel()
        if (!startAsForeground()) {
            stopSelf()
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission missing; stopping service.")
            stopSelf()
            return
        }

        refreshScreenSize()

        // Remember existing messages so only new arrivals trigger timers / unread badges.
        latestMessages = container.chatRepository.messages.value
        latestMessages.forEach { knownIds.add(it.id) }

        container.chatRepository.startRealtime()
        if (!minimized) addPanel()

        scope.launch {
            container.settingsRepository.settings.collect { onSettingsChanged(it) }
        }
        scope.launch {
            container.chatRepository.messages.collect { onMessages(it) }
        }
        scope.launch {
            container.chatRepository.connection.collect { onConnection(it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        // ACTION_START or a system restart with a null intent.
        updateNotification()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshScreenSize()
        if (panelView != null) {
            applyPanelLayout()
            panelView?.post { repositionPanelFromSettings(animate = false, force = true) }
        }
        repositionBubble()
    }

    override fun onDestroy() {
        panelMoveAnimator?.cancel()
        compactRows.values.forEach { it.fadeJob?.cancel() }
        compactRows.clear()
        removePanel()
        removeBubble()
        scope.cancel()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- foreground

    private fun startAsForeground(): Boolean {
        return try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Could not enter the foreground.", e)
            false
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.notification_channel_description)
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun connectionText(state: ConnectionState): String = when (state) {
        ConnectionState.ONLINE -> getString(R.string.overlay_connection_online)
        ConnectionState.CONNECTING -> getString(R.string.overlay_connection_connecting)
        ConnectionState.RECONNECTING -> getString(R.string.overlay_connection_reconnecting)
        ConnectionState.OFFLINE -> getString(R.string.overlay_connection_offline)
        ConnectionState.ERROR -> getString(R.string.overlay_connection_error)
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = Intent(this, OverlayService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val mockSuffix = if (lastConnection.isMock) " · local demo" else ""
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText("${connectionText(lastConnection.state)}$mockSuffix · tap to open SquadChat")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.notification_action_stop), stopPending)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun updateNotification() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification())
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification update skipped.", e)
        }
    }

    // ---------------------------------------------------------------- settings + data

    private fun onSettingsChanged(newSettings: AppSettings) {
        val previous = settings
        settings = newSettings

        if (!newSettings.overlayEnabled) {
            stopSelf()
            return
        }

        applyPanelOpacity()

        if (newSettings.overlayMode != mode) {
            mode = newSettings.overlayMode
            if (!minimized && panelView != null) {
                applyPanelLayout()
                if (mode == OverlayMode.COMPACT) rebuildCompactMessages() else renderExpandedMessages()
                panelView?.post { repositionPanelFromSettings(animate = false, force = true) }
            }
        }

        val positionChanged = previous.anchor != newSettings.anchor ||
            previous.posX != newSettings.posX ||
            previous.posY != newSettings.posY
        if (positionChanged) {
            // A drag we saved ourselves lands on the current position, so this is a no-op.
            repositionPanelFromSettings(animate = previous.anchor != newSettings.anchor)
            repositionBubble()
        }
    }

    private fun onMessages(list: List<Message>) {
        val newMessages = if (!firstMessagesHandled) emptyList() else list.filter { it.id !in knownIds }
        knownIds.clear()
        list.forEach { knownIds.add(it.id) }
        firstMessagesHandled = true
        latestMessages = list

        if (minimized) {
            if (newMessages.isNotEmpty()) {
                unreadCount += newMessages.size
                updateBubbleBadge()
            }
            return
        }

        if (panelView == null) return

        if (mode == OverlayMode.COMPACT) {
            val startCount = compactRows.size
            newMessages.takeLast(COMPACT_MAX_VISIBLE).forEach { addCompactRow(it, fadeIn = true) }
            if (startCount == 0 && compactRows.isEmpty()) {
                // First fill after the panel was created or restored.
                latestMessages.takeLast(COMPACT_MAX_VISIBLE).forEach { addCompactRow(it, fadeIn = false) }
            }
            trimCompactRows()
            compactEmpty?.visibility = if (latestMessages.isEmpty()) View.VISIBLE else View.GONE
        } else {
            renderExpandedMessages()
            if (newMessages.isNotEmpty()) scrollExpandedToBottom()
        }
    }

    private fun onConnection(status: ConnectionStatus) {
        lastConnection = status
        val color = when (status.state) {
            ConnectionState.ONLINE -> COLOR_ONLINE
            ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> COLOR_CONNECTING
            ConnectionState.OFFLINE -> COLOR_OFFLINE
            ConnectionState.ERROR -> COLOR_ERROR
        }
        statusDot?.backgroundTintList = ColorStateList.valueOf(color)
        updateNotification()
    }

    // ---------------------------------------------------------------- panel

    @SuppressLint("ClickableViewAccessibility")
    private fun addPanel() {
        if (panelView != null) return
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_panel, null)
        bindPanelViews(view)

        val params = WindowManager.LayoutParams(
            if (mode == OverlayMode.EXPANDED) expandedWidthPx() else compactWidthPx(),
            if (mode == OverlayMode.EXPANDED) expandedHeightPx() else WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
        }
        panelParams = params
        panelView = view

        // Rough start position; exact clamped position is set right after layout.
        val s = settings
        params.x = ((s.anchor?.fx ?: s.posX) * screenW).roundToInt().coerceIn(0, screenW)
        params.y = ((s.anchor?.fy ?: s.posY) * screenH).roundToInt().coerceIn(0, screenH)

        applyPanelOpacity()
        applyPanelLayout()
        applyConnectionDot()
        view.setOnTouchListener(PanelDragListener())

        windowManager.addView(view, params)

        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val ime = insets.isVisible(WindowInsetsCompat.Type.ime())
            if (ime != imeVisible) {
                imeVisible = ime
                if (!ime) {
                    wantKeyboard = false
                    if (keyboardShifted) view.post { restorePanelAfterKeyboard() }
                }
            }
            insets
        }

        if (mode == OverlayMode.EXPANDED) renderExpandedMessages() else rebuildCompactMessages()

        view.post {
            repositionPanelFromSettings(animate = false, force = true)
            // Lightweight appear animation.
            view.alpha = 0f
            view.animate().alpha(1f).setDuration(150).start()
        }
    }

    private fun bindPanelViews(root: View) {
        compactContainer = root.findViewById(R.id.compact_container)
        expandedContainer = root.findViewById(R.id.expanded_container)
        compactMessages = root.findViewById(R.id.compact_messages)
        expandedMessages = root.findViewById(R.id.expanded_messages)
        expandedScroll = root.findViewById(R.id.expanded_scroll)
        compactEmpty = root.findViewById(R.id.compact_empty)
        expandedError = root.findViewById(R.id.expanded_error)
        inputEditText = root.findViewById(R.id.overlay_input)
        sendButton = root.findViewById(R.id.btn_send)
        statusDot = root.findViewById(R.id.status_dot)
        expandButton = root.findViewById(R.id.btn_expand)
        collapseButton = root.findViewById(R.id.btn_collapse)

        root.findViewById<ImageView>(R.id.btn_expand).setOnClickListener {
            container.settingsRepository.setOverlayMode(OverlayMode.EXPANDED)
        }
        root.findViewById<ImageView>(R.id.btn_collapse).setOnClickListener {
            finishTyping()
            container.settingsRepository.setOverlayMode(OverlayMode.COMPACT)
        }
        root.findViewById<ImageView>(R.id.btn_minimize).setOnClickListener {
            minimizeToBubble()
        }

        val input = root.findViewById<EditText>(R.id.overlay_input)
        // Start typing on touch-down. Moving the panel on focus would cancel the tap.
        input.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) beginTyping()
            false
        }
        // The overlay window only takes focus while the user is typing.
        // Show the keyboard when the window gains focus, and tidy up when it is lost.
        root.viewTreeObserver.addOnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) {
                inputEditText?.let { showKeyboardIfFocused(it) }
            } else if (wantKeyboard) {
                wantKeyboard = false
                if (keyboardShifted) root.post { restorePanelAfterKeyboard() }
            }
        }
        input.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == MotionEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE || enter) {
                sendOverlayMessage()
                true
            } else {
                false
            }
        }
        input.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == MotionEvent.ACTION_UP) {
                finishTyping()
                true
            } else {
                false
            }
        }
        root.findViewById<ImageView>(R.id.btn_send).setOnClickListener { sendOverlayMessage() }
    }

    private fun removePanel() {
        panelMoveAnimator?.cancel()
        panelMoveAnimator = null
        val view = panelView ?: return
        try {
            windowManager.removeView(view)
        } catch (e: Exception) {
            Log.w(TAG, "Panel already detached.", e)
        }
        panelView = null
        panelParams = null
        keyboardShifted = false
        imeVisible = false
    }

    /** Applies mode-dependent sizes and visibility to the panel window. */
    private fun applyPanelLayout() {
        val view = panelView ?: return
        val params = panelParams ?: return
        val expanded = mode == OverlayMode.EXPANDED

        compactContainer?.visibility = if (expanded) View.GONE else View.VISIBLE
        expandedContainer?.visibility = if (expanded) View.VISIBLE else View.GONE
        expandButton?.visibility = if (expanded) View.GONE else View.VISIBLE
        collapseButton?.visibility = if (expanded) View.VISIBLE else View.GONE

        params.width = if (expanded) expandedWidthPx() else compactWidthPx()
        params.height = if (expanded) expandedHeightPx() else WindowManager.LayoutParams.WRAP_CONTENT

        if (!expanded) {
            inputEditText?.let { hideKeyboard(it) }
            makeNotFocusable(params)
        }
        // Before addView the params are applied by addView itself.
        if (!view.isAttachedToWindow) return
        try {
            windowManager.updateViewLayout(view, params)
        } catch (e: Exception) {
            Log.w(TAG, "Could not update panel layout.", e)
        }
    }

    private fun applyPanelOpacity() {
        val background = panelView?.background?.mutate() ?: return
        background.alpha = (settings.overlayOpacity * 255f).roundToInt().coerceIn(0, 255)
    }

    private fun applyConnectionDot() {
        val color = when (lastConnection.state) {
            ConnectionState.ONLINE -> COLOR_ONLINE
            ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> COLOR_CONNECTING
            ConnectionState.OFFLINE -> COLOR_OFFLINE
            ConnectionState.ERROR -> COLOR_ERROR
        }
        statusDot?.backgroundTintList = ColorStateList.valueOf(color)
    }

    private fun repositionPanelFromSettings(animate: Boolean, force: Boolean = false) {
        val view = panelView ?: return
        val params = panelParams ?: return
        refreshScreenSize()
        val width = if (params.width > 0) params.width else view.width
        val height = if (view.height > 0) view.height else if (params.height > 0) params.height else 0
        val freeW = (screenW - width).coerceAtLeast(0)
        val freeH = (screenH - height).coerceAtLeast(0)
        val s = settings
        val fx = (s.anchor?.fx ?: s.posX).coerceIn(0f, 1f)
        val fy = (s.anchor?.fy ?: s.posY).coerceIn(0f, 1f)
        val targetX = (fx * freeW).roundToInt().coerceIn(0, freeW)
        val targetY = (fy * freeH).roundToInt().coerceIn(minPanelY(), freeH.coerceAtLeast(minPanelY()))
        if (!force && targetX == params.x && targetY == params.y) return
        keyboardShifted = false
        movePanelTo(targetX, targetY, animate)
    }

    private fun movePanelTo(x: Int, y: Int, animate: Boolean) {
        val view = panelView ?: return
        val params = panelParams ?: return
        if (params.x == x && params.y == y) return
        panelMoveAnimator?.cancel()
        if (!animate) {
            params.x = x
            params.y = y
            try {
                windowManager.updateViewLayout(view, params)
            } catch (e: Exception) {
                Log.w(TAG, "Could not move panel.", e)
            }
            return
        }
        val startX = params.x
        val startY = params.y
        panelMoveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 150L
            addUpdateListener { animator ->
                val t = animator.animatedValue as Float
                params.x = (startX + (x - startX) * t).roundToInt()
                params.y = (startY + (y - startY) * t).roundToInt()
                panelView?.let {
                    try {
                        windowManager.updateViewLayout(it, params)
                    } catch (_: Exception) {
                    }
                }
            }
            start()
        }
    }

    private fun savePanelPosition() {
        val params = panelParams ?: return
        val width = panelView?.width ?: 0
        val height = panelView?.height ?: 0
        val freeW = (screenW - width).coerceAtLeast(1)
        val freeH = (screenH - height).coerceAtLeast(1)
        val fx = (params.x.toFloat() / freeW).coerceIn(0f, 1f)
        val fy = (params.y.toFloat() / freeH).coerceIn(0f, 1f)
        container.settingsRepository.setPosition(fx, fy)
    }

    /** Drag the panel from any area that is not a button, list or text field. */
    private inner class PanelDragListener : View.OnTouchListener {
        private val touchSlop = ViewConfiguration.get(this@OverlayService).scaledTouchSlop
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val view = panelView ?: return false
            val params = panelParams ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        panelMoveAnimator?.cancel()
                    }
                    if (dragging) {
                        val width = view.width.coerceAtLeast(0)
                        val height = view.height.coerceAtLeast(0)
                        val maxX = (screenW - width).coerceAtLeast(0)
                        val maxY = (screenH - height).coerceAtLeast(minPanelY())
                        params.x = (startX + dx.toInt()).coerceIn(0, maxX)
                        params.y = (startY + dy.toInt()).coerceIn(minPanelY(), maxY.coerceAtLeast(minPanelY()))
                        try {
                            windowManager.updateViewLayout(view, params)
                        } catch (_: Exception) {
                        }
                    }
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) savePanelPosition()
                    dragging = false
                    return true
                }
            }
            return false
        }
    }

    // ---------------------------------------------------------------- compact mode

    private fun rebuildCompactMessages() {
        clearCompactRows()
        latestMessages.takeLast(COMPACT_MAX_VISIBLE).forEach { addCompactRow(it, fadeIn = false) }
        compactEmpty?.visibility = if (latestMessages.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun clearCompactRows() {
        val containerView = compactMessages ?: run {
            compactRows.clear()
            return
        }
        compactRows.values.forEach { row ->
            row.fadeJob?.cancel()
            row.view.animate().cancel()
            containerView.removeView(row.view)
        }
        compactRows.clear()
    }

    /** Adds one compact row. Each row owns its fade-out timer. */
    private fun addCompactRow(message: Message, fadeIn: Boolean) {
        val containerView = compactMessages ?: return
        if (compactRows.containsKey(message.id)) return
        val row = LayoutInflater.from(this).inflate(R.layout.item_overlay_message, containerView, false)
        bindMessageRow(row, message, compact = true)
        containerView.addView(row)
        if (fadeIn) {
            row.alpha = 0f
            row.animate().alpha(1f).setDuration(140L).start()
        }
        val entry = CompactRow(row)
        compactRows[message.id] = entry
        val durationMs = settings.displayDurationSec.coerceIn(
            AppSettings.MIN_DURATION_SEC,
            AppSettings.MAX_DURATION_SEC,
        ) * 1000L
        entry.fadeJob = scope.launch {
            delay(durationMs)
            row.animate()
                .alpha(0f)
                .setDuration(350L)
                .withEndAction {
                    if (compactRows[message.id] === entry) {
                        compactMessages?.removeView(row)
                        compactRows.remove(message.id)
                        compactEmpty?.visibility =
                            if (compactRows.isEmpty() && latestMessages.isEmpty()) View.VISIBLE else View.GONE
                    }
                }
                .start()
        }
    }

    private fun trimCompactRows() {
        val containerView = compactMessages ?: return
        while (compactRows.size > COMPACT_MAX_VISIBLE) {
            val oldest = compactRows.entries.first()
            oldest.value.fadeJob?.cancel()
            oldest.value.view.animate().cancel()
            containerView.removeView(oldest.value.view)
            compactRows.remove(oldest.key)
        }
    }

    // ---------------------------------------------------------------- expanded mode

    private fun renderExpandedMessages() {
        val containerView = expandedMessages ?: return
        containerView.removeAllViews()
        val tail = latestMessages.takeLast(EXPANDED_MAX_VISIBLE)
        if (tail.isEmpty()) {
            val empty = TextView(this).apply {
                text = getString(R.string.overlay_empty)
                setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                textSize = 11f
                gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, dp(18))
            }
            containerView.addView(empty)
            return
        }
        tail.forEach { message ->
            val row = LayoutInflater.from(this).inflate(R.layout.item_overlay_message, containerView, false)
            bindMessageRow(row, message, compact = false)
            containerView.addView(row)
        }
    }

    private fun scrollExpandedToBottom() {
        val scroll = expandedScroll ?: return
        val content = expandedMessages ?: return
        scroll.post {
            scroll.scrollTo(0, (content.height - scroll.height).coerceAtLeast(0))
        }
    }

    private fun showExpandedError(text: String) {
        expandedError?.text = text
        expandedError?.visibility = View.VISIBLE
    }

    private fun sendOverlayMessage() {
        val input = inputEditText ?: return
        val button = sendButton ?: return
        val text = input.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        if (text.length > MAX_MESSAGE_LENGTH) {
            showExpandedError("Message must be $MAX_MESSAGE_LENGTH characters or fewer.")
            return
        }
        expandedError?.visibility = View.GONE
        button.isEnabled = false
        input.isEnabled = false
        scope.launch {
            val result = container.chatRepository.sendMessage(text)
            button.isEnabled = true
            input.isEnabled = true
            result
                .onSuccess {
                    input.setText("")
                    finishTyping()
                }
                .onFailure { error ->
                    showExpandedError(error.message ?: getString(R.string.overlay_send_error))
                }
        }
    }

    // ---------------------------------------------------------------- row binding

    private fun bindMessageRow(row: View, message: Message, compact: Boolean) {
        val meta = row.findViewById<TextView>(R.id.msg_meta)
        val body = row.findViewById<TextView>(R.id.msg_text)
        val suffix = if (message.pending) " · sending…" else ""
        meta.text = "${message.senderUsername} · ${formatTime(message.createdAt)}$suffix"
        meta.setTextColor(senderColorInt(message.senderUsername))
        body.text = message.content
        if (compact) {
            meta.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 9f)
            body.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f)
            body.maxLines = 4
            body.ellipsize = TextUtils.TruncateAt.END
        } else {
            meta.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f)
            body.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
            body.maxLines = Int.MAX_VALUE
            body.ellipsize = null
        }
    }

    private fun senderColorInt(username: String): Int = when (username.trim().lowercase()) {
        "ace" -> 0xFFC4B5FD.toInt()
        "looter" -> 0xFF7DD3FC.toInt()
        "dark" -> 0xFFF0ABFC.toInt()
        "sankzi" -> 0xFF86EFAC.toInt()
        else -> 0xFF93C5FD.toInt()
    }

    // ---------------------------------------------------------------- keyboard

    private fun beginTyping() {
        val view = panelView ?: return
        val params = panelParams ?: return
        val input = inputEditText ?: return
        if (mode != OverlayMode.EXPANDED) return
        wantKeyboard = true
        if (params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0) {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            try {
                windowManager.updateViewLayout(view, params)
            } catch (_: Exception) {
            }
        }
        input.requestFocus()
        // The window may need a moment to gain focus; retry a couple of times.
        view.postDelayed({ showKeyboardIfFocused(input) }, 80L)
        view.postDelayed({ showKeyboardIfFocused(input) }, 320L)
    }

    private fun showKeyboardIfFocused(input: EditText) {
        val view = panelView ?: return
        if (!wantKeyboard || mode != OverlayMode.EXPANDED) return
        if (!view.hasWindowFocus()) return
        if (!input.hasFocus()) input.requestFocus()
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        } catch (_: Exception) {
        }
        ensurePanelAboveKeyboard()
    }

    private fun finishTyping() {
        wantKeyboard = false
        val input = inputEditText ?: return
        hideKeyboard(input)
        val view = panelView ?: return
        val params = panelParams ?: return
        makeNotFocusable(params)
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
        input.postDelayed({ restorePanelAfterKeyboard() }, 120L)
    }

    private fun hideKeyboard(input: EditText) {
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(input.windowToken, 0)
        } catch (_: Exception) {
        }
        input.clearFocus()
    }

    private fun makeNotFocusable(params: WindowManager.LayoutParams) {
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
    }

    /** If the expanded panel sits low on screen, lift it so the keyboard does not cover the input. */
    private fun ensurePanelAboveKeyboard() {
        val params = panelParams ?: return
        val view = panelView ?: return
        val height = view.height
        if (height <= 0) return
        if (params.y + height > screenH * 0.52f) {
            if (!keyboardShifted) {
                panelBaseX = params.x
                panelBaseY = params.y
                keyboardShifted = true
            }
            val targetY = dp(36).coerceAtMost((screenH - height).coerceAtLeast(0))
            movePanelTo(params.x, targetY, animate = true)
        }
        // Keep the text box reachable even if the panel was already near the top.
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val imeHeight = if (imm != null && imeVisible) (screenH * 0.4f).toInt() else 0
        if (imeHeight > 0 && params.y + height > screenH - imeHeight) {
            if (!keyboardShifted) {
                panelBaseX = params.x
                panelBaseY = params.y
                keyboardShifted = true
            }
            val targetY = (screenH - imeHeight - height - dp(8)).coerceAtLeast(dp(28))
            movePanelTo(params.x, targetY, animate = true)
        }
    }

    private fun restorePanelAfterKeyboard() {
        if (!keyboardShifted) return
        keyboardShifted = false
        val height = panelView?.height ?: 0
        val maxY = (screenH - height).coerceAtLeast(0)
        movePanelTo(panelBaseX.coerceIn(0, (screenW - (panelView?.width ?: 0)).coerceAtLeast(0)), panelBaseY.coerceIn(minPanelY(), maxY.coerceAtLeast(minPanelY())), animate = false)
    }

    // ---------------------------------------------------------------- bubble

    @SuppressLint("ClickableViewAccessibility")
    private fun addBubble() {
        if (bubbleView != null) return
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_bubble, null)
        bubbleBadge = view.findViewById(R.id.bubble_badge)
        val size = dp(48)
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        bubbleParams = params
        bubbleView = view
        refreshScreenSize()
        val s = settings
        val fx = (s.anchor?.fx ?: s.posX).coerceIn(0f, 1f)
        val fy = (s.anchor?.fy ?: s.posY).coerceIn(0f, 1f)
        params.x = (fx * (screenW - size).coerceAtLeast(0)).roundToInt()
        params.y = (fy * (screenH - size).coerceAtLeast(0)).roundToInt().coerceAtLeast(minPanelY())

        view.setOnTouchListener(BubbleTouchListener())
        windowManager.addView(view, params)
        updateBubbleBadge()
        view.alpha = 0f
        view.scaleX = 0.7f
        view.scaleY = 0.7f
        view.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(130L).start()
    }

    private fun removeBubble() {
        val view = bubbleView ?: return
        try {
            windowManager.removeView(view)
        } catch (e: Exception) {
            Log.w(TAG, "Bubble already detached.", e)
        }
        bubbleView = null
        bubbleParams = null
        bubbleBadge = null
    }

    private fun repositionBubble() {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        refreshScreenSize()
        val s = settings
        val fx = (s.anchor?.fx ?: s.posX).coerceIn(0f, 1f)
        val fy = (s.anchor?.fy ?: s.posY).coerceIn(0f, 1f)
        params.x = (fx * (screenW - params.width).coerceAtLeast(0)).roundToInt().coerceIn(0, (screenW - params.width).coerceAtLeast(0))
        params.y = (fy * (screenH - params.height).coerceAtLeast(0)).roundToInt().coerceIn(minPanelY(), (screenH - params.height).coerceAtLeast(minPanelY()))
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    private fun saveBubblePosition() {
        val params = bubbleParams ?: return
        val freeW = (screenW - params.width).coerceAtLeast(1)
        val freeH = (screenH - params.height).coerceAtLeast(1)
        container.settingsRepository.setPosition(
            (params.x.toFloat() / freeW).coerceIn(0f, 1f),
            (params.y.toFloat() / freeH).coerceIn(0f, 1f),
        )
    }

    private fun updateBubbleBadge() {
        val badge = bubbleBadge ?: return
        if (unreadCount <= 0) {
            badge.visibility = View.GONE
        } else {
            badge.text = if (unreadCount > 9) "9+" else unreadCount.toString()
            badge.visibility = View.VISIBLE
        }
    }

    private inner class BubbleTouchListener : View.OnTouchListener {
        private val touchSlop = ViewConfiguration.get(this@OverlayService).scaledTouchSlop
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val params = bubbleParams ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) moved = true
                    if (moved) {
                        params.x = (startX + dx.toInt()).coerceIn(0, (screenW - params.width).coerceAtLeast(0))
                        params.y = (startY + dy.toInt()).coerceIn(minPanelY(), (screenH - params.height).coerceAtLeast(minPanelY()))
                        try {
                            windowManager.updateViewLayout(v, params)
                        } catch (_: Exception) {
                        }
                    }
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (moved) {
                        if (event.actionMasked == MotionEvent.ACTION_UP) saveBubblePosition()
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        restoreFromBubble()
                    }
                    return true
                }
            }
            return false
        }
    }

    private fun minimizeToBubble() {
        finishTyping()
        clearCompactRows()
        removePanel()
        minimized = true
        unreadCount = 0
        addBubble()
    }

    private fun restoreFromBubble() {
        removeBubble()
        minimized = false
        unreadCount = 0
        addPanel()
    }

    // ---------------------------------------------------------------- helpers

    private fun refreshScreenSize() {
        val point = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            Point(bounds.width(), bounds.height())
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Point(metrics.widthPixels, metrics.heightPixels)
        }
        screenW = point.x
        screenH = point.y
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    /** Keep the panel and bubble below the status bar area. */
    private fun minPanelY(): Int = dp(28)

    private fun compactWidthPx(): Int {
        val target = (screenW * 0.33f).toInt()
        val min = dp(124).coerceAtMost((screenW * 0.6f).toInt())
        return target.coerceAtLeast(min)
    }

    private fun expandedWidthPx(): Int {
        val target = (screenW * 0.74f).toInt()
        val min = dp(240).coerceAtMost((screenW * 0.9f).toInt())
        val max = dp(420).coerceAtMost(screenW)
        return target.coerceIn(min, max.coerceAtLeast(min))
    }

    private fun expandedHeightPx(): Int = minOf(dp(300), (screenH * 0.42f).toInt()).coerceAtLeast(dp(180))

    companion object {
        private const val TAG = "OverlayService"
        const val ACTION_START = "com.squadchat.app.action.START_OVERLAY"
        const val ACTION_STOP = "com.squadchat.app.action.STOP_OVERLAY"

        private const val CHANNEL_ID = "squadchat_overlay"
        private const val NOTIFICATION_ID = 1001

        private const val COMPACT_MAX_VISIBLE = 3
        private const val EXPANDED_MAX_VISIBLE = 60

        private val COLOR_ONLINE = 0xFF4ADE80.toInt()
        private val COLOR_CONNECTING = 0xFFFBBF24.toInt()
        private val COLOR_OFFLINE = 0xFF94A3B8.toInt()
        private val COLOR_ERROR = 0xFFFF6B81.toInt()
    }
}
