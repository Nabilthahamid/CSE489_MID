package com.cse489.landmarks.domain

/** Abstraction over WorkManager so repositories can be tested without Android. */
interface VisitScheduler {
    /** [replace] = true restarts any running sync so brand-new visits are picked up immediately. */
    fun enqueue(replace: Boolean)
}
