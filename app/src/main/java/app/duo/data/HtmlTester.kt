package app.duo.data

import android.content.Context
import android.webkit.ConsoleMessage
import android.webkit.JsResult
import android.webkit.JsPromptResult
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** Startet eine gebaute Web-App unsichtbar in einer WebView, tippt Knöpfe an und sammelt JavaScript-Fehler. */
object HtmlTester {
    suspend fun test(ctx: Context, html: String): List<String> = withContext(Dispatchers.Main) {
        val errors = LinkedHashSet<String>()
        val loaded = CompletableDeferred<Unit>()
        val web = WebView(ctx)
        try {
            web.settings.javaScriptEnabled = true
            web.settings.domStorageEnabled = true
            web.settings.blockNetworkLoads = true
            web.settings.allowFileAccess = false
            web.webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                    if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) errors += "${m.message().take(160)} (Zeile ${m.lineNumber()})"
                    return true
                }
                override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult): Boolean { result.confirm(); return true }
                override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult): Boolean { result.confirm(); return true }
                override fun onJsPrompt(view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult): Boolean { result.confirm(defaultValue ?: "1"); return true }
            }
            web.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) { loaded.complete(Unit) }
                override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest) = true
            }
            web.layout(0, 0, 1080, 2200)
            web.loadDataWithBaseURL("https://duo.app.local/", html, "text/html", "utf-8", null)
            if (withTimeoutOrNull(10_000) { loaded.await() } == null) errors += "Die Seite hat nach 10 Sekunden nicht fertig geladen."
            delay(1500)
            // Alle Knöpfe und klickbaren Elemente einmal antippen, Eingabefelder mit Testwerten füllen.
            val js = """(function(){
              try{ document.querySelectorAll('input,textarea').forEach(function(e){ if(e.type==='number'||e.type==='range') e.value=e.min||'3'; else if(e.type==='checkbox'||e.type==='radio') e.checked=true; else e.value='Test'; e.dispatchEvent(new Event('input',{bubbles:true})); e.dispatchEvent(new Event('change',{bubbles:true})); }); }catch(x){console.error('Eingabe-Fehler: '+x.message)}
              var els=document.querySelectorAll('button,[onclick],a,select,.card,.btn');
              for(var i=0;i<Math.min(els.length,25);i++){ try{ els[i].click(); }catch(x){ console.error('Klick-Fehler: '+x.message) } }
              return (document.body&&document.body.innerText||'').trim().length + (document.querySelector('canvas')?1000:0); })()"""
            val len = suspendCoroutine<String?> { cont -> web.evaluateJavascript(js) { cont.resume(it) } }
            delay(1200)
            if ((len?.trim('"')?.toIntOrNull() ?: 1) == 0) errors += "Die Seite ist leer, es wird nichts angezeigt."
        } catch (e: Exception) {
            errors += "Testfehler: ${e.message}"
        } finally {
            runCatching { web.destroy() }
        }
        errors.toList()
    }
}
