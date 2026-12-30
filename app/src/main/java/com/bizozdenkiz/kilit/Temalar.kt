package com.bizozdenkiz.kilit

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import java.util.Locale
import kotlin.math.*

/*
 * İlk beş temanın (uiTema 0-4) kendi ana sayfaları, alt menüleri ve ortak çizimleri:
 * 0 Neon Cam = gökyüzü yayı · 1 Gece Premium = 24 saat kadranı · 2 Koyu Ayar = dev sayı ve vakit çizgisi
 * 3 Açık Cam = düzenlenebilir mozaik · 4 Cumhuriyet = duvar takvimi yaprağı
 */

private fun dkS(s: String) = s.split(':').let { it[0].toInt() * 60 + it[1].toInt() }
private fun saydam(renk: Int, a: Int) = (renk and 0x00FFFFFF) or (a shl 24)

/** Çizgi simgeler (emoji yerine). */
object Simge {
    const val EV = 0; const val GORSEL = 1; const val KITAP = 2; const val VAKIT = 3; const val AYAR = 4; const val KIBLE = 5; const val ZIKIR = 6; const val WIDGET = 7
    const val YAZI = 8; const val AY = 9; const val KARISTIR = 10; const val KAZA = 11
    fun ciz(c: Canvas, ad: Int, x: Float, y: Float, r: Float, renk: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = renk; style = Paint.Style.STROKE; strokeWidth = r * .16f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        fun yol(vararg n: Float, kapa: Boolean = false) { val q = Path(); for (i in n.indices step 2) if (i == 0) q.moveTo(x + n[0] * r, y + n[1] * r) else q.lineTo(x + n[i] * r, y + n[i + 1] * r); if (kapa) q.close(); c.drawPath(q, p) }
        fun kutu(l: Float, t: Float, s: Float, a: Float, k: Float) = c.drawRoundRect(RectF(x + l * r, y + t * r, x + s * r, y + a * r), k * r, k * r, p)
        fun daire(a: Float, b: Float, k: Float) = c.drawCircle(x + a * r, y + b * r, k * r, p)
        when (ad) {
            EV -> { yol(-.85f, -.02f, 0f, -.8f, .85f, -.02f); yol(-.62f, -.2f, -.62f, .75f, -.2f, .75f, -.2f, .25f, .2f, .25f, .2f, .75f, .62f, .75f, .62f, -.2f) }
            GORSEL -> { kutu(-.82f, -.68f, .82f, .68f, .18f); daire(-.32f, -.22f, .16f); yol(-.75f, .5f, -.2f, .05f, .12f, .32f, .42f, .02f, .78f, .36f) }
            KITAP -> { yol(0f, -.42f, 0f, .7f); for (s in floatArrayOf(-1f, 1f)) { val q = Path(); q.moveTo(x, y - .42f * r); q.cubicTo(x + s * .25f * r, y - .7f * r, x + s * .6f * r, y - .7f * r, x + s * .88f * r, y - .6f * r)
                q.lineTo(x + s * .88f * r, y + .5f * r); q.cubicTo(x + s * .6f * r, y + .4f * r, x + s * .25f * r, y + .42f * r, x, y + .7f * r); c.drawPath(q, p) } }
            VAKIT -> { daire(0f, 0f, .8f); yol(0f, -.45f, 0f, 0f, .32f, .2f) }
            AYAR -> { yol(-.85f, -.4f, .1f, -.4f); yol(.62f, -.4f, .85f, -.4f); daire(.36f, -.4f, .24f); yol(-.85f, .4f, -.62f, .4f); yol(-.1f, .4f, .85f, .4f); daire(-.36f, .4f, .24f) }
            KIBLE -> { daire(0f, 0f, .82f); yol(.36f, -.4f, .14f, .16f, -.36f, .4f, -.14f, -.16f, kapa = true) }
            ZIKIR -> { for (i in 0 until 9) { val a = Math.toRadians(-60.0 + i * 37.5); daire((cos(a) * .6).toFloat(), (sin(a) * .6).toFloat() - .16f, .13f) }; yol(0f, .58f, 0f, .92f) }
            WIDGET -> { kutu(-.78f, -.78f, -.1f, -.1f, .14f); kutu(.12f, -.78f, .78f, -.1f, .14f); kutu(-.78f, .12f, -.1f, .78f, .14f); kutu(.12f, .12f, .78f, .78f, .14f) }
            YAZI -> { yol(-.7f, .72f, -.6f, .3f, .4f, -.7f, .7f, -.4f, -.3f, .6f, -.7f, .72f); yol(.2f, -.5f, .5f, -.2f) }
            AY -> { val h = Path().apply { addCircle(x - r * .06f, y, r * .76f, Path.Direction.CW) }; val k = Path().apply { addCircle(x + r * .34f, y - r * .22f, r * .62f, Path.Direction.CW) }; h.op(k, Path.Op.DIFFERENCE); c.drawPath(h, p) }
            KAZA -> { kutu(-.78f, -.62f, .78f, .8f, .2f); yol(-.78f, -.2f, .78f, -.2f); yol(-.36f, -.84f, -.36f, -.46f); yol(.36f, -.84f, .36f, -.46f); yol(-.3f, .3f, -.06f, .53f, .36f, .05f) }
            KARISTIR -> { yol(-.8f, -.42f, -.4f, -.42f, .35f, .42f, .8f, .42f); yol(-.8f, .42f, -.4f, .42f, -.18f, .18f); yol(.12f, -.18f, .35f, -.42f, .8f, -.42f); yol(.58f, -.66f, .82f, -.42f, .58f, -.18f); yol(.58f, .18f, .82f, .42f, .58f, .66f) }
        }
    }
    fun gorunum(ctx: Context, ad: Int, renk: Int): View = object : View(ctx) { override fun onDraw(c: Canvas) = ciz(c, ad, width / 2f, height / 2f, (min(width, height) - 2 * paddingLeft) * .44f, renk) }
}

/** Ana sayfada ve kilit kartında aynı kalan çizimler. */
object TemaCizim {
    val AYLAR = arrayOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")
    val GUNLER = arrayOf("Pazar", "Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi")
    const val KIRMIZI = 0xFFD50A16.toInt(); const val LACIVERT = 0xFF1D2B52.toInt(); const val KAGIT = 0xFFFFFDF6.toInt(); const val TURUNCU = 0xFFF59E0B.toInt()

