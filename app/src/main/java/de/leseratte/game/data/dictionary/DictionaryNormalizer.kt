package de.leseratte.game.data.dictionary

import java.util.Locale

/**
 * Normalizes German text and tile sequences for DAWG dictionary lookups.
 *
 * Rules:
 * - Uppercase using [Locale.GERMAN]
 * - Umlauts (Ä, Ö, Ü) are preserved as distinct letters
 * - Eszett (ß / ẞ) is normalized to "SS"
 * - Multi-character tile "Qu" becomes "QU" (2 letters in word validation)
 * - Minimum valid word length is 3 characters
 */
object DictionaryNormalizer {
    const val MIN_WORD_LENGTH: Int = 3
    const val MAX_WORD_LENGTH: Int = 16
    const val ALPHABET: String = "ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÜ"
    const val ALPHABET_SIZE: Int = 29

    fun normalize(raw: String): String {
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

    fun normalizeTileLetters(tileLetters: List<String>): String {
        if (tileLetters.isEmpty()) return ""
        val joined = buildString(tileLetters.size + 2) {
            for (letter in tileLetters) {
                append(letter)
            }
        }
        return normalize(joined)
    }

    fun charToIndex(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch - 'A'
        'Ä' -> 26
        'Ö' -> 27
        'Ü' -> 28
        else -> -1
    }

    fun indexToChar(index: Int): Char = ALPHABET[index]

    fun isValidWordCandidate(normalized: String): Boolean {
        if (normalized.length < MIN_WORD_LENGTH) return false
        for (ch in normalized) {
            if (charToIndex(ch) < 0) return false
        }
        return true
    }

    fun isValidPrefixCandidate(normalized: String): Boolean {
        if (normalized.isEmpty()) return false
        for (ch in normalized) {
            if (charToIndex(ch) < 0) return false
        }
        return true
    }

    /**
     * Quality filter for fair Level-Up mission target words (lengths 3..5):
     * - Rejects ultra-rare letters `X` and `Y`
     * - Rejects `Q` for 3- and 4-letter words; for 5-letter words allows `Q` only as `QU`
     * - Requires at least one German vowel and one consonant (excludes abbreviations like BZW/LKW)
     */
    fun isFairMissionWord(normalized: String): Boolean {
        val len = normalized.length
        if (len !in 3..5) return false
        var hasVowel = false
        var hasConsonant = false
        var i = 0
        while (i < len) {
            val ch = normalized[i]
            if (charToIndex(ch) < 0) return false
            if (ch == 'X' || ch == 'Y') return false
            if (ch == 'Q') {
                if (len < 5 || i + 1 >= len || normalized[i + 1] != 'U') return false
            }
            if (ch in MISSION_VOWELS) {
                hasVowel = true
            } else {
                hasConsonant = true
            }
            i++
        }
        return hasVowel && hasConsonant
    }

    private const val MISSION_VOWELS: String = "AEIOUÄÖÜ"
}
