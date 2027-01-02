package com.bizozdenkiz.kilit

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.hardware.*
import android.media.*
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import android.view.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.Calendar

/**
 * Bir hatırlatma. [vakit] 0-5 namaz vakti (Vakit.ADLAR), 6-8 kerahat başlangıcı (güneş doğarken, öğleden önce, batarken), 9 sabah kerahatinin sonu.
 * [fark] vakte göre dakika (eksi: önce). [gunler] bit 0 = pazartesi … bit 6 = pazar.
 */
data class Alarm(val id: String, val grup: Int, val ad: String, val vakit: Int, val fark: Int, val gunler: Int, val ses: String, val acik: Boolean,
                 val ramazan: Boolean = false, val sessizde: Boolean = true) {
    fun json(): JSONObject = JSONObject().put("id", id).put("grup", grup).put("ad", ad).put("vakit", vakit).put("fark", fark).put("gunler", gunler).put("ses", ses).put("acik", acik).put("ramazan", ramazan).put("sessizde", sessizde)
    val silinir get() = grup == Alarmlar.DIGER
    companion object {
        fun oku(o: JSONObject) = Alarm(o.getString("id"), o.getInt("grup"), o.getString("ad"), o.getInt("vakit"), o.getInt("fark"), o.getInt("gunler"), o.getString("ses"), o.getBoolean("acik"), o.optBoolean("ramazan"), o.optBoolean("sessizde", true))
    }
}

/** Alarm sesleri: hazır sesler assets/ses içindedir (.github/ses_uret.py), "dosya:" ile başlayanlar kullanıcının telefonundan kopyalanır. */
object Sesler {
    class Ses(val id: String, val ad: String, val alt: String, val simge: String)
    val EZAN = listOf(Ses("kalkan", "Kalkan ezanı", "Kaş, Antalya · 2022 · 4-5 dk", "🕌"), Ses("patara", "Patara ezanı", "Kaş, Antalya · 1992 · 3-4 dk", "🕌"),
        Ses("tekbir", "Yalnız tekbir", "Kalkan ezanının başı · 21 sn", "🕌"), Ses("sala", "Patara salası", "Sabah ezanından önce okunan bölüm · 3 dk", "🕋"))
    val BILDIRIM = listOf(Ses("sessiz", "Sessiz", "Yalnız bildirim ve titreşim", "🔇"), Ses("bip", "Bip", "", "🔈"), Ses("bip2", "Bip 2", "", "🔈"), Ses("uzunbip", "Uzun bip", "", "🔊"),
        Ses("telefon", "Klasik telefon", "", "🎵"), Ses("masasaati", "Masa saati", "", "🎵"), Ses("can", "Çan", "", "🎵"), Ses("huzur", "Huzur", "Sakin ezgi", "🎵"))
    const val KAYNAK = "Kalkan ezanı: Piotrek Zyla, radio aporee (archive.org), kamu malı işaretli.\nPatara ezanı ve salası: sazman (freesound.org), CC BY 4.0; kesildi, gürültüsü azaltıldı.\nİki ezan da sabah ezanı kaydıdır; öteki vakitlerde \"es-salâtü hayrun mine'n-nevm\" bölümü çıkarılmış hâli okunur. Bip, zil ve ezgiler bu uygulama için üretildi."
    private fun klasor(ctx: Context) = File(ctx.filesDir, "ses").apply { mkdirs() }
    fun dosyalar(ctx: Context) = klasor(ctx).listFiles().orEmpty().filter { it.length() > 0 && !it.name.endsWith(".yeni") }.sortedBy { it.name.lowercase() }.map { Ses("dosya:" + it.name, it.name.substringBeforeLast('.'), "Telefonunuzdan", "📁") }
    fun bul(ctx: Context, id: String): Ses = (EZAN + BILDIRIM + dosyalar(ctx)).firstOrNull { it.id == id } ?: BILDIRIM[1]
    fun dosyaEkle(ctx: Context, u: Uri): String? = runCatching {
        val ad = ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Ses"
        val g = File(klasor(ctx), "gelen.yeni")
        ctx.contentResolver.openInputStream(u)!!.use { i -> g.outputStream().use { o -> i.copyTo(o) } }
        // Çalınamayan dosya listeye girmez
        val olur = runCatching { val m = MediaPlayer(); try { m.setDataSource(g.path); m.prepare(); m.duration != 0 } finally { m.release() } }.getOrDefault(false)
        if (!olur) { g.delete(); return null }
        val temiz = ad.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { "Ses" }
        val h = File(klasor(ctx), temiz); g.renameTo(h); "dosya:" + h.name
    }.getOrNull()
    fun dosyaSil(ctx: Context, id: String) { File(klasor(ctx), id.removePrefix("dosya:")).delete() }
    /** [sabah]: sabah ezanına özgü bölümüyle birlikte. */
    fun kaynak(ctx: Context, m: MediaPlayer, id: String, sabah: Boolean) {
        if (id.startsWith("dosya:")) { val f = File(klasor(ctx), id.removePrefix("dosya:")); if (f.exists()) { m.setDataSource(f.path); return } }
        val ad = if (sabah && (id == "kalkan" || id == "patara")) id + "_sabah" else if ((EZAN + BILDIRIM).any { it.id == id }) id else "bip"
        ctx.assets.openFd("ses/$ad.ogg").use { m.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
    }
}

object Alarmlar {
    const val EZAN = 0; const val CIKMADAN = 1; const val KERAHAT = 2; const val DIGER = 3
    val GRUP_AD = listOf("Ezanlar", "Vakit çıkmadan hatırlatmalar", "Kerahat uyarıları", "Diğer hatırlatmalar")
    val VAKIT_AD = Vakit.ADLAR.toList() + listOf("Güneş doğarken kerahat", "Öğleden önceki kerahat", "Güneş batarken kerahat", "Sabah kerahatinin bitişi")
    const val HERGUN = 127
    const val CAL = "com.bizozdenkiz.kilit.ALARM_CAL"
    private val GUN_AD = listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz")
    private const val GEC = 5 * 60_000L // telefon bu kadar geç uyanırsa alarm yine çalar, daha eskisi atlanır

