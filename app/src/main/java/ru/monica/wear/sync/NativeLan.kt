package ru.monica.wear.sync

import androidx.annotation.Keep
import org.json.JSONObject

@Keep object NativeLan {
    init { System.loadLibrary("monica_wear_sync") }
    @JvmStatic private external fun nativeRequest(request: String): String?
    fun request(value: JSONObject): JSONObject {
        val envelope = JSONObject(nativeRequest(value.toString()) ?: throw SyncException("native_unavailable"))
        if (!envelope.optBoolean("ok")) throw SyncException(envelope.optString("error", "sync_failed"))
        return envelope.getJSONObject("data")
    }
    fun call(operation: String, vararg fields: Pair<String, Any?>): JSONObject = request(JSONObject().put("operation", operation).apply { fields.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) } })
}
class SyncException(val code: String) : java.io.IOException(code)
