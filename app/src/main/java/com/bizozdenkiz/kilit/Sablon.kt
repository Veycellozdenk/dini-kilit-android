package com.bizozdenkiz.kilit

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.*

/** Uygulamanın yazı tipi (Ayarlar > Yazı tipi). Dosyalar assets/yazi altında (hepsi OFL); açılamazsa telefonun kendi yazısı kullanılır. */
object Yazi {
    /** Son seçenek (ilk değer): her temanın kendi yazısı. */
    val AD = listOf("Yalın", "Yumuşak", "Geniş", "Klasik", "Temanın yazısı")
    const val TEMANIN = 4
    private val DOSYA = arrayOf("figtree.ttf", "nunito.ttf", "jakarta.ttf", "serif.ttf", "outfit.ttf", "sora.ttf", "manrope.ttf", "sofia.ttf")
    private const val KLASIK = 3
    /** Rakamlar eşit genişlikte: geri sayım işlerken yazı sağa sola oynamaz. */
    const val ESIT_RAKAM = "tnum"
    private val onbellek = HashMap<Int, Typeface>()
    /** Duvar kâğıdı çizimlerinin çoğunda Context yok; Store kurulurken buraya yazılır. */
    @Volatile var uygulama: Context? = null
    fun secili(ctx: Context) = ctx.getSharedPreferences("kilit", Context.MODE_PRIVATE).getInt("yaziTipi", TEMANIN).coerceIn(0, TEMANIN)
    fun temaninki(ctx: Context) = when (ctx.getSharedPreferences("kilit", Context.MODE_PRIVATE).getInt("ui", 5)) { 0 -> 4; 1 -> 5; 2 -> 6; 4 -> 7; else -> 0 }
    /** Çizimde kullanılacak yazı dosyası. */
    fun no(ctx: Context) = secili(ctx).let { if (it == TEMANIN) temaninki(ctx) else it }
    /** Dar yazı (Cumhuriyet) aynı okunurlukta kalsın diye biraz büyütülür. */
    fun carpan(ctx: Context) = if (no(ctx) == 7) 1.1f else 1f
    fun ayarla(ctx: Context, no: Int) = ctx.getSharedPreferences("kilit", Context.MODE_PRIVATE).edit().putInt("yaziTipi", no).apply()
    @Synchronized fun tf(ctx: Context, kalinlik: Int, boy: Float = 14f, no: Int = no(ctx)): Typeface { val o = if (no == KLASIK && boy >= 60f) 32 else 14
        return onbellek.getOrPut((no * 1000 + kalinlik) * 100 + o) { runCatching { Typeface.Builder(ctx.applicationContext.assets, "yazi/${DOSYA[no]}")
            .setFontVariationSettings("'wght' $kalinlik" + if (no == KLASIK) ", 'opsz' $o" else "").build() }.getOrNull()
            ?: Typeface.create(if (no == KLASIK) Typeface.SERIF else Typeface.SANS_SERIF, if (kalinlik >= 600) Typeface.BOLD else Typeface.NORMAL) } }
    fun resimde(kalin: Boolean): Typeface = uygulama?.let { tf(it, if (kalin) 700 else 500) } ?: Typeface.create(Typeface.SANS_SERIF, if (kalin) Typeface.BOLD else Typeface.NORMAL)
}

