package com.bizozdenkiz.kilit

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Otomatik konum: telefonun konumundan il/ilçe bulunur, Diyanet listesindeki ilçe seçilir.
 * Önce telefonun adres çözümleyicisi (Geocoder) denenir; yoksa ya da eşleşmezse en yakın il merkezi (assets/iller.tsv koordinatları) alınır.
 */
object Konum {
    private fun p(ctx: Context) = ctx.getSharedPreferences("vakit", Context.MODE_PRIVATE)
    fun otomatik(ctx: Context) = p(ctx).getBoolean("otoKonum", false)
    fun otomatikAyarla(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("otoKonum", v).remove("otoYer").putLong("otoSon", 0L).apply()
    /** Uygulama kapalıyken (ekran açılınca) konum okunabilir mi? Android 10+ ayrı "Her zaman izin ver" ister. */
    fun arkaIzin(ctx: Context) = izinVar(ctx) && (Build.VERSION.SDK_INT < 29 || ctx.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED)
    /** Servis ve saatlik işten çağrılır; ilçe değiştiyse true. */
    fun arkadaTazele(ctx: Context): Boolean {
        if (!otomatik(ctx) || !arkaIzin(ctx) || !zamaniGeldi(ctx)) return false
        val eski = Vakit.ilceId(ctx); bul(ctx); return eski != Vakit.ilceId(ctx)
    }
    fun izinVar(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    /** Son otomatik denemeden bu yana yeterli süre geçtiyse true (uygulama her açıldığında konum sorulmasın). */
    fun zamaniGeldi(ctx: Context) = System.currentTimeMillis() - p(ctx).getLong("otoSon", 0L) > 10 * 60_000L

    @SuppressLint("MissingPermission")
    private fun konumAl(ctx: Context): Location? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val saglayicilar = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
        // Güncel konum (Android 11+), en çok 12 sn beklenir; olmazsa telefonun bildiği son konum.
        if (Build.VERSION.SDK_INT >= 30) {
            for (pr in listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter { it in saglayicilar }) {
                var sonuc: Location? = null; val l = CountDownLatch(1)
                runCatching { lm.getCurrentLocation(pr, null, ctx.mainExecutor) { sonuc = it; l.countDown() } }.onFailure { l.countDown() }
                l.await(12, TimeUnit.SECONDS)
                if (sonuc != null) return sonuc
            }
        }
        return saglayicilar.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    }

    private fun normal(s: String?): String = (s ?: "").lowercase(Locale("tr")).replace('ı', 'i').replace('ş', 's').replace('ğ', 'g')
        .replace('ü', 'u').replace('ö', 'o').replace('ç', 'c').replace("i\u0307", "i").replace(Regex("[^a-z]"), "")

    /** En yakın il (iller.tsv: plaka, ad, enlem, boylam). */
    private fun enYakinIl(ctx: Context, lat: Double, lon: Double): String? = runCatching {
        ctx.assets.open("iller.tsv").bufferedReader(Charsets.UTF_8).readLines().mapNotNull { s -> s.split('\t').takeIf { it.size >= 4 } }
            .minByOrNull { a -> val d = FloatArray(1); Location.distanceBetween(lat, lon, a[2].toDouble(), a[3].toDouble(), d); d[0] }?.get(1)
    }.getOrNull()

    /** Konumu bulup ilçeyi kaydeder ve vakitleri indirir (arka planda çağrılmalı). Sonuç: kullanıcıya gösterilecek kısa yazı. */
    @Suppress("DEPRECATION")
    @Synchronized fun bul(ctx: Context): String {
        p(ctx).edit().putLong("otoSon", System.currentTimeMillis()).apply()
        if (!izinVar(ctx)) return "Konum izni verilmedi"
        val loc = konumAl(ctx)
        android.util.Log.i("Konum", "alinan: ${loc?.provider} ${loc?.latitude},${loc?.longitude} arka=${arkaIzin(ctx)}")
        if (loc == null) { p(ctx).edit().putLong("otoSon", System.currentTimeMillis() - 9 * 60_000L).apply() // bir dakika sonra yeniden denenir
            return "Konum alınamadı (konum kapalı olabilir)" }
        // Son bulunan yerden 2 km'den az uzaklaşıldıysa ilçe aynıdır: internet kullanılmaz.
        val yer = p(ctx).getString("otoYer", null)?.split(',')?.mapNotNull { it.toDoubleOrNull() }
        if (yer?.size == 2) { val d = FloatArray(1); Location.distanceBetween(yer[0], yer[1], loc.latitude, loc.longitude, d); if (d[0] < 2000f) return "Konum: ${Vakit.yerAdi(ctx)}" }
        val adres = runCatching { if (Geocoder.isPresent()) Geocoder(ctx, Locale("tr", "TR")).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull() else null }.getOrNull()
        android.util.Log.i("Konum", "konum ${loc.latitude},${loc.longitude} il=${adres?.adminArea} ilce=${adres?.subAdminArea} yer=${adres?.locality}")
        val iller = runCatching { Vakit.sehirler() }.getOrNull() ?: return "İnternete bağlanılamadı"
        val ilAday = listOfNotNull(adres?.adminArea, enYakinIl(ctx, loc.latitude, loc.longitude))
        val il = ilAday.firstNotNullOfOrNull { a -> iller.firstOrNull { normal(it.first) == normal(a) } } ?: return "İl bulunamadı"
        val ilceler = runCatching { Vakit.ilceler(il.second) }.getOrNull() ?: return "İnternete bağlanılamadı"
        val ilceAd = listOf(adres?.subAdminArea, adres?.locality, adres?.subLocality).filterNotNull()
        val ilce = ilceAd.firstNotNullOfOrNull { a -> ilceler.firstOrNull { normal(it.first) == normal(a) } }
            ?: ilceler.firstOrNull { normal(it.first) == normal(il.first) } ?: ilceler.first()
        val eski = Vakit.ilceId(ctx)
        if (!otomatik(ctx)) return "Konum: ${Vakit.yerAdi(ctx)}" // bu sırada ilçe elle seçildi
        if (eski != ilce.second) Vakit.yerKaydet(ctx, il.first, ilce.second, ilce.first)
        p(ctx).edit().putString("otoYer", "${loc.latitude},${loc.longitude}").apply()
        if (eski != ilce.second || System.currentTimeMillis() - Vakit.sonCekim(ctx) > 3 * 24 * 3600_000L) Vakit.cek(ctx)
        Widgetlar.guncelle(ctx)
        return "Konum: ${Vakit.yerAdi(ctx)}"
    }
}

/** Ana ekran widget'ları: vakit widget'ı (altı başlangıç boyutu, hepsi boyutlanabilir; çizim WidgetCizim) ve ayet/hadis. */
object Widgetlar {
    val siniflar = listOf(VakitWidget::class.java, KucukVakitWidget::class.java, MiniVakitWidget::class.java, GenisVakitWidget1::class.java, GenisVakitWidget2::class.java, GenisVakitWidget3::class.java, SozWidget::class.java)
    fun guncelle(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx) ?: return
        siniflar.forEach { c -> val ids = runCatching { m.getAppWidgetIds(ComponentName(ctx, c)) }.getOrNull()
            if (ids != null && ids.isNotEmpty()) ctx.sendBroadcast(Intent(ctx, c).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)) }
    }
    /** Sıradaki vakit girince (ve gece yarısı) widget'lar yenilensin diye alarm. */
    fun alarmKur(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(ctx, 11, Intent(ctx, VakitWidget::class.java).setAction(YENILE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val sn = Vakit.sonraki(ctx)
        val hedef = System.currentTimeMillis() + sn.kalanDk * 60_000L - System.currentTimeMillis() % 60_000L + 2_000L
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC, hedef, pi) }
    }
    const val YENILE = "com.bizozdenkiz.kilit.WIDGET_YENILE"
    fun acPi(ctx: Context, sayfa: Int) = PendingIntent.getActivity(ctx, 20 + sayfa, Intent(ctx, MainActivity::class.java).putExtra("sayfa", sayfa).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun soz(ctx: Context, w: Int, h: Int, palet: Int = WidgetCizim.paletNo(ctx)): RemoteViews {
        val rv = RemoteViews(ctx.packageName, R.layout.w_soz)
        val st = Store(ctx); val sl = st.sozler()
        val s = sl.getOrNull(st.sIndex) ?: sl.firstOrNull { it.acik }
        rv.setTextViewText(R.id.w_tur, (s?.kategori?.takeIf { it.isNotBlank() } ?: "Ayet").let { if (it == "Esmaül Hüsna") "Esmâü'l-Hüsnâ" else it })
        // Ayet kesilmez: uzunsa yazı küçülür; widget'a hiç sığmayacak kadar uzunsa tam metin için uygulamaya yönlendirilir
        val m = s?.metin ?: ""
        rv.setTextViewTextSize(R.id.w_metin, android.util.TypedValue.COMPLEX_UNIT_SP, when { m.length <= 200 -> 15f; m.length <= 320 -> 12.5f; else -> 10.5f })
        rv.setTextViewText(R.id.w_metin, if (m.length <= 480) m else "Bu ayet widget'a sığmayacak kadar uzun. Dokunun, tam metni uygulamada okuyun.")
        rv.setTextViewText(R.id.w_kaynak, listOfNotNull(s?.kisi?.takeIf { it.isNotBlank() && s?.kategori != "Esmaül Hüsna" }, s?.kaynak?.takeIf { it.isNotBlank() }).joinToString(" · "))
        rv.setViewVisibility(R.id.w_kaynak, if (s?.kaynak.isNullOrBlank() && s?.kisi.isNullOrBlank()) View.GONE else View.VISIBLE)
        val r = WidgetCizim.PALETLER[palet]
        rv.setImageViewBitmap(R.id.w_resim, WidgetCizim.zemin(ctx, w, h, palet))
        rv.setTextColor(R.id.w_tur, r.vurgu); rv.setTextColor(R.id.w_metin, r.yazi); rv.setTextColor(R.id.w_kaynak, r.soluk)
        rv.setOnClickPendingIntent(R.id.w_kok, acPi(ctx, 0))
        return rv
    }
    /** Halka ilerlesin ve vakit değişince hemen yenilensin diye saat servisinden dakikada bir çağrılır. */
    private var sonVakit = -1
    fun dakika(ctx: Context) {
        val i = Vakit.sonraki(ctx).i
        if (i != sonVakit || Calendar.getInstance().get(Calendar.MINUTE) % 5 == 0) { sonVakit = i; guncelle(ctx) }
    }
}