    private fun p(ctx: Context): SharedPreferences = ctx.getSharedPreferences("alarm", Context.MODE_PRIVATE)
    val VARSAYILAN = listOf(
        Alarm("e0", EZAN, "Sabah ezanı", 0, 0, HERGUN, "kalkan", false), Alarm("e2", EZAN, "Öğle ezanı", 2, 0, HERGUN, "kalkan", false), Alarm("e3", EZAN, "İkindi ezanı", 3, 0, HERGUN, "patara", false),
        Alarm("e4", EZAN, "Akşam ezanı", 4, 0, HERGUN, "kalkan", false), Alarm("e5", EZAN, "Yatsı ezanı", 5, 0, HERGUN, "patara", false),
        Alarm("c0", CIKMADAN, "Sabah namazı hatırlatması", 1, -30, HERGUN, "uzunbip", false), Alarm("c2", CIKMADAN, "Öğle namazı hatırlatması", 3, -45, HERGUN, "bip", false),
        Alarm("c3", CIKMADAN, "İkindi namazı hatırlatması", 4, -60, HERGUN, "bip", false), Alarm("c4", CIKMADAN, "Akşam namazı hatırlatması", 5, -30, HERGUN, "bip", false),
        Alarm("c5", CIKMADAN, "Yatsı namazı hatırlatması", 5, 60, HERGUN, "bip", false),
        Alarm("k0", KERAHAT, "Güneş doğarken kerahat", 6, 0, HERGUN, "bip2", false), Alarm("k3", KERAHAT, "Sabah kerahati bitti", 9, 0, HERGUN, "can", false),
        Alarm("k1", KERAHAT, "Öğleden önceki kerahat", 7, 0, HERGUN, "bip2", false), Alarm("k2", KERAHAT, "Güneş batarken kerahat", 8, -10, HERGUN, "bip2", false),
        Alarm("d0", DIGER, "Sahur vakti", 0, -90, HERGUN, "uzunbip", false, ramazan = true), Alarm("d1", DIGER, "Cuma namazı hatırlatması", 2, -30, 1 shl 4, "bip", false),
        Alarm("d2", DIGER, "Cuma salası", 2, -60, 1 shl 4, "sala", false), Alarm("d3", DIGER, "Perşembe akşamı salası", 5, -30, 1 shl 3, "sala", false))