/** Kullanıcının hazırladığı beş ana ekran şablonundan biri: temizlenmiş görseller (assets/tema/tN*) ve yazı yerleri (duzen.json, şablon pikseli). */
class Sablon private constructor(private val ctx: Context, val no: Int, val d: JSONObject) {
    val gen = d.getInt("W").toFloat(); val boy = d.getInt("H").toFloat()
    /** Şablona basılı gelen sabit yazılar: görselden silinir (.github/yazi_sil.py), seçili yazı tipiyle çizilir. */
    val sabit: JSONArray by lazy { runCatching { JSONArray(ctx.assets.open("tema/sabit.json").bufferedReader().readText()).getJSONArray(no) }.getOrDefault(JSONArray()) }
    /** Kaza düğmesi açıkken Kıble satırı dört düğmeli çizilir. */
    val dortlu: DortluSatir? by lazy { runCatching { DortluSatir(JSONArray(ctx.assets.open("tema/dort.json").bufferedReader().readText()).getJSONObject(no)) }.getOrNull() }
    fun renk(ad: String) = Color.parseColor("#" + d.getString(ad))
    private val resimler = HashMap<String, Bitmap?>()
    fun resim(ek: String): Bitmap? = resimler.getOrPut(ek) { runCatching { varlikAc(ctx, "tema/t$no$ek").use { BitmapFactory.decodeStream(it) } }.getOrNull() }
    companion object {
        private var son: Sablon? = null
        /** uiTema 5-9 → şablon; diğer temalarda ya da dosya yoksa null. */
        fun al(ctx: Context, uiTema: Int): Sablon? { val n = uiTema - 5; if (n !in 0..4) return null
            son?.let { if (it.no == n) return it }
            return runCatching { Sablon(ctx.applicationContext, n, JSONArray(ctx.assets.open("tema/duzen.json").bufferedReader().readText()).getJSONObject(n)) }.getOrNull()?.also { son = it } }
    }
}
private fun JSONArray.f(i: Int) = getDouble(i).toFloat()
private fun JSONObject.f(k: String) = getDouble(k).toFloat()
private fun JSONArray.kutu() = RectF(f(0), f(1), f(2), f(3))

