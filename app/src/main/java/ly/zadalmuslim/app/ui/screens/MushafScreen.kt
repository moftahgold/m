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
import androidx.compose.material.icons.rounded.MenuBook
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
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.ui.theme.AmiriFontFamily
import ly.zadalmuslim.app.viewmodel.NusukUiState
import kotlinx.coroutines.Job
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
                            imageVector = Icons.Rounded.MenuBook,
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
                                imageVector = Icons.Rounded.MenuBook,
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

private const val MUSHAF_MIN_SCALE = 1f
private const val MUSHAF_FULLSCREEN_MIN_SCALE = 0.75f
private const val MUSHAF_MAX_SCALE = 3.5f
private const val MUSHAF_ZOOM_STEP_LARGE = 0.25f
private const val MUSHAF_ZOOM_STEP_FINE = 0.05f

private fun nextZoomOutScale(currentScale: Float, minScale: Float): Float {
    val next = if (currentScale > 1.02f) {
        (currentScale - MUSHAF_ZOOM_STEP_LARGE).coerceAtLeast(1f)
    } else {
        currentScale - MUSHAF_ZOOM_STEP_FINE
    }
    return ((next * 100f).roundToInt() / 100f).coerceAtLeast(minScale)
}

private fun nextZoomInScale(currentScale: Float): Float {
    val next = if (currentScale < 0.98f) {
        (currentScale + MUSHAF_ZOOM_STEP_FINE).coerceAtMost(1f)
    } else {
        currentScale + MUSHAF_ZOOM_STEP_LARGE
    }
    return ((next * 100f).roundToInt() / 100f).coerceAtMost(MUSHAF_MAX_SCALE)
}

private fun clampMushafOffset(offset: Offset, scale: Float, size: IntSize): Offset {
    if (scale <= 1.01f || size.width == 0 || size.height == 0) return Offset.Zero
    val maxX = (size.width * (scale - 1f)) / 2f
    val maxY = (size.height * (scale - 1f)) / 2f
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY)
    )
}

