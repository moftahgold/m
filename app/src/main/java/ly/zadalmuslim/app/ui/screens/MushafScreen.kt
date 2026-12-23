package ly.zadalmuslim.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import ly.zadalmuslim.app.data.quran.ArabicTextNormalizer
import ly.zadalmuslim.app.data.quran.RecitationDownloadStatus
import ly.zadalmuslim.app.data.quran.RecitationManifestEntry
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.MushafImageSources
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.ui.theme.AmiriFontFamily
import ly.zadalmuslim.app.viewmodel.NusukUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class MushafSubTab(val labelAr: String) {
    PAGE("المصحف"),
    READER("القراءة"),
    SURAHS("السور"),
    JUZS("الأجزاء"),
    BOOKMARKS("العلامات"),
    KHATMAH("الختمة")
}

@Composable
fun MushafScreen(
    state: NusukUiState,
    onGoToPage: (Int) -> Unit,
    onSaveBookmark: () -> Unit,
    onGoToBookmark: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onTogglePageAudio: () -> Unit,
    onMarkPageRead: () -> Unit,
    onSetKhatmahTargetDays: (Int) -> Unit,
    onResetKhatmah: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenSurahInReader: (surahNumber: Int, ayahNumber: Int) -> Unit = { _, _ -> },
    onSaveReaderProgress: (surahNumber: Int, ayahNumber: Int, page: Int, scrollIndex: Int, scrollOffset: Int) -> Unit = { _, _, _, _, _ -> },
    onToggleAyahBookmark: (surahNumber: Int, surahNameAr: String, ayahNumber: Int, page: Int) -> Unit = { _, _, _, _ -> },
    onDeleteAyahBookmark: (Long) -> Unit = {},
    onSetQuranFontSize: (Int) -> Unit = {},
    onSetQuranFontFamily: (String) -> Unit = {},
    onToggleSurahRecitation: (surahNumber: Int, surahNameAr: String) -> Unit = { _, _ -> },
    onDownloadSurahRecitation: (surahNumber: Int) -> Unit = {},
    onPauseSurahRecitationDownload: (surahNumber: Int) -> Unit = {},
    onDeleteSurahRecitation: (qariId: String, surahNumber: Int) -> Unit = { _, _ -> },
    onDeleteAllSurahRecitations: () -> Unit = {},
    onSetShowMushafStorage: (Boolean) -> Unit = {}
) {
    if (state.showMushafStorage) {
        MushafStorageScreen(
            quranDbSizeBytes = state.quranDbSizeBytes,
            totalRecitationsSizeBytes = state.totalRecitationsSizeBytes,
            downloadedRecitations = state.downloadedRecitations,
            onDeleteRecitation = onDeleteSurahRecitation,
            onDeleteAllRecitations = onDeleteAllSurahRecitations,
            onBack = { onSetShowMushafStorage(false) }
        )
        return
    }

    var subTab by remember { mutableStateOf(MushafSubTab.PAGE) }
    var showJumpDialog by remember { mutableStateOf(false) }

    val currentPage = state.settings.currentPage
    val isFullscreen = state.isMushafFullscreen
    val edition = MushafEdition.fromId(state.settings.mushafEditionId)
    val qari = NusukCatalog.qaris.firstOrNull { it.id == state.settings.qariId }
        ?: NusukCatalog.qaris.first()

    LaunchedEffect(isFullscreen) {
        if (isFullscreen) {
            subTab = MushafSubTab.PAGE
        }
    }

    if (isFullscreen) {
        MushafPageViewer(
            page = currentPage,
            edition = edition,
            isDark = state.settings.isDarkMode,
            isFullscreen = true,
            isBookmarked = currentPage == state.settings.bookmarkPage,
            qariName = qari.nameAr,
            audioState = state.mushafAudioState,
            onPageChange = onGoToPage,
            onOpenJumpDialog = { showJumpDialog = true },
            onTogglePageAudio = onTogglePageAudio,
            onToggleFullscreen = onToggleFullscreen,
            onSaveBookmark = onSaveBookmark,
            onMarkPageRead = onMarkPageRead,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = edition.labelAr,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "صفحة $currentPage / 604 • الورد: ${state.settings.khatmahReadTodayPages}/${state.settings.khatmahDailyTargetPages}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = {
                            subTab = MushafSubTab.PAGE
                            onToggleFullscreen()
                        },
                        modifier = Modifier.testTag("mushaf_fullscreen_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = "ملء الشاشة",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onMarkPageRead,
                        modifier = Modifier.testTag("mushaf_mark_page_read_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "تسجيل قراءة الصفحة في الورد",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onGoToBookmark,
                        modifier = Modifier.testTag("mushaf_goto_bookmark_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = "الانتقال إلى العلامة المحفوظة",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { onSetShowMushafStorage(true) },
                        modifier = Modifier.testTag("mushaf_open_storage_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = "إدارة تخزين المصحف والتلاوات",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onSaveBookmark,
                        modifier = Modifier.testTag("mushaf_save_bookmark_btn")
                    ) {
                        Icon(
                            imageVector = if (currentPage == state.settings.bookmarkPage) {
                                Icons.Rounded.Bookmark
                            } else {
                                Icons.Rounded.BookmarkBorder
                            },
                            contentDescription = "حفظ علامة التلاوة",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            // Scrollable sub-tab chips: Page / Reader / Surahs / Juzs / Bookmarks / Khatmah
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(MushafSubTab.entries, key = { it.name }) { tab ->
                    FilterChip(
                        selected = subTab == tab,
                        onClick = { subTab = tab },
                        label = { Text(tab.labelAr, style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.testTag("mushaf_subtab_${tab.name.lowercase()}")
                    )
                }
            }

            when (subTab) {
                MushafSubTab.PAGE -> {
                    MushafPageViewer(
                        page = currentPage,
                        edition = edition,
                        isDark = state.settings.isDarkMode,
                        isFullscreen = false,
                        isBookmarked = currentPage == state.settings.bookmarkPage,
                        qariName = qari.nameAr,
                        audioState = state.mushafAudioState,
                        onPageChange = onGoToPage,
                        onOpenJumpDialog = { showJumpDialog = true },
                        onTogglePageAudio = onTogglePageAudio,
                        onToggleFullscreen = onToggleFullscreen,
                        onSaveBookmark = onSaveBookmark,
                        onMarkPageRead = onMarkPageRead,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.height(84.dp))
                }

            MushafSubTab.READER -> {
                val activeSurah = state.surahList.firstOrNull { it.number == state.activeReaderSurahNumber }
                    ?: state.surahList.first()
                QuranTextReaderTab(
                    surah = activeSurah,
                    surahList = state.surahList,
                    ayahs = state.activeReaderAyahs,
                    targetAyah = state.activeReaderTargetAyah,
                    sourceMeta = state.quranSourceMeta,
                    bookmarks = state.quranBookmarks,
                    fontSizeSp = state.settings.quranFontSizeSp,
                    fontFamilyId = state.settings.quranFontFamilyId,
                    audioState = state.mushafAudioState,
                    onChangeFontSize = onSetQuranFontSize,
                    onChangeFontFamily = onSetQuranFontFamily,
                    onJumpToSurahAyah = { sNum, aNum -> onOpenSurahInReader(sNum, aNum) },
                    onToggleBookmark = onToggleAyahBookmark,
                    onSaveProgress = onSaveReaderProgress,
                    onToggleSurahAudio = onToggleSurahRecitation,
                    onOpenPageViewer = { subTab = MushafSubTab.PAGE },
                    modifier = Modifier.weight(1f)
                )
            }

            MushafSubTab.SURAHS -> {
                // Resume last reading position card
                state.readingProgress?.let { progress ->
                    val resumeSurahName = state.surahList
                        .firstOrNull { it.number == progress.surahNumber }?.nameAr
                        ?: "سورة ${progress.surahNumber}"
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                if (state.quranSourceMeta.isLoaded) {
                                    onOpenSurahInReader(progress.surahNumber, progress.ayahNumber)
                                    subTab = MushafSubTab.READER
                                } else {
                                    onGoToPage(progress.page.coerceIn(1, 604))
                                    subTab = MushafSubTab.PAGE
                                }
                            }
                            .testTag("mushaf_resume_reading_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "متابعة آخر موضع قراءة",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "$resumeSurahName • آية ${progress.ayahNumber} • ص ${progress.page}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = "متابعة القراءة",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = state.surahSearchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("ابحث عن سورة أو آية (بدون تشكيل)...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mushaf_surah_search_input")
                )

                val filtered = remember(state.surahList, state.surahSearchQuery) {
                    val q = state.surahSearchQuery.trim()
                    if (q.isEmpty()) state.surahList
                    else {
                        val normQ = ArabicTextNormalizer.normalize(q)
                        state.surahList.filter {
                            ArabicTextNormalizer.normalize(it.nameAr).contains(normQ) ||
                                it.nameAr.contains(q) ||
                                it.number.toString() == q
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.ayahSearchHits.isNotEmpty()) {
                        item(key = "ayah_hits_header") {
                            Text(
                                text = "نتائج الآيات (${state.ayahSearchHits.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                        items(state.ayahSearchHits, key = { "ayah_${it.globalNumber}" }) { hit ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        onOpenSurahInReader(hit.surahNumber, hit.numberInSurah)
                                        subTab = MushafSubTab.READER
                                    }
                                    .testTag("ayah_search_hit_${hit.surahNumber}_${hit.numberInSurah}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "${hit.surahNameAr} — آية ${hit.numberInSurah}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = hit.text,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = AmiriFontFamily),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    items(filtered, key = { it.number }) { surah ->
                        val recKey = RecitationManifestEntry.makeKey(state.settings.qariId, surah.number)
                        val recState = state.recitationDownloadStates[recKey]
                        val isPlayingThisSurah = state.mushafAudioState.isPlaying &&
                            state.mushafAudioState.activeSurahNumber == surah.number &&
                            state.mushafAudioState.activeQariId == state.settings.qariId
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    if (state.quranSourceMeta.isLoaded) {
                                        onOpenSurahInReader(surah.number, 1)
                                        subTab = MushafSubTab.READER
                                    } else {
                                        onGoToPage(surah.startPage)
                                        subTab = MushafSubTab.PAGE
                                    }
                                }
                                .testTag("surah_item_${surah.number}")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(
                                                MaterialTheme.colorScheme.primaryContainer,
                                                RoundedCornerShape(10.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${surah.number}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = surah.nameAr,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontFamily = AmiriFontFamily,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${surah.revelationTypeAr} • ${surah.ayahsCount} آية • ص ${surah.startPage}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (recState?.status == RecitationDownloadStatus.DOWNLOADED) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.testTag("surah_verify_status_${surah.number}")
                                            ) {
                                                if (recState.isVerified) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.CheckCircle,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                                Text(
                                                    text = recState.verificationLabelAr,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (recState.isVerified) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }

                                SurahRecitationActions(
                                    surahNumber = surah.number,
                                    isPlayingThisSurah = isPlayingThisSurah,
                                    downloadState = recState,
                                    onPlayToggle = { onToggleSurahRecitation(surah.number, surah.nameAr) },
                                    onDownload = { onDownloadSurahRecitation(surah.number) },
                                    onPause = { onPauseSurahRecitationDownload(surah.number) },
                                    onDelete = { onDeleteSurahRecitation(state.settings.qariId, surah.number) }
                                )
                            }
                        }
                    }
                }
            }

            MushafSubTab.JUZS -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(NusukCatalog.juzList, key = { it.number }) { juz ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onGoToPage(juz.startPage)
                                    subTab = MushafSubTab.PAGE
                                }
                                .testTag("juz_item_${juz.number}")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = juz.titleAr,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "يبدأ من صفحة ${juz.startPage}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            MushafSubTab.BOOKMARKS -> {
                QuranBookmarksTab(
                    bookmarks = state.quranBookmarks,
                    onOpenBookmark = { bm ->
                        if (state.quranSourceMeta.isLoaded) {
                            onOpenSurahInReader(bm.surahNumber, bm.ayahNumber)
                            subTab = MushafSubTab.READER
                        } else {
                            onGoToPage(bm.page.coerceIn(1, 604))
                            subTab = MushafSubTab.PAGE
                        }
                    },
                    onDeleteBookmark = onDeleteAyahBookmark,
                    modifier = Modifier.weight(1f)
                )
            }

            MushafSubTab.KHATMAH -> {
                KhatmahPlannerTab(
                    currentPage = currentPage,
                    targetDays = state.settings.khatmahTargetDays,
                    readTodayPages = state.settings.khatmahReadTodayPages,
                    dailyTargetPages = state.settings.khatmahDailyTargetPages,
                    completedTotalPages = state.settings.khatmahCompletedTotal,
                    onMarkPageRead = onMarkPageRead,
                    onSetTargetDays = onSetKhatmahTargetDays,
                    onContinueReading = { subTab = MushafSubTab.PAGE },
                    onResetKhatmah = onResetKhatmah,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
    }

    if (showJumpDialog) {
        var inputPage by remember { mutableStateOf(currentPage.toString()) }
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("الانتقال السريع لصفحة") },
            text = {
                OutlinedTextField(
                    value = inputPage,
                    onValueChange = { inputPage = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text("رقم الصفحة (1 - 604)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mushaf_jump_page_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = inputPage.toIntOrNull()?.coerceIn(1, 604) ?: currentPage
                        onGoToPage(target)
                        showJumpDialog = false
                    },
                    modifier = Modifier.testTag("mushaf_jump_confirm_btn")
                ) {
                    Text("انتقال")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

