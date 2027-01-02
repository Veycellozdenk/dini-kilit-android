package com.bizozdenkiz.kilit

import android.app.*
import android.content.*
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.*
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.*
import android.view.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar

/**
 * Vakit girince bildirim ve "Namazı kıldınız mı?" sorusu (prefs "soru"). Cevaplar kaza takvimine yazılır.
 * Tek alarm kurulur: sıradaki olay. "son" işlenen son andır; ondan sonraki ve vakti gelmiş olaylar [isle] ile gösterilir.
 */
object NamazSor {
    const val VAKIT = 0; const val SOR = 1; const val SON = 2 // vakit girdi, vaktin içinde soru, vakit çıkınca son soru
    const val KILDIM = 1; const val HENUZ = 2; const val KILMADIM = 3; const val VITIRLE = 4
    class Olay(val an: Long, val tur: Int, val gun: LocalDate, val i: Int)
    val DAKIKA = listOf(10, 20, 30, 45, 60, 90)
    /** Güneşin doğuşu: yalnız vakit bildirimi olur, sorusu ve kaza kaydı yoktur. */
    const val GUNES = 5
    /** [KAPAT] ile: hangi namaz olursa olsun açık soru sayfası kapanır. */
    const val HEPSI = -2
    private const val DK = 60_000L; private const val ERTE = 30 * DK
    private const val KANAL_V = "vakit_girdi"; private const val KANAL_S = "namaz_sorusu"

    private fun p(ctx: Context) = ctx.getSharedPreferences("soru", Context.MODE_PRIVATE)
    fun ayar(ctx: Context, ad: String, ilk: Boolean) = p(ctx).getBoolean(ad, ilk)
    fun ayarla(ctx: Context, ad: String, v: Boolean) { p(ctx).edit().putBoolean(ad, v).commit(); yenidenBasla(ctx) }
    fun vakitBildir(ctx: Context) = ayar(ctx, "vakit", true)
    fun acik(ctx: Context) = ayar(ctx, "sor", true)
    fun sonSor(ctx: Context) = ayar(ctx, "sonSor", true)
    fun tamEkran(ctx: Context) = ayar(ctx, "tamEkran", true)
    fun gecikme(ctx: Context) = p(ctx).getInt("gecikme", 30)
    fun gecikmeAyarla(ctx: Context, dk: Int) { p(ctx).edit().putInt("gecikme", dk).commit(); yenidenBasla(ctx) }
    /** Ayar değişince geçmişteki olaylar topluca gelmesin. */
    private fun yenidenBasla(ctx: Context) { synchronized(Alarmlar) { p(ctx).edit().putLong("son", System.currentTimeMillis()).commit(); isle(ctx) } }

    private fun no(d: LocalDate) = d.year * 10000 + d.monthValue * 100 + d.dayOfMonth
    private fun gunAdi(d: LocalDate) = when (d) { LocalDate.now() -> "bugün"; LocalDate.now().minusDays(1) -> "dün"; else -> "${d.dayOfMonth} ${TemaCizim.AYLAR[d.monthValue - 1]}" }
    fun baslangic(ctx: Context, d: LocalDate, i: Int) = Alarmlar.vakitAni(ctx, vakitNo(i), d)
    /** Vakit.ADLAR içindeki sıra. */
    fun vakitNo(i: Int) = if (i == GUNES) 1 else Kaza.VAKIT[i]
    fun vakitAcik(ctx: Context, i: Int) = ayar(ctx, "v$i", i != GUNES)
    fun bitis(ctx: Context, d: LocalDate, i: Int) = if (i == GUNES) Alarmlar.vakitAni(ctx, 2, d) else if (i == 4) Alarmlar.vakitAni(ctx, 0, d.plusDays(1)) else Alarmlar.vakitAni(ctx, intArrayOf(1, 3, 4, 5)[i], d)
    /** Son soru; yatsı ve sabah için uykuyu bölmesin diye sabah 9'dan önce gelmez. */
    private fun sonAn(ctx: Context, d: LocalDate, i: Int): Long { val b = bitis(ctx, d, i); if (i in 1..3) return b
        return maxOf(b, (if (i == 4) d.plusDays(1) else d).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) }

