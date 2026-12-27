package com.bizozdenkiz.kilit

import android.content.Context
import android.graphics.*
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

/** Kilit ekranındaki vakit kartı: altı genel, dört temaya özel görünüm, takvim yaprağı ve on şablon (KartSablon.kt) × (temanın rengi + sekiz palet) × zemin görünürlüğü. */
object VakitKart {
    val STIL_AD = listOf("Klasik", "Tablo", "Kemerli", "Şerit", "Halka", "Sade", "Gökyüzü", "Kadran", "Çizgi", "Mozaik", "Takvim") + KartSablon.AD
    /** İlk dört uygulama temasının kendi kartı: 6 + uiTema. */
    const val TEMALI = 6
    /** On şablonun ilki. */
    const val SABLON = 11
    /** Duvar takvimi yaprağı: teması kaldırıldı, kart genel görünümlerden biri olarak kaldı. */
    const val TAKVIM = 10
    private fun temali(s: Int) = s in TEMALI until TAKVIM
    /** Bazı görünümler daha yüksek kart ister (genel karta göre). */
    fun boyKat(ctx: Context, stil: Int = stil(ctx)) = if (stil >= SABLON) KartSablon.boyKat(stil - SABLON) else when (stil) { 6 -> 1.35f; 7 -> 1.45f; 9 -> 1.1f; 10 -> 1.25f; else -> 1f }
    /** Uygulama teması değişince: temanın kendi kartı varsa ona geçilir, ayrılınca kullanıcının önceki kartı geri gelir. */
    fun temayaUy(ctx: Context, uiTema: Int) { val s = stil(ctx)
        if (uiTema < 5) { if (!temali(s)) p(ctx).edit().putInt("vkOnceStil", s).putInt("vkOncePalet", palet(ctx)).apply(); ayarla(ctx, TEMALI + uiTema, -1, opaklik(ctx)) }
        else if (temali(s)) oncekineDon(ctx, s) }
    /** Kart [s] ise tema kartından önceki kart geri gelir. */
    fun oncekineDon(ctx: Context, s: Int) { if (stil(ctx) == s) ayarla(ctx, p(ctx).getInt("vkOnceStil", 0).let { if (it !in STIL_AD.indices || temali(it)) 0 else it }, p(ctx).getInt("vkOncePalet", -1), opaklik(ctx)) }
    private val TEMA_PALET = arrayOf(
        WPalet("Tema", 0xE6251B5C.toInt(), 0xE64A2478.toInt(), Color.WHITE, 0xFFFFB3E2.toInt(), 0xFF251B5C.toInt()),
        WPalet("Tema", 0xFF151517.toInt(), 0xFF0B0B0C.toInt(), Color.WHITE, 0xFFF59E0B.toInt(), 0xFF111111.toInt()),
        WPalet("Tema", 0xFF000000.toInt(), 0xFF000000.toInt(), Color.WHITE, 0xFF8F7BFF.toInt(), Color.WHITE),
        WPalet("Tema", 0xFFFFFFFF.toInt(), 0xFFF1F1FF.toInt(), 0xFF1D1B3A.toInt(), 0xFF5558E8.toInt(), Color.WHITE),
        WPalet("Tema", 0xFFFFFDF6.toInt(), 0xFFFFFDF6.toInt(), 0xFF1D2B52.toInt(), 0xFFD50A16.toInt(), Color.WHITE))
    private fun p(ctx: Context) = ctx.getSharedPreferences("kilit", Context.MODE_PRIVATE)
    fun stil(ctx: Context) = p(ctx).getInt("vkStil", 0).coerceIn(0, STIL_AD.size - 1)
    /** -1: kilit ekranı temasının kendi rengi. */
    fun palet(ctx: Context) = p(ctx).getInt("vkPalet", -1).coerceIn(-1, WidgetCizim.PALETLER.size - 1)
    fun opaklik(ctx: Context) = p(ctx).getInt("vkOpak", 100)
    fun ayarla(ctx: Context, stil: Int, palet: Int, opaklik: Int) = p(ctx).edit().putInt("vkStil", stil).putInt("vkPalet", palet).putInt("vkOpak", opaklik).apply()
    fun renkler(ctx: Context, temaRenk: Int, stil: Int = stil(ctx)): WPalet = palet(ctx).let { if (it >= 0) WidgetCizim.PALETLER[it] else temaninki(ctx, temaRenk, stil) }.let { r ->
        // Gökyüzü yayının yazıları beyazdır: açık paletlerde zemin paletin vurgu renginden koyulaştırılır
        if (stil != 6 || Color.luminance(r.z1) < .4f) r else { val koyu = { o: Float -> Color.rgb((Color.red(r.vurgu) * o).toInt(), (Color.green(r.vurgu) * o).toInt(), (Color.blue(r.vurgu) * o).toInt()) }; WPalet(r.ad, koyu(.75f), koyu(.45f), Color.WHITE, r.z1, koyu(.45f)) } }
    fun temaninki(ctx: Context, temaRenk: Int, stil: Int = stil(ctx)): WPalet = if (stil >= SABLON) KartSablon.PALET[stil - SABLON] else if (stil >= TEMALI) TEMA_PALET[stil - TEMALI] else WPalet("Tema", 0xFFFDFBF5.toInt(), 0xFFF6F1E6.toInt(), 0xFF1E1A17.toInt(), temaRenk, Color.WHITE)

