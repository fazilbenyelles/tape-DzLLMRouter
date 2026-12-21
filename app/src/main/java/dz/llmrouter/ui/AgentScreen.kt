package dz.llmrouter.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import dz.llmrouter.FileImportUtil
import dz.llmrouter.agent.*
import dz.llmrouter.data.*
import dz.llmrouter.net.ChatAttachment
import dz.llmrouter.router.FailoverEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

private val ClaudeBg = Color(0xFFFAF9F5)
private val ClaudeSurface = Color(0xFFFFFFFF)
private val ClaudeBorder = Color(0xFFE6E2D8)
private val ClaudeAccent = Color(0xFFD97757)
private val ClaudeText = Color(0xFF1F1E1D)
private val ClaudeMuted = Color(0xFF6F6B63)
private val ClaudeUserBubble = Color(0xFFF0EEE6)
private val ClaudeToolBg = Color(0xFFF6F4EE)
private val ClaudeSuccess = Color(0xFF2E7D32)
private val ClaudeError = Color(0xFFC62828)
private val ClaudeWarn = Color(0xFFB26A00)

data class UiAttachment(val name: String, val path: String, val kind: String, val mime: String)
data class ConfirmationRequest(val tool: String, val args: JSONObject, val cont: CancellableContinuation<Boolean>)

class ConfirmationBridge {
    var pending by mutableStateOf<ConfirmationRequest?>(null)

    suspend fun confirm(tool: String, args: JSONObject): Boolean {
        return suspendCancellableCoroutine { cont ->
            pending = ConfirmationRequest(tool, args, cont)
        }
    }

    fun resolve(approved: Boolean) {
        pending?.cont?.let { if (it.isActive) it.resume(approved) }
        pending = null
    }
}

