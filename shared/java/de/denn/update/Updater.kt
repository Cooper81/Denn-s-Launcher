package de.denn.update

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Selbst-Update über das neueste GitHub-Release (wie in Denn's IPTV): Changelog zeigen,
 * auf Wunsch laden, Prüfsumme prüfen, Android-Installer öffnen.
 *
 * @param asset Dateiname der APK dieser App im Release
 */
class Updater(private val activity: Activity, private val asset: String) {

    private class Release(val version: String, val notes: String, val url: String, val sumsUrl: String?)

    private val prefs = activity.getSharedPreferences("update", Context.MODE_PRIVATE)

    companion object {
        private const val LATEST = "https://api.github.com/repos/Cooper81/Denn-s-Launcher/releases/latest"
        private const val PAUSE_MS = 6 * 60 * 60 * 1000L
        private var lastCheck = 0L

        /** Android-Installer für eine heruntergeladene APK öffnen. */
        fun install(activity: Activity, file: File) {
            // Vor Android 7 versteht der Installer nur file:-Adressen
            val uri = if (Build.VERSION.SDK_INT < 24) Uri.fromFile(file)
            else FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)
            try {
                activity.startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                Toast.makeText(activity, "Installer nicht gefunden: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }

        fun isNewer(remote: String, local: String): Boolean {
            val r = remote.trimStart('v').split('.').map { it.toIntOrNull() ?: 0 }
            val l = local.trimStart('v').split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(r.size, l.size)) {
                val d = (r.getOrNull(i) ?: 0) - (l.getOrNull(i) ?: 0)
                if (d != 0) return d > 0
            }
            return false
        }
    }

    private val installed: String
        get() = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "0"

    /** Automatische Suche (manual = false) bleibt bei Fehlern und ohne Update still. */
    fun check(manual: Boolean) {
        val now = System.currentTimeMillis()
        if (!manual && now - lastCheck < PAUSE_MS) return
        lastCheck = now
        if (manual) toast("Suche nach Updates …")
        Thread {
            val release = try { latest() } catch (e: Exception) {
                lastCheck = 0L
                if (manual) toast("Update-Suche nicht möglich: ${e.message}")
                return@Thread
            }
            activity.runOnUiThread {
                if (activity.isFinishing) return@runOnUiThread
                if (release == null || !isNewer(release.version, installed)) {
                    if (manual) toast("Version $installed ist auf dem neuesten Stand.")
                } else if (manual || prefs.getString("skipped", "") != release.version) {
                    offer(release, canSkip = !manual)
                }
            }
        }.start()
    }

    private fun toast(t: String) = activity.runOnUiThread { Toast.makeText(activity, t, Toast.LENGTH_LONG).show() }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        setRequestProperty("User-Agent", "DennLauncher")
        connectTimeout = 15000
        readTimeout = 60000
    }

    private fun text(url: String) = open(url).inputStream.use { String(it.readBytes(), Charsets.UTF_8) }

    private fun latest(): Release? {
        val json = JSONObject(text(LATEST))
        val assets = json.getJSONArray("assets")
        var url: String? = null
        var sums: String? = null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            when (a.getString("name")) {
                asset -> url = a.getString("browser_download_url")
                "SHA256SUMS.txt" -> sums = a.getString("browser_download_url")
            }
        }
        val notes = json.optString("body").replace("**", "").replace("\r", "").trim()
        return url?.let { Release(json.getString("tag_name").trimStart('v'), notes, it, sums) }
    }

    private fun offer(r: Release, canSkip: Boolean) {
        val b = AlertDialog.Builder(activity)
            .setTitle("Update auf ${r.version}")
            .setMessage("Installiert: $installed\n\nDas ist neu:\n${r.notes}")
            .setPositiveButton("Jetzt aktualisieren") { _, _ -> download(r) }
            .setNegativeButton("Später", null)
        if (canSkip) b.setNeutralButton("Überspringen") { _, _ -> prefs.edit().putString("skipped", r.version).apply() }
        b.show()
    }

    private fun download(r: Release) {
        val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Update auf ${r.version}")
            .setMessage("Wird geladen … 0 %")
            .setCancelable(false)
            .setNegativeButton("Abbrechen") { _, _ -> cancelled.set(true) }
            .show()
        Thread {
            try {
                val dir = File(activity.getExternalFilesDir(null), "update").apply { mkdirs() }
                val file = File(dir, asset)
                val digest = MessageDigest.getInstance("SHA-256")
                val connection = open(r.url)
                val total = connection.contentLength
                var done = 0L
                var shown = -1
                connection.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (!cancelled.get()) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            done += n
                            val percent = if (total > 0) (done * 100 / total).toInt() else 0
                            if (percent != shown) {
                                shown = percent
                                activity.runOnUiThread { dialog.setMessage("Wird geladen … $percent %") }
                            }
                        }
                    }
                }
                if (cancelled.get()) { file.delete(); return@Thread }
                val expected = r.sumsUrl?.let { url ->
                    text(url).lines().map { it.trim().split(' ', '*').filter(String::isNotEmpty) }
                        .firstOrNull { it.size >= 2 && it.last() == asset }?.first()?.lowercase()
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (expected != null && expected != actual) {
                    file.delete()
                    throw Exception("Prüfsumme stimmt nicht - Download verworfen.")
                }
                activity.runOnUiThread { dialog.dismiss(); install(activity, file) }
            } catch (e: Exception) {
                activity.runOnUiThread { dialog.dismiss() }
                toast("Update fehlgeschlagen: ${e.message}")
            }
        }.start()
    }
}
