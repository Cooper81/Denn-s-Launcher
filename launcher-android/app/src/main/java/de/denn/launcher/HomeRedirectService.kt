package de.denn.launcher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File

/**
 * Fire OS erlaubt es nicht, den Amazon-Launcher abzuschalten. Dieser Dienst erkennt, wenn der
 * Amazon-Launcher im Vordergrund ist (z. B. nach der Home-Taste), und startet dann den
 * eigenen Launcher. Er liest keine Inhalte, nur den Paketnamen des vordersten Fensters.
 *
 * Android verzögert Starts aus dem Hintergrund nach der Home-Taste um ca. 5 s. Während dieser
 * Zeit blendet der Dienst ein Vollbild mit Hintergrund und Logo ein, damit man nicht die
 * Amazon-Oberfläche sieht.
 */
class HomeRedirectService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastStart = 0L
    private var running = false
    private var pending = false
    private var overlay: View? = null

    private val poll = object : Runnable {
        override fun run() {
            if (!running) return
            check("poll")
            handler.postDelayed(this, POLL_MS)
        }
    }

    private val hideTimeout = Runnable { hideOverlay() }

    override fun onServiceConnected() {
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                    AccessibilityEvent.TYPE_VIEW_FOCUSED or
                    AccessibilityEvent.TYPE_WINDOWS_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 0
            flags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        }
        running = true
        handler.removeCallbacks(poll)
        handler.post(poll)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event != null) check("event")
    }

    private fun frontPackage(): String? {
        rootInActiveWindow?.packageName?.toString()?.let { return it }
        return windows?.firstOrNull { it.isActive || it.isFocused }?.root?.packageName?.toString()
    }

    private fun check(source: String) {
        val front = frontPackage() ?: return
        if (front !in STOCK) {
            // Eigener Launcher oder andere App vorn -> Überblendung weg, Zustand zurücksetzen
            pending = false
            hideOverlay()
            return
        }
        val now = System.currentTimeMillis()
        if (pending && now - lastStart < 8000) return
        pending = true
        lastStart = now
        Log.i(TAG, "Amazon-Launcher vorn ($source) -> starte eigenen Launcher")
        showOverlay()
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }

    // ------------------------------------------------------------ Überblendung

    private fun showOverlay() {
        if (overlay != null) return
        try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val v = buildOverlay()
            val lp = WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.OPAQUE
            )
            wm.addView(v, lp)
            overlay = v
            handler.removeCallbacks(hideTimeout)
            handler.postDelayed(hideTimeout, 9000) // Sicherheitsnetz
        } catch (e: Exception) {
            Log.w(TAG, "Überblendung nicht möglich: ${e.message}")
        }
    }

    private fun hideOverlay() {
        val v = overlay ?: return
        overlay = null
        handler.removeCallbacks(hideTimeout)
        try {
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v)
        } catch (_: Exception) {
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildOverlay(): View {
        val root = FrameLayout(this)
        root.background = backgroundDrawable()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        col.addView(ImageView(this).apply { setImageResource(R.drawable.ic_logo) },
            LinearLayout.LayoutParams(dp(240), dp(240)))
        // Der Schriftzug ist Teil des Logos
        col.addView(TextView(this).apply {
            text = "Wird geladen …"
            setTextColor(Design.TEXT_DIM); textSize = 14f; gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }, LinearLayout.LayoutParams(-2, -2))
        root.addView(col, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        return root
    }

    /** Gleicher Hintergrund wie im Launcher (Preset oder vom PC gesendetes Bild). */
    private fun backgroundDrawable(): Drawable {
        val prefs = getSharedPreferences("launcher", Context.MODE_PRIVATE)
        val choice = prefs.getString("bg", "preset:0") ?: "preset:0"
        val f = File(getExternalFilesDir(null), "background.jpg")
        if (choice == "custom" && f.exists()) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, bounds)
            val o = BitmapFactory.Options().apply { inSampleSize = 1 }
            while (bounds.outWidth / o.inSampleSize > 1920) o.inSampleSize *= 2
            BitmapFactory.decodeFile(f.path, o)?.let { return BitmapDrawable(resources, it) }
        }
        val idx = (choice.substringAfter("preset:", "0").toIntOrNull() ?: 0).coerceIn(0, Design.PRESETS.size - 1)
        return GradientDrawable(GradientDrawable.Orientation.BL_TR, Design.PRESETS[idx].second)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(poll)
        hideOverlay()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "HomeRedirect"
        private const val POLL_MS = 300L
        private val STOCK = setOf("com.amazon.tv.launcher", "com.amazon.firelauncher")
    }
}
