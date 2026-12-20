package dz.llmrouter.data

data class Provider(
    val id: String,
    val name: String,
    val badge: String,
    val color: Long,
    val baseUrl: String,
    val description: String,
    val freeKeyUrl: String = "",
    val requiresKey: Boolean = true,
    val priority: Int = 50
)

data class AiModel(
    val id: String,
    val displayName: String,
    val providerId: String,
    val providerLabel: String,
    val tier: String,
    val capabilities: List<String>,
    val apiModelId: String
)

object DefaultProviders {
    val list = listOf(
        Provider("google_ai", "Google AI Studio", "G", 0xFF4285F4, "https://generativelanguage.googleapis.com/v1beta/openai/", "Modèles Gemini gratuits", "https://aistudio.google.com/apikey", true, 1),
        Provider("groq", "Groq", "G", 0xFFF55036, "https://api.groq.com/openai/v1/", "Inférence ultra-rapide gratuite", "https://console.groq.com/keys", true, 2),
        Provider("openrouter", "OpenRouter", "O", 0xFF6366F1, "https://openrouter.ai/api/v1/", "Modèles gratuits et routage", "https://openrouter.ai/keys", true, 3),
        Provider("cerebras", "Cerebras", "C", 0xFFF97316, "https://api.cerebras.ai/v1/", "Modèles Llama/Qwen gratuits", "https://cloud.cerebras.ai", true, 4),
        Provider("ovh", "OVH AI Endpoints", "O", 0xFF0050D1, "https://oai.endpoints.kepler.ai.cloud.ovh.net/v1/", "Qwen, Llama, Mistral, GPT-OSS", "https://endpoints.ai.cloud.ovh.net", true, 5),
        Provider("kilo", "Kilo", "K", 0xFF7C3AED, "https://api.kilo.ai/api/openrouter/v1/", "Nemotron, Free Router, Kilo Auto", "https://kilo.ai", true, 6),
        Provider("aihorde", "AI Horde", "A", 0xFF10B981, "https://aihorde.net/api/v2/", "Modèles communautaires gratuits", "https://aihorde.net", false, 7),
        Provider("custom", "Personnalisé (compatible OpenAI)", "⚙", 0xFF475569, "", "llama.cpp, LM Studio, vLLM, n'importe quelle URL de base", "", false, 99)
    )

    fun find(id: String): Provider? = list.firstOrNull { it.id == id }
}

object DefaultModels {
    val list = listOf(
        AiModel("ovh_qwen38", "Qwen3.8 27B (OVH)", "ovh", "ovh", "Frontier", listOf("outils"), "Qwen/Qwen3-32B"),
        AiModel("kilo_nemotron550", "Nemotron 3 Ultra 550B (Kilo)", "kilo", "kilo", "Large", listOf("outils"), "nvidia/llama-3.1-nemotron-ultra-253b-v1:free"),
        AiModel("kilo_auto", "Kilo Auto Free", "kilo", "kilo", "Medium", listOf("outils"), "kilo-auto/free"),
        AiModel("ovh_llama33", "Llama 3.3 70B (OVH)", "ovh", "ovh", "Medium", listOf("outils"), "meta-llama/Llama-3.3-70B-Instruct"),
        AiModel("google_gemini25_flash", "Gemini 2.5 Flash (Google)", "google_ai", "google", "Frontier", listOf("outils", "vision"), "gemini-2.5-flash"),
        AiModel("google_gemini20_flash", "Gemini 2.0 Flash (Google)", "google_ai", "google", "Medium", listOf("outils", "vision"), "gemini-2.0-flash"),
        AiModel("groq_llama33", "Llama 3.3 70B Versatile (Groq)", "groq", "groq", "Large", listOf("outils"), "llama-3.3-70b-versatile"),
        AiModel("groq_llama31_8b", "Llama 3.1 8B Instant (Groq)", "groq", "groq", "Small", listOf("outils"), "llama-3.1-8b-instant"),
        AiModel("openrouter_free", "OpenRouter Free Router", "openrouter", "openrouter", "Medium", listOf("outils"), "openrouter/free"),
        AiModel("openrouter_llama33", "Llama 3.3 70B Instruct Free (OpenRouter)", "openrouter", "openrouter", "Medium", listOf("outils"), "meta-llama/llama-3.3-70b-instruct:free"),
        AiModel("cerebras_llama31", "Llama 3.1 8B (Cerebras)", "cerebras", "cerebras", "Small", listOf("outils"), "llama3.1-8b"),
        AiModel("cerebras_qwen3", "Qwen 3 32B (Cerebras)", "cerebras", "cerebras", "Large", listOf("outils"), "qwen-3-32b")
    )

    fun find(id: String): AiModel? = list.firstOrNull { it.id == id }
}
