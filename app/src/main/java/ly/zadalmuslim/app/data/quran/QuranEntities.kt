package ly.zadalmuslim.app.data.quran

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "surahs",
    indices = [Index(value = ["normalizedName"])]
)
data class SurahEntity(
    @PrimaryKey val number: Int,
    val nameAr: String,
    val normalizedName: String,
    val revelationTypeAr: String,
    val ayahsCount: Int,
    val startPage: Int
)

@Entity(
    tableName = "ayahs",
    indices = [
        Index(value = ["surahNumber", "numberInSurah"], unique = true),
        Index(value = ["page"]),
        Index(value = ["juz"]),
        Index(value = ["normalizedText"])
    ]
)
data class AyahEntity(
    @PrimaryKey val globalNumber: Int,
    val surahNumber: Int,
    val numberInSurah: Int,
    val text: String,
    val normalizedText: String,
    val page: Int = 0,
    val juz: Int = 0,
    val hizb: Int = 0
)

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["surahNumber", "ayahNumber"], unique = true)]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val surahNumber: Int,
    val surahNameAr: String,
    val ayahNumber: Int,
    val page: Int = 0,
    val note: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "reading_progress")
data class ReadingProgressEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val surahNumber: Int,
    val ayahNumber: Int,
    val page: Int,
    val scrollIndex: Int = 0,
    val scrollOffset: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

/**
 * Optional separated Translation sources metadata (license & attribution preserved).
 */
@Entity(tableName = "translation_sources")
data class TranslationSourceEntity(
    @PrimaryKey val id: String,
    val languageCode: String,
    val titleAr: String,
    val authorOrPublisher: String,
    val license: String,
    val licenseUrl: String = "",
    val version: Int = 1,
    val isInstalled: Boolean = false
)

@Entity(
    tableName = "translation_ayahs",
    primaryKeys = ["sourceId", "globalAyahNumber"],
    indices = [Index(value = ["globalAyahNumber"])]
)
data class TranslationAyahEntity(
    val sourceId: String,
    val globalAyahNumber: Int,
    val text: String
)

/**
 * Optional separated Tafsir sources metadata (license & attribution preserved).
 */
@Entity(tableName = "tafsir_sources")
data class TafsirSourceEntity(
    @PrimaryKey val id: String,
    val languageCode: String,
    val titleAr: String,
    val authorOrPublisher: String,
    val license: String,
    val licenseUrl: String = "",
    val version: Int = 1,
    val isInstalled: Boolean = false
)

@Entity(
    tableName = "tafsir_ayahs",
    primaryKeys = ["sourceId", "globalAyahNumber"],
    indices = [Index(value = ["globalAyahNumber"])]
)
data class TafsirAyahEntity(
    val sourceId: String,
    val globalAyahNumber: Int,
    val text: String
)

data class AyahSearchHit(
    val globalNumber: Int,
    val surahNumber: Int,
    val surahNameAr: String,
    val numberInSurah: Int,
    val text: String,
    val page: Int,
    val juz: Int,
    val hizb: Int
)
