package com.bizozdenkiz.kilit

import android.content.Context
import android.graphics.*
import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** "Günün Göğü" tasarımının renkleri: sıradaki vakte göre gece, seher, sabah, öğle, ikindi ve akşam göğü. */
internal class Gok(val palet: WPalet, val serit: Int, val seritYazi: Int, val cami: Int, val tepe: Int, val gunes: PointF?) {
    companion object {
        private fun r(x: Long) = x.toInt()
        private fun g(z1: Long, z2: Long, yazi: Long, vurgu: Long, vurguYazi: Long, serit: Long, seritYazi: Long, cami: Long, tepe: Long, gunes: PointF?) =
            Gok(WPalet("Günün Göğü", r(z1), r(z2), r(yazi), r(vurgu), r(vurguYazi)), r(serit), r(seritYazi), r(cami), r(tepe), gunes)
        private val HEPSI = listOf(
            g(0xFF0B1437, 0xFF2B3A73, 0xFFFFFFFF, 0xFFF2CB74, 0xFF14204A, 0xFF0A1230, 0xFFFFFFFF, 0xFF060B22, 0xFF1B2857, null),
            g(0xFF27346F, 0xFF8C5F8E, 0xFFFFFFFF, 0xFFFFCF96, 0xFF2A2450, 0xFF1B2352, 0xFFFFFFFF, 0xFF141A42, 0xFF4A4A86, PointF(610f, 282f)),
            g(0xFF7CC4DC, 0xFFF7E2BC, 0xFF0F3340, 0xFF1D6E80, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF143B48, 0xFF1D4D5C, 0xFF8FB7B8, PointF(640f, 150f)),
            g(0xFF6BBBEA, 0xFFDDF0F7, 0xFF0E2F4A, 0xFF1B5F94, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF16344D, 0xFF1F4E73, 0xFF93BFD8, PointF(640f, 108f)),
            g(0xFFF3B562, 0xFFFBE3B4, 0xFF4A2A12, 0xFFA04A1A, 0xFFFFFFFF, 0xFFFFFBF3, 0xFF4A2A12, 0xFF6B3A1E, 0xFFE0A866, PointF(610f, 205f)),
            g(0xFF3A2C6B, 0xFFA14F75, 0xFFFFFFFF, 0xFFFFC07A, 0xFF3A1F4A, 0xFF241B4A, 0xFFFFFFFF, 0xFF1C1440, 0xFF6B3F78, PointF(610f, 300f)))
        fun simdiki(sonraki: Int) = HEPSI[sonraki.coerceIn(0, 5)]
    }
}

/**
 * Beş kavisli widget tasarımı. Dört-beş sütunlu ve en az iki satırlı boyutların her tasarımda kendi düzeni vardır; bu düzen 1046 birim
 * genişliğe göre çizilip widget'a ölçeklenir. Daha küçük boyutlar ortak halka/liste düzenini tasarımın rengi ve köşeleriyle kullanır.
 */
internal class TasarimCizer(ctx: Context, c: Canvas, w: Float, h: Float, r: WPalet, sn: Vakit.Sonraki, oran: Float, altili: Boolean, val tas: Int, val opaklik: Int) : WidgetCizim.Cizer(ctx, c, w, h, r, sn, oran, altili) {
    override fun kutuKose(cw: Float, ch: Float) = if (tas == WidgetCizim.KAPSUL) min(cw, ch) / 2 else min(cw, ch) * .3f
    private val gok = Gok.simdiki(sn.i)
    /** Saydam Cam'ın buz mavisi simgeleri; renk paleti seçilince paletin vurgusu. */
    private val ikinci = if (tas == WidgetCizim.CAM && r.vurgu == r.yazi) 0xFFBFE3FF.toInt() else r.vurgu
    private val yer = Vakit.yerAdi(ctx).substringBefore(',')
    private val hicri = sn.gun.let { Vakit.gun(ctx, WidgetCizim.simdi()).hicri }
    private val tarih: String = java.text.SimpleDateFormat("d MMMM EEEE", Locale("tr")).format(WidgetCizim.simdi().time)
    private fun saydam(renk: Int, a: Int) = (renk and 0x00FFFFFF) or (a shl 24)
    private fun dolgu(renk: Int) { p.shader = null; p.style = Paint.Style.FILL; p.color = renk }
    private fun kutu(l: Float, t: Float, sg: Float, alt: Float, y: Float, renk: Int) { dolgu(renk); c.drawRoundRect(RectF(l, t, sg, alt), y, y, p) }
    private fun ortak(boy: Float, enCok: Float, yazi: Typeface, l: Array<String>): Float { p.typeface = yazi; p.textSize = boy; val g = l.maxOf { p.measureText(it) }; return if (g > enCok) boy * enCok / g else boy }

