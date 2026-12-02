package de.leseratte.game.data.persistence

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.leseratte.game.domain.engine.BoardGeometry
import de.leseratte.game.domain.model.GameBalancing
import de.leseratte.game.domain.model.GamePhase
import de.leseratte.game.domain.model.GameState
import de.leseratte.game.domain.model.GameStats
import de.leseratte.game.domain.model.GameStatus
import de.leseratte.game.domain.model.MissionComplexity
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.domain.model.WordMission
import de.leseratte.game.domain.repository.GamePersistenceRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.leseratteDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "leseratte_game_prefs"
)

/**
 * Jetpack DataStore + Kotlinx Serialization implementation of [GamePersistenceRepository].
 *
 * Persists the full board (including bonus tile types and `isLastChance` flags), score, level,
 * statistics, local high score, and sound preference across app restarts.
 */
class DataStoreGameRepository(
    private val dataStore: DataStore<Preferences>,
    private val json: Json = defaultJson
) : GamePersistenceRepository {

    override suspend fun saveGameState(state: GameState) {
        val dto = state.toDto()
        val encoded = json.encodeToString(dto)
        val bestHighScore = maxOf(state.highScore, state.score)
        dataStore.edit { prefs ->
            prefs[KEY_SAVED_GAME_JSON] = encoded
            val existingHigh = prefs[KEY_HIGH_SCORE] ?: 0
            prefs[KEY_HIGH_SCORE] = maxOf(existingHigh, bestHighScore)
        }
    }

    override suspend fun loadGameState(): GameState? {
        val prefs = dataStore.data.first()
        val encoded = prefs[KEY_SAVED_GAME_JSON] ?: return null
        val storedHighScore = prefs[KEY_HIGH_SCORE] ?: 0
        return runCatching {
            val dto = json.decodeFromString<SavedGameStateDto>(encoded)
            dto.toDomainOrNull(storedHighScore)
        }.getOrNull()
    }

    override suspend fun saveHighScore(highScore: Int) {
        dataStore.edit { prefs ->
            val existing = prefs[KEY_HIGH_SCORE] ?: 0
            prefs[KEY_HIGH_SCORE] = maxOf(existing, highScore)
        }
    }

    override suspend fun loadHighScore(): Int {
        val prefs = dataStore.data.first()
        return prefs[KEY_HIGH_SCORE] ?: 0
    }

    override suspend fun saveSoundEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SOUND_ENABLED] = enabled
        }
    }

    override suspend fun loadSoundEnabled(): Boolean {
        val prefs = dataStore.data.first()
        return prefs[KEY_SOUND_ENABLED] ?: true
    }

    override suspend fun clearSavedGame() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SAVED_GAME_JSON)
        }
    }

    companion object {
        private val KEY_SAVED_GAME_JSON = stringPreferencesKey("saved_game_state_v1")
        private val KEY_HIGH_SCORE = intPreferencesKey("high_score")
        private val KEY_SOUND_ENABLED = booleanPreferencesKey("sound_enabled")

        val defaultJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun create(context: Context): DataStoreGameRepository =
            DataStoreGameRepository(context.applicationContext.leseratteDataStore)
    }
}

@Serializable
internal data class SavedTileDto(
    val id: Long,
    val letter: String,
    val points: Int,
    val tileType: String,
    val col: Int,
    val row: Int,
    val isLastChance: Boolean = false
)

@Serializable
internal data class SavedGameStatsDto(
    val wordsPlayed: Int = 0,
    val longestWord: String = "",
    val bestWord: String = "",
    val bestWordScore: Int = 0,
    val rottenTilesCleared: Int = 0,
    val bonusTilesUsed: Int = 0,
    val refreshCount: Int = 0
)

@Serializable
internal data class SavedWordMissionDto(
    val targetWord: String,
    val complexity: String,
    val bonusPoints: Int,
    val isCompleted: Boolean = false
)

@Serializable
internal data class SavedGameStateDto(
    val schemaVersion: Int = 1,
    val columns: List<List<SavedTileDto>>,
    val score: Int,
    val highScore: Int,
    val level: Int,
    val status: String,
    val ratMood: String,
    val stats: SavedGameStatsDto,
    val nextTileId: Long,
    val activeMission: SavedWordMissionDto? = null,
    val lastMissionWord: String? = null,
    val hintsRemaining: Int = GameBalancing.INITIAL_HINTS
)

