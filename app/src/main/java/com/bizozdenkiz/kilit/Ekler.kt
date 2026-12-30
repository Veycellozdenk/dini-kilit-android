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
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.work.*
import java.util.Calendar
import java.util.Locale
import java.util.Optional
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Diyanet'in ilçe listesi ve ilçelerin orta noktaları (assets/ilceler.tsv, .github/ilce_uret.py üretir). İl/ilçe bulmak için internet gerekmez. */
object Ilceler {
    /** [ad] görünen ilçe adı; [diyanetId] vakitleri kullanılan kayıt. Bazı merkez ilçeler Diyanet listesinde ayrı yer almaz, ilin kaydını kullanır ([ayri] false). */
    class Ilce(val il: String, val ad: String, val enlem: Double, val boylam: Double, val diyanetIl: String, val diyanetAd: String, val diyanetId: String) {
        val ayri get() = normal(ad) == normal(il) || diyanetAd != diyanetIl
    }
    private val TR = Locale("tr", "TR")
    @Volatile private var liste: List<Ilce>? = null
    /** Dosya: "#İl, merkez kaydı" satırı, altında o ilin ilçeleri (ad, enlem, boylam, Diyanet kaydı ve farklıysa Diyanet'teki adı). */
    fun hepsi(ctx: Context): List<Ilce> = liste ?: ArrayList<Ilce>(1000).apply {
        var il = ""; var merkez = ""
        ctx.assets.open("ilceler.tsv").bufferedReader(Charsets.UTF_8).forEachLine { s -> val a = s.split('\t')
            if (s.startsWith("#")) { il = a[0].drop(1); merkez = a[1]; add(Ilce(il, il, Double.NaN, Double.NaN, il.uppercase(TR), il.uppercase(TR), merkez)) }
            else if (a.size >= 3) { val ayri = a.size > 3; val iu = il.uppercase(TR)
                add(Ilce(il, a[0], a[1].toDouble(), a[2].toDouble(), iu, if (ayri) a.getOrNull(4) ?: a[0].uppercase(TR) else iu, if (ayri) a[3] else merkez)) } }
    }.also { liste = it }

    fun normal(s: String?): String = java.text.Normalizer.normalize((s ?: "").lowercase(TR).replace('ı', 'i'), java.text.Normalizer.Form.NFD).filter { it in 'a'..'z' }
    private fun sirala(x: List<Pair<String, String>>): List<Pair<String, String>> { val c = java.text.Collator.getInstance(TR); return x.sortedWith { a, b -> c.compare(a.first, b.first) } }

    fun iller(ctx: Context): List<String> = sirala(hepsi(ctx).map { it.diyanetIl }.distinct().map { it to it }).map { it.first }
    /** İlin Diyanet kayıtları: ad ve numara. */
    fun ilceler(ctx: Context, il: String): List<Pair<String, String>> = sirala(hepsi(ctx).filter { it.diyanetIl == il }.groupBy { it.diyanetId }
        .map { (id, g) -> (if (g[0].diyanetAd == il) il else g[0].ad) to id })

    fun uzaklik(i: Ilce, enlem: Double, boylam: Double): Float = if (i.enlem.isNaN()) Float.MAX_VALUE else FloatArray(1).also { Location.distanceBetween(enlem, boylam, i.enlem, i.boylam, it) }[0]
    fun enYakin(ctx: Context, enlem: Double, boylam: Double, il: String? = null): Ilce? =
        hepsi(ctx).filter { !it.enlem.isNaN() && (il == null || normal(it.il) == normal(il)) }.minByOrNull { uzaklik(it, enlem, boylam) }
    /** Adres çözümleyicisinin il ve ilçe adından kayıt; il tutup ilçe adı tutmazsa o ilin en yakın ilçesi. */
    fun adresten(ctx: Context, il: String?, ilceAdaylari: List<String>, enlem: Double, boylam: Double): Ilce? {
        val ilde = hepsi(ctx).filter { !it.enlem.isNaN() && normal(it.il) == normal(il) }; if (ilde.isEmpty()) return null
        return ilceAdaylari.firstNotNullOfOrNull { a -> val n = normal(a); if (n.isEmpty()) null else ilde.firstOrNull { normal(it.ad) == n || normal(it.diyanetAd) == n } } ?: enYakin(ctx, enlem, boylam, il)
    }
}

/**
 * Otomatik konum: telefonun konumundan il/ilçe bulunur, o ilçenin Diyanet kaydı seçilir.
 * İlçe önce telefonun adres çözümleyicisinden (Geocoder) alınır; cevap gelmezse orta noktası en yakın ilçe geçici olarak kullanılır ve kısa süre sonra yeniden denenir.
 */