@Composable
fun AgentScreen(repo: ProviderRepository, engine: FailoverEngine) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current

    val ws = remember { LocalWorkspace(context) }
    val jsRunner = remember { InternalJsRunner(context) }
    val toolLib = remember { ToolLibrary(context) }
    val tools = remember { ToolExecutor(context, ws, jsRunner, toolLib) }
    val history = remember { AgentHistory(context) }
    val projectConfig = remember { ProjectConfig(context) }
    val confirmationBridge = remember { ConfirmationBridge() }
    val agent = remember {
        AgentEngine(repo, engine, tools, history, toolLib, projectConfig) { t, a ->
            confirmationBridge.confirm(t, a)
        }
    }

    var panel by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(0) } // 0 discussion, 1 fichiers
    var storageOk by remember { mutableStateOf(false) }
    var fileCount by remember { mutableStateOf(0) }
    var selectedModelId by remember { mutableStateOf(repo.getSelectedModelId()) }
    var showModelDialog by remember { mutableStateOf(false) }
    var showAddKeyDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showWorkModeSheet by remember { mutableStateOf(false) }
    var showProjectTypeSheet by remember { mutableStateOf(false) }
    var showPublishDialog by remember { mutableStateOf(false) }
    var previewFile by remember { mutableStateOf<File?>(null) }
    var goal by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var currentSessionId by remember { mutableStateOf<String?>(null) }
    val events = remember { mutableStateListOf<AgentEvent>() }
    val expanded = remember { mutableStateMapOf<Long, Boolean>() }
    var sessions by remember { mutableStateOf(listOf<AgentSession>()) }
    var sessionsTick by remember { mutableStateOf(0) }
    var health by remember { mutableStateOf(listOf<ProviderHealth>()) }
    var healthTick by remember { mutableStateOf(0) }
    var keys by remember { mutableStateOf(listOf<ApiKeyEntry>()) }
    var keysTick by remember { mutableStateOf(0) }
    var workspaceFiles by remember { mutableStateOf(listOf<File>()) }
    var filesTick by remember { mutableStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    var currentWorkMode by remember { mutableStateOf(projectConfig.workMode) }
    var currentProjectType by remember { mutableStateOf(projectConfig.projectType) }
    var projectName by remember { mutableStateOf(projectConfig.projectName) }
    val pendingAttachments = remember { mutableStateListOf<UiAttachment>() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun refreshStatus() {
        storageOk = ws.isReady()
        fileCount = ws.countFiles()
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) {
                    uris.mapNotNull { u -> FileImportUtil.copyUriToImports(context, u, ws.importsDir)?.let { File(ws.importsDir, it) } }
                }
                copied.forEach { f -> pendingAttachments.add(UiAttachment(f.name, f.absolutePath, ws.mediaKind(f), ws.mimeFor(f))) }
                if (copied.isNotEmpty()) {
                    Toast.makeText(context, "${copied.size} fichier(s) joint(s)", Toast.LENGTH_SHORT).show()
                    refreshStatus(); filesTick++
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshStatus()
        val prefs = context.getSharedPreferences("agent_ui", Context.MODE_PRIVATE)
        val pending = prefs.getString("pending_imports", "") ?: ""
        if (pending.isNotBlank()) {
            val names = pending.split("|").filter { it.isNotBlank() }
            names.forEach { n ->
                val f = File(ws.importsDir, n)
                if (f.exists()) pendingAttachments.add(UiAttachment(f.name, f.absolutePath, ws.mediaKind(f), ws.mimeFor(f)))
            }
            prefs.edit().remove("pending_imports").apply()
        }
    }

    LaunchedEffect(panel, filesTick) {
        if (panel == 1 || tab == 1) {
            workspaceFiles = withContext(Dispatchers.IO) {
                ws.root.walkTopDown()
                    .filter { it.isFile && !it.relativeTo(ws.root).path.startsWith(".snapshots") }
                    .sortedBy { it.relativeTo(ws.root).path }
                    .take(200).toList()
            }
        }
    }
    LaunchedEffect(panel, sessionsTick) { if (panel == 2) sessions = withContext(Dispatchers.IO) { history.listSessions() } }
    LaunchedEffect(panel, healthTick) { if (panel == 3) health = withContext(Dispatchers.IO) { repo.getProviderHealthList() } }
    LaunchedEffect(panel, keysTick) { if (panel == 4) keys = withContext(Dispatchers.IO) { repo.listKeys() } }
    LaunchedEffect(events.size) { if (events.isNotEmpty()) listState.animateScrollToItem(events.size - 1) }

    fun startAgent() {
        if (running) return
        val g = goal.trim()
        if (g.isBlank() && pendingAttachments.isEmpty()) return
        running = true
        val atts = pendingAttachments.map { ChatAttachment(it.path, it.mime, it.kind) }
        job = scope.launch {
            try {
                agent.runTask(
                    goalInput = g.ifBlank { "Analyse et utilise les fichiers joints." },
                    modelId = selectedModelId,
                    existingSessionId = currentSessionId,
                    planOnly = currentWorkMode == WorkMode.PLAN,
                    attachments = atts,
                    onSession = { s -> currentSessionId = s.id },
                    onStep = { ev -> events.add(ev) }
                )
                pendingAttachments.clear()
            } catch (e: CancellationException) {
                currentSessionId?.let { sid -> scope.launch { withContext(Dispatchers.IO) { history.setStatus(sid, "cancelled") } } }
                events.add(AgentEvent(currentSessionId ?: "", events.size, "error", "Annulé", "Annulé.", null))
            } catch (e: Exception) {
                events.add(AgentEvent(currentSessionId ?: "", events.size, "error", "Exception", e.message ?: "inconnue", null))
            } finally {
                running = false; job = null; sessionsTick++; refreshStatus(); filesTick++
            }
        }
    }

    fun cancelAgent() { agent.cancel(); job?.cancel() }

    fun newSession() {
        if (running) return
        currentSessionId = null; events.clear(); expanded.clear(); goal = ""; pendingAttachments.clear()
    }

    // === Main layout ===
    Box(Modifier.fillMaxSize().background(ClaudeBg)) {
        Column(Modifier.fillMaxSize()) {
            // === Top bar ===
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    when (panel) {
                        0 -> newSession()
                        else -> panel = 0
                    }
                }) {
                    Icon(
                        if (panel == 0) Icons.Default.Add else Icons.AutoMirrored.Filled.ArrowBack,
                        if (panel == 0) "Nouveau" else "Retour",
                        tint = ClaudeText
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Transparent,
                    modifier = Modifier.clickable {
                        showProjectTypeSheet = true
                    }
                ) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            when (currentProjectType) {
                                ProjectType.WEB -> Icons.Default.Public
                                ProjectType.APP -> Icons.Default.Android
                                ProjectType.GAME -> Icons.Default.SportsEsports
                                ProjectType.UNKNOWN -> Icons.Default.AutoAwesome
                            },
                            null, tint = ClaudeAccent, modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(projectName, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = ClaudeText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
                        Icon(Icons.Default.KeyboardArrowDown, null, tint = ClaudeMuted, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { showWorkModeSheet = true }) {
                    Icon(
                        when (currentWorkMode) {
                            WorkMode.REVIEW -> Icons.Default.TouchApp
                            WorkMode.PLAN -> Icons.Default.FormatListBulleted
                            WorkMode.AUTO -> Icons.Default.Bolt
                        },
                        currentWorkMode.title,
                        tint = if (currentWorkMode == WorkMode.AUTO) ClaudeAccent else ClaudeMuted
                    )
                }
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Default.MoreVert, "Menu", tint = ClaudeText)
                }
            }

            // === Tabs (only on panel 0) ===
            if (panel == 0) {
                Row(Modifier.fillMaxWidth()) {
                    TabItem("Discussion", Icons.Default.Chat, tab == 0) { tab = 0 }
                    TabItem("Fichiers", Icons.Default.Folder, tab == 1) { tab = 1 }
                }
                HorizontalDivider(color = ClaudeBorder)
            }

            // === Content ===
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (panel) {
                    0 -> {
                        if (tab == 0) {
                            // Discussion
                            Column(Modifier.fillMaxSize()) {
                                // Model row
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color.Transparent,
                                        modifier = Modifier.clickable { showModelDialog = true }
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                                            Icon(Icons.Default.Android, null, tint = ClaudeMuted, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            val label = if (selectedModelId == "auto") "Tu es quel modèle ?"
                                            else DefaultModels.find(selectedModelId)?.displayName ?: DefaultModels.parseDynamicId(selectedModelId)?.second ?: "Auto"
                                            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = ClaudeText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
                                            Icon(Icons.Default.KeyboardArrowDown, null, tint = ClaudeMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = { /* search */ }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Search, "Chercher", tint = ClaudeMuted, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { newSession() }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Add, "Nouvelle discussion", tint = ClaudeMuted, modifier = Modifier.size(20.dp))
                                    }
                                }

                                if (events.isEmpty()) {
                                    Column(
                                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Surface(shape = CircleShape, color = ClaudeAccent.copy(alpha = 0.15f), modifier = Modifier.size(56.dp)) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.AutoAwesome, null, tint = ClaudeAccent, modifier = Modifier.size(28.dp))
                                            }
                                        }
                                        Spacer(Modifier.height(16.dp))
                                        Text("Comment puis-je vous aider ?", fontWeight = FontWeight.Bold, fontSize = 22.sp, color = ClaudeText)
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            "Mode ${currentWorkMode.title} · ${currentProjectType.title}",
                                            fontSize = 12.sp, color = ClaudeMuted
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        item { Spacer(Modifier.height(4.dp)) }
                                        items(events, key = { it.ts.toString() + "_" + it.index }) { ev ->
                                            ClaudeEventBlock(ev, expanded[ev.ts] == true) {
                                                expanded[ev.ts] = !(expanded[ev.ts] ?: false)
                                            }
                                        }
                                        item { Spacer(Modifier.height(12.dp)) }
                                    }
                                }

                                // Attachments tray
                                if (pendingAttachments.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        pendingAttachments.forEachIndexed { idx, att ->
                                            Surface(shape = RoundedCornerShape(12.dp), color = ClaudeSurface, border = BorderStroke(1.dp, ClaudeBorder)) {
                                                Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    if (att.kind == "image" && File(att.path).exists()) {
                                                        val bmp = remember(att.path) { BitmapFactory.decodeFile(att.path) }
                                                        if (bmp != null) {
                                                            Image(bmp.asImageBitmap(), att.name, contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)))
                                                        } else Icon(Icons.Default.Image, null, tint = ClaudeAccent, modifier = Modifier.size(28.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                    } else {
                                                        Icon(when (att.kind) {
                                                            "video" -> Icons.Default.Movie; "audio" -> Icons.Default.Audiotrack
                                                            "text" -> Icons.Default.Code; else -> Icons.Default.Description
                                                        }, null, tint = ClaudeAccent, modifier = Modifier.size(20.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                    }
                                                    Text(att.name, fontSize = 12.sp, color = ClaudeText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 110.dp))
                                                    IconButton(onClick = { pendingAttachments.removeAt(idx) }, modifier = Modifier.size(24.dp)) {
                                                        Icon(Icons.Default.Close, null, tint = ClaudeMuted, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Composer
                                Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(24.dp),
                                        color = ClaudeSurface,
                                        border = BorderStroke(1.dp, ClaudeBorder),
                                        shadowElevation = 1.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
                                            IconButton(onClick = { importLauncher.launch(arrayOf("*/*")) }, enabled = !running) {
                                                Icon(Icons.Default.Add, "Joindre", tint = ClaudeText)
                                            }
                                            OutlinedTextField(
                                                value = goal,
                                                onValueChange = { goal = it },
                                                placeholder = { Text("Écrire un message…", color = ClaudeMuted, fontSize = 14.sp) },
                                                modifier = Modifier.weight(1f),
                                                maxLines = 4,
                                                enabled = !running,
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedBorderColor = Color.Transparent,
                                                    unfocusedBorderColor = Color.Transparent,
                                                    focusedContainerColor = Color.Transparent,
                                                    unfocusedContainerColor = Color.Transparent
                                                )
                                            )
                                            if (running) {
                                                IconButton(onClick = { cancelAgent() }, modifier = Modifier.size(42.dp).clip(CircleShape).background(ClaudeError)) {
                                                    Icon(Icons.Default.Stop, "Stop", tint = Color.White)
                                                }
                                            } else {
                                                IconButton(
                                                    onClick = { startAgent() },
                                                    enabled = goal.isNotBlank() || pendingAttachments.isNotEmpty(),
                                                    modifier = Modifier.size(42.dp).clip(CircleShape).background(
                                                        if ((goal.isNotBlank() || pendingAttachments.isNotEmpty()) && storageOk) ClaudeAccent else ClaudeBorder
                                                    )
                                                ) {
                                                    Icon(Icons.AutoMirrored.Filled.Send, "Envoyer", tint = Color.White)
                                                }
                                            }
                                        }
                                    }
                                    if (running) {
                                        Spacer(Modifier.height(4.dp))
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = ClaudeAccent, trackColor = ClaudeBorder)
                                    }
                                }
                            }
                        } else {
                            // Fichiers
                            WorkspaceFilesPanel(workspaceFiles, ws, { filesTick++ }, { previewFile = it }) { tab = 0 }
                        }
                    }

                    2 -> SessionsPanel(history, sessions, sessionsTick, { sessionsTick++ }, { s ->
                        if (running) return@SessionsPanel
                        currentSessionId = s.id; goal = s.goal; expanded.clear()
                        scope.launch {
                            val loaded = withContext(Dispatchers.IO) { history.loadSession(s.id) }
                            events.clear(); if (loaded != null) events.addAll(loaded.second)
                            panel = 0; tab = 0
                        }
                    }, { panel = 0 })
                    3 -> HealthPanel(health, { healthTick++ }, { panel = 0 }, repo, engine, scope)
                    4 -> KeysPanel(keys, context, uriHandler, repo, engine, scope, { keysTick++ }, { showAddKeyDialog = true }, { panel = 0 })
                    5 -> ForgePanel(toolLib, onBack = { panel = 0 })
                }
            }
        }

        // === Menu ===
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(text = { Text("Forge (outils)") }, onClick = { showMenu = false; panel = 5 }, leadingIcon = { Icon(Icons.Default.Build, null) })
            DropdownMenuItem(text = { Text("Publier sur GitHub") }, onClick = { showMenu = false; showPublishDialog = true }, leadingIcon = { Icon(Icons.Default.CloudUpload, null) })
            DropdownMenuItem(text = { Text("Clés API") }, onClick = { showMenu = false; panel = 4; keysTick++ }, leadingIcon = { Icon(Icons.Default.Key, null) })
            DropdownMenuItem(text = { Text("Historique") }, onClick = { showMenu = false; panel = 2; sessionsTick++ }, leadingIcon = { Icon(Icons.Default.History, null) })
            DropdownMenuItem(text = { Text("Santé fournisseurs") }, onClick = { showMenu = false; panel = 3; healthTick++ }, leadingIcon = { Icon(Icons.Default.FavoriteBorder, null) })
            DropdownMenuItem(text = { Text("Mode de travail : ${currentWorkMode.title}") }, onClick = { showMenu = false; showWorkModeSheet = true }, leadingIcon = { Icon(Icons.Default.Tune, null) })
            DropdownMenuItem(text = { Text("Type de projet : ${currentProjectType.title}") }, onClick = { showMenu = false; showProjectTypeSheet = true }, leadingIcon = { Icon(Icons.Default.Category, null) })
        }

        // === Sheets ===
        if (showWorkModeSheet) {
            WorkModeSheet(
                current = currentWorkMode,
                onSelect = { mode ->
                    currentWorkMode = mode
                    projectConfig.workMode = mode
                },
                onDismiss = { showWorkModeSheet = false }
            )
        }

        if (showProjectTypeSheet) {
            ProjectTypeSheet(
                current = currentProjectType,
                projectName = projectName,
                onSelect = { t ->
                    currentProjectType = t
                    projectConfig.projectType = t
                },
                onRename = { newName ->
                    projectName = newName
                    projectConfig.projectName = newName
                },
                onDismiss = { showProjectTypeSheet = false }
            )
        }

        if (showPublishDialog) {
            GitHubPublishDialog(
                config = projectConfig,
                ws = ws,
                onDismiss = { showPublishDialog = false }
            )
        }

        if (showModelDialog) {
            ModelPickerDialog(
                engine = engine,
                repo = repo,
                selectedModelId = selectedModelId,
                onSelect = { id -> selectedModelId = id; repo.setSelectedModelId(id) },
                onDismiss = { showModelDialog = false }
            )
        }

        if (showAddKeyDialog) {
            AddKeyDialog(repo, uriHandler, onDismiss = { showAddKeyDialog = false }, onAdded = {
                showAddKeyDialog = false; keysTick++; Toast.makeText(context, "Clé ajoutée", Toast.LENGTH_SHORT).show()
            })
        }

        previewFile?.let { file ->
            PreviewDialog(file, ws, { previewFile = null }) { rel ->
                previewFile = null
                goal = "Analyse et corrige $rel. Utilise run_verify kind=html puis kind=html_run et corrige toutes les erreurs."
                panel = 0; tab = 0
            }
        }

        // === Confirmation dialog for REVIEW mode ===
        confirmationBridge.pending?.let { req ->
            AlertDialog(
                onDismissRequest = { confirmationBridge.resolve(false) },
                title = { Text("Autoriser ${req.tool} ?", fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text("L'agent veut exécuter :", fontSize = 13.sp, color = ClaudeMuted)
                        Spacer(Modifier.height(6.dp))
                        Surface(shape = RoundedCornerShape(10.dp), color = ClaudeToolBg) {
                            Text(
                                "${req.tool}\n${req.args.toString(2).take(500)}",
                                fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = ClaudeText,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = { confirmationBridge.resolve(true) }, colors = ButtonDefaults.buttonColors(containerColor = ClaudeSuccess)) {
                        Text("Autoriser", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmationBridge.resolve(false) }) { Text("Refuser", color = ClaudeError) }
                }
            )
        }
    }
}

