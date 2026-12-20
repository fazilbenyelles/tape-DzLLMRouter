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
    @Volatile
    private var cancelRequested = false

    private val allowedTools = setOf(
        "termux_status", "termux_setup", "write_file", "read_file",
        "list_files", "delete_file", "run_shell", "run_verify", "kill_server"
    )

    fun cancel() {
        cancelRequested = true
    }

    private val systemPrompt = """
Tu es FazilBnAgent, un agent autonome de développement sur Android. Tu pilotes Termux (Linux complet) via un pont.

WORKSPACE: /sdcard/FazilAgent/ (tous tes fichiers sont ici)

OUTILS DISPONIBLES (un seul appel par réponse, format JSON strict):
1. termux_status: {}
2. termux_setup: {} (installe python3, nodejs, git, curl, jq — à faire une fois)
3. write_file: { "path": "mon-app/index.html", "content": "<html>..." }
4. read_file: { "path": "mon-app/index.html", "offset": 0, "limit": 200 }
5. list_files: { "path": "mon-app" }
6. delete_file: { "path": "mon-app/vieux.txt" }
7. run_shell: { "command": "cd mon-app && ls -la", "timeout": 60 }
8. run_verify: { "kind": "python|js|html|json|http|server_start", "path": "fichier", "url": "http://localhost:8080/", "port": 8080 }
9. kill_server: {}

FORMAT STRICT:
- Pour appeler un outil, réponds UNIQUEMENT par un objet JSON (une ligne ou bloc ```json):
  {"tool":"write_file","args":{"path":"snake/index.html","content":"..."}}
- Un seul outil à la fois.
- Après chaque appel tu reçois "OBSERVATION (tool): ..."
- Analyse l'observation puis décide de l'étape suivante.
- QUAND TOUT EST FAIT: réponds par du texte normal commençant par "TERMINÉ:" avec un résumé court.

BOUCLE D'AUTO-CORRECTION OBLIGATOIRE:
- Après avoir écrit un .py → run_verify kind="python" path="fichier.py"
  - Si erreur → lis l'erreur → corrige → re-vérifie (max 5 essais)
- Après avoir écrit .js → run_verify kind="js" → si JS_KO corrige
- Après avoir écrit .html → run_verify kind="html" → si KO corrige
- Pour tester une app web:
  1) run_verify kind="server_start" path="mon-app" port=8080
  2) run_verify kind="http" url="http://localhost:8080/"
  3) Si erreur → corriger
  4) kill_server à la fin
- NE DÉCLARE JAMAIS TERMINÉ sans au moins un test réussi.
- Si un outil échoue 2 fois avec la même erreur, change d'approche au lieu de répéter.

BONNES PRATIQUES:
- Jeux → HTML5 + Canvas + JS inline dans index.html (sans dépendances externes)
- Apps web → HTML/CSS/JS dans index.html
- Apps Python → fichier .py avec if __name__ == "__main__":
- Toujours kill_server avant TERMINÉ
- Chemins relatifs uniquement (jamais / ni ..)
- Ne JAMAIS exécuter rm -rf /, reboot, shutdown
- Ne recopie pas tout le contenu d'un gros fichier dans ta réponse finale; résume.

EXEMPLE - Jeu Snake:
1) write_file snake/index.html (HTML+CSS+JS complet)
2) run_verify kind="html" path="snake/index.html"
3) run_verify kind="server_start" path="snake" port=8080
4) run_verify kind="http" url="http://localhost:8080/"
5) kill_server
6) TERMINÉ: jeu Snake créé dans snake/index.html, testé.

Démarre par list_files ou termux_status si tu ne sais pas si l'environnement est prêt.
""".trimIndent()

    suspend fun runTask(
        goalInput: String,
        modelId: String,
        existingSessionId: String?,
        onSession: (AgentSession) -> Unit,
        onStep: (AgentEvent) -> Unit
    ): String {
        cancelRequested = false

        val session: AgentSession
        val existingEvents: List<AgentEvent>

        if (existingSessionId != null) {
            val loaded = withContext(Dispatchers.IO) { history.loadSession(existingSessionId) }
            if (loaded != null) {
                session = loaded.first
                existingEvents = loaded.second
            } else {
                session = withContext(Dispatchers.IO) { history.createSession(goalInput.trim(), modelId) }
                existingEvents = emptyList()
            }
        } else {
            session = withContext(Dispatchers.IO) { history.createSession(goalInput.trim(), modelId) }
            existingEvents = emptyList()
        }

        val sid = session.id
        onSession(session)
        withContext(Dispatchers.IO) { history.setStatus(sid, "running") }

        val goal = goalInput.trim().ifBlank { session.goal }
        val messages = mutableListOf<Pair<String, String>>()
        messages.add("system" to systemPrompt)

        var resumed = false
        if (existingEvents.isNotEmpty()) {
            resumed = true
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

        emit(sid, "system", if (resumed) "Reprise de session" else "Objectif", goal, null, onStep)

        val maxSteps = 24
        var sameErrorCount = 0
        var lastErrorSig = ""

        for (step in 1..maxSteps) {
            if (cancelRequested) {
                emit(sid, "error", "Annulé", "Exécution annulée par l'utilisateur.", null, onStep)
                withContext(Dispatchers.IO) { history.setStatus(sid, "cancelled") }
                return "Annulé."
            }

            val res = withContext(Dispatchers.IO) {
                router.ask(messages, modelId, maxTokens = 2048)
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
                if (res.attempts.isNotEmpty()) append(" · ").append(res.attempts.size).append(" échec(s) avant")
            }

            emit(sid, "assistant", "Étape $step", truncForStorage(answer, 12000), meta, onStep)

            val toolCall = parseToolCall(answer)
            if (toolCall == null) {
                withContext(Dispatchers.IO) { history.setStatus(sid, "done") }
                emit(sid, "final", "Terminé", truncForStorage(answer, 1500), meta, onStep)
                return answer
            }

            val (toolName, args) = toolCall
            emit(sid, "tool", "→ $toolName", truncForStorage(args.toString(2), 4000), null, onStep)

            val observationRaw = withContext(Dispatchers.IO) { tools.execute(toolName, args) }
            emit(
                sid, "observation", "← $toolName",
                truncForStorage(observationRaw, 6000),
                "sortie ${observationRaw.length} car.", onStep
            )

            val isError = observationRaw.contains("KO", true) ||
                observationRaw.contains("ERREUR", true) ||
                observationRaw.contains("Traceback", true) ||
                observationRaw.contains("TIMEOUT", true) ||
                observationRaw.contains("exit=1", true) ||
                observationRaw.contains("exit=2", true) ||
                observationRaw.contains("not found", true)

            if (isError) {
                val sig = toolName + "|" + observationRaw.take(140)
                if (sig == lastErrorSig) {
                    sameErrorCount++
                    if (sameErrorCount >= 3) {
                        val msg = "Blocage: même erreur répétée 3 fois. Dernière: ${observationRaw.take(300)}"
                        emit(sid, "error", "Arrêt anti-boucle", msg, null, onStep)
                        withContext(Dispatchers.IO) { history.setStatus(sid, "error") }
                        return msg
                    }
                } else {
                    sameErrorCount = 1
                    lastErrorSig = sig
                }
            } else {
                sameErrorCount = 0
                lastErrorSig = ""
            }

            val compactAnswer = compactAssistant(answer, toolName, args)
            val obsPrompt = truncForStorage(observationRaw, 2500)
            messages.add("assistant" to compactAnswer)
            messages.add("user" to "OBSERVATION ($toolName):\n$obsPrompt")
            trimMessages(messages)
        }

        val msg = "Limite de $maxSteps étapes atteinte sans réponse finale TERMINÉ."
        emit(sid, "error", "Limite d'étapes", msg, null, onStep)
        withContext(Dispatchers.IO) { history.setStatus(sid, "error") }
        return msg
    }

    private suspend fun emit(
        sessionId: String,
        role: String,
        title: String,
        content: String,
        meta: String?,
        onStep: (AgentEvent) -> Unit
    ) {
        val ev = withContext(Dispatchers.IO) {
            history.appendEvent(sessionId, role, title, content, meta)
        }
        onStep(ev)
    }

    private fun truncForStorage(s: String, max: Int): String =
        if (s.length <= max) s else s.take(max) + "\n… (${s.length - max} car. tronqués)"

    private fun compactAssistant(answer: String, toolName: String, args: JSONObject): String {
        return try {
            val obj = JSONObject()
            obj.put("tool", toolName)
            val a = JSONObject()
            when (toolName) {
                "write_file" -> {
                    a.put("path", args.optString("path"))
                    val c = args.optString("content")
                    a.put("content", "... (${c.length} caractères écrits, contenu omis pour économiser le contexte)")
                }
                "read_file", "delete_file", "list_files" -> {
                    if (args.has("path")) a.put("path", args.optString("path"))
                    if (args.has("offset")) a.put("offset", args.optInt("offset"))
                    if (args.has("limit")) a.put("limit", args.optInt("limit"))
                }
                "run_shell" -> {
                    a.put("command", args.optString("command").take(400))
                    a.put("timeout", args.optInt("timeout", 60))
                }
                "run_verify" -> {
                    val it = args.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        a.put(k, args.opt(k))
                    }
                }
                else -> {
                    val it = args.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        val v = args.opt(k)
                        a.put(k, if (v is String) v.take(300) else v)
                    }
                }
            }
            obj.put("args", a)
            obj.toString()
        } catch (_: Exception) {
            answer.take(1500)
        }
    }

    private fun summarizeForReplay(content: String): String {
        return try {
            val obj = JSONObject(content)
            val tool = obj.optString("tool", "")
            val args = obj.optJSONObject("args")
            if (tool.isNotBlank() && args != null) compactAssistant(content, tool, args)
            else content.take(2000)
        } catch (_: Exception) {
            content.take(2000)
        }
    }

    private fun trimMessages(messages: MutableList<Pair<String, String>>, maxChars: Int = 14000) {
        fun total() = messages.sumOf { it.first.length + it.second.length }
        var guard = 0
        while (total() > maxChars && messages.size > 4 && guard < 60) {
            messages.removeAt(1)
            if (messages.size > 4) messages.removeAt(1)
            guard++
        }
    }

    private fun parseToolCall(text: String): Pair<String, JSONObject>? {
        val candidates = extractJson(text)
        for (raw in candidates) {
            try {
                val obj = JSONObject(raw)
                val toolName = obj.optString("tool", obj.optString("name", "")).trim()
                if (toolName !in allowedTools) continue
                val args = obj.optJSONObject("args")
                    ?: obj.optJSONObject("arguments")
                    ?: obj.optJSONObject("parameters")
                    ?: JSONObject()
                return toolName to args
            } catch (_: Exception) {}
        }
        return null
    }

    private fun extractJson(text: String): List<String> {
        val result = mutableListOf<String>()
        var depth = 0
        var start = -1
        var inString = false
        var escape = false
        for (i in text.indices) {
            val c = text[i]
            if (inString) {
                if (escape) escape = false
                else if (c == '\\') escape = true
                else if (c == '"') inString = false
                continue
            }
            if (c == '"') {
                inString = true
                continue
            }
            if (c == '{') {
                if (depth == 0) start = i
                depth++
            } else if (c == '}') {
                if (depth > 0) {
                    depth--
                    if (depth == 0 && start >= 0) {
                        result.add(text.substring(start, i + 1))
                        start = -1
                    }
                }
            }
        }
        return result
    }
}