/** Şablon ana ekranı: görselin üstüne canlı vakitler, geri sayım ve gezen vurgu çizilir. */
@SuppressLint("ViewConstructor")
class SablonView(ctx: Context, private val s: Sablon, private val zemin: Int, private val sure: String, private val kaza: Boolean, private val dokun: (Int) -> Unit) : View(ctx) {
    private val dl = if (kaza) s.dortlu?.takeIf { s.resim("_dort.jpg") != null } else null
    private val kilit = Kaza.kilitli(ctx); private val borc = if (dl != null && Kaza.sayiGoster(ctx)) Kaza.ozet(ctx).toplam else 0
    private val boy get() = s.boy - (dl?.kis ?: 0f)
    /** Satırın altındaki her şey, küçülen satır kadar yukarı kayar. */
    private fun yk(y: Float) = if (dl != null && y >= dl.alt) y - dl.kis else y
    /** Durum çubuğu yüksekliği (px): şablon bu kadar aşağı kayar, üstü görselin ilk satırının yumuşatılmış devamıyla dolar. */
    var ust = 0; set(v) { if (field != v) { field = v; requestLayout(); invalidate() } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { fontFeatureSettings = Yazi.ESIT_RAKAM }
    private val olcek get() = width / s.gen
    private fun kay(k: Float) = max(0f, ust / k - 26f)
    override fun onMeasure(w: Int, h: Int) { val g = MeasureSpec.getSize(w); val k = g / s.gen; setMeasuredDimension(g, ((boy + kay(k)) * k).toInt()) }

    private fun yaz(c: Canvas, m: String, x: Float, y: Float, boy: Float, kalinlik: Int, hiza: String, renk: Int, enCok: Float): Float {
        p.shader = null; p.style = Paint.Style.FILL; p.typeface = Yazi.tf(context, kalinlik, boy); p.color = renk; p.textSize = boy
        p.textAlign = if (hiza == "l") Paint.Align.LEFT else Paint.Align.CENTER
        var g = p.measureText(m); if (g > enCok) { p.textSize = boy * enCok / g; g = enCok }
        c.drawText(m, x, y + p.textSize * .335f, p); return g
    }
    private fun simge(c: Canvas, ad: String, x: Float, y: Float, renk: Int, k: Float) { val b = s.resim(ad) ?: return
        p.shader = null; p.colorFilter = PorterDuffColorFilter(renk, PorterDuff.Mode.SRC_IN); p.color = Color.WHITE; c.drawBitmap(b, null, RectF(x, y, x + b.width / k, y + b.height / k), p); p.colorFilter = null }

    override fun onDraw(c: Canvas) {
        val b = s.resim(".jpg") ?: return; val k = olcek; val kb = b.width / s.gen; val o = kay(k)
        c.save(); c.scale(k, k)
        p.shader = null; p.colorFilter = null; p.color = Color.WHITE
        if (o > 0f) c.drawBitmap(tepe(b, (o * kb).toInt().coerceAtLeast(8)), null, RectF(0f, 0f, s.gen, o + 1f), p)
        c.translate(0f, o)
        if (dl == null) c.drawBitmap(b, null, RectF(0f, 0f, s.gen, s.boy), p) else {
            val u = (dl.ust * kb).toInt(); val a = (dl.alt * kb).toInt(); val dy = dl.alt - dl.kis
            c.drawBitmap(b, Rect(0, 0, b.width, u + 1), RectF(0f, 0f, s.gen, (u + 1) / kb), p)
            c.drawBitmap(b, Rect(0, a, b.width, b.height), RectF(0f, dy - .5f, s.gen, boy), p)
            c.drawBitmap(s.resim("_dort.jpg")!!, null, RectF(0f, dl.ust, s.gen, dy), p) }
        val simdi = Calendar.getInstance(); val sn = Vakit.sonraki(context, simdi); val (oran, kalan) = WidgetCizim.sure(context, sn, simdi); val ks = kalan / 1000
        s.d.optJSONArray("halka")?.let { h -> // ilerleme yayı
            p.style = Paint.Style.STROKE; p.strokeWidth = 7f; p.strokeCap = Paint.Cap.ROUND; p.color = Color.parseColor("#" + h.getString(3))
            val r = h.f(2); c.drawArc(RectF(h.f(0) - r, h.f(1) - r, h.f(0) + r, h.f(1) + r), -90f, max(1f, 360f * oran), false, p); p.style = Paint.Style.FILL }
        s.d.optJSONArray("centik")?.let { h -> // çini halkası: geçen süre altın, kalan süre turkuaz çentik
            p.style = Paint.Style.STROKE; p.strokeWidth = 3.4f; p.strokeCap = Paint.Cap.ROUND
            for (i in 0 until 72) { val a = Math.toRadians(i * 5.0); val sx = sin(a).toFloat(); val cy = -cos(a).toFloat(); p.color = Color.parseColor("#" + h.getString(if (i < 72 * oran) 5 else 4))
                c.drawLine(h.f(0) + sx * h.f(2), h.f(1) + cy * h.f(2), h.f(0) + sx * h.f(3), h.f(1) + cy * h.f(3), p) }
            p.style = Paint.Style.FILL }
        val yz = s.d.getJSONArray("yazi")
        for (i in 0 until yz.length()) { val y = yz.getJSONObject(i); val ad = y.getString("k")
            val m = when (ad) { "baslik" -> "Huzur Vakti"; "konum" -> Vakit.yerAdi(context); "ad" -> sn.ad; "saat" -> sn.saat; "tum" -> "Tüm vakitler"; "sure" -> sure
                else -> "%02d:%02d:%02d".format(ks / 3600, ks / 60 % 60, ks % 60) }
            val r = Color.parseColor("#" + y.getString("r"))
            val g = yaz(c, m, y.f("x") + if (ad == "konum") 12f else 0f, yk(y.f("y")), y.f("b"), y.getInt("w"), y.getString("h"), r, y.f("m"))
            if (ad == "konum") igne(c, y.f("x") - g / 2f - 8f, y.f("y"), r)
        }
        for (i in 0 until s.sabit.length()) { val y = s.sabit.getJSONArray(i); val ti = if (dl == null) -1 else DUGME.indexOf(y.getString(5))
            if (ti >= 0) { yaz(c, y.getString(5), dl!!.x(ti, y.f(7)), dl.y(y.f(8)), DUGME_YAZI, 650, "c", Color.parseColor("#" + y.getString(10)), dl.kutu[ti].let { it[2] - it[0] } * .86f)
                if (ti == 2) { val q = dl.kutu[3]; val x = (q[0] + q[2]) / 2; val ky = dl.y(y.f(8)); yaz(c, "Kaza Namazı", x, ky, DUGME_YAZI, 650, "c", Color.parseColor("#" + y.getString(10)), (q[2] - q[0]) * .86f)
                    Kaza.simge(c, x, q[1] + (ky - DUGME_YAZI * .5f - q[1]) * .56f, (ky - DUGME_YAZI * .5f - q[1]) * .74f / 120f, KAZA_RENK[s.no], kilit)
                    borc.let { n -> if (n > 0) { val m = if (n > 999) "999+" else "$n"; p.typeface = Yazi.tf(context, 700); p.textSize = 22f; val g = max(34f, p.measureText(m) + 18f); p.color = Kaza.KIRMIZI; c.drawRoundRect(RectF(q[2] - g - 6f, q[1] + 6f, q[2] - 6f, q[1] + 40f), 17f, 17f, p); yaz(c, m, q[2] - 6f - g / 2, q[1] + 23f, 22f, 700, "c", Color.WHITE, g) } } }
                continue }
            yaz(c, y.getString(5), y.f(7), yk(y.f(8)), y.f(9), 600, y.getString(6), Color.parseColor("#" + y.getString(10)), y.f(3) - y.f(1)) }
        // Altı vakit: sıradakinin kutusu vurgulu
        val vk = s.d.getJSONArray("vakit"); val ya = s.d.getJSONArray("yama").kutu(); val a3 = vk.getJSONObject(3).getJSONArray("h").kutu(); val hz = s.d.getString("hiza")
        val sb = vk.getJSONObject(sn.i).getJSONArray("h").kutu(); p.color = Color.WHITE
        s.resim("_v.webp")?.let { c.drawBitmap(it, null, RectF(sb.left + ya.left - a3.left, sb.top + ya.top - a3.top, sb.right + ya.right - a3.right, sb.bottom + ya.bottom - a3.bottom), p) }
        for (i in 0 until 6) { val v = vk.getJSONObject(i); val sec = i == sn.i; val r = s.renk(if (sec) "sec" else "renk"); val ik = v.getJSONArray("i")
            if (sec || i == 3) simge(c, "_i$i.webp", ik.f(0), ik.f(1), s.renk(if (sec) "iks" else "ik"), kb)
            yaz(c, Vakit.ADLAR[i], v.f("x"), v.f("ya"), s.d.f("bAd"), 600, hz, r, 130f); yaz(c, sn.gun.v[i], v.f("x"), v.f("ys"), s.d.f("bSaat"), 600, hz, r, 130f) }
        // Görselin altı sayfa zeminine karışır
        p.shader = LinearGradient(0f, boy - 22f, 0f, boy, zemin and 0x00FFFFFF, zemin, Shader.TileMode.CLAMP); c.drawRect(0f, boy - 22f, s.gen, boy + 1f, p); p.shader = null
        c.restore()
        contentDescription = "Sıradaki vakit ${sn.ad}, ${sn.saat}"
        postInvalidateDelayed(1000L - System.currentTimeMillis() % 1000L)
    }
    private var tepeB: Bitmap? = null; private var tepeH = 0
    /** Durum çubuğunun arkası: görselin en üst satırı yukarı uzar ve düz renge doğru erir. */
    private fun tepe(b: Bitmap, h: Int): Bitmap { tepeB?.let { if (tepeH == h) return it }
        var sr = Bitmap.createBitmap(b, 0, 2, b.width, 6); sr = Bitmap.createScaledBitmap(sr, b.width / 4, 1, true); var yum = sr
        while (yum.width > 14) yum = Bitmap.createScaledBitmap(yum, yum.width / 2, 1, true)
        val w = b.width / 2; val bh = h / 2; val alan = RectF(0f, 0f, w.toFloat(), bh.toFloat()); val q = Paint(Paint.FILTER_BITMAP_FLAG); val r = Bitmap.createBitmap(w, bh, Bitmap.Config.ARGB_8888); val c = Canvas(r)
        c.drawBitmap(sr, null, alan, q); val kat = c.saveLayer(alan, null); c.drawBitmap(yum, null, alan, q)
        c.drawRect(alan, Paint().apply { shader = LinearGradient(0f, bh * .25f, 0f, bh.toFloat(), Color.BLACK, 0, Shader.TileMode.CLAMP); xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }); c.restoreToCount(kat)
        tepeB = r; tepeH = h; return r }
    private fun igne(c: Canvas, x: Float, y: Float, r: Int) { p.color = r; c.drawPath(IgneSimge.yol(x, y, 1f), p) }

    private var bx = 0f; private var by = 0f
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { bx = e.x; by = e.y }
            MotionEvent.ACTION_UP -> if (hypot(e.x - bx, e.y - by) < 24 * resources.displayMetrics.density) { val k = olcek; val x = e.x / k; val y = e.y / k - kay(k); val a = s.d.getJSONArray("dokun")
                if (dl != null) for (i in 0..3) if (dl.kutu[i].let { RectF(it[0], it[1], it[2], it[3]) }.contains(x, y)) { playSoundEffect(android.view.SoundEffectConstants.CLICK); performClick(); dokun(if (i == 3) KAZA else i + 1); return true }
                for (i in 0 until a.length()) if ((dl == null || i !in 1..3) && a.getJSONArray(i).kutu().let { RectF(it.left, yk(it.top), it.right, yk(it.bottom)) }.contains(x, y)) { playSoundEffect(android.view.SoundEffectConstants.CLICK); performClick(); dokun(i); break } } }
        return true
    }
    override fun performClick(): Boolean = super.performClick()
    companion object { const val KAZA = 7; private const val DUGME_YAZI = 27.5f; private val DUGME = listOf("Kıble", "Zikirmatik", "Widget")
        private val KAZA_RENK = intArrayOf(0xFF446B50.toInt(), 0xFF9A4A66.toInt(), 0xFF2A7388.toInt(), 0xFF66743C.toInt(), 0xFF5B5AA6.toInt()) }
}

