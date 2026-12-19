package com.example.pevplannersummer1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatterySettingsTest {
    private val battery = BatterySettings(capacityWh = 500.0, whPerMile = 20.0, chargePercent = 50.0)

    @Test
    fun partialChargeReducesAvailableEnergyAndRange() {
        val trip = requireNotNull(battery.estimate(7.5))
        assertEquals(250.0, trip.availableWh, 0.001)
        assertEquals(150.0, trip.neededWh, 0.001)
        assertEquals(12.5, trip.maxMiles, 0.001)
        assertTrue(trip.hasEnough)
    }

    @Test
    fun exactRangeFitsButLongerRideNeedsCharging() {
        assertTrue(requireNotNull(battery.estimate(12.5)).hasEnough)
        assertFalse(requireNotNull(battery.estimate(12.51)).hasEnough)
    }

    @Test
    fun emptyBatteryHasZeroRangeAndFullBatteryUsesEntireCapacity() {
        val empty = requireNotNull(battery.copy(chargePercent = 0.0).estimate(1.0))
        assertEquals(0.0, empty.maxMiles, 0.0)
        assertFalse(empty.hasEnough)
        val full = requireNotNull(battery.copy(chargePercent = 100.0).estimate(25.0))
        assertEquals(500.0, full.availableWh, 0.0)
        assertTrue(full.hasEnough)
    }

    @Test
    fun invalidCapacityOrEfficiencyCannotProduceAnEstimate() {
        for (value in listOf(0.0, -1.0, Double.POSITIVE_INFINITY, Double.NaN)) {
            assertNull(battery.copy(capacityWh = value).estimate(1.0))
            assertNull(battery.copy(whPerMile = value).estimate(1.0))
        }
    }

    @Test
    fun invalidChargeIsRejectedInsteadOfClamped() {
        for (charge in listOf(-0.01, 100.01, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertNull(battery.copy(chargePercent = charge).estimate(1.0))
        }
    }

    @Test
    fun invalidDistanceOrOverflowCannotProduceAnEstimate() {
        for (distance in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.MAX_VALUE)) {
            assertNull(battery.estimate(distance))
        }
        assertNull(battery.copy(whPerMile = Double.MIN_VALUE).estimate(1.0))
    }
}
