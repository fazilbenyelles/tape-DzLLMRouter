package dz.llmrouter.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dz.llmrouter.data.DefaultModels
import dz.llmrouter.data.DefaultProviders
import dz.llmrouter.data.Provider
import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.router.FailoverEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ChatMsg(
    val role: String,
    val text: String,
    val meta: String? = null
)

private enum class AppScreen {
    CHAT,
    KEYS,
    PROVIDERS,
    PROVIDER_FORM,
    MODELS,
    SERVER_LOGS
}

@Composable
fun ChatScreen(repo: ProviderRepository, engine: FailoverEngine) {
    DzApp(repo = repo, engine = engine)
}

@Composable
fun DzApp(repo: ProviderRepository, engine: FailoverEngine) {
    var screen by remember { mutableStateOf(AppScreen.CHAT) }
    var selectedProvider by remember { mutableStateOf<Provider?>(null) }
    var refreshTick by remember { mutableStateOf(0) }
    var selectedModelId by remember { mutableStateOf(repo.getSelectedModelId()) }
    var menuExpanded by remember { mutableStateOf(false) }

    val configuredCount = remember(refreshTick) { repo.listConfiguredKeyedProviders().size }

    when (screen) {
        AppScreen.CHAT -> {
            MainChatView(
                repo = repo,
                engine = engine,
                selectedModelId = selectedModelId,
                configuredCount = configuredCount,
                menuExpanded = menuExpanded,
                onMenuExpandedChange = { menuExpanded = it },
                onSelectModel = { id ->
                    selectedModelId = id
                    repo.setSelectedModelId(id)
                },
                onOpenModels = { screen = AppScreen.MODELS },
                onOpenKeys = { screen = AppScreen.KEYS },
                onOpenServerLogs = { screen = AppScreen.SERVER_LOGS }
            )
        }

        AppScreen.MODELS -> {
            ModelPickerScreen(
                selectedModelId = selectedModelId,
                onSelect = { id ->
                    selectedModelId = id
                    repo.setSelectedModelId(id)
                    screen = AppScreen.CHAT
                },
                onClose = { screen = AppScreen.CHAT }
            )
        }

        AppScreen.KEYS -> {
            KeysScreen(
                repo = repo,
                engine = engine,
                refreshTick = refreshTick,
                onRefresh = { refreshTick++ },
                onAddKey = { screen = AppScreen.PROVIDERS },
                onBack = { screen = AppScreen.CHAT }
            )
        }

        AppScreen.PROVIDERS -> {
            ProvidersListScreen(
                repo = repo,
                refreshTick = refreshTick,
                onSelectProvider = { p ->
                    selectedProvider = p
                    screen = AppScreen.PROVIDER_FORM
                },
                onClose = { screen = AppScreen.KEYS }
            )
        }

        AppScreen.PROVIDER_FORM -> {
            val p = selectedProvider
            if (p == null) {
                screen = AppScreen.PROVIDERS
            } else {
                ProviderKeyFormScreen(
                    provider = p,
                    repo = repo,
                    onSaved = {
                        refreshTick++
                        screen = AppScreen.KEYS
                    },
                    onBack = { screen = AppScreen.PROVIDERS }
                )
            }
        }

        AppScreen.SERVER_LOGS -> {
            ServerAndLogsScreen(
                repo = repo,
                refreshTick = refreshTick,
                configuredCount = configuredCount,
                onClearLogs = {
                    repo.clearLogs()
                    refreshTick++
                },
                onBack = { screen = AppScreen.CHAT }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainChatView(
    repo: ProviderRepository,
    engine: FailoverEngine,
    selectedModelId: String,
    configuredCount: Int,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onSelectModel: (String) -> Unit,
    onOpenModels: () -> Unit,
    onOpenKeys: () -> Unit,
    onOpenServerLogs: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf(listOf<ChatMsg>()) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val selectedLabel = remember(selectedModelId) {
        if (selectedModelId == "auto") "Auto"
        else DefaultModels.find(selectedModelId)?.displayName ?: "Auto"
    }

    fun sendMessage(text: String) {
        val q = text.trim()
        if (q.isEmpty() || loading) return
        input = ""
        messages = messages + ChatMsg("user", q)
        loading = true
        scope.launch {
            val history = messages.map { it.role to it.text }
            val res = withContext(Dispatchers.IO) {
                engine.ask(history, selectedModelId)
            }
            loading = false
            if (res.error != null) {
                messages = messages + ChatMsg(
                    role = "assistant",
                    text = "Erreur : ${res.error}",
                    meta = "Échec de bascule"
                )
            } else {
                messages = messages + ChatMsg(
                    role = "assistant",
                    text = res.answer,
                    meta = "${res.providerName} · ${res.modelName} · ${res.latencyMs} ms"
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { onMenuExpandedChange(true) }) {
                Icon(Icons.Default.Menu, contentDescription = "Menu", tint = Color(0xFF111827))
            }
            Spacer(Modifier.width(4.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xFFF3F4F6),
                modifier = Modifier.clickable { onOpenModels() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF10B981))
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = selectedLabel,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 130.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (menuExpanded) {
            ModalBottomSheet(onDismissRequest = { onMenuExpandedChange(false) }) {
                Column(Modifier.padding(16.dp)) {
                    Text("FazilBnLLMAPI", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Spacer(Modifier.height(12.dp))
                    MenuRow("Discussion", "Chat avec routage automatique") {
                        onMenuExpandedChange(false)
                    }
                    MenuRow("Clés ($configuredCount)", "Google AI Studio, Groq, Pollinations, OVH, etc.") {
                        onMenuExpandedChange(false)
                        onOpenKeys()
                    }
                    MenuRow("Choisir un modèle", "Modèles gratuits et bascule") {
                        onMenuExpandedChange(false)
                        onOpenModels()
                    }
                    MenuRow("Serveur API local & Journal", "127.0.0.1:3001 · 10.1B tokens/mois") {
                        onMenuExpandedChange(false)
                        onOpenServerLogs()
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        if (messages.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(18.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProviderLogoBox("O", 0xFF111827)
                    ProviderLogoBox("∞", 0xFF2563EB)
                    ProviderLogoBox("✦", 0xFF6366F1)
                    ProviderLogoBox("G", 0xFF4285F4)
                    ProviderLogoBox("M", 0xFFEA580C)
                }

                Spacer(Modifier.height(24.dp))

                Text(
                    text = "Qu'avez-vous en tête ?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    color = Color(0xFF111827)
                )

                Spacer(Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Transparent,
                    modifier = Modifier.clickable { onOpenModels() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF10B981))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${DefaultModels.list.size} modèles gratuits prêts  >",
                            fontSize = 14.sp,
                            color = Color(0xFF4B5563)
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                Text(
                    text = "Auto trouve le bon modèle pour votre question.",
                    fontSize = 14.sp,
                    color = Color(0xFF6B7280)
                )

                Spacer(Modifier.height(24.dp))

                SuggestionRow(Icons.Default.Edit, "Écrire un e-mail") {
                    input = "Écris un e-mail professionnel pour "
                }
                HorizontalDivider(color = Color(0xFFF3F4F6))
                SuggestionRow(Icons.Default.Code, "Expliquez du code") {
                    input = "Explique ce code simplement : "
                }
                HorizontalDivider(color = Color(0xFFF3F4F6))
                SuggestionRow(Icons.Default.Explore, "Planifier un week-end") {
                    input = "Planifie un week-end à Alger avec un budget raisonnable."
                }
                HorizontalDivider(color = Color(0xFFF3F4F6))

                Spacer(Modifier.height(20.dp))

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFF3F4F6),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenKeys() }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, tint = Color(0xFF111827))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Clés API & offres gratuites anonymes",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Text(
                                "Pollinations, Kilo, Ovh, Aihorde fonctionnent sans clé.",
                                fontSize = 12.sp,
                                color = Color(0xFF6B7280)
                            )
                        }
                        Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = Color(0xFF6B7280))
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item { Spacer(Modifier.height(4.dp)) }
                items(messages) { msg ->
                    val isUser = msg.role == "user"
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isUser) Color(0xFF4F46E5) else Color(0xFFF3F4F6)
                        ) {
                            Text(
                                text = msg.text,
                                color = if (isUser) Color.White else Color(0xFF111827),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                fontSize = 15.sp
                            )
                        }
                        if (!isUser && msg.meta != null) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = msg.meta,
                                fontSize = 11.sp,
                                color = Color(0xFF6B7280),
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        }
                    }
                }
                if (loading) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Recherche du meilleur modèle disponible...", fontSize = 13.sp, color = Color(0xFF6B7280))
                        }
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color(0xFFF3F4F6),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (messages.isNotEmpty()) messages = emptyList()
                            else onOpenKeys()
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Nouveau", tint = Color(0xFF374151))
                    }
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text("Message...", color = Color(0xFF6B7280)) },
                        modifier = Modifier.weight(1f),
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent
                        )
                    )
                    IconButton(onClick = { sendMessage(input) }) {
                        Icon(Icons.Default.Mic, contentDescription = "Micro", tint = Color(0xFF374151))
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { sendMessage(input) },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (input.isNotBlank()) Color(0xFF4F46E5) else Color(0xFFE5E7EB))
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Envoyer",
                    tint = if (input.isNotBlank()) Color.White else Color(0xFF9CA3AF)
                )
            }
        }
    }
}

