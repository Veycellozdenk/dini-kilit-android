package com.bizozdenkiz.kilit

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

/** Geri sayım halkası: önceki vakitten sıradaki vakte geçen sürenin oranı yay olarak, ortada kalan süre. */
class HalkaView(ctx: Context, private val iz: Int, private val dolu: Int, private val yaziRenk: Int, private val serif: Boolean) : View(ctx) {
    var oran = 0f; set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    var ust = "Kalan süre"
    var orta = ""; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); val k = s * .075f; val r = s / 2f - k
        val cx = width / 2f; val cy = height / 2f; val o = RectF(cx - r, cy - r, cx + r, cy + r)
        p.style = Paint.Style.STROKE; p.strokeWidth = k; p.strokeCap = Paint.Cap.ROUND
        p.color = iz; c.drawArc(o, 0f, 360f, false, p)
        p.color = dolu; c.drawArc(o, -90f, 360f * oran, false, p)
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.color = yaziRenk
        p.typeface = Typeface.create(if (serif) Typeface.SERIF else Typeface.SANS_SERIF, Typeface.BOLD)
        p.textSize = s * .17f; val en = p.measureText(orta); if (en > s * .7f) p.textSize *= s * .7f / en; c.drawText(orta, cx, cy + s * .06f, p)
        p.typeface = Typeface.DEFAULT; p.textSize = s * .085f; p.alpha = 200; c.drawText(ust, cx, cy - s * .14f, p); p.alpha = 255
    }
}

/** Kıble hesabı: Kâbe (21,4225 K; 39,8262 D) yönü ve uzaklığı, büyük daire formülüyle. */
object Kible {
    const val KABE_ENLEM = 21.4225; const val KABE_BOYLAM = 39.8262
    /** Gerçek kuzeye göre derece (0-360). */
    fun aci(enlem: Double, boylam: Double): Double {
        val f1 = Math.toRadians(enlem); val f2 = Math.toRadians(KABE_ENLEM); val dl = Math.toRadians(KABE_BOYLAM - boylam)
        val y = sin(dl) * cos(f2); val x = cos(f1) * sin(f2) - sin(f1) * cos(f2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }
    fun km(enlem: Double, boylam: Double): Double {
        val f1 = Math.toRadians(enlem); val f2 = Math.toRadians(KABE_ENLEM); val df = f2 - f1; val dl = Math.toRadians(KABE_BOYLAM - boylam)
        val a = sin(df / 2).pow(2) + cos(f1) * cos(f2) * sin(dl / 2).pow(2)
        return 6371.0 * 2 * atan2(sqrt(a), sqrt(1 - a))
    }
}

/** Kıble pusulası: kadran telefonun baktığı yöne göre döner; Kâbe oku kıble yönünü gösterir, yöne gelince renk değişir. */
class PusulaView(ctx: Context, private val kadran: Int, private val cizgi: Int, private val vurgu: Int, private val tamam: Int, private val yaziRenk: Int) : View(ctx) {
    var yon = 0f; set(v) { field = v; invalidate() }       // telefonun baktığı yön (gerçek kuzeye göre)
    var kible = 0f; set(v) { field = v; invalidate() }
    val fark: Float get() { var d = (kible - yon) % 360f; if (d > 180f) d -= 360f; if (d < -180f) d += 360f; return d }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f; val r = s * .44f
        val hizali = abs(fark) <= 4f
        p.style = Paint.Style.FILL; p.color = kadran; c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = s * .012f; p.color = if (hizali) tamam else cizgi; c.drawCircle(cx, cy, r, p)
        c.save(); c.rotate(-yon, cx, cy)
        // Derece çentikleri ve yön harfleri
        for (d in 0 until 360 step 10) {
            val uz = if (d % 90 == 0) s * .06f else if (d % 30 == 0) s * .04f else s * .022f
            val a = Math.toRadians(d.toDouble()); p.strokeWidth = if (d % 30 == 0) s * .008f else s * .004f; p.color = cizgi
            c.drawLine(cx + (r - uz) * sin(a).toFloat(), cy - (r - uz) * cos(a).toFloat(), cx + r * .97f * sin(a).toFloat(), cy - r * .97f * cos(a).toFloat(), p)
        }
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = s * .065f; p.typeface = Typeface.DEFAULT_BOLD
        listOf("K" to 0, "D" to 90, "G" to 180, "B" to 270).forEach { (h, d) ->
            val a = Math.toRadians(d.toDouble()); p.color = if (h == "K") 0xFFC0392B.toInt() else yaziRenk
            val x = cx + r * .74f * sin(a).toFloat(); val y = cy - r * .74f * cos(a).toFloat() + p.textSize * .35f
            c.save(); c.rotate(d.toFloat(), x, y - p.textSize * .35f); c.drawText(h, x, y, p); c.restore()
        }
        // Kıble oku ve Kâbe simgesi
        c.rotate(kible, cx, cy)
        val ok = Path().apply { moveTo(cx, cy - r * .62f); lineTo(cx - s * .05f, cy - r * .40f); lineTo(cx + s * .05f, cy - r * .40f); close() }
        p.color = if (hizali) tamam else vurgu; c.drawPath(ok, p)
        p.strokeWidth = s * .018f; p.style = Paint.Style.STROKE; c.drawLine(cx, cy, cx, cy - r * .42f, p); p.style = Paint.Style.FILL
        val kb = s * .075f; val ky = cy - r * .86f
        p.color = 0xFF1A1A1A.toInt(); c.drawRect(cx - kb / 2, ky - kb / 2, cx + kb / 2, ky + kb / 2, p)
        p.color = 0xFFD4AF37.toInt(); c.drawRect(cx - kb / 2, ky - kb * .22f, cx + kb / 2, ky - kb * .08f, p)
        c.restore()
        // Telefonun üst yönü (sabit işaret)
        p.color = if (hizali) tamam else yaziRenk
        c.drawPath(Path().apply { moveTo(cx, cy - r - s * .045f); lineTo(cx - s * .028f, cy - r - s * .002f); lineTo(cx + s * .028f, cy - r - s * .002f); close() }, p)
        p.color = cizgi; c.drawCircle(cx, cy, s * .02f, p)
    }
}
