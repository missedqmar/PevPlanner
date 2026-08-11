package com.example.pevplannersummer1

import android.app.Activity
import android.content.pm.PackageManager
import android.location.Location
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

data class RecordingStats(
    val distanceMeters: Double,
    val distanceKm: Double = distanceMeters / 1000.0,
    val distanceMiles: Double = distanceMeters / 1609.34
)

data class RouteSnapshot(
    val routedDistanceMeters: Double,
    val legDistances: List<Double>?,
    val routeCount: Int,
    val selectedIndex: Int
)

class RouteManager(
    private val activity: Activity,
    private val map: GoogleMap,
    private val btnNextRoute: Button?,
    private val textRouteLegend: TextView?,
    private val progressRoutes: ProgressBar?,
    private val listener: Listener
) : GoogleMap.OnPolylineClickListener {
    interface Listener {
        fun onRouteUpdated()
    }

    private data class RouteOption(
        val points: List<LatLng>,
        val totalMeters: Double,
        val legMeters: List<Double>
    )

    private data class DirectionsResult(
        val status: String,
        val routes: List<RouteOption>
    )

    private val executor = Executors.newSingleThreadExecutor()
    private val altRoutes = mutableListOf<RouteOption>()
    private val altRoutePolylines = mutableListOf<Polyline>()
    private val liveTrackPoints = mutableListOf<LatLng>()

    private var requestGeneration = 0
    private var selectedRouteIndex = 0
    private var routedDistanceMeters = -1.0
    private var currentLegDistancesMeters: List<Double>? = null
    private var lastDirectionsStatus = "UNKNOWN"
    private var liveTrackPolyline: Polyline? = null

    var isRecording: Boolean = false
        private set

    init {
        btnNextRoute?.isEnabled = false
        updateRouteLegend()
    }

    fun getSnapshot(): RouteSnapshot {
        return RouteSnapshot(
            routedDistanceMeters = routedDistanceMeters.takeIf { it > 0.0 } ?: 0.0,
            legDistances = currentLegDistancesMeters,
            routeCount = altRoutes.size,
            selectedIndex = selectedRouteIndex
        )
    }

    fun requestRoute(origin: LatLng, points: List<LatLng>, travelMode: String) {
        if (points.isEmpty()) return

        val url = buildDirectionsUrl(origin, points, travelMode)
        if (url == null) {
            if (lastDirectionsStatus == STATUS_MISSING_KEY) {
                Toast.makeText(
                    activity,
                    "Add MAPS_API_KEY to local.properties to enable Google routes.",
                    Toast.LENGTH_LONG
                ).show()
            }
            return
        }

        val generation = ++requestGeneration
        showRouteLoading(true)

        executor.execute {
            val result = try {
                fetchDirections(url)
            } catch (exception: Exception) {
                exception.printStackTrace()
                DirectionsResult("ERROR", emptyList())
            }

            activity.runOnUiThread {
                if (generation != requestGeneration) return@runOnUiThread
                applyDirectionsResult(result, travelMode)
            }
        }
    }

    fun clearRoutes() {
        requestGeneration++
        clearAltRoutePolylines()
        altRoutes.clear()
        selectedRouteIndex = 0
        routedDistanceMeters = -1.0
        currentLegDistancesMeters = null
        lastDirectionsStatus = "UNKNOWN"
        btnNextRoute?.isEnabled = false
        updateRouteLegend()
        showRouteLoading(false)
        listener.onRouteUpdated()
    }

    fun cycleSelectedRoute() {
        if (altRoutes.isEmpty()) {
            Toast.makeText(activity, "No alternative routes available.", Toast.LENGTH_SHORT).show()
            return
        }

        selectRouteInternal((selectedRouteIndex + 1) % altRoutes.size, true)
    }

    fun startRecording(startPoint: LatLng?) {
        isRecording = true
        liveTrackPoints.clear()
        if (startPoint != null) {
            liveTrackPoints.add(startPoint)
        }
        redrawLiveTrack()
    }

    fun addRecordingPoint(point: LatLng) {
        if (!isRecording) return
        liveTrackPoints.add(point)
        redrawLiveTrack()
    }

    fun stopRecording(): RecordingStats {
        isRecording = false
        return RecordingStats(computeDistanceMeters(liveTrackPoints))
    }

    fun clearRecording() {
        isRecording = false
        liveTrackPoints.clear()
        liveTrackPolyline?.remove()
        liveTrackPolyline = null
    }

    fun shutdown() {
        executor.shutdownNow()
    }

    override fun onPolylineClick(polyline: Polyline) {
        val index = polyline.tag as? Int ?: return
        selectRouteInternal(index, false)
    }

    private fun applyDirectionsResult(result: DirectionsResult, travelMode: String) {
        lastDirectionsStatus = result.status
        clearAltRoutePolylines()
        showRouteLoading(false)

        if (result.status != "OK" || result.routes.isEmpty()) {
            altRoutes.clear()
            routedDistanceMeters = -1.0
            currentLegDistancesMeters = null
            btnNextRoute?.isEnabled = false
            updateRouteLegend()
            listener.onRouteUpdated()

            val message = when (result.status) {
                "ZERO_RESULTS" -> "No $travelMode route found between these points."
                STATUS_MISSING_KEY -> "Google routes need MAPS_API_KEY in local.properties."
                else -> "Directions error: ${result.status}"
            }
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
            return
        }

        altRoutes.clear()
        altRoutes.addAll(result.routes)
        selectedRouteIndex = 0

        altRoutes.forEachIndexed { index, route ->
            val isSelected = index == selectedRouteIndex
            val polyline = map.addPolyline(
                PolylineOptions()
                    .addAll(route.points)
                    .width(if (isSelected) 10f else 6f)
                    .color(routeColor(isSelected))
            )
            polyline.isClickable = true
            polyline.tag = index
            altRoutePolylines.add(polyline)
        }

        selectRouteInternal(0, false)
    }

    private fun selectRouteInternal(index: Int, fromCycle: Boolean) {
        if (index !in altRoutes.indices) return

        selectedRouteIndex = index
        val selected = altRoutes[index]
        routedDistanceMeters = selected.totalMeters
        currentLegDistancesMeters = selected.legMeters

        altRoutePolylines.forEachIndexed { polylineIndex, polyline ->
            val isSelected = polylineIndex == selectedRouteIndex
            polyline.color = routeColor(isSelected)
            polyline.width = if (isSelected) 10f else 6f
            polyline.zIndex = if (isSelected) 2f else 1f
        }

        btnNextRoute?.isEnabled = altRoutes.size > 1
        updateRouteLegend()
        listener.onRouteUpdated()

        if (fromCycle) {
            Toast.makeText(
                activity,
                "Route ${selectedRouteIndex + 1} of ${altRoutes.size} selected.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun redrawLiveTrack() {
        if (liveTrackPoints.isEmpty()) return

        liveTrackPolyline?.remove()
        liveTrackPolyline = map.addPolyline(
            PolylineOptions()
                .addAll(liveTrackPoints)
                .width(7f)
                .color(ContextCompat.getColor(activity, R.color.route_recording))
        ).also {
            it.isClickable = false
            it.zIndex = 3f
        }
    }

    private fun updateRouteLegend() {
        if (textRouteLegend == null) return

        if (altRoutes.isEmpty()) {
            textRouteLegend.text = ""
            textRouteLegend.visibility = View.GONE
            return
        }

        textRouteLegend.text = altRoutes.indices.joinToString("   ") { index ->
            if (index == selectedRouteIndex) "Route ${index + 1}" else "Alt ${index + 1}"
        }
        textRouteLegend.visibility = View.VISIBLE
    }

    private fun showRouteLoading(show: Boolean) {
        progressRoutes?.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun clearAltRoutePolylines() {
        altRoutePolylines.forEach { it.remove() }
        altRoutePolylines.clear()
    }

    private fun routeColor(selected: Boolean): Int {
        return ContextCompat.getColor(activity, if (selected) R.color.route_primary else R.color.route_alt)
    }

    private fun fetchDirections(urlString: String): DirectionsResult {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 15000
            requestMethod = "GET"
        }

        return try {
            BufferedReader(InputStreamReader(connection.inputStream)).use { reader ->
                val json = reader.readText()
                parseDirections(json)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseDirections(json: String): DirectionsResult {
        val root = JSONObject(json)
        val status = root.optString("status", "UNKNOWN")
        if (status != "OK") return DirectionsResult(status, emptyList())

        val routesJson = root.getJSONArray("routes")
        val parsedRoutes = buildList {
            for (routeIndex in 0 until routesJson.length()) {
                val route = routesJson.getJSONObject(routeIndex)
                val legs = route.getJSONArray("legs")
                val legDistances = mutableListOf<Double>()
                var totalMeters = 0.0

                for (legIndex in 0 until legs.length()) {
                    val distance = legs.getJSONObject(legIndex).getJSONObject("distance").getDouble("value")
                    legDistances.add(distance)
                    totalMeters += distance
                }

                val points = route.getJSONObject("overview_polyline").getString("points")
                add(RouteOption(decodePolyline(points), totalMeters, legDistances))
            }
        }

        return DirectionsResult(status, parsedRoutes)
    }

    private fun buildDirectionsUrl(origin: LatLng, stops: List<LatLng>, travelMode: String): String? {
        val key = getMapsApiKey()
        if (key.isBlank()) {
            lastDirectionsStatus = STATUS_MISSING_KEY
            return null
        }

        val destination = stops.last()
        val builder = StringBuilder("https://maps.googleapis.com/maps/api/directions/json?")
            .append("origin=").append(encode(origin.toQueryValue()))
            .append("&destination=").append(encode(destination.toQueryValue()))

        val waypoints = stops.dropLast(1)
        if (waypoints.isNotEmpty()) {
            builder.append("&waypoints=")
                .append(encode(waypoints.joinToString("|") { it.toQueryValue() }))
        }

        builder.append("&mode=").append(encode(travelMode))
            .append("&alternatives=true")
            .append("&key=").append(encode(key))

        return builder.toString()
    }

    private fun getMapsApiKey(): String {
        val appInfo = activity.packageManager.getApplicationInfo(
            activity.packageName,
            PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong())
        )
        return appInfo.metaData?.getString("com.google.android.geo.API_KEY").orEmpty()
    }

    private fun LatLng.toQueryValue(): String = "$latitude,$longitude"

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun decodePolyline(encoded: String): List<LatLng> {
        val poly = mutableListOf<LatLng>()
        var index = 0
        var lat = 0
        var lng = 0

        while (index < encoded.length) {
            var shift = 0
            var result = 0
            var b: Int
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dLat = if ((result and 1) != 0) (result shr 1).inv() else result shr 1
            lat += dLat

            shift = 0
            result = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dLng = if ((result and 1) != 0) (result shr 1).inv() else result shr 1
            lng += dLng

            poly.add(LatLng(lat / 1E5, lng / 1E5))
        }

        return poly
    }

    companion object {
        private const val STATUS_MISSING_KEY = "MISSING_KEY"

        fun computeDistanceMeters(points: List<LatLng>): Double {
            if (points.size < 2) return 0.0

            val results = FloatArray(1)
            var total = 0.0
            for (index in 0 until points.lastIndex) {
                val first = points[index]
                val second = points[index + 1]
                Location.distanceBetween(
                    first.latitude,
                    first.longitude,
                    second.latitude,
                    second.longitude,
                    results
                )
                total += results[0]
            }
            return total
        }
    }
}