/** Şablonun alt menüsü: görsel zemin, çizgi simgeler ve seçili sayfanın kemer biçimli vurgusu. */
@SuppressLint("ViewConstructor")
class SablonMenu(ctx: Context, private val s: Sablon, adlar: List<String>, private val secili: Int, tik: (Int) -> Unit) : FrameLayout(ctx) {
    private val UST = 16f // vurgunun sivri ucu menünün üstüne taşar
    private val nav = s.resim("_nav.webp"); private val navBoy = (nav?.height ?: 1) * s.gen / (nav?.width ?: 1)
    private val k0 = resources.displayMetrics.widthPixels / s.gen
    private val nx = s.d.getJSONArray("nx"); private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    var alt = 0; set(v) { if (field != v) { field = v; requestLayout() } } // telefonun alt çubuğu
    private val ek get() = max(0f, alt - 14f * k0)
    init {
        setWillNotDraw(false)
        adlar.forEachIndexed { i, ad -> addView(TextView(ctx).apply { text = ad; gravity = Gravity.CENTER; includeFontPadding = false; maxLines = 1; typeface = Yazi.tf(ctx, 600); setTextColor(s.renk(if (i == secili) "menus" else "menu"))
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 24f * k0); setOnClickListener { tik(i) } }) }
    }
    override fun onMeasure(w: Int, h: Int) { val g = MeasureSpec.getSize(w); val bo = ((navBoy + UST) * k0 + ek).toInt(); setMeasuredDimension(g, bo)
        for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec((160 * k0).toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((navBoy * k0).toInt(), MeasureSpec.EXACTLY)) }
    override fun onLayout(d: Boolean, l: Int, t: Int, r: Int, b: Int) { val nl = s.d.f("nl")
        for (i in 0 until childCount) getChildAt(i).apply { val x = (nx.f(i) * k0).toInt(); val u = (UST * k0).toInt(); setPadding(0, (max(0f, 2 * nl - navBoy) * k0).toInt(), 0, 0); layout(x - measuredWidth / 2, u, x + measuredWidth / 2, u + measuredHeight) } }
    override fun onDraw(c: Canvas) {
        val b = nav ?: return; val kb = b.width / s.gen; c.save(); c.scale(k0, k0); c.translate(0f, UST); p.colorFilter = null
        c.drawBitmap(b, null, RectF(0f, 0f, s.gen, navBoy), p)
        if (ek > 0) c.drawBitmap(b, Rect(0, b.height - 3, b.width, b.height - 1), RectF(0f, navBoy - .6f, s.gen, navBoy + ek / k0 + 1f), p)
        val nv = s.d.getJSONArray("nv"); val dx = nx.f(secili) - nx.f(0)
        s.resim("_nv.webp")?.let { c.drawBitmap(it, null, RectF(nv.f(0) + dx, nv.f(1), nv.f(0) + dx + it.width / kb, nv.f(1) + it.height / kb), p) }
        for (i in 0 until 5) s.resim("_n$i.webp")?.let { p.colorFilter = PorterDuffColorFilter(s.renk(if (i == secili) "menus" else "menu"), PorterDuff.Mode.SRC_IN)
            val y = s.d.f("nu") - if (i == 0) 5f else 2f; val x = nx.f(i) - 32f; c.drawBitmap(it, null, RectF(x, y, x + it.width / kb, y + it.height / kb), p) }
        c.restore()
    }
}