    private fun sozBoy(ust: Float) = if (h - ust > 170f) 23f else 18f
    override fun ciz(): WidgetCizim.Sayac {
        if (w < 300f || h < 110f || (altili && h < 130f)) { WidgetCizim.zeminCiz(c, w, h, r, opaklik, tas); return super.ciz() }
        // Uzun widget'ta altta ayet/hadis
        var ust = h
        if (h >= w * .58f) { val u = (h * .5f).coerceIn(w * .41f, w * .56f); if (soz(22f, u + 10f, w - 22f, h - 12f, sozBoy(u), yalnizBak = true)) ust = u }
        val k = min(w / 1046f, ust / 417f); val vw = w / k; val vh = ust / k
        if (opaklik < 100 && tas == WidgetCizim.GOK) c.saveLayerAlpha(0f, 0f, w, h, opaklik * 255 / 100) else c.save()
        when (tas) { WidgetCizim.GOK -> manzara(k, vw, vh); WidgetCizim.KAPSUL -> if (ust < h) kutu(0f, ust + 6f, w, h, 28f, saydam(r.z1, opaklik * 255 / 100)); else -> WidgetCizim.zeminCiz(c, w, h, r, opaklik, tas) }
        c.restore(); c.save(); c.scale(k, k)
        val s = when (tas) { 1 -> kavis(vw, vh); 2 -> yay(vw, vh); WidgetCizim.CAM -> cam(vw, vh); WidgetCizim.GOK -> gokYazi(vw, vh); else -> kapsul(vw, vh) }
        c.restore()
        if (ust < h) {
            if (tas == WidgetCizim.GOK) TasarimCizer(ctx, c, w, h, WPalet("", 0, 0, gok.seritYazi, r.vurgu, r.vurguYazi), sn, oran, altili, tas, opaklik).soz(22f, ust + 4f, w - 22f, h - 14f, sozBoy(ust))
            else { if (tas != WidgetCizim.KAPSUL) { dolgu(r.iz); c.drawRect(28f, ust + 3f, w - 28f, ust + 3.8f, p) }; soz(22f, ust + 10f, w - 22f, h - 12f, sozBoy(ust)) }
        }
        fun kk(o: RectF) = RectF(o.left * k, o.top * k, o.right * k, o.bottom * k)
        return WidgetCizim.Sayac(kk(s.kutu), s.saat?.let { kk(it) }, s.renk, s.sola, s.saatSaga)
    }

    /** Altı vakit yan yana: simge (istenirse), ad ve saat; sıradaki vakit vurgulu kutuda. */
    private fun altisi(l: Float, t: Float, sg: Float, alt: Float, buyut: Float, simge: Boolean, yaziRenk: Int = r.yazi, kutulu: Boolean = true) {
        val cw = (sg - l) / 6; val ch = alt - t
        val adBoy = ortak(30f * buyut, cw - 24f, kalin, Vakit.ADLAR); val saatBoy = ortak(36f * buyut, cw - 30f, kalin, v)
        for (i in 0 until 6) { val m = l + cw * (i + .5f); val sec = i == sn.i; val y = if (sec && kutulu) r.vurguYazi else if (sec) r.vurgu else yaziRenk
            if (sec && kutulu) kutu(m - cw / 2 + 4, t, m + cw / 2 - 4, alt, min(40f, ch * .36f), r.vurgu)
            val (a, b) = if (simge) .53f to .80f else .31f to .69f
            if (simge) VakitIkon.ciz(c, i, m, t + ch * .23f, 23f * buyut, if (sec) y else r.vurgu)
            yaz(Vakit.ADLAR[i], m, t + ch * a, adBoy, if (sec) y else saydam(y, 0xDC), enCok = cw - 12, kal = sec)
            yaz(v[i], m, t + ch * b, saatBoy, y, enCok = cw - 12) }
    }
    private fun igne(x: Float, y: Float, b: Float, renk: Int) { dolgu(renk); c.drawPath(Path().apply { moveTo(x, y + b); cubicTo(x - b * 1.1f, y - b * .1f, x - b * .75f, y - b, x, y - b); cubicTo(x + b * .75f, y - b, x + b * 1.1f, y - b * .1f, x, y + b); addCircle(x, y - b * .3f, b * .3f, Path.Direction.CW); fillType = Path.FillType.EVEN_ODD }, p) }
    private fun yerYaz(x: Float, y: Float, boy: Float, sagda: Boolean, enCok: Float) {
        p.typeface = kalin; p.textSize = boy; val g = min(p.measureText(yer), enCok); val b = boy * .42f
        if (sagda) { yaz(yer, x, y, boy, r.yazi, Paint.Align.RIGHT, enCok); igne(x - g - b - 8, y, b, r.vurgu) } else { igne(x + b, y, b, r.vurgu); yaz(yer, x + b * 2 + 8, y, boy, r.yazi, Paint.Align.LEFT, enCok) }
    }

