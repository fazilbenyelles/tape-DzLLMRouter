package dz.llmrouter.router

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
    val error: String? = null
)

data class SyncReport(
    val successCount: Int,
    val totalModels: Int,
    val errors: List<String>
)

class FailoverEngine(
    private val repo: ProviderRepository,
    private val client: OpenAiClient = OpenAiClient()
) {
    fun ask(
        messages: List<Pair<String, String>>,
        requestedModelId: String? = null,
        maxTokens: Int = 1024
    ): FailoverResult {
        val selectedId = requestedModelId ?: repo.getSelectedModelId()
        val candidates = buildCandidateList(selectedId)
        if (candidates.isEmpty()) {
            return FailoverResult(
                "none", "Aucun", "none", "Aucun",
                "", 0, "Aucun modèle disponible pour ce choix."
            )
        }

        var lastError = "Échec du fournisseur"
        for (model in candidates) {
            val provider = DefaultProviders.find(model.providerId) ?: continue
            val customUrl = repo.getCustomBaseUrl(provider.id)
            val baseUrl = customUrl?.takeIf { it.isNotBlank() } ?: provider.baseUrl
            if (baseUrl.isBlank()) {
                lastError = "${provider.name} : URL de base manquante"
                continue
            }

            var key = repo.getKey(provider.id)
            if (provider.requiresKey && key.isNullOrBlank()) {
                lastError = "${provider.name} : clé API manquante"
                continue
            }
            if (provider.id == "aihorde" && key.isNullOrBlank()) {
                key = "0000000000"
            }

            val start = System.currentTimeMillis()
            val res = client.chatCompletion(
                baseUrl = baseUrl,
                apiKey = if (provider.id == "pollinations") null else key,
                model = model.apiModelId,
                messages = messages,
                maxTokens = maxTokens
            )
            val latency = System.currentTimeMillis() - start

            res.onSuccess { answer ->
                repo.addLog(
                    RequestLog(
                        timestamp = System.currentTimeMillis(),
                        providerId = provider.id,
                        providerName = provider.name,
                        modelId = model.id,
                        modelName = model.displayName,
                        success = true,
                        latencyMs = latency,
                        message = "OK"
                    )
                )
                return FailoverResult(
                    providerId = provider.id,
                    providerName = provider.name,
                    modelId = model.id,
                    modelName = model.displayName,
                    answer = answer,
                    latencyMs = latency,
                    error = null
                )
            }

            res.onFailure { err ->
                val msg = err.message ?: "Erreur inconnue"
                lastError = "${provider.name} (${model.displayName}) : $msg"
                repo.addLog(
                    RequestLog(
                        timestamp = System.currentTimeMillis(),
                        providerId = provider.id,
                        providerName = provider.name,
                        modelId = model.id,
                        modelName = model.displayName,
                        success = false,
                        latencyMs = latency,
                        message = msg
                    )
                )
            }
        }

        return FailoverResult(
            providerId = "none",
            providerName = "Échec",
            modelId = selectedId,
            modelName = selectedId,
            answer = "",
            latencyMs = 0,
            error = lastError
        )
    }

    fun syncAllModels(): SyncReport {
        var successCount = 0
        var totalModels = 0
        val errors = mutableListOf<String>()

        val providers = DefaultProviders.list.filter {
            it.id != "custom" && it.baseUrl.isNotBlank() && it.id != "parallel" && it.id != "keenable"
        }

        for (p in providers) {
            val key = repo.getKey(p.id)
            if (p.requiresKey && key.isNullOrBlank()) continue
            if (!repo.isProviderEnabled(p.id)) continue

            val baseUrl = repo.getCustomBaseUrl(p.id)?.takeIf { it.isNotBlank() } ?: p.baseUrl
            val res = client.fetchModels(baseUrl, if (p.id == "pollinations" || p.id == "aihorde") null else key)
            res.onSuccess { models ->
                if (models.isNotEmpty()) {
                    repo.saveSyncedModels(p.id, models)
                    successCount++
                    totalModels += models.size
                }
            }
            res.onFailure { err ->
                errors.add("${p.name}: ${err.message ?: "erreur"}")
            }
        }

        val customUrl = repo.getCustomBaseUrl("custom")
        if (!customUrl.isNullOrBlank() && repo.isProviderEnabled("custom")) {
            val res = client.fetchModels(customUrl, repo.getKey("custom"))
            res.onSuccess { models ->
                if (models.isNotEmpty()) {
                    repo.saveSyncedModels("custom", models)
                    successCount++
                    totalModels += models.size
                }
            }
            res.onFailure { err ->
                errors.add("Custom: ${err.message ?: "erreur"}")
            }
        }

        val time = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        repo.setLastSyncTime(time)
        return SyncReport(successCount, totalModels, errors)
    }

    fun getCatalogModels(): List<AiModel> {
        return (DefaultModels.list + repo.getAllSyncedModels()).distinctBy { it.id }
    }

    fun testProvider(providerId: String): Result<String> {
        val p = DefaultProviders.find(providerId) ?: return Result.failure(IOException("Fournisseur inconnu"))
        val baseUrl = repo.getCustomBaseUrl(providerId)?.takeIf { it.isNotBlank() } ?: p.baseUrl
        val key = repo.getKey(providerId)
        return client.testConnection(baseUrl, if (p.id == "pollinations") null else key)
    }

    private fun resolveModel(id: String): AiModel? {
        DefaultModels.find(id)?.let { return it }
        DefaultModels.parseDynamicId(id)?.let { (providerId, apiModelId) ->
            if (DefaultProviders.find(providerId) != null) {
                return DefaultModels.dynamicModel(providerId, apiModelId)
            }
        }
        return null
    }

    private fun buildCandidateList(selectedId: String): List<AiModel> {
        // Modèle précis choisi : aucune bascule silencieuse vers un autre modèle
        if (selectedId != "auto") {
            val resolved = resolveModel(selectedId)
            return if (resolved != null) listOf(resolved) else emptyList()
        }

        // Mode Auto : tous les modèles statiques + synchronisés des fournisseurs actifs
        val activeIds = mutableSetOf<String>()
        for (p in DefaultProviders.list) {
            if (p.id == "aihorde") continue
            if (!p.requiresKey && p.baseUrl.isNotBlank()) {
                activeIds.add(p.id)
            } else if (p.requiresKey && !repo.getKey(p.id).isNullOrBlank() && repo.isProviderEnabled(p.id)) {
                activeIds.add(p.id)
            }
        }
        if (!repo.getCustomBaseUrl("custom").isNullOrBlank() && repo.isProviderEnabled("custom")) {
            activeIds.add("custom")
        }

        val staticModels = DefaultModels.list.filter { it.providerId in activeIds }
        val syncedModels = repo.getAllSyncedModels().filter { it.providerId in activeIds }

        return (staticModels + syncedModels)
            .distinctBy { it.id }
            .sortedWith(
                compareBy<AiModel>(
                    { DefaultProviders.find(it.providerId)?.priority ?: 99 },
                    { tierRank(it.tier) }
                )
            )
    }

    private fun tierRank(tier: String): Int = when (tier) {
        "Frontier" -> 0
        "Large" -> 1
        "Medium" -> 2
        "Dynamique" -> 3
        else -> 4
    }
}
