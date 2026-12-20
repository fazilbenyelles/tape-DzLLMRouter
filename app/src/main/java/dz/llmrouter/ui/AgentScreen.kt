package dz.llmrouter.ui

import android.content.Context
import android.net.Uri
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import dz.llmrouter.FileImportUtil
import dz.llmrouter.agent.AgentEngine
import dz.llmrouter.agent.AgentEvent
import dz.llmrouter.agent.AgentHistory
import dz.llmrouter.agent.AgentSession
import dz.llmrouter.agent.TermuxBridge
import dz.llmrouter.agent.ToolExecutor
import dz.llmrouter.data.AiModel
import dz.llmrouter.data.ApiKeyEntry
import dz.llmrouter.data.DefaultModels
import dz.llmrouter.data.DefaultProviders
import dz.llmrouter.data.Provider
import dz.llmrouter.data.ProviderHealth
import dz.llmrouter.data.ProviderRepository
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
    AgentTemplate("Jeu Snake complet", "Crée un jeu Snake complet en HTML5 dans snake/index.html avec score, restart, contrôles clavier (flèches/WASD) et tactile. Teste avec un serveur local, vérifie HTTP 200, corrige toute erreur avant de terminer."),
    AgentTemplate("Jeu Pong 2 joueurs", "Crée un jeu Pong à 2 joueurs en Canvas HTML5 dans pong/index.html avec scores et contrôles W/S et flèches. Teste et corrige si besoin."),
    AgentTemplate("Calculatrice Python", "Crée une calculatrice Python complète (+, -, *, /, gestion division par zéro) dans calc.py. Teste-la avec plusieurs cas et corrige toute erreur."),
    AgentTemplate("To-do web app", "Crée une application web to-do dans todo/index.html avec ajout, suppression, marquage terminé, sauvegarde localStorage. Teste et corrige."),
    AgentTemplate("Memory game", "Crée un jeu Memory (paires d'emojis) dans memory/index.html avec compteur de coups, timer et restart. Teste et corrige."),
    AgentTemplate("Landing page", "Crée une landing page responsive dans site/index.html avec hero, features, CTA et footer. Teste et corrige."),
    AgentTemplate("Générateur mot de passe", "Crée une app web générateur de mots de passe dans pwdgen/index.html avec options longueur/chiffres/symboles et bouton copier. Teste et corrige.")
)

