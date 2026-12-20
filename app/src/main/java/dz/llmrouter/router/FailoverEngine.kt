package dz.llmrouter.router

import dz.llmrouter.data.AiModel
import dz.llmrouter.data.DefaultModels
import dz.llmrouter.data.DefaultProviders
import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.data.RequestLog
import dz.llmrouter.net.OpenAiClient
import java.io.IOException

data class FailoverResult(
    val providerId: String,
    val providerName: String,
    val modelId: String,
    val modelName: String,
    val answer: String,
    val latencyMs: Long = 0,
    val error: String? = null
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
                "", 0, "Aucun fournisseur disponible pour ce modèle."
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

    fun testProvider(providerId: String): Result<String> {
        val p = DefaultProviders.find(providerId) ?: return Result.failure(IOException("Fournisseur inconnu"))
        val baseUrl = repo.getCustomBaseUrl(providerId)?.takeIf { it.isNotBlank() } ?: p.baseUrl
        val key = repo.getKey(providerId)
        return client.testConnection(baseUrl, if (p.id == "pollinations") null else key)
    }

    private fun buildCandidateList(selectedId: String): List<AiModel> {
        // Si un modèle précis est choisi : AUCUNE bascule silencieuse
        if (selectedId != "auto") {
            val selected = DefaultModels.find(selectedId)
            return if (selected != null) listOf(selected) else emptyList()
        }

        // Mode Auto uniquement : bascule entre fournisseurs actifs compatibles OpenAI
        val activeIds = mutableSetOf<String>()
        for (p in DefaultProviders.list) {
            if (p.id == "aihorde") continue // non compatible /chat/completions OpenAI
            if (!p.requiresKey && p.baseUrl.isNotBlank()) {
                activeIds.add(p.id)
            } else if (p.requiresKey && !repo.getKey(p.id).isNullOrBlank() && repo.isProviderEnabled(p.id)) {
                activeIds.add(p.id)
            }
        }
        if (!repo.getCustomBaseUrl("custom").isNullOrBlank() && repo.isProviderEnabled("custom")) {
            activeIds.add("custom")
        }

        return DefaultModels.list
            .filter { it.providerId in activeIds }
            .sortedWith(
                compareBy<AiModel>(
                    { DefaultProviders.find(it.providerId)?.priority ?: 99 },
                    { tierRank(it.tier) }
                )
            )
            .distinctBy { it.id }
    }

    private fun tierRank(tier: String): Int = when (tier) {
        "Frontier" -> 0
        "Large" -> 1
        "Medium" -> 2
        else -> 3
    }
}
