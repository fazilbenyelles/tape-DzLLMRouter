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
    private val workspaceManager: LocalWorkspace,
    private val jsRunner: InternalJsRunner
) {
    val workspace: File = workspaceManager.root
    private val snapshotsDir: File = workspaceManager.snapshotsDir
    private val importsDir: File = workspaceManager.importsDir

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun trunc(s: String, max: Int): String =
        if (s.length <= max) s else s.take(max) + "\n… (tronqué: ${s.length - max} car.)"

    private fun normalizePathArg(raw: String): String {
        var p = raw.trim().trim('"', '\'')
        if (p.startsWith(workspace.absolutePath)) {
            p = p.removePrefix(workspace.absolutePath)
        }
        p = p.removePrefix("/storage/emulated/0/Android/data/dz.llmrouter/files/FazilAgent")
        p = p.removePrefix("/sdcard/FazilAgent")
        p = p.removePrefix("FazilAgent/")
        p = p.removePrefix("/")
        return p
    }

    private fun resolve(path: String): File {
        val clean = normalizePathArg(path)
        if (clean.contains("..")) throw IllegalArgumentException("Chemin interdit: $path")
        val target = File(workspace, clean)
        val wsPath = workspace.canonicalPath
        if (!target.canonicalPath.startsWith(wsPath)) throw IllegalArgumentException("Hors workspace: $path")
        return target
    }

    suspend fun execute(tool: String, args: JSONObject): String = try {
        when (tool) {
            "engine_status" -> engineStatus()
            "write_file" -> writeFile(args.optString("path"), args.optString("content"), args.optBoolean("append", false))
            "edit_file" -> editFile(args.optString("path"), args.optString("find"), args.optString("replace"), args.optInt("count", 1))
            "read_file" -> readFile(args.optString("path"), args.optInt("offset", 0), args.optInt("limit", 200))
            "list_files" -> listFiles(args.optString("path", ""))
            "delete_file" -> deleteFile(args.optString("path"))
            "rename_file" -> renameFile(args.optString("from"), args.optString("to"))
            "copy_file" -> copyFile(args.optString("from"), args.optString("to"))
            "inspect_media" -> inspectMedia(args.optString("path", "imports"))
            "grep_workspace" -> grepWorkspace(args.optString("pattern"), args.optString("path", ""), args.optBoolean("caseSensitive", false))
            "snapshot_create" -> snapshotCreate(args.optString("name", ""))
            "snapshot_restore" -> snapshotRestore(args.optString("name", "latest"))
            "snapshot_list" -> snapshotList()
            "export_zip" -> exportZip(args.optString("path", ""))
            "web_fetch" -> webFetch(args.optString("url"))
            "run_shell" -> runShell(args.optString("command"))
            "run_verify" -> runVerify(args)
            "kill_server" -> "Aucun serveur externe nécessaire : tout s'exécute dans le moteur interne."
            else -> "Outil inconnu: $tool"
        }
    } catch (e: Exception) {
        "ERREUR outil $tool: ${e.message ?: "inconnue"}"
    }

    private fun engineStatus(): String {
        val files = workspaceManager.countFiles()
        return "Moteur interne prêt ✅\nWorkspace: ${workspace.absolutePath}\nFichiers: $files\nVision: images + frames vidéo\nAucune permission Termux requise."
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
        val newText = if (count <= 0) original.replace(find, replace)
        else replaceFirstN(original, find, replace, count)
        f.writeText(newText, Charsets.UTF_8)
        return "Remplacé dans ${f.relativeTo(workspace).path}"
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

    private fun renameFile(from: String, to: String): String {
        val src = resolve(from)
        val dst = resolve(to)
        if (!src.exists()) return "ERREUR: source introuvable: $from"
        dst.parentFile?.mkdirs()
        return if (src.renameTo(dst)) "Renommé: $from -> $to" else "ERREUR renommage"
    }

    private fun copyFile(from: String, to: String): String {
        val src = resolve(from)
        val dst = resolve(to)
        if (!src.exists()) return "ERREUR: source introuvable: $from"
        dst.parentFile?.mkdirs()
        return try {
            src.copyTo(dst, overwrite = true)
            "Copié: $from -> $to"
        } catch (e: Exception) { "ERREUR copie: ${e.message}" }
    }

    private fun inspectMedia(path: String): String {
        val target = if (path.isBlank()) importsDir else resolve(path)
        if (!target.exists()) return "ERREUR: introuvable $path"
        val sb = StringBuilder()
        if (target.isDirectory) {
            val files = target.listFiles()?.filter { it.isFile }?.take(30) ?: emptyList()
            if (files.isEmpty()) return "(dossier vide)"
            files.forEach { f -> sb.appendLine(workspaceManager.inspectFile(f)); sb.appendLine() }
        } else {
            sb.appendLine(workspaceManager.inspectFile(target))
        }
        return trunc(sb.toString(), 4000)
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
        return if (results.isEmpty()) "Aucun résultat ($filesScanned fichiers scannés)" else "Résultats:\n" + results.joinToString("\n")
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
        val items = snapshotsDir.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }?.map { it.name } ?: emptyList()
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

    private fun runShell(command: String): String {
        val normalized = command.replace(
            Regex("/storage/emulated/0/Android/data/dz\\.llmrouter/files/FazilAgent/?|/sdcard/FazilAgent/?"),
            ""
        ).trim()

        val parts = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (parts.isEmpty()) return "ERREUR: commande vide"
        val cmd = parts[0]

        return when (cmd) {
            "pwd" -> workspace.absolutePath
            "ls", "dir" -> {
                val target = parts.drop(1).firstOrNull { !it.startsWith("-") } ?: ""
                listFiles(normalizePathArg(target))
            }
            "cat" -> {
                val target = parts.drop(1).firstOrNull { !it.startsWith("-") } ?: return "ERREUR: cat <fichier>"
                readFile(normalizePathArg(target), 0, 400)
            }
            "head" -> {
                val target = parts.drop(1).firstOrNull { !it.startsWith("-") } ?: return "ERREUR: head <fichier>"
                val f = resolve(normalizePathArg(target))
                if (!f.exists()) "ERREUR: introuvable" else f.readLines().take(30).joinToString("\n")
            }
            "tail" -> {
                val target = parts.drop(1).firstOrNull { !it.startsWith("-") } ?: return "ERREUR: tail <fichier>"
                val f = resolve(normalizePathArg(target))
                if (!f.exists()) "ERREUR: introuvable" else f.readLines().takeLast(30).joinToString("\n")
            }
            "mkdir" -> {
                val target = parts.drop(1).firstOrNull { !it.startsWith("-") } ?: return "ERREUR: mkdir <dossier>"
                resolve(normalizePathArg(target)).mkdirs()
                "Dossier créé: $target"
            }
            "rm" -> {
                val target = parts.drop(1).lastOrNull { !it.startsWith("-") } ?: return "ERREUR: rm <fichier>"
                deleteFile(normalizePathArg(target))
            }
            "echo" -> parts.drop(1).joinToString(" ")
            "wc" -> {
                val target = parts.drop(1).firstOrNull { !it.startsWith("-") } ?: return "ERREUR: wc <fichier>"
                val f = resolve(normalizePathArg(target))
                if (!f.exists()) "ERREUR: introuvable" else "${f.readLines().size} lignes, ${f.length()} octets"
            }
            "tree" -> {
                val sb = StringBuilder()
                workspace.walkTopDown().maxDepth(4).forEach { f ->
                    val rel = f.relativeTo(workspace).path
                    if (!rel.startsWith(".snapshots")) {
                        val depth = rel.count { it == '/' }
                        sb.append("  ".repeat(depth))
                        if (f.isDirectory) sb.appendLine("${f.name}/") else sb.appendLine(f.name)
                    }
                }
                sb.toString().take(4000)
            }
            "node", "python", "python3" -> {
                if (parts.contains("--version") || parts.contains("-v")) "Moteur interne JS/HTML 1.0 (WebView)"
                else "Utilise run_verify (kind=html, js, html_run) pour tester le code."
            }
            else -> "Commande interne non supportée: $cmd. Utilise list_files, read_file, write_file, edit_file, run_verify."
        }
    }

    private suspend fun runVerify(args: JSONObject): String {
        val kind = args.optString("kind", "").lowercase()
        val path = args.optString("path", "")
        return when (kind) {
            "html" -> {
                val f = resolve(path); if (!f.exists()) return "ERREUR: fichier introuvable $path"
                val content = f.readText()
                if (content.isBlank()) return "HTML_KO: fichier vide"
                val openScripts = Regex("<script", RegexOption.IGNORE_CASE).findAll(content).count()
                val closeScripts = Regex("</script>", RegexOption.IGNORE_CASE).findAll(content).count()
                val openStyles = Regex("<style", RegexOption.IGNORE_CASE).findAll(content).count()
                val closeStyles = Regex("</style>", RegexOption.IGNORE_CASE).findAll(content).count()
                val issues = mutableListOf<String>()
                if (openScripts != closeScripts) issues.add("balises <script> non équilibrées ($openScripts/$closeScripts)")
                if (openStyles != closeStyles) issues.add("balises <style> non équilibrées ($openStyles/$closeStyles)")
                if (issues.isNotEmpty()) "HTML_KO: ${issues.joinToString("; ")}"
                else "HTML_OK: ${content.length} octets, balises équilibrées"
            }
            "js" -> {
                val f = resolve(path); if (!f.exists()) return "ERREUR: fichier introuvable $path"
                jsRunner.validateJsSyntax(f.readText())
            }
            "html_run", "run_app" -> {
                val f = resolve(path); if (!f.exists()) return "ERREUR: fichier introuvable $path"
                jsRunner.runHtmlRuntimeCheck(f.readText())
            }
            "json" -> {
                val f = resolve(path); if (!f.exists()) return "ERREUR: fichier introuvable $path"
                try { JSONObject(f.readText()); "JSON_OK" } catch (_: Exception) {
                    try { org.json.JSONArray(f.readText()); "JSON_OK" } catch (e: Exception) { "JSON_KO: ${e.message}" }
                }
            }
            "js_code" -> jsRunner.validateJsSyntax(args.optString("code", ""))
            else -> "Type inconnu: $kind (html, js, html_run, json, js_code)"
        }
    }
}
