package com.example.jenga.game

/**
 * Classic 3-3-3 Jenga tower: 18 levels x 3 blocks = 54 blocks.
 * Each level alternates block orientation (X-aligned / Z-aligned).
 */
data class Block(
    val id: Int,
    val level: Int,
    val slot: Int,          // 0, 1, 2 within the level
    var isRemoved: Boolean = false,
    var isPlacedOnTop: Boolean = false
) {
    /** Blocks at even levels run along X, odd levels along Z (classic Jenga). */
    val orientation: Orientation
        get() = if (level % 2 == 0) Orientation.X else Orientation.Z

    /**
     * Stability weight: how much this block contributes to keeping the
     * level (and tower) standing. Middle block is most load-bearing.
     */
    val supportWeight: Float
        get() = when (slot) {
            1 -> 1.0f
            else -> 0.6f
        }
}

enum class Orientation { X, Z }

data class TowerState(
    val blocks: List<Block>,
    val currentPlayer: Player,
    val turnCount: Int = 0,
    val status: GameStatus = GameStatus.IN_PROGRESS,
    val winner: Player? = null
) {
    val remainingBlocks: List<Block> get() = blocks.filter { !it.isRemoved && !it.isPlacedOnTop }
    val topLevel: Int get() = blocks.maxOf { it.level }

    fun isLegalMove(block: Block): Boolean {
        if (status != GameStatus.IN_PROGRESS) return false
        if (block.isRemoved || block.isPlacedOnTop) return false
        // Can only pull from levels below the top of the tower
        val topFilledLevel = blocks
            .filter { !it.isRemoved && !it.isPlacedOnTop }
            .maxOf { it.level }
        return block.level < topFilledLevel
    }
}

enum class Player { HUMAN, AI }

enum class GameStatus { IN_PROGRESS, WON, LOST }

class JengaGame {

    private var state: TowerState

    init {
        state = TowerState(
            blocks = buildTower(),
            currentPlayer = Player.HUMAN
        )
    }

    fun currentState(): TowerState = state

    /**
     * Human (or remote) player pulls a block.
     * Returns the resulting state; throws IllegalStateException on illegal move.
     */
    fun pullBlock(blockId: Int): TowerState {
        val block = state.blocks.find { it.id == blockId }
            ?: throw IllegalArgumentException("No block with id $blockId")
        if (!state.isLegalMove(block)) {
            throw IllegalStateException("Illegal move: block $blockId")
        }

        val newBlocks = state.blocks.map {
            if (it.id == blockId) it.copy(isRemoved = true) else it
        }

        val nextPlayer = if (state.currentPlayer == Player.HUMAN) Player.AI else Player.HUMAN

        state = state.copy(
            blocks = newBlocks,
            currentPlayer = nextPlayer,
            turnCount = state.turnCount + 1,
            status = evaluateStatus(nextPlayer)
        )
        return state
    }

    /**
     * Places a previously pulled block on top of the tower.
     */
    fun placeOnTop(blockId: Int, slot: Int): TowerState {
        val block = state.blocks.find { it.id == blockId && it.isRemoved }
            ?: throw IllegalArgumentException("Block $blockId is not in hand")
        if (slot !in 0..2) throw IllegalArgumentException("Invalid slot $slot")
        if (state.blocks.any { it.level == state.topLevel + 1 && it.slot == slot && it.isPlacedOnTop }) {
            throw IllegalStateException("Slot $slot already occupied on top level")
        }

        val newTopLevel = state.topLevel + 1
        val newBlocks = state.blocks.toMutableList().apply {
            val idx = indexOfFirst { it.id == blockId }
            this[idx] = Block(
                id = block.id,
                level = newTopLevel,
                slot = slot,
                isRemoved = false,
                isPlacedOnTop = true
            )
        }

        val nextPlayer = if (state.currentPlayer == Player.HUMAN) Player.AI else Player.HUMAN

        state = state.copy(
            blocks = newBlocks,
            currentPlayer = nextPlayer,
            turnCount = state.turnCount + 1
        )
        return state
    }

    /**
     * Stability heuristic: fraction of load-bearing blocks still present,
     * weighted against how high the top level is. Tower "collapses" (game ends)
     * when stability drops below the failure threshold.
     */
    fun stabilityIndex(): Float {
        val standing = state.blocks.filter { !it.isRemoved }
        if (standing.isEmpty()) return 0f
        val supportSum = standing.filter { it.slot == 1 }.size
        val edgeSum = standing.filter { it.slot != 1 }.size
        val heightPenalty = 1f - (state.topLevel - 18) * 0.02f
        val raw = (supportSum * 0.7f + edgeSum * 0.45f) / 54f
        return (raw / 0.6f * heightPenalty).coerceIn(0f, 1f)
    }

    private fun evaluateStatus(nextPlayer: Player): GameStatus {
        // If a player cannot make a legal move, the tower has effectively fallen.
        val canMove = state.blocks.any { state.isLegalMove(it) } ||
            state.blocks.any { it.isRemoved }
        return when {
            stabilityIndex() < FAIL_THRESHOLD -> if (nextPlayer == Player.HUMAN) GameStatus.LOST else GameStatus.WON
            !canMove -> if (nextPlayer == Player.AI) GameStatus.WON else GameStatus.LOST
            else -> GameStatus.IN_PROGRESS
        }
    }

    companion object {
        const val LEVELS = 18
        const val BLOCKS_PER_LEVEL = 3
        const val FAIL_THRESHOLD = 0.25f

        fun buildTower(): List<Block> =
            (0 until LEVELS).flatMap { level ->
                (0 until BLOCKS_PER_LEVEL).map { slot ->
                    Block(id = level * BLOCKS_PER_LEVEL + slot, level = level, slot = slot)
                }
            }
    }
}