package dz.llmrouter.router

import dz.llmrouter.data.AiModel
import dz.llmrouter.data.DefaultModels
import dz.llmrouter.data.DefaultProviders
import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.data.RequestLog
import dz.llmrouter.net.OpenAiClient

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
                "", 0, "Aucun fournisseur configuré. Ajoutez une clé dans « Ajouter une clé de fournisseur »."
            )
        }

        var lastError = "Échec de tous les fournisseurs"
        for (model in candidates) {
            val provider = DefaultProviders.find(model.providerId) ?: continue
            val customUrl = repo.getCustomBaseUrl(provider.id)
            val baseUrl = if (!customUrl.isNullOrBlank()) customUrl else provider.baseUrl
            if (baseUrl.isBlank()) continue

            var key = repo.getKey(provider.id)
            if (provider.requiresKey && key.isNullOrBlank() && provider.id != "custom") {
                continue
            }
            if (provider.id == "aihorde" && key.isNullOrBlank()) {
                key = "0000000000"
            }

            val start = System.currentTimeMillis()
            val res = client.chatCompletion(
                baseUrl = baseUrl,
                apiKey = key,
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
                lastError = msg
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

    private fun buildCandidateList(selectedId: String): List<AiModel> {
        val result = mutableListOf<AiModel>()
        val configuredIds = repo.listConfiguredProviders().toSet()

        if (selectedId != "auto") {
            DefaultModels.find(selectedId)?.let { selected ->
                result.add(selected)
                DefaultModels.list
                    .filter { it.providerId == selected.providerId && it.id != selected.id }
                    .forEach { result.add(it) }
            }
        }

        val configuredModels = DefaultModels.list
            .filter { it.providerId in configuredIds }
            .sortedWith(
                compareBy<AiModel>(
                    { DefaultProviders.find(it.providerId)?.priority ?: 99 },
                    { tierRank(it.tier) }
                )
            )
        result.addAll(configuredModels)

        val keylessModels = DefaultModels.list.filter { m ->
            val p = DefaultProviders.find(m.providerId)
            p != null && !p.requiresKey
        }
        result.addAll(keylessModels)

        if (result.isEmpty() && selectedId == "auto") {
            result.addAll(DefaultModels.list.take(8))
        }

        return result.distinctBy { it.id }
    }

    private fun tierRank(tier: String): Int = when (tier) {
        "Frontier" -> 0
        "Large" -> 1
        "Medium" -> 2
        else -> 3
    }
}
