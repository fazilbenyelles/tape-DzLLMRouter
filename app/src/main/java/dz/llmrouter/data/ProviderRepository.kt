package dz.llmrouter.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

data class RequestLog(
    val timestamp: Long,
    val providerId: String,
    val providerName: String,
    val modelId: String,
    val modelName: String,
    val success: Boolean,
    val latencyMs: Long,
    val message: String
)

class ProviderRepository(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context,
        "dz_llm_secure_prefs",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    private val logPrefs = context.getSharedPreferences("dz_llm_logs", Context.MODE_PRIVATE)

    fun saveKey(providerId: String, apiKey: String, label: String, customBaseUrl: String? = null) {
        prefs.edit().apply {
            putString("key_$providerId", apiKey)
            putString("label_$providerId", label)
            if (customBaseUrl != null) {
                putString("url_$providerId", customBaseUrl)
            }
        }.apply()
    }

    fun getKey(providerId: String): String? = prefs.getString("key_$providerId", null)
    fun getLabel(providerId: String): String? = prefs.getString("label_$providerId", null)
    fun getCustomBaseUrl(providerId: String): String? = prefs.getString("url_$providerId", null)

    fun removeKey(providerId: String) {
        prefs.edit()
            .remove("key_$providerId")
            .remove("label_$providerId")
            .remove("url_$providerId")
            .apply()
    }

    fun listConfiguredProviders(): List<String> {
        return prefs.all.keys
            .filter { it.startsWith("key_") || it.startsWith("url_") }
            .map { it.substringAfter("_") }
            .filter { id ->
                val p = DefaultProviders.find(id)
                !getKey(id).isNullOrBlank() || (p != null && !p.requiresKey) || !getCustomBaseUrl(id).isNullOrBlank()
            }
            .distinct()
    }

    fun getSelectedModelId(): String = prefs.getString("selected_model", "auto") ?: "auto"
    fun setSelectedModelId(modelId: String) {
        prefs.edit().putString("selected_model", modelId).apply()
    }

    fun addLog(entry: RequestLog) {
        val arr = try {
            JSONArray(logPrefs.getString("logs", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        val obj = JSONObject().apply {
            put("ts", entry.timestamp)
            put("pid", entry.providerId)
            put("pname", entry.providerName)
            put("mid", entry.modelId)
            put("mname", entry.modelName)
            put("ok", entry.success)
            put("lat", entry.latencyMs)
            put("msg", entry.message.take(200))
        }
        val newArr = JSONArray()
        newArr.put(obj)
        val max = minOf(arr.length(), 49)
        for (i in 0 until max) newArr.put(arr.get(i))
        logPrefs.edit().putString("logs", newArr.toString()).apply()
    }

    fun getLogs(): List<RequestLog> {
        val result = mutableListOf<RequestLog>()
        try {
            val arr = JSONArray(logPrefs.getString("logs", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                result.add(
                    RequestLog(
                        timestamp = o.optLong("ts"),
                        providerId = o.optString("pid"),
                        providerName = o.optString("pname"),
                        modelId = o.optString("mid"),
                        modelName = o.optString("mname"),
                        success = o.optBoolean("ok"),
                        latencyMs = o.optLong("lat"),
                        message = o.optString("msg")
                    )
                )
            }
        } catch (_: Exception) {}
        return result
    }

    fun clearLogs() {
        logPrefs.edit().putString("logs", "[]").apply()
    }
}
