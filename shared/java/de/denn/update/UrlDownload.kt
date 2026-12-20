package de.denn.update

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/** Lädt eine APK von einer beliebigen https-Adresse (für "App von URL installieren"). */
object UrlDownload {

    /** "example.com/app.apk" -> "https://example.com/app.apk". Unverschlüsselte Adressen sind nicht erlaubt. */
    fun normalize(input: String): String {
        val t = input.trim()
        if (t.isEmpty()) throw Exception("Bitte eine Adresse eingeben.")
        if (t.startsWith("http://", true)) throw Exception("Nur https-Adressen sind erlaubt (http ist unverschlüsselt).")
        return if (t.startsWith("https://", true)) t else "https://$t"
    }

    /** @return die geladene Datei, oder null bei Abbruch */
    fun fetch(input: String, dir: File, cancelled: AtomicBoolean = AtomicBoolean(false), progress: (Int) -> Unit): File? {
        val c = URL(normalize(input)).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "DennLauncher")
        c.connectTimeout = 15000
        c.readTimeout = 60000
        if (c.responseCode != 200) throw Exception("Server antwortet mit ${c.responseCode}.")
        // Name aus der Antwort bzw. der (ggf. weitergeleiteten) Adresse
        val suggested = c.getHeaderField("Content-Disposition")?.substringAfter("filename=", "")?.substringBefore(';')?.trim('"', ' ')
        var name = (if (suggested.isNullOrEmpty()) c.url.path.substringAfterLast('/') else suggested)
            .replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(80)
        if (!name.endsWith(".apk", true)) name = "${name.ifEmpty { "download" }}.apk"
        dir.mkdirs()
        val file = File(dir, name)
        val total = c.contentLength
        var done = 0L
        var shown = -1
        c.inputStream.use { input2 ->
            file.outputStream().use { out ->
                val buffer = ByteArray(32 * 1024)
                while (!cancelled.get()) {
                    val n = input2.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    done += n
                    val percent = if (total > 0) (done * 100 / total).toInt() else 0
                    if (percent != shown) { shown = percent; progress(percent) }
                }
            }
        }
        if (cancelled.get()) { file.delete(); return null }
        // eine APK ist ein ZIP-Archiv und beginnt mit "PK"
        val head = file.inputStream().use { s -> ByteArray(2).also { s.read(it) } }
        if (head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) {
            file.delete()
            throw Exception("Das ist keine APK. Die Adresse muss direkt auf die Datei zeigen.")
        }
        return file
    }
}