    @Synchronized fun liste(ctx: Context): List<Alarm> = runCatching { val a = JSONArray(p(ctx).getString("liste", null) ?: return VARSAYILAN); List(a.length()) { Alarm.oku(a.getJSONObject(it)) } }.getOrDefault(VARSAYILAN)
    @Synchronized fun kaydet(ctx: Context, l: List<Alarm>) { p(ctx).edit().putString("liste", JSONArray().apply { l.forEach { put(it.json()) } }.toString()).commit(); kur(ctx) }
    fun yaz(ctx: Context, a: Alarm) { val l = liste(ctx).toMutableList(); val i = l.indexOfFirst { it.id == a.id }; if (i < 0) l += a else l[i] = a; kaydet(ctx, l) }
    fun sil(ctx: Context, id: String) = kaydet(ctx, liste(ctx).filter { it.id != id })

    // Genel ayarlar
    fun ayar(ctx: Context, ad: String, varsayilan: Boolean) = p(ctx).getBoolean(ad, varsayilan)
    fun ayarla(ctx: Context, ad: String, v: Boolean) { p(ctx).edit().putBoolean(ad, v).commit() }
    fun duzey(ctx: Context) = p(ctx).getInt("duzey", 100)
    fun duzeyAyarla(ctx: Context, v: Int) { p(ctx).edit().putInt("duzey", v.coerceIn(5, 100)).apply() }
    /** Bu ana kadar susturuldu (0: susturulmadı, Long.MAX_VALUE: elle açılana kadar). */
    fun sus(ctx: Context) = p(ctx).getLong("sus", 0L)
    fun susAyarla(ctx: Context, v: Long) { p(ctx).edit().putLong("sus", v).commit(); kur(ctx) }

    fun gunYazi(g: Int): String = when (g and HERGUN) { HERGUN -> "Her gün"; 31 -> "Hafta içi"; 96 -> "Hafta sonu"; 0 -> "Gün seçilmedi"; else -> GUN_AD.filterIndexed { i, _ -> g shr i and 1 == 1 }.joinToString(", ") }
    fun farkYazi(f: Int) = when { f < 0 -> "${-f} dk önce"; f > 0 -> "$f dk sonra"; else -> "Vaktinde" }

    private fun gece(t: LocalDate) = Calendar.getInstance().apply { clear(); set(t.year, t.monthValue - 1, t.dayOfMonth, 0, 0, 0) }
    /** Alarmın bağlı olduğu vaktin o günkü anı. */
    fun vakitAni(ctx: Context, vakit: Int, t: LocalDate): Long {
        val k = gece(t)
        val dk = if (vakit < 6) Kerahat.dk(Vakit.gun(ctx, k).v[vakit]) else Kerahat.bugun(ctx, k).let { l -> if (vakit == 9) l[0].son else l[vakit - 6].bas }
        return k.apply { set(Calendar.HOUR_OF_DAY, dk / 60); set(Calendar.MINUTE, dk % 60) }.timeInMillis
    }
    /** [a] alarmının [sonra] anından sonraki ilk çalışı; bulunamazsa null. */
    fun sonraki(ctx: Context, a: Alarm, sonra: Long): Long? {
        if (a.gunler and HERGUN == 0) return null
        val bas = java.time.Instant.ofEpochMilli(sonra).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        var t = bas.minusDays(1); var son = bas.plusDays(9)
        if (a.ramazan) { val (rb, rs) = DiniGunler.ramazan(ctx, bas.minusDays(1)) ?: return null; if (rb.isAfter(t)) t = rb; son = minOf(rs, t.plusDays(9)) }
        while (!t.isAfter(son)) {
            if (a.gunler shr (t.dayOfWeek.value - 1) and 1 == 1) { val z = vakitAni(ctx, a.vakit, t) + a.fark * 60_000L; if (z > sonra) return z }
            t = t.plusDays(1)
        }
        return null
    }

