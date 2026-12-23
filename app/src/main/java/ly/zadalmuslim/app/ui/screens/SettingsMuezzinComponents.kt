package ly.zadalmuslim.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerifiedUser
import ly.zadalmuslim.app.data.AdhanDownloadStatus
import ly.zadalmuslim.app.data.MuezzinDownloadState
import ly.zadalmuslim.app.nativealarm.PermissionHelper
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.model.AppThemePreset
import ly.zadalmuslim.app.model.IslamicPatternStyle
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.ui.components.IslamicPatternCanvas
import ly.zadalmuslim.app.viewmodel.NusukUiState

@Composable
internal fun MuezzinOptionRow(
    info: MuezzinDownloadInfo,
    downloadState: MuezzinDownloadState,
    selected: Boolean,
    isPendingDefault: Boolean = false,
    isPlaying: Boolean,
    isLoading: Boolean,
    rowTestTag: String,
    playTestTag: String,
    onSelect: () -> Unit,
    onTogglePreview: () -> Unit,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onOpenLicense: (String) -> Unit
) {
    val isActive = isPlaying || isLoading
    val displayBytes = when {
        downloadState.downloadedBytes > 0L && downloadState.isOfflineReady -> downloadState.downloadedBytes
        info.sizeBytes > 0L -> info.sizeBytes
        else -> 0L
    }
    val sizeText = formatAudioBytes(displayBytes)
    val statusText = when (downloadState.status) {
        AdhanDownloadStatus.DOWNLOADED -> if (info.isDefault) {
            stringResource(R.string.muezzin_status_local_builtin)
        } else {
            stringResource(R.string.muezzin_status_downloaded)
        }
        AdhanDownloadStatus.DOWNLOADING -> stringResource(R.string.muezzin_status_downloading, downloadState.progressPercent)
        AdhanDownloadStatus.QUEUED -> stringResource(R.string.muezzin_status_queued)
        AdhanDownloadStatus.VERIFYING -> stringResource(R.string.muezzin_status_verifying)
        AdhanDownloadStatus.PAUSED -> stringResource(R.string.muezzin_status_paused, downloadState.progressPercent)
        AdhanDownloadStatus.FAILED -> downloadState.errorMessage ?: stringResource(R.string.muezzin_status_failed)
        AdhanDownloadStatus.UNAVAILABLE -> stringResource(R.string.muezzin_status_unavailable)
        AdhanDownloadStatus.NOT_DOWNLOADED -> stringResource(R.string.muezzin_status_not_downloaded)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect)
            .testTag(rowTestTag)
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = info.nameAr,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.muezzin_cd_selected),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (isPendingDefault) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = stringResource(R.string.muezzin_pending_default_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = listOfNotNull(
                                info.originAr.takeIf { it.isNotBlank() },
                                sizeText.takeIf { it.isNotBlank() }
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (downloadState.isOfflineReady) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OfflinePin,
                                        contentDescription = stringResource(R.string.muezzin_cd_offline),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.muezzin_badge_offline),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = when {
                            isLoading -> stringResource(R.string.muezzin_preview_loading)
                            isPlaying -> stringResource(R.string.muezzin_preview_playing)
                            else -> statusText
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            isActive || downloadState.isOfflineReady -> MaterialTheme.colorScheme.primary
                            downloadState.status == AdhanDownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                // Preview button (48dp touch target)
                val isUnavailable = downloadState.status == AdhanDownloadStatus.UNAVAILABLE
                Surface(
                    onClick = onTogglePreview,
                    enabled = !isUnavailable,
                    shape = CircleShape,
                    color = when {
                        isActive -> MaterialTheme.colorScheme.errorContainer
                        isUnavailable -> MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
                        else -> MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            isActive -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                            isUnavailable -> MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                        }
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(playTestTag)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        when {
                            isLoading -> CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            isPlaying -> Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = stringResource(R.string.muezzin_cd_stop_preview, info.nameAr),
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(22.dp)
                            )
                            else -> Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = if (isUnavailable) {
                                    stringResource(R.string.muezzin_cd_preview_unavailable, info.nameAr)
                                } else {
                                    stringResource(R.string.muezzin_cd_preview, info.nameAr)
                                },
                                tint = if (isUnavailable) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            if (downloadState.status == AdhanDownloadStatus.DOWNLOADING ||
                downloadState.status == AdhanDownloadStatus.VERIFYING ||
                downloadState.status == AdhanDownloadStatus.PAUSED
            ) {
                LinearProgressIndicator(
                    progress = { (downloadState.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .testTag("settings_muezzin_progress_${info.id}")
                )
            }

            if (!info.isDefault) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (downloadState.status) {
                        AdhanDownloadStatus.DOWNLOADING,
                        AdhanDownloadStatus.QUEUED -> {
                            FilledTonalButton(
                                onClick = onPause,
                                modifier = Modifier.testTag("settings_muezzin_pause_${info.id}")
                            ) {
                                Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text(stringResource(R.string.muezzin_action_pause))
                            }
                        }
                        AdhanDownloadStatus.FAILED,
                        AdhanDownloadStatus.PAUSED -> {
                            FilledTonalButton(
                                onClick = onRetry,
                                modifier = Modifier.testTag("settings_muezzin_retry_${info.id}")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text(
                                    stringResource(
                                        if (downloadState.status == AdhanDownloadStatus.PAUSED) {
                                            R.string.muezzin_action_resume
                                        } else {
                                            R.string.muezzin_action_retry
                                        }
                                    )
                                )
                            }
                        }
                        AdhanDownloadStatus.NOT_DOWNLOADED -> {
                            FilledTonalButton(
                                onClick = onDownload,
                                modifier = Modifier.testTag("settings_muezzin_download_${info.id}")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text(stringResource(R.string.muezzin_action_download))
                            }
                        }
                        AdhanDownloadStatus.DOWNLOADED -> {
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("settings_muezzin_delete_${info.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.muezzin_cd_delete, info.nameAr),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        AdhanDownloadStatus.VERIFYING,
                        AdhanDownloadStatus.UNAVAILABLE -> Unit
                    }

                    if (info.licenseUrl.isNotBlank()) {
                        TextButton(
                            onClick = { onOpenLicense(info.licenseUrl) },
                            modifier = Modifier.testTag("settings_muezzin_license_${info.id}")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(stringResource(R.string.muezzin_license_btn))
                        }
                    }
                }
            }
        }
    }
}

internal fun formatAudioBytes(bytes: Long): String {
    if (bytes <= 0L) return ""
    return when {
        bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }
}

@Composable
internal fun AdhanLicensesSection(
    muezzins: List<MuezzinDownloadInfo>,
    onOpenUrl: (String) -> Unit
) {
    SettingsSectionCard(title = stringResource(R.string.muezzin_licenses_card_title)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.VerifiedUser,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = stringResource(R.string.muezzin_licenses_card_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        muezzins.forEach { m ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_license_item_${m.id}")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = m.nameAr,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    if (m.license.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.muezzin_license_prefix, m.license),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (m.sourceNote.isNotBlank()) {
                        Text(
                            text = m.sourceNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (m.licenseUrl.isNotBlank()) {
                        TextButton(
                            onClick = { onOpenUrl(m.licenseUrl) },
                            modifier = Modifier.testTag("settings_license_link_${m.id}")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(stringResource(R.string.muezzin_open_source_license))
                        }
                    }
                }
            }
        }
    }
}

