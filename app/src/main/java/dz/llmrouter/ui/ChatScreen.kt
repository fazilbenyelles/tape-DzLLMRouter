package dz.llmrouter.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.router.FailoverEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatMsg(val role: String, val text: String)

@Composable
fun ChatScreen(repo: ProviderRepository, engine: FailoverEngine) {
    var input by remember { mutableStateOf("") }
    var msgs by remember { mutableStateOf(listOf<ChatMsg>()) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("DzLLMRouter — Auto", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text("${repo.listConfiguredProviders().size} fournisseurs configurés")
        Spacer(Modifier.height(8.dp))

        LazyColumn(Modifier.weight(1f)) {
            items(msgs) { m ->
                Text(if (m.role == "user") "Vous: ${m.text}" else "IA: ${m.text}")
                Spacer(Modifier.height(6.dp))
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message...") }
            )
            Button(onClick = {
                val q = input.trim()
                if (q.isEmpty()) return@Button
                input = ""
                msgs = msgs + ChatMsg("user", q)
                scope.launch {
                    val history = msgs.map { it.role to it.text }
                    val res = withContext(Dispatchers.IO) { engine.ask(history) }
                    val answer = if (res.error != null) "Erreur: ${res.error}" else res.answer
                    msgs = msgs + ChatMsg("assistant", answer)
                }
            }) { Text("Envoyer") }
        }
    }
}