object Konum {
    private fun p(ctx: Context) = ctx.getSharedPreferences("vakit", Context.MODE_PRIVATE)
    fun otomatik(ctx: Context) = p(ctx).getBoolean("otoKonum", false)
    /** Kullanıcı otomatik konumu hiç açıp kapatmadıysa ve ilçeyi elle seçmediyse false. */
    fun secildi(ctx: Context) = p(ctx).contains("otoKonum")
    fun otomatikAyarla(ctx: Context, v: Boolean) {
        p(ctx).edit().putBoolean("otoKonum", v).putBoolean("otoHatirlatildi", true).remove("otoYer").remove("otoHata").remove("otoDurum").putLong("otoSon", 0L).apply(); zamanla(ctx) }
    /** İzin verilmedi: karar silinir, izin sonradan telefon ayarlarından verilirse otomatik konum kendiliğinden açılır. */
    fun izinYok(ctx: Context) { p(ctx).edit().remove("otoKonum").putString("otoHata", IZIN).apply(); zamanla(ctx) }
    /** Eski sürümden kalan durum: "Her zaman izin ver" seçili ama uygulamadaki düğme kapalı. Bir kez sorulur. */
    fun hatirlatilmali(ctx: Context) = secildi(ctx) && !otomatik(ctx) && arkaIzin(ctx) && !p(ctx).getBoolean("otoHatirlatildi", false)

    const val KAPALI = "kapali"; const val IZIN = "izin"; const val YOK = "yok"; const val DISARI = "disari"
    fun hata(ctx: Context): String? = p(ctx).getString("otoHata", null)
    /** Son aramanın sonucu, saatiyle (Vakitler sayfasında görünür). */
    fun durum(ctx: Context): String? = p(ctx).getString("otoDurum", null)?.let { d ->
        "Son arama " + java.text.SimpleDateFormat("d MMMM HH:mm", Locale("tr")).format(java.util.Date(p(ctx).getLong("otoZaman", 0L))) + ": " + d }

    /** Uygulama kapalıyken (ekran açılınca) konum okunabilir mi? Android 10+ ayrı "Her zaman izin ver" ister. */
    fun arkaIzin(ctx: Context) = izinVar(ctx) && (Build.VERSION.SDK_INT < 29 || ctx.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED)
    /** Servis ve arka plan işinden çağrılır; ilçe değiştiyse true. */
    fun arkadaTazele(ctx: Context): Boolean {
        if (!otomatik(ctx) || !arkaIzin(ctx) || !zamaniGeldi(ctx)) return false
        val eski = Vakit.ilceId(ctx) + Vakit.yerAdi(ctx); bul(ctx); return eski != Vakit.ilceId(ctx) + Vakit.yerAdi(ctx)
    }
    /** Kilit resmi servisi çalışmasa da (yalnız widget kullanılıyor, otomatik değişim kapalı) konum yarım saatte bir yoklanır. */
    fun zamanla(ctx: Context) { runCatching {
        val w = WorkManager.getInstance(ctx)
        if (otomatik(ctx)) w.enqueueUniquePeriodicWork("konum", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<KonumIsi>(30, TimeUnit.MINUTES).build())
        else w.cancelUniqueWork("konum")
    } }
    fun izinVar(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun acik(ctx: Context): Boolean = (ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager)?.let { lm ->
        if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled else runCatching { lm.getProviders(true).any { it != LocationManager.PASSIVE_PROVIDER } }.getOrDefault(false) } ?: false
    /** Son otomatik denemeden bu yana yeterli süre geçtiyse true (uygulama her açıldığında konum sorulmasın). Konum kapalıydı ve açıldıysa beklenmez. */
    fun zamaniGeldi(ctx: Context) = (hata(ctx) == KAPALI && acik(ctx)) || abs(System.currentTimeMillis() - p(ctx).getLong("otoSon", 0L)) > 10 * 60_000L

    @SuppressLint("MissingPermission")
    private fun konumAl(ctx: Context): Location? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val saglayicilar = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
        // Güncel konum (Android 11+): bütün sağlayıcılara aynı anda sorulur, ilk gelen alınır. Tek tek beklenince ağ konumu kapalı telefonda süre boşa gidiyordu.
        if (Build.VERSION.SDK_INT >= 30) {
            val sira = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter { it in saglayicilar }
            val gelen = LinkedBlockingQueue<Optional<Location>>(); val iptal = CancellationSignal()
            sira.forEach { pr -> runCatching { lm.getCurrentLocation(pr, iptal, ctx.mainExecutor) { gelen.add(Optional.ofNullable(it)) } }.onFailure { gelen.add(Optional.empty()) } }
            val son = SystemClock.elapsedRealtime() + 25_000L; var kalan = sira.size; var sonuc: Location? = null
            while (kalan > 0 && sonuc == null) { val x = gelen.poll(son - SystemClock.elapsedRealtime(), TimeUnit.MILLISECONDS) ?: break; kalan--; sonuc = x.orElse(null) }
            runCatching { iptal.cancel() }
            if (sonuc != null) return sonuc
        }
        // Telefonun bildiği son konum: yeni ise alınır. Hiç ilçe bulunamadıysa bir günlük konum da kabul edilir.
        val sinir = if (p(ctx).contains("otoYer")) 30 * 60_000L else 24 * 3600_000L
        return saglayicilar.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .filter { SystemClock.elapsedRealtime() - it.elapsedRealtimeNanos / 1_000_000L < sinir }.maxByOrNull { it.elapsedRealtimeNanos }
    }
    /** Adres çözümleyicisi ağ yavaşken uzun sürebilir: en çok 8 saniye beklenir. */
    @Suppress("DEPRECATION")
    private fun adresAl(ctx: Context, loc: Location): Address? {
        if (!Geocoder.isPresent()) return null
        val gelen = LinkedBlockingQueue<Optional<Address>>()
        Thread { gelen.add(Optional.ofNullable(runCatching { Geocoder(ctx, Locale("tr", "TR")).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull() }.getOrNull())) }.start()
        return gelen.poll(8, TimeUnit.SECONDS)?.orElse(null)
    }

