package de.denn.manager

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dadb.AdbKeyPair
import dadb.Dadb
import de.denn.update.Updater
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Denn's Launcher Manager (Handy-Version): installiert/steuert den Launcher und Denn's IPTV APP
 * auf einem Fire TV per ADB ueber WLAN - ohne PC.
 */
class MainActivity : Activity() {

    companion object {
        const val PKG = "de.denn.launcher"
        const val SVC = "$PKG/$PKG.HomeRedirectService"
        val STOCK = listOf("com.amazon.tv.launcher", "com.amazon.firelauncher")
        const val IPTV_REPO = "Cooper81/Denn-s-IPTV"
        const val IPTV_PKG = "io.github.cooper81.denns_iptv"
        const val REQ_APK = 11
        const val REQ_BG = 12

        val BG = Color.parseColor("#07080F")
        val CARD = Color.parseColor("#151A2B")
        val CYAN = Color.parseColor("#22D3EE")
        val PURPLE = Color.parseColor("#8B5CF6")
        val PINK = Color.parseColor("#EC4899")
        val DIM = Color.parseColor("#8A93B2")
    }

    private lateinit var ipBox: EditText
    private lateinit var status: TextView
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private val buttons = ArrayList<Button>()
    private var dadb: Dadb? = null
    private val updater by lazy { Updater(this, "DennLauncherManager-Handy.apk") }
    private val prefs by lazy { getSharedPreferences("mgr", MODE_PRIVATE) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------ UI

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(24), dp(18), dp(12)) }
        scroll.addView(col)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        col.addView(android.widget.ImageView(this).apply { setImageResource(R.drawable.ic_logo) }, LinearLayout.LayoutParams(dp(150), dp(150)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        col.addView(text("Denn's Launcher Manager", 22f, Color.WHITE, true))
        col.addView(text("Fire TV per WLAN verwalten - ohne PC", 12f, DIM, false))

        col.addView(text("Fire TV IP-Adresse", 12f, DIM, false).also { pad(it, 14, 0) })
        ipBox = EditText(this).apply {
            setText(prefs.getString("ip", "192.168.2."))
            setTextColor(Color.WHITE); setHintTextColor(DIM); hint = "z. B. 192.168.2.101"
            inputType = InputType.TYPE_CLASS_PHONE
            background = rounded(CARD, 12); setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        col.addView(ipBox, lp())
        col.addView(button("Verbinden", true) { run("Verbinden") { connect() } }, lp())
        status = text("Nicht verbunden", 13f, DIM, false)
        col.addView(status)
        col.addView(text("Am Fire TV: Einstellungen > Mein Fire TV > Entwickleroptionen > ADB-Debugging einschalten. Beim ersten Verbinden am TV 'Immer zulassen' bestätigen.", 11f, DIM, false).also { pad(it, 4, 0) })

        col.addView(header("Launcher"))
        col.addView(button("Launcher installieren / aktualisieren", true) { run("Launcher installieren") { installLauncher() } }, lp())
        col.addView(button("Launcher aktivieren (Standard-Home)", false) { run("Launcher aktivieren") { activate() } }, lp())
        col.addView(button("Launcher deaktivieren (Amazon-Home zurück)", false) { run("Launcher deaktivieren") { deactivate() } }, lp())
        col.addView(button("Hintergrund & Animationen ...", true) {
            if (dadb == null) log("Erst 'Verbinden' tippen.") else StyleDialog(this).open()
        }, lp())
        col.addView(button("Eigenes Bild als Hintergrund ...", false) { pick("image/*", REQ_BG) }, lp())
        col.addView(button("Launcher komplett entfernen", false) { confirm("Launcher vom Fire TV komplett entfernen?\nDer Amazon-Launcher wird wieder aktiviert; Einstellungen und Hintergrund des Launchers werden gelöscht.") { run("Launcher entfernen") { removeAll() } } }, lp())

        col.addView(header("Denn's Apps"))
        col.addView(button("Denn's IPTV APP installieren / aktualisieren", true) { run("Denn's IPTV APP") { installRelease("Denn's IPTV", IPTV_REPO, IPTV_PKG) } }, lp())
        col.addView(button("Denn's Downloader installieren / aktualisieren", true) { run("Denn's Downloader") { installRelease("Denn's Downloader", "Cooper81/Denn-s-Downloader", "de.cooper81.denns_downloader") } }, lp())

        col.addView(header("Apps auf dem Fire TV"))
        col.addView(button("Live-Ansicht: Apps verschieben und ausblenden", true) {
            if (dadb == null) log("Erst 'Verbinden' tippen.") else startActivity(Intent(this, LiveActivity::class.java))
        }, lp())
        col.addView(button("Apps anzeigen / deinstallieren", false) { run("Apps laden") { showApps() } }, lp())
        col.addView(button("APK vom Handy installieren ...", false) { pick("*/*", REQ_APK) }, lp())
        col.addView(button("App von URL installieren ...", false) { askUrl() }, lp())

        col.addView(header("Manager"))
        col.addView(button("Nach Updates suchen", false) { updater.check(manual = true) }, lp())

        logView = TextView(this).apply {
            setTextColor(Color.LTGRAY); textSize = 11f; typeface = Typeface.MONOSPACE
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        logScroll = ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(logView) }
        root.addView(logScroll, LinearLayout.LayoutParams(-1, dp(170)))
        setContentView(root)
        root.postDelayed({ updater.check(manual = false) }, 2000)
    }

    private fun lp() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    private fun pad(v: View, top: Int, bottom: Int) = v.setPadding(0, dp(top), 0, dp(bottom))
    private fun rounded(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    private fun text(t: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun header(t: String) = text(t, 15f, CYAN, true).also { pad(it, 22, 2) }

    private fun button(t: String, primary: Boolean, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 14f
        minHeight = dp(48); stateListAnimator = null
        if (primary) {
            // dunkle Schrift auf dem hellen Verlauf = gut lesbar
            setTextColor(BG); setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(CYAN, PURPLE, PINK)).apply { cornerRadius = dp(14).toFloat() }
        } else {
            setTextColor(Color.WHITE)
            background = rounded(CARD, 14)
        }
        setOnClickListener { onClick() }
        buttons.add(this)
    }

    private fun confirm(msg: String, yes: () -> Unit) {
        AlertDialog.Builder(this).setMessage(msg)
            .setPositiveButton("Ja") { _, _ -> yes() }.setNegativeButton("Abbrechen", null).show()
    }

    private fun log(s: String) = runOnUiThread {
        logView.append(s + "\n")
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun setStatus(s: String) = runOnUiThread { status.text = s }

    private fun busy(b: Boolean) = runOnUiThread { buttons.forEach { it.isEnabled = !b; it.alpha = if (b) 0.5f else 1f } }

    private fun run(name: String, work: () -> Unit) {
        busy(true)
        Thread {
            try { log("> $name"); work() } catch (e: Exception) { log("FEHLER: ${e.message ?: e.javaClass.simpleName}") }
            finally { busy(false) }
        }.start()
    }

    private fun askUrl() {
        val box = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            hint = "https://…/app.apk"
            setSingleLine()
            setText(prefs.getString("url", ""))
        }
        AlertDialog.Builder(this).setTitle("App von URL installieren").setView(box)
            .setPositiveButton("Installieren") { _, _ ->
                val url = box.text.toString()
                prefs.edit().putString("url", url).apply()
                run("Von URL installieren") { installFromUrl(url) }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun installFromUrl(url: String) {
        if (!ready()) return
        log("Lade ${de.denn.update.UrlDownload.normalize(url)}")
        var last = 0
        val apk = de.denn.update.UrlDownload.fetch(url, File(cacheDir, "url")) { p ->
            if (p >= last + 25) { last = p; log("$p %") }
        } ?: return
        log(installApk(apk))
        apk.delete()
        showAppsSilently()
    }

    private fun pick(mime: String, req: Int) {
        startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = mime; addCategory(Intent.CATEGORY_OPENABLE) }, req)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            REQ_APK -> run("APK installieren") {
                val f = File(cacheDir, "pick.apk")
                contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                if (!ready()) return@run
                log(installApk(f)); showAppsSilently()
            }
            REQ_BG -> run("Hintergrund senden") { sendBackground(uri) }
        }
    }

    // ------------------------------------------------------------------ ADB

    private fun keyPair(): AdbKeyPair {
        val priv = File(filesDir, "adbkey"); val pub = File(filesDir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) AdbKeyPair.generate(priv, pub)
        return AdbKeyPair.read(priv, pub)
    }

    private fun connect() {
        val ip = ipBox.text.toString().trim()
        if (ip.length < 7) { log("Bitte die IP-Adresse des Fire TV eintragen."); return }
        prefs.edit().putString("ip", ip).apply()
        try { dadb?.close() } catch (_: Exception) {}
        dadb = null
        val host = ip.substringBefore(':'); val port = if (ip.contains(':')) ip.substringAfter(':').toInt() else 5555
        log("Verbinde mit $host:$port ... (am TV ggf. 'Immer zulassen' bestätigen)")
        val d = Dadb.create(host, port, keyPair())
        dadb = d
        Session.dadb = d
        val model = sh("getprop ro.product.model").trim()
        setStatus("Verbunden: $model")
        log("Verbunden: $model, Android ${sh("getprop ro.build.version.release").trim()}")
        refreshState()
    }

    private fun ready(): Boolean {
        val d = dadb
        if (d == null) { log("Erst 'Verbinden' tippen."); return false }
        return try { d.shell("echo ok").output.contains("ok") } catch (e: Exception) {
            log("Verbindung verloren - bitte erneut 'Verbinden' tippen."); false
        }
    }

    private fun sh(cmd: String): String {
        val r = dadb!!.shell(cmd)
        return r.allOutput.trim()
    }

    private fun installApk(f: File): String {
        val remote = "/data/local/tmp/_denn_install.apk"
        log("Sende ${f.name} (${f.length() / 1024} KB) ...")
        dadb!!.push(f, remote)
        val r = sh("pm install -r $remote")
        sh("rm $remote")
        return r
    }

    // ------------------------------------------------------------------ Launcher

    private fun services(): String { val c = sh("settings get secure enabled_accessibility_services").trim(); return if (c == "null") "" else c }
    private fun isOurs(s: String) = s.startsWith("$PKG/") && s.contains("HomeRedirectService")
    private fun redirectOn() = services().split(':').any { isOurs(it) }

    private fun enableRedirect() {
        var cur = services()
        if (!redirectOn()) cur = if (cur.isEmpty()) SVC else "$cur:$SVC"
        sh("settings put secure enabled_accessibility_services $cur")
        sh("settings put secure accessibility_enabled 1")
        // damit der Launcher die Weiterleitung nach seinen Updates selbst wieder einschalten kann
        sh("pm grant $PKG android.permission.WRITE_SECURE_SETTINGS")
    }

    private fun disableRedirect() {
        sh("pm revoke $PKG android.permission.WRITE_SECURE_SETTINGS")
        val keep = services().split(':').filter { it.isNotEmpty() && !isOurs(it) }
        if (keep.isEmpty()) sh("settings delete secure enabled_accessibility_services")
        else sh("settings put secure enabled_accessibility_services " + keep.joinToString(":"))
    }

    private fun installedStock(): List<String> { val all = sh("pm list packages"); return STOCK.filter { all.contains("package:$it") } }

    private fun enableStockIfDisabled() {
        val dis = sh("pm list packages -d")
        installedStock().filter { dis.contains("package:$it") }.forEach { log("Aktiviere $it: " + sh("pm enable $it")) }
    }

    private fun refreshState() {
        val installed = sh("pm list packages $PKG").contains("package:$PKG")
        val dis = sh("pm list packages -d")
        val active = redirectOn() || STOCK.any { dis.contains("package:$it") }
        log("Status: Launcher " + (if (installed) "installiert" else "nicht installiert") + ", " + (if (active) "AKTIV" else "nicht aktiv"))
    }

    private fun installLauncher() {
        if (!ready()) return
        val hadRedirect = redirectOn()
        val f = File(cacheDir, "launcher.apk")
        assets.open("launcher.apk").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        var res = installApk(f); log(res)
        if (res.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE") || res.contains("signatures do not match")) {
            log("Andere Signatur erkannt - alte Version wird entfernt und neu installiert (Launcher-Einstellungen werden zurückgesetzt).")
            log(sh("pm uninstall $PKG")); res = installApk(f); log(res)
        }
        if (hadRedirect) {
            sh("am start -n $PKG/.MainActivity"); Thread.sleep(2000)
            enableRedirect()
            log(if (redirectOn()) "Weiterleitung wieder eingeschaltet." else "Weiterleitung bitte erneut mit 'Launcher aktivieren' einschalten.")
        }
        refreshState()
    }

    private fun activate() {
        if (!ready()) return
        installedStock().forEach { log("Deaktiviere $it: " + sh("pm disable-user --user 0 $it").lines().first()) }
        val dis = sh("pm list packages -d")
        if (!STOCK.any { dis.contains("package:$it") }) {
            log("Amazon-Launcher ist geschützt - nutze Home-Weiterleitung per Bedienungshilfe.")
            enableRedirect()
            log(if (redirectOn()) "Weiterleitung ist eingeschaltet. Jetzt Home-Taste drücken."
                else "FEHLER: Weiterleitung nicht möglich (ältere Fire-OS-Version). Launcher bitte manuell aus der App-Liste starten.")
        }
        sh("input keyevent KEYCODE_HOME")
        log("Fertig. Mit 'Launcher deaktivieren' wird alles zurückgesetzt.")
        refreshState()
    }

    private fun deactivate() {
        if (!ready()) return
        disableRedirect(); enableStockIfDisabled(); sh("input keyevent KEYCODE_HOME"); refreshState()
    }

    private fun removeAll() {
        if (!ready()) return
        disableRedirect(); enableStockIfDisabled()
        log("Deinstalliere: " + sh("pm uninstall $PKG"))
        sh("input keyevent KEYCODE_HOME"); refreshState()
    }

    private fun sendBackground(uri: Uri) {
        if (!ready()) return
        val src = contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) } ?: run { log("Bild konnte nicht gelesen werden."); return }
        val out = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val s = maxOf(1920f / src.width, 1080f / src.height)
        val w = src.width * s; val h = src.height * s
        val dst = android.graphics.RectF((1920 - w) / 2, (1080 - h) / 2, (1920 + w) / 2, (1080 + h) / 2)
        Canvas(out).drawBitmap(src, null, dst, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        val tmp = File(cacheDir, "bg.jpg")
        tmp.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        val dir = "/sdcard/Android/data/$PKG/files"
        sh("mkdir -p $dir")
        dadb!!.push(tmp, "$dir/background.jpg")
        sh("touch $dir/background.jpg")
        log("Hintergrund gesendet. Er wird beim nächsten Öffnen des Launchers übernommen.")
    }

    // ------------------------------------------------------------------ Denn's IPTV APP

    private fun installedVersion(pkg: String): String =
        sh("dumpsys package $pkg").lines().map { it.trim() }.firstOrNull { it.startsWith("versionName=") }?.substring(12) ?: ""

    /** Neuestes GitHub-Release einer App holen und auf dem Fire TV installieren. */
    private fun installRelease(appName: String, repo: String, pkg: String) {
        if (!ready()) return
        val abi = if (sh("getprop ro.product.cpu.abilist").contains("arm64-v8a")) "arm64-v8a" else "armeabi-v7a"
        log("CPU-Architektur des Fire TV: $abi")
        val apk = try { downloadRelease(repo, abi) } catch (e: Exception) { log("Download fehlgeschlagen: ${e.message}"); return }
        val before = installedVersion(pkg)
        val res = installApk(apk); log(res)
        val after = installedVersion(pkg)
        when {
            res.contains("INSTALL_FAILED_OLDER_SDK") ->
                log("FEHLER: Diese Version von $appName braucht eine neuere Android-Version, als dieses Fire TV hat (Android ${sh("getprop ro.build.version.release").trim()}).")
            !res.contains("Success") || after.isEmpty() -> log("FEHLER: Installation fehlgeschlagen (siehe oben).")
            else -> log("$appName: " + (if (before.isEmpty()) "neu installiert" else "vorher $before") + " -> jetzt $after")
        }
    }

    private fun httpGet(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "DennLauncherManager"); c.connectTimeout = 15000; c.readTimeout = 60000
        return c.inputStream.use { it.readBytes() }
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun downloadRelease(repo: String, abi: String): File {
        val rel = JSONObject(String(httpGet("https://api.github.com/repos/$repo/releases/latest")))
        val tag = rel.getString("tag_name"); log("Neuestes Release: $tag")
        var url: String? = null; var name: String? = null; var sums: String? = null
        val assets = rel.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i); val n = a.getString("name"); val u = a.getString("browser_download_url")
            if (n.endsWith(".apk") && n.contains(abi)) { name = n; url = u }
            if (n == "SHA256SUMS.txt") sums = u
        }
        if (url == null || name == null) throw Exception("Keine APK für $abi im Release $tag")
        var expected: String? = null
        if (sums != null) String(httpGet(sums)).lines().forEach { l ->
            val p = l.trim().split(' ', '*').filter { it.isNotEmpty() }
            if (p.size >= 2 && p.last() == name) expected = p[0].lowercase()
        }
        log("Lade $name ...")
        val data = httpGet(url)
        if (expected != null) {
            if (sha256(data) != expected) throw Exception("Prüfsumme stimmt nicht - Download verworfen.")
            log("Prüfsumme (SHA-256) stimmt.")
        }
        return File(cacheDir, "release.apk").also { it.writeBytes(data) }
    }

    // ------------------------------------------------------------------ Apps

    private fun thirdParty(): List<String> =
        sh("pm list packages -3").lines().map { it.trim() }.filter { it.startsWith("package:") }.map { it.substring(8) }.sorted()

    private fun showAppsSilently() { if (ready()) log("${thirdParty().count { !it.contains(".overlay.") }} installierte Apps.") }

    /** App-Namen vom Fire TV holen (kleines Hilfsprogramm aus der Launcher-APK, ohne Installation). */
    private fun appLabels(): Map<String, String> = try {
        val f = File(cacheDir, "launcher.apk")
        assets.open("launcher.apk").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        val remote = "/data/local/tmp/_denn_labels.apk"
        dadb!!.push(f, remote)
        val out = sh("CLASSPATH=$remote app_process /system/bin de.denn.launcher.AppLabels")
        sh("rm $remote")
        out.lines().filter { it.contains('\t') }.associate { it.substringBefore('\t').trim() to it.substringAfter('\t').trim() }
    } catch (e: Exception) {
        log("App-Namen nicht lesbar: ${e.message}"); emptyMap()
    }

    private fun showApps() {
        if (!ready()) return
        val labels = appLabels()
        fun label(p: String) = labels[p]?.takeIf { it.isNotEmpty() } ?: p
        // Sprach-Overlays von Amazon sind keine Apps
        val apps = thirdParty().filter { !it.contains(".overlay.") }.sortedBy { label(it).lowercase() }
        val names = apps.map { p -> if (apps.count { label(it) == label(p) } > 1) "${label(p)} ($p)" else label(p) }
        log("${apps.size} installierte Apps.")
        runOnUiThread {
            AlertDialog.Builder(this).setTitle("Tippen zum Deinstallieren")
                .setItems(names.toTypedArray()) { _, i ->
                    val p = apps[i]
                    if (p == PKG) { log("Zum Entfernen des Launchers 'Launcher komplett entfernen' nutzen."); return@setItems }
                    confirm("${names[i]} deinstallieren?\n($p)") { run("Deinstalliere ${names[i]}") { if (ready()) log(sh("pm uninstall $p")) } }
                }.setNegativeButton("Schließen", null).show()
        }
    }
}
