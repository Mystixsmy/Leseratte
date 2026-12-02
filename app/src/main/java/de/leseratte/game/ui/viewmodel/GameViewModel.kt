package de.leseratte.game.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import de.leseratte.game.domain.engine.BoardGeometry
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.engine.ScoringEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GameBalancing
import de.leseratte.game.domain.model.GamePhase
import de.leseratte.game.domain.model.GameState
import de.leseratte.game.domain.model.GameStats
import de.leseratte.game.domain.model.GameStatus
import de.leseratte.game.domain.model.HintResult
import de.leseratte.game.domain.model.InvalidWordReason
import de.leseratte.game.domain.model.LastMoveEvent
import de.leseratte.game.domain.model.RatAppearanceTier
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.domain.model.WordMission
import de.leseratte.game.domain.repository.DictionaryRepository
import de.leseratte.game.domain.repository.GamePersistenceRepository
import de.leseratte.game.ui.sound.GameSoundPlayer
import de.leseratte.game.ui.sound.NoOpGameSoundPlayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class FeedbackType {
    INFO,
    WORD_ACCEPTED,
    INVALID_WORD
}

/**
 * UI-ready snapshot observed by the Compose Tablet UI.
 */
data class GameUiState(
    val isLoading: Boolean = true,
    val board: List<List<Tile>> = emptyList(),
    val selectedPath: List<BoardPosition> = emptyList(),
    val currentWord: String = "",
    val previewPoints: Int = 0,
    val previewBasePoints: Int = 0,
    val previewLengthMultiplier: Double = 1.0,
    val previewBonusMultiplier: Double = 1.0,
    val previewSpawnedBonus: TileType? = null,
    val isCurrentWordValid: Boolean = false,
    val invalidWordReason: InvalidWordReason = InvalidWordReason.EMPTY_PATH,
    val score: Int = 0,
    val highScore: Int = 0,
    val level: Int = 1,
    val levelProgress: Float = 0f,
    val nextLevelScore: Int = ScoringEngine.scoreThresholdForLevel(2),
    val status: GameStatus = GameStatus.PLAYING,
    val phase: GamePhase = GamePhase.PLAYING,
    val gameOverOrigin: BoardPosition? = null,
    val rotWaveDistances: Map<BoardPosition, Int> = emptyMap(),
    val maxRotWaveDistance: Int = 0,
    val gameOverWaveDurationMs: Long = GameViewModel.DEFAULT_GAME_OVER_WAVE_DURATION_MS,
    val ratMood: RatMood = RatMood.CALM,
    val stats: GameStats = GameStats(),
    val hasLastChanceDanger: Boolean = false,
    val canRefresh: Boolean = false,
    val hintsRemaining: Int = GameBalancing.INITIAL_HINTS,
    val maxHints: Int = GameBalancing.MAX_HINTS,
    val canUseHint: Boolean = false,
    val activeMission: WordMission? = null,
    val showMissionPanel: Boolean = false,
    val unlockedOutfitTier: RatAppearanceTier? = null,
    val lastCompletedMission: WordMission? = null,
    val missionCelebrationId: Int = 0,
    val isSoundEnabled: Boolean = true,
    val showRulesDialog: Boolean = false,
    val feedbackMessage: String? = null,
    val feedbackId: Int = 0,
    val feedbackType: FeedbackType = FeedbackType.INFO,
    val lastMoveEvent: LastMoveEvent? = null
)

/**
 * One-shot events for sound triggers, haptics, and celebratory animations.
 */
sealed interface GameUiEvent {
    data class WordAccepted(
        val word: String,
        val points: Int,
        val spawnedBonus: TileType?,
        val leveledUp: Boolean
    ) : GameUiEvent

    data class InvalidWordFeedback(
        val word: String,
        val reason: InvalidWordReason
    ) : GameUiEvent

    data class BoardShuffled(
        val addedRottenCount: Int
    ) : GameUiEvent

    data object LastChanceWarning : GameUiEvent

    data class GameOverTriggered(
        val finalScore: Int,
        val isNewHighScore: Boolean
    ) : GameUiEvent

    data class MissionCompleted(
        val mission: WordMission
    ) : GameUiEvent
}

