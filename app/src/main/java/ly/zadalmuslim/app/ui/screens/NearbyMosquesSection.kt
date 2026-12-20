package ly.zadalmuslim.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ly.zadalmuslim.app.data.mosque.MosqueEntity
import ly.zadalmuslim.app.data.mosque.MosqueNavigationHelper
import ly.zadalmuslim.app.data.mosque.MosqueSearchResult
import ly.zadalmuslim.app.data.mosque.MosqueSearchStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val MOSQUE_RADIUS_OPTIONS = listOf(500, 1000, 3000, 5000, 10000, 15000)

@Composable
internal fun NearbyMosquesSection(
    result: MosqueSearchResult,
    cityNameAr: String,
    hasSavedGpsLocation: Boolean,
    lastGpsUpdatedAtMillis: Long,
    lastGpsAccuracyMeters: Float?,
    onSelectRadius: (Int) -> Unit,
    onRefresh: (forceRefresh: Boolean) -> Unit,
    onClearSavedLocation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showPrivacyDetails by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Radius & Refresh Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "المساجد القريبة من: $cityNameAr",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "المصدر: ${result.sourceName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = { onRefresh(true) },
                        enabled = result.status != MosqueSearchStatus.LOADING,
                        modifier = Modifier.testTag("mosques_refresh_btn")
                    ) {
                        if (result.status == MosqueSearchStatus.LOADING) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("تحديث")
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(MOSQUE_RADIUS_OPTIONS, key = { it }) { radius ->
                        val label = if (radius < 1000) "$radius م" else "${radius / 1000} كم"
                        FilterChip(
                            selected = result.radiusMeters == radius,
                            onClick = { onSelectRadius(radius) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("mosques_radius_chip_$radius")
                        )
                    }
                }

                // Clear status message + updated timestamp
                val statusContainerColor = when (result.status) {
                    MosqueSearchStatus.NO_INTERNET,
                    MosqueSearchStatus.STALE_CACHE,
                    MosqueSearchStatus.LOCATION_DENIED,
                    MosqueSearchStatus.ERROR -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                }
                val statusContentColor = when (result.status) {
                    MosqueSearchStatus.NO_INTERNET,
                    MosqueSearchStatus.STALE_CACHE,
                    MosqueSearchStatus.LOCATION_DENIED,
                    MosqueSearchStatus.ERROR -> MaterialTheme.colorScheme.onErrorContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusContainerColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mosques_status_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when (result.status) {
                                MosqueSearchStatus.NO_INTERNET,
                                MosqueSearchStatus.STALE_CACHE,
                                MosqueSearchStatus.LOCATION_DENIED,
                                MosqueSearchStatus.ERROR -> Icons.Rounded.WarningAmber
                                else -> Icons.Rounded.Info
                            },
                            contentDescription = null,
                            tint = statusContentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (result.status) {
                                    MosqueSearchStatus.IDLE -> "اضغط «تحديث» للبحث عن المساجد القريبة ضمن النطاق المحدد."
                                    MosqueSearchStatus.LOADING -> "جارٍ البحث عن المساجد القريبة..."
                                    else -> result.messageAr ?: "اكتمل تحديث المساجد القريبة."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = statusContentColor
                            )
                            if (result.updatedAtMillis > 0L) {
                                val formatted = formatTimestampAr(result.updatedAtMillis)
                                Text(
                                    text = "آخر تحديث: $formatted${if (result.isFromCache) " (محفوظ محليًا)" else ""}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = statusContentColor.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }

                if (result.centerLatitude != 0.0 || result.centerLongitude != 0.0) {
                    OutlinedButton(
                        onClick = {
                            MosqueNavigationHelper.openNearbyMosquesInGoogleMaps(
                                context,
                                result.centerLatitude,
                                result.centerLongitude
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mosques_open_google_maps_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Directions,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("عرض المساجد في خرائط Google")
                    }
                }
            }
        }

        // Mosque cards list (external Maps navigation, zero Maps SDK billing!)
        result.mosques.forEach { mosque ->
            MosqueItemCard(
                mosque = mosque,
                onOpenDirections = { MosqueNavigationHelper.openMosqueDirections(context, mosque) },
                onCallPhone = {
                    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${mosque.phone}"))
                    runCatching { context.startActivity(intent) }
                },
                onOpenWebsite = {
                    if (mosque.website.startsWith("https://", ignoreCase = true)) {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(mosque.website)))
                        }
                    }
                }
            )
        }

        // Location Privacy Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("location_privacy_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "خصوصية الموقع الجغرافي",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    TextButton(
                        onClick = { showPrivacyDetails = !showPrivacyDetails },
                        modifier = Modifier.testTag("location_privacy_toggle_btn")
                    ) {
                        Text(if (showPrivacyDetails) "إخفاء" else "التفاصيل")
                    }
                }

                if (hasSavedGpsLocation && lastGpsUpdatedAtMillis > 0L) {
                    val accText = lastGpsAccuracyMeters?.let { " • الدقة: ±${it.roundToInt()} م" }.orEmpty()
                    Text(
                        text = "آخر موقع محفوظ: ${formatTimestampAr(lastGpsUpdatedAtMillis)}$accText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AnimatedVisibility(visible = showPrivacyDetails) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "• يُطلب الموقع فقط عند ضغطك على «تحديد موقعي» أو البحث عن المساجد القريبة، ولا يُستخدم في الخلفية أبدًا.\n" +
                                "• يُحفظ آخر موقع محليًا على هاتفك داخل مساحة التطبيق الخاصة دون تضمينه في النسخ الاحتياطي، ولا يُسجّل في سجلات الإصدار.\n" +
                                "• عند البحث عن المساجد أو المدن تُرسل الإحداثيات فقط لمزود OpenStreetMap المفتوح عبر HTTPS.\n" +
                                "• يمكنك استخدام التطبيق والقبلة والأذان والمصحف بالكامل بدون إذن الموقع عبر اختيار المدينة يدويًا.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (hasSavedGpsLocation) {
                            Spacer(modifier = Modifier.height(2.dp))
                            OutlinedButton(
                                onClick = onClearSavedLocation,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier.testTag("location_clear_saved_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("حذف الموقع المحفوظ من الهاتف")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MosqueItemCard(
    mosque: MosqueEntity,
    onOpenDirections: () -> Unit,
    onCallPhone: () -> Unit,
    onOpenWebsite: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mosque_item_${mosque.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mosque,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = mosque.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (mosque.address.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = mosque.address,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = String.format(Locale.US, "الإحداثيات: %.4f, %.4f", mosque.latitude, mosque.longitude),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            modifier = Modifier.testTag("mosque_coords_${mosque.id}")
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = formatDistanceAr(mosque.distanceMeters),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onOpenDirections,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("mosque_directions_btn_${mosque.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Directions,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("فتح في الخرائط")
                }
                if (mosque.phone.isNotBlank()) {
                    OutlinedButton(
                        onClick = onCallPhone,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("mosque_phone_btn_${mosque.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Phone,
                            contentDescription = "اتصال بالمسجد",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (mosque.website.isNotBlank()) {
                    OutlinedButton(
                        onClick = onOpenWebsite,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("mosque_website_btn_${mosque.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = "موقع المسجد",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

internal fun formatDistanceAr(meters: Double): String {
    if (meters < 1000.0) return "${meters.roundToInt()} م"
    return String.format(Locale.US, "%.1f كم", meters / 1000.0)
}

internal fun formatTimestampAr(millis: Long): String =
    SimpleDateFormat("d/M HH:mm", Locale.US).format(Date(millis))
