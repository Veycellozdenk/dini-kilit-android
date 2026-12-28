package com.bizozdenkiz.kilit

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.RemoteViews
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Widget renk teması: zemin geçişi, yazı, soluk yazı, vurgu ve vurgu üstündeki yazı. */
class WPalet(val ad: String, val z1: Int, val z2: Int, val yazi: Int, val vurgu: Int, val vurguYazi: Int) {
    val soluk get() = (yazi and 0x00FFFFFF) or (0xB8 shl 24)
    val iz get() = (yazi and 0x00FFFFFF) or (0x2E shl 24)
}

/**
 * Boyutlanabilir vakit widget'ı (1x1'den 5x5'e). Görünüm, widget'ın o anki dp boyutuna göre tek bir resme çizilir;
 * kalan süre resmin üstündeki sistem kronometresidir, böylece uygulama uyanmadan saniye saniye işler.
 */
object WidgetCizim {
    val PALETLER = listOf(
        WPalet("Zümrüt Gece", 0xFF0F5A45.toInt(), 0xFF062A20.toInt(), Color.WHITE, 0xFFE9C46A.toInt(), 0xFF123528.toInt()),
        WPalet("Sedef Bahçesi", 0xFFF9F8F0.toInt(), 0xFFE3EAD6.toInt(), 0xFF22352A.toInt(), 0xFF3F5E45.toInt(), Color.WHITE),
        WPalet("Gül Şafağı", 0xFFFEF3F5.toInt(), 0xFFF2D0D9.toInt(), 0xFF4A1C2D.toInt(), 0xFF7E2E4A.toInt(), Color.WHITE),
        WPalet("Çini İncisi", 0xFFF1FAFB.toInt(), 0xFFCBE6EB.toInt(), 0xFF123C43.toInt(), 0xFF1C6774.toInt(), Color.WHITE),
        WPalet("Kum ve Zeytin", 0xFFFCF5E6.toInt(), 0xFFEAD7B5.toInt(), 0xFF3B3218.toInt(), 0xFF5F6E34.toInt(), Color.WHITE),
        WPalet("Leylak Huzuru", 0xFFF6F2FE.toInt(), 0xFFDAD0F0.toInt(), 0xFF2C2858.toInt(), 0xFF545299.toInt(), Color.WHITE),
        WPalet("Gece Laciverti", 0xFF1D3260.toInt(), 0xFF0A1226.toInt(), Color.WHITE, 0xFF9CC4FF.toInt(), 0xFF0E1B38.toInt()),
        WPalet("Siyah Altın", 0xFF242424.toInt(), 0xFF050505.toInt(), Color.WHITE, 0xFFD4AF37.toInt(), 0xFF1A1A1A.toInt()))
    val OPAKLIK = intArrayOf(100, 85, 65, 40)

