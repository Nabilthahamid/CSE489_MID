package com.cse489.landmarks.domain

data class LandmarkInput(val title: String, val lat: Double, val lon: Double)

sealed interface InputValidation {
    data class Valid(val input: LandmarkInput) : InputValidation
    data class Invalid(val titleError: String? = null, val latError: String? = null, val lonError: String? = null, val imageError: String? = null) :
        InputValidation
}

fun validateLandmarkInput(title: String, lat: String, lon: String, hasImage: Boolean): InputValidation {
    val t = title.trim()
    val latV = lat.trim().toDoubleOrNull()
    val lonV = lon.trim().toDoubleOrNull()
    val titleError = if (t.isEmpty()) "Title is required" else if (t.length > 100) "Title is too long (max 100)" else null
    val latError = when {
        latV == null -> "Enter a valid latitude"
        latV !in -90.0..90.0 -> "Latitude must be between -90 and 90"
        else -> null
    }
    val lonError = when {
        lonV == null -> "Enter a valid longitude"
        lonV !in -180.0..180.0 -> "Longitude must be between -180 and 180"
        else -> null
    }
    val imageError = if (!hasImage) "Choose an image" else null
    return if (titleError == null && latError == null && lonError == null && imageError == null) {
        InputValidation.Valid(LandmarkInput(t, latV!!, lonV!!))
    } else {
        InputValidation.Invalid(titleError, latError, lonError, imageError)
    }
}
