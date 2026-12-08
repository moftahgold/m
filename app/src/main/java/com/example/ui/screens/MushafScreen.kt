package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.model.MushafEdition
import com.example.model.NusukCatalog
import com.example.ui.theme.AmiriFontFamily
import com.example.viewmodel.NusukUiState

private enum class MushafSubTab(val labelAr: String) {
    PAGE("المصحف"),
    SURAHS("السور"),
    JUZS("الأجزاء")
}

@Composable
fun MushafScreen(
    state: NusukUiState,
    onGoToPage: (Int) -> Unit,
    onSaveBookmark: () -> Unit,
    onGoToBookmark: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onTogglePageAudio: () -> Unit
) {
    var subTab by remember { mutableStateOf(MushafSubTab.PAGE) }
    var showJumpDialog by remember { mutableStateOf(false) }

    val currentPage = state.settings.currentPage
    val edition = MushafEdition.fromId(state.settings.mushafEditionId)
    val qari = NusukCatalog.qaris.firstOrNull { it.id == state.settings.qariId }
        ?: NusukCatalog.qaris.first()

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
                    text = "صفحة $currentPage من 604 • العلامة: ص ${state.settings.bookmarkPage}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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

        // Segmented switch: Page / Surahs / Juzs
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            MushafSubTab.entries.forEachIndexed { index, tab ->
                SegmentedButton(
                    selected = subTab == tab,
                    onClick = { subTab = tab },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = MushafSubTab.entries.size),
                    modifier = Modifier.testTag("mushaf_subtab_${tab.name.lowercase()}")
                ) {
                    Text(tab.labelAr, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        when (subTab) {
            MushafSubTab.PAGE -> {
                MushafPageViewer(
                    page = currentPage,
                    edition = edition,
                    isDark = state.settings.isDarkMode,
                    qariName = qari.nameAr,
                    audioState = state.mushafAudioState,
                    onPageChange = onGoToPage,
                    onOpenJumpDialog = { showJumpDialog = true },
                    onTogglePageAudio = onTogglePageAudio,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.height(84.dp))
            }

            MushafSubTab.SURAHS -> {
                OutlinedTextField(
                    value = state.surahSearchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("ابحث عن سورة بالاسم أو الرقم...") },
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
                    else state.surahList.filter {
                        it.nameAr.contains(q) || it.number.toString() == q
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.number }) { surah ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onGoToPage(surah.startPage)
                                    subTab = MushafSubTab.PAGE
                                }
                                .testTag("surah_item_${surah.number}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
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
                                            )
                                        )
                                        Text(
                                            text = "${surah.revelationTypeAr} • ${surah.ayahsCount} آية",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = "ص ${surah.startPage}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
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

@Composable
private fun MushafPageViewer(
    page: Int,
    edition: MushafEdition,
    isDark: Boolean,
    qariName: String,
    audioState: com.example.util.MushafAudioState,
    onPageChange: (Int) -> Unit,
    onOpenJumpDialog: () -> Unit,
    onTogglePageAudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val urls = remember(page, edition, isDark) { edition.pageImageUrls(page, isDark) }
    var urlIndex by remember(page, edition, isDark) { mutableIntStateOf(0) }
    var totalDrag by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(page, edition, isDark) {
        urlIndex = 0
    }

    val paperBg = if (isDark) Color(0xFF0E1411) else Color(0xFFFFFBF2)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Printed Mushaf page frame with swipe gesture
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = paperBg,
            tonalElevation = 2.dp,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(page) {
                    detectHorizontalDragGestures(
                        onDragStart = { totalDrag = 0f },
                        onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                        onDragEnd = {
                            // Swipe right -> next page in RTL book, swipe left -> previous page
                            if (totalDrag > 90f && page < 604) {
                                onPageChange(page + 1)
                            } else if (totalDrag < -90f && page > 1) {
                                onPageChange(page - 1)
                            }
                        }
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                val activeUrl = urls.getOrNull(urlIndex)
                if (activeUrl != null) {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(activeUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = "صفحة المصحف رقم $page",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .aspectRatio(0.68f, matchHeightConstraintsFirst = true),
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
        }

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