    /** Gösterilen günün içinde şu anki dakika; yarının vakitleri gösteriliyorsa (yatsıdan sonra) -1. */
    fun simdiDk(ctx: Context, sn: Vakit.Sonraki, k: Calendar) = if (sn.gun.tarih == Vakit.gun(ctx, k).tarih) k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE) else -1

    /** İmsaktan yatsıya vakit yayı: geçen kısım ışıklı, parlak nokta şu an. */
    fun yay(c: Canvas, ctx: Context, l: Float, t: Float, w: Float, h: Float, v: Array<String>, sira: Int, simdi: Int, boy: Float, kalem: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG); val d = IntArray(6) { dkS(v[it]) }.also { if (it[5] <= it[4]) it[5] += 1440 }; val a = d[0]; val b = d[5]
        val kn = boy * 1.1f; val taban = t + h - boy * 2f; val tepe = taban - (h - boy * 4f)
        fun nx(m: Float) = l + kn + (m - a) / (b - a) * (w - 2 * kn)
        fun ny(m: Float) = taban - sin(PI * (m - a) / (b - a)).toFloat() * (taban - tepe)
        fun egri(son: Float) = Path().apply { for (i in 0..80) { val m = a + (son - a) * i / 80f; if (i == 0) moveTo(nx(m), ny(m)) else lineTo(nx(m), ny(m)) } }
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = kalem * .55f; p.color = 0x73FFFFFF; p.pathEffect = DashPathEffect(floatArrayOf(kalem * .6f, kalem * 1.8f), 0f); c.drawPath(egri(b.toFloat()), p); p.pathEffect = null
        val s = simdi.coerceIn(a, b).toFloat()
        if (s > a) { val g = egri(s); p.shader = LinearGradient(l, 0f, l + w, 0f, intArrayOf(0xFF5FD0FF.toInt(), 0xFFB49AFF.toInt(), 0xFFFF8AD6.toInt()), null, Shader.TileMode.CLAMP)
            for ((k, o) in listOf(6f to 26, 4f to 40, 2.4f to 60)) { p.strokeWidth = kalem * k; p.alpha = o; c.drawPath(g, p) }; p.alpha = 255; p.strokeWidth = kalem * 1.15f; c.drawPath(g, p); p.shader = null }
        p.style = Paint.Style.FILL; p.setShadowLayer(boy * .3f, 0f, 0f, 0x99000000.toInt())
        for (i in 0 until 6) { val x = nx(d[i].toFloat()); val y = ny(d[i].toFloat()); val sec = i == sira
            p.color = if (sec) Color.WHITE else 0xFFDDD2FF.toInt(); c.drawCircle(x, y, kalem * if (sec) 2.3f else 1.5f, p)
            p.color = Color.WHITE; p.textSize = boy; val ad = Vakit.ADLAR[i] + " "; val t1 = Yazi.tf(ctx, if (sec) 700 else 450); val t2 = Yazi.tf(ctx, if (sec) 800 else 650)
            p.typeface = t1; val g1 = p.measureText(ad); p.typeface = t2; val g = g1 + p.measureText(v[i])
            var tx = when (i) { 0 -> x - kn * .8f; 1 -> x + boy * 1.1f; 2 -> x - g / 2; 3 -> x + boy * .9f; 4 -> x - boy * 1.2f - g; else -> x + kn * .8f - g }; tx = tx.coerceIn(l, l + w - g)
            val ty = when (i) { 0, 5 -> y + boy * 1.85f; 2 -> y - boy * 1.1f; 3 -> y - boy * .75f; else -> y + boy * .6f }
            p.textAlign = Paint.Align.LEFT; p.typeface = t1; c.drawText(ad, tx, ty, p); p.typeface = t2; c.drawText(v[i], tx + g1, ty, p) }
        p.clearShadowLayer(); val x = nx(s); val y = ny(s)
        for ((k, o) in listOf(6.5f to 40, 5f to 60, 3.8f to 90)) { p.color = saydam(0xFFE9C8, o); c.drawCircle(x, y, kalem * k, p) }; p.color = 0xFFFFF3D6.toInt(); c.drawCircle(x, y, kalem * 2.7f, p)
    }

    /** 24 saatlik kadran: her vakit kendi süresi kadar dilim, içinde bulunulan dilim parlak; saat 12 tepede. */
    fun kadran(c: Canvas, ctx: Context, x: Float, y: Float, r: Float, v: Array<String>, sira: Int, k: Calendar, vurgu: Int, rakam: Boolean) {
        val d = IntArray(6) { dkS(v[it]) }.also { if (it[5] <= it[4]) it[5] += 1440 }; val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG); fun aci(m: Int) = m / 4f + 90f // tuval açısı: 12.00 tepede
        val renk = intArrayOf(0xFF4A3828.toInt(), 0xFF6B5A44.toInt(), 0xFF8A6E48.toInt(), 0xFF6A5236.toInt(), 0xFF8E3A1C.toInt(), 0xFF2B2B33.toInt()); val simdi = (sira + 5) % 6; val kl = r * .09f
        p.style = Paint.Style.STROKE
        for (i in 0 until 6) { val b = d[i]; val s = if (i < 5) d[i + 1] else d[0] + 1440; val sec = i == simdi; p.strokeWidth = if (sec) kl * 1.45f else kl; p.color = if (sec) vurgu else renk[i]; val q = r - kl * .75f
            c.drawArc(RectF(x - q, y - q, x + q, y + q), aci(b) + .8f, max(.5f, (s - b) / 4f - 1.6f), false, p) }
        fun cizgi(m: Int, i: Float, o: Float) { val a = Math.toRadians(aci(m).toDouble()); val cs = cos(a).toFloat(); val sn = sin(a).toFloat(); c.drawLine(x + cs * r * i, y + sn * r * i, x + cs * r * o, y + sn * r * o, p) }
        p.strokeCap = Paint.Cap.ROUND; for (h in 0 until 24) { p.strokeWidth = r * .012f; p.color = if (h % 6 == 0) 0xFFD6D6DA.toInt() else 0xFF606068.toInt(); cizgi(h * 60, if (h % 6 == 0) .76f else .79f, .82f) }
        if (rakam) { p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.typeface = Yazi.tf(ctx, 500); p.textSize = r * .088f; p.color = 0xFFC4C4CA.toInt()
            for (h in intArrayOf(6, 12, 18, 24)) { val a = Math.toRadians(aci(h * 60).toDouble()); c.drawText("$h", x + (cos(a) * r * .67).toFloat(), y + (sin(a) * r * .67).toFloat() + p.textSize * .35f, p) } }
        p.style = Paint.Style.STROKE; p.strokeWidth = r * .028f; p.color = Color.WHITE; cizgi(k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE), .76f, 1.03f)
    }

    /** Vakte göre gökyüzü renkleri (üstten alta); [i] içinde bulunulan vakit, 5 = gece. */
    fun gokyuzu(i: Int) = when (i) {
        0 -> intArrayOf(0xFF0B0F33.toInt(), 0xFF2A2C72.toInt(), 0xFF7A4C92.toInt(), 0xFFD9788A.toInt(), 0xFFF6B07E.toInt())
        1 -> intArrayOf(0xFF123A7C.toInt(), 0xFF1C5196.toInt(), 0xFF2B69AE.toInt(), 0xFF4C88BE.toInt(), 0xFF9CC3DC.toInt())
        2 -> intArrayOf(0xFF103672.toInt(), 0xFF1D4E90.toInt(), 0xFF3466A2.toInt(), 0xFF6A84AE.toInt(), 0xFFE2BE8E.toInt())
        3 -> intArrayOf(0xFF172C66.toInt(), 0xFF3B3F86.toInt(), 0xFF7A4C86.toInt(), 0xFFCB6C5E.toInt(), 0xFFF5A552.toInt())
        4 -> intArrayOf(0xFF0B0A2A.toInt(), 0xFF241A63.toInt(), 0xFF6A2F9A.toInt(), 0xFFD9528B.toInt(), 0xFFFF9B6B.toInt())
        else -> intArrayOf(0xFF07081F.toInt(), 0xFF12123F.toInt(), 0xFF231E5E.toInt(), 0xFF3A2C78.toInt(), 0xFF54408C.toInt()) }
    const val ZEMIN_GECE = 0xFF150C33.toInt()

    /** Cami gölgesi; [taban] çizginin oturduğu yer. */
    fun cami(c: Canvas, w: Float, taban: Float, renk: Int) {
        val k = w / 390f; val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = renk }; val q = Path()
        fun n(x: Float, y: Float) = q.lineTo(x * k, taban + y * k)
        q.moveTo(0f, taban + 2 * k); n(0f, -30f); n(46f, -30f)
        fun minare(x: Float, b: Float) { n(x - 4.5f, -30f); n(x - 4.5f, -b); n(x - 7f, -b); n(x - 7f, -b - 4f); n(x - 4f, -b - 4f); n(x - 4f, -b - 20f); n(x, -b - 38f); n(x + 4f, -b - 20f); n(x + 4f, -b - 4f); n(x + 7f, -b - 4f); n(x + 7f, -b); n(x + 4.5f, -b); n(x + 4.5f, -30f) }
        minare(70f, 92f); n(104f, -30f); n(104f, -46f); q.cubicTo(108 * k, taban - 60 * k, 122 * k, taban - 62 * k, 130 * k, taban - 60 * k); q.cubicTo(136 * k, taban - 96 * k, 164 * k, taban - 112 * k, 195 * k, taban - 114 * k)
        q.cubicTo(226 * k, taban - 112 * k, 254 * k, taban - 96 * k, 260 * k, taban - 60 * k); q.cubicTo(268 * k, taban - 62 * k, 282 * k, taban - 60 * k, 286 * k, taban - 46 * k); n(286f, -30f); minare(320f, 92f); n(390f, -30f); n(390f, 2f); q.close(); c.drawPath(q, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * k; c.drawLine(195 * k, taban - 113 * k, 195 * k, taban - 124 * k, p); c.drawArc(RectF(190 * k, taban - 134 * k, 200 * k, taban - 124 * k), -50f, 280f, false, p)
    }
}

