package com.bagelorb.dudepark.feature.account

/** What recording takes from the battery, in mAh. Rough: phones, and even places, differ a lot in what a loc costs. */
data class BatteryCosts(val perLoc: Double, val perEstimate: Double)

/** How much of a battery of [capacityMah] went to the GPS and to the activity estimates, in percent. */
data class BatteryUse(val gpsPercent: Double, val estimatesPercent: Double, val capacityMah: Int) {
    val totalPercent: Double get() = gpsPercent + estimatesPercent
}

fun batteryUseOf(polledLocs: Int, estimates: Int, costs: BatteryCosts, capacityMah: Int) = BatteryUse(
    gpsPercent = 100 * polledLocs * costs.perLoc / capacityMah,
    estimatesPercent = 100 * estimates * costs.perEstimate / capacityMah,
    capacityMah = capacityMah,
)
