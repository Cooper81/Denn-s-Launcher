package de.denn.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/**
 * Bewegte Effekte zwischen Hintergrund und Kacheln, immer höchstens einer.
 * Bewusst sparsam (ca. 30 Bilder je Sekunde, wenige Teilchen), damit ältere Sticks mitkommen.
 * Ohne aktiven Effekt wird nichts gezeichnet.
 */
class AnimationView(context: Context) : View(context) {

    companion object {
        val ALL = listOf(
            "rain" to "Regen",
            "snow" to "Schnee",
            "bubbles" to "Blasen",
            "embers" to "Glut",
            "fireflies" to "Glühwürmchen",
            "sparkle" to "Funkeln",
            "shooting" to "Sternschnuppen",
        )

        /** Der gewählte Effekt (als Menge mit höchstens einem Eintrag). */
        fun current(c: Context): Set<String> {
            val saved = c.getSharedPreferences("launcher", Context.MODE_PRIVATE).getStringSet("anim", emptySet()) ?: emptySet()
            return ALL.map { it.first }.filter { it in saved }.take(1).toSet()
        }
    }

    /** x, y in Anteilen der Fläche (0..1); v = Tempo, s = Größe, ph = Phase. */
    private class P(var x: Float, var y: Float, var v: Float, var s: Float, var ph: Float)

    private val random = Random(System.currentTimeMillis())
    private val systems = LinkedHashMap<String, List<P>>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var last = 0L
    private var time = 0f
    private var running = false

    private fun f() = random.nextFloat()

    fun setEffects(effects: Set<String>) {
        systems.keys.retainAll(effects)
        for ((id, _) in ALL) {
            if (id !in effects || id in systems) continue
            val count = when (id) {
                "rain" -> 110; "snow" -> 90; "bubbles" -> 28; "embers" -> 60
                "fireflies" -> 26; "sparkle" -> 45; else -> 3
            }
            systems[id] = List(count) {
                P(f(), f(), 0.4f + f() * 0.6f, f(), f() * 6.28f).also { p ->
                    // Sternschnuppen kommen nacheinander: ph = Wartezeit in Sekunden
                    if (id == "shooting") { p.y = f() * 0.4f; p.ph = 1f + it * 3f }
                }
            }
        }
        invalidate()
    }

    fun start() { running = true; last = 0L; invalidate() }
    fun stop() { running = false }

