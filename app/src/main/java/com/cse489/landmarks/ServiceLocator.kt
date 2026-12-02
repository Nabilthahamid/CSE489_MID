package com.cse489.landmarks

import android.content.Context
import com.cse489.landmarks.data.local.AppDatabase
import com.cse489.landmarks.data.remote.ApiFactory
import com.cse489.landmarks.data.repository.LandmarkRepository
import com.cse489.landmarks.data.repository.VisitRepository
import com.cse489.landmarks.ui.UiMessenger
import com.cse489.landmarks.util.ConnectivityObserver
import com.cse489.landmarks.util.ImageCompressor
import com.cse489.landmarks.util.LocationProvider
import com.cse489.landmarks.work.ApiVisitRemote
import com.cse489.landmarks.work.RoomVisitStore
import com.cse489.landmarks.work.VisitSyncEngine
import com.cse489.landmarks.work.WorkManagerVisitScheduler
import okhttp3.OkHttpClient

/** Manual dependency container; simpler to keep correct than a DI framework for an app this size. */
class ServiceLocator private constructor(context: Context) {
    private val appContext = context.applicationContext

    val httpClient: OkHttpClient by lazy { ApiFactory.createClient() }
    private val api by lazy { ApiFactory.createApi(httpClient) }
    private val database by lazy { AppDatabase.build(appContext) }

    val scheduler by lazy { WorkManagerVisitScheduler(appContext) }
    val landmarkRepository by lazy { LandmarkRepository(api, database.landmarkDao()) }
    val visitRepository by lazy { VisitRepository(database.visitDao(), scheduler) }
    val connectivity by lazy { ConnectivityObserver(appContext) }
    val locationProvider by lazy { LocationProvider(appContext) }
    val imageCompressor by lazy { ImageCompressor(appContext) }
    val messenger by lazy { UiMessenger() }

    val visitSyncEngine by lazy {
        VisitSyncEngine(
            store = RoomVisitStore(database.visitDao()),
            remote = ApiVisitRemote(api),
            onVisitCompleted = { landmarkRepository.refresh() },
        )
    }

    companion object {
        @Volatile private var instance: ServiceLocator? = null

        fun get(context: Context): ServiceLocator =
            instance ?: synchronized(this) { instance ?: ServiceLocator(context).also { instance = it } }
    }
}
