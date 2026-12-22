package ly.zadalmuslim.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.MushafImageSources
import ly.zadalmuslim.app.util.MushafAudioState
import kotlin.math.roundToInt

@Composable
internal fun MushafPageAsyncImage(
    page: Int,
    edition: MushafEdition,
    isDark: Boolean,
    urls: List<String>,
    urlIndex: Int,
    retryAttempt: Int,
    onAdvanceRetry: () -> Unit,
    onResetRetries: () -> Unit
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
    if (activeUrl == null) return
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
                        Text(text = "جارٍ تحميل صفحة $page...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            error = {
                val isExhausted = urlIndex >= urls.lastIndex && retryAttempt >= MushafImageSources.MAX_RETRY_ATTEMPTS
                LaunchedEffect(urlIndex, retryAttempt) {
                    if (!isExhausted) {
                        delay(400L * (retryAttempt + 1))
                        onAdvanceRetry()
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
                        FilledTonalButton(onClick = onResetRetries) {
                            Text("إعادة المحاولة")
                        }
                    }
                }
            }
        )
    }
}

@Composable
internal fun BoxScope.MushafInlineFloatingControls(
    scale: Float,
    activeMinScale: Float,
    maxScale: Float,
    onToggleFullscreen: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomResetToggle: () -> Unit,
    onZoomIn: () -> Unit
) {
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
                onClick = onZoomOut,
                enabled = scale > activeMinScale + 0.01f,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("mushaf_zoom_out_btn")
            ) {
                Icon(Icons.Rounded.ZoomOut, contentDescription = "تصغير صفحة المصحف", modifier = Modifier.size(20.dp))
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onZoomResetToggle)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("mushaf_zoom_reset_btn")
            ) {
                Text(
                    text = "${(scale * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (scale > 1.05f || scale < 0.98f) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = onZoomIn,
                enabled = scale < maxScale - 0.02f,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("mushaf_zoom_in_btn")
            ) {
                Icon(Icons.Rounded.ZoomIn, contentDescription = "تكبير صفحة المصحف", modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
internal fun BoxScope.MushafFullscreenTopHud(
    visible: Boolean,
    page: Int,
    isBookmarked: Boolean,
    onToggleFullscreen: () -> Unit,
    onOpenJumpDialog: () -> Unit,
    onMarkPageRead: () -> Unit,
    onSaveBookmark: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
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
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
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
                    Icon(Icons.Rounded.CheckCircle, contentDescription = "تسجيل قراءة الصفحة", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(
                    onClick = onSaveBookmark,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mushaf_fs_bookmark_btn")
                ) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = "حفظ علامة التلاوة",
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.MushafFullscreenBottomHud(
    visible: Boolean,
    page: Int,
    scale: Float,
    activeMinScale: Float,
    maxScale: Float,
    audioState: MushafAudioState,
    onPageChange: (Int) -> Unit,
    onZoomOut: () -> Unit,
    onZoomResetToggle: () -> Unit,
    onZoomIn: () -> Unit,
    onTogglePageAudio: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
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
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "الصفحة السابقة")
                }
                IconButton(
                    onClick = onZoomOut,
                    enabled = scale > activeMinScale + 0.01f,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mushaf_zoom_out_btn")
                ) {
                    Icon(Icons.Rounded.ZoomOut, contentDescription = "تصغير", modifier = Modifier.size(20.dp))
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onZoomResetToggle)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("mushaf_zoom_reset_btn")
                ) {
                    Text(
                        text = "${(scale * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (scale > 1.05f || scale < 0.98f) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = onZoomIn,
                    enabled = scale < maxScale - 0.02f,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mushaf_zoom_in_btn")
                ) {
                    Icon(Icons.Rounded.ZoomIn, contentDescription = "تكبير", modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = onTogglePageAudio,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mushaf_fs_audio_btn")
                ) {
                    if (audioState.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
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
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "الصفحة التالية")
                }
            }
        }
    }
}

@Composable
internal fun MushafBottomControlsBar(
    page: Int,
    qariName: String,
    audioState: MushafAudioState,
    onPageChange: (Int) -> Unit,
    onOpenJumpDialog: () -> Unit,
    onTogglePageAudio: () -> Unit
) {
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
