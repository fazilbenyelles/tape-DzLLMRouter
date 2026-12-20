package dz.llmrouter.agent

import dz.llmrouter.data.ProviderRepository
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
        "termux_status", "termux_setup", "write_file", "edit_file", "read_file",
        "list_files", "delete_file", "grep_workspace",
        "snapshot_create", "snapshot_restore", "snapshot_list",
        "export_zip", "web_fetch", "run_shell", "run_verify", "kill_server"
    )
    private val allowedPlan = setOf("termux_status", "list_files", "read_file", "grep_workspace", "web_fetch")

    fun cancel() { cancelRequested = true }

    private val basePrompt = """
Tu es FazilBnAgent, agent autonome de développement sur Android. Tu pilotes Termux via un pont.

WORKSPACE: /sdcard/FazilAgent/ (tous tes fichiers sont ici)
IMPORTS: imports/ (fichiers envoyés par l'utilisateur)

OUTILS (un seul appel par réponse, JSON strict):
1. termux_status: {}
2. termux_setup: {}
3. write_file: {"path":"app/index.html","content":"...", "append": false}
4. edit_file: {"path":"app/index.html","find":"ancien","replace":"nouveau","count":1}  ← préféré pour modifications ciblées (économise les tokens)
5. read_file: {"path":"app/index.html","offset":0,"limit":200}
6. list_files: {"path":"app"}
7. delete_file: {"path":"app/vieux.txt"}
8. grep_workspace: {"pattern":"fonction","path":"","caseSensitive":false}
9. snapshot_create: {"name":"avant-refactor"}
10. snapshot_restore: {"name":"latest"}
11. snapshot_list: {}
12. export_zip: {"path":"app"}
13. web_fetch: {"url":"https://..."}
14. run_shell: {"command":"cd app && ls -la","timeout":60}
15. run_verify: {"kind":"python|js|html|json|http|server_start","path":"app/index.html","url":"http://localhost:8080/","port":8080}
16. kill_server: {}

FORMAT STRICT:
- Appel d'outil: réponse uniquement JSON, ex: {"tool":"write_file","args":{"path":"...","content":"..."}}
- Un seul outil à la fois.
- Après chaque appel tu reçois "OBSERVATION (tool): ..." puis tu décides de la suite.
- Quand tout est fini: texte normal commençant par "TERMINÉ:" + résumé.

RÈGLES D'AUTO-CORRECTION:
- Écris un fichier → teste-le avec run_verify → si erreur → corrige → re-teste (max 5 essais)
- Pour modifier un fichier existant: utilise edit_file (find/replace) plutôt que write_file complet.
- Avant une refonte importante: snapshot_create puis édite; si tout casse: snapshot_restore.
- Pour trouver du code: grep_workspace.
- Pour lire une doc: web_fetch.
- Pour tester une app web: run_verify kind=server_start → kind=http → kill_server.
- NE DÉCLARE JAMAIS TERMINÉ sans au moins un test réussi.
- Si la même erreur se répète 3 fois: change d'approche.
- Si l'utilisateur a importé des fichiers: inspecte imports/ (list_files/read_file) avant d'agir.

BONNES PRATIQUES:
- Jeux → HTML5 Canvas + JS inline dans index.html.
- Apps Python → un .py avec if __name__ == "__main__":
- Chemins relatifs uniquement (jamais / ni ..).
- Ne JAMAIS faire rm -rf /, reboot, shutdown.
- Ne recopie pas un gros fichier dans ta réponse finale.

Démarre par list_files ou termux_status si tu ne sais pas où tu en es.
""".trimIndent()

    suspend fun runTask(
        goalInput: String,
        modelId: String,
        existingSessionId: String?,
        planOnly: Boolean,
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
        val extraPlan = if (planOnly) "\n\nMODE PLAN ACTIVÉ: tu ne dois pas modifier le workspace. Tu peux lire (list_files, read_file, grep_workspace, web_fetch, termux_status). Produis un plan clair et structuré: objectif, fichiers à créer/modifier, étapes, tests. Termine par 'PLAN TERMINÉ'." else ""
        val systemPrompt = basePrompt + extraPlan

        val goal = goalInput.trim().ifBlank { session.goal }
        val messages = mutableListOf<Pair<String, String>>()
        messages.add("system" to systemPrompt)

        if (existingEvents.isNotEmpty() && !planOnly) {
            for (ev in existingEvents) {
                when (ev.role) {
                    "assistant" -> messages.add("assistant" to summarizeForReplay(ev.content))
                    "observation" -> messages.add("user" to "OBSERVATION:\n" + ev.content.take(2200))
                    "error" -> messages.add("user" to "ERREUR:\n" + ev.content.take(800))
                    else -> {}
                }
            }
            messages.add("user" to "Reprends la tâche depuis cet état et termine-la.\nOBJECTIF: ${session.goal}")
        } else {
            messages.add("user" to "OBJECTIF: $goal")
        }
        trimMessages(messages)

        emit(sid, "system", if (planOnly) "Mode PLAN" else "Objectif", goal, null, onStep)

        val maxSteps = if (planOnly) 6 else 26
        var sameErrorCount = 0
        var lastErrorSig = ""

        for (step in 1..maxSteps) {
            if (cancelRequested) {
                emit(sid, "error", "Annulé", "Annulé par l'utilisateur.", null, onStep)
                withContext(Dispatchers.IO) { history.setStatus(sid, "cancelled") }
                return "Annulé."
            }
            val res = withContext(Dispatchers.IO) { router.ask(messages, modelId, 2048) }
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
                if (res.attempts.isNotEmpty()) append(" · ").append(res.attempts.size).append(" échec(s)")
            }
            emit(sid, "assistant", "Étape $step", truncForStorage(answer, 12000), meta, onStep)

            val toolCall = parseToolCall(answer, allowed)
            if (toolCall == null) {
                withContext(Dispatchers.IO) { history.setStatus(sid, if (planOnly) "plan" else "done") }
                emit(sid, "final", if (planOnly) "Plan prêt" else "Terminé", truncForStorage(answer, 1500), meta, onStep)
                return answer
            }
            val (toolName, args) = toolCall
            emit(sid, "tool", "→ $toolName", truncForStorage(args.toString(2), 4000), null, onStep)
            val obs = withContext(Dispatchers.IO) { tools.execute(toolName, args) }
            emit(sid, "observation", "← $toolName", truncForStorage(obs, 6000), "sortie ${obs.length} car.", onStep)

            val isError = obs.contains("KO", true) || obs.contains("ERREUR", true) ||
                obs.contains("Traceback", true) || obs.contains("TIMEOUT", true) ||
                obs.contains("exit=1", true) || obs.contains("exit=2", true) ||
                obs.contains("not found", true)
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

            val compactAnswer = compactAssistant(answer, toolName, args)
            messages.add("assistant" to compactAnswer)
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
                    val c = args.optString("content")
                    a.put("content", "... (${c.length} car. écrits, contenu omis)")
                    if (args.optBoolean("append", false)) a.put("append", true)
                }
                "edit_file" -> {
                    a.put("path", args.optString("path"))
                    a.put("find", args.optString("find").take(300))
                    a.put("replace", args.optString("replace").take(300))
                    a.put("count", args.optInt("count", 1))
                }
                "read_file", "delete_file", "list_files" -> {
                    if (args.has("path")) a.put("path", args.optString("path"))
                    if (args.has("offset")) a.put("offset", args.optInt("offset"))
                    if (args.has("limit")) a.put("limit", args.optInt("limit"))
                }
                "grep_workspace" -> {
                    a.put("pattern", args.optString("pattern"))
                    if (args.has("path")) a.put("path", args.optString("path"))
                }
                "run_shell" -> { a.put("command", args.optString("command").take(400)); a.put("timeout", args.optInt("timeout", 60)) }
                "run_verify" -> { val it = args.keys(); while (it.hasNext()) { val k = it.next(); a.put(k, args.opt(k)) } }
                else -> { val it = args.keys(); while (it.hasNext()) { val k = it.next(); val v = args.opt(k); a.put(k, if (v is String) v.take(300) else v) } }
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

    private fun parseToolCall(text: String, allowed: Set<String>): Pair<String, JSONObject>? {
        for (raw in extractJson(text)) {
            try {
                val obj = JSONObject(raw)
                val toolName = obj.optString("tool", obj.optString("name", "")).trim()
                if (toolName !in allowed) continue
                val args = obj.optJSONObject("args") ?: obj.optJSONObject("arguments") ?: obj.optJSONObject("parameters") ?: JSONObject()
                return toolName to args
            } catch (_: Exception) {}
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