    private fun p(ctx: Context) = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE)
    /** Widget'ı daha önce ayarlamış olanın görünümü değişmez; ilk kez kuran Zümrüt Kavis ile başlar. */
    fun tasarim(ctx: Context) = p(ctx).getInt("tasarim", if (p(ctx).contains("palet")) 0 else 1).coerceIn(0, TASARIM_AD.size - 1)
    /** Seçili renk: Klasik'te palet numarası, diğer tasarımlarda -1 = tasarımın kendi rengi. */
    fun paletNo(ctx: Context, tas: Int = tasarim(ctx)) = if (tas == 0) p(ctx).getInt("palet", 0).coerceIn(0, PALETLER.size - 1) else p(ctx).getInt("palet$tas", -1).coerceIn(-1, PALETLER.size - 1)
    fun opaklik(ctx: Context, tas: Int = tasarim(ctx)) = if (tas == 0) p(ctx).getInt("opaklik", 100) else p(ctx).getInt("opaklik$tas", if (tas == CAM) 40 else 100)
    fun ayarla(ctx: Context, tas: Int, palet: Int, opaklik: Int) { val ek = if (tas == 0) "" else "$tas"; p(ctx).edit().putInt("tasarim", tas).putInt("palet$ek", palet).putInt("opaklik$ek", opaklik).apply() }
    fun renk(ctx: Context, tas: Int = tasarim(ctx), palet: Int = paletNo(ctx, tas)): WPalet = when { tas == GOK -> Gok.simdiki(Vakit.sonraki(ctx, simdi()).i).palet; palet >= 0 -> PALETLER[palet]; else -> OZGUN[tas] }
    /** Test: günün başka bir saati (dakika); -1 = gerçek saat. */
    @Volatile var denemeDk = -1
    internal fun simdi(): Calendar = Calendar.getInstance().apply { if (denemeDk >= 0) { set(Calendar.HOUR_OF_DAY, denemeDk / 60); set(Calendar.MINUTE, denemeDk % 60); set(Calendar.SECOND, 0) } }

    /** Kronometrenin yeri, widget boyutunun oranı olarak kullanılır; yazı kutuya kendiliğinden sığar. */
    internal class Sayac(val kutu: RectF, val saat: RectF? = null, val renk: Int? = null, val sola: Boolean = false, val saatSaga: Boolean = false)

    /** Widget tasarımları. İlki eskiden beri olan görünüm; diğerlerinin çizimi TasarimCizer'da. */
    val TASARIM_AD = listOf("Klasik", "Zümrüt Kavis", "Güneş Yayı", "Saydam Cam", "Günün Göğü", "Yüzen Kapsüller")
    const val CAM = 3; const val GOK = 4; const val KAPSUL = 5
    /** Tasarımların kendi renkleri (Klasik ve Günün Göğü dışında). */
    private val OZGUN = listOf(PALETLER[0],
        WPalet("Zümrüt Kavis", 0xFF1D6A4C.toInt(), 0xFF0B3324.toInt(), Color.WHITE, 0xFFF0C869.toInt(), 0xFF17382A.toInt()),
        WPalet("Güneş Yayı", 0xFF26306E.toInt(), 0xFF8A4E86.toInt(), Color.WHITE, 0xFFFFD27A.toInt(), 0xFF2A2450.toInt()),
        WPalet("Saydam Cam", 0xFF1A2148.toInt(), 0xFF0B1030.toInt(), Color.WHITE, Color.WHITE, 0xFF1B2A66.toInt()),
        PALETLER[0],
        WPalet("Yüzen Kapsüller", 0xFFFBF6EA.toInt(), 0xFFF6EEDC.toInt(), 0xFF2B3A2F.toInt(), 0xFFB9572F.toInt(), Color.WHITE))

    /** Widget'ın dikey ekrandaki boyutu (dp); ana ekran bildirmezse varsayılan. */
    fun boyut(o: Bundle?, w0: Int, h0: Int): Pair<Int, Int> {
        val w = o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0
        val h = o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
        return (if (w > 20) w else w0) to (if (h > 20) h else h0)
    }

    /** Önceki vakitten sıradaki vakte geçen sürenin oranı ve kalan süre (ms). */
    internal fun sure(ctx: Context, sn: Vakit.Sonraki, simdi: Calendar): Pair<Float, Long> {
        fun dk(s: String) = s.split(':').let { it[0].toInt() * 60 + it[1].toInt() }
        val toplam = if (sn.i > 0) dk(sn.gun.v[sn.i]) - dk(sn.gun.v[sn.i - 1])
            else 24 * 60 - dk(Vakit.gun(ctx, (simdi.clone() as Calendar).apply { if (sn.gun.tarih == Vakit.gun(ctx, simdi).tarih) add(Calendar.DAY_OF_MONTH, -1) }).v[5]) + dk(sn.gun.v[0])
        val kalan = sn.kalanDk * 60_000L - (simdi.get(Calendar.SECOND) * 1000L + simdi.get(Calendar.MILLISECOND))
        return (1f - kalan / (max(1, toplam) * 60_000f)).coerceIn(0f, 1f) to max(0L, kalan)
    }

    /** Yalnız zemin (ayet/hadis widget'ı için). */
    fun zemin(ctx: Context, w: Int, h: Int, r: WPalet = renk(ctx), tas: Int = tasarim(ctx)): Bitmap {
        val k = olcek(ctx, w, h); val b = Bitmap.createBitmap(max(1, (w * k).toInt()), max(1, (h * k).toInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.scale(k, k); zeminCiz(c, w.toFloat(), h.toFloat(), r, opaklik(ctx, tas), tas); return b
    }
    /** RemoteViews resim sınırı için en çok ~1,3 milyon piksel. */
    private fun olcek(ctx: Context, w: Int, h: Int) = min(ctx.resources.displayMetrics.density, sqrt(1_300_000f / (w * h)))
    internal fun zeminCiz(c: Canvas, w: Float, h: Float, r: WPalet, opaklik: Int, tas: Int = 0) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG); p.shader = LinearGradient(0f, 0f, w * .4f, h, r.z1, r.z2, Shader.TileMode.CLAMP); p.alpha = (if (tas == CAM && Color.luminance(r.z1) > .4f) max(opaklik, 75) else opaklik) * 255 / 100 // açık renkli camda koyu yazı okunsun
        if (tas == 1 || tas == 2 || tas == GOK) p.shader = LinearGradient(0f, 0f, 0f, h, r.z1, r.z2, Shader.TileMode.CLAMP)
        val y = kose(w, h, tas); c.drawRoundRect(RectF(0f, 0f, w, h), y, y, p)
        if (tas == CAM) { // camın parlaması ve ince kenarı
            p.alpha = 255; p.shader = LinearGradient(0f, 0f, w, h, intArrayOf(0x2EFFFFFF, 0x08FFFFFF, 0x08FFFFFF), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP); c.drawRoundRect(RectF(0f, 0f, w, h), y, y, p)
            p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = 0x61FFFFFF; c.drawRoundRect(RectF(.5f, .5f, w - .5f, h - .5f), y - .5f, y - .5f, p) }
    }

    internal fun kose(w: Float, h: Float, tas: Int) = if (tas == 0) min(24f, min(w, h) * .3f) else min(28f, min(w, h) * .32f)

    /** Widget resmi ve kronometrenin yeri. */
    internal fun resim(ctx: Context, w: Int, h: Int, r: WPalet, sn: Vakit.Sonraki, oran: Float, altili: Boolean = false, tas: Int = 0, enCok: Float = 9f): Pair<Bitmap, Sayac> {
        val k = min(enCok, olcek(ctx, w, h)); val b = Bitmap.createBitmap(max(1, (w * k).toInt()), max(1, (h * k).toInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.scale(k, k)
        if (tas > 0) return b to TasarimCizer(ctx, c, w.toFloat(), h.toFloat(), r, sn, oran, altili, tas, opaklik(ctx, tas)).ciz()
        zeminCiz(c, w.toFloat(), h.toFloat(), r, opaklik(ctx, 0))
        return b to Cizer(ctx, c, w.toFloat(), h.toFloat(), r, sn, oran, altili).ciz()
    }
    /** Tasarım seçimindeki küçük resim: geri sayım ve saat o anki değerleriyle resme yazılır. */
    fun ornek(ctx: Context, w: Int, h: Int, tas: Int, altili: Boolean = false): Bitmap {
        val simdi = simdi(); val sn = Vakit.sonraki(ctx, simdi); val (oran, kalan) = sure(ctx, sn, simdi); val r = renk(ctx, tas)
        val (b, s) = resim(ctx, w, h, r, sn, oran, altili, tas, 1.6f); val c = Canvas(b); c.scale(b.width / w.toFloat(), b.height / h.toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
        fun yaz(o: RectF, m: String, renk: Int, hiza: Int) { p.textSize = 100f; p.textSize = min(100f * o.width() / p.measureText(m), o.height() / 1.18f); p.color = renk; val g = p.measureText(m)
            c.drawText(m, when (hiza) { 0 -> o.centerX() - g / 2; 1 -> o.left; else -> o.right - g }, o.centerY() - (p.fontMetrics.ascent + p.fontMetrics.descent) / 2, p) }
        val sn1 = kalan / 1000; yaz(s.kutu, if (sn1 >= 3600) "%d:%02d:%02d".format(sn1 / 3600, sn1 / 60 % 60, sn1 % 60) else "%02d:%02d".format(sn1 / 60, sn1 % 60), s.renk ?: r.yazi, if (s.sola) 1 else 0)
        s.saat?.let { yaz(it, "%02d:%02d".format(simdi.get(Calendar.HOUR_OF_DAY), simdi.get(Calendar.MINUTE)), r.yazi, if (s.saatSaga) 2 else 1) }
        return b
    }
    /** [altili]: tek satır yüksekliğinde altı vakit yan yana (5x1). */
    fun gorunum(ctx: Context, w: Int, h: Int, altili: Boolean = false, tas: Int = tasarim(ctx), r: WPalet = renk(ctx, tas)): RemoteViews {
        val simdi = simdi(); val sn = Vakit.sonraki(ctx, simdi); val (oran, kalan) = sure(ctx, sn, simdi)
        val (b, s) = resim(ctx, w, h, r, sn, oran, altili, tas)
        val rv = RemoteViews(ctx.packageName, R.layout.w_uyar)
        rv.setImageViewBitmap(R.id.w_resim, b)
        rv.setContentDescription(R.id.w_resim, "Sıradaki vakit ${sn.ad}, ${sn.saat}")
        // Bazı ana ekranlar (HyperOS) widget'ı bildirdiği dp boyutundan farklı ölçekte çizer: sayaç piksel ile değil, ağırlıklı boşluklarla (oranla) yerleştirilir.
        val sy = RemoteViews(ctx.packageName, if (s.sola) R.layout.w_sayac_sol else R.layout.w_sayac)
        sy.setTextColor(R.id.w_sayac, s.renk ?: r.yazi)
        sy.setChronometer(R.id.w_sayac, SystemClock.elapsedRealtime() + kalan, null, true)
        sy.setChronometerCountDown(R.id.w_sayac, true)
        yerlestir(ctx, rv, R.id.w_sk, sy, s.kutu, w, h)
        rv.removeAllViews(R.id.w_sk2)
        s.saat?.let { o -> val st = RemoteViews(ctx.packageName, if (s.saatSaga) R.layout.w_saat_sag else R.layout.w_saat); st.setTextColor(R.id.w_saat, r.yazi); yerlestir(ctx, rv, R.id.w_sk2, st, o, w, h) }
        rv.setOnClickPendingIntent(R.id.w_kok, Widgetlar.acPi(ctx, 4))
        return rv
    }

    private fun yerlestir(ctx: Context, rv: RemoteViews, kap: Int, ic: RemoteViews, o: RectF, w: Int, h: Int) {
        val sira = RemoteViews(ctx.packageName, R.layout.w_sira)
        sira.removeAllViews(R.id.w_sira)
        bosluk(ctx, sira, R.id.w_sira, YATAY, o.left / o.width()); sira.addView(R.id.w_sira, ic); bosluk(ctx, sira, R.id.w_sira, YATAY, (w - o.right) / o.width())
        rv.removeAllViews(kap)
        bosluk(ctx, rv, kap, DIKEY, o.top / o.height()); rv.addView(kap, sira); bosluk(ctx, rv, kap, DIKEY, (h - o.bottom) / o.height())
    }

    private val YATAY = intArrayOf(R.layout.w_x1, R.layout.w_x2, R.layout.w_x4, R.layout.w_x8, R.layout.w_x16, R.layout.w_x32, R.layout.w_x64, R.layout.w_x128, R.layout.w_x256)
    private val DIKEY = intArrayOf(R.layout.w_y1, R.layout.w_y2, R.layout.w_y4, R.layout.w_y8, R.layout.w_y16, R.layout.w_y32, R.layout.w_y64, R.layout.w_y128, R.layout.w_y256)
    /** Sayaç kutusunun [oran] katı boşluk: kutunun ağırlığı 16, boşluk ikinin kuvvetlerinden toplanır. */
    private fun bosluk(ctx: Context, rv: RemoteViews, id: Int, d: IntArray, oran: Float) { val n = Math.round(oran * 16f).coerceIn(0, 511)
        for (i in d.indices) if (n shr i and 1 == 1) rv.addView(id, RemoteViews(ctx.packageName, d[i])) }

    internal open class Cizer(val ctx: Context, val c: Canvas, val w: Float, val h: Float, val r: WPalet, val sn: Vakit.Sonraki, val oran: Float, val altili: Boolean) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { fontFeatureSettings = Yazi.ESIT_RAKAM }
        val kalin: Typeface = Yazi.tf(ctx, 650); val ince: Typeface = Yazi.tf(ctx, 480)
        val v get() = sn.gun.v

        /** Yazıyı en çok enCok genişliğe sığdırıp y'yi dikey orta alarak yazar. */
        fun yaz(s: String, x: Float, y: Float, boy: Float, renk: Int, hiza: Paint.Align = Paint.Align.CENTER, enCok: Float = w, kal: Boolean = true) {
            p.shader = null; p.style = Paint.Style.FILL; p.typeface = if (kal) kalin else ince; p.color = renk; p.textAlign = hiza; p.textSize = boy
            val g = p.measureText(s); if (g > enCok) p.textSize = boy * enCok / g
            val f = p.fontMetrics; c.drawText(s, x, y - (f.ascent + f.descent) / 2f, p)
        }
        /** Vakit kutularının köşesi. */
        open fun kutuKose(cw: Float, ch: Float) = min(12f, ch * .25f)
        fun halka(cx: Float, cy: Float, cap: Float) {
            val k = max(3.5f, cap * .07f); val y = cap / 2f - k / 2f; val o = RectF(cx - y, cy - y, cx + y, cy + y)
            p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = k; p.strokeCap = Paint.Cap.ROUND
            p.color = r.iz; c.drawArc(o, 0f, 360f, false, p); p.color = r.vurgu; c.drawArc(o, -90f, max(1f, 360f * oran), false, p); p.style = Paint.Style.FILL
        }
        /** İçinde vakit adı, geri sayım ve saat olan halka. */
        fun doluHalka(cx: Float, cy: Float, cap: Float): Sayac {
            halka(cx, cy, cap)
            yaz(sn.ad, cx, cy - cap * .2f, cap * .15f, r.vurgu, enCok = cap * .6f)
            yaz(sn.saat, cx, cy + cap * .22f, cap * .13f, r.soluk, enCok = cap * .5f)
            return Sayac(RectF(cx - cap * .37f, cy - cap * .105f, cx + cap * .37f, cy + cap * .125f))
        }
        fun vurguKutu(o: RectF, y: Float) { p.shader = null; p.style = Paint.Style.FILL; p.color = r.vurgu; c.drawRoundRect(o, y, y, p) }
        /** Vakit satırları: ad solda, saat sağda. */
        fun liste(l: Float, t: Float, sg: Float, alt: Float) {
            val dik = sg - l < 90f && (alt - t) / 6f >= 28f; val sh = min(if (dik) 42f else 34f, (alt - t) / 6f); val bas = t + ((alt - t) - sh * 6) / 2f; val dar = sg - l < 90f
            for (i in 0 until 6) { val y = bas + sh * (i + .5f); val sec = i == sn.i; val ic = if (dar) 5f else 10f
                if (sec) vurguKutu(RectF(l, y - sh / 2 + 1, sg, y + sh / 2 - 1), sh * .35f)
                if (dik) { yaz(Vakit.ADLAR[i], (l + sg) / 2f, y - sh * .21f, sh * .3f, if (sec) r.vurguYazi else r.soluk, enCok = sg - l - 6, kal = sec) // dar ve uzun: ad üstte, saat altta
                    yaz(v[i], (l + sg) / 2f, y + sh * .17f, sh * .38f, if (sec) r.vurguYazi else r.yazi, enCok = sg - l - 6); continue }
                val boy = min(if (dar) 11f else 15f, sh * .58f); val gen = sg - l - 2 * ic
                yaz(Vakit.ADLAR[i], l + ic, y, boy, if (sec) r.vurguYazi else r.soluk, Paint.Align.LEFT, gen * .52f, kal = sec)
                yaz(v[i], sg - ic, y, boy, if (sec) r.vurguYazi else r.yazi, Paint.Align.RIGHT, gen * .46f) }
        }
        /** Vakit kutuları: ad üstte, saat altta. */
        fun izgara(l: Float, t: Float, sg: Float, alt: Float, sutun: Int) {
            val satir = 6 / sutun; val ar = 5f; val cw = (sg - l - ar * (sutun - 1)) / sutun; val ch = (alt - t - ar * (satir - 1)) / satir
            // Altı ad (ve altı saat) aynı boyda: en geniş olan kutuya sığacak kadar
            fun ortak(boy: Float, yazi: Typeface, l: List<String>): Float { p.typeface = yazi; p.textSize = boy; val g = l.maxOf { p.measureText(it) }; return if (g > cw - 6) boy * (cw - 6) / g else boy }
            val adBoy = ortak(min(13f, ch * .28f), ince, Vakit.ADLAR.toList()); val saatBoy = ortak(min(18f, ch * .38f), kalin, v.toList())
            for (i in 0 until 6) { val x = l + (i % sutun) * (cw + ar); val y = t + (i / sutun) * (ch + ar); val sec = i == sn.i; val o = RectF(x, y, x + cw, y + ch)
                val yr = kutuKose(cw, ch)
                if (sec) vurguKutu(o, yr) else { p.shader = null; p.style = Paint.Style.FILL; p.color = (r.yazi and 0x00FFFFFF) or (0x12 shl 24); c.drawRoundRect(o, yr, yr, p) }
                yaz(Vakit.ADLAR[i], o.centerX(), y + ch * .31f, adBoy, if (sec) r.vurguYazi else r.soluk, enCok = cw - 6, kal = false)
                yaz(v[i], o.centerX(), y + ch * .68f, saatBoy, if (sec) r.vurguYazi else r.yazi, enCok = cw - 6) }
        }
        fun baslik(l: Float, sg: Float, y: Float, boy: Float) {
            yaz(Vakit.yerAdi(ctx), l, y, boy, r.yazi, Paint.Align.LEFT, (sg - l) * .5f)
            yaz(Vakit.gun(ctx).hicri, sg, y, boy, r.vurgu, Paint.Align.RIGHT, (sg - l) * .47f, kal = false)
        }
        /** Alta sığan bir ayet/hadis (kaynağıyla, kesilmeden). Seçili söz uzunsa günün kısa olanı. */
        fun soz(l: Float, t: Float, sg: Float, alt: Float, enBuyuk: Float = 15f, yalnizBak: Boolean = false): Boolean {
            val st = Store(ctx); val hepsi = st.sozler(); val uygun = hepsi.filter { it.acik && (it.kategori == "Ayet" || it.kategori == "Hadis") && it.kaynak.isNotBlank() }
            if (uygun.isEmpty()) return false
            val secili = hepsi.getOrNull(st.sIndex)?.takeIf { it.kategori == "Ayet" || it.kategori == "Hadis" }
            val gun = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
            val adaylar = listOfNotNull(secili) + List(uygun.size) { uygun[(gun + it) % uygun.size] }
            val gen = (sg - l).toInt()
            for (s in adaylar) for (boy in floatArrayOf(23f, 20.5f, 18f, 16.5f, 15f, 13.5f, 12f)) { if (boy > enBuyuk) continue
                p.shader = null; p.style = Paint.Style.FILL; p.typeface = ince; p.textAlign = Paint.Align.LEFT; p.color = r.yazi; p.textSize = boy
                val sl = StaticLayout.Builder.obtain(s.metin, 0, s.metin.length, p, gen).setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 1.08f).build()
                val top = sl.height + 18f
                if (top > alt - t) continue
                if (yalnizBak) return true
                val y0 = t + (alt - t - top) / 2f
                c.save(); c.translate(l, y0); sl.draw(c); c.restore()
                yaz(listOf(s.kisi, s.kaynak).filter { it.isNotBlank() }.joinToString(" · "), (l + sg) / 2f, y0 + sl.height + 10f, 11f, r.vurgu, enCok = sg - l, kal = false)
                return true
            }
            return false
        }

        open fun ciz(): Sayac {
            val dar = w < 110f; val orta = w < 220f; val alcak = h < 110f
            return when {
                altili && w >= 300f && h < 130f -> altiVakit()
                dar && alcak -> doluHalka(w / 2, h / 2, min(w, h) - 8f)
                alcak -> serit()
                dar -> { val cap = w - 10f; val s = doluHalka(w / 2, 5f + cap / 2, cap); val t = cap + 10f; val kalan = h - 6f - t
                    if (kalan >= 84f) liste(4f, t, w - 4f, h - 6f)
                    else { yaz(sn.ad, w / 2, t + kalan * .28f, min(15f, kalan * .3f), r.vurgu, enCok = w - 10); yaz(sn.saat, w / 2, t + kalan * .68f, min(22f, kalan * .42f), r.yazi, enCok = w - 10) }
                    s }
                orta && h < 220f -> doluHalka(w / 2, h / 2, min(w, h) - 18f)
                orta -> { val cap = min(w - 24f, h * .46f); val s = doluHalka(w / 2, 10f + cap / 2, cap); liste(12f, cap + 18f, w - 12f, h - 10f); s }
                h < 220f -> { val ust = if (h >= 135f) 30f else 0f; if (ust > 0) baslik(14f, w - 14f, 20f, 13f)
                    val cap = min(h - ust - 20f, w * .4f); val y = ust + (h - ust) / 2f - if (ust > 0) 2f else 0f
                    val s = doluHalka(12f + cap / 2, y, cap); val sol = cap + 24f
                    izgara(sol, max(ust + 4f, y - cap / 2), w - 12f, min(h - 12f, y + cap / 2), if (w - sol >= 175f) 3 else 2); s }
                else -> buyuk()
            }
        }
        /** Tek satırda sıradaki vakit, geri sayım, ilerleme çizgisi ve altı vaktin hepsi. */
        private fun altiVakit(): Sayac {
            val gen = min(118f, w * .28f); val cx = 10f + gen / 2
            yaz(sn.ad, cx, h * .24f, min(17f, h * .2f), r.vurgu, enCok = gen)
            val boy = min(gen / 4.3f, h * .3f)
            val cy = h * .82f; p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.strokeCap = Paint.Cap.ROUND
            val l = 16f; val sg = 4f + gen; p.color = r.iz; c.drawLine(l, cy, sg, cy, p); p.color = r.vurgu; c.drawLine(l, cy, l + (sg - l) * oran, cy, p); p.style = Paint.Style.FILL
            izgara(gen + 20f, 9f, w - 9f, h - 9f, 6)
            return Sayac(RectF(cx - gen / 2, h * .53f - boy * .62f, cx + gen / 2, h * .53f + boy * .62f))
        }
        /** Tek satır yüksekliğinde geniş widget: halka + ad/saat + geri sayım. */
        private fun serit(): Sayac {
            val cap = min(h - 14f, w * .3f); halka(10f + cap / 2, h / 2, cap)
            VakitIkon.ciz(c, sn.i, 10f + cap / 2, h / 2, cap * .24f, r.yazi)
            val x = cap + 20f; val gen = w - x - 10f
            if (w < 220f) {
                yaz("${sn.ad} · ${sn.saat}", x, h * .33f, 14f, r.vurgu, Paint.Align.LEFT, gen)
                val boy = min(24f, min(h * .3f, gen / 4.6f)); val en = min(gen, boy * 4.4f)
                return Sayac(RectF(x, h * .67f - boy * .62f, x + en, h * .67f + boy * .62f))
            }
            yaz(sn.ad, x, h * .34f, min(20f, h * .27f), r.yazi, Paint.Align.LEFT, gen * .42f)
            yaz(sn.saat, x, h * .68f, min(18f, h * .24f), r.vurgu, Paint.Align.LEFT, gen * .42f)
            val sol = x + gen * .42f; val boy = min(34f, min(h * .4f, (w - 12f - sol) / 4.4f))
            return Sayac(RectF(sol, h / 2 - boy * .62f, w - 10f, h / 2 + boy * .62f))
        }
        /** 3x3 ve üstü: başlık, halka + sıradaki vakit, altı vakit, yer kalırsa ayet/hadis. */
        private fun buyuk(): Sayac {
            baslik(16f, w - 16f, 24f, 15f)
            val sozlu = h >= 330f; val izH = if (sozlu) min(124f, h * .3f) else min(118f, h * .4f)
            val cap = min(w * .44f, if (sozlu) min(150f, h * .36f) else h - 40f - izH - 24f)
            val y = 42f + cap / 2; val s = doluHalka(16f + cap / 2, y, cap)
            val x = 16f + cap + 16f; val gen = w - x - 12f
            yaz("Sıradaki vakit", x, y - cap * .3f, 13f, r.soluk, Paint.Align.LEFT, gen, kal = false)
            yaz(sn.ad, x, y - cap * .06f, min(36f, cap * .26f), r.yazi, Paint.Align.LEFT, gen)
            yaz(sn.saat, x, y + cap * .24f, min(26f, cap * .19f), r.vurgu, Paint.Align.LEFT, gen)
            val iz = 42f + cap + 12f
            if (!sozlu) { izgara(14f, iz, w - 14f, h - 12f, 3); return s }
            if (soz(20f, iz + izH + 6f, w - 20f, h - 8f)) izgara(14f, iz, w - 14f, iz + izH, 3)
            else izgara(14f, iz, w - 14f, h - 12f, 3)
            return s
        }
    }
}
