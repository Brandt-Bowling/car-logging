package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.ui.screens.home.tabs.insights.review.BillBreakdownCard
import com.example.car_logger.ui.screens.home.tabs.insights.review.BillEffectiveRateCard
import com.example.car_logger.ui.screens.home.tabs.insights.review.BillSourceMetadataBanner
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillDetailMapper
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillModalBottomSheet
import com.example.car_logger.ui.theme.expressiveBounceClick

@Composable
fun UtilityBillDetailSheet(
    bill: UtilityBillEntity,
    onEdit: () -> Unit,
    onOpenAllBills: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val model = remember(bill) { UtilityBillDetailMapper.toDetailUiModel(bill) }

    UtilityBillModalBottomSheet(
        onDismiss = onDismiss,
        modifier = modifier
    ) {
        BillDetailHeader(
            providerTitle = model.providerTitle,
            periodLabel = model.periodLabel,
            onOpenAllBills = onOpenAllBills
        )

        model.sourceMetadataLabel?.let { label ->
            BillSourceMetadataBanner(label = label, isAiScanned = model.isAiScanned)
        }

        BillEffectiveRateCard(summary = model.rateSummary)

        BillDetailTotalsRow(
            totalAmount = model.formattedTotalAmount,
            fixedCharges = model.formattedFixedCharges,
            totalKwh = model.formattedTotalKwh
        )

        BillBreakdownCard(
            state = model.breakdownState,
            collapsible = false
        )

        if (model.showNoLineItemsHint) {
            BillLegacyRescanHint()
        }

        BillDetailActionRow(onEdit = onEdit, onDismiss = onDismiss)
    }
}

@Composable
private fun BillDetailHeader(
    providerTitle: String,
    periodLabel: String,
    onOpenAllBills: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(10.dp)
                    .size(22.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = providerTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = periodLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.expressiveBounceClick { onOpenAllBills() }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "All bills",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BillDetailTotalsRow(
    totalAmount: String,
    fixedCharges: String,
    totalKwh: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BillTotalTile(label = "TOTAL BILL", value = totalAmount, modifier = Modifier.weight(1f))
        BillTotalTile(label = "FIXED FEES", value = fixedCharges, modifier = Modifier.weight(1f))
        BillTotalTile(label = "USAGE", value = totalKwh, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun BillTotalTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BillLegacyRescanHint() {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Itemized charges weren't saved for this bill. Tap Edit to adjust details or re-scan the bill PDF or photo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BillDetailActionRow(
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = onEdit,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .weight(1f)
                .expressiveBounceClick()
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Edit")
        }
        Button(
            onClick = onDismiss,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .weight(1f)
                .expressiveBounceClick()
        ) {
            Text("Done")
        }
    }
}