    private fun niyet(ctx: Context) = PendingIntent.getBroadcast(ctx, 21, Intent(ctx, Acilis::class.java).setAction(CAL), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    /** Sıradaki çalışı kurar. Her zaman tek alarm kuruludur; çalınca ya da vakitler/saat/ayar değişince yeniden hesaplanır. */
    @Synchronized fun kur(ctx: Context) { NamazSor.isle(ctx); runCatching {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager; val s = p(ctx); val simdi = System.currentTimeMillis()
        // Kurulu alarmın anı geldi ama henüz çalmadıysa dokunma: yeniden hesap onu atlatırdı
        val kurulu = s.getLong("an", 0L); if (kurulu in (simdi - GEC)..simdi && s.getString("calan", "") != "") { calistir(ctx); return }
        if (kurulu in 1 until simdi - GEC) kacti(ctx, kurulu, s.getString("calan", "")!!)
        val sus = sus(ctx); val bas = maxOf(simdi, sus)
        var an = Long.MAX_VALUE; val ids = ArrayList<String>()
        if (sus != Long.MAX_VALUE) liste(ctx).filter { it.acik }.forEach { a -> val z = sonraki(ctx, a, bas) ?: return@forEach; if (z < an) { an = z; ids.clear() }; if (z == an) ids += a.id }
        val tek = s.getLong("tekAn", 0L); val tekId = s.getString("tekId", "")!! // ertelenen ya da denenen tek alarm
        if (tek > simdi) { if (tek < an) { an = tek; ids.clear() }; if (tek == an) ids += "tek:$tekId" }
        if (ids.isEmpty()) { am.cancel(niyet(ctx)); s.edit().putLong("an", 0L).putString("calan", "").commit(); return }
        s.edit().putLong("an", an).putString("calan", ids.joinToString("\n")).commit()
        val ac = PendingIntent.getActivity(ctx, 22, Intent(ctx, MainActivity::class.java).putExtra("sayfa", 14), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // Çalar saat türü: telefon derin uykudayken de tam saatinde çalar (durum çubuğunda alarm simgesi görünür)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setAlarmClock(AlarmManager.AlarmClockInfo(an, ac), niyet(ctx))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, an, niyet(ctx))
    } }
    private fun kacti(ctx: Context, an: Long, ids: String) { ids.lineSequence().firstOrNull { it.isNotEmpty() }?.let { bul(ctx, it) }?.let { EzanKontrol.kaydet(ctx, it, an, EzanKontrol.Sonuc.KACTI) } }
    /** Sıradaki alarm: anı ve adı (arayüz için). */
    fun siradaki(ctx: Context): Pair<Long, Alarm>? { val s = p(ctx); val an = s.getLong("an", 0L); if (an <= System.currentTimeMillis()) return null
        return an to (bul(ctx, s.getString("calan", "")!!.lineSequence().first()) ?: return null) }
    fun bul(ctx: Context, id: String): Alarm? = id.removePrefix("tek:").let { x -> liste(ctx).firstOrNull { it.id == x } }
    fun tekKur(ctx: Context, a: Alarm, ms: Long) { p(ctx).edit().putLong("tekAn", System.currentTimeMillis() + ms).putString("tekId", a.id).commit(); kur(ctx) }
    /** Bekleyen deneme ya da erteleme: anı ve alarmı. */
    fun tekBekleyen(ctx: Context): Pair<Long, Alarm>? { val an = p(ctx).getLong("tekAn", 0L); if (an <= System.currentTimeMillis()) return null; return an to (bul(ctx, p(ctx).getString("tekId", "")!!) ?: return null) }
    fun tekSil(ctx: Context) { p(ctx).edit().remove("tekAn").remove("tekId").commit(); kur(ctx) }

    /** Kurulu alarmın anı gelince: önce ezan, yoksa ilk hatırlatma sesle; aynı andaki ötekiler yalnız bildirimle gelir. */
    @Synchronized fun calistir(ctx: Context) {
        val s = p(ctx); val an = s.getLong("an", 0L); val simdi = System.currentTimeMillis()
        val ids = s.getString("calan", "")!!.split('\n').filter { it.isNotEmpty() }
        if (ids.isEmpty() || an > simdi + 1500) { if (ids.isEmpty()) kur(ctx); return }
        s.edit().putString("calan", "").apply { if (ids.any { it.startsWith("tek:") }) remove("tekAn").remove("tekId") }.commit()
        if (simdi - an <= GEC) {
            val l = ids.mapNotNull { id -> bul(ctx, id)?.let { it to id.startsWith("tek:") } }.sortedBy { (a, _) -> if (a.ses == "sessiz") 9 else a.grup }
            l.forEachIndexed { i, (a, _) -> if (i == 0) { EzanKontrol.kaydet(ctx, a, an, EzanKontrol.Sonuc.BILDIRIM); Calar.basla(ctx, a, an) } else Calar.bildir(ctx, a, an, 40 + i) }
        } else kacti(ctx, an, ids.joinToString("\n"))
        kur(ctx)
    }

    private fun saat(ms: Long) = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(ms))
    /** Bildirimin başlığı ve açıklaması. */
    fun metin(ctx: Context, a: Alarm, simdi: Long): Pair<String, String> {
        val t = java.time.Instant.ofEpochMilli(simdi).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        // Vaktin bugünkü anı; gece yarısını aşan farklarda en yakın gün
        val v = listOf(-1L, 0L, 1L).map { vakitAni(ctx, a.vakit, t.plusDays(it)) }.minByOrNull { kotlin.math.abs(it + a.fark * 60_000L - simdi) }!!
        val dk = Math.round((v - simdi) / 60_000.0).toInt(); val s = saat(v); val yer = Vakit.yerAdi(ctx)
        val vAd = VAKIT_AD[a.vakit]
        val durum = when {
            a.vakit == 9 -> if (dk > 0) "Sabah kerahatinin bitmesine $dk dk var ($s)" else "Güneş yeterince yükseldi, kuşluk ve kaza namazı kılınabilir ($s)"
            a.vakit == 8 -> (if (dk > 0) "$dk dk sonra başlıyor ($s)" else "Başladı ($s)") + ". Yalnız bugünün ikindi farzı kılınabilir; kılmadıysanız geciktirmeyin."
            a.vakit >= 6 -> (if (dk > 0) "$dk dk sonra başlıyor ($s)" else "Başladı ($s)") + ". Bitene kadar namaz kılınmaz."
            dk > 0 && a.vakit == 1 -> "Güneşin doğmasına $dk dk var ($s)"
            dk > 0 -> "$vAd vaktine $dk dk var ($s)"
            dk < 0 -> "$vAd vakti gireli ${-dk} dk oldu ($s)"
            a.vakit == 1 -> "Güneş doğdu ($s)"
            else -> "$vAd vakti girdi ($s)"
        }
        return a.ad to "$durum · $yer"
    }
}

/** Alarmı çalan ön plan servisi: ses bildirimin değil uygulamanın kendi çalarından gelir, bu yüzden ezan yarıda kesilmez. */
class Calar : Service() {
    private var m: MediaPlayer? = null
    private var odak: AudioFocusRequest? = null
    private var sm: SensorManager? = null
    private val h = Handler(Looper.getMainLooper())
    private var a: Alarm? = null
    private var no = 0
    /** Telefon yüzüstü çevrilince susar: önce ekranı yukarı bakıyor olmalı. */
    private val cevirme = object : SensorEventListener {
        private var yukari = false
        override fun onAccuracyChanged(s: Sensor?, i: Int) {}
        override fun onSensorChanged(e: SensorEvent) { val z = e.values[2]; if (z > 3f) yukari = true; if (yukari && z < -8f) { yukari = false; bitir() } }
    }
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, sid: Int): Int {
        when (i?.action) {
            DUR -> { bitir(); return START_NOT_STICKY }
            ERTELE -> { a?.let { x -> Alarmlar.tekKur(this, x, 5 * 60_000L); Toast.makeText(this, "5 dakika sonra yeniden hatırlatılacak", Toast.LENGTH_SHORT).show() }; temizle(); kaldir(true); return START_NOT_STICKY }
        }
        val y = i?.getStringExtra("id")?.let { Alarmlar.bul(this, it) }
        val an = i?.getLongExtra("an", 0L) ?: 0L
        temizle(); a = y; no = BILDIRIM
        val n = if (y != null) bildirim(this, y, an, true) else Notification.Builder(this, KANAL).setSmallIcon(R.drawable.ic_ezan).build()
        val oldu = runCatching { if (Build.VERSION.SDK_INT >= 29) startForeground(no, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(no, n) }.isSuccess
        if (y == null) { kaldir(true); return START_NOT_STICKY }
        if (!oldu) { EzanKontrol.sonuc(this, an, EzanKontrol.Sonuc.ENGEL); bildir(this, y, an, no); stopSelf(); return START_NOT_STICKY }
        calan = y; titret(this)
        // Cevaplanmamış bir soru sayfası kilidin üstünde duruyorsa tam ekran bildirimi öne geçemeyebilir: ezan sayfası doğrudan açılır
        if (y.grup == Alarmlar.EZAN && Alarmlar.ayar(this, "tamEkran", true) && VakitEkrani.acik && NamazSor.kilitte(this)) runCatching { startActivity(ezanSayfasi(this, y, an)) }
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val gorusme = am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION || am.mode == AudioManager.MODE_RINGTONE
        val sessiz = am.ringerMode != AudioManager.RINGER_MODE_NORMAL && !y.sessizde
        if (gorusme || sessiz) { EzanKontrol.sonuc(this, an, if (gorusme) EzanKontrol.Sonuc.GORUSME else EzanKontrol.Sonuc.SESSIZ)
            h.postDelayed({ bitir() }, 4000); return START_NOT_STICKY }
        val oz = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        if (Build.VERSION.SDK_INT >= 26) { odak = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(oz)
            .setOnAudioFocusChangeListener({ d -> if (d == AudioManager.AUDIOFOCUS_LOSS || d == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) bitir() }, h).build(); am.requestAudioFocus(odak!!) }
        fun cal(ses: String) { val mp = MediaPlayer(); m = mp
            mp.setAudioAttributes(oz); mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK); Sesler.kaynak(this, mp, ses, y.vakit <= 1)
            val d = Alarmlar.duzey(this) / 100f; mp.setVolume(d * d, d * d); mp.setOnCompletionListener { bitir() }; mp.setOnErrorListener { _, _, _ -> bitir(); true }
            mp.prepare(); mp.start() }
        // Kullanıcının dosyası bozulduysa sessiz kalmak yerine bip çalar
        runCatching { cal(y.ses); EzanKontrol.sonuc(this, an, EzanKontrol.duyulur(this) ?: EzanKontrol.Sonuc.CALDI) }.onFailure { runCatching { m?.release() }; m = null
            runCatching { cal("uzunbip"); EzanKontrol.sonuc(this, an, EzanKontrol.duyulur(this) ?: EzanKontrol.Sonuc.YEDEK) }.onFailure { bitir() } }
        if (Alarmlar.ayar(this, "cevir", true)) { sm = getSystemService(SENSOR_SERVICE) as? SensorManager; sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm?.registerListener(cevirme, it, SensorManager.SENSOR_DELAY_NORMAL) } }
        return START_NOT_STICKY
    }
    private fun temizle() {
        h.removeCallbacksAndMessages(null); runCatching { sm?.unregisterListener(cevirme) }; sm = null
        runCatching { m?.setOnCompletionListener(null); m?.stop() }; runCatching { m?.release() }; m = null
        if (Build.VERSION.SDK_INT >= 26) odak?.let { runCatching { (getSystemService(AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(it) } }; odak = null
    }
    /** Ses biter ya da durdurulur: bildirim düğmesiz olarak kalır, kullanıcı kaydırıp siler. */
    private fun bitir() { val x = a; temizle(); kaldir(x == null); if (x != null) bildir(this, x, System.currentTimeMillis(), BILDIRIM, true) }
    private fun kaldir(sil: Boolean) { calan = null; sendBroadcast(Intent(BITTI).setPackage(packageName))
        if (Build.VERSION.SDK_INT >= 24) stopForeground(if (sil) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH); a = null; stopSelf() }
    override fun onDestroy() { temizle(); calan = null; super.onDestroy() }

    companion object {
        const val DUR = "dur"; const val ERTELE = "ertele"; const val BITTI = "com.bizozdenkiz.kilit.CALAR_BITTI"
        private const val BILDIRIM = 40; private const val KANAL = "vakit"; private const val KALIR = 30 * 60_000L
        @Volatile var calan: Alarm? = null
        fun kanal(ctx: Context) { val nm = ctx.getSystemService(NotificationManager::class.java)
            // Sesi ve titreşimi servis verir; kanal yalnız ekrana düşen bildirimi gösterir
            nm.createNotificationChannel(NotificationChannel(KANAL, "Ezan ve hatırlatmalar", NotificationManager.IMPORTANCE_HIGH).apply { description = "Vakit girince ekrana gelen bildirim"; setSound(null, null); enableVibration(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC }) }
        private fun titret(ctx: Context) { runCatching { if (Alarmlar.ayar(ctx, "titre", true)) { @Suppress("DEPRECATION") val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 350, 200, 350), -1), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()) } } }
        private fun ezanSayfasi(ctx: Context, a: Alarm, an: Long) = Intent(ctx, EzanEkrani::class.java).putExtra("id", a.id).putExtra("an", an).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        fun komut(ctx: Context, k: String): PendingIntent = PendingIntent.getService(ctx, k.hashCode(), Intent(ctx, Calar::class.java).setAction(k), PendingIntent.FLAG_IMMUTABLE)
        private fun bildirim(ctx: Context, a: Alarm, an: Long, calar: Boolean): Notification {
            kanal(ctx); val (b, y) = Alarmlar.metin(ctx, a, an)
            val ac = PendingIntent.getActivity(ctx, 23, Intent(ctx, MainActivity::class.java).putExtra("sayfa", 4), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            return Notification.Builder(ctx, KANAL).setSmallIcon(R.drawable.ic_ezan).setColor(0xFF1F6B4F.toInt()).setContentTitle(b).setContentText(y).setStyle(Notification.BigTextStyle().bigText(y))
                .setContentIntent(ac).setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC).setWhen(an).setShowWhen(true).setOnlyAlertOnce(!calar).setAutoCancel(!calar).apply {
                    if (!calar) setTimeoutAfter(KALIR) // okunup biten bildirim ekranın üstünde birikmesin
                    if (calar) { setOngoing(true); if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                        addAction(Notification.Action.Builder(null, "Durdur", komut(ctx, DUR)).build()); addAction(Notification.Action.Builder(null, "5 dk ertele", komut(ctx, ERTELE)).build())
                        if (a.grup == Alarmlar.EZAN && Alarmlar.ayar(ctx, "tamEkran", true)) setFullScreenIntent(PendingIntent.getActivity(ctx, 24, ezanSayfasi(ctx, a, an), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT), true) }
                }.build() }
        fun bildir(ctx: Context, a: Alarm, an: Long, no: Int, sakin: Boolean = false) { runCatching { ctx.getSystemService(NotificationManager::class.java).notify(no, bildirim(ctx, a, an, false)); if (!sakin && no == BILDIRIM) titret(ctx) } }
        fun basla(ctx: Context, a: Alarm, an: Long) {
            if (a.ses == "sessiz") { bildir(ctx, a, an, BILDIRIM); return }
            runCatching { ctx.startForegroundService(Intent(ctx, Calar::class.java).putExtra("id", a.id).putExtra("an", an)) }.onFailure { EzanKontrol.sonuc(ctx, an, EzanKontrol.Sonuc.ENGEL); bildir(ctx, a, an, BILDIRIM) }
        }
        fun durdur(ctx: Context) { if (calan != null) runCatching { ctx.startService(Intent(ctx, Calar::class.java).setAction(DUR)) } }
    }
}

