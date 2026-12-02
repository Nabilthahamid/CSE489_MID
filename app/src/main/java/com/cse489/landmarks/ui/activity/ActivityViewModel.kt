package com.cse489.landmarks.ui.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cse489.landmarks.ServiceLocator
import com.cse489.landmarks.data.local.VisitEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ActivityViewModel(private val locator: ServiceLocator) : ViewModel() {
    val visits: StateFlow<List<VisitEntity>> =
        locator.visitRepository.recentVisits.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun retry(visit: VisitEntity) {
        viewModelScope.launch { locator.visitRepository.retry(visit.localId) }
    }
}
