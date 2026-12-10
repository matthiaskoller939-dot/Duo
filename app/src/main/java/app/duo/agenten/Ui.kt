package app.duo.agenten

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val Bg = Color(0xFF07090F)
private val Panel = Color(0xFF111725)
private val Gold = Color(0xFFE8B84A)
private val TextC = Color(0xFFE9EDF5)
private val Dim = Color(0xFF8D97AD)

@Composable
fun AgentenTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Gold, onPrimary = Color(0xFF1A1405), background = Bg, surface = Panel,
            onSurface = TextC, onBackground = TextC, secondary = Color(0xFF4FD8FF),
        ),
        content = content,
    )
}

@Composable
fun AgentenApp(vm: Vm, ensureMic: (() -> Unit) -> Unit, onExit: () -> Unit) {
    var screen by rememberSaveable { mutableStateOf("home") }
    BackHandler { if (screen != "home") screen = "home" else onExit() }
    AgentenTheme {
        Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                when {
                    screen == "settings" -> SettingsScreen(vm) { screen = "home" }
                    screen == "notes" -> NotesScreen(vm) { screen = "home" }
                    screen.startsWith("edit:") -> Editor(vm, screen.removePrefix("edit:")) { screen = "home" }
                    else -> Home(vm, ensureMic, onExit) { screen = it }
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clickable(onClick = onClick)
            .background(if (selected) Gold.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(50))
            .border(BorderStroke(1.dp, if (selected) Gold else Dim.copy(alpha = 0.5f)), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text, color = if (selected) Gold else TextC, fontSize = 13.sp)
    }
}

@Composable
private fun Home(vm: Vm, ensureMic: (() -> Unit) -> Unit, onExit: () -> Unit, go: (String) -> Unit) {
    val a = vm.active
    val level by vm.speaker.level.collectAsState()
    val state = when {
        vm.speakingId == a.id -> FaceState.Speaking
        vm.workingId == a.id -> FaceState.Thinking
        vm.listening -> FaceState.Listening
        else -> FaceState.Idle
    }
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(vm.chat.size) {
        if (vm.chat.isNotEmpty()) listState.animateScrollToItem(vm.chat.size - 1)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip("‹ Duo", false) { onExit() }
            Spacer(Modifier.size(10.dp))
            Text("AGENTEN", color = Gold, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 3.sp)
            Spacer(Modifier.weight(1f))
            Chip("Live", vm.live) { if (vm.live) vm.changeLive(false) else ensureMic { vm.changeLive(true) } }
            Spacer(Modifier.size(6.dp))
            Chip("Notizen", false) { go("notes") }
            Spacer(Modifier.size(6.dp))
            Chip("⚙", false) { go("settings") }
        }

        Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
            FaceView(
                a, remember(a.face) { vm.store.faceFile(a) },
                if (vm.speakingId == a.id) level else 0f, state,
                Modifier.fillMaxWidth(0.5f),
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text(a.name, color = TextC, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.size(8.dp))
            val status = when (state) {
                FaceState.Speaking -> "spricht …"
                FaceState.Thinking -> "denkt nach …"
                FaceState.Listening -> "hört zu …"
                FaceState.Idle -> "bereit"
            }
            Text(status, color = Dim, fontSize = 13.sp)
            if (vm.speakingId != null || vm.workingId != null) {
                TextButton(onClick = { vm.hush() }) { Text("Stopp", color = Gold) }
            } else {
                TextButton(onClick = { go("edit:${a.id}") }) { Text("Bearbeiten", color = Dim, fontSize = 12.sp) }
            }
        }

        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(vm.agents, key = { it.id }) { ag ->
                Column(Modifier.clickable { vm.select(ag.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(56.dp)) {
                        FaceView(
                            ag, remember(ag.face) { vm.store.faceFile(ag) }, 0f,
                            if (vm.workingId == ag.id) FaceState.Thinking else FaceState.Idle,
                            Modifier.fillMaxSize(),
                        )
                    }
                    Text(ag.name, color = if (ag.id == vm.activeId) Gold else Dim, fontSize = 11.sp)
                }
            }
            item {
                Box(
                    Modifier.size(56.dp).border(BorderStroke(1.dp, Dim), CircleShape).clickable {
                        val n = vm.newAgent()
                        vm.select(n.id)
                        go("edit:${n.id}")
                    },
                    contentAlignment = Alignment.Center,
                ) { Text("+", color = Dim, fontSize = 22.sp) }
            }
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp), state = listState) {
            items(vm.chat) { m -> Bubble(vm, m) }
        }

        vm.error?.let {
            Text(
                it, color = Color(0xFFFF8A80), fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().clickable { vm.error = null }.padding(vertical = 4.dp),
            )
        }
        if (vm.heard.isNotBlank()) Text(vm.heard, color = Color(0xFF4FD8FF), fontSize = 14.sp, modifier = Modifier.padding(vertical = 2.dp))

        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                if (vm.listening) vm.stopListening() else {
                    vm.hush()
                    ensureMic { vm.listen() }
                }
            }) { Text(if (vm.listening) "■" else "Mikro") }
            Spacer(Modifier.size(6.dp))
            OutlinedTextField(
                value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Schreib ${a.name} …", color = Dim) }, maxLines = 3,
            )
            Spacer(Modifier.size(6.dp))
            Button(onClick = { vm.send(input); input = "" }, enabled = input.isNotBlank()) { Text("➤") }
        }
    }
}

