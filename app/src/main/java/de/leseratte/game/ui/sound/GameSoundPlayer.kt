package de.leseratte.game.ui.sound

/**
 * Hardware-independent sound playback contract for Leseratte.
 * Allows unit tests to verify every sound trigger without Android audio hardware.
 */
interface GameSoundPlayer {
    fun playTileSelect(chainLength: Int)
    fun playTileDeselect()
    fun playWordValid()
    fun playWordBonus()
    fun playWordInvalid()
    fun playLevelUp()
    fun playBoardRefresh()
    fun playGameOver()
    fun release()
}

/**
 * Silent fallback implementation used in previews and tests that don't assert audio.
 */
object NoOpGameSoundPlayer : GameSoundPlayer {
    override fun playTileSelect(chainLength: Int) = Unit
    override fun playTileDeselect() = Unit
    override fun playWordValid() = Unit
    override fun playWordBonus() = Unit
    override fun playWordInvalid() = Unit
    override fun playLevelUp() = Unit
    override fun playBoardRefresh() = Unit
    override fun playGameOver() = Unit
    override fun release() = Unit
}
