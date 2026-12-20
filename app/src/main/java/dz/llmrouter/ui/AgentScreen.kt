package dz.llmrouter.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dz.llmrouter.agent.AgentEngine
import dz.llmrouter.agent.AgentStep
import dz.llmrouter.agent.TermuxBridge
import dz.llmrouter.agent.ToolExecutor
import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.router.FailoverEngine
import kotlinx.coroutines.launch

@Composable
fun AgentScreen(repo: ProviderRepository, engine: FailoverEngine) {
    val context = LocalContext.current
    val termux = remember { TermuxBridge(context) }
    val tools = remember { ToolExecutor(context, termux) }
    val agent = remember { AgentEngine(repo, engine, tools) }

    var termuxOk by remember { mutableStateOf(termux.isTermuxInstalled()) }
    var storageOk by remember { mutableStateOf(termux.canWriteWorkspace()) }
    var goal by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    val steps = remember { mutableStateListOf<AgentStep>() }
    var workspaceFiles by remember { mutableStateOf(tools.workspace.list()?.toList() ?: emptyList()) }
    val scope = rememberCoroutineScope()
    val selectedModel = remember { repo.getSelectedModelId() }

    fun refreshStatus() {
        termuxOk = termux.isTermuxInstalled()
        storageOk = termux.canWriteWorkspace()
        workspaceFiles = tools.workspace.list()?.toList() ?: emptyList()
    }

    fun openTermux() {
        val intent = context.packageManager.getLaunchIntentForPackage("com.termux")
        if (intent != null) context.startActivity(intent)
        else {
            val market = Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/"))
            context.startActivity(market)
        }
    }

    fun openStorageSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            try { context.startActivity(intent) } catch (_: Exception) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            context.startActivity(intent)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(12.dp)
    ) {
        Text("Agent autonome", fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text(
            "Modèle: ${if (selectedModel == "auto") "Auto" else selectedModel} · Workspace: /sdcard/FazilAgent",
            fontSize = 11.sp,
            color = Color(0xFF6B7280)
        )

        Spacer(Modifier.height(10.dp))

        // --- Status Card ---
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFF9FAFB))
        ) {
            Column(Modifier.padding(12.dp)) {
                StatusRow(
                    ok = termuxOk,
                    text = if (termuxOk) "Termux installé" else "Termux absent (installez depuis F-Droid)",
                    actionLabel = if (termuxOk) "Ouvrir" else "Installer",
                    onAction = { openTermux() }
                )
                Spacer(Modifier.height(8.dp))
                StatusRow(
                    ok = storageOk,
                    text = if (storageOk) "Stockage autorisé" else "Stockage bloqué",
                    actionLabel = if (storageOk) "" else "Autoriser",
                    onAction = { openStorageSettings() }
                )
                Spacer(Modifier.height(8.dp))
                StatusRow(
                    ok = workspaceFiles.isNotEmpty(),
                    text = "${workspaceFiles.size} fichiers dans le workspace",
                    actionLabel = "Rafraîchir",
                    onAction = { refreshStatus() }
                )
            }
        }

        if (!termuxOk || !storageOk) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFFEF3C7),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        "Avant de lancer l'agent:",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color(0xFF92400E)
                    )
                    Text(
                        "1) Installer Termux (F-Droid)\n2) Termux → Paramètres → Préférences → activer \"Allow external apps\"\n3) Autoriser le stockage complet pour FazilBnLLMAPI",
                        fontSize = 12.sp,
                        color = Color(0xFF78350F)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // --- Timeline ---
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (steps.isEmpty()) {
                item {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Exemples d'objectifs:",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = Color(0xFF111827)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "• Crée un jeu Snake complet en HTML5 avec score et restart\n• Crée une calculatrice Python testée\n• Crée un jeu Pong à 2 joueurs en Canvas\n• Crée un convertisseur de devises web avec fetch API\n• Crée un jeu Memory (paires d'images) en HTML/CSS/JS",
                            fontSize = 12.sp,
                            color = Color(0xFF6B7280)
                        )
                    }
                }
            }
            items(steps) { step ->
                val bg = when (step.role) {
                    "system" -> Color(0xFFEEF2FF)
                    "assistant" -> Color(0xFFF3F4F6)
                    "tool" -> Color(0xFFFFF7ED)
                    "observation" -> Color(0xFFECFDF5)
                    "error" -> Color(0xFFFEF2F2)
                    else -> Color(0xFFF9FAFB)
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = bg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(step.title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        if (!step.meta.isNullOrBlank()) {
                            Text(step.meta, fontSize = 10.sp, color = Color(0xFF6B7280))
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = step.content.take(1500) + if (step.content.length > 1500) "\n… (tronqué)" else "",
                            fontSize = 11.sp,
                            fontFamily = if (step.role == "tool" || step.role == "observation")
                                FontFamily.Monospace else FontFamily.Default
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // --- Goal input ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = goal,
                onValueChange = { goal = it },
                placeholder = { Text("Ex: Crée un jeu Snake complet en HTML5", fontSize = 13.sp) },
                modifier = Modifier.weight(1f),
                maxLines = 3,
                enabled = !running
            )
            Spacer(Modifier.width(8.dp))
            Button(
                enabled = !running && goal.isNotBlank() && termuxOk && storageOk,
                onClick = {
                    val currentGoal = goal.trim()
                    goal = ""
                    steps.clear()
                    running = true
                    scope.launch {
                        try {
                            val finalAnswer = agent.runTask(currentGoal, selectedModel) { step ->
                                steps.add(step)
                            }
                            steps.add(AgentStep("final", "Terminé", finalAnswer))
                            refreshStatus()
                        } catch (e: Exception) {
                            steps.add(AgentStep("error", "Exception", e.message ?: "inconnue"))
                        } finally {
                            running = false
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5))
            ) {
                if (running) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                } else {
                    Text("Lancer")
                }
            }
        }

        if (running) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun StatusRow(ok: Boolean, text: String, actionLabel: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (ok) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = null,
            tint = if (ok) Color(0xFF10B981) else Color(0xFFF59E0B),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        if (actionLabel.isNotBlank()) {
            TextButton(onClick = onAction) {
                Text(actionLabel, fontSize = 12.sp)
            }
        }
    }
}
