package dev.opencallrecorder.audio

/** Finds the stretches of a recording where nobody speaks. */
object Silence {
    private const val SHORTEST_MS = 1_200

    /** Left at both ends, so that no word is cut into and speech does not sound rushed. */
    private const val AFTER_MS = 300
    private const val BEFORE_MS = 250

    /** What can be jumped over, in ms, given the loudness from [Levels]. */
    fun find(levels: ByteArray): List<IntRange> {
        if (levels.isEmpty()) return emptyList()
        val sorted = IntArray(levels.size) { levels[it].toInt() and 0xFF }.apply { sort() }
        val floor = sorted[sorted.size / 10]
        val loud = sorted[(sorted.size * 0.995).toInt().coerceAtMost(sorted.lastIndex)]
        if (loud - floor < 8) return emptyList()
        // Close above the background noise, because the other person can be very quiet.
        val limit = floor + maxOf(3, (loud - floor) / 20)
        return buildList {
            var start = 0
            for (i in 0..levels.size) {
                if (i < levels.size && (levels[i].toInt() and 0xFF) <= limit) continue
                if ((i - start) * Levels.MS >= SHORTEST_MS) add(start * Levels.MS + AFTER_MS..i * Levels.MS - BEFORE_MS)
                start = i + 1
            }
        }
    }
}
