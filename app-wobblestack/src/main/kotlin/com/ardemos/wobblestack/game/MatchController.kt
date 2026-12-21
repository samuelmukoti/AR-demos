package com.ardemos.wobblestack.game

import com.ardemos.wobblestack.engine.ai.Difficulty
import com.ardemos.wobblestack.engine.ai.TowerAi
import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.GameResult
import com.ardemos.wobblestack.engine.rules.MixHash
import com.ardemos.wobblestack.engine.rules.RiskInfo
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.rules.TowerGame
import com.ardemos.wobblestack.engine.stability.BlockTrajectory
import com.ardemos.wobblestack.engine.stability.Collapse
import com.ardemos.wobblestack.engine.stability.Move
import com.ardemos.wobblestack.engine.stability.MoveResult
import com.ardemos.wobblestack.engine.stability.TowerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How a match is played. */
sealed class MatchMode {
    data class Solo(val difficulty: Difficulty, val playerName: String = "You") : MatchMode()
    data class PassAndPlay(val names: List<String>) : MatchMode()
    /** Online: the local seat is [mySeat]; moves arrive through [MatchController.applyRemote]. */
    data class Online(val mySeat: Int, val names: List<String>) : MatchMode()
}

/** A running animation the renderer interpolates with the shared clock. */
sealed class Anim {
    abstract val startMs: Long
    abstract val durationMs: Long
    fun progress(nowMs: Long) = ((nowMs - startMs).toFloat() / durationMs).coerceIn(0f, 1f)

    /** [block] slides out of the tower along its long axis. */
    data class PullOut(val block: BlockId, override val startMs: Long, override val durationMs: Long = 480) : Anim()
    /** The held block flies from its hover spot to [target] and drops in. */
    data class PlaceIn(val block: BlockId, val target: BlockId, override val startMs: Long, override val durationMs: Long = 520) : Anim()
    /** The whole tower tumbles. */
    data class Topple(val trajectories: List<BlockTrajectory>, override val startMs: Long, override val durationMs: Long = 1700) : Anim()
}

/** End-of-match summary for the result card. */
data class MatchResult(
    val loserSeat: Int,
    val loserName: String,
    val winnerNames: List<String>,
    val how: String,
    val turnsSurvived: Int,
    val tallestLevels: Int,
    val youWon: Boolean?,
)

/** Everything the UI renders. */
data class MatchUi(
    val mode: MatchMode,
    /** The game as displayed (lags the engine while an animation plays). */
    val game: TowerGame,
    val selected: BlockId? = null,
    val selectedRisk: RiskInfo? = null,
    val anim: Anim? = null,
    /** While an AI or remote turn is pending, the block it is eyeing (pulses). */
    val eyeing: BlockId? = null,
    val aiThinking: Boolean = false,
    /** Pass-and-play: show the hand-over card for this player before they may act. */
    val handoverTo: String? = null,
    val result: MatchResult? = null,
    /** The pre-collapse state, kept so the tumble can start from the real tower. */
    val collapseFrom: TowerState? = null,
    val message: String? = null,
) {
    val names: List<String> get() = when (mode) {
        is MatchMode.Solo -> listOf(mode.playerName, "Computer (${mode.difficulty.name.lowercase().replaceFirstChar { it.uppercase() }})")
        is MatchMode.PassAndPlay -> mode.names
        is MatchMode.Online -> mode.names
    }
    val currentName: String get() = names.getOrElse(game.currentSeat) { "Player ${game.currentSeat + 1}" }
    val busy: Boolean get() = anim != null || aiThinking || result != null || handoverTo != null

    /** True when the local human may act right now. */
    val myTurn: Boolean get() = !busy && !game.isOver && when (mode) {
        is MatchMode.Solo -> game.currentSeat == 0
        is MatchMode.PassAndPlay -> true
        is MatchMode.Online -> game.currentSeat == mode.mySeat
    }
}

/**
 * The game flow, independent of Android: turn steps, AI turns, pass-and-play hand-over,
 * animations and results. Time and delays are injected so tests run on virtual time and
 * never hang. For online play the network layer calls [applyRemote] and forwards local moves
 * through [onLocalMove].
 */
