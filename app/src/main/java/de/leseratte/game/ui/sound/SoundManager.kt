package de.leseratte.game.ui.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import de.leseratte.game.R
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Android [SoundPool]-backed implementation of [GameSoundPlayer] loading the warm wooden
 * and cozy library WAV assets from `res/raw/`.
 *
 * Volume and pitch-progression parameters are collected centrally in [Volumes] and
 * [computeTileSelectRate] for effortless tuning.
 */
class SoundManager(
    context: Context
) : GameSoundPlayer {

    object Volumes {
        const val MASTER: Float = 0.85f
        const val TILE_SELECT: Float = 0.72f
        const val TILE_DESELECT: Float = 0.65f
        const val WORD_VALID: Float = 0.85f
        const val WORD_BONUS: Float = 0.92f
        const val WORD_INVALID: Float = 0.70f
        const val LEVEL_UP: Float = 0.95f
        const val BOARD_REFRESH: Float = 0.78f
        const val GAME_OVER: Float = 0.88f
    }

    private val loadedIds: MutableSet<Int> = Collections.newSetFromMap(ConcurrentHashMap())

    @Volatile
    private var released: Boolean = false

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
        .apply {
            setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    loadedIds.add(sampleId)
                }
            }
        }

    private val appContext = context.applicationContext
    private val tileSelectId: Int = soundPool.load(appContext, R.raw.sfx_tile_select, 1)
    private val tileDeselectId: Int = soundPool.load(appContext, R.raw.sfx_tile_deselect, 1)
    private val wordValidId: Int = soundPool.load(appContext, R.raw.sfx_word_valid, 1)
    private val wordBonusId: Int = soundPool.load(appContext, R.raw.sfx_word_bonus, 1)
    private val wordInvalidId: Int = soundPool.load(appContext, R.raw.sfx_word_invalid, 1)
    private val levelUpId: Int = soundPool.load(appContext, R.raw.sfx_level_up, 1)
    private val boardRefreshId: Int = soundPool.load(appContext, R.raw.sfx_board_refresh, 1)
    private val gameOverId: Int = soundPool.load(appContext, R.raw.sfx_game_over, 1)

    override fun playTileSelect(chainLength: Int) {
        val rate = computeTileSelectRate(chainLength)
        playSample(soundId = tileSelectId, volume = Volumes.TILE_SELECT, rate = rate)
    }

    override fun playTileDeselect() {
        playSample(soundId = tileDeselectId, volume = Volumes.TILE_DESELECT)
    }

    override fun playWordValid() {
        playSample(soundId = wordValidId, volume = Volumes.WORD_VALID)
    }

    override fun playWordBonus() {
        playSample(soundId = wordBonusId, volume = Volumes.WORD_BONUS)
    }

    override fun playWordInvalid() {
        playSample(soundId = wordInvalidId, volume = Volumes.WORD_INVALID)
    }

    override fun playLevelUp() {
        playSample(soundId = levelUpId, volume = Volumes.LEVEL_UP)
    }

    override fun playBoardRefresh() {
        playSample(soundId = boardRefreshId, volume = Volumes.BOARD_REFRESH)
    }

    override fun playGameOver() {
        playSample(soundId = gameOverId, volume = Volumes.GAME_OVER)
    }

    override fun release() {
        if (released) return
        released = true
        loadedIds.clear()
        runCatching { soundPool.release() }
    }

    private fun playSample(soundId: Int, volume: Float, rate: Float = 1.0f) {
        if (released || soundId == 0 || soundId !in loadedIds) return
        val scaledVol = (volume * Volumes.MASTER).coerceIn(0f, 1f)
        runCatching {
            soundPool.play(soundId, scaledVol, scaledVol, 1, 0, rate)
        }
    }

    companion object {
        const val MAX_STREAMS: Int = 6
        const val PITCH_STEP_PER_TILE: Float = 0.05f
        const val MAX_TILE_PITCH_RATE: Float = 1.6f

        /**
         * Computes the musical ascending playback rate for tile selection chains:
         * `chainLength = 1 -> 1.0f`, `+0.05f` per extra tile, capped at `1.6f`.
         */
        fun computeTileSelectRate(chainLength: Int): Float {
            val safeLen = chainLength.coerceAtLeast(1)
            return (1.0f + (safeLen - 1) * PITCH_STEP_PER_TILE).coerceIn(1.0f, MAX_TILE_PITCH_RATE)
        }
    }
}
