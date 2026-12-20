package dz.llmrouter.net

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class OpenAiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun buildChatUrl(baseUrl: String): String {
        val trimmed = baseUrl.trimEnd('/')
        return when {
            trimmed.endsWith("/chat/completions") -> trimmed
            trimmed.contains("pollinations.ai") -> trimmed
            else -> "$trimmed/chat/completions"
        }
    }

    fun chatCompletion(
        baseUrl: String,
        apiKey: String?,
        model: String,
        messages: List<Pair<String, String>>,
        maxTokens: Int = 1024,
        temperature: Double = 0.7
    ): Result<String> {
        if (baseUrl.isBlank()) return Result.failure(IOException("URL de base manquante"))
        val url = buildChatUrl(baseUrl)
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
        builder.addHeader("X-Title", "FazilBnLLMAPI")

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

    fun testConnection(baseUrl: String, apiKey: String?): Result<String> {
        if (baseUrl.isBlank()) return Result.failure(IOException("URL manquante"))
        val trimmed = baseUrl.trimEnd('/')
        if (trimmed.contains("pollinations.ai")) {
            return chatCompletion(trimmed, null, "openai", listOf("user" to "ping"), maxTokens = 8)
        }
        val modelsUrl = if (trimmed.endsWith("/chat/completions")) {
            trimmed.removeSuffix("/chat/completions") + "/models"
        } else "$trimmed/models"
        val builder = Request.Builder().url(modelsUrl).get()
        if (!apiKey.isNullOrBlank()) builder.addHeader("Authorization", "Bearer $apiKey")
        return try {
            client.newCall(builder.build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    Result.success("OK")
                } else if (resp.code == 404 || resp.code == 405) {
                    chatCompletion(baseUrl, apiKey, "gpt-4o-mini", listOf("user" to "ping"), maxTokens = 8)
                } else {
                    Result.failure(IOException("HTTP ${resp.code}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
