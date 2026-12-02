package de.leseratte.game.domain

import de.leseratte.game.data.dictionary.CompactDawg
import de.leseratte.game.data.dictionary.DawgDictionaryRepository
import de.leseratte.game.data.dictionary.DictionaryNormalizer
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.TileType
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random

class DictionaryNormalizerAndLookupTest {

    @Test
    fun `normalizer handles case, umlauts, Eszett to SS, and Qu combo tile`() {
        assertEquals("STRASSE", DictionaryNormalizer.normalize("Straße"))
        assertEquals("STRASSE", DictionaryNormalizer.normalize("straße"))
        assertEquals("STRASSE", DictionaryNormalizer.normalize("STRAẞE"))
        assertEquals("KÄSE", DictionaryNormalizer.normalize("käse"))
        assertEquals("ÖDE", DictionaryNormalizer.normalize("öde"))
        assertEquals("ÜBUNG", DictionaryNormalizer.normalize("übung"))
        assertEquals("QUAL", DictionaryNormalizer.normalizeTileLetters(listOf("Qu", "A", "L")))
        assertEquals("QUALM", DictionaryNormalizer.normalizeTileLetters(listOf("Qu", "a", "l", "m")))
        assertEquals("BEQUEMER", DictionaryNormalizer.normalizeTileLetters(listOf("B", "E", "Qu", "E", "M", "E", "R")))
        assertEquals("STRASSE", DictionaryNormalizer.normalizeTileLetters(listOf("S", "t", "r", "a", "ß", "e")))
    }

    @Test
    fun `words shorter than 3 characters are rejected`() {
        val dawg = CompactDawg.fromWords(listOf("A", "AB", "AM", "ZU", "ALT", "ALTE", "KÄSE", "Straße", "Qual"))
        assertEquals(5, dawg.wordCount)

        assertFalse(dawg.isValidWord(""))
        assertFalse(dawg.isValidWord("A"))
        assertFalse(dawg.isValidWord("AB"))
        assertFalse(dawg.isValidWord("AM"))
        assertFalse(dawg.isValidWord("ZU"))

        assertTrue(dawg.isValidWord("alt"))
        assertTrue(dawg.isValidWord("ALTE"))
        assertTrue(dawg.isValidWord("Käse"))
        assertTrue(dawg.isValidWord("STRASSE"))
        assertTrue(dawg.isValidWord("Straße"))
        assertTrue(dawg.isValidWord(DictionaryNormalizer.normalizeTileLetters(listOf("Qu", "A", "L"))))
    }

    @Test
    fun `CompactDawg binary serialization round-trip preserves words and prefixes`() {
        val sourceWords = listOf(
            "Leseratte", "Käse", "Käsestein", "Straße", "Fuß", "Qual", "Qualm",
            "Öfen", "Übung", "Bücher", "Alt", "Alte", "Kalt", "Kalte"
        )
        val built = CompactDawg.fromWords(sourceWords)
        val bytes = built.toByteArray()
        val reloaded = CompactDawg.readFrom(bytes.inputStream())

        assertEquals(built.wordCount, reloaded.wordCount)
        assertEquals(built.edgeCount, reloaded.edgeCount)

        for (word in sourceWords) {
            assertTrue(reloaded.isValidWord(word), "Expected word '$word' in reloaded DAWG")
            val norm = DictionaryNormalizer.normalize(word)
            assertTrue(reloaded.hasPrefix(norm.substring(0, 2)), "Expected prefix for '$word'")
        }
        assertFalse(reloaded.isValidWord("AL"))
        assertTrue(reloaded.hasPrefix("AL"))
        assertFalse(reloaded.isValidWord("KÄSEST"))
        assertTrue(reloaded.hasPrefix("KÄSEST"))
        assertFalse(reloaded.hasPrefix("XYZ"))
    }