@Composable
private fun KeysScreen(
    repo: ProviderRepository,
    engine: FailoverEngine,
    refreshTick: Int,
    onRefresh: () -> Unit,
    onAddKey: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }

    val configured = remember(refreshTick) {
        repo.listConfiguredKeyedProviders().mapNotNull { DefaultProviders.find(it) }
    }
    val keyless = remember { DefaultProviders.list.filter { !it.requiresKey } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.Menu, contentDescription = "Menu")
            }
            Text("Clés", fontWeight = FontWeight.Bold, fontSize = 26.sp, modifier = Modifier.weight(1f))
            Button(
                onClick = onAddKey,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF111827),
                    contentColor = Color.White
                )
            ) {
                Text("+ Ajouter une clé", fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = {
                    clipboard.setText(AnnotatedString(repo.exportConfig()))
                    Toast.makeText(context, "Configuration copiée dans le presse-papiers", Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(50)
            ) {
                Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Exporter")
            }
            OutlinedButton(
                onClick = {
                    importText = ""
                    showImportDialog = true
                },
                shape = RoundedCornerShape(50)
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Importer")
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(Modifier.weight(1f)) {
            items(configured) { p ->
                val label = repo.getLabel(p.id)?.takeIf { it.isNotBlank() } ?: "${p.name} key"
                val key = repo.getKey(p.id)
                val masked = repo.maskKey(key)
                val status = repo.getTestStatus(p.id)
                val tested = repo.getTestedAt(p.id)
                val enabled = repo.isProviderEnabled(p.id)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(p.badge, color = Color(p.color), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                            if (status.isNotBlank()) {
                                Text(
                                    text = status,
                                    color = if (status == "SAINE") Color(0xFF10B981) else Color(0xFFDC2626),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Text(
                            "${p.id} · $masked" + if (tested.isNotBlank()) " · testée $tested" else "",
                            fontSize = 13.sp,
                            color = Color(0xFF6B7280)
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) { engine.testProvider(p.id) }
                                    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                                    repo.setTestResult(p.id, res.isSuccess, time)
                                    onRefresh()
                                }
                            }) {
                                Text("Tester", color = Color(0xFF10B981))
                            }
                            TextButton(onClick = {
                                repo.removeKey(p.id)
                                onRefresh()
                            }) {
                                Text("Supprimer", color = Color(0xFFDC2626))
                            }
                            Spacer(Modifier.weight(1f))
                            Switch(
                                checked = enabled,
                                onCheckedChange = {
                                    repo.setProviderEnabled(p.id, it)
                                    onRefresh()
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = Color(0xFF10B981)
                                )
                            )
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFFF3F4F6))
            }

            item {
                Spacer(Modifier.height(14.dp))
                Text(
                    "TOUJOURS DISPONIBLE (SANS CLÉ)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF6B7280)
                )
                Spacer(Modifier.height(6.dp))
            }

            items(keyless) { p ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(p.badge, color = Color(p.color), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(p.name, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text(
                        "OFFRE GRATUITE ANONYME",
                        color = Color(0xFF10B981),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                HorizontalDivider(color = Color(0xFFF3F4F6))
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Importer la configuration") },
            text = {
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    placeholder = { Text("Collez ici le JSON exporté") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 8
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val ok = repo.importConfig(importText)
                    Toast.makeText(
                        context,
                        if (ok) "Configuration importée" else "JSON invalide",
                        Toast.LENGTH_SHORT
                    ).show()
                    showImportDialog = false
                    if (ok) onRefresh()
                }) { Text("Importer") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Annuler") }
            }
        )
    }
}

@Composable
private fun ProviderLogoBox(letter: String, color: Long) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
        modifier = Modifier.size(50.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = letter,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = Color(color)
            )
        }
    }
}

@Composable
private fun SuggestionRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color(0xFF374151), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            fontSize = 16.sp,
            color = Color(0xFF111827)
        )
        Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = Color(0xFF6B7280))
    }
}

