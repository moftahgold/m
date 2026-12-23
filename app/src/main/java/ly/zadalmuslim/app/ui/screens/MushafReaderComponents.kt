package ly.zadalmuslim.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import ly.zadalmuslim.app.data.quran.AyahEntity
import ly.zadalmuslim.app.data.quran.BookmarkEntity
import ly.zadalmuslim.app.data.quran.QuranTextSourceMeta
import ly.zadalmuslim.app.data.quran.RecitationDownloadState
import ly.zadalmuslim.app.data.quran.RecitationDownloadStatus
import ly.zadalmuslim.app.model.SurahIndexItem
import ly.zadalmuslim.app.ui.theme.AmiriFontFamily
import ly.zadalmuslim.app.ui.theme.IbmPlexArabicFontFamily
import ly.zadalmuslim.app.util.MushafAudioState

@Composable
internal fun QuranTextReaderTab(
    surah: SurahIndexItem,
    surahList: List<SurahIndexItem>,
    ayahs: List<AyahEntity>,
    targetAyah: Int,
    sourceMeta: QuranTextSourceMeta,
    bookmarks: List<BookmarkEntity>,
    fontSizeSp: Int,
    fontFamilyId: String,
    audioState: MushafAudioState,
    onChangeFontSize: (Int) -> Unit,
    onChangeFontFamily: (String) -> Unit,
    onJumpToSurahAyah: (surahNumber: Int, ayahNumber: Int) -> Unit,
    onToggleBookmark: (surahNumber: Int, surahNameAr: String, ayahNumber: Int, page: Int) -> Unit,
    onSaveProgress: (surahNumber: Int, ayahNumber: Int, page: Int, scrollIndex: Int, scrollOffset: Int) -> Unit,
    onToggleSurahAudio: (surahNumber: Int, surahNameAr: String) -> Unit,
    onOpenPageViewer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showJumpDialog by remember { mutableStateOf(false) }
    val selectedFont = if (fontFamilyId == "ibm_plex") IbmPlexArabicFontFamily else AmiriFontFamily
    val listState = rememberLazyListState()
    val bookmarkedAyahNumbers = remember(bookmarks, surah.number) {
        bookmarks.filter { it.surahNumber == surah.number }.map { it.ayahNumber }.toSet()
    }
    val isThisSurahPlaying = audioState.isPlaying && audioState.activeSurahNumber == surah.number

    LaunchedEffect(surah.number, targetAyah, ayahs.size) {
        if (ayahs.isNotEmpty()) {
            val idx = ayahs.indexOfFirst { it.numberInSurah == targetAyah }.coerceAtLeast(0)
            listState.scrollToItem(idx)
        }
    }

    LaunchedEffect(surah.number, ayahs.size) {
        if (ayahs.isEmpty()) return@LaunchedEffect
        @Suppress("OPT_IN_USAGE")
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .debounce(600L)
            .collect { (index, offset) ->
                val ayah = ayahs.getOrNull(index) ?: return@collect
                val resolvedPage = ayah.page.takeIf { it > 0 } ?: surah.startPage
                onSaveProgress(surah.number, ayah.numberInSurah, resolvedPage, index, offset)
            }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Reader toolbar
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onToggleSurahAudio(surah.number, surah.nameAr) },
                            modifier = Modifier.testTag("reader_play_surah_btn")
                        ) {
                            Icon(
                                imageVector = if (isThisSurahPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = if (isThisSurahPlaying) "إيقاف التلاوة" else "تشغيل تلاوة السورة",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        TextButton(
                            onClick = { showJumpDialog = true },
                            modifier = Modifier.testTag("reader_jump_dialog_btn")
                        ) {
                            Text("انتقال")
                        }
                    }
                }

                // Font size & bundled font switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = fontFamilyId != "ibm_plex",
                            onClick = { onChangeFontFamily("amiri") },
                            label = { Text("أميري") },
                            modifier = Modifier.testTag("reader_font_amiri_chip")
                        )
                        FilterChip(
                            selected = fontFamilyId == "ibm_plex",
                            onClick = { onChangeFontFamily("ibm_plex") },
                            label = { Text("آي بي إم") },
                            modifier = Modifier.testTag("reader_font_ibm_chip")
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onChangeFontSize(fontSizeSp - 2) },
                            modifier = Modifier.testTag("reader_font_decrease_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TextDecrease,
                                contentDescription = "تصغير الخط"
                            )
                        }
                        Text(
                            text = "${fontSizeSp}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        IconButton(
                            onClick = { onChangeFontSize(fontSizeSp + 2) },
                            modifier = Modifier.testTag("reader_font_increase_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TextIncrease,
                                contentDescription = "تكبير الخط"
                            )
                        }
                    }
                }
            }
        }

        if (!sourceMeta.isLoaded || ayahs.isEmpty()) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reader_empty_text_source_card")
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = "نص المصحف المحلي غير مضمّن بعد",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (sourceMeta.statusMessageAr.isNotBlank() && !sourceMeta.isComplete) {
                            "${sourceMeta.statusMessageAr}\nالتزامًا بالدقة الشرعية، لا يتم توليد النص القرآني أو اعتماد نص ناقص."
                        } else {
                            "التزامًا بالدقة الشرعية، لا يتم توليد النص القرآني أو تضمين نص ناقص. البنية المحلية (Room) والبحث والعلامات المرجعية جاهزة وتعمل دون إنترنت فور إضافة ملف quran_text.json المرخّص داخل مجلد assets."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onOpenPageViewer,
                        modifier = Modifier.testTag("reader_open_page_viewer_btn")
                    ) {
                        Text("فتح المصحف المصوّر (604 صفحات)")
                    }
                }
            }
            Spacer(modifier = Modifier.weight(1f))
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(ayahs, key = { it.globalNumber }) { ayah ->
                    val isBookmarked = bookmarkedAyahNumbers.contains(ayah.numberInSurah)
                    val ayahPage = ayah.page.takeIf { it > 0 } ?: surah.startPage
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reader_ayah_${ayah.surahNumber}_${ayah.numberInSurah}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${ayah.text} ﴿${ayah.numberInSurah}﴾",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontFamily = selectedFont,
                                    fontSize = fontSizeSp.sp,
                                    lineHeight = (fontSizeSp * 1.85f).sp
                                ),
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "آية ${ayah.numberInSurah}${if (ayah.page > 0) " • ص ${ayah.page}" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row {
                                    IconButton(
                                        onClick = {
                                            onToggleBookmark(
                                                surah.number,
                                                surah.nameAr,
                                                ayah.numberInSurah,
                                                ayahPage
                                            )
                                        },
                                        modifier = Modifier.testTag("reader_bookmark_ayah_${ayah.numberInSurah}")
                                    ) {
                                        Icon(
                                            imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                            contentDescription = if (isBookmarked) "إزالة العلامة المرجعية" else "إضافة علامة مرجعية",
                                            tint = if (isBookmarked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { copyAyahToClipboard(context, surah.nameAr, ayah) },
                                        modifier = Modifier.testTag("reader_copy_ayah_${ayah.numberInSurah}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "نسخ الآية",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { shareAyah(context, surah.nameAr, ayah) },
                                        modifier = Modifier.testTag("reader_share_ayah_${ayah.numberInSurah}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Share,
                                            contentDescription = "مشاركة الآية",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (sourceMeta.sourceName.isNotBlank()) {
                    item(key = "quran_source_attribution") {
                        Text(
                            text = buildString {
                                append("المصدر: ")
                                append(sourceMeta.sourceName)
                                if (sourceMeta.license.isNotBlank()) {
                                    append(" — ")
                                    append(sourceMeta.license)
                                }
                                if (sourceMeta.licenseUrl.isNotBlank()) {
                                    append("\n")
                                    append(sourceMeta.licenseUrl)
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp, horizontal = 12.dp)
                                .testTag("quran_source_attribution_text")
                        )
                    }
                }
            }
        }
    }

    if (showJumpDialog) {
        var inputSurah by remember { mutableStateOf(surah.number.toString()) }
        var inputAyah by remember { mutableStateOf(targetAyah.toString()) }
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("الانتقال إلى سورة وآية") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = inputSurah,
                        onValueChange = { inputSurah = it.filter { c -> c.isDigit() }.take(3) },
                        label = { Text("رقم السورة (1 - 114)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reader_jump_surah_input")
                    )
                    OutlinedTextField(
                        value = inputAyah,
                        onValueChange = { inputAyah = it.filter { c -> c.isDigit() }.take(3) },
                        label = { Text("رقم الآية") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reader_jump_ayah_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val sNum = inputSurah.toIntOrNull()?.coerceIn(1, 114) ?: surah.number
                        val maxAyah = surahList.firstOrNull { it.number == sNum }?.ayahsCount ?: 286
                        val aNum = inputAyah.toIntOrNull()?.coerceIn(1, maxAyah) ?: 1
                        onJumpToSurahAyah(sNum, aNum)
                        showJumpDialog = false
                    },
                    modifier = Modifier.testTag("reader_jump_confirm_btn")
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
internal fun QuranBookmarksTab(
    bookmarks: List<BookmarkEntity>,
    onOpenBookmark: (BookmarkEntity) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (bookmarks.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.BookmarkBorder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = "لا توجد علامات مرجعية محفوظة",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "أضف علامة لأي آية من شاشة القراءة للعودة إليها فورًا دون إنترنت.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(bookmarks, key = { it.id }) { bm ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpenBookmark(bm) }
                        .testTag("bookmark_item_${bm.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bookmark,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column {
                                Text(
                                    text = "${bm.surahNameAr} — آية ${bm.ayahNumber}",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = AmiriFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                Text(
                                    text = if (bm.page > 0) "صفحة ${bm.page}" else "سورة ${bm.surahNumber}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { onDeleteBookmark(bm.id) },
                            modifier = Modifier.testTag("bookmark_delete_${bm.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "حذف العلامة المرجعية",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SurahRecitationActions(
    surahNumber: Int,
    isPlayingThisSurah: Boolean,
    downloadState: RecitationDownloadState?,
    onPlayToggle: () -> Unit,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onDelete: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = onPlayToggle,
            modifier = Modifier.testTag("surah_play_btn_$surahNumber")
        ) {
            Icon(
                imageVector = if (isPlayingThisSurah) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlayingThisSurah) "إيقاف التلاوة" else "تشغيل التلاوة",
                tint = MaterialTheme.colorScheme.primary
            )
        }
        when (downloadState?.status) {
            RecitationDownloadStatus.DOWNLOADING,
            RecitationDownloadStatus.QUEUED,
            RecitationDownloadStatus.VERIFYING -> {
                IconButton(
                    onClick = onPause,
                    modifier = Modifier.testTag("surah_pause_btn_$surahNumber")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { (downloadState.progressPercent / 100f).coerceIn(0f, 1f) },
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp)
                        )
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = "إيقاف التحميل مؤقتًا",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            RecitationDownloadStatus.DOWNLOADED -> {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("surah_delete_btn_$surahNumber")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "حذف التلاوة المحمّلة",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            RecitationDownloadStatus.FAILED -> {
                IconButton(
                    onClick = onDownload,
                    modifier = Modifier.testTag("surah_retry_btn_$surahNumber")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "إعادة محاولة التحميل",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            else -> {
                IconButton(
                    onClick = onDownload,
                    modifier = Modifier.testTag("surah_download_btn_$surahNumber")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "تحميل التلاوة للاستماع دون إنترنت",
                        tint = if (downloadState?.status == RecitationDownloadStatus.UNAVAILABLE) {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.secondary
                        }
                    )
                }
            }
        }
    }
}

private fun copyAyahToClipboard(context: Context, surahNameAr: String, ayah: AyahEntity) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clipText = "${ayah.text} ﴿${ayah.numberInSurah}﴾ [$surahNameAr]"
    cm.setPrimaryClip(ClipData.newPlainText("آية قرآنية", clipText))
}

private fun shareAyah(context: Context, surahNameAr: String, ayah: AyahEntity) {
    val shareText = "${ayah.text} ﴿${ayah.numberInSurah}﴾\n— $surahNameAr"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "مشاركة الآية"))
    }
}
