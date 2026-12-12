# GPS Ghost

**[Download the latest APK](https://github.com/LKWFahrer300KMH/GPS-Ghost/releases/latest)** · [Deutsche Anleitung](README.de.md) · [Privacy](PRIVACY.md) · [Report a bug](https://github.com/LKWFahrer300KMH/GPS-Ghost/issues/new)

GPS Ghost is a location simulator for Android 8 and newer. Pick a point, follow a road or fly between saved destinations. You can change the route, speed and altitude while a simulation is running. The interface follows your device language and supports English and German.

<p align="center">
  <img src="docs/screenshots/places.png" width="30%" alt="Searching for Paris and placing a pin near the Seine">
  <img src="docs/screenshots/route.png" width="30%" alt="Preview of a 22 km road route from Paris to Versailles">
  <img src="docs/screenshots/stats.png" width="30%" alt="Live connection statistics with elapsed time, GPS altitude and estimated ground elevation">
</p>

Maps © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). Road directions by [FOSSGIS / OSRM](https://routing.openstreetmap.de/about.html).

## Get started

1. Download the **.apk** under **Assets** on the [release page](https://github.com/LKWFahrer300KMH/GPS-Ghost/releases/latest). Open it on your phone. Android may ask you to allow installation from the browser or file manager you used.
2. Enable Android **Developer options**. On most phones, tap **Build number** seven times under **About phone**.
3. In **Developer options → Select mock location app**, choose **GPS Ghost** and switch on device location.
4. Search for a city or tap the map. Press **Start simulation** for a fixed point, or **Plan movement** to select a destination and preview a route.

On devices with Google Play services, grant approximate location access while using the app when prompted. Allow notifications to see the running session and its stop control.

## Change a running session

| To do this | Use |
| --- | --- |
| Move to another fixed point | Select a new map pin, search result or favorite, then tap **Move here**. |
| Start a drive or flight | Select **Plan movement**, pick a destination, calculate the route and tap **Start movement**. Your existing simulation continues during planning. |
| Stay at the current position | Open **ⓘ → Hold current position**. |
| Repeat a route | Enable **Travel back and forth along this route**. |
| Explore multiple places | Save favorites with the star, then create a **Destination set**. Choose the order, repetition and travel mode. |
| Adjust height or speed | Open **Settings**. Changes apply on the next location update. |
| End the session | Choose **ⓘ → Stop simulation** or use the notification. |

Direct paths and flights use the latest confirmed position when you start moving. Road routes and destination sets follow their prepared starting points.

## Connection info

**ⓘ** shows the last accepted position, time since the last update, uninterrupted duration, interruption count and location providers. GPS Ghost requests an update about every two seconds. A gap longer than 8.5 seconds, a failed submission or a detected service restart breaks the streak.

The optional simulation kill switch pauses movement, attempts to disable test providers during an interruption and retries the connection. Android controls background scheduling and device-wide location. Other apps can receive cached or real positions. The timer only measures updates accepted by the providers.

## Offline use and data transfer

The built-in city index, straight paths, flights, saved routes and elevation model work offline. The map uses OpenStreetMap tiles. Street addresses may use your device's geocoder. Road routing sends the selected endpoints to FOSSGIS after confirmation. See [data and permissions](PRIVACY.md) for details.

**Use terrain elevation** estimates ground height from a global grid with roughly 9 km north–south spacing. Individual streets and steep terrain can differ substantially. GPS Ghost converts the estimate to a WGS84 altitude and adds the flight profile when flying. You can also set a manual GPS altitude.

**Settings → Export data** saves favorites, destination sets and settings in a readable JSON file. **Import data** adds missing locations and sets and applies the saved settings. Keep the file private. The public release installs alongside the original private test build. Use the same export and import steps to transfer your data.

## Build locally

Open the project in Android Studio with JDK 17 or a compatible bundled runtime and Android SDK 35. From the repository root, run `./gradlew assembleDebug` on macOS or Linux, or `.\gradlew.bat assembleDebug` on Windows. The APK is written to `app/build/outputs/apk/debug/`. The debug build has a separate app ID and the label **GPS Ghost (Test)**.

The official release package is `io.github.lkwfahrer300kmh.gpsghost`. Its signing certificate SHA-256 fingerprint is `751d48f87d86c20474409f8a2f72f8fd5d299c765d7f3183a01b9ae206782c1e`. Each release includes a separate SHA-256 checksum for the APK file.

## Data and third-party software

- [Leaflet 1.9.4](app/src/main/assets/leaflet/LICENSE) renders the map. Please respect the [OpenStreetMap tile policy](https://operations.osmfoundation.org/policies/tiles/) and [FOSSGIS routing limits](https://routing.openstreetmap.de/about.html).
- The city index is derived from [GeoNames](https://www.geonames.org/) under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The elevation data uses NOAA ETOPO5, Natural Earth and EGM96. [Data sources and modifications](app/src/main/assets/QUELLEN.txt)
- The app integrates [Google Play services location](https://developers.google.com/android/reference/com/google/android/gms/location/FusedLocationProviderClient). The Gradle Wrapper is distributed under [Apache 2.0](docs/licenses/Apache-2.0.txt).

The project source is publicly visible. No open-source license has been selected for the original app code. Third-party components retain their own licenses.