/** Konum iğnesi (şablondaki). */
class IgneSimge(private val renk: Int, private val b: Float) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: Canvas) { p.color = renk; c.drawPath(yol(bounds.exactCenterX(), bounds.exactCenterY(), b / 24f), p) }
    override fun getIntrinsicWidth() = (b * .8f).toInt()
    override fun getIntrinsicHeight() = b.toInt()
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    companion object { fun yol(x: Float, y: Float, k: Float) = Path().apply { moveTo(x, y + 12f * k); cubicTo(x - 9f * k, y + k, x - 8.5f * k, y - 11f * k, x, y - 11f * k); cubicTo(x + 8.5f * k, y - 11f * k, x + 9f * k, y + k, x, y + 12f * k)
        addCircle(x, y - 3f * k, 3.2f * k, Path.Direction.CW); fillType = Path.FillType.EVEN_ODD } }
}

/** Alt sayfaların tepesi: şablonun cami manzarası, altı sayfa zeminine erir. */
@SuppressLint("ViewConstructor")
class SablonTepe(ctx: Context, private val s: Sablon) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    /** Manzaranın yazısız bölümü (temizlenmiş görsel pikseli: sol, üst, sağ, alt). */
    private val alan = arrayOf(Rect(600, 296, 1420, 1080), Rect(0, 190, 1440, 580), Rect(60, 290, 1380, 660), Rect(590, 330, 1440, 1000), Rect(690, 330, 1440, 880))[s.no]
    override fun onDraw(c: Canvas) {
        val b = s.resim(".jpg") ?: return; val w = width.toFloat(); val h = height.toFloat(); val k = max(w / alan.width(), h / alan.height())
        val g = (w / k).toInt(); val y = (h / k).toInt(); val x0 = alan.left + (alan.width() - g) / 2; val y0 = alan.top + (alan.height() - y) / 3
        val kat = c.saveLayer(0f, 0f, w, h, null); p.shader = null; p.xfermode = null; p.color = Color.WHITE; c.drawBitmap(b, Rect(x0, y0, x0 + g, y0 + y), RectF(0f, 0f, w, h), p)
        p.shader = LinearGradient(0f, h * .42f, 0f, h * .98f, intArrayOf(Color.BLACK, 0x52000000, 0), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN); c.drawRect(0f, 0f, w, h, p); p.xfermode = null; p.shader = null; c.restoreToCount(kat)
        val u = h * .24f; p.shader = LinearGradient(0f, 0f, 0f, u, 0x8CFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, u, p); p.shader = null // saat ve pil simgeleri okunsun
    }
}