    private fun olaylar(ctx: Context, d: LocalDate): List<Olay> { val l = ArrayList<Olay>(); val s = p(ctx); val sor = acik(ctx); val kayit = Kaza.gun(ctx, d); val alarmlar = Alarmlar.liste(ctx)
        if (vakitBildir(ctx) && vakitAcik(ctx, GUNES)) l += Olay(baslangic(ctx, d, GUNES), VAKIT, d, GUNES)
        for (i in 0..4) { val b = baslangic(ctx, d, i); val e = bitis(ctx, d, i)
            // Ezanı açık olan vakitte ezanın kendi bildirimi gelir
            if (!vakitAcik(ctx, i)) continue
            if (vakitBildir(ctx) && alarmlar.none { it.acik && it.grup == Alarmlar.EZAN && it.vakit == Kaza.VAKIT[i] && it.fark == 0 && it.gunler shr (d.dayOfWeek.value - 1) and 1 == 1 }) l += Olay(b, VAKIT, d, i)
            if (!sor || kayit[i] != Kaza.BOS) continue
            l += Olay(minOf(b + gecikme(ctx) * DK, maxOf(b, e - 10 * DK)), SOR, d, i)
            s.getString("ert$i", null)?.split(',')?.let { if (it[0] == "${no(d)}") l += Olay(it[1].toLong(), SOR, d, i) }
            if (sonSor(ctx)) l += Olay(sonAn(ctx, d, i), SON, d, i) }
        return l }

    /** Vakti gelen olayları gösterir, sıradaki için alarm kurar. */
    fun isle(ctx: Context) { synchronized(Alarmlar) { runCatching {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager; val s = p(ctx); val pi = PendingIntent.getBroadcast(ctx, 31, Intent(ctx, SoruAlici::class.java).setAction(CAL), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (!acik(ctx) && !vakitBildir(ctx)) { am.cancel(pi); s.edit().remove("an").commit(); return }
        val simdi = System.currentTimeMillis() + 1000L; val bugun = LocalDate.now(); val son = s.getLong("son", simdi).coerceAtMost(simdi); val sus = Alarmlar.sus(ctx) > simdi
        val hepsi = (-1L..2L).flatMap { olaylar(ctx, bugun.plusDays(it)) }
        s.edit().putLong("son", simdi).commit()
        if (!sus) hepsi.filter { it.an in (son + 1)..simdi }.filter { o -> when (o.tur) { VAKIT -> simdi - o.an < 5 * DK; SOR -> simdi < bitis(ctx, o.gun, o.i); else -> simdi - o.an < 6 * 60 * DK } }
            .groupBy { it.gun to it.i }.values.map { it.maxByOrNull { o -> o.tur }!! }.sortedBy { if (it.tur == VAKIT) 0 else 1 } // soru en son: düğmeleriyle en üstte dursun
            .let { l -> val kilitte = kilitte(ctx); l.forEach { o -> goster(ctx, o, true, kilitte && o.tur == SON && sayfadaSorulur(ctx, o, l)) } }
        val an = hepsi.filter { it.an > simdi }.minOfOrNull { it.an } ?: (simdi + 12 * 60 * DK)
        s.edit().putLong("an", an).commit()
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, an, pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, an, pi)
    } } }