@Composable
private fun MenuRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text(subtitle, fontSize = 13.sp, color = Color(0xFF6B7280))
        }
        Icon(Icons.Default.KeyboardArrowRight, contentDescription = null)
    }
}

@Composable
private fun ModelPickerScreen(
    selectedModelId: String,
    onSelect: (String) -> Unit,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        if (query.isBlank()) DefaultModels.list
        else DefaultModels.list.filter {
            it.displayName.contains(query, true) ||
                it.providerLabel.contains(query, true) ||
                it.tier.contains(query, true) ||
                it.capabilities.any { c -> c.contains(query, true) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Choisir un modèle",
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Fermer")
            }
        }
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Rechercher des modèles...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFF9FAFB), RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp)
        )

        Spacer(Modifier.height(10.dp))

        LazyColumn(Modifier.weight(1f)) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect("auto") }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFF3F4F6)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, tint = Color(0xFF10B981))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Auto", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            "Le modèle gratuit le plus intelligent avec du quota, avec bascule",
                            fontSize = 13.sp,
                            color = Color(0xFF6B7280)
                        )
                    }
                    if (selectedModelId == "auto") {
                        Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF111827))
                    }
                }
                HorizontalDivider(color = Color(0xFFF3F4F6))
            }

            items(filtered) { model ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(model.id) }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val providerColor = DefaultProviders.find(model.providerId)?.color ?: 0xFF6B7280
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFF3F4F6)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = model.providerLabel.take(1).uppercase(),
                            fontWeight = FontWeight.Bold,
                            color = Color(providerColor)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            model.displayName,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val tags = buildList {
                            add(model.providerLabel)
                            add(model.tier)
                            addAll(model.capabilities)
                        }.joinToString(" · ")
                        Text(tags, fontSize = 12.sp, color = Color(0xFF6B7280))
                    }
                    if (selectedModelId == model.id) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF111827))
                    }
                }
                HorizontalDivider(color = Color(0xFFF3F4F6))
            }
        }
    }
}

@Composable
private fun ProvidersListScreen(
    repo: ProviderRepository,
    refreshTick: Int,
    onSelectProvider: (Provider) -> Unit,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, refreshTick) {
        if (query.isBlank()) DefaultProviders.list
        else DefaultProviders.list.filter {
            it.name.contains(query, true) || it.description.contains(query, true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(horizontal
