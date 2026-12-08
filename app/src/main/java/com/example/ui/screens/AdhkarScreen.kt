package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AdhkarCatalog
import com.example.model.AdhkarCategory
import com.example.model.AdhkarItem
import com.example.model.NusukCatalog
import com.example.ui.theme.AmiriFontFamily
import com.example.viewmodel.NusukUiState

@Composable
fun AdhkarScreen(
    state: NusukUiState,
    onSelectCategory: (AdhkarCategory) -> Unit,
    onDecrementDhikr: (String) -> Unit,
    onResetCategory: (AdhkarCategory) -> Unit,
    onIncrementTasbih: () -> Unit,
    onResetTasbih: () -> Unit,
    onSelectTasbihPhrase: (String) -> Unit
) {
    val category = state.selectedAdhkarCategory

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 620.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "الأذكار والسبحة الإلكترونية",
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
        )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            AdhkarCategory.entries.forEachIndexed { index, cat ->
                SegmentedButton(
                    selected = category == cat,
                    onClick = { onSelectCategory(cat) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = AdhkarCategory.entries.size),
                    modifier = Modifier.testTag("adhkar_tab_${cat.id}")
                ) {
                    Text(cat.labelAr, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        if (category == AdhkarCategory.TASBIH) {
            TasbihView(
                phrase = state.settings.tasbihPhrase,
                count = state.settings.tasbihCount,
                onIncrement = onIncrementTasbih,
                onReset = onResetTasbih,
                onSelectPhrase = onSelectTasbihPhrase,
                modifier = Modifier.weight(1f)
            )
        } else {
            val items = if (category == AdhkarCategory.MORNING) {
                AdhkarCatalog.morningAdhkar
            } else {
                AdhkarCatalog.eveningAdhkar
            }
            val completedCount = items.count { (state.adhkarRemainingMap[it.id] ?: it.repeatCount) == 0 }
            val progress = if (items.isEmpty()) 0f else completedCount.toFloat() / items.size.toFloat()

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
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
                        Text(
                            text = "تم إنجاز $completedCount من ${items.size}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        IconButton(
                            onClick = { onResetCategory(category) },
                            modifier = Modifier.testTag("adhkar_reset_category_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "إعادة ضبط العدادات"
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50))
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    val remaining = state.adhkarRemainingMap[item.id] ?: item.repeatCount
                    DhikrCard(
                        item = item,
                        remaining = remaining,
                        onTap = { onDecrementDhikr(item.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DhikrCard(
    item: AdhkarItem,
    remaining: Int,
    onTap: () -> Unit
) {
    val isDone = remaining <= 0
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (isDone) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(enabled = !isDone, onClick = onTap)
            .testTag("dhikr_card_${item.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isDone) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "مكتمل",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "مكتمل",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        } else {
                            Text(
                                text = "المتبقي: $remaining / ${item.repeatCount}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            Text(
                text = item.text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = AmiriFontFamily,
                    fontSize = 20.sp,
                    lineHeight = 34.sp
                )
            )

            Text(
                text = item.reference,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TasbihView(
    phrase: String,
    count: Int,
    onIncrement: () -> Unit,
    onReset: () -> Unit,
    onSelectPhrase: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 112.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NusukCatalog.tasbihPhrases.forEachIndexed { idx, p ->
                FilterChip(
                    selected = phrase == p,
                    onClick = { onSelectPhrase(p) },
                    label = { Text(p, style = MaterialTheme.typography.bodySmall) },
                    modifier = Modifier.testTag("tasbih_phrase_chip_$idx")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = phrase,
            style = MaterialTheme.typography.headlineLarge.copy(fontFamily = AmiriFontFamily),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary
        )

        Box(
            modifier = Modifier
                .size(210.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        )
                    )
                )
                .clickable(onClick = onIncrement)
                .testTag("tasbih_tap_circle"),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 52.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TouchApp,
                        contentDescription = "اضغط للتسبيح",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "اضغط للتسبيح",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onReset,
            modifier = Modifier
                .height(48.dp)
                .testTag("tasbih_reset_btn"),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null)
            Spacer(modifier = Modifier.size(6.dp))
            Text("تصفير العداد")
        }
    }
}