    /** Ekran kapalı ya da kilit ekranı açık: sayfa kendiliğinden açılabilir. */
    fun kilitte(ctx: Context) = !ctx.getSystemService(PowerManager::class.java).isInteractive || ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked
    /** Aynı anda açılan yeni vaktin sayfası bu soruyu zaten soruyor mu (ezan ya da vakit sayfası)? Öyleyse soru ikinci kez öne çıkmaz. */
    private fun sayfadaSorulur(ctx: Context, o: Olay, l: List<Olay>): Boolean {
        if (o.i !in 1..3 || !EzanKontrol.tamEkranIzni(ctx) || System.currentTimeMillis() - o.an > 5 * DK) return false
        if (tamEkran(ctx) && l.any { v -> v.tur == VAKIT && onceki(ctx, v.an)?.let { it.gun == o.gun && it.i == o.i } == true }) return true
        return Alarmlar.ayar(ctx, "tamEkran", true) && Alarmlar.liste(ctx).any { it.acik && it.grup == Alarmlar.EZAN && it.ses != "sessiz" && it.vakit == Kaza.VAKIT[o.i + 1] && it.fark == 0 && it.gunler shr (o.gun.dayOfWeek.value - 1) and 1 == 1 } }
    /** [an] itibarıyla vakti en son çıkmış namaz, cevabı yoksa: ikindi ezanında öğle, imsakta dünkü yatsı. Soru kapalıysa ya da kaza bölümü kilitliyse null. */
    fun onceki(ctx: Context, an: Long): Olay? { if (!acik(ctx) || !sonSor(ctx) || Kaza.kilitli(ctx)) return null
        val b = java.time.Instant.ofEpochMilli(an).atZone(ZoneId.systemDefault()).toLocalDate()
        val (d, i) = listOf(b, b.minusDays(1)).flatMap { d -> (4 downTo 0).map { d to it } }.firstOrNull { (d, i) -> bitis(ctx, d, i) <= an + DK } ?: return null
        return if (vakitAcik(ctx, i) && Kaza.gun(ctx, d)[i] == Kaza.BOS) Olay(an, SON, d, i) else null }

    private fun etiket(d: LocalDate) = "n${no(d)}"
    fun kapat(ctx: Context, d: LocalDate, i: Int) { runCatching { ctx.getSystemService(NotificationManager::class.java).cancel(etiket(d), 60 + i) }; ctx.sendBroadcast(Intent(KAPAT).setPackage(ctx.packageName).putExtra("gun", no(d)).putExtra("i", i)) }

