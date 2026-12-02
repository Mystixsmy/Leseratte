package de.leseratte.game.domain.model

/**
 * Coordinates on the staggered 7-column word-puzzle board.
 *
 * - [col]: 0..6 (left to right)
 * - [row]: 0 is the bottom row (closest to the shelf floor / Game Over boundary);
 *          columnHeight(col) - 1 is the top row where new tiles enter.
 */
data class BoardPosition(
    val col: Int,
    val row: Int
)
