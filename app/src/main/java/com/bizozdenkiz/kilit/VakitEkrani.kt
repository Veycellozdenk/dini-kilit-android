package com.bizozdenkiz.kilit

import android.app.KeyguardManager
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import java.time.LocalDate
import java.util.Calendar

/**
 * Vakit girince açılan sayfanın görünümü: vakte uygun görsel, vaktin simgesi, saat, bulunulan yer, kutu içinde ayet/hadis ve günün altı vakti.
 * Ezan okunurken [EzanEkrani], ezansız vakit bildiriminde [SoruEkrani] bunu gösterir.
 */
object VakitEkrani {
    class Dugme(val ad: String, val dolu: Boolean, val tik: () -> Unit)
    /** Sayfadaki "namazı kıldınız mı?" kutusu. [cevapla] seçilen düğmenin sonucunu yazı olarak döndürür, sonra [bitti] çağrılır. */
    class Soru(val metin: String, val dugmeler: List<Pair<Int, String>>, val cevapla: (Int) -> String, val bitti: () -> Unit)

    /** Vakit sayfası açık: hareketli kilit ekranı ([KilitParallax]) bu sırada üstüne açılmaz. */
    @Volatile var acik = false; private set
    /** Sayfayı kilidin üstünde gösterir ve telefon buna izin vermediyse bunu kaydeder ([EzanKontrol.kilitEksik]). */
    fun kilitUstu(a: AppCompatActivity) {
        if (Build.VERSION.SDK_INT >= 27) { a.setShowWhenLocked(true); a.setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") a.window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        val km = a.getSystemService(KeyguardManager::class.java); val pm = a.getSystemService(PowerManager::class.java)
        acik = true
        a.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { acik = true }
            override fun onResume(owner: LifecycleOwner) { if (pm.isInteractive && km.isKeyguardLocked) EzanKontrol.kilitEngeli(a, false) }
            // Kullanıcı kilidi açıp başka yere geçtiyse sayfa arkada kalmıştır
            override fun onStop(owner: LifecycleOwner) { if (pm.isInteractive && !km.isKeyguardLocked) acik = false }
            override fun onDestroy(owner: LifecycleOwner) { acik = false }
        })
        // Ekran yandığı hâlde sayfa kilidin arkasında kaldıysa telefon izin vermiyordur
        a.window.decorView.postDelayed({ if (!a.isFinishing && !a.isDestroyed && pm.isInteractive && km.isKeyguardLocked && !a.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) EzanKontrol.kilitEngeli(a, true) }, 4000)
    }

    /** Vakte göre uygulamanın kendi görselleri (assets/foto); her gün sıradaki gelir. */
    private val GORSEL = arrayOf(
        arrayOf("y38", "y15", "y02"), // imsak: lacivert, gün ağarmadan
        arrayOf("y20", "y25"),        // güneş: pembe sabah göğü
        arrayOf("y35", "y13"),        // öğle: pencereden giren gün ışığı
        arrayOf("y47", "y50", "y03"), // ikindi: altın ışıklı cami içi
        arrayOf("y33", "y28", "y46"), // akşam: gün batımı
        arrayOf("y39", "y18", "y01", "y42")) // yatsı: gece
    /** Görsel açılana kadar (ve açılamazsa) görünen renkler. */
    private val ZEMIN = arrayOf(0xFF14213F to 0xFF3D4F86, 0xFF2E4A78 to 0xFFE79A5E, 0xFF3A2A20 to 0xFF8A6A48, 0xFF4A2E1A to 0xFFB57A38, 0xFF3A1F4E to 0xFFE0674C, 0xFF070D22 to 0xFF24386B)
    private val VURGU = intArrayOf(0xFFBFD0FF.toInt(), 0xFFFFD9A8.toInt(), 0xFFFFE3A3.toInt(), 0xFFFFCF87.toInt(), 0xFFFFC09A.toInt(), 0xFFF3DFA0.toInt())
    val BASLIK = arrayOf("İmsak Vakti", "Güneş Doğdu", "Öğle Vakti", "İkindi Vakti", "Akşam Vakti", "Yatsı Vakti")

    private fun gorsel(vakit: Int, d: LocalDate) = GORSEL[vakit].let { it[Math.floorMod(d.toEpochDay(), it.size.toLong()).toInt()] }

    private const val EN_UZUN = 190
    private val VAKTE_OZEL = listOf("sabah namaz" to 0, "sabah akşam" to 4, "namaz bitince" to 2)
    /**
     * Kutudaki söz: yalnız hazır listeden (assets/sozler.tsv), kaynağı doğrulanmış ve kutuya sığan ayet, hadis ve dualar. Kullanıcının kapattığı söz gelmez.
     * Bir vakit namazla ilgili, sonraki vakit genel; gün boyu aynı vakitte aynı söz kalır.
     */
    fun soz(ctx: Context, vakit: Int, d: LocalDate): Soz? {
        val kapali = Store(ctx).sozler().filter { !it.acik }.mapTo(HashSet()) { it.metin }
        val tr = java.util.Locale("tr")
        val l = Store.hazirSozler(ctx).filter { s -> s.acik && s.durum == "v" && s.kategori in setOf("Ayet", "Hadis", "Dua") && s.kaynak.isNotBlank() && s.metin.length <= EN_UZUN && s.metin !in kapali }
            .filter { s -> val m = s.metin.lowercase(tr); VAKTE_OZEL.none { (x, v) -> m.contains(x) && v != vakit } }
        val (namaz, genel) = l.partition { it.metin.lowercase(tr).contains("namaz") }
        val n = d.toEpochDay() * 6 + vakit
        val h = (if (n % 2 == 0L) namaz else genel).ifEmpty { l }.ifEmpty { return null }
        return h[Math.floorMod(n / 2, h.size.toLong()).toInt()]
    }

    /**
     * Sayfayı kurar. [saat] büyük saat, [aciklama] altındaki satır (boşsa görünmez), [an] gösterilen vaktin günü için.
     * Yazı büyütülmüş ya da küçük ekranlarda sayfa kayar, düğmeler hep altta kalır.
     */
    fun kur(a: AppCompatActivity, vakit: Int, baslik: String, saat: String, aciklama: String, an: Long, dugmeler: List<Dugme>, dip: String? = null, soru: Soru? = null) {
        val dp = a.resources.displayMetrics.density; fun px(v: Int) = (v * dp).toInt()
        val w = a.window; val renk = VURGU[vakit]
        w.statusBarColor = Color.TRANSPARENT; w.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
        androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        if (Build.VERSION.SDK_INT >= 28) w.attributes = w.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }

        val gun = java.time.Instant.ofEpochMilli(an).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val k = Calendar.getInstance().apply { timeInMillis = an }; val g = Vakit.gun(a, k)
        fun yazi(s: String, sp: Float, kalin: Int, r: Int = Color.WHITE) = TextView(a).apply { text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); setTextColor(r); gravity = Gravity.CENTER
            typeface = Yazi.tf(a, kalin); setShadowLayer(px(6).toFloat(), 0f, px(1).toFloat(), 0x99000000.toInt()) }
        val dar = a.resources.configuration.fontScale.let { if (it > 1.1f) 1.1f / it else 1f }   // altı sütunlu şerit: büyük yazıda saatler kesilmesin
        fun cam(yaricap: Int, dolgu: Int = 0x59101626, cizgi: Int = 0x40FFFFFF) = GradientDrawable().apply { cornerRadius = px(yaricap).toFloat(); setColor(dolgu); setStroke(maxOf(1, px(1)), cizgi) }
        fun lp(gen: Int, ust: Int) = LinearLayout.LayoutParams(gen, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(ust) }
        val TAM = LinearLayout.LayoutParams.MATCH_PARENT; val SAR = LinearLayout.LayoutParams.WRAP_CONTENT
        fun simge(i: Int, r: Int): View = object : View(a) { override fun onDraw(c: Canvas) = VakitIkon.ciz(c, i, width / 2f, height / 2f, (minOf(width, height) - 2 * paddingLeft) / 2f, r) }

        val kok = FrameLayout(a).apply { background = ZEMIN[vakit].let { (u, t) -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(u.toInt(), t.toInt())) } }
        val resim = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        kok.addView(resim, FrameLayout.LayoutParams(TAM, TAM))
        // Yazılar her görselde okunsun: üst ve alt koyulaşır
        kok.addView(View(a).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xA6060A18.toInt(), 0x66060A18, 0x59060A18, 0xD9060A18.toInt())) }, FrameLayout.LayoutParams(TAM, TAM))

        val ic = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(px(22), px(12), px(22), px(10)) }
        // Yer ve tarih
        ic.addView(LinearLayout(a).apply { gravity = Gravity.CENTER; background = cam(22); setPadding(px(14), px(8), px(18), px(8))
            addView(object : View(a) { override fun onDraw(c: Canvas) { val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = renk }; val x = width / 2f; val r = width * .36f
                c.drawPath(Path().apply { addCircle(x, height * .38f, r, Path.Direction.CW)
                    op(Path().apply { moveTo(x - r * .9f, height * .38f + r * .44f); lineTo(x, height * .97f); lineTo(x + r * .9f, height * .38f + r * .44f); close() }, Path.Op.UNION)
                    op(Path().apply { addCircle(x, height * .38f, r * .42f, Path.Direction.CW) }, Path.Op.DIFFERENCE) }, p) } }, LinearLayout.LayoutParams(px(15), px(19)).apply { marginEnd = px(7) })
            addView(yazi(Vakit.yerAdi(a), 16f, 650)) }, lp(SAR, 0))
        val tarih = "${gun.dayOfMonth} ${TemaCizim.AYLAR[gun.monthValue - 1]} ${TemaCizim.GUNLER[gun.dayOfWeek.value % 7]}"
        ic.addView(yazi(listOf(tarih, g.hicri).filter { it.isNotBlank() }.joinToString("  ·  "), 13.5f, 500, 0xE6FFFFFF.toInt()), lp(SAR, 9))
        ic.addView(Space(a), LinearLayout.LayoutParams(1, 0, 1f))
        // Vaktin simgesi, adı ve saati
        ic.addView(FrameLayout(a).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x59101626); setStroke(px(2), (renk and 0x00FFFFFF) or 0x99000000.toInt()) }
            addView(simge(vakit, renk).apply { setPadding(px(2), 0, 0, 0) }, FrameLayout.LayoutParams(px(58), px(58), Gravity.CENTER)) }, LinearLayout.LayoutParams(px(104), px(104)).apply { topMargin = px(14) })
        ic.addView(yazi(baslik, 27f, 650, renk).apply { ViewCompat.setAccessibilityHeading(this, true) }, lp(SAR, 12))
        ic.addView(yazi(saat, 74f, 700).apply { includeFontPadding = false; fontFeatureSettings = Yazi.ESIT_RAKAM; maxLines = 1 }, lp(SAR, 0))
        if (aciklama.isNotBlank()) ic.addView(yazi(aciklama, 15f, 500, 0xF2FFFFFF.toInt()), lp(SAR, 4))
        ic.addView(Space(a), LinearLayout.LayoutParams(1, 0, 1f))
        // Ayet / hadis kutusu
        soz(a, vakit, gun)?.let { s -> ic.addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; background = cam(22, 0x8C101626.toInt()); setPadding(px(20), px(15), px(20), px(15))
            addView(yazi(s.kategori.uppercase(java.util.Locale("tr")), 11.5f, 700, renk).apply { letterSpacing = .14f })
            addView(yazi(s.metin, if (s.metin.length > 130) 15.5f else 17f, 500).apply { setLineSpacing(0f, 1.16f) }, lp(TAM, 6))
            addView(yazi(s.kaynak, 12.5f, 600, 0xD9FFFFFF.toInt()), lp(TAM, 8)) }, lp(TAM, 18)) }
        // Günün altı vakti
        ic.addView(LinearLayout(a).apply { background = cam(20); setPadding(px(5), px(7), px(5), px(7))
            for (i in 0 until 6) { val bu = i == vakit; addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, px(6), 0, px(6))
                if (bu) background = cam(15, (renk and 0x00FFFFFF) or 0x40000000, (renk and 0x00FFFFFF) or 0xB3000000.toInt())
                addView(yazi(Vakit.ADLAR[i], 11f * dar, if (bu) 700 else 500, if (bu) renk else 0xD9FFFFFF.toInt()).apply { maxLines = 1 }, lp(TAM, 0))
                addView(yazi(g.v[i], 13.5f * dar, if (bu) 750 else 600).apply { maxLines = 1; fontFeatureSettings = Yazi.ESIT_RAKAM }, lp(TAM, 2)) }, LinearLayout.LayoutParams(0, SAR, 1f)) } }, lp(TAM, 12))
        if (!g.resmi) ic.addView(yazi("Diyanet vakitleri henüz indirilemedi; saatler telefonda hesaplandı, birkaç dakika fark edebilir.", 12f, 500, 0xD9FFFFFF.toInt()), lp(TAM, 8))
        val kay = ScrollView(a).apply { isFillViewport = true; isVerticalScrollBarEnabled = false; addView(ic, FrameLayout.LayoutParams(TAM, TAM)) }

        val alt = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(px(22), px(4), px(22), px(14)) }
        fun sira(l: List<Dugme>) = LinearLayout(a).apply { l.forEachIndexed { j, d -> addView(yazi(d.ad, 17f, 650, if (d.dolu) 0xFF1B2440.toInt() else Color.WHITE).apply { if (d.dolu) setShadowLayer(0f, 0f, 0f, 0)
            setPadding(px(8), px(16), px(8), px(16)); background = if (d.dolu) cam(30, 0xF2FFFFFF.toInt(), 0) else cam(30, 0x40101626, 0x80FFFFFF.toInt()); isClickable = true; isFocusable = true
            ViewCompat.setAccessibilityDelegate(this, object : androidx.core.view.AccessibilityDelegateCompat() { override fun onInitializeAccessibilityNodeInfo(v: View, i: androidx.core.view.accessibility.AccessibilityNodeInfoCompat) { super.onInitializeAccessibilityNodeInfo(v, i); i.className = Button::class.java.name } })
            setOnClickListener { d.tik() } }, LinearLayout.LayoutParams(0, SAR, 1f).apply { if (j > 0) marginStart = px(10) }) } }
        // Namaz sorusu: kaydırmadan görünsün diye düğmelerin hemen üstünde
        if (soru != null) alt.addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; background = cam(22, 0xB3101626.toInt(), (renk and 0x00FFFFFF) or 0x99000000.toInt()); setPadding(px(14), px(13), px(14), px(14))
            addView(yazi(soru.metin, 18f, 650), lp(TAM, 0))
            soru.dugmeler.mapIndexed { j, (c, ad) -> Dugme(ad, j == 0) { val m = soru.cevapla(c); removeAllViews(); addView(yazi("✓ $m", 17f, 650, renk).apply { ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE) }, lp(TAM, 0)); soru.bitti() } }
                .chunked(2).forEach { addView(sira(it), lp(TAM, 11)) } }, lp(TAM, 6))
        alt.addView(sira(dugmeler), lp(TAM, if (soru != null) 10 else 4))
        if (dip != null) alt.addView(yazi(dip, 12.5f, 450, 0xBFFFFFFF.toInt()), lp(TAM, 9))
        kok.addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(kay, LinearLayout.LayoutParams(TAM, 0, 1f)); addView(alt, LinearLayout.LayoutParams(TAM, SAR))
            ViewCompat.setOnApplyWindowInsetsListener(this) { v, i -> val b = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()); v.setPadding(b.left, b.top, b.right, b.bottom); i } }, FrameLayout.LayoutParams(TAM, TAM))
        a.setContentView(kok)
        // Görsel büyük: ayrı sırada açılır, sayfa beklemeden görünür
        val m = a.resources.displayMetrics; val ad = gorsel(vakit, gun)
        Thread { val b = Cizici.yukle(a.applicationContext, "asset:foto/$ad.jpg", m.widthPixels, m.heightPixels, false) ?: return@Thread
            a.runOnUiThread { if (!a.isDestroyed) { resim.setImageBitmap(b); resim.animate().alpha(1f).setDuration(250).start() } } }.start()
    }
}