/** Ayarlar'daki tema kutusu: ilk beş temada küçük bir örnek çizim. */
class MiniTema(ctx: Context, private val no: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun kutu(c: Canvas, l: Float, t: Float, r: Float, b: Float, renk: Int, k: Float = 3f) { p.style = Paint.Style.FILL; p.shader = null; p.color = renk; val d = resources.displayMetrics.density * k; c.drawRoundRect(RectF(l * width, t * height, r * width, b * height), d, d, p) }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val r = 12 * resources.displayMetrics.density; c.save(); c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW) })
        when (no) {
            0 -> { p.style = Paint.Style.FILL; p.shader = LinearGradient(0f, 0f, 0f, h * .85f, TemaCizim.gokyuzu(4), null, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p); p.shader = null; kutu(c, .34f, .14f, .66f, .24f, Color.WHITE)
                p.style = Paint.Style.STROKE; p.strokeWidth = w * .035f; p.color = 0xFFE5D8FF.toInt(); c.drawArc(RectF(w * .12f, h * .36f, w * .88f, h * 1.02f), 190f, 160f, false, p); p.style = Paint.Style.FILL; c.drawCircle(w * .72f, h * .42f, w * .06f, p)
                TemaCizim.cami(c, w, h * .86f, TemaCizim.ZEMIN_GECE); kutu(c, 0f, .85f, 1f, 1f, TemaCizim.ZEMIN_GECE, 0f) }
            1 -> { c.drawColor(0xFF0B0B0C.toInt()); p.style = Paint.Style.STROKE; p.strokeWidth = w * .07f; val o = RectF(w * .18f, h * .4f - w * .32f, w * .82f, h * .4f + w * .32f); p.color = 0xFF6B5A44.toInt(); c.drawArc(o, 0f, 360f, false, p); p.color = TemaCizim.TURUNCU; c.drawArc(o, -80f, 70f, false, p)
                kutu(c, .36f, .36f, .64f, .44f, Color.WHITE); for (i in 0..2) kutu(c, .14f + i * .27f, .8f, .32f + i * .27f, .86f, 0xFF8E8E93.toInt(), 2f) }
            2 -> { c.drawColor(Color.BLACK); kutu(c, .14f, .12f, .56f, .3f, Color.WHITE); for (i in 0..3) { val y = .44f + i * .13f; p.style = Paint.Style.FILL; p.color = if (i < 2) 0xFF7B61FF.toInt() else 0xFF55555A.toInt(); c.drawCircle(w * .18f, h * y, w * .04f, p); kutu(c, .3f, y - .025f, .84f, y + .025f, if (i == 2) Color.WHITE else 0xFF55555A.toInt(), 2f) } }
            3 -> { c.drawColor(0xFFE4E7FF.toInt()); kutu(c, .1f, .1f, .66f, .4f, 0xFF6366F1.toInt(), 5f); kutu(c, .72f, .1f, .9f, .22f, Color.WHITE); kutu(c, .72f, .28f, .9f, .4f, Color.WHITE); kutu(c, .1f, .46f, .47f, .72f, Color.WHITE, 5f); kutu(c, .53f, .46f, .9f, .9f, 0xFFB49AE8.toInt(), 5f); kutu(c, .1f, .78f, .47f, .9f, Color.WHITE) }
            else -> { c.drawColor(0xFF1A294F.toInt()); kutu(c, .16f, .12f, .84f, .88f, TemaCizim.KAGIT, 2f); kutu(c, .16f, .12f, .84f, .27f, TemaCizim.KIRMIZI, 1f); p.color = TemaCizim.KIRMIZI; p.typeface = Yazi.tf(context, 800, no = 7); p.textSize = h * .4f; p.textAlign = Paint.Align.CENTER; c.drawText("25", w / 2, h * .64f, p); kutu(c, .24f, .72f, .76f, .78f, TemaCizim.LACIVERT, 1f) }
        }
        c.restore()
    }
}

/** Mozaik ızgarası: kutular sırayla ilk boş yere oturur. */
class MozaikKap(ctx: Context, private val sutun: Int, private val ara: Int, private val hucreOran: Float) : ViewGroup(ctx) {
    class Yer(val en: Int, val boy: Int) : LayoutParams(0, 0) { var x = 0; var y = 0 }
    fun koy(v: View, en: Int, boy: Int) = addView(v, Yer(min(en, sutun), boy))
    private var hg = 0f; private var hb = 0f
    override fun onMeasure(ws: Int, hs: Int) {
        val g = MeasureSpec.getSize(ws); hg = (g - ara * (sutun - 1)) / sutun.toFloat(); hb = hg * hucreOran; val dolu = HashSet<Int>(); var satir = 0
        for (i in 0 until childCount) { val v = getChildAt(i); val p = v.layoutParams as Yer; var n = 0
            while (true) { val x = n % sutun; val y = n / sutun; if (x + p.en <= sutun && (0 until p.en * p.boy).none { ((y + it / p.en) * sutun + x + it % p.en) in dolu }) { p.x = x; p.y = y; for (j in 0 until p.en * p.boy) dolu += (y + j / p.en) * sutun + x + j % p.en; satir = max(satir, y + p.boy); break }; n++ }
            v.measure(MeasureSpec.makeMeasureSpec((hg * p.en + ara * (p.en - 1)).toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((hb * p.boy + ara * (p.boy - 1)).toInt(), MeasureSpec.EXACTLY)) }
        setMeasuredDimension(g, (satir * hb + max(0, satir - 1) * ara).toInt()) }
    override fun onLayout(d: Boolean, l: Int, t: Int, r: Int, b: Int) { for (i in 0 until childCount) { val v = getChildAt(i); val p = v.layoutParams as Yer; val x = (p.x * (hg + ara)).toInt(); val y = (p.y * (hb + ara)).toInt(); v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight) } }
}

/** Yatay kaydırmayı yakalar (sayfanın dikey kaydırmasını bozmaz). */
@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
class YanaKaydir(ctx: Context, private val oldu: (Int) -> Unit) : FrameLayout(ctx) {
    private var x0 = 0f; private var y0 = 0f; private val esik = ViewConfiguration.get(ctx).scaledTouchSlop
    private fun yatay(e: MotionEvent) = abs(e.x - x0) > esik && abs(e.x - x0) > abs(e.y - y0) * 1.4f
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean { if (e.actionMasked == MotionEvent.ACTION_DOWN) { x0 = e.x; y0 = e.y }; return e.actionMasked == MotionEvent.ACTION_MOVE && yatay(e) }
    override fun onTouchEvent(e: MotionEvent): Boolean { val cocuk = getChildAt(0)
        when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y }
            MotionEvent.ACTION_MOVE -> if (yatay(e)) { parent.requestDisallowInterceptTouchEvent(true); cocuk?.translationX = (e.x - x0) * .6f; cocuk?.rotation = (e.x - x0) / width * 4f }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { val dx = e.x - x0; if (e.actionMasked == MotionEvent.ACTION_UP && yatay(e) && abs(dx) > width * .16f) oldu(if (dx < 0) 1 else -1) else cocuk?.animate()?.translationX(0f)?.rotation(0f)?.setDuration(150)?.start() } }
        return true }
}

