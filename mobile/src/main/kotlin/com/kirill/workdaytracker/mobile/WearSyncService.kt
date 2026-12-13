package com.kirill.workdaytracker.mobile

import android.content.Intent
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import java.time.LocalDate

/** Receives marks / sync requests from the watch even when the app is closed. */
class WearSyncService : WearableListenerService() {

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (messageEvent.path) {
            WearSync.PATH_MARK -> handleMark(String(messageEvent.data, Charsets.UTF_8))
            WearSync.PATH_REQUEST -> WearSync.pushWorkdays(this)
            else -> super.onMessageReceived(messageEvent)
        }
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val added = ArrayList<String>()
        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            if (event.dataItem.uri.path != WearSync.PATH_WORKDAYS) continue
            val dates = DataMapItem.fromDataItem(event.dataItem).dataMap
                .getStringArrayList(WearSync.KEY_DATES) ?: continue
            added.addAll(WorkdayStore.merge(this, dates))
        }
        if (added.isNotEmpty()) {
            CalendarHelper.ensureEvents(this, added)
            notifyUpdated()
        }
    }

    private fun handleMark(raw: String) {
        val date = WorkdayStore.parse(raw) ?: return
        if (!WorkdayStore.isWorkDay(date)) return
        // Tolerate small clock/timezone skew, but never accept dates further in the future.
        if (date.isAfter(LocalDate.now().plusDays(1))) return

        if (WorkdayStore.mark(this, date)) {
            CalendarHelper.addAllDayEvent(this, date)
            notifyUpdated()
        }
        // Always push, so phone and watch converge even if the mark was already known.
        WearSync.pushWorkdays(this)
    }

    private fun notifyUpdated() {
        sendBroadcast(Intent(WorkdayStore.ACTION_UPDATED).setPackage(packageName))
    }
}
