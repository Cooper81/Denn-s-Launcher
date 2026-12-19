package de.denn.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import java.io.File
import kotlin.math.hypot
import kotlin.random.Random

/** Alle wählbaren Hintergründe. Die gemalten Bilder entstehen einmal im Speicher, es sind keine Dateien nötig. */
object Backgrounds {
    const val DEFAULT = "iptv"
    private const val W = 1280
    private const val H = 720

    private val scenes = listOf(
        "iptv" to "Denn's IPTV (Standard)",
        "scene:aurora" to "Polarlicht",
        "scene:stars" to "Sternenhimmel",
        "scene:mountains" to "Berge bei Nacht",
        "scene:synthwave" to "Synthwave",
        "scene:winter" to "Winternacht",
    )

    fun customFile(c: Context) = File(c.getExternalFilesDir(null), "background.jpg")

    /** Kennung und Name; "Eigenes Bild" nur, wenn eines geschickt wurde. */
    fun list(c: Context): List<Pair<String, String>> {
        val presets = Design.PRESETS.mapIndexed { i, p -> "preset:$i" to "Verlauf ${p.first}" }
        val own = if (customFile(c).exists()) listOf("custom" to "Eigenes Bild") else emptyList()
        return scenes + presets + own
    }

    fun current(c: Context): String =
        c.getSharedPreferences("launcher", Context.MODE_PRIVATE).getString("bg", DEFAULT) ?: DEFAULT

    fun drawable(c: Context, id: String = current(c)): Drawable {
        if (id == "custom" && customFile(c).exists()) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(customFile(c).path, o)
            var sample = 1
            while (o.outWidth / sample > 1920) sample *= 2
            BitmapFactory.decodeFile(customFile(c).path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?.let { return BitmapDrawable(c.resources, it) }
        }
        if (id.startsWith("preset:")) {
            val i = (id.substringAfter(':').toIntOrNull() ?: 0).coerceIn(0, Design.PRESETS.size - 1)
            return GradientDrawable(GradientDrawable.Orientation.BL_TR, Design.PRESETS[i].second)
        }
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        when (id) {
            "scene:aurora" -> aurora(cv)
            "scene:stars" -> starSky(cv)
            "scene:mountains" -> mountains(cv)
            "scene:synthwave" -> synthwave(cv)
            "scene:winter" -> winter(cv)
            else -> iptv(cv)
        }
        return BitmapDrawable(c.resources, bmp)
    }

