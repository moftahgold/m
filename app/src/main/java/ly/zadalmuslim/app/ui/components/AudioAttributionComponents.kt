package ly.zadalmuslim.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.data.NusukSettingsSnapshot
import ly.zadalmuslim.app.model.MuezzinDownloadInfo

@Composable
fun AdhanAudioStreamSelectorCard(
    selectedStream: String,
    onSelectStream: (String) -> Unit,
    onOpenAttribution: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_audio_stream_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                text = stringResource(R.string.settings_audio_stream_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedStream != NusukSettingsSnapshot.AUDIO_STREAM_MUSIC,
                    onClick = { onSelectStream(NusukSettingsSnapshot.AUDIO_STREAM_ALARM) },
                    label = { Text(stringResource(R.string.settings_audio_stream_alarm)) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("settings_stream_alarm_chip")
                )
                FilterChip(
                    selected = selectedStream == NusukSettingsSnapshot.AUDIO_STREAM_MUSIC,
                    onClick = { onSelectStream(NusukSettingsSnapshot.AUDIO_STREAM_MUSIC) },
                    label = { Text(stringResource(R.string.settings_audio_stream_music)) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("settings_stream_music_chip")
                )
            }
            OutlinedButton(
                onClick = onOpenAttribution,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_open_audio_attribution_btn"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(stringResource(R.string.settings_audio_attribution_btn))
            }
        }
    }
}

@Composable
fun AudioAttributionDialog(
    muezzins: List<MuezzinDownloadInfo>,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.audio_attribution_title),
                modifier = Modifier.testTag("audio_attribution_dialog_title")
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.audio_attribution_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.audio_attribution_bundled_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                HorizontalDivider()
                muezzins.forEach { m ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                            TextButton(onClick = { onOpenUrl(m.licenseUrl) }) {
                                Text(stringResource(R.string.muezzin_open_source_license))
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("audio_attribution_close_btn")
            ) {
                Text(stringResource(R.string.audio_attribution_close))
            }
        }
    )
}
