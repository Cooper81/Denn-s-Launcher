package de.denn.launcher;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Looper;

/**
 * Hilfsprogramm fuer die Manager (Windows/Handy): gibt "Paketname TAB App-Name" aus.
 * Aufruf per ADB, ohne dass etwas installiert sein muss:
 *   CLASSPATH=/data/local/tmp/x.apk app_process /system/bin de.denn.launcher.AppLabels
 */
public class AppLabels {
    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        Class<?> at = Class.forName("android.app.ActivityThread");
        Object thread = at.getMethod("systemMain").invoke(null);
        Context ctx = (Context) at.getMethod("getSystemContext").invoke(thread);
        PackageManager pm = ctx.getPackageManager();
        for (ApplicationInfo a : pm.getInstalledApplications(0)) {
            String label = String.valueOf(a.loadLabel(pm)).replace('\t', ' ').replace('\n', ' ');
            System.out.println(a.packageName + "\t" + label);
        }
        System.exit(0);
    }
}