    /** Başlık ve açıklama. */
    fun metin(ctx: Context, o: Olay): Pair<String, String> { val ad = if (o.i == GUNES) "Güneş" else Kaza.ADLAR[o.i]; fun saat(ms: Long) = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(ms))
        return when (o.tur) { VAKIT -> (if (o.i == GUNES) "Güneş doğdu" else "$ad vakti girdi") to "${saat(baslangic(ctx, o.gun, o.i))} · ${Vakit.yerAdi(ctx)}"
            SOR -> "$ad namazını kıldınız mı?" to "Vaktin çıkışı: ${saat(bitis(ctx, o.gun, o.i))}"
            else -> "$ad namazını kıldınız mı?" to "Vakit çıktı (${gunAdi(o.gun)}). Kılmadıysanız kaza takvimine borç olarak yazılır." } }
    /** Olayın düğmeleri. */
    fun dugmeler(ctx: Context, o: Olay): List<Pair<Int, String>> = when { o.tur == VAKIT -> emptyList()
        else -> listOf(KILDIM to "Kıldım") + (if (o.i == 4 && Kaza.vitir(ctx)) listOf(VITIRLE to "Vitirle kıldım") else emptyList()) + (if (o.tur == SOR) HENUZ to "Henüz kılmadım" else KILMADIM to "Kılmadım") }

    /** [sessiz]: soru o anda açılan vakit sayfasında da var; bildirim yalnız listede durur. */
    fun goster(ctx: Context, o: Olay, tam: Boolean, sessiz: Boolean = false) { runCatching {
        val nm = ctx.getSystemService(NotificationManager::class.java); val kanal = if (o.tur == VAKIT) KANAL_V else KANAL_S; kanallar(nm)
        val (b, y) = metin(ctx, o); val kod = no(o.gun) % 10000 * 100 + o.i * 10
        // Vakit bildirimine dokununca da vakit sayfası açılır
        val ac = if (o.tur == VAKIT) PendingIntent.getActivity(ctx, kod + 8, koy(Intent(ctx, SoruEkrani::class.java), o).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            else PendingIntent.getActivity(ctx, 32, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("sayfa", 17), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, kanal).setSmallIcon(R.drawable.ic_ezan).setColor(0xFF1F6B4F.toInt()).setContentTitle(b).setContentText(y).setStyle(Notification.BigTextStyle().bigText(y)).setContentIntent(ac).setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER).setWhen(if (o.tur == VAKIT) o.an - 1000L else o.an).setShowWhen(true)
            .setGroup("${kanal}_${o.i}") // Ayrı grup: Android bildirimleri tek satırda toplayıp düğmeleri gizlemesin
        // Cevaplanmayan bildirim ekranın üstünde sürekli durmasın: vakit bildirimi yarım saat, soru vakit çıkana kadar, son soru üç saat kalır
        n.setTimeoutAfter(when (o.tur) { VAKIT -> 30 * DK; SOR -> maxOf(bitis(ctx, o.gun, o.i) - System.currentTimeMillis(), 10 * DK); else -> 3 * 60 * DK })
        // Kaza bölümü kilitliyse soru, telefonun kilit ekranında içeriği gizli bildirim olarak durur
        val gizli = o.tur != VAKIT && Kaza.kilitli(ctx)
        n.setVisibility(if (gizli) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC)
        if (gizli) n.setPublicVersion(Notification.Builder(ctx, kanal).setSmallIcon(R.drawable.ic_ezan).setColor(0xFF1F6B4F.toInt()).setContentTitle("Huzur Vakti").setContentText("Yeni hatırlatma").build())
        dugmeler(ctx, o).forEach { (c, ad) -> n.addAction(Notification.Action.Builder(null, ad, PendingIntent.getBroadcast(ctx, kod + c, cevapNiyeti(ctx, o, c), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()) }
        if (sessiz) n.setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
        // Telefon kullanılırken eklenirse, telefon bundan hemen sonra kapatıldığında Android ekranı yeniden yakıyor. Ekran yanık ama kilitliyse sayfa yine açılır.
        if (tam && !sessiz && kilitte(ctx) && !gizli && tamEkran(ctx)) n.setFullScreenIntent(PendingIntent.getActivity(ctx, kod + 9, koy(Intent(ctx, SoruEkrani::class.java), o).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT), true)
        nm.notify(etiket(o.gun), 60 + o.i, n.build())
    } }
    private fun kanallar(nm: NotificationManager) {
        nm.createNotificationChannel(NotificationChannel(KANAL_V, "Vakit girince bildirim", NotificationManager.IMPORTANCE_HIGH).apply { description = "Ezan sesi açık olmayan vakitlerde kısa bildirim"; enableVibration(true) })
        nm.createNotificationChannel(NotificationChannel(KANAL_S, "Namaz sorusu", NotificationManager.IMPORTANCE_HIGH).apply { description = "\"Namazı kıldınız mı?\" sorusu"; enableVibration(true) }) }
    /** Kullanıcı bu bildirimlerden birini telefonun ayarlarından kapatmış ya da kısmış mı. */
    fun kanalKapali(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).let { nm -> listOf(KANAL_V, KANAL_S).any { k -> nm.getNotificationChannel(k)?.let { it.importance < NotificationManager.IMPORTANCE_HIGH } == true } }

    private fun koy(n: Intent, o: Olay) = n.putExtra("gun", no(o.gun)).putExtra("i", o.i).putExtra("tur", o.tur).putExtra("an", o.an)
    fun oku(n: Intent): Olay? { val d = Kaza.tarih(n.getIntExtra("gun", 0)) ?: return null; val i = n.getIntExtra("i", -1); return if (i in 0..4 || i == GUNES && n.getIntExtra("tur", SOR) == VAKIT) Olay(n.getLongExtra("an", 0L), n.getIntExtra("tur", SOR), d, i) else null }
    fun cevapNiyeti(ctx: Context, o: Olay, c: Int): Intent = koy(Intent(ctx, SoruAlici::class.java).setAction(CEVAP), o).putExtra("cevap", c)

    /** Cevabı takvime yazar, sonucu yazı olarak döndürür. */
    fun cevap(ctx: Context, o: Olay, c: Int, goster: Boolean = true): String { synchronized(Alarmlar) {
        val ad = Kaza.ADLAR[o.i]; var m = "$ad namazı kılındı olarak işaretlendi"; val a = Kaza.gun(ctx, o.gun); val simdi = System.currentTimeMillis()
        when (c) {
            KILDIM -> { a[o.i] = Kaza.KILINDI; Kaza.yaz(ctx, o.gun, a) }
            VITIRLE -> { a[4] = Kaza.KILINDI; a[5] = Kaza.KILINDI; Kaza.yaz(ctx, o.gun, a); m = "Yatsı ve vitir kılındı olarak işaretlendi" }
            KILMADIM -> { a[o.i] = Kaza.BORC; if (o.i == 4 && Kaza.vitir(ctx) && a[5] == Kaza.BOS) a[5] = Kaza.BORC; Kaza.yaz(ctx, o.gun, a); m = "$ad namazı kaza borcuna eklendi" }
            HENUZ -> { val z = simdi + ERTE
                if (z < bitis(ctx, o.gun, o.i) - 5 * DK) { p(ctx).edit().putString("ert${o.i}", "${no(o.gun)},$z").commit(); m = "30 dakika sonra yeniden sorulacak" }
                else m = if (sonSor(ctx)) "Vakit çıkınca son kez sorulacak" else "Vakit çıkmak üzere, geciktirmeyin" }
        }
        kapat(ctx, o.gun, o.i); isle(ctx); if (goster) Toast.makeText(ctx.applicationContext, m, Toast.LENGTH_SHORT).show(); return m } }

    /** Ayarlardaki "Dene" ve testler: içinde bulunulan (ya da en son giren) vakti [ms] sonra sorar. */
    fun dene(ctx: Context, ms: Long, tur: Int, i: Int = -1) { val u = ctx.applicationContext
        val pi = PendingIntent.getBroadcast(u, 33, Intent(u, SoruAlici::class.java).setAction(DENE).putExtra("tur", tur).putExtra("i", i), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT); val am = u.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + ms, pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + ms, pi) }
    fun simdiki(ctx: Context, tur: Int): Olay { val b = LocalDate.now(); val simdi = System.currentTimeMillis()
        val (d, i) = listOf(b, b.minusDays(1)).flatMap { d -> (4 downTo 0).map { d to it } }.first { (d, i) -> baslangic(ctx, d, i) <= simdi }; return Olay(simdi, tur, d, i) }

    const val CAL = "com.bizozdenkiz.kilit.SORU_CAL"; const val CEVAP = "com.bizozdenkiz.kilit.SORU_CEVAP"; const val DENE = "com.bizozdenkiz.kilit.SORU_DENE"; const val KAPAT = "com.bizozdenkiz.kilit.SORU_KAPAT"
}

