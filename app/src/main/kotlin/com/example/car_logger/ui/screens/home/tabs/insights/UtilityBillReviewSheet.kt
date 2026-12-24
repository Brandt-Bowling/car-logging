package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.services.UtilityBillSaveRequest
import com.example.car_logger.ui.screens.home.tabs.insights.review.BillBreakdownCard
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillActionRow
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillCoreFieldsSection
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillEffectiveRateCard
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillHeaderSection
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillModalBottomSheet
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillReplaceWarningBanner
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillReviewState
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillTouOverrideCard
import com.example.car_logger.ui.screens.home.tabs.insights.review.rememberUtilityBillReviewState

@Composable
fun UtilityBillReviewSheet(
    mode: UtilityBillSheetMode.Open,
    existingBills: List<UtilityBillEntity>,
    onUploadDifferentFile: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (UtilityBillSaveRequest) -> Unit,
    modifier: Modifier = Modifier
) {
    val state = rememberUtilityBillReviewState(mode = mode)
    val exactMatchingBill = remember(state.startDateText, state.endDateText, existingBills, state.editingBillId) {
        state.findExactMatchingBill(existingBills)
    }

    UtilityBillModalBottomSheet(
        onDismiss = onDismiss,
        modifier = modifier
    ) {
        UtilityBillSheetContent(
            state = state,
            mode = mode,
            exactMatchingBill = exactMatchingBill,
            onUploadDifferentFile = onUploadDifferentFile,
            onDismiss = onDismiss,
            onSave = onSave
        )
    }
}

@Composable
private fun ColumnScope.UtilityBillSheetContent(
    state: UtilityBillReviewState,
    mode: UtilityBillSheetMode.Open,
    exactMatchingBill: UtilityBillEntity?,
    onUploadDifferentFile: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (UtilityBillSaveRequest) -> Unit
) {
    UtilityBillHeaderSection(
        mode = mode,
        onUploadDifferentFile = onUploadDifferentFile
    )
    UtilityBillCoreFieldsSection(state = state)
    UtilityBillEffectiveRateCard(state = state)

    if (state.hasBreakdownContent) {
        BillBreakdownCard(state = state.toBreakdownState())
    }

    UtilityBillTouOverrideCard(state = state)

    exactMatchingBill?.let { UtilityBillReplaceWarningBanner(exactMatchingBill = it) }

    state.errorMessage?.let {
        Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }

    UtilityBillActionRow(
        isReplacing = exactMatchingBill != null,
        isEditing = state.editingBillId != null,
        onDismiss = onDismiss,
        onSaveClick = { state.submit(exactMatchingBill?.id, onSave) }
    )
}
