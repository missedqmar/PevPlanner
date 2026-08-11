package com.example.pevplannersummer1

import android.content.Context
import android.content.SharedPreferences
import android.view.LayoutInflater
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale
import kotlin.math.abs

class PevManager(
    private val activity: AppCompatActivity,
    private val listener: Listener
) {
    interface Listener {
        fun onPevSettingsUpdated()
    }

    private val prefs: SharedPreferences =
        activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var batteryWh: Double = prefs.getDouble(KEY_BATTERY_WH)
        private set
    var whPerMile: Double = prefs.getDouble(KEY_WH_PER_MILE)
        private set
    var chargePercent: Double = prefs.getDouble(KEY_CHARGE_PERCENT)
        private set
    var travelMode: String = prefs.getString(KEY_TRAVEL_MODE, MODE_BICYCLING) ?: MODE_BICYCLING
        private set
    private var activeProfileIndex: Int = prefs.getInt(KEY_ACTIVE_PROFILE_INDEX, 0).coerceIn(0, MAX_PEV_PROFILES - 1)

    fun hasValidSettings(): Boolean = batteryWh > 0.0 && whPerMile > 0.0 && chargePercent > 0.0

    fun getModeLabel(): String = if (travelMode == MODE_WALKING) "Walking" else "Bicycling"

    fun getActiveProfileName(): String {
        return prefs.getString(KEY_PROFILE_NAME_PREFIX + activeProfileIndex, null)
            ?.takeIf { it.isNotBlank() }
            ?: "Profile ${activeProfileIndex + 1}"
    }

    fun getActiveProfileSummaryLabel(): String = "${getActiveProfileName()} / ${getModeLabel()}"

    fun maybeSuggestWhPerMileAdjustment(
        hasPlannedEstimate: Boolean,
        plannedMiles: Double,
        actualMiles: Double
    ) {
        if (!hasPlannedEstimate || plannedMiles <= 0.0 || actualMiles <= 0.0 || whPerMile <= 0.0) return

        val ratio = plannedMiles / actualMiles
        val diffPercent = abs(1.0 - ratio) * 100.0
        if (diffPercent < 5.0) return

        val suggestedWhPerMile = whPerMile * ratio
        val message = String.format(
            Locale.US,
            "Recorded ride: %.2f mi\nPlanned: %.2f mi\nCurrent model: %.1f Wh/mi\nSuggested model: %.1f Wh/mi",
            actualMiles,
            plannedMiles,
            whPerMile,
            suggestedWhPerMile
        )

        MaterialAlertDialogBuilder(activity)
            .setTitle("Update Wh/mi estimate?")
            .setMessage(message)
            .setPositiveButton("Apply") { _, _ ->
                whPerMile = suggestedWhPerMile
                prefs.edit()
                    .putDouble(KEY_WH_PER_MILE, whPerMile)
                    .putDouble(KEY_PROFILE_WHPM_PREFIX + activeProfileIndex, whPerMile)
                    .apply()
                listener.onPevSettingsUpdated()
                Toast.makeText(
                    activity,
                    "Wh/mi updated to ${String.format(Locale.US, "%.1f", whPerMile)}",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("Keep current", null)
            .show()
    }

    fun showSettingsDialog() {
        val dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_pev_settings, null)

        val editBatteryWh = dialogView.findViewById<EditText>(R.id.editBatteryWh)
        val editWhPerMile = dialogView.findViewById<EditText>(R.id.editWhPerMile)
        val editChargePercent = dialogView.findViewById<EditText>(R.id.editChargePercent)
        val radioModeGroup = dialogView.findViewById<RadioGroup>(R.id.radioTravelModeGroup)
        val radioModeBike = dialogView.findViewById<RadioButton>(R.id.radioModeBike)
        val radioModeWalk = dialogView.findViewById<RadioButton>(R.id.radioModeWalk)
        val spinnerProfiles = dialogView.findViewById<Spinner>(R.id.spinnerProfiles)
        val editProfileName = dialogView.findViewById<EditText>(R.id.editProfileName)

        if (batteryWh > 0.0) editBatteryWh.setText(String.format(Locale.US, "%.1f", batteryWh))
        if (whPerMile > 0.0) editWhPerMile.setText(String.format(Locale.US, "%.1f", whPerMile))
        if (chargePercent > 0.0) editChargePercent.setText(String.format(Locale.US, "%.1f", chargePercent))
        if (travelMode == MODE_WALKING) radioModeWalk.isChecked = true else radioModeBike.isChecked = true

        val labels = (0 until MAX_PEV_PROFILES).map { index ->
            prefs.getString(KEY_PROFILE_NAME_PREFIX + index, null)?.takeIf { it.isNotBlank() }
                ?: "Profile ${index + 1}"
        }

        spinnerProfiles.adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_item, labels).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerProfiles.setSelection(activeProfileIndex)
        editProfileName.setText(getActiveProfileName())

        spinnerProfiles.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                activeProfileIndex = position

                val name = prefs.getString(KEY_PROFILE_NAME_PREFIX + position, null)?.takeIf { it.isNotBlank() }
                    ?: "Profile ${position + 1}"
                editProfileName.setText(name)

                val profileBattery = prefs.getDouble(KEY_PROFILE_BATTERY_PREFIX + position)
                val profileWhpm = prefs.getDouble(KEY_PROFILE_WHPM_PREFIX + position)
                if (profileBattery > 0.0) editBatteryWh.setText(String.format(Locale.US, "%.1f", profileBattery))
                if (profileWhpm > 0.0) editWhPerMile.setText(String.format(Locale.US, "%.1f", profileWhpm))
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle("Vehicle settings")
            .setView(dialogView)
            .setPositiveButton("Save") { _, _ ->
                batteryWh = editBatteryWh.text?.toString().parseOrZero()
                whPerMile = editWhPerMile.text?.toString().parseOrZero()
                chargePercent = editChargePercent.text?.toString().parseOrZero().coerceIn(0.0, 100.0)
                travelMode = if (radioModeGroup.checkedRadioButtonId == R.id.radioModeWalk) {
                    MODE_WALKING
                } else {
                    MODE_BICYCLING
                }

                val profileName = editProfileName.text?.toString()?.trim().orEmpty()
                    .ifEmpty { "Profile ${activeProfileIndex + 1}" }

                prefs.edit()
                    .putDouble(KEY_BATTERY_WH, batteryWh)
                    .putDouble(KEY_WH_PER_MILE, whPerMile)
                    .putDouble(KEY_CHARGE_PERCENT, chargePercent)
                    .putString(KEY_TRAVEL_MODE, travelMode)
                    .putString(KEY_PROFILE_NAME_PREFIX + activeProfileIndex, profileName)
                    .putDouble(KEY_PROFILE_BATTERY_PREFIX + activeProfileIndex, batteryWh)
                    .putDouble(KEY_PROFILE_WHPM_PREFIX + activeProfileIndex, whPerMile)
                    .putInt(KEY_ACTIVE_PROFILE_INDEX, activeProfileIndex)
                    .apply()

                listener.onPevSettingsUpdated()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun String?.parseOrZero(): Double = this?.trim()?.toDoubleOrNull() ?: 0.0

    private fun SharedPreferences.getDouble(key: String): Double = Double.fromBits(getLong(key, 0L))

    private fun SharedPreferences.Editor.putDouble(key: String, value: Double): SharedPreferences.Editor {
        return putLong(key, value.toRawBits())
    }

    companion object {
        const val PREFS_NAME = "pev_prefs"
        const val MAX_PEV_PROFILES = 3

        private const val KEY_BATTERY_WH = "battery_wh"
        private const val KEY_WH_PER_MILE = "wh_per_mile"
        private const val KEY_CHARGE_PERCENT = "charge_percent"
        private const val KEY_PROFILE_NAME_PREFIX = "pev_profile_name_"
        private const val KEY_PROFILE_BATTERY_PREFIX = "pev_profile_batt_"
        private const val KEY_PROFILE_WHPM_PREFIX = "pev_profile_whpm_"
        private const val KEY_ACTIVE_PROFILE_INDEX = "pev_active_profile_index"
        private const val KEY_TRAVEL_MODE = "travel_mode"

        private const val MODE_BICYCLING = "bicycling"
        private const val MODE_WALKING = "walking"
    }
}
