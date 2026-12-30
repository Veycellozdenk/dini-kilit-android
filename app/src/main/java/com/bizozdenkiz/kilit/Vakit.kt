package com.bizozdenkiz.kilit

import android.content.Context
import android.graphics.*
import com.batoulapps.adhan.CalculationParameters
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerAdjustments
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Namaz vakitleri.
 * 1) Asıl kaynak: Diyanet İşleri Başkanlığı vakitleri (ezanvakti.emushaf.net aynası; il/ilçe seçimine göre ~30 günlük liste, telefonda saklanır).
 * 2) İnternet yoksa ve kayıt bitmişse: cihazda hesap (adhan kütüphanesi, Diyanet yöntemi: imsak 18°, yatsı 17°, ikindi Şâfiî gölge,
 *    temkin: güneş -7, öğle +5, ikindi +4, akşam +7 dk). İstanbul/Ankara için resmi tabloyla 0-1 dk fark ölçüldü.
 */
object Vakit {
    val ADLAR = arrayOf("İmsak", "Güneş", "Öğle", "İkindi", "Akşam", "Yatsı")
    private const val API = "https://ezanvakti.emushaf.net"

    class Gun(val tarih: String, val v: Array<String>, val hicri: String, val resmi: Boolean)
    class Sonraki(val i: Int, val ad: String, val saat: String, val kalanDk: Int, val gun: Gun)

    private fun p(ctx: Context) = ctx.getSharedPreferences("vakit", Context.MODE_PRIVATE)
    fun ilceId(ctx: Context) = p(ctx).getString("ilceId", "9541")!!
    fun yerAdi(ctx: Context) = p(ctx).getString("yerAd", "İstanbul")!!
    fun sehirAdi(ctx: Context) = p(ctx).getString("sehirAd", "İSTANBUL")!!
    fun sonCekim(ctx: Context) = p(ctx).getLong("sonCekim", 0L)

    fun yerKaydet(ctx: Context, sehirAd: String, ilceId: String, ilceAd: String) = kaydet(ctx, sehirAd, ilceId, if (ilceAd.equals(sehirAd, true)) baslikHarf(sehirAd) else "${baslikHarf(ilceAd)}, ${baslikHarf(sehirAd)}", null)
    /** Otomatik bulunan ilçe: gerçek adıyla görünür. Diyanet listesinde ayrı yer almıyorsa ilin vakitleri kullanılır ve bu not edilir. */
    fun yerKaydet(ctx: Context, i: Ilceler.Ilce) = kaydet(ctx, i.diyanetIl, i.diyanetId, if (i.ad == i.il) i.il else "${i.ad}, ${i.il}",
        if (i.ayri) null else "Diyanet listesinde ${i.ad} ayrı yer almaz; ${i.il} vakitleri gösterilir.")
    fun yerNotu(ctx: Context): String? = p(ctx).getString("yerNot", null)
    private fun kaydet(ctx: Context, sehirAd: String, ilceId: String, ad: String, not: String?) {
        val ayni = ilceId == ilceId(ctx)
        // Aynı Diyanet kaydı içinde yalnız ad değişirse inmiş vakitler korunur
        p(ctx).edit().putString("ilceId", ilceId).putString("yerAd", ad).putString("yerNot", not).putString("sehirAd", sehirAd).apply { if (!ayni) { remove("veri"); putLong("sonCekim", 0L) } }.apply()
        if (!ayni) onbellek = null
        Alarmlar.kur(ctx)
    }

