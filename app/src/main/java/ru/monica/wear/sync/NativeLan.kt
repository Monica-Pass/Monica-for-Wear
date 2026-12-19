package ru.monica.wear.sync

import androidx.annotation.Keep
import org.json.JSONObject

@Keep object NativeLan {
    // Keep loading inside the request error boundary so a failed load cannot poison the class.
    private val library = lazy { System.loadLibrary("monica_wear_sync") }
    @JvmStatic private external fun nativeRequest(request: String): String?
    fun request(value: JSONObject): JSONObject {
        val response = try {
            library.value
            nativeRequest(value.toString())
        } catch (error: UnsatisfiedLinkError) {
            throw SyncException("native_unavailable").apply { initCause(error) }
        }
        val envelope = JSONObject(response ?: throw SyncException("native_unavailable"))
        if (!envelope.optBoolean("ok")) throw SyncException(envelope.optString("error", "sync_failed"))
        return envelope.getJSONObject("data")
    }
    fun call(operation: String, vararg fields: Pair<String, Any?>): JSONObject = request(JSONObject().put("operation", operation).apply { fields.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) } })
}
class SyncException(val code: String) : java.io.IOException(code)
