package ly.zadalmuslim.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.zadalmuslim.app.data.AdhkarCatalog
import ly.zadalmuslim.app.model.AdhkarCategory
import ly.zadalmuslim.app.model.AdhkarItem
import ly.zadalmuslim.app.ui.theme.AmiriFontFamily
import ly.zadalmuslim.app.viewmodel.NusukUiState

@Composable
fun AdhkarScreen(
    state: NusukUiState,
    onSelectCategory: (AdhkarCategory) -> Unit,
    onDecrementDhikr: (String) -> Unit,
    onResetCategory: (AdhkarCategory) -> Unit,
    onIncrementTasbih: () -> Unit,
    onDecrementTasbih: () -> Unit,
    onResetTasbih: () -> Unit,
    onResetTasbihTotal: () -> Unit,
    onSelectTasbihPhrase: (String) -> Unit,
    onSelectTasbihTarget: (Int) -> Unit,
    onToggleTasbihVibrateTap: (Boolean) -> Unit,
    onToggleTasbihVibrateTarget: (Boolean) -> Unit,
    onOpenSurahAlKahf: () -> Unit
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
            text = "الأذكار والأدعية والسبحة",
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(AdhkarCategory.entries, key = { it.id }) { cat ->
                val selected = category == cat
                val icon = when (cat) {
                    AdhkarCategory.MORNING -> Icons.Rounded.WbSunny
                    AdhkarCategory.EVENING -> Icons.Rounded.NightsStay
                    AdhkarCategory.AFTER_PRAYER -> Icons.Rounded.Mosque
                    AdhkarCategory.SLEEP -> Icons.Rounded.Bedtime
                    AdhkarCategory.DUAS -> Icons.Rounded.Favorite
                    AdhkarCategory.TASBIH -> Icons.Rounded.AutoAwesome
                }
                FilterChip(
                    selected = selected,
                    onClick = { onSelectCategory(cat) },
                    label = {
                        Text(
                            text = cat.labelAr,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .height(42.dp)
                        .testTag("adhkar_tab_${cat.id}")
                )
            }
        }

        if (state.isFridayToday) {
            Surface(
                onClick = onOpenSurahAlKahf,
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("adhkar_friday_kahf_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = "سنة يوم الجمعة: قراءة سورة الكهف",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Text(
                        text = "فتح المصحف",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }

        if (category == AdhkarCategory.TASBIH) {
            TasbihDashboard(
                state = state,
                onIncrement = onIncrementTasbih,
                onDecrement = onDecrementTasbih,
                onResetCurrent = onResetTasbih,
                onResetTotal = onResetTasbihTotal,
                onSelectPhrase = onSelectTasbihPhrase,
                onSelectTarget = onSelectTasbihTarget,
                onToggleVibrateOnTap = onToggleTasbihVibrateTap,
                onToggleVibrateOnTarget = onToggleTasbihVibrateTarget,
                bottomPadding = 112.dp,
                modifier = Modifier.weight(1f)
            )
        } else {
            val items = AdhkarCatalog.itemsForCategory(category)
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
