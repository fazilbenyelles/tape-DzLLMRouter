package dz.llmrouter.ui

import android.content.Context
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import dz.llmrouter.router.FailoverEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AgentTemplate(val title: String, val goal: String)

private val TEMPLATES = listOf(
    AgentTemplate("Jeu Snake complet", "Crée un jeu Snake complet en HTML5 dans snake/index.html avec score, restart, contrôles clavier et tactile. Teste avec run_verify kind=html puis kind=html_run, corrige toute erreur avant de terminer."),
    AgentTemplate("Jeu Pong 2 joueurs", "Crée un jeu Pong à 2 joueurs en Canvas HTML5 dans pong/index.html. Teste et corrige."),
    AgentTemplate("To-do web app", "Crée une application web to-do dans todo/index.html avec localStorage. Teste et corrige."),
    AgentTemplate("Memory game", "Crée un jeu Memory dans memory/index.html avec compteur et timer. Teste et corrige."),
    AgentTemplate("Landing page", "Crée une landing page responsive dans site/index.html. Teste et corrige.")
)

@Composable
fun AgentScreen(repo: ProviderRepository, engine: FailoverEngine) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current

    val ws = remember { LocalWorkspace(context) }
    val jsRunner = remember { InternalJsRunner(context) }
    val tools = remember { ToolExecutor(context, ws, jsRunner) }
    val history = remember { AgentHistory(context) }
    val agent = remember { AgentEngine(repo, engine, tools, history) }

    var panel by remember { mutableStateOf(0) } // 0 timeline, 1 fichiers, 2 sessions, 3 santé, 4 clés
    var storageOk by remember { mutableStateOf(false) }
    var fileCount by remember { mutableStateOf(0) }
    var selectedModelId by remember { mutableStateOf(repo.getSelectedModelId()) }
    var showModelDialog by remember { mutableStateOf(false) }
    var showAddKeyDialog by remember { mutableStateOf(false) }
    var showTemplates by remember { mutableStateOf(false) }
    var showPreviewPick by remember { mutableStateOf(false) }
    var previewHtml by remember { mutableStateOf<String?>(null) }
    var previewTitle by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var planMode by remember { mutableStateOf(false) }
    var lastPlan by remember { mutableStateOf("") }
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
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun refreshStatus() {
        storageOk = ws.isReady()
        fileCount = ws.countFiles()
        workspaceFiles = withContextSyncList(ws.root)
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val names = withContext(Dispatchers.IO) {
                    uris.mapNotNull { u -> FileImportUtil.copyUriToImports(context, u, ws.importsDir) }
                }
                if (names.isNotEmpty()) {
                    goal = "Utilise les fichiers importés dans imports/: ${names.joinToString(", ")}.\nObjectif: "
                    Toast.makeText(context, "${names.size} fichier(s) importé(s)", Toast.LENGTH_SHORT).show()
                    refreshStatus()
                    filesTick++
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
            if (names.isNotEmpty()) {
                goal = "Utilise les fichiers importés dans imports/: ${names.joinToString(", ")}.\nObjectif: "
                prefs.edit().remove("pending_imports").apply()
            }
        }
    }
    LaunchedEffect(panel, filesTick) { if (panel == 1) workspaceFiles = withContextSyncList(ws.root) }
    LaunchedEffect(panel, sessionsTick) { if (panel == 2) sessions = withContext(Dispatchers.IO) { history.listSessions() } }
    LaunchedEffect(panel, healthTick) { if (panel == 3) health = withContext(Dispatchers.IO) { repo.getProviderHealthList() } }
    LaunchedEffect(panel, keysTick) { if (panel == 4) keys = withContext(Dispatchers.IO) { repo.listKeys() } }
    LaunchedEffect(events.size) { if (events.isNotEmpty()) listState.animateScrollToItem(events.size - 1) }

    fun startAgent(planOnly: Boolean) {
        if (running) return
        val g = goal.trim()
        if (g.isBlank()) return
        running = true
        job = scope.launch {
            try {
                val res = agent.runTask(
                    goalInput = g,
                    modelId = selectedModelId,
                    existingSessionId = currentSessionId,
                    planOnly = planOnly,
                    onSession = { s -> currentSessionId = s.id },
                    onStep = { ev -> events.add(ev) }
                )
                if (planOnly) lastPlan = res
            } catch (e: CancellationException) {
                currentSessionId?.let { sid -> scope.launch { withContext(Dispatchers.IO) { history.setStatus(sid, "cancelled") } } }
                events.add(AgentEvent(currentSessionId ?: "", events.size, "error", "Annulé", "Tâche annulée.", null))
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
        currentSessionId = null; events.clear(); expanded.clear(); goal = ""; lastPlan = ""; panel = 0
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.White).padding(12.dp)) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Agent Studio", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = { panel = if (panel == 2) 0 else 2; sessionsTick++ }) { Icon(Icons.Default.History, "Historique", tint = Color(0xFF111827)) }
            IconButton(onClick = { panel = if (panel == 3) 0 else 3; healthTick++ }) { Icon(Icons.Default.FavoriteBorder, "Santé", tint = Color(0xFF111827)) }
            IconButton(onClick = { panel = if (panel == 4) 0 else 4; keysTick++ }) { Icon(Icons.Default.Key, "Clés", tint = Color(0xFF111827)) }
            IconButton(onClick = { newSession() }) { Icon(Icons.Default.Add, "Nouvelle session", tint = Color(0xFF111827)) }
        }

        // Modèle + statut
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(50), color = Color(0xFFF3F4F6), modifier = Modifier.clickable { showModelDialog = true }) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val label = if (selectedModelId == "auto") "Auto"
                    else DefaultModels.find(selectedModelId)?.displayName ?: DefaultModels.parseDynamicId(selectedModelId)?.second ?: "Auto"
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF10B981)))
                    Spacer(Modifier.width(6.dp))
                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp))
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.ExpandMore, null, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            StatusDot(storageOk, "Moteur interne"); Spacer(Modifier.width(8.dp))
            Text("$fileCount fichiers", fontSize = 11.sp, color = Color(0xFF6B7280))
        }

        Spacer(Modifier.height(6.dp))

        // Toolbar horizontal scrollable
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SmallAction("Fichiers") { panel = if (panel == 1) 0 else 1; filesTick++ }
            SmallAction("Aperçu / Run") { showPreviewPick = true }
            SmallAction("Importer") { importLauncher.launch(arrayOf("*/*")) }
            SmallAction("Templates") { showTemplates = true }
            SmallAction("ZIP") { scope.launch { val res = withContext(Dispatchers.IO) { tools.execute("export_zip", org.json.JSONObject()) }; Toast.makeText(context, res.take(100), Toast.LENGTH_SHORT).show(); refreshStatus(); filesTick++ } }
            SmallAction(if (planMode) "Plan: ON" else "Plan: OFF", active = planMode) { planMode = !planMode }
        }

        Spacer(Modifier.height(8.dp))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (panel) {
                0 -> {
                    if (events.isEmpty()) {
                        Column(Modifier.padding(8.dp)) {
                            Text("Exemples d'objectifs:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "• Crée un jeu Snake complet en HTML5 avec score et restart, teste-le et corrige les erreurs.\n" +
                                    "• Importe des fichiers puis demande-moi de les modifier.\n" +
                                    "• Utilise l'onglet Fichiers pour prévisualiser une app HTML.\n" +
                                    "• Active Plan pour obtenir un plan avant exécution.",
                                fontSize = 12.sp, color = Color(0xFF6B7280)
                            )
                        }
                    } else {
                        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(events, key = { it.ts.toString() + "_" + it.index }) { ev ->
                                EventCard(ev, expanded[ev.ts] == true) { expanded[ev.ts] = !(expanded[ev.ts] ?: false) }
                            }
                        }
                    }
                }
                1 -> WorkspaceFilesPanel(workspaceFiles, ws, { filesTick++ }, {
                    previewHtml = it.readText()
                    previewTitle = it.relativeTo(ws.root).path
                }) { panel = 0 }
                2 -> SessionsPanel(history, sessions, sessionsTick, { sessionsTick++ }, { s ->
                    if (running) return@SessionsPanel
                    currentSessionId = s.id; goal = s.goal; expanded.clear()
                    scope.launch {
                        val loaded = withContext(Dispatchers.IO) { history.loadSession(s.id) }
                        events.clear(); if (loaded != null) events.addAll(loaded.second)
                        panel = 0
                    }
                }, { panel = 0 })
                3 -> HealthPanel(health, { healthTick++ }, { panel = 0 }, repo, engine, scope)
                4 -> KeysPanel(keys, context, uriHandler, repo, engine, scope, { keysTick++ }, { showAddKeyDialog = true }, { panel = 0 })
            }
        }

        Spacer(Modifier.height(8.dp))

        if (planMode && lastPlan.isNotBlank() && !running) {
            Button(
                onClick = {
                    goal = "EXÉCUTE CE PLAN:\n$lastPlan\n\nOBJECTIF INITIAL: ${goal.ifBlank { "voir plan" }}"
                    lastPlan = ""; startAgent(false)
                },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0EA5E9))
            ) { Text("Exécuter le plan") }
            Spacer(Modifier.height(6.dp))
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = goal,
                onValueChange = { goal = it },
                placeholder = { Text("Objectif pour l'agent...", fontSize = 13.sp) },
                modifier = Modifier.weight(1f),
                maxLines = 3,
                enabled = !running
            )
            Spacer(Modifier.width(8.dp))
            if (running) {
                Button(onClick = { cancelAgent() }, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))) {
                    Icon(Icons.Default.Stop, null, modifier = Modifier.size(18.dp))
                }
            } else {
                Button(
                    enabled = goal.isNotBlank() && storageOk,
                    onClick = { startAgent(planMode) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5))
                ) { Text(if (planMode) "Planifier" else if (currentSessionId != null && events.isNotEmpty()) "Continuer" else "Lancer") }
            }
        }
        if (running) { Spacer(Modifier.height(4.dp)); LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
    }

    if (showModelDialog) {
        val catalog = remember { engine.getCatalogModels() }
        var q by remember { mutableStateOf("") }
        val filtered = remember(q) {
            val auto = AiModel("auto", "Auto", "auto", "auto", "Auto", emptyList(), "auto")
            val base = listOf(auto) + catalog
            if (q.isBlank()) base else base.filter { it.displayName.contains(q, true) || it.providerId.contains(q, true) || it.tier.contains(q, true) }
        }
        AlertDialog(
            onDismissRequest = { showModelDialog = false },
            title = { Text("Choisir un modèle") },
            text = {
                Column {
                    OutlinedTextField(value = q, onValueChange = { q = it }, placeholder = { Text("Rechercher...") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.height(340.dp)) {
                        items(filtered) { m ->
                            Row(Modifier.fillMaxWidth().clickable {
                                selectedModelId = m.id; repo.setSelectedModelId(m.id); showModelDialog = false
                            }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(if (m.id == "auto") "Auto" else m.displayName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(if (m.id == "auto") "Routage auto + bascule + cooldown par clé" else "${m.providerId} · ${m.tier}", fontSize = 11.sp, color = Color(0xFF6B7280))
                                }
                                if (selectedModelId == m.id) Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF10B981))
                            }
                            HorizontalDivider(color = Color(0xFFF3F4F6))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showModelDialog = false }) { Text("Fermer") } }
        )
    }

    if (showAddKeyDialog) {
        AddKeyDialog(repo, uriHandler, onDismiss = { showAddKeyDialog = false }, onAdded = {
            showAddKeyDialog = false; keysTick++; Toast.makeText(context, "Clé ajoutée", Toast.LENGTH_SHORT).show()
        })
    }

    if (showTemplates) {
        AlertDialog(
            onDismissRequest = { showTemplates = false },
            title = { Text("Templates") },
            text = {
                LazyColumn(Modifier.height(360.dp)) {
                    items(TEMPLATES) { t ->
                        Column(Modifier.fillMaxWidth().clickable { goal = t.goal; showTemplates = false; panel = 0 }.padding(vertical = 8.dp)) {
                            Text(t.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(t.goal.take(90) + "…", fontSize = 11.sp, color = Color(0xFF6B7280))
                        }
                        HorizontalDivider(color = Color(0xFFF3F4F6))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTemplates = false }) { Text("Fermer") } }
        )
    }

    if (showPreviewPick) {
        val htmlFiles = remember { ws.root.walkTopDown().filter { it.isFile && it.extension.equals("html", true) && !it.relativeTo(ws.root).path.startsWith(".snapshots") }.take(50).toList() }
        AlertDialog(
            onDismissRequest = { showPreviewPick = false },
            title = { Text("Aperçu / Run HTML") },
            text = {
                if (htmlFiles.isEmpty()) Text("Aucun fichier .html dans le workspace. Demandez à l'agent d'en créer un.")
                else LazyColumn(Modifier.height(320.dp)) {
                    items(htmlFiles) { f ->
                        val rel = f.relativeTo(ws.root).path
                        Row(Modifier.fillMaxWidth().clickable {
                            previewHtml = f.readText(); previewTitle = rel; showPreviewPick = false
                        }.padding(vertical = 8.dp)) { Text(rel, fontSize = 13.sp) }
                        HorizontalDivider(color = Color(0xFFF3F4F6))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPreviewPick = false }) { Text("Fermer") } }
        )
    }

    previewHtml?.let { html ->
        Dialog(onDismissRequest = { previewHtml = null }) {
            Surface(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(560.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(previewTitle.ifBlank { "Aperçu HTML" }, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = {
                            val rel = previewTitle
                            previewHtml = null
                            goal = "Corrige et améliore $rel : teste avec run_verify kind=html puis html_run, corrige toutes les erreurs JS/HTML."
                            panel = 0
                        }) { Text("Corriger via Agent") }
                        TextButton(onClick = { previewHtml = null }) { Text("Fermer") }
                    }
                    AndroidView(
                        factory = { ctx -> WebView(ctx).apply { settings.javaScriptEnabled = true; settings.domStorageEnabled = true; loadDataWithBaseURL("https://local.app/", html, "text/html", "utf-8", null) } },
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
                }
            }
        }
    }
}

