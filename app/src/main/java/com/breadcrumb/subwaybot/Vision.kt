package com.breadcrumb.subwaybot

import kotlin.math.abs

/** Resultado da análise de um frame: ocupação por pista (0..2) e faixa de profundidade (0..BANDS-1). */
class Frame(
    val obst: Array<FloatArray>,
    val coin: Array<FloatArray>,
    val running: Boolean,
    val calibrating: Boolean,
    val bad: Int,
    val diff: Float,
    val width: Int,
    val height: Int
)

/** Geometria das janelas de amostragem (ajustável). Valores em fração da tela. */
object Geo {
    const val LANES = 3
    const val BANDS = 6

    /** Centro horizontal das pistas. */
    @Volatile var centerX = 0.46f
    /** Altura do ponto de fuga das pistas. */
    @Volatile var horizonY = 0.15f
    /** Altura de referência e distância entre pistas nela. */
    @Volatile var refY = 0.65f
    @Volatile var refSpacing = 0.42f

    val bandsY = floatArrayOf(0.37f, 0.43f, 0.49f, 0.55f, 0.61f, 0.67f)

    fun spacing(yf: Float): Float =
        refSpacing * ((yf - horizonY) / (refY - horizonY)).coerceAtLeast(0.05f)

    /** Retorna [cx, cy, meiaLargura, meiaAltura] em pixels. */
    fun window(lane: Int, band: Int, w: Int, h: Int): IntArray {
        val yf = bandsY[band]
        val spacing = spacing(yf)
        val cx = ((centerX + (lane - 1) * spacing) * w).toInt()
        val cy = (yf * h).toInt()
        val hw = (spacing * 0.26f * w).toInt().coerceAtLeast(4)
        val hh = (0.014f * h).toInt().coerceAtLeast(3)
        return intArrayOf(cx, cy, hw, hh)
    }
}

/**
 * Enxerga o jogo: aprende a "paleta do chão" (madeira, trilhos, etc.) nos primeiros frames
 * e depois marca como obstáculo o que não combina com ela.
 */
class Vision(private val calFramesNeeded: Int = 5) {

    companion object {
        private const val COLS = 7
        private const val ROWS = 4
        private const val SIG_COLS = 12
        private const val SIG_ROWS = 16
        private const val GROUND_ROWS = 17
        private const val GROUND_COLS = 13
        private const val BAD_LIMIT = 15
    }

    private val counts = IntArray(4096)
    private var ground: BooleanArray? = null
    private var calFrames = 0
    private var calSamples = 0
    private var allBadFrames = 0
    private var prevSig: IntArray? = null
    private var staticFrames = 0

    fun recalibrate() {
        ground = null
        counts.fill(0)
        calFrames = 0
        calSamples = 0
        allBadFrames = 0
    }

    fun reset() {
        recalibrate()
        prevSig = null
        staticFrames = 0
    }

