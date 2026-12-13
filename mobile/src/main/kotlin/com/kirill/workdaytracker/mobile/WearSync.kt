package com.kirill.workdaytracker.mobile

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable

/** Pushes the set of marked workdays to the watch through the Wearable Data Layer. */
object WearSync {
    const val PATH_WORKDAYS = "/workdays"
    const val PATH_MARK = "/mark_workday"
    const val PATH_REQUEST = "/request_sync"
    const val KEY_DATES = "dates"
    const val KEY_TIMESTAMP = "timestamp"

    private const val TAG = "WearSync"

    fun pushWorkdays(context: Context) {
        try {
            val app = context.applicationContext
            val request = PutDataMapRequest.create(PATH_WORKDAYS)
            val dates = ArrayList<String>(WorkdayStore.getAll(app).sorted())
            request.dataMap.putStringArrayList(KEY_DATES, dates)
            // The timestamp makes every push unique, so delivery is always triggered.
            request.dataMap.putLong(KEY_TIMESTAMP, System.currentTimeMillis())
            val putRequest = request.asPutDataRequest().setUrgent()
            Wearable.getDataClient(app).putDataItem(putRequest)
                .addOnFailureListener { e -> Log.w(TAG, "putDataItem failed", e) }
        } catch (e: Exception) {
            Log.w(TAG, "pushWorkdays failed", e)
        }
    }
}
