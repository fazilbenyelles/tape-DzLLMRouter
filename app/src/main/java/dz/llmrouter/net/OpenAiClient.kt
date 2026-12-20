package dz.llmrouter.net

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class OpenAiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun chatCompletion(
        baseUrl: String,
        apiKey: String?,
        model: String,
        messages: List<Pair<String, String>>,
        maxTokens: Int = 1024
    ): Result<String> {
        val url = baseUrl.trimEnd('/') + "/chat/completions"
        val json = JSONObject().apply {
            put("model", model)
            put("max_tokens", maxTokens)
            put("messages", org.json.JSONArray().apply {
                messages.forEach { (role, content) ->
                    put(JSONObject().apply { put("role", role); put("content", content) })
                }
            })
        }
        val body = json.toString().toRequestBody("application/json".toMediaType())
        val builder = Request.Builder().url(url).post(body)
        if (!apiKey.isNullOrBlank()) builder.addHeader("Authorization", "Bearer $apiKey")
        return try {
            client.newCall(builder.build()).execute().use { resp ->
                val text = resp.body?.string() ?: ""
                if (!resp.isSuccessful) return Result.failure(IOException("HTTP ${resp.code}: $text"))
                val parsed = JSONObject(text)
                val content = parsed.getJSONArray("choices")
                    .getJSONObject(0).getJSONObject("message").getString("content")
                Result.success(content)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
