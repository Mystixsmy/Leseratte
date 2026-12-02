package de.leseratte.game.domain.model

/**
 * Progressive classic library outfit tiers for the Leseratte avatar, derived from the player's level.
 */
enum class RatAppearanceTier(
    val minLevel: Int,
    val outfitName: String
) {
    /** Level 1–2: Basis-Leseratte mit schlichter kleiner Lesebrille. */
    READER_NOVICE(minLevel = 1, outfitName = "Schlichte Lesebrille"),

    /** Level 3–4: Runde goldene Brille + kleine bordeauxrote Fliege. */
    BOW_TIE_SCHOLAR(minLevel = 3, outfitName = "Goldbrille & Fliege"),

    /** Level 5–6: Gemütliche Schiebermütze (Tweed-Braun/Tannengrün) + klassische Hornbrille. */
    TWEED_CAP_KEEPER(minLevel = 5, outfitName = "Schiebermütze & Hornbrille"),

    /** Level 7–8: Warmes gestreiftes Halstuch/Schal + goldene Halbmond-Lesebrille. */
    SCARF_ARCHIVIST(minLevel = 7, outfitName = "Halstuch & Halbmondbrille"),

    /** Level 9–10: Klassischer Doktorhut mit Quaste + goldenes Monokel mit feiner Kette. */
    DOCTOR_MONOCLE(minLevel = 9, outfitName = "Doktorhut & Monokel"),

    /** Ab Level 11+: Kleine goldene Bibliotheks-Krone + dunkelroter Samtkragen. */
    LIBRARY_MONARCH(minLevel = 11, outfitName = "Bibliotheks-Krone & Samtkragen");

    companion object {
        fun fromLevel(level: Int): RatAppearanceTier = when {
            level <= 2 -> READER_NOVICE
            level <= 4 -> BOW_TIE_SCHOLAR
            level <= 6 -> TWEED_CAP_KEEPER
            level <= 8 -> SCARF_ARCHIVIST
            level <= 10 -> DOCTOR_MONOCLE
            else -> LIBRARY_MONARCH
        }
    }
}
