package de.leseratte.game.domain.model

import java.util.Locale
import kotlin.random.Random

/**
 * German letter distribution, base point values, and vowel/Qu configuration.
 *
 * Point values match the Leseratte specification:
 * - 1 pt:  E, N, S, I, R, T, U, A, D
 * - 2 pt:  H, G, L, O
 * - 3 pt:  M, B, W, Z
 * - 4 pt:  C, F, K, P
 * - 6 pt:  Ä, J, Ü, V
 * - 8 pt:  Ö, X
 * - 10 pt: Qu, Y
 */
data class LetterSpec(
    val symbol: String,
    val points: Int,
    val weight: Int,
    val isVowel: Boolean
)

object LetterConfig {

    val specs: List<LetterSpec> = listOf(
        // 1 point (common German letters)
        LetterSpec("E", points = 1, weight = 160, isVowel = true),
        LetterSpec("N", points = 1, weight = 96, isVowel = false),
        LetterSpec("S", points = 1, weight = 72, isVowel = false),
        LetterSpec("I", points = 1, weight = 78, isVowel = true),
        LetterSpec("R", points = 1, weight = 70, isVowel = false),
        LetterSpec("T", points = 1, weight = 62, isVowel = false),
        LetterSpec("U", points = 1, weight = 48, isVowel = true),
        LetterSpec("A", points = 1, weight = 72, isVowel = true),
        LetterSpec("D", points = 1, weight = 50, isVowel = false),

        // 2 points
        LetterSpec("H", points = 2, weight = 46, isVowel = false),
        LetterSpec("G", points = 2, weight = 32, isVowel = false),
        LetterSpec("L", points = 2, weight = 36, isVowel = false),
        LetterSpec("O", points = 2, weight = 34, isVowel = true),

        // 3 points
        LetterSpec("M", points = 3, weight = 26, isVowel = false),
        LetterSpec("B", points = 3, weight = 20, isVowel = false),
        LetterSpec("W", points = 3, weight = 18, isVowel = false),
        LetterSpec("Z", points = 3, weight = 14, isVowel = false),

        // 4 points
        LetterSpec("C", points = 4, weight = 24, isVowel = false),
        LetterSpec("F", points = 4, weight = 18, isVowel = false),
        LetterSpec("K", points = 4, weight = 16, isVowel = false),
        LetterSpec("P", points = 4, weight = 10, isVowel = false),

        // 6 points
        LetterSpec("Ä", points = 6, weight = 8, isVowel = true),
        LetterSpec("J", points = 6, weight = 4, isVowel = false),
        LetterSpec("Ü", points = 6, weight = 8, isVowel = true),
        LetterSpec("V", points = 6, weight = 8, isVowel = false),

        // 8 points
        LetterSpec("Ö", points = 8, weight = 4, isVowel = true),
        LetterSpec("X", points = 8, weight = 2, isVowel = false),

        // 10 points
        LetterSpec("Qu", points = 10, weight = 3, isVowel = false),
        LetterSpec("Y", points = 10, weight = 2, isVowel = false)
    )

    private val specByNormalizedKey: Map<String, LetterSpec> =
        specs.associateBy { normalizeWord(it.symbol) }

    private val totalWeight: Int = specs.sumOf { it.weight }
    private val vowelSpecs: List<LetterSpec> = specs.filter { it.isVowel }
    private val primaryVowelSpecs: List<LetterSpec> =
        specs.filter { it.symbol in setOf("A", "E", "I", "O", "U") }
    private val primaryVowelTotalWeight: Int = primaryVowelSpecs.sumOf { it.weight }
    private val consonantSpecs: List<LetterSpec> = specs.filter { !it.isVowel }
    private val consonantTotalWeight: Int = consonantSpecs.sumOf { it.weight }

    fun pointsForLetter(letter: String): Int {
        val key = normalizeWord(letter)
        return specByNormalizedKey[key]?.points
            ?: throw IllegalArgumentException("Unsupported letter tile: '$letter'")
    }

    fun isVowel(letter: String): Boolean {
        val key = normalizeWord(letter)
        return specByNormalizedKey[key]?.isVowel ?: false
    }

    fun drawRandomLetter(random: Random): LetterSpec =
        drawWeighted(specs, totalWeight, random)

    fun drawRandomPrimaryVowel(random: Random): LetterSpec =
        drawWeighted(primaryVowelSpecs, primaryVowelTotalWeight, random)

    fun drawRandomConsonant(random: Random): LetterSpec =
        drawWeighted(consonantSpecs, consonantTotalWeight, random)

    fun allVowels(): List<LetterSpec> = vowelSpecs

    /**
     * Pure Kotlin German word normalization: replaces ß/ẞ with SS and uppercases using German locale.
     */
    fun normalizeWord(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val expanded = buildString(trimmed.length + 2) {
            for (ch in trimmed) {
                when (ch) {
                    'ß', 'ẞ' -> append("SS")
                    else -> append(ch)
                }
            }
        }
        return expanded.uppercase(Locale.GERMAN)
    }

    fun wordFromTiles(tiles: List<Tile>): String {
        if (tiles.isEmpty()) return ""
        val raw = buildString(tiles.size + 2) {
            for (tile in tiles) {
                append(tile.letter)
            }
        }
        return normalizeWord(raw)
    }

    private fun drawWeighted(pool: List<LetterSpec>, sumWeight: Int, random: Random): LetterSpec {
        var roll = random.nextInt(sumWeight)
        for (spec in pool) {
            roll -= spec.weight
            if (roll < 0) return spec
        }
        return pool.last()
    }
}
