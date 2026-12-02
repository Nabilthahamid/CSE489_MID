package com.cse489.landmarks.ui.landmarks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cse489.landmarks.ServiceLocator
import com.cse489.landmarks.data.local.LandmarkEntity
import com.cse489.landmarks.data.remote.ApiError
import com.cse489.landmarks.data.remote.ApiResult
import com.cse489.landmarks.data.remote.userMessage
import com.cse489.landmarks.domain.SortOrder
import com.cse489.landmarks.domain.applyListOptions
import com.cse489.landmarks.util.LocationResult
import com.cse489.landmarks.util.errorMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Shared by the Map and Landmarks tabs. Reads only from Room via Flow. */
class LandmarksViewModel(private val locator: ServiceLocator) : ViewModel() {
    private val repo = locator.landmarkRepository
    private val visits = locator.visitRepository
    private val messenger = locator.messenger

    val allLandmarks: StateFlow<List<LandmarkEntity>> =
        repo.landmarks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _minScore = MutableStateFlow(0.0)
    val minScore: StateFlow<Double> = _minScore.asStateFlow()

    private val _order = MutableStateFlow(SortOrder.SCORE_DESC)
    val order: StateFlow<SortOrder> = _order.asStateFlow()

    val listItems: StateFlow<List<LandmarkEntity>> =
        combine(allLandmarks, _minScore, _order) { list, min, order -> list.applyListOptions(min, order) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    /** Inline (non-modal) error for the list screen; cleared on the next successful refresh. */
    private val _inlineError = MutableStateFlow<String?>(null)
    val inlineError: StateFlow<String?> = _inlineError.asStateFlow()

    private val _visiting = MutableStateFlow(false)
    val visiting: StateFlow<Boolean> = _visiting.asStateFlow()

    private val _selectedId = MutableStateFlow<Long?>(null)
    val selectedId: StateFlow<Long?> = _selectedId.asStateFlow()

    /** Resolved against the live cache, so it becomes null if the landmark vanishes under an open detail view. */
    val selected: StateFlow<LandmarkEntity?> = combine(allLandmarks, _selectedId) { list, id ->
        id?.let { wanted -> list.firstOrNull { it.id == wanted } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        refresh(userInitiated = false)
    }

    fun select(id: Long?) {
        _selectedId.value = id
    }

    fun setMinScore(value: Double) {
        _minScore.value = value.coerceAtLeast(0.0)
    }

    fun toggleOrder() {
        _order.value = if (_order.value == SortOrder.SCORE_DESC) SortOrder.SCORE_ASC else SortOrder.SCORE_DESC
    }

    fun refresh(userInitiated: Boolean = true) {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            when (val r = repo.refresh()) {
                is ApiResult.Success -> _inlineError.value = null
                is ApiResult.Failure -> handleRefreshFailure(r.error, userInitiated)
            }
            _isRefreshing.value = false
        }
    }

    private fun handleRefreshFailure(error: ApiError, userInitiated: Boolean) {
        _inlineError.value = error.userMessage()
        when (error) {
            ApiError.InvalidKey -> messenger.error(error)
            is ApiError.Network -> if (userInitiated) messenger.snack("Offline — showing cached landmarks")
            else -> if (userInitiated) messenger.error(error) { refresh() }
        }
    }

    fun visit(landmark: LandmarkEntity) {
        if (_visiting.value) return
        viewModelScope.launch {
            _visiting.value = true
            when (val loc = locator.locationProvider.current()) {
                is LocationResult.Success -> {
                    visits.queueVisit(landmark, loc.lat, loc.lon)
                    messenger.snack(
                        if (locator.connectivity.isOnline.value) "Visit to ${landmark.title} sent — waiting for the result…"
                        else "You're offline — visit to ${landmark.title} is queued and will sync automatically",
                    )
                }
                else -> messenger.dialog("Can't visit yet", loc.errorMessage().orEmpty())
            }
            _visiting.value = false
        }
    }

    fun onLocationPermissionDenied() {
        messenger.dialog("Location permission needed", LocationResult.PermissionDenied.errorMessage().orEmpty())
    }

    fun delete(landmark: LandmarkEntity) {
        if (!locator.connectivity.isOnline.value) {
            messenger.dialog("Connection required", "Deleting a landmark needs an internet connection. Try again when you're online.")
            return
        }
        viewModelScope.launch {
            when (val r = repo.delete(landmark.id)) {
                is ApiResult.Success -> {
                    _selectedId.value = null
                    messenger.snack("Deleted ${landmark.title}", "Undo") { restore(landmark.id, landmark.title) }
                }
                is ApiResult.Failure -> messenger.error(r.error) { delete(landmark) }
            }
        }
    }

    fun restore(id: Long, title: String? = null) {
        if (!locator.connectivity.isOnline.value) {
            messenger.dialog("Connection required", "Restoring a landmark needs an internet connection. Try again when you're online.")
            return
        }
        viewModelScope.launch {
            when (val r = repo.restore(id)) {
                is ApiResult.Success -> messenger.snack("Restored ${title ?: "landmark"}")
                is ApiResult.Failure -> messenger.error(r.error) { restore(id, title) }
            }
        }
    }
}
