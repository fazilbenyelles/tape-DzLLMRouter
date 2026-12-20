package dz.llmrouter.agent

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ToolExecutor(
    private val context: Context,
    private val termux: TermuxBridge
) {
    val workspace: File = termux.workspace
    private val snapshotsDir: File = File(workspace, ".snapshots").apply { mkdirs() }
    private val importsDir: File = File(workspace, "imports").apply { mkdirs() }

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun trunc(s: String, max: Int): String =
        if (s.length <= max) s else s.take(max) + "\n… (tronqué: ${s.length - max} car.)"

    private fun resolve(path: String): File {
        val clean = path.trim()
            .removePrefix("/sdcard/FazilAgent/")
            .removePrefix("FazilAgent/")
            .removePrefix("/")
        if (clean.contains("..")) throw IllegalArgumentException("Chemin interdit: $path")
        val target = File(workspace, clean)
        val wsPath = workspace.canonicalPath
        if (!target.canonicalPath.startsWith(wsPath)) throw IllegalArgumentException("Hors workspace: $path")
        return target
    }

    fun execute(tool: String, args: JSONObject): String = try {
        when (tool) {
            "termux_status" -> termuxStatus()
            "termux_setup" -> setupEnvironment()
            "write_file" -> writeFile(args.optString("path"), args.optString("content"), args.optBoolean("append", false))
            "edit_file" -> editFile(args.optString("path"), args.optString("find"), args.optString("replace"), args.optInt("count", 1))
            "read_file" -> readFile(args.optString("path"), args.optInt("offset", 0), args.optInt("limit", 200))
            "list_files" -> listFiles(args.optString("path", ""))
            "delete_file" -> deleteFile(args.optString("path"))
            "grep_workspace" -> grepWorkspace(args.optString("pattern"), args.optString("path", ""), args.optBoolean("caseSensitive", false))
            "snapshot_create" -> snapshotCreate(args.optString("name", ""))
            "snapshot_restore" -> snapshotRestore(args.optString("name", "latest"))
            "snapshot_list" -> snapshotList()
            "export_zip" -> exportZip(args.optString("path", ""))
            "web_fetch" -> webFetch(args.optString("url"))
            "run_shell" -> runShell(args.optString("command"), args.optInt("timeout", 60))
            "run_verify" -> runVerify(args)
            "kill_server" -> killServer()
            else -> "Outil inconnu: $tool"
        }
    } catch (e: Exception) {
        "ERREUR outil $tool: ${e.message ?: "inconnue"}"
    }

    private fun termuxStatus(): String {
        val t = if (termux.isTermuxInstalled()) "Termux installé" else "Termux ABSENT"
        val w = if (termux.canWriteWorkspace()) "stockage OK" else "stockage BLOQUÉ"
        val versions = if (termux.isTermuxInstalled() && termux.canWriteWorkspace())
            termux.runCommand("python3 --version; node --version; git --version", 15)
        else "(non testé)"
        return "$t · $w\nWorkspace: ${workspace.absolutePath}\n$versions"
    }

    private fun setupEnvironment(): String {
        val ws = workspace.absolutePath
        val cmd = """
            pkg update -y 2>&1 | tail -2
            pkg install -y python nodejs-lts git curl jq 2>&1 | tail -3
            python3 --version 2>&1; node --version 2>&1; git --version 2>&1; curl --version 2>&1 | head -1
            mkdir -p "$ws"; echo "SETUP_OK"
        """.trimIndent()
        return trunc(termux.runCommand(cmd, timeoutSec = 600), 3000)
    }

    private fun writeFile(path: String, content: String, append: Boolean): String {
        if (path.isBlank()) return "ERREUR: chemin vide"
        if (content.length > 400_000) return "ERREUR: fichier trop volumineux"
        val f = resolve(path)
        f.parentFile?.mkdirs()
        if (append) f.appendText(content, Charsets.UTF_8) else f.writeText(content, Charsets.UTF_8)
        return (if (append) "Ajouté: " else "Écrit: ") + f.relativeTo(workspace).path + " (${content.length} car.)"
    }

    private fun editFile(path: String, find: String, replace: String, count: Int): String {
        if (path.isBlank() || find.isEmpty()) return "ERREUR: path ou find vide"
        val f = resolve(path)
        if (!f.exists()) return "ERREUR: fichier introuvable: $path"
        val original = f.readText(Charsets.UTF_8)
        if (!original.contains(find)) return "ERREUR: motif introuvable dans $path"
        val occurrences = Regex(Regex.escape(find)).findAll(original).count()
        val newText = if (count <= 0) original.replace(find, replace)
        else replaceFirstN(original, find, replace, count)
        f.writeText(newText, Charsets.UTF_8)
        return "Remplacé ${if (count <= 0) occurrences else minOf(count, occurrences)} occurrence(s) dans ${f.relativeTo(workspace).path}"
    }

    private fun replaceFirstN(text: String, find: String, replace: String, n: Int): String {
        var result = text
        var remaining = n
        var idx = result.indexOf(find)
        while (idx >= 0 && remaining > 0) {
            result = result.substring(0, idx) + replace + result.substring(idx + find.length)
            idx = result.indexOf(find, idx + replace.length)
            remaining--
        }
        return result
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
        val body = lines.subList(start, end).mapIndexed { i, l -> "${start + i + 1}: $l" }.joinToString("\n")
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

    private fun grepWorkspace(pattern: String, path: String, caseSensitive: Boolean): String {
        if (pattern.isBlank()) return "ERREUR: motif vide"
        val root = if (path.isBlank()) workspace else resolve(path)
        if (!root.exists()) return "ERREUR: dossier introuvable"
        val regex = try { Regex(pattern, if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)) } catch (e: Exception) { return "ERREUR regex: ${e.message}" }
        val results = mutableListOf<String>()
        var filesScanned = 0
        root.walkTopDown().maxDepth(8).forEach { f ->
            if (results.size < 80 && f.isFile && !f.name.startsWith(".") && f.length() < 512_000) {
                val rel = f.relativeTo(workspace).path
                if (!rel.startsWith(".snapshots") && !f.name.endsWith(".zip")) {
                    try {
                        filesScanned++
                        f.useLines { lines ->
                            lines.forEachIndexed { idx, line ->
                                if (results.size < 80 && regex.containsMatchIn(line)) {
                                    results.add("$rel:${idx + 1}: ${line.take(180)}")
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
            }
        }
        return if (results.isEmpty()) "Aucun résultat ($filesScanned fichiers scannés)" else "Résultats ($filesScanned fichiers):\n" + results.joinToString("\n")
    }

    private fun snapshotCreate(name: String): String {
        snapshotsDir.mkdirs()
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeName = name.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(30).ifBlank { "snap" }
        val dest = File(snapshotsDir, "${ts}_${safeName}")
        copyFiltered(workspace, dest) { rel -> !rel.startsWith(".snapshots") && !rel.startsWith("imports/") }
        return "Snapshot créé: ${dest.name}"
    }

    private fun copyFiltered(src: File, dest: File, filterRel: (String) -> Boolean) {
        dest.mkdirs()
        src.listFiles()?.forEach { f ->
            val rel = f.relativeTo(workspace).path
            if (filterRel(rel)) {
                val target = File(dest, f.name)
                if (f.isDirectory) copyFiltered(f, target, filterRel) else f.copyTo(target, overwrite = true)
            }
        }
    }

    private fun snapshotRestore(name: String): String {
        val snap = if (name.isBlank() || name == "latest") {
            snapshotsDir.listFiles()?.filter { it.isDirectory }?.maxByOrNull { it.name }
        } else {
            snapshotsDir.listFiles()?.firstOrNull { it.isDirectory && it.name.contains(name) }
        } ?: return "ERREUR: snapshot introuvable"
        workspace.listFiles()?.forEach { f ->
            val rel = f.relativeTo(workspace).path
            if (!rel.startsWith(".snapshots")) { if (f.isDirectory) f.deleteRecursively() else f.delete() }
        }
        copyRaw(snap, workspace)
        return "Restauré depuis ${snap.name}"
    }

    private fun copyRaw(src: File, dest: File) {
        dest.mkdirs()
        src.listFiles()?.forEach { f ->
            val target = File(dest, f.name)
            if (f.isDirectory) copyRaw(f, target) else f.copyTo(target, overwrite = true)
        }
    }

    private fun snapshotList(): String {
        val items = snapshotsDir.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }
            ?.map { it.name } ?: emptyList()
        return if (items.isEmpty()) "Aucun snapshot" else "Snapshots:\n" + items.joinToString("\n")
    }

    private fun exportZip(path: String): String {
        val target = if (path.isBlank()) workspace else resolve(path)
        if (!target.exists()) return "ERREUR: introuvable $path"
        val baseName = if (target == workspace) "workspace" else target.nameWithoutExtension.ifBlank { target.name }
        val zipFile = File(workspace, "${baseName}_${System.currentTimeMillis() / 1000}.zip")
        ZipOutputStream(zipFile.outputStream()).use { zos ->
            target.walkTopDown().forEach { f ->
                if (f.isFile && f != zipFile) {
                    val rel = f.relativeTo(target).path
                    if (!rel.startsWith(".snapshots") && !f.name.endsWith(".zip")) {
                        zos.putNextEntry(ZipEntry(rel))
                        f.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }
        }
        return "ZIP créé: ${zipFile.absolutePath} (${zipFile.length()} o)"
    }

    private fun webFetch(url: String): String {
        if (url.isBlank()) return "ERREUR: url vide"
        val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build()
        return try {
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) return "HTTP ${resp.code}: ${body.take(300)}"
                val text = body.replace(Regex("<script[\\s\\S]*?</script>"), " ")
                    .replace(Regex("<style[\\s\\S]*?</style>"), " ")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ").trim()
                trunc(text, 6000)
            }
        } catch (e: Exception) { "ERREUR web_fetch: ${e.message}" }
    }

    private fun runShell(command: String, timeoutSec: Int): String {
        if (command.isBlank()) return "ERREUR: commande vide"
        return trunc(termux.runCommand(command, timeoutSec = timeoutSec.coerceIn(5, 300)), 4000)
    }

    private fun killServer(): String {
        val cmd = "pkill -f 'http.server' 2>/dev/null || true; pkill -f 'node .*server' 2>/dev/null || true; sleep 0.3; echo 'Serveurs arrêtés'"
        return termux.runCommand(cmd, timeoutSec = 15)
    }

    private fun runVerify(args: JSONObject): String {
        val kind = args.optString("kind", "").lowercase()
        val path = args.optString("path", "")
        val url = args.optString("url", "http://localhost:8080/")
        return when (kind) {
            "python" -> {
                val f = resolve(path); if (!f.exists()) return "ERREUR: fichier introuvable $path"
                val rel = f.relativeTo(workspace).path
                val cmd = "python3 -m py_compile \"$rel\" 2>&1; echo '---EXEC---'; timeout 20 python3 \"$rel\" 2>&1 | head -60"
                trunc(termux.runCommand(cmd, 60), 4000)
            }
            "js" -> {
                val f = resolve(path); if (!f.exists()) return "ERREUR: fichier introuvable $path"
                val rel = f.relativeTo(workspace).path
                trunc(termux.runCommand("node --check \"$rel\" 2>&1 && echo 'JS_OK' || echo 'JS_KO'", 30), 3000)
            }
            "html" -> {
                val f = resolve(path); if (!f.exists()) return "ERREUR: fichier introuvable $path"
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
    print("HTML_OK: %d octets" % len(content))
    if "script" in content.lower() and "</script>" not in content.lower(): print("ERREUR: <script> non fermé")
    if "<style" in content.lower() and "</style>" not in content.lower(): print("ERREUR: <style> non fermé")
except Exception as e:
    print("HTML_KO:", e)
PYEOF
                """.trimIndent()
                trunc(termux.runCommand(cmd, 30), 3000)
            }
            "json" -> {
                val f = resolve(path); if (!f.exists()) return "ERREUR: fichier introuvable $path"
                val rel = f.relativeTo(workspace).path
                trunc(termux.runCommand("jq . \"$rel\" >/dev/null && echo 'JSON_OK' || echo 'JSON_KO'", 15), 1500)
            }
            "http" -> trunc(termux.runCommand("curl -sS -m 8 -w '\n[HTTP_%{http_code}]\n' \"$url\" 2>&1 | head -60", 20), 4000)
            "server_start" -> {
                val dir = resolve(path); if (!dir.exists()) return "ERREUR: dossier introuvable $path"
                val rel = dir.relativeTo(workspace).path
                val port = args.optInt("port", 8080).coerceIn(1024, 65535)
                val cmd = "cd \"$rel\"; (setsid python3 -m http.server $port > /dev/null 2>&1 < /dev/null &); sleep 1; curl -sS -o /dev/null -w '[HTTP_%{http_code}]' \"http://localhost:$port/\" 2>&1"
                trunc(termux.runCommand(cmd, 20), 2000)
            }
            else -> "Type inconnu: $kind"
        }
    }
}
