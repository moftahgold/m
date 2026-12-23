package ly.zadalmuslim.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ly.zadalmuslim.app.R
import ly.zadalmuslim.app.viewmodel.LocationFailure

@Composable
fun LocationFailureBanner(
    failure: LocationFailure,
    permissionPermanentlyDenied: Boolean,
    onChooseCityManually: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRetryGps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val messageRes = when (failure) {
        LocationFailure.PERMISSION_PERMANENTLY_DENIED -> R.string.location_failure_permission_permanent
        LocationFailure.PERMISSION_DENIED -> if (permissionPermanentlyDenied) {
            R.string.location_failure_permission_permanent
        } else {
            R.string.location_failure_permission_denied
        }
        LocationFailure.SERVICE_OFF -> R.string.location_failure_service_off
        LocationFailure.TIMEOUT -> R.string.location_failure_timeout
        LocationFailure.NO_FIX -> R.string.location_failure_no_fix
    }
    val icon = when (failure) {
        LocationFailure.SERVICE_OFF -> Icons.Rounded.LocationOff
        else -> Icons.Rounded.WarningAmber
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("location_failure_banner_${failure.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = stringResource(messageRes),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(messageRes),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (failure == LocationFailure.PERMISSION_PERMANENTLY_DENIED ||
                    (failure == LocationFailure.PERMISSION_DENIED && permissionPermanentlyDenied)
                ) {
                    FilledTonalButton(
                        onClick = onOpenAppSettings,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("location_open_app_settings_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.location_action_open_app_settings))
                    }
                } else if (failure == LocationFailure.SERVICE_OFF) {
                    FilledTonalButton(
                        onClick = onRetryGps,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("location_turn_on_gps_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.location_action_turn_on_gps))
                    }
                }

                OutlinedButton(
                    onClick = onChooseCityManually,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("location_choose_city_fallback_btn"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.TravelExplore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(stringResource(R.string.location_action_choose_city))
                }
            }
        }
    }
}

@Composable
fun LocationServiceOffDialog(
    onOpenLocationSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.location_service_dialog_title),
                modifier = Modifier.testTag("location_service_dialog_title")
            )
        },
        text = {
            Text(text = stringResource(R.string.location_service_dialog_body))
        },
        confirmButton = {
            Button(
                onClick = onOpenLocationSettings,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("location_service_dialog_open_settings_btn")
            ) {
                Text(stringResource(R.string.location_service_dialog_open_settings))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("location_service_dialog_cancel_btn")
            ) {
                Text(stringResource(R.string.location_service_dialog_cancel))
            }
        }
    )
}
