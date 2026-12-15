package com.breadcrumb.subwaybot

enum class Act { NONE, LEFT, RIGHT, JUMP }

class Brain {

    /** Pista atual estimada (0 = esquerda, 1 = meio, 2 = direita). Corrida começa no meio. */
    var lane = 1
    private var lastLaneChange = 0L
    private var lastJump = 0L

    private val weights = floatArrayOf(0.2f, 0.4f, 0.8f, 1.0f, 0.8f, 0.5f)

    fun resetRun() {
        lane = 1
    }

    fun laneCost(f: Frame, lane: Int, coinWeight: Float): Float {
        var c = 0f
        for (b in 0 until Geo.BANDS) {
            c += weights[b] * (f.obst[lane][b] + f.coin[lane][b] * coinWeight)
        }
        return c + 0.05f * kotlin.math.abs(lane - 1)
    }

    fun decide(f: Frame, aggressive: Boolean, now: Long): Act {
        // Calibrando o chão, ou tela toda "suja": não age
        if (f.calibrating || f.bad >= 15) return Act.NONE

        val coinWeight = if (aggressive) 0.8f else 0.25f
        val stay = if (aggressive) 0.25f else 0.35f
        val margin = if (aggressive) 0.15f else 0.25f

        val cur = laneCost(f, lane, coinWeight)
        if (cur < stay) return Act.NONE

        var best = -1
        var bestCost = Float.MAX_VALUE
        for (cand in intArrayOf(lane - 1, lane + 1)) {
            if (cand < 0 || cand >= Geo.LANES) continue
            val c = laneCost(f, cand, coinWeight)
            if (c < bestCost) {
                bestCost = c
                best = cand
            }
        }

        if (best >= 0 && bestCost + margin < cur && now - lastLaneChange > 380) {
            lastLaneChange = now
            val act = if (best < lane) Act.LEFT else Act.RIGHT
            lane = best
            return act
        }

        var nearObst = 0f
        for (b in 3 until Geo.BANDS) nearObst = maxOf(nearObst, f.obst[lane][b])
        if (nearObst > 0.5f && now - lastJump > 600) {
            lastJump = now
            return Act.JUMP
        }
        return Act.NONE
    }
}