    fun ciz(ctx: Context, c: Canvas, l: Float, t: Float, w: Float, h: Float, temaRenk: Int, k: Calendar, stil: Int = stil(ctx)) {
        val r = renkler(ctx, temaRenk, stil); val sn = Vakit.sonraki(ctx, k); val op = opaklik(ctx); val oran = WidgetCizim.sure(ctx, sn, k).first
        c.save(); c.translate(l, t); if (stil >= SABLON) KartSablon(ctx, c, r, palet(ctx) < 0, sn, op, oran).ciz(stil - SABLON, w, h) else Ciz(ctx, c, w, h, r, sn, op, oran, k).ciz(stil); c.restore()
    }

    private class Ciz(val ctx: Context, val c: Canvas, val w: Float, val h: Float, val r: WPalet, val sn: Vakit.Sonraki, val op: Int, val oran: Float, val k: Calendar) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        val kalan = "${Vakit.kalanYazi(sn.kalanDk)} kaldı"
        val ust = listOf(Vakit.gun(ctx, k).hicri, Vakit.yerAdi(ctx)).filter { it.isNotBlank() }.joinToString("  ·  ")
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
                yaz(Vakit.ADLAR[i], x, t + b * if (simge) .54f else .3f, b * if (simge) .2f else .28f, y1, if (sec) 650 else 500, sw * .8f)
                yaz(sn.gun.v[i], x, t + b * if (simge) .8f else .71f, b * if (simge) .24f else .34f, y2, 650, sw * .8f) }
        }
        fun ciz(stil: Int) { when (stil) { 1 -> tablo(); 2 -> kemerli(); 3 -> serit(); 4 -> halka(); 5 -> sade(); 6 -> gokyuzu(); 7 -> kadran(); 8 -> cizgili(); 9 -> mozaik(); 10 -> takvim(); else -> klasik() } }
        val kisa = Vakit.kalanYazi(sn.kalanDk)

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
            yaz(ust, w / 2, h * .228f, h * .07f, r.soluk, 550, w * .7f); yaz("${sn.ad}  ${sn.saat}", w / 2, h * .362f, h * .165f, r.yazi, 700, w * .8f); yaz(kalan, w / 2, h * .505f, h * .09f, r.vurgu, 600)
            altili(w * .035f, h * .59f, w * .965f, h * .93f, false, true) }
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
        // ---------- Temaların kendi kartları ----------
        /** Neon Cam: vakit yayı. */
        fun gokyuzu() { val o = RectF(0f, 0f, w, h); zemin(o, h * .12f); cizgi(Path().apply { addRoundRect(o, h * .12f, h * .12f, Path.Direction.CW) }, max(1f, h * .005f), 0x55FFFFFF)
            yaz("${sn.ad} ${sn.saat}  ·  $kalan", w / 2, h * .12f, h * .115f, r.yazi, 650, w * .92f)
            TemaCizim.yay(c, ctx, w * .035f, h * .25f, w * .93f, h * .72f, sn.gun.v, sn.i, TemaCizim.simdiDk(ctx, sn, k), h * .082f, h * .02f) }
        /** Gece Premium: solda 24 saat kadranı, sağda altı vakit. */
        fun kadran() { val y = h / 2; zemin(RectF(0f, 0f, w, h), h / 2); TemaCizim.kadran(c, ctx, y, y, h * .455f, sn.gun.v, sn.i, k, r.vurgu, false)
            yaz("${sn.ad} ${sn.saat}", y, y - h * .115f, h * .072f, r.soluk, 600, h * .52f); yaz(kisa, y, y + h * .01f, h * .135f, r.yazi, 700, h * .56f); yaz("kaldı", y, y + h * .125f, h * .065f, r.vurgu, 600)
            val l = h * 1.01f; val sag = w - h * .13f
            for (i in 0 until 6) { val x = l + (sag - l) * (i % 2 + .5f) / 2f; val ty = h * (.2f + i / 2 * .3f); val sec = i == sn.i
                yaz(Vakit.ADLAR[i], x, ty - h * .055f, h * .072f, if (sec) r.vurgu else r.soluk, 550, (sag - l) * .42f); yaz(sn.gun.v[i], x, ty + h * .048f, h * .1f, if (sec) r.vurgu else r.yazi, 700, (sag - l) * .42f) } }
        /** Koyu Ayar: iki satır yazı ve ilerleme çizgisi; ışıklı fotoğrafta da okunsun diye arkası hafif karartılır. */
        fun cizgili() { val on = if (sn.i == 0) 5 else sn.i - 1
            dolu(RectF(0f, 0f, w, h), h * .14f, (op * 150 / 100) shl 24); val b = h * .31f; val m = w * .045f; val sg = w - m
            yaz(sn.ad, m, h * .3f, b, Color.WHITE, 800, w * .5f, Paint.Align.LEFT, true); yaz(sn.saat, sg, h * .3f, b, Color.WHITE, 800, w * .38f, Paint.Align.RIGHT, true)
            dolu(RectF(m, h * .57f, sg, h * .615f), h * .03f, 0x66FFFFFF); dolu(RectF(m, h * .57f, m + max(h * .045f, (sg - m) * oran), h * .615f), h * .03f, r.vurgu)
            val onceki = if (sn.i == 0) Vakit.gun(ctx, k).let { if (it.tarih == sn.gun.tarih) "" else it.v[5] } else sn.gun.v[on]
            yaz("${Vakit.ADLAR[on]} $onceki".trim(), m, h * .79f, h * .14f, Color.WHITE, 600, w * .43f, Paint.Align.LEFT, true); yaz(kalan, sg, h * .79f, h * .14f, Color.WHITE, 700, w * .46f, Paint.Align.RIGHT, true) }
        /** Açık Cam: üç ayrı kutu. */
        fun mozaik() { val a = h * .05f; val b = h * .53f; val x = w * .64f; val y = h * .13f
            zemin(RectF(0f, 0f, x - a, b), y); yaz("Sıradaki  ·  ${sn.saat}", w * .045f, b * .27f, h * .1f, r.soluk, 550, x * .84f, Paint.Align.LEFT); yaz(sn.ad, w * .045f, b * .67f, h * .22f, r.yazi, 800, x * .84f, Paint.Align.LEFT)
            val z = RectF(x, 0f, w, b); dolu(z, y, saydam(r.vurgu, op * 255 / 100)); val s = sn.kalanDk >= 60; yaz(if (s) "%d:%02d".format(sn.kalanDk / 60, sn.kalanDk % 60) else "${sn.kalanDk}", z.centerX(), b * .4f, h * .23f, r.vurguYazi, 800, z.width() * .84f); yaz(if (s) "saat kaldı" else "dakika kaldı", z.centerX(), b * .77f, h * .095f, r.vurguYazi, 600, z.width() * .86f)
            zemin(RectF(0f, b + a, w, h), y); altili(w * .015f, b + a * 1.3f, w * .985f, h - a * .3f, false, false) }
        /** Duvar takvimi yaprağı. */
        fun takvim() { val y = h * .035f; zemin(RectF(0f, 0f, w, h), y); val b = h * .19f; val L = r.yazi; val m = w * .035f
            c.save(); c.clipRect(0f, 0f, w, b); dolu(RectF(0f, 0f, w, h), y, r.vurgu); c.restore(); yaz(TemaCizim.AYLAR[k.get(Calendar.MONTH)].uppercase(java.util.Locale("tr")), m, b * .52f, b * .66f, r.vurguYazi, 750, w * .5f, Paint.Align.LEFT); yaz("${k.get(Calendar.YEAR)}", w - m, b * .52f, b * .66f, r.vurguYazi, 750, w * .3f, Paint.Align.RIGHT)
            yaz("${k.get(Calendar.DAY_OF_MONTH)}", w * .165f, h * .435f, h * .5f, r.vurgu, 800, w * .27f)
            val x = w * .33f; yaz("${TemaCizim.GUNLER[k.get(Calendar.DAY_OF_WEEK) - 1]}  ·  ${Vakit.gun(ctx, k).hicri}", x, h * .275f, h * .095f, r.soluk, 600, w * .63f, Paint.Align.LEFT); yaz("${sn.ad} ${sn.saat}", x, h * .425f, h * .18f, L, 800, w * .63f, Paint.Align.LEFT); yaz(kalan, x, h * .575f, h * .115f, r.vurgu, 700, w * .63f, Paint.Align.LEFT)
            val t = h * .68f; val sw = w / 6f; p.color = L; c.drawRect(0f, t, w, t + h * .008f, p)
            for (i in 0 until 6) { val cx = sw * (i + .5f); val sec = i == sn.i; if (sec) { p.color = L; c.save(); c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w, h), y, y, Path.Direction.CW) }); c.drawRect(sw * i, t, sw * (i + 1), h, p); c.restore() }
                yaz(Vakit.ADLAR[i], cx, t + (h - t) * .3f, h * .09f, if (sec) r.z1 else r.soluk, 600, sw * .9f); yaz(sn.gun.v[i], cx, t + (h - t) * .69f, h * .125f, if (sec) r.z1 else L, 750, sw * .9f) } }
    }
}