class MatchController(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val pause: suspend (Long) -> Unit,
    private val config: RulesConfig = RulesConfig.DEFAULT,
    /** Called for every local move in online mode (the session sends it). Returns false if rejected. */
    private val onLocalMove: (suspend (Move) -> Boolean)? = null,
    private val haptic: (Haptic) -> Unit = {},
) {
    enum class Haptic { PULL, PLACE, TOPPLE, SELECT }

    private val _ui = MutableStateFlow<MatchUi?>(null)
    val ui: StateFlow<MatchUi?> = _ui.asStateFlow()
    private var aiJob: Job? = null
    private var turnJob: Job? = null
    private var matchSeed = 0L

    fun start(mode: MatchMode, seed: Long, firstSeat: Int = 0) {
        aiJob?.cancel()
        turnJob?.cancel()
        matchSeed = seed
        val names = when (mode) {
            is MatchMode.Solo -> listOf("a", "b")
            is MatchMode.PassAndPlay -> mode.names
            is MatchMode.Online -> mode.names
        }
        val game = TowerGame.newGame(seed, config, names, firstSeat)
        _ui.value = MatchUi(mode, game, handoverTo = if (mode is MatchMode.PassAndPlay) mode.names[firstSeat] else null)
        maybeRunAi()
    }

    /** Start (or restart) a match with a game built elsewhere (online: the session's game). */
    fun startWith(mode: MatchMode, game: TowerGame, seed: Long) {
        aiJob?.cancel()
        turnJob?.cancel()
        matchSeed = seed
        _ui.value = MatchUi(mode, game)
    }

    /** Online: adopt the session's game (start, rematch, or after a sync) without animating. */
    fun adopt(game: TowerGame) {
        val u = _ui.value ?: return
        _ui.value = u.copy(game = game, selected = null, selectedRisk = null, anim = null, result = null, collapseFrom = null)
    }

    fun dismissHandover() = _ui.update { it?.copy(handoverTo = null) }

    fun clearMessage() = _ui.update { it?.copy(message = null) }

    /** Tap on a block: select it (with its risk) if the human may pull it. */
    fun select(block: BlockId?) {
        val u = _ui.value ?: return
        if (!u.myTurn || u.game.phase != TowerState.Phase.PULL) return
        if (block == null || !u.game.isLegalPull(block)) {
            _ui.value = u.copy(selected = null, selectedRisk = null,
                message = if (block != null) "Only blocks below the top complete level can be pulled" else null)
            return
        }
        haptic(Haptic.SELECT)
        _ui.value = u.copy(selected = block, selectedRisk = u.game.riskOfPull(block, config.steadinessNeutral), message = null)
    }

    /** Live risk for the chosen steadiness (the hold-to-pull widget calls this while sweeping). */
    fun riskAt(steadiness: Double): RiskInfo? {
        val u = _ui.value ?: return null
        val b = u.selected ?: return null
        return u.game.riskOfPull(b, steadiness)
    }

    /** Commit the pull of the selected block at [steadiness]. */
    fun pullSelected(steadiness: Double) {
        val u = _ui.value ?: return
        val block = u.selected ?: return
        if (!u.myTurn) return
        turnJob = scope.launch { doPull(block, steadiness, local = true) }
    }

    /** Place the held block in [slot]. */
    fun place(slot: Int) {
        val u = _ui.value ?: return
        if (!u.myTurn || u.game.phase != TowerState.Phase.PLACE || slot !in u.game.legalSlots()) return
        turnJob = scope.launch { doPlace(slot, local = true) }
    }

    fun resign() {
        val u = _ui.value ?: return
        if (u.game.isOver) return
        val seat = when (val m = u.mode) {
            is MatchMode.Solo -> 0
            is MatchMode.PassAndPlay -> u.game.currentSeat
            is MatchMode.Online -> m.mySeat
        }
        finish(u.game.resigned(seat), "resigned", null)
    }

    /** Online: the peer resigned, forfeited, or the connection failed. */
    fun endRemotely(loserSeat: Int?, how: String) {
        val u = _ui.value ?: return
        if (u.result != null) return
        if (loserSeat == null) {
            _ui.value = u.copy(result = MatchResult(-1, "", emptyList(), how, u.game.turnNumber, tallest(u.game), null), anim = null)
            return
        }
        finish(u.game.resigned(loserSeat), how, null)
    }

    /** Online: a move made by the peer (or by us, echoed) has been applied by the session. */
    suspend fun applyRemote(move: Move) {
        val u = _ui.value ?: return
        if (move.moveIndex != u.game.moveIndex) return // already shown (our own echo) or stale
        when (move) {
            is Move.Pull -> {
                _ui.update { it?.copy(eyeing = move.blockId) }
                pause(EYE_MS)
                doPull(move.blockId, move.steadiness, local = false)
            }
            is Move.Place -> doPlace(move.slot, local = false)
        }
    }

    /* ------------------------------------------------------------------------------- */

    private suspend fun doPull(block: BlockId, steadiness: Double, local: Boolean) {
        val u = _ui.value ?: return
        if (local && onLocalMove != null && !onLocalMove.invoke(Move.Pull(u.game.moveIndex, u.game.currentSeat, block, steadiness))) return
        val step = u.game.tryPull(block, steadiness)
        if (step.result is MoveResult.Rejected) {
            _ui.value = u.copy(message = (step.result as MoveResult.Rejected).reason, selected = null)
            return
        }
        haptic(Haptic.PULL)
        _ui.value = u.copy(selected = null, selectedRisk = null, eyeing = null, anim = Anim.PullOut(block, now()))
        pause(Anim.PullOut(block, 0).durationMs)
        if (step.result is MoveResult.Collapsed) {
            topple(u.game.state, step)
            return
        }
        _ui.update { it?.copy(game = step.game, anim = null) }
        maybeRunAi()
    }

    private suspend fun doPlace(slot: Int, local: Boolean) {
        val u = _ui.value ?: return
        val held = u.game.heldBlock ?: return
        if (local && onLocalMove != null && !onLocalMove.invoke(Move.Place(u.game.moveIndex, u.game.currentSeat, slot))) return
        val step = u.game.tryPlace(slot)
        if (step.result is MoveResult.Rejected) {
            _ui.value = u.copy(message = (step.result as MoveResult.Rejected).reason)
            return
        }
        val target = BlockId(u.game.placeLevel, slot)
        _ui.value = u.copy(anim = Anim.PlaceIn(held, target, now()))
        pause(Anim.PlaceIn(held, target, 0).durationMs)
        haptic(Haptic.PLACE)
        if (step.result is MoveResult.Collapsed) {
            topple(step.game.state, step)
            return
        }
        val next = step.game
        val handover = (u.mode as? MatchMode.PassAndPlay)?.names?.getOrNull(next.currentSeat)
        _ui.update { it?.copy(game = next, anim = null, handoverTo = handover) }
        maybeRunAi()
    }

    private suspend fun topple(from: TowerState, step: TowerGame.Step) {
        val collapsed = step.result as MoveResult.Collapsed
        haptic(Haptic.TOPPLE)
        // Tumble the tower as it stood after the fatal move (the pulled block is already out).
        val shown = (step.result as MoveResult.Collapsed).state
        val traj = Collapse.trajectories(shown, collapsed.failingLevel.coerceAtLeast(0), matchSeed xor step.game.moveIndex.toLong())
        _ui.update { it?.copy(game = step.game, anim = Anim.Topple(traj, now()), collapseFrom = from) }
        pause(Anim.Topple(traj, 0).durationMs + 250)
        finish(step.game, "toppled the tower", collapsed)
    }

    private fun finish(game: TowerGame, how: String, collapse: MoveResult.Collapsed?) {
        val u = _ui.value ?: return
        val r = game.result() ?: return
        val loser = when (r) {
            is GameResult.Collapsed -> r.loserSeat
            is GameResult.Resigned -> r.loserSeat
            is GameResult.NoLegalMoves -> r.loserSeat
            is GameResult.NoContest -> -1
        }
        val names = u.names
        val winners = game.winners(r).map { names.getOrElse(it) { "Player ${it + 1}" } }
        val youWon = when (val m = u.mode) {
            is MatchMode.Solo -> loser != 0
            is MatchMode.Online -> loser != m.mySeat
            is MatchMode.PassAndPlay -> null
        }
        val howText = when (r) {
            is GameResult.Resigned -> if (how == "resigned") "resigned" else how
            is GameResult.NoLegalMoves -> "had no legal pull"
            else -> how
        }
        aiJob?.cancel()
        _ui.value = u.copy(
            game = game, result = MatchResult(loser, names.getOrElse(loser) { "" }, winners, howText, game.turnNumber, tallest(game), youWon),
            anim = if (collapse != null) u.anim else null, aiThinking = false, eyeing = null, handoverTo = null,
        )
    }

    private fun tallest(g: TowerGame): Int = g.state.levels.count { it != 0 }

    private fun maybeRunAi() {
        val u = _ui.value ?: return
        val mode = u.mode as? MatchMode.Solo ?: return
        if (u.game.isOver || u.game.currentSeat != 1 || u.result != null) return
        aiJob?.cancel()
        aiJob = scope.launch {
            _ui.update { it?.copy(aiThinking = true) }
            val g = _ui.value!!.game
            val turn = TowerAi.turn(g, mode.difficulty, MixHash.hashParts(matchSeed, g.moveIndex.toLong()))
            // "Thinking": 0.8-1.5 s, deterministic per position.
            val think = 800L + (MixHash.unit(matchSeed, g.moveIndex) * 700).toLong()
            pause(think)
            _ui.update { it?.copy(eyeing = turn.pullBlockId) }
            pause(EYE_MS)
            _ui.update { it?.copy(aiThinking = false) }
            doPullAi(turn.pullBlockId, turn.steadiness, turn.placeSlot)
        }
    }

    private suspend fun doPullAi(block: BlockId, steadiness: Double, slot: Int) {
        val before = _ui.value ?: return
        val step = before.game.tryPull(block, steadiness)
        haptic(Haptic.PULL)
        _ui.update { it?.copy(eyeing = null, anim = Anim.PullOut(block, now())) }
        pause(Anim.PullOut(block, 0).durationMs)
        if (step.result is MoveResult.Collapsed) { topple(before.game.state, step); return }
        if (step.result is MoveResult.Rejected) { _ui.update { it?.copy(anim = null) }; return }
        _ui.update { it?.copy(game = step.game, anim = null) }
        pause(AI_HOLD_MS)
        val legal = step.game.legalSlots()
        doPlace(if (slot in legal) slot else legal.first(), local = false)
    }

    companion object {
        const val EYE_MS = 550L
        const val AI_HOLD_MS = 350L
    }
}