    override fun onDraw(c: Canvas) {
        if (systems.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 0f else ((now - last) / 1000f).coerceAtMost(0.1f)
        last = now
        time += dt
        val w = width.toFloat()
        val h = height.toFloat()
        val u = h / 540f // Einheit unabhängig von der Auflösung
        for ((id, list) in systems) when (id) {
            "rain" -> rain(c, list, dt, w, h, u)
            "snow" -> snow(c, list, dt, w, h, u)
            "bubbles" -> bubbles(c, list, dt, w, h, u)
            "embers" -> embers(c, list, dt, w, h, u)
            "fireflies" -> fireflies(c, list, dt, w, h, u)
            "sparkle" -> sparkle(c, list, dt, w, h, u)
            "shooting" -> shooting(c, list, dt, w, h, u)
        }
        if (running) postInvalidateDelayed(33)
    }

    private fun argb(a: Float, r: Int, g: Int, b: Int) = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), r, g, b)

    private fun rain(c: Canvas, list: List<P>, dt: Float, w: Float, h: Float, u: Float) {
        paint.style = Paint.Style.STROKE
        for (p in list) {
            p.y += dt * (0.9f + p.v * 0.8f); p.x -= dt * 0.08f
            if (p.y > 1.05f) { p.y = -0.05f; p.x = f() * 1.1f }
            val len = (10f + p.s * 16f) * u
            paint.strokeWidth = (0.8f + p.s) * u
            paint.color = argb(0.18f + p.v * 0.3f, 160, 200, 255)
            c.drawLine(p.x * w, p.y * h, p.x * w - len * 0.12f, p.y * h + len, paint)
        }
        paint.style = Paint.Style.FILL
    }

    private fun snow(c: Canvas, list: List<P>, dt: Float, w: Float, h: Float, u: Float) {
        for (p in list) {
            p.y += dt * (0.04f + p.v * 0.09f)
            if (p.y > 1.02f) { p.y = -0.02f; p.x = f() }
            val x = p.x * w + sin(time * 0.8f + p.ph) * 18f * u
            paint.color = argb(0.35f + p.s * 0.55f, 255, 255, 255)
            c.drawCircle(x, p.y * h, (1f + p.s * 2.8f) * u, paint)
        }
    }

    private fun bubbles(c: Canvas, list: List<P>, dt: Float, w: Float, h: Float, u: Float) {
        for (p in list) {
            p.y -= dt * (0.03f + p.v * 0.07f)
            if (p.y < -0.1f) { p.y = 1.1f; p.x = f() }
            val x = p.x * w + sin(time + p.ph) * 12f * u
            val r = (6f + p.s * 22f) * u
            paint.style = Paint.Style.FILL; paint.color = argb(0.06f, 34, 211, 238)
            c.drawCircle(x, p.y * h, r, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.4f * u; paint.color = argb(0.4f, 165, 232, 242)
            c.drawCircle(x, p.y * h, r, paint)
            paint.style = Paint.Style.FILL; paint.color = argb(0.55f, 255, 255, 255)
            c.drawCircle(x - r * 0.35f, p.y * h - r * 0.35f, r * 0.14f, paint)
        }
    }

    private fun embers(c: Canvas, list: List<P>, dt: Float, w: Float, h: Float, u: Float) {
        for (p in list) {
            p.y -= dt * (0.05f + p.v * 0.13f)
            if (p.y < 0.25f + p.s * 0.45f) { p.y = 1.05f; p.x = f() }
            val x = p.x * w + sin(time * 1.6f + p.ph) * 16f * u
            val life = ((p.y - 0.25f) / 0.75f).coerceIn(0f, 1f) // nach oben verglimmen
            val r = (1f + p.s * 2.2f) * u
            paint.color = argb(0.22f * life, 255, 120, 30); c.drawCircle(x, p.y * h, r * 3f, paint)
            paint.color = argb(0.95f * life, 255, 190, 80); c.drawCircle(x, p.y * h, r, paint)
        }
    }

    private fun fireflies(c: Canvas, list: List<P>, dt: Float, w: Float, h: Float, u: Float) {
        for (p in list) {
            p.x += dt * 0.03f * sin(time * 0.6f * p.v + p.ph)
            p.y += dt * 0.025f * sin(time * 0.9f * p.v + p.ph * 2f)
            if (p.x < 0f) p.x = 1f else if (p.x > 1f) p.x = 0f
            if (p.y < 0f) p.y = 1f else if (p.y > 1f) p.y = 0f
            val a = (0.5f + 0.5f * sin(time * (1.2f + p.v) + p.ph)).coerceIn(0f, 1f)
            val r = (1.6f + p.s * 1.8f) * u
            paint.color = argb(0.2f * a, 190, 255, 90); c.drawCircle(p.x * w, p.y * h, r * 4f, paint)
            paint.color = argb(0.95f * a, 225, 255, 140); c.drawCircle(p.x * w, p.y * h, r, paint)
        }
    }

    private fun sparkle(c: Canvas, list: List<P>, dt: Float, w: Float, h: Float, u: Float) {
        paint.strokeWidth = 1.2f * u
        for (p in list) {
            p.ph += dt * (1.5f + p.v * 2f)
            if (p.ph > 6.28f) { p.ph -= 6.28f; p.x = f(); p.y = f() } // nach jedem Aufblitzen neuer Ort
            val a = sin(p.ph / 2f).let { it * it * it }.coerceIn(0f, 1f)
            val r = (3f + p.s * 7f) * u * a
            val x = p.x * w
            val y = p.y * h
            paint.color = argb(a, 255, 255, 255)
            c.drawLine(x - r, y, x + r, y, paint)
            c.drawLine(x, y - r, x, y + r, paint)
            c.drawCircle(x, y, r * 0.2f, paint)
        }
    }

    private fun shooting(c: Canvas, list: List<P>, dt: Float, w: Float, h: Float, u: Float) {
        for (p in list) {
            if (p.ph > 0f) { p.ph -= dt; if (p.ph <= 0f) { p.x = f() * 0.7f + 0.3f; p.y = f() * 0.4f; p.s = 0f } ; continue }
            p.s += dt * 1.1f // Fortschritt 0..1
            if (p.s >= 1f) { p.ph = 2f + f() * 6f; continue }
            val x = p.x * w - p.s * w * 0.3f
            val y = p.y * h + p.s * h * 0.25f
            val tx = x + 90f * u
            val ty = y - 42f * u
            val a = sin(p.s * 3.14f).coerceIn(0f, 1f)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2.2f * u
            paint.shader = LinearGradient(x, y, tx, ty, argb(a, 255, 255, 255), argb(0f, 139, 92, 246), Shader.TileMode.CLAMP)
            c.drawLine(x, y, tx, ty, paint)
            paint.style = Paint.Style.FILL
            paint.shader = RadialGradient(x, y, 7f * u, argb(a, 255, 255, 255), argb(0f, 255, 255, 255), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, 7f * u, paint)
            paint.shader = null
        }
    }
}
