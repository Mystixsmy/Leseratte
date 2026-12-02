package de.leseratte.game.domain.model

/**
 * Complexity tier of a Level-Up word mission, defined strictly by normalized word length.
 */
enum class MissionComplexity(
    val wordLength: Int,
    val displayLabel: String
) {
    EASY(wordLength = 3, displayLabel = "Einfach"),
    MEDIUM(wordLength = 4, displayLabel = "Mittel"),
    HARD(wordLength = 5, displayLabel = "Komplex");

    companion object {
        fun fromWordLength(length: Int): MissionComplexity = when (length) {
            3 -> EASY
            4 -> MEDIUM
            5 -> HARD
            else -> throw IllegalArgumentException(
                "Unsupported mission word length: $length (expected 3, 4, or 5)"
            )
        }
    }
}

/**
 * A target-word mission awarded upon leveling up.
 * Players work toward spelling [targetWord] across turns to earn [bonusPoints].
 */
data class WordMission(
    val targetWord: String,
    val complexity: MissionComplexity,
    val bonusPoints: Int,
    val isCompleted: Boolean = false
)
