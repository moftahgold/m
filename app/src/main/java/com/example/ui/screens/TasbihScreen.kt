package com.example.ui.screens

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.NusukCatalog
import com.example.ui.theme.AmiriFontFamily
import com.example.viewmodel.NusukUiState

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

        // Circular Progress Ring + Interactive Tactile Tap Bead
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(252.dp)
        ) {
            val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
            val progressColor = if (isTargetReached) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.primary
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 10.dp.toPx()
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
                if (target > 0 && animatedProgress > 0f) {
                    drawArc(
                        color = progressColor,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(214.dp)
                    .graphicsLayer {
                        scaleX = buttonScale
                        scaleY = buttonScale
                    }
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = if (isTargetReached) {
                                listOf(
                                    MaterialTheme.colorScheme.secondary,
                                    MaterialTheme.colorScheme.primary
                                )
                            } else {
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.84f)
                                )
                            }
                        )
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onIncrement
                    )
                    .testTag("tasbih_tap_circle"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "$count",
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 54.sp,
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
                        color = Color.White.copy(alpha = 0.88f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TouchApp,
                            contentDescription = "اضغط للتسبيح",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "اضغط للتسبيح",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.9f)
                        )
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
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = settings.tasbihVibrateOnTap,
                onClick = { onToggleVibrateOnTap(!settings.tasbihVibrateOnTap) },
                label = { Text("اهتزاز عند كل ضغطة", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.TouchApp,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("tasbih_vibrate_tap_chip")
            )

            FilterChip(
                selected = settings.tasbihVibrateOnTarget,
                onClick = { onToggleVibrateOnTarget(!settings.tasbihVibrateOnTarget) },
                label = { Text("اهتزاز عند الهدف", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Vibration,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("tasbih_vibrate_target_chip")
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