private fun withContextSyncList(root: File): List<File> {
    return root.walkTopDown()
        .filter { it.isFile && !it.relativeTo(root).path.startsWith(".snapshots") }
        .sortedBy { it.relativeTo(root).path }
        .take(200)
        .toList()
}

@Composable
private fun WorkspaceFilesPanel(files: List<File>, ws: LocalWorkspace, onRefresh: () -> Unit, onOpen: (File) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
            Text("Fichiers du projet (${files.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onRefresh) { Text("Rafraîchir") }
        }
        if (files.isEmpty()) {
            Text("Workspace vide. Demandez à l'agent de créer une application ou un jeu.", fontSize = 13.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(12.dp))
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(files, key = { it.absolutePath }) { f ->
                    val rel = f.relativeTo(ws.root).path
                    val isHtml = f.extension.equals("html", true)
                    Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFF9FAFB), modifier = Modifier.fillMaxWidth().clickable { if (isHtml) onOpen(f) }) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (isHtml) Icons.Default.PlayArrow else Icons.Default.Description, null, tint = if (isHtml) Color(0xFF10B981) else Color(0xFF6B7280))
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(rel, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${f.length()} octets", fontSize = 11.sp, color = Color(0xFF6B7280))
                            }
                            if (isHtml) Text("Ouvrir ▶", fontSize = 11.sp, color = Color(0xFF4F46E5), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionsPanel(history: AgentHistory, sessions: List<AgentSession>, tick: Int, onRefresh: () -> Unit, onOpen: (AgentSession) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
            Text("Historique des sessions", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
        }
        if (sessions.isEmpty()) Text("Aucune session enregistrée.", fontSize = 13.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(12.dp))
        else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(sessions, key = { it.id }) { s ->
                Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFFF9FAFB), modifier = Modifier.fillMaxWidth().clickable { onOpen(s) }) {
                    Column(Modifier.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.status.uppercase(), fontSize = 10.sp, color = when (s.status) {
                                "done" -> Color(0xFF10B981); "error" -> Color(0xFFDC2626); "cancelled" -> Color(0xFFF59E0B); else -> Color(0xFF4B5563)
                            })
                        }
                        Text("${formatDate(s.updatedAt)} · ${s.eventCount} étapes", fontSize = 11.sp, color = Color(0xFF6B7280))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onOpen(s) }) { Text("Ouvrir") }
                            TextButton(onClick = { clipboard.setText(AnnotatedString(history.exportSession(s.id))); Toast.makeText(context, "Copié", Toast.LENGTH_SHORT).show() }) { Text("Copier") }
                            TextButton(onClick = { history.deleteSession(s.id); onRefresh() }) { Text("Supprimer", color = Color(0xFFDC2626)) }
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
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
            Text("Santé des fournisseurs", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { repo.clearCooldowns(); onRefresh() }) { Text("Reset cooldowns") }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(health, key = { it.providerId }) { h ->
                Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFF9FAFB), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(h.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            if (h.cooldownRemainingSec > 0) Text("cooldown ${h.cooldownRemainingSec}s", fontSize = 11.sp, color = Color(0xFFDC2626))
                        }
                        Text("req ${h.requests} · ok ${h.successes} · ko ${h.failures} · ~${h.tokens} tok", fontSize = 11.sp, color = Color(0xFF6B7280))
                        if (h.lastError.isNotBlank()) Text("erreur: ${h.lastError.take(100)}", fontSize = 10.sp, color = Color(0xFFDC2626))
                        TextButton(enabled = testing != h.providerId, onClick = {
                            testing = h.providerId
                            scope.launch { withContext(Dispatchers.IO) { engine.testProvider(h.providerId) }; testing = null; onRefresh() }
                        }) { Text(if (testing == h.providerId) "Test..." else "Tester") }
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
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
            Text("Mes clés (${keys.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Button(onClick = onAddKey, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF111827))) { Text("+ Ajouter", fontSize = 13.sp) }
        }
        if (keys.isEmpty()) Text("Aucune clé. Ajoutez Google AI Studio, Groq, OpenRouter, etc.", fontSize = 13.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(12.dp))
        else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(keys, key = { it.id }) { k ->
                val cd = repo.cooldownRemainingSec(k.id)
                val p = DefaultProviders.find(k.providerId)
                Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFF9FAFB), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)).background(Color(p?.color ?: 0xFF6B7280)), contentAlignment = Alignment.Center) {
                                Text(p?.badge ?: "?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("${p?.name ?: k.providerId} · ${k.label}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (cd > 0) "CD ${cd}s" else k.status.ifBlank { if (k.enabled) "OK" else "OFF" }, fontSize = 11.sp, color = if (cd > 0) Color(0xFFF59E0B) else Color(0xFF10B981))
                        }
                        Text("${repo.maskKey(k.key)} · req ${k.requests} · ok ${k.successes} · ko ${k.failures}", fontSize = 11.sp, color = Color(0xFF6B7280))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(enabled = testingId != k.id, onClick = {
                                testingId = k.id
                                scope.launch { withContext(Dispatchers.IO) { engine.testKeyById(k.id) }; testingId = null; onRefresh() }
                            }) { Text(if (testingId == k.id) "Test..." else "Tester", fontSize = 12.sp) }
                            TextButton(onClick = { repo.setKeyEnabled(k.id, !k.enabled); onRefresh() }) { Text(if (k.enabled) "Désactiver" else "Activer", fontSize = 12.sp) }
                            TextButton(onClick = { repo.deleteKey(k.id); onRefresh() }) { Text("Suppr", color = Color(0xFFDC2626), fontSize = 12.sp) }
                            Spacer(Modifier.weight(1f))
                            if (cd > 0) TextButton(onClick = { repo.resetKeyCooldown(k.id); onRefresh() }) { Text("Reset CD", fontSize = 11.sp) }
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
                    OutlinedTextField(value = q, onValueChange = { q = it }, placeholder = { Text("Rechercher...") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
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
                                    Text(p.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(p.description.take(70), fontSize = 11.sp, color = Color(0xFF6B7280))
                                }
                                if (count > 0) Text("$count", fontSize = 11.sp, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                            }
                            HorizontalDivider(color = Color(0xFFF3F4F6))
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
                        Text(p.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    if (p.freeKeyUrl.isNotBlank()) {
                        Text("Lien pour obtenir la clé :", fontSize = 12.sp, color = Color(0xFF4B5563))
                        Text(p.freeKeyUrl, color = Color(0xFF2563EB), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.clickable { uriHandler.openUri(p.freeKeyUrl) })
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(onClick = { uriHandler.openUri(p.freeKeyUrl) }, shape = RoundedCornerShape(10.dp)) {
                            Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Ouvrir dans le navigateur", fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("Clé API", fontSize = 12.sp) }, placeholder = { Text(if (p.id == "google_ai") "AIza..." else "Collez votre clé") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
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

@Composable
private fun SmallAction(label: String, active: Boolean = false, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(50), color = if (active) Color(0xFF4F46E5) else Color(0xFFF3F4F6), modifier = Modifier.clickable { onClick() }) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (active) Color.White else Color(0xFF111827), modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), maxLines = 1)
    }
}

@Composable
private fun StatusDot(ok: Boolean, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.Warning, null, tint = if (ok) Color(0xFF10B981) else Color(0xFFF59E0B), modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(3.dp))
        Text(label, fontSize = 11.sp, color = Color(0xFF4B5563))
    }
}

