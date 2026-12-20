package dz.llmrouter.data

data class Provider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val requiresKey: Boolean = true,
    val priority: Int = 0
)

object DefaultProviders {
    val list = listOf(
        Provider("google_ai", "Google AI Studio", "https://generativelanguage.googleapis.com/v1beta/openai/", true, 1),
        Provider("groq", "Groq", "https://api.groq.com/openai/v1/", true, 2),
        Provider("openrouter", "OpenRouter", "https://openrouter.ai/api/v1/", true, 3),
        Provider("cerebras", "Cerebras", "https://api.cerebras.ai/v1/", true, 4),
        Provider("custom", "Personnalisé (compatible OpenAI)", "", true, 99)
    )
}
