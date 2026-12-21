package dz.llmrouter.agent

import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.net.ChatAttachment
import dz.llmrouter.router.FailoverEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class AgentEngine(
    private val repo: ProviderRepository,
    private val router: FailoverEngine,
    private val tools: ToolExecutor,
    private val history: AgentHistory
) {
    @Volatile private var cancelRequested = false

    private val allowedNormal = setOf(
        "engine_status", "write_file", "edit_file", "read_file", "list_files", "delete_file",
        "rename_file", "copy_file", "inspect_media",
        "grep_workspace", "snapshot_create", "snapshot_restore", "snapshot_list",
        "export_zip", "web_fetch", "run_shell", "run_verify", "kill_server"
    )
    private val allowedPlan = setOf("engine_status", "list_files", "read_file", "inspect_media", "grep_workspace", "web_fetch")

    fun cancel() { cancelRequested = true }

    private fun buildSystemPrompt(attachments: List<ChatAttachment>): String {
        val attInfo = if (attachments.isEmpty()) "" else {
            "\nFICHIERS JOINTS PAR L'UTILISATEUR:\n" + attachments.joinToString("\n") {
                "- ${it.kind.uppercase()}: imports/${java.io.File(it.path).name} (mime=${it.mime})"
            } + "\nUtilise inspect_media, read_file ou analyse directement l'image jointe."
        }
        return """
Tu es FazilBnAgent, un agent de développement autonome intégré dans Android (sans Termux).

WORKSPACE: ${tools.workspace.absolutePath}
IMPORTS: imports/ (contient les fichiers/images/vidéos envoyés par l'utilisateur)

OUTILS (un seul appel par réponse, JSON strict SANS balises XML):
1. engine_status: {}
2. write_file: {"path":"snake/index.html","content":"...","append":false}
3. edit_file: {"path":"snake/index.html","find":"ancien","replace":"nouveau","count":1}
4. read_file: {"path":"snake/index.html","offset":0,"limit":200}
5. list_files: {"path":"snake"}
6. delete_file: {"path":"snake/vieux.txt"}
7. rename_file: {"from":"a.html","to":"b.html"}
8. copy_file: {"from":"a.html","to":"b.html"}
9. inspect_media: {"path":"imports"}  ← inspecte les images/vidéos/fichiers joints
10. grep_workspace: {"pattern":"score","path":"","caseSensitive":false}
11. snapshot_create: {"name":"avant-opti"}
12. snapshot_restore: {"name":"latest"}
13. snapshot_list: {}
14. export_zip: {"path":"snake"}
15. web_fetch: {"url":"https://..."}
16. run_shell: {"command":"ls snake"}
17. run_verify: {"kind":"html|js|html_run|json|js_code","path":"snake/index.html"}
18. kill_server: {}

FORMAT STRICT:
Réponds UNIQUEMENT par : {"tool":"write_file","args":{"path":"...","content":"..."}}
Jamais de <tool_call>, jamais de texte avant/après un appel d'outil.
Un seul outil par étape. Après l'appel, tu reçois "OBSERVATION (tool): ..." puis tu continues.
Quand tout est terminé : réponds par du texte commençant par "TERMINÉ:" + résumé court.

RÈGLES DE CRÉATION / CORRECTION:
- Pour créer un jeu/app HTML5 : write_file "snake/index.html" directement (ne fais PAS list_files sur "snake" avant, le dossier sera créé automatiquement).
- Ensuite : run_verify kind="html" path="snake/index.html", puis kind="html_run" path="snake/index.html".
- Si HTML_RUNTIME_ERRORS → corrige avec edit_file → re-teste.
- Ne termine JAMAIS sans HTML_OK + HTML_RUNTIME_OK.
- Utilise edit_file pour modifier un fichier existant (économise les tokens).
- Pour une image/fichier joint : le modèle vision l'a déjà reçue, utilise inspect_media ou lis le fichier imports/.
- Chemins toujours relatifs au workspace (ex: "snake/index.html", "imports/photo.jpg").
$attInfo
""".trimIndent()
    }

    suspend fun runTask(
        goalInput: String,
        modelId: String,
        existingSessionId: String?,
        planOnly: Boolean,
        attachments: List<ChatAttachment> = emptyList(),
        onSession: (AgentSession) -> Unit,
        onStep: (AgentEvent) -> Unit
    ): String {
        cancelRequested = false
        val session: AgentSession
        val existingEvents: List<AgentEvent>

        if (existingSessionId != null) {
            val loaded = withContext(Dispatchers.IO) { history.loadSession(existingSessionId) }
            if (loaded != null) { session = loaded.first; existingEvents = loaded.second }
            else { session = withContext(Dispatchers.IO) { history.createSession(goalInput.trim(), modelId) }; existingEvents = emptyList() }
        } else {
            session = withContext(Dispatchers.IO) { history.createSession(goalInput.trim(), modelId) }
            existingEvents = emptyList()
        }

        val sid = session.id
        onSession(session)
        withContext(Dispatchers.IO) { history.setStatus(sid, "running") }

        val allowed = if (planOnly) allowedPlan else allowedNormal
        val hasVisual = attachments.any { it.kind == "image" || it.kind == "video" }
        val requiredCapability = if (hasVisual) "vision" else null

        val goal = goalInput.trim().ifBlank { session.goal }
        val messages = mutableListOf<Pair<String, String>>()
        messages.add("system" to buildSystemPrompt(attachments))

        if (existingEvents.isNotEmpty() && !planOnly) {
            for (ev in existingEvents) {
                when (ev.role) {
                    "assistant" -> messages.add("assistant" to summarizeForReplay(ev.content))
                    "observation" -> messages.add("user" to "OBSERVATION:\n" + ev.content.take(2200))
                    "error" -> messages.add("user" to "ERREUR:\n" + ev.content.take(800))
                    else -> {}
                }
            }
            messages.add("user" to "Reprends la tâche.\nOBJECTIF: ${session.goal}")
        } else {
            messages.add("user" to "OBJECTIF: $goal")
        }
        trimMessages(messages)

        emit(sid, "system", if (planOnly) "Mode PLAN" else "Objectif", goal, if (hasVisual) "Vision auto-activée" else null, onStep)

        val maxSteps = if (planOnly) 6 else 26
        var sameErrorCount = 0
        var lastErrorSig = ""
        var formatRetries = 0

        for (step in 1..maxSteps) {
            if (cancelRequested) {
                emit(sid, "error", "Annulé", "Annulé par l'utilisateur.", null, onStep)
                withContext(Dispatchers.IO) { history.setStatus(sid, "cancelled") }
                return "Annulé."
            }

            val res = withContext(Dispatchers.IO) {
                router.ask(
                    messages = messages,
                    requestedModelId = modelId,
                    maxTokens = 2048,
                    requiredCapability = requiredCapability,
                    attachments = if (step == 1) attachments else emptyList()
                )
            }

            if (res.error != null) {
                emit(sid, "error", "Erreur routeur", res.error, null, onStep)
                withContext(Dispatchers.IO) { history.setStatus(sid, "error") }
                return "Erreur: ${res.error}"
            }

            val answer = res.answer.trim()
            val meta = buildString {
                append(res.providerName).append(" · ").append(res.modelName)
                append(" · ").append(res.latencyMs).append(" ms")
                append(" · ~").append(res.tokensEstimated).append(" tok")
                res.keyLabel?.let { append(" · clé ").append(it) }
            }
            emit(sid, "assistant", "Étape $step", truncForStorage(answer, 12000), meta, onStep)

            val toolCall = parseToolCall(answer, allowed)
            if (toolCall == null) {
                val looksLikeToolAttempt = answer.contains("<tool_call>", true) ||
                    answer.contains("\"tool\"", true) ||
                    answer.contains("\"args\"", true)
                if (looksLikeToolAttempt && formatRetries < 2) {
                    formatRetries++
                    messages.add("assistant" to answer.take(800))
                    messages.add("user" to "FORMAT INVALIDE. Réponds UNIQUEMENT par un objet JSON strict : {\"tool\":\"write_file\",\"args\":{\"path\":\"snake/index.html\",\"content\":\"...\"}} sans balises XML.")
                    continue
                }
                withContext(Dispatchers.IO) { history.setStatus(sid, if (planOnly) "plan" else "done") }
                emit(sid, "final", if (planOnly) "Plan prêt" else "Terminé", truncForStorage(answer, 1500), meta, onStep)
                return answer
            }

            val (toolName, args) = toolCall
            emit(sid, "tool", "→ $toolName", truncForStorage(args.toString(2), 4000), null, onStep)
            val obsRaw = withContext(Dispatchers.Default) { tools.execute(toolName, args) }

            var obs = obsRaw
            if (toolName == "list_files" && obs.contains("dossier introuvable", true)) {
                obs += "\nCONSEIL: ce dossier n'existe pas encore. Ne fais pas run_shell; utilise directement write_file avec path='${args.optString("path")}/index.html' pour créer le fichier (le dossier sera créé automatiquement)."
            }

            emit(sid, "observation", "← $toolName", truncForStorage(obs, 6000), "sortie ${obs.length} car.", onStep)

            val isError = obs.contains("KO", true) || obs.contains("ERREUR", true) ||
                obs.contains("RUNTIME_ERRORS", true) || obs.contains("Traceback", true)
            if (isError) {
                val sig = toolName + "|" + obs.take(140)
                if (sig == lastErrorSig) {
                    sameErrorCount++
                    if (sameErrorCount >= 3) {
                        val msg = "Blocage: même erreur répétée 3 fois. Dernière: ${obs.take(300)}"
                        emit(sid, "error", "Arrêt anti-boucle", msg, null, onStep)
                        withContext(Dispatchers.IO) { history.setStatus(sid, "error") }
                        return msg
                    }
                } else { sameErrorCount = 1; lastErrorSig = sig }
            } else { sameErrorCount = 0; lastErrorSig = "" }

            messages.add("assistant" to compactAssistant(answer, toolName, args))
            messages.add("user" to "OBSERVATION ($toolName):\n" + truncForStorage(obs, 2500))
            trimMessages(messages)
        }

        val msg = "Limite de $maxSteps étapes atteinte."
        emit(sid, "error", "Limite", msg, null, onStep)
        withContext(Dispatchers.IO) { history.setStatus(sid, "error") }
        return msg
    }

    private suspend fun emit(sid: String, role: String, title: String, content: String, meta: String?, onStep: (AgentEvent) -> Unit) {
        val ev = withContext(Dispatchers.IO) { history.appendEvent(sid, role, title, content, meta) }
        onStep(ev)
    }

    private fun truncForStorage(s: String, max: Int): String =
        if (s.length <= max) s else s.take(max) + "\n… (${s.length - max} car. tronqués)"

    private fun compactAssistant(answer: String, toolName: String, args: JSONObject): String {
        return try {
            val obj = JSONObject(); obj.put("tool", toolName)
            val a = JSONObject()
            when (toolName) {
                "write_file" -> {
                    a.put("path", args.optString("path"))
                    a.put("content", "... (${args.optString("content").length} car. écrits, contenu omis)")
                }
                "edit_file" -> {
                    a.put("path", args.optString("path"))
                    a.put("find", args.optString("find").take(200))
                    a.put("replace", args.optString("replace").take(200))
                }
                else -> {
                    val it = args.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        val v = args.opt(k)
                        a.put(k, if (v is String) v.take(250) else v)
                    }
                }
            }
            obj.put("args", a); obj.toString()
        } catch (_: Exception) { answer.take(1500) }
    }

    private fun summarizeForReplay(content: String): String = try {
        val obj = JSONObject(content)
        val tool = obj.optString("tool", "")
        val args = obj.optJSONObject("args")
        if (tool.isNotBlank() && args != null) compactAssistant(content, tool, args) else content.take(2000)
    } catch (_: Exception) { content.take(2000) }

    private fun trimMessages(messages: MutableList<Pair<String, String>>, maxChars: Int = 16000) {
        fun total() = messages.sumOf { it.first.length + it.second.length }
        var guard = 0
        while (total() > maxChars && messages.size > 4 && guard < 60) {
            messages.removeAt(1)
            if (messages.size > 4) messages.removeAt(1)
            guard++
        }
    }

    private fun aliasTool(name: String): String {
        val clean = name.trim().lowercase()
        return when {
            clean.contains("shell") || clean.contains("bash") || clean.contains("terminal") || clean.contains("exec") -> "run_shell"
            clean.contains("write_file") || clean.contains("create_file") || clean.contains("save_file") -> "write_file"
            clean.contains("edit_file") || clean.contains("replace") || clean.contains("patch") -> "edit_file"
            clean.contains("read_file") || clean == "cat" -> "read_file"
            clean.contains("list_files") || clean == "ls" || clean.contains("list_dir") -> "list_files"
            clean.contains("delete") || clean.contains("remove") -> "delete_file"
            clean.contains("rename") || clean.contains("move") -> "rename_file"
            clean.contains("copy") -> "copy_file"
            clean.contains("verify") || clean.contains("test_app") || clean.contains("run_test") -> "run_verify"
            clean.contains("grep") || clean.contains("search") -> "grep_workspace"
            clean.contains("snapshot_create") -> "snapshot_create"
            clean.contains("snapshot_restore") -> "snapshot_restore"
            clean.contains("inspect_media") || clean.contains("media_info") -> "inspect_media"
            clean.contains("web_fetch") || clean.contains("fetch_url") -> "web_fetch"
            else -> clean
        }
    }

    private fun parseToolCall(text: String, allowed: Set<String>): Pair<String, JSONObject>? {
        // 1. JSON standard
        for (raw in extractJson(text)) {
            try {
                val obj = JSONObject(raw)
                val rawName = obj.optString("tool", obj.optString("name", "")).trim()
                if (rawName.isBlank()) continue
                val toolName = aliasTool(rawName)
                if (toolName !in allowed) continue
                val args = obj.optJSONObject("args")
                    ?: obj.optJSONObject("arguments")
                    ?: obj.optJSONObject("parameters")
                    ?: JSONObject()
                return toolName to args
            } catch (_: Exception) {}
        }

        // 2. Fallback <tool_call> / format XML
        if (text.contains("<tool_call>", true)) {
            val mTool = Regex("<tool_call>\\s*([a-zA-Z0-9_]+)").find(text)
            val rawName = mTool?.groupValues?.getOrNull(1) ?: ""
            val toolName = aliasTool(rawName)
            if (toolName in allowed) {
                val args = JSONObject()
                val cmdMatch = Regex("\"command\"\\s*:\\s*\"([^\"]+)\"").find(text)
                if (cmdMatch != null) {
                    args.put("command", cmdMatch.groupValues[1])
                } else {
                    // Extraire un éventuel JSON dans le texte
                    val jsonCandidate = extractJson(text).firstOrNull()
                    if (jsonCandidate != null) {
                        try {
                            val j = JSONObject(jsonCandidate)
                            val it = j.keys()
                            while (it.hasNext()) {
                                val k = it.next()
                                args.put(k, j.opt(k))
                            }
                        } catch (_: Exception) {}
                    }
                }
                if (toolName == "run_shell" && !args.has("command")) {
                    val afterTag = text.substringAfter(">", "").trim()
                    if (afterTag.isNotBlank()) args.put("command", afterTag.take(300))
                }
                return toolName to args
            }
        }

        return null
    }

    private fun extractJson(text: String): List<String> {
        val result = mutableListOf<String>()
        var depth = 0; var start = -1; var inStr = false; var esc = false
        for (i in text.indices) {
            val c = text[i]
            if (inStr) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false
                continue
            }
            if (c == '"') { inStr = true; continue }
            if (c == '{') { if (depth == 0) start = i; depth++ }
            else if (c == '}') {
                if (depth > 0) { depth--; if (depth == 0 && start >= 0) { result.add(text.substring(start, i + 1)); start = -1 } }
            }
        }
        return result
    }
}
