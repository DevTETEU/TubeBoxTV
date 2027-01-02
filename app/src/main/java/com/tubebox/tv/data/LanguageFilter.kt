package com.tubebox.tv.data

/**
 * Filters out non-Portuguese / foreign-script results from category feeds so
 * Brazilian Portuguese TV Box users don't get flooded with English, Russian, Arabic, etc.
 */
object LanguageFilter {

    private val PT_ACCENT_REGEX = Regex("[ãõçáéíóúâêôàÃÕÇÁÉÍÓÚÂÊÔÀ]")

    private val PT_MARKERS = listOf(
        " de ", " do ", " da ", " dos ", " das ", " em ", " no ", " na ", " nos ", " nas ",
        " para ", " pra ", " com ", " sem ", " por ", " que ", " não ", " nao ", " mais ",
        " como ", " tudo ", " muito ", " melhor ", " episódio", " episodio", " completo",
        " dublado", " português", " portugues", " ao vivo", " música", " musica", " sertanejo",
        " pagode", " infantil", " desenho", " criança", " crianca", " jornal", " brasil"
    )

    private val FOREIGN_MARKERS = listOf(
        " the ", " and ", " with ", " how to ", " what ", " why ", " when ", " this ",
        " that ", " from ", " your ", " you ", " official video", " official audio",
        " full episode", " trailer ", " review ", " reaction ", " unboxing", " highlights",
        " breaking news", " live stream", " how does ", " in the ", " of the ", " to the ",
        " para niños", " en español", " capitulo ", " capítulo ", " completo en español"
    )

    fun isPortugueseCompatible(title: String, uploader: String = ""): Boolean {
        val text = "$title $uploader"
        if (hasNonLatinScript(text)) return false

        val lower = " ${title.lowercase()} "
        if (PT_ACCENT_REGEX.containsMatchIn(title)) return true
        if (PT_MARKERS.any { lower.contains(it) }) return true

        val foreignHits = FOREIGN_MARKERS.count { lower.contains(it) }
        return foreignHits == 0
    }

    private fun hasNonLatinScript(text: String): Boolean {
        for (ch in text) {
            val block = Character.UnicodeBlock.of(ch) ?: continue
            if (block == Character.UnicodeBlock.CYRILLIC ||
                block == Character.UnicodeBlock.ARABIC ||
                block == Character.UnicodeBlock.HEBREW ||
                block == Character.UnicodeBlock.DEVANAGARI ||
                block == Character.UnicodeBlock.BENGALI ||
                block == Character.UnicodeBlock.THAI ||
                block == Character.UnicodeBlock.HANGUL_JAMO ||
                block == Character.UnicodeBlock.HANGUL_SYLLABLES ||
                block == Character.UnicodeBlock.HIRAGANA ||
                block == Character.UnicodeBlock.KATAKANA ||
                block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
            ) {
                return true
            }
        }
        return false
    }
}
