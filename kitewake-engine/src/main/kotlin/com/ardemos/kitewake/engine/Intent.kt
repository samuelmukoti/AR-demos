package com.ardemos.kitewake.engine

/** Gameplay commands. UI navigation never enters the simulation. */
sealed interface Command {
    data class Step(val dir: Int) : Command {
        init { require(dir == -1 || dir == 1) { "dir must be ±1" } }
    }
    data object Jump : Command
    data object Slide : Command
    /** Branch choice at a fork: side −1 left, +1 right. */
    data class Turn(val side: Int, val forkId: Int) : Command
    /** Gaze or tap focus on an upcoming spool. */
    data class Focus(val spoolId: Int) : Command
    data object Activate : Command
    data object Pause : Command

    fun code(): Int = when (this) {
        is Step -> if (dir < 0) 0 else 1
        Jump -> 2
        Slide -> 3
        is Turn -> if (side < 0) 4 else 5
        is Focus -> 6
        Activate -> 7
        Pause -> 8
    }
}

/** Where a command came from. Dwell sources (eye, head) lose to direct input on the same tick. */
enum class InputSource(val dwell: Boolean) {
    TOUCH(false), KEY(false), BUTTON(false), HAND(false), TILT(false), GAMEPAD(false),
    EYE(true), HEAD(true), AUTO(false), REPLAY(false),
}

data class Intent(val command: Command, val source: InputSource, val seq: Long, val targetTick: Int)

/**
 * Thread-safe pending command stream. Intents are drained on their target tick: pause first, then
 * direct input before dwell input, then by sequence. Equivalent commands in one drain collapse.
 */
class IntentQueue {
    private val pending = ArrayList<Intent>()
    private var nextSeq = 0L

    @Synchronized
    fun submit(command: Command, source: InputSource, targetTick: Int): Intent {
        val i = Intent(command, source, nextSeq++, targetTick)
        pending += i
        return i
    }

    @Synchronized
    fun clear() { pending.clear() }

    @Synchronized
    fun size() = pending.size

    /** Removes intents due at or before [tick] into [out], ordered and deduplicated. */
    @Synchronized
    fun drain(tick: Int, out: MutableList<Intent>) {
        out.clear()
        if (pending.isEmpty()) return
        val due = pending.filter { it.targetTick <= tick }
        if (due.isEmpty()) return
        pending.removeAll(due.toSet())
        out += order(due)
    }

    companion object {
        fun order(due: List<Intent>): List<Intent> {
            val sorted = due.sortedWith(
                compareBy<Intent>({ if (it.command == Command.Pause) 0 else 1 }, { if (it.source.dwell) 1 else 0 }, { it.seq }),
            )
            val seen = HashSet<Command>()
            return sorted.filter { seen.add(it.command) }
        }
    }
}
