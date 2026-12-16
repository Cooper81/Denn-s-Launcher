package de.denn.launcher

import android.graphics.Color

/**
 * Zentrale Design-Datei im Stil der Beast-IPTV-App:
 * fast schwarzes Navy, Verlauf Cyan -> Violett -> Pink, runde Glas-Karten.
 */
object Design {
    val BG_DARK = Color.parseColor("#07080F")
    val CARD = Color.parseColor("#151A2B")
    val CARD_FOCUS = Color.parseColor("#1F2742")
    val CARD_BORDER = Color.parseColor("#2A3250")
    val CYAN = Color.parseColor("#22D3EE")
    val PURPLE = Color.parseColor("#8B5CF6")
    val PINK = Color.parseColor("#EC4899")
    val ACCENT = CYAN
    val GRADIENT = intArrayOf(CYAN, PURPLE, PINK)
    val TEXT = Color.WHITE
    val TEXT_DIM = Color.parseColor("#8E97B8")

    const val COLUMNS = 5
    const val CARD_RADIUS_DP = 22
    const val FOCUS_SCALE = 1.08f

    /** Hintergründe. Der erste ist der Standard (Beast-Look: Teal unten links, Violett oben rechts). */
    val PRESETS: List<Pair<String, IntArray>> = listOf(
        "Beast" to intArrayOf(Color.parseColor("#0A2A2E"), Color.parseColor("#07080F"), Color.parseColor("#1E1038")),
        "Mitternacht" to intArrayOf(Color.parseColor("#0B1020"), Color.parseColor("#0B1020"), Color.parseColor("#1B2A5A")),
        "Violett" to intArrayOf(Color.parseColor("#120A24"), Color.parseColor("#1A0F33"), Color.parseColor("#5B2A86")),
        "Sonnenuntergang" to intArrayOf(Color.parseColor("#1A0B14"), Color.parseColor("#2A0F1E"), Color.parseColor("#C2412D")),
        "Schwarz" to intArrayOf(Color.BLACK, Color.parseColor("#0A0A0A"), Color.parseColor("#141414")),
    )
}
