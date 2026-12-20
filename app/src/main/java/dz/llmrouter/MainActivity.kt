package dz.llmrouter

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.router.FailoverEngine
import dz.llmrouter.router.LocalApiServer
import dz.llmrouter.ui.AgentScreen
import dz.llmrouter.ui.DzApp
import java.io.File

class MainActivity : ComponentActivity() {
    private var server: LocalApiServer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestPermissions()
        handleIncomingFiles(intent)

        val repo = ProviderRepository(applicationContext)
        val engine = FailoverEngine(repo)
        val srv = LocalApiServer(3001, engine)
        try { srv.start() } catch (_: Exception) {}
        server = srv

        setContent {
            MaterialTheme {
                Surface {
                    var tab by remember { mutableStateOf(0) }
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f)) {
                            if (tab == 0) DzApp(repo = repo, engine = engine)
                            else AgentScreen(repo = repo, engine = engine)
                        }
                        NavigationBar {
                            NavigationBarItem(
                                selected = tab == 0,
                                onClick = { tab = 0 },
                                icon = { Icon(Icons.Default.Chat, contentDescription = "Chat") },
                                label = { Text("Chat") }
                            )
                            NavigationBarItem(
                                selected = tab == 1,
                                onClick = { tab = 1 },
                                icon = { Icon(Icons.Default.Build, contentDescription = "Agent") },
                                label = { Text("Agent") }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingFiles(intent)
    }

    private fun handleIncomingFiles(intent: Intent?) {
        if (intent == null) return
        val uris = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                          else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
                if (uri != null) uris.add(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                           else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                if (list != null) uris.addAll(list)
            }
        }
        if (uris.isEmpty()) return
        val importsDir = File("/sdcard/FazilAgent/imports").apply { mkdirs() }
        val names = mutableListOf<String>()
        for (u in uris) {
            val n = FileImportUtil.copyUriToImports(this, u, importsDir)
            if (n != null) names.add(n)
        }
        if (names.isNotEmpty()) {
            val prefs = getSharedPreferences("agent_ui", Context.MODE_PRIVATE)
            val prev = prefs.getString("pending_imports", "") ?: ""
            val newVal = (prev.split("|").filter { it.isNotBlank() } + names).joinToString("|")
            prefs.edit().putString("pending_imports", newVal).apply()
            Toast.makeText(this, "${names.size} fichier(s) importé(s)", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestPermissions() {
        val toRequest = mutableListOf<String>()
        val termuxPerm = "com.termux.permission.RUN_COMMAND"
        if (ContextCompat.checkSelfPermission(this, termuxPerm) != PackageManager.PERMISSION_GRANTED) toRequest.add(termuxPerm)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
                toRequest.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
                toRequest.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        if (toRequest.isNotEmpty()) ActivityCompat.requestPermissions(this, toRequest.toTypedArray(), 1001)
    }

    override fun onDestroy() {
        server?.stop()
        super.onDestroy()
    }
}
