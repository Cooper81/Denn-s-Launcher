package de.denn.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Fernsteuerung für den Manager (Handy/PC) per ADB:
 *   am broadcast -n de.denn.launcher/.RemoteReceiver -a de.denn.launcher.REMOTE --es cmd export
 *   ... --es cmd apply --es order "a,b,c" --es hidden "d,e"
 * Der Empfänger verlangt DUMP: das hat die ADB-Shell, normale Apps nicht.
 * Der Stand liegt in <Android/data>/de.denn.launcher/files/remote/state.json (+ icons.zip).
 */
class RemoteReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val cmd = intent.getStringExtra("cmd") ?: return
        val result = goAsync()
        Thread {
            try {
                if (cmd == "apply") apply(context, intent)
                if (cmd == "style") style(context, intent)
                if (cmd == "export" || cmd == "apply" || cmd == "style") export(context, icons = cmd == "export" && intent.getBooleanExtra("icons", false))
                result.resultData = "ok"
            } catch (e: Exception) {
                result.resultData = "error: ${e.message}"
            } finally {
                result.finish()
            }
        }.start()
    }

    private fun csv(s: String?) = (s ?: "").split(",").filter { it.isNotEmpty() && it != "-" }

    private fun apply(context: Context, intent: Intent) {
        val order = csv(intent.getStringExtra("order"))
        val hidden = csv(intent.getStringExtra("hidden"))
        context.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit()
            .putStringSet("hidden", HashSet(hidden))
            .putString("order", (order + hidden).joinToString(","))
            .commit()
        // läuft der Launcher gerade, sieht man die Änderung sofort auf dem Fernseher
        MainActivity.current?.runOnUiThread { MainActivity.current?.reloadFromRemote() }
    }

    /** Hintergrund und Animationen setzen: --es bg <Kennung>, --es anim "snow" bzw. "-" (nur ein Effekt). */
    private fun style(context: Context, intent: Intent) {
        val edit = context.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit()
        intent.getStringExtra("bg")?.let { id -> if (Backgrounds.list(context).any { it.first == id }) edit.putString("bg", id) }
        intent.getStringExtra("anim")?.let { edit.putStringSet("anim", HashSet(csv(it).take(1))) }
        edit.commit()
        MainActivity.current?.runOnUiThread { MainActivity.current?.reloadFromRemote() }
    }

    private fun export(context: Context, icons: Boolean) {
        val pm = context.packageManager
        val found = LinkedHashMap<String, android.content.pm.ResolveInfo>()
        for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            for (ri in pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg != context.packageName && !found.containsKey(pkg)) found[pkg] = ri
            }
        }
        val prefs = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        val hidden = prefs.getStringSet("hidden", emptySet()) ?: emptySet()
        fun label(p: String) = found[p]!!.loadLabel(pm).toString()
        val hiddenList = found.keys.filter { it in hidden }.sortedBy { label(it).lowercase() }
        val rest = LinkedHashSet(found.keys.filter { it !in hidden })
        val visible = ArrayList<String>()
        (prefs.getString("order", "") ?: "").split(",").filter { it.isNotEmpty() }.forEach { if (rest.remove(it)) visible.add(it) }
        visible.addAll(rest.sortedBy { label(it).lowercase() })

        val list = JSONArray()
        for (p in visible) list.put(JSONObject().put("p", p).put("l", label(p)).put("h", 0))
        for (p in hiddenList) list.put(JSONObject().put("p", p).put("l", label(p)).put("h", 1))
        val dir = File(context.getExternalFilesDir(null), "remote").apply { mkdirs() }
        fun choices(items: List<Pair<String, String>>) = JSONArray().also { a -> items.forEach { a.put(JSONObject().put("id", it.first).put("name", it.second)) } }
        val state = JSONObject().put("version", BuildConfigVersion.of(context)).put("apps", list)
            .put("bg", Backgrounds.current(context)).put("anim", JSONArray(AnimationView.current(context).toList()))
            .put("backgrounds", choices(Backgrounds.list(context))).put("animations", choices(AnimationView.ALL))
        File(dir, "state.json").writeText(state.toString())

        val zip = File(dir, "icons.zip")
        if (icons || !zip.exists()) {
            ZipOutputStream(zip.outputStream()).use { out ->
                for ((p, ri) in found) {
                    val d: Drawable = ri.activityInfo.loadBanner(pm) ?: ri.loadIcon(pm)
                    out.putNextEntry(ZipEntry("$p.png"))
                    render(d).compress(Bitmap.CompressFormat.PNG, 100, out)
                    out.closeEntry()
                }
            }
        }
    }

    /** 256x144, Verhältnis der Vorlage bleibt erhalten. */
    private fun render(d: Drawable): Bitmap {
        val w = 256; val h = 144
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val iw = if (d.intrinsicWidth > 0) d.intrinsicWidth else h
        val ih = if (d.intrinsicHeight > 0) d.intrinsicHeight else h
        val s = minOf(w.toFloat() / iw, h.toFloat() / ih)
        val dw = (iw * s).toInt(); val dh = (ih * s).toInt()
        d.setBounds((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2)
        d.draw(Canvas(bmp))
        return bmp
    }
}

object BuildConfigVersion {
    fun of(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: ""
}
