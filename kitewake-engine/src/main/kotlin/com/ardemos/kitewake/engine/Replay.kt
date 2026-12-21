package com.ardemos.kitewake.engine

import java.io.ByteArrayOutputStream

/** One accepted, resolved gameplay command at the tick it was applied. */
data class LoggedCommand(val tick: Int, val command: Command, val dwell: Boolean = false)

/** A best-run ghost: versioned seed, final tick and delta-tick command log. */
data class GhostLog(
    val rulesVersion: Int,
    val playlist: Playlist,
    val seed: Long,
    val epochDay: Long,
    val finalTick: Int,
    val score: Long,
    val commands: List<LoggedCommand>,
)

/**
 * Compact binary codec for ghosts, capped at 64 KiB. Decoding never throws: any corrupt,
 * truncated, oversized or out-of-range input returns null, so a bad file loses only the ghost.
 */
object GhostCodec {
    const val MAX_BYTES = 64 * 1024
    private val MAGIC = byteArrayOf('K'.code.toByte(), 'W'.code.toByte(), 'G'.code.toByte(), '1'.code.toByte())
    private const val FORMAT = 1

    /** Encodes [log], or returns null when it would exceed [MAX_BYTES]. */
    fun encode(log: GhostLog): ByteArray? {
        val out = ByteArrayOutputStream()
        out.write(MAGIC)
        out.write(FORMAT)
        varint(out, log.rulesVersion.toLong())
        out.write(log.playlist.ordinal)
        for (i in 7 downTo 0) out.write(((log.seed ushr (i * 8)) and 0xFF).toInt())
        varint(out, zigzag(log.epochDay))
        varint(out, log.finalTick.toLong())
        varint(out, log.score)
        varint(out, log.commands.size.toLong())
        var last = 0
        for (c in log.commands) {
            if (c.tick < last) return null
            varint(out, (c.tick - last).toLong())
            last = c.tick
            out.write(c.command.code() or (if (c.dwell) 0x10 else 0))
            when (val cmd = c.command) {
                is Command.Turn -> varint(out, cmd.forkId.toLong())
                is Command.Focus -> varint(out, cmd.spoolId.toLong())
                else -> {}
            }
            if (out.size() > MAX_BYTES) return null
        }
        return out.toByteArray().takeIf { it.size <= MAX_BYTES }
    }

    fun decode(bytes: ByteArray?): GhostLog? {
        if (bytes == null || bytes.size > MAX_BYTES || bytes.size < 16) return null
        return try {
            val r = Reader(bytes)
            for (b in MAGIC) if (r.byte() != (b.toInt() and 0xFF)) return null
            if (r.byte() != FORMAT) return null
            val rules = r.varint().toInt()
            val playlist = Playlist.entries.getOrNull(r.byte()) ?: return null
            var seed = 0L
            repeat(8) { seed = (seed shl 8) or r.byte().toLong() }
            val day = unzigzag(r.varint())
            val finalTick = r.varint()
            val score = r.varint()
            val count = r.varint()
            if (finalTick !in 0..Int.MAX_VALUE.toLong() || count !in 0..MAX_BYTES.toLong()) return null
            val cmds = ArrayList<LoggedCommand>(count.toInt())
            var tick = 0L
            repeat(count.toInt()) {
                tick += r.varint()
                if (tick > finalTick) return null
                val code = r.byte()
                val dwell = code and 0x10 != 0
                val cmd: Command = when (code and 0x0F) {
                    0 -> Command.Step(-1)
                    1 -> Command.Step(1)
                    2 -> Command.Jump
                    3 -> Command.Slide
                    4 -> Command.Turn(-1, r.varint().toInt())
                    5 -> Command.Turn(1, r.varint().toInt())
                    6 -> Command.Focus(r.varint().toInt())
                    7 -> Command.Activate
                    else -> return null
                }
                cmds += LoggedCommand(tick.toInt(), cmd, dwell)
            }
            if (!r.atEnd()) return null
            GhostLog(rules, playlist, seed, day, finalTick.toInt(), score, cmds)
        } catch (e: IndexOutOfBoundsException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun zigzag(v: Long) = (v shl 1) xor (v shr 63)
    private fun unzigzag(v: Long) = (v ushr 1) xor -(v and 1)

    private fun varint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        require(v >= 0)
        while (v >= 0x80) { out.write(((v and 0x7F) or 0x80).toInt()); v = v ushr 7 }
        out.write(v.toInt())
    }

    private class Reader(val b: ByteArray) {
        var i = 0
        fun byte(): Int = b[i++].toInt() and 0xFF
        fun varint(): Long {
            var shift = 0; var result = 0L
            while (true) {
                if (shift > 56) throw IllegalArgumentException("varint too long")
                val v = byte()
                result = result or ((v and 0x7F).toLong() shl shift)
                if (v and 0x80 == 0) return result
                shift += 7
            }
        }
        fun atEnd() = i == b.size
    }
}

/** Records the commands a run actually applied, for its ghost. */
class GhostRecorder(private val config: RunConfig) {
    private val log = ArrayList<LoggedCommand>()
    var overflow = false; private set

    fun record(tick: Int, commands: List<Command>, dwell: List<Command>) {
        if (overflow) return
        for (c in commands) if (c != Command.Pause) log += LoggedCommand(tick, c, false)
        for (c in dwell) log += LoggedCommand(tick, c, true)
        // Each command costs at most ~8 bytes; stop recording well before the cap.
        if (log.size > GhostCodec.MAX_BYTES / 8) overflow = true
    }

    fun finish(finalTick: Int, score: Long): GhostLog? = if (overflow) null else
        GhostLog(RULES_VERSION, config.playlist, config.seed, config.epochDay, finalTick, score, log.toList())
}

/**
 * Replays a ghost on a second, silent engine. Only matching seed, playlist and rules version
 * play; anything else is rejected so a stale ghost never desyncs.
 */
class GhostRunner private constructor(private val log: GhostLog, table: DistanceTable) {
    val run = Run(RunConfig(log.seed, log.playlist, log.epochDay, training = false), table)
    private var next = 0
    private val direct = ArrayList<Command>()
    private val dwell = ArrayList<Command>()
    val finished get() = run.phase == RunPhase.OVER || run.tick >= log.finalTick

    /** Advances the ghost to [tick] (the live run's tick). */
    fun advanceTo(tick: Int) {
        while (run.tick < tick && !finished) {
            val t = run.tick + 1
            direct.clear(); dwell.clear()
            while (next < log.commands.size && log.commands[next].tick <= t) {
                val c = log.commands[next++]
                if (c.tick == t) (if (c.dwell) dwell else direct) += c.command
            }
            run.tick(direct, dwell)
        }
    }

    companion object {
        fun create(log: GhostLog?, config: RunConfig, table: DistanceTable = DistanceTable.SHARED): GhostRunner? {
            if (log == null || log.rulesVersion != RULES_VERSION || log.seed != config.seed || log.playlist != config.playlist) return null
            if (config.training) return null
            return GhostRunner(log, table)
        }
    }
}
