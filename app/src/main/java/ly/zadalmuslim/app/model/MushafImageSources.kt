package ly.zadalmuslim.app.model

/**
 * Centralized, version-pinned configuration for Mushaf page image sources.
 *
 * Replacing mutable `@main` jsDelivr references with immutable commit hashes
 * guarantees reproducible image URLs and prevents unexpected upstream breakage.
 */
object MushafImageSources {
    const val MADANI_CDN_REPO = "SakinaDevGroup/mushaf-madani-cdn"
    const val MADANI_CDN_COMMIT = "7679356bc96f468c334f5a7d74fd548fc8e22682"

    const val TAJWEED_CDN_REPO = "SakinaDevGroup/mushaf-tajweed-cdn"
    const val TAJWEED_CDN_COMMIT = "3980ea94c03db158c3f18c80ecbc08e64f699abf"

    const val ANDROID_QURAN_BASE_URL = "https://android.quran.com/data/width_1024"
    const val ISLAM_DB_BASE_URL = "https://quran.islam-db.com/data/pages/quranpages_1024/images"

    /** Recommended HTTP timeout and retry bounds for remote Mushaf image loading. */
    const val REQUEST_TIMEOUT_SECONDS = 15L
    const val MAX_RETRY_ATTEMPTS = 2

    fun urlsFor(edition: MushafEdition, page: Int, isDark: Boolean): List<String> {
        val safePage = page.coerceIn(1, 604)
        val p3 = safePage.toString().padStart(3, '0')
        val mode = if (isDark) "dark" else "light"
        val madaniUrl = "https://cdn.jsdelivr.net/gh/$MADANI_CDN_REPO@$MADANI_CDN_COMMIT/$mode/p$safePage.png"
        val tajweedUrl = "https://cdn.jsdelivr.net/gh/$TAJWEED_CDN_REPO@$TAJWEED_CDN_COMMIT/$mode/p$safePage.png"
        val androidQuranUrl = "$ANDROID_QURAN_BASE_URL/page$p3.png"
        val islamDbUrl = "$ISLAM_DB_BASE_URL/page$p3.png"

        return when (edition) {
            MushafEdition.MADANI_ADAPTIVE -> listOf(madaniUrl, androidQuranUrl, islamDbUrl)
            MushafEdition.MADANI_TAJWEED -> listOf(tajweedUrl, androidQuranUrl, islamDbUrl)
            MushafEdition.QURAN_CLASSIC -> listOf(androidQuranUrl, islamDbUrl, madaniUrl)
        }
    }
}
