package de.denn.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import de.denn.update.Updater
import de.denn.update.UrlDownload
import java.util.concurrent.atomic.AtomicBoolean
import android.text.InputType
import android.widget.EditText
import java.io.File

class AppEntry(val pkg: String, val label: String, val ri: ResolveInfo, val launch: Intent)

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var bg: ImageView
    private lateinit var effects: AnimationView
    private var shownBackground = ""
    private lateinit var rv: RecyclerView
    private lateinit var adapter: AppAdapter
    private val apps = ArrayList<AppEntry>()
    private var movingPkg: String? = null
    private val updater by lazy { Updater(this, "DennsLauncher.apk") }
    private val updateCheck = Runnable { if (hasWindowFocus() && movingPkg == null) updater.check(manual = false) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        /** Laufende Instanz, damit Änderungen des Managers sofort sichtbar werden. */
        @Volatile var current: MainActivity? = null
    }

    /** Wird eine App installiert oder entfernt, während der Launcher offen ist, kommt kein onResume. */
    private val packageChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (movingPkg != null) return
            val focused = rv.focusedChild?.let { rv.getChildAdapterPosition(it) } ?: -1
            loadApps()
            // der Cursor bleibt, wo er war
            if (focused >= 0) rv.post {
                rv.findViewHolderForAdapterPosition(focused.coerceAtMost(apps.size - 1))?.itemView?.requestFocus()
            }
        }
    }

    fun reloadFromRemote() {
        applyBackground()
        loadApps()
        focusFirstTile()
    }

    override fun onDestroy() {
        unregisterReceiver(packageChanges)
        if (current === this) current = null
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("launcher", Context.MODE_PRIVATE)
        getExternalFilesDir(null) // legt /sdcard/Android/data/<pkg>/files an (für Hintergrund per PC)

        val root = FrameLayout(this)
        bg = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        root.addView(bg, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        root.addView(View(this).apply { setBackgroundColor(Color.argb(60, 0, 0, 0)) },
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        effects = AnimationView(this)
        root.addView(effects, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(48), dp(28), dp(48), dp(16))
        }
        content.addView(buildHeader())

        rv = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@MainActivity, Design.COLUMNS)
            clipToPadding = false
            setPadding(0, dp(16), 0, dp(24))
            itemAnimator = null
        }
        adapter = AppAdapter()
        rv.adapter = adapter
        content.addView(rv, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(content)
        setContentView(root)
        registerReceiver(packageChanges, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
    }

    override fun onResume() {
        super.onResume()
        current = this
        applyBackground()
        effects.start()
        loadApps()
        if (movingPkg == null) focusFirstTile()
        // wie in der IPTV-App: kurz nach dem Start nach Updates schauen
        rv.postDelayed(updateCheck, 4000)
    }

    override fun onPause() {
        super.onPause()
        effects.stop()
        rv.removeCallbacks(updateCheck)
    }

    /** Cursor auf die erste Kachel oben links (sonst landet er oben auf dem "+"). */
    private fun focusFirstTile() {
        rv.scrollToPosition(0)
        // erst nach dem Neuaufbau des Rasters existiert die Kachel
        rv.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                rv.viewTreeObserver.removeOnPreDrawListener(this)
                rv.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
                return true
            }
        })
        rv.invalidate()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (movingPkg == null) rv.scrollToPosition(0)
    }

    @Deprecated("Launcher darf nicht per Zurück beendet werden")
    override fun onBackPressed() { /* Home-Screen: nichts tun */ }

    // ---------------------------------------------------------------- Header

    private fun buildHeader(): View {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(ImageView(this).apply { setImageResource(R.drawable.ic_logo) },
            LinearLayout.LayoutParams(dp(64), dp(64)).apply { rightMargin = dp(12) })
        val title = SpannableString("DENN'S LAUNCHER").apply {
            setSpan(ForegroundColorSpan(Design.TEXT), 0, 6, 0)
            setSpan(ForegroundColorSpan(Design.CYAN), 7, 15, 0)
        }
        row.addView(TextView(this).apply {
            text = title; textSize = 24f; typeface = Typeface.DEFAULT_BOLD; letterSpacing = 0.12f
        }, LinearLayout.LayoutParams(0, -2, 1f))

        // Uhrzeit + Datum rechts, wie in der IPTV-App
        val clockCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        clockCol.addView(TextClock(this).apply {
            format24Hour = "HH:mm"; format12Hour = "HH:mm"
            setTextColor(Design.TEXT); textSize = 24f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.END
        })
        clockCol.addView(TextClock(this).apply {
            format24Hour = "EEEE, d. MMMM yyyy"; format12Hour = "EEEE, d. MMMM yyyy"
            setTextColor(Design.TEXT_DIM); textSize = 12f; gravity = Gravity.END
        })
        row.addView(clockCol, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })

        row.addView(iconButton(R.drawable.ic_add) { showInstallDialog() })
        row.addView(iconButton(R.drawable.ic_image) { showBackgroundDialog() })
        row.addView(iconButton(R.drawable.ic_tune) { showSettingsDialog() })
        return row
    }

    /** Karte mit Glas-Look; fokussiert: Verlaufsrand Cyan -> Violett -> Pink. */
    private fun cardBg(focused: Boolean, radius: Int = Design.CARD_RADIUS_DP): android.graphics.drawable.Drawable {
        val r = dp(radius).toFloat()
        val fill = GradientDrawable().apply {
            cornerRadius = r
            setColor(if (focused) Design.CARD_FOCUS else Design.CARD)
            if (!focused) setStroke(dp(1), Design.CARD_BORDER)
        }
        if (!focused) return fill
        val border = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, Design.GRADIENT).apply { cornerRadius = r }
        return LayerDrawable(arrayOf(border, fill)).apply { setLayerInset(1, dp(3), dp(3), dp(3), dp(3)) }
    }

    private fun iconButton(res: Int, onClick: () -> Unit) = ImageView(this).apply {
        setImageResource(res)
        setPadding(dp(11), dp(11), dp(11), dp(11))
        isFocusable = true; isClickable = true
        background = cardBg(false, 22)
        layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply { leftMargin = dp(10) }
        setOnFocusChangeListener { v, f ->
            v.background = cardBg(f, 22)
            v.animate().scaleX(if (f) 1.12f else 1f).scaleY(if (f) 1.12f else 1f).setDuration(120).start()
        }
        setOnClickListener { onClick() }
    }

    // ------------------------------------------------------------ App-Liste

    private fun loadApps() {
        val pm = packageManager
        val found = LinkedHashMap<String, AppEntry>()
        for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val q = Intent(Intent.ACTION_MAIN).addCategory(cat)
            for (ri in pm.queryIntentActivities(q, 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg == packageName || found.containsKey(pkg)) continue
                val launch = Intent(Intent.ACTION_MAIN).addCategory(cat)
                    .setClassName(pkg, ri.activityInfo.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                found[pkg] = AppEntry(pkg, ri.loadLabel(pm).toString(), ri, launch)
            }
        }
        val hidden = hiddenSet()
        hiddenApps.clear()
        hiddenApps.addAll(found.values.filter { it.pkg in hidden }.sortedBy { it.label.lowercase() })
        found.keys.removeAll(hidden)
        val saved = (prefs.getString("order", "") ?: "").split(",").filter { it.isNotEmpty() }
        val sorted = ArrayList<AppEntry>()
        saved.forEach { p -> found.remove(p)?.let { sorted.add(it) } }
        sorted.addAll(found.values.sortedBy { it.label.lowercase() })
        apps.clear(); apps.addAll(sorted)
        adapter.notifyDataSetChanged()
    }

    private fun saveOrder() {
        val order = apps.map { it.pkg } + hiddenApps.map { it.pkg }
        prefs.edit().putString("order", order.joinToString(",")).apply()
    }

    // ------------------------------------------------------------ Ausblenden

    private val hiddenApps = ArrayList<AppEntry>()

    private fun hiddenSet(): Set<String> = prefs.getStringSet("hidden", emptySet()) ?: emptySet()

    private fun setHidden(pkgs: Set<String>) {
        prefs.edit().putStringSet("hidden", HashSet(pkgs)).apply()
        loadApps()
        rv.post { rv.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
    }

    private fun showSettingsDialog() {
        val items = arrayOf("Ausgeblendete Apps (${hiddenApps.size}) …", "Fire-TV-Einstellungen …", "Nach Updates suchen …")
        AlertDialog.Builder(this).setTitle("Einstellungen").setItems(items) { _, i ->
            when (i) {
                0 -> showHiddenDialog()
                1 -> showSystemSettingsDialog()
                2 -> updater.check(manual = true)
            }
        }.show()
    }

    /**
     * Auf dem Fire TV führt ACTION_SETTINGS nur zu einer Attrappe. Deshalb werden die einzelnen
     * Einstellungsseiten von Amazon direkt angesprungen. Einige sind für fremde Apps gesperrt.
     */
    private fun showSystemSettingsDialog() {
        val st = "com.amazon.tv.settings.v2"
        val entries: List<Pair<String, Intent>> = listOf(
            "Netzwerk / WLAN" to Intent().setClassName(st, "$st.tv.network.NetworkActivity"),
            "Mein Fire TV (Gerät & Info)" to Intent().setClassName(st, "$st.tv.device.DeviceActivity"),
            "Apps verwalten" to Intent().setClassName(st, "$st.tv.applications.ApplicationsActivity"),
            "Controller & Bluetooth" to Intent().setClassName(st, "$st.tv.controllers_bluetooth_devices.ControllersAndBluetoothActivity"),
            "Weitere (Anzeige, Töne, Barrierefreiheit) …" to Intent(),
        )
        AlertDialog.Builder(this).setTitle("Fire-TV-Einstellungen")
            .setItems(entries.map { it.first }.toTypedArray()) { _, i ->
                if (entries[i].second.component == null) {
                    Toast.makeText(this, "Diese Seiten sperrt Amazon für fremde Apps. " +
                            "Öffne sie über das Zahnrad der Amazon-Oberfläche.", Toast.LENGTH_LONG).show()
                    return@setItems
                }
                try {
                    startActivity(entries[i].second.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    Toast.makeText(this, "${entries[i].first}: von Amazon für Apps gesperrt. " +
                            "Öffne es über das Zahnrad der Amazon-Oberfläche.", Toast.LENGTH_LONG).show()
                }
            }.show()
    }

    private fun showHiddenDialog() {
        if (hiddenApps.isEmpty()) {
            Toast.makeText(this, "Keine ausgeblendeten Apps", Toast.LENGTH_SHORT).show()
            return
        }
        val names = hiddenApps.map { it.label } + "Alle wieder einblenden"
        AlertDialog.Builder(this).setTitle("Zum Einblenden auswählen").setItems(names.toTypedArray()) { _, i ->
            if (i == hiddenApps.size) {
                setHidden(emptySet())
                Toast.makeText(this, "Alle Apps wieder sichtbar", Toast.LENGTH_SHORT).show()
            } else {
                val e = hiddenApps[i]
                setHidden(hiddenSet() - e.pkg)
                Toast.makeText(this, "${e.label} ist wieder sichtbar", Toast.LENGTH_SHORT).show()
            }
        }.show()
    }

    inner class VH(val card: LinearLayout, val icon: ImageView, val name: TextView) : RecyclerView.ViewHolder(card)

    inner class AppAdapter : RecyclerView.Adapter<VH>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val card = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(8), dp(8), dp(8), dp(10))
                isFocusable = true; isClickable = true; isLongClickable = true
                background = cardBg(false)
                layoutParams = RecyclerView.LayoutParams(-1, -2).apply { setMargins(dp(8), dp(8), dp(8), dp(8)) }
            }
            val icon = ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            card.addView(icon, LinearLayout.LayoutParams(-1, dp(100)))
            val name = TextView(this@MainActivity).apply {
                setTextColor(Design.TEXT); textSize = 14f; gravity = Gravity.CENTER
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            }
            card.addView(name, LinearLayout.LayoutParams(-1, -2))
            return VH(card, icon, name)
        }

        override fun getItemCount() = apps.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val e = apps[position]
            val pm = packageManager
            h.icon.setImageDrawable(e.ri.activityInfo.loadBanner(pm) ?: e.ri.loadIcon(pm))
            h.name.text = e.label
            val moving = movingPkg == e.pkg
            applyFocusLook(h.card, h.card.hasFocus() || moving)

            h.card.setOnFocusChangeListener { v, f -> applyFocusLook(v, f || movingPkg == e.pkg) }
            h.card.setOnClickListener {
                if (movingPkg != null) return@setOnClickListener
                try { startActivity(e.launch) } catch (ex: Exception) {
                    Toast.makeText(this@MainActivity, "Konnte ${e.label} nicht starten", Toast.LENGTH_SHORT).show()
                }
            }
            h.card.setOnLongClickListener { if (movingPkg == null) showAppMenu(e); true }
            h.card.setOnKeyListener { _, keyCode, ev -> handleKey(h, keyCode, ev) }
        }
    }

    private fun applyFocusLook(v: View, on: Boolean) {
        v.background = cardBg(on)
        val s = if (on) Design.FOCUS_SCALE else 1f
        v.animate().scaleX(s).scaleY(s).setDuration(120).start()
        v.elevation = if (on) dp(8).toFloat() else 0f
    }

    private fun handleKey(h: VH, keyCode: Int, ev: KeyEvent): Boolean {
        val pos = h.bindingAdapterPosition
        if (pos == RecyclerView.NO_POSITION) return false
        val e = apps[pos]
        if (ev.action != KeyEvent.ACTION_DOWN) return movingPkg != null && movingPkg == e.pkg
        if (movingPkg == e.pkg) {
            val target = when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> pos - 1
                KeyEvent.KEYCODE_DPAD_RIGHT -> pos + 1
                KeyEvent.KEYCODE_DPAD_UP -> pos - Design.COLUMNS
                KeyEvent.KEYCODE_DPAD_DOWN -> pos + Design.COLUMNS
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> {
                    movingPkg = null; saveOrder(); adapter.notifyItemChanged(pos)
                    Toast.makeText(this, "Position gespeichert", Toast.LENGTH_SHORT).show()
                    return true
                }
                else -> return true
            }
            if (target in 0 until apps.size) {
                apps.add(target, apps.removeAt(pos))
                adapter.notifyItemMoved(pos, target)
                rv.scrollToPosition(target)
                rv.post { rv.findViewHolderForAdapterPosition(target)?.itemView?.requestFocus() }
            }
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) { showAppMenu(e); return true }
        return false
    }

    private fun showAppMenu(e: AppEntry) {
        val items = arrayOf("Öffnen", "Verschieben", "Ausblenden", "Deinstallieren", "App-Info")
        AlertDialog.Builder(this).setTitle(e.label).setItems(items) { _, i ->
            when (i) {
                0 -> startActivity(e.launch)
                1 -> {
                    movingPkg = e.pkg
                    adapter.notifyDataSetChanged()
                    val idx = apps.indexOfFirst { it.pkg == e.pkg }
                    rv.post { rv.findViewHolderForAdapterPosition(idx)?.itemView?.requestFocus() }
                    Toast.makeText(this, "Mit Pfeiltasten verschieben, OK zum Speichern", Toast.LENGTH_LONG).show()
                }
                2 -> {
                    setHidden(hiddenSet() + e.pkg)
                    Toast.makeText(this, "${e.label} ausgeblendet - wieder einblenden über das Regler-Symbol oben", Toast.LENGTH_LONG).show()
                }
                3 -> startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${e.pkg}")))
                4 -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${e.pkg}")))
            }
        }.show()
    }

    // ------------------------------------------------------------ Installieren

    private fun showInstallDialog() {
        val items = arrayOf("Amazon Appstore öffnen", "APK aus Download-Ordner installieren", "App von URL installieren …")
        AlertDialog.Builder(this).setTitle("Apps installieren").setItems(items) { _, i ->
            when (i) {
                0 -> openAppstore()
                1 -> showApkList()
                2 -> showUrlDialog()
            }
        }.show()
    }

    private fun showUrlDialog() {
        val box = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            hint = "https://…/app.apk"
            setSingleLine()
            setText(prefs.getString("url", ""))
        }
        AlertDialog.Builder(this).setTitle("App von URL installieren").setView(box)
            .setPositiveButton("Laden") { _, _ -> installFromUrl(box.text.toString()) }
            .setNegativeButton("Abbrechen", null)
            .show()
        box.requestFocus()
    }

    private fun installFromUrl(url: String) {
        prefs.edit().putString("url", url).apply()
        val cancelled = AtomicBoolean(false)
        val progress = AlertDialog.Builder(this).setTitle("App von URL installieren").setMessage("Wird geladen …")
            .setCancelable(false)
            .setNegativeButton("Abbrechen") { _, _ -> cancelled.set(true) }
            .show()
        Thread {
            try {
                val dir = File(getExternalFilesDir(null), "update")
                val file = UrlDownload.fetch(url, dir, cancelled) { p -> runOnUiThread { progress.setMessage("Wird geladen … $p %") } }
                runOnUiThread { progress.dismiss(); if (file != null) Updater.install(this, file) }
            } catch (e: Exception) {
                runOnUiThread {
                    progress.dismiss()
                    Toast.makeText(this, "Download fehlgeschlagen: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun openAppstore() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("amzn://apps/android?s=")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            val l = packageManager.getLaunchIntentForPackage("com.amazon.venezia")
            if (l != null) startActivity(l) else Toast.makeText(this, "Appstore nicht gefunden", Toast.LENGTH_LONG).show()
        }
    }

    private fun showApkList() {
        val dirs = listOf(
            File("/sdcard/Download"), File("/sdcard/Downloads"),
            File("/sdcard/Android/data/$packageName/files"),
        )
        val apks = dirs.flatMap { it.listFiles { f -> f.extension.equals("apk", true) }?.toList() ?: emptyList() }
        if (apks.isEmpty()) {
            Toast.makeText(this, "Keine APK in /sdcard/Download gefunden (ADB-Push über den PC-Manager möglich)", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this).setTitle("APK wählen").setItems(apks.map { it.name }.toTypedArray()) { _, i ->
            val uri = FileProvider.getUriForFile(this, "$packageName.files", apks[i])
            startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }.show()
    }

    // ------------------------------------------------------------ Hintergrund

    /** Hintergrund und Animation in einem Dialog; Links/Rechts auf der Fernbedienung wechselt die Seite. */
    private fun showBackgroundDialog() {
        var page = 0
        var ids = listOf<String>()
        val list = ListView(this).apply { choiceMode = ListView.CHOICE_MODE_SINGLE }
        fun tab() = TextView(this).apply {
            textSize = 18f; gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val tabs = listOf(tab().apply { text = "◀  Hintergrund" }, tab().apply { text = "Animation  ▶" })
        val head = LinearLayout(this).apply { setPadding(dp(16), dp(12), dp(16), dp(8)) }
        tabs.forEach { head.addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), 0, dp(4), 0) }) }

        fun show(n: Int) {
            page = n
            val entries: List<Pair<String, String>>
            val current: String
            if (n == 0) {
                entries = Backgrounds.list(this)
                current = Backgrounds.current(this)
            } else {
                entries = listOf("" to "Keine") + AnimationView.ALL
                current = AnimationView.current(this).firstOrNull() ?: ""
            }
            ids = entries.map { it.first }
            list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_single_choice, entries.map { it.second })
            val checked = ids.indexOf(current).coerceAtLeast(0)
            list.setItemChecked(checked, true)
            list.setSelection(checked)
            tabs.forEachIndexed { i, t ->
                val on = i == n
                t.setTextColor(if (on) Design.BG_DARK else Design.TEXT)
                t.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
                t.background = if (on) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, Design.GRADIENT)
                    .apply { cornerRadius = dp(14).toFloat() } else null
            }
        }

        list.setOnItemClickListener { _, _, i, _ ->
            if (page == 0) {
                prefs.edit().putString("bg", ids[i]).apply()
            } else {
                prefs.edit().putStringSet("anim", if (ids[i].isEmpty()) HashSet() else hashSetOf(ids[i])).apply()
            }
            applyBackground()
        }
        tabs.forEachIndexed { i, t -> t.setOnClickListener { show(i) } }
        show(0)

        val dialog = AlertDialog.Builder(this).setCustomTitle(head).setView(list).setPositiveButton("Fertig", null).create()
        dialog.setOnKeyListener { _, code, event ->
            if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_DOWN) {
                show(if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else 0)
                list.requestFocus()
            }
            true
        }
        dialog.show()
        list.requestFocus()
    }

    private fun applyBackground() {
        val f = Backgrounds.customFile(this)
        // neu vom Manager geschicktes Bild automatisch übernehmen
        if (f.exists() && f.lastModified() != prefs.getLong("bg_stamp", 0L)) {
            prefs.edit().putString("bg", "custom").putLong("bg_stamp", f.lastModified()).apply()
        }
        val choice = Backgrounds.current(this)
        val key = if (choice == "custom") "custom${f.lastModified()}" else choice
        if (key != shownBackground) {
            shownBackground = key
            bg.setImageDrawable(Backgrounds.drawable(this, choice))
        }
        effects.setEffects(AnimationView.current(this))
    }
}
