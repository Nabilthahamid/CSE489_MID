SMART GEO-TAGGED LANDMARKS  (CSE 489 Lab Exam, v5)
===================================================

1. PROJECT OVERVIEW
-------------------
A native Android app (Kotlin, Jetpack Compose) that lets a user browse, visit, add and delete
geo-tagged landmarks served by the faculty REST API:

    https://labs.anontech.info/cse489/exm3/api.php

Each landmark has a title, latitude/longitude, an image and a server-computed score. The app works
offline from a local Room cache, queues visits made without internet and syncs them with WorkManager.
No backend was built or modified; only the provided API is used.

How to set up and run
  1. Open the project in Android Studio (or use ./gradlew).
  2. Copy local.properties.example to local.properties (this file is git-ignored) and set:
         sdk.dir=<path to your Android SDK>
         API_KEY=<your personal API key>
     The key is read at build time into BuildConfig.API_KEY and appended to every request by an
     OkHttp interceptor. It is never hard-coded in source.
  3. Build / install:   ./gradlew assembleDebug      (APK: app/build/outputs/apk/debug)
  4. Unit tests:        ./gradlew testDebugUnitTest
  Requirements: JDK 17+, Android SDK platform 37, minSdk 26 device or emulator (with Google Play
  services, needed by the fused location provider).


2. FEATURES IMPLEMENTED
-----------------------
* Bottom navigation with exactly 4 tabs: Map, Landmarks, Activity, Add/View.
* Map (osmdroid / OpenStreetMap, no map key): centred on Bangladesh (23.685, 90.356, zoom 7); one
  marker per landmark; marker colour goes red -> yellow -> green with the score, normalised between
  the current min and max; tapping a marker opens a detail sheet (title, score, visits, average
  distance, image) with a Visit button; colour legend overlay.
* Landmarks list: title, score and image (Coil, with placeholder / error / fallback drawables);
  sort by score ascending/descending; minimum-score filter slider; pull-to-refresh; tap for a detail
  sheet with Visit and Delete.
* Visit flow: runtime location permission -> current GPS fix (getCurrentLocation, falls back to
  last known location; handles permission denied and GPS off) -> a Visit row is stored in Room with
  status QUEUED -> WorkManager sends it, receives a job_id and polls get_job_status until done ->
  the distance is shown in a Snackbar and on the Activity tab.
* Activity tab: recent visits (newest first) with landmark name, time and distance. Unfinished
  visits show a status chip (Queued / Processing / Failed); Failed rows have Retry.
* Add/View tab: Title, Latitude, Longitude (auto-filled from GPS when the tab opens, refresh
  button) and an image from the Photo Picker; input validation; images are downscaled/compressed to
  JPEG under 2 MB; uploaded as multipart/form-data. A "Recently deleted" list (kept locally) lets
  the user Restore soft-deleted landmarks.
* Soft delete with an Undo Snackbar that calls restore_landmark. Deleted items never appear in the
  list or on the map.
* Offline support: cached landmarks and visits, offline banner, queued visits, automatic sync.
* Error handling: Snackbars for success; AlertDialogs (with Retry where it makes sense) for errors;
  an inline error + Retry on the list; a dedicated "Invalid or expired API key" dialog for HTTP 403.
* Robustness: tolerant JSON parsing (quoted numbers, nulls, unknown keys, missing fields), rows
  that cannot be shown safely are skipped, odd/blank image paths fall back to a placeholder, and an
  open detail sheet closes itself if its landmark disappears after a refresh.

Not implemented: the optional CameraX capture (the Photo Picker is used for images).


3. API USAGE
------------
All calls go through one Retrofit interface (data/remote/LandmarksApi.kt). The key is appended as
?key=... by ApiKeyInterceptor. Image paths are relative ("uploads/123.jpg") and are prefixed with
the base URL to load them. Scores are never computed client-side.

  GET  api.php?action=get_landmarks         list of landmarks (id, title, lat, lon, image,
                                            is_active, visit_count, avg_distance, score)
  POST api.php?action=create_landmark       multipart/form-data: title, lat, lon + file part
                                            "image" (jpeg). Response {"id":"11"} (string id)
  POST api.php?action=delete_landmark       form-urlencoded field id  -> {"status":"deleted"}
  POST api.php?action=restore_landmark      form-urlencoded field id  -> {"status":"restored"}
  POST api.php?action=visit_landmark        JSON {landmark_id, user_lat, user_lon}
                                            -> {"job_id":42,"status":"pending"} (no distance yet)
  GET  api.php?action=get_job_status&job_id=42
                                            -> pending | done (+distance in metres) | failed