@Composable
private fun Bubble(vm: Vm, m: Msg) {
    val mine = m.who == "user"
    val ag = vm.agents.firstOrNull { it.id == m.who }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            Modifier.widthIn(max = 300.dp)
                .background(if (mine) Color(0xFF1E2A44) else Panel, RoundedCornerShape(14.dp))
                .padding(10.dp),
        ) {
            if (!mine) Text(ag?.name ?: "?", color = Color(ag?.color ?: 0xFFE8B84AL), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(m.text, color = TextC, fontSize = 15.sp)
        }
    }
}

@Composable
private fun ScreenHeader(title: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = back) { Text("‹ Zurück", color = Gold) }
        Spacer(Modifier.weight(1f))
        Text(title, color = TextC, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.size(72.dp))
    }
}

@Composable
private fun Editor(vm: Vm, id: String, back: () -> Unit) {
    val stored = vm.agents.firstOrNull { it.id == id }
    if (stored == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    var name by remember(id) { mutableStateOf(stored.name) }
    var role by remember(id) { mutableStateOf(stored.role) }
    var provider by remember(id) { mutableStateOf(stored.provider) }
    var voice by remember(id) { mutableStateOf(stored.voice) }
    var look by remember(id) { mutableStateOf(stored.look) }
    var search by remember(id) { mutableStateOf(stored.search) }
    var mx by remember(id) { mutableFloatStateOf(stored.mouthX) }
    var my by remember(id) { mutableFloatStateOf(stored.mouthY) }
    var mw by remember(id) { mutableFloatStateOf(stored.mouthW) }
    var test by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()

    // Nach neuem Gesicht die automatisch gefundene Mundposition übernehmen.
    LaunchedEffect(stored.face, stored.mouthX, stored.mouthY, stored.mouthW) {
        mx = stored.mouthX
        my = stored.mouthY
        mw = stored.mouthW
    }

    fun current() = stored.copy(
        name = name.ifBlank { "Agent" }, role = role, provider = provider, voice = voice, look = look,
        search = search, mouthX = mx, mouthY = my, mouthW = mw,
    )

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp).verticalScroll(rememberScrollState())) {
        ScreenHeader("Agent bearbeiten") { vm.saveAgent(current()); back() }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            FaceView(current(), remember(stored.face) { vm.store.faceFile(stored) }, test, FaceState.Idle, Modifier.fillMaxWidth(0.55f))
        }
        Text("Mund testen", color = Dim, fontSize = 12.sp)
        Slider(value = test, onValueChange = { test = it })
        Button(
            onClick = { vm.saveAgent(current()); vm.makeFace(current(), look) },
            enabled = vm.busy == null, modifier = Modifier.fillMaxWidth(),
        ) { Text(if (stored.face.isBlank()) "Gesicht erzeugen" else "Neues Gesicht erzeugen") }
        vm.busy?.let { Text(it, color = Gold, fontSize = 13.sp) }
        vm.error?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.clickable { vm.error = null }) }
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(name, { name = it }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(role, { role = it }, label = { Text("Aufgabe und Charakter") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(look, { look = it }, label = { Text("Aussehen (für das Gesicht)") }, modifier = Modifier.fillMaxWidth())

        Spacer(Modifier.height(8.dp))
        Text("Gehirn", color = Dim, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Gemini", provider == "gemini") { provider = "gemini" }
            Chip("Claude", provider == "claude") { provider = "claude" }
            Chip("Groq/Offen", provider == "openai") { provider = "openai" }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = search, onCheckedChange = { search = it })
            Spacer(Modifier.size(8.dp))
            Text("Websuche (nur Gemini und Claude)", color = TextC, fontSize = 13.sp)
        }

        Spacer(Modifier.height(8.dp))
        Text("Stimme", color = Dim, fontSize = 12.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(GEMINI_VOICES) { v -> Chip(v, voice == v) { voice = v } }
        }
        OutlinedButton(onClick = {
            scope.launch { runCatching { vm.speaker.speak("Hallo, ich bin ${name.ifBlank { "dein Agent" }}.", voice) } }
        }) { Text("Stimme anhören") }

        Spacer(Modifier.height(8.dp))
        Text("Mundposition feinjustieren", color = Dim, fontSize = 12.sp)
        Text("Rechts/links", color = Dim, fontSize = 11.sp)
        Slider(value = mx, onValueChange = { mx = it }, valueRange = 0.3f..0.7f)
        Text("Höhe", color = Dim, fontSize = 11.sp)
        Slider(value = my, onValueChange = { my = it }, valueRange = 0.45f..0.9f)
        Text("Breite", color = Dim, fontSize = 11.sp)
        Slider(value = mw, onValueChange = { mw = it }, valueRange = 0.08f..0.4f)

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { vm.saveAgent(current()); back() }) { Text("Speichern") }
            OutlinedButton(onClick = { vm.deleteAgent(id); back() }, enabled = vm.agents.size > 1) { Text("Löschen") }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingsScreen(vm: Vm, back: () -> Unit) {
    val s = vm.store
    var user by remember { mutableStateOf(s.userName) }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp).verticalScroll(rememberScrollState())) {
        ScreenHeader("Einstellungen", back)
        OutlinedTextField(user, { user = it; s.userName = it }, label = { Text("Wie sollen dich die Agenten nennen?") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
            Switch(checked = vm.voiceOn, onCheckedChange = { vm.setVoice(it) })
            Spacer(Modifier.size(8.dp))
            Text("Agenten sprechen ihre Antworten", color = TextC, fontSize = 14.sp)
        }
        Text("KI-Zugänge", color = Gold, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        Text(
            "Die Keys von Duo werden mitbenutzt (Claude, Gemini und die dritte KI). Hier musst du nichts eintragen. Ändern kannst du sie in den Duo-Einstellungen.",
            color = Dim, fontSize = 13.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text("Claude: ${if (s.claudeKey.isNotBlank()) "bereit" else "Key fehlt"}", color = TextC, fontSize = 13.sp)
        Text("Gemini (Gehirn, Stimme, Gesichter): ${if (s.geminiKey.isNotBlank()) "bereit" else "Key fehlt"}", color = TextC, fontSize = 13.sp)
        Text("Dritte KI: ${if (s.openKey.isNotBlank()) "bereit" else "Key fehlt"}", color = TextC, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { vm.clearChat() }) { Text("Gespräch löschen") }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun NotesScreen(vm: Vm, back: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        ScreenHeader("Notizen", back)
        if (vm.notes.isEmpty()) Text("Noch keine Notizen. Sag zum Beispiel: Jarvis, merk dir Milch kaufen.", color = Dim)
        LazyColumn {
            items(vm.notes.reversed(), key = { it.id }) { n ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Panel, RoundedCornerShape(12.dp)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(n.text, color = TextC, fontSize = 15.sp)
                        Text("von ${n.by}", color = Dim, fontSize = 11.sp)
                    }
                    TextButton(onClick = { vm.deleteNote(n.id) }) { Text("Löschen", color = Gold, fontSize = 12.sp) }
                }
            }
        }
    }
}
