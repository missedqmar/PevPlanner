package com.example.pevplannersummer1

import android.content.Intent
import android.database.Cursor
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class TripHistoryActivity : AppCompatActivity() {
    private data class TripRow(
        val id: Long,
        val timestamp: Long,
        val name: String,
        val distanceKm: Double,
        val distanceMiles: Double,
        val availableWh: Double,
        val neededWh: Double,
        val maxMiles: Double,
        val hasEnough: Boolean,
        val startLat: Double,
        val startLng: Double,
        val endLat: Double,
        val endLng: Double
    )

    private lateinit var dbHelper: TripDbHelper
    private lateinit var listTrips: ListView
    private lateinit var textEmpty: TextView
    private lateinit var btnClearHistory: Button
    private val tripRows = mutableListOf<TripRow>()
    private lateinit var adapter: TripAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_trip_history)

        dbHelper = TripDbHelper(this)
        listTrips = findViewById(R.id.listTrips)
        textEmpty = findViewById(R.id.textEmptyHistory)
        btnClearHistory = findViewById(R.id.btnClearHistory)
        adapter = TripAdapter()

        setupInsets()
        listTrips.emptyView = textEmpty
        listTrips.adapter = adapter
        loadTrips()

        listTrips.setOnItemClickListener { _, _, position, _ ->
            tripRows.getOrNull(position)?.let(::showTripDetailDialog)
        }
        listTrips.setOnItemLongClickListener { _, _, position, _ ->
            tripRows.getOrNull(position)?.let(::confirmDeleteSingleTrip)
            true
        }
        btnClearHistory.setOnClickListener { confirmClearHistory() }
    }

    private fun setupInsets() {
        val root = findViewById<View>(R.id.historyRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, bars.top + dp(18), view.paddingRight, bars.bottom)
            insets
        }
    }

    private fun loadTrips() {
        tripRows.clear()
        dbHelper.getRecentTrips(50).use { cursor ->
            while (cursor.moveToNext()) {
                tripRows.add(cursor.toTripRow())
            }
        }
        adapter.notifyDataSetChanged()
    }

    private fun Cursor.toTripRow(): TripRow {
        return TripRow(
            id = getLong(getColumnIndexOrThrow(TripDbHelper.COL_ID)),
            timestamp = getLong(getColumnIndexOrThrow(TripDbHelper.COL_TIMESTAMP)),
            name = getString(getColumnIndexOrThrow(TripDbHelper.COL_NAME)).orEmpty(),
            distanceKm = getDouble(getColumnIndexOrThrow(TripDbHelper.COL_DISTANCE_KM)),
            distanceMiles = getDouble(getColumnIndexOrThrow(TripDbHelper.COL_DISTANCE_MILES)),
            availableWh = getDouble(getColumnIndexOrThrow(TripDbHelper.COL_AVAILABLE_WH)),
            neededWh = getDouble(getColumnIndexOrThrow(TripDbHelper.COL_NEEDED_WH)),
            maxMiles = getDouble(getColumnIndexOrThrow(TripDbHelper.COL_MAX_MILES)),
            hasEnough = getInt(getColumnIndexOrThrow(TripDbHelper.COL_HAS_ENOUGH)) == 1,
            startLat = getDouble(getColumnIndexOrThrow(TripDbHelper.COL_START_LAT)),
            startLng = getDouble(getColumnIndexOrThrow(TripDbHelper.COL_START_LNG)),
            endLat = getDouble(getColumnIndexOrThrow(TripDbHelper.COL_END_LAT)),
            endLng = getDouble(getColumnIndexOrThrow(TripDbHelper.COL_END_LNG))
        )
    }

    private fun showTripDetailDialog(row: TripRow) {
        val title = row.name.ifBlank { "Trip details" }
        val resultText = if (row.hasEnough) "likely had enough battery" else "probably needed charging"
        val message = String.format(
            Locale.US,
            "Date: %s\n\nDistance: %.2f km (%.2f mi)\n\nEnergy:\nAvailable: %.0f Wh\nNeeded: %.0f Wh\nMax range: %.1f mi\n\nResult: You %s.",
            android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", row.timestamp),
            row.distanceKm,
            row.distanceMiles,
            row.availableWh,
            row.neededWh,
            row.maxMiles,
            resultText
        )

        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Use destination") { _, _ ->
                setResult(
                    RESULT_OK,
                    Intent()
                        .putExtra("dest_lat", row.endLat)
                        .putExtra("dest_lng", row.endLng)
                )
                finish()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun confirmClearHistory() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Clear history?")
            .setMessage("This will delete all saved trips.")
            .setPositiveButton("Delete") { _, _ ->
                val rows = dbHelper.deleteAllTrips()
                Toast.makeText(this, if (rows > 0) "History cleared." else "No trips to delete.", Toast.LENGTH_SHORT)
                    .show()
                loadTrips()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDeleteSingleTrip(row: TripRow) {
        val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.getDefault())
            .format(Date(row.timestamp))
        val message = String.format(Locale.US, "%s\n%.2f km (%.2f mi)", date, row.distanceKm, row.distanceMiles)

        MaterialAlertDialogBuilder(this)
            .setTitle("Delete trip?")
            .setMessage(message)
            .setPositiveButton("Delete") { _, _ ->
                if (dbHelper.deleteTrip(row.id) > 0) {
                    Toast.makeText(this, "Trip deleted.", Toast.LENGTH_SHORT).show()
                    loadTrips()
                } else {
                    Toast.makeText(this, "Could not delete trip.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private inner class TripAdapter : BaseAdapter() {
        override fun getCount(): Int = tripRows.size

        override fun getItem(position: Int): TripRow = tripRows[position]

        override fun getItemId(position: Int): Long = tripRows[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(parent.context)
                .inflate(R.layout.item_trip_history, parent, false)
            val row = getItem(position)
            val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.getDefault())
                .format(Date(row.timestamp))

            view.findViewById<TextView>(R.id.textTripName).text = row.name.ifBlank { "Unnamed trip" }
            view.findViewById<TextView>(R.id.textTripDate).text = date
            view.findViewById<TextView>(R.id.textTripDistance).text = String.format(
                Locale.US,
                "%.2f km / %.2f mi",
                row.distanceKm,
                row.distanceMiles
            )
            view.findViewById<TextView>(R.id.textTripStatus).apply {
                text = if (row.hasEnough) "In range" else "Charge"
                setTextColor(
                    ContextCompat.getColor(
                        this@TripHistoryActivity,
                        if (row.hasEnough) R.color.success else R.color.warning
                    )
                )
            }

            return view
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
