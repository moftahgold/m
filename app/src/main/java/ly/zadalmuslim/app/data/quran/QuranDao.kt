package ly.zadalmuslim.app.data.quran

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface QuranDao {
    // Surahs
    @Query("SELECT * FROM surahs ORDER BY number ASC")
    fun observeAllSurahs(): Flow<List<SurahEntity>>

    @Query("SELECT * FROM surahs ORDER BY number ASC")
    suspend fun getAllSurahsOnce(): List<SurahEntity>

    @Query("SELECT COUNT(*) FROM surahs")
    suspend fun countSurahs(): Int

    @Query("SELECT * FROM surahs WHERE number = :number LIMIT 1")
    suspend fun getSurahByNumber(number: Int): SurahEntity?

    @Query(
        """
        SELECT * FROM surahs
        WHERE (:normalizedQuery = '')
           OR normalizedName LIKE '%' || :normalizedQuery || '%'
           OR nameAr LIKE '%' || :rawQuery || '%'
           OR CAST(number AS TEXT) = :rawQuery
        ORDER BY number ASC
        """
    )
    suspend fun searchSurahs(rawQuery: String, normalizedQuery: String): List<SurahEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSurahs(surahs: List<SurahEntity>)

    // Ayahs
    @Query("SELECT COUNT(*) FROM ayahs")
    suspend fun countAyahs(): Int

    @Query("SELECT COUNT(DISTINCT surahNumber) FROM ayahs")
    suspend fun countDistinctAyahSurahs(): Int

    @Query("SELECT * FROM ayahs WHERE surahNumber = :surahNumber ORDER BY numberInSurah ASC")
    fun observeAyahsBySurah(surahNumber: Int): Flow<List<AyahEntity>>

    @Query("SELECT * FROM ayahs WHERE surahNumber = :surahNumber ORDER BY numberInSurah ASC")
    suspend fun getAyahsBySurahOnce(surahNumber: Int): List<AyahEntity>

    @Query("SELECT * FROM ayahs WHERE page = :page ORDER BY globalNumber ASC")
    suspend fun getAyahsByPage(page: Int): List<AyahEntity>

    @Query("SELECT * FROM ayahs WHERE surahNumber = :surahNumber AND numberInSurah = :ayahNumber LIMIT 1")
    suspend fun getAyah(surahNumber: Int, ayahNumber: Int): AyahEntity?

    @Query(
        """
        SELECT a.globalNumber, a.surahNumber, s.nameAr AS surahNameAr,
               a.numberInSurah, a.text, a.page, a.juz, a.hizb
        FROM ayahs a
        INNER JOIN surahs s ON s.number = a.surahNumber
        WHERE a.normalizedText LIKE '%' || :normalizedQuery || '%'
        ORDER BY a.globalNumber ASC
        LIMIT :limit
        """
    )
    suspend fun searchAyahs(normalizedQuery: String, limit: Int = 80): List<AyahSearchHit>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAyahs(ayahs: List<AyahEntity>)

    // Bookmarks
    @Query("SELECT * FROM bookmarks ORDER BY createdAtMillis DESC")
    fun observeAllBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY createdAtMillis DESC")
    suspend fun getAllBookmarksOnce(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE surahNumber = :surahNumber AND ayahNumber = :ayahNumber LIMIT 1")
    suspend fun findBookmark(surahNumber: Int, ayahNumber: Int): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmarkById(id: Long)

    @Query("DELETE FROM bookmarks WHERE surahNumber = :surahNumber AND ayahNumber = :ayahNumber")
    suspend fun deleteBookmarkByPosition(surahNumber: Int, ayahNumber: Int)

    // Reading Progress
    @Query("SELECT * FROM reading_progress WHERE id = ${ReadingProgressEntity.SINGLETON_ID} LIMIT 1")
    fun observeReadingProgress(): Flow<ReadingProgressEntity?>

    @Query("SELECT * FROM reading_progress WHERE id = ${ReadingProgressEntity.SINGLETON_ID} LIMIT 1")
    suspend fun getReadingProgressOnce(): ReadingProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingProgress(progress: ReadingProgressEntity)

    // Optional Translations
    @Query("SELECT * FROM translation_sources ORDER BY titleAr ASC")
    fun observeTranslationSources(): Flow<List<TranslationSourceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTranslationSource(source: TranslationSourceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTranslationAyahs(ayahs: List<TranslationAyahEntity>)

    @Query("SELECT * FROM translation_ayahs WHERE sourceId = :sourceId AND globalAyahNumber = :globalAyahNumber LIMIT 1")
    suspend fun getTranslationForAyah(sourceId: String, globalAyahNumber: Int): TranslationAyahEntity?

    // Optional Tafsir
    @Query("SELECT * FROM tafsir_sources ORDER BY titleAr ASC")
    fun observeTafsirSources(): Flow<List<TafsirSourceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTafsirSource(source: TafsirSourceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTafsirAyahs(ayahs: List<TafsirAyahEntity>)

    @Query("SELECT * FROM tafsir_ayahs WHERE sourceId = :sourceId AND globalAyahNumber = :globalAyahNumber LIMIT 1")
    suspend fun getTafsirForAyah(sourceId: String, globalAyahNumber: Int): TafsirAyahEntity?
}
