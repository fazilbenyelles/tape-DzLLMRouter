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
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun chatCompletion(
        baseUrl: String,
        apiKey: String?,
        model: String,
        messages: List<Pair<String, String>>,
        maxTokens: Int = 1024,
        temperature: Double = 0.7
    ): Result<String> {
        if (baseUrl.isBlank()) return Result.failure(IOException("URL de base manquante"))
        val url = baseUrl.trimEnd('/') + "/chat/completions"
        val json = JSONObject().apply {
            put("model", model)
            put("max_tokens", maxTokens)
            put("temperature", temperature)
            put("messages", JSONArray().apply {
                messages.forEach { (role, content) ->
                    put(JSONObject().apply {
                        put("role", role)
                        put("content", content)
                    })
                }
            })
        }
        val body = json.toString().toRequestBody("application/json".toMediaType())
        val builder = Request.Builder().url(url).post(body)
        if (!apiKey.isNullOrBlank()) {
            builder.addHeader("Authorization", "Bearer $apiKey")
        }
        builder.addHeader("HTTP-Referer", "https://github.com/fazilbenyelles/tape-DzLLMRouter")
        builder.addHeader("X-Title", "DzLLMRouter")

        return try {
            client.newCall(builder.build()).execute().use { resp ->
                val text = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    val errMsg = try {
                        JSONObject(text).optJSONObject("error")?.optString("message")
                            ?: text.take(180)
                    } catch (_: Exception) {
                        text.take(180)
                    }
                    return Result.failure(IOException("HTTP ${resp.code}: $errMsg"))
                }
                val parsed = JSONObject(text)
                val content = parsed.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .optString("content", "")
                if (content.isBlank()) {
                    Result.failure(IOException("Réponse vide du modèle"))
                } else {
                    Result.success(content)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

private typealias JSONArray = org.json.JSONArray
