package dz.llmrouter.agent

import android.content.Context
import java.io.File

class LocalWorkspace(context: Context) {
    val root: File = (context.getExternalFilesDir(null) ?: context.filesDir)
        .resolve("FazilAgent")
        .apply { mkdirs() }

    val importsDir: File = File(root, "imports").apply { mkdirs() }
    val snapshotsDir: File = File(root, ".snapshots").apply { mkdirs() }

    fun isReady(): Boolean {
        return try {
            val test = File(root, ".ok")
            test.writeText("ok")
            val res = test.readText() == "ok"
            test.delete()
            res
        } catch (_: Exception) { false }
    }

    fun countFiles(): Int {
        return root.walkTopDown()
            .filter { it.isFile && !it.relativeTo(root).path.startsWith(".snapshots") }
            .count()
    }
}
