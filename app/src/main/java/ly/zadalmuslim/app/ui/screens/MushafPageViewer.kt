package ly.zadalmuslim.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.MushafImageSources
import ly.zadalmuslim.app.util.MushafAudioState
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
    return Offset(x = offset.x.coerceIn(-maxX, maxX), y = offset.y.coerceIn(-maxY, maxY))
}

@Composable
internal fun MushafPageViewer(
    page: Int,
    edition: MushafEdition,
    isDark: Boolean,
    isFullscreen: Boolean,
    isBookmarked: Boolean,
    qariName: String,
    audioState: MushafAudioState,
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
            Animatable(0f).animateTo(1f, spring(stiffness = Spring.StiffnessMediumLow)) {
                scale = startScale + (safeScale - startScale) * value
                offset = Offset(
                    x = startOffset.x + (clampedTargetOffset.x - startOffset.x) * value,
                    y = startOffset.y + (clampedTargetOffset.y - startOffset.y) * value
                )
            }
        }
    }

    val toggleZoomReset: () -> Unit = {
        if (scale > 1.05f || scale < 0.98f) animateZoomTo(MUSHAF_MIN_SCALE, Offset.Zero)
        else animateZoomTo(1.5f, Offset.Zero)
    }

    val paperBg = if (isDark) Color(0xFF0E1411) else Color(0xFFFFFBF2)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 0.dp else 8.dp)
    ) {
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
                            onTap = { if (currentIsFullscreen) showFullscreenHud = !showFullscreenHud },
                            onDoubleTap = { tapOffset ->
                                if (scale > 1.05f) {
                                    animateZoomTo(MUSHAF_MIN_SCALE, Offset.Zero)
                                } else {
                                    val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                                    animateZoomTo(2.2f, (center - tapOffset) * (2.2f - 1f))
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
                                    val newScale = (scale * event.calculateZoom()).coerceIn(currentMinScale, MUSHAF_MAX_SCALE)
                                    val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    val centroidOffset = if (centroid != Offset.Unspecified) centroid - center else Offset.Zero
                                    val scaleRatio = if (scale > 0f) newScale / scale else 1f
                                    offset = clampMushafOffset(
                                        (offset - centroidOffset) * scaleRatio + centroidOffset + event.calculatePan(),
                                        newScale,
                                        containerSize
                                    )
                                    scale = newScale
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else if (pressedCount == 1 && !isPinching) {
                                    val pan = event.calculatePan()
                                    if (scale > 1.03f) {
                                        zoomAnimJob?.cancel()
                                        if (pan != Offset.Zero) {
                                            offset = clampMushafOffset(offset + pan, scale, containerSize)
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }
                                    } else {
                                        dragAccumX += pan.x
                                    }
                                }
                            } while (event.changes.any { it.pressed })

                            if (!isPinching && scale <= 1.03f) {
                                if (dragAccumX > 90f && page < 604) onPageChange(page + 1)
                                else if (dragAccumX < -90f && page > 1) onPageChange(page - 1)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (isFullscreen) Modifier.displayCutoutPadding().padding(horizontal = 12.dp, vertical = 14.dp)
                            else Modifier.padding(6.dp)
                        )
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                    contentAlignment = Alignment.Center
                ) {
                    MushafPageAsyncImage(
                        page = page,
                        edition = edition,
                        isDark = isDark,
                        urls = urls,
                        urlIndex = urlIndex,
                        retryAttempt = retryAttempt,
                        onAdvanceRetry = {
                            if (retryAttempt < MushafImageSources.MAX_RETRY_ATTEMPTS) retryAttempt += 1
                            else if (urlIndex < urls.lastIndex) {
                                urlIndex += 1
                                retryAttempt = 0
                            }
                        },
                        onResetRetries = {
                            urlIndex = 0
                            retryAttempt = 0
                        }
                    )
                }

                if (!isFullscreen) {
                    MushafInlineFloatingControls(
                        scale = scale,
                        activeMinScale = activeMinScale,
                        maxScale = MUSHAF_MAX_SCALE,
                        onToggleFullscreen = onToggleFullscreen,
                        onZoomOut = { animateZoomTo(nextZoomOutScale(scale, activeMinScale)) },
                        onZoomResetToggle = toggleZoomReset,
                        onZoomIn = { animateZoomTo(nextZoomInScale(scale)) }
                    )
                } else {
                    MushafFullscreenTopHud(
                        visible = showFullscreenHud,
                        page = page,
                        isBookmarked = isBookmarked,
                        onToggleFullscreen = onToggleFullscreen,
                        onOpenJumpDialog = onOpenJumpDialog,
                        onMarkPageRead = onMarkPageRead,
                        onSaveBookmark = onSaveBookmark
                    )
                    MushafFullscreenBottomHud(
                        visible = showFullscreenHud,
                        page = page,
                        scale = scale,
                        activeMinScale = activeMinScale,
                        maxScale = MUSHAF_MAX_SCALE,
                        audioState = audioState,
                        onPageChange = onPageChange,
                        onZoomOut = { animateZoomTo(nextZoomOutScale(scale, activeMinScale)) },
                        onZoomResetToggle = toggleZoomReset,
                        onZoomIn = { animateZoomTo(nextZoomInScale(scale)) },
                        onTogglePageAudio = onTogglePageAudio
                    )
                }
            }
        }

        if (!isFullscreen) {
            MushafBottomControlsBar(
                page = page,
                qariName = qariName,
                audioState = audioState,
                onPageChange = onPageChange,
                onOpenJumpDialog = onOpenJumpDialog,
                onTogglePageAudio = onTogglePageAudio
            )
        }
    }
}
