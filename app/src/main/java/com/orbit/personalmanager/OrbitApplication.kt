package com.orbit.personalmanager

import android.app.Application
import com.orbit.personalmanager.data.DayStart

/** Loads settings every entry point needs (activity, widget, alarms) before any of them computes a date. */
class OrbitApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DayStart.load(this)
    }
}
