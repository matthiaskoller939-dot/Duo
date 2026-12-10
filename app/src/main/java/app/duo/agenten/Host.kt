package app.duo.agenten

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel

/** Der neue Agenten-Bereich innerhalb von Duo. Läuft als Vollbild über der Duo-Oberfläche. */
@Composable
fun AgentenHost(onClose: () -> Unit) {
    val vm: Vm = viewModel()
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val p = pending
        pending = null
        if (ok) p?.invoke() else vm.error = "Ohne Mikrofon-Erlaubnis geht die Sprache nicht. Schreiben funktioniert weiter."
    }
    val ensureMic: (() -> Unit) -> Unit = { then ->
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            then()
        } else {
            pending = then
            perm.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    DisposableEffect(Unit) { onDispose { vm.stopAll() } }
    Box(Modifier.fillMaxSize().background(Color(0xFF07090F))) { AgentenApp(vm, ensureMic, onClose) }
}
