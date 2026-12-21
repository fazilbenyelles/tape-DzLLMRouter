package dz.llmrouter.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dz.llmrouter.agent.ToolLibrary
import dz.llmrouter.agent.ToolSpec

private val ForgeBg = Color(0xFFFAF9F5)
private val ForgeSurface = Color(0xFFFFFFFF)
private val ForgeBorder = Color(0xFFE6E2D8)
private val ForgeAccent = Color(0xFFD97757)
private val ForgeText = Color(0xFF1F1E1D)
private val ForgeMuted = Color(0xFF6F6B63)
private val ForgeSuccess = Color(0xFF2E7D32)

@Composable
fun ForgePanel(toolLib: ToolLibrary, onBack: () -> Unit) {
    var tick by remember { mutableStateOf(0) }
    var showDialog by remember { mutableStateOf(false) }
    val tools = remember(tick) { toolLib.allTools() }
    val grouped = remember(tick) { tools.groupBy { it.category } }
    val enabledCount = tools.count { it.enabled }

    Column(Modifier.fillMaxSize().background(ForgeBg)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = ForgeText) }
            Column(Modifier.weight(1f)) {
                Text("Forge", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = ForgeText)
                Text("$enabledCount/${tools.size} outils activés", fontSize = 11.sp, color = ForgeMuted)
            }
            Button(
                onClick = { showDialog = true },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ForgeText)
            ) { Text("+ Outil", fontSize = 13.sp, color = Color.White) }
        }

        LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            grouped.forEach { (category, list) ->
                item(key = "h_$category") {
                    Text(
                        category.uppercase(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = ForgeMuted,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                    )
                }
                items(list, key = { it.id }) { tool ->
                    ForgeToolRow(tool, toolLib, onToggle = { tick++ }, onDelete = { toolLib.removeCustomTool(tool.id); tick++ })
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showDialog) {
        CustomToolDialog(toolLib, onDismiss = { showDialog = false }, onAdded = { showDialog = false; tick++ })
    }
}

@Composable
private fun ForgeToolRow(tool: ToolSpec, toolLib: ToolLibrary, onToggle: () -> Unit, onDelete: () -> Unit) {
    val enabled = if (tool.builtin) toolLib.isToolEnabled(tool.id) else tool.enabled
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ForgeSurface,
        border = BorderStroke(1.dp, ForgeBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (tool.category) {
                    "Fichiers" -> Icons.Default.Description
                    "Snapshots" -> Icons.Default.Restore
                    "Tests" -> Icons.Default.BugReport
                    "Web" -> Icons.Default.Public
                    "Utilitaires" -> Icons.Default.Build
                    "Médias" -> Icons.Default.Image
                    "Système" -> Icons.Default.Settings
                    else -> Icons.Default.Extension
                },
                null, tint = ForgeAccent, modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(tool.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ForgeText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tool.description, fontSize = 11.sp, color = ForgeMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!tool.builtin) {
                    Text("HTTP ${tool.httpMethod} ${tool.httpUrl.take(40)}", fontSize = 10.sp, color = ForgeAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!tool.builtin) {
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, "Supprimer", tint = Color(0xFFDC2626), modifier = Modifier.size(18.dp))
                }
            }
            Switch(
                checked = enabled,
                onCheckedChange = { newValue ->
                    if (tool.builtin) toolLib.setToolEnabled(tool.id, newValue)
                    onToggle()
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = ForgeSuccess
                )
            )
        }
    }
}

@Composable
private fun CustomToolDialog(toolLib: ToolLibrary, onDismiss: () -> Unit, onAdded: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("POST") }
    var headersText by remember { mutableStateOf("") }
    var paramsHint by remember { mutableStateOf("""{"city":"Alger"}""") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nouvel outil HTTP") },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Nom (ex: Ma météo)", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = description, onValueChange = { description = it },
                    label = { Text("Description pour l'agent", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth(), maxLines = 2
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Méthode:", fontSize = 12.sp, color = ForgeMuted)
                    Spacer(Modifier.width(8.dp))
                    listOf("POST", "GET", "PUT").forEach { m ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (method == m) ForgeAccent else ForgeBorder,
                            modifier = Modifier.padding(2.dp).clickable { method = m }
                        ) {
                            Text(m, fontSize = 11.sp, color = if (method == m) Color.White else ForgeText, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text("URL HTTP(S)", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = headersText, onValueChange = { headersText = it },
                    label = { Text("Headers (clé=valeur, une par ligne)", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth(), maxLines = 3
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = paramsHint, onValueChange = { paramsHint = it },
                    label = { Text("Exemple d'arguments (indice)", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth(), maxLines = 2
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && url.isNotBlank(),
                onClick = {
                    val headers = headersText.lines().mapNotNull { line ->
                        val idx = line.indexOf('=')
                        if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
                    }.toMap()
                    toolLib.addCustomTool(
                        ToolSpec(
                            id = "",
                            name = name.trim(),
                            category = "Personnalisé",
                            description = description.trim().ifBlank { "Outil HTTP personnalisé" },
                            paramsHint = paramsHint.trim(),
                            builtin = false,
                            httpMethod = method,
                            httpUrl = url.trim(),
                            httpHeaders = headers,
                            enabled = true
                        )
                    )
                    Toast.makeText(context, "Outil ajouté", Toast.LENGTH_SHORT).show()
                    onAdded()
                }
            ) { Text("Ajouter") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}
