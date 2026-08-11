package com.example.pevplannersummer1

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class TripDbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(SQL_CREATE_TRIPS)
        db.execSQL(SQL_CREATE_CHARGING_SPOTS)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(SQL_CREATE_CHARGING_SPOTS)
        }
    }

    fun insertTrip(
        timestamp: Long,
        name: String,
        distanceKm: Double,
        distanceMiles: Double,
        availableWh: Double,
        neededWh: Double,
        maxMiles: Double,
        hasEnough: Boolean,
        startLat: Double,
        startLng: Double,
        endLat: Double,
        endLng: Double
    ): Long {
        val values = ContentValues().apply {
            put(COL_TIMESTAMP, timestamp)
            put(COL_NAME, name)
            put(COL_DISTANCE_KM, distanceKm)
            put(COL_DISTANCE_MILES, distanceMiles)
            put(COL_AVAILABLE_WH, availableWh)
            put(COL_NEEDED_WH, neededWh)
            put(COL_MAX_MILES, maxMiles)
            put(COL_HAS_ENOUGH, if (hasEnough) 1 else 0)
            put(COL_START_LAT, startLat)
            put(COL_START_LNG, startLng)
            put(COL_END_LAT, endLat)
            put(COL_END_LNG, endLng)
        }

        return writableDatabase.insert(TABLE_TRIPS, null, values)
    }

    fun getRecentTrips(limit: Int): Cursor {
        return readableDatabase.query(
            TABLE_TRIPS,
            null,
            null,
            null,
            null,
            null,
            "$COL_TIMESTAMP DESC",
            limit.toString()
        )
    }

    fun deleteAllTrips(): Int = writableDatabase.delete(TABLE_TRIPS, null, null)

    fun deleteTrip(id: Long): Int {
        return writableDatabase.delete(TABLE_TRIPS, "$COL_ID = ?", arrayOf(id.toString()))
    }

    fun insertChargingSpot(
        timestamp: Long,
        name: String,
        note: String,
        lat: Double,
        lng: Double
    ): Long {
        val values = ContentValues().apply {
            put(COL_CHG_TIMESTAMP, timestamp)
            put(COL_CHG_NAME, name)
            put(COL_CHG_NOTE, note)
            put(COL_CHG_LAT, lat)
            put(COL_CHG_LNG, lng)
        }

        return writableDatabase.insert(TABLE_CHARGING_SPOTS, null, values)
    }

    fun getAllChargingSpots(): Cursor {
        return readableDatabase.query(
            TABLE_CHARGING_SPOTS,
            null,
            null,
            null,
            null,
            null,
            "$COL_CHG_TIMESTAMP DESC"
        )
    }

    fun deleteChargingSpot(id: Long): Int {
        return writableDatabase.delete(TABLE_CHARGING_SPOTS, "$COL_CHG_ID = ?", arrayOf(id.toString()))
    }

    companion object {
        private const val DB_NAME = "trips.db"
        private const val DB_VERSION = 3

        const val TABLE_TRIPS = "trips"
        const val COL_ID = "_id"
        const val COL_TIMESTAMP = "timestamp"
        const val COL_NAME = "name"
        const val COL_DISTANCE_KM = "distance_km"
        const val COL_DISTANCE_MILES = "distance_miles"
        const val COL_AVAILABLE_WH = "available_wh"
        const val COL_NEEDED_WH = "needed_wh"
        const val COL_MAX_MILES = "max_miles"
        const val COL_HAS_ENOUGH = "has_enough"
        const val COL_START_LAT = "start_lat"
        const val COL_START_LNG = "start_lng"
        const val COL_END_LAT = "end_lat"
        const val COL_END_LNG = "end_lng"

        const val TABLE_CHARGING_SPOTS = "charging_spots"
        const val COL_CHG_ID = "_id"
        const val COL_CHG_TIMESTAMP = "timestamp"
        const val COL_CHG_NAME = "name"
        const val COL_CHG_NOTE = "note"
        const val COL_CHG_LAT = "lat"
        const val COL_CHG_LNG = "lng"

        private const val SQL_CREATE_TRIPS =
            "CREATE TABLE $TABLE_TRIPS (" +
                "$COL_ID INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "$COL_TIMESTAMP INTEGER NOT NULL, " +
                "$COL_NAME TEXT, " +
                "$COL_DISTANCE_KM REAL NOT NULL, " +
                "$COL_DISTANCE_MILES REAL NOT NULL, " +
                "$COL_AVAILABLE_WH REAL NOT NULL, " +
                "$COL_NEEDED_WH REAL NOT NULL, " +
                "$COL_MAX_MILES REAL NOT NULL, " +
                "$COL_HAS_ENOUGH INTEGER NOT NULL, " +
                "$COL_START_LAT REAL NOT NULL, " +
                "$COL_START_LNG REAL NOT NULL, " +
                "$COL_END_LAT REAL NOT NULL, " +
                "$COL_END_LNG REAL NOT NULL" +
                ");"

        private const val SQL_CREATE_CHARGING_SPOTS =
            "CREATE TABLE $TABLE_CHARGING_SPOTS (" +
                "$COL_CHG_ID INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "$COL_CHG_TIMESTAMP INTEGER NOT NULL, " +
                "$COL_CHG_NAME TEXT NOT NULL, " +
                "$COL_CHG_NOTE TEXT, " +
                "$COL_CHG_LAT REAL NOT NULL, " +
                "$COL_CHG_LNG REAL NOT NULL" +
                ");"
    }
}
