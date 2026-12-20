package dz.llmrouter.agent

import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.router.FailoverEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class AgentStep(
    val role: String,
    val title: String,
    val content: String,
    val meta: String? = null
)

class AgentEngine(
    private val repo: ProviderRepository,
    private val router: FailoverEngine,
    private val tools: ToolExecutor
) {
    private val allowedTools = setOf(
        "termux_setup", "write_file", "read_file", "list_files",
        "delete_file", "run_shell", "run_verify", "kill_server", "termux_status"
    )

    private val systemPrompt = """
Tu es FazilBnAgent, un agent autonome de développement sur Android. Tu pilotes Termux (Linux complet) via un pont.

WORKSPACE: /sdcard/FazilAgent/ (tous tes fichiers sont ici)

OUTILS DISPONIBLES (un seul appel par réponse, format JSON strict):
1. termux_status: {} → vérifie Termux et le stockage
2. termux_setup: {} → installe python3, nodejs, git, curl, jq dans Termux (à lancer au début si nécessaire)
3. write_file: { "path": "mon-app/index.html", "content": "<html>..." }
4. read_file: { "path": "mon-app/index.html" }
5. list_files: { "path": "mon-app" }
6. delete_file: { "path": "mon-app/vieux.txt" }
7. run_shell: { "command": "cd mon-app && ls -la", "timeout": 60 }
8. run_verify: { "kind": "python|js|html|json|http|server_start", "path": "fichier", "url": "http://localhost:8080/", "port": 8080 }
9. kill_server: {} → arrête tous les serveurs de test

FORMAT STRICT:
- Pour appeler un outil, réponds UNIQUEMENT par un objet JSON (une ligne ou bloc ```json):
  {"tool":"write_file","args":{"path":"snake/index.html","content":"..."}}
- Un seul outil à la fois.
- Après chaque appel, tu recevras un message "OBSERVATION (tool): ..."
- Analyse l'observation puis décide de l'étape suivante.
- QUAND TOUT EST FAIT: réponds par du texte normal commençant par "TERMINÉ:" avec un résumé.

BOUCLE D'AUTO-CORRECTION OBLIGATOIRE:
- Après avoir écrit un fichier .py → appelle run_verify kind="python" path="fichier.py"
  - Si la sortie contient "Error" ou "Traceback" → lis l'erreur → corrige → re-vérifie (max 5 essais)
  - Si le script ne s'exécute pas (erreur d'entrée/sortie interactive), utilise run_shell pour le tester avec des entrées: echo "5\n3" | python3 fichier.py
- Après avoir écrit .js → run_verify kind="js" → si "JS_KO" corrige et re-vérifie
- Après avoir écrit .html → run_verify kind="html" → si "KO" corrige et re-vérifie
- Pour tester une app web dans un navigateur réel:
  1) run_verify kind="server_start" path="mon-app" port=8080 → renvoie [HTTP_200] si OK
  2) run_verify kind="http" url="http://localhost:8080/" → voir le HTML
  3) Si erreur → corriger
  4) kill_server à la fin
- NE DÉCLARE JAMAIS TERMINÉ sans avoir au moins un test réussi.

BONNES PRATIQUES:
- Jeux → HTML5 + Canvas + JS inline dans index.html (pas de dépendances externes)
- Applications web → HTML/CSS/JS dans index.html (ou plusieurs fichiers)
- Apps Python → un seul fichier .py avec `if __name__ == "__main__":`
- Toujours tuer les serveurs avec kill_server avant TERMINÉ
- Ne JAMAIS utiliser de chemins absolus, uniquement relatifs au workspace
- Ne JAMAIS exécuter rm -rf /, shutdown, reboot

EXEMPLE - Jeu Snake:
1) {"tool":"write_file","args":{"path":"snake/index.html","content":"<!DOCTYPE html><html><head><meta charset='utf-8'><title>Snake</title><style>body{margin:0;background:#111;color:#fff;font-family:sans-serif}canvas{display:block;margin:20px auto;border:2px solid #0f0}...</style></head><body><canvas id='c' width='400' height='400'></canvas><script>...jeu complet...</script></body></html>"}}
2) {"tool":"run_verify","args":{"kind":"html","path":"snake/index.html"}}
3) {"tool":"run_verify","args":{"kind":"server_start","path":"snake","port":8080}}
4) {"tool":"run_verify","args":{"kind":"http","url":"http://localhost:8080/"}}
5) {"tool":"kill_server","args":{}}
6) TERMINÉ: jeu Snake créé dans snake/index.html, testé et fonctionnel.

EXEMPLE - Calculatrice Python:
1) {"tool":"write_file","args":{"path":"calc.py","content":"def add(a,b): return a+b\ndef sub(a,b): return a-b\ndef mul(a,b): return a*b\ndef div(a,b): return a/b if b else None\nif __name__=='__main__':\n import sys\n a,b=4,2\n print(f'{a}+{b}={add(a,b)}')\n print(f'{a}*{b}={mul(a,b)}')"}}
2) {"tool":"run_verify","args":{"kind":"python","path":"calc.py"}}
3) Si erreur, corriger et re-vérifier
4) TERMINÉ: calculatrice Python testée et validée.

Si Termux n'est pas installé ou si le stockage est bloqué, les outils renvoient ERREUR. Dans ce cas, réponds TERMINÉ avec le message expliquant quoi activer.

Démarre par list_files ou termux_status si tu ne sais pas si l'environnement est prêt.
""".trimIndent()

    suspend fun runTask(
        goal: String,
        modelId: String,
        onStep: suspend (AgentStep) -> Unit
    ): String {
        val messages = mutableListOf(
            "system" to systemPrompt,
            "user" to "OBJECTIF: $goal"
        )

        onStep(AgentStep("system", "Objectif", goal))

        val maxSteps = 18
        var consecutiveSameError = 0
        var lastErrorSignature = ""

        for (step in 1..maxSteps) {
            val res = withContext(Dispatchers.IO) {
                router.ask(messages, modelId, maxTokens = 2048)
            }

            if (res.error != null) {
                onStep(AgentStep("error", "Erreur routeur", res.error))
                return "Erreur: ${res.error}"
            }

            val answer = res.answer.trim()
            onStep(
                AgentStep(
                    role = "assistant",
                    title = "Étape $step · ${res.modelName}",
                    content = answer,
                    meta = "${res.providerName} · ${res.latencyMs} ms"
                )
            )

            val toolCall = parseToolCall(answer)
            if (toolCall == null) {
                // Pas d'appel d'outil → considéré comme réponse finale
                return answer
            }

            val (toolName, args) = toolCall
            onStep(AgentStep("tool", "→ $toolName", args.toString(2)))

            val observation = withContext(Dispatchers.IO) {
                tools.execute(toolName, args)
            }

            onStep(
                AgentStep(
                    role = "observation",
                    title = "← $toolName",
                    content = observation,
                    meta = if (observation.length > 600) "${observation.length} caractères" else null
                )
            )

            // Détection d'erreur répétée
            val isError = observation.contains("KO", true) ||
                observation.contains("ERREUR", true) ||
                observation.contains("Traceback", true) ||
                observation.contains("TIMEOUT", true) ||
                observation.contains("exit=1", true) ||
                observation.contains("exit=2", true) ||
                observation.contains("not found", true)

            if (isError) {
                val sig = toolName + "|" + observation.take(150)
                if (sig == lastErrorSignature) {
                    consecutiveSameError++
                    if (consecutiveSameError >= 3) {
                        val msg = "Blocage détecté: la même erreur se répète 3 fois. Arrêt pour éviter la boucle.\nDernière erreur: ${observation.take(400)}"
                        onStep(AgentStep("error", "Arrêt", msg))
                        return msg
                    }
                } else {
                    consecutiveSameError = 1
                    lastErrorSignature = sig
                }
            } else {
                consecutiveSameError = 0
                lastErrorSignature = ""
            }

            messages.add("assistant" to answer)
            messages.add("user" to "OBSERVATION ($toolName):\n$observation")
        }

        val msg = "Limite de $maxSteps étapes atteinte sans TERMINÉ."
        onStep(AgentStep("error", "Limite", msg))
        return msg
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
            if (c == '"') { inString = true; continue }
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
