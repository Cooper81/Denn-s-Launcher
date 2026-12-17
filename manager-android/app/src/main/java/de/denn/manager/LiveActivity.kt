package de.denn.manager

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import dadb.Dadb
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream

/** Verbindung, die die Hauptseite aufgebaut hat. */
object Session {
    @Volatile var dadb: Dadb? = null
}

/**
 * Live-Ansicht des Fire-TV-Launchers: zeigt das Raster wie auf dem Fernseher. Kacheln gedrückt halten und
 * ziehen = verschieben, antippen = ausblenden / deinstallieren. Jede Änderung erscheint sofort am TV.
 */
class LiveActivity : Activity() {

    private class App(val pkg: String, val label: String)

    private val visible = ArrayList<App>()
    private val hidden = ArrayList<App>()
    private var showHidden = false
    private var lastState = ""
    private var dragging = false

    private val io = Executors.newSingleThreadExecutor() // serialisiert alle ADB-Aufrufe
    private val pending = AtomicInteger(0)
    private val handler = Handler(Looper.getMainLooper())
    private val iconDir by lazy { File(cacheDir, "icons").apply { mkdirs() } }
    private val bitmaps = HashMap<String, Bitmap?>()

    private lateinit var rv: RecyclerView
    private lateinit var adapter: Adapter
    private lateinit var tabVisible: TextView
    private lateinit var tabHidden: TextView
    private lateinit var info: TextView
    private lateinit var touch: ItemTouchHelper

    private val poll = object : Runnable {
        override fun run() {
            if (pending.get() == 0 && !dragging) { pending.incrementAndGet(); io.execute { try { refresh(false) } finally { pending.decrementAndGet() } } }
            handler.postDelayed(this, 5000)
        }
    }

