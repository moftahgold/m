package ly.zadalmuslim.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.ui.theme.AmiriFontFamily
import ly.zadalmuslim.app.viewmodel.NusukUiState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

private val TASBIH_TARGET_PRESETS = listOf(33, 99, 100, 500, 1000, 0)

@Composable
fun TasbihScreen(
    state: NusukUiState,
    onBack: () -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onResetCurrent: () -> Unit,
    onResetTotal: () -> Unit,
    onSelectPhrase: (String) -> Unit,
    onSelectTarget: (Int) -> Unit,
    onToggleVibrateOnTap: (Boolean) -> Unit,
    onToggleVibrateOnTarget: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 620.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("tasbih_back_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "رجوع",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    text = "المسبحة الإلكترونية",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                )
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = if (state.settings.tasbihVibrateOnTarget) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                onClick = { onToggleVibrateOnTarget(!state.settings.tasbihVibrateOnTarget) },
                modifier = Modifier
                    .height(42.dp)
                    .testTag("tasbih_header_vibrate_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Vibration,
                        contentDescription = "تنبيه الاهتزاز عند الهدف",
                        tint = if (state.settings.tasbihVibrateOnTarget) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (state.settings.tasbihVibrateOnTarget) "تنبيه الهدف" else "صامت",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        TasbihDashboard(
            state = state,
            onIncrement = onIncrement,
            onDecrement = onDecrement,
            onResetCurrent = onResetCurrent,
            onResetTotal = onResetTotal,
            onSelectPhrase = onSelectPhrase,
            onSelectTarget = onSelectTarget,
            onToggleVibrateOnTap = onToggleVibrateOnTap,
            onToggleVibrateOnTarget = onToggleVibrateOnTarget,
            bottomPadding = 24.dp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun TasbihDashboard(
    state: NusukUiState,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onResetCurrent: () -> Unit,
    onResetTotal: () -> Unit,
    onSelectPhrase: (String) -> Unit,
    onSelectTarget: (Int) -> Unit,
    onToggleVibrateOnTap: (Boolean) -> Unit,
    onToggleVibrateOnTarget: (Boolean) -> Unit,
    bottomPadding: Dp = 112.dp,
    modifier: Modifier = Modifier
) {
    val settings = state.settings
    val target = settings.tasbihTargetCount
    val count = settings.tasbihCount
    val totalCount = settings.tasbihTotalCount
    val cycles = settings.tasbihCyclesCount
    val isTargetReached = target > 0 && count == target

    var showCustomTargetDialog by remember { mutableStateOf(false) }
    var showCustomPhraseDialog by remember { mutableStateOf(false) }
    var showResetTotalConfirm by remember { mutableStateOf(false) }

    val rawProgress = if (target > 0) (count.toFloat() / target.toFloat()).coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "tasbih_ring_progress"
    )

    var beadStep by remember { mutableIntStateOf(0) }
    var prevTotalForBeads by remember { mutableStateOf(totalCount) }
    LaunchedEffect(totalCount) {
        if (totalCount != prevTotalForBeads) {
            if (totalCount == 0L) {
                beadStep = 0
            } else {
                val delta = (totalCount - prevTotalForBeads).coerceIn(-33L, 33L).toInt()
                beadStep += delta
            }
            prevTotalForBeads = totalCount
        }
    }
    val animatedBeadStep by animateFloatAsState(
        targetValue = beadStep.toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "tasbih_bead_step"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "tasbih_tap_scale"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = bottomPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Grand Total + Completed Rounds Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier
                    .weight(1.2f)
                    .testTag("tasbih_total_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "العداد الإجمالي",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                        Text(
                            text = "$totalCount",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { showResetTotalConfirm = true },
                        enabled = totalCount > 0L,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("tasbih_reset_total_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "تصفير العداد الإجمالي",
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = if (totalCount > 0L) 0.8f else 0.3f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
                modifier = Modifier
                    .weight(1f)
                    .testTag("tasbih_cycles_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                MaterialTheme.colorScheme.secondaryContainer,
                                RoundedCornerShape(10.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Repeat,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "الدورات",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "$cycles",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                }
            }
        }

        // Target Count Chips (33 / 99 / 100 / 500 / 1000 / Free / Custom)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Flag,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "العدد المستهدف للتنبيه الاهتزازي:",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(TASBIH_TARGET_PRESETS) { _, presetTarget ->
                    val selected = target == presetTarget
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectTarget(presetTarget) },
                        label = {
                            Text(
                                text = if (presetTarget == 0) "مفتوح" else "$presetTarget",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        },
                        leadingIcon = if (presetTarget == 0) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.AllInclusive,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("tasbih_target_chip_$presetTarget")
                    )
                }

                item {
                    val isCustom = target !in TASBIH_TARGET_PRESETS
                    FilterChip(
                        selected = isCustom,
                        onClick = { showCustomTargetDialog = true },
                        label = {
                            Text(
                                text = if (isCustom) "مخصص ($target)" else "مخصص",
                                style = MaterialTheme.typography.labelLarge
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("tasbih_custom_target_btn")
                    )
                }
            }
        }

        // Phrase Carousel
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(NusukCatalog.tasbihPhrases) { idx, p ->
                FilterChip(
                    selected = settings.tasbihPhrase == p,
                    onClick = { onSelectPhrase(p) },
                    label = { Text(p, style = MaterialTheme.typography.bodySmall) },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("tasbih_phrase_chip_$idx")
                )
            }
            item {
                val isCustomPhrase = settings.tasbihPhrase !in NusukCatalog.tasbihPhrases
                FilterChip(
                    selected = isCustomPhrase,
                    onClick = { showCustomPhraseDialog = true },
                    label = { Text("ذكر مخصص", style = MaterialTheme.typography.bodySmall) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("tasbih_custom_phrase_btn")
                )
            }
        }

        // Active Dhikr Phrase
        Text(
            text = settings.tasbihPhrase,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontFamily = AmiriFontFamily,
                fontWeight = FontWeight.Bold
            ),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        // Target Reached Celebration Pill
        AnimatedVisibility(
            visible = isTargetReached,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "ما شاء الله! أتممت الهدف ($target) — اضغط لبدء دورة جديدة",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // Modern 3D Misbaha Bead Necklace + Tactile Center Medallion
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(304.dp)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onIncrement
                )
        ) {
            val primaryColor = MaterialTheme.colorScheme.primary
            val secondaryColor = MaterialTheme.colorScheme.secondary
            val surfaceVariantColor = MaterialTheme.colorScheme.surfaceVariant
            val outlineColor = MaterialTheme.colorScheme.outline
            val cordColor = lerp(outlineColor, secondaryColor, 0.45f).copy(alpha = 0.65f)

            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f + 4.dp.toPx()
                val ringRadius = (size.minDimension / 2f) - 26.dp.toPx()

                // Ambient halo behind bead necklace
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            (if (isTargetReached) secondaryColor else primaryColor).copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = ringRadius + 18.dp.toPx()
                    ),
                    radius = ringRadius + 18.dp.toPx(),
                    center = Offset(cx, cy)
                )

                // Braided Misbaha cord
                drawCircle(
                    color = cordColor,
                    radius = ringRadius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.2.dp.toPx())
                )

                // Fine inner progress track arc for exact target visualization
                val innerArcRadius = ringRadius - 15.dp.toPx()
                drawCircle(
                    color = outlineColor.copy(alpha = 0.15f),
                    radius = innerArcRadius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5.dp.toPx())
                )
                if (target > 0 && animatedProgress > 0f) {
                    drawArc(
                        color = if (isTargetReached) secondaryColor else primaryColor.copy(alpha = 0.85f),
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        topLeft = Offset(cx - innerArcRadius, cy - innerArcRadius),
                        size = Size(innerArcRadius * 2f, innerArcRadius * 2f),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // 33 3D-shaded prayer beads gliding continuously around the cord
                val totalBeads = 33
                val crownGapDeg = 24f
                val startDeg = -90f + crownGapDeg / 2f
                val sweepDeg = 360f - crownGapDeg
                val baseStep = floor(animatedBeadStep).toInt()
                val frac = animatedBeadStep - baseStep
                val litBeadThreshold = if (target > 0) animatedProgress * totalBeads else 0f

                for (slot in 0 until totalBeads) {
                    val t = (slot + frac) / totalBeads.toFloat()
                    val angleDeg = startDeg + t * sweepDeg
                    val rad = angleDeg * (PI / 180.0)
                    val bx = cx + ringRadius * cos(rad).toFloat()
                    val by = cy + ringRadius * sin(rad).toFloat()

                    val crownEdgeFade = when {
                        t < 0.04f -> (t / 0.04f).coerceIn(0.15f, 1f)
                        t > 0.96f -> ((1f - t) / 0.04f).coerceIn(0.15f, 1f)
                        else -> 1f
                    }

                    val logicalBeadId = slot - baseStep
                    val mod11 = ((logicalBeadId % 11) + 11) % 11
                    val isDividerBead = mod11 == 0
                    val isLit = if (target > 0) {
                        isTargetReached || slot < litBeadThreshold
                    } else {
                        ((logicalBeadId % 3 + 3) % 3) == 0 || slot == 0
                    }

                    val baseRadius = if (isDividerBead) 8.2.dp.toPx() else 6.6.dp.toPx()
                    val beadR = baseRadius * (0.72f + 0.28f * crownEdgeFade)

                    val bodyColor = when {
                        isTargetReached -> lerp(secondaryColor, Color(0xFFFFD54F), 0.25f)
                        isDividerBead -> secondaryColor
                        isLit -> primaryColor
                        else -> lerp(surfaceVariantColor, outlineColor, 0.32f)
                    }
                    val deepColor = when {
                        isTargetReached || isDividerBead -> lerp(bodyColor, Color.Black, 0.35f)
                        isLit -> lerp(primaryColor, Color.Black, 0.40f)
                        else -> lerp(bodyColor, Color.Black, 0.25f)
                    }
                    val highlightColor = lerp(bodyColor, Color.White, if (isLit || isDividerBead) 0.78f else 0.55f)

                    // Drop shadow
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.18f * crownEdgeFade),
                        radius = beadR * 1.04f,
                        center = Offset(bx, by + 1.8.dp.toPx())
                    )

                    // Subtle golden/primary rim glow on active/divider beads
                    if ((isLit || isDividerBead) && crownEdgeFade > 0.5f) {
                        drawCircle(
                            color = bodyColor.copy(alpha = 0.28f * crownEdgeFade),
                            radius = beadR * 1.32f,
                            center = Offset(bx, by)
                        )
                    }

                    // 3D glossy spherical shading
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                highlightColor.copy(alpha = crownEdgeFade),
                                bodyColor.copy(alpha = crownEdgeFade),
                                deepColor.copy(alpha = crownEdgeFade)
                            ),
                            center = Offset(bx - beadR * 0.32f, by - beadR * 0.32f),
                            radius = beadR * 1.45f
                        ),
                        radius = beadR,
                        center = Offset(bx, by)
                    )

                    // Crisp specular catchlight
                    drawCircle(
                        color = Color.White.copy(alpha = (if (isLit || isDividerBead) 0.72f else 0.45f) * crownEdgeFade),
                        radius = beadR * 0.24f,
                        center = Offset(bx - beadR * 0.34f, by - beadR * 0.34f)
                    )
                }

                // Top "الشاهد" (Imam Crown Bead) + Braided Tassel ("الكركوشة")
                val imamCenterY = cy - ringRadius
                val swayX = sin(frac * PI).toFloat() * 3.dp.toPx()

                // Gold tassel strands extending upward from Imam crown
                for (strand in -1..1) {
                    drawLine(
                        color = secondaryColor.copy(alpha = 0.85f),
                        start = Offset(cx + strand * 1.8.dp.toPx(), imamCenterY - 9.dp.toPx()),
                        end = Offset(cx + strand * 3.8.dp.toPx() + swayX, imamCenterY - 22.dp.toPx()),
                        strokeWidth = 1.7.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
                // Gold finial ring cap above Imam bead
                drawCircle(
                    color = secondaryColor,
                    radius = 3.2.dp.toPx(),
                    center = Offset(cx, imamCenterY - 10.dp.toPx())
                )
                // Imam elongated crown bead
                val imamW = 14.dp.toPx()
                val imamH = 19.dp.toPx()
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            lerp(secondaryColor, Color.White, 0.5f),
                            secondaryColor,
                            lerp(primaryColor, Color.Black, 0.25f)
                        ),
                        start = Offset(cx - imamW / 2f, imamCenterY - imamH / 2f),
                        end = Offset(cx + imamW / 2f, imamCenterY + imamH / 2f)
                    ),
                    topLeft = Offset(cx - imamW / 2f, imamCenterY - imamH / 2f),
                    size = Size(imamW, imamH),
                    cornerRadius = CornerRadius(imamW / 2f, imamW / 2f)
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.55f),
                    topLeft = Offset(cx - imamW * 0.22f, imamCenterY - imamH * 0.30f),
                    size = Size(imamW * 0.22f, imamH * 0.45f),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }

            // Center Polished Medallion Button
            Surface(
                shape = CircleShape,
                color = Color.Transparent,
                shadowElevation = if (isPressed) 2.dp else 8.dp,
                border = BorderStroke(
                    width = 2.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.85f),
                            Color.White.copy(alpha = 0.45f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        )
                    )
                ),
                modifier = Modifier
                    .size(188.dp)
                    .graphicsLayer {
                        scaleX = buttonScale
                        scaleY = buttonScale
                    }
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onIncrement
                    )
                    .testTag("tasbih_tap_circle")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = if (isTargetReached) {
                                    listOf(
                                        MaterialTheme.colorScheme.secondary,
                                        MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    listOf(
                                        lerp(MaterialTheme.colorScheme.primary, Color.White, 0.14f),
                                        MaterialTheme.colorScheme.primary,
                                        lerp(MaterialTheme.colorScheme.primary, Color.Black, 0.22f)
                                    )
                                }
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    // Subtle inner ornamental ring
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.22f),
                            radius = (size.minDimension / 2f) - 10.dp.toPx(),
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "$count",
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = 50.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = Color.White
                        )
                        Text(
                            text = if (target > 0) "من $target" else "مفتوح",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = Color.White.copy(alpha = 0.90f)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = "اضغط للتسبيح",
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "اضغط للتسبيح",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                    }
                }
            }
        }

        // Undo & Reset Current Session Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onDecrement,
                enabled = count > 0,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("tasbih_undo_btn"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("تراجع (-1)")
            }

            OutlinedButton(
                onClick = onResetCurrent,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("tasbih_reset_btn"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("تصفير الجلسة")
            }
        }

        // Haptic / Vibration Preferences Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TasbihHapticToggleCard(
                title = "اهتزاز كل تسبيحة",
                enabled = settings.tasbihVibrateOnTap,
                icon = Icons.Rounded.TouchApp,
                testTag = "tasbih_vibrate_tap_chip",
                onClick = { onToggleVibrateOnTap(!settings.tasbihVibrateOnTap) },
                modifier = Modifier.weight(1f)
            )

            TasbihHapticToggleCard(
                title = "اهتزاز عند الهدف",
                enabled = settings.tasbihVibrateOnTarget,
                icon = Icons.Rounded.Vibration,
                testTag = "tasbih_vibrate_target_chip",
                onClick = { onToggleVibrateOnTarget(!settings.tasbihVibrateOnTarget) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showCustomTargetDialog) {
        var inputTarget by remember { mutableStateOf(if (target > 0) target.toString() else "100") }
        AlertDialog(
            onDismissRequest = { showCustomTargetDialog = false },
            title = { Text("تحديد عدد مستهدف مخصص") },
            text = {
                OutlinedTextField(
                    value = inputTarget,
                    onValueChange = { inputTarget = it.filter { ch -> ch.isDigit() }.take(5) },
                    label = { Text("العدد المستهدف (مثال: 33 أو 1000)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tasbih_custom_target_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = inputTarget.toIntOrNull()?.coerceIn(1, 100000) ?: 33
                        onSelectTarget(parsed)
                        showCustomTargetDialog = false
                    },
                    modifier = Modifier.testTag("tasbih_custom_target_confirm")
                ) {
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomTargetDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showCustomPhraseDialog) {
        var inputPhrase by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCustomPhraseDialog = false },
            title = { Text("إضافة ذكر مخصص للتسبيح") },
            text = {
                OutlinedTextField(
                    value = inputPhrase,
                    onValueChange = { inputPhrase = it.take(80) },
                    label = { Text("اكتب الذكر أو الدعاء") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tasbih_custom_phrase_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (inputPhrase.isNotBlank()) {
                            onSelectPhrase(inputPhrase.trim())
                        }
                        showCustomPhraseDialog = false
                    },
                    modifier = Modifier.testTag("tasbih_custom_phrase_confirm")
                ) {
                    Text("اعتماد")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomPhraseDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showResetTotalConfirm) {
        AlertDialog(
            onDismissRequest = { showResetTotalConfirm = false },
            title = { Text("تصفير العداد الإجمالي") },
            text = { Text("هل تريد تصفير إجمالي التسبيحات ($totalCount) والدورات المكتملة والبدء من الصفر؟") },
            confirmButton = {
                Button(
                    onClick = {
                        onResetTotal()
                        showResetTotalConfirm = false
                    },
                    modifier = Modifier.testTag("tasbih_reset_total_confirm")
                ) {
                    Text("نعم، تصفير")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetTotalConfirm = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun TasbihHapticToggleCard(
    title: String,
    enabled: Boolean,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (enabled) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
            }
        ),
        modifier = modifier
            .height(56.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (enabled) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (enabled) "مفعل" else "متوقف",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}
