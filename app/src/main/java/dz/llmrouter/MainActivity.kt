package dz.llmrouter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import dz.llmrouter.data.ProviderRepository
import dz.llmrouter.router.FailoverEngine
import dz.llmrouter.router.LocalApiServer
import dz.llmrouter.ui.DzApp

class MainActivity : ComponentActivity() {
    private var server: LocalApiServer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                    DzApp(repo = repo, engine = engine)
                }
            }
        }
    }

    override fun onDestroy() {
        server?.stop()
        super.onDestroy()
    }
}
