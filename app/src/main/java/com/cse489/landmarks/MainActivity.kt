package com.cse489.landmarks

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cse489.landmarks.ui.MainViewModel
import com.cse489.landmarks.ui.UiEvent
import com.cse489.landmarks.ui.activity.ActivityScreen
import com.cse489.landmarks.ui.activity.ActivityViewModel
import com.cse489.landmarks.ui.add.AddScreen
import com.cse489.landmarks.ui.add.AddViewModel
import com.cse489.landmarks.ui.factoryOf
import com.cse489.landmarks.ui.landmarks.LandmarksScreen
import com.cse489.landmarks.ui.landmarks.LandmarksViewModel
import com.cse489.landmarks.ui.map.MapScreen
import com.cse489.landmarks.ui.theme.LandmarksTheme
import kotlinx.coroutines.launch

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Map("map", "Map", Icons.Default.Map),
    Landmarks("landmarks", "Landmarks", Icons.AutoMirrored.Filled.List),
    Activity("activity", "Activity", Icons.Default.History),
    Add("add", "Add/View", Icons.Default.AddLocationAlt),
}

class MainActivity : ComponentActivity() {
    private val locator by lazy { ServiceLocator.get(this) }
    private val mainVm: MainViewModel by viewModels { factoryOf { MainViewModel(locator) } }
    private val landmarksVm: LandmarksViewModel by viewModels { factoryOf { LandmarksViewModel(locator) } }
    private val activityVm: ActivityViewModel by viewModels { factoryOf { ActivityViewModel(locator) } }
    private val addVm: AddViewModel by viewModels { factoryOf { AddViewModel(locator) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LandmarksTheme {
                AppRoot(mainVm, landmarksVm, activityVm, addVm, locator)
            }
        }
    }
}

@Composable
private fun AppRoot(
    mainVm: MainViewModel,
    landmarksVm: LandmarksViewModel,
    activityVm: ActivityViewModel,
    addVm: AddViewModel,
    locator: ServiceLocator,
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val isOnline by mainVm.isOnline.collectAsStateWithLifecycle()
    val syncHint by mainVm.syncHint.collectAsStateWithLifecycle()

    val snackbarHost = remember { SnackbarHostState() }
    var dialog by remember { mutableStateOf<UiEvent.Dialog?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(locator) {
        locator.messenger.events.collect { event ->
            when (event) {
                is UiEvent.Snack -> scope.launch {
                    val result = snackbarHost.showSnackbar(
                        message = event.message,
                        actionLabel = event.actionLabel,
                        withDismissAction = event.actionLabel == null,
                        duration = if (event.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) event.onAction?.invoke()
                }
                is UiEvent.Dialog -> dialog = event
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHost) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (!isOnline) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Offline — showing cached data",
                        modifier = Modifier.padding(6.dp).fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            NavHost(navController, startDestination = Tab.Map.route, modifier = Modifier.fillMaxSize()) {
                composable(Tab.Map.route) { MapScreen(landmarksVm) }
                composable(Tab.Landmarks.route) { LandmarksScreen(landmarksVm) }
                composable(Tab.Activity.route) { ActivityScreen(activityVm, syncHint) }
                composable(Tab.Add.route) { AddScreen(addVm) }
            }
        }
    }

    dialog?.let { d ->
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(d.title) },
            text = { Text(d.message) },
            confirmButton = {
                if (d.onRetry != null) {
                    TextButton(onClick = { dialog = null; d.onRetry.invoke() }) { Text("Retry") }
                } else {
                    TextButton(onClick = { dialog = null }) { Text("OK") }
                }
            },
            dismissButton = if (d.onRetry != null) {
                { TextButton(onClick = { dialog = null }) { Text("Cancel") } }
            } else {
                null
            },
        )
    }
}
