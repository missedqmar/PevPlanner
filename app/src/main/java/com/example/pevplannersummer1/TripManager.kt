package com.example.pevplannersummer1

import android.content.Context
import android.content.SharedPreferences
import android.location.Location
import com.google.android.gms.maps.model.LatLng
import java.util.Locale

data class TripEstimate(
    val estimateValid: Boolean,
    val infoText: String,
    val distanceMeters: Double,
    val distanceKm: Double,
    val distanceMiles: Double,
    val availableWh: Double,
    val neededWh: Double,
    val estMaxMiles: Double,
    val hasEnough: Boolean
)

class TripManager(
    context: Context,
    private val tripDbHelper: TripDbHelper,
    private val pevManager: PevManager
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PevManager.PREFS_NAME, Context.MODE_PRIVATE)

    private var lastEstimateValid = false
    private var lastDistanceMeters = 0.0
    private var lastDistanceKm = 0.0
    private var lastDistanceMiles = 0.0
    private var lastAvailableWh = 0.0
    private var lastNeededWh = 0.0
    private var lastMaxMiles = 0.0
    private var lastHasEnough = false
    private var lastInfoText = ""

    init {
        loadLastTripFromPrefs()
    }

    fun getLastEstimate(): TripEstimate = buildResultFromFields()

    fun updateTripInfo(
        currentLatLng: LatLng?,
        destinationLatLng: LatLng?,
        stopPoints: List<LatLng>,
        routedDistanceMeters: Double,
        legDistances: List<Double>?,
        routeCount: Int,
        selectedRouteIndex: Int
    ): TripEstimate {
        val info = StringBuilder()
        lastEstimateValid = false

        if (currentLatLng == null && stopPoints.isEmpty() && destinationLatLng == null) {
            return updateEmptyState("Set your current position and destination.")
        }

        if (currentLatLng == null) {
            return updateEmptyState("Current position is not set.")
        }

        if (stopPoints.isEmpty() && destinationLatLng == null) {
            return updateEmptyState("Destination is not set.")
        }

        val straightMeters = computeStraightLineMeters(currentLatLng, destinationLatLng, stopPoints)
        val distanceMeters = if (routedDistanceMeters > 0.0) routedDistanceMeters else straightMeters
        val distanceKm = distanceMeters / 1000.0
        val distanceMiles = distanceMeters / 1609.34

        if (stopPoints.isNotEmpty()) {
            info.append(
                String.format(
                    Locale.US,
                    "%d stops, %.2f km (%.2f mi).",
                    stopPoints.size,
                    distanceKm,
                    distanceMiles
                )
            )
        } else {
            info.append(
                String.format(Locale.US, "%.2f km (%.2f mi) to destination.", distanceKm, distanceMiles)
            )
        }

        if (routeCount > 1) {
            info.append(String.format(Locale.US, "\nRoute %d of %d selected.", selectedRouteIndex + 1, routeCount))
        }

        if (!pevManager.hasValidSettings()) {
            info.append("\nSet vehicle details to calculate battery fit.")
            lastDistanceMeters = distanceMeters
            lastDistanceKm = distanceKm
            lastDistanceMiles = distanceMiles
            lastAvailableWh = 0.0
            lastNeededWh = 0.0
            lastMaxMiles = 0.0
            lastHasEnough = false
            lastInfoText = info.toString()
            return buildResultFromFields()
        }

        if (!legDistances.isNullOrEmpty()) {
            info.append("\nSegments:")
            legDistances.forEachIndexed { index, legMeters ->
                info.append(
                    String.format(
                        Locale.US,
                        "\nLeg %d: %.2f km (%.2f mi)",
                        index + 1,
                        legMeters / 1000.0,
                        legMeters / 1609.34
                    )
                )
            }
        }

        val batteryWh = pevManager.batteryWh
        val whPerMile = pevManager.whPerMile
        val chargePercent = pevManager.chargePercent
        val availableWh = batteryWh * (chargePercent / 100.0)
        val neededWh = distanceMiles * whPerMile
        val estMaxMiles = availableWh / whPerMile
        val enough = availableWh >= neededWh

        info.append(
            String.format(
                Locale.US,
                "\nBattery: %.0f%% of %.0f Wh, max %.1f mi.",
                chargePercent,
                batteryWh,
                estMaxMiles
            )
        )
        info.append(if (enough) "\nResult: likely in range." else "\nResult: charging stop likely needed.")

        lastEstimateValid = true
        lastDistanceMeters = distanceMeters
        lastDistanceKm = distanceKm
        lastDistanceMiles = distanceMiles
        lastAvailableWh = availableWh
        lastNeededWh = neededWh
        lastMaxMiles = estMaxMiles
        lastHasEnough = enough
        lastInfoText = info.toString()

        saveLastTripToPrefs()
        return buildResultFromFields()
    }

    fun buildSummaryMessage(originText: String, destText: String): String {
        if (!lastEstimateValid) return "Trip summary is not ready."

        return String.format(
            Locale.US,
            "From: %s\nTo: %s\n\nDistance: %.2f km (%.2f mi)\n\nEnergy:\nAvailable: %.0f Wh\nNeeded: %.0f Wh\nEstimated range: %.1f mi\n\nResult: You %s have enough battery for this trip.",
            originText,
            destText,
            lastDistanceKm,
            lastDistanceMiles,
            lastAvailableWh,
            lastNeededWh,
            lastMaxMiles,
            if (lastHasEnough) "likely" else "probably do not"
        )
    }

    fun saveCurrentTripToDatabase(tripName: String, origin: LatLng?, destination: LatLng?): Long {
        if (!lastEstimateValid || origin == null || destination == null) return -1

        return tripDbHelper.insertTrip(
            System.currentTimeMillis(),
            tripName,
            lastDistanceKm,
            lastDistanceMiles,
            lastAvailableWh,
            lastNeededWh,
            lastMaxMiles,
            lastHasEnough,
            origin.latitude,
            origin.longitude,
            destination.latitude,
            destination.longitude
        )
    }

    private fun updateEmptyState(message: String): TripEstimate {
        lastInfoText = message
        lastDistanceMeters = 0.0
        lastDistanceKm = 0.0
        lastDistanceMiles = 0.0
        lastAvailableWh = 0.0
        lastNeededWh = 0.0
        lastMaxMiles = 0.0
        lastHasEnough = false
        return buildResultFromFields()
    }

    private fun computeStraightLineMeters(
        currentLatLng: LatLng,
        destinationLatLng: LatLng?,
        stopPoints: List<LatLng>
    ): Double {
        var total = 0.0
        var previous = currentLatLng
        val segment = FloatArray(1)

        stopPoints.forEach { stop ->
            Location.distanceBetween(previous.latitude, previous.longitude, stop.latitude, stop.longitude, segment)
            total += segment[0]
            previous = stop
        }

        if (destinationLatLng != null) {
            Location.distanceBetween(
                previous.latitude,
                previous.longitude,
                destinationLatLng.latitude,
                destinationLatLng.longitude,
                segment
            )
            total += segment[0]
        }

        return total
    }

    private fun buildResultFromFields(): TripEstimate {
        return TripEstimate(
            lastEstimateValid,
            lastInfoText,
            lastDistanceMeters,
            lastDistanceKm,
            lastDistanceMiles,
            lastAvailableWh,
            lastNeededWh,
            lastMaxMiles,
            lastHasEnough
        )
    }

    private fun loadLastTripFromPrefs() {
        lastEstimateValid = prefs.getBoolean(KEY_LAST_TRIP_VALID, false)
        if (!lastEstimateValid) return

        lastDistanceKm = prefs.getDouble(KEY_LAST_TRIP_DISTANCE_KM)
        lastDistanceMiles = prefs.getDouble(KEY_LAST_TRIP_DISTANCE_MILES)
        lastAvailableWh = prefs.getDouble(KEY_LAST_TRIP_AVAILABLE_WH)
        lastNeededWh = prefs.getDouble(KEY_LAST_TRIP_NEEDED_WH)
        lastMaxMiles = prefs.getDouble(KEY_LAST_TRIP_MAX_MILES)
        lastHasEnough = prefs.getBoolean(KEY_LAST_TRIP_HAS_ENOUGH, false)
        lastDistanceMeters = lastDistanceKm * 1000.0
    }

    private fun saveLastTripToPrefs() {
        prefs.edit()
            .putBoolean(KEY_LAST_TRIP_VALID, lastEstimateValid)
            .putDouble(KEY_LAST_TRIP_DISTANCE_KM, lastDistanceKm)
            .putDouble(KEY_LAST_TRIP_DISTANCE_MILES, lastDistanceMiles)
            .putDouble(KEY_LAST_TRIP_AVAILABLE_WH, lastAvailableWh)
            .putDouble(KEY_LAST_TRIP_NEEDED_WH, lastNeededWh)
            .putDouble(KEY_LAST_TRIP_MAX_MILES, lastMaxMiles)
            .putBoolean(KEY_LAST_TRIP_HAS_ENOUGH, lastHasEnough)
            .apply()
    }

    private fun SharedPreferences.getDouble(key: String): Double {
        return Double.fromBits(getLong(key, 0L))
    }

    private fun SharedPreferences.Editor.putDouble(key: String, value: Double): SharedPreferences.Editor {
        return putLong(key, value.toRawBits())
    }

    companion object {
        private const val KEY_LAST_TRIP_VALID = "last_trip_valid"
        private const val KEY_LAST_TRIP_DISTANCE_KM = "last_trip_distance_km"
        private const val KEY_LAST_TRIP_DISTANCE_MILES = "last_trip_distance_miles"
        private const val KEY_LAST_TRIP_AVAILABLE_WH = "last_trip_available_wh"
        private const val KEY_LAST_TRIP_NEEDED_WH = "last_trip_needed_wh"
        private const val KEY_LAST_TRIP_MAX_MILES = "last_trip_max_miles"
        private const val KEY_LAST_TRIP_HAS_ENOUGH = "last_trip_has_enough"
    }
}
