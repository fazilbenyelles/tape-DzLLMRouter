package dz.llmrouter.agent

import android.content.Context
import org.json.JSONObject
import java.io.File

class ToolExecutor(
    private val context: Context,
    private val termux: TermuxBridge
) {
    val workspace: File = termux.workspace

    private fun trunc(s: String, max: Int): String {
        if (s.length <= max) return s
        return s.take(max) + "\n… (tronqué: ${s.length - max} caractères supprimés)"
    }

    private fun resolve(path: String): File {
        val clean = path.trim()
            .removePrefix("/sdcard/FazilAgent/")
            .removePrefix("FazilAgent/")
            .removePrefix("/")
        if (clean.contains("..")) throw IllegalArgumentException("Chemin interdit: $path")
        val target = File(workspace, clean)
        val wsPath = workspace.canonicalPath
        val targetPath = target.canonicalPath
        if (!targetPath.startsWith(wsPath)) {
            throw IllegalArgumentException("Chemin hors workspace: $path")
        }
        return target
    }

    fun execute(tool: String, args: JSONObject): String {
        return try {
            when (tool) {
                "termux_status" -> termuxStatus()
                "termux_setup" -> setupEnvironment()
                "write_file" -> writeFile(args.optString("path"), args.optString("content"))
                "read_file" -> readFile(
                    args.optString("path"),
                    args.optInt("offset", 0),
                    args.optInt("limit", 200)
                )
                "list_files" -> listFiles(args.optString("path", ""))
                "delete_file" -> deleteFile(args.optString("path"))
                "run_shell" -> runShell(args.optString("command"), args.optInt("timeout", 60))
                "run_verify" -> runVerify(args)
                "kill_server" -> killServer()
                else -> "Outil inconnu: $tool"
            }
        } catch (e: Exception) {
            "ERREUR outil $tool: ${e.message ?: "inconnue"}"
        }
    }

    private fun termuxStatus(): String {
        val t = if (termux.isTermuxInstalled()) "Termux installé" else "Termux ABSENT"
        val w = if (termux.canWriteWorkspace()) "stockage OK" else "stockage BLOQUÉ"
        val versions = if (termux.isTermuxInstalled() && termux.canWriteWorkspace()) {
            termux.runCommand("python3 --version; node --version; git --version", 15)
        } else "(non testé)"
        return "$t · $w\nWorkspace: ${workspace.absolutePath}\n$versions"
    }

    private fun setupEnvironment(): String {
        val ws = workspace.absolutePath
        val cmd = """
            echo "=== Mise à jour des paquets ==="
            pkg update -y 2>&1 | tail -3
            echo "=== Installation des outils ==="
            pkg install -y python nodejs-lts git curl jq 2>&1 | tail -5
            echo "=== Versions ==="
            python3 --version 2>&1
            node --version 2>&1
            git --version 2>&1
            curl --version 2>&1 | head -1
            mkdir -p "$ws"
            echo "SETUP_OK"
        """.trimIndent()
        return trunc(termux.runCommand(cmd, timeoutSec = 600), 4000)
    }

    private fun writeFile(path: String, content: String): String {
        if (path.isBlank()) return "ERREUR: chemin vide"
        if (content.length > 300_000) {
            return "ERREUR: fichier trop volumineux (${content.length} car., max 300000)"
        }
        val f = resolve(path)
        f.parentFile?.mkdirs()
        f.writeText(content, Charsets.UTF_8)
        return "Écrit: ${f.relativeTo(workspace).path} (${content.length} car.)"
    }

    private fun readFile(path: String, offset: Int, limit: Int): String {
        if (path.isBlank()) return "ERREUR: chemin vide"
        val f = resolve(path)
        if (!f.exists()) return "ERREUR: fichier introuvable: $path"
        val lines = f.readLines(Charsets.UTF_8)
        val total = lines.size
        if (total == 0) return "(fichier vide)"
        val start = offset.coerceIn(0, maxOf(0, total - 1))
        val end = minOf(total, start + limit.coerceIn(1, 400))
        val body = lines.subList(start, end)
            .mapIndexed { i, l -> "${start + i + 1}: $l" }
            .joinToString("\n")
        return "Lignes ${start + 1}-$end sur $total\n" + trunc(body, 6000)
    }

    private fun listFiles(path: String): String {
        val dir = if (path.isBlank()) workspace else resolve(path)
        if (!dir.exists()) return "ERREUR: dossier introuvable: $path"
        val items = dir.listFiles()?.sortedBy { it.name }?.take(300)?.joinToString("\n") { f ->
            val rel = f.relativeTo(workspace).path
            if (f.isDirectory) "[DIR]  $rel/" else "[FILE] $rel (${f.length()} o)"
        } ?: "(vide)"
        return trunc(items.ifBlank { "(vide)" }, 4000)
    }

    private fun deleteFile(path: String): String {
        if (path.isBlank()) return "ERREUR: chemin vide"
        val f = resolve(path)
        if (f == workspace) return "ERREUR: impossible de supprimer la racine"
        if (!f.exists()) return "ERREUR: introuvable: $path"
        val ok = if (f.isDirectory) f.deleteRecursively() else f.delete()
        return if (ok) "Supprimé: $path" else "Échec suppression: $path"
    }

    private fun runShell(command: String, timeoutSec: Int): String {
        if (command.isBlank()) return "ERREUR: commande vide"
        val t = timeoutSec.coerceIn(5, 300)
        return trunc(termux.runCommand(command, timeoutSec = t), 4000)
    }

    private fun killServer(): String {
        val cmd = """
            pkill -f 'http.server' 2>/dev/null || true
            pkill -f 'node .*server' 2>/dev/null || true
            sleep 0.3
            echo "Serveurs arrêtés"
        """.trimIndent()
        return termux.runCommand(cmd, timeoutSec = 15)
    }

    private fun runVerify(args: JSONObject): String {
        val kind = args.optString("kind", "").lowercase()
        val path = args.optString("path", "")
        val url = args.optString("url", "http://localhost:8080/")

        return when (kind) {
            "python" -> {
                val f = resolve(path)
                if (!f.exists()) return "ERREUR: fichier introuvable $path"
                val rel = f.relativeTo(workspace).path
                val cmd = """
                    python3 -m py_compile "$rel" 2>&1
                    echo "---EXEC---"
                    timeout 20 python3 "$rel" 2>&1 | head -60
                """.trimIndent()
                trunc(termux.runCommand(cmd, timeoutSec = 60), 4000)
            }
            "js" -> {
                val f = resolve(path)
                if (!f.exists()) return "ERREUR: fichier introuvable $path"
                val rel = f.relativeTo(workspace).path
                val cmd = "node --check \"$rel\" 2>&1 && echo 'JS_OK' || echo 'JS_KO'"
                trunc(termux.runCommand(cmd, timeoutSec = 30), 3000)
            }
            "html" -> {
                val f = resolve(path)
                if (!f.exists()) return "ERREUR: fichier introuvable $path"
                val rel = f.relativeTo(workspace).path
                val cmd = """
                    python3 << 'PYEOF'
from html.parser import HTMLParser
import sys
class P(HTMLParser): pass
try:
    content = open("$rel", encoding="utf-8").read()
    if not content.strip():
        print("HTML_KO: fichier vide"); sys.exit(0)
    p = P(); p.feed(content)
    print("HTML_OK: %d octets, parsing réussi" % len(content))
    if "<html" not in content.lower():
        print("AVERTISSEMENT: balise <html> absente")
    if "script" in content.lower() and "</script>" not in content.lower():
        print("ERREUR: balise <script> non fermée")
    if "<style" in content.lower() and "</style>" not in content.lower():
        print("ERREUR: balise <style> non fermée")
except Exception as e:
    print("HTML_KO:", e)
PYEOF
                """.trimIndent()
                trunc(termux.runCommand(cmd, timeoutSec = 30), 3000)
            }
            "json" -> {
                val f = resolve(path)
                if (!f.exists()) return "ERREUR: fichier introuvable $path"
                val rel = f.relativeTo(workspace).path
                val cmd = "jq . \"$rel\" >/dev/null && echo 'JSON_OK' || echo 'JSON_KO'"
                trunc(termux.runCommand(cmd, timeoutSec = 15), 1500)
            }
            "http" -> {
                val cmd = "curl -sS -m 8 -w '\n[HTTP_%{http_code}]\n' \"$url\" 2>&1 | head -60"
                trunc(termux.runCommand(cmd, timeoutSec = 20), 4000)
            }
            "server_start" -> {
                val dir = resolve(path)
                if (!dir.exists()) return "ERREUR: dossier introuvable $path"
                val rel = dir.relativeTo(workspace).path
                val port = args.optInt("port", 8080).coerceIn(1024, 65535)
                val cmd = """
                    cd "$rel"
                    (setsid python3 -m http.server $port > /dev/null 2>&1 < /dev/null &)
                    sleep 1
                    curl -sS -o /dev/null -w '[HTTP_%{http_code}]' "http://localhost:$port/" 2>&1
                """.trimIndent()
                trunc(termux.runCommand(cmd, timeoutSec = 20), 2000)
            }
            else -> "Type de vérification inconnu: $kind (utilise: python, js, html, json, http, server_start)"
        }
    }
}
