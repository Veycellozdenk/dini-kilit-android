package com.bizozdenkiz.kilit

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager

/** Ezanın zamanında ve sesli çalmasını engelleyebilecek telefon ayarlarının denetimi. Yalnız okur; düzeltmeyi kullanıcı sayfadan başlatır. */
object EzanKontrol {
    /** [BILINMIYOR]: telefon bu ayarı uygulamaya bildirmiyor, kullanıcı kendisi bakmalı. */
    enum class Durum(val simge: String) { TAMAM("✅"), UYARI("⚠️"), EKSIK("❌"), BILINMIYOR("❔") }
    enum class Is { ALARM, SUS, BILDIRIM, TAM_SAAT, TAM_EKRAN, PIL, ARKA_PLAN, SES, SESSIZ, RAHATSIZ, XIAOMI_BASLAT, XIAOMI_KILIT }
    class Madde(val ne: Is, val durum: Durum, val ad: String, val aciklama: String = "")

    /** [vakit] kanalı kapatılmış ya da ekrana düşmeyecek kadar kısılmışsa bildirim de eksik sayılır. */
    fun bildirimAcik(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).let { it.areNotificationsEnabled() && it.getNotificationChannel("vakit").let { k -> k == null || k.importance >= NotificationManager.IMPORTANCE_HIGH } }
    fun tamEkranIzni(ctx: Context) = Build.VERSION.SDK_INT < 34 || ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    private fun sp(ctx: Context) = ctx.getSharedPreferences("soru", Context.MODE_PRIVATE)
    /** Vakit sayfası açıldı ama kilidin arkasında kaldı mı ([VakitEkrani.kilitUstu] yazar). */
    fun kilitEngeli(ctx: Context, v: Boolean) { if (sp(ctx).getBoolean("kilitEngel", false) != v) sp(ctx).edit().putBoolean("kilitEngel", v).apply() }
    /** Vakit ya da ezan sayfasının kilit ekranında açılması isteniyor ama izin eksik: TAM_EKRAN, XIAOMI_KILIT, ARKA_PLAN (öteki telefonlarda uygulama ayarı); eksik yoksa null. */
    fun kilitEksik(ctx: Context): Is? {
        val istenen = NamazSor.tamEkran(ctx) && (NamazSor.vakitBildir(ctx) || NamazSor.acik(ctx)) || Alarmlar.ayar(ctx, "tamEkran", true) && Alarmlar.liste(ctx).any { it.acik && it.grup == Alarmlar.EZAN }
        val engel = sp(ctx).getBoolean("kilitEngel", false)
        return when { !istenen -> null; !tamEkranIzni(ctx) -> Is.TAM_EKRAN
            Degistirici.xiaomi -> if (KilitParallax.xiaomiIzin(ctx).let { it == false || it == null && !sp(ctx).getBoolean("xiaomiGosterildi", false) } || engel) Is.XIAOMI_KILIT else null
            engel -> Is.ARKA_PLAN; else -> null } }
    /** İzin sayfası açıldı: bir sonraki vakitte yeniden denenir. */
    fun kilitGosterildi(ctx: Context) = sp(ctx).edit().remove("kilitEngel").putBoolean("xiaomiGosterildi", true).apply()
    /** Açılıştaki hatırlatma en çok günde bir gelir. */
    fun kilitSorulabilir(ctx: Context): Boolean { val s = System.currentTimeMillis(); return if (s - sp(ctx).getLong("kilitSoruldu", 0L) < 20 * 3600_000L) false else { sp(ctx).edit().putLong("kilitSoruldu", s).apply(); true } }
    fun pilSerbest(ctx: Context) = (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName)
    private fun tamSessiz(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE
    private fun ses(ctx: Context) = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    /** Ezanın gerçek yüksekliği: telefonun alarm sesi ile uygulamadaki ses düzeyi birlikte (yüzde). */
    fun yuzde(ctx: Context): Int = ses(ctx).let { it.getStreamVolume(AudioManager.STREAM_ALARM) * Alarmlar.duzey(ctx) / it.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1) }

