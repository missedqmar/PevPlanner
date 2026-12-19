# PEV Planner

PEV Planner is an Android trip-planning prototype for personal electric vehicles. It combines Google Maps routing with vehicle-specific battery and efficiency estimates, saved charging spots, recorded rides, and local trip history.

## Features

- Search for a destination or select one on the map
- Compare alternative walking or bicycling routes
- Estimate trip distance, energy use, and range at the current charge
- Configure battery capacity, efficiency, charge level, and vehicle profile
- Add charging stops and organize multi-stop trips
- Record traveled distance and review locally saved trip history
- Switch map styles and collapse the trip-details panel

## How the range estimate works

A 500 Wh battery at 50% charge has 250 Wh available. At 20 Wh per mile, that gives 12.5 miles of estimated range. A 7.5-mile route would use 150 Wh. The app compares the energy needed for the entire route with the charge available at departure.

If directions are unavailable, the app uses straight-line distances between stops. The actual route can be longer. The model assumes constant efficiency and does not account for hills, weather, or energy added at charging stops.

## Requirements

- Android Studio with JDK 17
- Android SDK 36
- A device or emulator running Android 15 (API 35) or newer
- A Google Maps Platform API key

## Local setup

1. Clone the repository and open it in Android Studio.
2. Create or update `local.properties` in the project root.
3. Keep the normal Android SDK entry and add your Maps key.

   ```properties
   sdk.dir=C\:\\path\\to\\your\\Android\\Sdk
   MAPS_API_KEY=your_key_here
   ```

4. Enable Maps SDK for Android and the Directions API in the Google Cloud project for that key.
5. Build and run the `app` configuration.

`local.properties` is intentionally ignored and must never be committed. Restrict production keys to the smallest possible set of applications and APIs. The current prototype calls the Google Directions web service directly from the Android client; a production deployment should proxy web-service requests through a secured backend rather than ship an unrestricted web-service credential in the app.

## Build and test

Run the unit tests and build the debug APK from PowerShell on Windows.

```powershell
.\gradlew.bat test
.\gradlew.bat assembleDebug
```

On macOS or Linux, run the wrapper through the shell.

```bash
sh gradlew test
sh gradlew assembleDebug
```

The [battery tests](app/src/test/java/com/example/pevplannersummer1/BatterySettingsTest.kt) run on the JVM without a Maps key or emulator. They cover partial and full charge, an empty battery, the exact range boundary, and invalid inputs.

For a device check, save the example vehicle above and pick a destination. Try saving a charge above 100% and check that the dialog stays open. Switch to another profile and tap Cancel. The original profile should still be selected. With location permission granted, tap Record and then Stop to see the recorded distance.

## Data storage

Vehicle preferences, charging spots, and trip history are stored locally on the device with shared preferences and SQLite. The project does not include user trip data, API keys, signing keys, or machine-specific Android Studio configuration.

## Project status

This repository contains an actively developed prototype. Validate routing, permissions, backup behavior, and API-key architecture before treating it as production-ready.
