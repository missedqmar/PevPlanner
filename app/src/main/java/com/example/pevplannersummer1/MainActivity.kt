package com.example.pevplannersummer1

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Geocoder
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.Circle
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.DateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), OnMapReadyCallback {
    private val mapTypes = intArrayOf(
        GoogleMap.MAP_TYPE_NORMAL,
        GoogleMap.MAP_TYPE_TERRAIN,
        GoogleMap.MAP_TYPE_SATELLITE,
        GoogleMap.MAP_TYPE_HYBRID
    )

    private lateinit var permissionLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var historyLauncher: ActivityResultLauncher<Intent>

    private lateinit var tripDbHelper: TripDbHelper
    private lateinit var pevManager: PevManager
    private lateinit var tripManager: TripManager
    private var chargingSpotManager: ChargingSpotManager? = null
    private var routeManager: RouteManager? = null

    private lateinit var topOverlay: View
    private lateinit var tripPanel: View
    private lateinit var tripPanelContainer: View
    private lateinit var tripPanelHeader: View
    private lateinit var metricRow: View
    private lateinit var routeActionRow: View
    private lateinit var btnMode: MaterialButton
    private lateinit var btnCurrentLocation: MaterialButton
    private lateinit var btnFilters: MaterialButton
    private lateinit var btnNextRoute: MaterialButton
    private lateinit var btnTripPanelToggle: ImageButton
    private lateinit var editTextMapArea: EditText
    private lateinit var progressRoutes: ProgressBar
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var textTripInfo: TextView
    private lateinit var textRouteLegend: TextView
    private lateinit var textProfileChip: TextView
    private lateinit var textDistanceMetric: TextView
    private lateinit var textRangeMetric: TextView
    private lateinit var textEnergyMetric: TextView
    private lateinit var textResultMetric: TextView

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationRequest: LocationRequest
    private lateinit var locationCallback: LocationCallback

    private var map: GoogleMap? = null
    private var currentLatLng: LatLng? = null
    private var destinationLatLng: LatLng? = null
    private var rangeCircle: Circle? = null
    private var currentMapTypeIndex = 0
    private var isTripPanelCollapsed = false
    private var statusBarTopInset = 0
    private var navBarBottomInset = 0
    private val stopPoints = mutableListOf<LatLng>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        registerLaunchers()
        setupManagers()
        setupViews()
        setupInsets()
        setupLocationClient()
        setupRecordingLocationStuff()
        setupMapFragment()
        setupListeners()
        showInitialTripMessage()
    }

    override fun onDestroy() {
        fusedLocationClient.removeLocationUpdates(locationCallback)
        routeManager?.shutdown()
        super.onDestroy()
    }

    override fun onMapReady(googleMap: GoogleMap) {
        map = googleMap

        googleMap.uiSettings.isMyLocationButtonEnabled = false
        googleMap.uiSettings.isMapToolbarEnabled = false
        applyCurrentMapType(showToast = false)
        applyMapPadding()

        routeManager = RouteManager(
            this,
            googleMap,
            btnNextRoute,
            textRouteLegend,
            progressRoutes,
            object : RouteManager.Listener {
                override fun onRouteUpdated() {
                    updateTripInfo()
                }
            }
        )

        chargingSpotManager = ChargingSpotManager(
            this,
            googleMap,
            tripDbHelper,
            object : ChargingSpotManager.Listener {
                override fun canAddStop(): Boolean = destinationLatLng != null

                override fun onAddStop(position: LatLng) {
                    stopPoints.add(position)
                    refreshTripPlan()
                }
            }
        )

        val fairfax = LatLng(38.8462, -77.3064)
        googleMap.addMarker(MarkerOptions().position(fairfax).title("Fairfax"))
        googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(fairfax, 10f))

        enableMyLocationLayerIfPermitted()
        chargingSpotManager?.renderChargingSpotsOnMap()
        setupMapClickListener()
        googleMap.setOnPolylineClickListener(routeManager)
        googleMap.setOnInfoWindowClickListener { marker ->
            chargingSpotManager?.handleInfoWindowClick(marker)
        }
    }

    private fun registerLaunchers() {
        permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            if (granted) {
                enableMyLocationLayerIfPermitted()
                moveToCurrentLocation()
            } else {
                Toast.makeText(this, "Location permission denied.", Toast.LENGTH_SHORT).show()
            }
        }

        historyLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data ?: return@registerForActivityResult
            if (result.resultCode != RESULT_OK) return@registerForActivityResult

            val destLat = data.getDoubleExtra("dest_lat", Double.NaN)
            val destLng = data.getDoubleExtra("dest_lng", Double.NaN)
            if (destLat.isNaN() || destLng.isNaN()) return@registerForActivityResult

            setNewDestination(LatLng(destLat, destLng))
            Toast.makeText(this, "Trip loaded from history.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupManagers() {
        tripDbHelper = TripDbHelper(this)
        pevManager = PevManager(
            this,
            object : PevManager.Listener {
                override fun onPevSettingsUpdated() {
                    updateProfileChip()
                    updateTripInfo()
                    requestDirectionsRouteIfPossible()
                }
            }
        )
        tripManager = TripManager(this, tripDbHelper, pevManager)
    }

    private fun setupViews() {
        topOverlay = findViewById(R.id.topOverlay)
        tripPanel = findViewById(R.id.tripPanel)
        tripPanelContainer = findViewById(R.id.tripPanelContainer)
        tripPanelHeader = findViewById(R.id.tripPanelHeader)
        metricRow = findViewById(R.id.metricRow)
        routeActionRow = findViewById(R.id.routeActionRow)
        btnMode = findViewById(R.id.btnMode)
        btnCurrentLocation = findViewById(R.id.btnCurrentLocation)
        btnFilters = findViewById(R.id.btnFilters)
        btnNextRoute = findViewById(R.id.btnNextRoute)
        btnTripPanelToggle = findViewById(R.id.btnTripPanelToggle)
        editTextMapArea = findViewById(R.id.editTextMapArea)
        progressRoutes = findViewById(R.id.progressRoutes)
        bottomNav = findViewById(R.id.bottom_nav)
        textTripInfo = findViewById(R.id.textTripInfo)
        textRouteLegend = findViewById(R.id.textRouteLegend)
        textProfileChip = findViewById(R.id.textProfileChip)
        textDistanceMetric = findViewById(R.id.textDistanceMetric)
        textRangeMetric = findViewById(R.id.textRangeMetric)
        textEnergyMetric = findViewById(R.id.textEnergyMetric)
        textResultMetric = findViewById(R.id.textResultMetric)
        btnNextRoute.isEnabled = false
        bottomNav.selectedItemId = R.id.nav_plan
        updateProfileChip()
        setTripPanelCollapsed(false)

        topOverlay.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyMapPadding() }
        tripPanel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyMapPadding() }
    }

    private fun setupInsets() {
        val root = findViewById<View>(R.id.main)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            statusBarTopInset = bars.top
            navBarBottomInset = bars.bottom

            topOverlay.updateMargins(top = bars.top + dp(12))
            tripPanel.updateMargins(bottom = bars.bottom + dp(92))
            bottomNav.setPadding(
                bottomNav.paddingLeft,
                bottomNav.paddingTop,
                bottomNav.paddingRight,
                bars.bottom
            )
            applyMapPadding()
            insets
        }
    }

    private fun setupLocationClient() {
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
    }

    private fun setupRecordingLocationStuff() {
        locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000L)
            .setMinUpdateIntervalMillis(2000L)
            .build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                val manager = routeManager ?: return
                if (!manager.isRecording) return

                locationResult.locations.forEach { location ->
                    val point = LatLng(location.latitude, location.longitude)
                    currentLatLng = point
                    manager.addRecordingPoint(point)
                }
            }
        }
    }

    private fun setupMapFragment() {
        val mapFragment = supportFragmentManager.findFragmentById(R.id.map) as? SupportMapFragment
        mapFragment?.getMapAsync(this)
    }

    private fun setupListeners() {
        btnMode.setOnClickListener { pevManager.showSettingsDialog() }
        btnCurrentLocation.setOnClickListener { moveToCurrentLocation() }
        btnFilters.setOnClickListener { cycleMapType() }
        tripPanelHeader.setOnClickListener { toggleTripPanel() }
        btnTripPanelToggle.setOnClickListener { toggleTripPanel() }

        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_history -> {
                    historyLauncher.launch(Intent(this, TripHistoryActivity::class.java))
                    true
                }
                R.id.nav_plan -> {
                    showTripSummaryDialog()
                    true
                }
                R.id.nav_record -> {
                    toggleRecording()
                    false // setRecordNavLabel selects Record or Plan based on the actual state
                }
                else -> false
            }
        }

        btnNextRoute.setOnClickListener { routeManager?.cycleSelectedRoute() }

        editTextMapArea.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                val query = editTextMapArea.text?.toString()?.trim().orEmpty()
                if (query.isNotEmpty()) searchAndSetDestination(query)
                true
            } else {
                false
            }
        }
    }

    private fun showInitialTripMessage() {
        val last = tripManager.getLastEstimate()
        if (last.estimateValid) {
            textTripInfo.text = String.format(
                Locale.US,
                "Last planned trip: %.2f km (%.2f mi).",
                last.distanceKm,
                last.distanceMiles
            )
            updateMetrics(last)
        } else {
            updateTripInfo()
        }
    }

    private fun setupMapClickListener() {
        val googleMap = map ?: return

        googleMap.setOnMapClickListener { latLng ->
            if (destinationLatLng == null) {
                setNewDestination(latLng)
            }
        }

        googleMap.setOnMapLongClickListener { latLng ->
            val canAddStop = destinationLatLng != null
            val options = buildList {
                if (canAddStop) add("Add stop before destination")
                add("Save charging spot")
                add("Cancel")
            }

            MaterialAlertDialogBuilder(this)
                .setTitle("Map action")
                .setItems(options.toTypedArray()) { _, which ->
                    when (options[which]) {
                        "Add stop before destination" -> {
                            stopPoints.add(latLng)
                            refreshTripPlan()
                        }
                        "Save charging spot" -> chargingSpotManager?.showSaveChargingSpotDialog(latLng)
                    }
                }
                .show()
        }
    }

    @SuppressLint("MissingPermission")
    private fun moveToCurrentLocation() {
        if (!hasLocationPermission()) {
            requestLocationPermission()
            return
        }

        fusedLocationClient.lastLocation.addOnSuccessListener(this) { location ->
            if (location == null) {
                Toast.makeText(this, "Could not get current location.", Toast.LENGTH_SHORT).show()
                return@addOnSuccessListener
            }

            currentLatLng = LatLng(location.latitude, location.longitude)
            map?.animateCamera(CameraUpdateFactory.newLatLngZoom(currentLatLng!!, 15f))
            refreshTripPlan()
        }
    }

    @SuppressLint("MissingPermission")
    private fun toggleRecording() {
        if (!hasLocationPermission()) {
            requestLocationPermission()
            Toast.makeText(this, "Grant location permission before recording.", Toast.LENGTH_SHORT).show()
            return
        }

        val manager = routeManager
        if (manager == null) {
            Toast.makeText(this, "Map is still loading.", Toast.LENGTH_SHORT).show()
            return
        }

        if (!manager.isRecording) {
            manager.startRecording(currentLatLng)
            setRecordNavLabel(true)
            fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper())
            textResultMetric.text = "Recording ride"
            textResultMetric.setTextColor(ContextCompat.getColor(this, R.color.route_recording))
        } else {
            fusedLocationClient.removeLocationUpdates(locationCallback)
            val stats = manager.stopRecording()
            setRecordNavLabel(false)

            val summary = String.format(
                Locale.US,
                "Recorded ride: %.2f km (%.2f mi).",
                stats.distanceKm,
                stats.distanceMiles
            )
            textTripInfo.text = listOf(textTripInfo.text.toString(), summary).filter { it.isNotBlank() }.joinToString("\n")

            val last = tripManager.getLastEstimate()
            pevManager.maybeSuggestWhPerMileAdjustment(
                last.estimateValid,
                last.distanceMiles,
                stats.distanceMiles
            )
            updateMetrics(last)
        }
    }

    private fun setRecordNavLabel(recording: Boolean) {
        bottomNav.menu.findItem(R.id.nav_record).title = if (recording) "Stop" else "Record"
        if (recording) {
            bottomNav.menu.findItem(R.id.nav_record).isChecked = true
        } else {
            bottomNav.menu.findItem(R.id.nav_plan).isChecked = true
        }
    }

    private fun setNewDestination(destination: LatLng) {
        destinationLatLng = destination
        stopPoints.clear()
        refreshTripPlan()
    }

    private fun refreshTripPlan() {
        redrawPlannedRouteOnMap()
        updateTripInfo()
        requestDirectionsRouteIfPossible()
    }

    private fun redrawPlannedRouteOnMap() {
        val googleMap = map ?: return

        routeManager?.clearRoutes()
        googleMap.clear()
        rangeCircle = null

        currentLatLng?.let {
            googleMap.addMarker(MarkerOptions().position(it).title("You are here"))
        }

        stopPoints.forEachIndexed { index, stop ->
            googleMap.addMarker(MarkerOptions().position(stop).title("Stop ${index + 1}"))
        }

        destinationLatLng?.let {
            googleMap.addMarker(MarkerOptions().position(it).title("Destination"))
        }

        chargingSpotManager?.renderChargingSpotsOnMap()

        val cameraTarget = destinationLatLng ?: stopPoints.lastOrNull() ?: currentLatLng
        cameraTarget?.let {
            googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(it, 14f))
        }
    }

    private fun requestDirectionsRouteIfPossible() {
        val origin = currentLatLng ?: return
        val manager = routeManager ?: return
        val points = buildList {
            addAll(stopPoints)
            destinationLatLng?.let(::add)
        }
        if (points.isEmpty()) return

        manager.requestRoute(origin, points, pevManager.travelMode)
    }

    private fun searchAndSetDestination(query: String) {
        if (map == null) {
            Toast.makeText(this, "Map is still loading.", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val matches = Geocoder(this, Locale.getDefault()).getFromLocationName(query, 1)
            val address = matches?.firstOrNull()
            if (address == null) {
                Toast.makeText(this, "No match for: $query", Toast.LENGTH_SHORT).show()
                return
            }
            setNewDestination(LatLng(address.latitude, address.longitude))
        } catch (exception: Exception) {
            exception.printStackTrace()
            Toast.makeText(this, "Search is unavailable right now.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateTripInfo() {
        val snapshot = routeManager?.getSnapshot()
        val estimate = tripManager.updateTripInfo(
            currentLatLng = currentLatLng,
            destinationLatLng = destinationLatLng,
            stopPoints = stopPoints,
            routedDistanceMeters = snapshot?.routedDistanceMeters ?: 0.0,
            legDistances = snapshot?.legDistances,
            routeCount = snapshot?.routeCount ?: 0,
            selectedRouteIndex = snapshot?.selectedIndex ?: 0
        )

        textTripInfo.text = estimate.infoText
        updateMetrics(estimate)
        updateRangeCircle(estimate)
    }

    private fun updateMetrics(estimate: TripEstimate) {
        updateProfileChip()
        textDistanceMetric.text = if (estimate.distanceMiles > 0.0) {
            String.format(Locale.US, "%.1f mi", estimate.distanceMiles)
        } else {
            "--"
        }

        if (estimate.estimateValid) {
            textRangeMetric.text = String.format(Locale.US, "%.1f mi", estimate.estMaxMiles)
            textEnergyMetric.text = String.format(Locale.US, "%.0f Wh", estimate.neededWh)
            textResultMetric.text = if (estimate.hasEnough) "Likely in range" else "Charging stop likely"
            textResultMetric.setTextColor(
                ContextCompat.getColor(this, if (estimate.hasEnough) R.color.success else R.color.warning)
            )
        } else {
            textRangeMetric.text = "--"
            textEnergyMetric.text = if (estimate.distanceMiles > 0.0) "Set PEV" else "--"
            textResultMetric.text = if (estimate.distanceMiles > 0.0) "Vehicle details needed" else "Ready"
            textResultMetric.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }
    }

    private fun updateProfileChip() {
        textProfileChip.text = pevManager.getActiveProfileSummaryLabel()
    }

    private fun updateRangeCircle(estimate: TripEstimate) {
        val googleMap = map ?: return
        val center = currentLatLng
        if (center == null || !estimate.estimateValid || estimate.estMaxMiles <= 0.0) {
            clearRangeCircle()
            return
        }

        val radiusMeters = estimate.estMaxMiles * 1609.34
        val stroke = ContextCompat.getColor(this, R.color.primary)
        if (rangeCircle == null) {
            rangeCircle = googleMap.addCircle(
                CircleOptions()
                    .center(center)
                    .radius(radiusMeters)
                    .strokeColor(stroke)
                    .strokeWidth(3f)
                    .fillColor(Color.argb(28, 23, 107, 91))
            )
        } else {
            rangeCircle?.center = center
            rangeCircle?.radius = radiusMeters
        }
    }

    private fun showStopsManagerDialog() {
        if (stopPoints.isEmpty()) {
            Toast.makeText(this, "No stops on this route.", Toast.LENGTH_SHORT).show()
            return
        }

        val labels = stopPoints.mapIndexed { index, point ->
            "Stop ${index + 1}: ${getShortLocationText(point.latitude, point.longitude)}"
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Manage stops")
            .setItems(labels.toTypedArray()) { _, which ->
                showSingleStopActionsDialog(which)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showSingleStopActionsDialog(index: Int) {
        if (index !in stopPoints.indices) return

        val options = arrayOf("Move up", "Move down", "Remove", "Cancel")
        MaterialAlertDialogBuilder(this)
            .setTitle("Stop ${index + 1}")
            .setItems(options) { _, which ->
                when (options[which]) {
                    "Move up" -> {
                        if (index > 0) {
                            Collections.swap(stopPoints, index, index - 1)
                            refreshTripPlan()
                        }
                    }
                    "Move down" -> {
                        if (index < stopPoints.lastIndex) {
                            Collections.swap(stopPoints, index, index + 1)
                            refreshTripPlan()
                        }
                    }
                    "Remove" -> {
                        stopPoints.removeAt(index)
                        refreshTripPlan()
                    }
                }
            }
            .show()
    }

    private fun showTripSummaryDialog() {
        val estimate = tripManager.getLastEstimate()
        if (!estimate.estimateValid) {
            Toast.makeText(this, "Trip summary is not ready.", Toast.LENGTH_LONG).show()
            return
        }

        val originText = currentLatLng?.let { getShortLocationText(it.latitude, it.longitude) } ?: "current location"
        val destText = destinationLatLng?.let { getShortLocationText(it.latitude, it.longitude) } ?: "destination"

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Trip summary")
            .setMessage(tripManager.buildSummaryMessage(originText, destText))
            .setPositiveButton("Save trip") { _, _ -> showNameTripDialog() }
            .setNegativeButton("Close", null)

        if (stopPoints.isNotEmpty()) {
            builder.setNeutralButton("Stops") { _, _ -> showStopsManagerDialog() }
        }

        builder.show()
    }

    private fun showNameTripDialog() {
        val input = EditText(this).apply {
            hint = "Trip name"
            singleLineSet()
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Save trip")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty().ifEmpty {
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
                }
                saveCurrentTripToDatabase(name)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveCurrentTripToDatabase(tripName: String) {
        val rowId = tripManager.saveCurrentTripToDatabase(tripName, currentLatLng, destinationLatLng)
        Toast.makeText(
            this,
            if (rowId != -1L) "Trip saved." else "Trip could not be saved.",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun cycleMapType() {
        currentMapTypeIndex = (currentMapTypeIndex + 1) % mapTypes.size
        applyCurrentMapType(showToast = true)
    }

    private fun applyCurrentMapType(showToast: Boolean) {
        val googleMap = map ?: return
        val type = mapTypes[currentMapTypeIndex]
        googleMap.mapType = type

        if (showToast) {
            val label = when (type) {
                GoogleMap.MAP_TYPE_TERRAIN -> "Terrain"
                GoogleMap.MAP_TYPE_SATELLITE -> "Satellite"
                GoogleMap.MAP_TYPE_HYBRID -> "Hybrid"
                else -> "Normal"
            }
            Toast.makeText(this, "Map type: $label", Toast.LENGTH_SHORT).show()
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableMyLocationLayerIfPermitted() {
        if (hasLocationPermission()) {
            map?.isMyLocationEnabled = true
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun requestLocationPermission() {
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    private fun clearRangeCircle() {
        rangeCircle?.remove()
        rangeCircle = null
    }

    private fun getShortLocationText(lat: Double, lng: Double): String {
        return try {
            val address = Geocoder(this, Locale.getDefault()).getFromLocation(lat, lng, 1)?.firstOrNull()
            val feature = address?.featureName
            val locality = address?.locality
            val admin = address?.adminArea

            when {
                !feature.isNullOrBlank() && !locality.isNullOrBlank() -> "$feature, $locality"
                !locality.isNullOrBlank() && !admin.isNullOrBlank() -> "$locality, $admin"
                !locality.isNullOrBlank() -> locality
                else -> String.format(Locale.US, "%.4f, %.4f", lat, lng)
            }
        } catch (_: Exception) {
            String.format(Locale.US, "%.4f, %.4f", lat, lng)
        }
    }

    private fun toggleTripPanel() {
        setTripPanelCollapsed(!isTripPanelCollapsed)
    }

    private fun setTripPanelCollapsed(collapsed: Boolean) {
        isTripPanelCollapsed = collapsed
        val detailVisibility = if (collapsed) View.GONE else View.VISIBLE
        metricRow.visibility = detailVisibility
        textTripInfo.visibility = detailVisibility
        routeActionRow.visibility = detailVisibility

        btnTripPanelToggle.setImageResource(
            if (collapsed) R.drawable.ic_expand_more else R.drawable.ic_expand_less
        )
        btnTripPanelToggle.contentDescription = if (collapsed) {
            "Expand trip details"
        } else {
            "Collapse trip details"
        }

        val verticalPadding = if (collapsed) dp(10) else dp(14)
        tripPanelContainer.setPadding(dp(14), verticalPadding, dp(14), verticalPadding)
        tripPanel.post { applyMapPadding() }
    }

    private fun applyMapPadding() {
        val measuredTopOverlayHeight = topOverlay.height.takeIf { it > 0 } ?: dp(104)
        val measuredTripPanelHeight = tripPanel.height.takeIf { it > 0 } ?: if (isTripPanelCollapsed) dp(76) else dp(188)
        val topPadding = statusBarTopInset + dp(12) + measuredTopOverlayHeight + dp(10)
        val bottomPadding = navBarBottomInset + dp(92) + measuredTripPanelHeight
        map?.setPadding(0, topPadding, 0, bottomPadding)
    }

    private fun View.updateMargins(top: Int? = null, bottom: Int? = null) {
        val params = layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (top != null) params.topMargin = top
        if (bottom != null) params.bottomMargin = bottom
        layoutParams = params
    }

    private fun EditText.singleLineSet() {
        setSingleLine(true)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
