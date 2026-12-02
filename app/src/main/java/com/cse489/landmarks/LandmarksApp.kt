package com.cse489.landmarks

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import java.io.File

class LandmarksApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // osmdroid: identify ourselves to the tile server, keep its cache in app-private storage (no storage permission).
        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
        // Process may have been killed mid-sync: re-schedule leftover QUEUED/PENDING visits.
        val locator = ServiceLocator.get(this)
        appScope.launch { locator.visitRepository.ensureSyncScheduled() }
    }
}