@Composable
private fun TabItem(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.weight(1f).clickable { onClick() }.padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (selected) ClaudeAccent else ClaudeMuted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, fontSize = 14.sp, color = if (selected) ClaudeAccent else ClaudeMuted)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(0.6f).height(2.dp).background(if (selected) ClaudeAccent else Color.Transparent))
    }
}

@Composable
private fun ModelPickerDialog(
    engine: FailoverEngine,
    repo: ProviderRepository,
    selectedModelId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val catalog = remember { engine.getCatalogModels() }
    var q by remember { mutableStateOf("") }
    val filtered = remember(q) {
        val auto = AiModel("auto", "Auto · Vision/Code", "auto", "auto", "Auto", emptyList(), "auto")
        val base = listOf(auto) + catalog
        if (q.isBlank()) base else base.filter { it.displayName.contains(q, true) || it.providerId.contains(q, true) || it.tier.contains(q, true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choisir un modèle") },
        text = {
            Column {
                OutlinedTextField(value = q, onValueChange = { q = it }, placeholder = { Text("Rechercher…") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.height(340.dp)) {
                    items(filtered) { m ->
                        Row(Modifier.fillMaxWidth().clickable { onSelect(m.id); onDismiss() }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (m.id == "auto") "Auto · Vision/Code" else m.displayName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(
                                    if (m.id == "auto") "Détecte image/vidéo → modèle Vision, sinon meilleur modèle Code/Gratuit"
                                    else "${m.providerId} · ${m.tier}",
                                    fontSize = 11.sp, color = ClaudeMuted
                                )
                            }
                            if (selectedModelId == m.id) Icon(Icons.Default.CheckCircle, null, tint = ClaudeSuccess)
                        }
                        HorizontalDivider(color = ClaudeBorder)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}

// ClaudeEventBlock, WorkspaceFilesPanel, PreviewDialog, SessionsPanel, HealthPanel, KeysPanel, AddKeyDialog, formatClaudeDate
// (these are unchanged from the previous version — keep them as they are in your current AgentScreen.kt)

@Composable
private fun ClaudeEventBlock(event: AgentEvent, expanded: Boolean, onToggle: () -> Unit) {
    when (event.role) {
        "system" -> {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(event.title.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ClaudeMuted, letterSpacing = 1.sp)
                Spacer(Modifier.height(4.dp))
                Surface(shape = RoundedCornerShape(16.dp), color = ClaudeUserBubble, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(event.content, fontSize = 14.sp, color = ClaudeText)
                        if (!event.meta.isNullOrBlank()) { Spacer(Modifier.height(4.dp)); Text(event.meta, fontSize = 11.sp, color = ClaudeAccent) }
                    }
                }
            }
        }
        "assistant" -> {
            Surface(shape = RoundedCornerShape(16.dp), color = ClaudeSurface, border = BorderStroke(1.dp, ClaudeBorder), modifier = Modifier.fillMaxWidth().clickable { onToggle() }) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, null, tint = ClaudeAccent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(event.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ClaudeText, modifier = Modifier.weight(1f))
                        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, tint = ClaudeMuted, modifier = Modifier.size(18.dp))
                    }
                    if (!event.meta.isNullOrBlank()) { Spacer(Modifier.height(2.dp)); Text(event.meta, fontSize = 11.sp, color = ClaudeMuted) }
                    Spacer(Modifier.height(8.dp))
                    val body = if (expanded) event.content else event.content.take(360) + if (event.content.length > 360) "\n…" else ""
                    Text(body, fontSize = 13.sp, color = ClaudeText, fontFamily = FontFamily.Monospace)
                }
            }
        }
        "tool" -> {
            Surface(shape = RoundedCornerShape(14.dp), color = ClaudeToolBg, border = BorderStroke(1.dp, ClaudeBorder), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Build, null, tint = ClaudeAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(event.title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = ClaudeText, modifier = Modifier.weight(1f))
                    Text(event.content.replace("\n", " ").take(50), fontSize = 11.sp, color = ClaudeMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        "observation" -> {
            Surface(shape = RoundedCornerShape(14.dp), color = ClaudeSurface, border = BorderStroke(1.dp, ClaudeBorder), modifier = Modifier.fillMaxWidth().clickable { onToggle() }) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val isErr = event.content.contains("ERREUR", true) || event.content.contains("KO", true) || event.content.contains("RUNTIME_ERRORS", true)
                        Icon(if (isErr) Icons.Default.Warning else Icons.Default.CheckCircle, null, tint = if (isErr) ClaudeError else ClaudeSuccess, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(event.title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = ClaudeText, modifier = Modifier.weight(1f))
                        if (!event.meta.isNullOrBlank()) Text(event.meta, fontSize = 10.sp, color = ClaudeMuted)
                        Spacer(Modifier.width(4.dp))
                        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, tint = ClaudeMuted, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    val show = if (expanded) event.content else event.content.take(240) + if (event.content.length > 240) "\n…" else ""
                    Text(show, fontSize = 12.sp, color = if (event.content.contains("ERREUR", true)) ClaudeError else ClaudeText, fontFamily = FontFamily.Monospace)
                }
            }
        }
        "final" -> {
            Surface(shape = RoundedCornerShape(18.dp), color = Color(0xFFEFF6FF), border = BorderStroke(1.dp, Color(0xFFBFDBFE)), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = ClaudeSuccess, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(event.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ClaudeText)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(event.content, fontSize = 14.sp, color = ClaudeText)
                }
            }
        }
        else -> {
            Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFFEF2F2), border = BorderStroke(1.dp, Color(0xFFFECACA)), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(event.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ClaudeError)
                    Spacer(Modifier.height(4.dp))
                    Text(event.content, fontSize = 12.sp, color = ClaudeError, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun WorkspaceFilesPanel(files: List<File>, ws: LocalWorkspace, onRefresh: () -> Unit, onOpen: (File) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(ClaudeBg)) {
        LazyColumn(Modifier.weight(1f).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${files.size} fichiers", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ClaudeMuted, modifier = Modifier.weight(1f))
                    TextButton(onClick = onRefresh) { Text("Rafraîchir", color = ClaudeAccent) }
                }
            }
            if (files.isEmpty()) {
                item { Text("Aucun fichier. Demandez à l'agent d'en créer.", fontSize = 13.sp, color = ClaudeMuted, modifier = Modifier.padding(24.dp)) }
            }
            items(files, key = { it.absolutePath }) { f ->
                val rel = f.relativeTo(ws.root).path
                Surface(shape = RoundedCornerShape(14.dp), color = ClaudeSurface, border = BorderStroke(1.dp, ClaudeBorder), modifier = Modifier.fillMaxWidth().clickable { onOpen(f) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(when {
                            f.extension.equals("html", true) -> Icons.Default.PlayArrow
                            f.extension.lowercase() in listOf("png", "jpg", "jpeg", "webp") -> Icons.Default.Image
                            f.extension.equals("js", true) || f.extension.equals("kt", true) || f.extension.equals("py", true) -> Icons.Default.Code
                            else -> Icons.Default.Description
                        }, null, tint = ClaudeAccent)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(rel, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ClaudeText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${f.length()} o · ${ws.mediaKind(f)}", fontSize = 11.sp, color = ClaudeMuted)
                        }
                        Icon(Icons.Default.KeyboardArrowRight, null, tint = ClaudeMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewDialog(file: File, ws: LocalWorkspace, onDismiss: () -> Unit, onAskFix: (String) -> Unit) {
    val rel = try { file.relativeTo(ws.root).path } catch (_: Exception) { file.name }
    val kind = ws.mediaKind(file)
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = ClaudeSurface, modifier = Modifier.fillMaxWidth().height(600.dp)) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(rel, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ClaudeText, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = onDismiss) { Text("Fermer", color = ClaudeAccent) }
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when {
                        kind == "image" -> {
                            val bmp = remember(file.absolutePath) { BitmapFactory.decodeFile(file.absolutePath) }
                            if (bmp != null) Image(bmp.asImageBitmap(), rel, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            else Text("Image illisible", color = ClaudeMuted)
                        }
                        file.extension.equals("html", true) -> {
                            AndroidView(factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    webViewClient = WebViewClient()
                                    loadDataWithBaseURL("https://local.app/", file.readText(), "text/html", "utf-8", null)
                                }
                            }, modifier = Modifier.fillMaxSize())
                        }
                        else -> {
                            val text = remember(file.absolutePath) { runCatching { file.readText().take(12000) }.getOrDefault("(binaire)") }
                            Text(text, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = ClaudeText, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row { Button(onClick = { onAskFix(rel) }, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = ClaudeAccent)) { Text("Corriger via Agent", color = Color.White) } }
            }
        }
    }
}

@Composable
private fun SessionsPanel(history: AgentHistory, sessions: List<AgentSession>, tick: Int, onRefresh: () -> Unit, onOpen: (AgentSession) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxSize().background(ClaudeBg)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = ClaudeText) }
            Text("Historique", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = ClaudeText, modifier = Modifier.weight(1f))
        }
        if (sessions.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Aucune session.", color = ClaudeMuted) }
        } else {
            LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sessions, key = { it.id }) { s ->
                    Surface(shape = RoundedCornerShape(14.dp), color = ClaudeSurface, border = BorderStroke(1.dp, ClaudeBorder), modifier = Modifier.fillMaxWidth().clickable { onOpen(s) }) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(s.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = ClaudeText, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(s.status.uppercase(), fontSize = 10.sp, color = when (s.status) { "done" -> ClaudeSuccess; "error" -> ClaudeError; "cancelled" -> ClaudeWarn; else -> ClaudeMuted })
                            }
                            Text("${formatClaudeDate(s.updatedAt)} · ${s.eventCount} étapes", fontSize = 11.sp, color = ClaudeMuted)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = { onOpen(s) }) { Text("Ouvrir", color = ClaudeAccent) }
                                TextButton(onClick = { clipboard.setText(AnnotatedString(history.exportSession(s.id))); Toast.makeText(context, "Copié", Toast.LENGTH_SHORT).show() }) { Text("Copier", color = ClaudeMuted) }
                                TextButton(onClick = { history.deleteSession(s.id); onRefresh() }) { Text("Supprimer", color = ClaudeError) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthPanel(health: List<ProviderHealth>, onRefresh: () -> Unit, onBack: () -> Unit, repo: ProviderRepository, engine: FailoverEngine, scope: kotlinx.coroutines.CoroutineScope) {
    var testing by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().background(ClaudeBg)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = ClaudeText) }
            Text("Santé des fournisseurs", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = ClaudeText, modifier = Modifier.weight(1f))
            TextButton(onClick = { repo.clearCooldowns(); onRefresh() }) { Text("Reset cooldowns", color = ClaudeAccent) }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(health, key = { it.providerId }) { h ->
                Surface(shape = RoundedCornerShape(14.dp), color = ClaudeSurface, border = BorderStroke(1.dp, ClaudeBorder), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(h.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ClaudeText, modifier = Modifier.weight(1f))
                            if (h.cooldownRemainingSec > 0) Text("CD ${h.cooldownRemainingSec}s", fontSize = 11.sp, color = ClaudeWarn)
                        }
                        Text("req ${h.requests} · ok ${h.successes} · ko ${h.failures} · ~${h.tokens} tok", fontSize = 11.sp, color = ClaudeMuted)
                        if (h.lastError.isNotBlank()) Text("erreur: ${h.lastError.take(100)}", fontSize = 10.sp, color = ClaudeError)
                        TextButton(enabled = testing != h.providerId, onClick = {
                            testing = h.providerId
                            scope.launch { withContext(Dispatchers.IO) { engine.testProvider(h.providerId) }; testing = null; onRefresh() }
                        }) { Text(if (testing == h.providerId) "Test…" else "Tester", color = ClaudeAccent) }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeysPanel(
    keys: List<ApiKeyEntry>, context: Context, uriHandler: androidx.compose.ui.platform.UriHandler,
    repo: ProviderRepository, engine: FailoverEngine, scope: kotlinx.coroutines.CoroutineScope,
    onRefresh: () -> Unit, onAddKey: () -> Unit, onBack: () -> Unit
) {
    var testingId by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().background(ClaudeBg)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = ClaudeText) }
            Text("Mes clés (${keys.size})", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = ClaudeText, modifier = Modifier.weight(1f))
            Button(onClick = onAddKey, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = ClaudeText)) { Text("+ Ajouter", fontSize = 13.sp, color = Color.White) }
        }
        if (keys.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Aucune clé. Ajoutez Google AI Studio, Groq, OpenRouter…", color = ClaudeMuted, modifier = Modifier.padding(24.dp)) }
        } else {
            LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(keys, key = { it.id }) { k ->
                    val cd = repo.cooldownRemainingSec(k.id)
                    val p = DefaultProviders.find(k.providerId)
                    Surface(shape = RoundedCornerShape(14.dp), color = ClaudeSurface, border = BorderStroke(1.dp, ClaudeBorder), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Color(p?.color ?: 0xFF6B7280)), contentAlignment = Alignment.Center) {
                                    Text(p?.badge ?: "?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                                Spacer(Modifier.width(8.dp))
                                Text("${p?.name ?: k.providerId} · ${k.label}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ClaudeText, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (cd > 0) "CD ${cd}s" else k.status.ifBlank { if (k.enabled) "OK" else "OFF" }, fontSize = 11.sp, color = if (cd > 0) ClaudeWarn else ClaudeSuccess)
                            }
                            Text("${repo.maskKey(k.key)} · req ${k.requests} · ok ${k.successes} · ko ${k.failures}", fontSize = 11.sp, color = ClaudeMuted)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(enabled = testingId != k.id, onClick = {
                                    testingId = k.id
                                    scope.launch { withContext(Dispatchers.IO) { engine.testKeyById(k.id) }; testingId = null; onRefresh() }
                                }) { Text(if (testingId == k.id) "Test…" else "Tester", fontSize = 12.sp, color = ClaudeAccent) }
                                TextButton(onClick = { repo.setKeyEnabled(k.id, !k.enabled); onRefresh() }) { Text(if (k.enabled) "Désactiver" else "Activer", fontSize = 12.sp, color = ClaudeMuted) }
                                TextButton(onClick = { repo.deleteKey(k.id); onRefresh() }) { Text("Suppr", color = ClaudeError, fontSize = 12.sp) }
                                Spacer(Modifier.weight(1f))
                                if (cd > 0) TextButton(onClick = { repo.resetKeyCooldown(k.id); onRefresh() }) { Text("Reset CD", fontSize = 11.sp, color = ClaudeAccent) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddKeyDialog(repo: ProviderRepository, uriHandler: androidx.compose.ui.platform.UriHandler, onDismiss: () -> Unit, onAdded: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Provider?>(null) }
    var apiKey by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }

    val filtered = remember(q) {
        if (q.isBlank()) DefaultProviders.list
        else DefaultProviders.list.filter { it.name.contains(q, true) || it.description.contains(q, true) || it.id.contains(q, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (selected == null) "Choisir un fournisseur" else "Ajouter une clé") },
        text = {
            if (selected == null) {
                Column {
                    OutlinedTextField(value = q, onValueChange = { q = it }, placeholder = { Text("Rechercher…") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.height(360.dp)) {
                        items(filtered) { p ->
                            val count = repo.listKeys(p.id).size
                            Row(Modifier.fillMaxWidth().clickable { selected = p; apiKey = ""; label = "Clé ${p.name}" }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(Color(p.color)), contentAlignment = Alignment.Center) {
                                    Text(p.badge, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = ClaudeText)
                                    Text(p.description.take(70), fontSize = 11.sp, color = ClaudeMuted)
                                }
                                if (count > 0) Text("$count", fontSize = 11.sp, color = ClaudeSuccess, fontWeight = FontWeight.Bold)
                            }
                            HorizontalDivider(color = ClaudeBorder)
                        }
                    }
                }
            } else {
                val p = selected!!
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(Color(p.color)), contentAlignment = Alignment.Center) {
                            Text(p.badge, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(p.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = ClaudeText)
                    }
                    Spacer(Modifier.height(10.dp))
                    if (p.freeKeyUrl.isNotBlank()) {
                        Text("Lien pour obtenir la clé :", fontSize = 12.sp, color = ClaudeMuted)
                        Text(p.freeKeyUrl, color = ClaudeAccent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.clickable { uriHandler.openUri(p.freeKeyUrl) })
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(onClick = { uriHandler.openUri(p.freeKeyUrl) }, shape = RoundedCornerShape(10.dp)) {
                            Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Ouvrir dans le navigateur", fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("Clé API", fontSize = 12.sp) }, placeholder = { Text(if (p.id == "google_ai") "AIza…" else "Collez votre clé") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Libellé (ex: perso, boulot)", fontSize = 12.sp) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                }
            }
        },
        confirmButton = {
            if (selected != null) {
                Button(enabled = apiKey.isNotBlank(), onClick = {
                    repo.addKey(selected!!.id, apiKey.trim(), label.trim().ifBlank { "Clé ${selected!!.name}" })
                    onAdded()
                }) { Text("Ajouter la clé") }
            }
        },
        dismissButton = {
            Row {
                if (selected != null) TextButton(onClick = { selected = null }) { Text("Retour") }
                TextButton(onClick = onDismiss) { Text("Fermer") }
            }
        }
    )
}

private fun formatClaudeDate(ts: Long): String =
    if (ts <= 0) "—" else SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(ts))