@Composable
fun AgentScreen(repo: ProviderRepository, engine: FailoverEngine) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val termux = remember { TermuxBridge(context) }
    val tools = remember { ToolExecutor(context, termux) }
    val history = remember { AgentHistory(context) }
    val agent = remember { AgentEngine(repo, engine, tools, history) }

    var panel by remember { mutableStateOf(0) } // 0 timeline, 1 sessions, 2 santé, 3 clés
    var termuxOk by remember { mutableStateOf(false) }
    var storageOk by remember { mutableStateOf(false) }
    var fileCount by remember { mutableStateOf(0) }
    var selectedModelId by remember { mutableStateOf(repo.getSelectedModelId()) }
    var showModelDialog by remember { mutableStateOf(false) }
    var showAddKeyDialog by remember { mutableStateOf(false) }
    var showTemplates by remember { mutableStateOf(false) }
    var showPreviewPick by remember { mutableStateOf(false) }
    var previewHtml by remember { mutableStateOf<String?>(null) }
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
    var testingKeyId by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val names = withContext(Dispatchers.IO) {
                    val dir = File("/sdcard/FazilAgent/imports").apply { mkdirs() }
                    uris.mapNotNull { u -> FileImportUtil.copyUriToImports(context, u, dir) }
                }
                if (names.isNotEmpty()) {
                    val prefix = if (goal.isBlank()) "" else "\nObjectif: $goal"
                    goal = "Utilise les fichiers importés dans imports/: ${names.joinToString(", ")}.$prefix"
                    Toast.makeText(context, "${names.size} fichier(s) importé(s)", Toast.LENGTH_SHORT).show()
                    refreshStatus()
                }
            }
        }
    }

    fun refreshStatus() {
        termuxOk = termux.isTermuxInstalled()
        storageOk = termux.canWriteWorkspace()
        fileCount = tools.workspace.list()?.size ?: 0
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

    LaunchedEffect(panel, sessionsTick) { if (panel == 1) sessions = withContext(Dispatchers.IO) { history.listSessions() } }
    LaunchedEffect(panel, healthTick) { if (panel == 2) health = withContext(Dispatchers.IO) { repo.getProviderHealthList() } }
    LaunchedEffect(panel, keysTick) { if (panel == 3) keys = withContext(Dispatchers.IO) { repo.listKeys() } }

    LaunchedEffect(events.size) { if (events.isNotEmpty()) listState.animateScrollToItem(events.size - 1) }

    fun startAgent(planOnly: Boolean) {
        if (running) return
        val g = goal.trim()
        if (g.isBlank()) return
        running = true
        val existing = currentSessionId
        job = scope.launch {
            try {
                val res = agent.runTask(
                    goalInput = g,
                    modelId = selectedModelId,
                    existingSessionId = existing,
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
                running = false; job = null; sessionsTick++; refreshStatus()
            }
        }
    }

    fun cancelAgent() { agent.cancel(); job?.cancel() }

    fun openSession(s: AgentSession) {
        if (running) return
        currentSessionId = s.id; goal = s.goal; expanded.clear()
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { history.loadSession(s.id) }
            events.clear(); if (loaded != null) events.addAll(loaded.second)
            panel = 0
        }
    }

    fun newSession() {
        if (running) return
        currentSessionId = null; events.clear(); expanded.clear(); goal = ""; lastPlan = ""; panel = 0
    }

    fun exportZipNow() {
        scope.launch {
            val res = withContext(Dispatchers.IO) { tools.execute("export_zip", org.json.JSONObject()) }
            Toast.makeText(context, res.take(120), Toast.LENGTH_LONG).show()
            refreshStatus()
        }
    }

    fun listHtmlFiles(): List<File> =
        tools.workspace.walkTopDown().filter { it.isFile && it.extension.equals("html", true) && !it.relativeTo(tools.workspace).path.startsWith(".snapshots") }
            .take(50).toList()

    Column(modifier = Modifier.fillMaxSize().background(Color.White).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Agent autonome", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = { panel = if (panel == 1) 0 else 1; sessionsTick++ }) { Icon(Icons.Default.History, null, tint = Color(0xFF111827)) }
            IconButton(onClick = { panel = if (panel == 2) 0 else 2; healthTick++ }) { Icon(Icons.Default.FavoriteBorder, null, tint = Color(0xFF111827)) }
            IconButton(onClick = { panel = if (panel == 3) 0 else 3; keysTick++ }) { Icon(Icons.Default.Key, null, tint = Color(0xFF111827)) }
            IconButton(onClick = { newSession() }) { Icon(Icons.Default.Add, null, tint = Color(0xFF111827)) }
        }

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
            StatusDot(termuxOk, "Termux"); Spacer(Modifier.width(8.dp))
            StatusDot(storageOk, "Stockage"); Spacer(Modifier.width(8.dp))
            Text("$fileCount fichiers", fontSize = 11.sp, color = Color(0xFF6B7280))
        }

        Spacer(Modifier.height(6.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction("Importer") { importLauncher.launch(arrayOf("*/*")) }
            SmallAction("Templates") { showTemplates = true }
            SmallAction("Aperçu HTML") { showPreviewPick = true }
            SmallAction("ZIP") { exportZipNow() }
            SmallAction(if (planMode) "Plan: ON" else "Plan: OFF", active = planMode) { planMode = !planMode }
        }

        if (!termuxOk || !storageOk) {
            Spacer(Modifier.height(8.dp))
            Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFFFEF3C7), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text("Configuration requise: Termux (F-Droid) + \"Allow external apps\" + stockage complet.", fontSize = 12.sp, color = Color(0xFF78350F))
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            val intent = context.packageManager.getLaunchIntentForPackage("com.termux")
                            if (intent != null) context.startActivity(intent)
                            else context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/")))
                        }) { Text("Ouvrir Termux") }
                        TextButton(onClick = { refreshStatus() }) { Text("Rafraîchir") }
                    }
                }
            }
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
                                    "• Crée une calculatrice Python testée avec plusieurs cas.\n" +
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
                1 -> SessionsPanel(history, sessions, sessionsTick, { sessionsTick++ }, { openSession(it) }, { panel = 0 })
                2 -> HealthPanel(health, healthTick, { healthTick++ }, { panel = 0 }, repo, engine, scope)
                3 -> KeysPanel(keys, keysTick, context, uriHandler, repo, engine, scope, { keysTick++ }, { showAddKeyDialog = true }, { testingKeyId = it }, testingKeyId, { panel = 0 })
            }
        }

        Spacer(Modifier.height(8.dp))

        if (planMode && lastPlan.isNotBlank() && !running) {
            Button(
                onClick = {
                    goal = "EXÉCUTE CE PLAN:\n$lastPlan\n\nOBJECTIF INITIAL: ${goal.ifBlank { "voir plan" }}"
                    lastPlan = ""
                    startAgent(false)
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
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
                    enabled = goal.isNotBlank() && termuxOk && storageOk,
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
        AddKeyDialog(repo, uriHandler, onDismiss = { showAddKeyDialog = false }, onAdded = { showAddKeyDialog = false; keysTick++; Toast.makeText(context, "Clé ajoutée", Toast.LENGTH_SHORT).show() })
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
        val files = remember { listHtmlFiles() }
        AlertDialog(
            onDismissRequest = { showPreviewPick = false },
            title = { Text("Aperçu HTML") },
            text = {
                if (files.isEmpty()) Text("Aucun fichier .html dans le workspace.")
                else LazyColumn(Modifier.height(320.dp)) {
                    items(files) { f ->
                        val rel = f.relativeTo(tools.workspace).path
                        Row(Modifier.fillMaxWidth().clickable {
                            previewHtml = try { f.readText() } catch (_: Exception) { null }
                            showPreviewPick = false
                        }.padding(vertical = 8.dp)) {
                            Text(rel, fontSize = 13.sp)
                        }
                        HorizontalDivider(color = Color(0xFFF3F4F6))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPreviewPick = false }) { Text("Fermer") } }
        )
    }

    previewHtml?.let { html ->
        Dialog(onDismissRequest = { previewHtml = null }) {
            Surface(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(520.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Aperçu HTML", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { previewHtml = null }) { Text("Fermer") }
                    }
                    AndroidView(
                        factory = { ctx -> WebView(ctx).apply { settings.javaScriptEnabled = true; loadDataWithBaseURL(null, html, "text/html", "utf-8", null) } },
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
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
        if (sessions.isEmpty()) {
            Text("Aucune session enregistrée.", fontSize = 13.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(12.dp))
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(sessions, key = { it.id }) { s ->
                    Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFFF9FAFB), modifier = Modifier.fillMaxWidth().clickable { onOpen(s) }) {
                        Column(Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(s.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(s.status.uppercase(), fontSize = 10.sp, color = when (s.status) {
                                    "done" -> Color(0xFF10B981); "error" -> Color(0xFFDC2626); "cancelled" -> Color(0xFFF59E0B); "plan" -> Color(0xFF0EA5E9); else -> Color(0xFF4B5563)
                                })
                            }
                            Text("${formatDate(s.updatedAt)} · ${s.eventCount} étapes · modèle ${s.modelId}", fontSize = 11.sp, color = Color(0xFF6B7280))
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { onOpen(s) }) { Text("Ouvrir") }
                                TextButton(onClick = {
                                    clipboard.setText(AnnotatedString(history.exportSession(s.id)))
                                    Toast.makeText(context, "Session copiée", Toast.LENGTH_SHORT).show()
                                }) { Text("Copier") }
                                TextButton(onClick = { history.deleteSession(s.id); onRefresh() }) { Text("Supprimer", color = Color(0xFFDC2626)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthPanel(health: List<ProviderHealth>, tick: Int, onRefresh: () -> Unit, onBack: () -> Unit, repo: ProviderRepository, engine: FailoverEngine, scope: kotlinx.coroutines.CoroutineScope) {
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
                        Text("req ${h.requests} · ok ${h.successes} · ko ${h.failures} · ~${h.tokens} tok · moy ${h.avgLatencyMs} ms", fontSize = 11.sp, color = Color(0xFF6B7280))
                        if (h.lastError.isNotBlank()) Text("dernière erreur: ${h.lastError.take(120)}", fontSize = 10.sp, color = Color(0xFFDC2626))
                        Row { TextButton(enabled = testing != h.providerId, onClick = {
                            testing = h.providerId
                            scope.launch {
                                withContext(Dispatchers.IO) { engine.testProvider(h.providerId) }
                                testing = null; onRefresh()
                            }
                        }) { Text(if (testing == h.providerId) "Test..." else "Tester") } }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeysPanel(
    keys: List<ApiKeyEntry>,
    tick: Int,
    context: Context,
    uriHandler: androidx.compose.ui.platform.UriHandler,
    repo: ProviderRepository,
    engine: FailoverEngine,
    scope: kotlinx.coroutines.CoroutineScope,
    onRefresh: () -> Unit,
    onAddKey: () -> Unit,
    onTesting: (String?) -> Unit,
    testingKeyId: String?,
    onBack: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
            Text("Mes clés (${keys.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Button(onClick = onAddKey, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF111827))) {
                Text("+ Ajouter", fontSize = 13.sp)
            }
        }
        if (keys.isEmpty()) {
            Text("Aucune clé. Appuyez sur + Ajouter pour ajouter une clé (Google AI Studio, Groq, OpenRouter, etc.).", fontSize = 13.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(12.dp))
        } else {
            val grouped = keys.groupBy { it.providerId }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                grouped.forEach { (pid, list) ->
                    item(key = "h_$pid") {
                        val p = DefaultProviders.find(pid)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)) {
                            Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(Color(p?.color ?: 0xFF6B7280)), contentAlignment = Alignment.Center) {
                                Text(p?.badge ?: "?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(p?.name ?: pid, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Text("${list.size} clé(s)", fontSize = 11.sp, color = Color(0xFF6B7280))
                        }
                    }
                    items(list, key = { it.id }) { k ->
                        val cd = repo.cooldownRemainingSec(k.id)
                        Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFF9FAFB), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(k.label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        when {
                                            cd > 0 -> "cooldown ${cd}s"
                                            k.status.isNotBlank() -> k.status
                                            else -> if (k.enabled) "activée" else "désactivée"
                                        },
                                        fontSize = 11.sp,
                                        color = when {
                                            cd > 0 -> Color(0xFFF59E0B)
                                            k.status == "SAINE" -> Color(0xFF10B981)
                                            k.status == "ERREUR" -> Color(0xFFDC2626)
                                            else -> Color(0xFF6B7280)
                                        }
                                    )
                                }
                                Text("${repo.maskKey(k.key)} · req ${k.requests} · ok ${k.successes} · ko ${k.failures} · ~${k.tokens} tok" + if (k.testedAt.isNotBlank()) " · testée ${k.testedAt}" else "", fontSize = 11.sp, color = Color(0xFF6B7280))
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(enabled = testingKeyId != k.id, onClick = {
                                        onTesting(k.id)
                                        scope.launch {
                                            withContext(Dispatchers.IO) { engine.testKeyById(k.id) }
                                            onTesting(null); onRefresh()
                                        }
                                    }) { Text(if (testingKeyId == k.id) "Test..." else "Tester", fontSize = 12.sp) }
                                    TextButton(onClick = { repo.setKeyEnabled(k.id, !k.enabled); onRefresh() }) {
                                        Text(if (k.enabled) "Désactiver" else "Activer", fontSize = 12.sp)
                                    }
                                    TextButton(onClick = { repo.deleteKey(k.id); onRefresh() }) {
                                        Text("Supprimer", color = Color(0xFFDC2626), fontSize = 12.sp)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    if (cd > 0) {
                                        TextButton(onClick = { repo.resetKeyCooldown(k.id); onRefresh() }) { Text("Reset CD", fontSize = 11.sp) }
                                    }
                                }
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
                        Text("Obtenir une clé gratuite :", fontSize = 12.sp, color = Color(0xFF4B5563))
                        Text(
                            text = p.freeKeyUrl,
                            color = Color(0xFF2563EB),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier.clickable { uriHandler.openUri(p.freeKeyUrl) }
                        )
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(onClick = { uriHandler.openUri(p.freeKeyUrl) }, shape = RoundedCornerShape(10.dp)) {
                            Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Ouvrir dans le navigateur", fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("Clé API", fontSize = 12.sp) }, placeholder = { Text(if (p.id == "google_ai") "AIza..." else "Collez votre clé") }, modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Libellé (ex: perso, boulot)", fontSize = 12.sp) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                }
            }
        },
        confirmButton = {
            if (selected != null) {
                Button(
                    enabled = apiKey.isNotBlank(),
                    onClick = {
                        repo.addKey(selected!!.id, apiKey.trim(), label.trim().ifBlank { "Clé ${selected!!.name}" })
                        onAdded()
                    }
                ) { Text("Ajouter la clé") }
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
    Surface(
        shape = RoundedCornerShape(50),
        color = if (active) Color(0xFF4F46E5) else Color(0xFFF3F4F6),
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) Color.White else Color(0xFF111827),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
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