/**
 * Bir temanın ana sayfa gövdesi. Etkinlikten yalnız [veri] ve [git] ile haberleşir.
 * [git] hedefleri sayfa numaraları: 1 Görseller, 4 Vakitler, 6 Kur'an'a devam, 7 Kıble, 8 Zikirmatik, 9 Widget, 17 Kaza namazı.
 */
@SuppressLint("SetTextI18n")
class TemaAna(private val ctx: Context, private val no: Int, private val veri: Veri, private val simdi: () -> Calendar = { Calendar.getInstance() }, private val git: (Int) -> Unit) {
    class Veri(val kibleAci: Float, val zikir: String, val sure: String, val ayet: (Calendar, Int) -> Soz?, val foto: (ImageView) -> Unit, val ustBosluk: Int, val ekranBoy: Int, val ayetAc: (String) -> Unit, val yenile: () -> Unit, val kaza: String?)
    private val d = ctx.resources.displayMetrics.density
    private fun px(v: Number) = (v.toFloat() * d).roundToInt()
    private var sn = Vakit.sonraki(ctx, simdi())
    private val tikler = ArrayList<(Calendar) -> Unit>()
    /** Yatsıdan sonra vakitler yarınındır ama tarih bugünün tarihidir. */
    private val hicri get() = Vakit.gun(ctx, simdi()).hicri

    /** Saniyede bir çağrılır; vakit değişince sayfa baştan kurulur. */
    fun tik() { val k = simdi(); val s = Vakit.sonraki(ctx, k); if (s.i != sn.i || s.gun.tarih != sn.gun.tarih) { veri.yenile(); return }; sn = s; tikler.forEach { it(k) } }

