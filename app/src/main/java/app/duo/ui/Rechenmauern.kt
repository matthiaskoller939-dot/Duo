package app.duo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.clip
import kotlin.random.Random
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File

/** Eine 3-stöckige Rechenmauer. Zellen: 0 Spitze, 1-2 Mitte, 3-5 unten. */
class Mauer(val v: IntArray, val hidden: Set<Int>)

/** Muster der versteckten Zellen: immer genau 3 versteckt, 3 gegeben, eindeutig lösbar. */
private val GIVEN = listOf(
    setOf(3, 4, 5), setOf(0, 3, 5), setOf(1, 2, 3), setOf(1, 4, 5), setOf(2, 3, 4), setOf(0, 1, 3), setOf(0, 2, 5), setOf(1, 2, 5), setOf(0, 1, 5),
)

fun neueMauer(schwer: Boolean): Mauer {
    val step = if (schwer) 10 else 10
    val hi = if (schwer) 30 else 14
    val b1 = Random.nextInt(1, hi) * step
    val b2 = Random.nextInt(1, hi) * step
    val b3 = Random.nextInt(1, hi) * step
    val m1 = b1 + b2
    val m2 = b2 + b3
    val v = intArrayOf(m1 + m2, m1, m2, b1, b2, b3)
    val given = GIVEN.random()
    return Mauer(v, (0..5).filter { it !in given }.toSet())
}

@Composable
fun RechenmauernDialog(onClose: () -> Unit) {
    var schwer by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val mauern = remember { mutableStateListOf<Mauer>().also { l -> repeat(6) { l.add(neueMauer(false)) } } }
    val inputs = remember { mutableStateListOf<String>().also { l -> repeat(36) { l.add("") } } }

    fun neu() {
        mauern.clear(); repeat(6) { mauern.add(neueMauer(schwer)) }
        for (i in 0 until 36) inputs[i] = ""
        checked = false
    }

    val right = (0 until 6).sumOf { mi -> mauern[mi].hidden.count { c -> inputs[mi * 6 + c].trim() == mauern[mi].v[c].toString() } }
    val total = (0 until 6).sumOf { mauern[it].hidden.size }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("🧱 Rechenmauern") },
        text = {
            Column {
                Text(
                    "Jeder Stein ist die Summe der zwei Steine darunter. Fülle die leeren Steine." +
                        (if (checked) "  Ergebnis: $right von $total richtig." else ""),
                    style = MaterialTheme.typography.bodySmall,
                )
                LazyColumn(Modifier.height(380.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(mauern) { mi, m ->
                        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Aufgabe ${mi + 1}", style = MaterialTheme.typography.labelSmall)
                            val rows = listOf(listOf(0), listOf(1, 2), listOf(3, 4, 5))
                            for (r in rows) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for (c in r) {
                                        val key = mi * 6 + c
                                        if (c !in m.hidden) {
                                            Stein(m.v[c].toString(), null, false) {}
                                        } else {
                                            val ok = inputs[key].trim() == m.v[c].toString()
                                            Stein(inputs[key], if (!checked) null else ok, true) { inputs[key] = it.filter(Char::isDigit).take(4) }
                                        }
                                    }
                                }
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
                        val f = mauernPdf(ctx, mauern.toList())
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf")
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "PDF drucken / senden").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }) { Text("🖨 PDF") }
                TextButton(onClick = { checked = true }) { Text("Prüfen") }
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
}

@Composable
internal fun Stein(text: String, ok: Boolean?, editable: Boolean, onChange: (String) -> Unit) {
    val bg = when (ok) { true -> Color(0x5522C55E); false -> Color(0x55EF4444); null -> if (editable) Color(0x33FFB547) else Color(0x22888888) }
    Box(Modifier.width(66.dp).height(40.dp).clip(RoundedCornerShape(50)).background(bg), contentAlignment = Alignment.Center) {
        if (editable) {
            BasicTextField(
                value = text, onValueChange = onChange, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = TextStyle(fontSize = 16.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.width(52.dp),
            )
        } else Text(text, fontSize = 16.sp)
    }
}

/** Erzeugt ein PDF (A4): Seite 1 Aufgaben zum Ausfüllen, Seite 2 Lösungen. */
fun mauernPdf(ctx: Context, mauern: List<Mauer>): File {
    val doc = PdfDocument()
    val line = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 1.5f; color = android.graphics.Color.BLACK; isAntiAlias = true }
    val txt = Paint().apply { textSize = 16f; textAlign = Paint.Align.CENTER; isAntiAlias = true }
    val big = Paint().apply { textSize = 22f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
    val small = Paint().apply { textSize = 12f; isAntiAlias = true }
    val sol = Paint(txt).apply { color = android.graphics.Color.rgb(0, 110, 40) }
    for (page in 0..1) {
        val pg = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, page + 1).create())
        val c = pg.canvas
        c.drawText(if (page == 0) "Rechenmauern" else "Rechenmauern – Lösungen", 40f, 60f, big)
        if (page == 0) { c.drawText("Name: ______________________", 300f, 60f, small); c.drawText("Datum: ____________", 460f, 60f, small) }
        c.drawText("Jeder Stein ist die Summe der zwei Steine darunter.", 40f, 85f, small)
        val w = 56f; val h = 30f; val gap = 4f
        mauern.forEachIndexed { i, m ->
            val col = i % 2; val row = i / 2
            val ox = 40f + col * 270f
            val oy = 120f + row * 230f
            c.drawText("${i + 1})", ox, oy, small)
            val rows = listOf(listOf(0), listOf(1, 2), listOf(3, 4, 5))
            rows.forEachIndexed { ri, r ->
                val rowW = r.size * w + (r.size - 1) * gap
                val startX = ox + 10f + (3 * w + 2 * gap - rowW) / 2
                r.forEachIndexed { k, cell ->
                    val x = startX + k * (w + gap)
                    val y = oy + 10f + ri * (h + gap)
                    c.drawRoundRect(x, y, x + w, y + h, 15f, 15f, line)
                    val shown = cell !in m.hidden
                    if (shown) c.drawText(m.v[cell].toString(), x + w / 2, y + h / 2 + 6f, txt)
                    else if (page == 1) c.drawText(m.v[cell].toString(), x + w / 2, y + h / 2 + 6f, sol)
                }
            }
        }
        doc.finishPage(pg)
    }
    val f = File(File(ctx.cacheDir, "photos").apply { mkdirs() }, "Rechenmauern-${System.currentTimeMillis()}.pdf")
    f.outputStream().use { doc.writeTo(it) }
    doc.close()
    return f
}
