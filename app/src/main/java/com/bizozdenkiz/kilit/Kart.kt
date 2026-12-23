package com.bizozdenkiz.kilit

import android.content.Context
import android.graphics.*
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

/** Kilit ekranındaki vakit kartı: altı görünüm × (temanın rengi + sekiz palet) × zemin görünürlüğü. */
object VakitKart {
    val STIL_AD = listOf("Klasik", "Tablo", "Kemerli", "Şerit", "Halka", "Sade")
    private fun p(ctx: Context) = ctx.getSharedPreferences("kilit", Context.MODE_PRIVATE)
    fun stil(ctx: Context) = p(ctx).getInt("vkStil", 0).coerceIn(0, STIL_AD.size - 1)
    /** -1: kilit ekranı temasının kendi rengi. */
    fun palet(ctx: Context) = p(ctx).getInt("vkPalet", -1).coerceIn(-1, WidgetCizim.PALETLER.size - 1)
    fun opaklik(ctx: Context) = p(ctx).getInt("vkOpak", 100)
    fun ayarla(ctx: Context, stil: Int, palet: Int, opaklik: Int) = p(ctx).edit().putInt("vkStil", stil).putInt("vkPalet", palet).putInt("vkOpak", opaklik).apply()
    fun renkler(ctx: Context, temaRenk: Int): WPalet = palet(ctx).let { if (it >= 0) WidgetCizim.PALETLER[it] else WPalet("Tema", 0xFFFDFBF5.toInt(), 0xFFF6F1E6.toInt(), 0xFF1E1A17.toInt(), temaRenk, Color.WHITE) }

    fun ciz(ctx: Context, c: Canvas, l: Float, t: Float, w: Float, h: Float, temaRenk: Int, k: Calendar) {
        c.save(); c.translate(l, t); Ciz(ctx, c, w, h, renkler(ctx, temaRenk), Vakit.sonraki(ctx, k), opaklik(ctx), WidgetCizim.sure(ctx, Vakit.sonraki(ctx, k), k).first).ciz(stil(ctx)); c.restore()
    }