    // ---------- Parçalar ----------
    private fun yazi(s: CharSequence, sp: Float, renk: Int, kl: Int = 500, orta: Boolean = false) = TextView(ctx).apply { text = s; textSize = sp; setTextColor(renk); typeface = Yazi.tf(ctx, kl); includeFontPadding = false; fontFeatureSettings = Yazi.ESIT_RAKAM; if (orta) gravity = Gravity.CENTER }
    /** Yazı kutuya sığmazsa küçülür. */
    private fun TextView.sigdir(enAz: Int, enCok: Int) = apply { maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(enAz, enCok, 1, TypedValue.COMPLEX_UNIT_SP) }
    private fun sekil(renk: Int, r: Number, cerceve: Int = 0, kl: Number = 1) = GradientDrawable().apply { setColor(renk); cornerRadius = px(r).toFloat(); if (cerceve != 0) setStroke(max(1, px(kl)), cerceve) }
    private fun dikey(orta: Boolean = false) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; if (orta) gravity = Gravity.CENTER_HORIZONTAL }
    private fun yatay() = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun lp(w: Int = MATCH_PARENT, h: Int = WRAP_CONTENT, ust: Number = 0, yan: Number = 0, agir: Float = 0f) = LinearLayout.LayoutParams(w, h, agir).apply { topMargin = px(ust); marginStart = px(yan); marginEnd = px(yan) }
    private fun tus(v: View, hedef: Int, ad: String? = null) = v.apply { if (ad != null) contentDescription = ad; setOnClickListener { git(hedef) } }
    private fun ayetTus(v: View, a: Soz) = v.apply { setOnClickListener { veri.ayetAc(a.kaynak) } }
    private fun kalan(kucuk: Float): CharSequence { val b = SpannableStringBuilder(); fun e(n: Int, o: String) { b.append("$n"); val i = b.length; b.append(" $o"); b.setSpan(RelativeSizeSpan(kucuk), i, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        if (sn.kalanDk >= 60) { e(sn.kalanDk / 60, "sa"); if (sn.kalanDk % 60 > 0) { b.append(" "); e(sn.kalanDk % 60, "dk") } } else if (sn.kalanDk > 0) e(sn.kalanDk, "dk") else b.append("şimdi"); return b }
    private val yonelme = arrayOf("İmsaka", "Güneşe", "Öğleye", "İkindiye", "Akşama", "Yatsıya")
    private fun ustSatir(renk: Int) = yatay().apply {
        addView(tus(yazi(Vakit.yerAdi(ctx), 15f, renk, 550).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; minHeight = px(44); gravity = Gravity.CENTER_VERTICAL; compoundDrawablePadding = px(3); setCompoundDrawablesWithIntrinsicBounds(IgneSimge(renk, px(17).toFloat()), null, null, null) }, 4), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(yazi(hicri, 15f, renk, 550)) }
    private fun ayetKutu(renk: Int, soluk: Int, sp: Float, orta: Boolean, enCok: Int = 170): View? { val a = veri.ayet(simdi(), enCok) ?: return null
        return ayetTus(dikey(orta).apply { addView(yazi("“${a.metin}”", sp, renk, 500, orta).apply { setLineSpacing(0f, 1.18f) }); addView(yazi(a.kaynak, 13f, soluk, 500, orta).apply { setPadding(0, px(8), 0, 0) }) }, a) }
    private val YON = listOf("Kuzey", "Kuzeydoğu", "Doğu", "Güneydoğu", "Güney", "Güneybatı", "Batı", "Kuzeybatı")
    private val aci get() = "%.0f°".format(veri.kibleAci)

    fun kur(): View = when (no) { 0 -> gokyuzu(); 1 -> kadran(); 2 -> sade(); 3 -> mozaik(); else -> takvim() }

    // ---------- 0 · Gökyüzü ----------
    private fun gokyuzu(): View {
        val i = (sn.i + 5) % 6; val gece = i == 5 || i == 0 || i == 4; val taban = px(118)
        val kok = object : LinearLayout(ctx) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG)
            init { setWillNotDraw(false); orientation = VERTICAL }
            override fun onDraw(c: Canvas) { val w = width.toFloat(); val y = (height - taban).toFloat()
                p.shader = LinearGradient(0f, 0f, 0f, y, TemaCizim.gokyuzu(i), floatArrayOf(0f, .34f, .62f, .84f, 1f), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, y, p); p.shader = null
                if (gece) { var r = 7L; fun n(): Float { r = (r * 9301 + 49297) % 233280; return r / 233280f }; for (j in 0 until 80) { val sx = n() * w; val sy = n() * y * .55f; p.color = saydam(0xFFFFFF, 90 + j % 5 * 30); c.drawCircle(sx, sy, d * if (j % 7 == 0) 1.4f else .8f, p) } }
                TemaCizim.cami(c, w, y, TemaCizim.ZEMIN_GECE); p.color = TemaCizim.ZEMIN_GECE; c.drawRect(0f, y - 1, w, height.toFloat(), p) } }
        kok.minimumHeight = veri.ekranBoy; kok.setPadding(px(18), veri.ustBosluk + px(8), px(18), taban + px(156))
        kok.addView(ustSatir(Color.WHITE))
        kok.addView(yazi("${yonelme[sn.i]} kalan", 19f, Color.WHITE, 450, true), lp(ust = 22))
        val b = yazi(kalan(.36f), 92f, Color.WHITE, 250, true).sigdir(40, 92); kok.addView(tus(b, 4), lp(h = px(112))); tikler += { b.text = kalan(.36f) }
        val y = object : View(ctx) { override fun onDraw(c: Canvas) { val k = simdi(); TemaCizim.yay(c, ctx, 0f, 0f, width.toFloat(), height.toFloat(), sn.gun.v, sn.i, TemaCizim.simdiDk(ctx, sn, k), 13.5f * d, 3f * d) } }
        kok.addView(tus(y, 4, "Vakitler: " + (0..5).joinToString { "${Vakit.ADLAR[it]} ${sn.gun.v[it]}" }), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = px(14) }); y.minimumHeight = px(210); tikler += { y.invalidate() }
        kok.addView(yatay().apply { listOf(Triple("Kıble $aci", 7, Simge.KIBLE), Triple("Zikir", 8, Simge.ZIKIR), Triple("Kur'an", 6, Simge.KITAP)).forEachIndexed { j, (ad, h, s) ->
            addView(tus(yatay().apply { gravity = Gravity.CENTER; background = sekil(0x4D1A0F3D, 24, 0x66FFFFFF); addView(Simge.gorunum(ctx, s, Color.WHITE), LinearLayout.LayoutParams(px(18), px(18)).apply { marginEnd = px(6) }); addView(yazi(ad, 14f, Color.WHITE, 600)) }, h, ad), LinearLayout.LayoutParams(0, px(48), if (j == 0) 1.25f else 1f).apply { if (j > 0) marginStart = px(8) }) } }, lp(ust = 14))
        veri.kaza?.let { kz -> kok.addView(tus(yatay().apply { gravity = Gravity.CENTER; background = sekil(0x4D1A0F3D, 24, 0x66FFFFFF); addView(Simge.gorunum(ctx, Simge.KAZA, Color.WHITE), LinearLayout.LayoutParams(px(18), px(18)).apply { marginEnd = px(8) }); addView(yazi("Kaza namazı · $kz", 14f, Color.WHITE, 600)) }, 17), lp(h = px(48), ust = 8)) }
        return dikey().apply { addView(kok, lp()); ayetKutu(Color.WHITE, 0xFFCFC6F0.toInt(), 18f, true)?.let { addView(it, lp(ust = 6, yan = 24)) } }
    }

    // ---------- 1 · Kadran ----------
    private fun kadran(): View = dikey().apply {
        val T = TemaCizim.TURUNCU; val gri = 0xFFC9C9CE.toInt(); setPadding(px(22), veri.ustBosluk + px(8), px(22), 0); addView(ustSatir(gri))
        val alan = FrameLayout(ctx); val cap = min(ctx.resources.displayMetrics.widthPixels - px(44), px(350))
        val kd = object : View(ctx) { override fun onDraw(c: Canvas) = TemaCizim.kadran(c, ctx, width / 2f, height / 2f, min(width, height) / 2f * .965f, sn.gun.v, sn.i, simdi(), T, true) }; alan.addView(kd, FrameLayout.LayoutParams(cap, cap, Gravity.CENTER)); tikler += { kd.invalidate() }
        val ic = dikey(true); ic.addView(yazi("${sn.ad} ${sn.saat}", 17f, gri, 550, true)); val b = yazi(kalan(.6f), 44f, Color.WHITE, 650, true).sigdir(20, 44); ic.addView(b, lp(h = px(58))); tikler += { b.text = kalan(.6f) }; ic.addView(yazi("kaldı", 15f, T, 600, true))
        alan.addView(ic, FrameLayout.LayoutParams((cap * .56f).toInt(), WRAP_CONTENT, Gravity.CENTER)); addView(tus(alan, 4), lp(ust = 6))
        addView(View(ctx).apply { setBackgroundColor(0xFF2C2C30.toInt()) }, lp(h = max(1, px(1)), ust = 16))
        for (s in 0..1) addView(yatay().apply { for (j in 0..2) { val i = s * 3 + j; val sec = i == sn.i
            addView(dikey().apply { addView(yazi(Vakit.ADLAR[i], 14.5f, if (sec) T else gri, 550)); addView(yazi(sn.gun.v[i], 24f, if (sec) T else Color.WHITE, 650).apply { setPadding(0, px(4), 0, 0) }) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) } }.also { tus(it, 4) }, lp(ust = 16))
        addView(yatay().apply { listOf(Triple("Kıble", aci, 7), Triple("Zikir", veri.zikir, 8), Triple("Kur'an", veri.sure, 6)).forEachIndexed { j, (ad, dg, h) ->
            addView(tus(dikey(true).apply { gravity = Gravity.CENTER; setPadding(px(10), 0, px(10), 0); background = sekil(0xFF121214.toInt(), 36, 0xFF3A3A40.toInt()); addView(yazi(ad, 13f, gri, 500, true)); addView(yazi(dg, 16f, Color.WHITE, 650, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, px(4), 0, 0) }) }, h), LinearLayout.LayoutParams(0, px(68), 1f).apply { if (j > 0) marginStart = px(10) }) } }, lp(ust = 20))
        veri.kaza?.let { kz -> addView(tus(yatay().apply { setPadding(px(22), 0, px(22), 0); background = sekil(0xFF121214.toInt(), 30, 0xFF3A3A40.toInt()); addView(yazi("Kaza namazı", 15f, Color.WHITE, 650), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(yazi("$kz  ›", 15f, T, 600)) }, 17), lp(h = px(56), ust = 10)) }
        ayetKutu(0xFFEDEDEF.toInt(), 0xFFA8A8AE.toInt(), 17f, true)?.let { addView(it, lp(ust = 26, yan = 6)) }
    }

    // ---------- 2 · Sade ----------
    private fun sade(): View = dikey().apply {
        val mor = 0xFF8F7BFF.toInt(); val gri = 0xFFA5A5AB.toInt(); setPadding(px(24), veri.ustBosluk + px(20), px(24), 0)
        addView(yazi("${yonelme[sn.i]} kalan", 18f, gri, 500))
        val r = LinearLayout(ctx).apply { gravity = Gravity.BOTTOM }
        val b = yazi("", 130f, Color.WHITE, 800).apply { maxLines = 1; letterSpacing = -.05f }; val birim = yazi("", 22f, Color.WHITE, 600).apply { setPadding(px(10), 0, 0, px(22)) }
        val yaz = { val s = sn.kalanDk >= 60; b.textSize = if (sn.kalanDk >= 600) 92f else if (s) 104f else 132f; b.text = if (s) "%d:%02d".format(sn.kalanDk / 60, sn.kalanDk % 60) else "${sn.kalanDk}"; birim.text = if (s) "saat" else "dakika" }; yaz(); tikler += { yaz() }
        r.addView(b); r.addView(birim); addView(tus(r, 4), lp(ust = 2))
        val cz = object : LinearLayout(ctx) { private val p = Paint(Paint.ANTI_ALIAS_FLAG)
            init { orientation = VERTICAL; setWillNotDraw(false) }
            override fun onDraw(c: Canvas) { val x = 9 * d; val bh = height / 6f; val y0 = bh / 2; p.strokeWidth = 2.5f * d; p.color = 0xFF36363B.toInt(); c.drawLine(x, y0, x, height - y0, p)
                val gecen = if (sn.i == 0) 0f else (sn.i - 1 + WidgetCizim.sure(ctx, sn, simdi()).first) * bh; p.color = mor; if (gecen > 0) c.drawLine(x, y0, x, y0 + gecen, p)
                for (i in 0 until 6) { val sec = i == sn.i; p.color = if (sec) Color.WHITE else if (i < sn.i) mor else 0xFF5A5A60.toInt(); c.drawCircle(x, y0 + i * bh, d * if (sec) 8f else 5.5f, p) } } }
        for (i in 0 until 6) { val sec = i == sn.i; val rn = if (sec) Color.WHITE else if (i < sn.i) 0xFF85858B.toInt() else 0xFFE6E6EA.toInt(); val sp = if (sec) 27f else 21f; val kl = if (sec) 800 else 500
            cz.addView(yatay().apply { setPadding(px(36), 0, 0, 0); addView(yazi(Vakit.ADLAR[i], sp, rn, kl), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(yazi(sn.gun.v[i], sp, rn, kl)) }, LinearLayout.LayoutParams(MATCH_PARENT, px(56))) }
        tikler += { cz.invalidate() }; addView(tus(cz, 4), lp(ust = 14))
        addView(yazi(listOf(Vakit.yerAdi(ctx), hicri).filter { it.isNotBlank() }.joinToString("  ·  "), 15f, gri, 500), lp(ust = 16))
        (listOf(Triple("Kıble", aci, 7), Triple("Zikirmatik", veri.zikir, 8), Triple("Kur'an", veri.sure, 6)) + listOfNotNull(veri.kaza?.let { Triple("Kaza namazı", it, 17) })).forEachIndexed { j, (ad, dg, h) ->
            addView(View(ctx).apply { setBackgroundColor(0xFF242428.toInt()) }, lp(h = max(1, px(1)), ust = if (j == 0) 18 else 0))
            addView(tus(yatay().apply { addView(yazi(ad, 19f, Color.WHITE, 600), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(yazi("$dg  ›", 17f, gri, 500)) }, h), lp(h = px(58))) }
        ayetKutu(Color.WHITE, gri, 20f, false)?.let { addView(it, lp(ust = 20)) }
    }

    // ---------- 3 · Mozaik ----------
    private val KUTULAR = linkedMapOf("vakit" to listOf("3x2", "2x2", "4x2"), "kible" to listOf("1x1", "2x1"), "zikir" to listOf("1x1", "2x1"), "vakitler" to listOf("2x2", "4x1", "4x2"),
        "kilit" to listOf("2x3", "2x2", "4x2"), "kuran" to listOf("2x1", "4x1"), "ayet" to listOf("4x1", "4x2", "2x2"), "widget" to listOf("1x1", "2x1"), "kaza" to listOf("4x1", "2x1", "1x1"))
    private val KUTU_AD = mapOf("vakit" to "Sıradaki vakit", "kible" to "Kıble", "zikir" to "Zikirmatik", "vakitler" to "Vakitler", "kilit" to "Kilit ekranım", "kuran" to "Kur'an", "ayet" to "Günün ayeti", "widget" to "Widget", "kaza" to "Kaza namazı")
    private val ILK = "vakit:3x2,kible:1x1,zikir:1x1,vakitler:2x2,kilit:2x3,kuran:2x1,kaza:4x1,ayet:4x1"
    private val mz get() = ctx.getSharedPreferences("mozaik", Context.MODE_PRIVATE)
    private fun oku(): MutableList<Pair<String, String>> { fun coz(s: String) = s.split(',').mapNotNull { val a = it.split(':'); if (a.size == 2 && KUTULAR[a[0]]?.contains(a[1]) == true) a[0] to a[1] else null }.distinctBy { it.first }.toMutableList()
        return coz(mz.getString("duzen", ILK)!!).ifEmpty { coz(ILK) } }
    private fun mozaik(): View {
        val koyu = 0xFF1D1B3A.toInt(); val soluk = 0xFF55546F.toInt(); val mor = 0xFF4F46E5.toInt(); val kok = dikey().apply { setPadding(px(16), veri.ustBosluk + px(12), px(16), 0) }
        var duzenle = duzenleniyor
        fun kaydet(l: List<Pair<String, String>>) { mz.edit().putString("duzen", l.joinToString(",") { "${it.first}:${it.second}" }).apply() }
        fun kutu(id: String, en: Int, boy: Int): View {
            val f = FrameLayout(ctx).apply { background = sekil(0xE0FFFFFF.toInt(), 24, Color.WHITE); elevation = px(2).toFloat(); clipToOutline = true }
            val ic = dikey().apply { setPadding(px(14), px(12), px(14), px(12)) }; var hedef = 4; var kaynak: Soz? = null
            fun kucuk(s: Int, buyuk: String, ad: String) { if (en == 1) { ic.setPadding(px(4), 0, px(4), 0); ic.gravity = Gravity.CENTER; ic.addView(Simge.gorunum(ctx, s, mor), LinearLayout.LayoutParams(px(26), px(26))); ic.addView(yazi(buyuk, 16f, koyu, 750, true).sigdir(12, 16), lp(h = px(22), ust = 3)); ic.addView(yazi(ad, 12.5f, soluk, 550, true).apply { maxLines = 1 }) }
                else { ic.orientation = LinearLayout.HORIZONTAL; ic.gravity = Gravity.CENTER_VERTICAL; ic.addView(Simge.gorunum(ctx, s, mor), LinearLayout.LayoutParams(px(32), px(32)).apply { marginEnd = px(10) }); ic.addView(dikey().apply { addView(yazi(ad, 13f, soluk, 550).apply { maxLines = 1 }); addView(yazi(buyuk, 18f, koyu, 750).sigdir(13, 18), lp(h = px(24))) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) } }
            when (id) {
                "vakit" -> { f.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF5558E8.toInt(), 0xFF8452E6.toInt())).apply { cornerRadius = px(24).toFloat() }; ic.setPadding(px(18), px(16), px(18), px(14))
                    ic.addView(yazi("Sıradaki vakit", 15f, Color.WHITE, 500)); ic.addView(yazi(sn.ad, 38f, Color.WHITE, 800).sigdir(22, 38), lp(h = px(48))); ic.addView(yazi(sn.saat, 20f, Color.WHITE, 650)); ic.addView(View(ctx), LinearLayout.LayoutParams(1, 0, 1f))
                    val b = yazi(kalan(.75f), 27f, Color.WHITE, 800).sigdir(16, 27).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }; ic.addView(b, lp(h = px(34))); tikler += { b.text = kalan(.75f) } }
                "kible" -> { hedef = 7; kucuk(Simge.KIBLE, if (en == 1) aci else "$aci ${YON[Math.round(veri.kibleAci / 45f) % 8]}", "Kıble") }
                "zikir" -> { hedef = 8; kucuk(Simge.ZIKIR, veri.zikir, if (en == 1) "Zikir" else "Zikirmatik") }
                "kuran" -> { hedef = 6; kucuk(Simge.KITAP, veri.sure + if (en > 2) " Sûresi" else "", if (en > 2) "Kur'an okumaya devam et" else "Kur'an") }
                "kaza" -> { hedef = 17; kucuk(Simge.KAZA, veri.kaza ?: "", if (en == 1) "Kaza" else "Kaza namazı") }
                "widget" -> { hedef = 9; kucuk(Simge.WIDGET, if (en == 1) "Ekle" else "Ana ekrana ekle", "Widget") }
                "vakitler" -> if (en == 2) { ic.setPadding(px(14), px(8), px(14), px(8)); for (i in 0 until 6) { val sec = i == sn.i; val rn = if (sec) mor else koyu; ic.addView(yatay().apply { addView(yazi(Vakit.ADLAR[i], 15.5f, rn, if (sec) 800 else 500), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(yazi(sn.gun.v[i], 15.5f, rn, if (sec) 800 else 600)) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)) } }
                    else { ic.setPadding(px(8), px(8), px(8), px(8)); val sat = if (boy == 1) 1 else 2; for (s in 0 until sat) ic.addView(yatay().apply { for (i in s * 6 / sat until (s + 1) * 6 / sat) { val sec = i == sn.i
                        addView(dikey(true).apply { gravity = Gravity.CENTER; if (sec) background = sekil(mor, 16); addView(yazi(Vakit.ADLAR[i], if (sat == 1) 12.5f else 15f, if (sec) Color.WHITE else soluk, 550, true)); addView(yazi(sn.gun.v[i], if (sat == 1) 15f else 22f, if (sec) Color.WHITE else koyu, 750, true).apply { setPadding(0, px(3), 0, 0) }) }, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)) } }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)) }
                "ayet" -> veri.ayet(simdi(), if (boy == 1) 125 else 170)?.let { a -> kaynak = a; ic.addView(yazi("“${a.metin}”", 17f, koyu, 500).apply { gravity = Gravity.CENTER_VERTICAL; setAutoSizeTextTypeUniformWithConfiguration(12, if (boy == 1) 15 else 19, 1, TypedValue.COMPLEX_UNIT_SP) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)); ic.addView(yazi(a.kaynak, 12.5f, soluk, 550).apply { maxLines = 1 }) }
                else -> { hedef = 1; f.addView(ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; veri.foto(this) }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); ic.gravity = Gravity.BOTTOM; ic.setPadding(px(8), px(8), px(8), px(8))
                    ic.addView(dikey().apply { background = sekil(0xEBFFFFFF.toInt(), 16); setPadding(px(12), px(8), px(12), px(8)); addView(yazi("Kilit ekranım", 15f, koyu, 750)); addView(yazi("Değiştir", 13f, soluk, 500).apply { setPadding(0, px(2), 0, 0) }) }) } }
            f.addView(ic, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); if (!duzenle) return kaynak?.let { ayetTus(f, it) } ?: tus(f, hedef, KUTU_AD[id].takeIf { id == "kilit" })
            return f }
        fun ciz() { kok.removeAllViews(); tikler.clear(); val l = oku()
            kok.addView(yatay().apply { addView(dikey().apply { addView(yazi(if (duzenle) "Kutuları düzenle" else if (simdi().get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY) "Hayırlı cumalar" else "Huzur Vakti", 26f, koyu, 800)); addView(tus(yazi(if (duzenle) "Yeri, boyu ve hangilerinin görüneceği" else "${Vakit.yerAdi(ctx)} · $hicri", 14f, soluk, 500).apply { setPadding(0, px(5), 0, 0) }, 4)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(yazi(if (duzenle) "Bitti" else "Düzenle", 15f, if (duzenle) Color.WHITE else mor, 700, true).apply { background = sekil(if (duzenle) mor else 0xF2FFFFFF.toInt(), 22); setPadding(px(18), 0, px(18), 0); setOnClickListener { duzenle = !duzenle; duzenleniyor = duzenle; ciz() } }, LinearLayout.LayoutParams(WRAP_CONTENT, px(44))) })
            val m = MozaikKap(ctx, 4, px(10), 1.06f).apply { clipChildren = false }; kok.addView(m, lp(ust = 16))
            l.forEachIndexed { i, (id, b) -> if (id == "kaza" && veri.kaza == null) return@forEachIndexed; val (en, boy) = b.split('x').map { it.toInt() }; val f = kutu(id, en, boy) as FrameLayout
                if (duzenle) { fun s(y: List<Pair<String, String>>) { kaydet(y); ciz() }
                    val pn = dikey(true).apply { gravity = Gravity.CENTER; background = sekil(0x8C1D1B3A.toInt(), 24); isClickable = true }; val ad = KUTU_AD[id]
                    val dg = listOf<Triple<String, String, () -> Unit>>(Triple("‹", "$ad: öne al", { if (i > 0) s(l.toMutableList().apply { add(i - 1, removeAt(i)) }) }), Triple("›", "$ad: sona al", { if (i < l.size - 1) s(l.toMutableList().apply { add(i + 1, removeAt(i)) }) }),
                        Triple("⤢", "$ad: boyunu değiştir", { val bl = KUTULAR[id]!!; s(l.toMutableList().apply { set(i, id to bl[(bl.indexOf(b) + 1) % bl.size]) }) }), Triple("✕", "$ad: kaldır", { if (l.size > 1) s(l.filterIndexed { j, _ -> j != i }) }))
                    for (r in dg.chunked(if (en == 1 || boy > 1 && en == 2) 2 else 4)) pn.addView(LinearLayout(ctx).apply { r.forEach { (y, a, t) -> addView(yazi(y, 20f, koyu, 700, true).apply { contentDescription = a; background = sekil(0xF2FFFFFF.toInt(), 18); setOnClickListener { t() } }, LinearLayout.LayoutParams(px(37), px(37)).apply { setMargins(px(1.5f), px(1.5f), px(1.5f), px(1.5f)) }) } }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                    f.addView(pn, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
                m.koy(f, en, boy) }
            if (duzenle) { val gizli = KUTULAR.keys.filter { k -> l.none { it.first == k } && (k != "kaza" || veri.kaza != null) }
                if (gizli.isNotEmpty()) { kok.addView(yazi("Eklenebilecek kutular", 16f, koyu, 700), lp(ust = 20)); gizli.chunked(2).forEach { r -> kok.addView(LinearLayout(ctx).apply { r.forEachIndexed { j, id -> addView(yazi("+ ${KUTU_AD[id]}", 15f, mor, 700, true).apply { background = sekil(0xF2FFFFFF.toInt(), 22); setOnClickListener { kaydet(l + (id to KUTULAR[id]!![0])); ciz() } }, LinearLayout.LayoutParams(0, px(48), 1f).apply { if (j > 0) marginStart = px(10) }) }; if (r.size == 1) addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f)) }, lp(ust = 10)) } }
                kok.addView(yazi("İlk düzene dön", 15f, soluk, 650, true).apply { minHeight = px(48); setOnClickListener { mz.edit().remove("duzen").apply(); ciz() } }, lp(ust = 12)) } }
        ciz(); return kok
    }

    // ---------- 4 · Takvim yaprağı ----------
    private fun takvim(): View {
        val kok = dikey().apply { setPadding(px(22), veri.ustBosluk + px(14), px(22), 0) }; var gun = acikGun; val alt = yatay(); val tr = Locale("tr")
        lateinit var kap: YanaKaydir
        fun yaprak(): View { val k = simdi().apply { add(Calendar.DAY_OF_MONTH, gun) }; val bugun = gun == 0; val g = Vakit.gun(ctx, k); val sira = if (bugun && sn.gun.tarih == g.tarih) sn.i else -1; val K = TemaCizim.KIRMIZI; val L = TemaCizim.LACIVERT
            return dikey(true).apply { background = object : Drawable() { private val p = Paint(Paint.ANTI_ALIAS_FLAG)
                    override fun draw(c: Canvas) { val b = RectF(bounds); val r = 9 * d; for ((o, rn) in listOf(8f to 0xFFCFC5AC.toInt(), 4f to 0xFFE7DFCB.toInt(), 0f to TemaCizim.KAGIT)) { p.color = rn; c.drawRoundRect(RectF(b.left, b.top, b.right, b.bottom - (8 - o) * d), r, r, p) }; c.drawRect(b.left, b.top, b.right, b.top + 20 * d, p) }
                    override fun setAlpha(a: Int) {} ; override fun setColorFilter(f: ColorFilter?) {}
                    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT }
                addView(yatay().apply { setBackgroundColor(K); setPadding(px(18), px(11), px(18), px(11)); addView(yazi(TemaCizim.AYLAR[k.get(Calendar.MONTH)].uppercase(tr), 26f, Color.WHITE, 750), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(yazi("${k.get(Calendar.YEAR)}", 26f, Color.WHITE, 750)) }, lp())
                val saatBoy = ctx.resources.displayMetrics.let { min(20f, (it.widthPixels / d - 70) / 6 * .37f * d / it.scaledDensity) }; val h = g.hicri.trim().split(' ')
                addView(yatay().apply { addView(yazi(if (h.size >= 3) h.dropLast(1).joinToString(" ") + "\n" + h.last() else g.hicri, 17f, L, 600, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(yazi("${k.get(Calendar.DAY_OF_MONTH)}", 140f, K, 800, true).apply { letterSpacing = -.02f }); addView(tus(yazi(Vakit.yerAdi(ctx).replace(", ", "\n"), 17f, L, 600, true), 4), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }, lp(ust = -6, yan = 8))
                addView(yazi(TemaCizim.GUNLER[k.get(Calendar.DAY_OF_WEEK) - 1].uppercase(tr), 30f, L, 750, true).apply { letterSpacing = .12f }, lp(ust = -14))
                addView(LinearLayout(ctx).apply { background = sekil(0, 0, L, 1.5f); setPadding(px(1.5f), px(1.5f), px(1.5f), px(1.5f)); for (i in 0 until 6) { val sec = i == sira
                    if (i > 0) addView(View(ctx).apply { setBackgroundColor(0x551D2B52) }, LinearLayout.LayoutParams(max(1, px(1)), MATCH_PARENT))
                    addView(dikey(true).apply { setPadding(0, px(8), 0, px(8)); if (sec) setBackgroundColor(L); addView(yazi(Vakit.ADLAR[i], 15f, if (sec) Color.WHITE else L, 600, true).apply { maxLines = 1 }); addView(yazi(g.v[i], saatBoy, if (sec) Color.WHITE else L, 750, true).apply { maxLines = 1; setPadding(0, px(3), 0, 0) }) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) } }.also { tus(it, 4) }, lp(ust = 14, yan = 8))
                if (bugun) { fun s() = SpannableStringBuilder("${yonelme[sn.i]} ").apply { val i = length; append(if (sn.kalanDk >= 60) Vakit.kalanYazi(sn.kalanDk) else if (sn.kalanDk > 0) "${sn.kalanDk} dakika" else "şimdi"); setSpan(android.text.style.ForegroundColorSpan(K), i, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
                    val b = yazi(s(), 29f, L, 750, true); addView(b, lp(ust = 18)); tikler += { b.text = s() } }
                veri.ayet(k, 170)?.let { a -> addView(object : View(ctx) { val p = Paint().apply { color = 0x881D2B52.toInt(); style = Paint.Style.STROKE; strokeWidth = d; pathEffect = DashPathEffect(floatArrayOf(4 * d, 4 * d), 0f) }; override fun onDraw(c: Canvas) = c.drawLine(0f, height / 2f, width.toFloat(), height / 2f, p) }, lp(h = px(2), ust = 16, yan = 22))
                    addView(ayetTus(dikey(true).apply { addView(yazi("“${a.metin}”", if (a.metin.length > 110) 19f else 21.5f, L, 550, true).apply { setLineSpacing(0f, 1.1f) }); addView(yazi(a.kaynak, 15f, 0xFF4F5A78.toInt(), 550, true).apply { setPadding(0, px(8), 0, 0) }) }, a), lp(ust = 14, yan = 20)) }
                setPadding(0, 0, 0, px(30)) } }
        fun git2(y: Int, ilk: Boolean = false) { if (!ilk) { if (y != 0 && abs(gun + y) > 25) return; gun = if (y == 0) 0 else gun + y; acikGun = gun }; tikler.clear(); val eski = kap.getChildAt(0); eski?.animate()?.cancel(); kap.removeAllViews(); val yn = yaprak(); kap.addView(yn); yn.translationX = (if (y < 0) -1 else 1) * px(60).toFloat(); yn.alpha = .2f; yn.animate().translationX(0f).alpha(1f).setDuration(180).start()
            alt.removeAllViews(); listOf(Triple("‹  Önceki", -1, true), Triple("Bugün", 0, gun != 0), Triple("Sonraki  ›", 1, true)).forEach { (ad, a, gor) -> alt.addView(yazi(if (gor) ad else "Yaprağı kaydırın", 17f, if (gor) Color.WHITE else 0xFFC3CBE0.toInt(), 650, true).apply { minHeight = px(48); if (gor) setOnClickListener { git2(a) } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, if (a == 0) 1.4f else 1f)) } }
        kap = YanaKaydir(ctx) { git2(it) }.apply { clipChildren = false }
        kok.clipChildren = false; kok.clipToPadding = false
        kok.addView(View(ctx).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFFF0D27A.toInt(), 0xFFA87D1F.toInt())).apply { cornerRadius = px(5).toFloat() } }, lp(h = px(22)).apply { bottomMargin = -px(4) })
        kok.addView(kap, lp(yan = 5)); kok.addView(alt, lp(ust = 6)); git2(0, true); kap.getChildAt(0)?.let { it.animate().cancel(); it.translationX = 0f; it.alpha = 1f }
        kok.addView(yatay().apply { listOf(Triple("Kıble", aci, 7), Triple("Zikir", veri.zikir, 8), Triple("Kur'an", veri.sure, 6)).forEachIndexed { j, (ad, dg, h) ->
            addView(tus(dikey(true).apply { gravity = Gravity.CENTER; setPadding(px(6), 0, px(6), 0); background = sekil(TemaCizim.KAGIT, 8); addView(yazi(ad, 15f, 0xFF4F5A78.toInt(), 600, true)); addView(yazi(dg, 20f, TemaCizim.LACIVERT, 750, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, px(3), 0, 0) }) }, h), LinearLayout.LayoutParams(0, px(68), 1f).apply { if (j > 0) marginStart = px(10) }) } }, lp(ust = 8, yan = 5))
        return kok
    }

    companion object {
        const val MENU_BOY = 62
        // Sayfa arka planda yenilenince (vakitler inince) açık yaprak ve düzenleme kipi kapanmasın
        private var acikGun = 0; private var duzenleniyor = false
        fun sifirla() { acikGun = 0; duzenleniyor = false }
        /** Alt menü: her temada başka biçim. Yüzmeyen menülerde telefonun alt çubuğu payını etkinlik ekler. */
        fun menu(ctx: Context, no: Int, secili: Int, tik: (Int) -> Unit): View {
            val d = ctx.resources.displayMetrics.density; fun px(v: Number) = (v.toFloat() * d).roundToInt()
            val ad = when (no) { 2 -> listOf("Ana", "Görsel", "Ayet", "Vakit", "Ayar"); 4 -> listOf("Takvim", "Görseller", "Ayetler", "Vakitler", "Ayarlar"); else -> listOf("Ana", "Görseller", "Ayetler", "Vakitler", "Ayarlar") }
            val simge = intArrayOf(Simge.EV, Simge.GORSEL, Simge.KITAP, Simge.VAKIT, Simge.AYAR); val yuzen = no == 0 || no == 3
            val sec = intArrayOf(Color.WHITE, TemaCizim.TURUNCU, Color.WHITE, 0xFF4F46E5.toInt(), TemaCizim.KIRMIZI)[no]; val dis = intArrayOf(0xFFD9D2F5.toInt(), 0xFFA6A6AC.toInt(), 0xFFA6A6AC.toInt(), 0xFF55546F.toInt(), TemaCizim.LACIVERT)[no]
            val m = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; isClickable = true
                background = GradientDrawable().apply { setColor(intArrayOf(0xFF352A66.toInt(), 0xFF0B0B0C.toInt(), Color.BLACK, Color.WHITE, TemaCizim.KAGIT)[no]); if (yuzen) { cornerRadius = px(if (no == 0) 33 else 24).toFloat(); setStroke(max(1, px(1)), if (no == 0) 0x59FFFFFF else 0xFFFFFFFF.toInt()) } }
                if (no == 3) elevation = px(8).toFloat(); setPadding(px(6), 0, px(6), 0) }
            for (i in 0 until 5) { val s = i == secili; val rn = if (s) sec else dis
                m.addView(object : LinearLayout(ctx) { private val p = Paint(Paint.ANTI_ALIAS_FLAG)
                    init { orientation = VERTICAL; gravity = Gravity.CENTER; setWillNotDraw(false); contentDescription = ad[i]; isSelected = s
                        if (no == 0 && s) background = GradientDrawable().apply { setColor(0x40FFFFFF); cornerRadius = px(27).toFloat() }
                        if (no != 2 && no != 4) addView(Simge.gorunum(ctx, simge[i], rn), LayoutParams(px(24), px(24)))
                        addView(TextView(ctx).apply { text = ad[i]; textSize = when (no) { 2 -> 16.5f; 4 -> 16f; else -> 12f }; includeFontPadding = false; maxLines = 1; setTextColor(rn); typeface = Yazi.tf(ctx, if (s) 750 else 550); gravity = Gravity.CENTER; if (no != 2 && no != 4) setPadding(0, px(4), 0, 0) }); setOnClickListener { tik(i) } }
                    override fun onDraw(c: Canvas) { if (s && (no == 1 || no == 4)) { p.color = sec; val g = px(15).toFloat(); if (no == 1) c.drawRect(width / 2f - g, 0f, width / 2f + g, 2.5f * d, p) else c.drawRect(width / 2f - g * 1.4f, height / 2f + 13 * d, width / 2f + g * 1.4f, height / 2f + 16 * d, p) } }
                }, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { if (no == 0) setMargins(px(1), px(5), px(1), px(5)) }) }
            return m
        }
    }
}
