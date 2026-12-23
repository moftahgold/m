package ly.zadalmuslim.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material3.FilterChip
import ly.zadalmuslim.app.model.CityPreset
import ly.zadalmuslim.app.ui.components.LocationFailureBanner
import ly.zadalmuslim.app.ui.components.LocationPickerDialog
import ly.zadalmuslim.app.util.QiblaMath
import ly.zadalmuslim.app.viewmodel.NusukUiState
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class QiblaSubTab(val labelAr: String) {
    QIBLA("اتجاه القبلة"),
    MOSQUES("المساجد القريبة")
}

@Composable
fun QiblaScreen(
    state: NusukUiState,
    onRefreshGps: () -> Unit,
    onSelectCity: (CityPreset) -> Unit,
    onSearchLocationQuery: (String) -> Unit,
    onSelectCustomLocation: (nameAr: String, latitude: Double, longitude: Double) -> Unit,
    onOpenNearbyMosquesOnMap: () -> Unit = {},
    onClearSavedLocation: () -> Unit = {},
    onUseSavedLocation: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {}
) {
    var showLocationDialog by remember { mutableStateOf(false) }
    var activeSubTab by remember { mutableStateOf(QiblaSubTab.QIBLA) }

    val heading = state.compassAzimuthDeg ?: 0f
    val dialRotation by animateFloatAsState(
        targetValue = -heading,
        animationSpec = tween(durationMillis = 220),
        label = "compass_dial_rotation"
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val outlineColor = MaterialTheme.colorScheme.outline
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface

    val aligned = state.isQiblaAligned

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp)
            .widthIn(max = 560.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "القبلة والمساجد القريبة",
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            QiblaSubTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeSubTab == tab,
                    onClick = { activeSubTab = tab },
                    label = { Text(tab.labelAr) },
                    modifier = Modifier.testTag("qibla_subtab_${tab.name.lowercase()}")
                )
            }
        }

        if (activeSubTab == QiblaSubTab.MOSQUES) {
            NearbyMosquesSection(
                cityNameAr = state.settings.cityNameAr,
                isFetchingGps = state.isFetchingGps,
                locationFailure = state.locationFailure,
                permissionPermanentlyDenied = state.permissionPermanentlyDenied,
                hasSavedGpsLocation = state.locationState.lastValidLocation != null,
                lastGpsUpdatedAtMillis = state.locationState.lastValidLocation?.updatedAtMillis ?: 0L,
                lastGpsAccuracyMeters = state.locationState.lastValidLocation?.accuracyMeters,
                mapsErrorMessage = state.mapsErrorMessage,
                onOpenNearbyMosquesOnMap = onOpenNearbyMosquesOnMap,
                onRetryGps = onRefreshGps,
                onChooseCityManually = { showLocationDialog = true },
                onOpenAppSettings = onOpenAppSettings,
                onClearSavedLocation = onClearSavedLocation
            )
            return@Column
        }

        val cardinalAr = QiblaMath.cardinalDirectionAr(state.qiblaBearingDeg)
        Surface(
            shape = RoundedCornerShape(50),
            color = if (aligned) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.primaryContainer
            }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (aligned) Icons.Rounded.CheckCircle else Icons.Rounded.Explore,
                    contentDescription = null,
                    tint = if (aligned) Color.White else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = when {
                        !state.hasCompassSensor -> "بوصلة الجهاز غير متوفرة — اتجاه القبلة: $cardinalAr (${state.qiblaBearingDeg.roundToInt()}° من الشمال)"
                        aligned -> "أنت الآن باتجاه القبلة تماماً ($cardinalAr)"
                        else -> "أدر الهاتف أفقياً أو عمودياً نحو $cardinalAr حتى تتطابق الإبرة مع الكعبة"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (aligned) Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.Center
                )
            }
        }

        AnimatedVisibility(visible = state.compassNeedsCalibration && state.hasCompassSensor) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                modifier = Modifier.testTag("qibla_calibration_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "دقة البوصلة منخفضة — حرّك الهاتف على شكل ∞ بعيداً عن المعادن للمعايرة",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        // Animated Compass Dial
        Box(
            modifier = Modifier
                .fillMaxWidth(0.80f)
                .widthIn(max = 300.dp)
                .aspectRatio(1f),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2f * 0.9f
                val center = Offset(size.width / 2f, size.height / 2f)

                // Outer decorative ring
                drawCircle(
                    color = if (aligned) primaryColor else outlineColor,
                    radius = radius,
                    center = center,
                    style = Stroke(width = if (aligned) 8f else 4f)
                )
                drawCircle(
                    color = surfaceVariant.copy(alpha = 0.45f),
                    radius = radius * 0.94f,
                    center = center
                )

                // Rotating dial + Qibla needle (already compensated to True Geographic North)
                rotate(degrees = dialRotation, pivot = center) {
                    // Degree ticks
                    for (deg in 0 until 360 step 15) {
                        val isCardinal = deg % 90 == 0
                        val tickLen = if (isCardinal) 22f else 10f
                        rotate(degrees = deg.toFloat(), pivot = center) {
                            drawLine(
                                color = if (deg == 0) Color(0xFFDC2626) else onSurface.copy(alpha = 0.45f),
                                start = Offset(center.x, center.y - radius + 8f),
                                end = Offset(center.x, center.y - radius + 8f + tickLen),
                                strokeWidth = if (isCardinal) 5f else 2.5f,
                                cap = StrokeCap.Round
                            )
                        }
                    }

                    // Qibla needle pointing to qiblaBearingDeg relative to North
                    rotate(degrees = state.qiblaBearingDeg.toFloat(), pivot = center) {
                        val tipY = center.y - radius * 0.78f
                        val arrowPath = Path().apply {
                            moveTo(center.x, tipY)
                            lineTo(center.x - 20f, center.y - 10f)
                            lineTo(center.x + 20f, center.y - 10f)
                            close()
                        }
                        drawPath(
                            path = arrowPath,
                            color = if (aligned) primaryColor else secondaryColor
                        )
                        // Kaaba square marker at tip
                        drawRect(
                            color = Color(0xFF111827),
                            topLeft = Offset(center.x - 14f, tipY - 24f),
                            size = androidx.compose.ui.geometry.Size(28f, 28f)
                        )
                        drawLine(
                            color = Color(0xFFFBBF24),
                            start = Offset(center.x - 14f, tipY - 16f),
                            end = Offset(center.x + 14f, tipY - 16f),
                            strokeWidth = 3f
                        )
                    }
                }

                // Center pivot dot
                drawCircle(
                    color = primaryColor,
                    radius = 12f,
                    center = center
                )
            }
        }

        // Bento Info Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "زاوية القبلة",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${state.qiblaBearingDeg.roundToInt()}°",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    val declAbs = abs(state.magneticDeclinationDeg).roundToInt()
                    val declText = if (declAbs > 0) {
                        val dir = if (state.magneticDeclinationDeg >= 0f) "شرقاً" else "غرباً"
                        "$cardinalAr • تصحيح $declAbs° $dir"
                    } else {
                        "$cardinalAr من الشمال الحقيقي"
                    }
                    Text(
                        text = declText,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "المسافة للكعبة",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${state.distanceToKaabaKm.roundToInt()} كم",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = state.settings.cityNameAr,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        FilledTonalButton(
            onClick = onRefreshGps,
            enabled = !state.isFetchingGps,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("qibla_refresh_gps_btn"),
            shape = RoundedCornerShape(16.dp)
        ) {
            if (state.isFetchingGps) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text("جارٍ تحديد الموقع...")
            } else {
                Icon(Icons.Rounded.MyLocation, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text("تحديث الموقع لحساب أدق اتجاه")
            }
        }

        OutlinedButton(
            onClick = { showLocationDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("qibla_pick_location_btn"),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Rounded.TravelExplore, contentDescription = null)
            Spacer(modifier = Modifier.size(8.dp))
            Text("استخدام المدينة المختارة أو بحث يدوي")
        }

        if (state.locationState.lastValidLocation != null && !state.settings.isGpsActive) {
            OutlinedButton(
                onClick = onUseSavedLocation,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("qibla_use_saved_location_btn"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Rounded.MyLocation, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text("استخدام آخر موقع محفوظ")
            }
        }

        if (state.locationFailure != null) {
            LocationFailureBanner(
                failure = state.locationFailure,
                permissionPermanentlyDenied = state.permissionPermanentlyDenied,
                onChooseCityManually = { showLocationDialog = true },
                onOpenAppSettings = onOpenAppSettings,
                onRetryGps = onRefreshGps
            )
        } else {
            AnimatedVisibility(visible = !state.gpsStatusMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = state.gpsStatusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (showLocationDialog) {
        LocationPickerDialog(
            state = state,
            onDismiss = { showLocationDialog = false },
            onRequestGps = onRefreshGps,
            onSelectCity = onSelectCity,
            onSearchQueryChange = onSearchLocationQuery,
            onSelectCustomLocation = onSelectCustomLocation
        )
    }
}
