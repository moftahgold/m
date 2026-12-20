package ly.zadalmuslim.app.data.mosque

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder

data class MosqueEntity(
    val id: String,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val distanceMeters: Double,
    val phone: String = "",
    val website: String = "",
    val sourceName: String = SOURCE_OSM_OVERPASS
) {
    companion object {
        const val SOURCE_OSM_OVERPASS = "OpenStreetMap (Overpass API)"
    }
}

enum class MosqueSearchStatus {
    IDLE,
    LOADING,
    SUCCESS,
    EMPTY,
    NO_INTERNET,
    STALE_CACHE,
    LOCATION_DENIED,
    ERROR
}

data class MosqueSearchResult(
    val status: MosqueSearchStatus = MosqueSearchStatus.IDLE,
    val mosques: List<MosqueEntity> = emptyList(),
    val radiusMeters: Int = 3000,
    val centerLatitude: Double = 0.0,
    val centerLongitude: Double = 0.0,
    val updatedAtMillis: Long = 0L,
    val sourceName: String = MosqueEntity.SOURCE_OSM_OVERPASS,
    val messageAr: String? = null,
    val isFromCache: Boolean = false
)

/**
 * Abstraction layer for nearby-mosque data providers so the initial Overpass API
 * implementation can be replaced later with a production backend or commercial provider.
 */
interface MosqueDataSource {
    suspend fun searchNearbyMosques(
        latitude: Double,
        longitude: Double,
        radiusMeters: Int = 3000,
        forceRefresh: Boolean = false
    ): MosqueSearchResult
}

object MosqueNavigationHelper {
    fun buildDirectionsIntent(mosque: MosqueEntity): Intent {
        val encodedName = Uri.encode(mosque.name.ifBlank { "مسجد" })
        val geoUri = Uri.parse("geo:${mosque.latitude},${mosque.longitude}?q=${mosque.latitude},${mosque.longitude}($encodedName)")
        return Intent(Intent.ACTION_VIEW, geoUri)
    }

    fun buildFallbackWebUrl(mosque: MosqueEntity): String {
        val latLon = "${mosque.latitude},${mosque.longitude}"
        val encoded = URLEncoder.encode(latLon, "UTF-8")
        return "https://www.openstreetmap.org/?mlat=${mosque.latitude}&mlon=${mosque.longitude}#map=17/${mosque.latitude}/${mosque.longitude}&q=$encoded"
    }

    fun openMosqueDirections(context: Context, mosque: MosqueEntity): Boolean {
        val geoIntent = buildDirectionsIntent(mosque).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedGeo = runCatching {
            context.startActivity(geoIntent)
        }.isSuccess
        if (openedGeo) return true

        val fallbackIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(buildFallbackWebUrl(mosque))
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(fallbackIntent)
        }.isSuccess
    }

    fun openNearbyMosquesInGoogleMaps(
        context: Context,
        latitude: Double,
        longitude: Double
    ): Boolean {
        val latStr = "%.5f".format(java.util.Locale.US, latitude)
        val lonStr = "%.5f".format(java.util.Locale.US, longitude)
        val geoUri = Uri.parse("geo:$latStr,$lonStr?q=${Uri.encode("مساجد")}")
        val mapsIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(mapsIntent) }.isSuccess) return true

        val anyGeoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(anyGeoIntent) }.isSuccess) return true

        val webUrl = "https://www.google.com/maps/search/mosques/@$latStr,$lonStr,14z"
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(webIntent) }.isSuccess
    }
}
