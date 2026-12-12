# GPS Ghost data and permissions

GPS Ghost runs on your Android device. The app has no user accounts, advertising, analytics or developer-operated backend. It uses Android's mock location APIs to publish selected positions to the system. Other apps with location access may receive those positions.

## On the device

Favorites, destination sets, simulation settings, recent selections, route geometry, progress and the latest session state are saved in private app storage. Session state includes the last simulated position, timestamps and interruption count. These records help the app resume a session and show connection statistics. Clearing app storage removes them.

**Export data** creates a readable JSON file at the destination you choose in Android's document picker. It contains favorites, destination sets and settings. A cloud folder may synchronize it to other devices. Delete the file separately when you no longer need it. Keep coordinates, exports and private addresses out of public issues.

## Network requests

| Action | Data and recipient |
| --- | --- |
| Open or move the map | OpenStreetMap tile servers receive the requested tile coordinates. These identify the viewed area and zoom level. [OSMF privacy policy](https://osmfoundation.org/wiki/Privacy_Policy) |
| Search for a city | The app searches a GeoNames index on the device first. An unmatched query or an explicit address search can go to the device's Android geocoder, which may use an external service. |
| Confirm a road route | FOSSGIS receives the selected start and destination coordinates. The service logs route requests. [Routing service and privacy information](https://routing.openstreetmap.de/about.html) |
| Run a simulation | Android test providers receive the selected position. On devices with Google Play services, GPS Ghost also submits simulated locations through the Google Play services location SDK. [Google privacy policy](https://policies.google.com/privacy) |

Network providers can also receive your IP address and technical information about the request. Direct paths, flight profiles, destination sets, terrain estimates and playback of loaded routes are calculated locally. Map tiles can still load while a route is visible.

## Android permissions

- **Mock location app** lets Android accept simulated locations. Android marks them as mock.
- **Approximate location** enables the Google Play services location integration. The app does not request the device's actual coordinates.
- **Notifications, foreground services and wake lock** keep an active session visible and support updates while the screen is off. You can turn the wake lock off in Settings.
- **Internet and network state** support maps, road routing and the connectivity indicator.

The connection timer measures successful submissions. Android may pause the process or deliver a different location to another app. The simulation kill switch cannot turn off device-wide location.
