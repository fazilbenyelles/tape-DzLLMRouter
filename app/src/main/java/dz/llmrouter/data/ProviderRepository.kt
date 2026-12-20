package dz.llmrouter.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class ProviderRepository(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context,
        "dz_llm_secure_prefs",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveKey(providerId: String, apiKey: String, label: String) {
        prefs.edit().putString("key_$providerId", apiKey).putString("label_$providerId", label).apply()
    }

    fun getKey(providerId: String): String? = prefs.getString("key_$providerId", null)
    fun getLabel(providerId: String): String? = prefs.getString("label_$providerId", null)
    fun removeKey(providerId: String) {
        prefs.edit().remove("key_$providerId").remove("label_$providerId").apply()
    }
    fun listConfiguredProviders(): List<String> =
        prefs.all.keys.filter { it.startsWith("key_") }.map { it.removePrefix("key_") }
}
