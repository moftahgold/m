package ly.zadalmuslim.app.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ly.zadalmuslim.app.ui.theme.AmiriFontFamily
import ly.zadalmuslim.app.viewmodel.NusukUiState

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
            beadStep = if (totalCount == 0L) 0 else beadStep + (totalCount - prevTotalForBeads).coerceIn(-33L, 33L).toInt()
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
        TasbihSummaryCards(
            totalCount = totalCount,
            cycles = cycles,
            onRequestResetTotal = { showResetTotalConfirm = true }
        )
        TasbihTargetChipsRow(
            target = target,
            onSelectTarget = onSelectTarget,
            onOpenCustomTarget = { showCustomTargetDialog = true }
        )
        TasbihPhraseCarousel(
            activePhrase = settings.tasbihPhrase,
            onSelectPhrase = onSelectPhrase,
            onOpenCustomPhrase = { showCustomPhraseDialog = true }
        )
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
        TasbihTargetReachedPill(visible = isTargetReached, target = target)
        TasbihMisbahaBeadDial(
            count = count,
            target = target,
            isTargetReached = isTargetReached,
            animatedProgress = animatedProgress,
            animatedBeadStep = animatedBeadStep,
            isPressed = isPressed,
            buttonScale = buttonScale,
            interactionSource = interactionSource,
            onIncrement = onIncrement
        )
        TasbihActionButtonsRow(
            count = count,
            onDecrement = onDecrement,
            onResetCurrent = onResetCurrent
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
        TasbihCustomTargetDialog(
            initialTarget = target,
            onConfirm = { parsed ->
                onSelectTarget(parsed)
                showCustomTargetDialog = false
            },
            onDismiss = { showCustomTargetDialog = false }
        )
    }

    if (showCustomPhraseDialog) {
        TasbihCustomPhraseDialog(
            onConfirm = { phrase ->
                if (phrase.isNotBlank()) onSelectPhrase(phrase)
                showCustomPhraseDialog = false
            },
            onDismiss = { showCustomPhraseDialog = false }
        )
    }

    if (showResetTotalConfirm) {
        TasbihResetTotalDialog(
            totalCount = totalCount,
            onConfirm = {
                onResetTotal()
                showResetTotalConfirm = false
            },
            onDismiss = { showResetTotalConfirm = false }
        )
    }
}

@Composable
internal fun TasbihHapticToggleCard(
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
        color = if (enabled) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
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
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (enabled) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (enabled) "مفعل" else "متوقف",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
