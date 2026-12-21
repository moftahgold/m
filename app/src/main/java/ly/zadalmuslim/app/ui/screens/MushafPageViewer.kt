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
internal fun MushafPageViewer(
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
    var retryAttempt by remember(page, edition, isDark) { mutableIntStateOf(0) }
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
        retryAttempt = 0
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
                        key(page, edition, isDark, urlIndex, retryAttempt) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(activeUrl)
                                    .memoryCacheKey(if (retryAttempt == 0) activeUrl else "$activeUrl#retry=$retryAttempt")
                                    .diskCacheKey(activeUrl)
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
                                    val isExhausted =
                                        urlIndex >= urls.lastIndex &&
                                            retryAttempt >= MushafImageSources.MAX_RETRY_ATTEMPTS
                                    LaunchedEffect(urlIndex, retryAttempt) {
                                        if (!isExhausted) {
                                            delay(400L * (retryAttempt + 1))
                                            if (retryAttempt < MushafImageSources.MAX_RETRY_ATTEMPTS) {
                                                retryAttempt += 1
                                            } else if (urlIndex < urls.lastIndex) {
                                                urlIndex += 1
                                                retryAttempt = 0
                                            }
                                        }
                                    }
                                    if (isExhausted) {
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
                                            FilledTonalButton(
                                                onClick = {
                                                    urlIndex = 0
                                                    retryAttempt = 0
                                                }
                                            ) {
                                                Text("إعادة المحاولة")
                                            }
                                        }
                                    }
                                }
                            )
                        }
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

