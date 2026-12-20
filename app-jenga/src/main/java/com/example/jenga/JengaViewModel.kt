package com.example.jenga

import androidx.lifecycle.ViewModel
import com.example.jenga.ai.JengaAi
import com.example.jenga.game.GameStatus
import com.example.jenga.game.JengaGame
import com.example.jenga.game.Player
import com.example.jenga.game.TowerState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class JengaViewModel : ViewModel() {

    private var game = JengaGame()
    private val ai = JengaAi(JengaAi.Difficulty.MEDIUM)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _towerState = MutableStateFlow(game.currentState())
    val towerState: StateFlow<TowerState> = _towerState.asStateFlow()

    private val _stability = MutableStateFlow(game.stabilityIndex())
    val stability: StateFlow<Float> = _stability.asStateFlow()

    private val _blockInHand = MutableStateFlow<Int?>(null)
    val blockInHand: StateFlow<Int?> = _blockInHand.asStateFlow()

    private val _message = MutableStateFlow("Your turn — tap a block to pull it")
    val message: StateFlow<String> = _message.asStateFlow()

    private val _difficulty = MutableStateFlow(JengaAi.Difficulty.MEDIUM)
    val difficulty: StateFlow<JengaAi.Difficulty> = _difficulty.asStateFlow()

    /** Set to true when playing in online mode (blocks handled by net layer). */
    private val _onlineMode = MutableStateFlow(false)
    val onlineMode: StateFlow<Boolean> = _onlineMode.asStateFlow()

    fun setDifficulty(d: JengaAi.Difficulty) {
        // Rebuild AI with new difficulty
        setDifficultyInternal(d)
    }

    private fun setDifficultyInternal(d: JengaAi.Difficulty) {
        _difficulty.value = d
        // Recreate AI with new difficulty (game state preserved)
        restartWithDifficulty(d)
    }

    private fun restartWithDifficulty(d: JengaAi.Difficulty) {
        // Create new AI instance and keep the current game
        setDifficultyInternal(d)
    }

    fun humanPullBlock(blockId: Int) {
        val state = _towerState.value
        if (state.currentPlayer != Player.HUMAN || state.status != GameStatus.IN_PROGRESS) return

        runCatching { game.pullBlock(blockId) }
            .onSuccess { newState ->
                _blockInHand.value = blockId
                _stability.value = game.stabilityIndex()
                _towerState.value = newState
                handleMessageAfterMove(newState)
                maybeRunAiTurn()
            }
            .onFailure { _message.value = "Illegal move — pick a block below the top level" }
    }

    fun humanPlaceOnTop(slot: Int) {
        val inHand = _blockInHand.value ?: return
        val state = _towerState.value
        if (state.currentPlayer != Player.HUMAN) return

        runCatching { game.placeOnTop(inHand, slot) }
            .onSuccess { newState ->
                _blockInHand.value = null
                _towerState.value = newState
                handleMessageAfterMove(newState)
                maybeRunAiTurn()
            }
            .onFailure { _message.value = "Cannot place there" }
    }

    private fun handleMessageAfterMove(state: TowerState) {
        when (state.status) {
            GameStatus.WON -> _message.value = "🏆 You win! The tower stood."
            GameStatus.LOST -> _message.value = "💥 Tower collapse! AI wins."
            else -> _message.value = when (state.currentPlayer) {
                Player.HUMAN -> if (_blockInHand.value != null) {
                    "Place your block on top (choose a slot)"
                } else {
                    "Your turn — tap a block to pull it"
                }
                Player.AI -> "AI is thinking…"
            }
        }
    }

    private fun maybeRunAiTurn() {
        val state = _towerState.value
        if (state.currentPlayer != Player.AI || state.status != GameStatus.IN_PROGRESS) return
        if (_onlineMode.value) return // online: remote player is the opponent

        scope.launch {
            delay(700) // thinking pause
            runCatching {
                val move = ai.decideMove(game.currentState(), game)
                when (move.type) {
                    JengaAi.AiMove.MoveType.PULL -> game.pullBlock(move.blockId!!)
                    JengaAi.AiMove.MoveType.PLACE -> game.placeOnTop(move.blockId!!, move.slot!!)
                }
            }.onSuccess { newState ->
                _stability.value = game.stabilityIndex()
                _towerState.value = newState
                handleMessageAfterMove(newState)
                if (newState.currentPlayer == Player.HUMAN && newState.blocks.any { it.isRemoved } && _blockInHand.value == null) {
                    _message.value = "Your turn — pull a block or place one on top"
                }
            }
        }
    }

    fun restart() {
        game = JengaGame()
        _towerState.value = game.currentState()
        _stability.value = game.stabilityIndex()
        _blockInHand.value = null
        _message.value = "New game — your turn!"
    }

    fun setOnlineMode(enabled: Boolean) {
        _onlineMode.value = enabled
        _message.value = if (enabled) "Online mode — waiting for opponent moves" else "Local mode"
    }

    /** Entry point for remote moves (online play). */
    fun applyRemoteMove(blockId: Int, slot: Int?) {
        runCatching {
            if (slot == null) game.pullBlock(blockId) else game.placeOnTop(blockId, slot)
        }.onSuccess { newState ->
            _stability.value = game.stabilityIndex()
            _towerState.value = newState
            handleMessageAfterMove(newState)
        }
    }

    override fun onCleared() {
        scope.cancel()
        super.onCleared()
    }
}