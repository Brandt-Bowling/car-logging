package com.example.car_logger.ui.screens.home.tabs.insights

object InsightsListKeys {
    const val FLEET = "fleet"
    const val ACTIVITY = "activity"
    const val ELECTRICITY = "electricity"
    const val GAS = "gas"
    const val WAITING = "waiting"
    const val BOTTOM_SPACER = "bottom_spacer"
}

data class InsightsScrollAnchorTarget(
    val index: Int,
    val scrollOffset: Int
)

object InsightsScrollAnchorResolver {

    fun buildItemKeys(
        hasOdometerData: Boolean,
        showMileageSplitCard: Boolean
    ): List<String> = buildList {
        if (hasOdometerData) {
            if (showMileageSplitCard) {
                add(InsightsListKeys.FLEET)
            }
            add(InsightsListKeys.ACTIVITY)
            add(InsightsListKeys.ELECTRICITY)
            add(InsightsListKeys.GAS)
        } else {
            add(InsightsListKeys.ELECTRICITY)
            add(InsightsListKeys.WAITING)
        }
        add(InsightsListKeys.BOTTOM_SPACER)
    }

    fun resolveTarget(
        previousKeys: List<String>,
        nextKeys: List<String>,
        firstVisibleIndex: Int,
        firstVisibleKey: String?,
        firstVisibleScrollOffset: Int
    ): InsightsScrollAnchorTarget? {
        if (nextKeys.isEmpty() || previousKeys == nextKeys) return null
        val sanitizedOffset = firstVisibleScrollOffset.coerceAtLeast(0)
        if (firstVisibleIndex <= 0 && sanitizedOffset == 0) {
            return InsightsScrollAnchorTarget(index = 0, scrollOffset = 0)
        }
        val anchorKey = firstVisibleKey ?: previousKeys.getOrNull(firstVisibleIndex)
        val targetIndex = anchorKey?.let { nextKeys.indexOf(it) } ?: -1
        if (targetIndex >= 0) {
            return InsightsScrollAnchorTarget(index = targetIndex, scrollOffset = sanitizedOffset)
        }
        return InsightsScrollAnchorTarget(index = 0, scrollOffset = 0)
    }
}