/** Üstü kemer (ogee) biçimli kart: çift altın çizgi, istenirse köşelerde soluk geometrik kafes. */
class KemerZemin(private val zemin: Int, private val cizgi: Int, private val kose: Float, private val uc: Float, private val kafes: Boolean = false) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: Canvas) {
        val r = RectF(bounds).apply { inset(kose * .06f + 1f, kose * .06f + 1f) }
        val y = yol(r, kose, uc); p.style = Paint.Style.FILL; p.color = zemin; c.drawPath(y, p)
        if (kafes) { c.save(); c.clipPath(y); p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, kose * .025f); val b = kose * .85f
            for (x in listOf(r.left, r.right)) { p.shader = RadialGradient(x, r.top + uc, kose * 4.2f, (cizgi and 0x00FFFFFF) or (0x78 shl 24), cizgi and 0x00FFFFFF, Shader.TileMode.CLAMP); c.save(); c.clipPath(Path().apply { addCircle(x, r.top + uc, kose * 4.2f, Path.Direction.CW) })
                for (i in -5..5) for (j in -1..5) yildiz(c, x + i * b, r.top + uc + j * b, b * .5f); c.restore() }
            p.shader = null; c.restore() }
        p.style = Paint.Style.STROKE; p.color = cizgi; p.strokeWidth = max(1.5f, kose * .07f); c.drawPath(y, p)
        p.strokeWidth = max(1f, kose * .025f); val ic = kose * .16f; c.drawPath(yol(RectF(r).apply { inset(ic, ic) }, kose * .86f, uc), p)
    }
    /** İki kareden oluşan sekiz köşeli yıldız. */
    private fun yildiz(c: Canvas, x: Float, y: Float, r: Float) { for (d in 0..1) { val yl = Path(); for (i in 0..3) { val a = Math.toRadians(i * 90.0 + d * 45.0); val px = x + r * cos(a).toFloat(); val py = y + r * sin(a).toFloat(); if (i == 0) yl.moveTo(px, py) else yl.lineTo(px, py) }; yl.close(); c.drawPath(yl, p) } }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    companion object {
        fun yol(r: RectF, k: Float, uc: Float) = Path().apply {
            val t = r.top + uc; val cx = r.centerX(); val y = min(k, min(r.width(), r.bottom - t) / 2f); val g = uc * 2.4f
            moveTo(r.left, t + y); quadTo(r.left, t, r.left + y, t)
            if (uc > 0f) { lineTo(cx - g, t); cubicTo(cx - g * .5f, t, cx - g * .16f, t - uc * .35f, cx, r.top); cubicTo(cx + g * .16f, t - uc * .35f, cx + g * .5f, t, cx + g, t) }
            lineTo(r.right - y, t); quadTo(r.right, t, r.right, t + y); lineTo(r.right, r.bottom - y); quadTo(r.right, r.bottom, r.right - y, r.bottom)
            lineTo(r.left + y, r.bottom); quadTo(r.left, r.bottom, r.left, r.bottom - y); close() }
    }
}

