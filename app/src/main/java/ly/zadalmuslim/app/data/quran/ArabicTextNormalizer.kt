package ly.zadalmuslim.app.data.quran

/**
 * Normalizes Arabic Quranic and search text by stripping diacritics/tashkeel,
 * tatweel, Quranic annotation marks, and unifying common letter variants.
 */
object ArabicTextNormalizer {
    private val diacriticsRegex = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val multiSpaceRegex = Regex("\\s+")

    fun normalize(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(diacriticsRegex, "")
            .replace('ٱ', 'ا')
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .replace('ؤ', 'و')
            .replace('ئ', 'ي')
            .replace(multiSpaceRegex, " ")
            .trim()
            .lowercase()
    }
}
