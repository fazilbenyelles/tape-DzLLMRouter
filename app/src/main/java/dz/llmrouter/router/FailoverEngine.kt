package dz.llmrouter.router

import dz.llmrouter.data.DefaultProviders
import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.net.OpenAiClient

data class FailoverResult(val providerId: String, val model: String, val answer: String, val error: String? = null)

class FailoverEngine(
    private val repo: ProviderRepository,
    private val client: OpenAiClient = OpenAiClient()
) {
    fun ask(
        messages: List<Pair<String, String>>,
        preferredModel: String? = null
    ): FailoverResult {
        val providers = DefaultProviders.list
            .filter { repo.getKey(it.id) != null || !it.requiresKey }
            .sortedBy { it.priority }

        var lastError = "Aucun fournisseur configuré"
        for (p in providers) {
            val key = repo.getKey(p.id)
            val model = preferredModel ?: defaultModelFor(p.id)
            val res = client.chatCompletion(p.baseUrl, key, model, messages)
            res.onSuccess { return FailoverResult(p.id, model, it) }
            res.onFailure { lastError = it.message ?: "Erreur inconnue" }
        }
        return FailoverResult("none", "", "", lastError)
    }

    private fun defaultModelFor(providerId: String): String = when (providerId) {
        "google_ai" -> "gemini-2.0-flash"
        "groq" -> "llama-3.3-70b-versatile"
        "openrouter" -> "meta-llama/llama-3.3-70b-instruct:free"
        "cerebras" -> "llama3.1-8b"
        else -> "gpt-4o-mini"
    }
}
