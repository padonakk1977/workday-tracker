package com.kirill.workdaytracker.wear

import android.content.Intent
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/** Receives the workday list from the phone and stores it locally. */
class WatchSyncService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        var changed = false
        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            if (event.dataItem.uri.path != WearSync.PATH_WORKDAYS) continue
            val dates = DataMapItem.fromDataItem(event.dataItem).dataMap
                .getStringArrayList(WearSync.KEY_DATES) ?: continue
            if (WorkdayStore.merge(this, dates).isNotEmpty()) changed = true
        }
        if (changed) {
            sendBroadcast(Intent(WorkdayStore.ACTION_UPDATED).setPackage(packageName))
        }
    }
}