    fun denetle(ctx: Context): List<Madde> {
        val l = ArrayList<Madde>(); val acik = Alarmlar.liste(ctx).filter { it.acik }
        fun ekle(ne: Is, tamam: Boolean?, iyi: String, kotu: String, aciklama: String, kotuDurum: Durum = Durum.EKSIK) {
            l += when (tamam) { true -> Madde(ne, Durum.TAMAM, iyi); false -> Madde(ne, kotuDurum, kotu, aciklama); null -> Madde(ne, Durum.BILINMIYOR, kotu, aciklama) } }
        val ezan = acik.count { it.grup == Alarmlar.EZAN }
        ekle(Is.ALARM, ezan > 0, "$ezan ezan açık", "Açık ezan yok", "İstediğiniz vakitlerin ezanını açın.")
        if (Alarmlar.sus(ctx) > System.currentTimeMillis()) l += Madde(Is.SUS, Durum.EKSIK, "Alarmlar susturulmuş", "Susturma kalkana kadar ezan okunmaz.")
        ekle(Is.BILDIRIM, bildirimAcik(ctx), "Bildirimler açık", "Bildirim izni eksik", "Ezan bildirimi ve Durdur düğmesi ekrana gelmez.")
        ekle(Is.TAM_SAAT, Build.VERSION.SDK_INT < 31 || (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms(), "Tam saatinde çalma izni açık", "Tam saatinde çalma izni eksik", "Ezan dakikalarca gecikebilir.")
        if (Alarmlar.ayar(ctx, "tamEkran", true)) ekle(Is.TAM_EKRAN, tamEkranIzni(ctx), "Kilit ekranında ezan sayfası açık", "Kilit ekranında ezan sayfası kapalı", "Ezan okunur, ama sayfa kendiliğinden açılmaz.")
        ekle(Is.PIL, pilSerbest(ctx), "Pil kısıtlaması yok", "Pil kısıtlaması var", "Telefon uygulamayı uyutup ezanı geciktirebilir.")
        if (Build.VERSION.SDK_INT >= 28 && ctx.getSystemService(ActivityManager::class.java).isBackgroundRestricted) l += Madde(Is.ARKA_PLAN, Durum.EKSIK, "Arka planda çalışması yasaklanmış", "Uygulama ayarlarında Pil bölümünden kısıtlamayı kaldırın.")
        val y = yuzde(ctx)
        // Tam sessizlikte telefon alarm sesini 0 bildirir; asıl neden aşağıda söylenir
        if (!tamSessiz(ctx)) ekle(Is.SES, y >= 40, "Alarm sesi yeterli (%$y)", if (y == 0) "Alarm sesi kapalı" else "Alarm sesi kısık (%$y)", "Dokununca telefonun alarm sesi yükselir.", if (y == 0) Durum.EKSIK else Durum.UYARI)
        if (ses(ctx).ringerMode != AudioManager.RINGER_MODE_NORMAL) { val n = acik.count { it.ses != "sessiz" && !it.sessizde }
            if (n > 0) l += Madde(Is.SESSIZ, Durum.UYARI, "Telefon sessizde", "$n alarm ses çıkarmaz. Dokununca sessizde de çalacak biçimde ayarlanır.") }
        if (tamSessiz(ctx)) l += Madde(Is.RAHATSIZ, Durum.EKSIK, "Rahatsız etmeyin: tam sessizlik", "Bu kipte telefon alarmları da susturur.")
        if (Degistirici.xiaomi) {
            ekle(Is.XIAOMI_BASLAT, KilitParallax.otoBaslatIzni(ctx), "Xiaomi: otomatik başlatma açık", "Xiaomi: otomatik başlatma", "Kapalıysa telefon yeniden açılınca ya da uygulama temizlenince ezan çalmayabilir.")
            if (Alarmlar.ayar(ctx, "tamEkran", true)) ekle(Is.XIAOMI_KILIT, KilitParallax.xiaomiIzin(ctx), "Xiaomi: kilit ekranı izinleri açık", "Xiaomi: kilit ekranı izinleri", "\"Kilit ekranında görüntüle\" ve \"Arka planda çalışırken yeni pencereler açın\" izinlerini açın.")
        }
        return l
    }
    fun eksikSayisi(l: List<Madde>) = l.count { it.durum == Durum.EKSIK }

    // ---------- Son çalışlar ----------
    /** Çalış sonucu. [KACTI]: vakti geçtiği halde telefon uygulamayı uyandırmadı (ya da telefon kapalıydı). */
    enum class Sonuc(val yazi: String) { BILDIRIM("yalnız bildirim"), CALDI("çaldı"), YEDEK("ses dosyası açılamadı, yedek ses çaldı"), SESSIZ("telefon sessizde olduğu için ses çıkmadı"),
        KISIK("alarm sesi kapalı olduğu için duyulmadı"), ENGEL("telefon sesi engelledi, yalnız bildirim geldi"), GORUSME("görüşme sırasında, yalnız titreşim"), KACTI("çalmadı: telefon kapalıydı ya da uygulama durdurulmuştu") }
    /** [an] çalması gereken, [gercek] uygulamanın uyandığı an. */
    class Kayit(val an: Long, val gercek: Long, val sonuc: Sonuc, val ad: String) { val gecDk get() = ((gercek - an) / 60_000L).toInt() }
    private const val SAKLA = 10
    private fun p(ctx: Context) = ctx.getSharedPreferences("ezanKayit", Context.MODE_PRIVATE)
    @Synchronized fun kayitlar(ctx: Context): List<Kayit> = p(ctx).getString("l", "")!!.lines().mapNotNull { s -> val a = s.split('|', limit = 4)
        runCatching { Kayit(a[0].toLong(), a[1].toLong(), Sonuc.valueOf(a[2]), a[3]) }.getOrNull() }
    private fun yaz(ctx: Context, l: List<Kayit>) { p(ctx).edit().putString("l", l.take(SAKLA).joinToString("\n") { "${it.an}|${it.gercek}|${it.sonuc}|${it.ad.replace('\n', ' ')}" }).commit() }
    @Synchronized fun kaydet(ctx: Context, a: Alarm, an: Long, s: Sonuc) { runCatching { yaz(ctx, listOf(Kayit(an, System.currentTimeMillis(), s, a.ad)) + kayitlar(ctx)) } }
    /** Son kaydın sonucunu kesinleştirir: ses gerçekten başladı mı? */
    @Synchronized fun sonuc(ctx: Context, an: Long, s: Sonuc) { runCatching { yaz(ctx, kayitlar(ctx).let { l -> val i = l.indexOfFirst { it.an == an }; l.mapIndexed { j, k -> if (j == i) Kayit(k.an, k.gercek, s, k.ad) else k } }) } }
    /** Ses başladığı andaki duyulurluk. */
    fun duyulur(ctx: Context): Sonuc? = when { tamSessiz(ctx) -> Sonuc.ENGEL; yuzde(ctx) == 0 -> Sonuc.KISIK; else -> null }
}