    fun analyze(w: Int, h: Int, px: (Int, Int) -> Int): Frame {
        // Detecção de "jogo parado" (menu, game over, pausa)
        val sig = IntArray(SIG_COLS * SIG_ROWS)
        var k = 0
        for (r in 0 until SIG_ROWS) {
            for (c in 0 until SIG_COLS) {
                val x = ((c + 0.5f) / SIG_COLS * w).toInt().coerceIn(0, w - 1)
                val y = ((r + 0.5f) / SIG_ROWS * h).toInt().coerceIn(0, h - 1)
                val p = px(x, y)
                sig[k++] = (((p shr 16) and 0xFF) + ((p shr 8) and 0xFF) + (p and 0xFF)) / 3
            }
        }
        var diff = 0f
        val prev = prevSig
        if (prev != null) {
            var s = 0
            for (i in sig.indices) s += abs(sig[i] - prev[i])
            diff = s.toFloat() / sig.size
            staticFrames = if (diff < 0.8f) staticFrames + 1 else 0
        }
        prevSig = sig
        val running = staticFrames < 6

        val obst = Array(Geo.LANES) { FloatArray(Geo.BANDS) }
        val coin = Array(Geo.LANES) { FloatArray(Geo.BANDS) }

        // Fase de calibração: junta cores do chão
        var g = ground
        if (g == null) {
            if (running) collectGround(w, h, px)
            calFrames++
            if (calFrames >= calFramesNeeded) finalizeGround()
            return Frame(obst, coin, running, true, 0, diff, w, h)
        }

        val n = COLS * ROWS
        var bad = 0
        for (lane in 0 until Geo.LANES) {
            for (band in 0 until Geo.BANDS) {
                val win = Geo.window(lane, band, w, h)
                var coinPix = 0
                var nonPix = 0
                for (r in 0 until ROWS) {
                    for (c in 0 until COLS) {
                        val x = (win[0] - win[2] + (2 * win[2] * c) / (COLS - 1)).coerceIn(0, w - 1)
                        val y = (win[1] - win[3] + (2 * win[3] * r) / (ROWS - 1)).coerceIn(0, h - 1)
                        val p = px(x, y)
                        val red = (p shr 16) and 0xFF
                        val grn = (p shr 8) and 0xFF
                        val blu = p and 0xFF
                        if (isCoinColor(red, grn, blu)) {
                            coinPix++
                        } else if (!g[bin(red, grn, blu)]) {
                            nonPix++
                        }
                    }
                }
                val coinFrac = coinPix.toFloat() / n
                val nonFrac = nonPix.toFloat() / n
                if (coinFrac > 0.8f) {
                    obst[lane][band] = 1f // área grande amarela = trem amarelo
                } else {
                    obst[lane][band] = if (nonFrac > 0.5f) 1f else (nonFrac / 0.5f) * 0.5f
                    coin[lane][band] = if (coinFrac >= 0.05f) (coinFrac * 6f).coerceAtMost(1f) else 0f
                }
                if (obst[lane][band] > 0.5f) bad++
            }
        }

        // Se quase tudo parece obstáculo, a paleta do chão está desatualizada: recalibra
        allBadFrames = if (bad >= BAD_LIMIT) allBadFrames + 1 else 0
        if (allBadFrames >= 3) {
            recalibrate()
            return Frame(obst, coin, running, true, bad, diff, w, h)
        }

        return Frame(obst, coin, running, false, bad, diff, w, h)
    }

    private fun collectGround(w: Int, h: Int, px: (Int, Int) -> Int) {
        for (r in 0 until GROUND_ROWS) {
            val yf = 0.37f + 0.02f * r
            val y = (yf * h).toInt().coerceIn(0, h - 1)
            val s = Geo.spacing(yf)
            for (c in 0 until GROUND_COLS) {
                val xf = Geo.centerX + s * (-1.3f + 2.6f * c / (GROUND_COLS - 1))
                val x = (xf * w).toInt()
                if (x < 0 || x >= w) continue
                val p = px(x, y)
                val red = (p shr 16) and 0xFF
                val grn = (p shr 8) and 0xFF
                val blu = p and 0xFF
                if (isCoinColor(red, grn, blu)) continue
                counts[bin(red, grn, blu)]++
                calSamples++
            }
        }
    }

    private fun finalizeGround() {
        val minCount = maxOf(2, calSamples / 400)
        val g = BooleanArray(4096)
        for (i in 0 until 4096) {
            if (counts[i] < minCount) continue
            val r = (i shr 8) and 0xF
            val gg = (i shr 4) and 0xF
            val b = i and 0xF
            for (dr in -1..1) for (dg in -1..1) for (db in -1..1) {
                val nr = r + dr
                val ng = gg + dg
                val nb = b + db
                if (nr in 0..15 && ng in 0..15 && nb in 0..15) {
                    g[(nr shl 8) or (ng shl 4) or nb] = true
                }
            }
        }
        ground = g
    }

    private fun bin(r: Int, g: Int, b: Int): Int = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)

    /** Amarelo/dourado vivo (moeda). */
    private fun isCoinColor(r: Int, g: Int, b: Int): Boolean {
        val mx = maxOf(r, maxOf(g, b))
        val mn = minOf(r, minOf(g, b))
        if (mx < 190) return false
        val d = mx - mn
        if (d * 100 < mx * 60) return false
        if (mx != r && mx != g) return false
        val hue = if (mx == r) {
            60f * (((g - b).toFloat() / d + 6f) % 6f)
        } else {
            60f * ((b - r).toFloat() / d + 2f)
        }
        return hue in 38f..60f
    }
}
