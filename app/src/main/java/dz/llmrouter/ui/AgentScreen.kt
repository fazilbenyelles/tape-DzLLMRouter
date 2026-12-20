package dz.llmrouter.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dz.llmrouter.agent.AgentEngine
import dz.llmrouter.agent.AgentEvent
import dz.llmrouter.agent.AgentHistory
import dz.llmrouter.agent.AgentSession
import dz.llmrouter.agent.TermuxBridge
import dz.llmrouter.agent.ToolExecutor
import dz.llmrouter.data.AiModel
import dz.llmrouter.data.DefaultModels
import dz.llmrouter.data.ProviderHealth
import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.router.FailoverEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AgentScreen(repo: ProviderRepository, engine: FailoverEngine) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val termux = remember { TermuxBridge(context) }
    val tools = remember { ToolExecutor(context, termux) }
    val history = remember { AgentHistory(context) }
    val agent = remember { AgentEngine(repo, engine, tools, history) }

    var panel by remember { mutableStateOf(0) } // 0 timeline, 1 sessions, 2 health
    var termuxOk by remember { mutableStateOf(false) }
    var storageOk by remember { mutableStateOf(false) }
    var fileCount by remember { mutableStateOf(0) }
    var selectedModelId by remember { mutableStateOf(repo.getSelectedModelId()) }
    var showModelDialog by remember { mutableStateOf(false) }
    var goal by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var currentSessionId by remember { mutableStateOf<String?>(null) }
    val events = remember { mutableStateListOf<AgentEvent>() }
    val expanded = remember { mutableStateMapOf<Long, Boolean>() }
    var sessions by remember { mutableStateOf(listOf<AgentSession>()) }
    var sessionsTick by remember { mutableStateOf(0) }
    var health by remember { mutableStateOf(listOf<ProviderHealth>()) }
    var healthTick by remember { mutableStateOf(0) }
    var testingId by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun refreshStatus() {
        termuxOk = termux.isTermuxInstalled()
        storageOk = termux.canWriteWorkspace()
        fileCount = tools.workspace.list()?.size ?: 0
    }

    LaunchedEffect(Unit) { refreshStatus() }

    LaunchedEffect(panel, sessionsTick) {
        if (panel == 1) {
            sessions = withContext(Dispatchers.IO) { history.listSessions() }
        }
    }

    LaunchedEffect(panel, healthTick) {
        if (panel == 2) {
            health = withContext(Dispatchers.IO) { repo.getProviderHealthList() }
        }
    }

    LaunchedEffect(events.size) {
        if (events.isNotEmpty()) {
            listState.animateScrollToItem(events.size - 1)
        }
    }

    fun startAgent() {
        if (running) return
        val g = goal.trim()
        if (g.isBlank()) return
        running = true
        val existing = currentSessionId
        job = scope.launch {
            try {
                agent.runTask(
                    goalInput = g,
                    modelId = selectedModelId,
                    existingSessionId = existing,
                    onSession = { s -> currentSessionId = s.id },
                    onStep = { ev -> events.add(ev) }
                )
            } catch (e: CancellationException) {
                val sid = currentSessionId
                if (sid != null) {
                    scope.launch { withContext(Dispatchers.IO) { history.setStatus(sid, "cancelled") } }
                }
                events.add(AgentEvent(sid ?: "", events.size, "error", "Annulé", "Tâche annulée.", null))
            } catch (e: Exception) {
                events.add(AgentEvent(currentSessionId ?: "", events.size, "error", "Exception", e.message ?: "inconnue", null))
            } finally {
                running = false
                job = null
                sessionsTick++
                refreshStatus()
            }
        }
    }

    fun cancelAgent() {
        agent.cancel()
        job?.cancel()
    }

    fun openSession(s: AgentSession) {
        if (running) return
        currentSessionId = s.id
        goal = s.goal
        expanded.clear()
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { history.loadSession(s.id) }
            events.clear()
            if (loaded != null) events.addAll(loaded.second)
            panel = 0
        }
    }

    fun newSession() {
        if (running) return
        currentSessionId = null
        events.clear()
        expanded.clear()
        goal = ""
        panel = 0
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(12.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Agent autonome", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = {
                if (panel == 1) panel = 0 else { panel = 1; sessionsTick++ }
            }) {
                Icon(Icons.Default.History, contentDescription = "Historique", tint = Color(0xFF111827))
            }
            IconButton(onClick = {
                if (panel == 2) panel = 0 else { panel = 2; healthTick++ }
            }) {
                Icon(Icons.Default.Key, contentDescription = "Santé API", tint = Color(0xFF111827))
            }
            IconButton(onClick = { newSession() }) {
                Icon(Icons.Default.Add, contentDescription = "Nouvelle session", tint = Color(0xFF111827))
            }
        }

        // Modèle + statut
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xFFF3F4F6),
                modifier = Modifier.clickable { showModelDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val label = if (selectedModelId == "auto") "Auto"
                    else DefaultModels.find(selectedModelId)?.displayName
                        ?: dz.llmrouter.data.DefaultModels.parseDynamicId(selectedModelId)?.second
                        ?: "Auto"
                    Box(Modifier.size(8.dp).background(Color(0xFF10B981), RoundedCornerShape(50)))
                    Spacer(Modifier.width(6.dp))
                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            StatusDot(termuxOk, "Termux")
            Spacer(Modifier.width(8.dp))
            StatusDot(storageOk, "Stockage")
            Spacer(Modifier.width(8.dp))
            Text("$fileCount fichiers", fontSize = 11.sp, color = Color(0xFF6B7280))
        }

        if (!termuxOk || !storageOk) {
            Spacer(Modifier.height(8.dp))
            Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFFFEF3C7), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text(
                        "Configuration requise: Termux (F-Droid) + \"Allow external apps\" + stockage complet.",
                        fontSize = 12.sp, color = Color(0xFF78350F)
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            val intent = context.packageManager.getLaunchIntentForPackage("com.termux")
                            if (intent != null) context.startActivity(intent)
                            else context.startActivity(android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://f-droid.org/packages/com.termux/")
                            ))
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
                                    "• Crée une calculatrice Python testée avec plusieurs cas.\n" +
                                    "• Crée un jeu Pong à 2 joueurs en Canvas, teste et termine.\n" +
                                    "• Crée un convertisseur de devises web et vérifie le HTML.\n" +
                                    "• Initialise Termux avec termux_setup puis dis-moi les versions.",
                                fontSize = 12.sp, color = Color(0xFF6B7280)
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(events, key = { it.ts.toString() + "_" + it.index }) { ev ->
                                EventCard(
                                    event = ev,
                                    expanded = expanded[ev.ts] == true,
                                    onToggle = { expanded[ev.ts] = !(expanded[ev.ts] ?: false) }
                                )
                            }
                        }
                    }
                }

                1 -> {
                    Column(Modifier.fillMaxSize()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { panel = 0 }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                            }
                            Text("Historique des sessions", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        }
                        if (sessions.isEmpty()) {
                            Text("Aucune session enregistrée.", fontSize = 13.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(12.dp))
                        } else {
                            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(sessions, key = { it.id }) { s ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFFF9FAFB),
                                        modifier = Modifier.fillMaxWidth().clickable { openSession(s) }
                                    ) {
                                        Column(Modifier.padding(10.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(s.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                                Text(
                                                    s.status.uppercase(),
                                                    fontSize = 10.sp,
                                                    color = when (s.status) {
                                                        "done" -> Color(0xFF10B981)
                                                        "error" -> Color(0xFFDC2626)
                                                        "cancelled" -> Color(0xFFF59E0B)
                                                        else -> Color(0xFF4B5563)
                                                    }
                                                )
                                            }
                                            Text(
                                                "${formatDate(s.updatedAt)} · ${s.eventCount} étapes · modèle ${s.modelId}",
                                                fontSize = 11.sp, color = Color(0xFF6B7280)
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextButton(onClick = { openSession(s) }) { Text("Ouvrir") }
                                                TextButton(onClick = {
                                                    clipboard.setText(AnnotatedString(history.exportSession(s.id)))
                                                    Toast.makeText(context, "Session copiée", Toast.LENGTH_SHORT).show()
                                                }) { Text("Copier") }
                                                TextButton(onClick = {
                                                    history.deleteSession(s.id)
                                                    sessionsTick++
                                                }) { Text("Supprimer", color = Color(0xFFDC2626)) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Column(Modifier.fillMaxSize()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { panel = 0 }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                            }
                            Text("Santé des fournisseurs", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { repo.clearCooldowns(); healthTick++ }) { Text("Reset cooldown") }
                        }
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(health, key = { it.providerId }) { h ->
                                Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFF9FAFB), modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(h.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                            if (h.cooldownRemainingSec > 0) {
                                                Text("cooldown ${h.cooldownRemainingSec}s", fontSize = 11.sp, color = Color(0xFFDC2626))
                                            }
                                        }
                                        Text(
                                            "req ${h.requests} · ok ${h.successes} · ko ${h.failures} · ~${h.tokens} tok · moy ${h.avgLatencyMs} ms",
                                            fontSize = 11.sp, color = Color(0xFF6B7280)
                                        )
                                        if (h.lastError.isNotBlank()) {
                                            Text("dernière erreur: ${h.lastError.take(120)}", fontSize = 10.sp, color = Color(0xFFDC2626))
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(
                                                enabled = testingId != h.providerId,
                                                onClick = {
                                                    testingId = h.providerId
                                                    scope.launch {
                                                        val res = withContext(Dispatchers.IO) { engine.testProvider(h.providerId) }
                                                        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                                                        repo.setTestResult(h.providerId, res.isSuccess, time)
                                                        testingId = null
                                                        healthTick++
                                                    }
                                                }
                                            ) {
                                                Text(if (testingId == h.providerId) "Test..." else "Tester")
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

        Spacer(Modifier.height(8.dp))

        // Input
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
                Button(
                    onClick = { cancelAgent() },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            } else {
                Button(
                    enabled = goal.isNotBlank() && termuxOk && storageOk,
                    onClick = { startAgent() },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5))
                ) {
                    Text(if (currentSessionId != null && events.isNotEmpty()) "Continuer" else "Lancer")
                }
            }
        }
        if (running) {
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }

    if (showModelDialog) {
        val catalog = remember { engine.getCatalogModels() }
        var q by remember { mutableStateOf("") }
        val filtered = remember(q) {
            val auto = AiModel("auto", "Auto", "auto", "auto", "Auto", emptyList(), "auto")
            val base = listOf(auto) + catalog
            if (q.isBlank()) base
            else base.filter {
                it.displayName.contains(q, true) ||
                    it.providerId.contains(q, true) ||
                    it.tier.contains(q, true)
            }
        }
        AlertDialog(
            onDismissRequest = { showModelDialog = false },
            title = { Text("Choisir un modèle") },
            text = {
                Column {
                    OutlinedTextField(
                        value = q,
                        onValueChange = { q = it },
                        placeholder = { Text("Rechercher...") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.height(340.dp)) {
                        items(filtered) { m ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedModelId = m.id
                                        repo.setSelectedModelId(m.id)
                                        showModelDialog = false
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        if (m.id == "auto") "Auto" else m.displayName,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        if (m.id == "auto") "Routage automatique + bascule + cooldown"
                                        else "${m.providerId} · ${m.tier}",
                                        fontSize = 11.sp,
                                        color = Color(0xFF6B7280)
                                    )
                                }
                                if (selectedModelId == m.id) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981))
                                }
                            }
                            HorizontalDivider(color = Color(0xFFF3F4F6))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModelDialog = false }) { Text("Fermer") }
            }
        )
    }
}

@Composable
private fun StatusDot(ok: Boolean, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = null,
            tint = if (ok) Color(0xFF10B981) else Color(0xFFF59E0B),
            modifier = Modifier.size(14.dp)
        )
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
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth().clickable { onToggle() }
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(event.title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = Color(0xFF6B7280)
                )
            }
            if (!event.meta.isNullOrBlank()) {
                Text(event.meta, fontSize = 10.sp, color = Color(0xFF6B7280))
            }
            Spacer(Modifier.height(4.dp))
            val show = if (expanded) event.content
            else event.content.take(320) + if (event.content.length > 320) "\n…" else ""
            Text(
                show,
                fontSize = 11.sp,
                fontFamily = if (event.role == "tool" || event.role == "observation")
                    FontFamily.Monospace else FontFamily.Default
            )
        }
    }
}

private fun formatDate(ts: Long): String =
    if (ts <= 0) "—" else SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(ts))
