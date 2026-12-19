package de.denn.manager

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.util.concurrent.Executors

/** Hintergrund und Animationen des Launchers wählen; jede Auswahl erscheint sofort am Fernseher. */
class StyleDialog(private val activity: Activity) {

    private val io = Executors.newSingleThreadExecutor()
    private val remote = "am broadcast -n ${MainActivity.PKG}/.RemoteReceiver -a ${MainActivity.PKG}.REMOTE"
    private val state = "/sdcard/Android/data/${MainActivity.PKG}/files/remote/state.json"

    private fun sh(cmd: String) = (Session.dadb ?: throw Exception("Erst 'Verbinden' tippen.")).shell(cmd).allOutput.trim()
    private fun toast(t: String) = activity.runOnUiThread { Toast.makeText(activity, t, Toast.LENGTH_LONG).show() }
    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    fun open() {
        io.execute {
            try {
                sh("$remote --es cmd export")
                val json = sh("cat $state")
                val o = if (json.startsWith("{")) JSONObject(json) else null
                if (o == null || !o.has("backgrounds")) {
                    toast("Der Launcher auf dem Fire TV ist zu alt. Bitte zuerst 'Launcher installieren / aktualisieren'.")
                } else activity.runOnUiThread { if (!activity.isFinishing) show(o) }
            } catch (e: Exception) {
                toast("Fehler: ${e.message}")
            }
        }
    }

    private fun send(extras: String) {
        io.execute { try { sh("$remote --es cmd style $extras") } catch (e: Exception) { toast("Nicht übertragen: ${e.message}") } }
    }

    private fun title(t: String) = TextView(activity).apply {
        text = t; textSize = 15f; setTextColor(MainActivity.CYAN); setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(14), 0, dp(4))
    }

    private fun show(o: JSONObject) {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), 0, dp(22), dp(8)) }
        col.addView(title("Hintergrund"))
        val group = RadioGroup(activity)
        val backgrounds = o.getJSONArray("backgrounds")
        for (i in 0 until backgrounds.length()) {
            val b = backgrounds.getJSONObject(i)
            val id = b.getString("id")
            val radio = RadioButton(activity).apply { text = b.getString("name"); setTextColor(Color.WHITE); this.id = i + 1 }
            group.addView(radio)
            if (id == o.getString("bg")) group.check(i + 1)
            radio.setOnClickListener { send("--es bg '$id'") }
        }
        col.addView(group)

        col.addView(title("Animation"))
        val current = o.getJSONArray("anim").optString(0, "")
        val animationGroup = RadioGroup(activity)
        val animations = o.getJSONArray("animations")
        val choices = ArrayList<Pair<String, String>>()
        choices.add("" to "Keine")
        for (i in 0 until animations.length()) animations.getJSONObject(i).let { choices.add(it.getString("id") to it.getString("name")) }
        choices.forEachIndexed { i, (id, name) ->
            val radio = RadioButton(activity).apply { text = name; setTextColor(Color.WHITE); this.id = 1000 + i }
            animationGroup.addView(radio)
            if (id == current) animationGroup.check(1000 + i)
            radio.setOnClickListener { send("--es anim '${id.ifEmpty { "-" }}'") }
        }
        col.addView(animationGroup)
        AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Hintergrund & Animation")
            .setView(ScrollView(activity).apply { addView(col) })
            .setPositiveButton("Fertig", null)
            .show()
    }
}