private fun GameState.toDto(): SavedGameStateDto = SavedGameStateDto(
    schemaVersion = 1,
    columns = board.map { col ->
        col.map { tile ->
            SavedTileDto(
                id = tile.id,
                letter = tile.letter,
                points = tile.points,
                tileType = tile.tileType.name,
                col = tile.col,
                row = tile.row,
                isLastChance = tile.isLastChance
            )
        }
    },
    score = score,
    highScore = maxOf(highScore, score),
    level = level,
    status = status.name,
    ratMood = ratMood.name,
    stats = SavedGameStatsDto(
        wordsPlayed = stats.wordsPlayed,
        longestWord = stats.longestWord,
        bestWord = stats.bestWord,
        bestWordScore = stats.bestWordScore,
        rottenTilesCleared = stats.rottenTilesCleared,
        bonusTilesUsed = stats.bonusTilesUsed,
        refreshCount = stats.refreshCount
    ),
    nextTileId = nextTileId,
    activeMission = activeMission?.let { m ->
        SavedWordMissionDto(
            targetWord = m.targetWord,
            complexity = m.complexity.name,
            bonusPoints = m.bonusPoints,
            isCompleted = m.isCompleted
        )
    },
    lastMissionWord = lastMissionWord,
    hintsRemaining = hintsRemaining.coerceIn(0, GameBalancing.MAX_HINTS)
)

private fun SavedGameStateDto.toDomainOrNull(storedHighScore: Int): GameState? {
    if (columns.size != BoardGeometry.COLUMN_COUNT) return null
    val board = ArrayList<List<Tile>>(BoardGeometry.COLUMN_COUNT)
    for (colIdx in 0 until BoardGeometry.COLUMN_COUNT) {
        val savedCol = columns[colIdx]
        if (savedCol.size != BoardGeometry.columnHeight(colIdx)) return null
        val tiles = savedCol.mapIndexed { rowIdx, dto ->
            val type = runCatching { TileType.valueOf(dto.tileType) }.getOrNull() ?: return null
            Tile(
                id = dto.id,
                letter = dto.letter,
                points = dto.points,
                tileType = type,
                col = colIdx,
                row = rowIdx,
                isLastChance = type == TileType.ROTTEN && rowIdx == 0 && dto.isLastChance
            )
        }
        board.add(tiles)
    }

    val parsedStatus = runCatching { GameStatus.valueOf(status) }.getOrNull() ?: return null
    val parsedMood = runCatching { RatMood.valueOf(ratMood) }.getOrDefault(RatMood.CALM)
    val effectiveHighScore = maxOf(storedHighScore, highScore, score)

    val parsedMission = activeMission?.let { dto ->
        val parsedComplexity = runCatching { MissionComplexity.valueOf(dto.complexity) }.getOrNull()
        if (parsedComplexity != null && dto.targetWord.isNotBlank()) {
            WordMission(
                targetWord = dto.targetWord,
                complexity = parsedComplexity,
                bonusPoints = dto.bonusPoints.coerceAtLeast(0),
                isCompleted = dto.isCompleted
            )
        } else {
            null
        }
    }

    return GameState(
        board = board,
        selectedPath = emptyList(),
        score = score.coerceAtLeast(0),
        highScore = effectiveHighScore,
        level = level.coerceAtLeast(1),
        status = parsedStatus,
        phase = if (parsedStatus == GameStatus.GAME_OVER) GamePhase.GAME_OVER else GamePhase.PLAYING,
        gameOverOrigin = null,
        activeMission = parsedMission,
        lastMissionWord = lastMissionWord,
        hintsRemaining = hintsRemaining.coerceIn(0, GameBalancing.MAX_HINTS),
        ratMood = parsedMood,
        stats = GameStats(
            wordsPlayed = stats.wordsPlayed,
            longestWord = stats.longestWord,
            bestWord = stats.bestWord,
            bestWordScore = stats.bestWordScore,
            rottenTilesCleared = stats.rottenTilesCleared,
            bonusTilesUsed = stats.bonusTilesUsed,
            refreshCount = stats.refreshCount
        ),
        nextTileId = nextTileId.coerceAtLeast(1L),
        lastMoveEvent = null
    )
}
