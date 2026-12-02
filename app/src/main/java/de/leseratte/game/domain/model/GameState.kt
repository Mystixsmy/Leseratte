package de.leseratte.game.domain.model

enum class GameStatus {
    PLAYING,
    GAME_OVER
}

/**
 * Fine-grained gameplay lifecycle phase, including the Game-Over rot wave animation
 * between active play and the final Game-Over summary dialog.
 */
enum class GamePhase {
    PLAYING,
    GAME_OVER_ANIMATING,
    GAME_OVER
}

enum class RatMood {
    CALM,
    EXCITED,
    WORRIED,
    PANIC,
    SHUFFLING,
    GAME_OVER
}

enum class InvalidWordReason {
    NONE,
    EMPTY_PATH,
    INVALID_PATH,
    TOO_SHORT,
    NOT_IN_DICTIONARY
}

data class WordScoreBreakdown(
    val word: String,
    val basePoints: Int,
    val lengthMultiplier: Double,
    val bonusMultiplier: Double,
    val totalPoints: Int,
    val spawnedBonusType: TileType?
)

data class WordEvaluation(
    val word: String,
    val isValid: Boolean,
    val scoreBreakdown: WordScoreBreakdown?,
    val invalidReason: InvalidWordReason
)

data class GameStats(
    val wordsPlayed: Int = 0,
    val longestWord: String = "",
    val bestWord: String = "",
    val bestWordScore: Int = 0,
    val rottenTilesCleared: Int = 0,
    val bonusTilesUsed: Int = 0,
    val refreshCount: Int = 0
)

sealed interface LastMoveEvent {
    data class WordSubmitted(
        val word: String,
        val points: Int,
        val spawnedBonus: TileType?,
        val clearedRottenCount: Int,
        val leveledUp: Boolean,
        val completedMission: WordMission? = null
    ) : LastMoveEvent

    data class BoardRefreshed(
        val addedRottenCount: Int
    ) : LastMoveEvent

    data class InvalidWord(
        val word: String,
        val reason: InvalidWordReason
    ) : LastMoveEvent

    data class GameOver(
        val causePosition: BoardPosition
    ) : LastMoveEvent
}

sealed interface HintResult {
    data class Applied(val state: GameState) : HintResult
    data object NoHintsRemaining : HintResult
    data object NoWordAvailable : HintResult
    data object AlreadyHighlighted : HintResult
    data object NotAllowed : HintResult
}

/**
 * Immutable snapshot of the complete Leseratte game state.
 *
 * [board] holds 7 columns (indices 0..6) with alternating heights 7-8-7-8-7-8-7 (52 tiles total).
 * Within each column, index 0 is the bottom row (`row == 0`).
 */
data class GameState(
    val board: List<List<Tile>>,
    val selectedPath: List<BoardPosition> = emptyList(),
    val score: Int = 0,
    val highScore: Int = 0,
    val level: Int = 1,
    val status: GameStatus = GameStatus.PLAYING,
    val phase: GamePhase = GamePhase.PLAYING,
    val gameOverOrigin: BoardPosition? = null,
    val activeMission: WordMission? = null,
    val lastMissionWord: String? = null,
    val hintsRemaining: Int = GameBalancing.INITIAL_HINTS,
    val ratMood: RatMood = RatMood.CALM,
    val stats: GameStats = GameStats(),
    val nextTileId: Long = 1L,
    val lastMoveEvent: LastMoveEvent? = null
) {
    fun tileAt(col: Int, row: Int): Tile? =
        board.getOrNull(col)?.getOrNull(row)

    fun tileAt(position: BoardPosition): Tile? =
        tileAt(position.col, position.row)

    fun allTiles(): List<Tile> = board.flatten()

    fun selectedTiles(): List<Tile> =
        selectedPath.mapNotNull { tileAt(it) }

    fun currentWord(): String =
        LetterConfig.wordFromTiles(selectedTiles())

    /**
     * True if at least one rotten tile sits on the bottom row (`row == 0`) of any column.
     */
    val hasRottenOnBottomRow: Boolean
        get() = board.any { col -> col.any { it.isRotten && it.row == 0 } }

    /**
     * Refresh ("Neu mischen") is allowed only during active play when no rotten tile
     * is already sitting on the bottom row (`row == 0`) of any column.
     */
    val canRefresh: Boolean
        get() = status == GameStatus.PLAYING &&
            phase == GamePhase.PLAYING &&
            !hasRottenOnBottomRow

    val canUseHint: Boolean
        get() = status == GameStatus.PLAYING &&
            phase == GamePhase.PLAYING &&
            hintsRemaining > 0
}
