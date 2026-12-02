package de.leseratte.game.domain

import de.leseratte.game.domain.model.RatAppearanceTier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RatAppearanceTierTest {

    @Test
    fun `maps every level across all 6 classic library outfit tiers and transitions accurately`() {
        // Level 1–2: Basis-Leseratte mit schlichter kleiner Lesebrille
        assertEquals(RatAppearanceTier.READER_NOVICE, RatAppearanceTier.fromLevel(1))
        assertEquals(RatAppearanceTier.READER_NOVICE, RatAppearanceTier.fromLevel(2))

        // Transition 2 -> 3: Level 3–4: Runde goldene Brille + kleine bordeauxrote Fliege
        assertEquals(RatAppearanceTier.BOW_TIE_SCHOLAR, RatAppearanceTier.fromLevel(3))
        assertEquals(RatAppearanceTier.BOW_TIE_SCHOLAR, RatAppearanceTier.fromLevel(4))

        // Transition 4 -> 5: Level 5–6: Schiebermütze + klassische Hornbrille
        assertEquals(RatAppearanceTier.TWEED_CAP_KEEPER, RatAppearanceTier.fromLevel(5))
        assertEquals(RatAppearanceTier.TWEED_CAP_KEEPER, RatAppearanceTier.fromLevel(6))

        // Transition 6 -> 7: Level 7–8: Gestreiftes Halstuch + goldene Halbmond-Lesebrille
        assertEquals(RatAppearanceTier.SCARF_ARCHIVIST, RatAppearanceTier.fromLevel(7))
        assertEquals(RatAppearanceTier.SCARF_ARCHIVIST, RatAppearanceTier.fromLevel(8))

        // Transition 8 -> 9: Level 9–10: Doktorhut mit Quaste + goldenes Monokel mit Kette
        assertEquals(RatAppearanceTier.DOCTOR_MONOCLE, RatAppearanceTier.fromLevel(9))
        assertEquals(RatAppearanceTier.DOCTOR_MONOCLE, RatAppearanceTier.fromLevel(10))

        // Transition 10 -> 11+: Kleine goldene Bibliotheks-Krone + dunkelroter Samtkragen
        assertEquals(RatAppearanceTier.LIBRARY_MONARCH, RatAppearanceTier.fromLevel(11))
        assertEquals(RatAppearanceTier.LIBRARY_MONARCH, RatAppearanceTier.fromLevel(12))
    }

    @Test
    fun `handles boundary, non-positive, and very high levels monotonically`() {
        assertEquals(RatAppearanceTier.READER_NOVICE, RatAppearanceTier.fromLevel(0))
        assertEquals(RatAppearanceTier.READER_NOVICE, RatAppearanceTier.fromLevel(-3))

        assertEquals(RatAppearanceTier.LIBRARY_MONARCH, RatAppearanceTier.fromLevel(15))
        assertEquals(RatAppearanceTier.LIBRARY_MONARCH, RatAppearanceTier.fromLevel(50))
        assertEquals(RatAppearanceTier.LIBRARY_MONARCH, RatAppearanceTier.fromLevel(100))
        assertEquals(RatAppearanceTier.LIBRARY_MONARCH, RatAppearanceTier.fromLevel(Int.MAX_VALUE))

        for (level in 1..25) {
            val current = RatAppearanceTier.fromLevel(level)
            val next = RatAppearanceTier.fromLevel(level + 1)
            assertTrue(
                next.ordinal >= current.ordinal,
                "Expected monotonic outfit progression from level $level ($current) to ${level + 1} ($next)"
            )
        }
    }
}
