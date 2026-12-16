package de.denn.launcher

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/**
 * Android schaltet die Home-Weiterleitung bei jedem Update ab. Hat der Manager sie eingerichtet,
 * durfte er dem Launcher WRITE_SECURE_SETTINGS geben - dann schaltet er sie hier wieder ein.
 * "Launcher deaktivieren" im Manager entzieht das Recht wieder.
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) return
        val result = goAsync()
        // kurz warten, bis Android mit dem Aufräumen nach dem Update fertig ist
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                enable(context)
            } finally {
                result.finish()
            }
        }, 3000)
    }

    private fun enable(context: Context) {
        val resolver = context.contentResolver
        val own = "${context.packageName}/${HomeRedirectService::class.java.name}"
        val others = (Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .split(':').filter { it.isNotEmpty() && !it.contains("HomeRedirectService") }
        Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (others + own).joinToString(":"))
        Settings.Secure.putString(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, "1")
    }
}