    /** 1: büyük saat, altı vakit ve içinde kalan süre yazan ilerleme şeridi. */
    private fun kavis(w: Float, h: Float): WidgetCizim.Sayac {
        val e = h - 417f; val b = (1f + e / 900f).coerceAtMost(1.25f)
        val sh = 66f + e * .12f; val st = h - 23f - sh; val t = 158f + e * .3f; val cy = t * .53f; val sb = min(62f + e * .1f, 82f)
        yerYaz(w - 52f, cy - 24f * b, 46f * b, true, w - 560f)
        yaz("$hicri · $tarih", w - 52f, cy + 31f * b, 30f * b, saydam(r.yazi, 0xDC), Paint.Align.RIGHT, w - 480f, kal = false)
        altisi(28f, t, w - 28f, st - 16f, b, true)
        kutu(24f, st, w - 24f, st + sh, sh / 2, if (Color.luminance(r.z1) > .4f) 0x14000000 else 0x38000000)
        kutu(24f, st, 24f + max(sh, (w - 48f) * oran), st + sh, sh / 2, saydam(r.vurgu, 0x5C))
        val o = w / 2 + 34f; yaz("${sn.ad} vaktine", o, st + sh / 2, 34f * b, r.yazi, Paint.Align.RIGHT, 340f)
        return WidgetCizim.Sayac(RectF(o + 26f, st + sh * .1f, o + 26f + 220f * b, st + sh * .9f), RectF(48f, cy - sb, 48f + sb * 5.4f, cy + sb), r.yazi, sola = true)
    }