    fun baslikHarf(s: String): String { val tr = Locale("tr"); return s.lowercase(tr).split(' ', '-').joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(tr) } } }

    private fun tarihAnahtar(k: Calendar) = "%02d.%02d.%04d".format(k.get(Calendar.DAY_OF_MONTH), k.get(Calendar.MONTH) + 1, k.get(Calendar.YEAR))

    @Volatile private var onbellek: Map<String, Gun>? = null
    private fun kayitli(ctx: Context): Map<String, Gun> = onbellek ?: HashMap<String, Gun>().also { m ->
        runCatching {
            val a = JSONArray(p(ctx).getString("veri", "[]"))
            for (i in 0 until a.length()) { val o = a.getJSONObject(i)
                m[o.getString("t")] = Gun(o.getString("t"), Array(6) { j -> o.getJSONArray("v").getString(j) }, o.optString("h"), true) }
        }
        onbellek = m
    }

    /** Verilen günün vakitleri: önce Diyanet kaydı, yoksa cihazda hesap. */
    fun gun(ctx: Context, k: Calendar = Calendar.getInstance()): Gun {
        val anahtar = tarihAnahtar(k)
        kayitli(ctx)[anahtar]?.let { return it }
        return hesapla(ctx, k)
    }

    /** Diyanet yöntemiyle cihazda hesap (il merkezinin koordinatı). */
    fun hesapla(ctx: Context, k: Calendar): Gun {
        val (lat, lon) = koordinat(ctx)
        val pr = CalculationParameters(18.0, 17.0).apply { madhab = Madhab.SHAFI; methodAdjustments = PrayerAdjustments(0, -7, 5, 4, 7, 0) }
        val t = PrayerTimes(Coordinates(lat, lon), DateComponents(k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH)), pr)
        val f = java.text.SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = TimeZone.getDefault() }
        val v = arrayOf(t.fajr, t.sunrise, t.dhuhr, t.asr, t.maghrib, t.isha).map { f.format(it) }.toTypedArray()
        return Gun(tarihAnahtar(k), v, hicriHesap(ctx, k), false)
    }

    /** Hicrî tarih (Diyanet vakit kaydı yoksa): Diyanet'in ay başları; liste dışındaki yıllarda Ümmü'l-Kurâ takvimi (bir gün fark edebilir). */
    private fun hicriHesap(ctx: Context, k: Calendar): String = runCatching {
        DiniGunler.hicri(ctx, java.time.LocalDate.of(k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH)))?.let { (g, a, y) -> return "$g ${HICRI_AYLAR[a - 1]} $y" }
        val ic = android.icu.util.IslamicCalendar(android.icu.util.TimeZone.getDefault(), android.icu.util.ULocale("tr"))
        ic.calculationType = android.icu.util.IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
        ic.timeInMillis = k.timeInMillis
        "${ic.get(android.icu.util.Calendar.DAY_OF_MONTH)} ${HICRI_AYLAR[ic.get(android.icu.util.Calendar.MONTH).coerceIn(0, 11)]} ${ic.get(android.icu.util.Calendar.YEAR)}"
    }.getOrDefault("")
    internal val HICRI_AYLAR = arrayOf("Muharrem", "Safer", "Rebiülevvel", "Rebiülahir", "Cemaziyelevvel", "Cemaziyelahir", "Recep", "Şaban", "Ramazan", "Şevval", "Zilkade", "Zilhicce")

    fun koordinat(ctx: Context): Pair<Double, Double> {
        val hedef = normal(sehirAdi(ctx))
        runCatching {
            ctx.assets.open("iller.tsv").bufferedReader(Charsets.UTF_8).readLines().forEach { s ->
                val a = s.split('\t'); if (a.size >= 4 && normal(a[1]) == hedef) return a[2].toDouble() to a[3].toDouble() }
        }
        return 41.0082 to 28.9784
    }
    private fun normal(s: String): String = s.lowercase(Locale("tr")).replace('ı', 'i').replace('ş', 's').replace('ğ', 'g').replace('ü', 'u').replace('ö', 'o').replace('ç', 'c').replace("i̇", "i").filter { it.isLetter() }

    private fun dk(s: String): Int = s.split(':').let { it[0].toInt() * 60 + it[1].toInt() }

    /** Şu andan sonraki ilk vakit (yatsıdan sonra ertesi günün imsakı). */
    fun sonraki(ctx: Context, simdi: Calendar = Calendar.getInstance()): Sonraki {
        val g = gun(ctx, simdi)
        val su = simdi.get(Calendar.HOUR_OF_DAY) * 60 + simdi.get(Calendar.MINUTE)
        for (i in 0 until 6) { val d = dk(g.v[i]); if (d > su) return Sonraki(i, ADLAR[i], g.v[i], d - su, g) }
        val yarin = (simdi.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        val y = gun(ctx, yarin)
        return Sonraki(0, ADLAR[0], y.v[0], 24 * 60 - su + dk(y.v[0]), y)
    }

    fun kalanYazi(d: Int): String = when { d >= 60 -> "${d / 60} sa ${d % 60} dk"; d > 0 -> "$d dk"; else -> "şimdi" }

    // ---------- İnternet (Diyanet vakitleri) ----------
    private fun getir(yol: String): String {
        val c = URL(API + yol).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000; c.setRequestProperty("User-Agent", "HuzurKilit/1.0 (Android)")
        try { if (c.responseCode != 200) error("HTTP ${c.responseCode}"); return c.inputStream.bufferedReader(Charsets.UTF_8).readText() } finally { c.disconnect() }
    }

    /** Diyanet vakitlerini indirir (ilçe ~30 gün). Başarılıysa true. */
    fun cek(ctx: Context): Boolean = runCatching {
        val a = JSONArray(getir("/vakitler/" + ilceId(ctx)))
        val yeni = JSONArray()
        // Aylık tabloda ayın geçen günleri de Diyanet vaktiyle kalsın: son 35 günün kaydı korunur
        val gelen = HashSet<String>().apply { for (i in 0 until a.length()) add(a.getJSONObject(i).getString("MiladiTarihKisa")) }
        val d = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -35) }
        repeat(35) { val t = tarihAnahtar(d); kayitli(ctx)[t]?.takeIf { t !in gelen }?.let { g -> yeni.put(JSONObject().put("t", g.tarih).put("v", JSONArray(g.v)).put("h", g.hicri)) }; d.add(Calendar.DAY_OF_MONTH, 1) }
        for (i in 0 until a.length()) { val o = a.getJSONObject(i)
            val v = JSONArray().apply { listOf("Imsak", "Gunes", "Ogle", "Ikindi", "Aksam", "Yatsi").forEach { put(o.getString(it)) } }
            yeni.put(JSONObject().put("t", o.getString("MiladiTarihKisa")).put("v", v).put("h", o.optString("HicriTarihUzun"))) }
        if (a.length() == 0) error("boş")
        p(ctx).edit().putString("veri", yeni.toString()).putLong("sonCekim", System.currentTimeMillis()).apply()
        onbellek = null
        runCatching { Widgetlar.guncelle(ctx) }
        Alarmlar.kur(ctx)
        true
    }.getOrDefault(false)

    /** Kayıt 5 günden az kaldıysa ya da 3 günden eskiyse yeniler (arka planda çağrılmalı). */
    fun gerekirseCek(ctx: Context) {
        val k = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 5) }
        val eski = System.currentTimeMillis() - sonCekim(ctx) > 3 * 24 * 3600_000L
        if (eski || kayitli(ctx)[tarihAnahtar(k)] == null) cek(ctx)
    }
}
