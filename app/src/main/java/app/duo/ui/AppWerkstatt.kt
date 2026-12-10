package app.duo.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.DuoViewModel
import app.duo.data.AppPreview
import java.io.File

private fun safeName(n: String) = n.filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }.trim().ifBlank { "App" }

private fun shareFile(ctx: Context, f: File, mime: String, title: String) {
    runCatching {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Vorschau der App im Handy-Rahmen, so wie sie auf einem Handy aussieht. Läuft offline und ohne Netz-Zugriff. */
@Composable
fun AppPreviewDialog(vm: DuoViewModel, p: AppPreview) {
    val ctx = LocalContext.current
    val st by vm.ui.collectAsStateWithLifecycle()
    var web by remember { mutableStateOf<WebView?>(null) }
    Dialog(onDismissRequest = { vm.closePreview() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color(0xFF0B0D12)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("📱 ${p.name}", style = MaterialTheme.typography.titleMedium, color = Color.White)
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.fillMaxHeight().aspectRatio(9f / 19f, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(30.dp)).border(5.dp, Color(0xFF2A2F3A), RoundedCornerShape(30.dp)).background(Color.White),
                ) {
                    Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().height(20.dp).background(Color(0xFF2A2F3A)), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(width = 54.dp, height = 7.dp).clip(RoundedCornerShape(50)).background(Color(0xFF0B0D12)))
                    }
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        factory = { c ->
                            WebView(c).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.blockNetworkLoads = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                                }
                                loadDataWithBaseURL("https://duo.app.local/", p.html, "text/html", "utf-8", null)
                                web = this
                            }
                        },
                    )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = {
                    val f = File(File(ctx.cacheDir, "photos").apply { mkdirs() }, safeName(p.name) + ".html")
                    runCatching { f.writeText(p.html) }.onSuccess { shareFile(ctx, f, "text/html", "App senden") }
                }) { Text("📤 Datei") }
                TextButton(onClick = {
                    val w = web ?: return@TextButton
                    if (w.width > 0 && w.height > 0) runCatching {
                        val bmp = Bitmap.createBitmap(w.width, w.height, Bitmap.Config.ARGB_8888)
                        w.draw(Canvas(bmp))
                        val f = File(File(ctx.cacheDir, "photos").apply { mkdirs() }, safeName(p.name) + ".png")
                        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        shareFile(ctx, f, "image/png", "Vorschau-Bild senden")
                    }
                }) { Text("🖼 Bild") }
                TextButton(onClick = { vm.improveApp() }) { Text("✏️ Ändern") }
                TextButton(onClick = { vm.closePreview() }) { Text("Schließen") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { vm.buildApk() }, enabled = st.apkFile == null) { Text("📦 Als echte APK bauen") }
                st.apkFile?.let { path ->
                    TextButton(onClick = { runCatching { app.duo.data.ApkBuilder.install(ctx, File(path)) } }) { Text("📲 Installieren") }
                    TextButton(onClick = { shareFile(ctx, File(path), "application/vnd.android.package-archive", "APK senden") }) { Text("📤 APK") }
                }
            }
            st.apkStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color(0xFFB8C0CC)) }
        }
    }
}

@Composable
fun AppsDialog(vm: DuoViewModel, onClose: () -> Unit) {
    val s by vm.ui.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshApps() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("🗂 Meine Apps") },
        text = {
            if (s.apps.isEmpty()) Text("Noch keine App gebaut. Beschreibe unten, was du brauchst, und tippe auf 📱 App.")
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(s.apps) { a ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("📱 ${a.name}", Modifier.weight(1f).clickable { onClose(); vm.openApp(a.id) }.padding(vertical = 10.dp))
                        TextButton(onClick = { vm.deleteApp(a.id) }) { Text("🗑") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.newAppFresh(); onClose() }) { Text("Ganz neue App") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Zu") } },
    )
}