    private val dir = "/sdcard/Android/data/${MainActivity.PKG}/files/remote"
    private val remote = "am broadcast -n ${MainActivity.PKG}/.RemoteReceiver -a ${MainActivity.PKG}.REMOTE"

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------ UI

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = MainActivity.BG
        window.navigationBarColor = MainActivity.BG

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(MainActivity.BG); setPadding(dp(14), dp(18), dp(14), dp(8)) }

        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(label("‹", 30f, Color.WHITE, true).apply { setPadding(dp(8), 0, dp(16), 0); setOnClickListener { finish() } })
        top.addView(label("Live-Ansicht", 20f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(label("↻", 26f, MainActivity.CYAN, true).apply { setPadding(dp(14), 0, dp(8), 0); setOnClickListener { reload() } })
        root.addView(top)

        val tabs = LinearLayout(this).apply { setPadding(0, dp(12), 0, dp(6)) }
        tabVisible = tab { showHidden = false; update() }
        tabHidden = tab { showHidden = true; update() }
        tabs.addView(tabVisible, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        tabs.addView(tabHidden, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
        root.addView(tabs)

        info = label("", 12f, MainActivity.DIM, false).apply { setPadding(dp(2), dp(2), dp(2), dp(8)) }
        root.addView(info)

        rv = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@LiveActivity, 3)
            clipToPadding = false
            itemAnimator = null
        }
        adapter = Adapter()
        rv.adapter = adapter
        touch = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT, 0) {
            override fun getMovementFlags(r: RecyclerView, v: RecyclerView.ViewHolder) =
                if (showHidden) 0 else super.getMovementFlags(r, v)

            override fun onMove(r: RecyclerView, v: RecyclerView.ViewHolder, t: RecyclerView.ViewHolder): Boolean {
                val a = v.adapterPosition; val b = t.adapterPosition
                if (a < 0 || b < 0) return false
                visible.add(b, visible.removeAt(a))
                adapter.notifyItemMoved(a, b)
                return true
            }

            override fun onSwiped(v: RecyclerView.ViewHolder, direction: Int) {}

            override fun onSelectedChanged(v: RecyclerView.ViewHolder?, state: Int) {
                super.onSelectedChanged(v, state)
                if (state == ItemTouchHelper.ACTION_STATE_DRAG) { dragging = true; v?.itemView?.alpha = 0.7f }
            }

            override fun clearView(r: RecyclerView, v: RecyclerView.ViewHolder) {
                super.clearView(r, v)
                v.itemView.alpha = 1f
                if (dragging) { dragging = false; apply() }
            }
        })
        touch.attachToRecyclerView(rv)
        root.addView(rv, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        update()
    }

    private fun label(t: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun tab(onClick: () -> Unit) = TextView(this).apply {
        gravity = Gravity.CENTER; textSize = 14f
        setPadding(0, dp(12), 0, dp(12))
        setOnClickListener { onClick() }
    }

    private fun styleTab(t: TextView, text: String, selected: Boolean) {
        t.text = text
        if (selected) {
            t.setTextColor(MainActivity.BG); t.setTypeface(null, Typeface.BOLD)
            t.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(MainActivity.CYAN, MainActivity.PURPLE, MainActivity.PINK)).apply { cornerRadius = dp(14).toFloat() }
        } else {
            t.setTextColor(Color.WHITE); t.setTypeface(null, Typeface.NORMAL)
            t.background = GradientDrawable().apply { setColor(MainActivity.CARD); cornerRadius = dp(14).toFloat() }
        }
    }

    private fun update() {
        styleTab(tabVisible, "Sichtbar (${visible.size})", !showHidden)
        styleTab(tabHidden, "Ausgeblendet (${hidden.size})", showHidden)
        if (info.text.isEmpty() || info.text.startsWith("Gedrückt") || info.text.startsWith("Antippen")) {
            info.text = if (showHidden) "Antippen zum Einblenden oder Deinstallieren." else "Gedrückt halten und ziehen zum Verschieben, antippen für Ausblenden oder Deinstallieren."
        }
        adapter.notifyDataSetChanged()
    }

    private fun message(t: String) = runOnUiThread { info.text = t }
    private fun toast(t: String) = runOnUiThread { Toast.makeText(this, t, Toast.LENGTH_LONG).show() }

    override fun onResume() {
        super.onResume()
        reload()
        handler.postDelayed(poll, 5000)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(poll)
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ Karten

    private inner class Adapter : RecyclerView.Adapter<Adapter.VH>() {
        inner class VH(val card: LinearLayout, val icon: ImageView, val name: TextView) : RecyclerView.ViewHolder(card)

        private val list get() = if (showHidden) hidden else visible

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val card = LinearLayout(this@LiveActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(6), dp(8), dp(6), dp(8))
                background = GradientDrawable().apply { setColor(MainActivity.CARD); cornerRadius = dp(16).toFloat() }
                layoutParams = RecyclerView.LayoutParams(-1, -2).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
            }
            val icon = ImageView(this@LiveActivity).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            card.addView(icon, LinearLayout.LayoutParams(-1, dp(62)))
            val name = TextView(this@LiveActivity).apply {
                setTextColor(Color.WHITE); textSize = 12f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            }
            card.addView(name, LinearLayout.LayoutParams(-1, -2))
            return VH(card, icon, name)
        }

        override fun getItemCount() = list.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val app = list[position]
            h.name.text = app.label
            h.icon.setImageBitmap(bitmap(app.pkg))
            h.card.setOnClickListener {
                val p = h.adapterPosition
                if (p >= 0) onTap(list[p])
            }
        }
    }

    private fun bitmap(pkg: String): Bitmap? = bitmaps.getOrPut(pkg) {
        val f = File(iconDir, "$pkg.png")
        if (f.exists()) BitmapFactory.decodeFile(f.path) else null
    }

    private fun onTap(app: App) {
        val items = if (showHidden) arrayOf("Einblenden", "Deinstallieren") else arrayOf("Ausblenden", "Deinstallieren")
        AlertDialog.Builder(this).setTitle(app.label).setItems(items) { _, i ->
            when {
                i == 0 && showHidden -> { hidden.remove(app); visible.add(app); update(); apply() }
                i == 0 -> { visible.remove(app); hidden.add(app); update(); apply() }
                else -> AlertDialog.Builder(this).setMessage("${app.label} (${app.pkg}) vom Fire TV deinstallieren?")
                    .setPositiveButton("Deinstallieren") { _, _ -> uninstall(app) }
                    .setNegativeButton("Abbrechen", null).show()
            }
        }.setNegativeButton("Schließen", null).show()
    }

    // ------------------------------------------------------------------ ADB

    private fun sh(cmd: String): String {
        val d = Session.dadb ?: throw Exception("Nicht verbunden - auf der Hauptseite erst 'Verbinden'.")
        return d.shell(cmd).allOutput.trim()
    }

    private fun reload() {
        message("Lade vom Fire TV …")
        pending.incrementAndGet()
        io.execute { try { refresh(true) } catch (e: Exception) { message("Fehler: ${e.message}") } finally { pending.decrementAndGet() } }
    }

    /** Stand vom Fire TV holen. full = Launcher zum Neuschreiben auffordern (beim Öffnen und auf ↻). */
    private fun refresh(full: Boolean) {
        try {
            if (full) sh("$remote --es cmd export --ez icons true")
            val json = sh("cat $dir/state.json")
            if (!json.startsWith("{")) {
                message("Der Launcher auf dem Fire TV ist zu alt oder nicht installiert. Bitte zuerst 'Launcher installieren / aktualisieren'.")
                return
            }
            if (json == lastState && !full) return
            val apps = JSONObject(json).getJSONArray("apps")
            val v = ArrayList<App>(); val h = ArrayList<App>()
            val missing = ArrayList<String>()
            for (i in 0 until apps.length()) {
                val o = apps.getJSONObject(i)
                val a = App(o.getString("p"), o.getString("l"))
                (if (o.getInt("h") == 1) h else v).add(a)
                if (!File(iconDir, "${a.pkg}.png").exists()) missing.add(a.pkg)
            }
            if (missing.isNotEmpty() || full) pullIcons(missing.isNotEmpty() && !full)
            lastState = json
            runOnUiThread {
                if (dragging || pending.get() > 1) return@runOnUiThread
                bitmaps.clear()
                visible.clear(); visible.addAll(v); hidden.clear(); hidden.addAll(h)
                info.text = ""
                update()
            }
        } catch (e: Exception) {
            if (full) message("Fehler: ${e.message}")
        }
    }

    private fun pullIcons(exportFirst: Boolean) {
        if (exportFirst) sh("$remote --es cmd export --ez icons true")
        val zip = File(cacheDir, "icons.zip")
        Session.dadb!!.pull(zip, "$dir/icons.zip")
        ZipInputStream(zip.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                File(iconDir, e.name).outputStream().use { z.copyTo(it) }
            }
        }
    }

    private fun apply() {
        val order = visible.joinToString(",") { it.pkg }.ifEmpty { "-" }
        val hide = hidden.joinToString(",") { it.pkg }.ifEmpty { "-" }
        pending.incrementAndGet()
        io.execute {
            try {
                sh("$remote --es cmd apply --es order '$order' --es hidden '$hide'")
                lastState = sh("cat $dir/state.json")
            } catch (e: Exception) {
                toast("Änderung nicht übertragen: ${e.message}")
            } finally {
                pending.decrementAndGet()
            }
        }
    }

    private fun uninstall(app: App) {
        pending.incrementAndGet()
        io.execute {
            try {
                val r = sh("pm uninstall ${app.pkg}")
                if (r.contains("Success")) {
                    runOnUiThread { visible.remove(app); hidden.remove(app); update(); info.text = "${app.label} deinstalliert." }
                    sh("$remote --es cmd export")
                    lastState = sh("cat $dir/state.json")
                } else toast("${app.label} lässt sich nicht deinstallieren: $r")
            } catch (e: Exception) {
                toast("Fehler: ${e.message}")
            } finally {
                pending.decrementAndGet()
            }
        }
    }
}
