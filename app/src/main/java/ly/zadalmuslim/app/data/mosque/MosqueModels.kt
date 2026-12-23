package ly.zadalmuslim.app.data.mosque

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.Locale

/**
 * External Maps launcher for nearby mosques (zero Maps SDK billing, zero Overpass dependency).
 * Fallback chain:
 *  1) Google Maps app (`geo:lat,lon?q=mosque`)
 *  2) Any maps app supporting `geo:` (`geo:lat,lon?q=mosque`)
 *  3) Web browser (`https://www.google.com/maps/search/mosque/@lat,lon,15z`)
 */
object MosqueNavigationHelper {
    const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
    const val MOSQUE_SEARCH_QUERY = "mosque"

    fun buildNearbyGeoUri(latitude: Double, longitude: Double): Uri {
        val latStr = "%.5f".format(Locale.US, latitude)
        val lonStr = "%.5f".format(Locale.US, longitude)
        return Uri.parse("geo:$latStr,$lonStr?q=$MOSQUE_SEARCH_QUERY")
    }

    fun buildGoogleMapsNearbyIntent(latitude: Double, longitude: Double): Intent =
        Intent(Intent.ACTION_VIEW, buildNearbyGeoUri(latitude, longitude)).apply {
            setPackage(GOOGLE_MAPS_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun buildGenericGeoNearbyIntent(latitude: Double, longitude: Double): Intent =
        Intent(Intent.ACTION_VIEW, buildNearbyGeoUri(latitude, longitude)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun buildWebFallbackUrl(latitude: Double, longitude: Double): String {
        val latStr = "%.5f".format(Locale.US, latitude)
        val lonStr = "%.5f".format(Locale.US, longitude)
        return "https://www.google.com/maps/search/$MOSQUE_SEARCH_QUERY/@$latStr,$lonStr,15z"
    }

    fun buildWebFallbackIntent(latitude: Double, longitude: Double): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(buildWebFallbackUrl(latitude, longitude))).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun openNearbyMosquesInGoogleMaps(
        context: Context,
        latitude: Double,
        longitude: Double,
        launcher: (Intent) -> Boolean = { intent ->
            runCatching { context.startActivity(intent) }.isSuccess
        }
    ): Boolean {
        val candidates = listOf(
            buildGoogleMapsNearbyIntent(latitude, longitude),
            buildGenericGeoNearbyIntent(latitude, longitude),
            buildWebFallbackIntent(latitude, longitude)
        )
        return candidates.any { launcher(it) }
    }
}
