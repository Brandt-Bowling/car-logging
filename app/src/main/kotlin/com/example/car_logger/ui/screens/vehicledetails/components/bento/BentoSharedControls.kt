package com.example.car_logger.ui.screens.vehicledetails.components.bento

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.ui.theme.ExpressiveMotionTokens

private data class BentoPeriodOption(
    val granularity: InsightsTimeGranularity,
    val label: String,
    val contentDescription: String
)

private val BentoPeriodOptions = listOf(
    BentoPeriodOption(
        granularity = InsightsTimeGranularity.WEEKLY,
        label = "7D",
        contentDescription = "Weekly (7 days)"
    ),
    BentoPeriodOption(
        granularity = InsightsTimeGranularity.MONTHLY,
        label = "30D",
        contentDescription = "Monthly (30 days)"
    ),
    BentoPeriodOption(
        granularity = InsightsTimeGranularity.YTD,
        label = "YTD",
        contentDescription = "Year to date"
    )
)

@Composable
internal fun BentoDrawerHeaderRow(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        trailing()
    }
}

@Composable
internal fun InDrawerPeriodConnectedToggle(
    granularity: InsightsTimeGranularity,
    onSelectGranularity: (InsightsTimeGranularity) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeGranularity = when (granularity) {
        InsightsTimeGranularity.MONTHLY -> InsightsTimeGranularity.MONTHLY
        InsightsTimeGranularity.YTD -> InsightsTimeGranularity.YTD
        else -> InsightsTimeGranularity.WEEKLY
    }

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BentoPeriodOptions.forEachIndexed { index, option ->
                val isSelected = option.granularity == activeGranularity
                val startRadius by animateDpAsState(
                    targetValue = if (index == 0 || isSelected) 16.dp else 6.dp,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
                    label = "drawer_period_start_r_$index"
                )
                val endRadius by animateDpAsState(
                    targetValue = if (index == BentoPeriodOptions.lastIndex || isSelected) 16.dp else 6.dp,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
                    label = "drawer_period_end_r_$index"
                )
                val containerColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = ExpressiveMotionTokens.ColorSpring,
                    label = "drawer_period_bg_$index"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = ExpressiveMotionTokens.ColorSpring,
                    label = "drawer_period_fg_$index"
                )
                val itemShape = RoundedCornerShape(
                    topStart = startRadius,
                    bottomStart = startRadius,
                    topEnd = endRadius,
                    bottomEnd = endRadius
                )

                Surface(
                    shape = itemShape,
                    color = containerColor,
                    contentColor = contentColor,
                    modifier = Modifier
                        .clip(itemShape)
                        .semantics {
                            selected = isSelected
                            contentDescription = option.contentDescription
                        }
                        .clickable { onSelectGranularity(option.granularity) }
                ) {
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
