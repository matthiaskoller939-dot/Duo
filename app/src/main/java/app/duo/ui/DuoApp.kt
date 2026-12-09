package app.duo.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Switch
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.BuildConfig
import app.duo.DuoViewModel
import app.duo.ui.components.ChatBubble
import app.duo.ui.components.DuoButton
import app.duo.ui.components.DuoButtonStyle
import app.duo.ui.components.DuoCard
import app.duo.ui.theme.DuoTheme

@Composable
fun DuoApp(vm: DuoViewModel) {
    val s by vm.ui.collectAsStateWithLifecycle()
    var task by rememberSaveable { mutableStateOf("") }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val extras = DuoTheme.extras
    val listState = rememberLazyListState()
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && !text.isNullOrBlank()) {
            task = text
            vm.clearMessages()
            vm.start(text, keepChat = vm.prefs.voiceLoop)
        }
    }
    fun listen() {
        try {
            speech.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Was möchtest du bauen?")
            )
        } catch (e: ActivityNotFoundException) {
            vm.showError("Spracheingabe ist auf diesem Handy nicht verfügbar. Installiere die Google-App oder nutze die Tastatur.")
        }
    }

    LaunchedEffect(Unit) { vm.onAppStart() }
    LaunchedEffect(s.wantListen) { if (s.wantListen) { vm.consumeListen(); listen() } }
    LaunchedEffect(s.msgs.size, s.msgs.lastOrNull()?.text?.length) {
        if (s.msgs.isNotEmpty()) listState.scrollToItem(s.msgs.lastIndex)
    }
    LaunchedEffect(s.agreed) { if (s.agreed) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding().navigationBarsPadding().imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Titelzeile
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val icon = s.iconBitmap
            if (icon != null) Image(icon, "Duo-Icon", Modifier.size(40.dp).clip(CircleShape))
            else Box(Modifier.size(40.dp).background(extras.brandBrush, CircleShape))
            Text("Duo", style = MaterialTheme.typography.headlineMedium.copy(brush = extras.brandBrush), modifier = Modifier.weight(1f))
            TextButton(onClick = { showSettings = true }) { Text("Einstellungen", color = extras.textMuted) }
        }

        // Update-Hinweis
        s.update?.let { u ->
            DuoCard(glow = extras.agree) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Neue Version v${u.version} verfügbar", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        val p = s.updateProgress
                        if (p != null) Text("Lädt … ${(p * 100).toInt()}%", color = extras.textMuted, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (s.updateProgress == null) DuoButton("Update", onClick = vm::installUpdate)
                }
            }
        }

        // Statusleiste: Runde und Einigungs-Lampen
        if (s.round > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Runde ${s.round} von ${s.maxRounds}", color = extras.textMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Lamp(s.claudeAgree, extras.claude)
                Spacer(Modifier.width(8.dp))
                Lamp(s.geminiAgree, extras.gemini)
            }
        }

        // Chat
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (s.msgs.isEmpty()) {
                Text(
                    "Gib unten eine Aufgabe ein. Claude und Gemini legen dann von selbst los und sprechen sich ab, bis beide einverstanden sind.",
                    color = extras.textMuted, modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            } else {
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(s.msgs, key = { it.id }) { m -> ChatBubble(m.author, m.text, thinking = m.thinking, objection = m.objection) }
                    if (s.pending.isNotEmpty()) item {
                        DuoCard(glow = extras.claude, modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Vorschlag der beiden", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                s.pending.forEach { Text("• " + it.path.substringAfterLast('/'), color = extras.textMuted, style = MaterialTheme.typography.bodyMedium) }
                                if (s.publishing) Text("Sende an GitHub …", color = extras.textMuted)
                                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DuoButton("An GitHub senden", onClick = vm::publishPending, modifier = Modifier.weight(1f))
                                    DuoButton("Verwerfen", onClick = vm::discardPending, style = DuoButtonStyle.Surface, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (s.agreed) item {
                        DuoCard(glow = extras.agree, modifier = Modifier.fillMaxWidth()) {
                            Text("Beide sind sich einig!", style = MaterialTheme.typography.titleMedium, color = extras.agree)
                        }
                    }
                }
            }
        }

        s.error?.let { Text(it, color = extras.danger, style = MaterialTheme.typography.bodyMedium) }
        s.info?.let { Text(it, color = extras.agree, style = MaterialTheme.typography.bodyMedium) }

        // Eingabe / Stopp
        if (s.running) {
            DuoButton("Stopp", onClick = vm::stop, style = DuoButtonStyle.Danger, modifier = Modifier.fillMaxWidth())
        } else {
            TextField(
                value = task, onValueChange = { task = it },
                placeholder = { Text("Was möchtest du bauen?") },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DuoButton("🎤 Sprechen", onClick = { listen() }, modifier = Modifier.weight(1f))
                DuoButton("Los geht's", onClick = { vm.clearMessages(); vm.start(task, keepChat = vm.prefs.voiceLoop) }, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DuoButton("Icon entwerfen", onClick = { vm.clearMessages(); vm.startIcon() }, style = DuoButtonStyle.Surface, modifier = Modifier.weight(1f))
                DuoButton("App weiterentwickeln", onClick = { vm.clearMessages(); vm.startDev(task) }, style = DuoButtonStyle.Surface, modifier = Modifier.weight(1f))
            }
        }
    }

    if (showSettings) SettingsDialog(vm, onClose = { showSettings = false })
}

@Composable
private fun Lamp(on: Boolean, name: Color) {
    val c = if (on) DuoTheme.extras.agree else name.copy(alpha = 0.35f)
    Box(Modifier.size(14.dp).background(c, CircleShape))
}

@Composable
private fun SettingsDialog(vm: DuoViewModel, onClose: () -> Unit) {
    val p = vm.prefs
    var ck by mutableStateOf(p.claudeKey)
    var gk by mutableStateOf(p.geminiKey)
    var cm by mutableStateOf(p.claudeModel)
    var gm by mutableStateOf(p.geminiModel)
    var repo by mutableStateOf(p.repo)
    var token by mutableStateOf(p.githubToken)
    var rounds by mutableStateOf(p.maxRounds.toString())
    var show by mutableStateOf(false)
    var voice by mutableStateOf(p.voiceOut)
    var loop by mutableStateOf(p.voiceLoop)
    var auto by mutableStateOf(p.autoMerge)
    val clip = LocalClipboardManager.current

    @Composable
    fun field(label: String, value: String, secret: Boolean = false, set: (String) -> Unit) = OutlinedTextField(
        value = value, onValueChange = set, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (secret && !show) PasswordVisualTransformation() else VisualTransformation.None,
    )

    fun save() {
        p.claudeKey = ck; p.geminiKey = gk; p.claudeModel = cm; p.geminiModel = gm
        p.voiceOut = voice; p.voiceLoop = loop; p.autoMerge = auto; p.repo = repo.trim(); p.githubToken = token.trim(); p.maxRounds = rounds.toIntOrNull() ?: 5
    }

    AlertDialog(
        onDismissRequest = { save(); onClose() },
        confirmButton = { TextButton(onClick = { save(); onClose() }) { Text("Speichern") } },
        title = { Text("Einstellungen") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field("Claude API-Key", ck, true) { ck = it }
                field("Claude Modell", cm) { cm = it }
                field("Gemini API-Key", gk, true) { gk = it }
                field("Gemini Modell", gm) { gm = it }
                TextButton(onClick = { show = !show }) { Text(if (show) "Keys verbergen" else "Keys anzeigen") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Antworten vorlesen", modifier = Modifier.weight(1f))
                    Switch(checked = voice, onCheckedChange = { voice = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dauer-Sprachmodus (hört nach jeder Antwort wieder zu)", modifier = Modifier.weight(1f))
                    Switch(checked = loop, onCheckedChange = { loop = it })
                }
                field("Maximale Runden", rounds) { rounds = it.filter(Char::isDigit) }
                Text("Auf neues Handy übertragen", style = MaterialTheme.typography.titleMedium)
                Text("Der Text enthält deine Keys. Schick ihn nur an dich selbst und lösche ihn danach.", color = DuoTheme.extras.textMuted, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DuoButton("Kopieren", onClick = { save(); clip.setText(AnnotatedString(vm.exportConfig())) }, style = DuoButtonStyle.Surface)
                    DuoButton("Einfügen", onClick = { if (vm.importConfig(clip.getText()?.text.orEmpty())) onClose() })
                }
                Text("Updates und eigene APK", style = MaterialTheme.typography.titleMedium)
                field("GitHub-Repo (name/repo)", repo) { repo = it }
                field("GitHub-Token (Build und KI-Vorschläge)", token, true) { token = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("KI-Änderungen sofort live schalten, ohne meine Prüfung", modifier = Modifier.weight(1f))
                    Switch(checked = auto, onCheckedChange = { auto = it })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DuoButton("Updates suchen", onClick = { save(); vm.checkUpdate(manual = true); onClose() }, style = DuoButtonStyle.Surface)
                    DuoButton("Eigene APK bauen", onClick = { save(); vm.buildOwnApk(); onClose() })
                }
                Text("Version ${BuildConfig.VERSION_NAME}", color = DuoTheme.extras.textMuted, style = MaterialTheme.typography.bodyMedium)
            }
        },
    )
}