    @Test
    fun `compiled assets dictionary_de_bin validates expanded German plurals, conjugations, comparatives, umlauts, SS, and Qu`() =
        runTest {
            val assetFile = resolveAssetFile("dictionary_de.bin")
            assertTrue(assetFile.exists(), "Expected compiled dictionary asset at ${assetFile.absolutePath}")

            val repo = DawgDictionaryRepository(
                streamProvider = { assetFile.inputStream() }
            )
            assertFalse(repo.isLoaded)
            repo.ensureLoaded()
            assertTrue(repo.isLoaded)
            assertTrue(
                repo.wordCount > 500_000,
                "Expected full expanded German dictionary (>500k words), got ${repo.wordCount}"
            )

            // Standard & theme words
            for (w in listOf("HAUS", "BUCH", "LESERATTE", "BIBLIOTHEK")) {
                assertTrue(repo.isValidWord(w), "Expected standard word '$w'")
            }

            // Plurals (gebeugte Substantive)
            for (w in listOf("HÄUSER", "HÄUSERN", "BÜCHER", "BÜCHERN", "BÄUME", "RATTEN", "MÄUSE", "TÜRME", "BLUMEN")) {
                assertTrue(repo.isValidWord(w), "Expected plural form '$w'")
            }

            // Verb conjugations (Präsens, Präteritum, Partizipien)
            for (w in listOf("LAUFE", "LÄUFST", "LÄUFT", "LIEFEN", "LESE", "LIEST", "LASEN", "SPIELTE", "SPIELTEN", "VERKAUFTE")) {
                assertTrue(repo.isValidWord(w), "Expected verb conjugation '$w'")
            }

            // Adjective comparatives, superlatives & declensions (Steigerungen)
            for (w in listOf("SCHNELL", "SCHNELLER", "SCHNELLSTE", "SCHNELLSTEN", "GRÖSSER", "GRÖSSTEN", "BESSERE", "ÄLTER", "ÄLTESTE", "UNMÖGLICHER")) {
                assertTrue(repo.isValidWord(w), "Expected comparative/inflected adjective '$w'")
            }

            // Umlauts
            for (w in listOf("KÄSE", "käse", "ÖFEN", "ÜBUNGEN", "MÄUSEN", "RÖTER")) {
                assertTrue(repo.isValidWord(w), "Expected umlaut word '$w'")
            }

            // Eszett -> SS normalization (both ß and SS inputs match)
            for (w in listOf("Straße", "STRASSE", "Straßen", "STRASSEN", "Fuß", "FUSS", "Füße", "FÜSSE", "Größe", "GRÖSSE", "große", "GROSSE", "heiße", "HEISSE")) {
                assertTrue(repo.isValidWord(w), "Expected Eszett/SS form '$w'")
            }

            // Qu combo tile words including inflected forms
            val quTileWords = listOf(
                listOf("Qu", "A", "L"),                     // QUAL
                listOf("Qu", "A", "L", "E", "N"),           // QUALEN
                listOf("Qu", "A", "L", "M"),                // QUALM
                listOf("Qu", "E", "L", "L", "E"),           // QUELLE
                listOf("Qu", "E", "L", "L", "E", "N"),      // QUELLEN
                listOf("B", "E", "Qu", "E", "M", "E", "R")  // BEQUEMER
            )
            for (tiles in quTileWords) {
                val formed = DictionaryNormalizer.normalizeTileLetters(tiles)
                assertTrue(repo.isValidWord(formed), "Expected Qu combo word '$formed'")
            }

            // Short, invalid, and hyphenated/non-German strings rejected
            for (bad in listOf("A", "ZU", "XYZQ", "ÄÄÄÖÖ", "HAUS-TÜR", "1234", "AB")) {
                assertFalse(repo.isValidWord(bad), "Expected invalid word '$bad' to be rejected")
            }

            // Prefix lookup for board deadlock/hint search
            assertTrue(repo.hasPrefix("LESER"))
            assertTrue(repo.hasPrefix("BIBLI"))
            assertTrue(repo.hasPrefix("QU"))
            assertTrue(repo.hasPrefix("BEQU"))
            assertFalse(repo.hasPrefix("QQQ"))
        }

    @Test
    fun `GameEngine evaluates Qu combo tile as 2 characters against compiled dictionary`() = runTest {
        val assetFile = resolveAssetFile("dictionary_de.bin")
        val repo = DawgDictionaryRepository(streamProvider = { assetFile.inputStream() })
        repo.ensureLoaded()

        val engine = GameEngine(Random(123))
        val base = engine.newGame()
        // Place "Qu", "E", "L", "L", "E", "N" (6 tiles, 7 letters = "QUELLEN" -> spawns BONUS_CRYSTAL!)
        val letters = listOf("Qu", "E", "L", "L", "E", "N")
        val updatedBoard = base.board.mapIndexed { col, colTiles ->
            if (col != 0) colTiles else colTiles.mapIndexed { row, tile ->
                if (row < letters.size) {
                    val l = letters[row]
                    tile.copy(letter = l, points = LetterConfig.pointsForLetter(l), tileType = TileType.NORMAL)
                } else {
                    tile
                }
            }
        }
        val path = letters.indices.map { BoardPosition(0, it) }
        val eval = engine.evaluateSelection(base.copy(board = updatedBoard, selectedPath = path), repo)

        assertTrue(eval.isValid)
        assertEquals("QUELLEN", eval.word)
        assertEquals(7, eval.word.length)
        assertEquals(TileType.BONUS_CRYSTAL, eval.scoreBreakdown?.spawnedBonusType)
    }

    private fun resolveAssetFile(name: String): File {
        val candidates = listOf(
            File("src/main/assets/$name"),
            File("app/src/main/assets/$name")
        )
        return candidates.firstOrNull { it.exists() } ?: candidates.first()
    }
}
