package app.duo.ui

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlin.random.Random

class Aufgabe(val frage: String, val antwort: Int)

private val TYPEN = listOf("🧱 Mauern", "➕➖ Plus/Minus", "✖ Einmaleins", "➗ Geteilt")

fun neueAufgaben(typ: Int, schwer: Boolean, n: Int = 12): List<Aufgabe> = List(n) {
    when (typ) {
        1 -> {
            val max = if (schwer) 1000 else 100
            val step = if (schwer) 10 else 1
            val a = Random.nextInt(2, max / step) * step
            if (Random.nextBoolean() && max - a >= step) {
                val b = Random.nextInt(1, (max - a) / step + 1) * step
                Aufgabe("$a + $b =", a + b)
            } else {
                val b = Random.nextInt(1, a / step) * step
                Aufgabe("$a − $b =", a - b)
            }
        }
        2 -> {
            val a = Random.nextInt(2, if (schwer) 13 else 11)
            val b = Random.nextInt(2, if (schwer) 13 else 11)
            Aufgabe("$a × $b =", a * b)
        }
        else -> {
            val a = Random.nextInt(2, if (schwer) 13 else 11)
            val b = Random.nextInt(2, if (schwer) 13 else 11)
            Aufgabe("${a * b} ÷ $a =", b)
        }
    }
}

private fun stats(ctx: Context) = ctx.getSharedPreferences("duo_uebung", Context.MODE_PRIVATE)

