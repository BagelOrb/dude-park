# Location

## Provider
We use the framework `LocationManager` with the `gps` provider, not Google
Play Services' `FusedLocationProviderClient`.

- The goal is to prove that the **GPS** works, so we ask the GPS chip directly
  rather than a fused mix of Wi-Fi, cell and GPS.
- It needs no Google Play Services, so it also works on de-Googled phones and
  emulators without Play.

Trade-off: a first fix can take tens of seconds, and it usually doesn't come
indoors. The fused provider would be faster and better on battery; revisit this
if the app grows past a proof of concept.

## Getting a fix
- Android 11+ (API 30): `LocationManager.getCurrentLocation(GPS_PROVIDER, …)`.
- Older versions: `requestSingleUpdate(GPS_PROVIDER, …)`.
- On launch the screen first shows the last known GPS fix (if any), then
  requests a fresh one. **Refresh** requests a fresh one again.

## Permissions
- Manifest: `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION` (Android 12+
  requires asking for both together).
- Asked at runtime on launch and when **Refresh** is tapped without permission.
- If the user grants only approximate location, we say that GPS needs
  precise location.
- No background location: we only read location while the screen is open.
