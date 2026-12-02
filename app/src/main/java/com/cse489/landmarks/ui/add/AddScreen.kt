package com.cse489.landmarks.ui.add

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.cse489.landmarks.ServiceLocator
import com.cse489.landmarks.ui.components.LandmarkImage
import com.cse489.landmarks.ui.components.rememberLocationGate

@Composable
fun AddScreen(vm: AddViewModel) {
    val form by vm.form.collectAsStateWithLifecycle()
    val deleted by vm.deleted.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val locator = remember { ServiceLocator.get(context) }

    val fetchLocation = rememberLocationGate(
        hasPermission = { locator.locationProvider.hasPermission() },
        onDenied = vm::onLocationPermissionDenied,
        onGranted = vm::fillLocation,
    )
    // Auto-fill GPS when the tab opens (only if the form has no coordinates yet).
    LaunchedEffect(Unit) { if (vm.form.value.lat.isBlank()) fetchLocation() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.onImage(uri) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text("Add a landmark", style = MaterialTheme.typography.titleLarge) }
        item {
            OutlinedTextField(
                value = form.title,
                onValueChange = vm::onTitle,
                label = { Text("Title") },
                isError = form.titleError != null,
                supportingText = form.titleError?.let { { Text(it) } },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                OutlinedTextField(
                    value = form.lat,
                    onValueChange = vm::onLat,
                    label = { Text("Latitude") },
                    isError = form.latError != null,
                    supportingText = form.latError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = form.lon,
                    onValueChange = vm::onLon,
                    label = { Text("Longitude") },
                    isError = form.lonError != null,
                    supportingText = form.lonError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = fetchLocation, enabled = !form.locating, modifier = Modifier.padding(top = 8.dp)) {
                    if (form.locating) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.MyLocation, contentDescription = "Refresh GPS location")
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Text(if (form.imageUri == null) "Choose image" else "Change image")
                }
                form.imageError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                form.imageUri?.let {
                    AsyncImage(
                        model = it,
                        contentDescription = "Selected image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(8.dp)),
                    )
                }
            }
        }
        item {
            Button(onClick = vm::submit, enabled = !form.submitting, modifier = Modifier.fillMaxWidth()) {
                if (form.submitting) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Text("  Uploading…")
                } else {
                    Text("Create landmark")
                }
            }
        }

        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
        item { Text("Recently deleted", style = MaterialTheme.typography.titleLarge) }
        if (deleted.isEmpty()) {
            item { Text("Nothing deleted. Landmarks you delete appear here so you can restore them.", style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(deleted, key = { it.id }) { l ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LandmarkImage(l.imagePath, Modifier.size(48.dp))
                    Text(l.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { vm.restore(l) }) { Text("Restore") }
                }
            }
        }
    }
}