abstract class TemelWidget : AppWidgetProvider() {
    /** Ana ekran boyut bildirmezse kullanılacak dp boyutu. */
    abstract val varsayilan: Pair<Int, Int>
    open fun gorunum(ctx: Context, w: Int, h: Int): RemoteViews = WidgetCizim.gorunum(ctx, w, h)
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) {
        ids.forEach { id -> runCatching { val (w, h) = WidgetCizim.boyut(m.getAppWidgetOptions(id), varsayilan.first, varsayilan.second); m.updateAppWidget(id, gorunum(ctx, w, h)) } }
        runCatching { Widgetlar.alarmKur(ctx) }
    }
    override fun onAppWidgetOptionsChanged(ctx: Context, m: AppWidgetManager, id: Int, o: Bundle?) { onUpdate(ctx, m, intArrayOf(id)) }
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action == Widgetlar.YENILE || i.action == Intent.ACTION_TIME_CHANGED || i.action == Intent.ACTION_TIMEZONE_CHANGED) { Widgetlar.guncelle(ctx); return }
        super.onReceive(ctx, i)
    }
}
class VakitWidget : TemelWidget() { override val varsayilan = 340 to 180 }
class KucukVakitWidget : TemelWidget() { override val varsayilan = 165 to 170 }
class MiniVakitWidget : TemelWidget() { override val varsayilan = 75 to 80 }
/** Beş sütunluk vakit widget'ları (5x1, 5x2, 5x3); tek satırlık olanda altı vaktin hepsi yan yana. */
class GenisVakitWidget1 : TemelWidget() { override val varsayilan = 428 to 84; override fun gorunum(ctx: Context, w: Int, h: Int) = WidgetCizim.gorunum(ctx, w, h, altili = true) }
class GenisVakitWidget2 : TemelWidget() { override val varsayilan = 428 to 180 }
class GenisVakitWidget3 : TemelWidget() { override val varsayilan = 428 to 276 }
class SozWidget : TemelWidget() { override val varsayilan = 340 to 180; override fun gorunum(ctx: Context, w: Int, h: Int) = Widgetlar.soz(ctx, w, h) }
