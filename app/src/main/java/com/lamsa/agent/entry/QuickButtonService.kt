package com.lamsa.agent.entry

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Toast
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.widget.QuickAskMode
import com.lamsa.agent.widget.WidgetLinks

/**
 * The floating quick button: a small circle over every app; a tap opens the quick-ask sheet, a long press
 * hides it again. It is a TYPE_APPLICATION_OVERLAY of our own app, switched on from Settings, and its
 * position is remembered. It only opens the ask sheet — it never runs anything by itself.
 */
class QuickButtonService : Service() {

    private var view: View? = null
    private var wm: WindowManager? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (view == null) show()
        return START_NOT_STICKY
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun show() {
        val metrics = resources.displayMetrics
        val size = (BUBBLE_DP * metrics.density).toInt()
        val margin = (MARGIN_DP * metrics.density).toInt()
        val maxX = (metrics.widthPixels - size - margin).coerceAtLeast(margin)
        val maxY = (metrics.heightPixels - size - margin).coerceAtLeast(margin)
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val (x, y) = if (prefs.contains(KEY_X)) {
            QuickEntry.clampBubble(prefs.getInt(KEY_X, maxX), prefs.getInt(KEY_Y, maxY), size, metrics.widthPixels, metrics.heightPixels, margin)
        } else {
            maxX to metrics.heightPixels / 3
        }

        val circle = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ACCENT) }
        val dot = View(this).apply { background = circle; alpha = 0.85f }
        val lp = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }

        val handler = Handler(Looper.getMainLooper())
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        var hidden = false
        val vibrate = {
            val v = getSystemService(Vibrator::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v?.vibrate(VibrationEffect.createOneShot(30L, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
        val hide = {
            hidden = true
            vibrate()
            Toast.makeText(this, tr("Floating button hidden — turn it back on in Settings"), Toast.LENGTH_SHORT).show()
            prefs.edit().putBoolean(KEY_ENABLED, false).apply()
            stopSelf()
        }
        dot.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY; startX = lp.x; startY = lp.y
                    moved = false; hidden = false
                    handler.postDelayed(hide, 600L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!moved && dx * dx + dy * dy > slop.toFloat() * slop) {
                        moved = true
                        handler.removeCallbacks(hide)
                    }
                    if (moved) {
                        val (nx, ny) = QuickEntry.clampBubble(startX + dx.toInt(), startY + dy.toInt(), size, metrics.widthPixels, metrics.heightPixels, margin)
                        lp.x = nx
                        lp.y = ny
                        runCatching { wm?.updateViewLayout(dot, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(hide)
                    when {
                        hidden -> {}
                        moved -> prefs.edit().putInt(KEY_X, lp.x).putInt(KEY_Y, lp.y).apply()
                        else -> runCatching { startActivity(WidgetLinks.quickAsk(this, QuickAskMode.ASK)) }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(hide)
                    true
                }
                else -> false
            }
        }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        if (runCatching {
                wm?.addView(dot, lp)
                view = dot
            }.isFailure
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        view?.let { v -> runCatching { wm?.removeView(v) } }
        view = null
        super.onDestroy()
    }

    companion object {
        private const val PREFS = "lamsa_quick_button"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_X = "x"
        private const val KEY_Y = "y"
        private const val BUBBLE_DP = 44
        private const val MARGIN_DP = 8
        private const val ACCENT = 0xFF8B5CF6.toInt()

        /** Whether the user last left the floating button on; the overlay itself needs the draw-over permission. */
        fun enabled(context: Context) =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

        /** Turns the floating button on (after the permission is granted) or off, and remembers the choice. */
        fun setEnabled(context: Context, on: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, on).apply()
            if (on) {
                if (Settings.canDrawOverlays(context)) {
                    runCatching { context.startService(Intent(context, QuickButtonService::class.java)) }
                }
            } else {
                context.stopService(Intent(context, QuickButtonService::class.java))
            }
        }

        /** Restarts the overlay when the process starts again, only while the app itself is coming to the front. */
        fun ensureStarted(context: Context) {
            if (enabled(context) && Settings.canDrawOverlays(context)) {
                runCatching { context.startService(Intent(context, QuickButtonService::class.java)) }
            }
        }
    }
}