    private class Ciz(val ctx: Context, val c: Canvas, val w: Float, val h: Float, val r: WPalet, val sn: Vakit.Sonraki, val op: Int, val oran: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        val kalan = "${Vakit.kalanYazi(sn.kalanDk)} kaldı"
        val ust = listOf(sn.gun.hicri, Vakit.yerAdi(ctx)).filter { it.isNotBlank() }.joinToString("  ·  ")
        fun yaz(s: String, x: Float, y: Float, boy: Float, renk: Int, kalin: Int = 600, enCok: Float = w, hiza: Paint.Align = Paint.Align.CENTER, golge: Boolean = false) {
            p.shader = null; p.style = Paint.Style.FILL; p.typeface = Yazi.tf(ctx, kalin, boy); p.color = renk; p.textAlign = hiza; p.textSize = boy
            val g = p.measureText(s); if (g > enCok) p.textSize = boy * enCok / g
            if (golge) p.setShadowLayer(boy * .22f, 0f, boy * .06f, 0xB0000000.toInt()); c.drawText(s, x, y + p.textSize * .335f, p); p.clearShadowLayer()
        }
        fun saydam(renk: Int, a: Int) = (renk and 0x00FFFFFF) or (a shl 24)
        fun zemin(o: RectF, y: Float, yol: Path? = null) {
            p.style = Paint.Style.FILL
            if (op >= 85) { p.shader = null; p.color = 0x01000000; p.setShadowLayer(h * .06f, 0f, h * .025f, 0x80000000.toInt()); if (yol != null) c.drawPath(yol, p) else c.drawRoundRect(o, y, y, p); p.clearShadowLayer() }
            p.color = Color.WHITE; p.shader = LinearGradient(o.left, o.top, o.left + o.width() * .4f, o.bottom, r.z1, r.z2, Shader.TileMode.CLAMP); p.alpha = op * 255 / 100
            if (yol != null) c.drawPath(yol, p) else c.drawRoundRect(o, y, y, p); p.shader = null; p.alpha = 255
        }
        fun dolu(o: RectF, y: Float, renk: Int) { p.shader = null; p.style = Paint.Style.FILL; p.color = renk; c.drawRoundRect(o, y, y, p) }
        fun cizgi(yol: Path, k: Float, renk: Int) { p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = k; p.color = renk; c.drawPath(yol, p); p.style = Paint.Style.FILL }
        /** Altı vakit yan yana: simge (istenirse), ad, saat; sıradaki vurgulu. */
        fun altili(l: Float, t: Float, sg: Float, alt: Float, simge: Boolean, kutulu: Boolean) {
            val sw = (sg - l) / 6f; val b = alt - t
            for (i in 0 until 6) { val x = l + sw * (i + .5f); val sec = i == sn.i
                if (sec && kutulu) dolu(RectF(x - sw * .47f, t, x + sw * .47f, alt), b * .16f, r.vurgu)
                val y1 = if (sec) (if (kutulu) r.vurguYazi else r.vurgu) else r.soluk; val y2 = if (sec) (if (kutulu) r.vurguYazi else r.vurgu) else r.yazi
                if (simge) VakitIkon.ciz(c, i, x, t + b * .24f, b * .15f, y1)
                yaz(Vakit.ADLAR[i], x, t + b * if (simge) .54f else .3f, b * if (simge) .2f else .28f, y1, if (sec) 650 else 500, sw * .88f)
                yaz(sn.gun.v[i], x, t + b * if (simge) .8f else .71f, b * if (simge) .24f else .34f, y2, 650, sw * .88f) }
        }
        fun ciz(stil: Int) { when (stil) { 1 -> tablo(); 2 -> kemerli(); 3 -> serit(); 4 -> halka(); 5 -> sade(); else -> klasik() } }

        fun klasik() { val o = RectF(0f, 0f, w, h); val y = h * .09f; zemin(o, y); val b = h * .2f
            c.save(); c.clipRect(0f, 0f, w, b); dolu(o, y, r.vurgu); c.restore(); yaz(ust, w / 2, b * .5f, b * .56f, r.vurguYazi, 600, w * .92f)
            yaz("${sn.ad}  ${sn.saat}", w / 2, h * .37f, h * .2f, r.yazi, 700, w * .9f); yaz(kalan, w / 2, h * .56f, h * .11f, r.vurgu, 600)
            p.color = saydam(r.yazi, 0x22); c.drawRect(w * .04f, h * .665f, w * .96f, h * .672f, p); altili(w * .01f, h * .69f, w * .99f, h * .98f, false, false) }
        /** 3 sütun × 2 satır tablo, ince çizgili. */
        fun tablo() { val o = RectF(0f, 0f, w, h); val y = h * .09f; zemin(o, y); val b = h * .25f
            yaz("${sn.ad} ${sn.saat}", w * .045f, b * .52f, h * .135f, r.yazi, 700, w * .46f, Paint.Align.LEFT); yaz(kalan, w * .955f, b * .52f, h * .1f, r.vurgu, 600, w * .44f, Paint.Align.RIGHT)
            val sw = w / 3f; val sh = (h - b) / 2f
            for (i in 0 until 6) { val x = (i % 3) * sw; val ty = b + (i / 3) * sh; val sec = i == sn.i; val m = h * .025f
                if (sec) dolu(RectF(x + m, ty + m, x + sw - m, ty + sh - m), h * .06f, r.vurgu); val yc = ty + sh / 2
                VakitIkon.ciz(c, i, x + sw * .17f, yc, min(sw * .1f, sh * .27f), if (sec) r.vurguYazi else r.vurgu)
                yaz(Vakit.ADLAR[i], x + sw * .32f, yc - sh * .2f, sh * .29f, if (sec) r.vurguYazi else r.soluk, 550, sw * .62f, Paint.Align.LEFT); yaz(sn.gun.v[i], x + sw * .32f, yc + sh * .18f, sh * .38f, if (sec) r.vurguYazi else r.yazi, 700, sw * .62f, Paint.Align.LEFT) }
            p.color = saydam(r.yazi, 0x2C); val k = max(1f, h * .006f); c.drawRect(0f, b, w, b + k, p); c.drawRect(0f, b + sh, w, b + sh + k, p); for (i in 1..2) c.drawRect(sw * i, b, sw * i + k, h, p) }
        /** Şablonlardaki kemer biçimi, çift çizgili çerçeve. */
        fun kemerli() { val uc = h * .13f; val o = RectF(0f, 0f, w, h); val ks = h * .2f; val yol = KemerZemin.yol(o, ks, uc); zemin(o, ks, yol); cizgi(yol, h * .014f, r.vurgu); val i = h * .035f; cizgi(KemerZemin.yol(RectF(i, i, w - i, h - i), ks * .85f, uc), h * .006f, r.vurgu)
            yaz(ust, w / 2, h * .2f, h * .075f, r.soluk, 500, w * .7f); yaz("${sn.ad}  ${sn.saat}", w / 2, h * .345f, h * .18f, r.yazi, 700, w * .8f); yaz(kalan, w / 2, h * .495f, h * .095f, r.vurgu, 600)
            altili(w * .035f, h * .58f, w * .965f, h * .93f, false, true) }
        /** Tek sıra: simgeli altı vakit; üstünde kısa bilgi. */
        fun serit() { val b = h * .3f; val o = RectF(0f, b, w, h); zemin(o, h * .14f)
            yaz("${sn.ad} ${sn.saat}  ·  $kalan", w / 2, b * .45f, h * .135f, Color.WHITE, 650, w * .96f, golge = true); altili(h * .04f, b + h * .035f, w - h * .04f, h * .965f, true, true) }
        /** Solda ilerleme halkası, sağda vakitler. */
        fun halka() { val o = RectF(0f, 0f, w, h); zemin(o, h * .14f); val m = h * .07f; val cap = min(h - 2 * m, w * .36f); val x = m + cap / 2; val y = h / 2; val k = cap * .065f; val a = RectF(x - cap / 2 + k / 2, y - cap / 2 + k / 2, x + cap / 2 - k / 2, y + cap / 2 - k / 2)
            p.style = Paint.Style.STROKE; p.strokeWidth = k; p.strokeCap = Paint.Cap.ROUND; p.color = r.iz; c.drawArc(a, 0f, 360f, false, p); p.color = r.vurgu; c.drawArc(a, -90f, max(1f, 360 * oran), false, p); p.style = Paint.Style.FILL
            yaz(sn.ad, x, y - cap * .2f, cap * .16f, r.vurgu, 650, cap * .66f); yaz(sn.saat, x, y + cap * .02f, cap * .25f, r.yazi, 700, cap * .74f); yaz(kalan, x, y + cap * .22f, cap * .1f, r.soluk, 550, cap * .62f)
            val sol = m * 2 + cap; val sw = (w - m - sol) / 3f; val sh = (h - 2 * m) / 2f
            for (i in 0 until 6) { val cx = sol + (i % 3 + .5f) * sw; val ty = m + (i / 3) * sh; val sec = i == sn.i; val q = h * .02f
                dolu(RectF(cx - sw / 2 + q, ty + q, cx + sw / 2 - q, ty + sh - q), h * .07f, if (sec) r.vurgu else saydam(r.yazi, 0x12))
                yaz(Vakit.ADLAR[i], cx, ty + sh * .32f, sh * .24f, if (sec) r.vurguYazi else r.soluk, 550, sw * .82f); yaz(sn.gun.v[i], cx, ty + sh * .67f, sh * .33f, if (sec) r.vurguYazi else r.yazi, 700, sw * .84f) } }
        /** Zeminsiz, gölgeli beyaz yazı. */
        fun sade() { val vr = if (palet(ctx) >= 0 && Color.luminance(r.vurgu) > .3f) r.vurgu else 0xFFF3D58A.toInt()
            yaz("${sn.ad}  ${sn.saat}", w / 2, h * .2f, h * .26f, Color.WHITE, 700, w * .94f, golge = true); yaz(kalan, w / 2, h * .43f, h * .12f, vr, 600, golge = true); val sw = w / 6f
            for (i in 0 until 6) { val x = sw * (i + .5f); val sec = i == sn.i; yaz(Vakit.ADLAR[i], x, h * .68f, h * .105f, if (sec) vr else 0xE6FFFFFF.toInt(), 550, sw * .92f, golge = true); yaz(sn.gun.v[i], x, h * .85f, h * .13f, if (sec) vr else Color.WHITE, 650, sw * .92f, golge = true) } }
    }
}
