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
        p.typeface = if (serif) Yazi.tf(context, 700) else Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        p.textSize = s * .17f; val en = p.measureText(orta); if (en > s * .7f) p.textSize *= s * .7f / en; c.drawText(orta, cx, cy + s * .06f, p)
        p.typeface = if (serif) Yazi.tf(context, 400) else Typeface.DEFAULT; p.textSize = s * .085f; p.alpha = 200; c.drawText(ust, cx, cy - s * .14f, p); p.alpha = 255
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

/**
 * Kıble pusulası, tema şablonlarının süslemesiyle: çift altın halka, renkli yön kuşağı, geometrik yıldız göbek, iki tonlu ibre ve Kâbe madalyonu.
 * Kadran telefonun baktığı yöne göre döner; ibre kıbleyi gösterir, telefon kıbleye bakınca halka yeşile döner.
 */
class PusulaView(ctx: Context, private val yuz: Int, private val kusak: Int, private val kusakYazi: Int, private val yaziRenk: Int, private val tamam: Int) : View(ctx) {
    var yon = 0f; set(v) { field = v; invalidate() }       // telefonun baktığı yön (gerçek kuzeye göre)
    var kible = 0f; set(v) { field = v; invalidate() }
    val fark: Float get() { var d = (kible - yon) % 360f; if (d > 180f) d -= 360f; if (d < -180f) d += 360f; return d }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val altin = intArrayOf(0xFFA67A2C.toInt(), 0xFFF4E2AE.toInt(), 0xFFBE8F3D.toInt(), 0xFFFAEFCB.toInt(), 0xFFB0822F.toInt(), 0xFFEFD898.toInt(), 0xFFA67A2C.toInt())
    private val kalin = Yazi.tf(ctx, 700)
    private fun halka(c: Canvas, x: Float, y: Float, r: Float, k: Float) { p.style = Paint.Style.STROKE; p.strokeWidth = k; p.color = Color.WHITE; p.shader = SweepGradient(x, y, altin, null); c.drawCircle(x, y, r, p); p.shader = null }
    private fun cizgiYildiz(c: Canvas, x: Float, y: Float, r: Float, n: Int, adim: Int) { for (i in 0 until n) { val a = 2 * PI * i / n; val b = 2 * PI * (i + adim) / n
        c.drawLine(x + r * sin(a).toFloat(), y - r * cos(a).toFloat(), x + r * sin(b).toFloat(), y - r * cos(b).toFloat(), p) } }
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); val x = width / 2f; val y = height / 2f + s * .012f; val R = s * .442f
        val hizali = abs(fark) <= 4f; val kr = R * .845f; val kk = R * .2f; val ic = kr - kk / 2f
        // Gövde: gölge, kuşak, yüz
        p.style = Paint.Style.FILL; p.shader = RadialGradient(x, y + s * .012f, R * 1.06f, intArrayOf(0x55000000, 0x55000000, 0), floatArrayOf(0f, .92f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x, y + s * .012f, R * 1.06f, p); p.shader = null
        p.color = if (hizali) tamam else kusak; c.drawCircle(x, y, R, p)
        p.shader = RadialGradient(x, y - ic * .3f, ic * 1.5f, Color.WHITE, yuz, Shader.TileMode.CLAMP); c.drawCircle(x, y, ic, p); p.shader = null
        c.save(); c.rotate(-yon, x, y)
        // Göbekteki geometrik yıldız
        p.style = Paint.Style.STROKE; p.strokeWidth = s * .0026f; p.color = 0x99B98A3A.toInt(); cizgiYildiz(c, x, y, ic * .8f, 16, 6); cizgiYildiz(c, x, y, ic * .8f, 16, 5); c.drawCircle(x, y, ic * .8f, p)
        p.color = 0x66B98A3A; cizgiYildiz(c, x, y, ic * .47f, 8, 3); c.drawCircle(x, y, ic * .47f, p)
        // Derece çentikleri
        for (d in 0 until 360 step 5) { val a = Math.toRadians(d.toDouble()); val uz = if (d % 30 == 0) ic * .1f else if (d % 10 == 0) ic * .065f else ic * .035f; p.strokeWidth = if (d % 30 == 0) s * .006f else s * .003f; p.color = (yaziRenk and 0x00FFFFFF) or 0xB0000000.toInt()
            val r1 = ic * .97f; c.drawLine(x + r1 * sin(a).toFloat(), y - r1 * cos(a).toFloat(), x + (r1 - uz) * sin(a).toFloat(), y - (r1 - uz) * cos(a).toFloat(), p) }
        // Kuşakta yönler ve dereceler
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.typeface = kalin; var kf = Math.abs(kible) % 360f
        for (d in 0 until 360 step 30) { var u = Math.abs(d - kf); if (u > 180f) u = 360f - u; if (u < 13f && d % 90 != 0) continue
            c.save(); c.rotate(d.toFloat(), x, y); val harf = when (d) { 0 -> "K"; 90 -> "D"; 180 -> "G"; 270 -> "B"; else -> "$d" }; p.textSize = if (d % 90 == 0) kk * .74f else kk * .4f
            p.color = if (d == 0) 0xFFFFD98A.toInt() else kusakYazi; if (u >= 13f) c.drawText(harf, x, y - kr + p.textSize * .34f, p); c.restore() }
        halka(c, x, y, R, s * .02f); halka(c, x, y, ic, s * .011f)
        // İbre: iki tonlu, altın kenarlı; ucu kıblede
        c.rotate(kible, x, y); val uc = y - ic * .86f; val en = ic * .125f; val g = kusak
        fun ucgen(isa: Int, renk: Int, tepe: Float) { p.style = Paint.Style.FILL; p.color = renk; c.drawPath(Path().apply { moveTo(x, tepe); cubicTo(x + isa * en * .25f, (tepe + y) / 2f, x + isa * en * .5f, y - (y - tepe) * .22f, x + isa * en, y); lineTo(x, y); close() }, p) }
        val acik = karis(g, Color.WHITE, .28f); val koyu = karis(g, Color.BLACK, .25f)
        ucgen(-1, acik, uc); ucgen(1, koyu, uc); val kuyruk = y + ic * .5f; ucgen(-1, 0xFFE9CF8E.toInt(), kuyruk); ucgen(1, 0xFFB98A3A.toInt(), kuyruk)
        p.style = Paint.Style.STROKE; p.strokeWidth = s * .0045f; p.color = 0xFFC79A45.toInt(); p.strokeJoin = Paint.Join.ROUND
        c.drawPath(Path().apply { moveTo(x, uc); cubicTo(x + en * .25f, (uc + y) / 2f, x + en * .5f, y - (y - uc) * .22f, x + en, y); cubicTo(x + en * .5f, y + (kuyruk - y) * .22f, x + en * .25f, (kuyruk + y) / 2f, x, kuyruk)
            cubicTo(x - en * .25f, (kuyruk + y) / 2f, x - en * .5f, y + (kuyruk - y) * .22f, x - en, y); cubicTo(x - en * .5f, y - (y - uc) * .22f, x - en * .25f, (uc + y) / 2f, x, uc) }, p)
        // Kâbe madalyonu kuşağın üstünde
        val my = y - kr; val mr = kk * .68f; p.style = Paint.Style.FILL; p.color = 0xFFFBF6E9.toInt(); c.drawCircle(x, my, mr, p); halka(c, x, my, mr, s * .009f); c.rotate(yon - kible, x, my); kabe(c, x, my, mr * 1.05f) // Kâbe hep dik durur
        c.restore()
        // Göbek
        p.style = Paint.Style.FILL; p.color = kusak; c.drawCircle(x, y, ic * .085f, p); halka(c, x, y, ic * .085f, s * .009f); p.style = Paint.Style.FILL; p.color = 0xFFF4E2AE.toInt(); c.drawCircle(x, y, ic * .032f, p)
        // Telefonun üst yönü: halkanın tepesinde sabit damla
        val ty = y - R; val q = s * .034f
        p.color = if (hizali) tamam else kusak; val damla = Path().apply { moveTo(x, ty + q * 1.25f); cubicTo(x - q * 1.5f, ty - q * .1f, x - q * .7f, ty - q * .9f, x, ty - q * 1.45f); cubicTo(x + q * .7f, ty - q * .9f, x + q * 1.5f, ty - q * .1f, x, ty + q * 1.25f); close() }
        c.drawPath(damla, p); p.style = Paint.Style.STROKE; p.strokeWidth = s * .007f; p.color = 0xFFE3C076.toInt(); c.drawPath(damla, p); p.style = Paint.Style.FILL
    }
    private fun karis(a: Int, b: Int, o: Float) = Color.rgb((Color.red(a) * (1 - o) + Color.red(b) * o).toInt(), (Color.green(a) * (1 - o) + Color.green(b) * o).toInt(), (Color.blue(a) * (1 - o) + Color.blue(b) * o).toInt())
    /** Hafif perspektifli küçük Kâbe: siyah örtü, altın kuşak ve kapı. */
    private fun kabe(c: Canvas, x: Float, y: Float, b: Float) {
        val e = b * .5f; val h = b * .52f; val d = b * .16f
        p.color = 0xFF2B2B2B.toInt(); c.drawPath(Path().apply { moveTo(x - e, y - h + d); lineTo(x + e * .2f, y - h); lineTo(x + e, y - h + d); lineTo(x - e * .1f, y - h + d * 2.1f); close() }, p)
        p.color = 0xFF121212.toInt(); c.drawPath(Path().apply { moveTo(x - e, y - h + d); lineTo(x - e * .1f, y - h + d * 2.1f); lineTo(x - e * .1f, y + h + d * .3f); lineTo(x - e, y + h - d * .9f); close() }, p)
        p.color = 0xFF1E1E1E.toInt(); c.drawPath(Path().apply { moveTo(x + e, y - h + d); lineTo(x - e * .1f, y - h + d * 2.1f); lineTo(x - e * .1f, y + h + d * .3f); lineTo(x + e, y + h - d * .9f); close() }, p)
        p.color = 0xFFD9AE4A.toInt(); val k = b * .12f; val u = b * .2f
        c.drawPath(Path().apply { moveTo(x - e, y - h + d + u); lineTo(x - e * .1f, y - h + d * 2.1f + u); lineTo(x + e, y - h + d + u); lineTo(x + e, y - h + d + u + k); lineTo(x - e * .1f, y - h + d * 2.1f + u + k); lineTo(x - e, y - h + d + u + k); close() }, p)
        c.drawRect(x + e * .3f, y + b * .06f, x + e * .56f, y + h * .82f, p)
    }
}