/** Vakitlerin çizgi simgeleri (imsak hilal, güneş doğuş, öğle güneş, ikindi bulutlu güneş, akşam batış, yatsı hilal+yıldız). */
object VakitIkon {
    fun ciz(c: Canvas, i: Int, x: Float, y: Float, r: Float, renk: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = renk; style = Paint.Style.STROKE; strokeWidth = r * .14f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        fun isin(cx: Float, cy: Float, a0: Int, a1: Int, adim: Int, ic: Float, dis: Float) { var a = a0; while (a <= a1) { val t = Math.toRadians(a.toDouble()); c.drawLine(cx + ic * cos(t).toFloat(), cy - ic * sin(t).toFloat(), cx + dis * cos(t).toFloat(), cy - dis * sin(t).toFloat(), p); a += adim } }
        when (i) {
            0, 5 -> { val h = Path().apply { addCircle(x - r * .08f, y, r * .78f, Path.Direction.CW) }; val k = Path().apply { addCircle(x + r * .3f, y - r * .24f, r * .68f, Path.Direction.CW) }
                h.op(k, Path.Op.DIFFERENCE); if (i == 5) p.style = Paint.Style.FILL; c.drawPath(h, p); p.style = Paint.Style.FILL; val sx = x + r * .56f; val sy = y - r * .4f; val q = r * .26f
                c.drawPath(Path().apply { moveTo(sx, sy - q); quadTo(sx, sy, sx + q, sy); quadTo(sx, sy, sx, sy + q); quadTo(sx, sy, sx - q, sy); quadTo(sx, sy, sx, sy - q) }, p) }
            2 -> { c.drawCircle(x, y, r * .42f, p); isin(x, y, 0, 315, 45, r * .66f, r * .92f) }
            3 -> { isin(x + r * .2f, y - r * .22f, 0, 180, 45, r * .54f, r * .78f); c.drawArc(RectF(x - r * .16f, y - r * .58f, x + r * .56f, y + r * .14f), -200f, 220f, false, p)
                c.drawPath(Path().apply { moveTo(x - r * .5f, y + r * .7f); cubicTo(x - r * 1.05f, y + r * .7f, x - r * 1f, y + r * .08f, x - r * .5f, y + r * .14f); cubicTo(x - r * .35f, y - r * .3f, x + r * .3f, y - r * .25f, x + r * .32f, y + r * .2f); cubicTo(x + r * .85f, y + r * .15f, x + r * .85f, y + r * .7f, x + r * .45f, y + r * .7f); close() }, p) }
            else -> { val z = y + r * .42f; c.drawLine(x - r * .95f, z, x + r * .95f, z, p); c.drawArc(RectF(x - r * .44f, z - r * .44f, x + r * .44f, z + r * .44f), 180f, 180f, false, p); isin(x, z, 20, 160, 35, r * .66f, r * .94f)
                if (i == 4) { c.drawLine(x - r * .6f, z + r * .26f, x + r * .6f, z + r * .26f, p); c.drawLine(x - r * .28f, z + r * .5f, x + r * .28f, z + r * .5f, p) } }
        }
    }
}
