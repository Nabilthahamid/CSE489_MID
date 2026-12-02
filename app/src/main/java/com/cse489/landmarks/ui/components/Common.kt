package com.cse489.landmarks.ui.components

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.cse489.landmarks.BuildConfig
import com.cse489.landmarks.R
import com.cse489.landmarks.data.local.LandmarkEntity
import com.cse489.landmarks.domain.formatDistance
import com.cse489.landmarks.domain.imageUrl

/** Landmark image with placeholder, error and fallback (blank/odd path) drawables. */
@Composable
fun LandmarkImage(imagePath: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val placeholder = painterResource(R.drawable.ic_placeholder)
    val broken = painterResource(R.drawable.ic_broken_image)
    AsyncImage(
        model = imageUrl(BuildConfig.BASE_URL, imagePath),
        contentDescription = "Landmark image",
        modifier = modifier.clip(RoundedCornerShape(8.dp)),
        contentScale = contentScale,
        placeholder = placeholder,
        error = broken,
        fallback = placeholder,
    )
}

/**
 * Returns a function that runs [onGranted] right away if location permission is held,
 * otherwise asks for it first. Denial is reported through [onDenied].
 */
@Composable
fun rememberLocationGate(
    hasPermission: () -> Boolean,
    onDenied: () -> Unit,
    onGranted: () -> Unit,
): () -> Unit {
    val grantedState by rememberUpdatedState(onGranted)
    val deniedState by rememberUpdatedState(onDenied)
    val hasPermissionState by rememberUpdatedState(hasPermission)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) grantedState() else deniedState()
    }
    return remember(launcher) {
        {
            if (hasPermissionState()) {
                grantedState()
            } else {
                launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
    }
}

/** Bottom sheet with full landmark details. Used by both the Map and Landmarks tabs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LandmarkDetailSheet(
    landmark: LandmarkEntity,
    visiting: Boolean,
    onVisit: () -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LandmarkImage(landmark.imagePath, Modifier.fillMaxWidth().height(180.dp))
            Text(landmark.title, style = MaterialTheme.typography.headlineSmall)
            Text(
                "Score: ${"%.1f".format(landmark.score)}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text("Visits: ${landmark.visitCount}   •   Avg distance: ${formatDistance(landmark.avgDistance)}")
            Text("Location: ${"%.4f".format(landmark.lat)}, ${"%.4f".format(landmark.lon)}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onVisit, enabled = !visiting, modifier = Modifier.weight(1f)) {
                    Text(if (visiting) "Getting location…" else "Visit")
                }
                if (onDelete != null) {
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Delete") }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
