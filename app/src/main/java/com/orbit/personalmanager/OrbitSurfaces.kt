package com.orbit.personalmanager

import android.content.Context
import com.orbit.personalmanager.reminder.ReminderReceiver
import com.orbit.personalmanager.widget.TodayWidgetProvider

/** Invalidate both projections after a committed change, including edits outside Today. */
internal fun refreshOrbitSurfaces(context: Context) {
    TodayWidgetProvider.enqueueRefresh(context)
    ReminderReceiver.refresh(context)
}
