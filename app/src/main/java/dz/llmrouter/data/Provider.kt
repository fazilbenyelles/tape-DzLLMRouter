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

        Provider("firecrawl", "Firecrawl Search", "F", 0xFFEF4444, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://firecrawl.dev", true, 10),
        Provider("linkup", "Linkup Search", "L", 0xFF22C55E, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://linkup.so", true, 11),
        Provider("parallel", "Parallel Search", "P", 0xFF3B82F6, "", "Recherche web pour le chat, fonctionne sans clé", "", false, 12),
        Provider("serp", "SerpSearch", "S", 0xFF2563EB, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://serpapi.com", true, 13),
        Provider("brave", "Brave Search", "B", 0xFFF97316, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://brave.com/search/api", true, 14),
        Provider("keenable", "Keenable Search", "K", 0xFF8B5CF6, "", "Recherche web pour le chat, fonctionne sans clé", "", false, 15),
        Provider("outcrawl", "Outcrawl Search", "O", 0xFF14B8A6, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://outcrawl.com", true, 16),
        Provider("tavily", "Tavily Search", "T", 0xFFF59E0B, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://tavily.com", true, 17),
        Provider("exa", "Exa Search", "E", 0xFF3B82F6, "", "Recherche web pour le chat, crédits mensuels gratuits", "https://exa.ai", true, 18),

        Provider("novai", "NovAI", "N", 0xFF8B5CF6, "", "Free models and limits depend on the provider.", "https://novai.chat", true, 20),
        Provider("freeinference", "FreeInference", "F", 0xFF991B1B, "", "Free models and limits depend on the provider.", "https://freeinference.ai", true, 21),
        Provider("freemodel", "FreeModel", "F", 0xFF22C55E, "", "Free models and limits depend on the provider.", "https://freemodel.dev", true, 22),
        Provider("powertokens", "PowerTokens", "P", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://powertokens.ai", true, 23),
        Provider("rime", "Rime", "R", 0xFFEA580C, "", "Free models and limits depend on the provider.", "https://rime.ai", true, 24),
        Provider("freeai", "Free.ai", "F", 0xFF16A34A, "", "Free models and limits depend on the provider.", "https://free.ai", true, 25),
        Provider("blockrun", "BlockRun", "B", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://blockrun.ai", true, 26),
        Provider("moondream", "Moondream", "M", 0xFF4F46E5, "", "Free models and limits depend on the provider.", "https://moondream.ai", true, 27),
        Provider("apinex", "APINex", "A", 0xFF06B6D4, "", "Free models and limits depend on the provider.", "https://apinex.io", true, 28),
        Provider("iteracompute", "IteraCompute", "I", 0xFFF59E0B, "", "Free models and limits depend on the provider.", "https://iteracompute.com", true, 29),
        Provider("kenari", "Kenari", "K", 0xFFD97706, "", "Free models and limits depend on the provider.", "https://kenari.ai", true, 30),
        Provider("kiosapi", "KiosAPI", "K", 0xFF15803D, "", "Free models and limits depend on the provider.", "https://kiosapi.com", true, 31),
        Provider("jamai", "JamAI Base", "J", 0xFF0D9488, "", "Free models and limits depend on the provider.", "https://jamaibase.com", true, 32),
        Provider("nabh", "nabh.cloud", "N", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://nabh.cloud", true, 33),
        Provider("nararouter", "NaraRouter", "N", 0xFF2563EB, "", "Free models and limits depend on the provider.", "https://nararouter.com", true, 34),
        Provider("speka", "Speka", "S", 0xFFD97706, "", "Free models and limits depend on the provider.", "https://speka.ai", true, 35),
        Provider("typhoon", "Typhoon", "T", 0xFFDC2626, "", "Free models and limits depend on the provider.", "https://opentyphoon.ai", true, 36),
        Provider("plugsky", "Plugsky", "P", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://plugsky.com", true, 37),
        Provider("inferbase", "Inferbase", "I", 0xFF2563EB, "", "Free models and limits depend on the provider.", "https://inferbase.ai", true, 38),
        Provider("simplellm", "SimpleLLM", "S", 0xFF0D9488, "", "Free models and limits depend on the provider.", "https://simplellm.dev", true, 39),
        Provider("llmtr", "LLMTR", "L", 0xFF16A34A, "", "Free models and limits depend on the provider.", "https://llmtr.com", true, 40),
        Provider("gizmo", "Gizmo", "G", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://gizmo.ai", true, 41),

        Provider("agnes", "Agnes AI", "A", 0xFF111827, "", "Free models and limits depend on the provider.", "https://agnes.ai", true, 42),
        Provider("siliconflow", "SiliconFlow", "S", 0xFF6D28D9, "", "Free models and limits depend on the provider.", "https://siliconflow.cn", true, 43),
        Provider("routeway", "Routeway", "R", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://routeway.ai", true, 44),
        Provider("bazaarlink", "BazaarLink", "B", 0xFFDC2626, "", "Free models and limits depend on the provider.", "https://bazaarlink.ai", true, 45),
        Provider("ainative", "AINative Studio", "A", 0xFF4C1D95, "", "Free models and limits depend on the provider.", "https://ainative.studio", true, 46),
        Provider("aion", "Aion Labs", "A", 0xFF4F46E5, "", "Free models and limits depend on the provider.", "https://aionlabs.ai", true, 47),
        Provider("requesty", "Requesty", "R", 0xFF2563EB, "", "Free models and limits depend on the provider.", "https://requesty.ai", true, 48),
        Provider("navyai", "NavyAI", "N", 0xFF1D4ED8, "", "Free models and limits depend on the provider.", "https://navyai.ai", true, 49),

        Provider("blazeapi", "BlazeAPI", "B", 0xFFEA580C, "", "Free models and limits depend on the provider.", "https://blazeapi.com", true, 50),
        Provider("lucidity", "Lucidity Composite", "L", 0xFF6366F1, "", "Free models and limits depend on the provider.", "https://lucidity.ai", true, 51),
        Provider("apiairforce", "Api.Airforce", "A", 0xFF0EA5E9, "", "Free models and limits depend on the provider.", "https://api.airforce", true, 52),
        Provider("dreamprompting", "DreamPrompting", "D", 0xFFDB2777, "", "Free models and limits depend on the provider.", "https://dreamprompting.ai", true, 53),
        Provider("waterfall", "Waterfall", "W", 0xFF0D9488, "", "Free models and limits depend on the provider.", "https://waterfall.ai", true, 54),
        Provider("logfare", "Logfare", "L", 0xFFCA8A04, "", "Free models and limits depend on the provider.", "https://logfare.ai", true, 55),
        Provider("llm7", "LLM7", "L", 0xFF3B82F6, "", "Free models and limits depend on the provider.", "https://llm7.io", true, 56),
        Provider("opencode", "OpenCode Zen", "O", 0xFF111827, "", "Free models and limits depend on the provider.", "https://opencode.ai", true, 57),

        Provider("amd", "AMD Radeon Cloud", "R", 0xFFDC2626, "", "Modèles partagés gratuits ; quota quotidien par compte", "https://amd.com", true, 58),
        Provider("sail", "Sail Research", "S", 0xFF0F766E, "", "5 $ de crédit par mois ; moyen de paiement requis", "https://sailresearch.ai", true, 59),
        Provider("iflytek", "iFlytek Spark", "i", 0xFF0284C7, "", "Spark Lite gratuit ; identité cn requise", "https://xinghuo.xfyun.cn", true, 60),
        Provider("aclide", "ACLIDE", "A", 0xFF6366F1, "", "Free models and limits depend on the provider.", "https://aclide.ai", true, 61),
        Provider("electronhub", "ElectronHub", "E", 0xFF6366F1, "", "Free models and limits depend on the provider.", "https://electronhub.ai", true, 62),
        Provider("router9", "Router9", "R", 0xFF7C3AED, "", "Free models and limits depend on the provider.", "https://router9.ai", true, 63),
        Provider("septor", "Septor Labs", "S", 0xFF0284C7, "", "Free models and limits depend on the provider.", "https://septor.ai", true, 64),
        Provider("clod", "CLōD", "C", 0xFF16A34A, "", "Free models and limits depend on the provider.", "https://clod.ai", true, 65),

        Provider("unorouter", "UnoRouter", "U", 0xFFDC2626, "", "Modèles :free, 1 requête/min chacun", "https://unorouter.com", true, 66),
        Provider("anyapi", "AnyAPI", "A", 0xFF0EA5E9, "", "100 K tokens/jour sur les modèles free et basic", "https://anyapi.ai", true, 67),
        Provider("modelscope", "ModelScope", "M", 0xFF4F46E5, "", "2000 req/jour ; nécessite une liaison Alibaba Cloud cn", "https://modelscope.cn", true, 68),
        Provider("bai", "B.AI", "B", 0xFF6B7280, "", "Modèle promo à 0 $ pour une durée limitée", "https://b.ai", true, 69),
        Provider("longcat", "LongCat", "L", 0xFF22C55E, "", "Meituan ; quota gratuit quotidien, inscription par e-mail possible", "https://longcat.ai", true, 70),
        Provider("volcengine", "Volcengine Ark", "V", 0xFF2563EB, "", "Doubao, 2 M de tokens/jour/modèle ; identité cn requise", "https://volcengine.com", true, 71),
        Provider("qianfan", "Baidu Qianfan", "B", 0xFF1D4ED8, "", "ERNIE Speed/Lite/Tiny gratuits ; identité cn requise", "https://qianfan.cloud.baidu.com", true, 72),

        Provider("custom", "Personnalisé (compatible OpenAI)", "⚙", 0xFF475569, "", "llama.cpp, LM Studio, vLLM, n'importe quelle URL de base", "", false, 99)
    )

    fun find(id: String): Provider? = list.firstOrNull { it.id == id }
}

object DefaultModels {
    val list = listOf(
        AiModel("ovh_qwen38", "Qwen3.8 27B (OVH)", "ovh", "ovh", "Frontier", listOf("outils"), "Qwen/Qwen3-32B"),
        AiModel("kilo_nemotron550", "Nemotron 3 Ultra 550B (Kilo)", "kilo", "kilo", "Large", listOf("outils"), "nvidia/llama-3.1-nemotron-ultra-253b-v1:free"),
        AiModel("ovh_qwen36", "Qwen3.6 27B (OVH)", "ovh", "ovh", "Large", listOf("outils"), "Qwen/Qwen3-32B"),
        AiModel("ovh_qwen35_397", "Qwen3.5 397B (OVH)", "ovh", "ovh", "Large", listOf("outils"), "Qwen/Qwen3-235B-A22B"),
        AiModel("aihorde_gemma4", "Gemma 4 31B Heretic (AI Horde)", "aihorde", "aihorde", "Large", emptyList(), "google/gemma-3-27b-it"),
        AiModel("kilo_auto", "Kilo Auto Free", "kilo", "kilo", "Medium", listOf("outils"), "kilo-auto/free"),
        AiModel("ovh_qwen35_9", "Qwen3.5 9B (OVH)", "ovh", "ovh", "Medium", listOf("outils"), "Qwen/Qwen3-8B"),
        AiModel("kilo_free_router", "Free Router (Kilo)", "kilo", "kilo", "Medium", listOf("outils", "vision"), "openrouter/free"),
        AiModel("kilo_nemotron_light", "Nemotron 3.5 Lightning (Kilo)", "kilo", "kilo", "Medium", listOf("outils"), "nvidia/nemotron-4-340b-instruct:free"),
        AiModel("ovh_gptoss120", "GPT-OSS 120B (OVH)", "ovh", "ovh", "Medium", listOf("outils"), "openai/gpt-oss-120b"),
        AiModel("ovh_gptoss20", "GPT-OSS 20B (OVH)", "ovh", "ovh", "Medium", listOf("outils"), "openai/gpt-oss-20b"),
        AiModel("kilo_nemotron_nano", "Nemotron 3 Nano Omni Reasoning (Kilo)", "kilo", "kilo", "Medium", listOf("vision"), "nvidia/nemotron-nano-12b-v2-vl:free"),
        AiModel("ovh_llama33", "Llama 3.3 70B (OVH)", "ovh", "ovh", "Medium", listOf("outils"), "meta-llama/Llama-3.3-70B-Instruct"),
        AiModel("ovh_mistral", "Mistral Small 3.2 24B (OVH)", "ovh", "ovh", "Medium", listOf("outils"), "mistralai/Mistral-Small-3.2-24B-Instruct-2506"),
        AiModel("ovh_qwen_vl", "Qwen2.5 VL 72B (OVH)", "ovh", "ovh", "Small", listOf("vision"), "Qwen/Qwen2.5-VL-72B-Instruct"),
        AiModel("aihorde_gemma4_unc", "Gemma 4 E4B Uncensored Aggressive (AI Horde)", "aihorde", "aihorde", "Small", emptyList(), "google/gemma-3-12b-it"),
        AiModel("aihorde_gemma4_hauhau", "Gemma-4-E4B-Uncensored-HauhauCS-Aggressive", "aihorde", "aihorde", "Small", emptyList(), "google/gemma-3-4b-it"),
        AiModel("ovh_qwen_guard", "Qwen3Guard Gen 8B (OVH safety)", "ovh", "ovh", "Small", emptyList(), "Qwen/Qwen3Guard-Gen-8B"),
        AiModel("aihorde_llama32", "Llama 3.2 3B (AI Horde)", "aihorde", "aihorde", "Small", emptyList(), "meta-llama/Llama-3.2-3B-Instruct"),

        AiModel("google_gemini25_pro", "Gemini 2.5 Pro (Google)", "google_ai", "google", "Frontier", listOf("outils", "vision"), "gemini-2.5-pro"),
        AiModel("google_gemini25_flash", "Gemini 2.5 Flash (Google)", "google_ai", "google", "Frontier", listOf("outils", "vision"), "gemini-2.5-flash"),
        AiModel("google_gemini20_flash", "Gemini 2.0 Flash (Google)", "google_ai", "google", "Medium", listOf("outils", "vision"), "gemini-2.0-flash"),
        AiModel("google_gemma3_27b", "Gemma 3 27B (Google)", "google_ai", "google", "Large", listOf("outils", "vision"), "gemma-3-27b-it"),

        AiModel("groq_llama33", "Llama 3.3 70B Versatile (Groq)", "groq", "groq", "Large", listOf("outils"), "llama-3.3-70b-versatile"),
        AiModel("groq_llama31_8b", "Llama 3.1 8B Instant (Groq)", "groq", "groq", "Small", listOf("outils"), "llama-3.1-8b-instant"),
        AiModel("groq_qwen32", "Qwen 3 32B (Groq)", "groq", "groq", "Large", listOf("outils"), "qwen/qwen3-32b"),
        AiModel("groq_kimi", "Kimi K2 Instruct (Groq)", "groq", "groq", "Frontier", listOf("outils"), "moonshotai/kimi-k2-instruct"),

        AiModel("openrouter_free", "OpenRouter Free Router", "openrouter", "openrouter", "Medium", listOf("outils"), "openrouter/free"),
        AiModel("openrouter_llama33", "Llama 3.3 70B Instruct Free (OpenRouter)", "openrouter", "openrouter", "Medium", listOf("outils"), "meta-llama/llama-3.3-70b-instruct:free"),
        AiModel("openrouter_deepseek", "DeepSeek R1 Free (OpenRouter)", "openrouter", "openrouter", "Frontier", listOf("raisonnement"), "deepseek/deepseek-r1:free"),
        AiModel("openrouter_qwen_coder", "Qwen2.5 Coder 32B Free (OpenRouter)", "openrouter", "openrouter", "Large", listOf("code"), "qwen/qwen-2.5-coder-32b-instruct:free"),

        AiModel("cerebras_llama31", "Llama 3.1 8B (Cerebras)", "cerebras", "cerebras", "Small", listOf("outils"), "llama3.1-8b"),
        AiModel("cerebras_qwen3", "Qwen 3 32B (Cerebras)", "cerebras", "cerebras", "Large", listOf("outils"), "qwen-3-32b"),
        AiModel("cerebras_gptoss", "GPT-OSS 120B (Cerebras)", "cerebras", "cerebras", "Frontier", listOf("outils"), "gpt-oss-120b")
    )

    fun find(id: String): AiModel? = list.firstOrNull { it.id == id }
}