    /** Konumu bulup ilçeyi kaydeder ve vakitleri indirir (arka planda çağrılmalı). Sonuç: kullanıcıya gösterilecek kısa yazı. */
    @Synchronized fun bul(ctx: Context): String {
        val simdi = System.currentTimeMillis()
        fun son(hata: String?, yazi: String, tekrarDk: Int = 10): String {
            p(ctx).edit().putLong("otoSon", simdi - (10 - tekrarDk) * 60_000L).putLong("otoZaman", simdi).putString("otoDurum", yazi).putString("otoHata", hata).apply(); return yazi }
        p(ctx).edit().putLong("otoSon", simdi).apply()
        if (!izinVar(ctx)) return son(IZIN, "konum izni verilmedi")
        if (!acik(ctx)) return son(KAPALI, "telefonun konumu kapalı", 1)
        val loc = konumAl(ctx)
        android.util.Log.i("Konum", "alinan: ${loc?.provider} ${loc?.latitude},${loc?.longitude} arka=${arkaIzin(ctx)}")
        if (loc == null) return son(YOK, "telefon konum bildirmedi, birazdan yeniden denenecek", 1)
        // Son bulunan yerden 2 km'den az uzaklaşıldıysa ilçe aynıdır: internet kullanılmaz.
        val yer = p(ctx).getString("otoYer", null)?.split(',')?.mapNotNull { it.toDoubleOrNull() }
        if (yer?.size == 2) { val d = FloatArray(1); Location.distanceBetween(yer[0], yer[1], loc.latitude, loc.longitude, d); if (d[0] < 2000f) return son(null, "${Vakit.yerAdi(ctx)} bulundu") }
        val adres = adresAl(ctx, loc)
        android.util.Log.i("Konum", "konum ${loc.latitude},${loc.longitude} il=${adres?.adminArea} ilce=${adres?.subAdminArea} yer=${adres?.locality}")
        val yakin = Ilceler.enYakin(ctx, loc.latitude, loc.longitude)
        val disarida = if (adres?.countryCode != null) adres.countryCode != "TR" else yakin == null || Ilceler.uzaklik(yakin, loc.latitude, loc.longitude) > 60_000f
        if (disarida) return son(DISARI, "Türkiye dışında görünüyorsunuz, ${Vakit.yerAdi(ctx)} vakitleri kaldı")
        val adresten = if (adres == null) null else Ilceler.adresten(ctx, adres.adminArea, listOfNotNull(adres.subAdminArea, adres.locality, adres.subLocality), loc.latitude, loc.longitude)
        val ilce = adresten ?: yakin ?: return son(YOK, "ilçe bulunamadı", 1)
        if (!otomatik(ctx)) return "Konum: ${Vakit.yerAdi(ctx)}" // bu sırada ilçe elle seçildi
        val idDegisti = Vakit.ilceId(ctx) != ilce.diyanetId
        Vakit.yerKaydet(ctx, ilce)
        // Adres cevap vermediyse ilçe geçicidir: yer kaydedilmez, iki dakika sonra yeniden sorulur.
        p(ctx).edit().apply { if (adresten != null) putString("otoYer", "${loc.latitude},${loc.longitude}") else remove("otoYer") }.apply()
        val sonuc = son(null, "${Vakit.yerAdi(ctx)} bulundu" + if (adresten == null) " (yaklaşık)" else "", if (adresten != null) 10 else 2)
        if (idDegisti || System.currentTimeMillis() - Vakit.sonCekim(ctx) > 3 * 24 * 3600_000L) Vakit.cek(ctx)
        Widgetlar.guncelle(ctx)
        return sonuc
    }
}

/** Yarım saatte bir konum yoklaması; ilçe değiştiyse kilit resmi yeni vakitlerle basılır. */
class KonumIsi(ctx: Context, w: WorkerParameters) : Worker(ctx, w) {
    override fun doWork(): Result { val c = applicationContext
        runCatching { if (Konum.arkadaTazele(c) && Degistirici.kilitResimli(c) && Store(c).hedef != Store.HEDEF_ANA && !Degistirici.baskasiAldi(c)) Degistirici.kilideBas(c, true) }
        return Result.success() }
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

    fun soz(ctx: Context, w: Int, h: Int, tas: Int = WidgetCizim.tasarim(ctx), r: WPalet = WidgetCizim.renk(ctx, tas)): RemoteViews {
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
        rv.setImageViewBitmap(R.id.w_resim, WidgetCizim.zemin(ctx, w, h, r, tas))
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
