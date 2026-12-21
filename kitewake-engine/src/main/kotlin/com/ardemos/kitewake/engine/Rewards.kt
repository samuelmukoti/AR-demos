package com.ardemos.kitewake.engine

/** Points per event, before the chain multiplier. Long arithmetic throughout. */
object Points {
    const val SPOOL = 10L
    const val CLEAN_OBSTACLE = 25L
    const val CLEAN_TURN = 50L
    const val GRAZE = 40L
    const val OVERFLOW_CAPSULE = 30L
    const val GOLD_SPOOLS = 3
    const val CHAIN_STEP = 5
    const val MAX_MULTIPLIER = 5

    fun multiplier(chain: Int): Int = (1 + chain / CHAIN_STEP).coerceAtMost(MAX_MULTIPLIER)

    /** Event points: base × chain multiplier (chain before the event) × 2 while Duet runs. */
    fun event(base: Long, chain: Int, duet: Boolean): Long = base * multiplier(chain) * (if (duet) 2 else 1)
}

/** Running timers for powers. Gameplay ticks only. */
class Powers {
    var held: PowerType? = null
    val remaining = IntArray(PowerType.entries.size)

    fun active(p: PowerType) = remaining[p.ordinal] > 0

    /** Stores a collected capsule. Returns false (pay overflow points) if the slot is full. */
    fun collect(p: PowerType): Boolean {
        if (held != null) return false
        held = p
        return true
    }

    /** Activates the held power; same-type activation refreshes the duration. */
    fun activate(): PowerType? {
        val p = held ?: return null
        held = null
        remaining[p.ordinal] = duration(p)
        return p
    }

    /** Counts one tick down; returns the powers that just expired. */
    fun tick(out: MutableList<PowerType>) {
        for (p in PowerType.entries) {
            if (remaining[p.ordinal] > 0 && --remaining[p.ordinal] == 0) out += p
        }
    }

    fun consumeShell(): Boolean {
        if (remaining[PowerType.SHELL.ordinal] <= 0) return false
        remaining[PowerType.SHELL.ordinal] = 0
        return true
    }

    fun hash(): Int = (held?.ordinal ?: 7) * 31 * 31 * 31 + remaining.contentHashCode()

    companion object {
        fun duration(p: PowerType) = when (p) {
            PowerType.SHELL -> 600
            PowerType.DRAFT -> 480
            PowerType.DUET -> 360
        }
    }
}

enum class Playlist { FREE, DAILY, TRAINING }

/** One daily mission per UTC epoch day: 60 spools, 5 grazes or 4 clean forks in one run. */
enum class MissionKind(val target: Int, val label: String) {
    SPOOLS(60, "Collect 60 spools"),
    GRAZES(5, "Graze 5 obstacles"),
    FORKS(4, "Take 4 clean forks"),
    ;

    companion object {
        fun forDay(epochDay: Long): MissionKind = entries[Math.floorMod(epochDay, 3L).toInt()]
    }
}

object Daily {
    const val SALT = 0x4B495445L
    fun seed(epochDay: Long): Long = epochDay xor SALT
    fun epochDay(utcMillis: Long): Long = Math.floorDiv(utcMillis, 86_400_000L)
}

/** Woven pennant marks: a diagonal per branch, a diamond per graze, a torn edge per hit. */
enum class Mark { BRANCH_LEFT, BRANCH_RIGHT, GRAZE, HIT }

/** Itemised result for the results card. */
data class Breakdown(
    var distance: Long = 0, var spools: Long = 0, var obstacles: Long = 0, var turns: Long = 0,
    var grazes: Long = 0, var bonus: Long = 0,
) {
    val total get() = distance + spools + obstacles + turns + grazes + bonus
}

data class RunResult(
    val playlist: Playlist,
    val seed: Long,
    val score: Long,
    val metres: Long,
    val spools: Int,
    val grazes: Int,
    val cleanForks: Int,
    val longestChain: Int,
    val missionDone: Boolean,
    val mission: MissionKind?,
    val marks: List<Mark>,
    val breakdown: Breakdown,
    val finalTick: Int,
    val ranked: Boolean,
)

data class ScoreEntry(val score: Long, val metres: Long, val epochDay: Long)

/** Local top-five table. Daily tables keep the last seven dates. */
object ScoreTable {
    const val SIZE = 5
    const val DAILY_DAYS = 7

    fun insert(table: List<ScoreEntry>, e: ScoreEntry): List<ScoreEntry> =
        (table + e).sortedWith(compareByDescending<ScoreEntry> { it.score }.thenByDescending { it.metres }).take(SIZE)

    /** Keeps only the newest [DAILY_DAYS] distinct days. */
    fun pruneDays(days: Map<Long, List<ScoreEntry>>): Map<Long, List<ScoreEntry>> =
        days.keys.sortedDescending().take(DAILY_DAYS).associateWith { days.getValue(it) }

    fun encode(t: List<ScoreEntry>): String = t.joinToString(";") { "${it.score},${it.metres},${it.epochDay}" }

    fun decode(s: String?): List<ScoreEntry> = s.orEmpty().split(';').mapNotNull { row ->
        val p = row.split(',')
        if (p.size != 3) null else runCatching { ScoreEntry(p[0].toLong(), p[1].toLong(), p[2].toLong()) }.getOrNull()
    }.take(SIZE)
}
