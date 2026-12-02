package de.leseratte.game.domain.model

/**
 * Visual and gameplay category of a board tile.
 */
enum class TileType(val bonusMultiplier: Double) {
    NORMAL(1.0),
    ROTTEN(1.0),
    BONUS_CHEESE(1.5),   // Earned by 5-letter words
    BONUS_BERRY(2.0),    // Earned by 6-letter words
    BONUS_CRYSTAL(3.0);  // Earned by 7+ letter words

    val isBonus: Boolean
        get() = this == BONUS_CHEESE || this == BONUS_BERRY || this == BONUS_CRYSTAL
}

/**
 * A single letter tile on the Leseratte board.
 */
data class Tile(
    val id: Long,
    val letter: String,
    val points: Int,
    val tileType: TileType = TileType.NORMAL,
    val col: Int,
    val row: Int,
    val isLastChance: Boolean = false
) {
    val position: BoardPosition
        get() = BoardPosition(col = col, row = row)

    val isRotten: Boolean
        get() = tileType == TileType.ROTTEN

    val isBonus: Boolean
        get() = tileType.isBonus
}