/** Soru alarmı ve bildirimdeki düğmeler; başka uygulamalara kapalıdır. */
class SoruAlici : BroadcastReceiver() {
    override fun onReceive(c: Context, n: Intent) { when (n.action) {
        NamazSor.CAL -> NamazSor.isle(c)
        NamazSor.DENE -> { val i = n.getIntExtra("i", -1); val tur = n.getIntExtra("tur", NamazSor.SOR)
            NamazSor.goster(c, if (i < 0) NamazSor.simdiki(c, tur) else NamazSor.Olay(System.currentTimeMillis(), tur, LocalDate.now(), i), true) }
        NamazSor.CEVAP -> NamazSor.oku(n)?.let { NamazSor.cevap(c, it, n.getIntExtra("cevap", 0)) } } }
}

/** Ekran kapalıyken ya da kilitliyken bildirimin yerine açılan tam ekran sayfa. */
class SoruEkrani : AppCompatActivity() {
    private var o: NamazSor.Olay? = null
    /** Sayfada sorulan namaz: vakit sayfasında bir önceki, soru sayfasında kendisi. */
    private var soru: NamazSor.Olay? = null
    private var cevaplandi = false
    private val kapat = object : BroadcastReceiver() { override fun onReceive(c: Context?, n: Intent?) { val x = o ?: return finish(); if (cevaplandi) return; val i = n?.getIntExtra("i", -1)
        if (i == x.i || i == NamazSor.HEPSI) finish() else if (i == soru?.i) ciz(intent) } } // soru bildirimden cevaplandı
    override fun onCreate(b: Bundle?) { super.onCreate(b); VakitEkrani.kilitUstu(this)
        androidx.core.content.ContextCompat.registerReceiver(this, kapat, IntentFilter(NamazSor.KAPAT), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED); ciz(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); ciz(i) }
    private fun ciz(n: Intent) {
        val x = NamazSor.oku(n) ?: return finish(); o = x; cevaplandi = false
        val v = NamazSor.vakitNo(x.i); val an = NamazSor.baslangic(this, x.gun, x.i); val (b, y) = NamazSor.metin(this, x); val vakit = x.tur == NamazSor.VAKIT
        val s = if (vakit) NamazSor.onceki(this, an) else x; soru = s
        VakitEkrani.kur(this, v, VakitEkrani.BASLIK[v], Vakit.gun(this, Calendar.getInstance().apply { timeInMillis = an }).v[v],
            when { !vakit -> y; x.i == NamazSor.GUNES -> "Kerahat vakti bitene kadar namaz kılınmaz"; else -> b }, an,
            listOf(VakitEkrani.Dugme(if (s == null) "Tamam" else "Kapat", s == null) { if (vakit) NamazSor.kapat(this, x.gun, x.i); finish() }),
            soru = s?.let { q -> VakitEkrani.Soru(NamazSor.metin(this, q).first, NamazSor.dugmeler(this, q), { c -> cevaplandi = true; NamazSor.cevap(applicationContext, q, c, false) }) {
                window.decorView.postDelayed({ if (cevaplandi) { if (vakit) NamazSor.kapat(this, x.gun, x.i); finish() } }, 1600) } }) }
    override fun onDestroy() { runCatching { unregisterReceiver(kapat) }; super.onDestroy() }
}

