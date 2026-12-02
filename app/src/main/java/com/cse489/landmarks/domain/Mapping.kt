package com.cse489.landmarks.domain

import com.cse489.landmarks.data.local.LandmarkEntity
import com.cse489.landmarks.data.remote.LandmarkDto

/**
 * Converts a server row to a cache row. Returns null for rows we cannot show safely
 * (missing id/coordinates, or is_active = 0) so odd data never crashes the app.
 */
fun LandmarkDto.toEntityOrNull(): LandmarkEntity? {
    val id = id ?: return null
    if (isActive == 0) return null
    val lat = lat?.takeIf { it in -90.0..90.0 } ?: return null
    val lon = lon?.takeIf { it in -180.0..180.0 } ?: return null
    return LandmarkEntity(
        id = id,
        title = title?.takeIf { it.isNotBlank() } ?: "Untitled landmark",
        lat = lat,
        lon = lon,
        imagePath = image?.takeIf { it.isNotBlank() },
        visitCount = visitCount ?: 0,
        avgDistance = avgDistance,
        score = score ?: 0.0,
    )
}

/** Resolves the server's relative image path against the base URL. Null when there is nothing to load. */
fun imageUrl(baseUrl: String, path: String?): String? {
    val p = path?.trim().orEmpty()
    if (p.isEmpty() || p.equals("null", ignoreCase = true)) return null
    if (p.startsWith("http://") || p.startsWith("https://")) return p.replace(" ", "%20")
    return (baseUrl.trimEnd('/') + "/" + p.trimStart('/')).replace(" ", "%20")
}

fun formatDistance(meters: Double?): String = when {
    meters == null -> "—"
    meters >= 1000 -> String.format(java.util.Locale.US, "%.2f km", meters / 1000)
    else -> String.format(java.util.Locale.US, "%.1f m", meters)
}
