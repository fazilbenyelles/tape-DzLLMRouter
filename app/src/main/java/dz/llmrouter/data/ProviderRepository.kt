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
            if (!customBaseUrl.isNullOrBlank()) {
                putString("url_$providerId", customBaseUrl)
            } else {
                remove("url_$providerId")
            }
            remove("status_$providerId")
            remove("tested_$providerId")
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
            .remove("status_$providerId")
            .remove("tested_$providerId")
            .remove("synced_$providerId")
            .apply()
    }

    fun isProviderEnabled(providerId: String): Boolean = prefs.getBoolean("enabled_$providerId", true)

    fun setProviderEnabled(providerId: String, enabled: Boolean) {
        prefs.edit().putBoolean("enabled_$providerId", enabled).apply()
    }

    fun getTestStatus(providerId: String): String = prefs.getString("status_$providerId", "") ?: ""
    fun getTestedAt(providerId: String): String = prefs.getString("tested_$providerId", "") ?: ""

    fun setTestResult(providerId: String, ok: Boolean, time: String) {
        prefs.edit()
            .putString("status_$providerId", if (ok) "SAINE" else "ERREUR")
            .putString("tested_$providerId", time)
            .apply()
    }

    fun listConfiguredKeyedProviders(): List<String> {
        val ids = mutableSetOf<String>()
        for (k in prefs.all.keys) {
            if (k.startsWith("key_")) {
                val id = k.removePrefix("key_")
                val key = prefs.getString(k, null)
                if (id == "custom") {
                    if (!key.isNullOrBlank() || !getCustomBaseUrl("custom").isNullOrBlank()) ids.add("custom")
                } else if (!key.isNullOrBlank()) {
                    ids.add(id)
                }
            }
        }
        if (!getCustomBaseUrl("custom").isNullOrBlank()) ids.add("custom")
        return ids.toList()
    }

    fun listConfiguredProviders(): List<String> {
        val set = listConfiguredKeyedProviders().toMutableSet()
        DefaultProviders.list.filter { !it.requiresKey && it.baseUrl.isNotBlank() }.forEach { set.add(it.id) }
        return set.toList()
    }

    fun getSelectedModelId(): String = prefs.getString("selected_model", "auto") ?: "auto"
    fun setSelectedModelId(modelId: String) {
        prefs.edit().putString("selected_model", modelId).apply()
    }

    fun maskKey(key: String?): String {
        if (key.isNullOrBlank()) return "sans clé"
        return if (key.length <= 4) "....$key" else "....${key.takeLast(4)}"
    }

    fun saveSyncedModels(providerId: String, models: List<String>) {
        val arr = JSONArray()
        models.forEach { arr.put(it) }
        prefs.edit().putString("synced_$providerId", arr.toString()).apply()
    }

    fun getSyncedModels(providerId: String): List<String> {
        val raw = prefs.getString("synced_$providerId", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "")
                if (s.isNotBlank()) out.add(s)
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getAllSyncedModels(): List<AiModel> {
        val out = mutableListOf<AiModel>()
        for (pid in listConfiguredProviders()) {
            val list = getSyncedModels(pid)
            list.forEach { apiId ->
                out.add(DefaultModels.dynamicModel(pid, apiId))
            }
        }
        return out.distinctBy { it.id }
    }

    fun getLastSyncTime(): String = prefs.getString("last_sync_time", "") ?: ""
    fun setLastSyncTime(time: String) {
        prefs.edit().putString("last_sync_time", time).apply()
    }

    fun exportConfig(): String {
        val providers = JSONObject()
        for (k in prefs.all.keys) {
            if (k.startsWith("key_")) {
                val id = k.removePrefix("key_")
                providers.put(id, JSONObject().apply {
                    put("key", prefs.getString(k, "") ?: "")
                    put("label", prefs.getString("label_$id", "") ?: "")
                    put("url", prefs.getString("url_$id", "") ?: "")
                    put("enabled", prefs.getBoolean("enabled_$id", true))
                })
            }
        }
        val root = JSONObject().apply {
            put("app", "FazilBnLLMAPI")
            put("providers", providers)
        }
        return root.toString(2)
    }

    fun importConfig(jsonStr: String): Boolean {
        return try {
            val root = JSONObject(jsonStr)
            val providers = root.optJSONObject("providers") ?: return false
            val keys = providers.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val o = providers.getJSONObject(id)
                saveKey(
                    providerId = id,
                    apiKey = o.optString("key", ""),
                    label = o.optString("label", "Clé $id"),
                    customBaseUrl = o.optString("url", "").ifBlank { null }
                )
                setProviderEnabled(id, o.optBoolean("enabled", true))
            }
            true
        } catch (_: Exception) {
            false
        }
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
