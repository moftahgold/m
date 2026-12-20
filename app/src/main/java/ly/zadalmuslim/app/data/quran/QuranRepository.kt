package ly.zadalmuslim.app.data.quran

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ly.zadalmuslim.app.model.NusukCatalog
import org.json.JSONObject

data class QuranTextSourceMeta(
    val isLoaded: Boolean = false,
    val isComplete: Boolean = false,
    val ayahCount: Int = 0,
    val surahCount: Int = 0,
    val sourceName: String = "",
    val license: String = "",
    val licenseUrl: String = "",
    val statusMessageAr: String = ""
)

/**
 * Single offline-first repository for Quran Surah metadata, local Ayah text,
 * search, bookmarks, reading progress, and optional separated translations/tafsir.
 *
 * IMPORTANT: Never fabricates or truncates Quran text. If `assets/quran_text.json`
 * is not present, Surah metadata, search, bookmarks, progress, and storage tools
 * remain fully functional offline while reporting `isLoaded = false` honestly.
 */
class QuranRepository(
    private val context: Context,
    private val db: QuranDatabase = QuranDatabase.getInstance(context)
) {
    private val appContext = context.applicationContext
    private val dao = db.quranDao()
    private val initMutex = Mutex()

    private val _sourceMeta = MutableStateFlow(QuranTextSourceMeta())
    val sourceMeta: StateFlow<QuranTextSourceMeta> = _sourceMeta.asStateFlow()

    val surahsFlow: Flow<List<SurahEntity>> = dao.observeAllSurahs()
    val bookmarksFlow: Flow<List<BookmarkEntity>> = dao.observeAllBookmarks()
    val readingProgressFlow: Flow<ReadingProgressEntity?> = dao.observeReadingProgress()
    val translationSourcesFlow: Flow<List<TranslationSourceEntity>> = dao.observeTranslationSources()
    val tafsirSourcesFlow: Flow<List<TafsirSourceEntity>> = dao.observeTafsirSources()

    suspend fun ensureInitialized(): QuranTextSourceMeta = withContext(Dispatchers.IO) {
        initMutex.withLock {
            // Seed 114 Surah metadata once (never wipes/rebuilds database on launch)
            if (dao.countSurahs() == 0) {
                val surahs = NusukCatalog.defaultSurahList.map { s ->
                    SurahEntity(
                        number = s.number,
                        nameAr = s.nameAr,
                        normalizedName = ArabicTextNormalizer.normalize(s.nameAr),
                        revelationTypeAr = s.revelationTypeAr,
                        ayahsCount = s.ayahsCount,
                        startPage = s.startPage
                    )
                }
                dao.insertSurahs(surahs)
                Log.i(TAG, "QuranRepository: seeded ${surahs.size} Surah metadata rows")
            }

            var ayahCount = dao.countAyahs()
            var distinctSurahs = if (ayahCount > 0) dao.countDistinctAyahSurahs() else 0
            var sourceName = ""
            var license = ""
            var licenseUrl = ""
            var statusMessageAr = ""

            if (ayahCount == 0) {
                val assetJson = runCatching {
                    appContext.assets.open(QURAN_TEXT_ASSET_NAME)
                        .bufferedReader(Charsets.UTF_8)
                        .use { it.readText() }
                }.getOrNull()

                if (!assetJson.isNullOrBlank()) {
                    val imported = importQuranTextJson(assetJson, requireComplete = true)
                    ayahCount = imported.ayahCount
                    distinctSurahs = imported.surahCount
                    sourceName = imported.sourceName
                    license = imported.license
                    licenseUrl = imported.licenseUrl
                    statusMessageAr = imported.statusMessageAr
                    if (imported.isComplete) {
                        Log.i(TAG, "QuranRepository: imported complete Quran ($ayahCount Ayahs / $distinctSurahs Surahs) from assets/$QURAN_TEXT_ASSET_NAME")
                    } else {
                        Log.w(TAG, "QuranRepository: rejected incomplete asset $QURAN_TEXT_ASSET_NAME ($ayahCount/$EXPECTED_FULL_AYAH_COUNT ayahs, $distinctSurahs/$EXPECTED_FULL_SURAH_COUNT surahs)")
                    }
                } else {
                    statusMessageAr = "مصدر نص المصحف غير مثبت بعد (ملف assets/$QURAN_TEXT_ASSET_NAME غير موجود)."
                    Log.i(
                        TAG,
                        "QuranRepository: assets/$QURAN_TEXT_ASSET_NAME not bundled yet — waiting for licensed Quran text file"
                    )
                }
            } else {
                val assetMeta = runCatching {
                    appContext.assets.open(QURAN_TEXT_ASSET_NAME)
                        .bufferedReader(Charsets.UTF_8)
                        .use { reader ->
                            val buf = CharArray(2048)
                            val read = reader.read(buf)
                            if (read > 0) String(buf, 0, read) else ""
                        }
                }.getOrDefault("")
                sourceName = Regex("\"source\"\\s*:\\s*\"([^\"]+)\"").find(assetMeta)?.groupValues?.getOrNull(1)
                    ?: "قاعدة البيانات المحلية ($ayahCount آية)"
                license = Regex("\"license\"\\s*:\\s*\"([^\"]+)\"").find(assetMeta)?.groupValues?.getOrNull(1)
                    ?: "مستورد مسبقًا من مصدر محلي موثّق"
                licenseUrl = Regex("\"licenseUrl\"\\s*:\\s*\"([^\"]+)\"").find(assetMeta)?.groupValues?.getOrNull(1)
                    .orEmpty()
            }

            val isComplete = ayahCount == EXPECTED_FULL_AYAH_COUNT && distinctSurahs == EXPECTED_FULL_SURAH_COUNT
            if (ayahCount > 0 && !isComplete && statusMessageAr.isBlank()) {
                statusMessageAr = "نص المصحف غير مكتمل ($ayahCount من $EXPECTED_FULL_AYAH_COUNT آية • $distinctSurahs من $EXPECTED_FULL_SURAH_COUNT سورة) — لن يُعتمد كمصحف مكتمل."
            }

            val meta = QuranTextSourceMeta(
                isLoaded = isComplete,
                isComplete = isComplete,
                ayahCount = ayahCount,
                surahCount = distinctSurahs,
                sourceName = sourceName,
                license = license,
                licenseUrl = licenseUrl,
                statusMessageAr = statusMessageAr
            )
            _sourceMeta.value = meta
            meta
        }
    }

    /**
     * Imports a licensed Quran text JSON document into Room once without requiring network.
     * Supports either flat `ayahs` array or `surahs` array containing nested `ayahs`.
     * When [requireComplete] is true (bundled asset initialization), refuses to mark the Mushaf
     * as loaded unless all 114 surahs and 6236 ayahs are present.
     */
    suspend fun importQuranTextJson(
        rawJson: String,
        requireComplete: Boolean = false
    ): QuranTextSourceMeta = withContext(Dispatchers.IO) {
        val root = JSONObject(rawJson)
        val sourceName = root.optString("source", "").trim()
        val license = root.optString("license", "").trim()
        val licenseUrl = root.optString("licenseUrl", "").trim()

        val surahsToInsert = mutableListOf<SurahEntity>()
        val ayahsToInsert = mutableListOf<AyahEntity>()
        var runningGlobal = 1

        val flatAyahs = root.optJSONArray("ayahs")
        val nestedSurahs = root.optJSONArray("surahs")

        if (flatAyahs != null && flatAyahs.length() > 0) {
            for (i in 0 until flatAyahs.length()) {
                val obj = flatAyahs.optJSONObject(i) ?: continue
                val text = obj.optString("text", "").trim()
                val surahNumber = obj.optInt("surahNumber", obj.optInt("surah", 0))
                val numberInSurah = obj.optInt("numberInSurah", obj.optInt("ayah", 0))
                if (surahNumber !in 1..114 || numberInSurah <= 0 || text.isEmpty()) continue
                val globalNumber = obj.optInt("globalNumber", runningGlobal).coerceAtLeast(1)
                runningGlobal = globalNumber + 1
                ayahsToInsert.add(
                    AyahEntity(
                        globalNumber = globalNumber,
                        surahNumber = surahNumber,
                        numberInSurah = numberInSurah,
                        text = text,
                        normalizedText = ArabicTextNormalizer.normalize(text),
                        page = obj.optInt("page", 0).coerceAtLeast(0),
                        juz = obj.optInt("juz", 0).coerceAtLeast(0),
                        hizb = obj.optInt("hizb", 0).coerceAtLeast(0)
                    )
                )
            }
        } else if (nestedSurahs != null && nestedSurahs.length() > 0) {
            for (sIdx in 0 until nestedSurahs.length()) {
                val sObj = nestedSurahs.optJSONObject(sIdx) ?: continue
                val surahNumber = sObj.optInt("number", sIdx + 1)
                if (surahNumber !in 1..114) continue
                val nameAr = sObj.optString("nameAr", sObj.optString("name", "")).trim()
                val revType = sObj.optString("revelationTypeAr", sObj.optString("revelationType", "")).trim()
                val startPage = sObj.optInt("startPage", NusukCatalog.surahStartPages.getOrElse(surahNumber - 1) { 1 })
                val sAyahs = sObj.optJSONArray("ayahs")
                if (nameAr.isNotEmpty() && sAyahs != null) {
                    surahsToInsert.add(
                        SurahEntity(
                            number = surahNumber,
                            nameAr = nameAr,
                            normalizedName = ArabicTextNormalizer.normalize(nameAr),
                            revelationTypeAr = when {
                                revType.equals("Meccan", true) -> "مكية"
                                revType.equals("Medinan", true) -> "مدنية"
                                else -> revType
                            },
                            ayahsCount = sObj.optInt("ayahsCount", sAyahs.length()),
                            startPage = startPage
                        )
                    )
                }
                if (sAyahs != null) {
                    for (aIdx in 0 until sAyahs.length()) {
                        val aObj = sAyahs.optJSONObject(aIdx) ?: continue
                        val text = aObj.optString("text", "").trim()
                        val numberInSurah = aObj.optInt("numberInSurah", aObj.optInt("ayah", aIdx + 1))
                        if (numberInSurah <= 0 || text.isEmpty()) continue
                        val globalNumber = aObj.optInt("globalNumber", runningGlobal).coerceAtLeast(1)
                        runningGlobal = globalNumber + 1
                        ayahsToInsert.add(
                            AyahEntity(
                                globalNumber = globalNumber,
                                surahNumber = surahNumber,
                                numberInSurah = numberInSurah,
                                text = text,
                                normalizedText = ArabicTextNormalizer.normalize(text),
                                page = aObj.optInt("page", 0).coerceAtLeast(0),
                                juz = aObj.optInt("juz", 0).coerceAtLeast(0),
                                hizb = aObj.optInt("hizb", 0).coerceAtLeast(0)
                            )
                        )
                    }
                }
            }
        }

        val distinctParsedSurahs = ayahsToInsert.map { it.surahNumber }.toSet().size
        val parsedCount = ayahsToInsert.size
        val parsedComplete = parsedCount == EXPECTED_FULL_AYAH_COUNT && distinctParsedSurahs == EXPECTED_FULL_SURAH_COUNT

        if (requireComplete && !parsedComplete) {
            val msg = "ملف نص المصحف غير مكتمل ($parsedCount من $EXPECTED_FULL_AYAH_COUNT آية • $distinctParsedSurahs من $EXPECTED_FULL_SURAH_COUNT سورة) — لم يتم اعتماده."
            val incompleteMeta = QuranTextSourceMeta(
                isLoaded = false,
                isComplete = false,
                ayahCount = parsedCount,
                surahCount = distinctParsedSurahs,
                sourceName = sourceName.ifBlank { "مصدر محلي غير مكتمل" },
                license = license,
                licenseUrl = licenseUrl,
                statusMessageAr = msg
            )
            _sourceMeta.value = incompleteMeta
            return@withContext incompleteMeta
        }

        if (surahsToInsert.isNotEmpty()) dao.insertSurahs(surahsToInsert)
        if (ayahsToInsert.isNotEmpty()) dao.insertAyahs(ayahsToInsert)

        val total = dao.countAyahs()
        val totalSurahs = if (total > 0) dao.countDistinctAyahSurahs() else 0
        val isComplete = total == EXPECTED_FULL_AYAH_COUNT && totalSurahs == EXPECTED_FULL_SURAH_COUNT
        val statusMsg = if (isComplete) {
            "نص المصحف مكتمل ($total آية / $totalSurahs سورة)."
        } else {
            "نص المصحف غير مكتمل ($total من $EXPECTED_FULL_AYAH_COUNT آية • $totalSurahs من $EXPECTED_FULL_SURAH_COUNT سورة)."
        }
        val meta = QuranTextSourceMeta(
            isLoaded = total > 0,
            isComplete = isComplete,
            ayahCount = total,
            surahCount = totalSurahs,
            sourceName = sourceName.ifBlank { "مصدر محلي مستورد" },
            license = license,
            licenseUrl = licenseUrl,
            statusMessageAr = statusMsg
        )
        _sourceMeta.value = meta
        meta
    }

    fun observeAyahsBySurah(surahNumber: Int): Flow<List<AyahEntity>> =
        dao.observeAyahsBySurah(surahNumber)

    suspend fun getAyahsBySurah(surahNumber: Int): List<AyahEntity> = withContext(Dispatchers.IO) {
        dao.getAyahsBySurahOnce(surahNumber)
    }

    suspend fun getAyah(surahNumber: Int, ayahNumber: Int): AyahEntity? = withContext(Dispatchers.IO) {
        dao.getAyah(surahNumber, ayahNumber)
    }

    suspend fun getSurahByNumber(number: Int): SurahEntity? = withContext(Dispatchers.IO) {
        dao.getSurahByNumber(number)
    }

    suspend fun searchSurahsOffline(query: String): List<SurahEntity> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        val normalized = ArabicTextNormalizer.normalize(trimmed)
        dao.searchSurahs(rawQuery = trimmed, normalizedQuery = normalized)
    }

    suspend fun searchAyahsOffline(query: String, limit: Int = 80): List<AyahSearchHit> =
        withContext(Dispatchers.IO) {
            val normalized = ArabicTextNormalizer.normalize(query)
            if (normalized.length < 2) return@withContext emptyList()
            dao.searchAyahs(normalizedQuery = normalized, limit = limit)
        }

    suspend fun saveReadingProgress(
        surahNumber: Int,
        ayahNumber: Int,
        page: Int,
        scrollIndex: Int = 0,
        scrollOffset: Int = 0
    ) = withContext(Dispatchers.IO) {
        dao.upsertReadingProgress(
            ReadingProgressEntity(
                id = ReadingProgressEntity.SINGLETON_ID,
                surahNumber = surahNumber.coerceIn(1, 114),
                ayahNumber = ayahNumber.coerceAtLeast(1),
                page = page.coerceIn(1, 604),
                scrollIndex = scrollIndex.coerceAtLeast(0),
                scrollOffset = scrollOffset.coerceAtLeast(0),
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun getReadingProgress(): ReadingProgressEntity? = withContext(Dispatchers.IO) {
        dao.getReadingProgressOnce()
    }

    suspend fun addBookmark(
        surahNumber: Int,
        surahNameAr: String,
        ayahNumber: Int,
        page: Int = 0,
        note: String = ""
    ): Long = withContext(Dispatchers.IO) {
        dao.insertBookmark(
            BookmarkEntity(
                surahNumber = surahNumber.coerceIn(1, 114),
                surahNameAr = surahNameAr,
                ayahNumber = ayahNumber.coerceAtLeast(1),
                page = page.coerceAtLeast(0),
                note = note.trim(),
                createdAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun removeBookmarkById(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteBookmarkById(id)
    }

    suspend fun removeBookmark(surahNumber: Int, ayahNumber: Int) = withContext(Dispatchers.IO) {
        dao.deleteBookmarkByPosition(surahNumber, ayahNumber)
    }

    suspend fun toggleBookmark(
        surahNumber: Int,
        surahNameAr: String,
        ayahNumber: Int,
        page: Int = 0
    ): Boolean = withContext(Dispatchers.IO) {
        val existing = dao.findBookmark(surahNumber, ayahNumber)
        if (existing != null) {
            dao.deleteBookmarkById(existing.id)
            false
        } else {
            addBookmark(surahNumber, surahNameAr, ayahNumber, page)
            true
        }
    }

    suspend fun getAllBookmarks(): List<BookmarkEntity> = withContext(Dispatchers.IO) {
        dao.getAllBookmarksOnce()
    }

    suspend fun getTranslationForAyah(sourceId: String, globalAyahNumber: Int): TranslationAyahEntity? =
        withContext(Dispatchers.IO) { dao.getTranslationForAyah(sourceId, globalAyahNumber) }

    suspend fun getTafsirForAyah(sourceId: String, globalAyahNumber: Int): TafsirAyahEntity? =
        withContext(Dispatchers.IO) { dao.getTafsirForAyah(sourceId, globalAyahNumber) }

    suspend fun registerTranslationSource(source: TranslationSourceEntity) =
        withContext(Dispatchers.IO) { dao.insertTranslationSource(source) }

    suspend fun registerTafsirSource(source: TafsirSourceEntity) =
        withContext(Dispatchers.IO) { dao.insertTafsirSource(source) }

    fun getDatabaseSizeBytes(): Long = QuranDatabase.getDatabaseSizeBytes(appContext)

    companion object {
        private const val TAG = "ZadQuran"
        const val QURAN_TEXT_ASSET_NAME = "quran_text.json"
        const val EXPECTED_FULL_SURAH_COUNT = 114
        const val EXPECTED_FULL_AYAH_COUNT = 6236

        @Volatile
        private var sharedInstance: QuranRepository? = null

        fun getInstance(context: Context): QuranRepository {
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: QuranRepository(context.applicationContext).also { sharedInstance = it }
            }
        }

        internal fun resetForTests() {
            sharedInstance = null
        }
    }
}