    private fun color(hex: String) = Color.parseColor(hex)
    private fun alpha(c: Int, a: Float) = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))
    private fun paint() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    private fun vertical(cv: Canvas, vararg colors: Int) {
        val p = paint()
        p.shader = LinearGradient(0f, 0f, 0f, H.toFloat(), colors, null, Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
    }

    /** Weicher Lichtfleck, bei Bedarf in die Breite oder Höhe gezogen. */
    private fun glow(cv: Canvas, x: Float, y: Float, r: Float, c: Int, sx: Float = 1f, sy: Float = 1f) {
        val p = paint()
        val g = RadialGradient(x, y, r, c, alpha(c, 0f), Shader.TileMode.CLAMP)
        g.setLocalMatrix(Matrix().apply { setScale(sx, sy, x, y) })
        p.shader = g
        cv.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
    }

    private fun stars(cv: Canvas, seed: Int, count: Int, maxY: Float) {
        val r = Random(seed)
        val p = paint()
        repeat(count) {
            p.color = alpha(Color.WHITE, 0.25f + r.nextFloat() * 0.65f)
            cv.drawCircle(r.nextFloat() * W, r.nextFloat() * maxY, 0.6f + r.nextFloat() * r.nextFloat() * 2f, p)
        }
    }

    private fun ridge(cv: Canvas, seed: Int, base: Float, height: Float, c: Int) {
        val r = Random(seed)
        val path = Path()
        path.moveTo(0f, H.toFloat())
        var x = 0f
        path.lineTo(0f, base - r.nextFloat() * height)
        while (x < W) {
            x += 90f + r.nextFloat() * 130f
            path.lineTo(x, base - r.nextFloat() * height)
        }
        path.lineTo(x, H.toFloat())
        path.close()
        cv.drawPath(path, paint().apply { color = c })
    }

    /** Wie in der IPTV-App: dunkler Schimmer mit feinem Liniennetz. */
    private fun iptv(cv: Canvas) {
        cv.drawColor(color("#05060D"))
        glow(cv, 0f, H.toFloat(), H * 1.25f, color("#FF0B2E36"))
        glow(cv, W.toFloat(), 0f, H * 1.25f, color("#FF261B4B"))
        glow(cv, W * 0.7f, H * 1.05f, H * 0.65f, color("#991F0A22"))
        val scale = W / 960f
        val r = Random(11)
        val pts = List(38) { Triple(r.nextFloat() * W, r.nextFloat() * H, r.nextFloat()) }
        val reach = 154f * scale
        val line = paint().apply { strokeWidth = scale }
        val cyan = color("#22D3EE")
        for (i in pts.indices) for (j in i + 1 until pts.size) {
            val d = hypot(pts[i].first - pts[j].first, pts[i].second - pts[j].second)
            if (d > reach) continue
            line.color = alpha(cyan, 0.16f * (1 - d / reach))
            cv.drawLine(pts[i].first, pts[i].second, pts[j].first, pts[j].second, line)
        }
        val dot = paint()
        for ((x, y, s) in pts) {
            val radius = (1.2f + s * 2.2f) * scale
            dot.color = alpha(cyan, 0.12f); cv.drawCircle(x, y, radius * 3, dot)
            dot.color = alpha(color("#A5E8F2"), 0.45f); cv.drawCircle(x, y, radius, dot)
        }
    }

    private fun aurora(cv: Canvas) {
        vertical(cv, color("#02040C"), color("#071426"), color("#04070F"))
        stars(cv, 3, 160, H * 0.8f)
        glow(cv, W * 0.25f, H * 0.34f, 150f, color("#8822E3A0"), sx = 3.2f)
        glow(cv, W * 0.55f, H * 0.24f, 130f, color("#7722D3EE"), sx = 3.6f)
        glow(cv, W * 0.8f, H * 0.4f, 160f, color("#668B5CF6"), sx = 2.6f)
        ridge(cv, 9, H * 0.93f, 90f, color("#02050A"))
    }

    private fun starSky(cv: Canvas) {
        vertical(cv, color("#03040B"), color("#0A0E22"), color("#1A1436"))
        glow(cv, W * 0.55f, H * 0.4f, 120f, color("#448B5CF6"), sx = 5f)
        stars(cv, 5, 520, H.toFloat())
        glow(cv, W * 0.82f, H * 0.2f, 140f, color("#33A5C8FF"))
        cv.drawCircle(W * 0.82f, H * 0.2f, 34f, paint().apply { color = color("#E8EEFF") })
    }

    private fun mountains(cv: Canvas) {
        vertical(cv, color("#070A18"), color("#1D1B45"), color("#6B2C62"))
        stars(cv, 7, 180, H * 0.5f)
        glow(cv, W * 0.5f, H * 0.72f, 420f, color("#66EC4899"), sx = 1.8f, sy = 0.7f)
        ridge(cv, 21, H * 0.74f, 230f, color("#2A2350"))
        ridge(cv, 22, H * 0.85f, 170f, color("#17163A"))
        ridge(cv, 23, H * 0.97f, 130f, color("#080A18"))
    }

    private fun synthwave(cv: Canvas) {
        val horizon = H * 0.62f
        vertical(cv, color("#090418"), color("#2A0B45"), color("#7A1F63"))
        stars(cv, 13, 120, horizon * 0.6f)
        val sun = paint()
        sun.shader = LinearGradient(0f, horizon - 230f, 0f, horizon, color("#FFD36E"), color("#EC4899"), Shader.TileMode.CLAMP)
        cv.drawCircle(W / 2f, horizon - 70f, 150f, sun)
        val gap = paint().apply { color = color("#5A1758") }
        var y = horizon - 80f
        var h = 3f
        while (y < horizon) { cv.drawRect(W / 2f - 160f, y, W / 2f + 160f, y + h, gap); y += 18f; h += 2f }
        cv.drawRect(0f, horizon, W.toFloat(), H.toFloat(), paint().apply { color = color("#0B0520") })
        val line = paint().apply { color = color("#8822D3EE"); strokeWidth = 2f }
        var d = 6f
        var ly = horizon
        while (ly < H) { cv.drawLine(0f, ly, W.toFloat(), ly, line); ly += d; d *= 1.38f }
        for (i in -14..14) cv.drawLine(W / 2f + i * 28f, horizon, W / 2f + i * 190f, H.toFloat(), line)
    }

    private fun winter(cv: Canvas) {
        vertical(cv, color("#050B1C"), color("#132449"), color("#3D5A86"))
        stars(cv, 17, 220, H * 0.6f)
        glow(cv, W * 0.18f, H * 0.2f, 150f, color("#44DCEBFF"))
        cv.drawCircle(W * 0.18f, H * 0.2f, 30f, paint().apply { color = color("#F2F7FF") })
        ridge(cv, 31, H * 0.8f, 120f, color("#5C78A6"))
        ridge(cv, 32, H * 0.9f, 80f, color("#93ACD0"))
        ridge(cv, 33, H * 0.99f, 55f, color("#C9D8EE"))
        // Tannen im Vordergrund
        val r = Random(41)
        val tree = paint().apply { color = color("#0B1830") }
        repeat(26) {
            val x = if (it % 2 == 0) r.nextFloat() * W * 0.3f else W * 0.7f + r.nextFloat() * W * 0.3f
            val base = H * (0.88f + r.nextFloat() * 0.12f)
            val s = 50f + r.nextFloat() * 90f
            val path = Path()
            path.moveTo(x, base - s * 1.7f); path.lineTo(x - s * 0.45f, base); path.lineTo(x + s * 0.45f, base); path.close()
            cv.drawPath(path, tree)
        }
    }
}
