package com.ardemos.kitewake

import android.content.Context
import android.util.AtomicFile
import com.ardemos.kitewake.engine.GhostCodec
import com.ardemos.kitewake.engine.GhostLog
import com.ardemos.kitewake.engine.Playlist
import com.ardemos.kitewake.engine.ScoreEntry
import com.ardemos.kitewake.engine.ScoreTable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Player options. Stored locally; nothing leaves the device. */
data class KiteSettings(
    val mute: Boolean = false,
    val haptics: Boolean = true,
    val largerCues: Boolean = false,
    val reducedMotion: Boolean = false,
    val leftHanded: Boolean = false,
    val seated: Boolean = true,
    val buttons: Boolean = false,
    val tilt: Boolean = false,
    val showGhost: Boolean = true,
    val trainingDone: Boolean = false,
    /** Spatial (XR) opt-ins, each requested separately. */
    val xrHands: Boolean = true,
    val xrLook: Boolean = true,
    val xrSnap: Boolean = true,
)

/**
 * Local score tables, settings and ghosts. Settings and scores live in SharedPreferences; ghost
 * files are written with AtomicFile on the IO dispatcher. No raw tracking data, telemetry or
 * network.
 */
class RunStore(context: Context) {
    private val prefs = context.getSharedPreferences("kitewake", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "ghosts").apply { mkdirs() }

    fun loadSettings() = KiteSettings(
        mute = prefs.getBoolean("mute", false),
        haptics = prefs.getBoolean("haptics", true),
        largerCues = prefs.getBoolean("largerCues", false),
        reducedMotion = prefs.getBoolean("reducedMotion", false),
        leftHanded = prefs.getBoolean("leftHanded", false),
        seated = prefs.getBoolean("seated", true),
        buttons = prefs.getBoolean("buttons", false),
        tilt = prefs.getBoolean("tilt", false),
        showGhost = prefs.getBoolean("showGhost", true),
        trainingDone = prefs.getBoolean("trainingDone", false),
        xrHands = prefs.getBoolean("xrHands", true),
        xrLook = prefs.getBoolean("xrLook", true),
        xrSnap = prefs.getBoolean("xrSnap", true),
    )

    fun saveSettings(s: KiteSettings) {
        prefs.edit()
            .putBoolean("mute", s.mute).putBoolean("haptics", s.haptics).putBoolean("largerCues", s.largerCues)
            .putBoolean("reducedMotion", s.reducedMotion).putBoolean("leftHanded", s.leftHanded).putBoolean("seated", s.seated)
            .putBoolean("buttons", s.buttons).putBoolean("tilt", s.tilt).putBoolean("showGhost", s.showGhost)
            .putBoolean("trainingDone", s.trainingDone).putBoolean("xrHands", s.xrHands).putBoolean("xrLook", s.xrLook)
            .putBoolean("xrSnap", s.xrSnap)
            .apply()
    }

    fun freeScores(): List<ScoreEntry> = ScoreTable.decode(prefs.getString("scores_free", null))

    fun dailyScores(day: Long): List<ScoreEntry> = ScoreTable.decode(prefs.getString("scores_daily_$day", null))

    /** Records a ranked result; returns the previous best for the playlist (and day). */
    fun record(playlist: Playlist, day: Long, entry: ScoreEntry): Long {
        return when (playlist) {
            Playlist.FREE -> {
                val t = freeScores()
                prefs.edit().putString("scores_free", ScoreTable.encode(ScoreTable.insert(t, entry))).apply()
                t.firstOrNull()?.score ?: 0L
            }
            Playlist.DAILY -> {
                val t = dailyScores(day)
                val days = (prefs.getString("daily_days", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }.toMutableSet()
                days += day
                val keep = ScoreTable.pruneDays(days.associateWith { emptyList() }).keys
                val edit = prefs.edit()
                for (d in days - keep) edit.remove("scores_daily_$d")
                edit.putString("daily_days", keep.joinToString(","))
                edit.putString("scores_daily_$day", ScoreTable.encode(ScoreTable.insert(t, entry)))
                edit.apply()
                t.firstOrNull()?.score ?: 0L
            }
            Playlist.TRAINING -> 0L
        }
    }

    private fun ghostFile(p: Playlist) = AtomicFile(File(dir, "ghost_${p.name.lowercase()}.bin"))

    suspend fun loadGhost(p: Playlist): GhostLog? = withContext(Dispatchers.IO) {
        runCatching {
            val f = ghostFile(p)
            if (!f.baseFile.exists() || f.baseFile.length() > GhostCodec.MAX_BYTES) null else GhostCodec.decode(f.readFully())
        }.getOrNull()
    }

    suspend fun saveGhost(log: GhostLog) = withContext(Dispatchers.IO) {
        val bytes = GhostCodec.encode(log) ?: return@withContext
        val f = ghostFile(log.playlist)
        val out = runCatching { f.startWrite() }.getOrNull() ?: return@withContext
        try { out.write(bytes); f.finishWrite(out) } catch (t: Throwable) { f.failWrite(out) }
    }
}