    /** 2: güneş gün boyunca yayda ilerler; gece yayın ucunda hilal durur. */
    private fun yay(w: Float, h: Float): WidgetCizim.Sayac {
        val e = h - 417f; val b = (1f + e / 900f).coerceAtMost(1.25f)
        fun dk(s: String) = s.split(':').let { it[0].toInt() * 60 + it[1].toInt() }
        val t0 = dk(v[0]); val t1 = max(t0 + 1, dk(v[5])); val x0 = 96f; val x1 = w - 96f; val yb = h - 119f * b; val tepe = 88f; val boy = yb - tepe
        fun nokta(u: Float) = PointF(x0 + (x1 - x0) * u, yb - boy * 4 * u * (1 - u))
        fun yol(son: Float) = Path().apply { for (i in 0..80) { val n = nokta(son * i / 80); if (i == 0) moveTo(n.x, n.y) else lineTo(n.x, n.y) } }
        p.style = Paint.Style.FILL; p.color = Color.BLACK; p.shader = LinearGradient(0f, tepe, 0f, yb, saydam(r.yazi, 0x2A), saydam(r.yazi, 0), Shader.TileMode.CLAMP); c.drawPath(yol(1f).apply { close() }, p)
        val simdi = WidgetCizim.simdi().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }; val u = ((simdi - t0) / (t1 - t0).toFloat()); val gece = u < 0f || u > 1f
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 5f; p.color = saydam(r.yazi, 0x80); p.pathEffect = DashPathEffect(floatArrayOf(2f, 14f), 0f); c.drawPath(yol(1f), p); p.pathEffect = null
        if (u > 0f) { p.strokeWidth = 7f; p.color = r.vurgu; c.drawPath(yol(min(1f, u)), p) }
        for (i in 0 until 6) { if (gece && i == (if (u < 0f) 0 else 5)) continue; val n = nokta((dk(v[i]) - t0) / (t1 - t0).toFloat()); dolgu(if (i == sn.i) r.vurgu else r.yazi); c.drawCircle(n.x, n.y, if (i == sn.i) 13f else 9f, p) }
        val g = nokta(u.coerceIn(0f, 1f)); dolgu(saydam(r.vurgu, 0x48)); c.drawCircle(g.x, g.y, 38f, p)
        if (gece) { dolgu(r.vurgu); c.drawPath(hilal(g.x, g.y, 24f), p) } else { dolgu(r.vurgu); c.drawCircle(g.x, g.y, 23f, p) }
        yerYaz(38f, 50f, 34f, false, 260f); yaz(tarih, w - 44f, 50f, 31f, r.yazi, Paint.Align.RIGHT, 300f, kal = false)
        yaz("${sn.ad} vaktine", w / 2, tepe + boy * .3f, 32f * b, saydam(r.yazi, 0xDC), enCok = 380f, kal = false)
        yaz(hicri, w / 2, tepe + boy * .87f, 29f * b, r.vurgu, enCok = 420f)
        altisi(20f, h - 108f * b, w - 20f, h - 14f, b * .97f, false, kutulu = false)
        val cy = tepe + boy * .59f; val sb = 47f * b
        return WidgetCizim.Sayac(RectF(w / 2 - 230f, cy - sb, w / 2 + 230f, cy + sb))
    }
    private fun hilal(x: Float, y: Float, b: Float) = Path().apply { addCircle(x, y, b, Path.Direction.CW); op(Path().apply { addCircle(x + b * .5f, y - b * .28f, b * .84f, Path.Direction.CW) }, Path.Op.DIFFERENCE) }

    /** 3: solda kalan süre halkası, sağda cam kutularda vakitler. */
    private fun cam(w: Float, h: Float): WidgetCizim.Sayac {
        val e = h - 417f; val b = (1f + e / 900f).coerceAtMost(1.25f); val R = min(142f + e * .3f, 172f); val cx = R + 54f; val cy = h / 2
        val o = RectF(cx - R, cy - R, cx + R, cy + R); p.style = Paint.Style.STROKE; p.strokeWidth = 20f; p.strokeCap = Paint.Cap.ROUND; p.shader = null; p.color = r.iz; c.drawArc(o, 0f, 360f, false, p)
        if (ikinci != r.vurgu) p.shader = LinearGradient(o.left, o.top, o.right, o.bottom, 0xFF8FD3FF.toInt(), 0xFFB79BFF.toInt(), Shader.TileMode.CLAMP); p.color = r.vurgu
        c.drawArc(o, -90f, max(1f, 360f * oran), false, p)
        yaz(sn.ad, cx, cy - R * .43f, 38f * b, ikinci, enCok = R * 1.3f); yaz("kaldı", cx, cy + R * .45f, 31f * b, saydam(r.yazi, 0xDC), enCok = R, kal = false)
        val x = cx + R + 50f; yaz(yer, x + 10f, 54f, 38f, r.yazi, Paint.Align.LEFT, 260f); yaz(hicri, w - 50f, 54f, 31f, saydam(r.yazi, 0xE6), Paint.Align.RIGHT, w - x - 340f, kal = false)
        val cw = (w - x - 34f - 20f) / 3; val ch = (h - 95f - 32f - 12f) / 2; val saatBoy = ortak(39f * b, cw - 40f, kalin, v); val adBoy = ortak(29f * b, cw - 40f, kalin, Vakit.ADLAR)
        for (i in 0 until 6) { val l = x + (i % 3) * (cw + 10); val t = 95f + (i / 3) * (ch + 12); val sec = i == sn.i; val y = if (sec) r.vurguYazi else r.yazi
            kutu(l, t, l + cw, t + ch, 38f, if (sec) saydam(r.vurgu, 0xF0) else saydam(r.yazi, 0x24))
            VakitIkon.ciz(c, i, l + cw / 2, t + ch * .23f, 21f * b, if (sec) r.vurguYazi else ikinci)
            yaz(Vakit.ADLAR[i], l + cw / 2, t + ch * .51f, adBoy, y, enCok = cw - 16, kal = sec); yaz(v[i], l + cw / 2, t + ch * .78f, saatBoy, y, enCok = cw - 16) }
        return WidgetCizim.Sayac(RectF(cx - R * .8f, cy - 48f * b, cx + R * .8f, cy + 48f * b))
    }

    private fun seritUst(h: Float) = h - 129f - (h - 417f) * .3f
    /** 4: günün saatine göre gök, tepeler ve cami; altta vakit şeridi (uzun widget'ta ayet de bu zeminde). */
    private fun manzara(k: Float, vw: Float, vh: Float) {
        val st = seritUst(vh); val y = WidgetCizim.kose(w, h, tas); val H = h / k
        c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w, h), y, y, Path.Direction.CW) }); c.scale(k, k)
        p.style = Paint.Style.FILL; p.color = Color.BLACK; p.shader = LinearGradient(0f, 0f, 0f, st, r.z1, r.z2, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, vw, st + 2, p)
        val f = st / 288f; val dx = vw - 1046f
        if (gok.gunes == null) { // gece: hilal ve yıldızlar
            dolgu(saydam(r.vurgu, 0x22)); c.drawCircle(600f + dx, 100f * f, 78f, p); dolgu(0xFFFFF3CF.toInt()); c.drawPath(hilal(600f + dx, 100f * f, 44f), p)
            val rn = java.util.Random(7); for (i in 0 until 34) { dolgu(saydam(Color.WHITE, 90 + rn.nextInt(150))); val x = rn.nextFloat() * vw; val yy = rn.nextFloat() * 190f * f; val b = 1.6f + rn.nextFloat() * 2.2f; if (x > 470f && (x - 600f - dx).let { it * it } > 8100f) c.drawCircle(x, yy, b, p) }
        } else { val g = gok.gunes; val acik = Color.luminance(r.z1) > .3f; dolgu(if (acik) 0x59FFF3CF else 0x33FFC58A); c.drawCircle(g.x + dx, g.y * f, 140f, p); dolgu(if (acik) 0xFFFFF6DD.toInt() else 0xFFFFD9A0.toInt()); c.drawCircle(g.x + dx, g.y * f, 60f, p)
            dolgu(if (acik) 0x80FFFFFF.toInt() else 0x24FFFFFF); for (a in arrayOf(floatArrayOf(470f, 74f, 130f, 22f), floatArrayOf(505f, 56f, 70f, 30f), floatArrayOf(884f, 44f, 122f, 20f))) c.drawRoundRect(RectF(a[0] + dx, a[1], a[0] + a[2] + dx, a[1] + a[3]), a[3] / 2, a[3] / 2, p) }
        dolgu(saydam(gok.tepe, 0xB0)); c.drawPath(Path().apply { moveTo(0f, st); lineTo(0f, st - 40f); cubicTo(vw * .2f, st - 100f, vw * .3f, st - 20f, vw * .55f, st - 62f); cubicTo(vw * .7f, st - 88f, vw * .85f, st - 40f, vw, st - 80f); lineTo(vw, st); close() }, p)
        c.save(); c.translate(dx, st - 288f); cami(); c.restore()
        dolgu(gok.serit); c.drawRect(0f, st, vw, H + 2, p)
    }
    private fun cami() { dolgu(gok.cami)
        fun minare(x: Float, b: Float, g: Float) { c.drawRect(x - g / 2, 288f - b, x + g / 2, 290f, p); c.drawRect(x - g, 288f - b * .62f, x + g, 295f - b * .62f, p); c.drawPath(Path().apply { moveTo(x - g * .8f, 288f - b); lineTo(x, 246f - b); lineTo(x + g * .8f, 288f - b); close() }, p) }
        fun kubbe(x: Float, b: Float, y: Float) { c.drawPath(Path().apply { moveTo(x - b, y); cubicTo(x - b, y - b * .75f, x - b * .35f, y - b * .95f, x, y - b * 1.15f); cubicTo(x + b * .35f, y - b * .95f, x + b, y - b * .75f, x + b, y); close() }, p); c.drawRect(x - 2, y - b * 1.15f - 20, x + 2, y - b, p) }
        minare(700f, 186f, 13f); minare(972f, 186f, 13f); minare(748f, 142f, 11f); minare(924f, 142f, 11f); kubbe(836f, 84f, 212f); kubbe(772f, 36f, 240f); kubbe(900f, 36f, 240f)
        c.drawRect(736f, 210f, 936f, 290f, p); c.drawRect(690f, 244f, 982f, 290f, p)
        dolgu(0xFFFFE3A1.toInt()); for (x in intArrayOf(766, 801, 836, 871, 906)) c.drawPath(Path().apply { moveTo(x - 9f, 288f); lineTo(x - 9f, 266f); arcTo(RectF(x - 9f, 254f, x + 9f, 278f), 180f, 180f); lineTo(x + 9f, 288f); close() }, p)
    }
    private fun gokYazi(w: Float, h: Float): WidgetCizim.Sayac {
        val st = seritUst(h); val f = st / 288f; val b = (1f + (h - 417f) / 900f).coerceAtMost(1.25f); val en = w - 1046f + 610f
        yaz("${sn.ad} vaktine", 52f, 62f * f, 42f * b, r.yazi, Paint.Align.LEFT, en)
        yaz("$yer · $hicri", 52f, 201f * f, 32f * b, r.yazi, Paint.Align.LEFT, en); yaz(tarih, 52f, 243f * f, 29f * b, r.yazi, Paint.Align.LEFT, en, kal = false)
        altisi(22f, st + 11f, w - 22f, h - 15f, b, false, gok.seritYazi)
        val cy = 131f * f; val sb = 48f * b
        return WidgetCizim.Sayac(RectF(50f, cy - sb, 50f + 400f * b, cy + sb), sola = true)
    }

    /** 5: üstte yuvarlak bilgi çubuğu, altta her vakit ayrı kapsülde; geçen vakitler soluk. Aralardan duvar kâğıdı görünür. */
    private fun kapsul(w: Float, h: Float): WidgetCizim.Sayac {
        val e = h - 417f; val b = (1f + e / 900f).coerceAtMost(1.25f); val op = opaklik * 255 / 100; val ch = 132f + e * .2f
        kutu(0f, 0f, w, ch, ch / 2, saydam(r.z1, op)); dolgu(r.vurgu); c.drawCircle(ch / 2, ch / 2, ch / 2 - 16f, p); VakitIkon.ciz(c, sn.i, ch / 2, ch / 2, ch * .25f, r.vurguYazi)
        val x = ch + 6f; yaz("${sn.ad} vaktine", x, ch * .35f, 40f * b, r.yazi, Paint.Align.LEFT, 290f); p.typeface = kalin; p.textSize = 40f * b; val g = min(290f, p.measureText("${sn.ad} vaktine"))
        yaz("$yer · $hicri", x, ch * .72f, 30f * b, saydam(r.yazi, 0xC8), Paint.Align.LEFT, w - x - 310f, kal = false)
        val ar = 14f; val cw = (w - ar * 5) / 6; val t = ch + 16f; val bh = h - t; val ad = ortak(30f * b, cw - 28f, kalin, Vakit.ADLAR); val sa = ortak(39f * b, cw - 34f, kalin, v)
        for (i in 0 until 6) { val l = i * (cw + ar); val sec = i == sn.i; val m = l + cw / 2; val y = if (sec) r.vurguYazi else r.yazi
            kutu(l, t, l + cw, h, cw / 2, if (sec) r.vurgu else saydam(r.z1, if (i < sn.i) op * 3 / 4 else op))
            val cr = min(42f * b, bh * .17f); val cy = t + bh * .27f; dolgu(if (sec) saydam(r.vurguYazi, 0x38) else r.iz); c.drawCircle(m, cy, cr, p); VakitIkon.ciz(c, i, m, cy, cr * .66f, if (sec) r.vurguYazi else r.vurgu)
            yaz(Vakit.ADLAR[i], m, t + bh * .56f, ad, y, enCok = cw - 16, kal = sec); yaz(v[i], m, t + bh * .73f, sa, y, enCok = cw - 16) }
        return WidgetCizim.Sayac(RectF(x + g + 14f, ch * .35f - 28f * b, x + g + 14f + 210f * b, ch * .35f + 28f * b), RectF(w - 50f - 240f, ch / 2 - 46f * b, w - 46f, ch / 2 + 46f * b), r.vurgu, sola = true, saatSaga = true)
    }
}
