package dz.llmrouter.router

import dz.llmrouter.data.ApiKeyEntry
import dz.llmrouter.data.AiModel
import dz.llmrouter.data.DefaultModels
import dz.llmrouter.data.DefaultProviders
import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.data.RequestLog
import dz.llmrouter.net.OpenAiClient
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FailoverResult(
    val providerId: String,
    val providerName: String,
    val modelId: String,
    val modelName: String,
    val answer: String,
    val latencyMs: Long = 0,
    val error: String? = null,
    val attempts: List<String> = emptyList(),
    val tokensEstimated: Int = 0,
    val keyLabel: String? = null
)

data class SyncReport(val successCount: Int, val totalModels: Int, val errors: List<String>)

class FailoverEngine(
    private val repo: ProviderRepository,
    private val client: OpenAiClient = OpenAiClient()
) {
    private val keylessBrokenStatic = setOf("kilo", "ovh", "aihorde")

    private fun preferredStaticApiIds(providerId: String): List<String> = when (providerId) {
        "google_ai" -> listOf("gemini-2.0-flash", "gemini-2.5-flash", "gemini-2.5-pro")
        "groq" -> listOf("llama-3.1-8b-instant", "llama-3.3-70b-versatile", "qwen/qwen3-32b")
        "openrouter" -> listOf("openrouter/free", "meta-llama/llama-3.3-70b-instruct:free", "deepseek/deepseek-r1:free")
        "cerebras" -> listOf("llama3.1-8b", "qwen-3-32b", "gpt-oss-120b")
        "mistral" -> listOf("mistral-small-latest", "mistral-large-latest")
        "deepseek" -> listOf("deepseek-chat", "deepseek-reasoner")
        "together" -> listOf("meta-llama/Llama-3.3-70B-Instruct-Turbo")
        "pollinations" -> listOf("openai", "openai-fast", "mistral", "deepseek")
        else -> emptyList()
    }

    private fun testFallbackModel(providerId: String): String = when (providerId) {
        "google_ai" -> "gemini-2.0-flash"
        "groq" -> "llama-3.1-8b-instant"
        "openrouter" -> "openrouter/free"
        "cerebras" -> "llama3.1-8b"
        "mistral" -> "mistral-small-latest"
        "deepseek" -> "deepseek-chat"
        "pollinations" -> "openai"
        else -> "gpt-4o-mini"
    }

    fun ask(
        messages: List<Pair<String, String>>,
        requestedModelId: String? = null,
        maxTokens: Int = 1024
    ): FailoverResult {
        val selectedId = requestedModelId ?: repo.getSelectedModelId()
        val explicit = selectedId != "auto"
        val candidates = buildCandidateList(selectedId)
        if (candidates.isEmpty()) return FailoverResult(
            "none", "Aucun", "none", "Aucun", "", 0,
            "Aucun modèle disponible. Vérifie tes clés dans « Mes clés » (bouton Reset CD si cooldown)."
        )

        val attempts = mutableListOf<String>()
        var lastError = "Échec"
        val maxTotalAttempts = if (explicit) 4 else 10
        var totalAttempts = 0

        for (model in candidates) {
            if (totalAttempts >= maxTotalAttempts) break
            val provider = DefaultProviders.find(model.providerId) ?: continue
            val baseUrl = repo.getProviderCustomUrl(provider.id)?.takeIf { it.isNotBlank() } ?: provider.baseUrl
            if (baseUrl.isBlank()) { lastError = "${provider.name}: URL manquante"; continue }

            val activeKeys = repo.getActiveKeysForProvider(provider.id)
            val toTry: List<ApiKeyEntry?> = when {
                !provider.requiresKey -> listOf(null)
                activeKeys.isEmpty() -> {
                    val soonest = repo.getSoonestCooldownSec(provider.id)
                    val msg = if (soonest > 0) "${provider.name}: toutes les clés en cooldown (${soonest}s)"
                              else "${provider.name}: aucune clé active"
                    attempts.add(msg); lastError = msg; continue
                }
                else -> activeKeys.take(2)
            }

            for (entry in toTry) {
                if (totalAttempts >= maxTotalAttempts) break
                totalAttempts++
                val keyVal = when {
                    provider.id == "pollinations" -> null
                    provider.id == "aihorde" && entry?.key.isNullOrBlank() -> "0000000000"
                    else -> entry?.key
                }
                val start = System.currentTimeMillis()
                val res = client.chatCompletion(baseUrl, keyVal, model.apiModelId, messages, maxTokens)
                val latency = System.currentTimeMillis() - start

                res.onSuccess { answer ->
                    val tokens = (messages.sumOf { it.first.length + it.second.length } / 4) + (answer.length / 4)
                    if (entry != null) repo.recordKeySuccess(entry.id, tokens, latency)
                    repo.recordProviderSuccess(provider.id, model.apiModelId, latency, tokens)
                    repo.addLog(RequestLog(
                        timestamp = System.currentTimeMillis(), providerId = provider.id,
                        providerName = provider.name, modelId = model.id, modelName = model.displayName,
                        success = true, latencyMs = latency, message = "OK (~$tokens tok)"
                    ))
                    return FailoverResult(
                        providerId = provider.id, providerName = provider.name,
                        modelId = model.id, modelName = model.displayName,
                        answer = answer, latencyMs = latency, error = null,
                        attempts = attempts.toList(), tokensEstimated = tokens,
                        keyLabel = entry?.label
                    )
                }

                res.onFailure { err ->
                    val msg = err.message ?: "Erreur"
                    val code = parseHttpCode(msg)
                    if (entry != null) repo.recordKeyFailure(entry.id, code, msg)
                    repo.recordProviderFailure(provider.id, model.apiModelId, code, msg)
                    val line = "${provider.name}${entry?.let { " [${it.label}]" } ?: ""} · ${model.displayName} : ${msg.take(80)}"
                    attempts.add(line); lastError = line
                    repo.addLog(RequestLog(
                        timestamp = System.currentTimeMillis(), providerId = provider.id,
                        providerName = provider.name, modelId = model.id, modelName = model.displayName,
                        success = false, latencyMs = latency, message = msg
                    ))
                }
            }
        }
        return FailoverResult("none", "Échec", selectedId, selectedId, "", 0, lastError, attempts)
    }

    fun testKeyById(keyId: String): Result<String> {
        val entry = repo.getKeyById(keyId) ?: return Result.failure(IOException("Clé introuvable"))
        val p = DefaultProviders.find(entry.providerId) ?: return Result.failure(IOException("Fournisseur inconnu"))
        val baseUrl = repo.getProviderCustomUrl(p.id)?.takeIf { it.isNotBlank() } ?: p.baseUrl
        val res = client.testConnection(baseUrl, if (p.id == "pollinations") null else entry.key, testFallbackModel(p.id))
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        res.onSuccess { repo.setKeyTestResult(keyId, true, time); repo.recordKeySuccess(keyId, 0, 0) }
        res.onFailure { repo.setKeyTestResult(keyId, false, time) }
        return res
    }

    fun testProvider(providerId: String): Result<String> {
        val p = DefaultProviders.find(providerId) ?: return Result.failure(IOException("Fournisseur inconnu"))
        val entry = repo.listKeys(providerId).firstOrNull()
        val baseUrl = repo.getProviderCustomUrl(p.id)?.takeIf { it.isNotBlank() } ?: p.baseUrl
        val key = entry?.key ?: repo.getKey(providerId)
        val res = client.testConnection(baseUrl, if (p.id == "pollinations") null else key, testFallbackModel(p.id))
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        if (entry != null) {
            res.onSuccess { repo.setKeyTestResult(entry.id, true, time); repo.recordKeySuccess(entry.id, 0, 0) }
            res.onFailure { repo.setKeyTestResult(entry.id, false, time) }
        }
        return res
    }

    fun syncAllModels(): SyncReport {
        var successCount = 0; var totalModels = 0
        val errors = mutableListOf<String>()
        val providers = DefaultProviders.list.filter {
            it.id != "custom" && it.baseUrl.isNotBlank() && it.id != "parallel" && it.id != "keenable"
        }
        for (p in providers) {
            val key = repo.listKeys(p.id).firstOrNull { it.enabled }?.key ?: repo.getKey(p.id)
            if (p.requiresKey && key.isNullOrBlank()) continue
            if (!repo.isProviderEnabled(p.id)) continue
            val baseUrl = repo.getProviderCustomUrl(p.id)?.takeIf { it.isNotBlank() } ?: p.baseUrl
            val res = client.fetchModels(baseUrl, if (p.id == "pollinations" || p.id == "aihorde") null else key)
            res.onSuccess { models -> if (models.isNotEmpty()) { repo.saveSyncedModels(p.id, models); successCount++; totalModels += models.size } }
            res.onFailure { err -> errors.add("${p.name}: ${err.message ?: "erreur"}") }
        }
        val customUrl = repo.getCustomBaseUrl("custom")
        if (!customUrl.isNullOrBlank() && repo.isProviderEnabled("custom")) {
            val res = client.fetchModels(customUrl, repo.getKey("custom"))
            res.onSuccess { models -> if (models.isNotEmpty()) { repo.saveSyncedModels("custom", models); successCount++; totalModels += models.size } }
            res.onFailure { err -> errors.add("Custom: ${err.message ?: "erreur"}") }
        }
        val time = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        repo.setLastSyncTime(time)
        return SyncReport(successCount, totalModels, errors)
    }

    fun getCatalogModels(): List<AiModel> = (DefaultModels.list + repo.getAllSyncedModels()).distinctBy { it.id }

    private fun parseHttpCode(msg: String): Int {
        val m = Regex("HTTP\\s*(\\d{3})").find(msg)
        if (m != null) return m.groupValues[1].toIntOrNull() ?: -1
        val lower = msg.lowercase()
        return when {
            lower.contains("timeout") || lower.contains("timed out") ||
                lower.contains("failed to connect") || lower.contains("unreachable") -> 0
            lower.contains("réponse vide") -> 204
            else -> -1
        }
    }

    private fun resolveModel(id: String): AiModel? {
        DefaultModels.find(id)?.let { return it }
        DefaultModels.parseDynamicId(id)?.let { (pid, apiId) ->
            if (DefaultProviders.find(pid) != null) return DefaultModels.dynamicModel(pid, apiId)
        }
        return null
    }

    private fun sortModelsForProvider(pid: String, models: List<AiModel>): List<AiModel> {
        val pref = preferredStaticApiIds(pid)
        return models.sortedWith(compareBy<AiModel> { m ->
            val idx = pref.indexOf(m.apiModelId)
            if (idx >= 0) idx else 100
        }.thenBy { m -> m.tier })
    }

    private fun buildCandidateList(selectedId: String): List<AiModel> {
        if (selectedId != "auto") {
            val resolved = resolveModel(selectedId)
            return if (resolved != null) listOf(resolved) else emptyList()
        }

        val result = mutableListOf<AiModel>()
        val providersSorted = DefaultProviders.list.sortedBy { it.priority }

        // 1) Fournisseurs avec clé active (Google, Groq, OpenRouter, etc.)
        for (p in providersSorted) {
            if (!p.requiresKey || p.id == "custom") continue
            if (repo.getActiveKeysForProvider(p.id).isEmpty()) continue
            val synced = repo.getSyncedModels(p.id).map { DefaultModels.dynamicModel(p.id, it) }
            val static = DefaultModels.list.filter { it.providerId == p.id }
            val ordered = sortModelsForProvider(p.id, (static + synced).distinctBy { it.apiModelId })
            result.addAll(ordered.take(3))
        }

        // 2) Pollinations (sans clé, fonctionne via son endpoint)
        val poll = DefaultProviders.find("pollinations")
        if (poll != null && poll.baseUrl.isNotBlank()) {
            val synced = repo.getSyncedModels("pollinations").map { DefaultModels.dynamicModel("pollinations", it) }
            val static = DefaultModels.list.filter { it.providerId == "pollinations" }
            val ordered = sortModelsForProvider("pollinations", (static + synced).distinctBy { it.apiModelId })
            result.addAll(ordered.take(3))
        }

        // 3) Modèles synchronisés des fournisseurs sans clé (Kilo/OVH/Aihorde uniquement s'ils ont été sync)
        for (pid in listOf("kilo", "ovh", "aihorde")) {
            val synced = repo.getSyncedModels(pid).map { DefaultModels.dynamicModel(pid, it) }
            if (synced.isNotEmpty()) result.addAll(sortModelsForProvider(pid, synced).take(2))
        }

        // 4) Custom si URL fournie
        val customUrl = repo.getCustomBaseUrl("custom")
        if (!customUrl.isNullOrBlank() && repo.isProviderEnabled("custom")) {
            result.addAll(DefaultModels.list.filter { it.providerId == "custom" }.take(1))
        }

        // 5) En dernier recours uniquement, si rien d'autre et que l'utilisateur n'a aucune clé :
        if (result.isEmpty()) {
            val staticKeyless = DefaultModels.list.filter { it.providerId == "pollinations" }
            result.addAll(staticKeyless.take(2))
        }

        return result.distinctBy { it.id }
    }
}
