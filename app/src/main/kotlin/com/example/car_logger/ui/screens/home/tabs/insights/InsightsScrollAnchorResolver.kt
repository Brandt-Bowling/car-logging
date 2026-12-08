package com.example.car_logger.ui.screens.home.tabs.insights

object InsightsListKeys {
    const val FLEET = "fleet"
    const val ACTIVITY = "activity"
    const val ELECTRICITY = "electricity"
    const val GAS = "gas"
    const val FUEL_ECONOMY = "fuel_economy"
    const val WAITING = "waiting"
    const val BOTTOM_SPACER = "bottom_spacer"
}

data class InsightsVisibleAnchorSnapshot(
    val index: Int = 0,
    val key: String? = null,
    val scrollOffset: Int = 0
)

data class InsightsScrollAnchorTarget(
    val index: Int,
    val scrollOffset: Int
)

object InsightsScrollAnchorResolver {

    fun buildItemKeys(
        hasOdometerData: Boolean,
        showMileageSplitCard: Boolean,
        showFuelEconomyCard: Boolean = false
    ): List<String> = buildList {
        if (hasOdometerData) {
            if (showMileageSplitCard) {
                add(InsightsListKeys.FLEET)
            }
            add(InsightsListKeys.ACTIVITY)
            add(InsightsListKeys.ELECTRICITY)
            add(InsightsListKeys.GAS)
            if (showFuelEconomyCard) {
                add(InsightsListKeys.FUEL_ECONOMY)
            }
        } else {
            if (showFuelEconomyCard) {
                add(InsightsListKeys.FUEL_ECONOMY)
            }
            add(InsightsListKeys.ELECTRICITY)
            add(InsightsListKeys.WAITING)
        }
        add(InsightsListKeys.BOTTOM_SPACER)
    }

    fun resolveVisibleAnchorKey(
        visibleItems: List<Pair<Int, String?>>,
        firstVisibleIndex: Int
    ): String? = visibleItems.firstOrNull { it.first == firstVisibleIndex }?.second

    fun resolveTarget(
        previousKeys: List<String>,
        nextKeys: List<String>,
        anchor: InsightsVisibleAnchorSnapshot
    ): InsightsScrollAnchorTarget? {
        if (nextKeys.isEmpty() || previousKeys == nextKeys) return null
        val sanitizedOffset = anchor.scrollOffset.coerceAtLeast(0)
        if (anchor.index <= 0 && sanitizedOffset == 0) {
            return InsightsScrollAnchorTarget(index = 0, scrollOffset = 0)
        }
        val anchorKey = anchor.key ?: previousKeys.getOrNull(anchor.index)
        val targetIndex = anchorKey?.let { nextKeys.indexOf(it) } ?: -1
        if (targetIndex >= 0) {
            return InsightsScrollAnchorTarget(index = targetIndex, scrollOffset = sanitizedOffset)
        }
        return InsightsScrollAnchorTarget(index = 0, scrollOffset = 0)
    }
}
