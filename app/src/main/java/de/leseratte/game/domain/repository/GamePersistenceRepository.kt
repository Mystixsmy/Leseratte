package de.leseratte.game.domain.repository

import de.leseratte.game.domain.model.GameState

/**
 * Pure Kotlin contract for saving and restoring the active game state, high score, and settings.
 */
interface GamePersistenceRepository {
    suspend fun saveGameState(state: GameState)
    suspend fun loadGameState(): GameState?
    suspend fun saveHighScore(highScore: Int)
    suspend fun loadHighScore(): Int
    suspend fun saveSoundEnabled(enabled: Boolean)
    suspend fun loadSoundEnabled(): Boolean
    suspend fun clearSavedGame()
}
