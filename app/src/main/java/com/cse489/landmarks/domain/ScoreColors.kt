package com.cse489.landmarks.domain

/** Pure score -> color mapping (red -> yellow -> green). No Android dependencies, so it is unit-testable. */
object ScoreColors {
    const val RED: Int = 0xFFD32F2F.toInt()
    const val YELLOW: Int = 0xFFFBC02D.toInt()
    const val GREEN: Int = 0xFF388E3C.toInt()
    const val NEUTRAL: Int = 0xFF607D8B.toInt()

    /** Position of [score] within [min]..[max], clamped to 0..1. If all scores are equal, returns 0.5 (yellow). */
    fun fraction(score: Double, min: Double, max: Double): Float {
        if (score.isNaN() || min.isNaN() || max.isNaN()) return 0.5f
        if (max <= min) return 0.5f
        return ((score - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()
    }

    /** 0 -> red, 0.5 -> yellow, 1 -> green, linearly interpolated per channel. */
    fun colorFor(fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        return if (f <= 0.5f) lerp(RED, YELLOW, f / 0.5f) else lerp(YELLOW, GREEN, (f - 0.5f) / 0.5f)
    }

    fun colorForScore(score: Double, min: Double, max: Double): Int = colorFor(fraction(score, min, max))

    private fun lerp(from: Int, to: Int, t: Float): Int {
        fun channel(shift: Int): Int {
            val a = (from ushr shift) and 0xFF
            val b = (to ushr shift) and 0xFF
            return (a + (b - a) * t).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
