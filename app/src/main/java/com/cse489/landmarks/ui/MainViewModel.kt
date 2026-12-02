package com.cse489.landmarks.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.cse489.landmarks.ServiceLocator
import com.cse489.landmarks.data.local.VisitStatus
import com.cse489.landmarks.domain.formatDistance
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** App-wide state: connectivity, background-sync hint, and visit-completion notifications. */
class MainViewModel(private val locator: ServiceLocator) : ViewModel() {
    private val messenger = locator.messenger
    private val visits = locator.visitRepository

    val isOnline: StateFlow<Boolean> = locator.connectivity.isOnline

    /** UI hint derived from WorkInfo. The Room rows are the truth; this is only a label. */
    val syncHint: StateFlow<String?> = combine(
        locator.scheduler.workInfos(),
        visits.openCount,
        isOnline,
    ) { infos, open, online ->
        when {
            open == 0 -> null
            infos.any { it.state == WorkInfo.State.RUNNING } -> "Syncing visits…"
            !online -> "Waiting for network — visits will sync automatically"
            else -> "Sync scheduled"
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // Announce visit results as they land in Room (the worker may finish while the app is open).
        viewModelScope.launch {
            val lastStatus = HashMap<Long, VisitStatus>()
            var seeded = false
            visits.recentVisits.collect { rows ->
                if (seeded) {
                    for (v in rows) {
                        val before = lastStatus[v.localId]
                        if (before != null && before != v.status) {
                            when (v.status) {
                                VisitStatus.DONE ->
                                    messenger.snack("Visited ${v.landmarkTitle}: ${formatDistance(v.distance)} away")
                                VisitStatus.FAILED -> messenger.snack(
                                    "Visit to ${v.landmarkTitle} failed: ${v.errorMessage ?: "unknown error"}",
                                    actionLabel = "Retry",
                                    onAction = { viewModelScope.launch { visits.retry(v.localId) } },
                                )
                                else -> Unit
                            }
                        }
                    }
                }
                rows.forEach { lastStatus[it.localId] = it.status }
                seeded = true
            }
        }
        // When connectivity returns: refresh the cache and make sure queued visits are scheduled.
        viewModelScope.launch {
            var wasOnline = isOnline.value
            isOnline.collect { online ->
                if (online && !wasOnline) {
                    visits.ensureSyncScheduled()
                    locator.landmarkRepository.refresh()
                }
                wasOnline = online
            }
        }
    }
}
