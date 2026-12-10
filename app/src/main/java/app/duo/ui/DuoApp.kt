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
import app.duo.ui.components.ActionChip
import app.duo.ui.components.duoPressable
import app.duo.ui.components.AuroraBackground
import app.duo.ui.components.Confetti
import app.duo.ui.components.DuoMark
import app.duo.ui.components.GlassIconButton
import app.duo.ui.components.OrbitLogo
import app.duo.ui.components.TeamStatus
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import app.duo.Mode
import app.duo.ui.components.Author
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.platform.LocalContext
import app.duo.data.Profile
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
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
import androidx.compose.runtime.remember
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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DuoApp(vm: DuoViewModel) {
    val s by vm.ui.collectAsStateWithLifecycle()
    var task by rememberSaveable { mutableStateOf("") }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showChats by rememberSaveable { mutableStateOf(false) }
    var showMauern by rememberSaveable { mutableStateOf(false) }
    var showApps by rememberSaveable { mutableStateOf(false) }
    var showAgenten by rememberSaveable { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var editProfile by remember { mutableStateOf<Profile?>(null) }
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val extras = DuoTheme.extras
    val listState = rememberLazyListState()
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && !text.isNullOrBlank()) {
            task = text
            vm.clearMessages()
            vm.start(text)
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) vm.attachImage(uri) }
    var camUri by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) camUri?.let { vm.attachImage(it) } }
    fun takePhoto() {
        val f = File(File(ctx.cacheDir, "photos").apply { mkdirs() }, "foto-${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        camUri = uri
        try { camera.launch(uri) } catch (e: ActivityNotFoundException) { vm.showError("Keine Kamera-App gefunden. Nimm das Foto bitte über die Galerie.") }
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
        if (s.msgs.isNotEmpty()) {
            listState.scrollToItem(s.msgs.lastIndex)
            // ans Ende der letzten (ggf. sehr langen) Blase springen
            listState.scrollToItem(s.msgs.lastIndex, 1_000_000)
        }
    }
    LaunchedEffect(s.agreed) { if (s.agreed) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }

    var celebrate by remember { mutableIntStateOf(0) }
    LaunchedEffect(s.agreed) { if (s.agreed) celebrate++ }
    val activeAuthor = if (s.running) s.msgs.lastOrNull()?.author?.takeIf { it != Author.User } else null
    val canSend = task.isNotBlank() || s.image != null

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AuroraBackground(third = s.thirdActive)
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding().navigationBarsPadding().imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Kopfzeile
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val icon = s.iconBitmap
                if (icon != null) Image(icon, "Duo-Icon", Modifier.size(42.dp).clip(CircleShape)) else DuoMark(size = 42.dp)
                Column(Modifier.weight(1f)) {
                    Text("Duo", style = MaterialTheme.typography.headlineMedium.copy(brush = extras.brandBrush))
                    Text(s.chatTitle + " ✎", color = extras.textMuted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.clickable { renaming = true })
                }
                GlassIconButton("🎭", onClick = { showAgenten = true })
                GlassIconButton("💬", onClick = { showChats = true })
                GlassIconButton("⚙️", onClick = { showSettings = true })
            }

            // Profile
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(s.profiles, key = { it.id }) { pr ->
                    val sel = pr.id == s.profileId
                    val chip = RoundedCornerShape(50)
                    Box(
                        Modifier.clip(chip)
                            .background(if (sel) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                            .border(if (sel) 1.5.dp else 1.dp, if (sel) extras.brandBrush else Brush.linearGradient(listOf(extras.textMuted.copy(alpha = 0.3f), extras.textMuted.copy(alpha = 0.3f))), chip)
                            .clickable(enabled = !s.running) { vm.setProfile(pr.id) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) { Text("${pr.emoji} ${pr.name}", color = if (sel) MaterialTheme.colorScheme.onSurface else extras.textMuted, style = MaterialTheme.typography.labelLarge) }
                }
                item {
                    Row {
                        TextButton(onClick = { editProfile = s.profiles.firstOrNull { it.id == s.profileId } }) { Text("✎", color = extras.textMuted) }
                        TextButton(onClick = { editProfile = Profile(vm.newProfileId(), "", "⭐", "Du bist Claude im Zweierteam 'Duo'. ", "Du bist Gemini im Zweierteam 'Duo'. ") }) { Text("＋", color = extras.textMuted) }
                    }
                }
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

            // Team-Status
            if (s.round > 0) TeamStatus(activeAuthor, s.claudeAgree, s.geminiAgree, s.thirdAgree, s.thirdActive, s.round, s.maxRounds)

            // Chat
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (s.msgs.isEmpty()) {
                    Column(
                        Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OrbitLogo(third = s.thirdActive)
                        Text(
                            if (s.thirdActive) "Drei KIs. Ein Ergebnis." else "Zwei KIs. Ein Ergebnis.",
                            style = MaterialTheme.typography.headlineMedium.copy(brush = extras.brandBrush),
                        )
                        Text(
                            "Stell deine Frage. Sie diskutieren, widersprechen sich und hören erst auf, wenn alle einverstanden sind.",
                            color = extras.textMuted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("💬 Fragen", color = extras.textMuted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.Start))
                        (HINTS[s.profileId] ?: HINTS.getValue("std")).forEach { h ->
                            val card = RoundedCornerShape(18.dp)
                            Box(
                                Modifier.fillMaxWidth().clip(card)
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
                                    .border(1.dp, extras.textMuted.copy(alpha = 0.22f), card)
                                    .clickable { task = h }.padding(horizontal = 16.dp, vertical = 14.dp)
                            ) { Text(h, color = MaterialTheme.colorScheme.onSurface) }
                        }
                        Text("📱 Apps bauen (danach auf „📱 App“ tippen)", color = extras.textMuted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.Start).padding(top = 6.dp))
                        APP_HINTS.forEach { h ->
                            val card = RoundedCornerShape(18.dp)
                            Box(
                                Modifier.fillMaxWidth().clip(card)
                                    .background(extras.claude.copy(alpha = 0.08f))
                                    .border(1.dp, extras.claude.copy(alpha = 0.45f), card)
                                    .clickable { task = h }.padding(horizontal = 16.dp, vertical = 14.dp)
                            ) { Text(h, color = MaterialTheme.colorScheme.onSurface) }
                        }
                    }
                } else {
                    LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                        itemsIndexed(s.msgs, key = { _, m -> m.id }) { i, m ->
                            val isLast = i == s.msgs.lastIndex
                            val agrees = when (m.author) { Author.Claude -> s.claudeAgree; Author.Gemini -> s.geminiAgree; Author.Judge -> s.thirdAgree; else -> false } && isLastOf(s.msgs, i)
                            ChatBubble(
                                m.author, m.text, thinking = m.thinking, objection = m.objection,
                                active = s.running && isLast, agree = agrees,
                                modifier = Modifier.combinedClickable(onClick = {}, onLongClick = {
                                    clipboard.setText(AnnotatedString(m.text))
                                    android.widget.Toast.makeText(ctx, "Kopiert", android.widget.Toast.LENGTH_SHORT).show()
                                }),
                            )
                        }
                        if (s.pending.isNotEmpty()) item {
                            DuoCard(glow = extras.claude, modifier = Modifier.fillMaxWidth()) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Vorschlag der KIs", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                    s.pending.forEach { Text("• " + it.path.substringAfterLast('/'), color = extras.textMuted, style = MaterialTheme.typography.bodyMedium) }
                                    if (s.publishing) Text("Sende an GitHub …", color = extras.textMuted)
                                    else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        DuoButton("An GitHub senden", onClick = vm::publishPending, modifier = Modifier.weight(1f))
                                        DuoButton("Verwerfen", onClick = vm::discardPending, style = DuoButtonStyle.Surface, modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        if (!s.running && s.mode == Mode.Project && s.msgs.lastOrNull()?.author.let { it == Author.Claude || it == Author.Gemini || it == Author.Judge }) item {
                            val ok = s.agreed || s.judged
                            DuoCard(glow = if (ok) extras.agree else null, modifier = Modifier.fillMaxWidth()) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(if (ok) "✨" else "💭", style = MaterialTheme.typography.headlineMedium)
                                        Text(
                                            if (s.agreed) (if (s.thirdActive) "Alle drei sind sich einig!" else "Beide sind sich einig!") else if (s.judged) "Der Schiedsrichter hat entschieden." else "Noch keine Einigung.",
                                            style = MaterialTheme.typography.titleMedium, color = if (ok) extras.agree else extras.textMuted,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        DuoButton("Antwort kopieren", onClick = { clipboard.setText(AnnotatedString(vm.lastAnswer())) }, style = DuoButtonStyle.Surface, modifier = Modifier.weight(1f))
                                        DuoButton("Chat teilen", onClick = {
                                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.chatText()), null))
                                        }, modifier = Modifier.weight(1f))
                                    }
                                    DuoButton("Als PDF drucken", onClick = {
                                        runCatching {
                                            val f = app.duo.ui.textPdf(ctx, s.chatTitle, vm.lastAnswer())
                                            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf")
                                                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "PDF drucken / senden"))
                                        }
                                    }, style = DuoButtonStyle.Surface, modifier = Modifier.fillMaxWidth())
                                    if (s.mode == Mode.App) DuoButton("📱 Vorschau öffnen", onClick = vm::reopenPreview, modifier = Modifier.fillMaxWidth())
                                    DuoButton("Weiter diskutieren", onClick = vm::continueDiscussion, style = DuoButtonStyle.Surface, modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                }
            }

            s.error?.let { Text(it, color = extras.danger, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
            s.info?.let { Text(it, color = extras.agree, style = MaterialTheme.typography.bodyMedium) }

            // Eingabe / Stopp
            if (s.running) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DuoButton("🎤 Unterbrechen", onClick = vm::interrupt, modifier = Modifier.weight(1f))
                    DuoButton("Stopp", onClick = vm::stop, style = DuoButtonStyle.Danger, modifier = Modifier.weight(1f))
                }
            } else {
                val bar = RoundedCornerShape(28.dp)
                Column(
                    Modifier.fillMaxWidth().clip(bar)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                        .border(1.dp, Brush.linearGradient(listOf(extras.claude.copy(alpha = 0.55f), extras.gemini.copy(alpha = 0.55f))), bar)
                        .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    s.imageThumb?.let { th ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Image(th, "Angehängtes Foto", Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)))
                            Text("Foto angehängt", color = extras.textMuted, modifier = Modifier.weight(1f))
                            TextButton(onClick = vm::clearImage) { Text("Entfernen", color = extras.danger) }
                        }
                    }
                    TextField(
                        value = task, onValueChange = { task = it },
                        placeholder = { Text("Was möchtest du wissen oder bauen?") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 5,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ActionChip("📱 App", onClick = { vm.clearMessages(); vm.startApp(task); task = "" })
                            ActionChip("🎓 Üben", onClick = { showMauern = true })
                            Box {
                                ActionChip("＋", onClick = { moreOpen = true })
                                androidx.compose.material3.DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                                    androidx.compose.material3.DropdownMenuItem(text = { Text("🗂 Meine Apps") }, onClick = { moreOpen = false; showApps = true })
                                    androidx.compose.material3.DropdownMenuItem(text = { Text("🖼 Foto aus Galerie") }, onClick = { moreOpen = false; gallery.launch("image/*") })
                                    androidx.compose.material3.DropdownMenuItem(text = { Text("📷 Foto aufnehmen") }, onClick = { moreOpen = false; takePhoto() })
                                    androidx.compose.material3.DropdownMenuItem(text = { Text("🎨 App-Icon gestalten") }, onClick = { moreOpen = false; vm.clearMessages(); vm.startIcon() })
                                    androidx.compose.material3.DropdownMenuItem(text = { Text("🛠 Duo weiterentwickeln") }, onClick = { moreOpen = false; vm.clearMessages(); vm.startDev(task); task = "" })
                                }
                            }
                        }
                        GlassIconButton("🎤", onClick = { listen() })
                        Box(
                            Modifier.size(46.dp)
                                .duoPressable(enabled = canSend) { vm.clearMessages(); vm.start(task); task = "" }
                                .background(if (canSend) extras.brandBrush else Brush.linearGradient(listOf(extras.textMuted.copy(alpha = 0.3f), extras.textMuted.copy(alpha = 0.3f))), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Text("↑", style = MaterialTheme.typography.titleMedium, color = Color.Black) }
                    }
                }
            }
        }
        Confetti(fire = celebrate)
        if (showAgenten) app.duo.agenten.AgentenHost(onClose = { showAgenten = false })
    }

    if (showSettings) SettingsDialog(vm, onClose = { showSettings = false })
    if (showMauern) UebungDialog(onClose = { showMauern = false })
    if (showApps) AppsDialog(vm, onClose = { showApps = false })
    s.preview?.let { AppPreviewDialog(vm, it) }
    if (showChats) ChatsDialog(vm, onClose = { showChats = false })
    if (renaming) {
        var t by remember { mutableStateOf(s.chatTitle) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            confirmButton = { TextButton(onClick = { vm.renameChat(t); renaming = false }) { Text("Speichern") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Abbrechen") } },
            title = { Text("Chat umbenennen") },
            text = { OutlinedTextField(value = t, onValueChange = { t = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        )
    }
    editProfile?.let { ProfileDialog(vm, it, onClose = { editProfile = null }) }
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
    var adv by mutableStateOf(false)
    var voice by mutableStateOf(p.voiceOut)
    var loop by mutableStateOf(p.voiceLoop)
    var auto by mutableStateOf(p.autoMerge)
    var search by mutableStateOf(p.webSearch)
    var jurl by mutableStateOf(p.judgeUrl)
    var jname by mutableStateOf(p.judgeName)
    var tmode by mutableStateOf(p.thirdMode)
    var len by mutableStateOf(p.length)
    var jkey by mutableStateOf(p.judgeKey)
    var jmodel by mutableStateOf(p.judgeModel)
    val clip = LocalClipboardManager.current

    @Composable
    fun field(label: String, value: String, secret: Boolean = false, set: (String) -> Unit) = OutlinedTextField(
        value = value, onValueChange = set, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (secret && !show) PasswordVisualTransformation() else VisualTransformation.None,
    )

    fun save() {
        p.claudeKey = ck; p.geminiKey = gk; p.claudeModel = cm; p.geminiModel = gm
        p.voiceOut = voice; p.voiceLoop = loop; p.autoMerge = auto; p.webSearch = search; p.length = len; p.judgeUrl = jurl.trim(); p.judgeName = jname.trim(); p.thirdMode = tmode; app.duo.ui.components.thirdName = p.judgeName; p.judgeKey = jkey.trim(); p.judgeModel = jmodel.trim(); p.repo = repo.trim(); p.githubToken = token.trim(); p.maxRounds = rounds.toIntOrNull() ?: 5
    }

    AlertDialog(
        onDismissRequest = { save(); onClose() },
        confirmButton = { TextButton(onClick = { save(); onClose() }) { Text("Speichern") } },
        title = { Text("Einstellungen") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field("Claude API-Key", ck, true) { ck = it }
                field("Gemini API-Key", gk, true) { gk = it }
                Text("Die KIs wählen ihr Modell selbst und wechseln bei Überlastung automatisch.", color = DuoTheme.extras.textMuted, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { adv = !adv }) { Text(if (adv) "Erweitert ▾" else "Erweitert ▸", color = DuoTheme.extras.textMuted) }
                if (adv) {
                    field("Claude Modell", cm) { cm = it }
                    field("Gemini Modell", gm) { gm = it }
                }
                Text("Dritte KI (optional)", style = MaterialTheme.typography.titleMedium)
                Text("Diskutiert mit oder entscheidet nur bei Streit. Standard ist Mistral (kostenloser Key auf console.mistral.ai). Jede OpenAI-kompatible KI geht.", color = DuoTheme.extras.textMuted, style = MaterialTheme.typography.bodyMedium)
                field("Name der dritten KI", jname) { jname = it }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Diskutiert immer mit", "Nur bei Streit").forEachIndexed { i, label ->
                        val v = if (i == 0) 1 else 0
                        TextButton(onClick = { tmode = v }) { Text(label, color = if (tmode == v) DuoTheme.extras.claude else DuoTheme.extras.textMuted) }
                    }
                }
                field("Schiedsrichter API-Key", jkey, true) { jkey = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip("Preset Groq", onClick = { jurl = "https://api.groq.com/openai/v1/chat/completions"; jmodel = "llama-3.3-70b-versatile"; jname = "Groq" })
                    ActionChip("Preset Mistral", onClick = { jurl = "https://api.mistral.ai/v1/chat/completions"; jmodel = "mistral-small-latest"; jname = "Mistral" })
                }
                field("Schiedsrichter Modell", jmodel) { jmodel = it }
                field("Schiedsrichter Adresse", jurl) { jurl = it }
                TextButton(onClick = { show = !show }) { Text(if (show) "Keys verbergen" else "Keys anzeigen") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Antworten vorlesen", modifier = Modifier.weight(1f))
                    Switch(checked = voice, onCheckedChange = { voice = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dauer-Sprachmodus (hört nach jeder Antwort wieder zu)", modifier = Modifier.weight(1f))
                    Switch(checked = loop, onCheckedChange = { loop = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Web-Suche für Claude und Gemini (nur im normalen Chat, kann zusätzlich kosten)", modifier = Modifier.weight(1f))
                    Switch(checked = search, onCheckedChange = { search = it })
                }
                Text("Aussehen", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val cur = vm.ui.collectAsStateWithLifecycle().value.theme
                    listOf("System", "Dunkel", "Hell").forEachIndexed { i, label ->
                        TextButton(onClick = { vm.setTheme(i) }) { Text(label, color = if (cur == i) DuoTheme.extras.claude else DuoTheme.extras.textMuted) }
                    }
                }
                Text("Länge der Antworten", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Kurz", "Normal", "Ausführlich").forEachIndexed { i, label ->
                        TextButton(onClick = { len = i }) { Text(label, color = if (len == i) DuoTheme.extras.claude else DuoTheme.extras.textMuted) }
                    }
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

@Composable
private fun ChatsDialog(vm: DuoViewModel, onClose: () -> Unit) {
    val s by vm.ui.collectAsStateWithLifecycle()
    val extras = DuoTheme.extras
    var q by remember { mutableStateOf("") }
    val hits = remember(q, s.chats) { vm.searchChats(q) }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Schließen") } },
        title = { Text("Deine Chats") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DuoButton("＋ Neuer Chat", onClick = { vm.newChat(); onClose() }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = q, onValueChange = { q = it }, label = { Text("Alle Chats durchsuchen") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (q.trim().length >= 2) {
                    if (hits.isEmpty()) Text("Nichts gefunden.", color = extras.textMuted)
                    hits.forEach { (c, snip) ->
                        Column(Modifier.fillMaxWidth().clickable { vm.openChat(c.id); onClose() }.padding(vertical = 8.dp)) {
                            Text(c.title, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                            Text(snip, color = extras.textMuted, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                        }
                    }
                    return@Column
                }
                if (s.chats.isEmpty()) Text("Noch keine gespeicherten Chats.", color = extras.textMuted)
                s.chats.forEach { c ->
                    val pr = s.profiles.firstOrNull { it.id == c.profileId }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (if (c.pinned) "📌 " else "") + "${pr?.emoji ?: "🤝"} ${c.title}",
                            color = if (c.id == s.chatId) extras.claude else MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            modifier = Modifier.weight(1f).clickable { vm.openChat(c.id); onClose() }.padding(vertical = 10.dp),
                        )
                        TextButton(onClick = { vm.togglePin(c.id) }) { Text(if (c.pinned) "📌" else "📍") }
                        TextButton(onClick = { vm.deleteChat(c.id) }) { Text("Löschen", color = extras.danger) }
                    }
                }
            }
        },
    )
}

@Composable
private fun ProfileDialog(vm: DuoViewModel, start: Profile, onClose: () -> Unit) {
    var name by mutableStateOf(if (start.builtin) start.name + " (eigene)" else start.name)
    var emoji by mutableStateOf(start.emoji)
    var cr by mutableStateOf(start.claudeRole)
    var gr by mutableStateOf(start.geminiRole)
    val isCustom = !start.builtin
    val id = if (start.builtin) vm.newProfileId() else start.id

    @Composable
    fun field(label: String, value: String, lines: Int = 1, set: (String) -> Unit) = OutlinedTextField(
        value = value, onValueChange = set, label = { Text(label) }, minLines = lines, modifier = Modifier.fillMaxWidth(),
    )
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank() && cr.isNotBlank() && gr.isNotBlank()) { vm.saveProfile(Profile(id, name.trim(), emoji.trim().ifBlank { "⭐" }, cr.trim(), gr.trim())); onClose() }
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                if (isCustom && start.name.isNotBlank()) TextButton(onClick = { vm.deleteProfile(start.id); onClose() }) { Text("Löschen", color = DuoTheme.extras.danger) }
                TextButton(onClick = onClose) { Text("Abbrechen") }
            }
        },
        title = { Text(if (start.builtin) "Eigenes Profil aus Vorlage" else if (start.name.isBlank()) "Neues Profil" else "Profil bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field("Name", name) { name = it }
                field("Symbol (ein Emoji)", emoji) { emoji = it.take(4) }
                field("Rolle von Claude", cr, 3) { cr = it }
                field("Rolle von Gemini", gr, 3) { gr = it }
            }
        },
    )
}

private val APP_HINTS = listOf(
    "Eine Lern-App für Sofia (Grundschule): Mathe, Deutsch und Sachkunde mit Sternen als Belohnung",
    "Eine Einkaufsliste für Mama zum Abhaken, mit Kategorien",
    "Ein Haushaltsbuch für mich: Ausgaben eintragen und Summe pro Monat sehen",
)

private val HINTS = mapOf(
    "std" to listOf("Plant mit mir eine Geburtstagsfeier für 10 Leute", "Wie lerne ich am besten für eine Prüfung?", "Was koche ich heute mit Nudeln und Tomaten?"),
    "code" to listOf("Schreibe ein Python-Skript, das Dateien nach Datum sortiert", "Erkläre den Unterschied zwischen Kotlin und Java", "Wie baue ich eine einfache To-do-App?"),
    "tutor" to listOf("Erkläre mir den Dreisatz mit einem Beispiel", "Wie funktioniert die Lagerhaltung nach FIFO?", "Frag mich Vokabeln zu Englisch ab"),
    "ideas" to listOf("Ideen für ein Geschenk an meine Schwester", "Eine Idee für ein eigenes Handyspiel", "Neue Namen für meine App"),
    "duel" to listOf("Ist Homeoffice besser als Büro?", "Elektroauto oder Verbrenner?", "Sollte man Hausaufgaben abschaffen?"),
    "tasks" to listOf("Erstelle 10 Rechenaufgaben bis 1000 für ein Kind in Klasse 3", "Mach ein Mini-Quiz zum Thema Lagerlogistik mit Lösungen", "Erstelle 8 Textaufgaben zum Einmaleins"),
    "write" to listOf("Schreibe eine freundliche Absage-E-Mail", "Formuliere einen Bewerbungsanfang", "Ein kurzer Text für eine Einladung"),
)

/** Nur die letzte Nachricht jeder KI zeigt den Einigungs-Ring. */
private fun isLastOf(msgs: List<app.duo.Msg>, i: Int) = msgs.drop(i + 1).none { it.author == msgs[i].author }
