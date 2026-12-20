package de.denn.update

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Update-Fenster im Aussehen von Denn's IPTV: Karte, "Das ist neu", Fortschrittsbalken, runde Knöpfe. */
internal class UpdateDialog(
    private val activity: Activity,
    version: String,
    installed: String,
    fileName: String,
    size: Long,
    notes: String,
    private val canSkip: Boolean,
    private val onSkip: () -> Unit,
    /** Lädt die APK (im Hintergrund-Thread); null = abgebrochen. */
    private val download: (AtomicBoolean, (Int) -> Unit) -> File?,
) {
    private val surface = Color.parseColor("#131523")
    private val outline = Color.parseColor("#34385A")
    private val muted = Color.parseColor("#A3A7CB")
    private val textColor = Color.parseColor("#F5F6FD")
    private val cyan = Color.parseColor("#22D3EE")
    private val brand = intArrayOf(cyan, Color.parseColor("#8B5CF6"), Color.parseColor("#EC4899"))
    private val buttonColors = intArrayOf(Color.parseColor("#0E9DB5"), Color.parseColor("#7C4DEB"), Color.parseColor("#D6337F"))

    private val dialog = Dialog(activity)
    private val message: TextView
    private val barBack: LinearLayout
    private val barFill: View
    private val barRest: View
    private val buttons = LinearLayout(activity)
    private var file: File? = null
    private var cancelled = AtomicBoolean(false)

    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    private fun box(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun gradient(colors: IntArray, radius: Int) =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply { cornerRadius = dp(radius).toFloat() }

    private fun label(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(activity).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun gap(v: View, top: Int = 12) = v.apply {
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
    }

    init {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = box(surface, 18, outline)
            setPadding(dp(24), dp(22), dp(24), dp(18))
        }
        val head = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(label("⤓", 26f, cyan, true))
        head.addView(label("Update auf $version", 21f, textColor).apply { setPadding(dp(12), 0, 0, 0) })
        card.addView(head)

        // Mittelteil scrollt, falls er nicht auf den Bildschirm passt
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        body.addView(gap(label("Installiert: $installed", 14f, muted)))
        if (size > 0) body.addView(gap(label("Datei: $fileName (${String.format("%.1f MB", size / 1048576.0)})", 14f, muted)))
        if (notes.isNotEmpty()) {
            body.addView(gap(label("Das ist neu", 16f, textColor, true)))
            body.addView(gap(label(notes.lines().joinToString("\n") { if (it.startsWith("- ")) "• " + it.substring(2) else it }, 14f, muted)))
        }
        val maxBody = (activity.resources.displayMetrics.heightPixels * 0.45).toInt()
        val scroll = object : ScrollView(activity) {
            override fun onMeasure(w: Int, h: Int) =
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxBody, MeasureSpec.AT_MOST))
        }
        scroll.addView(body)
        card.addView(scroll)

        barBack = LinearLayout(activity).apply { background = box(outline, 3); visibility = View.GONE }
        barFill = View(activity).apply { background = box(cyan, 3) }
        barRest = View(activity)
        barBack.addView(barFill, LinearLayout.LayoutParams(0, -1, 0f))
        barBack.addView(barRest, LinearLayout.LayoutParams(0, -1, 100f))
        card.addView(barBack, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(14) })

        message = gap(label("", 14f, textColor)) as TextView
        message.visibility = View.GONE
        card.addView(message)

        // der angewählte Knopf wird etwas größer und darf dabei nicht abgeschnitten werden
        card.clipChildren = false; card.clipToPadding = false; buttons.clipChildren = false
        card.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(card)
        dialog.setCanceledOnTouchOutside(false) // ein Fehltipp daneben soll den Download nicht abbrechen
        dialog.setOnCancelListener { cancelled.set(true) }
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    }

    fun show() {
        idle()
        dialog.show()
        val screen = activity.resources.displayMetrics.widthPixels
        dialog.window?.setLayout(minOf(screen - dp(24), dp(520)), -2)
    }

    /** Runder Knopf; angewählt mit Verlaufsrand wie in der IPTV-App. */
    private fun pill(t: String, primary: Boolean, onClick: () -> Unit): TextView {
        val view = label(t, 15f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(11), dp(20), dp(11))
            isFocusable = true; isClickable = true
            setOnClickListener { onClick() }
        }
        fun style(focused: Boolean): Drawable {
            val inner = if (primary) gradient(buttonColors, 40)
                else if (focused) gradient(intArrayOf(Color.parseColor("#155E73"), Color.parseColor("#3B3589")), 40)
                else box(Color.parseColor("#20233A"), 40, outline)
            if (!focused) return inner
            return LayerDrawable(arrayOf(gradient(brand, 40), inner)).apply { setLayerInset(1, dp(3), dp(3), dp(3), dp(3)) }
        }
        view.background = style(false)
        view.setOnFocusChangeListener { v, f ->
            v.background = style(f)
            v.animate().scaleX(if (f) 1.05f else 1f).scaleY(if (f) 1.05f else 1f).setDuration(100).start()
        }
        return view
    }

    private fun setButtons(vararg list: TextView) {
        // auf schmalen Handys untereinander
        val narrow = activity.resources.displayMetrics.widthPixels < dp(520) && list.size > 2
        buttons.removeAllViews()
        buttons.orientation = if (narrow) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        buttons.gravity = Gravity.END
        for (b in list) buttons.addView(b, LinearLayout.LayoutParams(if (narrow) -1 else -2, -2).apply {
            if (narrow) topMargin = dp(8) else leftMargin = dp(10)
        })
        // erst wenn das Fenster steht, sonst bekommt der Knopf am Fernseher keine Markierung
        list.lastOrNull()?.let { focusWhenReady(it) }
    }

    /** Android gibt einem Knopf erst den Fokus, wenn er eine Größe hat - also nach dem Zeichnen-Aufbau. */
    private fun focusWhenReady(view: View) {
        view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                view.viewTreeObserver.removeOnPreDrawListener(this)
                view.post { view.requestFocus() }
                return true
            }
        })
    }

    private fun idle() {
        val list = ArrayList<TextView>()
        if (canSkip) list.add(pill("Überspringen", false) { onSkip(); dialog.dismiss() })
        list.add(pill("Später", false) { dialog.dismiss() })
        list.add(pill("⤓  Jetzt aktualisieren", true) { load() })
        setButtons(*list.toTypedArray())
    }

    private fun say(t: String) { message.text = t; message.visibility = View.VISIBLE }

    private fun progress(percent: Int) {
        (barFill.layoutParams as LinearLayout.LayoutParams).weight = percent.toFloat()
        (barRest.layoutParams as LinearLayout.LayoutParams).weight = (100 - percent).toFloat()
        barBack.requestLayout()
        say("Wird geladen … $percent %")
    }

    private fun load() {
        cancelled = AtomicBoolean(false)
        val stop = cancelled
        barBack.visibility = View.VISIBLE
        progress(0)
        setButtons(pill("Abbrechen", false) {
            stop.set(true)
            barBack.visibility = View.GONE; message.visibility = View.GONE
            idle()
        })
        Thread {
            try {
                val loaded = download(stop) { p -> activity.runOnUiThread { if (!stop.get()) progress(p) } }
                activity.runOnUiThread {
                    if (loaded == null || stop.get() || activity.isFinishing) return@runOnUiThread
                    file = loaded
                    barBack.visibility = View.GONE
                    say("Bestätige jetzt die Installation. Fragt Android nach einer Erlaubnis für unbekannte Apps, " +
                        "schalte sie ein und tippe danach auf „Installieren“.")
                    setButtons(
                        pill("Später", false) { dialog.dismiss() },
                        pill("Installieren", true) { file?.let { Updater.install(activity, it) } },
                    )
                    Updater.install(activity, loaded)
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (stop.get()) return@runOnUiThread
                    barBack.visibility = View.GONE
                    say("Update fehlgeschlagen: ${e.message}")
                    idle()
                }
            }
        }.start()
    }
}
