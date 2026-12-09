package app.duo.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.PathParser
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Icon-Entwurf der beiden KIs als kleines JSON (Koordinaten 0..108). Wird hier zu einem Bitmap gezeichnet. */
object IconSpec {
    const val FORMAT_HELP = """Format des Icon-Entwurfs (Koordinaten 0 bis 108, wichtige Formen im Bereich 22 bis 86, maximal 8 Formen):
{"bg":["#RRGGBB","#RRGGBB"],"shapes":[
 {"t":"circle","x":54,"y":54,"r":20,"c":"#RRGGBB"},
 {"t":"rect","x":30,"y":30,"w":40,"h":40,"rx":8,"c":"#RRGGBB"},
 {"t":"star","x":54,"y":54,"r":30,"n":4,"ir":0.4,"c":"#RRGGBB"},
 {"t":"path","d":"M54 20 L80 80 L28 80 Z","c":"#RRGGBB"}]}"""

    fun extract(text: String): String? {
        Regex("```(?:json)?\\s*(\\{[\\s\\S]*?\\})\\s*```").findAll(text).lastOrNull()?.let { return it.groupValues[1] }
        val a = text.indexOf('{')
        val b = text.lastIndexOf('}')
        return if (a >= 0 && b > a) text.substring(a, b + 1) else null
    }

    fun isValid(json: String) = runCatching { render(json, 32); true }.getOrDefault(false)

    fun render(json: String, size: Int): Bitmap {
        val o = JSONObject(json)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val k = size / 108f
        cv.scale(k, k)
        val bg = o.getJSONArray("bg")
        val c1 = Color.parseColor(bg.getString(0))
        val c2 = Color.parseColor(if (bg.length() > 1) bg.getString(1) else bg.getString(0))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 108f, 108f, c1, c2, Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, 108f, 108f, p)
        p.shader = null
        val shapes = o.getJSONArray("shapes")
        require(shapes.length() in 1..12) { "Formenanzahl" }
        for (i in 0 until shapes.length()) {
            val s = shapes.getJSONObject(i)
            p.color = Color.parseColor(s.getString("c"))
            when (s.getString("t")) {
                "circle" -> cv.drawCircle(s.f("x"), s.f("y"), s.f("r"), p)
                "rect" -> {
                    val x = s.f("x"); val y = s.f("y")
                    val rx = s.optDouble("rx", 0.0).toFloat()
                    cv.drawRoundRect(RectF(x, y, x + s.f("w"), y + s.f("h")), rx, rx, p)
                }
                "star" -> cv.drawPath(star(s.f("x"), s.f("y"), s.f("r"), s.optInt("n", 4).coerceIn(3, 12), s.optDouble("ir", 0.4).toFloat()), p)
                "path" -> cv.drawPath(PathParser.createPathFromPathData(s.getString("d")), p)
                else -> error("Unbekannte Form")
            }
        }
        return bmp
    }

    private fun JSONObject.f(k: String) = getDouble(k).toFloat()

    private fun star(cx: Float, cy: Float, r: Float, n: Int, ir: Float): Path {
        val path = Path()
        for (i in 0 until n * 2) {
            val rad = if (i % 2 == 0) r else r * ir
            val a = -PI / 2 + i * PI / n
            val x = cx + (rad * cos(a)).toFloat()
            val y = cy + (rad * sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }
}
