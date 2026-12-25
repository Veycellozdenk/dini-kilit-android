package com.bizozdenkiz.kilit

import android.content.Context
import android.graphics.*
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Kilit ekranı vakit kartının on şablonu (Kart.kt'deki 11-20. görünümler). Ölçüler 1050 birim genişliğe göredir, karta sığacak biçimde büyütülür.
 * Renk seçilmemişse (oz) şablonun kendi renkleri, seçilmişse paletinki kullanılır.
 */
class KartSablon(private val ctx: Context, private val c: Canvas, private val r: WPalet, private val oz: Boolean, private val sn: Vakit.Sonraki, private val op: Int, private val oran: Float) {
    companion object {
        val AD = listOf("Revak", "Günün Renkleri", "Manzara", "Cami Levhası", "Kandiller", "Tespih", "Kitap", "Çini", "Çevirmeli Saat", "Seccade")
        private const val W = 1050f
        private val BOY = floatArrayOf(500f, 430f, 540f, 560f, 560f, 520f, 560f, 520f, 530f, 520f)
        /** Şablonun yüksekliği, genel karta (1050 × 393) göre. */
        fun boyKat(n: Int) = BOY[n] / 393f
        private fun s(x: Long) = x.toInt()
        val PALET = arrayOf(
            WPalet("Şablon", s(0xFF124A40), s(0xFF0A2E28), Color.WHITE, s(0xFFE2BE72), s(0xFF33230A)),
            WPalet("Şablon", s(0xFF3F97D8), s(0xFFE3A02F), Color.WHITE, s(0xFFEE6A4C), Color.WHITE),
            WPalet("Şablon", s(0xFF472560), s(0xFFC4486A), Color.WHITE, s(0xFFFFD48A), s(0xFF3B1535)),
            WPalet("Şablon", s(0xFF0D1117), s(0xFF0D1117), Color.WHITE, s(0xFFFFB52E), s(0xFF0D1117)),
            WPalet("Şablon", s(0xFF16243F), s(0xFF0B1326), Color.WHITE, s(0xFFE0B65E), s(0xFF3A2403)),
            WPalet("Şablon", s(0xFF2A160C), s(0xFF2A160C), Color.WHITE, s(0xFFF3CB7C), s(0xFF2A160C)),
            WPalet("Şablon", s(0xFFFBF4E0), s(0xFFF3E7C8), s(0xFF5B3A14), s(0xFF8C1D26), Color.WHITE),
            WPalet("Şablon", s(0xFFF4F1E6), s(0xFFF4F1E6), s(0xFF0B3C6A), s(0xFFC8402F), Color.WHITE),
            WPalet("Şablon", s(0xFF1B1D22), s(0xFF1B1D22), Color.WHITE, s(0xFFFF9F5A), s(0xFF2A1507)),
            WPalet("Şablon", s(0xFF7A1626), s(0xFF5A0E1B), Color.WHITE, s(0xFFE8C98A), s(0xFF5A0E1B)))
        /** Günün Renkleri: altı vaktin gök rengi (üst, alt, yazı). */
        private val GOK = arrayOf(intArrayOf(s(0xFF18224F), s(0xFF4A4B8C), Color.WHITE), intArrayOf(s(0xFFF08E6B), s(0xFFF9C98B), s(0xFF3A1B12)), intArrayOf(s(0xFF2B7FC0), s(0xFF5FB0DA), Color.WHITE),
            intArrayOf(s(0xFFE3A02F), s(0xFFF3CC6B), s(0xFF3A2406)), intArrayOf(s(0xFF6B2350), s(0xFFE8644A), Color.WHITE), intArrayOf(s(0xFF0B1030), s(0xFF2B2A63), Color.WHITE))
        /** Manzara: sıradaki vakte göre gökyüzü (üst, orta, ufuk), cami ve vurgu rengi. */
        private val MANZARA = arrayOf(intArrayOf(s(0xFF070B22), s(0xFF141C47), s(0xFF2C3A78), s(0xFF050817), s(0xFFFFE2A0)), intArrayOf(s(0xFF2B2A63), s(0xFFB0608A), s(0xFFFFB98A), s(0xFF2A1B42), s(0xFFFFCF9A)),
            intArrayOf(s(0xFF1C6AAE), s(0xFF55A6D8), s(0xFFCDEBF6), s(0xFF123A5C), s(0xFFFFDF8A)), intArrayOf(s(0xFF1F78BE), s(0xFF6FBBE2), s(0xFFFFEBBE), s(0xFF17415F), s(0xFFFFD36B)),
            intArrayOf(s(0xFF472560), s(0xFFC4486A), s(0xFFFFB765), s(0xFF3B1535), s(0xFFFFD48A)), intArrayOf(s(0xFF14143C), s(0xFF4B2B6E), s(0xFFB0507A), s(0xFF120C2C), s(0xFFFFC98F)))
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val kalan = Vakit.kalanYazi(sn.kalanDk) + if (sn.kalanDk > 0) " kaldı" else ""
    private val acikZemin = Color.luminance(r.z1) > .4f
    /** Zeminsiz (fotoğrafın üstündeki) vurgulu yazı: koyu vurgu okunmayacağı için altın rengi. */
    private val disVurgu = if (Color.luminance(r.vurgu) > .4f) r.vurgu else s(0xFFF6D58B)

    fun ciz(n: Int, w: Float, h: Float) { val q = min(w / W, h / BOY[n]); c.save(); c.translate((w - W * q) / 2f, (h - BOY[n] * q) / 2f); c.scale(q, q)
        when (n) { 0 -> revak(); 1 -> renkler(); 2 -> manzara(); 3 -> levha(); 4 -> kandiller(); 5 -> tespih(); 6 -> kitap(); 7 -> cini(); 8 -> cevirmeli(); else -> seccade() }
        c.restore() }

    // ---------- Ortak çizim ----------
    private fun kar(a: Int, b: Int, t: Float) = Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
    private fun say(renk: Int, a: Float) = (renk and 0x00FFFFFF) or ((a * 255).toInt() shl 24)
    /** Kartın zemin görünürlüğü ayarı. */
    private fun zem(renk: Int) = say(renk, op / 100f)
    private fun yaz(m: String, x: Float, y: Float, boy: Float, renk: Int, kalin: Int = 600, enCok: Float = W, hiza: Paint.Align = Paint.Align.CENTER, golge: Boolean = false) {
        p.shader = null; p.style = Paint.Style.FILL; p.typeface = Yazi.tf(ctx, kalin, boy); p.color = renk; p.textAlign = hiza; p.textSize = boy
        val g = p.measureText(m); if (g > enCok) p.textSize = boy * enCok / g
        if (golge) p.setShadowLayer(boy * .22f, 0f, boy * .06f, 0xD0000000.toInt()); c.drawText(m, x, y + p.textSize * .345f, p); p.clearShadowLayer()
    }
    private fun dol(yol: Path, renk: Int, renk2: Int = renk, ust: Float = 0f, alt: Float = 0f, golge: Boolean = false) {
        p.style = Paint.Style.FILL
        if (golge && op >= 85) { p.shader = null; p.color = 0xFF000000.toInt(); p.setShadowLayer(22f, 0f, 9f, 0x80000000.toInt()); c.drawPath(yol, p); p.clearShadowLayer() }
        p.color = renk; if (renk2 != renk) { p.color = Color.BLACK; p.shader = LinearGradient(0f, ust, 0f, alt, renk, renk2, Shader.TileMode.CLAMP) }
        c.drawPath(yol, p); p.shader = null }
    private fun kutu(l: Float, t: Float, w: Float, h: Float, y: Float) = Path().apply { addRoundRect(RectF(l, t, l + w, t + h), y, y, Path.Direction.CW) }
    private fun ciz(yol: Path, kalem: Float, renk: Int) { p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = kalem; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.color = renk; c.drawPath(yol, p); p.style = Paint.Style.FILL }
    private fun hat(x1: Float, y1: Float, x2: Float, y2: Float, kalem: Float, renk: Int) = ciz(Path().apply { moveTo(x1, y1); lineTo(x2, y2) }, kalem, renk)
    private fun daire(x: Float, y: Float, q: Float, renk: Int) { p.shader = null; p.style = Paint.Style.FILL; p.color = renk; c.drawCircle(x, y, q, p) }
    private fun ikon(i: Int, x: Float, y: Float, q: Float, renk: Int) = VakitIkon.ciz(c, i, x, y, q, renk)
    private fun kemer(x: Float, y: Float, w: Float, h: Float, u: Float) = Path().apply { val o = x + w / 2; moveTo(x, y + h); lineTo(x, y + u); cubicTo(x, y + u * .42f, o - w * .16f, y + u * .3f, o, y); cubicTo(o + w * .16f, y + u * .3f, x + w, y + u * .42f, x + w, y + u); lineTo(x + w, y + h); close() }

    // ---------- Şablonlar ----------
    /** Her vakit bir mihrap gözü; sıradaki yükselir ve parlar. */
    private fun revak() { val h = BOY[0]; val g = 12f; val w = (W - 5 * g) / 6
        yaz("${sn.ad} ${sn.saat}", 0f, 40f, 62f, Color.WHITE, 750, 500f, Paint.Align.LEFT, true); yaz(kalan, W, 44f, 44f, disVurgu, 650, 500f, Paint.Align.RIGHT, true)
        for (i in 0 until 6) { val sec = i == sn.i; val y = if (sec) 88f else 120f; val b = h - y; val x = i * (w + g); val d = kemer(x, y, w, b, 120f)
            if (sec) dol(d, kar(r.vurgu, Color.WHITE, .3f), r.vurgu, y, h, true) else { dol(d, zem(r.z1), zem(r.z2), y, h, true); ciz(d, 3f, r.vurgu) }
            ciz(kemer(x + 9, y + 14, w - 18, b - 23, 110f), 2f, say(if (sec) r.vurguYazi else r.vurgu, .4f)); val y1 = if (sec) r.vurguYazi else r.yazi
            ikon(i, x + w / 2, y + 140, if (sec) 36f else 31f, if (sec) r.vurguYazi else r.vurgu); yaz(Vakit.ADLAR[i], x + w / 2, y + b * .62f, 37f, y1, 600, w - 24); yaz(sn.gun.v[i], x + w / 2, y + b * .81f, if (sec) 53f else 48f, y1, 750, w - 24) } }

    /** Her vakit, göğün o saatteki renginde bir şerit; sıradaki geniş. */
    private fun renkler() { val h = BOY[1]; val dar = 140f; val gen = W - 5 * dar; val k = kutu(0f, 0f, W, h, 46f); if (op >= 85) dol(k, Color.BLACK, golge = true)
        c.save(); c.clipPath(k); var x = 0f
        for (i in 0 until 6) { val sec = i == sn.i; val w = if (sec) gen else dar; val m = x + w / 2; val g = GOK[i]
            val u = if (oz) g[0] else if (sec) r.vurgu else kar(r.z1, r.yazi, .04f + .03f * i); val a = if (oz) g[1] else if (sec) kar(r.vurgu, r.z2, .18f) else kar(r.z2, r.yazi, .04f + .03f * i); val y = if (oz) g[2] else if (sec) r.vurguYazi else r.yazi
            dol(Path().apply { addRect(x, 0f, x + w + 1, h, Path.Direction.CW) }, if (sec) u else zem(u), if (sec) a else zem(a), 0f, h)
            if (sec) { daire(m, h + 20, 190f, say(y, .1f)); daire(m, h + 20, 130f, say(y, .12f)); ikon(i, m, 72f, 38f, y); yaz(sn.ad, m, 155f, 56f, y, 650, w - 40); yaz(sn.saat, m, 240f, 112f, y, 800, w - 36)
                dol(kutu(m - 145, h - 105, 290f, 62f, 31f), y); yaz(kalan, m, h - 74, 35f, kar(u, if (Color.luminance(y) > .5f) Color.BLACK else Color.WHITE, .15f), 700, 256f) }
            else { ikon(i, m, 72f, 32f, y); yaz(Vakit.ADLAR[i], m, h - 122, 37f, y, 600, w - 16); yaz(sn.gun.v[i], m, h - 68, 41f, y, 750, w - 20) }
            x += w }
        c.restore() }

    private fun cami(renk: Int) {
        for ((x, h) in listOf(120f to 150f, 930f to 150f, 270f to 190f, 780f to 190f)) dol(Path().apply { addRect(x - 7, 400 - h, x + 7, 400f, Path.Direction.CW); addRect(x - 11, 400 - h * .62f, x + 11, 408 - h * .62f, Path.Direction.CW); moveTo(x - 9, 400 - h); lineTo(x, 352 - h); lineTo(x + 9, 400 - h); close() }, renk)
        dol(Path().apply { moveTo(330f, 400f); lineTo(330f, 345f); lineTo(380f, 345f); cubicTo(384f, 318f, 405f, 305f, 430f, 303f); cubicTo(445f, 258f, 480f, 232f, 525f, 222f); cubicTo(570f, 232f, 605f, 258f, 620f, 303f); cubicTo(645f, 305f, 666f, 318f, 670f, 345f); lineTo(720f, 345f); lineTo(720f, 400f); close()
            for (x in floatArrayOf(150f, 720f)) { val q = if (x < 300) 0f else 70f; moveTo(x, 400f); lineTo(x, 372f); lineTo(x + q, 372f); cubicTo(x + q + 10, 350f, x + q + 35, 342f, x + q + 55, 342f); cubicTo(x + q + 75, 342f, x + q + 100, 350f, x + q + 110, 372f); lineTo(x + 180, 372f); lineTo(x + 180, 400f); close() }
            addRect(523f, 196f, 527f, 226f, Path.Direction.CW) }, renk)
        val hl = Path().apply { addCircle(525f, 184f, 12f, Path.Direction.CW) }; hl.op(Path().apply { addCircle(530f, 180f, 10f, Path.Direction.CW) }, Path.Op.DIFFERENCE); dol(hl, renk) }
    /** Cami manzarası; gökyüzü sıradaki vakte göre değişir. */
    private fun manzara() { val h = BOY[2]; val k = kutu(0f, 0f, W, h, 50f); val m = MANZARA[sn.i]; val yer = if (oz) m[3] else r.vurgu; val yy = if (oz) Color.WHITE else r.vurguYazi; val ust = if (oz) Color.WHITE else r.yazi; val ik = if (oz) (if (sn.i == 2 || sn.i == 3) Color.WHITE else m[4]) else r.vurgu
        if (op >= 85) dol(k, Color.BLACK, golge = true); c.save(); c.clipPath(k)
        p.style = Paint.Style.FILL; p.color = Color.BLACK; p.shader = LinearGradient(0f, 0f, 0f, 410f, if (oz) intArrayOf(zem(m[0]), zem(m[1]), zem(m[2])) else intArrayOf(zem(r.z1), zem(kar(r.z1, r.z2, .5f)), zem(r.z2)), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, W, h, p); p.shader = null
        val isik = if (oz) m[4] else r.vurgu
        if (sn.i == 0 || sn.i == 5) { for ((x, y) in listOf(330f to 60f, 420f to 120f, 610f to 50f, 700f to 130f, 210f to 200f, 860f to 215f, 520f to 90f, 60f to 250f)) daire(x, y, 3.2f, say(ust, .7f)); daire(525f, 330f, 170f, say(isik, .12f)) }
        else { val y = if (sn.i == 2 || sn.i == 3) 215f else 330f; daire(525f, y, 185f, say(isik, .22f)); daire(525f, y, 135f, say(isik, .45f)) }
        c.save(); c.translate(-170f, 62f); c.scale(.9f, .9f); cami(say(yer, .28f)); c.restore(); cami(yer); dol(Path().apply { addRect(0f, 396f, W, h, Path.Direction.CW) }, yer)
        yaz(sn.ad, 48f, 72f, 68f, ust, 750, 440f, Paint.Align.LEFT, oz); yaz(sn.saat, 48f, 142f, 58f, ik, 700, 300f, Paint.Align.LEFT, oz); yaz(Vakit.kalanYazi(sn.kalanDk), W - 48, 72f, 60f, ust, 750, 440f, Paint.Align.RIGHT, oz); if (sn.kalanDk > 0) yaz("kaldı", W - 48, 134f, 42f, ik, 650, 300f, Paint.Align.RIGHT, oz)
        for (i in 0 until 6) { val x = W / 6 * (i + .5f) * .965f + 18; val sec = i == sn.i; if (sec) dol(kutu(x - 80, 412f, 160f, 112f, 26f), if (oz) m[4] else r.z1)
            val y1 = if (sec) (if (oz) m[3] else r.yazi) else yy; yaz(Vakit.ADLAR[i], x, 444f, 35f, if (sec) y1 else say(yy, .8f), 600, 146f); yaz(sn.gun.v[i], x, 492f, 46f, y1, 750, 146f) }
        c.restore() }

    /** Camideki vakit panosu. */
    private fun levha() { val h = BOY[3]; val sol = 400f; dol(kutu(0f, 0f, W, h, 26f), zem(r.z1), zem(r.z2), 0f, h, true); ciz(kutu(9f, 9f, W - 18, h - 18, 19f), 4f, r.vurgu); val o = sol / 2 + 6
        yaz("Sıradaki vakit", o, 92f, 36f, r.soluk, 550, 320f); yaz(sn.ad, o, 172f, 86f, r.yazi, 800, 330f); yaz(sn.saat, o, 274f, 108f, r.vurgu, 800, 330f)
        val w = sol - 112; dol(kutu(62f, 352f, w, 12f, 6f), say(r.yazi, .16f)); dol(kutu(62f, 352f, max(12f, w * oran), 12f, 6f), r.vurgu); yaz(kalan, o, 412f, 40f, r.yazi, 650, 330f); yaz(sn.gun.hicri, o, 480f, 34f, r.soluk, 550, 330f)
        val b = (h - 56) / 6; for (i in 0 until 6) { val y = 28 + i * b; val sec = i == sn.i; val y1 = if (sec) r.vurguYazi else if (i < sn.i) say(r.yazi, .55f) else r.yazi
            dol(kutu(sol + 12, y + 4, W - sol - 40, b - 8, 13f), if (sec) r.vurgu else say(r.yazi, .08f)); ikon(i, sol + 62, y + b / 2, 24f, if (sec) r.vurguYazi else r.vurgu)
            yaz(Vakit.ADLAR[i], sol + 112, y + b / 2, 43f, y1, 650, 250f, Paint.Align.LEFT); yaz(sn.gun.v[i], W - 56, y + b / 2, 52f, y1, 800, 210f, Paint.Align.RIGHT) } }

    /** Asılı altı kandil; sıradaki vaktinki yanar. */
    private fun kandiller() { val m = r.vurgu; val cam = r.z1; val alev = s(0xFFFFD98C); val ustler = floatArrayOf(86f, 136f, 166f, 166f, 136f, 86f)
        ciz(Path().apply { moveTo(0f, 8f); quadTo(W / 2, 60f, W, 8f) }, 5f, m)
        for (i in 0 until 6) { val sec = i == sn.i; val x = W / 6 * (i + .5f); val u = x / W; val ip = 8 + 104 * u * (1 - u); val y = ustler[i]; val q = if (sec) 1.18f else 1f; val g = 62 * q; val h = 140 * q
            if (sec) { p.style = Paint.Style.FILL; p.color = Color.BLACK; p.shader = RadialGradient(x, y + h * .55f, 180f, 0xA0FFC85A.toInt(), 0x00FFC85A, Shader.TileMode.CLAMP); c.drawCircle(x, y + h * .55f, 180f, p); p.shader = null }
            hat(x, ip, x, y, 4f, m); val gv = Path().apply { moveTo(x - g * .5f, y + 26); lineTo(x - g, y + h * .52f); lineTo(x - g * .62f, y + h); lineTo(x + g * .62f, y + h); lineTo(x + g, y + h * .52f); lineTo(x + g * .5f, y + 26); close() }
            if (sec) dol(gv, s(0xFFFFE9A8), s(0xFFFFB23E), y, y + h) else dol(gv, zem(cam), golge = true); ciz(gv, 5f, m)
            ciz(Path().apply { for (s in floatArrayOf(-1f, 1f)) { moveTo(x + s * g * .18f, y + 26); lineTo(x + s * g * .36f, y + h * .52f); lineTo(x + s * g * .2f, y + h) } }, 2f, say(m, .4f))
            dol(Path().apply { moveTo(x - g * .5f, y + 28); quadTo(x, y - 24, x + g * .5f, y + 28); close(); moveTo(x - g * .62f, y + h); lineTo(x + g * .62f, y + h); lineTo(x + g * .62f - 14, y + h + 18); lineTo(x - g * .62f + 14, y + h + 18); close() }, m)
            ikon(i, x, y + h * .55f, if (sec) 34f else 27f, if (sec) s(0xFF6A3A05) else if (acikZemin) r.yazi else m)
            yaz(Vakit.ADLAR[i], x, y + h + 52, 38f, if (sec) alev else Color.WHITE, 650, 160f, golge = true); yaz(sn.gun.v[i], x, y + h + 100, if (sec) 54f else 46f, if (sec) alev else Color.WHITE, 750, 164f, golge = true) }
        val k = kutu(W / 2 - 300, 462f, 600f, 84f, 42f); dol(k, say(r.z2, op * .78f / 100)); ciz(k, 3f, m); yaz("${sn.ad}  ·  $kalan", W / 2, 504f, 45f, r.yazi, 650, 540f) }

    /** Çevresi tespih: parlak taneler geçen süreyi gösterir. */
    private fun tespih() { val h = BOY[5]; val k = 30f; val cv = kutu(k, k, W - 2 * k, h - 2 * k, 150f); dol(cv, say(r.z1, op * .9f / 100), golge = false)
        // Yol üst ortadan saat yönünde başlar
        val yol = Path().apply { val a = 150f; val s = W - k; val alt = h - k; moveTo(W / 2, k); lineTo(s - a, k); arcTo(RectF(s - 2 * a, k, s, k + 2 * a), -90f, 90f); lineTo(s, alt - a); arcTo(RectF(s - 2 * a, alt - 2 * a, s, alt), 0f, 90f); lineTo(k + a, alt); arcTo(RectF(k, alt - 2 * a, k + 2 * a, alt), 90f, 90f); lineTo(k, k + a); arcTo(RectF(k, k, k + 2 * a, k + 2 * a), 180f, 90f); lineTo(W / 2, k) }
        val o = PathMeasure(yol, false); val n = 67; val yer = FloatArray(2); val koyu = if (oz) s(0xFF7A4522) else kar(r.vurgu, Color.BLACK, .6f); val parlak = if (oz) s(0xFFE9B750) else r.vurgu
        for (i in 1 until n) { o.getPosTan(o.length * i / n, yer, null); val a = if (i.toFloat() / n <= oran) parlak else koyu; val x = yer[0]; val y = yer[1]
            p.style = Paint.Style.FILL; p.color = Color.BLACK; p.shader = RadialGradient(x - 6, y - 7, 27f, intArrayOf(kar(a, Color.WHITE, .55f), a, kar(a, Color.BLACK, .5f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x, y, 19f, p); p.shader = null }
        dol(Path().apply { moveTo(W / 2 - 16, 8f); lineTo(W / 2 + 16, 8f); lineTo(W / 2 + 22, 54f); lineTo(W / 2 - 22, 54f); close(); addCircle(W / 2, 12f, 17f, Path.Direction.CW) }, kar(parlak, Color.WHITE, .15f))
        yaz(sn.ad, W / 2 - 24, 150f, 74f, r.yazi, 750, 340f, Paint.Align.RIGHT); yaz(sn.saat, W / 2 + 24, 150f, 74f, r.vurgu, 750, 340f, Paint.Align.LEFT); yaz(kalan, W / 2, 232f, 44f, r.yazi, 600, 700f); hat(110f, 290f, W - 110, 290f, 2f, say(r.vurgu, .45f))
        for (i in 0 until 6) { val x = 92 + (W - 184) / 6 * (i + .5f); val sec = i == sn.i; yaz(Vakit.ADLAR[i], x, 342f, 35f, if (sec) r.vurgu else r.soluk, 600, 130f); yaz(sn.gun.v[i], x, 396f, 43f, if (sec) r.vurgu else r.yazi, 750, 130f); if (sec) dol(kutu(x - 34, 430f, 68f, 7f, 3.5f), r.vurgu) } }

    /** Açık kitap: solda sıradaki vakit, sağda günün vakitleri. */
    private fun kitap() { val h = BOY[6]; val o = W / 2; val cz = if (oz) s(0xFFA8791F) else r.vurgu; dol(kutu(14f, 24f, W - 28, h - 24, 16f), if (oz) s(0xFF6B1F24) else kar(r.vurgu, Color.BLACK, .35f), golge = true)
        for (q in floatArrayOf(-1f, 1f)) {
            fun sayfa(ic: Float, dis: Float, b: Float) = Path().apply { moveTo(o + q * ic, 34 + b); cubicTo(o + q * (120 + ic * .6f), -4 + b, o + q * 330, 2 + b, o + q * dis, 18 + b * .95f); lineTo(o + q * dis, h - 34 - b); cubicTo(o + q * 330, h - 52 - b, o + q * (120 + ic * .6f), h - 54 - b, o + q * ic, h - 18 - b); close() }
            val d = sayfa(0f, 494f, 0f); p.style = Paint.Style.FILL; p.color = Color.BLACK; p.shader = LinearGradient(o, 0f, o + q * 494, 0f, intArrayOf(kar(r.z2, Color.BLACK, .2f), r.z2, r.z1), floatArrayOf(0f, .13f, 1f), Shader.TileMode.CLAMP); c.drawPath(d, p); p.shader = null
            ciz(sayfa(34f, 468f, 27f), 3f, cz); ciz(sayfa(44f, 458f, 38f), 1.5f, say(cz, .5f)) }
        hat(o, 38f, o, h - 20, 3f, say(Color.BLACK, .25f))
        val x = o - 256; yaz(sn.gun.hicri, x, 104f, 35f, cz, 650, 360f); hat(x - 120, 138f, x - 22, 138f, 2.5f, cz); hat(x + 22, 138f, x + 120, 138f, 2.5f, cz); dol(Path().apply { moveTo(x, 126f); lineTo(x + 12, 138f); lineTo(x, 150f); lineTo(x - 12, 138f); close() }, cz)
        yaz(sn.ad, x, 212f, 92f, r.yazi, 800, 370f); yaz(sn.saat, x, 316f, 104f, r.vurgu, 800, 370f); yaz(kalan, x, 406f, 42f, r.yazi, 650, 360f)
        dol(Path().apply { moveTo(o + 452, 20f); lineTo(o + 482, 20f); lineTo(o + 482, 150f); lineTo(o + 467, 132f); lineTo(o + 452, 150f); close() }, if (oz) s(0xFFC99B45) else r.vurgu)
        for (i in 0 until 6) { val y = 100f + i * 65; val sec = i == sn.i; val y1 = if (sec) r.vurguYazi else r.yazi
            if (sec) dol(kutu(o + 58, y - 29, 384f, 58f, 12f), r.vurgu) else if (i < 5 && i != sn.i - 1) hat(o + 76, y + 32, o + 424, y + 32, 2f, say(cz, .35f))
            ikon(i, o + 98, y, 23f, if (sec) r.vurguYazi else cz); yaz(Vakit.ADLAR[i], o + 142, y, 41f, y1, 650, 150f, Paint.Align.LEFT); yaz(sn.gun.v[i], o + 424, y, 48f, y1, 800, 140f, Paint.Align.RIGHT) } }

    private fun yildiz(x: Float, y: Float, q: Float) = Path().apply { for (i in 0 until 16) { val a = (PI / 8 * i - PI / 2).toFloat(); val u = if (i % 2 == 1) q * .8f else q; if (i == 0) moveTo(x + cos(a) * u, y + sin(a) * u) else lineTo(x + cos(a) * u, y + sin(a) * u) }; close() }
    /** Sekiz köşeli yıldız çiniler. */
    private fun cini() { val h = BOY[7]; dol(kutu(0f, 0f, W, h, 34f), zem(r.z1), zem(r.z2), 0f, h, true); ciz(kutu(14f, 14f, W - 28, h - 28, 24f), 5f, if (oz) s(0xFF0F5E9C) else r.yazi); ciz(kutu(25f, 25f, W - 50, h - 50, 17f), 2.5f, r.vurgu)
        yaz(sn.ad, 58f, 92f, 78f, r.yazi, 800, 270f, Paint.Align.LEFT); p.textSize = 78f; p.typeface = Yazi.tf(ctx, 800, 78f); val x0 = 58 + min(270f, p.measureText(sn.ad)) + 20; yaz(sn.saat, x0, 92f, 78f, r.vurgu, 800, 240f, Paint.Align.LEFT); yaz(kalan, W - 58, 94f, 46f, r.yazi, 700, W - 58 - x0 - 262, Paint.Align.RIGHT)
        for (i in 0 until 6) { val x = 32 + (W - 64) / 6 * (i + .5f); val sec = i == sn.i; val q = if (sec) 92f else 82f; val a = if (sec) r.vurgu else if (oz) (if (i % 2 == 0) s(0xFF0F5E9C) else s(0xFF12858F)) else r.yazi; val ck = if (sec) r.vurguYazi else if (oz) Color.WHITE else r.z1
            dol(yildiz(x, 262f, q), a, golge = sec); ciz(yildiz(x, 262f, q * .86f), 3f, say(ck, .7f)); dol(yildiz(x, 262f, q * .7f), kar(a, if (Color.luminance(ck) > .4f) Color.BLACK else Color.WHITE, .25f)); ikon(i, x, 262f, 37f, ck)
            yaz(Vakit.ADLAR[i], x, 392f, 39f, if (sec) r.vurgu else r.yazi, 650, 150f); yaz(sn.gun.v[i], x, 446f, if (sec) 53f else 48f, if (sec) r.vurgu else r.yazi, 800, 152f) } }

    /** Yaprakları çevrilen pano: kalan süre saat ve dakika olarak. */
    private fun cevirmeli() { val h = BOY[8]; dol(kutu(0f, 0f, W, h, 44f), zem(r.z1), zem(r.z2), 0f, h, true); val bos = kar(r.z1, Color.BLACK, if (acikZemin) .3f else .5f)
        val g = 112f; val x0 = W - 46 - 4 * g - 3 * 12 - 34; yaz(sn.ad, 50f, 104f, 88f, r.yazi, 800, x0 - 80, Paint.Align.LEFT); yaz("saat ${sn.saat}", 50f, 186f, 48f, r.vurgu, 650, x0 - 80, Paint.Align.LEFT); yaz(sn.gun.hicri, 50f, 250f, 35f, r.soluk, 550, x0 - 80, Paint.Align.LEFT)
        val dk = max(0, sn.kalanDk); "%02d%02d".format(dk / 60, dk % 60).forEachIndexed { i, ch -> val x = x0 + i * (g + 12) + if (i > 1) 34 else 0; val y = 46f; val b = 184f
            dol(kutu(x, y, g, b, 16f), kar(r.z1, r.yazi, .16f)); c.save(); c.clipRect(x, y + b / 2, x + g, y + b); dol(kutu(x, y, g, b, 16f), kar(r.z1, r.yazi, .11f)); c.restore(); yaz("$ch", x + g / 2, y + b / 2, 150f, r.yazi, 750, g - 14)
            p.color = bos; c.drawRect(x, y + b / 2 - 2, x + g, y + b / 2 + 2, p); for (z in floatArrayOf(x - 3, x + g - 4)) dol(kutu(z, y + b / 2 - 13, 7f, 26f, 3f), bos) }
        val n = x0 + 2 * (g + 12) + 11; daire(n, 112f, 9f, r.vurgu); daire(n, 164f, 9f, r.vurgu); yaz("saat", x0 + g + 6, 258f, 33f, r.soluk, 600); yaz("dakika kaldı", x0 + 3 * g + 64, 258f, 33f, r.soluk, 600, 240f)
        val w = (W - 92 - 60) / 6; for (i in 0 until 6) { val x = 46 + i * (w + 12); val sec = i == sn.i; dol(kutu(x, 308f, w, 176f, 20f), if (sec) r.vurgu else kar(r.z1, r.yazi, .08f)); p.color = bos; c.drawRect(x, 394f, x + w, 397f, p)
            yaz(Vakit.ADLAR[i], x + w / 2, 352f, 38f, if (sec) r.vurguYazi else r.soluk, 650, w - 18); yaz(sn.gun.v[i], x + w / 2, 440f, 47f, if (sec) r.vurguYazi else r.yazi, 800, w - 16) } }

    /** Yatay serilmiş seccade: ortada mihrap, iki yanında üçer vakit. */
    private fun seccade() { val h = BOY[9]; val a = r.vurgu; val sac = if (oz) s(0xFFF1E3C4) else a; var y = 16f; while (y < h - 10) { hat(4f, y, 46f, y, 5f, sac); hat(W - 46, y, W - 4, y, 5f, sac); y += 13 }
        dol(kutu(40f, 0f, W - 80, h, 8f), zem(r.z1), golge = true); ciz(Path().apply { addRect(56f, 16f, W - 56, h - 16, Path.Direction.CW) }, 4f, a); val ic = Path().apply { addRect(92f, 52f, W - 92, h - 52, Path.Direction.CW) }; dol(ic, zem(r.z2)); ciz(ic, 3f, a)
        val el = Path(); fun elmas(x: Float, y: Float) { el.moveTo(x, y - 11); el.lineTo(x + 11, y); el.lineTo(x, y + 11); el.lineTo(x - 11, y); el.close() }
        for (i in 0..24) { val x = 86 + (W - 172) * i / 24; elmas(x, 34f); elmas(x, h - 34) }; for (i in 1..11) { val z = 34 + (h - 68) * i / 12; elmas(74f, z); elmas(W - 74, z) }; dol(el, a)
        val mh = if (oz) s(0xFF123F39) else if (acikZemin) kar(r.z2, Color.WHITE, .5f) else kar(r.z2, Color.BLACK, .35f); val o = W / 2; val m = kemer(o - 180, 66f, 360f, h - 118, 170f); dol(m, mh); ciz(m, 5f, a); ciz(kemer(o - 164, 88f, 328f, h - 146, 158f), 2f, say(a, .5f))
        val kn = if (oz) s(0xFFFFD27A) else a; hat(o, 96f, o, 140f, 3f, a); dol(Path().apply { moveTo(o - 15, 152f); quadTo(o, 128f, o + 15, 152f); lineTo(o + 20, 172f); lineTo(o + 11, 194f); lineTo(o - 11, 194f); lineTo(o - 20, 172f); close() }, kn)
        yaz(sn.ad, o, 246f, 72f, r.yazi, 800, 290f); yaz(sn.saat, o, 334f, 94f, kn, 800, 290f); yaz(kalan, o, 414f, 40f, r.yazi, 650, 290f)
        for (i in 0 until 6) { val x = if (i < 3) 220f else W - 220; val z = 124f + i % 3 * 136; val sec = i == sn.i; if (sec) dol(kutu(x - 108, z - 56, 216f, 112f, 16f), a)
            yaz(Vakit.ADLAR[i], x, z - 26, 39f, if (sec) r.vurguYazi else a, 650, 190f); yaz(sn.gun.v[i], x, z + 24, 54f, if (sec) r.vurguYazi else r.yazi, 800, 190f) } }
}