/** Uygulama simgesine basılı tutunca açılan liste (prefs "soru", "kisayol"). Telefonlar en çok dört tanesini gösterir. */
object Kisayollar {
    const val EN_COK = 4
    class K(val id: String, val ad: String, val sayfa: Int, val simge: Int)
    val HEPSI = listOf(K("kaza", "Kaza Namazı Takvimi", 17, Simge.KAZA), K("aylik", "Aylık Namaz Vakitleri", 13, Simge.VAKIT), K("kible", "Kıble", 7, Simge.KIBLE), K("zikir", "Zikirmatik", 8, Simge.ZIKIR),
        K("kuran", "Kur'an-ı Kerim", 5, Simge.KITAP), K("alarm", "Ezan ve Alarmlar", 14, Simge.AYAR), K("dini", "Dinî Günler", 11, Simge.AY), K("gorsel", "Kilit Ekranı Görselleri", 1, Simge.GORSEL))
    private fun p(ctx: Context) = ctx.getSharedPreferences("soru", Context.MODE_PRIVATE)
    fun secili(ctx: Context): List<K> { val s = p(ctx).getString("kisayol", null)?.split(',') ?: listOf("kaza", "aylik", "kible", "zikir"); return HEPSI.filter { it.id in s } }
    fun sec(ctx: Context, l: List<K>) { p(ctx).edit().putString("kisayol", l.joinToString(",") { it.id }).commit(); kur(ctx) }
    fun kur(ctx: Context) { runCatching { val sm = ctx.getSystemService(ShortcutManager::class.java) ?: return
        sm.dynamicShortcuts = secili(ctx).mapIndexed { i, k -> ShortcutInfo.Builder(ctx, k.id).setShortLabel(k.ad).setLongLabel(k.ad).setRank(i).setIcon(Icon.createWithAdaptiveBitmap(simge(k.simge)))
            .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("sayfa", k.sayfa)).build() } } }
    private fun simge(ad: Int): Bitmap { val b = Bitmap.createBitmap(324, 324, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 324f, 324f, 0xFF3C8062.toInt(), 0xFF1D5240.toInt(), Shader.TileMode.CLAMP) }); Simge.ciz(c, ad, 162f, 162f, 62f, 0xFFFFF8E8.toInt()); return b }
}
