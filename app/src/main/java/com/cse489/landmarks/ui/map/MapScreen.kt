package com.cse489.landmarks.ui.map

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cse489.landmarks.R
import com.cse489.landmarks.data.local.LandmarkEntity
import com.cse489.landmarks.domain.ScoreColors
import com.cse489.landmarks.ui.landmarks.LandmarkDetailHost
import com.cse489.landmarks.ui.landmarks.LandmarksViewModel
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

private val BANGLADESH_CENTER = GeoPoint(23.685, 90.356)
private const val BANGLADESH_ZOOM = 7.0

@Composable
fun MapScreen(vm: LandmarksViewModel) {
    val landmarks by vm.allLandmarks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
            controller.setZoom(BANGLADESH_ZOOM)
            controller.setCenter(BANGLADESH_CENTER)
        }
    }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onDetach()
        }
    }

    val minScore = landmarks.minOfOrNull { it.score } ?: 0.0
    val maxScore = landmarks.maxOfOrNull { it.score } ?: 0.0

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { mapView },
            update = { map -> renderMarkers(context, map, landmarks, minScore, maxScore, onSelect = vm::select) },
        )
        Legend(minScore, maxScore, Modifier.align(Alignment.TopEnd).padding(12.dp))
    }

    LandmarkDetailHost(vm)
}

private fun renderMarkers(
    context: Context,
    map: MapView,
    landmarks: List<LandmarkEntity>,
    min: Double,
    max: Double,
    onSelect: (Long?) -> Unit,
) {
    map.overlays.clear()
    landmarks.forEach { l ->
        val marker = Marker(map).apply {
            position = GeoPoint(l.lat, l.lon)
            title = l.title
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            ContextCompat.getDrawable(context, R.drawable.ic_pin)?.mutate()?.let {
                it.setTint(ScoreColors.colorForScore(l.score, min, max))
                icon = it
            }
            setOnMarkerClickListener { _, _ ->
                onSelect(l.id) // details open in a bottom sheet with a Visit button
                true
            }
        }
        map.overlays.add(marker)
    }
    map.invalidate()
}

/** Small legend: red (low) -> yellow -> green (high), labelled with the current min/max score. */
@Composable
private fun Legend(min: Double, max: Double, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(10.dp), tonalElevation = 4.dp, shadowElevation = 2.dp) {
        Column(Modifier.padding(10.dp)) {
            Text("Score", style = MaterialTheme.typography.labelMedium)
            Box(
                Modifier.width(120.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(
                    Brush.horizontalGradient(
                        listOf(Color(ScoreColors.RED), Color(ScoreColors.YELLOW), Color(ScoreColors.GREEN)),
                    ),
                ),
            )
            Row(Modifier.width(120.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Low ${"%.0f".format(min)}", style = MaterialTheme.typography.labelSmall)
                Text("High ${"%.0f".format(max)}", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
