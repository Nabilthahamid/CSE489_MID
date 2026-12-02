package com.cse489.landmarks.ui.add

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cse489.landmarks.ServiceLocator
import com.cse489.landmarks.data.local.LandmarkEntity
import com.cse489.landmarks.data.remote.ApiResult
import com.cse489.landmarks.domain.InputValidation
import com.cse489.landmarks.domain.validateLandmarkInput
import com.cse489.landmarks.util.LocationResult
import com.cse489.landmarks.util.errorMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.Locale

data class AddFormState(
    val title: String = "",
    val lat: String = "",
    val lon: String = "",
    val imageUri: Uri? = null,
    val titleError: String? = null,
    val latError: String? = null,
    val lonError: String? = null,
    val imageError: String? = null,
    val locating: Boolean = false,
    val submitting: Boolean = false,
)

class AddViewModel(private val locator: ServiceLocator) : ViewModel() {
    private val repo = locator.landmarkRepository
    private val messenger = locator.messenger

    private val _form = MutableStateFlow(AddFormState())
    val form: StateFlow<AddFormState> = _form.asStateFlow()

    val deleted: StateFlow<List<LandmarkEntity>> =
        repo.deletedLandmarks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onTitle(v: String) = _form.update { it.copy(title = v, titleError = null) }
    fun onLat(v: String) = _form.update { it.copy(lat = v, latError = null) }
    fun onLon(v: String) = _form.update { it.copy(lon = v, lonError = null) }
    fun onImage(uri: Uri?) = _form.update { it.copy(imageUri = uri, imageError = null) }

    /** Auto-fetch GPS. The caller must have requested the permission first. */
    fun fillLocation() {
        if (_form.value.locating) return
        viewModelScope.launch {
            _form.update { it.copy(locating = true) }
            when (val loc = locator.locationProvider.current()) {
                is LocationResult.Success -> _form.update {
                    it.copy(lat = coord(loc.lat), lon = coord(loc.lon), latError = null, lonError = null)
                }
                else -> messenger.snack(loc.errorMessage().orEmpty())
            }
            _form.update { it.copy(locating = false) }
        }
    }

    fun onLocationPermissionDenied() {
        messenger.snack("Location permission denied — enter coordinates manually.")
    }

    fun submit() {
        val f = _form.value
        if (f.submitting) return
        when (val v = validateLandmarkInput(f.title, f.lat, f.lon, f.imageUri != null)) {
            is InputValidation.Invalid -> _form.update {
                it.copy(titleError = v.titleError, latError = v.latError, lonError = v.lonError, imageError = v.imageError)
            }
            is InputValidation.Valid -> {
                if (!locator.connectivity.isOnline.value) {
                    messenger.dialog("Connection required", "Creating a landmark needs an internet connection. Try again when you're online.")
                    return
                }
                upload(v.input.title, v.input.lat, v.input.lon, f.imageUri!!)
            }
        }
    }

    private fun upload(title: String, lat: Double, lon: Double, uri: Uri) {
        viewModelScope.launch {
            _form.update { it.copy(submitting = true) }
            try {
                val file = locator.imageCompressor.compress(uri)
                try {
                    when (val r = repo.create(title, lat, lon, file)) {
                        is ApiResult.Success -> {
                            messenger.snack("Landmark \"$title\" created (id ${r.value})")
                            _form.value = AddFormState(lat = coord(lat), lon = coord(lon))
                        }
                        is ApiResult.Failure -> messenger.error(r.error) { upload(title, lat, lon, uri) }
                    }
                } finally {
                    file.delete()
                }
            } catch (e: IOException) {
                messenger.dialog("Image problem", e.message ?: "The selected image could not be prepared for upload.")
            } catch (e: OutOfMemoryError) {
                messenger.dialog("Image problem", "The selected image is too large to process.")
            }
            _form.update { it.copy(submitting = false) }
        }
    }

    private fun coord(v: Double) = String.format(Locale.US, "%.6f", v)

    fun restore(landmark: LandmarkEntity) {
        if (!locator.connectivity.isOnline.value) {
            messenger.dialog("Connection required", "Restoring a landmark needs an internet connection. Try again when you're online.")
            return
        }
        viewModelScope.launch {
            when (val r = repo.restore(landmark.id)) {
                is ApiResult.Success -> messenger.snack("Restored ${landmark.title}")
                is ApiResult.Failure -> messenger.error(r.error) { restore(landmark) }
            }
        }
    }
}
