package de.leseratte.game.domain.repository

import kotlin.random.Random

/**
 * Pure Kotlin contract for validating German words, checking word prefixes,
 * and drawing fair random target words for Level-Up missions.
 */
interface DictionaryRepository {
    val isLoaded: Boolean
    val wordCount: Int

    /**
     * Loads the underlying dictionary data asynchronously if not yet loaded.
     * Safe to call multiple times (idempotent).
     */
    suspend fun ensureLoaded()

    /**
     * Returns true if [word] (after German normalization) is a valid dictionary word
     * with at least 3 characters.
     */
    fun isValidWord(word: String): Boolean

    /**
     * Returns true if any dictionary word starts with [prefix] (after German normalization).
     * Used for board deadlock detection and optional hints.
     */
    fun hasPrefix(prefix: String): Boolean

    /**
     * Returns a random valid, fair mission word of exact [length] (3, 4, or 5 characters),
     * avoiding [excludeWord] when another candidate exists, or null if unavailable.
     */
    fun getRandomMissionWord(
        length: Int,
        excludeWord: String? = null,
        random: Random = Random.Default
    ): String?
}
