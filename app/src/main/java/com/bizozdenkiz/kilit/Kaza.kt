package com.bizozdenkiz.kilit

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.CancellationSignal
import android.view.View
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.min

/**
 * Kaza namazı kayıtları (prefs "kaza"). Bir günün anahtarı "g20261229", değeri altı vaktin virgüllü durumu:
 * 0 işaretsiz, 1 kılındı, 2 kaza borcu, 8 haneli tarih = o gün kaza edildi. "eski0".."eski5" geçmiş yılların toplu borcu,
 * "yap20261230" o gün toplu borçtan kılınan kaza sayısı.
 */
object Kaza {
    val ADLAR = arrayOf("Sabah", "Öğle", "İkindi", "Akşam", "Yatsı", "Vitir")
    /** Vakit.gun().v içindeki yeri: sabah imsakla, vitir yatsıyla girer. */
    val VAKIT = intArrayOf(0, 2, 3, 4, 5, 5)
    const val BOS = 0; const val KILINDI = 1; const val BORC = 2
    private fun p(ctx: Context) = ctx.getSharedPreferences("kaza", Context.MODE_PRIVATE)
    private fun no(d: LocalDate) = d.year * 10000 + d.monthValue * 100 + d.dayOfMonth
    fun tarih(n: Int): LocalDate? = runCatching { LocalDate.of(n / 10000, n / 100 % 100, n % 100) }.getOrNull()
    private fun coz(s: String?) = IntArray(6).also { a -> s?.split(',')?.forEachIndexed { i, x -> if (i < 6) a[i] = x.toIntOrNull() ?: 0 } }

    fun gun(ctx: Context, d: LocalDate) = coz(p(ctx).getString("g${no(d)}", null))
    fun yaz(ctx: Context, d: LocalDate, i: Int, durum: Int) { val a = gun(ctx, d); a[i] = durum; yaz(ctx, d, a) }
    fun yaz(ctx: Context, d: LocalDate, a: IntArray) = p(ctx).edit().apply { if (a.all { it == BOS }) remove("g${no(d)}") else putString("g${no(d)}", a.joinToString(",")) }.apply().also { for (i in 0..4) if (a[i] != BOS && NamazSor.acik(ctx)) NamazSor.kapat(ctx, d, i) }
    /** Borç bugün kaza edildi. */
    fun kazaEt(ctx: Context, d: LocalDate, i: Int) = yaz(ctx, d, i, no(LocalDate.now()))

    fun vitir(ctx: Context) = p(ctx).getBoolean("vitir", true)
    fun say(ctx: Context) = if (vitir(ctx)) 6 else 5
    fun eski(ctx: Context, i: Int) = p(ctx).getInt("eski$i", 0)
    fun eskiYaz(ctx: Context, i: Int, n: Int) = p(ctx).edit().putInt("eski$i", n.coerceIn(0, EN_COK)).apply()
    fun eskiKazaEt(ctx: Context, i: Int) { if (eski(ctx, i) < 1) return; val k = "yap${no(LocalDate.now())}"; p(ctx).edit().putInt("eski$i", eski(ctx, i) - 1).putInt(k, p(ctx).getInt(k, 0) + 1).apply() }
    const val EN_COK = 99999

    /** Bütün kayıtların özeti: vakit başına kalan borç, gün gün borç listesi (yeniden eskiye), bugün kılınan kaza. */
    class Ozet(val kalan: IntArray, val borclar: List<Pair<LocalDate, Int>>, val bugun: Int) { val toplam get() = kalan.sum() }
    fun ozet(ctx: Context): Ozet {
        val n = say(ctx); val kalan = IntArray(6); val l = ArrayList<Pair<LocalDate, Int>>(); val bu = no(LocalDate.now()); var yap = p(ctx).getInt("yap$bu", 0)
        for ((k, v) in p(ctx).all) if (k.startsWith("g") && v is String) { val d = k.drop(1).toIntOrNull()?.let { tarih(it) } ?: continue; val a = coz(v)
            for (i in 0 until n) if (a[i] == BORC) { kalan[i]++; l += d to i } else if (a[i] == bu) yap++ }
        for (i in 0 until n) kalan[i] += eski(ctx, i)
        return Ozet(kalan, l.sortedWith(compareByDescending<Pair<LocalDate, Int>> { it.first }.thenBy { it.second }), yap) }