@Composable
private fun EventCard(event: AgentEvent, expanded: Boolean, onToggle: () -> Unit) {
    val bg = when (event.role) {
        "system" -> Color(0xFFEEF2FF)
        "assistant" -> Color(0xFFF3F4F6)
        "tool" -> Color(0xFFFFF7ED)
        "observation" -> Color(0xFFECFDF5)
        "error" -> Color(0xFFFEF2F2)
        "final" -> Color(0xFFE0F2FE)
        else -> Color(0xFFF9FAFB)
    }
    Surface(shape = RoundedCornerShape(10.dp), color = bg, modifier = Modifier.fillMaxWidth().clickable { onToggle() }) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(event.title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, modifier = Modifier.size(16.dp), tint = Color(0xFF6B7280))
            }
            if (!event.meta.isNullOrBlank()) Text(event.meta, fontSize = 10.sp, color = Color(0xFF6B7280))
            Spacer(Modifier.height(4.dp))
            val show = if (expanded) event.content else event.content.take(320) + if (event.content.length > 320) "\n…" else ""
            Text(show, fontSize = 11.sp, fontFamily = if (event.role == "tool" || event.role == "observation") FontFamily.Monospace else FontFamily.Default)
        }
    }
}

private fun formatDate(ts: Long): String =
    if (ts <= 0) "—" else SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(ts))
