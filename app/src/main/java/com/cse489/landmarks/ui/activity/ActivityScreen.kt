package com.cse489.landmarks.ui.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cse489.landmarks.data.local.VisitEntity
import com.cse489.landmarks.data.local.VisitStatus
import com.cse489.landmarks.domain.formatDistance
import java.text.DateFormat
import java.util.Date

@Composable
fun ActivityScreen(vm: ActivityViewModel, syncHint: String?) {
    val visits by vm.visits.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        if (syncHint != null) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(syncHint, style = MaterialTheme.typography.labelLarge)
                if (syncHint.startsWith("Syncing")) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }
        if (visits.isEmpty()) {
            Text(
                "No visits yet. Open a landmark and tap Visit.",
                modifier = Modifier.padding(32.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visits, key = { it.localId }) { visit -> VisitRow(visit, onRetry = { vm.retry(visit) }) }
            }
        }
    }
}

private val timeFormat: DateFormat = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)

@Composable
private fun VisitRow(visit: VisitEntity, onRetry: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(visit.landmarkTitle, style = MaterialTheme.typography.titleMedium)
                    Text(timeFormat.format(Date(visit.createdAt)), style = MaterialTheme.typography.bodySmall)
                }
                when (visit.status) {
                    VisitStatus.DONE -> Text(
                        formatDistance(visit.distance),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    VisitStatus.QUEUED -> SuggestionChip(onClick = {}, label = { Text("Queued") })
                    VisitStatus.PENDING -> SuggestionChip(onClick = {}, label = { Text("Processing") })
                    VisitStatus.FAILED -> SuggestionChip(onClick = {}, label = { Text("Failed") })
                }
            }
            if (visit.status == VisitStatus.FAILED) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        visit.errorMessage ?: "Visit failed",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
            }
        }
    }
}