    // ---------- Ayarlar ----------
    fun ayar(ctx: Context, ad: String, ilk: Boolean) = p(ctx).getBoolean(ad, ilk)
    fun ayarla(ctx: Context, ad: String, v: Boolean) = p(ctx).edit().putBoolean(ad, v).apply()
    fun dugme(ctx: Context) = ayar(ctx, "dugme", true)
    fun sayiGoster(ctx: Context) = ayar(ctx, "sayiGoster", false)
    fun kilitli(ctx: Context) = ayar(ctx, "kilit", false)
    fun cikinca(ctx: Context) = ayar(ctx, "cikinca", true)
    /** Bu açılışta kilit geçildi mi; uygulama kapanınca kendiliğinden sıfırlanır. */
    @Volatile var acildi = false
    fun gizli(ctx: Context) = kilitli(ctx) && !acildi
    /** Ana sayfa düğmesinde görünecek kısa bilgi; düğme kapalıysa null. */
    fun kisa(ctx: Context): String? = if (!dugme(ctx)) null else if (sayiGoster(ctx)) ozet(ctx).toplam.let { if (it == 0) "Borç yok" else "$it borç" } else if (kilitli(ctx)) "Kilitli" else "Takvim"

    // ---------- Parmak izi / ekran kilidi ----------
    const val ISTEK = 7117
    fun ekranKilidiVar(ctx: Context) = ctx.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
    /** Telefonun kendi doğrulama penceresi. Android 9 ve öncesinde sonuç onActivityResult([ISTEK]) ile gelir. */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun dogrula(a: Activity, alt: String, oldu: () -> Unit) {
        if (Build.VERSION.SDK_INT < 29) { a.getSystemService(KeyguardManager::class.java)?.createConfirmDeviceCredentialIntent("Kaza namazı takvimi", alt)?.let { a.startActivityForResult(it, ISTEK) }; return }
        val b = android.hardware.biometrics.BiometricPrompt.Builder(a).setTitle("Kaza namazı takvimi").setDescription(alt)
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        else b.setDeviceCredentialAllowed(true)
        b.build().authenticate(CancellationSignal(), a.mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) { oldu() } })
    }

    // ---------- Çizimler ----------
    val YESIL = 0xFF4F7A55.toInt(); val KIRMIZI = 0xFFC0553A.toInt()
    private fun ton(r: Int, k: Float) = Color.rgb((Color.red(r) + (if (k > 0) 255 - Color.red(r) else Color.red(r)) * k).toInt(), (Color.green(r) + (if (k > 0) 255 - Color.green(r) else Color.green(r)) * k).toInt(), (Color.blue(r) + (if (k > 0) 255 - Color.blue(r) else Color.blue(r)) * k).toInt())
    /** Takvim simgesi, tasarım kutusu 116x115; [k] ölçek. Kilitliyse köşede kilit rozeti. */
    fun simge(c: Canvas, x: Float, y: Float, k: Float, ana: Int, kilit: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG); c.save(); c.translate(x, y); c.scale(k, k)
        val altin = LinearGradient(-58f, 0f, 58f, 0f, intArrayOf(0xFFA9761F.toInt(), 0xFFF0D08A.toInt(), 0xFFA9761F.toInt()), null, Shader.TileMode.CLAMP)
        val koyu = LinearGradient(-58f, -49f, 58f, 0f, ton(ana, .28f), ton(ana, -.18f), Shader.TileMode.CLAMP); val kagit = LinearGradient(-58f, -49f, 58f, 55f, 0xFFFDF8EE.toInt(), 0xFFEADFCB.toInt(), Shader.TileMode.CLAMP)
        fun golge(r: Float, dy: Float) { p.shader = null; for (i in 5 downTo 1) { p.color = Color.argb(13, 30, 40, 34); c.drawRoundRect(RectF(-58f - i, -49f + dy + i, 58f + i, 59f + dy + i * 1.4f), r + i, r + i, p) } }
        golge(20f, 1f)
        p.color = Color.WHITE; p.shader = altin; c.drawRoundRect(RectF(-58f, -45f, 58f, 59f), 20f, 20f, p); p.shader = kagit; c.drawRoundRect(RectF(-58f, -49f, 58f, 55f), 20f, 20f, p)
        p.shader = koyu; c.drawPath(Path().apply { addRoundRect(RectF(-58f, -49f, 58f, -20f), floatArrayOf(20f, 20f, 20f, 20f, 0f, 0f, 0f, 0f), Path.Direction.CW) }, p)
        p.shader = altin; c.drawRect(-58f, -21f, 58f, -18.5f, p); for (h in intArrayOf(-28, 28)) c.drawRoundRect(RectF(h - 5f, -60f, h + 5f, -37f), 5f, 5f, p); p.shader = null
        for (s in 0..1) for (j in 0..3) { val a = -37f + j * 24.6f; val b = -1f + s * 26f; val borc = s == 0 && j == 2; p.color = if (borc) KIRMIZI else ton(ana, .12f); c.drawCircle(a, b, 9f, p)
            if (!borc) { p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.strokeCap = Paint.Cap.ROUND; p.color = 0xFFFDF8EE.toInt(); c.drawPath(Path().apply { moveTo(a - 4f, b); lineTo(a - 1f, b + 3.4f); lineTo(a + 4.2f, b - 2.8f) }, p); p.style = Paint.Style.FILL } }
        if (kilit) { p.color = Color.WHITE; p.shader = LinearGradient(35f, 0f, 85f, 0f, intArrayOf(0xFFA9761F.toInt(), 0xFFF0D08A.toInt(), 0xFFA9761F.toInt()), null, Shader.TileMode.CLAMP); c.drawCircle(56f, 40f, 25f, p); p.shader = null; p.color = ton(ana, -.1f); c.drawCircle(56f, 40f, 22f, p); kilitSekli(c, 56f, 40f, 1f, 0xFFFDF8EE.toInt(), ton(ana, -.1f)) }
        c.restore() }
    /** Kapalı asma kilit; k=1 iken yaklaşık 20x27. */
    fun kilitSekli(c: Canvas, x: Float, y: Float, k: Float, renk: Int, delik: Int) { val p = Paint(Paint.ANTI_ALIAS_FLAG); c.save(); c.translate(x, y); c.scale(k, k); p.color = renk
        c.drawRoundRect(RectF(-10f, -3f, 10f, 12f), 4f, 4f, p); p.style = Paint.Style.STROKE; p.strokeWidth = 3.4f; c.drawPath(Path().apply { moveTo(-6f, -3f); lineTo(-6f, -7f); arcTo(RectF(-6f, -13f, 6f, -1f), 180f, 180f); lineTo(6f, -3f) }, p); p.style = Paint.Style.FILL; p.color = delik; c.drawCircle(0f, 4f, 2.4f, p); c.restore() }

    /** Takvimde bir gün: altı parçalı halka (saat yönünde sabahtan vitire), ortada gün sayısı, altında ✓ ya da borç sayısı. */
    class GunView(ctx: Context, private val gun: Int, private val a: IntArray, private val n: Int, private val bugun: Boolean, private val gelecek: Boolean, private val secili: Boolean, private val yazi: Int, private val bos: Int, private val vurgu: Int, private val koyuZemin: Boolean) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val d = resources.displayMetrics.density
        private val ye = if (koyuZemin) 0xFF7FC08A.toInt() else YESIL; private val kr = if (koyuZemin) 0xFFFF8F70.toInt() else KIRMIZI
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); if (gelecek) c.saveLayerAlpha(0f, 0f, w, height.toFloat(), 115)
            if (secili) { p.style = Paint.Style.FILL; p.color = (vurgu and 0x00FFFFFF) or 0x26000000; val r = RectF(d, d, w - d, height - d); c.drawRoundRect(r, 14 * d, 14 * d, p); p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = vurgu; c.drawRoundRect(r, 14 * d, 14 * d, p) }
            val r = min(w * .5f - 5 * d, 16 * d); val x = w / 2; val y = 5 * d + r; val adim = 360f / n; p.style = Paint.Style.STROKE; p.strokeWidth = 3.4f * d; p.strokeCap = Paint.Cap.ROUND
            for (i in 0 until n) { p.color = when (a[i]) { BOS -> bos; BORC -> kr; else -> ye }; c.drawArc(RectF(x - r, y - r, x + r, y + r), -90f + i * adim + 9f, adim - 18f, false, p) }
            p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.color = yazi; p.typeface = Yazi.tf(context, if (bugun) 800 else 600); p.textSize = 13.5f * d; c.drawText("$gun", x, y + 4.8f * d, p)
            val b = (0 until n).count { a[it] == BORC }; val ay = y + r + 14 * d; p.textSize = 10.8f * d; p.typeface = Yazi.tf(context, 650)
            if (b > 0) { p.color = kr; c.drawText("$b kaza", x, ay, p) }
            else if ((0 until n).all { a[it] != BOS }) { p.color = ye; p.style = Paint.Style.STROKE; p.strokeWidth = 2 * d; c.drawPath(Path().apply { moveTo(x - 4 * d, ay - 4 * d); lineTo(x - d, ay - d); lineTo(x + 4.5f * d, ay - 7 * d) }, p); p.style = Paint.Style.FILL }
            else if (bugun) c.drawText("Bugün", x, ay, p)
            if (gelecek) c.restore() }
    }
}

/** Şablon temalarda dört düğmeli satırın ölçüleri (.github/dortlu_satir.py üretir). */
class DortluSatir(j: JSONObject) {
    val ust = j.getDouble("ust").toFloat(); val alt = j.getDouble("alt").toFloat(); val kis = j.getDouble("kis").toFloat(); val s = j.getDouble("s").toFloat(); val y0 = j.getDouble("y0").toFloat()
    val kutu = oku(j.getJSONArray("kutu")); val eski = oku(j.getJSONArray("eski"))
    private fun oku(a: org.json.JSONArray) = List(a.length()) { i -> a.getJSONArray(i).let { b -> FloatArray(b.length()) { x -> b.getDouble(x).toFloat() } } }
    /** Eski üç düğmeden [i]. üzerindeki nokta yeni yerine taşınır. */
    fun x(i: Int, x: Float) = (kutu[i][0] + kutu[i][2]) / 2 + (x - (eski[i][0] + eski[i][1]) / 2) * s
    fun y(y: Float) = y0 + (y - y0) * s
}
