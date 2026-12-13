package com.kirill.workdaytracker.wear

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Data Layer helpers of the watch app. */
object WearSync {
    const val PATH_WORKDAYS = "/workdays"
    const val PATH_MARK = "/mark_workday"
    const val PATH_REQUEST = "/request_sync"
    const val KEY_DATES = "dates"
    const val KEY_TIMESTAMP = "timestamp"

    private const val TAG = "WearSync"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Puts the full list of marked dates to the Data Layer (delivered when the phone is reachable). */
    fun pushWorkdays(context: Context) {
        try {
            val app = context.applicationContext
            val request = PutDataMapRequest.create(PATH_WORKDAYS)
            val dates = ArrayList<String>(WorkdayStore.getAll(app).sorted())
            request.dataMap.putStringArrayList(KEY_DATES, dates)
            request.dataMap.putLong(KEY_TIMESTAMP, System.currentTimeMillis())
            val putRequest = request.asPutDataRequest().setUrgent()
            Wearable.getDataClient(app).putDataItem(putRequest)
                .addOnFailureListener { e -> Log.w(TAG, "putDataItem failed", e) }
        } catch (e: Exception) {
            Log.w(TAG, "pushWorkdays failed", e)
        }
    }

    /** Syncs the mark made on the watch: Data Layer item + direct message to every connected node. */
    fun sendMark(context: Context, isoDate: String) {
        val app = context.applicationContext
        pushWorkdays(app)
        scope.launch {
            sendToAllNodes(app, PATH_MARK, isoDate.toByteArray(Charsets.UTF_8))
        }
    }

    /** Reads /workdays items from the Data Layer, merges them, then asks the phone for a fresh sync. */
    fun refresh(context: Context, onChanged: () -> Unit) {
        val app = context.applicationContext
        scope.launch {
            var changed = false
            try {
                val uri = Uri.Builder().scheme("wear").path(PATH_WORKDAYS).build()
                val buffer = Wearable.getDataClient(app).getDataItems(uri).await()
                try {
                    for (item in buffer) {
                        val dates = DataMapItem.fromDataItem(item).dataMap.getStringArrayList(KEY_DATES)
                        if (dates != null && WorkdayStore.merge(app, dates).isNotEmpty()) {
                            changed = true
                        }
                    }
                } finally {
                    buffer.release()
                }
            } catch (e: Exception) {
                Log.w(TAG, "reading data items failed", e)
            }
            sendToAllNodes(app, PATH_REQUEST, ByteArray(0))
            if (changed) onChanged()
        }
    }

    private suspend fun sendToAllNodes(app: Context, path: String, payload: ByteArray) {
        try {
            val nodes = Wearable.getNodeClient(app).connectedNodes.await()
            val messageClient = Wearable.getMessageClient(app)
            for (node in nodes) {
                try {
                    messageClient.sendMessage(node.id, path, payload).await()
                } catch (e: Exception) {
                    Log.w(TAG, "sendMessage to " + node.displayName + " failed", e)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "no connected nodes", e)
        }
    }
}