Every response is folded into a sealed ApiResult / ApiError type (Network, InvalidKey (403),
NotFound (404), Http, Malformed), so the rest of the app never handles raw exceptions.


4. OFFLINE STRATEGY
-------------------
* Room is the single source of truth. The UI only ever reads from Room through Flow; the network
  layer only writes into Room.
* Refreshing replaces the landmark cache inside one Room transaction, keeping locally soft-deleted
  rows so they can be restored. Landmarks and visits are cached, so the app shows data offline.
  A small banner shows "Offline - showing cached data" (driven by ConnectivityManager).
* Visits made offline are stored as QUEUED. Because the sync worker has a CONNECTED network
  constraint, WorkManager runs it automatically when the internet returns, even after the app was
  closed or the process was killed.
* Creating, deleting or restoring a landmark needs a connection; offline, a dialog says so.
* When connectivity returns the app also refreshes the landmark cache.


5. ARCHITECTURE USED
--------------------
MVVM + Repository with Room as the single source of truth and a manual ServiceLocator (no DI
framework).

  data/remote      Retrofit interface, DTOs with lenient serializers, API-key interceptor,
                   ApiResult/ApiError, safeApiCall
  data/local       Room entities (LandmarkEntity, VisitEntity), DAOs, database
  data/repository  LandmarkRepository, VisitRepository
  domain           pure Kotlin: ScoreColors, sort/filter, DTO mapping, validation, VisitScheduler
  work             VisitSyncEngine (logic), VisitSyncWorker + WorkManagerVisitScheduler
  util             location provider, connectivity observer, image compression
  ui               Compose screens + ViewModels: map, landmarks, activity, add, theme, components

Background work (one WorkManager mechanism, unique work "visit-sync"):
  VisitSyncWorker is a CoroutineWorker with a NetworkType.CONNECTED constraint and exponential
  backoff. It delegates to VisitSyncEngine, which (a) POSTs every QUEUED visit and stores the
  returned job_id with status PENDING, then (b) polls get_job_status for every PENDING job with a
  coroutine delay of about 3 s for up to about 60 s, then returns Result.retry(). On "done" it
  stores the distance and marks the row DONE and refreshes the landmarks (scores change). On
  "failed", HTTP 404 job_not_found, or HTTP 403, the row is marked FAILED with the message and is
  not retried forever. Network errors (IOException) cause Result.retry(). The Room rows are the
  truth, so work survives process death; the UI only observes WorkInfo for a "Syncing..." hint.
  The engine depends on small VisitStore / VisitRemote interfaces so it is unit-tested with fakes.

Unit tests (app/src/test): score-colour mapping, sort/filter, DTO mapping and lenient JSON, error
mapping, input validation, image sampling math, and the sync engine (done, polling, timeout,
offline, 404/403, server-side failure, retry limits).


6. CHALLENGES FACED
-------------------
* Asynchronous visits: the distance is not in the visit response, so a job id has to be stored and
  polled reliably, even across app restarts. Solved by persisting status transitions
  (QUEUED -> PENDING -> DONE/FAILED) in Room and doing all polling in a WorkManager worker.
* Avoiding duplicate or lost visits when WorkManager replaces a running worker: the part that
  stores a freshly issued job_id runs in NonCancellable. (A process kill in the instant between the
  server's reply and the database write could still duplicate one visit; this window is tiny.)
* Loosely typed backend data: numbers may arrive as strings, fields may be null, and the create
  response id is a string. Custom lenient serializers and defensive mapping prevent crashes.
* Multipart upload: raw JSON leaves $_FILES empty, so create_landmark uses @Multipart with a
  compressed JPEG file part (max 2 MB).
* Keeping soft-deleted landmarks restorable: the API only lists active landmarks, so deleted rows
  are flagged locally and survive cache refreshes.
* Map: osmdroid inside Compose needs manual lifecycle handling (onResume/onPause/onDetach).
* Toolchain: only Android platform 37.0 was installed, so Compose BOM 2026.09.00 was chosen
  (newer Compose releases need compileSdk 37.1).
