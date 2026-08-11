package com.example.pevplannersummer1

import android.app.Activity
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.Toast
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.dialog.MaterialAlertDialogBuilder

data class ChargingSpotTag(
    val id: Long,
    val name: String,
    val note: String
)

class ChargingSpotManager(
    private val activity: Activity,
    private val map: GoogleMap,
    private val db: TripDbHelper,
    private val listener: Listener
) {
    interface Listener {
        fun canAddStop(): Boolean
        fun onAddStop(position: LatLng)
    }

    fun renderChargingSpotsOnMap() {
        db.getAllChargingSpots().use { cursor ->
            val idxId = cursor.getColumnIndexOrThrow(TripDbHelper.COL_CHG_ID)
            val idxName = cursor.getColumnIndexOrThrow(TripDbHelper.COL_CHG_NAME)
            val idxNote = cursor.getColumnIndexOrThrow(TripDbHelper.COL_CHG_NOTE)
            val idxLat = cursor.getColumnIndexOrThrow(TripDbHelper.COL_CHG_LAT)
            val idxLng = cursor.getColumnIndexOrThrow(TripDbHelper.COL_CHG_LNG)

            while (cursor.moveToNext()) {
                addChargingSpotMarker(
                    cursor.getLong(idxId),
                    cursor.getString(idxName).orEmpty(),
                    cursor.getString(idxNote).orEmpty(),
                    cursor.getDouble(idxLat),
                    cursor.getDouble(idxLng)
                )
            }
        }
    }

    fun showSaveChargingSpotDialog(latLng: LatLng) {
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_charging_spot, null)
        val editName = view.findViewById<EditText>(R.id.editChargerName)
        val editNote = view.findViewById<EditText>(R.id.editChargerNote)

        MaterialAlertDialogBuilder(activity)
            .setTitle("Save charging spot")
            .setView(view)
            .setPositiveButton("Save") { _, _ ->
                val name = editName.text?.toString()?.trim().orEmpty().ifEmpty { "Charging spot" }
                val note = editNote.text?.toString()?.trim().orEmpty()
                val id = db.insertChargingSpot(
                    System.currentTimeMillis(),
                    name,
                    note,
                    latLng.latitude,
                    latLng.longitude
                )

                if (id != -1L) {
                    addChargingSpotMarker(id, name, note, latLng.latitude, latLng.longitude)
                    Toast.makeText(activity, "Charging spot saved.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(activity, "Could not save charging spot.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun handleInfoWindowClick(marker: Marker) {
        val tag = marker.tag as? ChargingSpotTag ?: return
        val title = tag.name.ifBlank { "Charging spot" }
        val canAddStop = listener.canAddStop()
        val options = buildList {
            if (canAddStop) add("Add as stop")
            add("Delete charging spot")
            add("Cancel")
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setItems(options.toTypedArray()) { _, which ->
                val picked = options[which]
                when {
                    picked == "Add as stop" -> listener.onAddStop(marker.position)
                    picked == "Delete charging spot" -> confirmDeleteChargingSpot(marker, tag, title)
                }
            }
            .show()
    }

    private fun confirmDeleteChargingSpot(marker: Marker, tag: ChargingSpotTag, title: String) {
        MaterialAlertDialogBuilder(activity)
            .setTitle("Delete charging spot?")
            .setMessage("Remove \"$title\" from your saved charging spots?")
            .setPositiveButton("Delete") { _, _ ->
                val deleted = db.deleteChargingSpot(tag.id)
                if (deleted > 0) {
                    marker.remove()
                    Toast.makeText(activity, "Charging spot deleted.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(activity, "Could not delete charging spot.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addChargingSpotMarker(id: Long, name: String, note: String, lat: Double, lng: Double) {
        val marker = map.addMarker(
            MarkerOptions()
                .position(LatLng(lat, lng))
                .title(name.ifBlank { "Charging spot" })
                .snippet(note.ifBlank { "Saved charger" })
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
        )
        marker?.tag = ChargingSpotTag(id, name, note)
    }
}
