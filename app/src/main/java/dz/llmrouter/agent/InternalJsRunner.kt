package dz.llmrouter.agent

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.resume

class InternalJsRunner(private val context: Context) {

    suspend fun validateJsSyntax(code: String): String = withContext(Dispatchers.Main) {
        createWebViewAndRun { webView, resume ->
            val quoted = JSONObject.quote(code)
            val js = """
                (function(){
                  try {
                    new Function($quoted);
                    return 'JS_OK';
                  } catch (e) {
                    return 'JS_KO: ' + (e.name || 'Error') + ': ' + (e.message || 'syntax error');
                  }
                })();
            """.trimIndent()
            webView.evaluateJavascript(js) { value ->
                val clean = value?.trim()?.removeSurrounding("\"") ?: "JS_KO: no result"
                resume(clean)
            }
        }
    }

    suspend fun runHtmlRuntimeCheck(html: String, waitMs: Long = 900): String = withContext(Dispatchers.Main) {
        val hook = """
            <script>
            window.__fazilErrors = [];
            window.addEventListener('error', function(e){
              window.__fazilErrors.push('ERREUR: ' + (e.message || e.error || 'unknown') + ' @' + (e.lineno || 0));
            });
            window.addEventListener('unhandledrejection', function(e){
              window.__fazilErrors.push('PROMESSE_REJETEE: ' + (e.reason || 'unknown'));
            });
            (function(){
              var oldErr = console.error;
              console.error = function(){
                var msg = Array.prototype.slice.call(arguments).join(' ');
                window.__fazilErrors.push('CONSOLE_ERROR: ' + msg);
                oldErr.apply(console, arguments);
              };
            })();
            </script>
        """.trimIndent()
        val fullHtml = hook + html

        val errors = withContext(Dispatchers.Main) {
            createWebViewAndRun { webView, _ ->
                webView.loadDataWithBaseURL("https://local.app/", fullHtml, "text/html", "utf-8", null)
                Handler(Looper.getMainLooper()).postDelayed({
                    webView.evaluateJavascript("JSON.stringify(window.__fazilErrors || [])") { value ->
                        // resume via callback impossible ici directement, on gère avec delay ci-dessous
                    }
                }, waitMs)
                // On attend puis on interroge via un second mécanisme simple
                suspendCancellableCoroutine<String> { cont ->
                    Handler(Looper.getMainLooper()).postDelayed({
                        webView.evaluateJavascript("JSON.stringify(window.__fazilErrors || [])") { value ->
                            if (cont.isActive) cont.resume(value ?: "[]")
                        }
                    }, waitMs + 100)
                }
            }
        }

        val clean = errors.removeSurrounding("\"").replace("\\\"", "\"")
        if (clean == "[]" || clean.isBlank()) {
            "HTML_RUNTIME_OK: aucune erreur JS détectée"
        } else {
            "HTML_RUNTIME_ERRORS: $clean"
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun <T> createWebViewAndRun(
        block: (WebView, (T) -> Unit) -> Unit
    ): T = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val web = WebView(context)
            web.settings.javaScriptEnabled = true
            web.settings.domStorageEnabled = true
            web.settings.allowFileAccess = true
            web.settings.allowContentAccess = true
            web.webViewClient = WebViewClient()
            var done = false
            fun finish(result: T) {
                if (!done) {
                    done = true
                    try { web.stopLoading() } catch (_: Exception) {}
                    try { web.loadUrl("about:blank") } catch (_: Exception) {}
                    try { web.destroy() } catch (_: Exception) {}
                    if (cont.isActive) cont.resume(result)
                }
            }
            try {
                block(web) { res ->
                    @Suppress("UNCHECKED_CAST")
                    finish(res as T)
                }
            } catch (e: Exception) {
                @Suppress("UNCHECKED_CAST")
                finish(("ERREUR interne JS: ${e.message}") as T)
            }
        }
    }
}