class GameViewModel(
    private val dictionaryRepository: DictionaryRepository,
    private val persistenceRepository: GamePersistenceRepository,
    private val gameEngine: GameEngine = GameEngine(),
    private val soundPlayer: GameSoundPlayer = NoOpGameSoundPlayer,
    private val transientMoodDurationMs: Long = DEFAULT_TRANSIENT_MOOD_DURATION_MS,
    private val gameOverWaveDurationMs: Long = DEFAULT_GAME_OVER_WAVE_DURATION_MS,
    private val gameOverPostWavePauseMs: Long = DEFAULT_GAME_OVER_POST_WAVE_PAUSE_MS,
    private val levelUpSoundDelayMs: Long = DEFAULT_LEVEL_UP_SOUND_DELAY_MS
) : ViewModel() {

    private var currentState: GameState? = null
    private var moodResetJob: Job? = null
    private var gameOverAnimationJob: Job? = null
    private var levelUpSoundJob: Job? = null

    private val _uiState = MutableStateFlow(
        GameUiState(gameOverWaveDurationMs = gameOverWaveDurationMs)
    )
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<GameUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<GameUiEvent> = _events.asSharedFlow()

    init {
        initializeGame()
    }

    private fun initializeGame() {
        viewModelScope.launch {
            dictionaryRepository.ensureLoaded()
            val storedHighScore = persistenceRepository.loadHighScore()
            val soundEnabled = persistenceRepository.loadSoundEnabled()
            val savedState = persistenceRepository.loadGameState()

            val initialState = if (savedState != null && savedState.status == GameStatus.PLAYING) {
                val restingMood = gameEngine.computeRestingRatMood(savedState.board, savedState.status)
                savedState.copy(
                    highScore = maxOf(savedState.highScore, storedHighScore, savedState.score),
                    phase = GamePhase.PLAYING,
                    gameOverOrigin = null,
                    ratMood = restingMood,
                    selectedPath = emptyList()
                )
            } else {
                gameEngine.newGame(highScore = storedHighScore).also { fresh ->
                    persistenceRepository.saveGameState(fresh)
                }
            }

            currentState = initialState
            publishState(
                state = initialState,
                isLoading = false,
                isSoundEnabled = soundEnabled,
                feedbackMessage = null
            )
        }
    }

    fun onTileTapped(position: BoardPosition) {
        val state = currentState ?: return
        if (_uiState.value.isLoading || state.phase != GamePhase.PLAYING) return

        val updated = gameEngine.selectTile(state, position)
        if (updated.selectedPath == state.selectedPath) return

        playSelectionChangeSound(oldPath = state.selectedPath, newPath = updated.selectedPath)
        currentState = updated
        publishState(state = updated, feedbackMessage = null)
    }

    /**
     * Handles continuous drag/swipe selection across tiles.
     * Dragging back onto the penultimate tile cleanly backtracks one step.
     */
    fun onTileDragEnter(position: BoardPosition) {
        val state = currentState ?: return
        if (_uiState.value.isLoading || state.phase != GamePhase.PLAYING) return
        if (!BoardGeometry.isValidPosition(position)) return

        val path = state.selectedPath
        val updated = when {
            path.isEmpty() -> gameEngine.selectTile(state, position)
            path.last() == position -> state
            path.size >= 2 && path[path.size - 2] == position -> gameEngine.deselectLastTile(state)
            BoardGeometry.canAppendToPath(path, position) -> gameEngine.selectTile(state, position)
            else -> state
        }

        if (updated.selectedPath == state.selectedPath) return
        playSelectionChangeSound(oldPath = state.selectedPath, newPath = updated.selectedPath)
        currentState = updated
        publishState(state = updated, feedbackMessage = null)
    }

    fun onClearSelection() {
        val state = currentState ?: return
        if (state.phase != GamePhase.PLAYING || state.selectedPath.isEmpty()) return

        val updated = gameEngine.clearSelection(state)
        playSoundIfEnabled { playTileDeselect() }
        currentState = updated
        publishState(state = updated, feedbackMessage = null)
    }

    fun onSubmitWord() {
        val state = currentState ?: return
        if (_uiState.value.isLoading || state.phase != GamePhase.PLAYING) return

        val previousHighScore = state.highScore
        val hadLastChanceBefore = hasLastChanceTile(state.board)

        val updated = gameEngine.submitWord(state, dictionaryRepository)
        when (val event = updated.lastMoveEvent) {
            is LastMoveEvent.InvalidWord -> {
                currentState = updated
                val message = when (event.reason) {
                    InvalidWordReason.EMPTY_PATH -> "Wähle zuerst Buchstaben aus"
                    InvalidWordReason.TOO_SHORT -> "Mindestens 3 Buchstaben benötigt"
                    InvalidWordReason.NOT_IN_DICTIONARY -> "„${event.word}“ ist nicht im Wörterbuch"
                    InvalidWordReason.INVALID_PATH -> "Ungültiger Pfad"
                    InvalidWordReason.NONE -> null
                }
                publishState(
                    state = updated,
                    feedbackMessage = message,
                    feedbackType = FeedbackType.INVALID_WORD
                )
                playSoundIfEnabled { playWordInvalid() }
                _events.tryEmit(GameUiEvent.InvalidWordFeedback(event.word, event.reason))
            }

            is LastMoveEvent.WordSubmitted -> {
                moodResetJob?.cancel()
                val usedBonusTile = updated.stats.bonusTilesUsed > state.stats.bonusTilesUsed
                val completedMission = event.completedMission
                val isBonusWord = event.word.length >= 5 ||
                    event.spawnedBonus != null ||
                    usedBonusTile ||
                    completedMission != null
                currentState = updated
                val bonusSuffix = when (event.spawnedBonus) {
                    TileType.BONUS_CHEESE -> " • Goldener Käsestein!"
                    TileType.BONUS_BERRY -> " • Rubin-Beere!"
                    TileType.BONUS_CRYSTAL -> " • Saphir-Kristall!"
                    else -> ""
                }
                val missionSuffix = if (completedMission != null) {
                    " • Mission erfüllt (+${completedMission.bonusPoints} Bonus!)"
                } else {
                    ""
                }
                val gainedHints = (updated.hintsRemaining - state.hintsRemaining).coerceAtLeast(0)
                val hintSuffix = if (gainedHints > 0) " • +$gainedHints Tipp!" else ""
                val message = "${event.word}: +${event.points} Punkte$bonusSuffix$missionSuffix$hintSuffix"
                val shouldShowMissionPanel = if (event.leveledUp && updated.activeMission != null) {
                    true
                } else {
                    _uiState.value.showMissionPanel
                }
                val unlockedOutfit = if (event.leveledUp) {
                    val previousTier = RatAppearanceTier.fromLevel(state.level)
                    val newTier = RatAppearanceTier.fromLevel(updated.level)
                    if (newTier != previousTier) newTier else null
                } else {
                    _uiState.value.unlockedOutfitTier
                }
                val nextCompletedMission = completedMission ?: _uiState.value.lastCompletedMission
                val nextCelebrationId = if (completedMission != null) {
                    _uiState.value.missionCelebrationId + 1
                } else {
                    _uiState.value.missionCelebrationId
                }
                publishState(
                    state = updated,
                    showMissionPanel = shouldShowMissionPanel,
                    unlockedOutfitTier = unlockedOutfit,
                    lastCompletedMission = nextCompletedMission,
                    missionCelebrationId = nextCelebrationId,
                    feedbackMessage = message,
                    feedbackType = FeedbackType.WORD_ACCEPTED
                )

                if (isBonusWord) {
                    playSoundIfEnabled { playWordBonus() }
                } else {
                    playSoundIfEnabled { playWordValid() }
                }

                if (completedMission != null) {
                    _events.tryEmit(GameUiEvent.MissionCompleted(completedMission))
                }

                if (event.leveledUp) {
                    scheduleLevelUpSound()
                }

                _events.tryEmit(
                    GameUiEvent.WordAccepted(
                        word = event.word,
                        points = event.points,
                        spawnedBonus = event.spawnedBonus,
                        leveledUp = event.leveledUp
                    )
                )

                val hasLastChanceNow = hasLastChanceTile(updated.board)
                if (hasLastChanceNow && !hadLastChanceBefore) {
                    _events.tryEmit(GameUiEvent.LastChanceWarning)
                }

                persistStateAsync(updated)

                if (updated.ratMood == RatMood.EXCITED) {
                    scheduleRestingMoodReset()
                }
            }

            is LastMoveEvent.GameOver -> {
                moodResetJob?.cancel()
                gameOverAnimationJob?.cancel()
                levelUpSoundJob?.cancel()
                currentState = updated
                publishState(
                    state = updated,
                    showMissionPanel = false,
                    feedbackMessage = "Die Fäulnis breitet sich im Regal aus … (Tippen zum Überspringen)"
                )
                playSoundIfEnabled { playGameOver() }
                _events.tryEmit(
                    GameUiEvent.GameOverTriggered(
                        finalScore = updated.score,
                        isNewHighScore = updated.score > previousHighScore
                    )
                )
                persistStateAsync(updated)
                scheduleGameOverAnimationFinish()
            }

            else -> Unit
        }
    }

    /**
     * Immediately skips the Game-Over rot wave animation and reveals the Game-Over dialog.
     */
    fun onSkipGameOverAnimation() {
        val state = currentState ?: return
        if (state.phase != GamePhase.GAME_OVER_ANIMATING) return
        gameOverAnimationJob?.cancel()
        completeGameOverTransition()
    }

    fun onRefreshBoard() {
        val state = currentState ?: return
        if (_uiState.value.isLoading || state.phase != GamePhase.PLAYING) return
        if (!gameEngine.canRefresh(state)) {
            onRefreshBlockedHint()
            return
        }

        val hadLastChanceBefore = hasLastChanceTile(state.board)
        moodResetJob?.cancel()
        val updated = gameEngine.refreshBoard(state)
        if (updated === state) return
        val addedRotten = (updated.lastMoveEvent as? LastMoveEvent.BoardRefreshed)?.addedRottenCount ?: 0
        val hasLastChanceNow = hasLastChanceTile(updated.board)

        currentState = updated
        val message = when {
            hasLastChanceNow -> "Letzte Chance! Schimmelstein unten jetzt verbauen!"
            addedRotten > 0 -> "Regal neu gemischt (+$addedRotten Schimmel oben)"
            else -> "Regal neu gemischt"
        }
        publishState(
            state = updated,
            feedbackMessage = message,
            feedbackType = if (hasLastChanceNow) FeedbackType.INVALID_WORD else FeedbackType.INFO
        )
        playSoundIfEnabled { playBoardRefresh() }
        _events.tryEmit(GameUiEvent.BoardShuffled(addedRotten))
        if (hasLastChanceNow && !hadLastChanceBefore) {
            _events.tryEmit(GameUiEvent.LastChanceWarning)
        }
        persistStateAsync(updated)
        if (updated.ratMood == RatMood.SHUFFLING) {
            scheduleRestingMoodReset()
        }
    }

    /**
     * Displays a brief non-blocking hint in the floating overlay when the player taps
     * a disabled refresh control while a rotten tile sits on the bottom row.
     */
    fun onRefreshBlockedHint() {
        val state = currentState ?: return
        if (_uiState.value.isLoading || state.phase != GamePhase.PLAYING) return
        if (!state.hasRottenOnBottomRow) return
        _uiState.update {
            it.copy(
                feedbackMessage = "Schimmelstein unten erst entfernen!",
                feedbackId = it.feedbackId + 1,
                feedbackType = FeedbackType.INVALID_WORD
            )
        }
    }

    fun onNewGame() {
        val previous = currentState
        val bestHighScore = maxOf(
            _uiState.value.highScore,
            previous?.highScore ?: 0,
            previous?.score ?: 0
        )
        moodResetJob?.cancel()
        gameOverAnimationJob?.cancel()
        levelUpSoundJob?.cancel()
        val fresh = gameEngine.newGame(highScore = bestHighScore)
        currentState = fresh
        publishState(
            state = fresh,
            isLoading = false,
            showRulesDialog = false,
            showMissionPanel = false,
            unlockedOutfitTier = null,
            lastCompletedMission = null,
            missionCelebrationId = 0,
            feedbackMessage = null,
            resetFeedbackId = true
        )
        viewModelScope.launch {
            persistenceRepository.clearSavedGame()
            persistenceRepository.saveGameState(fresh)
        }
    }

    fun onToggleSound() {
        val nextEnabled = !_uiState.value.isSoundEnabled
        _uiState.update { it.copy(isSoundEnabled = nextEnabled) }
        viewModelScope.launch {
            persistenceRepository.saveSoundEnabled(nextEnabled)
        }
    }

    fun onShowRulesDialog(show: Boolean) {
        _uiState.update { it.copy(showRulesDialog = show) }
    }

    fun onShowMissionPanel(show: Boolean) {
        _uiState.update { it.copy(showMissionPanel = show) }
    }

    fun onDismissMissionPanel() {
        _uiState.update { it.copy(showMissionPanel = false, unlockedOutfitTier = null) }
    }

    fun onHintRequested() {
        val state = currentState ?: return
        if (_uiState.value.isLoading || state.phase != GamePhase.PLAYING) return

        when (val result = gameEngine.requestHint(state, dictionaryRepository)) {
            is HintResult.Applied -> {
                currentState = result.state
                publishState(
                    state = result.state,
                    feedbackMessage = "Tipp gefunden! (${result.state.hintsRemaining}/${GameBalancing.MAX_HINTS} übrig)",
                    feedbackType = FeedbackType.INFO
                )
                persistStateAsync(result.state)
            }

            HintResult.AlreadyHighlighted -> {
                _uiState.update {
                    it.copy(
                        feedbackMessage = "Tipp ist bereits markiert!",
                        feedbackId = it.feedbackId + 1,
                        feedbackType = FeedbackType.INFO
                    )
                }
            }

            HintResult.NoHintsRemaining -> {
                onHintBlockedHint()
            }

            HintResult.NoWordAvailable -> {
                _uiState.update {
                    it.copy(
                        feedbackMessage = "Kein Wort gefunden – nutze „Neu mischen“!",
                        feedbackId = it.feedbackId + 1,
                        feedbackType = FeedbackType.INFO
                    )
                }
            }

            HintResult.NotAllowed -> Unit
        }
    }

    /**
     * Shows a brief non-blocking floating hint when tapping the disabled Tipp button at 0/3 hints.
     */
    fun onHintBlockedHint() {
        val state = currentState ?: return
        if (_uiState.value.isLoading || state.phase != GamePhase.PLAYING) return
        if (state.hintsRemaining > 0) return
        val nextLevel = GameBalancing.nextHintRefillLevel(state.level)
        _uiState.update {
            it.copy(
                feedbackMessage = "Keine Tipps übrig – +1 Tipp ab Level $nextLevel!",
                feedbackId = it.feedbackId + 1,
                feedbackType = FeedbackType.INVALID_WORD
            )
        }
    }

    private fun scheduleGameOverAnimationFinish() {
        val totalDelay = (gameOverWaveDurationMs + gameOverPostWavePauseMs).coerceAtLeast(0L)
        if (totalDelay == 0L) {
            completeGameOverTransition()
            return
        }
        gameOverAnimationJob?.cancel()
        gameOverAnimationJob = viewModelScope.launch {
            delay(totalDelay)
            completeGameOverTransition()
        }
    }

    private fun completeGameOverTransition() {
        val state = currentState ?: return
        if (state.phase != GamePhase.GAME_OVER_ANIMATING) return
        val finished = gameEngine.finishGameOverAnimation(state)
        currentState = finished
        publishState(
            state = finished,
            feedbackMessage = "Ein verfaulter Buchstabe hat den Regalboden erreicht!"
        )
    }

    private fun persistStateAsync(state: GameState) {
        viewModelScope.launch {
            persistenceRepository.saveGameState(state)
        }
    }

    private fun scheduleRestingMoodReset() {
        if (transientMoodDurationMs <= 0L) return
        moodResetJob?.cancel()
        moodResetJob = viewModelScope.launch {
            delay(transientMoodDurationMs)
            val latest = currentState ?: return@launch
            val restingMood = gameEngine.computeRestingRatMood(latest.board, latest.status)
            if (latest.ratMood != restingMood) {
                val settled = latest.copy(ratMood = restingMood)
                currentState = settled
                _uiState.update { it.copy(ratMood = restingMood) }
            }
        }
    }

    private fun publishState(
        state: GameState,
        isLoading: Boolean = false,
        isSoundEnabled: Boolean = _uiState.value.isSoundEnabled,
        showRulesDialog: Boolean = _uiState.value.showRulesDialog,
        showMissionPanel: Boolean = _uiState.value.showMissionPanel,
        unlockedOutfitTier: RatAppearanceTier? = _uiState.value.unlockedOutfitTier,
        lastCompletedMission: WordMission? = _uiState.value.lastCompletedMission,
        missionCelebrationId: Int = _uiState.value.missionCelebrationId,
        feedbackMessage: String? = _uiState.value.feedbackMessage,
        feedbackType: FeedbackType = FeedbackType.INFO,
        resetFeedbackId: Boolean = false
    ) {
        val nextFeedbackId = when {
            resetFeedbackId -> 0
            !feedbackMessage.isNullOrBlank() -> _uiState.value.feedbackId + 1
            else -> _uiState.value.feedbackId
        }
        val nextFeedbackType = when {
            resetFeedbackId -> FeedbackType.INFO
            !feedbackMessage.isNullOrBlank() -> feedbackType
            else -> _uiState.value.feedbackType
        }
        val evaluation = gameEngine.evaluateSelection(state, dictionaryRepository)
        val breakdown = evaluation.scoreBreakdown
        val hasDanger = hasLastChanceTile(state.board)

        val origin = state.gameOverOrigin
        val waveDistances = if (origin != null && state.phase != GamePhase.PLAYING) {
            BoardGeometry.waveDistancesFrom(origin)
        } else {
            emptyMap()
        }
        val maxWaveDistance = waveDistances.values.maxOrNull() ?: 0

        _uiState.value = GameUiState(
            isLoading = isLoading,
            board = state.board,
            selectedPath = state.selectedPath,
            currentWord = evaluation.word,
            previewPoints = breakdown?.totalPoints ?: 0,
            previewBasePoints = breakdown?.basePoints ?: 0,
            previewLengthMultiplier = breakdown?.lengthMultiplier ?: 1.0,
            previewBonusMultiplier = breakdown?.bonusMultiplier ?: 1.0,
            previewSpawnedBonus = breakdown?.spawnedBonusType,
            isCurrentWordValid = evaluation.isValid,
            invalidWordReason = evaluation.invalidReason,
            score = state.score,
            highScore = state.highScore,
            level = state.level,
            levelProgress = ScoringEngine.levelProgress(state.score),
            nextLevelScore = ScoringEngine.scoreThresholdForLevel(state.level + 1),
            status = state.status,
            phase = state.phase,
            gameOverOrigin = origin,
            rotWaveDistances = waveDistances,
            maxRotWaveDistance = maxWaveDistance,
            gameOverWaveDurationMs = gameOverWaveDurationMs,
            ratMood = state.ratMood,
            stats = state.stats,
            hasLastChanceDanger = hasDanger,
            canRefresh = !isLoading && gameEngine.canRefresh(state),
            hintsRemaining = state.hintsRemaining,
            maxHints = GameBalancing.MAX_HINTS,
            canUseHint = !isLoading && state.canUseHint,
            activeMission = state.activeMission,
            showMissionPanel = showMissionPanel,
            unlockedOutfitTier = unlockedOutfitTier,
            lastCompletedMission = lastCompletedMission,
            missionCelebrationId = missionCelebrationId,
            isSoundEnabled = isSoundEnabled,
            showRulesDialog = showRulesDialog,
            feedbackMessage = feedbackMessage,
            feedbackId = nextFeedbackId,
            feedbackType = nextFeedbackType,
            lastMoveEvent = state.lastMoveEvent
        )
    }

    private fun hasLastChanceTile(board: List<List<Tile>>): Boolean =
        board.any { col -> col.any { it.isRotten && it.isLastChance } }

    override fun onCleared() {
        super.onCleared()
        soundPlayer.release()
    }

    private inline fun playSoundIfEnabled(action: GameSoundPlayer.() -> Unit) {
        if (_uiState.value.isSoundEnabled) {
            soundPlayer.action()
        }
    }

    private fun playSelectionChangeSound(
        oldPath: List<BoardPosition>,
        newPath: List<BoardPosition>
    ) {
        when {
            newPath.size > oldPath.size ->
                playSoundIfEnabled { playTileSelect(chainLength = newPath.size) }
            newPath.size == 1 && oldPath.size == 1 && newPath.first() != oldPath.first() ->
                playSoundIfEnabled { playTileSelect(chainLength = 1) }
            newPath.size < oldPath.size ->
                playSoundIfEnabled { playTileDeselect() }
        }
    }

    private fun scheduleLevelUpSound() {
        levelUpSoundJob?.cancel()
        levelUpSoundJob = viewModelScope.launch {
            if (levelUpSoundDelayMs > 0L) {
                delay(levelUpSoundDelayMs)
            }
            playSoundIfEnabled { playLevelUp() }
        }
    }

    class Factory(
        private val dictionaryRepository: DictionaryRepository,
        private val persistenceRepository: GamePersistenceRepository,
        private val soundPlayer: GameSoundPlayer = NoOpGameSoundPlayer,
        private val gameEngine: GameEngine = GameEngine()
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(GameViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return GameViewModel(
                dictionaryRepository = dictionaryRepository,
                persistenceRepository = persistenceRepository,
                gameEngine = gameEngine,
                soundPlayer = soundPlayer
            ) as T
        }
    }

    companion object {
        const val DEFAULT_TRANSIENT_MOOD_DURATION_MS: Long = 1_400L
        const val DEFAULT_GAME_OVER_WAVE_DURATION_MS: Long = 1_800L
        const val DEFAULT_GAME_OVER_POST_WAVE_PAUSE_MS: Long = 350L
        const val DEFAULT_LEVEL_UP_SOUND_DELAY_MS: Long = 200L
    }
}
