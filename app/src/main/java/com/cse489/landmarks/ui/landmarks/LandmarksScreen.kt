package com.cse489.landmarks.ui.landmarks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cse489.landmarks.ServiceLocator
import com.cse489.landmarks.data.local.LandmarkEntity
import com.cse489.landmarks.domain.SortOrder
import com.cse489.landmarks.domain.formatDistance
import com.cse489.landmarks.ui.components.LandmarkDetailSheet
import com.cse489.landmarks.ui.components.LandmarkImage
import com.cse489.landmarks.ui.components.rememberLocationGate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LandmarksScreen(vm: LandmarksViewModel) {
    val items by vm.listItems.collectAsStateWithLifecycle()
    val all by vm.allLandmarks.collectAsStateWithLifecycle()
    val minScore by vm.minScore.collectAsStateWithLifecycle()
    val order by vm.order.collectAsStateWithLifecycle()
    val refreshing by vm.isRefreshing.collectAsStateWithLifecycle()
    val inlineError by vm.inlineError.collectAsStateWithLifecycle()

    val maxScore = (all.maxOfOrNull { it.score } ?: 0.0).coerceAtLeast(0.0)

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilterChip(
                    selected = true,
                    onClick = vm::toggleOrder,
                    label = { Text(if (order == SortOrder.SCORE_DESC) "Score: high → low" else "Score: low → high") },
                    leadingIcon = {
                        Icon(
                            if (order == SortOrder.SCORE_DESC) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                            contentDescription = "Toggle sort order",
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
                Text("${items.size} of ${all.size}", style = MaterialTheme.typography.labelMedium)
            }
            Text("Minimum score: ${"%.1f".format(minScore)}", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = minScore.toFloat().coerceIn(0f, maxScore.toFloat()),
                onValueChange = { vm.setMinScore(it.toDouble()) },
                valueRange = 0f..maxScore.toFloat().coerceAtLeast(0.01f),
                enabled = maxScore > 0.0,
            )
        }

        inlineError?.let { message ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.refresh() }) { Text("Retry") }
            }
        }

        PullToRefreshBox(isRefreshing = refreshing, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(16.dp),
            ) {
                if (items.isEmpty()) {
                    item {
                        Text(
                            if (all.isEmpty()) "No landmarks yet. Pull down to refresh." else "No landmarks match the minimum score.",
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
                items(items, key = { it.id }) { landmark ->
                    LandmarkRow(landmark, onClick = { vm.select(landmark.id) })
                }
            }
        }
    }

    LandmarkDetailHost(vm)
}

@Composable
private fun LandmarkRow(landmark: LandmarkEntity, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LandmarkImage(landmark.imagePath, Modifier.size(72.dp))
            Column(Modifier.weight(1f)) {
                Text(landmark.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Score ${"%.1f".format(landmark.score)}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${landmark.visitCount} visits • avg ${formatDistance(landmark.avgDistance)}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/**
 * Detail sheet shared by the Map and Landmarks tabs. Closes itself if the landmark disappears
 * from the cache (deleted elsewhere, refresh) while it is open.
 */
@Composable
fun LandmarkDetailHost(vm: LandmarksViewModel) {
    val selectedId by vm.selectedId.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val visiting by vm.visiting.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val locator = remember { ServiceLocator.get(context) }
    var pending by remember { mutableStateOf<LandmarkEntity?>(null) }

    LaunchedEffect(selectedId, selected) {
        if (selectedId != null && selected == null) vm.select(null)
    }

    val startVisit = rememberLocationGate(
        hasPermission = { locator.locationProvider.hasPermission() },
        onDenied = vm::onLocationPermissionDenied,
        onGranted = { pending?.let { vm.visit(it) } },
    )

    selected?.let { landmark ->
        LandmarkDetailSheet(
            landmark = landmark,
            visiting = visiting,
            onVisit = {
                pending = landmark
                startVisit()
            },
            onDelete = { vm.delete(landmark) },
            onDismiss = { vm.select(null) },
        )
    }
}
