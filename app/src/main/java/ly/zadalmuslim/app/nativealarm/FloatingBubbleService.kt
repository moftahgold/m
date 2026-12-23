package ly.zadalmuslim.app.nativealarm

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import ly.zadalmuslim.app.MainActivity
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.NusukPreferences
import kotlin.math.abs

class FloatingBubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null
    private var currentCategory: String = "morning"
    private var unlockReceiverRegistered: Boolean = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_USER_PRESENT || action == Intent.ACTION_SCREEN_ON) {
                val prefs = NusukPreferences(this@FloatingBubbleService)
                val pending = prefs.getPendingAdhkarBubbleCategory()
                if (pending == null) {
                    dismissOnly(clearPending = false)
                    return
                }
                currentCategory = pending
                val title = if (currentCategory == "evening") {
                    getString(R.string.bubble_evening_title)
                } else {
                    getString(R.string.bubble_morning_title)
                }
                if (Settings.canDrawOverlays(this@FloatingBubbleService)) {
                    showOrUpdateBubble(title)
                    if (action == Intent.ACTION_USER_PRESENT) {
                        vibrateSubtleNotice()
                    }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        registerUnlockReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = NusukPreferences(this)
        val resolvedCategory = if (intent == null) {
            prefs.getPendingAdhkarBubbleCategory()
        } else {
            val cat = intent.getStringExtra(EXTRA_CATEGORY) ?: "morning"
            prefs.setPendingAdhkarBubble(cat, System.currentTimeMillis())
            cat
        }

        if (resolvedCategory == null) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        currentCategory = resolvedCategory
        PermissionHelper.ensureNotificationChannels(this)

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_OPEN_ADHKAR, currentCategory)
        }
        val pi = PendingIntent.getActivity(
            this,
            5101,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (currentCategory == "evening") {
            getString(R.string.bubble_evening_title)
        } else {
            getString(R.string.bubble_morning_title)
        }
        val notification = NotificationCompat.Builder(this, PermissionHelper.CHANNEL_BUBBLE_FGS)
            .setSmallIcon(R.drawable.ic_stat_mosque)
            .setContentTitle(getString(R.string.bubble_notif_title, title))
            .setContentText(getString(R.string.bubble_notif_text))
            .setOngoing(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onSuccess {
            Log.i(TAG, "FloatingBubbleService: startForeground succeeded category=$currentCategory")
        }.onFailure { err ->
            Log.e(TAG, "FloatingBubbleService: startForeground failed category=$currentCategory", err)
        }.isSuccess

        if (!started || !Settings.canDrawOverlays(this)) {
            AlarmReceiver.postAdhkarFallbackNotification(this, currentCategory)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        // If device is locked or screen is off (typical for Morning Adhkar at dawn),
        // also post a visible lock-screen reminder notification AND keep service sticky so
        // the bubble immediately attaches/refreshes upon ACTION_USER_PRESENT unlock.
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isLockedOrScreenOff = (km?.isKeyguardLocked == true) || (pm?.isInteractive == false)
        if (isLockedOrScreenOff) {
            AlarmReceiver.postAdhkarFallbackNotification(this, currentCategory)
        }

        val added = showOrUpdateBubble(title)
        if (!added && !isLockedOrScreenOff) {
            AlarmReceiver.postAdhkarFallbackNotification(this, currentCategory)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!isLockedOrScreenOff) {
            vibrateSubtleNotice()
        }
        return START_STICKY
    }

    private fun registerUnlockReceiver() {
        if (unlockReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                unlockReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            unlockReceiverRegistered = true
        }.onFailure { err ->
            Log.w(TAG, "FloatingBubbleService: registerUnlockReceiver failed", err)
        }
    }

    private fun showOrUpdateBubble(title: String): Boolean {
        if (windowManager == null) {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        }
        removeBubbleViewOnly()

        val dp = { v: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                v.toFloat(),
                resources.displayMetrics
            ).toInt()
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            elevation = dp(10).toFloat()
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF065F46.toInt(), 0xFF047857.toInt())
            ).apply {
                cornerRadius = dp(32).toFloat()
                setStroke(dp(2), 0xFFFBBF24.toInt())
            }
            contentDescription = getString(R.string.bubble_cd_open, title)
        }

        val badge = TextView(this).apply {
            text = if (currentCategory == "evening") "☾" else "☀"
            textSize = 18f
            setTextColor(0xFFFDE68A.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(2), dp(6), dp(2))
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
        }

        val titleView = TextView(this).apply {
            text = title
            textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(0xFFFFFFFF.toInt())
        }

        val subView = TextView(this).apply {
            text = getString(R.string.bubble_tap_to_read)
            textSize = 11f
            setTextColor(0xFFD1FAE5.toInt())
        }

        val closeBtn = TextView(this).apply {
            text = "✕"
            textSize = 13f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(0xFFD1FAE5.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            contentDescription = getString(R.string.bubble_cd_close)
            setOnClickListener {
                dismissOnly(clearPending = true)
            }
        }

        textCol.addView(titleView)
        textCol.addView(subView)
        container.addView(badge)
        container.addView(textCol)
        container.addView(closeBtn)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(20)
            y = dp(180)
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        isDragging = true
                    }
                    if (isDragging) {
                        params.x = initialX + dx
                        params.y = initialY + dy
                        runCatching { windowManager?.updateViewLayout(container, params) }
                            .onFailure { err -> Log.w(TAG, "FloatingBubbleService: updateViewLayout failed", err) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        openAdhkarAndDismiss()
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = container
        val added = runCatching { windowManager?.addView(container, params) }
            .onFailure { err -> Log.w(TAG, "FloatingBubbleService: addView failed", err) }
            .isSuccess
        if (!added) {
            bubbleView = null
        }
        return added
    }

    private fun vibrateSubtleNotice() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(90L)
            }
        }.onFailure { err ->
            Log.w(TAG, "FloatingBubbleService: vibrateSubtleNotice failed", err)
        }
    }

    private fun openAdhkarAndDismiss() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_OPEN_ADHKAR, currentCategory)
        }
        val opened = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentCreatorBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                val pi = PendingIntent.getActivity(
                    this,
                    5102,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    options.toBundle()
                )
                val senderOptions = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                pi.send(this, 0, null, null, null, null, senderOptions.toBundle())
            } else {
                startActivity(openIntent)
            }
        }.onFailure { err ->
            Log.w(TAG, "FloatingBubbleService: openAdhkarAndDismiss failed", err)
        }.isSuccess
        if (!opened) {
            AlarmReceiver.postAdhkarFallbackNotification(this, currentCategory)
            dismissOnly(clearPending = false)
            return
        }
        dismissOnly(clearPending = true)
    }

    private fun dismissOnly(clearPending: Boolean) {
        if (clearPending) {
            NusukPreferences(this).clearPendingAdhkarBubble()
            cancelAdhkarReminderNotifications(this)
        }
        removeBubbleViewOnly()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun removeBubbleViewOnly() {
        bubbleView?.let { view ->
            runCatching { windowManager?.removeView(view) }
                .onFailure { err -> Log.w(TAG, "FloatingBubbleService: removeView failed", err) }
        }
        bubbleView = null
    }

    override fun onDestroy() {
        if (unlockReceiverRegistered) {
            runCatching { unregisterReceiver(unlockReceiver) }
                .onFailure { err -> Log.w(TAG, "FloatingBubbleService: unregisterReceiver failed", err) }
            unlockReceiverRegistered = false
        }
        removeBubbleViewOnly()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ZadAlarm"
        const val EXTRA_CATEGORY = "extra_bubble_category"
        const val NOTIFICATION_ID = 5101

        fun cancelAdhkarReminderNotifications(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.cancel(4001)
            nm.cancel(4002)
        }
    }
}
