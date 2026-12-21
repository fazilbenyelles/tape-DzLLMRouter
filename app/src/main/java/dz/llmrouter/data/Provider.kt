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
    private fun p(id: String, name: String, badge: String, color: Long, baseUrl: String,
                  description: String, freeKeyUrl: String = "", requiresKey: Boolean = true, priority: Int = 50
    ) = Provider(id, name, badge, color, baseUrl, description, freeKeyUrl, requiresKey, priority)

    val list = listOf(
        // === TOP fournisseurs gratuits (ordre = avantage) ===
        p("nvidia", "NVIDIA NIM", "N", 0xFF76B900, "https://integrate.api.nvidia.com/v1/", "Free tier généreux · Llama, DeepSeek, Qwen, Nemotron", "https://build.nvidia.com/settings/api-keys", true, 0),
        p("google_ai", "Google AI Studio", "G", 0xFF4285F4, "https://generativelanguage.googleapis.com/v1beta/openai/", "Gemini 2.5 Pro/Flash gratuits · 1M contexte", "https://aistudio.google.com/apikey", true, 1),
        p("groq", "Groq", "G", 0xFFF55036, "https://api.groq.com/openai/v1/", "Inférence ultra-rapide · Llama 3.3 70B gratuit", "https://console.groq.com/keys", true, 2),
        p("openrouter", "OpenRouter", "O", 0xFF6366F1, "https://openrouter.ai/api/v1/", "Beaucoup de modèles :free + routeur gratuit", "https://openrouter.ai/keys", true, 3),
        p("cerebras", "Cerebras", "C", 0xFFF97316, "https://api.cerebras.ai/v1/", "Le plus rapide · Llama/Qwen gratuits", "https://cloud.cerebras.ai", true, 4),
        p("sambanova", "SambaNova", "S", 0xFFDC2626, "https://api.sambanova.ai/v1/", "Free tier · Llama 3.3 70B / DeepSeek", "https://cloud.sambanova.ai/apis", true, 5),
        p("mistral", "Mistral AI", "M", 0xFFF97316, "https://api.mistral.ai/v1/", "Free tier · Mistral Small/Large", "https://console.mistral.ai/api-keys", true, 6),
        p("github", "GitHub Models", "G", 0xFF111827, "https://models.inference.ai.azure.com/", "GPT-4o, Llama, Phi gratuits avec token GitHub", "https://github.com/settings/tokens", true, 7),
        p("cloudflare", "Cloudflare Workers AI", "C", 0xFFF59E0B, "https://api.cloudflare.com/client/v4/accounts/YOUR_ACCOUNT/ai/v1/", "Llama/Qwen · free quotidien", "https://dash.cloudflare.com/profile/api-tokens", true, 8),
        p("huggingface", "HuggingFace Router", "H", 0xFFF59E0B, "https://router.huggingface.co/v1/", "Routeur multi-modèles · quota gratuit", "https://huggingface.co/settings/tokens", true, 9),
        p("cohere", "Cohere", "C", 0xFF0D9488, "https://api.cohere.ai/compatibility/v1/", "Command R+ · trial gratuit", "https://dashboard.cohere.com/api-keys", true, 10),
        p("together", "Together AI", "T", 0xFF111827, "https://api.together.xyz/v1/", "Llama 3.3 70B gratuit", "https://api.together.ai/settings/api-keys", true, 11),
        p("deepseek", "DeepSeek", "D", 0xFF2563EB, "https://api.deepseek.com/v1/", "DeepSeek Chat & Reasoner (crédit trial)", "https://platform.deepseek.com/api_keys", true, 12),
        p("novita", "Novita AI", "N", 0xFF7C3AED, "https://api.novita.ai/v3/openai/", "Free tier · Llama/Qwen", "https://novita.ai/settings/key-management", true, 13),
        p("hyperbolic", "Hyperbolic", "H", 0xFF0EA5E9, "https://api.hyperbolic.xyz/v1/", "Free crédit · Llama/DeepSeek", "https://app.hyperbolic.xyz/settings", true, 14),
        p("nebius", "Nebius AI Studio", "N", 0xFF4F46E5, "https://api.studio.nebius.ai/v1/", "Free crédit · modèles ouverts", "https://studio.nebius.ai", true, 15),
        p("fireworks", "Fireworks AI", "F", 0xFFEF4444, "https://api.fireworks.ai/inference/v1/", "Crédit trial · modèles OSS", "https://fireworks.ai/account/api-keys", true, 16),
        p("chutes", "Chutes", "C", 0xFF10B981, "https://llm.chutes.ai/v1/", "Modèles gratuits", "https://chutes.ai", true, 17),
        p("targon", "Targon", "T", 0xFF6366F1, "https://api.targon.ai/v1/", "Modèles ouverts", "https://targon.ai", true, 18),
        p("kluster", "Kluster AI", "K", 0xFF8B5CF6, "https://api.kluster.ai/v1/", "Llama/DeepSeek", "https://platform.kluster.ai", true, 19),
        p("xai", "xAI Grok", "X", 0xFF111827, "https://api.x.ai/v1/", "Grok · crédit trial", "https://console.x.ai", true, 20),
        p("perplexity", "Perplexity", "P", 0xFF0EA5E9, "https://api.perplexity.ai/", "Sonar avec recherche web · crédit trial", "https://www.perplexity.ai/settings/api", true, 21),

        // === Providers type "search" (pas chat) ===
        p("firecrawl", "Firecrawl Search", "F", 0xFFEF4444, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://firecrawl.dev", true, 30),
        p("linkup", "Linkup Search", "L", 0xFF22C55E, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://linkup.so", true, 31),
        p("serp", "SerpSearch", "S", 0xFF2563EB, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://serpapi.com", true, 32),
        p("brave", "Brave Search", "B", 0xFFF97316, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://brave.com/search/api", true, 33),
        p("outcrawl", "Outcrawl Search", "O", 0xFF14B8A6, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://outcrawl.com", true, 34),
        p("tavily", "Tavily Search", "T", 0xFFF59E0B, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://tavily.com", true, 35),
        p("exa", "Exa Search", "E", 0xFF3B82F6, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://exa.ai", true, 36),

        // === Liste FreeLLMAPI (longue traîne) ===
        p("novai", "NovAI", "N", 0xFF8B5CF6, "", "Free models and limits depend on the provider.", "https://novai.chat", true, 40),
        p("freeinference", "FreeInference", "F", 0xFF991B1B, "", "Free models and limits depend on the provider.", "https://freeinference.ai", true, 41),
        p("freemodel", "FreeModel", "F", 0xFF22C55E, "", "Free models and limits depend on the provider.", "https://freemodel.dev", true, 42),
        p("powertokens", "PowerTokens", "P", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://powertokens.ai", true, 43),
        p("rime", "Rime", "R", 0xFFEA580C, "", "Free models and limits depend on the provider.", "https://rime.ai", true, 44),
        p("freeai", "Free.ai", "F", 0xFF16A34A, "", "Free models and limits depend on the provider.", "https://free.ai", true, 45),
        p("blockrun", "BlockRun", "B", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://blockrun.ai", true, 46),
        p("moondream", "Moondream", "M", 0xFF4F46E5, "", "Free models and limits depend on the provider.", "https://moondream.ai", true, 47),
        p("apinex", "APINex", "A", 0xFF06B6D4, "", "Free models and limits depend on the provider.", "https://apinex.io", true, 48),
        p("iteracompute", "IteraCompute", "I", 0xFFF59E0B, "", "Free models and limits depend on the provider.", "https://iteracompute.com", true, 49),
        p("kenari", "Kenari", "K", 0xFFD97706, "", "Free models and limits depend on the provider.", "https://kenari.ai", true, 50),
        p("kiosapi", "KiosAPI", "K", 0xFF15803D, "", "Free models and limits depend on the provider.", "https://kiosapi.com", true, 51),
        p("jamai", "JamAI Base", "J", 0xFF0D9488, "", "Free models and limits depend on the provider.", "https://jamaibase.com", true, 52),
        p("nabh", "nabh.cloud", "N", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://nabh.cloud", true, 53),
        p("nararouter", "NaraRouter", "N", 0xFF2563EB, "", "Free models and limits depend on the provider.", "https://nararouter.com", true, 54),
        p("speka", "Speka", "S", 0xFFD97706, "", "Free models and limits depend on the provider.", "https://speka.ai", true, 55),
        p("typhoon", "Typhoon", "T", 0xFFDC2626, "", "Free models and limits depend on the provider.", "https://opentyphoon.ai", true, 56),
        p("plugsky", "Plugsky", "P", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://plugsky.com", true, 57),
        p("inferbase", "Inferbase", "I", 0xFF2563EB, "", "Free models and limits depend on the provider.", "https://inferbase.ai", true, 58),
        p("simplellm", "SimpleLLM", "S", 0xFF0D9488, "", "Free models and limits depend on the provider.", "https://simplellm.dev", true, 59),
        p("llmtr", "LLMTR", "L", 0xFF16A34A, "", "Free models and limits depend on the provider.", "https://llmtr.com", true, 60),
        p("gizmo", "Gizmo", "G", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://gizmo.ai", true, 61),
        p("agnes", "Agnes AI", "A", 0xFF111827, "", "Free models and limits depend on the provider.", "https://agnes.ai", true, 62),
        p("siliconflow", "SiliconFlow", "S", 0xFF6D28D9, "", "Free models and limits depend on the provider.", "https://siliconflow.cn", true, 63),
        p("routeway", "Routeway", "R", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://routeway.ai", true, 64),
        p("bazaarlink", "BazaarLink", "B", 0xFFDC2626, "", "Free models and limits depend on the provider.", "https://bazaarlink.ai", true, 65),
        p("ainative", "AINative Studio", "A", 0xFF4C1D95, "", "Free models and limits depend on the provider.", "https://ainative.studio", true, 66),
        p("aion", "Aion Labs", "A", 0xFF4F46E5, "", "Free models and limits depend on the provider.", "https://aionlabs.ai", true, 67),
        p("requesty", "Requesty", "R", 0xFF2563EB, "", "Free models and limits depend on the provider.", "https://requesty.ai", true, 68),
        p("navyai", "NavyAI", "N", 0xFF1D4ED8, "", "Free models and limits depend on the provider.", "https://navyai.ai", true, 69),
        p("blazeapi", "BlazeAPI", "B", 0xFFEA580C, "", "Free models and limits depend on the provider.", "https://blazeapi.com", true, 70),
        p("lucidity", "Lucidity Composite", "L", 0xFF6366F1, "", "Free models and limits depend on the provider.", "https://lucidity.ai", true, 71),
        p("apiairforce", "Api.Airforce", "A", 0xFF0EA5E9, "", "Free models and limits depend on the provider.", "https://api.airforce", true, 72),
        p("dreamprompting", "DreamPrompting", "D", 0xFFDB2777, "", "Free models and limits depend on the provider.", "https://dreamprompting.ai", true, 73),
        p("waterfall", "Waterfall", "W", 0xFF0D9488, "", "Free models and limits depend on the provider.", "https://waterfall.ai", true, 74),
        p("logfare", "Logfare", "L", 0xFFCA8A04, "", "Free models and limits depend on the provider.", "https://logfare.ai", true, 75),
        p("llm7", "LLM7", "L", 0xFF3B82F6, "", "Free models and limits depend on the provider.", "https://llm7.io", true, 76),
        p("opencode", "OpenCode Zen", "O", 0xFF111827, "", "Free models and limits depend on the provider.", "https://opencode.ai", true, 77),
        p("amd", "AMD Radeon Cloud", "R", 0xFFDC2626, "", "Modèles partagés gratuits ; quota quotidien", "https://amd.com", true, 78),
        p("sail", "Sail Research", "S", 0xFF0F766E, "", "5 $ de crédit/mois ; paiement requis", "https://sailresearch.ai", true, 79),
        p("iflytek", "iFlytek Spark", "i", 0xFF0284C7, "", "Spark Lite gratuit ; identité cn requise", "https://xinghuo.xfyun.cn", true, 80),
        p("aclide", "ACLIDE", "A", 0xFF6366F1, "", "Free models and limits depend on the provider.", "https://aclide.ai", true, 81),
        p("electronhub", "ElectronHub", "E", 0xFF6366F1, "", "Free models and limits depend on the provider.", "https://electronhub.ai", true, 82),
        p("router9", "Router9", "R", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://router9.ai", true, 83),
        p("septor", "Septor Labs", "S", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://septor.ai", true, 84),
        p("clod", "CLōD", "C", 0xFF16A34A, "", "Free models and limits depend on the provider.", "https://clod.ai", true, 85),
        p("unorouter", "UnoRouter", "U", 0xFFDC2626, "", "Modèles :free, 1 req/min chacun", "https://unorouter.com", true, 86),
        p("anyapi", "AnyAPI", "A", 0xFF0EA5E9, "", "100 K tokens/jour sur modèles free", "https://anyapi.ai", true, 87),
        p("modelscope", "ModelScope", "M", 0xFF4F46E5, "", "2000 req/jour ; nécessite Alibaba cn", "https://modelscope.cn", true, 88),
        p("bai", "B.AI", "B", 0xFF6B7280, "", "Modèle promo 0 $ durée limitée", "https://b.ai", true, 89),
        p("longcat", "LongCat", "L", 0xFF22C55E, "", "Meituan · quota quotidien gratuit", "https://longcat.ai", true, 90),
        p("volcengine", "Volcengine Ark", "V", 0xFF2563EB, "", "Doubao · 2 M tok/jour ; identité cn", "https://volcengine.com", true, 91),
        p("qianfan", "Baidu Qianfan", "B", 0xFF1D4ED8, "", "ERNIE gratuits ; identité cn", "https://qianfan.cloud.baidu.com", true, 92),

        // === Providers sans clé ===
        p("pollinations", "Pollinations", "P", 0xFF10B981, "https://text.pollinations.ai/openai", "Toujours gratuit · sans clé · endpoint OpenAI", "https://pollinations.ai", false, 100),
        p("kilo", "Kilo", "K", 0xFFFACC15, "https://api.kilo.ai/api/openrouter/v1/", "Offre gratuite anonyme (auto-sync requis)", "https://kilo.ai", false, 101),
        p("ovh", "OVH AI Endpoints", "O", 0xFF0050D1, "https://oai.endpoints.kepler.ai.cloud.ovh.net/v1/", "Offre gratuite anonyme (auto-sync requis)", "https://endpoints.ai.cloud.ovh.net", false, 102),
        p("aihorde", "AI Horde", "A", 0xFF3B82F6, "https://aihorde.net/api/v2/", "Offre gratuite anonyme (auto-sync requis)", "https://aihorde.net", false, 103),
        p("parallel", "Parallel Search", "P", 0xFF3B82F6, "", "Recherche web, fonctionne sans clé", "", false, 104),
        p("keenable", "Keenable Search", "K", 0xFF8B5CF6, "", "Recherche web, fonctionne sans clé", "", false, 105),

        p("custom", "Personnalisé (compatible OpenAI)", "⚙", 0xFF475569, "", "llama.cpp, LM Studio, vLLM, n'importe quelle URL", "", false, 999)
    )

    fun find(id: String): Provider? = list.firstOrNull { it.id == id }
}

object DefaultModels {
    val list = listOf(
        // ===== NVIDIA (priorité max, ordre = préférence) =====
        AiModel("nvidia_deepseek_r1", "DeepSeek R1 (NVIDIA)", "nvidia", "nvidia", "Frontier", listOf("raisonnement", "code"), "deepseek-ai/deepseek-r1"),
        AiModel("nvidia_qwen_coder", "Qwen2.5 Coder 32B (NVIDIA)", "nvidia", "nvidia", "Frontier", listOf("code", "outils"), "qwen/qwen2.5-coder-32b-instruct"),
        AiModel("nvidia_llama33", "Llama 3.3 70B (NVIDIA)", "nvidia", "nvidia", "Frontier", listOf("outils"), "meta/llama-3.3-70b-instruct"),
        AiModel("nvidia_llama405", "Llama 3.1 405B (NVIDIA)", "nvidia", "nvidia", "Frontier", listOf("outils"), "meta/llama-3.1-405b-instruct"),
        AiModel("nvidia_nemotron", "Nemotron 70B (NVIDIA)", "nvidia", "nvidia", "Frontier", listOf("outils"), "nvidia/llama-3.1-nemotron-70b-instruct"),
        AiModel("nvidia_qwq", "QwQ 32B (NVIDIA)", "nvidia", "nvidia", "Frontier", listOf("raisonnement"), "qwen/qwq-32b-preview"),
        AiModel("nvidia_mistral_large", "Mistral Large (NVIDIA)", "nvidia", "nvidia", "Large", listOf("outils"), "mistralai/mistral-large-2-instruct"),
        AiModel("nvidia_gemma2", "Gemma 2 27B (NVIDIA)", "nvidia", "nvidia", "Large", listOf("outils"), "google/gemma-2-27b-it"),
        AiModel("nvidia_phi35", "Phi 3.5 Mini (NVIDIA)", "nvidia", "nvidia", "Small", listOf("outils"), "microsoft/phi-3.5-mini-instruct"),

        // ===== Google AI Studio =====
        AiModel("google_gemini25_flash", "Gemini 2.5 Flash (Google)", "google_ai", "google", "Frontier", listOf("outils", "vision"), "gemini-2.5-flash"),
        AiModel("google_gemini25_pro", "Gemini 2.5 Pro (Google)", "google_ai", "google", "Frontier", listOf("outils", "vision"), "gemini-2.5-pro"),
        AiModel("google_gemini20_flash", "Gemini 2.0 Flash (Google)", "google_ai", "google", "Frontier", listOf("outils", "vision"), "gemini-2.0-flash"),

        // ===== Groq =====
        AiModel("groq_llama33", "Llama 3.3 70B (Groq)", "groq", "groq", "Frontier", listOf("outils"), "llama-3.3-70b-versatile"),
        AiModel("groq_llama31_8b", "Llama 3.1 8B Instant (Groq)", "groq", "groq", "Large", listOf("outils"), "llama-3.1-8b-instant"),
        AiModel("groq_kimi", "Kimi K2 (Groq)", "groq", "groq", "Frontier", listOf("outils"), "moonshotai/kimi-k2-instruct"),
        AiModel("groq_qwen32", "Qwen 3 32B (Groq)", "groq", "groq", "Large", listOf("outils"), "qwen/qwen3-32b"),

        // ===== OpenRouter =====
        AiModel("openrouter_free", "OpenRouter Free Router", "openrouter", "openrouter", "Frontier", listOf("outils"), "openrouter/free"),
        AiModel("openrouter_llama33", "Llama 3.3 70B Free (OpenRouter)", "openrouter", "openrouter", "Large", listOf("outils"), "meta-llama/llama-3.3-70b-instruct:free"),
        AiModel("openrouter_deepseek_r1", "DeepSeek R1 Free (OpenRouter)", "openrouter", "openrouter", "Frontier", listOf("raisonnement"), "deepseek/deepseek-r1:free"),
        AiModel("openrouter_qwen_coder", "Qwen2.5 Coder 32B Free (OpenRouter)", "openrouter", "openrouter", "Large", listOf("code"), "qwen/qwen-2.5-coder-32b-instruct:free"),

        // ===== Cerebras =====
        AiModel("cerebras_qwen3", "Qwen 3 32B (Cerebras)", "cerebras", "cerebras", "Frontier", listOf("outils"), "qwen-3-32b"),
        AiModel("cerebras_llama31", "Llama 3.1 8B (Cerebras)", "cerebras", "cerebras", "Large", listOf("outils"), "llama3.1-8b"),

        // ===== SambaNova =====
        AiModel("sambanova_llama33", "Llama 3.3 70B (SambaNova)", "sambanova", "sambanova", "Frontier", listOf("outils"), "Meta-Llama-3.3-70B-Instruct"),
        AiModel("sambanova_deepseek_r1", "DeepSeek R1 (SambaNova)", "sambanova", "sambanova", "Frontier", listOf("raisonnement"), "DeepSeek-R1"),

        // ===== Mistral =====
        AiModel("mistral_small", "Mistral Small (Mistral)", "mistral", "mistral", "Large", listOf("outils"), "mistral-small-latest"),
        AiModel("mistral_large", "Mistral Large (Mistral)", "mistral", "mistral", "Frontier", listOf("outils"), "mistral-large-latest"),

        // ===== GitHub Models =====
        AiModel("github_gpt4o", "GPT-4o (GitHub Models)", "github", "github", "Frontier", listOf("outils", "vision"), "gpt-4o"),
        AiModel("github_gpt4o_mini", "GPT-4o mini (GitHub Models)", "github", "github", "Large", listOf("outils"), "gpt-4o-mini"),

        // ===== DeepSeek / Together / HF =====
        AiModel("deepseek_chat", "DeepSeek Chat", "deepseek", "deepseek", "Large", listOf("outils"), "deepseek-chat"),
        AiModel("deepseek_reasoner", "DeepSeek Reasoner", "deepseek", "deepseek", "Frontier", listOf("raisonnement"), "deepseek-reasoner"),
        AiModel("together_llama33", "Llama 3.3 70B (Together)", "together", "together", "Large", listOf("outils"), "meta-llama/Llama-3.3-70B-Instruct-Turbo"),
        AiModel("hf_llama33", "Llama 3.3 70B (HuggingFace)", "huggingface", "huggingface", "Large", listOf("outils"), "meta-llama/Llama-3.3-70B-Instruct"),

        // ===== Pollinations (sans clé) =====
        AiModel("pollinations_openai", "OpenAI (Pollinations)", "pollinations", "pollinations", "Frontier", listOf("outils"), "openai"),
        AiModel("pollinations_openai_fast", "OpenAI Fast (Pollinations)", "pollinations", "pollinations", "Large", listOf("outils"), "openai-fast"),
        AiModel("pollinations_deepseek", "DeepSeek (Pollinations)", "pollinations", "pollinations", "Large", listOf("outils"), "deepseek"),
        AiModel("pollinations_mistral", "Mistral (Pollinations)", "pollinations", "pollinations", "Medium", listOf("outils"), "mistral"),

        // ===== Custom =====
        AiModel("custom_default", "Modèle personnalisé", "custom", "custom", "Medium", listOf("outils"), "gpt-4o-mini")
    )

    fun find(id: String): AiModel? = list.firstOrNull { it.id == id }

    fun dynamicModel(providerId: String, apiModelId: String): AiModel {
        val lower = apiModelId.lowercase()
        val caps = when {
            lower.contains("vl") || lower.contains("vision") || lower.contains("omni") -> listOf("vision")
            lower.contains("reason") || lower.contains("r1") || lower.contains("thinking") || lower.contains("qwq") -> listOf("raisonnement")
            lower.contains("coder") || lower.contains("code") -> listOf("code")
            else -> listOf("outils")
        }
        val tier = when {
            lower.contains("pro") || lower.contains("opus") || lower.contains("ultra") || lower.contains("405b") || lower.contains("r1") || lower.contains("qwq") -> "Frontier"
            lower.contains("70b") || lower.contains("72b") || lower.contains("120b") || lower.contains("coder") -> "Large"
            lower.contains("8b") || lower.contains("mini") || lower.contains("nano") || lower.contains("small") -> "Small"
            else -> "Dynamique"
        }
        return AiModel(
            id = "dyn|$providerId|$apiModelId",
            displayName = apiModelId,
            providerId = providerId,
            providerLabel = providerId,
            tier = tier,
            capabilities = caps,
            apiModelId = apiModelId
        )
    }

    fun parseDynamicId(id: String): Pair<String, String>? {
        if (!id.startsWith("dyn|")) return null
        val rest = id.removePrefix("dyn|")
        val idx = rest.indexOf('|')
        if (idx <= 0) return null
        val providerId = rest.substring(0, idx)
        val apiModelId = rest.substring(idx + 1)
        if (providerId.isBlank() || apiModelId.isBlank()) return null
        return providerId to apiModelId
    }
}
