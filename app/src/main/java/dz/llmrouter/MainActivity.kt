package dz.llmrouter

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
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

class MainActivity : ComponentActivity() {
    private var server: LocalApiServer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestPermissions()

        val repo = ProviderRepository(applicationContext)
        val engine = FailoverEngine(repo)
        val srv = LocalApiServer(3001, engine)
        try {
            srv.start()
        } catch (_: Exception) {
        }
        server = srv

        setContent {
            MaterialTheme {
                Surface {
                    var tab by remember { mutableStateOf(0) }
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f)) {
                            if (tab == 0) {
                                DzApp(repo = repo, engine = engine)
                            } else {
                                AgentScreen(repo = repo, engine = engine)
                            }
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

    private fun requestPermissions() {
        val toRequest = mutableListOf<String>()

        // Permission Termux RUN_COMMAND
        val termuxPerm = "com.termux.permission.RUN_COMMAND"
        if (ContextCompat.checkSelfPermission(this, termuxPerm) != PackageManager.PERMISSION_GRANTED) {
            toRequest.add(termuxPerm)
        }

        // Stockage Android < 13
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                toRequest.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                toRequest.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }

        if (toRequest.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, toRequest.toTypedArray(), 1001)
        }
    }

    override fun onDestroy() {
        server?.stop()
        super.onDestroy()
    }
}