@Composable
private fun MushafPageViewer(
    page: Int,
    edition: MushafEdition,
    isDark: Boolean,
    isFullscreen: Boolean,
    isBookmarked: Boolean,
    qariName: String,
    audioState: ly.zadalmuslim.app.util.MushafAudioState,
    onPageChange: (Int) -> Unit,
    onOpenJumpDialog: () -> Unit,
    onTogglePageAudio: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSaveBookmark: () -> Unit,
    onMarkPageRead: () -> Unit,
    modifier: Modifier = Modifier
) {
    val urls = remember(page, edition, isDark) { edition.pageImageUrls(page, isDark) }
    var urlIndex by remember(page, edition, isDark) { mutableIntStateOf(0) }
    var scale by remember { mutableFloatStateOf(MUSHAF_MIN_SCALE) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var zoomAnimJob by remember { mutableStateOf<Job?>(null) }
    var showFullscreenHud by remember(isFullscreen) { mutableStateOf(true) }
    val currentIsFullscreen by rememberUpdatedState(isFullscreen)
    val coroutineScope = rememberCoroutineScope()

    val activeMinScale = if (isFullscreen) MUSHAF_FULLSCREEN_MIN_SCALE else MUSHAF_MIN_SCALE
    val currentMinScale by rememberUpdatedState(activeMinScale)

    LaunchedEffect(page, edition, isDark) {
        urlIndex = 0
        zoomAnimJob?.cancel()
        offset = Offset.Zero
    }

    LaunchedEffect(isFullscreen) {
        if (!isFullscreen && scale < MUSHAF_MIN_SCALE) {
            zoomAnimJob?.cancel()
            scale = MUSHAF_MIN_SCALE
            offset = Offset.Zero
        }
    }

    fun animateZoomTo(targetScale: Float, targetOffset: Offset = offset) {
        zoomAnimJob?.cancel()
        val safeScale = targetScale.coerceIn(activeMinScale, MUSHAF_MAX_SCALE)
        val clampedTargetOffset = clampMushafOffset(targetOffset, safeScale, containerSize)
        zoomAnimJob = coroutineScope.launch {
            val startScale = scale
            val startOffset = offset
            val anim = Animatable(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            ) {
                val t = value
                scale = startScale + (safeScale - startScale) * t
                offset = Offset(
                    x = startOffset.x + (clampedTargetOffset.x - startOffset.x) * t,
                    y = startOffset.y + (clampedTargetOffset.y - startOffset.y) * t
                )
            }
        }
    }

    val paperBg = if (isDark) Color(0xFF0E1411) else Color(0xFFFFFBF2)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 0.dp else 8.dp)
    ) {
        // Printed Mushaf page frame with pinch-to-zoom, double-tap zoom, pan, tap HUD toggle (fullscreen), and unzoomed swipe
        Surface(
            shape = RoundedCornerShape(if (isFullscreen) 0.dp else 20.dp),
            color = paperBg,
            tonalElevation = if (isFullscreen) 0.dp else 2.dp,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged { newSize ->
                        containerSize = newSize
                        offset = clampMushafOffset(offset, scale, newSize)
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                if (currentIsFullscreen) {
                                    showFullscreenHud = !showFullscreenHud
                                }
                            },
                            onDoubleTap = { tapOffset ->
                                if (scale > 1.05f) {
                                    animateZoomTo(MUSHAF_MIN_SCALE, Offset.Zero)
                                } else {
                                    val targetScale = 2.2f
                                    val center = Offset(
                                        containerSize.width / 2f,
                                        containerSize.height / 2f
                                    )
                                    val rawOffset = (center - tapOffset) * (targetScale - 1f)
                                    animateZoomTo(targetScale, rawOffset)
                                }
                            }
                        )
                    }
                    .pointerInput(page) {
                        awaitEachGesture {
                            var dragAccumX = 0f
                            var isPinching = false
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2) {
                                    isPinching = true
                                    zoomAnimJob?.cancel()
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    val oldScale = scale
                                    val newScale = (oldScale * zoomChange).coerceIn(
                                        currentMinScale,
                                        MUSHAF_MAX_SCALE
                                    )
                                    val center = Offset(
                                        containerSize.width / 2f,
                                        containerSize.height / 2f
                                    )
                                    val centroidOffset = if (centroid != Offset.Unspecified) {
                                        centroid - center
                                    } else {
                                        Offset.Zero
                                    }
                                    val scaleRatio = if (oldScale > 0f) newScale / oldScale else 1f
                                    val rawOffset = (offset - centroidOffset) * scaleRatio +
                                        centroidOffset + panChange
                                    scale = newScale
                                    offset = clampMushafOffset(rawOffset, newScale, containerSize)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else if (pressedCount == 1 && !isPinching) {
                                    val panChange = event.calculatePan()
                                    if (scale > 1.03f) {
                                        zoomAnimJob?.cancel()
                                        if (panChange != Offset.Zero) {
                                            offset = clampMushafOffset(
                                                offset + panChange,
                                                scale,
                                                containerSize
                                            )
                                            event.changes.forEach {
                                                if (it.positionChanged()) it.consume()
                                            }
                                        }
                                    } else {
                                        dragAccumX += panChange.x
                                    }
                                }
                            } while (event.changes.any { it.pressed })

                            if (!isPinching && scale <= 1.03f) {
                                // Swipe right -> next page in RTL book, swipe left -> previous page
                                if (dragAccumX > 90f && page < 604) {
                                    onPageChange(page + 1)
                                } else if (dragAccumX < -90f && page > 1) {
                                    onPageChange(page - 1)
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (isFullscreen) {
                                Modifier
                                    .displayCutoutPadding()
                                    .padding(horizontal = 12.dp, vertical = 14.dp)
                            } else {
                                Modifier.padding(6.dp)
                            }
                        )
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val context = LocalContext.current
                    val activeUrl = urls.getOrNull(urlIndex)
                    LaunchedEffect(page, edition, isDark) {
                        if (page < 604) {
                            val nextUrl = edition.pageImageUrls(page + 1, isDark).firstOrNull()
                            if (nextUrl != null) {
                                context.imageLoader.enqueue(
                                    ImageRequest.Builder(context)
                                        .data(nextUrl)
                                        .diskCachePolicy(CachePolicy.ENABLED)
                                        .build()
                                )
                            }
                        }
                    }
                    if (activeUrl != null) {
                        SubcomposeAsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(activeUrl)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .crossfade(true)
                                .build(),
                            contentDescription = "صفحة المصحف رقم $page",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("mushaf_page_image"),
                            loading = {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator()
                                        Text(
                                            text = "جارٍ تحميل صفحة $page...",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            },
                            error = {
                                LaunchedEffect(urlIndex) {
                                    if (urlIndex < urls.lastIndex) {
                                        urlIndex += 1
                                    }
                                }
                                if (urlIndex >= urls.lastIndex) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(16.dp)
                                    ) {
                                        Text(
                                            text = "تعذر تحميل صورة الصفحة $page — تحقق من الاتصال بالإنترنت",
                                            style = MaterialTheme.typography.bodyMedium,
                                            textAlign = TextAlign.Center
                                        )
                                        FilledTonalButton(onClick = { urlIndex = 0 }) {
                                            Text("إعادة المحاولة")
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                if (!isFullscreen) {
                    // Floating Fullscreen Pill (BottomStart)
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    ) {
                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mushaf_page_fullscreen_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fullscreen,
                                contentDescription = "عرض بملء الشاشة",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Floating Zoom Controls Pill (+ / % / -) (BottomEnd)
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                            .testTag("mushaf_zoom_controls")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    animateZoomTo(nextZoomOutScale(scale, activeMinScale))
                                },
                                enabled = scale > activeMinScale + 0.01f,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("mushaf_zoom_out_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ZoomOut,
                                    contentDescription = "تصغير صفحة المصحف",
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        if (scale > 1.05f || scale < 0.98f) {
                                            animateZoomTo(MUSHAF_MIN_SCALE, Offset.Zero)
                                        } else {
                                            animateZoomTo(1.5f, Offset.Zero)
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("mushaf_zoom_reset_btn")
                            ) {
                                Text(
                                    text = "${(scale * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (scale > 1.05f || scale < 0.98f) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }

                            IconButton(
                                onClick = {
                                    animateZoomTo(nextZoomInScale(scale))
                                },
                                enabled = scale < MUSHAF_MAX_SCALE - 0.02f,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("mushaf_zoom_in_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ZoomIn,
                                    contentDescription = "تكبير صفحة المصحف",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                } else {
                    // Fullscreen Top Overlay HUD
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showFullscreenHud,
                        enter = fadeIn() + slideInVertically { -it },
                        exit = fadeOut() + slideOutVertically { -it },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .displayCutoutPadding()
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(26.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            tonalElevation = 6.dp,
                            shadowElevation = 6.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(
                                    onClick = onToggleFullscreen,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mushaf_exit_fullscreen_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FullscreenExit,
                                        contentDescription = "إنهاء ملء الشاشة",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }

                                Surface(
                                    onClick = onOpenJumpDialog,
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier
                                        .height(40.dp)
                                        .testTag("mushaf_fs_page_jump_btn")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    ) {
                                        Text(
                                            text = "صفحة $page / 604",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = onMarkPageRead,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mushaf_fs_mark_read_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "تسجيل قراءة الصفحة",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }

                                IconButton(
                                    onClick = onSaveBookmark,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mushaf_fs_bookmark_btn")
                                ) {
                                    Icon(
                                        imageVector = if (isBookmarked) {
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
                    }

                    // Fullscreen Bottom Overlay HUD
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showFullscreenHud,
                        enter = fadeIn() + slideInVertically { it },
                        exit = fadeOut() + slideOutVertically { it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .displayCutoutPadding()
                            .padding(horizontal = 12.dp, vertical = 18.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            tonalElevation = 6.dp,
                            shadowElevation = 6.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = { if (page > 1) onPageChange(page - 1) },
                                    enabled = page > 1,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mushaf_fs_prev_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = "الصفحة السابقة"
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        animateZoomTo(nextZoomOutScale(scale, activeMinScale))
                                    },
                                    enabled = scale > activeMinScale + 0.01f,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mushaf_zoom_out_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ZoomOut,
                                        contentDescription = "تصغير",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            if (scale > 1.05f || scale < 0.98f) {
                                                animateZoomTo(MUSHAF_MIN_SCALE, Offset.Zero)
                                            } else {
                                                animateZoomTo(1.5f, Offset.Zero)
                                            }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                        .testTag("mushaf_zoom_reset_btn")
                                ) {
                                    Text(
                                        text = "${(scale * 100f).roundToInt()}%",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (scale > 1.05f || scale < 0.98f) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        animateZoomTo(nextZoomInScale(scale))
                                    },
                                    enabled = scale < MUSHAF_MAX_SCALE - 0.02f,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mushaf_zoom_in_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ZoomIn,
                                        contentDescription = "تكبير",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                IconButton(
                                    onClick = onTogglePageAudio,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mushaf_fs_audio_btn")
                                ) {
                                    if (audioState.isLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (audioState.isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                            contentDescription = if (audioState.isPlaying) "إيقاف التلاوة" else "تلاوة الصفحة",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { if (page < 604) onPageChange(page + 1) },
                                    enabled = page < 604,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mushaf_fs_next_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "الصفحة التالية"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!isFullscreen) {
            // Page Controls: Prev / Page Jump / Next + Audio Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = { if (page > 1) onPageChange(page - 1) },
                    enabled = page > 1,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("mushaf_prev_page_btn")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "الصفحة السابقة")
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("السابق")
                }

                Surface(
                    onClick = onOpenJumpDialog,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("mushaf_page_jump_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "صفحة $page / 604",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }

                FilledTonalButton(
                    onClick = { if (page < 604) onPageChange(page + 1) },
                    enabled = page < 604,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("mushaf_next_page_btn")
                ) {
                    Text("التالي")
                    Spacer(modifier = Modifier.size(4.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "الصفحة التالية")
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (audioState.isPlaying) {
                                "${audioState.currentSurahName} • آية ${audioState.currentAyahNumber} (${audioState.currentAyahIndex + 1}/${audioState.totalAyahs})"
                            } else {
                                "القارئ: $qariName"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!audioState.errorMessage.isNullOrBlank()) {
                            Text(
                                text = audioState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    Button(
                        onClick = onTogglePageAudio,
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("mushaf_play_page_audio_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (audioState.isLoading) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (audioState.isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = if (audioState.isPlaying) "إيقاف التلاوة" else "تشغيل التلاوة",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(if (audioState.isPlaying) "إيقاف" else "تلاوة الصفحة")
                    }
                }
            }
        }
    }
}

@Composable
private fun KhatmahPlannerTab(
    currentPage: Int,
    targetDays: Int,
    readTodayPages: Int,
    dailyTargetPages: Int,
    completedTotalPages: Int,
    onMarkPageRead: () -> Unit,
    onSetTargetDays: (Int) -> Unit,
    onContinueReading: () -> Unit,
    onResetKhatmah: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalProgress = (completedTotalPages / 604f).coerceIn(0f, 1f)
    val dailyProgress = if (dailyTargetPages <= 0) 0f else (readTodayPages.toFloat() / dailyTargetPages.toFloat()).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoStories,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "تقدم الختمة المباركة",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    Text(
                        text = "${(totalProgress * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                LinearProgressIndicator(
                    progress = { totalProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(50))
                )

                Text(
                    text = "تمت قراءة $completedTotalPages من 604 صفحة • المتبقي ${(604 - completedTotalPages).coerceAtLeast(0)} صفحة",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "الورد اليومي",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "$readTodayPages / $dailyTargetPages صفحة",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                LinearProgressIndicator(
                    progress = { dailyProgress },
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onMarkPageRead,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("khatmah_log_page_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("إتمام صفحة (+1)")
                    }

                    FilledTonalButton(
                        onClick = onContinueReading,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("khatmah_continue_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("متابعة ص $currentPage")
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "مدة الختمة المستهدفة",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(15, 30, 60).forEach { days ->
                        val pagesPerDay = (604 + days - 1) / days
                        FilterChip(
                            selected = targetDays == days,
                            onClick = { onSetTargetDays(days) },
                            label = {
                                Text(
                                    text = "$days يوم ($pagesPerDay ص)",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("khatmah_plan_${days}d")
                        )
                    }
                }

                OutlinedButton(
                    onClick = onResetKhatmah,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("khatmah_reset_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("بدء ختمة جديدة")
                }
            }
        }
    }
}
