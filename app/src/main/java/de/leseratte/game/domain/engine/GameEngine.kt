package de.leseratte.game.domain.engine

import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GameBalancing
import de.leseratte.game.domain.model.GamePhase
import de.leseratte.game.domain.model.GameState
import de.leseratte.game.domain.model.GameStatus
import de.leseratte.game.domain.model.HintResult
import de.leseratte.game.domain.model.InvalidWordReason
import de.leseratte.game.domain.model.LastMoveEvent
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.MissionComplexity
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.WordEvaluation
import de.leseratte.game.domain.model.WordMission
import de.leseratte.game.domain.repository.DictionaryRepository
import kotlin.random.Random

/**
 * Central deterministic reducer for all Leseratte gameplay actions.
 *
 * Pure Kotlin (no Android framework dependencies) and fully deterministic when constructed
 * with a seeded [Random].
 */
class GameEngine(
    private val random: Random = Random.Default
) {

    fun newGame(highScore: Int = 0): GameState {
        val (initialBoard, nextId) = BoardGenerator.generateInitialBoard(
            nextTileIdStart = 1L,
            random = random
        )
        return GameState(
            board = initialBoard,
            selectedPath = emptyList(),
            score = 0,
            highScore = highScore,
            level = 1,
            status = GameStatus.PLAYING,
            phase = GamePhase.PLAYING,
            gameOverOrigin = null,
            activeMission = null,
            lastMissionWord = null,
            hintsRemaining = GameBalancing.INITIAL_HINTS,
            ratMood = RatMood.CALM,
            nextTileId = nextId,
            lastMoveEvent = null
        )
    }

    /**
     * Handles tapping onto [position]:
     * 1. If path is empty -> starts a new selection at [position].
     * 2. If [position] is already in the path:
     *    - Last tile -> removes it (undo last step; clears if length 1).
     *    - Earlier tile -> trims the path up to and including [position].
     * 3. If [position] is adjacent to the last tile -> appends it.
     * 4. If [position] is neither in the path nor adjacent to the last tile:
     *    - When `path.size == 1` -> replaces the single selected tile with `[position]`.
     *    - When `path.size >= 2` -> ignores the tap to protect multi-letter selections.
     */
    fun selectTile(state: GameState, position: BoardPosition): GameState {
        if (!state.isInputAllowed()) return state
        if (!BoardGeometry.isValidPosition(position)) return state

        val currentPath = state.selectedPath
        if (currentPath.isEmpty()) {
            return state.copy(selectedPath = listOf(position))
        }
        val existingIndex = currentPath.indexOf(position)
        if (existingIndex != -1) {
            val trimmedPath = if (existingIndex == currentPath.lastIndex) {
                currentPath.dropLast(1)
            } else {
                currentPath.take(existingIndex + 1)
            }
            return state.copy(selectedPath = trimmedPath)
        }
        if (BoardGeometry.canAppendToPath(currentPath, position)) {
            return state.copy(selectedPath = currentPath + position)
        }
        return if (currentPath.size == 1) {
            state.copy(selectedPath = listOf(position))
        } else {
            state
        }
    }

    fun deselectLastTile(state: GameState): GameState {
        if (!state.isInputAllowed() || state.selectedPath.isEmpty()) return state
        return state.copy(selectedPath = state.selectedPath.dropLast(1))
    }

    fun clearSelection(state: GameState): GameState {
        if (!state.isInputAllowed() || state.selectedPath.isEmpty()) return state
        return state.copy(selectedPath = emptyList())
    }

    /**
     * Evaluates the currently selected path without mutating game state (used for live score preview).
     */
    fun evaluateSelection(
        state: GameState,
        dictionary: DictionaryRepository
    ): WordEvaluation {
        val path = state.selectedPath
        if (path.isEmpty()) {
            return WordEvaluation(
                word = "",
                isValid = false,
                scoreBreakdown = null,
                invalidReason = InvalidWordReason.EMPTY_PATH
            )
        }
        if (!BoardGeometry.isValidPath(path)) {
            return WordEvaluation(
                word = "",
                isValid = false,
                scoreBreakdown = null,
                invalidReason = InvalidWordReason.INVALID_PATH
            )
        }
        val tiles = state.selectedTiles()
        if (tiles.size != path.size) {
            return WordEvaluation(
                word = "",
                isValid = false,
                scoreBreakdown = null,
                invalidReason = InvalidWordReason.INVALID_PATH
            )
        }
        val word = LetterConfig.wordFromTiles(tiles)
        if (word.length < ScoringEngine.MIN_WORD_LENGTH) {
            return WordEvaluation(
                word = word,
                isValid = false,
                scoreBreakdown = null,
                invalidReason = InvalidWordReason.TOO_SHORT
            )
        }
        if (!dictionary.isValidWord(word)) {
            return WordEvaluation(
                word = word,
                isValid = false,
                scoreBreakdown = null,
                invalidReason = InvalidWordReason.NOT_IN_DICTIONARY
            )
        }

        val breakdown = ScoringEngine.calculateWordScore(tiles)
        return WordEvaluation(
            word = word,
            isValid = true,
            scoreBreakdown = breakdown,
            invalidReason = InvalidWordReason.NONE
        )
    }

    /**
     * Submits the currently selected path as a word.
     *
     * Turn lifecycle:
     * 1. Validate path and dictionary membership.
     * 2. Compute points, bonus multipliers, and bonus tile reward (for 5/6/7+ letters).
     * 3. Remove selected tiles (rescuing any rotten tiles included in the word).
     * 4. Apply gravity and refill top tiles (spawning earned bonus tile on a newly dropped tile).
     * 5. Check Last Chance rule: if any pre-existing `isLastChance` rotten tile was NOT removed,
     *    transition to `GAME_OVER`.
     * 6. Advance surviving pre-existing rotten tiles down 1 row (destroying tile below, setting
     *    `isLastChance = true` if reaching `row == 0`).
     * 7. Roll for spawning a new rotten tile in upper rows for short words (3-4 letters).
     * 8. Update score, level, high score, stats, and Leseratte mood.
     */
    fun submitWord(
        state: GameState,
        dictionary: DictionaryRepository
    ): GameState {
        if (!state.isInputAllowed()) return state

        val evaluation = evaluateSelection(state, dictionary)
        if (!evaluation.isValid || evaluation.scoreBreakdown == null) {
            return state.copy(
                lastMoveEvent = LastMoveEvent.InvalidWord(
                    word = evaluation.word,
                    reason = evaluation.invalidReason
                )
            )
        }

        val breakdown = evaluation.scoreBreakdown
        val selectedTiles = state.selectedTiles()
        val removedPositions = state.selectedPath.toSet()

        val clearedRottenCount = selectedTiles.count { it.isRotten }
        val usedBonusCount = selectedTiles.count { it.isBonus }

        val preExistingRottenIds = state.allTiles()
            .asSequence()
            .filter { it.isRotten && it.position !in removedPositions }
            .map { it.id }
            .toSet()

        val ignoredLastChanceTile = RottenTileEngine.findIgnoredLastChanceTile(
            boardBeforeMove = state.board,
            removedPositions = removedPositions
        )

        // Check if this valid word fulfills an open Level-Up mission (single-pass, no loop possible).
        val completedMission = state.activeMission?.takeIf { mission ->
            !mission.isCompleted && mission.targetWord == breakdown.word
        }?.copy(isCompleted = true)
        val missionBonusPoints = completedMission?.bonusPoints ?: 0

        val newScore = state.score + breakdown.totalPoints + missionBonusPoints
        val newHighScore = maxOf(state.highScore, newScore)
        val newLevel = ScoringEngine.calculateLevel(newScore)
        val leveledUp = newLevel > state.level

        val updatedStats = state.stats.copy(
            wordsPlayed = state.stats.wordsPlayed + 1,
            longestWord = if (breakdown.word.length > state.stats.longestWord.length) {
                breakdown.word
            } else {
                state.stats.longestWord
            },
            bestWord = if (breakdown.totalPoints > state.stats.bestWordScore) {
                breakdown.word
            } else {
                state.stats.bestWord
            },
            bestWordScore = maxOf(state.stats.bestWordScore, breakdown.totalPoints),
            rottenTilesCleared = state.stats.rottenTilesCleared + clearedRottenCount,
            bonusTilesUsed = state.stats.bonusTilesUsed + usedBonusCount
        )

        val (refilledBoard, idAfterRefill) = BoardGenerator.refillAfterRemoval(
            board = state.board,
            removedPositions = removedPositions,
            bonusTypeToSpawn = breakdown.spawnedBonusType,
            nextTileIdStart = state.nextTileId,
            random = random
        )

        if (ignoredLastChanceTile != null) {
            return state.copy(
                board = refilledBoard,
                selectedPath = emptyList(),
                score = newScore,
                highScore = newHighScore,
                level = newLevel,
                status = GameStatus.GAME_OVER,
                phase = GamePhase.GAME_OVER_ANIMATING,
                gameOverOrigin = ignoredLastChanceTile.position,
                activeMission = completedMission ?: state.activeMission,
                lastMissionWord = completedMission?.targetWord ?: state.lastMissionWord,
                ratMood = RatMood.GAME_OVER,
                stats = updatedStats,
                nextTileId = idAfterRefill,
                lastMoveEvent = LastMoveEvent.GameOver(causePosition = ignoredLastChanceTile.position)
            )
        }

        val (advancedBoard, idAfterRottenMove) = RottenTileEngine.advanceRottenTiles(
            board = refilledBoard,
            preExistingRottenIds = preExistingRottenIds,
            nextTileIdStart = idAfterRefill,
            random = random
        )

        val finalBoard = if (RottenTileEngine.shouldSpawnRottenTile(breakdown.word.length, state.level, random)) {
            RottenTileEngine.spawnRottenTilesInUpperRows(
                board = advancedBoard,
                count = 1,
                random = random,
                preferTopRow = true
            ).first
        } else {
            advancedBoard
        }

        val nextActiveMission: WordMission?
        val nextLastMissionWord: String?
        if (leveledUp) {
            val excludeWord = state.activeMission?.targetWord ?: state.lastMissionWord
            val newMission = createMissionForLevel(
                level = newLevel,
                dictionary = dictionary,
                excludeWord = excludeWord
            )
            nextActiveMission = newMission
            nextLastMissionWord = newMission?.targetWord ?: excludeWord
        } else if (completedMission != null) {
            nextActiveMission = completedMission
            nextLastMissionWord = completedMission.targetWord
        } else {
            nextActiveMission = state.activeMission
            nextLastMissionWord = state.lastMissionWord
        }

        val mood = computeMoodAfterWord(
            board = finalBoard,
            wordLength = breakdown.word.length,
            usedBonusCount = usedBonusCount,
            leveledUp = leveledUp || completedMission != null
        )

        val nextHintsRemaining = GameBalancing.applyHintRefill(
            currentHints = state.hintsRemaining,
            previousLevel = state.level,
            newLevel = newLevel
        )

        return state.copy(
            board = finalBoard,
            selectedPath = emptyList(),
            score = newScore,
            highScore = newHighScore,
            level = newLevel,
            status = GameStatus.PLAYING,
            activeMission = nextActiveMission,
            lastMissionWord = nextLastMissionWord,
            hintsRemaining = nextHintsRemaining,
            ratMood = mood,
            stats = updatedStats,
            nextTileId = idAfterRottenMove,
            lastMoveEvent = LastMoveEvent.WordSubmitted(
                word = breakdown.word,
                points = breakdown.totalPoints,
                spawnedBonus = breakdown.spawnedBonusType,
                clearedRottenCount = clearedRottenCount,
                leveledUp = leveledUp,
                completedMission = completedMission
            )
        )
    }

    private fun createMissionForLevel(
        level: Int,
        dictionary: DictionaryRepository,
        excludeWord: String?
    ): WordMission? {
        val preferred = GameBalancing.drawMissionComplexity(level, random)
        val fallbackOrder = listOf(preferred) + MissionComplexity.entries.filter { it != preferred }
        for (complexity in fallbackOrder) {
            val candidate = dictionary.getRandomMissionWord(
                length = complexity.wordLength,
                excludeWord = excludeWord,
                random = random
            )
            if (candidate != null) {
                return WordMission(
                    targetWord = candidate,
                    complexity = MissionComplexity.fromWordLength(candidate.length),
                    bonusPoints = GameBalancing.missionBonusPoints(complexity, level),
                    isCompleted = false
                )
            }
        }
        return null
    }

    /**
     * Completes the Game-Over rot-wave animation and transitions into the final [GamePhase.GAME_OVER].
     */
    fun finishGameOverAnimation(state: GameState): GameState {
        if (state.phase != GamePhase.GAME_OVER_ANIMATING) return state
        return state.copy(
            phase = GamePhase.GAME_OVER,
            status = GameStatus.GAME_OVER,
            ratMood = RatMood.GAME_OVER
        )
    }

    /**
     * Returns whether "Neu mischen" (Board Refresh) is currently permitted.
     * Blocked when the game is not in [GamePhase.PLAYING] or when any rotten tile
     * already sits on the bottom row (`row == 0`) of its column.
     */
    fun canRefresh(state: GameState): Boolean = state.canRefresh

    /**
     * Triggers the Refresh ("Neu mischen") action when [canRefresh] is true:
     * - Guard: immediately returns [state] unchanged if [canRefresh] is false.
     * - Drops every existing rotten tile down by 1 row (`row -> row - 1`) bottom-to-top.
     * - Re-rolls remaining tiles and spawns additional rotten tiles in upper rows only.
     * - If a rotten tile reaches `row == 0`, activates "Last Chance" (`PANIC` mood, no Game Over)
     *   which automatically locks further refreshes until that bottom rotten tile is cleared.
     */
    fun refreshBoard(state: GameState): GameState {
        if (!canRefresh(state)) return state

        val result = BoardGenerator.refreshBoard(
            board = state.board,
            level = state.level,
            nextTileIdStart = state.nextTileId,
            random = random
        )

        val reachedLastChance = result.board.any { col -> col.any { it.isRotten && it.isLastChance } }
        val nextMood = if (reachedLastChance) RatMood.PANIC else RatMood.SHUFFLING

        return state.copy(
            board = result.board,
            selectedPath = emptyList(),
            status = GameStatus.PLAYING,
            phase = GamePhase.PLAYING,
            ratMood = nextMood,
            stats = state.stats.copy(refreshCount = state.stats.refreshCount + 1),
            nextTileId = result.nextTileId,
            lastMoveEvent = LastMoveEvent.BoardRefreshed(addedRottenCount = result.addedRottenCount)
        )
    }

    private fun GameState.isInputAllowed(): Boolean =
        status == GameStatus.PLAYING && phase == GamePhase.PLAYING

    /**
     * Computes the resting mood of the Leseratte avatar based solely on board danger & status.
     */
    fun computeRestingRatMood(board: List<List<Tile>>, status: GameStatus): RatMood {
        if (status == GameStatus.GAME_OVER) return RatMood.GAME_OVER
        var lowestRottenRow = Int.MAX_VALUE
        var hasLastChance = false
        for (col in board) {
            for (tile in col) {
                if (tile.isRotten) {
                    if (tile.isLastChance) hasLastChance = true
                    if (tile.row < lowestRottenRow) lowestRottenRow = tile.row
                }
            }
        }
        return when {
            hasLastChance -> RatMood.PANIC
            lowestRottenRow <= 2 -> RatMood.WORRIED
            else -> RatMood.CALM
        }
    }

    /**
     * Attempts to use 1 hint to highlight a valid word path on the board.
     * - Consumes 1 hint only when a new valid word path is found.
     * - Does not consume a hint if no hints remain, if no valid word exists, or if the
     *   exact same hinted path is already selected.
     */
    fun requestHint(
        state: GameState,
        dictionary: DictionaryRepository
    ): HintResult {
        if (!state.isInputAllowed()) return HintResult.NotAllowed
        if (state.hintsRemaining <= 0) return HintResult.NoHintsRemaining

        val hintPath = findAnyValidWordPath(state.board, dictionary)
            ?: return HintResult.NoWordAvailable
        if (hintPath == state.selectedPath) {
            return HintResult.AlreadyHighlighted
        }

        val updated = state.copy(
            selectedPath = hintPath,
            hintsRemaining = (state.hintsRemaining - 1).coerceAtLeast(0)
        )
        return HintResult.Applied(updated)
    }

    /**
     * Uses DAWG prefix pruning to find a valid playable word path on [board], or null if deadlocked.
     */
    fun findAnyValidWordPath(
        board: List<List<Tile>>,
        dictionary: DictionaryRepository,
        maxDepth: Int = 8
    ): List<BoardPosition>? {
        if (!dictionary.isLoaded) return null

        val visited = Array(BoardGeometry.COLUMN_COUNT) { col ->
            BooleanArray(BoardGeometry.columnHeight(col))
        }
        val path = ArrayList<BoardPosition>(maxDepth)

        fun dfs(pos: BoardPosition, currentPrefix: String): Boolean {
            if (!dictionary.hasPrefix(currentPrefix)) return false
            if (currentPrefix.length >= ScoringEngine.MIN_WORD_LENGTH &&
                dictionary.isValidWord(currentPrefix)
            ) {
                return true
            }
            if (path.size >= maxDepth) return false

            for (neighbor in BoardGeometry.neighborsOf(pos)) {
                if (!visited[neighbor.col][neighbor.row]) {
                    val nextTile = board[neighbor.col][neighbor.row]
                    val nextPrefix = currentPrefix + LetterConfig.normalizeWord(nextTile.letter)
                    visited[neighbor.col][neighbor.row] = true
                    path.add(neighbor)
                    if (dfs(neighbor, nextPrefix)) return true
                    path.removeAt(path.lastIndex)
                    visited[neighbor.col][neighbor.row] = false
                }
            }
            return false
        }

        for (col in 0 until BoardGeometry.COLUMN_COUNT) {
            for (row in 0 until BoardGeometry.columnHeight(col)) {
                val startPos = BoardPosition(col, row)
                val startPrefix = LetterConfig.normalizeWord(board[col][row].letter)
                visited[col][row] = true
                path.add(startPos)
                if (dfs(startPos, startPrefix)) {
                    return path.toList()
                }
                path.removeAt(path.lastIndex)
                visited[col][row] = false
            }
        }
        return null
    }

    private fun computeMoodAfterWord(
        board: List<List<Tile>>,
        wordLength: Int,
        usedBonusCount: Int,
        leveledUp: Boolean
    ): RatMood {
        val resting = computeRestingRatMood(board, GameStatus.PLAYING)
        if (resting == RatMood.PANIC) return RatMood.PANIC
        if (wordLength >= 5 || usedBonusCount > 0 || leveledUp) return RatMood.EXCITED
        return resting
    }
}
