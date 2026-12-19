package com.example.pevplannersummer1

data class BatterySettings(
    val capacityWh: Double,
    val whPerMile: Double,
    val chargePercent: Double
) {
    val validCapacity get() = capacityWh.isFinite() && capacityWh > 0
    val validEfficiency get() = whPerMile.isFinite() && whPerMile > 0
    val validCharge get() = chargePercent in 0.0..100.0
    val isValid get() = validCapacity && validEfficiency && validCharge

    fun estimate(distanceMiles: Double): EnergyEstimate? {
        if (!isValid || !distanceMiles.isFinite() || distanceMiles < 0) return null

        val availableWh = capacityWh * (chargePercent / 100.0)
        val neededWh = distanceMiles * whPerMile
        val maxMiles = availableWh / whPerMile
        if (!neededWh.isFinite() || !maxMiles.isFinite()) return null

        return EnergyEstimate(availableWh, neededWh, maxMiles)
    }
}

data class EnergyEstimate(val availableWh: Double, val neededWh: Double, val maxMiles: Double) {
    val hasEnough get() = availableWh >= neededWh
}
