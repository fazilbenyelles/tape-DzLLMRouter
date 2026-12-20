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
    private fun p(
        id: String, name: String, badge: String, color: Long, baseUrl: String,
        description: String, freeKeyUrl: String = "", requiresKey: Boolean = true, priority: Int = 50
    ) = Provider(id, name, badge, color, baseUrl, description, freeKeyUrl, requiresKey, priority)

    val list = listOf(
        p("google_ai", "Google AI Studio", "G", 0xFF4285F4, "https://generativelanguage.googleapis.com/v1beta/openai/", "Modèles Gemini gratuits", "https://aistudio.google.com/apikey", true, 1),
        p("groq", "Groq", "G", 0xFFF55036, "https://api.groq.com/openai/v1/", "Inférence ultra-rapide gratuite", "https://console.groq.com/keys", true, 2),
        p("openrouter", "OpenRouter", "O", 0xFF6366F1, "https://openrouter.ai/api/v1/", "Modèles gratuits et routage", "https://openrouter.ai/keys", true, 3),
        p("cerebras", "Cerebras", "C", 0xFFF97316, "https://api.cerebras.ai/v1/", "Modèles Llama/Qwen gratuits", "https://cloud.cerebras.ai", true, 4),
        p("mistral", "Mistral AI", "M", 0xFFF97316, "https://api.mistral.ai/v1/", "Mistral Small/Large", "https://console.mistral.ai/api-keys", true, 5),
        p("deepseek", "DeepSeek", "D", 0xFF2563EB, "https://api.deepseek.com/v1/", "DeepSeek Chat & Reasoner", "https://platform.deepseek.com/api_keys", true, 6),
        p("together", "Together AI", "T", 0xFF111827, "https://api.together.xyz/v1/", "Llama, Qwen, Mixtral", "https://api.together.ai/settings/api-keys", true, 7),
        p("fireworks", "Fireworks AI", "F", 0xFFEF4444, "https://api.fireworks.ai/inference/v1/", "Modèles open source rapides", "https://fireworks.ai/account/api-keys", true, 8),
        p("hyperbolic", "Hyperbolic", "H", 0xFF0EA5E9, "https://api.hyperbolic.xyz/v1/", "Llama/Qwen/DeepSeek", "https://app.hyperbolic.xyz/settings", true, 9),
        p("sambanova", "SambaNova", "S", 0xFFDC2626, "https://api.sambanova.ai/v1/", "Llama 3.3 / DeepSeek", "https://cloud.sambanova.ai/apis", true, 10),
        p("nebius", "Nebius AI Studio", "N", 0xFF4F46E5, "https://api.studio.nebius.ai/v1/", "Modèles ouverts", "https://studio.nebius.ai", true, 11),
        p("novita", "Novita AI", "N", 0xFF7C3AED, "https://api.novita.ai/v3/openai/", "Llama/Qwen gratuits", "https://novita.ai/settings/key-management", true, 12),
        p("cohere", "Cohere", "C", 0xFF0D9488, "https://api.cohere.ai/compatibility/v1/", "Command R+", "https://dashboard.cohere.com/api-keys", true, 13),
        p("github", "GitHub Models", "G", 0xFF111827, "https://models.inference.ai.azure.com/", "GPT-4o, Llama, Phi", "https://github.com/settings/tokens", true, 14),
        p("cloudflare", "Cloudflare Workers AI", "C", 0xFFF59E0B, "https://api.cloudflare.com/client/v4/accounts/YOUR_ACCOUNT/ai/v1/", "Llama/Qwen edge", "https://dash.cloudflare.com/profile/api-tokens", true, 15),
        p("perplexity", "Perplexity", "P", 0xFF0EA5E9, "https://api.perplexity.ai/", "Sonar avec recherche web", "https://www.perplexity.ai/settings/api", true, 16),
        p("xai", "xAI Grok", "X", 0xFF111827, "https://api.x.ai/v1/", "Grok", "https://console.x.ai", true, 17),
        p("huggingface", "HuggingFace", "H", 0xFFF59E0B, "https://router.huggingface.co/v1/", "Routeur multi-modèles", "https://huggingface.co/settings/tokens", true, 18),
        p("chutes", "Chutes", "C", 0xFF10B981, "https://llm.chutes.ai/v1/", "Modèles gratuits", "https://chutes.ai", true, 19),
        p("targon", "Targon", "T", 0xFF6366F1, "https://api.targon.ai/v1/", "Modèles ouverts", "https://targon.ai", true, 20),
        p("kluster", "Kluster AI", "K", 0xFF8B5CF6, "https://api.kluster.ai/v1/", "Llama/DeepSeek", "https://platform.kluster.ai", true, 21),

        p("firecrawl", "Firecrawl Search", "F", 0xFFEF4444, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://firecrawl.dev", true, 30),
        p("linkup", "Linkup Search", "L", 0xFF22C55E, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://linkup.so", true, 31),
        p("serp", "SerpSearch", "S", 0xFF2563EB, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://serpapi.com", true, 32),
        p("brave", "Brave Search", "B", 0xFFF97316, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://brave.com/search/api", true, 33),
        p("outcrawl", "Outcrawl Search", "O", 0xFF14B8A6, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://outcrawl.com", true, 34),
        p("tavily", "Tavily Search", "T", 0xFFF59E0B, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://tavily.com", true, 35),
        p("exa", "Exa Search", "E", 0xFF3B82F6, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://exa.ai", true, 36),
        p("novai", "NovAI", "N", 0xFF8B5CF6, "", "Free models and limits depend on the provider.", "https://novai.chat", true, 37),
        p("freeinference", "FreeInference", "F", 0xFF991B1B, "", "Free models and limits depend on the provider.", "https://freeinference.ai", true, 38),
        p("freemodel", "FreeModel", "F", 0xFF22C55E, "", "Free models and limits depend on the provider.", "https://freemodel.dev", true, 39),
        p("powertokens", "PowerTokens", "P", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://powertokens.ai", true, 40),
        p("rime", "Rime", "R", 0xFFEA580C, "", "Free models and limits depend on the provider.", "https://rime.ai", true, 41),
        p("freeai", "Free.ai", "F", 0xFF16A34A, "", "Free models and limits depend on the provider.", "https://free.ai", true, 42),
        p("blockrun", "BlockRun", "B", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://blockrun.ai", true, 43),
        p("moondream", "Moondream", "M", 0xFF4F46E5, "", "Free models and limits depend on the provider.", "https://moondream.ai", true, 44),
        p("apinex", "APINex", "A", 0xFF06B6D4, "", "Free models and limits depend on the provider.", "https://apinex.io", true, 45),
        p("iteracompute", "IteraCompute", "I", 0xFFF59E0B, "", "Free models and limits depend on the provider.", "https://iteracompute.com", true, 46),
        p("kenari", "Kenari", "K", 0xFFD97706, "", "Free models and limits depend on the provider.", "https://kenari.ai", true, 47),
        p("kiosapi", "KiosAPI", "K", 0xFF15803D, "", "Free models and limits depend on the provider.", "https://kiosapi.com", true, 48),
        p("jamai", "JamAI Base", "J", 0xFF0D9488, "", "Free models and limits depend on the provider.", "https://jamaibase.com", true, 49),
        p("nabh", "nabh.cloud", "N", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://nabh.cloud", true, 50),
        p("nararouter", "NaraRouter", "N", 0xFF2563EB, "", "Free models and limits depend on the provider.", "https://nararouter.com", true, 51),
        p("speka", "Speka", "S", 0xFFD97706, "", "Free models and limits depend on the provider.", "https://speka.ai", true, 52),
        p("typhoon", "Typhoon", "T", 0xFFDC2626, "", "Free models and limits depend on the provider.", "https://opentyphoon.ai", true, 53),
        p("plugsky", "Plugsky", "P", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://plugsky.com", true, 54),
        p("inferbase", "Inferbase", "I", 0xFF2563EB, "", "Free models and limits depend on the provider.", "https://inferbase.ai", true, 55),
        p("simplellm", "SimpleLLM", "S", 0xFF0D9488, "", "Free models and limits depend on the provider.", "https://simplellm.dev", true, 56),
        p("llmtr", "LLMTR", "L", 0xFF16A34A, "", "Free models and limits depend on the provider.", "https://llmtr.com", true, 57),
        p("gizmo", "Gizmo", "G", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://gizmo.ai", true, 58),
        p("agnes", "Agnes AI", "A", 0xFF111827, "", "Free models and limits depend on the provider.", "https://agnes.ai", true, 59),
        p("siliconflow", "SiliconFlow", "S", 0xFF6D28D9, "", "Free models and limits depend on the provider.", "https://siliconflow.cn", true, 60),
        p("routeway", "Routeway", "R", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://routeway.ai", true, 61),
        p("bazaarlink", "BazaarLink", "B", 0xFFDC2626, "", "Free models and limits depend on the provider.", "https://bazaarlink.ai", true, 62),
        p("ainative", "AINative Studio", "A", 0xFF4C1D95, "", "Free models and limits depend on the provider.", "https://ainative.studio", true, 63),
        p("aion", "Aion Labs", "A", 0xFF4F46E5, "", "Free models and limits depend on the provider.", "https://aionlabs.ai", true, 64),
        p("requesty", "Requesty", "R", 0xFF2563EB, "", "Free models and limits depend on the provider.", "https://requesty.ai", true, 65),
        p("navyai", "NavyAI", "N", 0xFF1D4ED8, "", "Free models and limits depend on the provider.", "https://navyai.ai", true, 66),
        p("blazeapi", "BlazeAPI", "B", 0xFFEA580C, "", "Free models and limits depend on the provider.", "https://blazeapi.com", true, 67),
        p("lucidity", "Lucidity Composite", "L", 0xFF6366F1, "", "Free models and limits depend on the provider.", "https://lucidity.ai", true, 68),
        p("apiairforce", "Api.Airforce", "A", 0xFF0EA5E9, "", "Free models and limits depend on the provider.", "https://api.airforce", true, 69),
        p("dreamprompting", "DreamPrompting", "D", 0xFFDB2777, "", "Free models and limits depend on the provider.", "https://dreamprompting.ai", true, 70),
        p("waterfall", "Waterfall", "W", 0xFF0D9488, "", "Free models and limits depend on the provider.", "https://waterfall.ai", true, 71),
        p("logfare", "Logfare", "L", 0xFFCA8A04, "", "Free models and limits depend on the provider.", "https://logfare.ai", true, 72),
        p("llm7", "LLM7", "L", 0xFF3B82F6, "", "Free models and limits depend on the provider.", "https://llm7.io", true, 73),
        p("opencode", "OpenCode Zen", "O", 0xFF111827, "", "Free models and limits depend on the provider.", "https://opencode.ai", true, 74),
        p("amd", "AMD Radeon Cloud", "R", 0xFFDC2626, "", "Modèles partagés gratuits ; quota quotidien par compte", "https://amd.com", true, 75),
        p("sail", "Sail Research", "S", 0xFF0F766E, "", "5 $ de crédit par mois ; moyen de paiement requis", "https://sailresearch.ai", true, 76),
        p("iflytek", "iFlytek Spark", "i", 0xFF0284C7, "", "Spark Lite gratuit ; identité cn requise", "https://xinghuo.xfyun.cn", true, 77),
        p("aclide", "ACLIDE", "A", 0xFF6366F1, "", "Free models and limits depend on the provider.", "https://aclide.ai", true, 78),
        p("electronhub", "ElectronHub", "E", 0xFF6366F1, "", "Free models and limits depend on the provider.", "https://electronhub.ai", true, 79),
        p("router9", "Router9", "R", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://router9.ai", true, 80),
        p("septor", "Septor Labs", "S", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://septor.ai", true, 81),
        p("clod", "CLōD", "C", 0xFF16A34A, "", "Free models and limits depend on the provider.", "https://clod.ai", true, 82),
        p("unorouter", "UnoRouter", "U", 0xFFDC2626, "", "Modèles :free, 1 requête/min chacun", "https://unorouter.com", true, 83),
        p("anyapi", "AnyAPI", "A", 0xFF0EA5E9, "", "100 K tokens/jour sur les modèles free et basic", "https://anyapi.ai", true, 84),
        p("modelscope", "ModelScope", "M", 0xFF4F46E5, "", "2000 req/jour ; nécessite une liaison Alibaba Cloud cn", "https://modelscope.cn", true, 85),
        p("bai", "B.AI", "B", 0xFF6B7280, "", "Modèle promo à 0 $ pour une durée limitée", "https://b.ai", true, 86),
        p("longcat", "LongCat", "L", 0xFF22C55E, "", "Meituan ; quota gratuit quotidien, inscription par e-mail possible", "https://longcat.ai", true, 87),
        p("volcengine", "Volcengine Ark", "V", 0xFF2563EB, "", "Doubao, 2 M de tokens/jour/modèle ; identité cn requise", "https://volcengine.com", true, 88),
        p("qianfan", "Baidu Qianfan", "B", 0xFF1D4ED8, "", "ERNIE Speed/Lite/Tiny gratuits ; identité cn requise", "https://qianfan.cloud.baidu.com", true, 89),

        p("pollinations", "Pollinations", "P", 0xFF10B981, "https://text.pollinations.ai/openai", "Offre gratuite anonyme", "https://pollinations.ai", false, 7),
        p("kilo", "Kilo", "K", 0xFFFACC15, "https://api.kilo.ai/api/openrouter/v1/", "Offre gratuite anonyme", "https://kilo.ai", false, 8),
        p("ovh", "Ovh", "O", 0xFF0050D1, "https://oai.endpoints.kepler.ai.cloud.ovh.net/v1/", "Offre gratuite anonyme", "https://endpoints.ai.cloud.ovh.net", false, 9),
        p("aihorde", "Aihorde", "A", 0xFF3B82F6, "https://aihorde.net/api/v2/", "Offre gratuite anonyme", "https://aihorde.net", false, 10),
        p("parallel", "Parallel Search", "P", 0xFF3B82F6, "", "Recherche web, fonctionne sans clé", "", false, 11),
        p("keenable", "Keenable Search", "K", 0xFF8B5CF6, "", "Recherche web, fonctionne sans clé", "", false, 12),

        p("custom", "Personnalisé (compatible OpenAI)", "⚙", 0xFF475569, "", "llama.cpp, LM Studio, vLLM, n'importe quelle URL", "", false, 99)
    )

    fun find(id: String): Provider? = list.firstOrNull { it.id == id }
}

object DefaultModels {
    val list = listOf(
        // --- Captures FreeLLMAPI : OVH ---
        AiModel("ovh_qwen38", "Qwen3.8 27B (OVH)", "ovh", "ovh", "Frontier", listOf("outils"), "Qwen/Qwen3-32B"),
        AiModel("ovh_qwen36", "Qwen3.6 27B (OVH)", "ovh", "ovh", "Large", listOf("outils"), "Qwen/Qwen3-32B"),
        AiModel("ovh_qwen35_397", "Qwen3.5 397B (OVH)", "ovh", "ovh", "Large", listOf("outils"), "Qwen/Qwen3-235B-A22B"),
        AiModel("ovh_qwen35_9", "Qwen3.5 9B (OVH)", "ovh", "ovh", "Medium", listOf("outils"), "Qwen/Qwen3-8B"),
        AiModel("ovh_gptoss120", "GPT-OSS 120B (OVH)", "ovh", "ovh", "Medium", listOf("outils"), "openai/gpt-oss-120b"),
        AiModel("ovh_gptoss20", "GPT-OSS 20B (OVH)", "ovh", "ovh", "Medium", listOf("outils"), "openai/gpt-oss-20b"),
        AiModel("ovh_llama33", "Llama 3.3 70B (OVH)", "ovh", "ovh", "Medium", listOf("outils"), "Meta-Llama-3_3-70B-Instruct"),
        AiModel("ovh_mistral", "Mistral Small 3.2 24B (OVH)", "ovh", "ovh", "Medium", listOf("outils"), "Mistral-Small-3.2-24B-Instruct-2506"),
        AiModel("ovh_qwen_vl", "Qwen2.5 VL 72B (OVH)", "ovh", "ovh", "Small", listOf("vision"), "Qwen/Qwen2.5-VL-72B-Instruct"),
        AiModel("ovh_qwen_guard", "Qwen3Guard Gen 8B (OVH safety)", "ovh", "ovh", "Small", emptyList(), "Qwen/Qwen3Guard-Gen-8B"),

        // --- Captures FreeLLMAPI : Kilo ---
        AiModel("kilo_nemotron550", "Nemotron 3 Ultra 550B (Kilo)", "kilo", "kilo", "Large", listOf("outils"), "nvidia/llama-3.1-nemotron-ultra-253b-v1:free"),
        AiModel("kilo_auto", "Kilo Auto Free", "kilo", "kilo", "Medium", listOf("outils"), "kilo-auto/free"),
        AiModel("kilo_free_router", "Free Router (Kilo)", "kilo", "kilo", "Medium", listOf("outils", "vision"), "openrouter/free"),
        AiModel("kilo_nemotron_light", "Nemotron 3.5 Lightning (Kilo)", "kilo", "kilo", "Medium", listOf("outils"), "nvidia/nemotron-4-340b-instruct:free"),
        AiModel("kilo_nemotron_nano", "Nemotron 3 Nano Omni Reasoning (Kilo)", "kilo", "kilo", "Medium", listOf("vision"), "nvidia/nemotron-nano-12b-v2-vl:free"),

        // --- Captures FreeLLMAPI : AI Horde ---
        AiModel("aihorde_gemma4", "Gemma 4 31B Heretic (AI Horde)", "aihorde", "aihorde", "Large", emptyList(), "google/gemma-3-27b-it"),
        AiModel("aihorde_gemma4_unc", "Gemma 4 E4B Uncensored Aggressive (AI Horde)", "aihorde", "aihorde", "Small", emptyList(), "google/gemma-3-12b-it"),
        AiModel("aihorde_gemma4_hauhau", "Gemma-4-E4B-Uncensored-HauhauCS-Aggressive", "aihorde", "aihorde", "Small", emptyList(), "google/gemma-3-4b-it"),
        AiModel("aihorde_llama32", "Llama 3.2 3B (AI Horde)", "aihorde", "aihorde", "Small", emptyList(), "meta-llama/Llama-3.2-3B-Instruct"),

        // --- Pollinations (sans clé) ---
        AiModel("pollinations_openai", "OpenAI (Pollinations)", "pollinations", "pollinations", "Frontier", listOf("outils"), "openai"),
        AiModel("pollinations_openai_fast", "OpenAI Fast (Pollinations)", "pollinations", "pollinations", "Large", listOf("outils"), "openai-fast"),
        AiModel("pollinations_mistral", "Mistral (Pollinations)", "pollinations", "pollinations", "Medium", listOf("outils"), "mistral"),
        AiModel("pollinations_deepseek", "DeepSeek (Pollinations)", "pollinations", "pollinations", "Large", listOf("outils"), "deepseek"),
        AiModel("pollinations_qwen", "Qwen Coder (Pollinations)", "pollinations", "pollinations", "Medium", listOf("code"), "qwen-coder"),
        AiModel("pollinations_llama", "Llama (Pollinations)", "pollinations", "pollinations", "Medium", listOf("outils"), "llama"),

        // --- Google ---
        AiModel("google_gemini25_flash", "Gemini 2.5 Flash (Google)", "google_ai", "google", "Frontier", listOf("outils", "vision"), "gemini-2.5-flash"),
        AiModel("google_gemini25_pro", "Gemini 2.5 Pro (Google)", "google_ai", "google", "Frontier", listOf("outils", "vision"), "gemini-2.5-pro"),
        AiModel("google_gemini20_flash", "Gemini 2.0 Flash (Google)", "google_ai", "google", "Medium", listOf("outils", "vision"), "gemini-2.0-flash"),

        // --- Groq ---
        AiModel("groq_llama33", "Llama 3.3 70B Versatile (Groq)", "groq", "groq", "Large", listOf("outils"), "llama-3.3-70b-versatile"),
        AiModel("groq_llama31_8b", "Llama 3.1 8B Instant (Groq)", "groq", "groq", "Small", listOf("outils"), "llama-3.1-8b-instant"),
        AiModel("groq_qwen32", "Qwen 3 32B (Groq)", "groq", "groq", "Large", listOf("outils"), "qwen/qwen3-32b"),
        AiModel("groq_kimi", "Kimi K2 Instruct (Groq)", "groq", "groq", "Frontier", listOf("outils"), "moonshotai/kimi-k2-instruct"),

        // --- OpenRouter ---
        AiModel("openrouter_free", "OpenRouter Free Router", "openrouter", "openrouter", "Medium", listOf("outils"), "openrouter/free"),
        AiModel("openrouter_llama33", "Llama 3.3 70B Instruct Free (OpenRouter)", "openrouter", "openrouter", "Medium", listOf("outils"), "meta-llama/llama-3.3-70b-instruct:free"),
        AiModel("openrouter_deepseek", "DeepSeek R1 Free (OpenRouter)", "openrouter", "openrouter", "Frontier", listOf("raisonnement"), "deepseek/deepseek-r1:free"),

        // --- Cerebras ---
        AiModel("cerebras_llama31", "Llama 3.1 8B (Cerebras)", "cerebras", "cerebras", "Small", listOf("outils"), "llama3.1-8b"),
        AiModel("cerebras_qwen3", "Qwen 3 32B (Cerebras)", "cerebras", "cerebras", "Large", listOf("outils"), "qwen-3-32b"),

        // --- Autres ---
        AiModel("mistral_small", "Mistral Small (Mistral)", "mistral", "mistral", "Medium", listOf("outils"), "mistral-small-latest"),
        AiModel("mistral_large", "Mistral Large (Mistral)", "mistral", "mistral", "Frontier", listOf("outils"), "mistral-large-latest"),
        AiModel("deepseek_chat", "DeepSeek Chat (DeepSeek)", "deepseek", "deepseek", "Large", listOf("outils"), "deepseek-chat"),
        AiModel("deepseek_reasoner", "DeepSeek Reasoner (DeepSeek)", "deepseek", "deepseek", "Frontier", listOf("raisonnement"), "deepseek-reasoner"),
        AiModel("together_llama33", "Llama 3.3 70B (Together)", "together", "together", "Large", listOf("outils"), "meta-llama/Llama-3.3-70B-Instruct-Turbo"),
        AiModel("hf_llama33", "Llama 3.3 70B (HuggingFace)", "huggingface", "huggingface", "Large", listOf("outils"), "meta-llama/Llama-3.3-70B-Instruct"),

        // --- Custom ---
        AiModel("custom_default", "Modèle personnalisé", "custom", "custom", "Medium", listOf("outils"), "gpt-4o-mini")
    )

    fun find(id: String): AiModel? = list.firstOrNull { it.id == id }

    fun dynamicModel(providerId: String, apiModelId: String): AiModel {
        val lower = apiModelId.lowercase()
        val caps = when {
            lower.contains("vl") || lower.contains("vision") || lower.contains("omni") -> listOf("vision")
            lower.contains("reason") || lower.contains("r1") || lower.contains("thinking") || lower.contains("o1") || lower.contains("o3") -> listOf("raisonnement")
            lower.contains("coder") || lower.contains("code") -> listOf("code")
            else -> listOf("outils")
        }
        val tier = when {
            lower.contains("pro") || lower.contains("opus") || lower.contains("ultra") || lower.contains("405b") || lower.contains("235b") -> "Frontier"
            lower.contains("70b") || lower.contains("72b") || lower.contains("120b") || lower.contains("large") -> "Large"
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
