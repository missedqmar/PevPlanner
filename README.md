# PEV Planner

PEV Planner is an Android trip-planning prototype for personal electric vehicles. It combines Google Maps routing with vehicle-specific battery and efficiency estimates, saved charging spots, recorded rides, and local trip history.

## Features

- Search for a destination or select one on the map
- Compare alternative walking or bicycling routes
- Estimate distance, travel time, energy use, and remaining charge
- Configure battery capacity, efficiency, charge level, and vehicle profile
- Add charging stops and organize multi-stop trips
- Record traveled distance and review locally saved trip history
- Switch map styles and collapse the trip-details panel

## Requirements

- Android Studio with JDK 17
- Android SDK 36
- A device or emulator running Android 15 (API 35) or newer
- A Google Maps Platform API key

## Local setup

1. Clone the repository and open it in Android Studio.
2. Create or update `local.properties` in the project root.
3. Keep the normal Android SDK entry and add your Maps key:

   ```properties
   sdk.dir=C\:\\path\\to\\your\\Android\\Sdk
   MAPS_API_KEY=your_key_here
   ```

4. Enable the Google Maps services used by the app in the key's Google Cloud project.
5. Build and run the `app` configuration.

`local.properties` is intentionally ignored and must never be committed. Restrict production keys to the smallest possible set of applications and APIs. The current prototype calls the Google Directions web service directly from the Android client; a production deployment should proxy web-service requests through a secured backend rather than ship an unrestricted web-service credential in the app.

## Build and test

On Windows:

```powershell
.\gradlew.bat test
.\gradlew.bat assembleDebug
```

On macOS or Linux:

```bash
./gradlew test
./gradlew assembleDebug
```

## Data storage

Vehicle preferences, charging spots, and trip history are stored locally on the device with shared preferences and SQLite. The project does not include user trip data, API keys, signing keys, or machine-specific Android Studio configuration.

## Project status

This repository contains an actively developed prototype. Validate routing, permissions, backup behavior, and API-key architecture before treating it as production-ready.
