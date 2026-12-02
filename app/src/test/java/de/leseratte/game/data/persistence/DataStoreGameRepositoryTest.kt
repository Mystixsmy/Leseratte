package de.leseratte.game.data.persistence

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GameStats
import de.leseratte.game.domain.model.GameStatus
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.domain.model.TileType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreGameRepositoryTest {

    @TempDir
    lateinit var tempDir: File

    private fun createRepo(scope: TestScope, fileName: String = "test_prefs.preferences_pb"): DataStoreGameRepository {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope.backgroundScope,
            produceFile = { File(tempDir, fileName) }
        )
        return DataStoreGameRepository(dataStore)
    }

    @Test
    fun `saves and restores full GameState including bonus tiles, isLastChance, stats, and highScore`() =
        runTest(UnconfinedTestDispatcher()) {
            val repo = createRepo(this, "roundtrip.preferences_pb")
            val engine = GameEngine(Random(42))
            val base = engine.newGame()

            val boardWithSpecials = base.board.mapIndexed { c, col ->
                col.mapIndexed { r, tile ->
                    when (BoardPosition(c, r)) {
                        BoardPosition(0, 5) -> tile.copy(tileType = TileType.BONUS_CHEESE)
                        BoardPosition(1, 6) -> tile.copy(tileType = TileType.BONUS_BERRY)
                        BoardPosition(2, 4) -> tile.copy(tileType = TileType.BONUS_CRYSTAL)
                        BoardPosition(3, 0) -> tile.copy(tileType = TileType.ROTTEN, isLastChance = true)
                        BoardPosition(4, 3) -> tile.copy(tileType = TileType.ROTTEN, isLastChance = false)
                        else -> tile
                    }
                }
            }

            val savedState = base.copy(
                board = boardWithSpecials,
                score = 1280,
                highScore = 1500,
                level = 2,
                status = GameStatus.PLAYING,
                ratMood = RatMood.PANIC,
                stats = GameStats(
                    wordsPlayed = 14,
                    longestWord = "BIBLIOTHEK",
                    bestWord = "KRISTALL",
                    bestWordScore = 240,
                    rottenTilesCleared = 3,
                    bonusTilesUsed = 2,
                    refreshCount = 1
                ),
                nextTileId = 199L
            )

            repo.saveGameState(savedState)
            val restored = repo.loadGameState()

            assertNotNull(restored)
            assertEquals(savedState.board, restored!!.board)
            assertEquals(TileType.BONUS_CHEESE, restored.tileAt(0, 5)!!.tileType)
            assertEquals(TileType.BONUS_BERRY, restored.tileAt(1, 6)!!.tileType)
            assertEquals(TileType.BONUS_CRYSTAL, restored.tileAt(2, 4)!!.tileType)
            assertTrue(restored.tileAt(3, 0)!!.isRotten)
            assertTrue(restored.tileAt(3, 0)!!.isLastChance)
            assertTrue(restored.tileAt(4, 3)!!.isRotten)
            assertFalse(restored.tileAt(4, 3)!!.isLastChance)

            assertEquals(1280, restored.score)
            assertEquals(1500, restored.highScore)
            assertEquals(2, restored.level)
            assertEquals(GameStatus.PLAYING, restored.status)
            assertEquals(RatMood.PANIC, restored.ratMood)
            assertEquals(savedState.stats, restored.stats)
            assertEquals(199L, restored.nextTileId)
            assertTrue(restored.selectedPath.isEmpty())
        }

    @Test
    fun `highScore is monotonic and survives clearSavedGame`() =
        runTest(UnconfinedTestDispatcher()) {
            val repo = createRepo(this, "highscore.preferences_pb")
            assertEquals(0, repo.loadHighScore())

            repo.saveHighScore(900)
            assertEquals(900, repo.loadHighScore())

            // Lower score never overwrites existing high score
            repo.saveHighScore(450)
            assertEquals(900, repo.loadHighScore())

            val state = GameEngine(Random(9)).newGame().copy(score = 1200, highScore = 1200)
            repo.saveGameState(state)
            assertEquals(1200, repo.loadHighScore())

            repo.clearSavedGame()
            assertNull(repo.loadGameState())
            assertEquals(1200, repo.loadHighScore())
        }

    @Test
    fun `sound preference defaults to true and persists changes`() =
        runTest(UnconfinedTestDispatcher()) {
            val repo = createRepo(this, "sound.preferences_pb")
            assertTrue(repo.loadSoundEnabled())

            repo.saveSoundEnabled(false)
            assertFalse(repo.loadSoundEnabled())

            repo.saveSoundEnabled(true)
            assertTrue(repo.loadSoundEnabled())
        }

    @Test
    fun `corrupted JSON in DataStore safely returns null instead of crashing`() =
        runTest(UnconfinedTestDispatcher()) {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { File(tempDir, "corrupted.preferences_pb") }
            )
            dataStore.edit { prefs ->
                prefs[stringPreferencesKey("saved_game_state_v1")] = "{not valid json"
            }
            val repo = DataStoreGameRepository(dataStore)
            assertNull(repo.loadGameState())
        }
}