/** Ezan okunurken kilit ekranının üstünde açılan sayfa. Ses bitince kendiliğinden kapanır; önceki namazın sorusu cevapsızsa cevap için açık kalır. */
class EzanEkrani : AppCompatActivity() {
    private var soruVar = false
    private val bitti = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { if (isFinishing) return; if (soruVar) ciz(intent) else if (!cevaplandi) finish() } }
    private var cevaplandi = false
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); VakitEkrani.kilitUstu(this)
        androidx.core.content.ContextCompat.registerReceiver(this, bitti, IntentFilter(Calar.BITTI), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        ciz(intent)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); ciz(i) }
    private fun ciz(i: Intent) {
        val a = i.getStringExtra("id")?.let { Alarmlar.bul(this, it) } ?: return finish()
        val an = i.getLongExtra("an", System.currentTimeMillis()); val (_, acik) = Alarmlar.metin(this, a, an)
        val caliyor = Calar.calan != null; val s = NamazSor.onceki(this, an); soruVar = s != null; cevaplandi = false
        sendBroadcast(Intent(NamazSor.KAPAT).setPackage(packageName).putExtra("i", NamazSor.HEPSI)) // eski soru sayfası bunun altında kalmasın
        // Ezan bitince ekran açık tutulmaz
        if (caliyor) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        fun gonder(kom: String) = runCatching { startService(Intent(this, Calar::class.java).setAction(kom)) }
        // Vaktinde okunan ezanda o günün resmî vakti, öne ya da sonraya alınmış ezanda çalış saati büyük yazılır
        val v = a.vakit.coerceIn(0, 5); val vaktinde = a.vakit < 6 && a.fark == 0
        val saat = if (vaktinde) Vakit.gun(this, java.util.Calendar.getInstance().apply { timeInMillis = an }).v[v] else java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(an))
        val aciklama = acik.substringBeforeLast(" · ").let { if (vaktinde) it.replace(" ($saat)", "") else it }
        VakitEkrani.kur(this, v, if (vaktinde) VakitEkrani.BASLIK[v] else a.ad, saat, aciklama, an,
            // Durdur yalnız sesi keser: soru varsa sayfa cevap için kalır ([bitti])
            if (caliyor) listOf(VakitEkrani.Dugme("Durdur", s == null) { gonder(Calar.DUR); if (!soruVar) finish() }, VakitEkrani.Dugme("5 dk ertele", false) { gonder(Calar.ERTELE); finish() })
            else listOf(VakitEkrani.Dugme(if (s == null) "Tamam" else "Kapat", s == null) { finish() }),
            if (caliyor && Alarmlar.ayar(this, "cevir", true)) "Telefonu yüzüstü çevirince de susar" else null,
            s?.let { q -> VakitEkrani.Soru(NamazSor.metin(this, q).first, NamazSor.dugmeler(this, q), { c -> soruVar = false; NamazSor.cevap(applicationContext, q, c, false) }) {
                if (Calar.calan == null) { cevaplandi = true; window.decorView.postDelayed({ if (cevaplandi) finish() }, 1600) } } })
    }
    /** Ses tuşları ezanı susturur. */
    override fun onKeyDown(kod: Int, e: KeyEvent?): Boolean { if (Calar.calan != null && (kod == KeyEvent.KEYCODE_VOLUME_DOWN || kod == KeyEvent.KEYCODE_VOLUME_UP)) { Calar.durdur(this); if (!soruVar) finish(); return true }; return super.onKeyDown(kod, e) }
    override fun onDestroy() { runCatching { unregisterReceiver(bitti) }; super.onDestroy() }
}