@Composable
fun UebungDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var typ by remember { mutableIntStateOf(0) }
    var schwer by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    val mauern = remember { mutableStateListOf<Mauer>().also { l -> repeat(6) { l.add(neueMauer(false)) } } }
    val aufgaben = remember { mutableStateListOf<Aufgabe>() }
    val inputs = remember { mutableStateListOf<String>().also { l -> repeat(36) { l.add("") } } }

    fun neu() {
        if (typ == 0) { mauern.clear(); repeat(6) { mauern.add(neueMauer(schwer)) } }
        else { aufgaben.clear(); aufgaben.addAll(neueAufgaben(typ, schwer)) }
        for (i in 0 until 36) inputs[i] = ""
        checked = false
    }

    val right: Int
    val total: Int
    if (typ == 0) {
        right = (0 until mauern.size).sumOf { mi -> mauern[mi].hidden.count { c -> inputs[mi * 6 + c].trim() == mauern[mi].v[c].toString() } }
        total = mauern.sumOf { it.hidden.size }
    } else {
        right = aufgaben.indices.count { inputs[it].trim() == aufgaben[it].antwort.toString() }
        total = aufgaben.size
    }
    val sp = stats(ctx)
    val key = "t$typ${if (schwer) "s" else "l"}"

    fun pruefen() {
        if (checked) return
        checked = true
        val e = sp.edit()
        e.putInt("${key}_best", maxOf(sp.getInt("${key}_best", 0), right * 100 / maxOf(total, 1)))
        e.putInt("${key}_sum", sp.getInt("${key}_sum", 0) + right)
        e.putInt("${key}_runs", sp.getInt("${key}_runs", 0) + 1)
        e.apply()
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Column {
                Text("🎓 Üben")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    TYPEN.forEachIndexed { i, t ->
                        TextButton(onClick = { typ = i; neu() }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) {
                            Text(t, style = MaterialTheme.typography.labelMedium, color = if (i == typ) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        text = {
            Column {
                val best = sp.getInt("${key}_best", -1)
                val sum = sp.getInt("${key}_sum", 0)
                val sterne = if (!checked) "" else when { right * 100 / maxOf(total, 1) >= 100 -> " ⭐⭐⭐"; right * 100 / maxOf(total, 1) >= 75 -> " ⭐⭐"; right * 100 / maxOf(total, 1) >= 50 -> " ⭐" else -> "" }
                Text(
                    (if (typ == 0) "Jeder Stein ist die Summe der zwei Steine darunter. " else "Rechne und tippe das Ergebnis. ") +
                        (if (checked) "$right von $total richtig.$sterne" else "") +
                        (if (best >= 0) "\nBestwert: $best %  ·  insgesamt richtig: $sum" else ""),
                    style = MaterialTheme.typography.bodySmall,
                )
                LazyColumn(Modifier.height(360.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (typ == 0) {
                        itemsIndexed(mauern) { mi, m ->
                            Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Aufgabe ${mi + 1}", style = MaterialTheme.typography.labelSmall)
                                for (r in listOf(listOf(0), listOf(1, 2), listOf(3, 4, 5))) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        for (c in r) {
                                            val k = mi * 6 + c
                                            if (c !in m.hidden) Stein(m.v[c].toString(), null, false) {}
                                            else Stein(inputs[k], if (!checked) null else inputs[k].trim() == m.v[c].toString(), true) { inputs[k] = it.filter(Char::isDigit).take(4) }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        itemsIndexed(aufgaben) { i, a ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${i + 1})  ${a.frage}", Modifier.width(150.dp))
                                Stein(inputs[i], if (!checked) null else inputs[i].trim() == a.antwort.toString(), true) { inputs[i] = it.filter(Char::isDigit).take(4) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    runCatching {
                        val f = if (typ == 0) mauernPdf(ctx, mauern.toList()) else aufgabenPdf(ctx, TYPEN[typ].substringAfter(' '), aufgaben.toList())
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf")
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "PDF drucken / senden").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }) { Text("🖨 PDF") }
                TextButton(onClick = { pruefen() }) { Text("Prüfen") }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { schwer = !schwer; neu() }) { Text(if (schwer) "Leichter" else "Schwerer") }
                TextButton(onClick = { neu() }) { Text("Neue") }
                TextButton(onClick = onClose) { Text("Zu") }
            }
        },
    )
    androidx.compose.runtime.LaunchedEffect(Unit) { if (aufgaben.isEmpty()) aufgaben.addAll(neueAufgaben(1, false)) }
}

/** PDF mit 12 Rechenaufgaben (Seite 1) und Lösungen (Seite 2). */
fun aufgabenPdf(ctx: Context, titel: String, aufgaben: List<Aufgabe>): File {
    val doc = PdfDocument()
    val big = Paint().apply { textSize = 22f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
    val small = Paint().apply { textSize = 12f; isAntiAlias = true }
    val txt = Paint().apply { textSize = 18f; isAntiAlias = true }
    val sol = Paint(txt).apply { color = android.graphics.Color.rgb(0, 110, 40) }
    for (page in 0..1) {
        val pg = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, page + 1).create())
        val c = pg.canvas
        c.drawText(if (page == 0) titel else "$titel – Lösungen", 40f, 60f, big)
        if (page == 0) { c.drawText("Name: ______________________", 300f, 60f, small); c.drawText("Datum: ____________", 460f, 60f, small) }
        aufgaben.forEachIndexed { i, a ->
            val col = i % 2; val row = i / 2
            val x = 40f + col * 270f
            val y = 130f + row * 100f
            c.drawText("${i + 1})  ${a.frage}", x, y, txt)
            if (page == 0) c.drawLine(x + 150f, y + 3f, x + 235f, y + 3f, small) else c.drawText(a.antwort.toString(), x + 160f, y, sol)
        }
        doc.finishPage(pg)
    }
    val f = File(File(ctx.cacheDir, "photos").apply { mkdirs() }, "Aufgaben-${System.currentTimeMillis()}.pdf")
    f.outputStream().use { doc.writeTo(it) }
    doc.close()
    return f
}

/** Macht aus einem Text (z.B. einer von den KIs erstellten Aufgabenliste) ein druckbares A4-PDF mit Umbruch. */
fun textPdf(ctx: Context, titel: String, text: String): File {
    val doc = PdfDocument()
    val big = Paint().apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
    val p = Paint().apply { textSize = 13f; isAntiAlias = true }
    val maxW = 595f - 80f
    val lines = mutableListOf<String>()
    for (raw in unLatexForPdf(text).lines()) {
        var line = raw.replace("**", "").replace("`", "").replace(Regex("^#+\\s*"), "").replace("\t", "    ")
        if (line.isBlank()) { lines += ""; continue }
        var cur = ""
        for (w in line.split(" ")) {
            val t = if (cur.isEmpty()) w else "$cur $w"
            if (p.measureText(t) > maxW && cur.isNotEmpty()) { lines += cur; cur = w } else cur = t
        }
        lines += cur
    }
    var i = 0
    var page = 1
    do {
        val pg = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, page).create())
        val c = pg.canvas
        var y = 60f
        if (page == 1) { c.drawText(titel, 40f, y, big); y += 34f }
        while (i < lines.size && y < 800f) { c.drawText(lines[i], 40f, y, p); y += 19f; i++ }
        doc.finishPage(pg)
        page++
    } while (i < lines.size && page < 30)
    val f = File(File(ctx.cacheDir, "photos").apply { mkdirs() }, "Aufgaben-Text-${System.currentTimeMillis()}.pdf")
    f.outputStream().use { doc.writeTo(it) }
    doc.close()
    return f
}

private fun unLatexForPdf(t: String) = app.duo.ui.components.unLatex(t)
