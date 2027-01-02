package com.bizozdenkiz.kilit

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.dreams.DreamService
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import android.widget.ImageView
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.ViewOutlineProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.work.*
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.abs
import kotlin.math.sqrt
import android.content.ComponentName
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions

data class Gorsel(val id: String, val ad: String, val uri: String?, val sahne: Int, var acik: Boolean = true)
data class Soz(val id: String, val metin: String, val kisi: String, val kaynak: String, val durum: String, var acik: Boolean = true, val kategori: String = "")

/** Ayarlar ve listeler SharedPreferences içinde JSON olarak tutulur. */
class Store(private val ctx: Context) {
    init { Yazi.uygulama = ctx.applicationContext ?: ctx }
    private val p = ctx.getSharedPreferences("kilit", Context.MODE_PRIVATE)

    init { // v0.2: hazır sahne fotoğraflarını eski listeye ekle
        // Şablon temaları geldi: eski (şablonsuz) uygulama teması kayıtlıysa bir kez Sedef Bahçesi'ne geçilir; sonra kullanıcının seçimi korunur
        if (!p.getBoolean("sablonGecis", false)) p.edit().putBoolean("sablonGecis", true).apply { if (p.getInt("ui", 5) < 5) putInt("ui", 5) }.apply()
        // Cumhuriyet teması kaldırıldı: seçiliyse Sedef Bahçesi'ne geçilir, temayla gelen kilit kartının yerine kullanıcının önceki kartı döner
        if (p.getInt("ui", 5) == UiTemalar.KALDIRILAN) { p.edit().putInt("ui", 5).apply(); VakitKart.oncekineDon(ctx, VakitKart.TAKVIM) }
        // Ayet mealleri kaynaktaki (Diyanet İşleri, tanzil.net) metinle birebir: kayıtlı listedeki hazır ayetlerin metni yenilenir
        if (p.getInt("ayetMetin", 0) < 1) {
            p.getString("sozler", null)?.let { js -> runCatching {
                val hazir = hazirSozler(ctx).associateBy { it.id }; val a = JSONArray(js)
                for (i in 0 until a.length()) { val o = a.getJSONObject(i); val h = hazir[o.getString("id")] ?: continue
                    if (h.kategori == "Ayet" && o.optString("kaynak") == h.kaynak) o.put("metin", h.metin) }
                p.edit().putString("sozler", a.toString()).apply() } }
            p.edit().putInt("ayetMetin", 1).apply()
        }
        if (p.getInt("surum", 1) < 2) {
            val eski = p.getString("gorseller", null)
            if (eski != null) {
                val a = JSONArray(eski); val yeni = JSONArray()
                FOTOGRAFLAR.forEachIndexed { i, f -> yeni.put(JSONObject().put("id", "f$i").put("ad", f.second).put("uri", "asset:sahneler/${f.first}").put("sahne", -1).put("acik", true)) }
                for (i in 0 until a.length()) yeni.put(a.getJSONObject(i))
                p.edit().putString("gorseller", yeni.toString()).putInt("gi", 0).apply()
            }
            if (!p.contains("saat")) p.edit().putInt("saat", SAAT_DIJITAL).apply()
            p.edit().putInt("surum", 2).apply()
        }
        // Sürekli bildirim istemeyenler için saat servisi artık kendiliğinden açılmaz; eski sürümde açık kalmışsa bir kez kapatılır
        if (!p.getBoolean("servisKapandi", false)) p.edit().putBoolean("servisKapandi", true).remove("saatServisi").apply()
        if (p.getInt("surum", 1) < 3) { // v0.3: büyük söz havuzu (assets/sozler.tsv)
            val eskiS = p.getString("sozler", null)
            if (eskiS != null) {
                val a = JSONArray(eskiS); val yeni = JSONArray(); val mevcut = HashSet<String>()
                for (i in 0 until a.length()) { val o = a.getJSONObject(i); if (o.getString("id").startsWith("q")) continue; yeni.put(o); mevcut.add(o.getString("metin")) }
                hazirSozler(ctx).forEach { s -> if (s.metin !in mevcut) yeni.put(sozJson(s)) }
                p.edit().putString("sozler", yeni.toString()).putInt("si", -1).apply()
            }
            p.edit().putInt("surum", 3).apply()
        }
        senkron()
    }

    /** APK ile gelen yeni görselleri (fotoğraflar) kayıtlı listenin başına bir kez ekler. */
    private fun senkron() {
        // Saati üstte olan eski sahneler telefonun kilit saatiyle çakışır: bir kez kapatılır (elle açılabilir).
        if (!p.getBoolean("kilitSaatiGoc", false)) p.edit().putBoolean("kilitSaati", true).putBoolean("kilitSaatiGoc", true).apply() // eski sürümde kapalı kalmış olabilir
        if (!p.getBoolean("ustSaatliKapali", false)) {
            p.getString("gorseller", null)?.let { s -> val a = JSONArray(s); for (i in 0 until a.length()) a.getJSONObject(i).let { o -> if (o.getString("id").startsWith("nyeni")) o.put("acik", false) }; p.edit().putString("gorseller", a.toString()).apply() }
            p.edit().putBoolean("ustSaatliKapali", true).apply()
        }
        // APK dan kaldırılan hazır görseller kayıtlı listeden de silinir.
        // Kural: "asset:" ile başlayan ama artık APK'da olmayan her hazır görsel listeden çıkar; kullanıcının eklediği görseller dokunulmaz.
        // Her açılışta denetlenir (eski sürümde yalnız bir kez yapılıyordu; sonradan kaldırılan fotoğraflar listede desen olarak kalıyordu).
        p.getString("gorseller", null)?.let { s ->
            val mevcut = yeniGorseller(ctx).map { it.uri }.toHashSet()
            val a = JSONArray(s); val kalan = JSONArray()
            for (i in 0 until a.length()) { val o = a.getJSONObject(i); val u = o.optString("uri"); if (!u.startsWith("asset:") || u in mevcut) kalan.put(o) }
            if (kalan.length() != a.length()) p.edit().putString("gorseller", kalan.toString()).putInt("gi", -1).apply()
        }
        p.edit().putInt("varlikSurum", VARLIK_SURUM).apply()
        val eski = p.getString("gorseller", null) ?: return
        val gorulen = p.getStringSet("gorulen", emptySet()) ?: emptySet()
        val hazir = yeniGorseller(ctx).filter { it.id !in gorulen }
        if (hazir.isEmpty()) return
        val a = JSONArray(eski); val ids = HashSet<String>()
        for (i in 0 until a.length()) ids.add(a.getJSONObject(i).getString("id"))
        val yeni = JSONArray()
        hazir.filter { it.id !in ids }.forEach { g -> yeni.put(JSONObject().put("id", g.id).put("ad", g.ad).put("uri", g.uri).put("sahne", -1).put("acik", g.acik)) }
        for (i in 0 until a.length()) yeni.put(a.getJSONObject(i))
        p.edit().putString("gorseller", yeni.toString()).putStringSet("gorulen", gorulen + hazir.map { it.id }).apply()
    }

    var aralikDk: Int get() = p.getInt("aralik", 60); set(v) = p.edit().putInt("aralik", v).apply()
    var sonDegisim: Long get() = p.getLong("sonDegisim", 0L); set(v) = p.edit().putLong("sonDegisim", v).apply()
    var gorselRastgele: Boolean get() = p.getBoolean("gRnd", true); set(v) = p.edit().putBoolean("gRnd", v).apply()
    var sozRastgele: Boolean get() = p.getBoolean("sRnd", true); set(v) = p.edit().putBoolean("sRnd", v).apply()
    var yalnizDogrulanmis: Boolean get() = p.getBoolean("dogru", false); set(v) = p.edit().putBoolean("dogru", v).apply()
    var kaynakGoster: Boolean get() = p.getBoolean("kaynak", true); set(v) = p.edit().putBoolean("kaynak", v).apply()
    var saatStili: Int get() = p.getInt("saat", SAAT_DIJITAL); set(v) = p.edit().putInt("saat", v).apply()
    var hedef: Int get() = p.getInt("hedef", HEDEF_KILIT); set(v) = p.edit().putInt("hedef", v).apply()
    var tema: Int get() = p.getInt("tema", 0); set(v) = p.edit().putInt("tema", v).apply()
    var uiTema: Int get() = p.getInt("ui", 5); set(v) = p.edit().putInt("ui", v).apply()
    var aktif: Boolean get() = p.getBoolean("aktif", true); set(v) = p.edit().putBoolean("aktif", v).apply()
    var gIndex: Int get() = p.getInt("gi", -1); set(v) = p.edit().putInt("gi", v).apply()
    var sIndex: Int get() = p.getInt("si", -1); set(v) = p.edit().putInt("si", v).apply()
    var sahneSaati: Boolean get() = p.getBoolean("sahneSaati", true); set(v) = p.edit().putBoolean("sahneSaati", v).apply()
    /** Kilit ekranında telefonun kendi saati zaten var: uygulama saati orada varsayılan olarak gizli (üst üste binmesin). */
    var kilitSaati: Boolean get() = p.getBoolean("kilitSaati", true); set(v) = p.edit().putBoolean("kilitSaati", v).apply()
    /** Telefonun kendi kilit saati nerede: 0 ortada büyük, 1 üstte küçük, 2 üst yarıda çok büyük. */
    var telSaat: Int get() = p.getInt("telSaat", 0); set(v) = p.edit().putInt("telSaat", v).apply()
    var saatBoyut: Int get() = p.getInt("saatBoyut", 2); set(v) = p.edit().putInt("saatBoyut", v).apply()
    var fotoTamEkran: Boolean get() = p.getBoolean("fotoTam", true); set(v) = p.edit().putBoolean("fotoTam", v).apply()
    /** (Eski ayar, kullanılmıyor.) */
    var ataturkSozu: Boolean get() = p.getBoolean("ataturkSozu", true); set(v) = p.edit().putBoolean("ataturkSozu", v).apply()
    /** Xiaomi düzeni: saat telefonun kendi saati, takvim yaprağı onun sağında; kartlar telefon saatiyle çakışmaz. */
    var xiaomiDuzen: Boolean get() = p.getBoolean("xiaomiDuzen", Degistirici.xiaomi); set(v) = p.edit().putBoolean("xiaomiDuzen", v).apply()
    fun ataturkMu(s: Soz) = s.kisi.contains("Atatürk") || s.kategori == "Atatürk"
    /** Görsele uygun sözü seçer: Mevcut söz uygunsa ve ilerlet=false ise korunur. */
    fun sozSec(gl: List<Gorsel>, sl: List<Soz>, ilerlet: Boolean) {
        val yalnizAta = false
        val uygun: (Soz) -> Boolean = { it.acik && (!yalnizDogrulanmis || it.durum == "v") && (!yalnizAta || ataturkMu(it)) }
        val simdiki = sl.getOrNull(sIndex)
        if (ilerlet || simdiki == null || !uygun(simdiki)) { val i = sec(sl, uygun, sozRastgele, sIndex); sIndex = if (i >= 0) i else sec(sl, { it.acik }, sozRastgele, sIndex) }
    }
    var uygulandi: Boolean get() = p.getBoolean("uygulandi", false); set(v) = p.edit().putBoolean("uygulandi", v).apply()
    /** Kilit ekranı saatini ve saat başı değişimi canlı tutan ön plan servisi (Xiaomi'de varsayılan açık). */
    var saatServisi: Boolean get() = p.getBoolean("saatServisi", false); set(v) = p.edit().putBoolean("saatServisi", v).apply()
    var parallaxGuc: Int get() = p.getInt("pGuc", 2); set(v) = p.edit().putInt("pGuc", v).apply()
    /** Parallax hareketi (telefon eğildikçe kayma). Kapalıyken sensör kullanılmaz, resim sabit durur. */
    var parallaxAcik: Boolean get() = p.getBoolean("pAcik", true); set(v) = p.edit().putBoolean("pAcik", v).apply()
    /** 3B derinlik: fotoğraftaki kişi ayrı katman olur, arka plandan farklı kayar. */
    var derinlik: Boolean get() = p.getBoolean("derinlik", true); set(v) = p.edit().putBoolean("derinlik", v).apply()

    /** Görsele özel yerleşim: [saat konumu, söz konumu (0 otomatik, 1 üst, 2 orta, 3 alt), saat stili (-1 genel ayar)]. */
    fun yerlesim(id: String): IntArray = p.getString("y_$id", null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }?.toIntArray() ?: intArrayOf(0, 0, -1)
    fun kaydetYerlesim(id: String, y: IntArray) = p.edit().putString("y_$id", y.joinToString(",")).apply()
    /** Elle düzenleme: saat grubunun merkezi (ekran oranı) ve büyüklüğü [cx, cy, ölçek]; yoksa otomatik yer. */
    fun serbest(id: String): FloatArray? = p.getString("sb_$id", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 3 }?.toFloatArray()
    fun kaydetSerbest(id: String, v: FloatArray?) = p.edit().apply { if (v == null) remove("sb_$id") else putString("sb_$id", v.joinToString(",")) }.apply()
    /** Eklenen fotoğrafta görünen alan: [yakınlık (1 = ekranı tam doldurur), odak x, odak y (0-1)]. */
    fun kirp(id: String): FloatArray? = p.getString("kr_$id", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 3 }?.toFloatArray()
    fun serbestSoz(id: String): FloatArray? = p.getString("ss_$id", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 3 }?.toFloatArray()
    fun kaydetSerbestSoz(id: String, v: FloatArray?) = p.edit().apply { if (v == null) remove("ss_$id") else putString("ss_$id", v.joinToString(",")) }.apply()
    fun kaydetKirp(id: String, v: FloatArray?) = p.edit().apply { if (v == null) remove("kr_$id") else putString("kr_$id", v.joinToString(",")) }.apply()

    fun gorseller(): MutableList<Gorsel> {
        val s = p.getString("gorseller", null) ?: return varsayilanGorseller(ctx)
        val a = JSONArray(s)
        return MutableList(a.length()) { i -> a.getJSONObject(i).let {
            Gorsel(it.getString("id"), it.getString("ad"), it.optString("uri").ifEmpty { null }, it.optInt("sahne", -1), it.getBoolean("acik")) } }
    }
    fun kaydetGorseller(l: List<Gorsel>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("id", it.id).put("ad", it.ad).put("uri", it.uri ?: "").put("sahne", it.sahne).put("acik", it.acik)) }
        p.edit().putString("gorseller", a.toString()).apply()
    }
    fun sozler(): MutableList<Soz> {
        val s = p.getString("sozler", null) ?: return hazirSozler(ctx).map { it.copy() }.toMutableList()
        val a = JSONArray(s)
        return MutableList(a.length()) { i -> a.getJSONObject(i).let {
            Soz(it.getString("id"), it.getString("metin"), it.getString("kisi"), it.optString("kaynak"), it.getString("durum"), it.getBoolean("acik"), it.optString("kategori")) } }
    }
    fun kaydetSozler(l: List<Soz>) {
        val a = JSONArray(); l.forEach { a.put(sozJson(it)) }
        p.edit().putString("sozler", a.toString()).apply()
    }
    private fun sozJson(it: Soz) = JSONObject().put("id", it.id).put("metin", it.metin).put("kisi", it.kisi).put("kaynak", it.kaynak).put("durum", it.durum).put("acik", it.acik).put("kategori", it.kategori)

    /** Sıradaki öğeyi seçer: yalnızca açık olanlar, rastgele veya sıralı. */
    fun <T> sec(liste: List<T>, acik: (T) -> Boolean, rastgele: Boolean, simdiki: Int): Int {
        val adaylar = liste.indices.filter { acik(liste[it]) }
        if (adaylar.isEmpty()) return -1
        if (!rastgele) return adaylar.firstOrNull { it > simdiki } ?: adaylar.first()
        if (adaylar.size == 1) return adaylar.first()
        var r: Int
        do { r = adaylar.random() } while (r == simdiki)
        return r
    }

    companion object {
        const val SAAT_YOK = 0; const val SAAT_DIJITAL = 1; const val SAAT_ANALOG = 2; const val SAAT_YAPRAK = 3; const val SAAT_DEV = 4
        /** Hazır görsel takımı değişince artar: eski hazır görseller kayıtlı listeden temizlenir. */
        const val VARLIK_SURUM = 2
        const val HEDEF_KILIT = 0; const val HEDEF_ANA = 1; const val HEDEF_IKISI = 2
        val SAHNE_ADLARI = listOf("Desen: Zümrüt", "Desen: Gece ve hilal", "Desen: Kum", "Desen: Çini mavisi", "Desen: Mor gece")
        /** Eski sabit saatli/takvimli sahneler kaldırıldı (v1.0 derleme 100+): liste boş. */
        val FOTOGRAFLAR = emptyList<Pair<String, String>>()

        fun varsayilanGorseller(ctx: Context) = (yeniGorseller(ctx).map { it.copy() } + FOTOGRAFLAR.mapIndexed { i, f -> Gorsel("f$i", f.second, "asset:sahneler/${f.first}", -1) } +
            SAHNE_ADLARI.mapIndexed { i, ad -> Gorsel("s$i", ad, null, i, true) }).toMutableList()

        @Volatile private var hazirOnbellek: List<Soz>? = null
        /** Hazır içerik: assets/sozler.tsv (metin, kişi, kaynak, durum v/k, kategori, varsayılan açık 1/0). Ayet, hadis, dua, Esmaül Hüsna. */
        fun hazirSozler(ctx: Context): List<Soz> = hazirOnbellek ?: runCatching {
            ctx.assets.open("sozler.tsv").bufferedReader(Charsets.UTF_8).readLines()
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .mapIndexedNotNull { i, satir -> val a = satir.split('\t'); if (a.size < 5) null else Soz("h$i", a[0], a[1], a[2], a[3], a.getOrNull(5) != "0", a[4]) }
        }.getOrElse { emptyList() }.also { hazirOnbellek = it }
    }
}

/** Hazır fotoğraflar (cami, hat, doğa): Wikimedia Commons'tan özgür lisanslı; künyeler assets/foto/kaynaklar.tsv içinde (dosya, başlık, yazar, lisans). */
object Fotolar {
    class Foto(val dosya: String, val baslik: String, val yil: String, val lisans: String) {
        /** Görselin altındaki künye: başlık · yazar · lisans (CC BY-SA gereği). */
        fun kunye() = if (lisans.isBlank()) "" else listOf(baslik, yil, lisans).filter { it.isNotBlank() }.joinToString(" · ").let { if (it.length > 70) it.take(68) + "…" else it }
    }
    @Volatile private var l: List<Foto>? = null
    fun liste(ctx: Context): List<Foto> = l ?: runCatching {
        ctx.assets.open("foto/kaynaklar.tsv").bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotBlank() && !it.startsWith("#") }
            .mapNotNull { s -> val a = s.split('\t'); if (a.size < 4) null else Foto(a[0], a[1], a[2], a[3]) }
    }.getOrElse { emptyList() }.also { l = it }
    fun bul(ctx: Context, uri: String?): Foto? = if (uri == null || !uri.startsWith("asset:foto/")) null else liste(ctx).firstOrNull { "asset:foto/${it.dosya}" == uri }
}

/** Kendi saat kadranı ve takvim yaprağı olan sahneler. Konumlar görsele oranla (0-1): assets/sahneler/yerler.tsv */
object Sahneler {
    /** fl..fb: masadaki/duvardaki boş çerçevenin iç alanı (yoksa 0); içine saatlik bir fotoğraf yerleştirilir. */
    class Yer(val ad: String, val cx: Float, val cy: Float, val r: Float, val tl: Float, val tt: Float, val tr: Float, val tb: Float,
              val fl: Float = 0f, val ft: Float = 0f, val fr: Float = 0f, val fb: Float = 0f)
    @Volatile private var m: Map<String, Yer>? = null
    fun liste(ctx: Context): Map<String, Yer> = m ?: LinkedHashMap<String, Yer>().also { h ->
        runCatching { ctx.assets.open("sahneler/yerler.tsv").bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotBlank() && !it.startsWith("#") }
            .forEach { s -> val a = s.split('\t'); if (a.size >= 9) h[a[0]] = Yer(a[1], a[2].toFloat(), a[3].toFloat(), a[4].toFloat(), a[5].toFloat(), a[6].toFloat(), a[7].toFloat(), a[8].toFloat(),
                if (a.size >= 13) a[9].toFloat() else 0f, if (a.size >= 13) a[10].toFloat() else 0f, if (a.size >= 13) a[11].toFloat() else 0f, if (a.size >= 13) a[12].toFloat() else 0f) } }
        m = h }
    fun bul(ctx: Context, uri: String?): Yer? = if (uri == null || !uri.startsWith("asset:sahneler/")) null else liste(ctx)[uri.removePrefix("asset:sahneler/")]
}

/** APK içindeki dosyayı açar. Hazır görseller derlemede WebP'ye çevrilir; adları (kayıtlı ayarlarda da) .jpg kalır, burada .webp karşılığı açılır. */
fun varlikAc(ctx: Context, ad: String): java.io.InputStream {
    if (ad.endsWith(".jpg")) try { return ctx.assets.open(ad.removeSuffix(".jpg") + ".webp") } catch (_: java.io.FileNotFoundException) {}
    return ctx.assets.open(ad)
}

@Volatile private var yeniOnbellek: List<Gorsel>? = null
/** APK ile gelen hazır görseller (fotoğraflar). */
fun yeniGorseller(ctx: Context): List<Gorsel> = yeniOnbellek ?: (Fotolar.liste(ctx).map { a -> Gorsel("a${a.dosya}", a.baslik, "asset:foto/${a.dosya}", -1) } +
    Sahneler.liste(ctx).map { (d, y) -> Gorsel("n$d", y.ad, "asset:sahneler/$d", -1, !d.startsWith("yeni")) }).also { yeniOnbellek = it }

/** Görsel + saat + söz katmanlarını tek bir bitmap'e çizer. Bütün ölçüler ekranın kısa kenarına oranlanır: her telefonda aynı oranda görünür. */
object Cizici {
    private val GUNLER = arrayOf("Pazar", "Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi")
    private val AYLAR = arrayOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")
    val TEMA_RENK = intArrayOf(0xFF0F7B5F.toInt(), 0xFF7CC4FF.toInt(), 0xFF8A5A2B.toInt(), 0xFFB8892B.toInt(), 0xFF1F6F8B.toInt())
    val TEMA_ADLARI = listOf("Zümrüt", "Gece Cam", "Sepya", "Altın", "Yumuşak Beyaz")
    val TEMA_YAZI: Array<Typeface> = arrayOf(Typeface.create("serif", Typeface.NORMAL), Typeface.create("sans-serif-thin", Typeface.NORMAL),
        Typeface.create("serif-monospace", Typeface.NORMAL), Typeface.create("sans-serif-condensed", Typeface.NORMAL), Typeface.create("sans-serif-light", Typeface.NORMAL))
    /** Her temanın önerdiği saat stili: tema seçilince bu stil gelir, sonra değiştirilebilir. */
    val TEMA_SAAT = intArrayOf(Store.SAAT_DIJITAL, Store.SAAT_DEV, Store.SAAT_YAPRAK, Store.SAAT_ANALOG, Store.SAAT_DIJITAL)
    val KONUM_AD = listOf("Otomatik (boş alana göre)", "Üst", "Orta", "Alt")

    /** Ölçü birimi: ekranın kısa kenarı (çok geniş ekranlarda yüksekliğin yarısı). */
    fun birim(w: Int, h: Int) = minOf(w.toFloat(), h * .5f)

    fun arkaPlanKucuk(ctx: Context, g: Gorsel, w: Int = 108, h: Int = 192): Bitmap {
        // Hazır görsellerin küçük resmi bir kez çizilip diske yazılır: Görseller sayfası sonraki açılışlarda bekletmez.
        val u = g.uri
        val dosya = if (u != null && u.startsWith("asset:")) java.io.File(java.io.File(ctx.cacheDir, "kucuk").apply { mkdirs() }, "${u.hashCode().toUInt()}_${w}x${h}_${runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime }.getOrDefault(0L)}.jpg") else null
        if (dosya != null && dosya.length() > 0) BitmapFactory.decodeFile(dosya.path)?.let { return it }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); arkaPlan(ctx, Canvas(b), w, h, g, onbellekle = false)
        if (dosya != null) runCatching { dosya.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) } }
        return b
    }

    /** katman: 0 = hepsi, 1 = yalnızca arka plan (parallax arka katmanı), 2 = yalnızca saat, tarih ve söz (saydam ön katman). */
    /** Xiaomi kilit ekranı: saati telefon gösterir (sol üst); takvim yaprağı onun sağında, fotoğraf ve söz altta. onizleme=true ise telefon saatinin yeri de çizilir. */
    fun xiaomiKilit(ctx: Context, w: Int, h: Int, g: Gorsel?, s: Soz?, st: Store, onizleme: Boolean, temaOver: Int = -1): Bitmap {
        val tema = if (temaOver >= 0) temaOver else st.tema
        val bmp = ciz(ctx, w, h, g, s, st, saatCiz = false, temaOver = temaOver, ibre = true, kilit = true, tamZorla = true)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, w.toFloat(), h * .38f, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h * .38f, 0x99000000.toInt(), 0, Shader.TileMode.CLAMP) })
        val k = Calendar.getInstance()
        // Telefonun kendi saati: 0 ortada büyük (takvim onun altına), 1-2 sol üstte (takvim sağ üste). Ayarlar > Telefon saatinin yeri.
        val orta = st.telSaat == 0
        if (Sahneler.bul(ctx, g?.uri) == null) {
            // Namaz vakti kartı: telefon saati ortadaysa onun altında geniş kart; sol üstteyse sağ üstte dar kart.
            if (orta) { val kw = minOf(w * .86f, h * .44f); val kh = minOf(h * .145f, kw * .4f) * VakitKart.boyKat(ctx); val kx = (w - kw) / 2f; val ky = h * .3f // HyperOS saatin altında 2 satırlık içerik yazısı (~.245-.285h) gösteriyor: kart onun altında
                saatGrubu(c, w, h, w / 2f, ky + kh / 2f) { vakitKarti(ctx, it, kx, ky, kw, kh, tema, k) } }
            else { val yh = h * .2f; val yw = minOf(w * .4f, yh * .92f); val yx = w * .94f - yw; val yy = h * .115f
                saatGrubu(c, w, h, yx + yw / 2f, yy + yh / 2f) { vakitKucuk(ctx, it, yx, yy, yw, yh, tema, k) } }
        }
        if (onizleme) {
            val cc = ogeUst.get() ?: c // parallax önizlemesinde telefon saati taslağı da sabit üst katmanda
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = h * .062f; typeface = Typeface.create("sans-serif-light", Typeface.NORMAL); setShadowLayer(h * .004f, 0f, 0f, 0x66000000) }
            val saatYazi = "%02d:%02d".format(k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE))
            if (orta) {
                p.textAlign = Paint.Align.CENTER
                p.textSize = h * .022f; cc.drawText("${GUNLER[k.get(Calendar.DAY_OF_WEEK) - 1]}, ${k.get(Calendar.DAY_OF_MONTH)} ${AYLAR[k.get(Calendar.MONTH)]}", w / 2f, h * .105f, p)
                p.textSize = h * .085f; p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); cc.drawText(saatYazi, w / 2f, h * .215f, p)
                p.textSize = h * .017f; p.alpha = 190; p.typeface = Typeface.DEFAULT; cc.drawText("telefonun saati", w / 2f, h * .075f, p)
            } else {
                cc.drawText(saatYazi, w * .065f, h * .185f, p)
                cc.drawText("${k.get(Calendar.DAY_OF_MONTH)}/${k.get(Calendar.MONTH) + 1}", w * .065f, h * .255f, p)
                p.textSize = h * .02f; p.alpha = 190; cc.drawText("telefonun saati", w * .065f, h * .29f, p)
            }
        }
        return bmp
    }

    fun ciz(ctx: Context, w: Int, h: Int, g: Gorsel?, s: Soz?, st: Store, saatCiz: Boolean = true, temaOver: Int = -1, saatOver: Int = -1, katman: Int = 0, ibre: Boolean = saatCiz, kilit: Boolean = false, tamZorla: Boolean = false): Bitmap {
        ctxT.set(ctx)
        val tema = if (temaOver >= 0) temaOver else st.tema
        val y = if (g != null) st.yerlesim(g.id) else intArrayOf(0, 0, -1)
        val saatStili = when { saatOver >= 0 -> saatOver; y[2] >= 0 -> y[2]; else -> st.saatStili }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        serbestT.set(g?.let { gg -> HashMap<String, FloatArray>().apply { st.serbest(gg.id)?.let { put("saat", it) }; st.serbestSoz(gg.id)?.let { put("soz", it) } } })
        val kr = if (g?.uri?.startsWith("asset:") == false) st.kirp(g!!.id) else null
        val foto = Fotolar.bul(ctx, g?.uri)
        if (foto != null) {
            val uri = g!!.uri!!
            if (st.fotoTamEkran || tamZorla) {
                // Kilit ekranında telefonun büyük saati ortada durur: kartlar üst bölgeye, yüz ortaya, söz alta.
                // Kilit ekranı önizlemeyle birebir aynı: kullanıcının yerleşim ayarı her yerde geçerli.
                if (katman != 2) fotoTam(ctx, c, w, h, uri, st, if (saatCiz) saatStili else Store.SAAT_YOK, y[0] == 1)
                if (katman != 1) fotoTamUst(ctx, uri, c, w, h, s, st, tema, if (saatCiz) saatStili else Store.SAAT_YOK, y[0] == 1, foto)
                return bmp
            }
            val ters = y[0] == 3
            val k = fotoKutu(ctx, uri, w, h, ters)
            if (katman != 2) fotoZemin(ctx, c, w, h, uri)
            if (katman != 1) { fotoCerceve(ctx, c, w, h, uri, k); fotoUst(c, w, h, k, s, st, tema, if (saatCiz) saatStili else Store.SAAT_YOK, ters, foto) }
            return bmp
        }
        val sahne = if (st.sahneSaati) Sahneler.bul(ctx, g?.uri) else null
        val analiz: FloatArray
        if (katman != 2) {
            val r = arkaPlan(ctx, c, w, h, g, sahne, kr)
            if (sahne != null && r != null) { cerceveFoto(ctx, c, sahne, r); sahneSaati(c, sahne, r, tema, ibre) }
            analiz = sakinlik(bmp)
            if (katman == 1) return bmp
        } else {
            val kb = Bitmap.createBitmap(maxOf(1, w / 6), maxOf(1, h / 6), Bitmap.Config.ARGB_8888)
            arkaPlan(ctx, Canvas(kb), kb.width, kb.height, g, sahne, kr); analiz = sakinlik(kb); kb.recycle()
        }
        val u = birim(w, h)
        val golge = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0x66000000, 0x00000000, 0x00000000, 0x88000000.toInt()), floatArrayOf(0f, .35f, .55f, 1f), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), golge)
        val saatVar = saatCiz && saatStili != Store.SAAT_YOK && (sahne == null || y[2] >= 0)
        var (sk, zk) = konumlar(analiz, y[0], y[1], saatVar)
        if (sahne != null && y[1] == 0) zk = 2
        if (saatVar) saatGrubu(c, w, h, w / 2f, h * floatArrayOf(.19f, .45f, .72f)[sk.coerceIn(0, 2)]) { saat(it, w, h, u, tema, saatStili, sk) }
        // Saati ve takvimi altta olan sahnelerde söz, eşyaların hemen üstündeki boş duvara konur (telefon saati ortada büyük değilse).
        // Saati ve takvimi altta olan sahnelerde üst kısım telefonun saatine bırakılır; söz eşyaların altındaki masaya sığdırılır.
        if (sahne != null && y[1] == 0) {
            val altK = maxOf(sahne.cy + sahne.r * w / h, if (sahne.tr > sahne.tl) sahne.tb else 0f, if (sahne.fb > sahne.ft) sahne.fb else 0f)
            var ustK = sahne.cy - sahne.r * w / h
            if (sahne.tr > sahne.tl) ustK = minOf(ustK, sahne.tt)
            if (sahne.fb > sahne.ft) ustK = minOf(ustK, sahne.ft)
            val altB = maxOf(altK + .015f, .44f); val altBos = .855f - altB; val ustBos = ustK - .02f - .44f
            if (altBos >= .08f && altBos >= ustBos) { if (s != null) sozBlok(c, w, u, s, st, tema, h * altB, h * .855f); return bmp }
            if (ustBos >= .08f) { if (s != null) sozBlok(c, w, u, s, st, tema, h * .44f, h * (ustK - .02f)); return bmp }
        }
        if (s != null) soz(c, w, h, u, s, st, tema, zk)
        return bmp
    }

    /** Üst, orta ve alt bantların kalabalığı (parlaklık değişimi): düşük değer = boş alan, yazıya uygun. */
    private fun sakinlik(b: Bitmap): FloatArray {
        val bant = floatArrayOf(.05f, .35f, .62f, .92f); val sonuc = FloatArray(3)
        val adim = maxOf(1, b.width / 36)
        for (i in 0 until 3) {
            var n = 0; var top = 0.0; var kare = 0.0; var kenar = 0.0
            var yy = (b.height * bant[i]).toInt()
            while (yy < (b.height * bant[i + 1]).toInt()) {
                var xx = 0; var once = -1.0
                while (xx < b.width) { val p = b.getPixel(xx, yy); val l = Color.red(p) * .3 + Color.green(p) * .59 + Color.blue(p) * .11
                    top += l; kare += l * l; if (once >= 0) kenar += abs(l - once); once = l; n++; xx += adim }
                yy += adim
            }
            val nn = maxOf(1, n); val ort = top / nn
            sonuc[i] = (sqrt(maxOf(0.0, kare / nn - ort * ort)) + kenar / nn * 2).toFloat()
        }
        return sonuc
    }

    /** Saat ve söz için bant seçer: 0 üst, 1 orta, 2 alt. Kullanıcı seçimi (1-3) varsa o kullanılır. */
    private fun konumlar(p: FloatArray, saatY: Int, sozY: Int, saatVar: Boolean): Pair<Int, Int> {
        // Otomatikte üst bölge hiç kullanılmaz: orası telefonun kendi kilit saatine (Xiaomi vb.) ayrılır.
        val sk = if (saatY > 0) saatY - 1 else 2
        var zk = if (sozY > 0) sozY - 1 else if (saatVar) 1 else 2
        if (saatVar && zk == sk) zk = if (sk == 2) 0 else 2
        return sk to zk
    }

    /** Bellek sınırlı önbellek (yüksek çözünürlüklü fotoğraflar büyük yer kaplar). */
    private val onbellek = object : android.util.LruCache<String, Bitmap>(40 * 1024 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.byteCount }
    private val yuzler = HashMap<String, RectF?>()

    /** Fotoğraftaki yüzleri bulur (Android FaceDetector). Dönüş: bütün yüzleri (saç ve çene dahil) içine alan kutu, görsele oranla (0-1); bulunamazsa null. */
    private fun yuz(b: Bitmap, anahtar: String): RectF? {
        synchronized(yuzler) { if (yuzler.containsKey(anahtar)) return yuzler[anahtar] }
        // Hazır cami görsellerinde insan yok: yüz arama yanlış sonuç verip fotoğrafı küçültüyordu (kenarlar boş kalıyordu).
        if (anahtar.startsWith("asset:foto/")) return null
        val sonuc = runCatching {
            val s = minOf(1f, 640f / maxOf(b.width, b.height))
            var ww = (b.width * s).toInt(); if (ww % 2 == 1) ww--
            val hh = (b.height * s).toInt()
            val k = Bitmap.createBitmap(ww, hh, Bitmap.Config.RGB_565)
            Canvas(k).drawBitmap(b, null, Rect(0, 0, ww, hh), Paint(Paint.FILTER_BITMAP_FLAG))
            val dizi = arrayOfNulls<android.media.FaceDetector.Face>(5)
            val n = android.media.FaceDetector(ww, hh, 5).findFaces(k, dizi)
            k.recycle()
            if (n <= 0) null else {
                val fl = dizi.filterNotNull()
                val enb = fl.maxOf { it.eyesDistance() }
                var r: RectF? = null
                for (f in fl) {
                    val e = f.eyesDistance()
                    if (e < enb * .45f) continue // arkadaki küçük yüzler
                    val p = PointF(); f.getMidPoint(p)
                    val kutu = RectF((p.x - e * 1.3f) / ww, (p.y - e * 1.7f) / hh, (p.x + e * 1.3f) / ww, (p.y + e * 2.1f) / hh)
                    if (r == null) r = kutu else r.union(kutu)
                }
                r
            }
        }.getOrNull()
        synchronized(yuzler) { yuzler[anahtar] = sonuc }
        return sonuc
    }

    private val planlar = HashMap<String, FloatArray>()

    /** Saat kartının gerçek yüksekliği (saatBandi ile aynı hesap). */
    private fun kartH(w: Int, u: Float, bh: Float, stil: Int): Float =
        if (stil == Store.SAAT_YOK || stil == Store.SAAT_YAPRAK) minOf(bh * .95f, u * .6f)
        else minOf(bh * .92f, u * .62f, w * .9f / ((if (stil == Store.SAAT_ANALOG || stil == Store.SAAT_DEV) .86f else 1.25f) + 1f))

    /** Fotoğraf yerleşim planı: [kart üstü, kart altı, yüz bandı üstü, yüz bandı altı] (piksel). Kartlar sözün hemen üstüne oturur; yüz sığmazsa kartlar kendiliğinden küçülür. Üstteki ~.34h telefonun saat/tarih/hava sütununa bırakılır. */
    private fun plan(ctx: Context, w: Int, h: Int, uri: String, st: Store, stil: Int, ust: Boolean): FloatArray {
        val anahtar = "$uri|$w|$h|$stil|$ust|${st.saatBoyut}"
        synchronized(planlar) { planlar[anahtar]?.let { return it } }
        val u = birim(w, h)
        val ustSinir = h * .34f
        val sonuc: FloatArray = if (stil == Store.SAAT_YOK) floatArrayOf(h * .6f, h * .6f, ustSinir, h * .6f)
        else if (ust) {
            val e = listOf(0f, .5f, 1f)[st.saatBoyut.coerceIn(0, 2)]
            val bb = h * (.23f + .07f * e)
            floatArrayOf(h * .115f, bb, maxOf(ustSinir, bb + h * .01f), h * .6f)
        } else {
            val b = yukle(ctx, uri, w, h); val f = b?.let { yuz(it, uri) }
            val dolgu = if (b != null) max(w / b.width.toFloat(), h / b.height.toFloat()) else 1f
            val yuzH = if (b != null && f != null) f.height() * b.height * dolgu else 0f
            val bb = h * .76f
            var r = floatArrayOf(h * .6f, bb, ustSinir, h * .585f)
            for (seviye in st.saatBoyut.coerceIn(0, 2) downTo minOf(1, st.saatBoyut.coerceIn(0, 2))) {
                val bt = bb - kartH(w, u, h * (.12f + .06f * seviye), stil) / .92f
                r = floatArrayOf(bt, bb, ustSinir, bt - h * .015f)
                if (yuzH <= (r[3] - r[2]) * .96f) break
            }
            r
        }
        synchronized(planlar) { planlar[anahtar] = sonuc }
        return sonuc
    }

    /** Tam ekran fotoğraf: varsa yüz, telefon saati ile kartlar arasındaki boş banda gelir; sığmazsa fotoğraf küçülür, kenarlar fotoğrafın yumuşak bulanık hâliyle dolar. */
    private fun fotoTam(ctx: Context, c: Canvas, w: Int, h: Int, uri: String, st: Store, stil: Int, ust: Boolean) {
        val b = yukle(ctx, uri, w, h) ?: run { c.drawColor(0xFF1A1410.toInt()); return }
        val p = plan(ctx, w, h, uri, st, stil, ust)
        val hedefY = (p[2] + p[3]) / 2f
        val f = yuz(b, uri)
        var olcek = max(w / b.width.toFloat(), h / b.height.toFloat())
        val ox: Float; val oy: Float
        if (f != null) {
            val yh = f.height() * b.height * olcek
            val sig = (p[3] - p[2]) * .96f
            if (yh > sig) olcek *= sig / yh
            val dw = b.width * olcek; val dh = b.height * olcek
            ox = if (dw >= w) (w * .5f - f.centerX() * dw).coerceIn(w - dw, 0f) else (w - dw) / 2f
            oy = hedefY - f.centerY() * dh
        } else {
            val dw = b.width * olcek; val dh = b.height * olcek
            ox = (w - dw) / 2f
            oy = (hedefY - .25f * dh).coerceIn(h - dh, 0f)
        }
        val dw = b.width * olcek; val dh = b.height * olcek
        val fp = Paint(Paint.FILTER_BITMAP_FLAG)
        if (ox > .5f || oy > .5f || ox + dw < w - .5f || oy + dh < h - .5f) {
            // Boş kalan kenarlar: aynı fotoğrafın iki aşamada büyütülmüş, yumuşak bulanık ve koyulaştırılmış hâli
            var k1 = b; while (k1.width > 48 && k1.height > 48) { val n = Bitmap.createScaledBitmap(k1, k1.width / 2, k1.height / 2, true); if (k1 !== b) k1.recycle(); k1 = n }
            val k2 = Bitmap.createBitmap(maxOf(2, w / 10), maxOf(2, h / 10), Bitmap.Config.ARGB_8888)
            val ko = max(k2.width / k1.width.toFloat(), k2.height / k1.height.toFloat())
            Canvas(k2).drawBitmap(k1, null, RectF((k2.width - k1.width * ko) / 2f, (k2.height - k1.height * ko) / 2f, (k2.width + k1.width * ko) / 2f, (k2.height + k1.height * ko) / 2f), fp)
            c.drawBitmap(k2, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), fp)
            c.drawColor(0x99000000.toInt())
            if (k1 !== b) k1.recycle(); k2.recycle()
            c.drawRect(RectF(ox, oy, ox + dw, oy + dh), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x88000000.toInt(); maskFilter = BlurMaskFilter(birim(w, h) * .04f, BlurMaskFilter.Blur.OUTER) })
        }
        c.drawBitmap(b, null, RectF(ox, oy, ox + dw, oy + dh), fp)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0x66000000, 0x00000000, 0x00000000, 0xA6000000.toInt(), 0xE6000000.toInt()), floatArrayOf(0f, .2f, .5f, .7f, 1f), Shader.TileMode.CLAMP) })
    }

    /** Tam ekran fotoğrafta saat/takvim ve söz: kartlar sözün hemen üstünde, saat "Üst" seçilirse saat üstte. */
    private fun fotoTamUst(ctx: Context, uri: String, c: Canvas, w: Int, h: Int, s: Soz?, st: Store, tema: Int, stil: Int, ust: Boolean, foto: Fotolar.Foto) {
        ctxT.set(ctx)
        val u = birim(w, h); val cal = Calendar.getInstance(Locale("tr"))
        val p = plan(ctx, w, h, uri, st, stil, ust); val bt = p[0]; val bb = p[1]
        val kp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x88FFFFFF.toInt(); textSize = u * .024f; textAlign = Paint.Align.CENTER }
        val kunye = foto.kunye()
        if (stil == Store.SAAT_YOK) { c.drawText(kunye, w / 2f, h * .605f, kp); if (s != null) sozBlok(c, w, u, s, st, tema, h * .62f, h * .855f); return }
        c.drawText(kunye, w / 2f, if (ust) bb + u * .04f else bt - u * .02f, kp)
        saatGrubu(c, w, h, w / 2f, (bt + bb) / 2f) { saatBandi(it, w, u, bt, bb, tema, stil, cal) }
        if (s != null) sozBlok(c, w, u, s, st, tema, if (ust) maxOf(h * .62f, bb + u * .09f) else bb + u * .05f, h * .855f)
    }

    /** Görseli ekran boyutuna yakın örnekleme ile açar; hazır görseller APK içindeki assets klasöründen gelir. */
    fun yukle(ctx: Context, u: String, w: Int, h: Int, onbellekle: Boolean = true): Bitmap? {
        val anahtar = "$u@$w"
        onbellek.get(anahtar)?.let { return it }
        fun ac() = if (u.startsWith("asset:")) varlikAc(ctx, u.removePrefix("asset:")) else ctx.contentResolver.openInputStream(Uri.parse(u))
        return runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ac()?.use { BitmapFactory.decodeStream(it, null, o) }
            var ornek = 1
            while (o.outWidth / (ornek * 2) >= w && o.outHeight / (ornek * 2) >= h) ornek *= 2
            ac()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = ornek }) }
        }.getOrNull()?.also { if (onbellekle) onbellek.put(anahtar, it) }
    }

    /** Görseli ekranı dolduracak şekilde çizer; sahnede saat ve takvim varsa ikisi de görünsün diye yatayda kaydırır. Dönüş: [genişlik, yükseklik, x, y]. */
    private fun arkaPlan(ctx: Context, c: Canvas, w: Int, h: Int, g: Gorsel?, sahne: Sahneler.Yer? = null, kr: FloatArray? = null, onbellekle: Boolean = true): FloatArray? {
        val kaynak: Bitmap? = g?.uri?.let { u -> yukle(ctx, u, w, h, onbellekle) }
        if (kaynak != null) {
            var olcek = max(w / kaynak.width.toFloat(), h / kaynak.height.toFloat())
            if (kr != null && sahne == null) olcek *= kr[0].coerceIn(1f, 5f)
            val dw = kaynak.width * olcek; val dh = kaynak.height * olcek
            var ox = (w - dw) / 2
            if (sahne != null && dw > w) {
                val a = minOf(sahne.cx - sahne.r, if (sahne.tr > sahne.tl) sahne.tl else 1f)
                val b = maxOf(sahne.cx + sahne.r, sahne.tr)
                ox = (w / 2f - (a + b) / 2f * dw).coerceIn(w - dw, 0f)
            }
            var oy = (h - dh) / 2
            // Kullanıcının seçtiği görünen alan (elle düzenleme)
            if (kr != null && sahne == null) { ox = (w / 2f - kr[1] * dw).coerceIn(w - dw, 0f); oy = (h / 2f - kr[2] * dh).coerceIn(h - dh, 0f) }
            c.drawBitmap(kaynak, null, RectF(ox, oy, ox + dw, oy + dh), Paint(Paint.FILTER_BITMAP_FLAG))
            return floatArrayOf(dw, dh, ox, oy)
        }
        val sahneNo = g?.sahne ?: 0
        val renkler = when (sahneNo) {
            0 -> intArrayOf(0xFF0E5A47.toInt(), 0xFF0A3D31.toInt(), 0xFF05201A.toInt())   // zümrüt
            1 -> intArrayOf(0xFF1B2F63.toInt(), 0xFF0D1734.toInt(), 0xFF060B1A.toInt())   // gece laciverdi
            2 -> intArrayOf(0xFFF1E2C4.toInt(), 0xFFD9BD8C.toInt(), 0xFFB58D56.toInt())   // kum
            3 -> intArrayOf(0xFF155E75.toInt(), 0xFF0B3C4F.toInt(), 0xFF062431.toInt())   // çini mavisi
            else -> intArrayOf(0xFF3B2550.toInt(), 0xFF1E1230.toInt(), 0xFF0E0818.toInt()) // mor gece
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), renkler, null, Shader.TileMode.CLAMP) })
        // Sekiz köşeli yıldız (iki kare) tekrarlı geometrik desen
        val u = birim(w, h); val ad = u * .16f
        val desen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = maxOf(1f, u * .0035f)
            color = if (sahneNo == 2) 0x338A5A2B else 0x2EE9C46A }
        val yildiz = Path(); val r = ad * .42f
        for (kare in 0 until 2) for (i in 0..4) { val a = Math.toRadians(kare * 45.0 + i * 90.0 + 45.0)
            val px = (r * Math.cos(a)).toFloat(); val py = (r * Math.sin(a)).toFloat(); if (i == 0) yildiz.moveTo(px, py) else yildiz.lineTo(px, py) }
        var sy = 0; var yy = -ad / 2
        while (yy < h + ad) { var xx = if (sy % 2 == 0) -ad / 2 else 0f
            while (xx < w + ad) { c.save(); c.translate(xx, yy); c.drawPath(yildiz, desen); c.drawCircle(0f, 0f, r * .38f, desen); c.restore(); xx += ad }
            yy += ad * .5f; sy++ }
        // Hilal (gece ve mor gece temalarında)
        if (sahneNo == 1 || sahneNo == 4) {
            val cx = w * .7f; val cy = h * .14f; val hr = u * .09f
            c.drawCircle(cx, cy, hr * 1.9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(cx, cy, hr * 1.9f, 0x44FFF2C8, 0, Shader.TileMode.CLAMP) })
            val hp = Path().apply { addCircle(cx, cy, hr, Path.Direction.CW); op(Path().apply { addCircle(cx + hr * .38f, cy - hr * .18f, hr * .84f, Path.Direction.CW) }, Path.Op.DIFFERENCE) }
            c.drawPath(hp, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF2C8.toInt() })
        }
        return null
    }

    // ---------- Fotoğraf yerleşimi ----------
    /** Fotoğraf kırpılmadan ortalanır; üstünde saat ve takvim, altında söz için boş alan kalır (saat altta seçilirse yer değişir). */
    private fun fotoKutu(ctx: Context, uri: String, w: Int, h: Int, ters: Boolean): RectF {
        val b = yukle(ctx, uri, w, h); val oran = if (b != null) b.height / b.width.toFloat() else 1.3f
        var fw = w * .86f; var fh = fw * oran
        val maxH = h * .42f; if (fh > maxH) { fh = maxH; fw = fh / oran }
        val ust = if (ters) h * .08f else h * .3f
        return RectF((w - fw) / 2, ust, (w + fw) / 2, ust + fh)
    }

    private fun fotoZemin(ctx: Context, c: Canvas, w: Int, h: Int, uri: String) {
        val b = yukle(ctx, uri, w, h) ?: run { c.drawColor(0xFF1A1410.toInt()); return }
        var kucuk = b; while (kucuk.width > 48 && kucuk.height > 48) { val n = Bitmap.createScaledBitmap(kucuk, kucuk.width / 2, kucuk.height / 2, true); if (kucuk !== b) kucuk.recycle(); kucuk = n }
        val olcek = max(w / kucuk.width.toFloat(), h / kucuk.height.toFloat()); val dw = kucuk.width * olcek; val dh = kucuk.height * olcek
        c.drawBitmap(kucuk, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        if (kucuk !== b) kucuk.recycle()
        c.drawColor(0xA6000000.toInt())
    }

    private fun fotoCerceve(ctx: Context, c: Canvas, w: Int, h: Int, uri: String, k: RectF) {
        val b = yukle(ctx, uri, w, h) ?: return
        val yr = birim(w, h) * .035f
        c.drawRoundRect(k, yr, yr, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; setShadowLayer(yr * 1.5f, 0f, yr * .5f, 0xCC000000.toInt()) })
        c.save(); c.clipPath(Path().apply { addRoundRect(k, yr, yr, Path.Direction.CW) }); c.drawBitmap(b, null, k, Paint(Paint.FILTER_BITMAP_FLAG)); c.restore()
        c.drawRoundRect(k, yr, yr, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = yr * .12f; color = 0x55FFFFFF })
    }

    private fun fotoUst(c: Canvas, w: Int, h: Int, k: RectF, s: Soz?, st: Store, tema: Int, stil: Int, ters: Boolean, foto: Fotolar.Foto) {
        val u = birim(w, h); val cal = Calendar.getInstance(Locale("tr"))
        val bt = if (ters) maxOf(k.bottom + u * .3f, h * .7f) else h * .05f
        val bb = if (ters) h * .93f else k.top - u * .04f
        if (stil != Store.SAAT_YOK) saatGrubu(c, w, h, w / 2f, (bt + bb) / 2f) { saatBandi(it, w, u, bt, bb, tema, stil, cal) }
        val kp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt(); textSize = u * .026f; textAlign = Paint.Align.RIGHT }
        c.drawText(foto.kunye(), k.right, k.bottom + u * .045f, kp)
        if (s != null) sozBlok(c, w, u, s, st, tema, k.bottom + u * .09f, if (ters) bt - u * .02f else h * .9f)
    }

    /** Düzenleyici için: doluysa adı geçen öğe ("saat" = saat/takvim, "soz" = söz) yalnızca kendi katmanına, varsayılan yerinde çizilir; merkezi ogeMerkezi'ne yazılır. */
    val ogeKatmani = ThreadLocal<Map<String, Canvas>?>()
    val ogeMerkezi = ThreadLocal<MutableMap<String, FloatArray>?>()
    private val serbestT = ThreadLocal<Map<String, FloatArray>?>()
    /** Parallax için: doluysa saat/takvim ve söz bu ayrı (aynı boyutlu) katmana, kullanıcının yerleşimiyle çizilir; arka plan ayrıca kaydırılır. */
    val ogeUst = ThreadLocal<Canvas?>()
    /** Öğeyi çizer; kullanıcı elle taşıdıysa/boyutlandırdıysa (bx, by) varsayılan merkezi kayıtlı yere ve boya taşınır. Önizleme, kilit ve parallax hep bu yoldan çizer. */
    private fun oge(ad: String, c: Canvas, bx: Float, by: Float, ciz: (Canvas) -> Unit) {
        val k = ogeKatmani.get()
        if (k != null) { val kc = k[ad]; if (kc != null) { ogeMerkezi.get()?.put(ad, floatArrayOf(bx, by)); ciz(kc); return } }
        val sb = serbestT.get()?.get(ad)
        val hc = ogeUst.get() ?: c
        if (sb == null) { ciz(hc); return }
        hc.save(); hc.translate(sb[0] * hc.width, sb[1] * hc.height); hc.scale(sb[2], sb[2]); hc.translate(-bx, -by); ciz(hc); hc.restore()
    }
    private fun saatGrubu(c: Canvas, w: Int, h: Int, bx: Float, by: Float, ciz: (Canvas) -> Unit) = oge("saat", c, bx, by, ciz)

    /** Fotoğraf yerleşiminde saat (solda) ve takvim yaprağı (sağda) bandı. */
    private fun saatBandi(c: Canvas, w: Int, u: Float, bt: Float, bb: Float, tema: Int, stil: Int, k: Calendar) {
        val bh = bb - bt; if (bh < u * .12f) return
        val my = (bt + bb) / 2
        val hh = "%02d".format(k.get(Calendar.HOUR_OF_DAY)); val mm = "%02d".format(k.get(Calendar.MINUTE))
        val gun = GUNLER[k.get(Calendar.DAY_OF_WEEK) - 1]
        if (stil == Store.SAAT_YOK || stil == Store.SAAT_YAPRAK) { // tek, büyük takvim yaprağı (saat kapalıysa yalnızca tarih)
            val yh2 = minOf(bh * .95f, u * .6f); val yw2 = yh2 * .86f
            yaprak(c, w / 2f - yw2 / 2, my - yh2 / 2, yw2, yh2, tema, k, if (stil == Store.SAAT_YAPRAK) "$gun · $hh:$mm" else gun, true)
            return
        }
        // Saat kartı ve takvim yaprağı aynı tasarım: aynı yükseklik, aynı kâğıt, aynı başlık şeridi; ikisi birlikte ortalanır.
        val oran = when (stil) { Store.SAAT_ANALOG, Store.SAAT_DEV -> .86f; else -> 1.25f }
        val yh = minOf(bh * .92f, u * .62f, w * .9f / (oran + 1f)); val yw = yh * .86f
        val cw = yh * oran
        val ara = yh * .14f; val sol = (w - (cw + ara + yw)) / 2f; val t = my - yh / 2
        kart(c, sol, t, cw, yh, tema, "SAAT")
        val gy = t + yh * .2f; val gh = yh * .8f; val cx = sol + cw / 2; val cy = gy + gh / 2
        val koyu = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E1A17.toInt(); textAlign = Paint.Align.CENTER; typeface = Yazi.resimde(true) }
        when (stil) {
            Store.SAAT_ANALOG -> {
                val r = minOf(cw, gh) * .4f
                val cz = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E1A17.toInt(); style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
                for (i in 0 until 12) { cz.strokeWidth = r * (if (i % 3 == 0) .06f else .03f); c.save(); c.rotate(i * 30f, cx, cy); c.drawLine(cx, cy - r, cx, cy - r * (if (i % 3 == 0) .78f else .87f), cz); c.restore() }
                ibreler(c, cx, cy, r, k, 0xFF1E1A17.toInt())
                c.drawCircle(cx, cy, r * .03f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TEMA_RENK[tema] })
            }
            Store.SAAT_DEV -> { koyu.textSize = gh * .4f; val fm = koyu.fontMetrics; val sat = -fm.ascent * .82f
                c.drawText(hh, cx, cy - sat * .08f, koyu); koyu.color = TEMA_RENK[tema]; c.drawText(mm, cx, cy + sat * .98f, koyu) }
            else -> { koyu.textSize = gh * .4f; while (koyu.measureText("$hh:$mm") > cw * .86f) koyu.textSize *= .95f
                c.drawText("$hh:$mm", cx, cy + koyu.textSize * .12f, koyu)
                koyu.color = 0xFF2A2A2A.toInt(); koyu.typeface = Yazi.resimde(false); koyu.textSize = minOf(yw * .1f, yh * .09f)
                c.drawText("${k.get(Calendar.DAY_OF_MONTH)} ${AYLAR[k.get(Calendar.MONTH)]}", cx, t + yh * .86f, koyu) }
        }
        vakitKucuk(ctxT.get() ?: return, c, sol + cw + ara, t, yw, yh, tema, k)
    }

    /** Krem kâğıt kart + tema renginde başlık şeridi (takvim yaprağıyla aynı görünüm). */
    private fun kart(c: Canvas, l: Float, t: Float, cw: Float, ch: Float, tema: Int, baslik: String) {
        val rr = ch * .043f
        c.drawRoundRect(RectF(l, t, l + cw, t + ch), rr, rr, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFBF8F1.toInt(); setShadowLayer(ch * .052f, 0f, ch * .022f, 0x88000000.toInt()) })
        c.save(); c.clipRect(l, t, l + cw, t + ch * .2f)
        c.drawRoundRect(RectF(l, t, l + cw, t + ch), rr, rr, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TEMA_RENK[tema] }); c.restore()
        val y = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Yazi.resimde(true); color = Color.WHITE; textSize = ch * .095f }
        while (y.measureText(baslik) > cw * .86f) y.textSize *= .95f
        c.drawText(baslik, l + cw / 2, t + ch * .14f, y)
    }

    /** Fotoğraf altındaki söz: alana sığana kadar yazı küçülür. */
    private fun sozBlok(c: Canvas, w: Int, u: Float, s: Soz, st: Store, tema: Int, ust: Float, alt: Float) {
        val kw = (w * .84f).toInt(); val metin = "“${s.metin}”"
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Yazi.resimde(false); setShadowLayer(u * .01f, 0f, u * .004f, 0xAA000000.toInt()) }
        val kaynak = if (st.kaynakGoster) "— ${s.kisi}" + (if (s.kaynak.isNotBlank()) ", ${s.kaynak}" else "") else ""
        val tp2 = TextPaint(tp)
        var boy = u * .05f
        var l1: StaticLayout; var l2: StaticLayout
        do {
            tp.textSize = boy; tp2.textSize = boy * .68f; tp2.alpha = 210
            l1 = StaticLayout.Builder.obtain(metin, 0, metin.length, tp, kw).setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 1.12f).build()
            l2 = StaticLayout.Builder.obtain(kaynak, 0, kaynak.length, tp2, kw).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
            val sigdi = l1.height + l2.height + u * .03f <= alt - ust
            if (!sigdi) boy *= .9f
        } while (!sigdi && boy >= u * (if (s.id.startsWith("k")) .014f else .026f)) // Kur'an sayfasından seçilen uzun ayet: kesilmez, daha da küçülür
        val top = ust + ((alt - ust) - (l1.height + l2.height + u * .03f)).coerceAtLeast(0f) / 2
        val a1 = l1; val a2 = l2
        oge("soz", c, w / 2f, top + (a1.height + a2.height + u * .03f) / 2f) { c ->
            c.drawRect(w * .46f, top - u * .025f, w * .54f, top - u * .018f, Paint().apply { color = TEMA_RENK[tema] })
            c.save(); c.translate((w - kw) / 2f, top); a1.draw(c); c.translate(0f, a1.height + u * .03f); a2.draw(c); c.restore() }
    }

    private val ctxT = ThreadLocal<Context?>()

    /** Geniş namaz vakti kartı: başlıkta hicrî tarih ve yer; ortada sıradaki vakit ve kalan süre; altta günün altı vakti. Görünümü ve rengi Ayarlar > Vakit kartı'ndan. */
    private fun vakitKarti(ctx: Context, c: Canvas, l: Float, t: Float, kw: Float, kh: Float, tema: Int, k: Calendar) {
        VakitKart.ciz(ctx, c, l, t, kw, kh, TEMA_RENK[tema], k)
    }

    /** Dar namaz vakti kartı (saat kartının yanında): sıradaki vakit, saati ve kalan süre. */
    private fun vakitKucuk(ctx: Context, c: Canvas, l: Float, t: Float, yw: Float, yh: Float, tema: Int, k: Calendar) {
        val sn = Vakit.sonraki(ctx, k)
        kart(c, l, t, yw, yh, tema, "SIRADAKİ")
        val mx = l + yw / 2
        val y = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Yazi.resimde(true); color = 0xFF1E1A17.toInt(); textSize = minOf(yw * .2f, yh * .16f) }
        while (y.measureText(sn.ad) > yw * .86f) y.textSize *= .95f
        c.drawText(sn.ad, mx, t + yh * .42f, y)
        y.color = TEMA_RENK[tema]; y.textSize = minOf(yw * .26f, yh * .22f)
        while (y.measureText(sn.saat) > yw * .86f) y.textSize *= .95f
        c.drawText(sn.saat, mx, t + yh * .68f, y)
        y.color = 0xFF2A2A2A.toInt(); y.typeface = Typeface.SANS_SERIF; y.textSize = minOf(yw * .1f, yh * .085f)
        val kalan = "${Vakit.kalanYazi(sn.kalanDk)} kaldı"
        while (y.measureText(kalan) > yw * .9f) y.textSize *= .95f
        c.drawText(kalan, mx, t + yh * .87f, y)
    }

    // ---------- Saat parçaları ----------
    private fun ibreler(c: Canvas, cx: Float, cy: Float, r: Float, k: Calendar, renk: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = renk; strokeCap = Paint.Cap.ROUND; setShadowLayer(r * .03f, r * .01f, r * .02f, 0x55000000) }
        val sa = (k.get(Calendar.HOUR) + k.get(Calendar.MINUTE) / 60f) * 30f; val da = k.get(Calendar.MINUTE) * 6f
        c.save(); c.rotate(sa, cx, cy); p.strokeWidth = r * .065f; c.drawLine(cx, cy + r * .1f, cx, cy - r * .5f, p); c.restore()
        c.save(); c.rotate(da, cx, cy); p.strokeWidth = r * .04f; c.drawLine(cx, cy + r * .14f, cx, cy - r * .8f, p); c.restore()
        p.clearShadowLayer(); c.drawCircle(cx, cy, r * .055f, p)
    }

    private fun analog(c: Canvas, cx: Float, cy: Float, r: Float, k: Calendar) {
        c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000 })
        val cz = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = r * .028f; strokeCap = Paint.Cap.ROUND }
        c.drawCircle(cx, cy, r, cz)
        for (i in 0 until 12) { c.save(); c.rotate(i * 30f, cx, cy); c.drawLine(cx, cy - r * .9f, cx, cy - r * (if (i % 3 == 0) .74f else .83f), cz); c.restore() }
        ibreler(c, cx, cy, r, k, Color.WHITE)
    }

    /** Takvim yaprağı: zeminli = kendi kâğıdını çizer; zeminsiz = sahnedeki boş yaprağın üstüne yalnızca yazar. */
    private fun yaprak(c: Canvas, l: Float, t: Float, yw: Float, yh: Float, tema: Int, k: Calendar, altYazi: String, zeminli: Boolean) {
        val mx = l + yw / 2
        if (zeminli) {
            c.drawRoundRect(RectF(l, t, l + yw, t + yh), yw * .05f, yw * .05f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFBF8F1.toInt(); setShadowLayer(yw * .06f, 0f, yw * .025f, 0x88000000.toInt()) })
            c.save(); c.clipRect(l, t, l + yw, t + yh * .2f)
            c.drawRoundRect(RectF(l, t, l + yw, t + yh), yw * .05f, yw * .05f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TEMA_RENK[tema] }); c.restore()
        }
        val y = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Yazi.resimde(true) }
        y.color = if (zeminli) Color.WHITE else TEMA_RENK[0]; y.textSize = minOf(yw * .11f, yh * .11f)
        val ayYil = "${AYLAR[k.get(Calendar.MONTH)].uppercase(Locale("tr"))} ${k.get(Calendar.YEAR)}"
        while (y.measureText(ayYil) > yw * .84f) y.textSize *= .95f
        c.drawText("${AYLAR[k.get(Calendar.MONTH)].uppercase(Locale("tr"))} ${k.get(Calendar.YEAR)}", mx, t + yh * (if (zeminli) .14f else .24f), y)
        y.color = if (zeminli) TEMA_RENK[tema] else 0xFF1E1A17.toInt(); y.textSize = minOf(yw * .5f, yh * .46f)
        c.drawText("${k.get(Calendar.DAY_OF_MONTH)}", mx, t + yh * (if (zeminli) .65f else .7f), y)
        y.color = 0xFF2A2A2A.toInt(); y.typeface = Yazi.resimde(false); y.textSize = minOf(yw * .1f, yh * .09f)
        c.drawText(altYazi, mx, t + yh * (if (zeminli) .86f else .88f), y)
    }

    /** Sahnedeki boş çerçeveye saatlik değişen bir fotoğraf (ortalı kırpma, hafif iç gölge). */
    private fun cerceveFoto(ctx: Context, c: Canvas, y: Sahneler.Yer, r: FloatArray) {
        if (y.fr <= y.fl || y.fb <= y.ft) return
        val fl = Fotolar.liste(ctx); if (fl.isEmpty()) return
        val k = Calendar.getInstance()
        val f = fl[(k.get(Calendar.DAY_OF_YEAR) * 24 + k.get(Calendar.HOUR_OF_DAY)) % fl.size]
        val dw = r[0]; val dh = r[1]; val ox = r[2]; val oy = r[3]
        val hedef = RectF(ox + y.fl * dw, oy + y.ft * dh, ox + y.fr * dw, oy + y.fb * dh)
        val b = yukle(ctx, "asset:foto/" + f.dosya, hedef.width().toInt().coerceAtLeast(1), hedef.height().toInt().coerceAtLeast(1)) ?: return
        val oran = maxOf(hedef.width() / b.width, hedef.height() / b.height)
        val sw = hedef.width() / oran; val sh = hedef.height() / oran
        val yz = yuz(b, "asset:foto/" + f.dosya)
        val sx = if (yz != null) (yz.centerX() * b.width - sw / 2f).coerceIn(0f, maxOf(0f, b.width - sw)) else (b.width - sw) / 2f
        val sy = if (yz != null) (yz.centerY() * b.height - sh * .45f).coerceIn(0f, maxOf(0f, b.height - sh)) else ((b.height - sh) * .25f).coerceAtLeast(0f)
        c.drawBitmap(b, Rect(sx.toInt(), sy.toInt(), (sx + sw).toInt(), (sy + sh).toInt()), hedef, Paint(Paint.FILTER_BITMAP_FLAG))
        val g = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = hedef.width() * .03f; color = 0x55000000 }
        c.drawRect(hedef, g)
    }

    /** Sahnedeki boş saat kadranına canlı akrep/yelkovan, boş takvim yaprağına bugünün tarihi. */
    private fun sahneSaati(c: Canvas, y: Sahneler.Yer, r: FloatArray, tema: Int, ibreli: Boolean) {
        val dw = r[0]; val dh = r[1]; val ox = r[2]; val oy = r[3]
        val k = Calendar.getInstance(Locale("tr"))
        if (ibreli && y.r > 0f) ibreler(c, ox + y.cx * dw, oy + y.cy * dh, y.r * dw, k, 0xFF1F1A16.toInt())
        if (y.tr > y.tl) yaprak(c, ox + y.tl * dw, oy + y.tt * dh, (y.tr - y.tl) * dw, (y.tb - y.tt) * dh, tema, k, GUNLER[k.get(Calendar.DAY_OF_WEEK) - 1], false)
    }

    private fun saat(c: Canvas, w: Int, h: Int, u: Float, tema: Int, saatStili: Int, konum: Int) {
        val k = Calendar.getInstance(Locale("tr"))
        val hh = "%02d".format(k.get(Calendar.HOUR_OF_DAY)); val mm = "%02d".format(k.get(Calendar.MINUTE))
        val gun = GUNLER[k.get(Calendar.DAY_OF_WEEK) - 1]
        val tarih = "${k.get(Calendar.DAY_OF_MONTH)} ${AYLAR[k.get(Calendar.MONTH)]} $gun"
        val beyaz = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = if (tema == 0) Yazi.resimde(false) else TEMA_YAZI[tema]; setShadowLayer(u * .012f, 0f, u * .003f, 0x88000000.toInt()) }
        val cx = w / 2f
        val my = h * floatArrayOf(.19f, .45f, .72f)[konum.coerceIn(0, 2)]
        when (saatStili) {
            Store.SAAT_DIJITAL -> { beyaz.textSize = u * .22f; val ust = my + u * .05f
                if (tema == 0) { val bw = u * .62f; c.drawRoundRect(RectF(cx - bw / 2, ust - u * .22f, cx + bw / 2, ust + u * .11f), u * .05f, u * .05f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (TEMA_RENK[0] and 0x00FFFFFF) or 0xE6000000.toInt() }) }
                c.drawText("$hh:$mm", cx, ust, beyaz); beyaz.textSize = u * .045f; c.drawText(tarih, cx, ust + u * .08f, beyaz) }
            Store.SAAT_DEV -> { beyaz.textSize = u * .36f; val ust = my - u * .04f
                c.drawText(hh, cx, ust, beyaz); c.drawText(mm, cx, ust + u * .3f, beyaz); beyaz.textSize = u * .045f; c.drawText(tarih, cx, ust + u * .38f, beyaz) }
            Store.SAAT_ANALOG -> { val r = u * .22f; val cy = my - u * .03f; analog(c, cx, cy, r, k)
                beyaz.textSize = u * .045f; c.drawText(tarih, cx, cy + r + u * .07f, beyaz) }
            Store.SAAT_YAPRAK -> { val yw = u * .42f; val yh = yw * 1.05f; yaprak(c, cx - yw / 2, my - yh / 2, yw, yh, tema, k, "$gun · $hh:$mm", true) }
        }
    }

    private fun soz(c: Canvas, w: Int, h: Int, u: Float, s: Soz, st: Store, tema: Int, konum: Int, sozAlt: Float = -1f) {
        val pad = u * .06f; val kw = (w - pad * 4).toInt()
        val koyuYazi = tema == 2 || tema == 4
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = if (koyuYazi) 0xFF222222.toInt() else Color.WHITE; textSize = u * .046f
            typeface = if (tema == 0) Yazi.resimde(false) else if (tema == 2) Typeface.MONOSPACE else Typeface.SANS_SERIF }
        val metin = "“${s.metin}”"
        var l1 = StaticLayout.Builder.obtain(metin, 0, metin.length, tp, kw).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.15f).build()
        while (l1.height > h * .42f && tp.textSize > u * .014f) { tp.textSize *= .9f // uzun ayet kesilmeden küçülür
            l1 = StaticLayout.Builder.obtain(metin, 0, metin.length, tp, kw).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.15f).build() }
        val alt = if (st.kaynakGoster) "— ${s.kisi}" + (if (s.kaynak.isNotBlank()) ", ${s.kaynak}" else "") else ""
        val tp2 = TextPaint(tp).apply { textSize = u * .032f; alpha = 220 }
        val l2 = StaticLayout.Builder.obtain(alt, 0, alt.length, tp2, kw).build()
        val kh = l1.height + (if (alt.isEmpty()) 0 else l2.height + (u * .02f).toInt()) + pad * 1.6f
        val top = if (sozAlt > 0f) maxOf(h * .22f, sozAlt - kh) else when (konum) { 0 -> h * .07f; 1 -> h * .5f - kh / 2; else -> h * .82f - kh }
        val kutu = RectF(pad, top, w - pad, top + kh)
        val kutuRenk = when (tema) { 1 -> 0x33FFFFFF; 2 -> 0xD9F3E6CF.toInt(); 4 -> 0xE6F3F1ED.toInt(); 3 -> 0x99000000.toInt(); else -> 0x8C1E120A.toInt() }
        val kr = if (tema == 2) u * .006f else u * .033f
        oge("soz", c, kutu.centerX(), kutu.centerY()) { c ->
        c.drawRoundRect(kutu, kr, kr, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = kutuRenk })
        if (tema == 1) c.drawRoundRect(kutu, kr, kr, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = u * .003f; color = 0x66FFFFFF })
        if (tema == 2) { val cz = Paint().apply { color = 0x338A5A2B; strokeWidth = maxOf(1f, u * .0014f) }; var yy = top + pad * .8f + tp.textSize * 1.1f
            while (yy < top + kh - pad * .4f) { c.drawLine(pad * 1.5f, yy, w - pad * 1.5f, yy, cz); yy += tp.textSize * 1.15f } }
        if (tema == 0 || tema == 3) c.drawRect(pad, top + u * .022f, pad + u * .012f, top + kh - u * .022f, Paint().apply { color = TEMA_RENK[tema] })
        c.save(); c.translate(pad * 2, top + pad * .8f); l1.draw(c)
        if (alt.isNotEmpty()) { c.translate(0f, l1.height + u * .02f); l2.draw(c) }
        c.restore() }
    }
}

/** Sıradaki görsel ve sözü seçip duvar kâğıdı olarak uygular. */
/** Ekranın gerçek boyu (sistem çubukları dahil): duvar kâğıdı tam bu boyda çizilmezse sistem büyütüp kırpar. */
fun ekranBoyu(ctx: Context): Pair<Int, Int> {
    val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
    val (a, b) = if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        else android.util.DisplayMetrics().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(it) }.let { it.widthPixels to it.heightPixels }
    return minOf(a, b) to maxOf(a, b)
}

object Degistirici {
    private fun pr(ctx: Context) = ctx.getSharedPreferences("kilit", Context.MODE_PRIVATE)
    private fun kimlik(ctx: Context, bayrak: Int) = runCatching { WallpaperManager.getInstance(ctx).getWallpaperId(bayrak) }.getOrDefault(-1)
    private fun canliBizde(ctx: Context) = runCatching { WallpaperManager.getInstance(ctx).wallpaperInfo?.packageName == ctx.packageName }.getOrDefault(false)
    /** Bu anahtarlar resmin görünümünü değiştirmez; değişince duvar kâğıdı yeniden basılmaz (yoksa her basım bir yenisini tetikler). */
    val KAYIT_ANAHTARLARI = KilitParallax.KAYIT + setOf("bizimAna", "bizimKilit", "bizimCanli", "baskasiAldi", "yaziliyor", "uygulandi", "sonDegisim", "sonBasim", "sonElle", "bizimRenk", "alinma", "izinSoruldu", "sablonGecis", "kilitOrtu", "kilitOrtuDevir", "xiaomiIzinGosterildi", "anaBasildi")
    private val sahiplik = Any()
    @Volatile private var basimda = 0
    /** Resmi basarken kimlik hemen, kaydı ise basım bitince değişir. Arada bakan "başka uygulama aldı" sanmasın; süreç yarıda kapatılırsa kalan işaretten anlaşılsın. */
    private fun bas(ctx: Context, bmp: Bitmap, bayrak: Int) {
        synchronized(sahiplik) { basimda++; pr(ctx).edit().putBoolean("yaziliyor", true).apply {
            if (Build.VERSION.SDK_INT >= 27 && bayrak and WallpaperManager.FLAG_LOCK != 0) putString("bizimRenk", runCatching { renkYaz(android.app.WallpaperColors.fromBitmap(bmp)) }.getOrNull()) }.commit() }
        try { WallpaperManager.getInstance(ctx).setBitmap(bmp, null, true, bayrak); pr(ctx).edit().putLong("sonBasim", System.currentTimeMillis()).apply() }
        finally { synchronized(sahiplik) { basimda--; kimlikKaydet(ctx, bayrak and WallpaperManager.FLAG_SYSTEM != 0)
            if (bayrak and WallpaperManager.FLAG_SYSTEM != 0) pr(ctx).edit().putInt("anaBasildi", kimlik(ctx, WallpaperManager.FLAG_SYSTEM)).commit() } }
    }
    fun birakildi(ctx: Context) = !Store(ctx).uygulandi && beklemede(ctx)
    /** Uygulamanın koyduğu resimleri kaldırır ve kullanıcı yeniden uygulayana kadar duvar kâğıdına dokunmaz. Başkasının koyduğu resim silinmez.
     *  Eski resim geri getirilemez (Android okumaya izin vermiyor): kilit, ana ekran resmini ya da telefonun varsayılanını gösterir. Uygulama silinirken Android haber vermediği için bu, silmeden önce yapılır. */
    @Synchronized fun birak(ctx: Context) {
        val kilitBizim = pr(ctx).contains("bizimKilit") && !baskasiAldi(ctx)
        val ana = kimlik(ctx, WallpaperManager.FLAG_SYSTEM)
        val anaBizim = canliBizde(ctx) || ana >= 0 && ana == pr(ctx).getInt("anaBasildi", -1)
        pr(ctx).edit().putBoolean("baskasiAldi", true).putBoolean("yaziliyor", false).putBoolean("uygulandi", false).commit() // önce: servis araya yeni resim basmasın
        if (KilitParallax.acik(ctx)) KilitParallax.ayarla(ctx, false)
        val wm = WallpaperManager.getInstance(ctx)
        if (anaBizim) runCatching { wm.clear(WallpaperManager.FLAG_SYSTEM) }
        if (kilitBizim && kimlik(ctx, WallpaperManager.FLAG_LOCK) >= 0) runCatching { wm.clear(WallpaperManager.FLAG_LOCK) }
        synchronized(sahiplik) { kimlikKaydet(ctx); pr(ctx).edit().putBoolean("baskasiAldi", true).remove("anaBasildi").commit() }
        alarmKur(ctx); SaatServisi.guncelle(ctx)
    }
    @androidx.annotation.RequiresApi(27) private fun renkYaz(r: android.app.WallpaperColors) = listOfNotNull(r.primaryColor, r.secondaryColor, r.tertiaryColor).joinToString(",") { it.toArgb().toString() }
    /** Kilit kimliği değişmiş ama resim hâlâ bizimki mi? Bazı telefonlar kilit resmini kendisi yeniden kaydedip yeni kimlik verir. Resmi okumak izin ister;
     *  Android'in resimden çıkardığı baskın renkler izinsiz okunur ve karşılaştırılır. Renkler henüz hesaplanmadıysa yalnız elle uygulamanın hemen ardından bizim sayılır. */
    private fun kilitHalaBizim(ctx: Context): Boolean {
        val wm = WallpaperManager.getInstance(ctx)
        if (Build.VERSION.SDK_INT >= 34 && runCatching { wm.getWallpaperInfo(WallpaperManager.FLAG_LOCK)?.packageName }.getOrNull() == ctx.packageName) return true
        if (Build.VERSION.SDK_INT < 27) return false
        val eski = pr(ctx).getString("bizimRenk", null)?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val yeni = runCatching { wm.getWallpaperColors(WallpaperManager.FLAG_LOCK)?.let { renkYaz(it) } }.getOrNull()?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()
        if (eski.isEmpty() || yeni.isEmpty()) return System.currentTimeMillis() - pr(ctx).getLong("sonElle", 0L) in 0..45_000L
        fun yakin(a: Int, b: Int) = maxOf(abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b))) <= 24
        return yeni.all { y -> eski.any { yakin(it, y) } } && eski.all { e -> yeni.any { yakin(it, e) } }
    }
    /** Son denetimin sonucu (yeniden denetlemeden). */
    fun beklemede(ctx: Context) = pr(ctx).getBoolean("baskasiAldi", false)
    fun alinmaSaati(ctx: Context) = pr(ctx).getLong("alinma", 0L).let { if (it == 0L) "" else java.text.SimpleDateFormat("d MMMM HH:mm", Locale("tr")).format(java.util.Date(it)) + ": " }
    /** Ana ekran duvar kâğıdı hâlâ bu uygulamanınsa true. */
    private fun anaBizde(ctx: Context) = !pr(ctx).contains("bizimAna") || kimlik(ctx, WallpaperManager.FLAG_SYSTEM) == pr(ctx).getInt("bizimAna", -1)
    /** Duvar kâğıdını en son bu uygulamanın koyduğunu kaydeder (sistem/kilit resmi kimlikleri, canlı duvar kâğıdı). Başka uygulama değiştirirse kimlikler değişir.
     *  Ana ekranı başkası aldıysa (ana = false) onun kimliği bizimmiş gibi yazılmaz. */
    fun kimlikKaydet(ctx: Context, ana: Boolean = true): Unit = synchronized(sahiplik) {
        val e = pr(ctx).edit().putInt("bizimKilit", kimlik(ctx, WallpaperManager.FLAG_LOCK)).putBoolean("baskasiAldi", false).putBoolean("yaziliyor", false)
        if (ana || !pr(ctx).contains("bizimAna") || canliBizde(ctx)) e.putInt("bizimAna", kimlik(ctx, WallpaperManager.FLAG_SYSTEM)).putBoolean("bizimCanli", canliBizde(ctx))
        e.commit()
    }
    /** Duvar kâğıdını en son başka bir uygulama (ör. Atatürk Kilit, galeri, tema) koyduysa true: otomatik değişim ve kilit güncellemesi durur,
     *  kullanıcı "Şimdi uygula" deyince (ya da canlı duvar kâğıdımızı yeniden seçince) devam eder. En son eklenen kalır.
     *  Kilide resim basılırken yalnız kilit ekranına bakılır: ana ekrana galeriden resim koymak kilit ekranını durdurmaz. */
    fun baskasiAldi(ctx: Context): Boolean = synchronized(sahiplik) {
        val p = pr(ctx)
        if (basimda > 0) return false
        if (!p.contains("bizimAna")) return p.getBoolean("baskasiAldi", false)
        // Önceki basım yarıda kesilmiş (telefon uygulamayı kapatmış): yeni kimlik yine bizim.
        if (p.getBoolean("yaziliyor", false)) { kimlikKaydet(ctx, false); return false }
        val canli = canliBizde(ctx); val ana = anaBizde(ctx)
        // Kullanıcı canlı duvar kâğıdımızı yeniden seçtiyse (yeni sistem kimliği, paket bizim) en son eklenen yine bu uygulamadır (beklemedeyse de).
        if (canli && !ana) { kimlikKaydet(ctx); return false }
        if (p.getBoolean("baskasiAldi", false)) return true
        // Kilit kimliği -1: kilit, ana ekran resmini gösteriyor. Resmimiz iki ekrandayken ana ekranı başkası alırsa Android eski resmimizi eski ana ekran kimliğiyle kilide taşır: yine bizimdir.
        val l = kimlik(ctx, WallpaperManager.FLAG_LOCK)
        val kilit = if (l < 0) !ana else l != p.getInt("bizimKilit", -1) && l != p.getInt("bizimAna", -1)
        if (kilit && l >= 0 && kilitHalaBizim(ctx)) { android.util.Log.i("Sahiplik", "kilit kimligi $l oldu, resim bizim"); kimlikKaydet(ctx, false); return false }
        val degisti = kilit || (!(kilitResimli(ctx) && Store(ctx).hedef != Store.HEDEF_ANA) && (!ana || (p.getBoolean("bizimCanli", false) && !canli)))
        if (degisti) p.edit().putBoolean("baskasiAldi", true).putLong("alinma", System.currentTimeMillis()).commit()
        return degisti
    }
    fun uygula(ctx: Context, ilerlet: Boolean = true, elle: Boolean = false) {
        if (!elle && baskasiAldi(ctx)) return
        if (elle) pr(ctx).edit().putLong("sonElle", System.currentTimeMillis()).apply()
        val st = Store(ctx)
        val gl = st.gorseller(); val sl = st.sozler()
        if (ilerlet) { st.gIndex = st.sec(gl, { it.acik }, st.gorselRastgele, st.gIndex); st.sonDegisim = System.currentTimeMillis() }
        st.sozSec(gl, sl, ilerlet)
        val (w, h) = ekranBoyu(ctx)
        // Sabit resimdeki saat ilerlemez: saat çizilmez (tarih çizilir). Canlı saat parallax modunda ve ekran koruyucuda.
        // Xiaomi kilit resmi düzeninde ana ve kilit ekranına da önizlemedeki çizim basılır (eski kartlı yerleşim değil).
        val bmp = if (kilitResimli(ctx) && st.xiaomiDuzen) Cizici.xiaomiKilit(ctx, w, h, gl.getOrNull(st.gIndex), sl.getOrNull(st.sIndex), st, false)
            else Cizici.ciz(ctx, w, h, gl.getOrNull(st.gIndex), sl.getOrNull(st.sIndex), st, saatCiz = false)
        val wm = WallpaperManager.getInstance(ctx)
        var bayrak = when (st.hedef) { Store.HEDEF_ANA -> WallpaperManager.FLAG_SYSTEM; Store.HEDEF_IKISI -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK; else -> WallpaperManager.FLAG_LOCK }
        // Ana ekranı kullanıcı başka resimle değiştirdiyse saatlik değişim onu ezmez.
        if (!elle && !anaBizde(ctx)) bayrak = bayrak and WallpaperManager.FLAG_SYSTEM.inv()
        // Parallax canlı duvar kâğıdımız açıksa ana ekranı o kendisi çizer; yalnızca kilit ekranına resim basılır.
        val bizimCanli = runCatching { wm.wallpaperInfo?.packageName == ctx.packageName }.getOrDefault(false)
        // Kilit ekranının ayrı bir duvar kâğıdı yoksa parallax hem ana hem kilit ekranını çiziyor demektir: üstüne sabit resim basılmaz.
        val kilitAyri = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_LOCK) >= 0 }.getOrDefault(true)
        var son = bayrak
        // Canlı duvar kâğıdımız açıksa hem ana hem kilit ekranını o çizer (ibreler döner). Kilide sabit resim basılmaz; daha önce basılmış/telefonun koyduğu ayrı kilit resmi kaldırılır,
        // yoksa kilit ekranında ibresiz sabit resim kalır (HyperOS'ta görülen hata).
        if (bizimCanli) { son = 0; if (kilitResimli(ctx)) { st.uygulandi = true; bmp.recycle(); kilideBas(ctx, true, true); return } else if (kilitAyri) runCatching { wm.clear(WallpaperManager.FLAG_LOCK) } }
        st.uygulandi = true
        if (son != 0) bas(ctx, bmp, son) else kimlikKaydet(ctx)
        bmp.recycle()
        runCatching { Widgetlar.guncelle(ctx) }
    }

    /** HyperOS/MIUI kilit ekranı başka uygulamaların canlı duvar kâğıdını göstermez (varsayılan resme döner); orada kilide dakikada bir yenilenen resim basılır. */
    val xiaomi: Boolean get() = Build.MANUFACTURER.equals("Xiaomi", true) || Build.BRAND.lowercase() in setOf("xiaomi", "redmi", "poco")
    fun kilitResimli(ctx: Context): Boolean = ctx.getSharedPreferences("kilit", Context.MODE_PRIVATE).getBoolean("kilitResmi", xiaomi)
    @Volatile private var sonKilitDk = -1L
    /** Kilit ekranına o anki saatle (kartlar, sahne ibreleri) resim basar; aynı dakika içinde tekrar basmaz. */
    @Synchronized fun kilideBas(ctx: Context, zorla: Boolean = false, elle: Boolean = false, anaDa: Boolean = false) {
        if (!elle && baskasiAldi(ctx)) return
        val dk = System.currentTimeMillis() / 60_000L
        if (!zorla && dk == sonKilitDk) return
        sonKilitDk = dk
        val st = Store(ctx); val gl = st.gorseller(); val sl = st.sozler()
        st.sozSec(gl, sl, false)
        val (w, h) = ekranBoyu(ctx)
        val g = gl.getOrNull(st.gIndex); val s = sl.getOrNull(st.sIndex)
        val bmp = if (st.xiaomiDuzen) Cizici.xiaomiKilit(ctx, w, h, g, s, st, false) else Cizici.ciz(ctx, w, h, g, s, st, saatCiz = st.kilitSaati, ibre = true, kilit = true)
        // Ana ekrana da aynı resim basılıysa (canlı duvar kâğıdı yokken) oradaki vakit kartı da ekran kapalıyken yenilenir.
        val ana = anaDa && st.xiaomiDuzen && st.hedef == Store.HEDEF_IKISI && !canliBizde(ctx) && anaBizde(ctx)
        runCatching { bas(ctx, bmp, if (ana) WallpaperManager.FLAG_LOCK or WallpaperManager.FLAG_SYSTEM else WallpaperManager.FLAG_LOCK) }
        bmp.recycle()
    }

    fun zamanla(ctx: Context) {
        runCatching { alarmKur(ctx) }; Konum.zamanla(ctx)
        val st = Store(ctx)
        val wmgr = WorkManager.getInstance(ctx)
        if (!st.aktif) { wmgr.cancelUniqueWork(IS); return }
        val dk = st.aralikDk.toLong().coerceAtLeast(15)
        // Saat başına hizala: ilk çalışma bir sonraki tam saate (veya aralığa) ertelenir.
        val k = Calendar.getInstance()
        val gecikme = if (dk >= 60) ((60 - k.get(Calendar.MINUTE)) * 60L - k.get(Calendar.SECOND)) else 0L
        val is_ = PeriodicWorkRequestBuilder<DegisimIsi>(dk, TimeUnit.MINUTES)
            .setInitialDelay(gecikme, TimeUnit.SECONDS).build()
        wmgr.enqueueUniquePeriodicWork(IS, ExistingPeriodicWorkPolicy.UPDATE, is_)
    }
    private const val IS = "saatlik_degisim"
    /** Değişim aralığının yeni dilimine girildiyse (ör. yeni bir saat başladıysa) true. */
    fun degisimZamani(st: Store): Boolean { val p = st.aralikDk.coerceAtLeast(1) * 60_000L; return System.currentTimeMillis() / p != st.sonDegisim / p }
    const val DEGIS = "com.bizozdenkiz.kilit.DEGIS"
    /** Bir sonraki değişim anına alarm kurar: telefon uykudayken de uyanıp görseli ve sözü değiştirir (servis kapatılsa bile). */
    fun alarmKur(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? android.app.AlarmManager ?: return
        val pi = android.app.PendingIntent.getBroadcast(ctx, 7, Intent(ctx, Acilis::class.java).setAction(DEGIS), android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val st = Store(ctx)
        val kilit = kilitResimli(ctx) && st.hedef != Store.HEDEF_ANA && st.uygulandi && !pr(ctx).getBoolean("baskasiAldi", false)
        ekranAlarmi(ctx)
        if (!st.aktif && !kilit) { am.cancel(pi); return }
        val simdi = System.currentTimeMillis()
        var an = Long.MAX_VALUE
        if (st.aktif) { val p = st.aralikDk.coerceAtLeast(1) * 60_000L; an = (simdi / p + 1) * p + 5_000L }
        // Kilit resmi servis kapatılsa da eskimesin: en geç 15 dakikada bir ve sıradaki vakit girince yenilenir.
        if (kilit) { an = minOf(an, simdi + 15 * 60_000L); runCatching { an = minOf(an, simdi - simdi % 60_000L + Vakit.sonraki(ctx).kalanDk * 60_000L + 2_000L) } }
        runCatching {
            // Tam zamanlı alarm, telefonun kapattığı servisi arka planda yeniden başlatma hakkı da verir.
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, an, pi)
            else am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, an, pi)
        }
    }
    const val EKRAN = "com.bizozdenkiz.kilit.EKRAN"
    /** Bildirimli servis olmadan kilit resmi: telefonu uyandırmayan dakikalık alarm. Ekran kapalıyken bekler, ekran açılınca hemen gelir;
     *  böylece kilitteki vakit ve kalan süre ekran her açıldığında ve kilit ekranı açık durdukça yenilenir. */
    fun ekranAlarmi(ctx: Context) { runCatching {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val pi = android.app.PendingIntent.getBroadcast(ctx, 8, Intent(ctx, Acilis::class.java).setAction(EKRAN), android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val st = Store(ctx)
        if (!kilitResimli(ctx) || st.hedef == Store.HEDEF_ANA || !st.uygulandi || pr(ctx).getBoolean("baskasiAldi", false) || SaatServisi.gerekli(ctx)) { am.cancel(pi); return }
        val an = (System.currentTimeMillis() / 60_000L + 1) * 60_000L + 300L
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExact(android.app.AlarmManager.RTC, an, pi) else am.set(android.app.AlarmManager.RTC, an, pi)
    } }
    /** [ekranAlarmi] gelince: telefon açık ve kilitsizken dokunulmaz; kilit ekranı görünüyorsa ya da ekran kapalıysa resim basılır, o sırada görünmeyen ana ekrandaki kart da yenilenir.
     *  Ekran kapalıyken Android bu alarmı seyrekleştirir (önce 2, sonra 15 dakika, sonra saatte bir). O anda basılmazsa hemen ardından açılan ekranda eski süre kalırdı. */
    fun ekranOlayi(ctx: Context) {
        val kilitli = (ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true
        val acik = (ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive == true
        if (kilitli || !acik) kilideBas(ctx, anaDa = true)
    }
    /** Alarm ve saatlik iş: değişim zamanı geldiyse yeni görsel/söz, gelmediyse kilit resmindeki vakit ve kalan süre yenilenir. */
    fun tazele(ctx: Context) {
        val st = Store(ctx); val kilit = kilitResimli(ctx) && st.hedef != Store.HEDEF_ANA
        if (st.aktif && degisimZamani(st)) { uygula(ctx, true); if (kilit) kilideBas(ctx, true) }
        else if (kilit && st.uygulandi) kilideBas(ctx, anaDa = true)
        runCatching { Widgetlar.guncelle(ctx) }
    }
}

class DegisimIsi(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    // Saat servisi çalışıyorsa değişimi o yapar; iş yalnızca yedek (servis kapalıysa ya da telefon servisi kapattıysa).
    override fun doWork(): Result = runCatching {
        runCatching { Vakit.gerekirseCek(applicationContext) }
        runCatching { Konum.arkadaTazele(applicationContext) }
        Alarmlar.kur(applicationContext)
        Degistirici.tazele(applicationContext)
        runCatching { Degistirici.alarmKur(applicationContext) }
        SaatServisi.guncelle(applicationContext)
    }.fold({ Result.success() }, { Result.retry() })
}

/** Xiaomi/HyperOS kilit resmini canlı tutan ön plan servisi. Android çalışan servis için bildirim zorunlu tutar; bu yüzden yalnız hareketli kilit ekranı
 *  (ekran kapanma olayını duymak için) açıkken ya da kullanıcı ayarlardan istediğinde çalışır. Yoksa işi [Degistirici.ekranAlarmi] ve [Degistirici.alarmKur] yapar.
 *   Telefon canlı duvar kâğıdını kilitte göstermediği ve arka planı kapattığı için
 *  saat/tarih kilit resmine basılıdır: ekran açılınca/kapanınca, gün değişince ve kilit ekranı açıkken her dakika yeniden basılır.
 *  Otomatik değişim açıksa görsel ve söz de burada (saat başı) değişir; WorkManager yedek olarak kalır. */
class SaatServisi : Service() {
    private val is_ = Executors.newSingleThreadExecutor()
    private val konumIs = Executors.newSingleThreadExecutor()
    private val alici = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { isle(i?.action) }
    }
    private fun isle(a: String?) {
        val ctx = this
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val kilitli = km?.isKeyguardLocked == true; val acik = pm?.isInteractive == true
        KilitParallax.olay(ctx, a)
        is_.execute { runCatching {
            val st = Store(ctx)
            // Duvar kâğıdını başka uygulama değiştirdiyse dokunma, servisi durdur (en son eklenen kalır).
            if (Degistirici.baskasiAldi(ctx)) { SaatServisi.guncelle(ctx); return@runCatching }
            val kilitResim = Degistirici.kilitResimli(ctx) && st.hedef != Store.HEDEF_ANA
            if (st.aktif) {
                // Son değişim zamanı kalıcı (ayarlarda): telefon servisi kapatıp yeniden başlatsa da saat başı değişim kaçmaz.
                if (Degistirici.degisimZamani(st)) { Degistirici.uygula(ctx, true); if (kilitResim) Degistirici.kilideBas(ctx, true); alarm(); return@runCatching }
            }
            if (a == Intent.ACTION_DATE_CHANGED || a == null || a == Intent.ACTION_SCREEN_ON) runCatching { Vakit.gerekirseCek(ctx) }
            if (a == Intent.ACTION_TIME_TICK || a == Intent.ACTION_SCREEN_ON) runCatching { Widgetlar.dakika(ctx) }
            if (!kilitResim) return@runCatching
            if (KilitParallax.oncelikli(a)) { if (a == Intent.ACTION_SCREEN_ON) alarm(); return@runCatching }
            val olay = a == Intent.ACTION_SCREEN_OFF || a == Intent.ACTION_SCREEN_ON || a == Intent.ACTION_DATE_CHANGED || a == Intent.ACTION_TIME_CHANGED || a == Intent.ACTION_TIMEZONE_CHANGED || a == null
            // Ekran açılıp kapanırken aynı dakikada ikinci kez basılmaz; saat, tarih ya da saat dilimi değiştiyse her durumda basılır.
            if (olay || (a == Intent.ACTION_TIME_TICK && (kilitli && acik))) Degistirici.kilideBas(ctx, olay && a != Intent.ACTION_SCREEN_ON && a != Intent.ACTION_SCREEN_OFF, anaDa = a == Intent.ACTION_SCREEN_OFF)
            if (olay) alarm()
        } }
        // Konum ayrı sırada bulunur (12 saniyeye kadar sürebilir); ilçe değiştiyse kilit resmi yeni vakitlerle hemen basılır.
        if (a == Intent.ACTION_SCREEN_ON || a == Intent.ACTION_USER_PRESENT || a == null) konumIs.execute { runCatching {
            if (Konum.arkadaTazele(ctx) && Degistirici.kilitResimli(ctx) && Store(ctx).hedef != Store.HEDEF_ANA) Degistirici.kilideBas(ctx, true) } }
    }
    private fun alarm() { runCatching { Degistirici.alarmKur(this) } }
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm?.createNotificationChannel(NotificationChannel(KANAL, "Kilit ekranı saati", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        val ac = android.app.PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, KANAL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Huzur Vakti")
            .setContentText(if (KilitParallax.etkin(this)) "Hareketli kilit ekranı açık" else "Kilit ekranı güncel tutuluyor").setContentIntent(ac).setShowWhen(false).setVisibility(Notification.VISIBILITY_SECRET).build()
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        }
        val f = IntentFilter().apply { listOf(Intent.ACTION_TIME_TICK, Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT, Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED).forEach { addAction(it) } }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(alici, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(alici, f)
        isle(null)
        runCatching { Degistirici.alarmKur(this) }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int { basliyor = false
        if (!gerekli(this)) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() { runCatching { unregisterReceiver(alici) }; is_.shutdown(); konumIs.shutdown(); super.onDestroy() }
    companion object {
        const val KANAL = "saat"
        /** Başlatma istendi ama servis henüz kurulmadı: bu arada durdurulursa Android uygulamayı çökertir; servis kurulunca gerekmiyorsa kendisi kapanır. */
        @Volatile private var basliyor = false
        fun gerekli(ctx: Context): Boolean { val st = Store(ctx); return KilitParallax.etkin(ctx) || st.saatServisi && Degistirici.kilitResimli(ctx) && st.hedef != Store.HEDEF_ANA && !ctx.getSharedPreferences("kilit", Context.MODE_PRIVATE).getBoolean("baskasiAldi", false) }
        /** Ayarlara göre servisi başlatır ya da durdurur. Arka plandan başlatma yasaksa sessizce geçer. */
        fun guncelle(ctx: Context) {
            val i = Intent(ctx, SaatServisi::class.java)
            if (gerekli(ctx)) { basliyor = true; runCatching { ctx.startForegroundService(i) }.onFailure { basliyor = false } } else if (!basliyor) runCatching { ctx.stopService(i) }
            Degistirici.ekranAlarmi(ctx)
        }
    }
}

/** Telefon açılınca otomatik değişim yeniden zamanlanır ve saat servisi başlar. */
class Acilis : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == KilitParallax.ALINDI) { KilitParallax.devret(c); return }
        if (i.action == Degistirici.EKRAN) {
            val pr = goAsync()
            Thread { runCatching { Degistirici.ekranOlayi(c) }; Degistirici.ekranAlarmi(c); pr.finish() }.start(); return
        }
        if (i.action == Alarmlar.CAL) { runCatching { Alarmlar.calistir(c) }; return }
        if (i.action == Intent.ACTION_MY_PACKAGE_REPLACED) Kisayollar.kur(c)
        Alarmlar.kur(c) // telefon açıldı, uygulama güncellendi, saat ya da saat dilimi değişti
        if (i.action == Intent.ACTION_TIME_CHANGED || i.action == Intent.ACTION_TIMEZONE_CHANGED) return
        if (i.action == Degistirici.DEGIS) {
            val pr = goAsync()
            Thread {
                // Önce servis: tam zamanlı alarmın verdiği başlatma hakkı birkaç saniye sürer.
                runCatching { SaatServisi.guncelle(c) }; runCatching { Degistirici.tazele(c) }
                runCatching { Degistirici.alarmKur(c) }; pr.finish()
            }.start()
            return
        }
        // Güncellemeden önceki kayıtlarda yanlışlıkla "başka uygulama aldı" kalmış olabilir; kilitteki resim hâlâ bizimse sürdürülür.
        runCatching { Degistirici.zamanla(c) }; SaatServisi.guncelle(c)
    }
}

/** Şarjdayken çalışan ekran koruyucu: saat ve söz her dakika yenilenir, görsel/söz saat başı değişir. */
class SaatDream : DreamService() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var iv: ImageView
    private var sonSaat = -1
    private val tik = object : Runnable { override fun run() { ciz(); h.postDelayed(this, 60_000L - System.currentTimeMillis() % 60_000L) } }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isFullscreen = true; isInteractive = false
        iv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        setContentView(iv)
    }
    override fun onDreamingStarted() { super.onDreamingStarted(); h.post(tik) }
    override fun onDreamingStopped() { h.removeCallbacks(tik); super.onDreamingStopped() }

    private fun ciz() {
        val st = Store(this)
        val saat = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val gl = st.gorseller(); val sl = st.sozler()
        if (saat != sonSaat) {
            if (sonSaat != -1) { st.gIndex = st.sec(gl, { it.acik }, st.gorselRastgele, st.gIndex)
                st.sIndex = st.sec(sl, { it.acik && (!st.yalnizDogrulanmis || it.durum == "v") }, st.sozRastgele, st.sIndex) }
            sonSaat = saat
        }
        val stilEski = st.saatStili
        if (stilEski == Store.SAAT_YOK) st.saatStili = Store.SAAT_DIJITAL
        val w = iv.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val hh = iv.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        iv.setImageBitmap(Cizici.ciz(this, w, hh, gl.getOrNull(st.gIndex), sl.getOrNull(st.sIndex), st))
        st.saatStili = stilEski
    }
}

/** Parallax canlı duvar kâğıdı: telefon eğildikçe arka plan hafifçe kayar, saat ve söz katmanı ters yönde daha az kayar (derinlik etkisi). */
/**
 * Derinlik (3B parallax): fotoğraftaki kişi cihaz üzerinde (ML Kit, internet gerekmez) arka plandan ayrılır.
 * Ön katman = kişi, arka katman = kişinin yeri komşu renklerle doldurulmuş fotoğraf. Telefon eğildikçe ikisi farklı hızda kayar.
 * Kişi bulunamazsa (manzara vb.) yalnızca arka plan kayar.
 */
object Derinlik {
    /** Derinlik ağı: 0 = arka plan, 1 = kişi. Resim kesilmez; ağ üzerinde yumuşakça bükülür, bu yüzden şapka/saç/omuz kopmaz. */
    class On(private val d: FloatArray) {
        private val v = FloatArray(d.size * 2)
        /** [b]'yi (x,y,w,h) kutusuna çizer: arka plan (dx,dy) kadar, kişi bunun ON_KAYMA katı kadar kayar. */
        fun ciz(c: Canvas, b: Bitmap, x: Float, y: Float, w: Float, h: Float, dx: Float, dy: Float, p: Paint, guc: Float = 1f) {
            var i = 0
            for (r in 0..AY) for (s in 0..AX) { val o = 1f - (1f - ON_KAYMA) * guc * d[i]; v[i * 2] = x + w * s / AX + dx * o; v[i * 2 + 1] = y + h * r / AY + dy * o; i++ }
            c.drawBitmapMesh(b, AX, AY, v, 0, null, 0, p)
        }
    }
    private const val AX = 24; private const val AY = 48
    private val onbellek = object : android.util.LruCache<String, Any>(16) {}
    private val bos = Any()
    private val ayirici by lazy { Segmentation.getClient(SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build()) }

    /** Görüntünün kaba parmak izi: aynı görsel ve yerleşim için ayırma tekrar yapılmaz (dakikalık yenilemede pil harcamaz). */
    private fun iz(b: Bitmap): String {
        val k = Bitmap.createScaledBitmap(b, 12, 24, true); val p = IntArray(12 * 24); k.getPixels(p, 0, 12, 0, 0, 12, 24); if (k !== b) k.recycle()
        var hsh = 17L; p.forEach { hsh = hsh * 31 + ((it shr 4) and 0x0F0F0F) }; return "${b.width}x${b.height}:$hsh"
    }

    /** Fotoğraftaki kişinin derinlik ağı; kişi yoksa null (resim tek parça kayar). [a] değişmez. */
    fun ayir(a: Bitmap): On? {
        val anahtar = iz(a)
        val d = (onbellek.get(anahtar) ?: (runCatching { maske(a) }.getOrNull() ?: bos).also { onbellek.put(anahtar, it) }) as? FloatArray ?: return null
        return On(d)
    }

    private fun maske(a: Bitmap): FloatArray? {
        val sh = 512; val sw = maxOf(8, (sh * a.width / a.height.toFloat()).toInt())
        val k = Bitmap.createScaledBitmap(a, sw, sh, true)
        val sonuc = Tasks.await(ayirici.process(InputImage.fromBitmap(k, 0)), 15, TimeUnit.SECONDS)
        if (k !== a) k.recycle()
        val mw = sonuc.width; val mh = sonuc.height
        val buf = sonuc.buffer.apply { rewind() }.asFloatBuffer()
        // Dörtte bir ölçekte kişi alanı (emin olunmayan şapka/saç dahil)
        val w = (sw + 3) / 4; val h = sh / 4; val kisi = FloatArray(w * h); var alan = 0
        for (y in 0 until sh) for (x in 0 until sw) {
            val q = buf.get((y * mh / sh).coerceIn(0, mh - 1) * mw + (x * mw / sw).coerceIn(0, mw - 1))
            if (q > .5f) alan++
            if (q > .25f) kisi[(y / 4) * w + x / 4] = 1f
        }
        val oran = alan / (sw * sh).toFloat()
        if (oran < .02f || oran > .85f) return null
        // Bolca genişletilip yumuşatılır: kişi tek parça hareket eder, geçiş arka planda erir.
        val g = bulanik(genislet(kisi, w, h, 9), w, h, 4)
        return FloatArray((AX + 1) * (AY + 1)) {
            val fx = (it % (AX + 1)) * (w - 1f) / AX; val fy = (it / (AX + 1)) * (h - 1f) / AY
            val ix = fx.toInt(); val iy = fy.toInt(); val ix2 = minOf(ix + 1, w - 1); val iy2 = minOf(iy + 1, h - 1); val tx = fx - ix; val ty = fy - iy
            (g[iy * w + ix] * (1 - tx) + g[iy * w + ix2] * tx) * (1 - ty) + (g[iy2 * w + ix] * (1 - tx) + g[iy2 * w + ix2] * tx) * ty
        }
    }

    private fun genislet(v: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val a = FloatArray(v.size); val b = FloatArray(v.size)
        for (y in 0 until h) for (x in 0 until w) { var m = 0f; for (xx in maxOf(0, x - r)..minOf(w - 1, x + r)) m = maxOf(m, v[y * w + xx]); a[y * w + x] = m }
        for (y in 0 until h) for (x in 0 until w) { var m = 0f; for (yy in maxOf(0, y - r)..minOf(h - 1, y + r)) m = maxOf(m, a[yy * w + x]); b[y * w + x] = m }
        return b
    }
    private fun bulanik(v: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        var a = v
        repeat(2) { val b = FloatArray(a.size)
            for (y in 0 until h) for (x in 0 until w) { var s = 0f
                // Kenarda uçtaki değer sürdürülür (resmin altına inen gövde kenarda yavaşlamaz)
                for (dy in -r..r) for (dx in -r..r) s += a[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
                b[y * w + x] = s / ((2 * r + 1) * (2 * r + 1)) }
            a = b }
        return a
    }
}

/** Önizleme resmi: derinlik ağı varsa kişi arka plandan az kayar. */
class DerinIv(ctx: Context) : ImageView(ctx) {
    var resim: Bitmap? = null; var on: Derinlik.On? = null
    private val fp = Paint(Paint.FILTER_BITMAP_FLAG)
    override fun onDraw(c: Canvas) {
        val b = resim; val o = on
        if (b == null || o == null) { super.onDraw(c); return }
        val tx = translationX / scaleX; val ty = translationY / scaleY
        o.ciz(c, b, -tx, -ty, width.toFloat(), height.toFloat(), tx, ty, fp)
    }
}

/** Parallax hareketi: yerçekimi sensöründen eğim; taban yavaşça (≈6 sn) yeni duruşa uyar, böylece telefon nasıl tutulursa tutulsun hareket devam eder. */
/** Telefon eğimi → kayma miktarı (-1..1). Sensör gürültüsü süzülür, sınırda sert durma yerine yumuşak doygunluk (tanh) kullanılır,
 *  görüntü her karede zamana bağlı yumuşatmayla hedefe yaklaşır: sensör olay hızından ve kare atlamalarından bağımsız, sıçramasız hareket. */
class Egim {
    private var gx = Float.NaN; private var gy = 0f
    private var bx = 0f; private var by = 0f
    private var hx = 0f; private var hy = 0f
    private var sonBesle = 0L; private var sonAdim = 0L
    var x = 0f; private set
    var y = 0f; private set
    fun besle(ex: Float, ey: Float) {
        val t = System.nanoTime()
        if (gx.isNaN()) { gx = ex; gy = ey; bx = ex; by = ey; sonBesle = t; return }
        val dt = ((t - sonBesle) / 1e9f).coerceIn(0f, .25f); sonBesle = t
        // Ham sensör alçak geçiren süzgeçten geçer (titreme gider), referans duruş birkaç saniyede yavaşça yeni tutuşa uyar.
        val a = 1f - kotlin.math.exp(-dt / .07f); gx += (ex - gx) * a; gy += (ey - gy) * a
        val b = 1f - kotlin.math.exp(-dt / 8f); bx += (gx - bx) * b; by += (gy - by) * b
        hx = kotlin.math.tanh((gx - bx) / 1.4f); hy = kotlin.math.tanh((gy - by) / 1.4f)
    }
    /** Bir görüntü karesi ilerletir; hareket sürüyorsa true. */
    fun adim(): Boolean {
        val t = System.nanoTime()
        val dt = if (sonAdim == 0L) .016f else ((t - sonAdim) / 1e9f).coerceIn(0f, .1f); sonAdim = t
        val k = 1f - kotlin.math.exp(-dt / .15f)
        x += (hx - x) * k; y += (hy - y) * k
        return abs(hx - x) > .0008f || abs(hy - y) > .0008f
    }
    /** Görünmezken bekleyen zaman farkı atlanır (geri dönüşte sıçrama olmaz). */
    fun durakla() { sonAdim = 0L }
    fun sifirla() { x = 0f; y = 0f; hx = 0f; hy = 0f; gx = Float.NaN; sonAdim = 0L }
}
/** Eğim sensörü: telefonda yerçekimi sensörü (el titremesinden arınmış), yoksa ivmeölçer. Emülatör testi ivmeölçeri zorlayabilir. */
fun egimSensoru(ctx: Context, sm: SensorManager?): Sensor? {
    val ivme = ctx.getSharedPreferences("kilit", Context.MODE_PRIVATE).getBoolean("ivmeSensoru", false)
    return (if (ivme) null else sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
}
/** Arka plan büyütmesi (kayma payı): Az / Orta / Çok. Ön katman (kişi) arka planın bu oranı kadar kayar. */
fun parallaxPay(st: Store) = if (st.parallaxAcik) floatArrayOf(1.08f, 1.12f, 1.16f)[st.parallaxGuc.coerceIn(1, 3) - 1] else 1f
const val ON_KAYMA = .4f
/** Derinlik yalnız kullanıcının kendi fotoğraflarında: hazır cami görsellerinde kişi yok, ama kişi bulucu 51 görselin 15'inde kubbe/sütunu kişi sanıp
 *  o bölgeyi yarı hızda kaydırıyordu (arka planın bir kısmı donuk görünüyordu). */
fun derinlikVar(st: Store, g: Gorsel?) = st.parallaxAcik && st.derinlik && g?.uri != null && !g.uri.startsWith("asset:")

class ParallaxDuvar : WallpaperService() {
    override fun onCreateEngine(): Engine = Motor()

    inner class Motor : Engine(), SensorEventListener {
        private val h = Handler(Looper.getMainLooper())
        private val is_ = Executors.newSingleThreadExecutor()
        private var sm: SensorManager? = null
        private var arkaB: Bitmap? = null; private var ustB: Bitmap? = null; private var onK: Derinlik.On? = null
        private val egim = Egim()
        @Volatile private var hareket = true
        private var w = 0; private var hg = 0
        /** Kareye bağlı çizim (Choreographer): ekran tazeleme hızında, yalnızca hareket sürerken çalışır. */
        private var gorunur = false; private var kareBekliyor = false
        private val kare = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(n: Long) { kareBekliyor = false; val devam = egim.adim(); ciz(); if (devam && gorunur) kareIste() }
        }
        private fun kareIste() { if (!kareBekliyor) { kareBekliyor = true; android.view.Choreographer.getInstance().postFrameCallback(kare) } }
        private fun kareDurdur() { android.view.Choreographer.getInstance().removeFrameCallback(kare); kareBekliyor = false; egim.durakla() }
        private val gecikmeli = Runnable { hazirla() }
        private fun yakinda() { h.removeCallbacks(gecikmeli); h.postDelayed(gecikmeli, 300) }
        /** Ayar değişince (saat stili, görsel, yerleşim) hemen yeniden çizilir. */
        private val kilitYenile = Runnable { kilitBas(true) }
        private fun kilitBas(zorla: Boolean = false) { runCatching { is_.execute { runCatching { Degistirici.kilideBas(this@ParallaxDuvar, zorla) } } } }
        private fun kilitModuAcik() = !isPreview && Degistirici.kilitResimli(this@ParallaxDuvar)
        private val ayarDinle = SharedPreferences.OnSharedPreferenceChangeListener { _, ad -> if (ad in Degistirici.KAYIT_ANAHTARLARI) return@OnSharedPreferenceChangeListener; yakinda(); if (kilitModuAcik()) { h.removeCallbacks(kilitYenile); h.postDelayed(kilitYenile, 1500) } }
        /** Kilit açılınca/ekran açılınca: kilit ekranında saat gizli, ana ekranda görünür. */
        private var kilitModu = false
        private val alici = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                kilitModu = when (i?.action) {
                    Intent.ACTION_SCREEN_OFF -> true
                    Intent.ACTION_USER_PRESENT -> false
                    else -> (getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true
                }
                // Ekran kapanırken kilit görünümü hemen hazırlanır; açılışta telefon saatiyle çakışmaz.
                if (i?.action == Intent.ACTION_SCREEN_OFF) { h.removeCallbacks(gecikmeli); hazirla() } else yakinda()
                // Xiaomi: kilit ekranı resmi ekran kapanınca/açılınca ve kilit açıkken her dakika başında güncel saatle yeniden basılır.
                if (kilitModuAcik()) {
                    h.removeCallbacks(kilitDakika)
                    if (i?.action != Intent.ACTION_USER_PRESENT) { kilitBas(); if (i?.action == Intent.ACTION_SCREEN_ON) h.postDelayed(kilitDakika, 60_000L - System.currentTimeMillis() % 60_000L + 300) }
                }
            }
        }

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            getSharedPreferences("kilit", Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(ayarDinle)
            val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT) }
            runCatching { if (Build.VERSION.SDK_INT >= 33) registerReceiver(alici, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(alici, f) }
            // Kilit ekranında ayrı bir sabit resim varsa kaldırılır: kilit ekranını da bu canlı duvar kâğıdı (dönen ibreler) çizer.
            if (!isPreview && Degistirici.baskasiAldi(this@ParallaxDuvar)) return
            if (kilitModuAcik()) kilitBas(true)
            else if (!isPreview) runCatching { val wm = WallpaperManager.getInstance(this@ParallaxDuvar); if (wm.getWallpaperId(WallpaperManager.FLAG_LOCK) >= 0) wm.clear(WallpaperManager.FLAG_LOCK); Degistirici.kimlikKaydet(this@ParallaxDuvar) }
        }
        private val dakika = object : Runnable { override fun run() { hazirla(); h.postDelayed(this, 60_000L - System.currentTimeMillis() % 60_000L) } }
        /** Kilit ekranı açıkken (Xiaomi kilit resmi) saat her dakika başında yenilenir. */
        private val kilitDakika = object : Runnable { override fun run() {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            val pm = getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            if (km?.isKeyguardLocked == true && pm?.isInteractive == true) { kilitBas(); h.postDelayed(this, 60_000L - System.currentTimeMillis() % 60_000L + 300) }
        } }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height); w = width; hg = height; hazirla()
        }
        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) { super.onSurfaceRedrawNeeded(holder); if (arkaB == null) hazirla() else ciz() }
        override fun onVisibilityChanged(visible: Boolean) {
            gorunur = visible
            if (visible) {
                sm = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                hareket = Store(this@ParallaxDuvar).parallaxAcik
                val s = if (hareket) egimSensoru(this@ParallaxDuvar, sm) else null
                if (s != null) sm?.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
                h.removeCallbacks(dakika); h.post(dakika)
            } else { sm?.unregisterListener(this); h.removeCallbacks(dakika); kareDurdur() }
        }
        override fun onDestroy() {
            kareDurdur(); sm?.unregisterListener(this); h.removeCallbacks(dakika); h.removeCallbacks(gecikmeli); h.removeCallbacks(kilitDakika); h.removeCallbacks(kilitYenile); is_.shutdown()
            getSharedPreferences("kilit", Context.MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(ayarDinle)
            runCatching { unregisterReceiver(alici) }
            super.onDestroy()
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        override fun onSensorChanged(e: SensorEvent) {
            if (!hareket) { sm?.unregisterListener(this); return }
            egim.besle(e.values[0], e.values[1])
            if (gorunur) kareIste()
        }
        private fun hazirla() {
            if (w == 0 || hg == 0) return
            val ww = w; val hh = hg
            is_.execute {
                runCatching {
                    val ctx = this@ParallaxDuvar; val st = Store(ctx); val gl = st.gorseller(); val sl = st.sozler()
                    if (st.gIndex !in gl.indices) st.gIndex = st.sec(gl, { it.acik }, st.gorselRastgele, -1)
                    if (st.sIndex !in sl.indices) st.sIndex = st.sec(sl, { it.acik }, st.sozRastgele, -1)
                    val g = gl.getOrNull(st.gIndex); val s = sl.getOrNull(st.sIndex)
                    hareket = st.parallaxAcik
                    // Xiaomi düzeni: ana ekran da önizleme ve kilit ekranıyla birebir aynı çizilir (aynı xiaomiKilit kodu).
                    val xd = Degistirici.kilitResimli(ctx) && st.xiaomiDuzen
                    val k = parallaxPay(st)
                    val kilitli = kilitModu || (ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true
                    val saatli = !kilitli || st.kilitSaati
                    val a: Bitmap; val u: Bitmap
                    if (xd) {
                        // Önizlemeyle aynı çizim; takvim ve söz üst katmanda sabit kalır, fotoğraf telefon eğildikçe kayar.
                        u = Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888)
                        Cizici.ogeUst.set(Canvas(u))
                        val tam = try { Cizici.xiaomiKilit(ctx, ww, hh, g, s, st, false) } finally { Cizici.ogeUst.set(null) }
                        a = if (k > 1f) Bitmap.createScaledBitmap(tam, (ww * k).toInt(), (hh * k).toInt(), true).also { if (it !== tam) tam.recycle() } else tam
                    } else {
                        a = Cizici.ciz(ctx, (ww * k).toInt(), (hh * k).toInt(), g, s, st, saatCiz = saatli, katman = 1, ibre = true, kilit = kilitli)
                        u = Cizici.ciz(ctx, ww, hh, g, s, st, saatCiz = saatli, katman = 2, kilit = kilitli)
                    }
                    // Derinlik: kişi ayrı katmana alınır (hareket kapalıysa gerek yok)
                    val on = if (hareket && derinlikVar(st, g)) Derinlik.ayir(a) else null
                    h.post { if (!hareket) egim.sifirla(); val eskiA = arkaB; val eskiU = ustB
                        arkaB = a; ustB = u; onK = on; ciz()
                        if (eskiA !== a) eskiA?.recycle(); if (eskiU !== u) eskiU?.recycle() }
                }
            }
        }
        private fun ciz() {
            val a = arkaB ?: return; val u = ustB ?: return
            val holder = surfaceHolder
            val c = runCatching { holder.lockHardwareCanvas() }.getOrNull() ?: runCatching { holder.lockCanvas() }.getOrNull() ?: return
            try {
                c.drawColor(Color.BLACK)
                val mx = (a.width - w) / 2f; val my = (a.height - hg) / 2f
                val dx = egim.x * mx; val dy = -egim.y * my
                val fp = Paint(Paint.FILTER_BITMAP_FLAG)
                onK?.ciz(c, a, -mx, -my, a.width.toFloat(), a.height.toFloat(), dx, dy, fp) ?: c.drawBitmap(a, -mx + dx, -my + dy, fp)
                c.drawBitmap(u, -dx * .25f, -dy * .25f, fp)
            } finally { holder.unlockCanvasAndPost(c) }
        }
    }
}

/** Uygulama içi arayüz teması (kilit ekranı temalarından ayrı). */
data class UiTema(val ad: String, val zemin: IntArray, val kart: Int, val cerceve: Int, val yazi: Int, val soluk: Int,
    val vurgu: Int, val vurgu2: Int, val vurguYazi: Int, val menu: Int, val menuSec: Int, val menuSecYazi: Int,
    val yaricap: Int, val acik: Boolean, val parilti: Boolean, val ikonRenk: IntArray)

object UiTemalar {
    /** Listeden kaldırılan tema (Cumhuriyet). Kayıtlı tema numaraları kaymasın diye yeri durur, seçilemez. */
    const val KALDIRILAN = 4
    val secilebilir get() = liste.indices - KALDIRILAN
    private fun c(s: Long) = s.toInt()
    val liste = listOf(
        UiTema("Neon Cam", intArrayOf(c(0xFF4B2BD6), c(0xFF1B1550), c(0xFF0D0B24)), c(0x1FFFFFFF), c(0x33FFFFFF), c(0xFFFFFFFF), c(0xFFB9B5E6),
            c(0xFF6D5DFC), c(0xFFB44CF0), c(0xFFFFFFFF), c(0xEE14103A), c(0xFF7C5CFF), c(0xFFFFFFFF), 22, false, true,
            intArrayOf(c(0xFF3B82F6), c(0xFF8B5CF6), c(0xFFEC4899), c(0xFF2A2560))),
        UiTema("Gece Premium", intArrayOf(c(0xFF1A1A1D), c(0xFF0E0E10), c(0xFF0B0B0C)), c(0xFF1B1B1E), c(0x18FFFFFF), c(0xFFF5F5F5), c(0xFF8E8E93),
            c(0xFFEA4A1F), c(0xFFF59E0B), c(0xFFFFFFFF), c(0xF01C1C1F), c(0xFFF5F5F5), c(0xFF111111), 20, false, false,
            intArrayOf(c(0xFF2A2A2E), c(0xFF2A2A2E), c(0xFF2A2A2E), c(0xFFF97316))),
        UiTema("Koyu Ayar", intArrayOf(c(0xFF000000), c(0xFF000000), c(0xFF000000)), c(0xFF1C1C1E), c(0x14FFFFFF), c(0xFFFFFFFF), c(0xFF8E8E93),
            c(0xFF5B3DF5), c(0xFF7B61FF), c(0xFFFFFFFF), c(0xF21C1C1E), c(0xFF3A3A3C), c(0xFFFFFFFF), 16, false, false,
            intArrayOf(c(0xFF2C2C2E), c(0xFF2C2C2E), c(0xFF2C2C2E), c(0xFF5B3DF5))),
        UiTema("Açık Cam", intArrayOf(c(0xFFEEF0FF), c(0xFFF7F2FF), c(0xFFE9F0FF)), c(0xD9FFFFFF), c(0xFFFFFFFF), c(0xFF1D1B3A), c(0xFF6B6A8A),
            c(0xFF6366F1), c(0xFF8B5CF6), c(0xFFFFFFFF), c(0xEBFFFFFF), c(0xFFE4E6FF), c(0xFF4F46E5), 22, true, false,
            intArrayOf(c(0xFF6366F1), c(0xFF8B5CF6), c(0xFFEC4899), c(0xFFF59E0B))),
        UiTema("Cumhuriyet", intArrayOf(c(0xFF1D2B52), c(0xFF0B1426), c(0xFF070D1A)), c(0x17FFFFFF), c(0x4DD4AF37), c(0xFFF8F4EA), c(0xFFA9B1C6),
            c(0xFFE30A17), c(0xFFA50E22), c(0xFFFFFFFF), c(0xEE0D1830), c(0xFFE30A17), c(0xFFFFFFFF), 18, false, true,
            intArrayOf(c(0xFFE30A17), c(0xFF1D2B52), c(0xFF1D2B52), c(0xFFD4AF37))),
        // Kullanıcının ChatGPT'de hazırladığı 5 soft tema (Sedef Bahçesi, Gül Şafağı, Çini İncisi, Kum ve Zeytin, Leylak Huzuru)
        UiTema("Sedef Bahçesi", intArrayOf(c(0xFFF7F3EF), c(0xFFF4F0EA), c(0xFFEEE6DC)), c(0xF2FFFFFF), c(0xFFDCD9C6), c(0xFF26392B), c(0xFF6F7A68),
            c(0xFF3F5E45), c(0xFF6F8F62), c(0xFFFFFFFF), c(0xF5FBFAF4), c(0xFF2F4A35), c(0xFFFFFFFF), 22, true, false,
            intArrayOf(c(0xFFE3EAD9), c(0xFFE3EAD9), c(0xFFE3EAD9), c(0xFFE3EAD9))),
        UiTema("Gül Şafağı", intArrayOf(c(0xFFF5E6E4), c(0xFFF2DEDC), c(0xFFEAC8C5)), c(0xF2FFF8F8), c(0xFFEBC9D0), c(0xFF4A1F2E), c(0xFF8A6470),
            c(0xFF7E2E4A), c(0xFFB0587A), c(0xFFFFFFFF), c(0xF5FFF6F7), c(0xFF7E2E4A), c(0xFFFFFFFF), 22, true, false,
            intArrayOf(c(0xFFF6DCE2), c(0xFFF6DCE2), c(0xFFF6DCE2), c(0xFFF6DCE2))),
        UiTema("Çini İncisi", intArrayOf(c(0xFFE2EEF2), c(0xFFD8E9EE), c(0xFFBFDBE3)), c(0xF5FFFFFF), c(0xFFC9DFE3), c(0xFF183B44), c(0xFF5D7C83),
            c(0xFF1C6774), c(0xFF3D93A0), c(0xFFFFFFFF), c(0xF5F7FCFC), c(0xFF1C6774), c(0xFFFFFFFF), 22, true, false,
            intArrayOf(c(0xFFDCEEF1), c(0xFFDCEEF1), c(0xFFDCEEF1), c(0xFFDCEEF1))),
        UiTema("Kum ve Zeytin", intArrayOf(c(0xFFF6ECE0), c(0xFFF3E5D6), c(0xFFEBD5BC)), c(0xF2FFFBF3), c(0xFFE2D2B4), c(0xFF3A3020), c(0xFF7D6E55),
            c(0xFF5F6E34), c(0xFF8C9A55), c(0xFFFFFFFF), c(0xF5FFF9EE), c(0xFF5F6E34), c(0xFFFFFFFF), 22, true, false,
            intArrayOf(c(0xFFEFE3CB), c(0xFFEFE3CB), c(0xFFEFE3CB), c(0xFFEFE3CB))),
        UiTema("Leylak Huzuru", intArrayOf(c(0xFFE7E3F3), c(0xFFDFD9F0), c(0xFFCBC1E6)), c(0xF2FFFFFF), c(0xFFD6CEEC), c(0xFF2B2856), c(0xFF6E6A93),
            c(0xFF545299), c(0xFF8B85C9), c(0xFFFFFFFF), c(0xF5F9F7FE), c(0xFF545299), c(0xFFFFFFFF), 22, true, false,
            intArrayOf(c(0xFFE7E1F6), c(0xFFE7E1F6), c(0xFFE7E1F6), c(0xFFE7E1F6))),
        // Altıncı şablon: koyu yeşil, krem, altın. Bütün süsleri uygulamanın kendi çizimleri (res/drawable/zumrut_*, zi_*).
        UiTema("Zümrüt Huzur", intArrayOf(c(0xFFFCF6EC), c(0xFFF9F1E4), c(0xFFF3E6D2)), c(0xFAFFFDF9), c(0xFFEADFCB), c(0xFF23382F), c(0xFF7A776A),
            c(0xFF1F4A3C), c(0xFF35695A), c(0xFFFFFFFF), c(0xFAFFFBF4), c(0xFF1F4A3C), c(0xFFFFFFFF), 24, true, false,
            intArrayOf(c(0xFFF4EAD6), c(0xFFF4EAD6), c(0xFFF4EAD6), c(0xFFF4EAD6)))
    )
}

class MainActivity : AppCompatActivity() {
    private lateinit var st: Store
    private lateinit var t: UiTema
    private lateinit var sayfaKutu: LinearLayout
    private lateinit var kaydir: ScrollView
    private lateinit var menuView: View
    private var sablon: Sablon? = null // kullanıcının şablon temalarından biri seçiliyse
    private var ustBosluk = 0
    private var sayfa = 0
    private var onizleme: ImageView? = null
    private var onizlemeUst: ImageView? = null
    private var sm: SensorManager? = null
    private val egim = Egim()
    /** Ana sayfadaki önizlemede parallax: telefon eğildikçe arka plan kayar, saat/söz katmanı ters yönde az kayar. */
    private val dinleyici = object : SensorEventListener {
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        override fun onSensorChanged(e: SensorEvent) {
            val iv = onizleme ?: return; val u = onizlemeUst ?: return
            egim.besle(e.values[0], e.values[1]); egim.adim()
            val mx = iv.width * (iv.scaleX - 1f) / 2f; val my = iv.height * (iv.scaleY - 1f) / 2f
            val tx = egim.x * mx; val ty = -egim.y * my
            // Yarım pikselden küçük değişimde yeniden çizilmez: ekran boşa yenilenmez (pil) ve arayüz boşta kalır.
            if (abs(tx - iv.translationX) < .5f && abs(ty - iv.translationY) < .5f) return
            iv.translationX = tx; iv.translationY = ty
            iv.invalidate()
            u.translationX = -iv.translationX * .25f; u.translationY = -iv.translationY * .25f
        }
    }
    override fun onResume() {
        super.onResume(); KilitParallax.donus(this); val parallaxSordu = KilitParallax.sor(this)
        sm = getSystemService(SENSOR_SERVICE) as? SensorManager
        if (st.parallaxAcik) egimSensoru(this, sm)?.let { sm?.registerListener(dinleyici, it, SensorManager.SENSOR_DELAY_GAME) }
        // Geri dönüldüğünde geri sayım ve kıble pusulası yeniden başlar
        if (duraklatildi && (sayfa == 0 || sayfa == 7 || sayfa == 9 || sayfa == 14 || sayfa == 20)) { duraklatildi = false; yenile() }
        if (duraklatildi && sayfa in 17..18) { duraklatildi = false; if (Kaza.gizli(this) && !kazaSoruldu) yenile() }
        // İzin telefonun ayarlarından verildiyse (uygulamada hiç seçim yapılmadan) otomatik konum kendiliğinden açılır
        if (!Konum.secildi(this) && Konum.izinVar(this)) Konum.otomatikAyarla(this, true)
        if (Konum.otomatik(this) && Konum.izinVar(this) && Konum.zamaniGeldi(this)) konumBul(false)
        uyariDenetle()
        if (intent.action == Intent.ACTION_MAIN) { guncelKalsinSor(); otoHatirlat(); soruIzni(); if (!parallaxSordu) kilitEzanSor() }
        if (sonucGoster && sonucPencere?.isShowing != true) birakSonucu()
        // Saat isteniyor ama canlı duvar kâğıdımız kurulu değilse kilit ekranında saat görünmez: her açılışta bir kez hatırlat.
        val canli = runCatching { WallpaperManager.getInstance(this).wallpaperInfo?.packageName == packageName }.getOrDefault(false)
        if (!canliSoruldu && !canli && !Degistirici.kilitResimli(this) && st.saatStili != Store.SAAT_YOK && !intent.hasExtra("tamEkranTema") && !intent.hasExtra("widgetTest") && !intent.hasExtra("secGorsel") && !intent.hasExtra("sayfa") && !intent.hasExtra("uiTema") && !intent.hasExtra("kilitSaati")) {
            canliSoruldu = true
            AlertDialog.Builder(this).setTitle("Kilit ekranında saat görünmüyor")
                .setMessage("Saat ve takvim kartları ile dönen ibreler yalnızca canlı duvar kâğıdında çizilir. Şu an telefonda sabit resim var.\n\nKurulum ekranında \"Ana ekran ve kilit ekranı\" seçin.")
                .setPositiveButton("Canlı saati kur") { _, _ -> parallaxKur() }.setNegativeButton("Sonra", null).show()
        }
    }
    /** Duvar kâğıdını başka uygulama değiştirdiyse bu uygulama durmuştur: kart Ana ve Görseller sayfasında çıkar, düzelince kaybolur. */
    private fun uyariDenetle() { if (::kaydir.isInitialized && (sayfa == 0 || sayfa == 1) && (st.uygulandi && Degistirici.baskasiAldi(this)) != uyariVar) yenile() }
    private var canliSoruldu = false
    private var duraklatildi = false
    override fun onPause() { duraklatildi = true; sm?.unregisterListener(dinleyici); kibleDurdur(); dinletDur(); sayac.removeCallbacksAndMessages(null); runCatching { Widgetlar.guncelle(applicationContext) }; super.onPause() }
    private val konumIzni = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) { konumBul(true); arkaKonumIste() } else { akisBitti(); Konum.izinYok(this); yenile()
            if (shouldShowRequestPermissionRationale(android.Manifest.permission.ACCESS_COARSE_LOCATION)) Toast.makeText(this, "Konum izni verilmedi; konumu elle seçebilirsiniz", Toast.LENGTH_LONG).show()
            else AlertDialog.Builder(this).setTitle("Konum izni kapalı").setMessage("Telefon izin penceresini artık göstermiyor. Açılacak ekranda İzinler > Konum bölümünden \"Her zaman izin ver\" seçin; geri dönünce konum kendiliğinden bulunur.")
                .setPositiveButton("Ayarları aç") { _, _ -> runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))) } }.setNegativeButton("Sonra", null).show() } }
    private val arkaKonumIzni = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (sayfa == 4) yenile(); akisBitti() }
    /** İzin pencereleri üst üste açılmasın: pil sorusu konum soruları bitince gelir. */
    private var pilSirada = false
    private fun akisBitti() { if (pilSirada) { pilSirada = false; pilAyari() } }
    /** Uygulama kapalıyken de (ekran açılınca) konum okunabilsin diye "Her zaman izin ver" ekranını açar. */
    private fun arkaKonumIste() {
        if (Build.VERSION.SDK_INT < 29 || Konum.arkaIzin(this) || !Konum.izinVar(this)) { akisBitti(); return }
        AlertDialog.Builder(this).setTitle("Konum hep güncel kalsın")
            .setMessage("Başka bir ilçeye gittiğinizde kilit ekranındaki vakitler uygulamayı açmadan değişsin diye, açılacak ekranda \"Her zaman izin ver\" seçin.\n\nKonum telefonda ilçeyi bulmak için kullanılır; vakit sitesine yalnızca ilçe numarası gider.")
            .setPositiveButton("Devam") { _, _ -> runCatching { arkaKonumIzni.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) } }.setNegativeButton("Sonra") { _, _ -> akisBitti() }.setOnCancelListener { akisBitti() }.show()
    }
    /** Bir kez sorulur: konum kendiliğinden bulunsun mu, telefon uygulamayı arka planda kapatmasın mı? */
    private var soruAcik = false
    private fun guncelKalsinSor() {
        val pr = getSharedPreferences("kilit", MODE_PRIVATE)
        val konum = !Konum.otomatik(this); val pil = !(getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
        if (soruAcik || pr.getBoolean("izinSoruldu", false) || (!konum && !pil)) return
        // Ekran yeniden kurulursa (tema, ekran boyutu) pencere kaybolur: yalnız kullanıcı cevap verince "soruldu" yazılır.
        soruAcik = true
        fun bitti() { soruAcik = false; pr.edit().putBoolean("izinSoruldu", true).apply() }
        AlertDialog.Builder(this).setTitle("Vakitler kendiliğinden güncellensin")
            .setMessage("Kilit ekranındaki sıradaki vakit ve kalan süre ekran açıldıkça yenilenir. Bunun aksamaması için:\n\n" +
                (if (konum) "• Konumunuz otomatik bulunsun (şu an elle seçili: ${Vakit.yerAdi(this)})\n" else "") +
                (if (pil) "• Telefon, uygulamayı arka planda kapatmasın (pil kısıtlaması kalksın)\n" else "") +
                (if (Degistirici.xiaomi) "\nXiaomi'de ayrıca Ayarlar sayfamızdaki \"Otomatik başlatmaya izin ver\" satırını açın." else ""))
            .setPositiveButton("Aç") { _, _ -> bitti()
                pilSirada = pil
                if (konum) { Konum.otomatikAyarla(this, true); if (Konum.izinVar(this)) { konumBul(true); arkaKonumIste() } else konumIzni.launch(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION)) } else akisBitti() }
            .setNegativeButton("Sonra") { _, _ -> bitti() }.setOnCancelListener { bitti() }.show()
    }
    /** Ezan sayfası kilit ekranında açılamıyorsa eksik izni ister: izin yokken telefon sayfayı ancak kilit açılınca gösterir. */
    private fun kilitEzanSor() {
        if (soruAcik) return
        val ne = EzanKontrol.kilitEksik(this) ?: return; if (!EzanKontrol.kilitSorulabilir(this)) return
        soruAcik = true
        AlertDialog.Builder(this).setTitle("Ezan sayfası kilit ekranında açılsın")
            .setMessage("Telefon şu an buna izin vermiyor; sayfa ancak kilidi açınca görünür.\n\n" + when (ne) {
                EzanKontrol.Is.XIAOMI_KILIT -> "Açılacak ekranda şu iki izni \"İzin ver\" yapın:\n\n• Kilit ekranında görüntüle\n• Arka planda çalışırken yeni pencereler açın"
                EzanKontrol.Is.TAM_EKRAN -> "Açılacak ekranda Huzur Vakti için tam ekran bildirim iznini açın."
                else -> "Açılacak ekranda, varsa \"Kilit ekranında göster\" ve \"Arka planda açılır pencere\" izinlerini açın." })
            .setPositiveButton("Ayarı aç") { _, _ -> soruAcik = false; kilitIzinAc(ne) }.setNegativeButton("Sonra") { _, _ -> soruAcik = false }.setOnCancelListener { soruAcik = false }.show()
    }
    private fun kilitIzinAc(ne: EzanKontrol.Is) { EzanKontrol.kilitGosterildi(this); ezanDuzelt(ne) }
    /** Konum izni verilmiş ama uygulamadaki düğme kapalı kalmışsa bir kez sorulur. */
    private fun otoHatirlat() {
        if (soruAcik || !Konum.hatirlatilmali(this)) return
        soruAcik = true
        AlertDialog.Builder(this).setTitle("Otomatik konum kapalı")
            .setMessage("Telefonda konum izni verilmiş, ancak uygulamadaki \"Konumu otomatik bul\" kapalı. Bu yüzden vakitler ${Vakit.yerAdi(this)} için gösteriliyor.\n\nAçılsın mı?")
            .setPositiveButton("Aç") { _, _ -> soruAcik = false; Konum.otomatikAyarla(this, true); konumBul(true) }
            .setNegativeButton("Elle seçili kalsın") { _, _ -> soruAcik = false; Konum.otomatikAyarla(this, false) }.setOnCancelListener { soruAcik = false }.show()
    }
    private val konumIs = Executors.newSingleThreadExecutor() // başka işler (vakit indirme, resim çizme) konumu bekletmesin
    /** Otomatik konumu bulur; elle istendiyse sonucu gösterir. */
    private fun konumBul(goster: Boolean) {
        if (goster) Toast.makeText(this, "Konum bulunuyor…", Toast.LENGTH_SHORT).show()
        konumIs.execute { val eski = Vakit.ilceId(this) + Vakit.yerAdi(this)
            val m = runCatching { Konum.bul(applicationContext) }.getOrDefault("Konum alınamadı")
            val degisti = eski != Vakit.ilceId(this) + Vakit.yerAdi(this)
            runOnUiThread { if (isFinishing || isDestroyed) return@runOnUiThread
                if (goster && Konum.hata(this) == Konum.KAPALI) konumAc() else if (goster) Toast.makeText(this, m.replaceFirstChar { it.titlecase(Locale("tr")) }, Toast.LENGTH_LONG).show()
                if (sayfa == 4 || (degisti && sayfa == 0)) yenile(); if (degisti) yeniden() } }
    }
    private fun konumAc() { AlertDialog.Builder(this).setTitle("Telefonun konumu kapalı")
        .setMessage("İzin verilmiş olsa da telefonun konum özelliği kapalıyken yeriniz bulunamaz. Açılacak ekranda konumu açın; geri dönünce ilçeniz kendiliğinden bulunur.")
        .setPositiveButton("Konumu aç") { _, _ -> runCatching { startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) } }.setNegativeButton("Sonra", null).show() }
    private var temaKutu: LinearLayout? = null
    private var sozKategori = "Tümü"
    private val arka = Executors.newSingleThreadExecutor()
    private val kucukHavuz = Executors.newFixedThreadPool(3) // Görseller sayfasındaki küçük resimler paralel açılır
    private val dp get() = resources.displayMetrics.density

    private val SIKLIK = listOf(15, 30, 60, 180, 1440)
    private val SIKLIK_AD = listOf("15 dakika", "30 dakika", "Saat başı", "3 saat", "Günlük")
    private val HEDEF_AD = listOf("Kilit ekranı", "Ana ekran", "İkisi birden")
    private val SAAT_AD = listOf("Kapalı", "Dijital", "Analog", "Takvim yaprağı", "Dev rakam")

    private val gorselSec = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        val l = st.gorseller()
        uris.forEach { u ->
            runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            l.add(Gorsel("u${System.nanoTime()}", u.lastPathSegment?.substringAfterLast('/')?.take(24) ?: "Görselim", u.toString(), -1))
        }
        st.kaydetGorseller(l); st.gIndex = l.size - 1; yenile()
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        onBackPressedDispatcher.addCallback(this, geriKuran)
        st = Store(this)
        if (intent.hasExtra("kilitYuz")) KilitParallax.yuzOnce(this, intent.getBooleanExtra("kilitYuz", true)) // test
        if (intent.hasExtra("kilitOrtu")) KilitParallax.ayarla(this, intent.getBooleanExtra("kilitOrtu", false)) // test
        if (intent.hasExtra("kilitEngelTest")) getSharedPreferences("kilit", MODE_PRIVATE).edit().putInt("kilitEngelTest", intent.getIntExtra("kilitEngelTest", 0)).commit() // test
        if (intent.hasExtra("uiTema")) { st.uiTema = intent.getIntExtra("uiTema", 0); VakitKart.temayaUy(this, st.uiTema) }
        if (intent.hasExtra("sayfa")) sayfa = intent.getIntExtra("sayfa", 0)
        // Test/kısayol ekstraları (emülatör testleri bunları kullanır)
        // Test: APK içindeki bir görseli uygulama klasörüne kopyalayıp "kullanıcının eklediği görsel" gibi ekler (galeriden seçmenin yerine).
        intent.getStringExtra("ekleTest")?.let { ad -> runCatching {
            val f = java.io.File(filesDir, "test_" + ad.substringAfterLast('/')); varlikAc(this, ad).use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            val l = st.gorseller(); val u = Uri.fromFile(f).toString(); if (l.none { it.uri == u }) l.add(Gorsel("u${System.nanoTime()}", "Benim fotoğrafım", u, -1)); st.kaydetGorseller(l); st.gIndex = l.indexOfFirst { it.uri == u } } }
        // Duvar kâğıdı değişince Android renkleri yeniler ve ekranı baştan kurar: kullanıcı bulunduğu sayfada ve yerde kalır.
        b?.let { sayfa = it.getInt("sayfa", sayfa); kuranSure = it.getInt("kuranSure", kuranSure); kuranBas = it.getInt("kuranBas", kuranBas); ilkKaydir = it.getInt("kaydir", 0); gunSec = it.getInt("gunSec", 0); kazaGeri = it.getInt("kazaGeri", 0); runCatching { kazaGun = java.time.LocalDate.parse(it.getString("kazaGun")); kazaAy = java.time.LocalDate.parse(it.getString("kazaAy")) }; ayKayma = it.getInt("ayKayma", 0); imsakiye = it.getBoolean("imsakiye"); it.getString("taslak")?.let { j -> taslak = runCatching { Alarm.oku(JSONObject(j)) }.getOrNull() } }
        if (sayfa in 15..16 && taslak == null) { val x = intent.getStringExtra("alarmDuzen")?.let { Alarmlar.bul(this, it) }; if (x != null) taslak = x else sayfa = 14 }
        // Test: verilen alarmı açar ve verilen saniye sonra çaldırır
        if (b == null) intent.getStringExtra("alarmAc")?.split(',')?.forEach { id -> Alarmlar.bul(this, id)?.let { Alarmlar.yaz(this, it.copy(acik = true)) } }
        if (intent.getBooleanExtra("soruKapali", false)) NamazSor.ayarla(this, "sor", false) // test: öteki denemelerde soru araya girmesin
        if (b == null && intent.hasExtra("soruDene")) NamazSor.dene(this, intent.getIntExtra("sn", 10) * 1000L, intent.getIntExtra("soruDene", NamazSor.SOR), intent.getIntExtra("soruVakit", -1)) // test
        if (b == null) intent.getStringExtra("alarmDene")?.let { id -> Alarmlar.bul(this, id)?.let { Alarmlar.tekKur(this, it, intent.getIntExtra("sn", 10) * 1000L) } }
        // Test: dinî gün sayfası türle (ör. R), aylık takvim ay kaymasıyla ya da imsakiyeyle açılır
        if (b == null) { intent.getStringExtra("dgun")?.firstOrNull()?.let { c -> gunSec = DiniGunler.hepsi(this).indexOf(DiniGunler.gelecek(this).first { it.tur == c }) }; ayKayma = intent.getIntExtra("ay", 0); imsakiye = intent.getBooleanExtra("imsakiye", false) }
        if (intent.hasExtra("secGorsel")) st.gIndex = intent.getIntExtra("secGorsel", 0)
        // Test: Kur'an sayfası (kuranSure, kuranBas) ve bir ayeti kilit ekranına koyma (kuranKoy "sure:ayet")
        if (b == null && intent.hasExtra("kuranSure")) { kuranSure = intent.getIntExtra("kuranSure", 1); kuranBas = intent.getIntExtra("kuranBas", 0); sayfa = 6 }
        intent.getStringExtra("kuranKoy")?.split(':')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { (s, a) ->
            Kuran.sureler(this)[s]?.firstOrNull { a in it.bas..it.son }?.let { ayetEkle(it, true) } }
        // Test: Görseller sayfası çoklu seçim modunda, verilen sıradaki görseller işaretli
        intent.getStringExtra("isaretle")?.let { v -> val l = st.gorseller(); secimModu = true; v.split(',').mapNotNull { it.toIntOrNull() }.forEach { i -> l.getOrNull(i)?.let { isaretli.add(it.id) } } }
        if (intent.getBooleanExtra("degistir", false)) Thread { runCatching { Degistirici.uygula(applicationContext, false, true) } }.start() // test: saatlik değişim
        if (intent.hasExtra("saatStili")) st.saatStili = intent.getIntExtra("saatStili", Store.SAAT_DIJITAL)
        if (intent.hasExtra("kilitSaati")) st.kilitSaati = intent.getBooleanExtra("kilitSaati", false)
        if (intent.hasExtra("xiaomiDuzen")) st.xiaomiDuzen = intent.getBooleanExtra("xiaomiDuzen", false)
        if (intent.hasExtra("saatServisi")) st.saatServisi = intent.getBooleanExtra("saatServisi", false)
        // Test: seçili görselin saatini elle yerleştirir ("x" gibi geçersiz değer sıfırlar)
        intent.getStringExtra("serbestSoz")?.let { v -> st.gorseller().getOrNull(st.gIndex)?.let { gg -> st.kaydetSerbestSoz(gg.id, v.split(',').mapNotNull { x -> x.toFloatOrNull() }.takeIf { it.size == 3 }?.toFloatArray()) } }
        intent.getStringExtra("serbest")?.let { v -> st.gorseller().getOrNull(st.gIndex)?.let { gg -> st.kaydetSerbest(gg.id, v.split(',').mapNotNull { x -> x.toFloatOrNull() }.takeIf { it.size == 3 }?.toFloatArray()) } }
        // Test: canlı duvar kâğıdını sabit renkle değiştirir; kilit resmini yalnızca saat servisi günceller.
        if (intent.getBooleanExtra("statikDuvar", false)) runCatching { val bb = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF203040.toInt()) }; WallpaperManager.getInstance(this).setBitmap(bb, null, true, WallpaperManager.FLAG_SYSTEM) }
        // Test: kilit ekranına başka bir uygulama resim koymuş gibi (kaydı tutulmaz)
        if (intent.getBooleanExtra("yabanciKilit", false)) runCatching { val bb = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF802020.toInt()) }; WallpaperManager.getInstance(this).setBitmap(bb, null, true, WallpaperManager.FLAG_LOCK) }
        if (intent.hasExtra("yaziTipi")) Yazi.ayarla(this, intent.getIntExtra("yaziTipi", 0)) // test
        if (intent.getBooleanExtra("ayniKilit", false)) Thread { runCatching { val (w, h) = ekranBoyu(this); WallpaperManager.getInstance(this).setBitmap(Cizici.xiaomiKilit(this, w, h, st.gorseller().getOrNull(st.gIndex), st.sozler().getOrNull(st.sIndex), st, false), null, true, WallpaperManager.FLAG_LOCK) } }.start() // test: telefon aynı resmi yeni kimlikle kaydetmiş gibi
        if (intent.hasExtra("kilitResmi")) getSharedPreferences("kilit", MODE_PRIVATE).edit().putBoolean("kilitResmi", intent.getBooleanExtra("kilitResmi", false)).commit()
        if (intent.hasExtra("ivmeSensoru")) getSharedPreferences("kilit", MODE_PRIVATE).edit().putBoolean("ivmeSensoru", intent.getBooleanExtra("ivmeSensoru", false)).commit() // test: emülatörde eğim ivmeölçerden
        if (intent.hasExtra("telSaat")) st.telSaat = intent.getIntExtra("telSaat", 0)
        if (intent.getBooleanExtra("eskiDegisim", false)) st.sonDegisim = 1L // test: son değişim çok eski (servis yeniden başlamış gibi)
        if (intent.hasExtra("vkStil")) VakitKart.ayarla(this, intent.getIntExtra("vkStil", 0), intent.getIntExtra("vkPalet", -1), intent.getIntExtra("vkOpak", 100)) // test: vakit kartı görünümü
        if (intent.hasExtra("saatBoyut")) st.saatBoyut = intent.getIntExtra("saatBoyut", 2)
        if (intent.getBooleanExtra("uygula", false)) { st.hedef = Store.HEDEF_IKISI
            Thread { runCatching { Degistirici.uygula(this, false, true) }; runCatching { Degistirici.zamanla(this) }; runCatching { SaatServisi.guncelle(this) }; runOnUiThread { finish() } }.start(); return }
        if (intent.getBooleanExtra("otoKonum", false)) { Konum.otomatikAyarla(this, true); getSharedPreferences("vakit", MODE_PRIVATE).edit().putLong("otoSon", 0L).commit() } // test
        intent.getStringExtra("duzenKopyala")?.let { v -> st.gorseller().getOrNull(st.gIndex)?.let { gg -> duzeniKopyala(gg, v.toIntOrNull() ?: 0) } } // test
        if (intent.getBooleanExtra("widgetTest", false)) { widgetOnizle(); return }
        if (intent.hasExtra("tamEkranTema")) { tamEkran(intent.getIntExtra("tamEkranTema", 0)); return }
        runCatching { Degistirici.zamanla(this) }; SaatServisi.guncelle(this); Alarmlar.kur(this); Kisayollar.kur(this)
        arka.execute { if (runCatching { Vakit.gerekirseCek(applicationContext) }.isSuccess) runOnUiThread { if (sayfa == 0 || sayfa == 4) yenile() else if (sayfa == 1) onizle() } }
        kur()
        if (ilkKaydir > 0) kaydir.post { kaydir.scrollTo(0, ilkKaydir) }
        if (b != null && parallaxBekliyor) window.decorView.post { parallaxKur() }
        if (intent.getBooleanExtra("duzenle", false)) st.gorseller().getOrNull(st.gIndex)?.let { gg -> window.decorView.post { duzenleyici(gg) } }
    }

    private var ilkKaydir = 0
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("sayfa", sayfa); o.putInt("kuranSure", kuranSure); o.putInt("kuranBas", kuranBas); o.putInt("gunSec", gunSec); o.putInt("kazaGeri", kazaGeri); o.putString("kazaGun", kazaGun.toString()); o.putString("kazaAy", kazaAy.toString()); o.putInt("ayKayma", ayKayma); o.putBoolean("imsakiye", imsakiye); taslak?.let { o.putString("taslak", it.json().toString()) }; if (::kaydir.isInitialized) o.putInt("kaydir", kaydir.scrollY) }
    /** Bütün ekranı seçili arayüz temasıyla yeniden kurar. */
    private fun kur() {
        TemaAna.sifirla()
        t = UiTemalar.liste[st.uiTema.coerceIn(0, UiTemalar.liste.size - 1)]; sablon = Sablon.al(this, st.uiTema)
        val sb = sablon; val sablonAna = sb != null && sayfa == 0; val ozelAna = ozelTema && sayfa == 0
        if (ustBosluk == 0) ustBosluk = resources.getIdentifier("status_bar_height", "dimen", "android").let { if (it > 0) resources.getDimensionPixelSize(it) else 0 }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT; window.navigationBarColor = Color.TRANSPARENT
        // Geri/ana ekran/son uygulamalar tuşlu telefonlar: kenara oturan menünün zemini tuşların arkasını zaten doldurur; yüzen menüde sistemin perdesi kalır ki kayan yazılar tuşlara karışmasın
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = yuzenMenu
        WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = t.acik && !(zumrut && sayfa in yesilTepe); isAppearanceLightNavigationBars = t.acik }
        // Kilitli kaza sayfası son uygulamalar listesindeki küçük resimde görünmez
        val kazaOrt = sayfa in 17..18 && Kaza.kilitli(this); if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!kazaOrt) else window.setFlags(if (kazaOrt) android.view.WindowManager.LayoutParams.FLAG_SECURE else 0, android.view.WindowManager.LayoutParams.FLAG_SECURE)
        val gl = st.gorseller(); val sl = st.sozler()
        if (st.gIndex !in gl.indices) st.gIndex = st.sec(gl, { it.acik }, false, -1)
        if (st.sIndex !in sl.indices) st.sIndex = st.sec(sl, { it.acik }, false, -1)
        val kok = FrameLayout(this).apply { background = if (sb != null && sablonAna) android.graphics.drawable.ColorDrawable(t.zemin[2]) else if (ozelAna && st.uiTema == 0) android.graphics.drawable.ColorDrawable(TemaCizim.ZEMIN_GECE) else GradientDrawable(if (sb != null || st.uiTema == 4) GradientDrawable.Orientation.TOP_BOTTOM else GradientDrawable.Orientation.TL_BR, t.zemin) }
        sayfaKutu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipToPadding = false; setPadding(px(18), px(40), px(18), px(130)) }
        kaydir = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(sayfaKutu) }
        // Yeşil tepe kayıp gidince saat ve pil simgeleri krem zeminde okunsun diye koyulaşır
        if (zumrut && sayfa in yesilTepe) kaydir.setOnScrollChangeListener { _, _, y, _, _ -> val koyu = y > (zumUst?.height ?: 0) - ustBosluk - px(30)
            WindowCompat.getInsetsController(window, window.decorView).let { if (it.isAppearanceLightStatusBars != koyu) it.isAppearanceLightStatusBars = koyu } }
        kok.addView(kaydir, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // Sayfa kayınca saat ve pil simgelerinin arkası dolar, yazılar üst üste binmez
        val tepe = View(this).apply { setBackgroundColor(if (st.uiTema == 0 && sayfa == 0) TemaCizim.gokyuzu(5)[0] else t.zemin[0]); alpha = 0f }
        if (ozelTema) { kok.addView(tepe, FrameLayout.LayoutParams(MATCH_PARENT, ustBosluk)); kaydir.setOnScrollChangeListener { _, _, y, _, _ -> tepe.alpha = (y / px(24).toFloat()).coerceIn(0f, 1f) } }
        menuView = menuOlustur()
        if (sb != null || zumrut || (ozelTema && !yuzenMenu)) kok.addView(menuView, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        else kok.addView(menuView, FrameLayout.LayoutParams(MATCH_PARENT, px(66), Gravity.BOTTOM).apply { setMargins(px(16), 0, px(16), px(18)) }) // yüzen menü
        ViewCompat.setOnApplyWindowInsetsListener(kok) { _, ins ->
            val s = ins.getInsets(WindowInsetsCompat.Type.systemBars()); kok.setPadding(s.left, 0, s.right, 0) // yatayda tuşlar yandadır
            val ustDegisti = ustBosluk != s.top; ustBosluk = s.top; if (ozelTema && ustDegisti) { tepe.layoutParams.height = s.top; tepe.requestLayout() }; if (ozelAna && ustDegisti) kaydir.post { yenile() }
            sayfaKutu.setPadding(px(18), if (sablonAna || ozelAna || (sb != null && sayfa == 7) || (zumrut && (sayfa == 0 || sayfa in yesilTepe))) 0 else s.top + px(14), px(18), s.bottom + px(130)); (sayfaKutu.getChildAt(0) as? SablonView)?.ust = s.top
            zumUst?.let { it.setPadding(it.paddingLeft, s.top + px(12), it.paddingRight, it.paddingBottom) }
            if (zumrut) menuView.setPadding(px(4), px(7), px(4), s.bottom + px(5)) else if (ozelTema && !yuzenMenu) { menuView.setPadding(menuView.paddingLeft, 0, menuView.paddingRight, s.bottom); menuView.layoutParams.height = px(TemaAna.MENU_BOY) + s.bottom; menuView.requestLayout() } else (menuView as? SablonMenu)?.let { it.alt = s.bottom } ?: run { (menuView.layoutParams as FrameLayout.LayoutParams).bottomMargin = s.bottom + px(14); menuView.requestLayout() }; ins }
        setContentView(kok)
        sayfaCiz()
    }
    private val geriKuran = object : androidx.activity.OnBackPressedCallback(true) {
        override fun handleOnBackPressed() { when (sayfa) { 6 -> { sayfa = 5; kur() }; 5 -> { sayfa = 2; kur() }; 7, 8, 9 -> { sayfa = 0; kur() }; 10 -> { sayfa = 3; kur() }; 14 -> { sayfa = 4; kur() }; 19 -> git(3); 20 -> git(14); 15 -> { sayfa = 14; kur() }; 16 -> { sayfa = 15; kur() }; 17 -> git(kazaGeri); 18 -> git(17); 11, 13 -> { sayfa = 4; kur() }; 12 -> { sayfa = 11; kur() }
            else -> { isEnabled = false; onBackPressedDispatcher.onBackPressed(); isEnabled = true } } }
    }

    private fun yenile() { val y = kaydir.scrollY; sayfaKutu.removeAllViews(); sayfaCiz(); kaydir.post { kaydir.scrollTo(0, y) } }

    private fun sayfaCiz() {
        onizleme = null; onizlemeUst = null; temaKutu = null
        sayac.removeCallbacksAndMessages(null); kibleDurdur(); dinletDur(); zumUst = null
        when (sayfa) { 1 -> gorselSayfa(); 2 -> sozSayfa(); 3 -> ayarSayfa(); 4 -> vakitSayfa(); 5 -> kuranSayfa(); 6 -> sureSayfa(); 7 -> kibleSayfa(); 8 -> zikirSayfa(); 9 -> widgetSayfa(); 10 -> kartSayfa(); 11 -> diniGunler(); 12 -> diniGun(); 13 -> aylikTakvim(); 14 -> alarmSayfa(); 15 -> alarmDuzenle(); 16 -> sesSayfa(); 17 -> kazaSayfa(); 18 -> kazaEski(); 19 -> soruSayfa(); 20 -> ezanKontrolSayfa(); else -> anaSayfa() }
    }

    // ---------- Alt menü ----------
    private fun menuOlustur(): View {
        if (zumrut) return zumMenu()
        val hedef = intArrayOf(0, 1, 2, 4, 3); val sec = when (sayfa) { 1 -> 1; 2, 5, 6 -> 2; 4, 20, in 11..16 -> 3; 3, 10, 19 -> 4; 17, 18 -> if (kazaGeri == 3) 4 else 0; else -> 0 }
        if (ozelTema) return TemaAna.menu(this, st.uiTema, sec) { i -> if (sayfa != hedef[i]) { sayfa = hedef[i]; secimModu = false; isaretli.clear(); kur() } }
        sablon?.let { sb ->
            return SablonMenu(this, sb, listOf("Ana", "Görseller", "Ayet/Hadis", "Vakitler", "Ayarlar"), sec) { i -> if (sayfa != hedef[i]) { sayfa = hedef[i]; secimModu = false; isaretli.clear(); kur() } } }
        val m = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(px(6), px(6), px(6), px(6))
            background = sekil(t.menu, 40, t.cerceve); elevation = px(12).toFloat() }
        listOf(Triple("🏠", "Ana", 0), Triple("🖼️", "Görseller", 1), Triple("📖", "Ayet/Hadis", 2), Triple("🕌", "Vakitler", 4), Triple("⚙️", "Ayarlar", 3)).forEach { (ik, ad, i) ->
            val sec = i == sayfa || (i == 2 && sayfa in 5..6) || (i == 0 && sayfa in 7..9) || (i == 3 && (sayfa == 10 || sayfa == 19)) || (i == 4 && (sayfa in 11..16 || sayfa == 20))
            val o = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                if (sec) { background = if (t.parilti) gradyan(t.vurgu, t.vurgu2, 40) else sekil(t.menuSec, 40); if (t.parilti) parilt(this) }
                setOnClickListener { if (sayfa != i) { sayfa = i; secimModu = false; isaretli.clear(); kur() } } }
            o.addView(yazi(ik, 16f).apply { gravity = Gravity.CENTER; alpha = if (sec) 1f else .6f })
            o.addView(yazi(ad, 10.5f, if (sec) t.menuSecYazi else t.soluk, sec).apply { gravity = Gravity.CENTER })
            m.addView(o, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { marginStart = px(2); marginEnd = px(2) })
        }
        return m
    }

    // ---------- Ana ----------
    private fun anaSayfa() {
        anaUst()
        uyariKarti()
        yaklasanKarti()
        bolum("Hızlı işlemler")
        val h = LinearLayout(this)
        listOf("🖼️" to "Görsel ekle", "✍️" to "Metin ekle", "🌙" to "Ekran koruyucu", "🔀" to "Karıştır").forEachIndexed { i, (ik, ad) ->
            val k = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setOnClickListener { hizli(i) } }
            val daire = (if (ozelTema) Simge.gorunum(this, intArrayOf(Simge.GORSEL, Simge.YAZI, Simge.AY, Simge.KARISTIR)[i], if (st.uiTema == 3) Color.WHITE else t.yazi).apply { setPadding(px(17), px(17), px(17), px(17)) } else yazi(ik, 22f).apply { gravity = Gravity.CENTER }).apply { background = sekil(t.ikonRenk[i], (t.yaricap * 0.8f).toInt(), t.cerceve); if (t.parilti && i < 3) parilt(this) }
            k.addView(daire, LinearLayout.LayoutParams(px(58), px(58)))
            k.addView(yazi(ad, 11.5f, t.soluk).apply { gravity = Gravity.CENTER; setPadding(0, px(7), 0, 0) })
            h.addView(k, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        ekle(h, 2)
        val bilgi = kart().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(16), px(15), px(16), px(15))
            setOnClickListener { sayfa = 3; kur() } }
        bilgi.addView(yazi("Otomatik değişim", 14.5f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bilgi.addView(yazi(if (st.aktif) sonrakiZaman() else "Kapalı  ›", 14.5f, vurguMetin, true))
        ekle(bilgi, 18)
    }

    /** Kilit ekranının canlı önizlemesi ve ona ait düğmeler (Görseller sayfasının başında). */
    private fun kilitOnizlemesi() {
        bolum("Kilit ekranı önizlemesi")
        altBaslik("Dokunun: tam ekran · basılı tutun: vakit kartını ve ayeti elle taşıyın")
        // Telefon oranında çerçeve: görsel kırpılmadan, kilit ekranında göründüğü gibi
        val dm = resources.displayMetrics
        val (ew, eh) = ekranBoyu(this)
        val oh = minOf((px(230) * eh / ew.toFloat()).toInt(), maxOf(px(280), resources.displayMetrics.heightPixels - px(480))); val ow = (oh * ew / eh.toFloat()).toInt()
        val cerceve = FrameLayout(this).apply { background = sekil(Color.BLACK, 30, t.cerceve); setPadding(px(6), px(6), px(6), px(6))
            setOnClickListener { startActivity(Intent(this@MainActivity, MainActivity::class.java).putExtra("tamEkranTema", st.tema).putExtra("onizleme", true)) }
            setOnLongClickListener { st.gorseller().getOrNull(st.gIndex)?.let { duzenleyici(it) }; true } }
        val ic = FrameLayout(this); yuvarlat(ic, 24)
        val arkaIv = DerinIv(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
        val ustIv = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
        ic.addView(arkaIv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); ic.addView(ustIv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        cerceve.addView(ic, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        if (t.parilti) parilt(cerceve)
        onizleme = arkaIv; onizlemeUst = ustIv
        sayfaKutu.addView(cerceve, LinearLayout.LayoutParams(ow, oh).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = px(14) })
        yatay(hap("Sonraki", false) { sonraki() }, hap("Şimdi uygula", true) { uygula() })
        yatay(hap("Vakit kartının rengi ve görünümü", false) { sayfa = 10; kur() })
        yatay(hap("🧭 Yerleşim", false) { st.gorseller().getOrNull(st.gIndex)?.let { yerlesimDialog(it) } }, hap("✨ Parallax", false) { parallaxKur() })
        parallaxKarti()
        onizle()
    }
    private var uyariVar = false
    /** Kilit resmini başka uygulama değiştirdiyse ne olduğunu ve nasıl geri alınacağını anlatan kart. */
    private fun uyariKarti() {
        uyariVar = st.uygulandi && Degistirici.beklemede(this); if (!uyariVar) return
        val k = kart().apply { setPadding(px(16), px(14), px(16), px(16)) }
        k.addView(yazi("Kilit ekranında başka bir resim var", 16f, t.yazi, true))
        k.addView(yazi("${Degistirici.alinmaSaati(this)}Duvar kâğıdını başka bir uygulama değiştirmiş (örneğin Atatürk Kilit ya da galeri). O resim silinmesin diye Huzur Vakti bekliyor, vakit kartı güncellenmiyor.", 13.5f, t.soluk).apply { setPadding(0, px(4), 0, px(12)) })
        k.addView(hap("Huzur Vakti'ni yeniden koy", true) { uygula() })
        ekle(k, 14)
    }

    // ---------- Yeni ana ekran üst bölümü (tema şablonlarındaki düzen) ----------
    private val sayac = Handler(Looper.getMainLooper())
    private val VAKIT_IKON = arrayOf("🌙", "🌅", "☀️", "🌤️", "🌇", "🌌")
    private fun vdk(s: String) = s.split(':').let { it[0].toInt() * 60 + it[1].toInt() }

    private fun anaUst() {
        val sonSure = getSharedPreferences("kilit", MODE_PRIVATE).getInt("sonSure", 1).coerceIn(1, 114)
        sablon?.let { sb ->
            val v = SablonView(this, sb, t.zemin[2], "${Kuran.sureAdi(sonSure)} Sûresi", Kaza.dugme(this)) { i -> if (i == SablonView.KAZA) { kazaAc(0); return@SablonView }
                sayfa = intArrayOf(3, 7, 8, 9, 6, 1, 4)[i]; if (i == 4) { kuranSure = sonSure; kuranBas = 0 }; kur() }
            v.ust = ustBosluk
            sayfaKutu.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { marginStart = -px(18); marginEnd = -px(18) }); return }
        if (zumrut) { zumAna(sonSure); return }
        if (ozelTema) { temaAna(sonSure); return }
        // Başlık: uygulama adı, konum, ayarlar
        val bas = FrameLayout(this)
        val orta = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        orta.addView(yazi("Huzur Vakti", 28f, t.yazi, true).apply { gravity = Gravity.CENTER })
        orta.addView(yazi("📍 ${Vakit.yerAdi(this)}", 13f, t.soluk).apply { gravity = Gravity.CENTER; setOnClickListener { sayfa = 4; kur() } })
        bas.addView(orta, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        bas.addView(yazi("⚙️", 20f).apply { gravity = Gravity.CENTER; background = sekil(t.kart, 22, t.cerceve); setOnClickListener { sayfa = 3; kur() } },
            FrameLayout.LayoutParams(px(42), px(42), Gravity.END or Gravity.CENTER_VERTICAL))
        ekle(bas, 4)

        // Sıradaki vakit kartı: arkada seçili görsel, solda vakit, sağda kalan süre halkası
        val sn = Vakit.sonraki(this); val g = sn.gun
        val kahraman = FrameLayout(this).apply { setOnClickListener { sayfa = 4; kur() } }; yuvarlat(kahraman, t.yaricap + 4)
        val foto = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(t.vurgu) }
        kahraman.addView(foto, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        kahraman.addView(View(this).apply { background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xD9101810.toInt(), 0x80101810.toInt(), 0x33101810)) },
            FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val sol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(20), px(16), px(8), px(16)) }
        sol.addView(yazi("Sıradaki vakit", 13.5f, 0xE6FFFFFF.toInt()))
        sol.addView(yazi(sn.ad, 34f, Color.WHITE, true))
        sol.addView(yazi(sn.saat, 18f, Color.WHITE, true).apply { setPadding(px(14), px(3), px(14), px(3)); background = sekil(0x40FFFFFF, 20, 0x66FFFFFF) },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = px(4) })
        sol.addView(yazi(if (g.hicri.isNotBlank()) g.hicri else "", 12.5f, 0xCCFFFFFF.toInt()).apply { setPadding(0, px(8), 0, 0) })
        kahraman.addView(sol, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.START).apply { marginEnd = px(152) })
        val halka = HalkaView(this, 0x40FFFFFF, Color.WHITE, Color.WHITE)
        kahraman.addView(halka, FrameLayout.LayoutParams(px(132), px(132), Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = px(16) })
        ekle(kahraman, 14, px(196))
        st.gorseller().getOrNull(st.gIndex)?.uri?.let { u -> arka.execute { val b = runCatching { Cizici.yukle(this, u, 720, 720) }.getOrNull(); if (b != null) runOnUiThread { foto.setImageBitmap(b) } } }
        // Halka saniye saniye: önceki vakitten sıradaki vakte geçen sürenin oranı
        fun guncelle() {
            val simdi = Calendar.getInstance(); val s2 = Vakit.sonraki(this, simdi)
            val kalanSn = maxOf(0, s2.kalanDk * 60 - simdi.get(Calendar.SECOND))
            val bugun = Vakit.gun(this, simdi)
            val toplamDk = if (s2.i > 0 && s2.gun === bugun) vdk(bugun.v[s2.i]) - vdk(bugun.v[s2.i - 1])
                else if (s2.i > 0) vdk(s2.gun.v[s2.i]) - vdk(s2.gun.v[s2.i - 1])
                else 24 * 60 - vdk(bugun.v[5]) + vdk(s2.gun.v[0])
            halka.orta = "%02d:%02d:%02d".format(kalanSn / 3600, kalanSn / 60 % 60, kalanSn % 60)
            halka.oran = 1f - kalanSn / (maxOf(1, toplamDk) * 60f)
        }
        runCatching { guncelle() }
        sayac.post(object : Runnable { override fun run() { if (sayfa != 0) return; runCatching { guncelle() }; sayac.postDelayed(this, 1000) } })

        // Bugünün altı vakti (3x2), sıradaki vurgulu
        val izgara = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (satirNo in 0 until 2) {
            val r = LinearLayout(this)
            for (j in 0 until 3) { val i = satirNo * 3 + j; val sec = i == sn.i
                val h = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(px(6), px(10), px(6), px(10))
                    background = if (sec) gradyan(t.vurgu, t.vurgu2, 16) else sekil(t.kart, 16, t.cerceve); setOnClickListener { sayfa = 4; kur() } }
                h.addView(yazi(VAKIT_IKON[i], 18f).apply { gravity = Gravity.CENTER })
                val yv = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(8), 0, 0, 0) }
                yv.addView(yazi(Vakit.ADLAR[i], 13f, if (sec) t.vurguYazi else t.soluk))
                yv.addView(yazi(g.v[i], 17f, if (sec) t.vurguYazi else t.yazi, true))
                h.addView(yv)
                r.addView(h, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (j > 0) marginStart = px(8) })
            }
            izgara.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (satirNo > 0) topMargin = px(8) })
        }
        ekle(izgara, 12)

        // Kıble · Zikirmatik · Widget
        val kutular = LinearLayout(this)
        listOf(Triple("🕋", "Kıble", 7), Triple("📿", "Zikirmatik", 8), Triple("🧩", "Widget", 9)).forEachIndexed { i, (ik, ad, hedef) ->
            val k = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(px(6), px(14), px(6), px(12))
                background = sekil(t.kart, t.yaricap, t.cerceve); setOnClickListener { sayfa = hedef; kur() } }
            k.addView(yazi(ik, 34f).apply { gravity = Gravity.CENTER; background = sekil(t.ikonRenk[i], 18); setPadding(px(12), px(4), px(12), px(4)) })
            k.addView(yazi(ad, 15f, t.yazi, true).apply { gravity = Gravity.CENTER; setPadding(0, px(8), 0, 0) })
            kutular.addView(k, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = px(10) })
        }
        ekle(kutular, 12)

        // Kur'an okumaya devam et
        val son = getSharedPreferences("kilit", MODE_PRIVATE).getInt("sonSure", 1).coerceIn(1, 114)
        val kd = kart().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(16), px(14), px(16), px(14))
            setOnClickListener { kuranSure = son; kuranBas = 0; sayfa = 6; kur() } }
        kd.addView(yazi("📖", 30f), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = px(14) })
        val kdy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        kdy.addView(yazi("Kur'an okumaya devam et", 15.5f, t.yazi, true))
        kdy.addView(yazi("${Kuran.sureAdi(son)} Sûresi", 13.5f, t.yazi, true).apply { setPadding(px(10), px(2), px(10), px(2)); background = sekil(t.ikonRenk[0], 10) },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = px(5) })
        kd.addView(kdy, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        kd.addView(yazi("›", 22f, t.soluk))
        ekle(kd, 12)
    }

    // ---------- Kıble ----------
    private var kibleSm: SensorManager? = null
    private var kibleDin: SensorEventListener? = null
    private fun kibleDurdur() { kibleDin?.let { kibleSm?.unregisterListener(it) }; kibleDin = null }

    private fun kibleSayfa() {
        val (enlem, boylam) = kibleKonum()
        val aci = Kible.aci(enlem, boylam).toFloat(); val km = Kible.km(enlem, boylam)
        val sapma = android.hardware.GeomagneticField(enlem.toFloat(), boylam.toFloat(), 0f, System.currentTimeMillis()).declination
        val altin = 0xFFC79A45.toInt(); val yesil = 0xFF2E9E4F.toInt(); val kusak = if (t.acik) t.menuSec else t.vurgu; val kz = (t.kart and 0x00FFFFFF) or if (t.acik) 0xF2000000.toInt() else (t.kart and -0x1000000)
        val yer = yazi(Vakit.yerAdi(this), 14f, t.yazi).apply { setCompoundDrawablesWithIntrinsicBounds(IgneSimge(t.yazi, px(17).toFloat()), null, null, null); compoundDrawablePadding = px(3) }
        val bas = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; addView(yazi("Kıble", 36f, t.yazi, true).apply { gravity = Gravity.CENTER }); addView(yer, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)) }
        val sb = sablon
        if (zumrut) zumTepe("Kıble", Vakit.yerAdi(this)) else if (sb == null) ekle(bas, 2) else { val ust = FrameLayout(this); ust.addView(SablonTepe(this, sb), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); ust.addView(bas, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
            sayfaKutu.addView(ust, LinearLayout.LayoutParams(MATCH_PARENT, px(212)).apply { marginStart = -px(18); marginEnd = -px(18) }) }
        // Kemerli çerçeve içinde pusula
        val pus = PusulaView(this, if (t.acik) t.zemin[1] else 0xFFF3E9D2.toInt(), kusak, 0xFFFBF3DF.toInt(), if (t.acik) t.yazi else 0xFF2A2418.toInt(), yesil).apply { kible = aci }
        val kk = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = if (zumrut) sekil(0xFFFFFDF9.toInt(), 28, t.cerceve) else KemerZemin(kz, altin, px(30).toFloat(), px(26).toFloat(), true); setPadding(px(14), px(if (zumrut) 18 else 38), px(14), px(20)) }
        kk.addView(pus, LinearLayout.LayoutParams(MATCH_PARENT, minOf(px(340), resources.displayMetrics.widthPixels - px(64))))
        val durum = yazi("Pusula hazırlanıyor…", 21f, t.yazi, true).apply { gravity = Gravity.CENTER; setPadding(0, px(10), 0, 0) }
        kk.addView(durum)
        kk.addView(yazi("Telefonu yere paralel tutun, ibreyi üstteki işarete getirin", 12.5f, t.soluk).apply { gravity = Gravity.CENTER; setPadding(px(10), px(4), px(10), 0) })
        ekle(kk, if (zumrut) -30 else 6)
        // Açı · uzaklık · yön
        val bilgi = LinearLayout(this)
        val yonAd = listOf("Kuzey", "Kuzeydoğu", "Doğu", "Güneydoğu", "Güney", "Güneybatı", "Batı", "Kuzeybatı")[(Math.round(aci / 45f)) % 8]
        listOf("Kıble açısı" to "%.0f°".format(aci), "Yön" to yonAd, "Kâbe'ye" to "%,.0f km".format(Locale("tr"), km)).forEachIndexed { i, (ad, dg) ->
            val h = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = if (zumrut) sekil(t.kart, 18, t.cerceve) else KemerZemin(kz, altin, px(16).toFloat(), px(9).toFloat()); setPadding(px(4), px(18), px(4), px(12)) }
            h.addView(yazi(ad, 12f, t.soluk).apply { gravity = Gravity.CENTER }); h.addView(yazi(dg, 16.5f, t.yazi, true).apply { gravity = Gravity.CENTER; maxLines = 1; if (dg.length > 8) textSize = 13.5f })
            bilgi.addView(h, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { if (i > 0) marginStart = px(8) }) }
        ekle(bilgi, 10, px(78))
        // Temanın Kâbe ve seccade resmi
        val kabe = if (zumrut) getDrawable(R.drawable.zumrut_kabe) else sablon?.resim("_kabe.webp")?.let { android.graphics.drawable.BitmapDrawable(resources, it) }
        kabe?.let { b ->
            val rk = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = if (zumrut) sekil(t.kart, 24, t.cerceve) else KemerZemin(kz, altin, px(24).toFloat(), 0f); setPadding(px(12), px(12), px(16), px(12)) }
            rk.addView(ImageView(this).apply { setImageDrawable(b); scaleType = ImageView.ScaleType.FIT_CENTER }, LinearLayout.LayoutParams(px(150), px(112)))
            rk.addView(yazi("Açı gerçek kuzeye göredir; pusulanın manyetik sapması düzeltilir.", 13f, t.soluk), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = px(12) })
            ekle(rk, 10) }
        val uyari = yazi("", 13f, t.soluk).apply { setPadding(px(4), 0, px(4), 0) }
        ekle(uyari, 10)
        ekle(yazi("Mıknatıs, hoparlör ve metal eşyalar pusulayı şaşırtabilir. Doğruluk düşükse telefonu havada 8 çizerek birkaç kez sallayın.", 12f, t.soluk), 8)
        val smm = getSystemService(SENSOR_SERVICE) as? SensorManager
        val rv = smm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val ivme = smm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER); val mag = smm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        if (smm == null || (rv == null && (ivme == null || mag == null))) { durum.text = "Bu telefonda pusula sensörü yok. Kıble açısı: %.0f°".format(aci); return }
        var g1: FloatArray? = null; var m1: FloatArray? = null; var son = Float.NaN; var titredi = false
        val d = object : SensorEventListener {
            override fun onAccuracyChanged(s: Sensor?, a: Int) { if (s?.type == Sensor.TYPE_MAGNETIC_FIELD || s?.type == Sensor.TYPE_ROTATION_VECTOR)
                uyari.text = if (a <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) "⚠️ Pusula doğruluğu düşük: telefonu 8 çizerek sallayın." else "" }
            override fun onSensorChanged(e: SensorEvent) {
                val R = FloatArray(9)
                when (e.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> SensorManager.getRotationMatrixFromVector(R, e.values)
                    Sensor.TYPE_ACCELEROMETER -> { val g = e.values.clone(); g1 = g; if (rv != null) return; val m = m1 ?: return; if (!SensorManager.getRotationMatrix(R, null, g, m)) return }
                    Sensor.TYPE_MAGNETIC_FIELD -> { val m = e.values.clone(); m1 = m; if (rv != null) return; val g = g1 ?: return; if (!SensorManager.getRotationMatrix(R, null, g, m)) return }
                    else -> return
                }
                val o = FloatArray(3); SensorManager.getOrientation(R, o)
                val yon = ((Math.toDegrees(o[0].toDouble()).toFloat() + sapma) + 360f) % 360f
                son = if (son.isNaN()) yon else { var df = yon - son; if (df > 180) df -= 360f; if (df < -180) df += 360f; (son + df * .15f + 360f) % 360f }
                pus.yon = son
                val f = pus.fark
                durum.text = when { abs(f) <= 4f -> "✅ Kıble yönündesiniz"; f > 0 -> "Sağa dönün: %.0f°".format(f); else -> "Sola dönün: %.0f°".format(-f) }
                durum.setTextColor(if (abs(f) <= 4f) 0xFF2E9E4F.toInt() else t.yazi)
                if (abs(f) <= 4f && !titredi) { titredi = true; pus.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM) } else if (abs(f) > 10f) titredi = false
            }
        }
        kibleSm = smm; kibleDin = d
        if (rv != null) smm.registerListener(d, rv, SensorManager.SENSOR_DELAY_UI)
        else { smm.registerListener(d, ivme, SensorManager.SENSOR_DELAY_UI); smm.registerListener(d, mag, SensorManager.SENSOR_DELAY_UI) }
        mag?.let { smm.registerListener(d, it, SensorManager.SENSOR_DELAY_NORMAL) } // doğruluk bildirimi için
    }

    /** Kıble için konum: izin varsa telefonun bildiği son konum, yoksa seçili ilin merkezi. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun kibleKonum(): Pair<Double, Double> {
        if (Konum.izinVar(this)) runCatching {
            val lm = getSystemService(LOCATION_SERVICE) as android.location.LocationManager
            lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }?.let { return it.latitude to it.longitude }
        }
        return Vakit.koordinat(this)
    }

    // ---------- Kilit ekranındaki vakit kartı ----------
    private fun kartSayfa() {
        baslik("Vakit kartı"); altBaslik("Kilit ekranında telefon saatinin altındaki namaz vakitleri kartı. Dokunduğunuz görünüm hemen uygulanır.")
        var stil = VakitKart.stil(this); var pal = VakitKart.palet(this); var op = VakitKart.opaklik(this)
        val sahne = FrameLayout(this).apply { setBackgroundColor(0xFF2B3440.toInt()) }; yuvarlat(sahne, t.yaricap)
        val arkaIv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }; val kartIv = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        sahne.addView(arkaIv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); sahne.addView(kartIv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val gen = resources.displayMetrics.widthPixels - px(36); val boy = (gen * .6f).toInt(); ekle(sahne, 12, boy)
        st.gorseller().getOrNull(st.gIndex)?.uri?.let { u -> arka.execute { val b = runCatching { Cizici.yukle(this, u, 720, 720) }.getOrNull(); if (b != null) runOnUiThread { arkaIv.setImageBitmap(b) } } }
        val stiller = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; val renkler = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; val opSatir = LinearLayout(this)
        fun secKutu(ad: String, sec: Boolean, tik: () -> Unit) = yazi(ad, 14f, if (sec) t.vurguYazi else t.yazi, true).apply { gravity = Gravity.CENTER; setPadding(0, px(11), 0, px(11)); background = if (sec) gradyan(t.vurgu, t.vurgu2, 16) else sekil(t.kart, 16, t.cerceve); setOnClickListener { tik() } }
        // Görünümler küçük resimleriyle: önce şablonlar, sonra genel kartlar, sonra temaların kendi kartları
        val hucre = LinkedHashMap<Int, LinearLayout>(); val resim = HashMap<Int, ImageView>(); var kucukRenk: Pair<Int, Int>? = null
        fun izgara(kap: LinearLayout, sira: List<Int>) = sira.chunked(2).forEachIndexed { s, iki -> val r = LinearLayout(this)
            iki.forEachIndexed { j, i -> val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; background = sekil(0xFF2B3440.toInt(), 12); setPadding(px(6), px(6), px(6), px(6)) }
                val h = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(7), px(7), px(7), px(9)); addView(iv, LinearLayout.LayoutParams(MATCH_PARENT, px(104))); addView(yazi("", 13f, t.soluk, true).apply { gravity = Gravity.CENTER; maxLines = 1 }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(7) }) }
                hucre[i] = h; resim[i] = iv; r.addView(h, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (j > 0) marginStart = px(8) }) }
            if (iki.size < 2) r.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = px(8) })
            kap.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (s > 0) topMargin = px(8) }) }
        val genel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; val temali = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        izgara(stiller, (VakitKart.SABLON until VakitKart.STIL_AD.size).toList()); izgara(genel, (0 until VakitKart.TEMALI) + VakitKart.TAKVIM); izgara(temali, (VakitKart.TEMALI until VakitKart.TAKVIM).toList())
        fun kucukler() { val renk = kucukRenk; hucre.keys.toList().forEach { i -> kucukHavuz.execute { if (kucukRenk == renk) {
            val kw = 480f; val kh = kw * .375f * VakitKart.boyKat(this, i); val b = Bitmap.createBitmap(500, kh.toInt() + 20, Bitmap.Config.ARGB_8888); runCatching { VakitKart.ciz(this, Canvas(b), 10f, 10f, kw, kh, Cizici.TEMA_RENK[st.tema], Calendar.getInstance(), i) }; runOnUiThread { resim[i]?.setImageBitmap(b) } } } } }
        fun goster(kaydet: Boolean) {
            if (kaydet) { VakitKart.ayarla(this, stil, pal, op); yeniden() }
            val kw = gen * .92f; val kat = .39f * VakitKart.boyKat(this); val b = Bitmap.createBitmap(gen, boy, Bitmap.Config.ARGB_8888); VakitKart.ciz(this, Canvas(b), (gen - kw) / 2, (boy - kw * kat) / 2, kw, kw * kat, Cizici.TEMA_RENK[st.tema], Calendar.getInstance()); kartIv.setImageBitmap(b)
            hucre.forEach { (i, h) -> h.background = sekil(t.kart, 16, t.cerceve).apply { if (i == stil) setStroke(px(3), t.vurgu) }; (h.getChildAt(1) as TextView).apply { setTextColor(if (i == stil) t.yazi else t.soluk); text = if (i == stil) "✓ ${VakitKart.STIL_AD[i]}" else VakitKart.STIL_AD[i] } }
            if (kucukRenk != pal to op) { kucukRenk = pal to op; kucukler() }
            renkler.removeAllViews()
            (listOf(VakitKart.temaninki(this, Cizici.TEMA_RENK[st.tema])) + WidgetCizim.PALETLER).chunked(3).forEachIndexed { s, uc -> val r = LinearLayout(this)
                uc.forEachIndexed { j, pl -> val i = s * 3 + j - 1
                    val k = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(px(8), px(8), px(6), px(8)); background = sekil(t.kart, 16, t.cerceve).apply { if (i == pal) setStroke(px(2), t.vurgu) }; setOnClickListener { pal = i; goster(true) } }
                    k.addView(FrameLayout(this).apply { background = gradyan(pl.z1, pl.z2, 14).apply { setStroke(px(1), 0x33000000) }; addView(View(this@MainActivity).apply { background = sekil(pl.vurgu, 6) }, FrameLayout.LayoutParams(px(12), px(12), Gravity.CENTER)) }, LinearLayout.LayoutParams(px(28), px(28)))
                    k.addView(yazi(pl.ad, 11.5f, if (i == pal) t.yazi else t.soluk, i == pal).apply { minLines = 2; gravity = Gravity.CENTER_VERTICAL }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = px(7) })
                    r.addView(k, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (j > 0) marginStart = px(8) }) }
                renkler.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (s > 0) topMargin = px(8) }) }
            opSatir.removeAllViews()
            WidgetCizim.OPAKLIK.forEachIndexed { i, o -> opSatir.addView(secKutu("%$o", o == op) { op = o; goster(true) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = px(8) }) }
        }
        bolum("Şablonlar"); ekle(stiller); bolum("Renk"); ekle(renkler); bolum("Zemin görünürlüğü"); ekle(opSatir); bolum("Genel görünümler"); ekle(genel); bolum("Temaların kartları"); ekle(temali)
        yatay(hap("Tam ekran önizle", true) { startActivity(Intent(this, MainActivity::class.java).putExtra("tamEkranTema", st.tema).putExtra("onizleme", true)) })
        ekle(yazi("Kartı kilit ekranında taşımak ya da büyütmek için: Görseller > Yerleşim > Elle düzenle.", 12f, t.soluk), 10)
        hucre.forEach { (i, h) -> h.setOnClickListener { stil = i; goster(true) } }
        goster(false)
    }

    // ---------- Zikirmatik ----------
    private val ZIKIRLER = listOf("Sübhânallah", "Elhamdülillah", "Allâhu ekber", "Lâ ilâhe illallah", "Estağfirullah", "Allâhümme salli alâ seyyidinâ Muhammed")
    private fun zikirSayfa() {
        val zp = getSharedPreferences("zikir", MODE_PRIVATE)
        var secili = zp.getInt("secili", 0).coerceIn(0, ZIKIRLER.size - 1)
        baslik("Zikirmatik"); altBaslik("Büyük daireye dokunun · hedefe ulaşınca telefon titrer · sayılar kaydedilir")
        val secim = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val sr = LinearLayout(this); secim.addView(sr)
        ekle(secim, 12)
        val hedefler = intArrayOf(33, 99, 100, 1000)
        var hedef = zp.getInt("hedef", 33)
        val zikirAd = yazi("", 20f, t.yazi, true).apply { gravity = Gravity.CENTER }
        ekle(zikirAd, 16)
        val halka = HalkaView(this, (t.soluk and 0x00FFFFFF) or 0x33000000, t.vurgu, t.yazi).apply { ust = "" }
        val dugme = FrameLayout(this).apply { isHapticFeedbackEnabled = true }
        dugme.addView(halka, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        ekle(dugme, 10, px(280))
        val alt = yazi("", 14f, t.soluk).apply { gravity = Gravity.CENTER }
        ekle(alt, 6)
        fun goster() {
            val n = zp.getInt("say_$secili", 0); val tur = zp.getInt("tur_$secili", 0)
            zikirAd.text = ZIKIRLER[secili]
            halka.orta = "$n"; halka.ust = "Hedef $hedef"; halka.oran = n / hedef.toFloat()
            alt.text = "Tamamlanan tur: $tur  ·  Toplam: ${tur * hedef + n}"
            for (i in 0 until sr.childCount) (sr.getChildAt(i) as TextView).apply { val s = i == secili
                setTextColor(if (s) t.vurguYazi else t.yazi); background = if (s) gradyan(t.vurgu, t.vurgu2, 20) else sekil(t.kart, 20, t.cerceve) }
        }
        ZIKIRLER.forEachIndexed { i, z -> sr.addView(yazi(z, 13.5f, t.yazi, true).apply { setPadding(px(14), px(9), px(14), px(9)); setOnClickListener { secili = i; zp.edit().putInt("secili", i).apply(); goster() } },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = px(8) }) }
        dugme.setOnClickListener {
            var n = zp.getInt("say_$secili", 0) + 1; var tur = zp.getInt("tur_$secili", 0)
            if (n >= hedef) { n = 0; tur++; titret(true) } else titret(false)
            zp.edit().putInt("say_$secili", n).putInt("tur_$secili", tur).apply(); goster()
        }
        yatay(hap("Hedef: $hedef", false) {
            val i = (hedefler.indexOf(hedef) + 1) % hedefler.size; hedef = hedefler[i]; zp.edit().putInt("hedef", hedef).apply(); kur() },
            hap("Sıfırla", false) { AlertDialog.Builder(this).setTitle("${ZIKIRLER[secili]} sıfırlansın mı?")
                .setPositiveButton("Sıfırla") { _, _ -> zp.edit().putInt("say_$secili", 0).putInt("tur_$secili", 0).apply(); goster() }.setNegativeButton("Vazgeç", null).show() })
        goster()
    }
    @Suppress("DEPRECATION")
    private fun titret(uzun: Boolean) = runCatching {
        val v = if (Build.VERSION.SDK_INT >= 31) (getSystemService(VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator else getSystemService(VIBRATOR_SERVICE) as android.os.Vibrator
        v.vibrate(android.os.VibrationEffect.createOneShot(if (uzun) 400L else 25L, if (uzun) 255 else 120))
    }

    // ---------- Widget ----------
    private fun widgetSayfa() {
        baslik("Widget"); altBaslik("Boyutu, tasarımı ve rengi seçin, widget burada canlı görünür")
        var tas = WidgetCizim.tasarim(this); var no = WidgetCizim.paletNo(this); var op = WidgetCizim.opaklik(this)
        val tasarimlar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; val ornekler = arrayOfNulls<Bitmap>(WidgetCizim.TASARIM_AD.size)
        val renkNot = yazi("Bu tasarımın renkleri günün saatine göre kendiliğinden değişir: gece, seher, sabah, öğle, ikindi ve akşam göğü.", 13f, t.soluk)
        val turler = LinearLayout(this); ekle(turler, 12)
        val sahne = widgetSahnesi(); ekle(sahne, 12)
        val boySatir = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val not = yazi("", 12.5f, t.soluk).apply { gravity = Gravity.CENTER }; ekle(not, 8)
        val opSatir = LinearLayout(this)
        val renkler = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val ekliler = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun secenek(s: String, sec: Boolean, f: () -> Unit) = yazi(s, 14f, if (sec) t.vurguYazi else t.yazi, true).apply { gravity = Gravity.CENTER; setPadding(0, px(10), 0, px(10))
            background = if (sec) gradyan(t.vurgu, t.vurgu2, 16) else sekil(t.kart, 16, t.cerceve); setOnClickListener { f() } }
        fun LinearLayout.esit(v: View, ilk: Boolean) = addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (!ilk) marginStart = px(8) })
        fun goster() {
            WidgetCizim.ayarla(this, tas, no, op); runCatching { Widgetlar.guncelle(applicationContext) }
            val (s, k) = widgetBoy; val sinif = widgetSinifi(widgetBoy); val (vs, vk) = widgetHucre(sinif)
            turler.removeAllViews()
            turler.esit(secenek("Namaz vakitleri", !widgetSoz) { widgetSoz = false; goster() }, true); turler.esit(secenek("Ayet / hadis", widgetSoz) { widgetSoz = true; goster() }, false)
            widgetGoster(sahne, widgetSoz, 88 * s - 12, 96 * k - 12, s == 5)
            not.text = "${s}x$k · ${s} sütun, $k satır" + if (s == vs && k == vk) "" else "\nAna ekrana ${vs}x$vk olarak eklenir; basılı tutup kenarından çekerek ${s}x$k yapın"
            boySatir.removeAllViews()
            WIDGET_BOYLARI.chunked(4).forEachIndexed { i, dort -> val r = LinearLayout(this)
                dort.forEachIndexed { j, b -> r.esit(secenek("${b.first}x${b.second}", b == widgetBoy) { widgetBoy = b; goster() }, j == 0) }
                boySatir.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (i > 0) topMargin = px(8) }) }
            tasarimlar.removeAllViews(); ornekler[tas] = null // seçili tasarımın rengi değişmiş olabilir
            WidgetCizim.TASARIM_AD.indices.sortedBy { if (it == 0) 99 else it }.chunked(2).forEachIndexed { sr, iki -> val r = LinearLayout(this)
                iki.forEachIndexed { j, i -> val kt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(px(6), px(6), px(6), px(8)); contentDescription = "${WidgetCizim.TASARIM_AD[i]} tasarımı"
                        background = sekil(t.kart, 16, if (i == tas) t.vurgu else t.cerceve); setOnClickListener { tas = i; no = WidgetCizim.paletNo(this@MainActivity, i); op = WidgetCizim.opaklik(this@MainActivity, i); goster() } }
                    val b = ornekler[i] ?: WidgetCizim.ornek(this, 360, 144, i).also { ornekler[i] = it }
                    kt.addView(FrameLayout(this).apply { background = gradyan(0xFF7C93A8.toInt(), 0xFF4A5D70.toInt(), 12); setPadding(px(5), px(5), px(5), px(5))
                        addView(ImageView(this@MainActivity).apply { setImageBitmap(b); adjustViewBounds = true }, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                    kt.addView(yazi(WidgetCizim.TASARIM_AD[i], 13f, if (i == tas) t.yazi else t.soluk, i == tas).apply { gravity = Gravity.CENTER; setPadding(0, px(6), 0, 0) })
                    r.esit(kt, j == 0) }
                tasarimlar.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (sr > 0) topMargin = px(8) }) }
            renkler.removeAllViews()
            if (tas == WidgetCizim.GOK) renkler.addView(renkNot)
            else ((if (tas > 0) listOf(-1 to WidgetCizim.renk(this, tas, -1)) else emptyList()) + WidgetCizim.PALETLER.mapIndexed { i, p -> i to p }).chunked(4).forEachIndexed { sr, dort ->
                val r = LinearLayout(this)
                dort.forEachIndexed { j, (i, pl) ->
                    val kt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(px(4), px(10), px(4), px(8))
                        background = sekil(t.kart, 16, if (i == no) t.vurgu else t.cerceve); setOnClickListener { no = i; goster() } }
                    kt.addView(FrameLayout(this).apply { background = gradyan(pl.z1, pl.z2, 18).apply { setStroke(px(1), 0x33000000) }
                        addView(View(this@MainActivity).apply { background = sekil(pl.vurgu, 8) }, FrameLayout.LayoutParams(px(14), px(14), Gravity.CENTER)) }, LinearLayout.LayoutParams(px(36), px(36)))
                    kt.addView(yazi(if (i < 0) "Kendi rengi" else pl.ad, 11f, if (i == no) t.yazi else t.soluk, i == no).apply { gravity = Gravity.CENTER; setPadding(0, px(6), 0, 0); minLines = 2 })
                    r.esit(kt, j == 0) }
                repeat(4 - dort.size) { r.esit(View(this), false) }
                renkler.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (sr > 0) topMargin = px(8) }) }
            opSatir.removeAllViews()
            WidgetCizim.OPAKLIK.forEachIndexed { i, o -> opSatir.esit(secenek("%$o", o == op) { op = o; goster() }, i == 0) }
            // Ana ekrana eklenmiş widget'lar, telefonun bildirdiği gerçek boyutlarıyla
            ekliler.removeAllViews()
            val am = android.appwidget.AppWidgetManager.getInstance(this)
            Widgetlar.siniflar.flatMap { c -> runCatching { am.getAppWidgetIds(ComponentName(this, c)).toList() }.getOrDefault(emptyList()).map { c to it } }.forEach { (c, id) ->
                val (vw, vh) = widgetDp(c); val (w, h) = WidgetCizim.boyut(am.getAppWidgetOptions(id), vw, vh)
                val v = widgetSahnesi(); widgetGoster(v, c == SozWidget::class.java, w, h, c == GenisVakitWidget1::class.java)
                ekliler.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, v.layoutParams?.height ?: WRAP_CONTENT).apply { topMargin = px(10) }) }
            if (ekliler.childCount == 0) ekliler.addView(yazi("Henüz eklenmiş widget yok. Eklediğinizde burada canlı görünür.", 13f, t.soluk))
        }
        bolum("Boyut"); ekle(boySatir)
        yatay(hap("Ana ekrana ekle", true) { widgetEkle(widgetSinifi(widgetBoy)) })
        bolum("Tasarım"); ekle(tasarimlar)
        bolum("Renk teması"); ekle(renkler)
        bolum("Zemin görünürlüğü"); ekle(opSatir)
        bolum("Ana ekranınızdaki widget'lar")
        ekle(yazi("Tasarım, renk ve görünürlük ekli bütün widget'lara uygulanır.", 12f, t.soluk)); ekle(ekliler, 6)
        goster()
    }
    /** Widget sayfasında bakılan boyut (sütun, satır) ve tür. */
    private val WIDGET_BOYLARI = listOf(1 to 1, 1 to 2, 2 to 1, 2 to 2, 3 to 1, 3 to 2, 3 to 3, 4 to 1, 4 to 2, 4 to 3, 4 to 4, 5 to 1, 5 to 2, 5 to 3, 5 to 4, 5 to 5)
    private var widgetBoy = 4 to 2
    private var widgetSoz = false
    private fun widgetSinifi(b: Pair<Int, Int>): Class<out TemelWidget> = if (widgetSoz) SozWidget::class.java else when (b.first) { 1 -> MiniVakitWidget::class.java; 2 -> KucukVakitWidget::class.java
        5 -> when (b.second) { 1 -> GenisVakitWidget1::class.java; 2 -> GenisVakitWidget2::class.java; else -> GenisVakitWidget3::class.java }; else -> VakitWidget::class.java }
    private fun widgetHucre(c: Class<*>) = when (c) { MiniVakitWidget::class.java -> 1 to 1; KucukVakitWidget::class.java -> 2 to 2; GenisVakitWidget1::class.java -> 5 to 1; GenisVakitWidget2::class.java -> 5 to 2; GenisVakitWidget3::class.java -> 5 to 3; else -> 4 to 2 }
    private fun widgetDp(c: Class<*>) = when (c) { MiniVakitWidget::class.java -> 75 to 80; KucukVakitWidget::class.java -> 165 to 170; GenisVakitWidget1::class.java -> 428 to 84; GenisVakitWidget2::class.java -> 428 to 180; GenisVakitWidget3::class.java -> 428 to 276; else -> 340 to 180 }
    private fun widgetSahnesi() = FrameLayout(this).apply { background = gradyan(0xFF7C93A8.toInt(), 0xFF4A5D70.toInt(), t.yaricap); clipChildren = true }
    /** Gerçek widget'ı (geri sayımı işler) verilen dp boyutunda sahneye koyar; ekrana sığmıyorsa oranını koruyarak küçültür. */
    private fun widgetGoster(sahne: FrameLayout, soz: Boolean, w: Int, h: Int, altili: Boolean = false) {
        val gen = resources.displayMetrics.widthPixels / resources.displayMetrics.density - 36 - 24; val f = minOf(1f, gen / w, 360f / h)
        sahne.removeAllViews()
        val v = (if (soz) Widgetlar.soz(this, w, h) else WidgetCizim.gorunum(this, w, h, altili = altili)).apply(applicationContext, sahne)
        v.scaleX = f; v.scaleY = f
        sahne.addView(v, FrameLayout.LayoutParams(px(w), px(h), Gravity.CENTER))
        val boy = px((h * f).toInt() + 32)
        sahne.layoutParams = (sahne.layoutParams ?: LinearLayout.LayoutParams(MATCH_PARENT, boy)).apply { height = boy }
    }
    private fun widgetEkle(sinif: Class<*>) {
        val am = android.appwidget.AppWidgetManager.getInstance(this)
        val ok = am.isRequestPinAppWidgetSupported && runCatching {
            // Ekleme penceresinde seçilen renkle gerçek görünüm
            val (w, h) = widgetDp(sinif); val rv = if (sinif == SozWidget::class.java) Widgetlar.soz(this, w, h) else WidgetCizim.gorunum(this, w, h, altili = sinif == GenisVakitWidget1::class.java)
            am.requestPinAppWidget(ComponentName(this, sinif), Bundle().apply { putParcelable(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, rv) }, null) }.getOrDefault(false)
        if (!ok) Toast.makeText(this, "Ana ekranda boş yere basılı tutun > Widget'lar > Huzur Vakti", Toast.LENGTH_LONG).show()
    }

    private fun onizle() {
        val iv = onizleme ?: return; val ust = onizlemeUst
        val g = st.gorseller(); val s = st.sozler()
        val dm = resources.displayMetrics
        val (ew, eh) = ekranBoyu(this); val bw = 540; val bh = (540f * eh / ew).toInt()
        arka.execute {
            st.sozSec(g, s, false)
            val gg = g.getOrNull(st.gIndex); val ss = s.getOrNull(st.sIndex)
            val xd = Degistirici.kilitResimli(this) && st.xiaomiDuzen
            if (ust == null) { val bmp = if (xd) Cizici.xiaomiKilit(this, bw, bh, gg, ss, st, true) else Cizici.ciz(this, bw, bh, gg, ss, st); runOnUiThread { iv.setImageBitmap(bmp) }; return@execute }
            // Önizleme de canlı duvar kâğıdı gibi katmanlı: arka plan (büyütülmüş), kişi (derinlik), saat/takvim/söz (sabit üst katman).
            val k = parallaxPay(st)
            val a: Bitmap; val u: Bitmap
            if (xd) {
                u = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                Cizici.ogeUst.set(Canvas(u))
                val tam = try { Cizici.xiaomiKilit(this, bw, bh, gg, ss, st, true) } finally { Cizici.ogeUst.set(null) }
                a = if (k > 1f) Bitmap.createScaledBitmap(tam, (bw * k).toInt(), (bh * k).toInt(), true).also { if (it !== tam) tam.recycle() } else tam
            } else {
                a = Cizici.ciz(this, (bw * k).toInt(), (bh * k).toInt(), gg, ss, st, katman = 1)
                u = Cizici.ciz(this, bw, bh, gg, ss, st, katman = 2)
            }
            val on = if (derinlikVar(st, gg)) Derinlik.ayir(a) else null
            runOnUiThread { (iv as? DerinIv)?.let { it.resim = a; it.on = on }; iv.setImageBitmap(a); ust.setImageBitmap(u); iv.scaleX = k; iv.scaleY = k }
        }
    }

    private fun sonrakiZaman(): String {
        val k = Calendar.getInstance()
        return if (st.aralikDk >= 60) "%02d:00  ›".format((k.get(Calendar.HOUR_OF_DAY) + 1) % 24) else "Her ${st.aralikDk} dk  ›"
    }
    private fun sonraki() = arka.execute {
        val gl = st.gorseller(); st.gIndex = st.sec(gl, { it.acik }, st.gorselRastgele, st.gIndex)
        st.sozSec(gl, st.sozler(), true)
        runOnUiThread { if (sayfa == 1) onizle() }
    }
    /** Pil optimizasyonundan muafiyet ister; telefon reddederse uygulama ayarlarını açar. */
    private fun pilAyari() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) { Toast.makeText(this, "Pil kısıtlaması zaten kaldırılmış", Toast.LENGTH_SHORT).show(); return }
        runCatching { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            .onFailure { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
    }
    /** Xiaomi'nin otomatik başlatma ekranı; yoksa uygulama ayarları. */
    private fun otoBaslat() {
        runCatching { startActivity(Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))) }
            .onFailure { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
    }
    /** Ana ekran resmi değişince Android sayfayı yeniden kurup pencereyi kapatabiliyor: kullanıcı kapatana kadar yeniden gösterilir. */
    private var sonucPencere: AlertDialog? = null
    private fun birakSonucu() { sonucPencere = AlertDialog.Builder(this).setTitle("Kilit ekranı bırakıldı")
            .setMessage("Uygulamanın resmi kaldırıldı, artık yenisi de konmayacak. Uygulamayı şimdi silebilirsiniz.\n\nKilit ekranında hâlâ bu uygulamanın resmi görünüyorsa aşağıdan kendi resminizi seçin.\n\nYeniden kullanmak isterseniz Görseller sayfasından bir görsel uygulayın.")
            .setPositiveButton("Tamam", null).setNeutralButton("Duvar kâğıdı seç") { _, _ -> runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Duvar kâğıdı seç")) } }.setOnDismissListener { if (!isChangingConfigurations && !isDestroyed) sonucGoster = false }.show() }
    /** Uygulamayı silmeden önce: uygulamanın resmi kilit ekranında kalmasın. */
    private fun kilidiBirak() {
        if (Degistirici.birakildi(this)) return birakSonucu()
        AlertDialog.Builder(this).setTitle("Kilit ekranını bırak")
            .setMessage("Uygulamanın kilit ekranına koyduğu resim kaldırılır ve otomatik değişim durur. Ana ekranda da uygulamanın resmi varsa o da kaldırılır.\n\nÖnceki resminiz geri gelmez, çünkü Android uygulamalara eski resmi okuma izni vermiyor. Kilit ekranı, ana ekrandaki resmi ya da telefonun kendi resmini gösterir.\n\nUygulamayı silecekseniz bunu silmeden önce yapın.")
            .setPositiveButton("Bırak") { _, _ -> arka.execute { val ok = runCatching { Degistirici.birak(applicationContext) }.isSuccess
                if (ok) sonucGoster = true
                runOnUiThread { if (!isFinishing && !isDestroyed) { yenile(); if (ok) birakSonucu() else Toast.makeText(this, "Kaldırılamadı", Toast.LENGTH_SHORT).show() } } } }
            .setNegativeButton("Vazgeç", null).show()
    }
    /** Namaz sorusu açık gelir; bildirim izni yoksa bir kez istenir. Önünde başka pencere varken sorulmaz. */
    private fun soruIzni() { val pr = getSharedPreferences("soru", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT < 33 || !NamazSor.acik(this) || pr.getBoolean("izinIstendi", false) || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) return
        kaydir.postDelayed({ if (!isDestroyed && !duraklatildi && hasWindowFocus() && !pr.getBoolean("izinIstendi", false)) { pr.edit().putBoolean("izinIstendi", true).commit(); bildirimSoruldu = true; bildirimIzni.launch(android.Manifest.permission.POST_NOTIFICATIONS) } }, 1200) }
    private fun uygula() = arka.execute {
        if (st.hedef != Store.HEDEF_ANA) KilitParallax.sahiplen(this)
        val ok = runCatching { Degistirici.uygula(this, false, true) }.isSuccess
        runCatching { Degistirici.zamanla(this) }; runCatching { SaatServisi.guncelle(this) }
        val g = st.gorseller().getOrNull(st.gIndex)
        val sahneMi = st.sahneSaati && Sahneler.bul(this, g?.uri) != null
        val canli = runCatching { WallpaperManager.getInstance(this).wallpaperInfo?.packageName == packageName }.getOrDefault(false)
        val saatIstendi = sahneMi || st.saatStili != Store.SAAT_YOK
        runOnUiThread {
            // Uyarı penceresi yok: parallax (ya da canlı saat) isteniyor ama canlı duvar kâğıdı kurulu değilse doğrudan kurulum ekranı açılır
            if (ok && !canli && (st.parallaxAcik || (saatIstendi && !Degistirici.kilitResimli(this)))) { Toast.makeText(this, "Parallax için canlı duvar kâğıdını onaylayın", Toast.LENGTH_SHORT).show(); parallaxKur() }
            else Toast.makeText(this, if (ok) "Duvar kâğıdı uygulandı" else "Uygulanamadı", Toast.LENGTH_SHORT).show()
            uyariDenetle(); kaydir.postDelayed({ if (!isDestroyed) uyariDenetle() }, 5000) // hemen ardından başka uygulama resmini koyduysa kart çıksın
        }
    }
    private fun hizli(i: Int) { when (i) { 0 -> gorselSec.launch(arrayOf("image/*")); 1 -> sozEkle(); 2 -> runCatching { startActivity(Intent(Settings.ACTION_DREAM_SETTINGS)) }; else -> sonraki() } }

    // ---------- Görseller ----------
    /** Çoklu seçim modu: dokunulan görseller işaretlenir; alttaki çubukla toplu sil / aç / kapat. */
    private var secimModu = false
    private val isaretli = LinkedHashSet<String>()
    private var secimCubugu: View? = null
    private var secimSayac: TextView? = null
    private val kareGuncelle = HashMap<String, () -> Unit>()

    private fun benimMi(g: Gorsel) = g.uri != null && !g.uri.startsWith("asset:")
    private fun topluAyarla(f: (Gorsel) -> Boolean, mesaj: String? = null) {
        val x = st.gorseller(); x.forEach { it.acik = f(it) }; st.kaydetGorseller(x); ilkSecili(x); yenile(); yeniden()
        if (mesaj != null) Toast.makeText(this, mesaj, Toast.LENGTH_SHORT).show()
    }

    private fun gorselSayfa() {
        val l = st.gorseller()
        kareGuncelle.clear()
        isaretli.retainAll(l.map { it.id }.toSet())
        baslik("Görseller"); altBaslik("${l.size} görsel · ${l.count { it.acik }} seçili · dokun: seç/kaldır · basılı tut: seçenekler")
        uyariKarti()
        kilitOnizlemesi()
        bolum("Görsel seçimi")
        yatay(hap("+ Görsel ekle", false) { gorselSec.launch(arrayOf("image/*")) })
        // Hızlı seçim düğmeleri: hepsi, hiçbiri, çoklu seç (toplu silme)
        yatay(hap("✅ Hepsini seç", false) { topluAyarla({ true }) }, hap("⬜ Hiçbirini seçme", false) { topluAyarla({ false }, "Hiçbir görsel seçili değil: duvar kâğıdı değişmez") })
        yatay(hap(if (secimModu) "✖ Çoklu seçimi kapat" else "☑️ Çoklu seç / toplu sil", secimModu) { secimModuAyarla(!secimModu) })
        val g = kart()
        satir(g, "🕌", "Yalnızca hazır fotoğraflar", deger("")) { topluAyarla({ it.uri?.startsWith("asset:foto/") == true }) }
        satir(g, "📷", "Yalnızca benim eklediğim görseller", deger("")) {
            if (st.gorseller().none { benimMi(it) }) Toast.makeText(this, "Henüz eklediğiniz görsel yok: önce + Görsel ekle", Toast.LENGTH_LONG).show()
            else topluAyarla({ benimMi(it) }) }
        satir(g, "🔀", "Rastgele sıra", anahtar(st.gorselRastgele) { st.gorselRastgele = it })
        satir(g, "🔄", "Otomatik değiştir (görsel ve ayet/hadis)", anahtar(st.aktif) { st.aktif = it; Degistirici.zamanla(this) }, true)
        ekle(g, 12)
        bolum("${l.size} görsel")
        val izgara = GridLayout(this).apply { columnCount = 3 }
        val en = (resources.displayMetrics.widthPixels - px(36) - px(18)) / 3
        fun lp() = GridLayout.LayoutParams().apply { width = en; height = en * 16 / 9; setMargins(px(3), px(3), px(3), px(3)) }
        l.forEachIndexed { i, g -> izgara.addView(gorselKare(g, i, en), lp()) }
        val ekleK = yazi("＋", 30f, t.vurgu).apply { gravity = Gravity.CENTER
            background = sekil(t.kart, t.yaricap - 6).apply { setStroke(px(2), t.vurgu, px(7).toFloat(), px(5).toFloat()) }
            setOnClickListener { gorselSec.launch(arrayOf("image/*")) } }
        izgara.addView(ekleK, lp())
        ekle(izgara, 14)
        secimCubuguGoster()
    }

    private fun secimModuAyarla(ac: Boolean) {
        secimModu = ac; if (!ac) isaretli.clear(); yenile()
    }

    /** Çoklu seçimde alt menünün yerine geçen işlem çubuğu. */
    private fun secimCubuguGoster() {
        val kok = menuView.parent as? FrameLayout ?: return
        secimCubugu?.let { kok.removeView(it) }; secimCubugu = null
        if (!secimModu || sayfa != 1) { menuView.visibility = View.VISIBLE; return }
        menuView.visibility = View.INVISIBLE
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(10), px(8), px(10), px(8)); background = sekil(t.menu, 26, t.cerceve); elevation = px(12).toFloat() }
        val sayac = yazi("", 13f, t.yazi, true).apply { gravity = Gravity.CENTER }
        secimSayac = sayac; c.addView(sayac)
        val r = LinearLayout(this).apply { gravity = Gravity.CENTER }
        fun d(yaz: String, f: () -> Unit) = yazi(yaz, 12.5f, t.yazi, true).apply { gravity = Gravity.CENTER; setPadding(px(4), px(9), px(4), px(9)); background = sekil(t.kart, 18, t.cerceve); setOnClickListener { f() } }
        val hepsi = d("Tümü") { val l = st.gorseller(); if (isaretli.size == l.size) isaretli.clear() else { isaretli.clear(); isaretli.addAll(l.map { it.id }) }; kareGuncelle.values.forEach { it() }; sayacYaz() }
        val ac = d("Seç") { isaretliAyarla(true) }
        val kapa = d("Kaldır") { isaretliAyarla(false) }
        val sil = d("🗑 Sil") { isaretliSil() }.apply { setTextColor(0xFFE53935.toInt()) }
        val bitti = d("Bitti") { secimModuAyarla(false) }
        listOf(hepsi, ac, kapa, sil, bitti).forEachIndexed { i, v -> r.addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = px(5) }) }
        c.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(6) })
        val mlp = menuView.layoutParams as FrameLayout.LayoutParams
        kok.addView(c, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM).apply { setMargins(mlp.leftMargin, 0, mlp.rightMargin, mlp.bottomMargin) })
        secimCubugu = c; sayacYaz()
    }
    private fun sayacYaz() { secimSayac?.text = if (isaretli.isEmpty()) "Görsellere dokunarak işaretleyin" else "${isaretli.size} görsel işaretli" }
    private fun isaretliAyarla(acik: Boolean) {
        if (isaretli.isEmpty()) { Toast.makeText(this, "Önce görsellere dokunup işaretleyin", Toast.LENGTH_SHORT).show(); return }
        val x = st.gorseller(); x.forEach { if (it.id in isaretli) it.acik = acik }; st.kaydetGorseller(x); ilkSecili(x)
        Toast.makeText(this, "${isaretli.size} görsel " + if (acik) "seçildi" else "seçimden kaldırıldı", Toast.LENGTH_SHORT).show()
        isaretli.clear(); secimModu = false; yenile(); yeniden()
    }
    private fun isaretliSil() {
        if (isaretli.isEmpty()) { Toast.makeText(this, "Önce silinecek görsellere dokunun", Toast.LENGTH_SHORT).show(); return }
        val n = isaretli.size; val hazir = st.gorseller().count { it.id in isaretli && !benimMi(it) }
        AlertDialog.Builder(this).setTitle("$n görsel silinsin mi?")
            .setMessage(if (hazir > 0) "$hazir tanesi uygulamayla gelen hazır görsel; silinince listeye geri gelmez." else "Telefonunuzdaki asıl fotoğraflar silinmez, yalnızca bu listeden çıkar.")
            .setPositiveButton("Sil") { _, _ -> topluSil(isaretli.toSet()); isaretli.clear(); secimModu = false; yenile(); yeniden() }
            .setNegativeButton("Vazgeç", null).show()
    }
    /** Görselleri listeden ve görsele özel ayarlarıyla birlikte siler; eklenen fotoğrafın okuma izni bırakılır. */
    private fun topluSil(ids: Set<String>) {
        val x = st.gorseller(); val secili = x.getOrNull(st.gIndex)?.id
        x.filter { it.id in ids }.forEach { g ->
            if (benimMi(g)) runCatching { contentResolver.releasePersistableUriPermission(Uri.parse(g.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            st.kaydetSerbest(g.id, null); st.kaydetSerbestSoz(g.id, null); st.kaydetKirp(g.id, null)
        }
        x.removeAll { it.id in ids }; st.kaydetGorseller(x)
        st.gIndex = x.indexOfFirst { it.id == secili }.takeIf { it >= 0 } ?: x.indexOfFirst { it.acik }
    }

    private fun gorselKare(g: Gorsel, i: Int, en: Int): View {
        val f = FrameLayout(this)
        val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = sekil(t.kart, t.yaricap - 6) }
        yuvarlat(iv, t.yaricap - 6)
        f.addView(iv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val rozet = yazi("✓", 12f, t.vurguYazi, true).apply { gravity = Gravity.CENTER; background = gradyan(t.vurgu, t.vurgu2, 20) }
        f.addView(rozet, FrameLayout.LayoutParams(px(22), px(22), Gravity.TOP or Gravity.END).apply { setMargins(0, px(6), px(6), 0) })
        // Çoklu seçim işareti (sol üst) ve işaretli çerçevesi
        val isaret = yazi("", 13f, Color.WHITE, true).apply { gravity = Gravity.CENTER }
        f.addView(isaret, FrameLayout.LayoutParams(px(26), px(26), Gravity.TOP or Gravity.START).apply { setMargins(px(6), px(6), 0, 0) })
        val cerceve = View(this)
        f.addView(cerceve, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        fun durum(acik: Boolean) { iv.alpha = if (acik || secimModu) 1f else .4f; rozet.visibility = if (acik) View.VISIBLE else View.GONE }
        fun isaretCiz() {
            val var_ = g.id in isaretli
            isaret.visibility = if (secimModu) View.VISIBLE else View.GONE
            isaret.text = if (var_) "✓" else ""
            isaret.background = if (var_) sekil(0xFF1E88E5.toInt(), 13, Color.WHITE) else sekil(0x66000000, 13, Color.WHITE)
            cerceve.background = if (secimModu && var_) sekil(0x331E88E5, t.yaricap - 6).apply { setStroke(px(3), 0xFF1E88E5.toInt()) } else null
        }
        kareGuncelle[g.id] = { isaretCiz() }
        durum(g.acik); isaretCiz()
        kucukHavuz.execute { val b = Cizici.arkaPlanKucuk(this, g, en / 2, en * 8 / 9); runOnUiThread { iv.setImageBitmap(b) } }
        f.setOnClickListener {
            if (secimModu) { if (!isaretli.remove(g.id)) isaretli.add(g.id); isaretCiz(); sayacYaz(); return@setOnClickListener }
            val x = st.gorseller(); val j = x.indexOfFirst { it.id == g.id }; if (j < 0) return@setOnClickListener
            x[j].acik = !x[j].acik; st.kaydetGorseller(x); durum(x[j].acik) }
        f.setOnLongClickListener {
            if (secimModu) { if (!isaretli.remove(g.id)) isaretli.add(g.id); isaretCiz(); sayacYaz(); return@setOnLongClickListener true }
            val benim = benimMi(g)
            val ops = arrayOf("☑️ Çoklu seç (toplu sil)", "Şimdi uygula", "Kilit önizlemesinde göster", "Saat ve söz yerleşimi", if (benim) "✋ Elle düzenle (saat yeri, fotoğrafın görünen alanı)" else "✋ Elle düzenle (saati taşı, büyüt/küçült)", if (benim) "Sil" else "Sil (hazır görsel)")
            AlertDialog.Builder(this).setTitle(g.ad).setItems(ops) { _, w ->
                when (w) {
                    0 -> { isaretli.clear(); isaretli.add(g.id); secimModuAyarla(true) }
                    1 -> { st.gIndex = i; uygula() }
                    2 -> { st.gIndex = i; sayfa = 1; kur() }
                    3 -> yerlesimDialog(g)
                    4 -> duzenleyici(g)
                    else -> AlertDialog.Builder(this).setTitle("Görsel silinsin mi?").setMessage(g.ad + if (benim) "" else "\n\nHazır görseller silinince listeye geri gelmez.").setPositiveButton("Sil") { _, _ -> topluSil(setOf(g.id)); yenile() }.setNegativeButton("Vazgeç", null).show()
                } }.show(); true }
        return f
    }

    // ---------- Sözler ----------
    private fun sozSayfa() {
        val l = st.sozler()
        fun kat(s: Soz) = s.kategori.ifBlank { "Benim" }
        val kategoriler = listOf("Tümü") + l.map { kat(it) }.distinct()
        if (sozKategori !in kategoriler) sozKategori = "Tümü"
        val gorunen = l.indices.filter { sozKategori == "Tümü" || kat(l[it]) == sozKategori }
        baslik("Ayet ve Hadisler"); altBaslik("${l.size} kayıt · ${l.count { it.acik }} seçili · ayetler sure ve ayet numarasıyla, hadisler kitap ve numarasıyla · basılı tut: sil")
        val cipler = LinearLayout(this)
        kategoriler.forEach { k ->
            val sec = k == sozKategori
            val c = yazi(k, 13f, if (sec) t.vurguYazi else t.soluk, sec).apply { setPadding(px(14), px(8), px(14), px(8))
                background = if (sec) gradyan(t.vurgu, t.vurgu2, 40) else sekil(t.kart, 40, t.cerceve)
                setOnClickListener { sozKategori = k; yenile() } }
            cipler.addView(c, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = px(8) })
        }
        ekle(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(cipler) }, 14)
        kart().also { k -> satir(k, "📖", "Kur'ân-ı Kerîm · 114 sure, Arapça ve meal", deger("Aç"), true) { sayfa = 5; kur() }; ekle(k, 12) }
        val hepsiAcik = gorunen.all { l[it].acik }
        yatay(hap("Şimdi uygula", true) { uygula() }, hap("+ Söz ekle", false) { sozEkle() }, hap(if (hepsiAcik) "Bunları kaldır" else "Bunları seç", false) {
            val x = st.sozler(); gorunen.forEach { x[it].acik = !hepsiAcik }; st.kaydetSozler(x); yenile() })
        val g = kart()
        satir(g, "🔄", "Otomatik değiştir (görsel ve söz)", anahtar(st.aktif) { st.aktif = it; Degistirici.zamanla(this) })
        satir(g, "⏱️", "Değişim sıklığı", deger(SIKLIK_AD[SIKLIK.indexOf(st.aralikDk).let { if (it < 0) 2 else it }])) {
            secDialog("Değişim sıklığı", SIKLIK_AD, SIKLIK.indexOf(st.aralikDk)) { st.aralikDk = SIKLIK[it]; Degistirici.zamanla(this); yenile() } }
        satir(g, "✅", "Yalnızca kaynaklı olanlar (kendi eklediklerim hariç)", anahtar(st.yalnizDogrulanmis) { st.yalnizDogrulanmis = it })
        satir(g, "📖", "Kaynak satırını göster", anahtar(st.kaynakGoster) { st.kaynakGoster = it }, true)
        ekle(g, 14)
        bolum("${gorunen.size} söz")
        gorunen.forEach { i -> ekle(sozKart(l[i], i), 8) }
    }

    private fun sozKart(s: Soz, i: Int): View {
        val k = kart().apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(14), px(13), px(14), px(13)) }
        val kutu = yazi("", 12f, t.vurguYazi, true).apply { gravity = Gravity.CENTER }
        fun durum(a: Boolean) { kutu.text = if (a) "✓" else ""; kutu.background = if (a) gradyan(t.vurgu, t.vurgu2, 7) else sekil(Color.TRANSPARENT, 7, t.soluk) }
        durum(s.acik)
        k.addView(kutu, LinearLayout.LayoutParams(px(22), px(22)).apply { topMargin = px(2) })
        val m = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        m.addView(yazi("“${s.metin}”", 14.5f))
        m.addView(yazi(s.kisi + if (s.kaynak.isNotBlank()) " · ${s.kaynak}" else "", 12f, t.soluk).apply { setPadding(0, px(5), 0, 0) })
        val (rz, rr, ry) = when (s.durum) { "v" -> Triple(if (s.kategori == "Hadis") "Sahih · kaynaklı" else "Kaynaklı", 0x332ECC71, 0xFF3DDC84.toInt()); "k" -> Triple("Kontrol edilmedi", 0x33F1C40F, 0xFFE6B800.toInt()); else -> Triple("Benim eklediğim", (t.vurgu and 0x00FFFFFF) or 0x33000000, t.vurgu) }
        m.addView(yazi(rz, 10.5f, ry, true).apply { setPadding(px(8), px(3), px(8), px(3)); background = sekil(rr, 6) },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = px(7) })
        k.addView(m, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = px(12) })
        k.setOnClickListener { val x = st.sozler(); x[i].acik = !x[i].acik; st.kaydetSozler(x); durum(x[i].acik) }
        k.setOnLongClickListener {
            val ops = arrayOf("Şimdi uygula", "Kilit önizlemesinde göster", "Sil")
            AlertDialog.Builder(this).setItems(ops) { _, w ->
                if (w == 0) { st.sIndex = i; uygula() }
                else if (w == 1) { st.sIndex = i; sayfa = 1; kur() }
                else AlertDialog.Builder(this).setTitle("Söz silinsin mi?").setMessage("“" + s.metin.take(120) + "”").setPositiveButton("Sil") { _, _ -> val x = st.sozler(); x.removeAt(i); st.kaydetSozler(x); st.sIndex = -1; yenile() }.setNegativeButton("Vazgeç", null).show() }.show(); true }
        return k
    }

    // ---------- Kur'ân-ı Kerîm ----------
    private var kuranSure = 1
    private var kuranBas = 0
    private val KURAN_SAYFA = 30

    private fun kuranSayfa() {
        val v = Kuran.sureler(this)
        baslik("Kur'ân-ı Kerîm"); altBaslik("114 sure, tüm ayetler · Arapça asıl metin ve Diyanet İşleri meali, kaynaktaki gibi, değiştirilmeden · ayete dokunun: kilit ekranına koyun")
        yatay(hap("‹ Ayet/Hadis", false) { sayfa = 2; kur() })
        val k = kart()
        for (n in 1..114) satir(k, "$n", Kuran.sureAdi(n), deger("${v[n]?.lastOrNull()?.son ?: 0} ayet"), n == 114) { kuranSure = n; kuranBas = 0; sayfa = 6; kur() }
        ekle(k, 14)
        ekle(yazi("Arapça metin: Kral Fahd Mushaf Matbaası Hafs metni (quran-api, ara-quranuthmanihaf). Meal: Diyanet İşleri meali (tanzil.net, quran-api tur-diyanetisleri). Mealde birlikte çevrilmiş ardışık ayetler tek satırda gösterilir. Yazı tipi: Amiri Quran (SIL OFL).", 11.5f, t.soluk), 14)
    }

    private fun sureSayfa() {
        val l = Kuran.sureler(this)[kuranSure] ?: emptyList(); val n = kuranSure
        getSharedPreferences("kilit", MODE_PRIVATE).edit().putInt("sonSure", n).apply()
        kuranBas = kuranBas.coerceIn(0, maxOf(0, l.size - 1))
        baslik("$n. ${Kuran.sureAdi(n)} Sûresi"); altBaslik("${l.lastOrNull()?.son ?: 0} ayet · ayete dokunun: kilit ekranına koyun ya da listeye ekleyin")
        yatay(hap("‹ Sureler", false) { sayfa = 5; kur() },
            hap("‹ Önceki", false) { if (n > 1) { kuranSure = n - 1; kuranBas = 0; kur() } },
            hap("Sonraki ›", false) { if (n < 114) { kuranSure = n + 1; kuranBas = 0; kur() } })
        val arap = Kuran.arapcaYazi(this)
        if (kuranBas == 0 && n != 1 && n != 9) Kuran.besmele(this)?.let { b ->
            ekle(yazi(b, 24f, t.yazi).apply { typeface = arap; gravity = Gravity.CENTER; textDirection = View.TEXT_DIRECTION_RTL }, 16) }
        val son = minOf(l.size, kuranBas + KURAN_SAYFA)
        for (g in l.subList(kuranBas, son)) {
            val k = kart().apply { setPadding(px(16), px(12), px(16), px(14)); setOnClickListener { ayetDialog(g) } }
            val ust = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            ust.addView(yazi(g.ayetYazi, 12.5f, t.vurguYazi, true).apply { setPadding(px(10), px(3), px(10), px(3)); background = gradyan(t.vurgu, t.vurgu2, 30) })
            ust.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            ust.addView(yazi("🔒 Kilit ekranına koy", 12.5f, t.soluk).apply { setOnClickListener { ayetDialog(g) } })
            k.addView(ust)
            k.addView(yazi(Kuran.arapcaMetin(g), 23f, t.yazi).apply { typeface = arap; gravity = Gravity.END; textDirection = View.TEXT_DIRECTION_RTL; setLineSpacing(0f, 1.25f) },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(10) })
            k.addView(yazi(g.meal, 15f, t.yazi).apply { setLineSpacing(0f, 1.12f) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(10) })
            ekle(k, 12)
        }
        if (l.size > KURAN_SAYFA) {
            ekle(yazi("${l[kuranBas].bas}-${l[son - 1].son}. ayetler gösteriliyor (toplam ${l.last().son})", 12.5f, t.soluk).apply { gravity = Gravity.CENTER }, 14)
            yatay(hap("‹ Önceki ayetler", false) { if (kuranBas > 0) { kuranBas = maxOf(0, kuranBas - KURAN_SAYFA); kur() } },
                hap("Sonraki ayetler ›", son < l.size) { if (son < l.size) { kuranBas = son; kur() } })
        } else if (n < 114) yatay(hap("Sonraki sure: ${Kuran.sureAdi(n + 1)} ›", true) { kuranSure = n + 1; kuranBas = 0; kur() })
    }

    /** Ayeti kilit ekranı listesine ekler (zaten varsa onu kullanır); hemenKoy ise onu seçer. */
    private fun ayetEkle(g: Kuran.Grup, hemenKoy: Boolean): Int {
        val l = st.sozler(); var i = l.indexOfFirst { it.id == g.id }
        if (i < 0) { l.add(0, Kuran.soz(g)); i = 0 } else l[i].acik = true
        st.kaydetSozler(l); if (hemenKoy) st.sIndex = i
        return i
    }

    private fun ayetDialog(g: Kuran.Grup) {
        val uzun = when { g.meal.length > 700 -> "\n\nBu ayet çok uzun: kilit ekranında tamamı küçük yazıyla gösterilir."; g.meal.length > 300 -> "\n\nUzun ayet: kilit ekranında tamamı, sığması için daha küçük yazıyla gösterilir."; else -> "" }
        AlertDialog.Builder(this).setTitle(g.kaynak).setMessage(g.meal + uzun)
            .setPositiveButton("Kilit ekranına koy") { _, _ -> ayetEkle(g, true); uygula() }
            .setNeutralButton("Listeye ekle") { _, _ -> ayetEkle(g, false); Toast.makeText(this, "Ayet/Hadis listesine eklendi", Toast.LENGTH_SHORT).show() }
            .setNegativeButton("Vazgeç", null).show()
    }

    private fun sozEkle() {
        val f = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(8), px(20), 0) }
        val m = EditText(this).apply { hint = "Metin (ayet meali, hadis, dua)"; minLines = 2 }
        val k = EditText(this).apply { hint = "Tür (ör. Kur'ân-ı Kerîm, Hadis-i Şerif)" }
        val y = EditText(this).apply { hint = "Kaynak (ör. Bakara Sûresi, 286. ayet)" }
        listOf(m, k, y).forEach { f.addView(it) }
        AlertDialog.Builder(this).setTitle("Ayet / hadis / dua ekle").setView(f).setNegativeButton("Vazgeç", null)
            .setPositiveButton("Ekle") { _, _ -> if (m.text.isBlank()) return@setPositiveButton
                val l = st.sozler(); l.add(0, Soz("u${System.nanoTime()}", m.text.toString().trim(), k.text.toString().trim().ifEmpty { "Bilinmiyor" }, y.text.toString().trim(), "u"))
                st.kaydetSozler(l); st.sIndex = 0; yenile() }.show()
    }

    // ---------- Namaz vakitleri ----------
    /** Ana sayfadaki kısa vakit kartı: sıradaki vakit ve bugünün altı vakti. */
    private fun vakitOzet(ustDp: Int) {
        val sn = Vakit.sonraki(this); val g = sn.gun
        val k = kart().apply { setPadding(px(16), px(14), px(16), px(14)); setOnClickListener { sayfa = 4; kur() } }
        k.addView(yazi("🕌 ${Vakit.yerAdi(this)}" + Vakit.gun(this).hicri.let { if (it.isNotBlank()) "  ·  $it" else "" }, 12.5f, t.soluk))
        k.addView(yazi("${sn.ad} ${sn.saat}  ·  ${Vakit.kalanYazi(sn.kalanDk)} kaldı", 18f, t.yazi, true).apply { setPadding(0, px(4), 0, px(8)) })
        val r = LinearLayout(this)
        for (i in 0 until 6) { val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            c.addView(yazi(Vakit.ADLAR[i], 11f, if (i == sn.i) vurguMetin else t.soluk, i == sn.i).apply { gravity = Gravity.CENTER })
            c.addView(yazi(g.v[i], 13.5f, if (i == sn.i) vurguMetin else t.yazi, true).apply { gravity = Gravity.CENTER })
            r.addView(c, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
        k.addView(r)
        ekle(k, ustDp)
    }

    private fun vakitSayfa() {
        if (!zumrut) baslik("Namaz Vakitleri")
        val son = Vakit.sonCekim(this)
        val g0 = Vakit.gun(this)
        if (zumrut) zumVakit()
        altBaslik(if (g0.resmi) "Diyanet İşleri Başkanlığı vakitleri · son güncelleme " + java.text.SimpleDateFormat("d MMMM HH:mm", Locale("tr")).format(java.util.Date(son))
            else "İnternetten alınamadı: Diyanet yöntemiyle telefonda hesaplandı (1-2 dk fark olabilir). İnternet açılınca kendiliğinden güncellenir.")
        if (!zumrut) vakitOzet(14)
        yatay(hap("📍 Konum: ${Vakit.yerAdi(this)}", true) { konumSec() }, hap("↻ Güncelle", false) {
            Toast.makeText(this, "Vakitler alınıyor…", Toast.LENGTH_SHORT).show()
            arka.execute { val ok = Vakit.cek(applicationContext); runOnUiThread { Toast.makeText(this, if (ok) "Diyanet vakitleri güncellendi" else "İnternete bağlanılamadı", Toast.LENGTH_SHORT).show(); yenile(); yeniden() } } })
        val al = kart(); satir(al, "🔔", "Ezan ve alarmlar", deger(alarmOzet()), true) { git(14) }; ekle(al, 12)
        val ok = kart()
        satir(ok, "🛰️", "Konumu otomatik bul", anahtar(Konum.otomatik(this)) { v -> Konum.otomatikAyarla(this, v)
            if (v) { if (Konum.izinVar(this)) konumBul(true) else konumIzni.launch(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION)) } }, true)
        if (Konum.otomatik(this) && Konum.izinVar(this) && !Konum.arkaIzin(this)) satir(ok, "🔓", "Ekran açılınca da konumu yenile", deger("İzin ver  ›"), true) { arkaKonumIste() }
        if (Konum.otomatik(this) && Konum.izinVar(this)) satir(ok, "🎯", "Konumu şimdi bul", deger(""), true) { konumBul(true) }
        ekle(ok, 10)
        val durum = listOfNotNull(if (Konum.otomatik(this)) Konum.durum(this) else null, Vakit.yerNotu(this))
        if (durum.isNotEmpty()) ekle(yazi(durum.joinToString("\n"), 13f, t.yazi).apply { setPadding(px(4), 0, px(4), 0) }, 8)
        ekle(yazi((if (Konum.otomatik(this)) "Açıkken telefonun konumundan il ve ilçe bulunur, elle seçmeye gerek kalmaz. " + (if (Konum.arkaIzin(this)) "Ekran açıldıkça da yenilenir (en çok 10 dakikada bir)." else "Şu an yalnız uygulama açılınca yenilenir. Ekran açıldıkça da yenilensin istiyorsanız konum iznini \"Her zaman izin ver\" yapın.") else "Kapalıyken yukarıdaki Konum düğmesinden il ve ilçeyi elle seçersiniz.") + "\nİlçe orta noktaları: OCHA / Harita Genel Komutanlığı (CC BY-IGO).", 12f, t.soluk).apply { setPadding(px(4), 0, px(4), 0) }, 6)
        yatay(hap("📅 Aylık takvim", false) { ayKayma = 0; imsakiye = false; sayfa = 13; kur() }, hap("🌙 Dinî günler", false) { sayfa = 11; kur() })
        DiniGunler.ramazan(this)?.let { (b, _) -> val g = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), b)
            if (g <= 60) yatay(hap(if (g > 0) "Ramazan imsakiyesi · $g gün kaldı" else "Ramazan imsakiyesi", g <= 0) { imsakiye = true; sayfa = 13; kur() }) }
        kerahatKarti()
        bolum("Önümüzdeki günler")
        val k = Calendar.getInstance()
        val tablo = kart().apply { setPadding(px(10), px(10), px(10), px(10)) }
        val bas = LinearLayout(this)
        bas.addView(yazi("Tarih", 11f, t.soluk, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.5f))
        Vakit.ADLAR.forEach { bas.addView(yazi(it, 11f, t.soluk, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
        tablo.addView(bas)
        for (d in 0 until 7) {
            val g = Vakit.gun(this, k)
            val r = LinearLayout(this).apply { setPadding(0, px(7), 0, 0) }
            r.addView(yazi(if (d == 0) "Bugün" else "${k.get(Calendar.DAY_OF_MONTH)}.${k.get(Calendar.MONTH) + 1}", 12f, if (d == 0) vurguMetin else t.yazi, d == 0), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.5f))
            g.v.forEach { r.addView(yazi(it, 12.5f, t.yazi).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
            tablo.addView(r)
            k.add(Calendar.DAY_OF_MONTH, 1)
        }
        ekle(tablo, 0)
        ekle(yazi("Kilit ekranında sıradaki vakit ve kalan süre her dakika güncellenir (Xiaomi düzeni ve saat servisi açıkken). Vakitler ilçenize göre Diyanet'ten yaklaşık bir aylık alınır ve telefonda saklanır; internet olmasa da çalışır.", 12f, t.soluk).apply { setPadding(px(4), 0, px(4), 0) }, 10)
    }

    // ---------- Ezan ve alarmlar ----------
    private var taslak: Alarm? = null // düzenlenen alarm; Kaydet'e basılana kadar yazılmaz
    private var dinlenen: android.media.MediaPlayer? = null
    private var dinlenenId = ""
    private val bildirimIzni = registerForActivityResult(ActivityResultContracts.RequestPermission()) { v -> if (!v) Toast.makeText(this, "Bildirim izni olmadan vakit bildirimi ekrana gelmez", Toast.LENGTH_LONG).show(); if (sayfa == 14 || sayfa == 19 || sayfa == 20) yenile() }
    private val sesSec = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) arka.execute {
        val id = Sesler.dosyaEkle(applicationContext, u)
        runOnUiThread { if (id == null) Toast.makeText(this, "Bu dosya çalınamıyor. MP3, OGG, M4A ya da WAV seçin.", Toast.LENGTH_LONG).show() else { taslak = taslak?.copy(ses = id) }; if (sayfa == 16) yenile() } } }
    private fun bildirimAcik() = EzanKontrol.bildirimAcik(this)
    private fun bildirimAyari() { if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED && !bildirimSoruldu) { bildirimSoruldu = true; bildirimIzni.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        else runCatching { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) } }
    private var bildirimSoruldu = false
    private fun saatYaz(ms: Long): String { val f = java.text.SimpleDateFormat("HH:mm", TR).format(java.util.Date(ms))
        val g = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
        return when (g) { 0L -> f; 1L -> "yarın $f"; else -> java.text.SimpleDateFormat(if (g < 7) "EEEE HH:mm" else "d MMMM HH:mm", TR).format(java.util.Date(ms)) } }
    private fun alarmOzet() = when { Alarmlar.sus(this) > System.currentTimeMillis() -> "Susturuldu"; else -> Alarmlar.liste(this).count { it.acik }.let { if (it == 0) "Kapalı" else "$it açık" } }

    /** İki satırlı alarm satırı: ad, açıklama ve aç/kapat düğmesi; satıra dokununca düzenleme açılır. */
    private fun alarmSatir(k: LinearLayout, ikon: String, ad: String, alt: String, sag: View?, son: Boolean, tik: (() -> Unit)?) {
        val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(px(14), px(11), px(14), px(11)); minimumHeight = px(60); if (tik != null) setOnClickListener { tik() } }
        r.addView(yazi(ikon, 18f).apply { gravity = Gravity.CENTER; background = sekil((t.vurgu and 0x00FFFFFF) or 0x22000000, 12) }, LinearLayout.LayoutParams(px(40), px(40)))
        val s = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        s.addView(yazi(ad, 15.5f, t.yazi, true)); if (alt.isNotEmpty()) s.addView(yazi(alt, 12.5f, t.soluk))
        r.addView(s, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = px(12); marginEnd = px(8) }); if (sag != null) r.addView(sag); k.addView(r)
        if (!son) k.addView(View(this).apply { setBackgroundColor(t.cerceve) }, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, px(1) / 2)).apply { marginStart = px(66) })
    }
    private fun alarmAlt(a: Alarm): String { val z = Alarmlar.sonraki(this, a, System.currentTimeMillis())
        val ne = if (a.vakit < 6 && a.fark == 0) Vakit.ADLAR[a.vakit] else if (a.fark == 0) "Vaktinde" else "${if (a.vakit < 6) Vakit.ADLAR[a.vakit] else if (a.vakit == 9) "Bitişinden" else "Başlamasından"} ${Alarmlar.farkYazi(a.fark)}"
        return "$ne${z?.let { " · " + saatYaz(it) } ?: ""}\n${if (a.ramazan) "Ramazan'da " + Alarmlar.gunYazi(a.gunler).lowercase(TR) else Alarmlar.gunYazi(a.gunler)} · ${Sesler.bul(this, a.ses).ad}" }

    private fun alarmSayfa() {
        val simdi = System.currentTimeMillis(); val l = Alarmlar.liste(this); val sus = Alarmlar.sus(this)
        yatay(hap("‹ Vakitler", false) { git(4) }, hap("＋ Alarm ekle", true) { taslak = Alarm("u" + simdi, Alarmlar.DIGER, "Hatırlatma", 2, -15, Alarmlar.HERGUN, "bip", true); git(15) })
        baslik("Ezan ve alarmlar")
        val s = Alarmlar.siradaki(this)
        altBaslik(when { sus > simdi -> "Alarmlar susturuldu"; s != null -> "Sıradaki: ${s.second.ad}, ${saatYaz(s.first)} · ${Vakit.yerAdi(this)}"; else -> "Açık alarm yok. İstediklerinizi yandaki düğmeden açın." })
        if (sus > simdi) { val k = kart(); satir(k, "🔕", if (sus == Long.MAX_VALUE) "Bütün alarmlar kapalı" else "Yarına kadar susturuldu", deger("Yeniden aç"), true) { Alarmlar.susAyarla(this, 0L); yenile() }; ekle(k, 14) }
        // Ezanın aksamasına yol açan ayarlar ve deneme ayrı sayfada
        run { val n = if (l.any { it.acik }) EzanKontrol.eksikSayisi(EzanKontrol.denetle(this)) else -1; val k = kart()
            satir(k, "🛡️", "Ezan kontrolü", deger(when { n < 0 -> ""; n == 0 -> "Hazır"; else -> "$n eksik" }), true) { git(20) }; ekle(k, 14) }
        Alarmlar.GRUP_AD.forEachIndexed { g, ad -> val x = l.filter { it.grup == g }; if (x.isEmpty()) return@forEachIndexed
            bolum(ad); val k = kart()
            x.forEachIndexed { i, a -> alarmSatir(k, Sesler.bul(this, a.ses).simge, a.ad, alarmAlt(a), anahtar(a.acik) { v -> Alarmlar.yaz(this, a.copy(acik = v))
                if (v && !bildirimAcik()) bildirimAyari(); kaydir.post { if (sayfa == 14) yenile() } }.apply { contentDescription = a.ad + if (a.acik) " açık" else " kapalı" }, i == x.lastIndex) { taslak = a; git(15) } }
            ekle(k) }
        bolum("Genel"); val k = kart()
        satir(k, "🧪", "1 dakika sonra dene", deger("")) { val a = l.firstOrNull { it.acik && it.grup == Alarmlar.EZAN } ?: l.first(); if (!bildirimAcik()) bildirimAyari()
            Alarmlar.tekKur(this, a, 60_000L); Toast.makeText(this, "${a.ad} 1 dakika sonra çalacak. Ekranı kapatıp bekleyin.", Toast.LENGTH_LONG).show(); yenile() }
        satir(k, "🔕", "Alarmları sustur", deger("")) { AlertDialog.Builder(this).setTitle("Alarmları sustur").setItems(arrayOf("Yarına kadar", "Ben açana kadar")) { _, w ->
            Alarmlar.susAyarla(this, if (w == 1) Long.MAX_VALUE else Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis); yenile() }.show() }
        val dz = listOf(100, 80, 60, 40, 20)
        satir(k, "🔊", "Ses düzeyi (telefonun alarm sesine göre)", deger("%" + Alarmlar.duzey(this))) { secDialog("Ses düzeyi", dz.map { "%$it" }, dz.indexOf(Alarmlar.duzey(this))) { Alarmlar.duzeyAyarla(this, dz[it]); yenile() } }
        satir(k, "🌙", "Ezanda tam ekran sayfa aç", anahtar(Alarmlar.ayar(this, "tamEkran", true)) { Alarmlar.ayarla(this, "tamEkran", it); kaydir.post { if (sayfa == 14) yenile() } })
        satir(k, "🔄", "Telefonu yüzüstü çevirince sustur", anahtar(Alarmlar.ayar(this, "cevir", true)) { Alarmlar.ayarla(this, "cevir", it) })
        satir(k, "📳", "Titreşim", anahtar(Alarmlar.ayar(this, "titre", true)) { Alarmlar.ayarla(this, "titre", it) }, !Degistirici.xiaomi)
        if (Degistirici.xiaomi) satir(k, "🚀", "Otomatik başlatmaya izin ver (Xiaomi)", deger(""), true) { otoBaslat() }
        ekle(k)
        not("Alarm açıkken durum çubuğunda küçük bir saat simgesi görünür; telefon uykudayken de tam vaktinde çalması bununla sağlanır. Kerahat süreleri yaklaşıktır.")
    }

    // ---------- Ezan kontrolü (20) ----------
    private fun ezanDuzelt(ne: EzanKontrol.Is) {
        fun ac(vararg n: Intent) { for (x in n) if (runCatching { startActivity(x) }.isSuccess) return; Toast.makeText(this, "Bu ayar sayfası telefonunuzda açılamadı", Toast.LENGTH_LONG).show() }
        val paket = Uri.parse("package:$packageName"); val uygulama = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, paket)
        when (ne) {
            EzanKontrol.Is.ALARM -> git(14)
            EzanKontrol.Is.SUS -> { Alarmlar.susAyarla(this, 0L); yenile() }
            EzanKontrol.Is.BILDIRIM -> bildirimAyari()
            EzanKontrol.Is.TAM_SAAT -> if (Build.VERSION.SDK_INT >= 31) ac(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, paket), uygulama)
            EzanKontrol.Is.TAM_EKRAN -> if (Build.VERSION.SDK_INT >= 34) ac(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, paket), uygulama)
            EzanKontrol.Is.PIL -> pilAyari()
            EzanKontrol.Is.ARKA_PLAN -> ac(uygulama)
            EzanKontrol.Is.SES -> { val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager; val tur = android.media.AudioManager.STREAM_ALARM
                // Uygulamadaki düzey düşükse telefonun sesini açmak yetmez
                if (Alarmlar.duzey(this) < 60) Alarmlar.duzeyAyarla(this, 100)
                runCatching { am.setStreamVolume(tur, maxOf(am.getStreamVolume(tur), (am.getStreamMaxVolume(tur) * 7 + 9) / 10), android.media.AudioManager.FLAG_SHOW_UI) }.onFailure { ac(Intent(Settings.ACTION_SOUND_SETTINGS)) }; yenile() }
            EzanKontrol.Is.SESSIZ -> { Alarmlar.kaydet(this, Alarmlar.liste(this).map { if (it.acik) it.copy(sessizde = true) else it }); yenile() }
            EzanKontrol.Is.RAHATSIZ -> ac(Intent("android.settings.ZEN_MODE_SETTINGS"), Intent(Settings.ACTION_SOUND_SETTINGS))
            EzanKontrol.Is.XIAOMI_BASLAT -> otoBaslat()
            EzanKontrol.Is.XIAOMI_KILIT -> runCatching { KilitParallax.xiaomiIzinAc(this) }.onFailure { ac(uygulama) }
        }
    }
    private fun ezanKontrolSayfa() {
        Alarmlar.kur(this) // uygulama zorla durdurulduysa silinen alarm yeniden kurulur
        val l = EzanKontrol.denetle(this); val n = EzanKontrol.eksikSayisi(l); val u = l.count { it.durum == EzanKontrol.Durum.UYARI }; val b = l.count { it.durum == EzanKontrol.Durum.BILINMIYOR }
        yatay(hap("‹ Ezan ve alarmlar", false) { git(14) })
        baslik("Ezan kontrolü")
        altBaslik(when { n > 0 -> "$n eksik var. Düzeltmek için satıra dokunun."; u > 0 -> "Eksik yok, $u uyarı var."; b > 0 -> "Eksik görünmüyor. $b ayara sizin bakmanız gerekiyor."; else -> "Ayarlar hazır. Bir kez de deneme yapın." })
        val k = kart()
        l.forEachIndexed { i, m -> val iyi = m.durum == EzanKontrol.Durum.TAMAM
            alarmSatir(k, m.durum.simge, m.ad, m.aciklama, if (iyi) null else deger(if (m.durum == EzanKontrol.Durum.BILINMIYOR) "Bak" else "Düzelt"), i == l.lastIndex, if (iyi) null else ({ ezanDuzelt(m.ne) })) }
        ekle(k, 14)

        bolum("Deneme"); val d = kart(); val bek = Alarmlar.tekBekleyen(this); val calan = Calar.calan; var geri: TextView? = null
        when {
            calan != null -> satir(d, "🔊", "${calan.ad} çalıyor", deger("Durdur"), true) { Calar.durdur(this) }
            bek != null -> satir(d, "⏳", "${bek.second.ad} bekliyor", deger("").also { geri = it }, true) { Alarmlar.tekSil(this); yenile() }
            else -> { fun dene(sn: Int) { val x = Alarmlar.liste(this); val a = x.firstOrNull { it.acik && it.grup == Alarmlar.EZAN } ?: x.first(); if (!bildirimAcik()) { bildirimAyari(); return }
                    Alarmlar.tekKur(this, a, sn * 1000L); if (sn >= 60) Toast.makeText(this, "Ekranı kapatıp bekleyin", Toast.LENGTH_LONG).show(); yenile() }
                satir(d, "🧪", "10 saniye sonra çal", deger("")) { dene(10) }
                satir(d, "🌙", "1 dakika sonra çal (ekranı kapatın)", deger(""), true) { dene(60) } }
        }
        ekle(d)

        val son = EzanKontrol.kayitlar(this).take(5)
        bolum("Son çalışlar"); val s = kart()
        if (son.isEmpty()) satir(s, "🕘", "Henüz kayıt yok", null, true)
        son.forEachIndexed { i, x -> val caldi = x.sonuc == EzanKontrol.Sonuc.CALDI; val kacti = x.sonuc == EzanKontrol.Sonuc.KACTI
            alarmSatir(s, if (kacti) "❌" else if (x.gecDk > 0 || !caldi && x.sonuc != EzanKontrol.Sonuc.BILDIRIM) "⚠️" else "✅", x.ad,
                java.text.SimpleDateFormat("d MMMM HH:mm", TR).format(java.util.Date(x.an)) + " · " + (if (kacti) "" else if (x.gecDk > 0) "${x.gecDk} dk geç, " else "zamanında, ") + x.sonuc.yazi, null, i == son.lastIndex, null) }
        ekle(s)
        not("Ekran kapalıyken yapılan deneme gerçek ezana en yakın olanıdır. Telefonu yeniden başlattıktan sonra da bir kez deneyin.")

        // Deneme çalınca, bitince ya da sonuç yazılınca sayfa kendini yeniler
        fun iz() = "${Calar.calan?.id} ${Alarmlar.tekBekleyen(this)?.first} ${EzanKontrol.kayitlar(this).firstOrNull()?.let { "${it.an}${it.sonuc}" }}"
        val ilk = iz()
        sayac.post(object : Runnable { override fun run() { if (sayfa != 20) return; if (iz() != ilk) { yenile(); return }
            bek?.let { geri?.text = "${((it.first - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)} sn · İptal  ›" }; sayac.postDelayed(this, 500) } })
    }

    // ---------- Vakit bildirimi ve "Namazı kıldınız mı?" sorusu (19) ----------
    private fun soruSayfa() {
        geriHap("Ayarlar") { git(3) }; baslik("Vakit Bildirimi ve Namaz Sorusu")
        altBaslik("Bildirimdeki düğmeye dokununca namaz, kaza takvimine işlenir."); val vb = NamazSor.vakitBildir(this); val sor = NamazSor.acik(this)
        fun yaz(ad: String, izin: Boolean = false): (Boolean) -> Unit = { v -> NamazSor.ayarla(this, ad, v); if (v && izin && !bildirimAcik()) bildirimAyari(); kaydir.post { if (sayfa == 19) yenile() } }
        val a = kart(); satir(a, "🔔", "Vakit girince vakit sayfasını göster", anahtar(vb, yaz("vakit", true)))
        satir(a, "❓", "\"Namazı kıldınız mı?\" diye sor", anahtar(sor, yaz("sor", true)), !(vb || sor))
        if (vb || sor) satir(a, "🌙", "Ekran kapalı ya da kilitliyken tam ekran göster", anahtar(NamazSor.tamEkran(this), yaz("tamEkran")), true); ekle(a, 16)
        if (vb || sor) { val eksik = ArrayList<Triple<String, String, () -> Unit>>()
            if (!bildirimAcik() || NamazSor.kanalKapali(this)) eksik += Triple("🔔", "Bildirimlere izin ver", { bildirimAyari() })
            EzanKontrol.kilitEksik(this)?.let { ne -> eksik += Triple("🌙", if (ne == EzanKontrol.Is.TAM_EKRAN) "Tam ekran bildirime izin ver" else "Kilit ekranında göstermeye izin ver") { kilitIzinAc(ne) } }
            if (!(getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)) eksik += Triple("🔋", "Pil kısıtlamasını kaldır", { pilAyari() })
            if (eksik.isNotEmpty()) { bolum("Bildirimin aksamaması için"); val k = kart(); eksik.forEachIndexed { i, (ik, ad, f) -> satir(k, ik, ad, deger("Aç"), i == eksik.lastIndex) { f() } }; ekle(k, 0) } }
        if (sor) { bolum("Ne zaman sorulsun"); val k = kart(); val g = NamazSor.gecikme(this)
            satir(k, "⏱️", "Vakit girdikten sonra", deger("$g dk")) { secDialog("Vakit girdikten kaç dakika sonra", NamazSor.DAKIKA.map { "$it dakika" }, NamazSor.DAKIKA.indexOf(g)) { NamazSor.gecikmeAyarla(this, NamazSor.DAKIKA[it]); yenile() } }
            satir(k, "🔁", "Cevap yoksa vakit çıkınca yeniden sor", anahtar(NamazSor.sonSor(this), yaz("sonSor")), true); ekle(k, 0) }
        if (vb || sor) { bolum("Hangi vakitler"); val v = kart(); for (i in 0..4) satir(v, "🕌", Kaza.ADLAR[i], anahtar(NamazSor.ayar(this, "v$i", true), yaz("v$i")), !vb && i == 4)
            if (vb) satir(v, "🌅", "Güneşin doğuşu", anahtar(NamazSor.vakitAcik(this, NamazSor.GUNES), yaz("v${NamazSor.GUNES}")), true); ekle(v, 0) }
        if (vb || sor) { val k = kart(); satir(k, "🧪", "10 saniye sonra dene", deger(""), true) { if (!bildirimAcik()) bildirimAyari() else { NamazSor.dene(this, 10_000L, if (vb) NamazSor.VAKIT else NamazSor.SOR); Toast.makeText(this, "Ekranı kapatırsanız tam ekran, açık bırakırsanız üstten bildirim gelir.", Toast.LENGTH_LONG).show() } }; ekle(k, 16)
            not("Telefonu kullanırken bildirim üstten iner, ekran kapalı ya da kilitliyken tam sayfa açılır." + (if (sor) " \"Henüz kılmadım\" derseniz 30 dakika sonra yeniden sorulur. Yeni vakit girince açılan sayfada bir önceki namaz da sorulur; \"Kılmadım\" derseniz namaz kaza borcuna eklenir. Sabah ve yatsının son sorusu saat 09.00'dan önce gelmez." else "") + (if (vb) " Ezanı açık olan vakitlerde ayrıca vakit bildirimi gönderilmez." else "") + if (sor && Kaza.kilitli(this)) " Kaza bölümü kilitli olduğu için soru tam ekran açılmaz, kilit ekranında da içeriği gizli kalır." else "") }
    }
    /** Simgeye basılı tutunca açılan listenin seçimi. */
    private fun kisayolSec() { val h = Kisayollar.HEPSI; val sec = Kisayollar.secili(this).map { it.id }.toMutableSet()
        AlertDialog.Builder(this).setTitle("Simgeye basılı tutunca (en çok ${Kisayollar.EN_COK})").setMultiChoiceItems(h.map { it.ad }.toTypedArray(), BooleanArray(h.size) { h[it].id in sec }) { d, i, v ->
            if (v && sec.size >= Kisayollar.EN_COK) { (d as AlertDialog).listView.setItemChecked(i, false); Toast.makeText(this, "En çok ${Kisayollar.EN_COK} kısayol seçilebilir. Önce birini kaldırın.", Toast.LENGTH_SHORT).show() } else if (v) sec += h[i].id else sec -= h[i].id }
            .setPositiveButton("Tamam") { _, _ -> Kisayollar.sec(this, h.filter { it.id in sec }); yenile() }.setNegativeButton("Vazgeç", null).show() }

    private fun alarmDuzenle() {
        val a = taslak ?: return git(14); fun yaz(y: Alarm) { taslak = y; yenile() }
        yatay(hap("‹ Vazgeç", false) { taslak = null; git(14) }, hap("Kaydet", true) { if (a.gunler and Alarmlar.HERGUN == 0) { Toast.makeText(this, "En az bir gün seçin", Toast.LENGTH_SHORT).show(); return@hap }
            Alarmlar.yaz(this, a.copy(acik = true)); taslak = null; if (!bildirimAcik()) bildirimAyari(); git(14) })
        baslik(a.ad)
        altBaslik(Alarmlar.sonraki(this, a, System.currentTimeMillis())?.let { "Sıradaki: " + saatYaz(it) } ?: "Seçilen günlerde yaklaşan bir vakit yok")
        bolum("Zaman"); val k = kart()
        if (a.silinir) satir(k, "✏️", "Ad", deger(a.ad)) { metinSor("Hatırlatmanın adı", a.ad, false) { v -> if (v.isNotBlank()) yaz(a.copy(ad = v.trim().take(40))) } }
        // Hazır alarmların vakti sabittir; sabah ezanı imsak ya da güneşe göre kurulabilir
        val secenek = when { a.silinir -> Alarmlar.VAKIT_AD.indices.toList(); a.id == "e0" -> listOf(0, 1); else -> emptyList() }
        satir(k, "🕌", "Vakit", if (secenek.isEmpty()) yazi(Alarmlar.VAKIT_AD[a.vakit], 13.5f, t.soluk) else deger(Alarmlar.VAKIT_AD[a.vakit]), false, if (secenek.isEmpty()) null else ({
            secDialog("Hangi vakte göre?", secenek.map { Alarmlar.VAKIT_AD[it] }, secenek.indexOf(a.vakit)) { w -> val v = secenek[w]; yaz(a.copy(vakit = v, fark = if (a.id == "e0") (if (v == 1) -60 else 0) else a.fark)) } }))
        val yon = when { a.fark < 0 -> 0; a.fark == 0 -> 1; else -> 2 }
        satir(k, "⏱️", "Bildirim zamanı", deger(listOf("Önce", "Vaktinde", "Sonra")[yon]), yon == 1) { secDialog("Bildirim zamanı", listOf("Önce", "Vaktinde", "Sonra"), yon) { w -> val d = abs(a.fark).let { if (it == 0) 15 else it }; yaz(a.copy(fark = when (w) { 0 -> -d; 1 -> 0; else -> d })) } }
        if (yon != 1) { val d = abs(a.fark); val isr = if (a.fark < 0) -1 else 1
            val kutu = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            fun dug(s: String, ad: String, f: () -> Unit) = yazi(s, 20f, t.yazi, true).apply { gravity = Gravity.CENTER; contentDescription = ad; background = sekil(t.kart, 20, t.cerceve); setOnClickListener { f() } }
            kutu.addView(dug("−", "5 dakika azalt") { yaz(a.copy(fark = isr * (d - 5).coerceAtLeast(1))) }, LinearLayout.LayoutParams(px(40), px(40)))
            kutu.addView(yazi("$d dk", 16f, vurguMetin, true).apply { gravity = Gravity.CENTER; setOnClickListener { metinSor("Kaç dakika? (1-300)", "$d", true) { v -> v.toIntOrNull()?.takeIf { it in 1..300 }?.let { yaz(a.copy(fark = isr * it)) } } } }, LinearLayout.LayoutParams(px(72), px(40)))
            kutu.addView(dug("+", "5 dakika artır") { yaz(a.copy(fark = isr * (if (d == 1) 5 else d + 5).coerceAtMost(300))) }, LinearLayout.LayoutParams(px(40), px(40)))
            satir(k, "🔢", "Dakika", kutu, true) }
        ekle(k)
        bolum("Günler · ${Alarmlar.gunYazi(a.gunler)}"); val gr = LinearLayout(this)
        listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz").forEachIndexed { i, ad -> val v = a.gunler shr i and 1 == 1
            gr.addView(yazi(ad, 13f, if (v) t.vurguYazi else t.soluk, true).apply { gravity = Gravity.CENTER; setPadding(0, px(12), 0, px(12)); background = if (v) gradyan(t.vurgu, t.vurgu2, 14) else sekil(t.kart, 14, t.cerceve)
                setOnClickListener { yaz(a.copy(gunler = a.gunler xor (1 shl i))) } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = px(5) }) }
        ekle(gr)
        if (a.grup == Alarmlar.DIGER) { val r = kart(); satir(r, "🌙", "Yalnız Ramazan'da", anahtar(a.ramazan) { yaz(a.copy(ramazan = it)) }, true); ekle(r, 12) }
        bolum("Ses"); val se = kart()
        satir(se, Sesler.bul(this, a.ses).simge, "Ses", deger(Sesler.bul(this, a.ses).ad)) { git(16) }
        satir(se, "🔔", "Telefon sessizdeyken de çal", anahtar(a.sessizde) { taslak = a.copy(sessizde = it); kaydir.post { yenile() } }, true)
        ekle(se)
        if (a.silinir) yatay(hap("Hatırlatmayı sil", false) { AlertDialog.Builder(this).setMessage("\"${a.ad}\" silinsin mi?").setPositiveButton("Sil") { _, _ -> Alarmlar.sil(this, a.id); taslak = null; git(14) }.setNegativeButton("Vazgeç", null).show() }.apply { setTextColor(0xFFD9483B.toInt()) })
    }
    private fun metinSor(baslik: String, ilk: String, sayi: Boolean, f: (String) -> Unit) {
        val e = EditText(this).apply { setText(ilk); setSelection(ilk.length); isSingleLine = true; if (sayi) inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        AlertDialog.Builder(this).setTitle(baslik).setView(FrameLayout(this).apply { setPadding(px(22), px(8), px(22), 0); addView(e) }).setPositiveButton("Tamam") { _, _ -> f(e.text.toString()) }.setNegativeButton("Vazgeç", null).show()
    }

    private fun dinletDur() { runCatching { dinlenen?.release() }; dinlenen = null; dinlenenId = "" }
    private fun sesSayfa() {
        val a = taslak ?: return git(14)
        yatay(hap("‹ Geri", false) { git(15) }, hap("Tamam", true) { git(15) })
        baslik("Ses"); altBaslik("${a.ad} · dokununca seçilir ve dinletilir")
        val hepsi = HashMap<String, TextView>()
        fun isaretle() { hepsi.forEach { (id, v) -> v.text = if (dinlenenId == id) "■" else if (taslak?.ses == id) "✓" else "" } }
        fun dinlet(id: String) { val ayni = dinlenenId == id; dinletDur(); taslak = taslak?.copy(ses = id); if (!ayni && id != "sessiz") runCatching { val mp = android.media.MediaPlayer(); dinlenen = mp; dinlenenId = id
            Sesler.kaynak(this, mp, id, a.vakit <= 1); mp.setOnCompletionListener { dinletDur(); isaretle() }; mp.prepare(); mp.start() }.onFailure { dinletDur() }; isaretle() }
        fun grup(ad: String, l: List<Sesler.Ses>, uzun: ((Sesler.Ses) -> Unit)? = null) { if (l.isEmpty()) return; bolum(ad); val k = kart()
            l.forEachIndexed { i, s -> val v = yazi("", 18f, vurguMetin, true).apply { gravity = Gravity.CENTER; minWidth = px(28) }; hepsi[s.id] = v
                alarmSatir(k, s.simge, s.ad, s.alt, if (uzun == null) v else LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; addView(v); addView(yazi("Sil", 13.5f, 0xFFD9483B.toInt(), true).apply { setPadding(px(12), px(10), px(4), px(10)); setOnClickListener { uzun(s) } }) }, i == l.lastIndex) { dinlet(s.id) } }
            ekle(k) }
        grup("Kendi seslerim", Sesler.dosyalar(this)) { s -> AlertDialog.Builder(this).setMessage("\"${s.ad}\" silinsin mi? Bu sesi kullanan alarmlar bip sesine döner.").setPositiveButton("Sil") { _, _ -> dinletDur(); Sesler.dosyaSil(this, s.id)
            val l = Alarmlar.liste(this); if (l.any { it.ses == s.id }) Alarmlar.kaydet(this, l.map { if (it.ses == s.id) it.copy(ses = "bip") else it }); if (taslak?.ses == s.id) taslak = taslak?.copy(ses = "bip"); yenile() }.setNegativeButton("Vazgeç", null).show() }
        yatay(hap("📁 Telefondan ses ekle (ezan, kamet, sala…)", false) { runCatching { sesSec.launch(arrayOf("audio/*", "application/ogg")) } })
        grup("Ezan ve sala", Sesler.EZAN); grup("Bildirim sesleri", Sesler.BILDIRIM)
        isaretle(); not(Sesler.KAYNAK)
    }

    // ---------- Dinî günler, aylık takvim, kerahat vakitleri ----------
    private var gunSec = 0
    private var ayKayma = 0
    private var imsakiye = false
    private val TR = Locale("tr")
    private fun tarihYaz(d: java.time.LocalDate, desen: String = "d MMMM yyyy EEEE") = d.format(java.time.format.DateTimeFormatter.ofPattern(desen, TR))
    private fun takvim(d: java.time.LocalDate) = Calendar.getInstance().apply { set(d.year, d.monthValue - 1, d.dayOfMonth, 12, 0, 0) }
    private fun bayramSaati(o: DiniGunler.Olay) = Kerahat.yaz(Kerahat.sabahSonu(this, takvim(o.tarih)))
    private fun gunAc(o: DiniGunler.Olay) { gunSec = DiniGunler.hepsi(this).indexOf(o); sayfa = 12; kur() }
    private fun not(s: String, ustDp: Int = 10) = ekle(yazi(s, 12f, t.soluk).apply { setPadding(px(4), 0, px(4), 0) }, ustDp)

    /** Ana sayfada sıradaki dinî gün; 30 günden uzaksa görünmez. */
    private fun yaklasanKarti() {
        val bugun = java.time.LocalDate.now(); val o = DiniGunler.gelecek(this, bugun).firstOrNull { it.kalan(bugun) <= 30 } ?: return
        val k = kart().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(16), px(12), px(16), px(12)); setOnClickListener { gunAc(o) } }
        val s = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        s.addView(yazi(o.ad, 16f, t.yazi, true))
        s.addView(yazi(tarihYaz(o.tarih, "d MMMM EEEE") + (if (o.gece) " akşamı" else "") + (if (o.bayram && o.kalan(bugun) in 0..7) " · bayram namazı ${bayramSaati(o)}" else ""), 13f, t.soluk).apply { setPadding(0, px(2), 0, 0) })
        k.addView(s, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); k.addView(yazi(o.kalanYazi(bugun), 14f, vurguMetin, true).apply { setPadding(px(10), 0, 0, 0) })
        ekle(k, 14)
    }

    private fun diniGunler() {
        baslik("Dinî Günler ve Geceler"); altBaslik("Diyanet İşleri Başkanlığı takvimi. Açıklaması için dokunun.")
        yatay(hap("‹ Vakitler", false) { sayfa = 4; kur() }, hap("📅 Aylık takvim", false) { ayKayma = 0; imsakiye = false; sayfa = 13; kur() })
        val bugun = java.time.LocalDate.now()
        DiniGunler.gelecek(this, bugun).filter { it.tarih.year <= bugun.year + 2 }.groupBy { it.tarih.year }.forEach { (yil, l) ->
            bolum("$yil"); val k = kart()
            l.forEachIndexed { i, o ->
                val yakin = o.kalan(bugun) <= 7
                val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(px(10), px(11), px(14), px(11)); setOnClickListener { gunAc(o) } }
                val kutu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(0, px(6), 0, px(6)); if (yakin) background = gradyan(t.vurgu, t.vurgu2, 14) }
                kutu.addView(yazi("${o.tarih.dayOfMonth}", 22f, if (yakin) t.vurguYazi else t.yazi, true).apply { gravity = Gravity.CENTER; includeFontPadding = false })
                kutu.addView(yazi(tarihYaz(o.tarih, "MMMM"), 11.5f, if (yakin) t.vurguYazi else vurguMetin, true).apply { gravity = Gravity.CENTER; maxLines = 1 })
                r.addView(kutu, LinearLayout.LayoutParams(px(66), WRAP_CONTENT))
                val s = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                s.addView(yazi(o.ad, 15.5f, t.yazi, true))
                s.addView(yazi((if (o.son > o.tarih) "${tarihYaz(o.tarih, "EEEE")} – ${tarihYaz(o.son, "d MMMM EEEE")}" else tarihYaz(o.tarih, "EEEE") + if (o.gece) " akşamı" else "") + "\n${o.hicri}" + if (o.bayram) "\nBayram namazı ${bayramSaati(o)}" else "", 12.5f, t.soluk))
                r.addView(s, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = px(12) })
                r.addView(yazi(o.kalanYazi(bugun), 12.5f, if (yakin) vurguMetin else t.soluk, yakin).apply { gravity = Gravity.END; setPadding(px(8), 0, 0, 0) })
                k.addView(r); if (i < l.size - 1) k.addView(View(this).apply { setBackgroundColor(t.cerceve) }, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, px(1) / 2)).apply { marginStart = px(88) })
            }
            ekle(k)
        }
        not("Dinî geceler, yazan günün akşamı başlar. ${BAYRAM_NOTU}")
    }
    private val BAYRAM_NOTU get() = "Bayram namazı saati ${Vakit.yerAdi(this)} için hesaplanır; Diyanet'in 2026'da yayımladığı saatlerle en çok 1 dakika fark verdi. Bayramdan önce müftülüğünüzün ilan ettiği saate bakın."

    private fun diniGun() {
        val o = DiniGunler.hepsi(this).getOrNull(gunSec) ?: DiniGunler.gelecek(this).firstOrNull() ?: return
        val b = o.bilgi; val bugun = java.time.LocalDate.now()
        yatay(hap("‹ Dinî günler", false) { sayfa = 11; kur() }, View(this))
        val ust = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; background = gradyan(t.vurgu, t.vurgu2, t.yaricap); setPadding(px(18), px(22), px(18), px(22)) }
        ust.addView(yazi(o.ad, 25f, t.vurguYazi, true).apply { gravity = Gravity.CENTER })
        ust.addView(yazi(if (o.son > o.tarih) "${tarihYaz(o.tarih, "d MMMM EEEE")} – ${tarihYaz(o.son)}" else tarihYaz(o.tarih) + if (o.gece) " akşamı" else "", 14.5f, t.vurguYazi).apply { gravity = Gravity.CENTER; setPadding(0, px(6), 0, 0) })
        ust.addView(yazi("${o.hicri} · ${b.ozet}", 13f, t.vurguYazi).apply { gravity = Gravity.CENTER; alpha = .85f; setPadding(0, px(2), 0, 0) })
        ust.addView(yazi(o.kalanYazi(bugun), 14f, t.vurguYazi, true).apply { gravity = Gravity.CENTER; setPadding(px(16), px(7), px(16), px(7)); background = sekil((t.vurguYazi and 0x00FFFFFF) or 0x33000000, 30) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = px(14) })
        ekle(ust, 12)
        if (o.bayram) { val k = kart(); satir(k, "🕌", "Bayram namazı · ${Vakit.yerAdi(this)}", yazi(bayramSaati(o), 19f, vurguMetin, true), true); ekle(k, 12); not(BAYRAM_NOTU, 6) }
        if (o.tur == 'O') yatay(hap("Ramazan imsakiyesini aç", true) { imsakiye = true; sayfa = 13; kur() })
        b.metin.forEach { ekle(yazi(it, 15.5f, t.yazi).apply { setLineSpacing(0f, 1.18f) }, 14) }
        bolum(if (o.gece) "Bu gece neler yapılabilir?" else "Neler yapılabilir?")
        val y = kart().apply { setPadding(px(16), px(12), px(16), px(12)) }
        b.yap.forEachIndexed { i, s -> y.addView(yazi(android.text.SpannableString("•  $s").apply { setSpan(android.text.style.LeadingMarginSpan.Standard(0, px(14)), 0, length, 0) }, 15f, t.yazi), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (i > 0) topMargin = px(7) }) }; ekle(y)
        bolum("Kur'an'dan")
        val (sr, a1, a2) = b.ayet
        Kuran.sureler(this)[sr].orEmpty().filter { it.son >= a1 && it.bas <= a2 }.forEachIndexed { i, g ->
            val k = kart().apply { setPadding(px(16), px(12), px(16), px(14)); setOnClickListener { ayetDialog(g) } }
            k.addView(yazi(Kuran.arapcaMetin(g), 22f, t.yazi).apply { typeface = Kuran.arapcaYazi(this@MainActivity); gravity = Gravity.END; textDirection = View.TEXT_DIRECTION_RTL; setLineSpacing(0f, 1.25f) })
            k.addView(yazi(g.meal, 15f, t.yazi).apply { setLineSpacing(0f, 1.12f); setPadding(0, px(8), 0, px(6)) })
            k.addView(yazi("${g.kaynak} · Diyanet meali", 12.5f, vurguMetin, true)); ekle(k, if (i > 0) 10 else 0) }
        not("Tarih: Diyanet İşleri Başkanlığı dinî günler listesi. Ayeti kilit ekranına koymak için dokunun.")
    }

    /** Bugünün üç kerahat vakti; içinde bulunulan belirgin gösterilir. */
    private fun kerahatKarti() {
        val s = Calendar.getInstance(); val simdi = s.get(Calendar.HOUR_OF_DAY) * 60 + s.get(Calendar.MINUTE)
        bolum("Bugünün kerahat vakitleri"); val l = Kerahat.bugun(this, s); val k = kart()
        l.forEachIndexed { i, a -> val icinde = simdi in a.bas until a.son
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(px(16), px(11), px(16), px(11)) }
            val sol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            sol.addView(yazi(if (icinde) "${a.ad} · şu an" else a.ad, 15f, if (icinde) vurguMetin else t.yazi, icinde)); sol.addView(yazi(a.not, 12f, t.soluk))
            r.addView(sol, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); r.addView(yazi("${Kerahat.yaz(a.bas)} – ${Kerahat.yaz(a.son)}", 15f, if (icinde) vurguMetin else t.yazi, true).apply { setPadding(px(10), 0, 0, 0) })
            k.addView(r); if (i < 2) k.addView(View(this).apply { setBackgroundColor(t.cerceve) }, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, px(1) / 2)).apply { marginStart = px(16) }) }
        ekle(k)
        not("Bu üç vakitte kaza ve nâfile dahil namaz kılınmaz. Süreler yaklaşıktır: Diyanet doğuştan sonra ve batıştan önce 40-50 dakika, öğleden önce yaklaşık 10 dakika olarak bildirir.", 8)
    }

    /** Ayın bütün vakitleri ya da Ramazan imsakiyesi. */
    private fun aylikTakvim() {
        val bugun = java.time.LocalDate.now(); val rm = DiniGunler.ramazan(this, bugun)
        if (rm == null) imsakiye = false
        val ay = bugun.withDayOfMonth(1).plusMonths(ayKayma.toLong())
        val ilk = if (imsakiye) rm!!.first else ay; val son = if (imsakiye) rm!!.second else ay.plusMonths(1).minusDays(1)
        baslik(if (imsakiye) "Ramazan İmsakiyesi" else "Aylık Namaz Vakitleri")
        altBaslik(Vakit.yerAdi(this) + " · " + if (imsakiye) "${tarihYaz(ilk, "d MMMM")} – ${tarihYaz(son, "d MMMM yyyy")}" else "Namaz vakitleri, dinî günler ve bayram namazı")
        yatay(hap("‹ Vakitler", false) { sayfa = 4; kur() }, hap("🌙 Dinî günler", false) { sayfa = 11; kur() })
        if (rm != null) yatay(hap("Ay ay", !imsakiye) { imsakiye = false; kur() }, hap("Ramazan", imsakiye) { imsakiye = true; kur() })
        if (!imsakiye) { val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            fun ok(s: String, ad: String, acik: Boolean, f: () -> Unit) = yazi(s, 22f, if (acik) t.yazi else t.cerceve, true).apply { gravity = Gravity.CENTER; contentDescription = ad; background = sekil(t.kart, 24, t.cerceve); if (acik) setOnClickListener { f() } }
            r.addView(ok("‹", "Önceki ay", ayKayma > -1) { ayKayma--; kur() }, LinearLayout.LayoutParams(px(48), px(48)))
            r.addView(yazi(tarihYaz(ay, "LLLL yyyy"), 19f, t.yazi, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            r.addView(ok("›", "Sonraki ay", ayKayma < 12) { ayKayma++; kur() }, LinearLayout.LayoutParams(px(48), px(48))); ekle(r, 14) }
        val tablo = kart().apply { setPadding(px(6), px(8), px(6), px(8)) }
        fun hucre(r: LinearLayout, s: String, sp: Float, renk: Int, kalin: Boolean, ag: Float = 1f, orta: Boolean = true) = r.addView(yazi(s, sp, renk, kalin).apply { if (orta) gravity = Gravity.CENTER; maxLines = 1 }, LinearLayout.LayoutParams(0, WRAP_CONTENT, ag))
        val bas = LinearLayout(this).apply { setPadding(px(6), 0, px(2), px(6)) }
        hucre(bas, "Gün", 11f, t.soluk, true, 1.75f, false)
        Vakit.ADLAR.forEachIndexed { i, ad -> hucre(bas, if (imsakiye && i == 4) "İftar" else ad, 11f, if (imsakiye && (i == 0 || i == 4)) vurguMetin else t.soluk, true) }; tablo.addView(bas)
        var hesap = 0; var d = ilk; var sira = 1
        while (!d.isAfter(son)) {
            val g = Vakit.gun(this, takvim(d)); if (!g.resmi) hesap++
            val bu = d == bugun; val renk = if (bu) t.vurguYazi else t.yazi; val ol = DiniGunler.gun(this, d)
            val dis = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(6), px(5), px(2), px(5)); if (bu) background = gradyan(t.vurgu, t.vurgu2, 12) }
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val h = DiniGunler.hicri(this, d); val solYazi = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            solYazi.addView(yazi(if (imsakiye) "$sira. gün" else tarihYaz(d, "d EEE"), 13f, renk, d.dayOfWeek == java.time.DayOfWeek.FRIDAY || bu || imsakiye).apply { maxLines = 1 })
            solYazi.addView(yazi(if (imsakiye) tarihYaz(d, "d MMM EEE") else h?.let { "${it.first} " + Vakit.HICRI_AYLAR[it.second - 1].replace("Cemaziyel", "C. ").replace("Rebiül", "R. ") } ?: "", 10f, if (bu) renk else t.soluk).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            r.addView(solYazi, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.75f))
            g.v.forEachIndexed { i, v -> val on = imsakiye && (i == 0 || i == 4); hucre(r, v, 13f, if (bu) renk else if (on) vurguMetin else t.yazi, on || bu) }
            dis.addView(r)
            ol.filter { !imsakiye || it.tur != 'O' }.forEach { o -> dis.addView(yazi((if (o.gece) "🌙 " else "★ ") + o.ad + (if (o.bayram && d == o.tarih) " · bayram namazı ${bayramSaati(o)}" else if (o.bayram) " · ${o.kalanYazi(d)}" else if (o.gece) " (akşam)" else ""), 12f, if (bu) renk else vurguMetin, true).apply { setPadding(0, px(2), 0, 0); setOnClickListener { gunAc(o) } }) }
            tablo.addView(dis); if (d.dayOfWeek == java.time.DayOfWeek.SUNDAY && !imsakiye || imsakiye && sira % 10 == 0) tablo.addView(View(this).apply { setBackgroundColor(t.cerceve) }, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, px(1) / 2)).apply { topMargin = px(3); bottomMargin = px(3) })
            d = d.plusDays(1); sira++
        }
        ekle(tablo, 12)
        not((if (hesap == 0) "Bütün günler Diyanet İşleri Başkanlığı vakitleridir." else "Diyanet vakitleri yaklaşık bir ay öncesinden iner; bu tablodaki $hesap gün il merkezine göre telefonda hesaplandı, Diyanet vaktinden birkaç dakika farklı olabilir. Günü yaklaşınca kendiliğinden Diyanet vaktiyle değişir.") +
            (if (imsakiye) " Oruç imsakta başlar, akşam vaktinde açılır." else "") + if (!imsakiye && (0L..30L).any { x -> val g = ay.plusDays(x); DiniGunler.gun(this, g).any { it.bayram && it.tarih == g } }) " $BAYRAM_NOTU" else "")
    }

    // ---------- Kaza namazı takvimi (17), geçmiş yılların borcu (18) ----------
    private var kazaGun: java.time.LocalDate = java.time.LocalDate.now()
    private var kazaAy: java.time.LocalDate = java.time.LocalDate.now().withDayOfMonth(1)
    /** Takvimden geri dönülecek sayfa: 0 Ana, 3 Ayarlar. */
    private var kazaGeri = 0
    private var kazaSoruldu = false; private var kazaHepsi = false
    private var kazaSonra: (() -> Unit)? = null
    private fun kazaAc(geri: Int) { kazaGeri = geri; kazaSoruldu = false; kazaHepsi = false; kazaGun = java.time.LocalDate.now(); kazaAy = kazaGun.withDayOfMonth(1); git(17) }
    private fun kazaDogrula(alt: String, sonra: () -> Unit) {
        if (!Kaza.ekranKilidiVar(this)) { sonra(); return } // ekran kilidi sonradan kaldırılmışsa kayıtlar erişilmez kalmasın
        kazaSonra = sonra; runCatching { Kaza.dogrula(this, alt) { kazaTamam() } }.onFailure { Toast.makeText(this, "Doğrulama penceresi açılamadı, yeniden deneyin", Toast.LENGTH_LONG).show() } }
    private fun kazaTamam() { Kaza.acildi = true; val f = kazaSonra; kazaSonra = null; f?.invoke() }
    @Deprecated("Deprecated in Java") @Suppress("DEPRECATION")
    override fun onActivityResult(istek: Int, sonuc: Int, veri: Intent?) { super.onActivityResult(istek, sonuc, veri); if (istek == Kaza.ISTEK && sonuc == RESULT_OK) kazaTamam() }
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations || !Kaza.cikinca(this) || !Kaza.acildi) return
        Kaza.acildi = false; kazaSoruldu = false; if (sayfa in 17..18 && Kaza.kilitli(this)) yenile() // uygulamadan çıkınca kayıtlar ekrandan da kalkar
    }
    private fun kazaSor() { kazaSoruldu = true; kazaDogrula("Kayıtlarınızı görmek için doğrulayın") { yenile() } }

    private fun geriHap(ad: String, f: () -> Unit) = ekle(LinearLayout(this).apply { addView(hap("‹ $ad", false, f).apply { setPadding(px(20), px(12), px(20), px(12)) }) }, 0)
    private fun kazaKilitli() {
        geriHap("Geri") { git(kazaGeri) }
        val k = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        k.addView(object : View(this) { override fun onDraw(c: Canvas) { val p = Paint(Paint.ANTI_ALIAS_FLAG); val r = width / 2f; p.color = (t.vurgu and 0x00FFFFFF) or 0x33000000; c.drawCircle(r, r, r, p); p.color = t.vurgu; c.drawCircle(r, r, r * .76f, p); Kaza.kilitSekli(c, r, r, r / 32f, t.vurguYazi, t.vurgu) } }, LinearLayout.LayoutParams(px(150), px(150)))
        k.addView(yazi("Bu bölüm kilitli", 25f, t.yazi, true).apply { gravity = Gravity.CENTER; setPadding(0, px(20), 0, px(8)) })
        k.addView(yazi("Kaza namazı kayıtlarınız parmak iziniz ya da telefonunuzun ekran kilidiyle açılır.", 15f, t.soluk).apply { gravity = Gravity.CENTER; setPadding(px(20), 0, px(20), 0) })
        k.addView(hap("Kilidi aç", true) { kazaSor() }.apply { setPadding(px(40), px(14), px(40), px(14)) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = px(26) })
        ekle(k, 60)
        if (!kazaSoruldu && !duraklatildi) { kazaSoruldu = true; kaydir.post { if (!isFinishing && sayfa in 17..18 && Kaza.gizli(this)) kazaSor() } }
    }
    private fun kazaGirdi(d: java.time.LocalDate, i: Int): Boolean { val b = java.time.LocalDate.now(); if (d != b) return d.isBefore(b)
        val s = Calendar.getInstance(); return s.get(Calendar.HOUR_OF_DAY) * 60 + s.get(Calendar.MINUTE) >= vdk(Vakit.gun(this, s).v[Kaza.VAKIT[i]]) }
    private fun kucukHap(s: String, dolu: Int, f: () -> Unit) = yazi(if (dolu != 0) "✓ $s" else s, 13.5f, if (dolu != 0) Color.WHITE else t.yazi, true).apply { gravity = Gravity.CENTER; maxLines = 1; minHeight = px(38); setPadding(px(13), px(6), px(13), px(6)); background = if (dolu != 0) sekil(dolu, 20) else sekil(0, 20, (t.soluk and 0x00FFFFFF) or 0x66000000); setOnClickListener { f() } }
    /** Solda ad ve altında küçük açıklama, sağda düğmeler. */
    private fun kazaSatir(k: LinearLayout, ad: String, alt: String, altRenk: Int, vararg sag: View) {
        if (k.childCount > 0) k.addView(View(this).apply { setBackgroundColor(t.cerceve) }, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, px(1) / 2)))
        val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = px(56); setPadding(px(14), px(6), px(10), px(6)) }
        r.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(yazi(ad, 15.5f, t.yazi, true)); if (alt.isNotEmpty()) addView(yazi(alt, 12.5f, altRenk)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        sag.forEach { r.addView(it, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = px(6) }) }
        k.addView(r) }
    private val kirmiziYazi get() = if (t.acik) 0xFFB04A32.toInt() else 0xFFFF9C80.toInt()
    private val yesilYazi get() = if (t.acik) Kaza.YESIL else 0xFF8FD09A.toInt()

    private fun kazaSayfa() {
        if (Kaza.gizli(this)) { kazaKilitli(); return }
        val bugun = java.time.LocalDate.now(); if (kazaGun.isAfter(bugun)) kazaGun = bugun
        val n = Kaza.say(this); val oz = Kaza.ozet(this)
        geriHap("Geri") { git(kazaGeri) }; ekle(yazi("Kaza Namazı Takvimi", 28f, t.yazi, true), 12)
        // Özet
        val u = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = gradyan(t.vurgu, t.vurgu2, t.yaricap); setPadding(px(16), px(14), px(16), px(14)) }
        val r1 = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }; r1.addView(yazi("${oz.toplam}", 42f, t.vurguYazi, true).apply { includeFontPadding = false }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = px(14) })
        r1.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(yazi("kaza namazı borcu", 17f, t.vurguYazi, true)); addView(yazi(if (oz.bugun > 0) "Bugün ${oz.bugun} kaza kıldınız" else if (oz.toplam == 0) "Kayıtlı borcunuz yok" else "Günü seçip vakitleri işaretleyin", 13f, t.vurguYazi)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); u.addView(r1)
        val r2 = LinearLayout(this); for (i in 0 until n) r2.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = sekil(0x2BFFFFFF, 12); setPadding(0, px(6), 0, px(6))
            addView(yazi("${oz.kalan[i]}", if (oz.kalan[i] > 9999) 13f else 17f, t.vurguYazi, true).apply { gravity = Gravity.CENTER; maxLines = 1 }); addView(yazi(Kaza.ADLAR[i], 11.5f, t.vurguYazi).apply { gravity = Gravity.CENTER; maxLines = 1 }) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = px(6) })
        u.addView(r2, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(12) }); ekle(u, 12)
        // Ay
        val buAy = bugun.withDayOfMonth(1); val ayR = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        fun ok(s: String, ad: String, acik: Boolean, f: () -> Unit) = yazi(s, 21f, if (acik) t.yazi else t.cerceve, true).apply { gravity = Gravity.CENTER; contentDescription = ad; background = sekil(t.kart, 22, t.cerceve); if (acik) setOnClickListener { f() } }
        ayR.addView(ok("‹", "Önceki ay", kazaAy.year > 1950) { kazaAy = kazaAy.minusMonths(1); yenile() }, LinearLayout.LayoutParams(px(44), px(44)))
        ayR.addView(yazi(tarihYaz(kazaAy, "LLLL yyyy"), 19f, t.yazi, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        ayR.addView(ok("›", "Sonraki ay", kazaAy.isBefore(buAy)) { kazaAy = kazaAy.plusMonths(1); yenile() }, LinearLayout.LayoutParams(px(44), px(44))); ekle(ayR, 12)
        val tk = kart().apply { setPadding(px(6), px(10), px(6), 0) }; val bs = LinearLayout(this)
        listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz").forEach { bs.addView(yazi(it, 11.5f, t.soluk, true).apply { gravity = Gravity.CENTER; maxLines = 1 }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }; tk.addView(bs)
        val bosluk = kazaAy.dayOfWeek.value - 1; val son = kazaAy.lengthOfMonth(); val bosRenk = (t.soluk and 0x00FFFFFF) or 0x55000000
        for (s in 0 until (bosluk + son + 6) / 7) { val r = LinearLayout(this)
            for (j in 0..6) { val g = s * 7 + j - bosluk + 1; val lp = LinearLayout.LayoutParams(0, px(58), 1f)
                if (g !in 1..son) { r.addView(View(this), lp); continue }
                val d = kazaAy.withDayOfMonth(g); val a = Kaza.gun(this, d); val gel = d.isAfter(bugun); val b = (0 until n).count { a[it] == Kaza.BORC }
                r.addView(Kaza.GunView(this, g, a, n, d == bugun, gel, d == kazaGun, t.yazi, bosRenk, if (t.acik) t.vurgu else t.vurgu2, !t.acik).apply { contentDescription = tarihYaz(d, "d MMMM") + if (b > 0) ", $b kaza borcu" else if ((0 until n).all { a[it] != Kaza.BOS }) ", hepsi kılındı" else ""; if (!gel) setOnClickListener { kazaGun = d; yenile() } }, lp) }
            tk.addView(r) }
        val lg = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, px(8), 0, px(10)) }
        listOf("Kılındı" to (if (t.acik) Kaza.YESIL else 0xFF7FC08A.toInt()), "Kaza borcu" to (if (t.acik) Kaza.KIRMIZI else 0xFFFF8F70.toInt()), "İşaretlenmedi" to bosRenk).forEachIndexed { i, (ad, rn) -> lg.addView(View(this).apply { background = sekil(rn, 5) }, LinearLayout.LayoutParams(px(10), px(10)).apply { marginStart = if (i > 0) px(14) else 0; marginEnd = px(5) }); lg.addView(yazi(ad, 12f, t.soluk).apply { maxLines = 1 }) }
        tk.addView(View(this).apply { setBackgroundColor(t.cerceve) }, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, px(1) / 2)).apply { topMargin = px(6) }); tk.addView(lg); ekle(tk, 10)
        // Seçili gün
        val a = Kaza.gun(this, kazaGun); val giren = (0 until n).filter { kazaGirdi(kazaGun, it) }; val bas = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bas.addView(yazi(tarihYaz(kazaGun, if (kazaGun.year == bugun.year) "d MMMM EEEE" else "d MMMM yyyy EEEE") + if (kazaGun == bugun) " · Bugün" else "", 16f, t.yazi, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (giren.any { a[it] == Kaza.BOS }) bas.addView(kucukHap("Hepsini kıldım", 0) { giren.forEach { if (a[it] == Kaza.BOS) a[it] = Kaza.KILINDI }; Kaza.yaz(this, kazaGun, a); yenile() })
        ekle(bas, 20); val gk = kart()
        for (i in 0 until n) { val x = a[i]; val ed = x > Kaza.BORC
            if (i !in giren) { kazaSatir(gk, Kaza.ADLAR[i], "Vakti ${Vakit.gun(this).v[Kaza.VAKIT[i]]}", t.soluk); continue }
            kazaSatir(gk, Kaza.ADLAR[i], if (x == Kaza.BORC) "Kaza borcu" else if (ed) "Kaza edildi" + (Kaza.tarih(x)?.let { if (it == bugun) " · bugün" else " · " + tarihYaz(it, "d MMMM") } ?: "") else "", if (x == Kaza.BORC) kirmiziYazi else yesilYazi,
                kucukHap("Kıldım", if (x == Kaza.KILINDI || ed) t.vurgu else 0) { if (x == Kaza.BORC) Kaza.kazaEt(this, kazaGun, i) else Kaza.yaz(this, kazaGun, i, if (x == Kaza.BOS) Kaza.KILINDI else Kaza.BOS); yenile() },
                kucukHap("Kılmadım", if (x == Kaza.BORC) 0xFFB04A32.toInt() else 0) { Kaza.yaz(this, kazaGun, i, if (x == Kaza.BORC) Kaza.BOS else Kaza.BORC); yenile() }) }
        ekle(gk, 8)
        // Borçlar
        val eski = (0 until n).filter { Kaza.eski(this, it) > 0 }
        if (oz.borclar.isNotEmpty() || eski.isNotEmpty()) { bolum("Kaza borçları"); val bk = kart(); val l = if (kazaHepsi) oz.borclar.take(400) else oz.borclar.take(8)
            l.forEach { (d, i) -> kazaSatir(bk, Kaza.ADLAR[i], tarihYaz(d, if (d.year == bugun.year) "d MMMM EEEE" else "d MMMM yyyy EEEE"), t.soluk, kucukHap("Kaza ettim", 0) { Kaza.kazaEt(this, d, i); yenile() }) }
            if (l.size < oz.borclar.size && !kazaHepsi) kazaSatir(bk, "${oz.borclar.size - l.size} borç daha", "", t.soluk, kucukHap("Göster", 0) { kazaHepsi = true; yenile() })
            eski.forEach { i -> kazaSatir(bk, Kaza.ADLAR[i], "Geçmiş yıllar · ${Kaza.eski(this, i)} kaldı", t.soluk, kucukHap("Kaza ettim", 0) { Kaza.eskiKazaEt(this, i); yenile() }) }; ekle(bk, 0) }
        yatay(hap("📚 Geçmiş yılların borcu", false) { git(18) })
        not("Kılamadığınız vakte \"Kılmadım\" deyin; kaza edince \"Kaza ettim\" ya da o günde \"Kıldım\" deyin, borçtan düşer. Seçili düğmeye yeniden dokunursanız işaret silinir.")
    }

    private fun kazaEski() {
        if (Kaza.gizli(this)) { kazaKilitli(); return }
        geriHap("Kaza takvimi") { git(17) }; ekle(yazi("Geçmiş Yılların Borcu", 28f, t.yazi, true), 12); altBaslik("Tek tek günleri işaretlemeden toplam sayıyı girin. Kaza ettikçe takvimdeki listeden düşersiniz.")
        yatay(hap("Süreye göre hesapla", true) { kazaHesapla() }); val k = kart(); val n = Kaza.say(this)
        fun d(s: String, ad: String, f: () -> Unit) = yazi(s, 21f, t.yazi, true).apply { gravity = Gravity.CENTER; contentDescription = ad; background = sekil(0, 21, t.cerceve); minWidth = px(42); minHeight = px(42); setOnClickListener { f() } }
        for (i in 0 until n) { val e = Kaza.eski(this, i)
            kazaSatir(k, Kaza.ADLAR[i], "", 0, d("−", "${Kaza.ADLAR[i]} azalt") { Kaza.eskiYaz(this, i, e - 1); yenile() },
                yazi("$e", 18f, t.yazi, true).apply { gravity = Gravity.CENTER; minWidth = px(74); minHeight = px(42); background = sekil(t.ikonRenk[0], 12); contentDescription = "${Kaza.ADLAR[i]} sayısını yaz: $e"; setOnClickListener { sayiSor("${Kaza.ADLAR[i]} kaza borcu", listOf("Sayı" to "$e")) { v -> Kaza.eskiYaz(this@MainActivity, i, v[0]); yenile() } } },
                d("+", "${Kaza.ADLAR[i]} artır") { Kaza.eskiYaz(this, i, e + 1); yenile() }) }
        ekle(k, 14)
        if ((0..5).any { Kaza.eski(this, it) > 0 }) yatay(hap("Sıfırla", false) { AlertDialog.Builder(this).setTitle("Geçmiş yılların borcu sıfırlansın mı?").setMessage("Takvimde gün gün işaretledikleriniz silinmez.").setPositiveButton("Sıfırla") { _, _ -> for (i in 0..5) Kaza.eskiYaz(this, i, 0); yenile() }.setNegativeButton("Vazgeç", null).show() })
        not("Sayıya dokunup doğrudan yazabilirsiniz. Kadınların âdet ve lohusalık günlerinde kılmadıkları namazlar kaza edilmez, bu günleri hesaba katmayın.")
    }
    private fun sayiSor(ad: String, alanlar: List<Pair<String, String>>, mesaj: String? = null, f: (List<Int>) -> Unit) {
        val kutu = LinearLayout(this).apply { setPadding(px(22), px(8), px(22), 0) }
        val g = alanlar.map { (ip, ilk) -> android.widget.EditText(this).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; hint = ip; setText(ilk); setSelectAllOnFocus(true); filters = arrayOf(android.text.InputFilter.LengthFilter(5)); contentDescription = ip; kutu.addView(this, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = px(8) }) } }
        AlertDialog.Builder(this).setTitle(ad).setMessage(mesaj).setView(kutu).setPositiveButton("Tamam") { _, _ -> f(g.map { it.text.toString().toIntOrNull() ?: 0 }) }.setNegativeButton("Vazgeç", null).show() }
    private fun kazaHesapla() = sayiSor("Ne kadar süre kılınmadı?", listOf("Yıl" to "", "Ay" to "", "Gün" to ""), "Süre güne çevrilip her vaktin sayısına eklenir (yıl 365, ay 30 gün sayılır).") { (y, a, g) ->
        val gun = minOf(Kaza.EN_COK.toLong(), y * 365L + a * 30L + g).toInt(); if (gun > 0) { for (i in 0 until Kaza.say(this)) Kaza.eskiYaz(this, i, Kaza.eski(this, i) + gun); Toast.makeText(this, "Her vakte $gun kaza eklendi", Toast.LENGTH_LONG).show(); yenile() } }

    private fun kazaAyarlari() {
        bolum("Namaz takibi"); val k = kart(); val kl = Kaza.kilitli(this)
        satir(k, "🗓️", "Kaza namazı takvimi", deger(if (Kaza.gizli(this)) "🔒" else Kaza.ozet(this).toplam.let { if (it == 0) "Borç yok" else "$it kaza" })) { kazaAc(3) }
        satir(k, "🔒", "Kaza bölümüne kilit koy (parmak izi / PIN)", anahtar(kl) { v ->
            if (v && !Kaza.ekranKilidiVar(this)) { kaydir.post { yenile() }; AlertDialog.Builder(this).setTitle("Telefonda ekran kilidi yok").setMessage("Bu bölüm telefonunuzun parmak izi, PIN, desen ya da şifresiyle açılır. Önce telefonunuza bir ekran kilidi kurun.")
                .setPositiveButton("Ayarları aç") { _, _ -> runCatching { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) } }.setNegativeButton("Sonra", null).show() }
            else if (v) { Kaza.ayarla(this, "kilit", true); Kaza.acildi = false; kaydir.post { yenile() } }
            else { kaydir.post { yenile() }; val kapat = { Kaza.ayarla(this, "kilit", false); yenile() }; if (Kaza.gizli(this)) kazaDogrula("Kilidi kaldırmak için doğrulayın", kapat) else kapat() } })
        if (kl) satir(k, "🔁", "Uygulamadan çıkınca yeniden kilitle", anahtar(Kaza.cikinca(this)) { Kaza.ayarla(this, "cikinca", it) })
        satir(k, "🏠", "Ana sayfada düğmesini göster", anahtar(Kaza.dugme(this)) { Kaza.ayarla(this, "dugme", it) })
        satir(k, "👁️", "Düğmede borç sayısını göster", anahtar(Kaza.sayiGoster(this)) { v ->
            if (v && Kaza.gizli(this)) { kaydir.post { yenile() }; kazaDogrula("Borç sayısını göstermek için doğrulayın") { Kaza.ayarla(this, "sayiGoster", true); yenile() } } else Kaza.ayarla(this, "sayiGoster", v) })
        satir(k, "🌙", "Vitir namazını da say", anahtar(Kaza.vitir(this)) { Kaza.ayarla(this, "vitir", it); kaydir.post { yenile() } })
        satir(k, "📚", "Geçmiş yılların borcu", deger(""), true) { kazaGeri = 3; kazaSoruldu = false; git(18) }
        ekle(k, 0); not("Kayıtlar internete gönderilmez. Telefonunuzun kendi Google yedeklemesi açıksa uygulama verileriyle birlikte yedeklenir.", 8)
    }

    // ---------- Zümrüt Huzur teması (koyu yeşil, krem, altın): ana sayfa, vakitler, Kıble ----------
    private val zumrut get() = st.uiTema == 10
    /** Tepesi durum çubuğuna kadar yeşil olan sayfalar: Vakitler ve Kıble. */
    private val yesilTepe = 4..7 step 3
    private var zumUst: View? = null
    private val ALTIN = 0xFFC2913F.toInt(); private val KREM = 0xFFFBF1DE.toInt()

    /** Yeşil zemin, köşelerinde soluk altın geometrik rozet. */
    private fun yesilZemin(rDp: Int, rozetDp: Int, solAlt: Boolean) = FrameLayout(this).apply {
        background = gradyan(0xFF2F6250.toInt(), 0xFF183D31.toInt(), rDp); if (rDp > 0) yuvarlat(this, rDp)
        fun roz(g: Int, x: Int, y: Int) = addView(ImageView(context).apply { setImageResource(R.drawable.zumrut_rozet); alpha = .5f; translationX = px(x).toFloat(); translationY = px(y).toFloat() }, FrameLayout.LayoutParams(px(rozetDp), px(rozetDp), g))
        roz(Gravity.TOP or Gravity.END, rozetDp * 2 / 5, -rozetDp * 2 / 5); if (solAlt) roz(Gravity.BOTTOM or Gravity.START, -rozetDp * 2 / 5, rozetDp * 2 / 5) }

    /** Vakitler ve Kıble'nin yeşil tepesi; altına gelen kart 30 dp üstüne biner. */
    private fun zumTepe(ad: String, yer: String, tik: (() -> Unit)? = null) {
        val z = yesilZemin(0, 190, true)
        val ic = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(px(18), ustBosluk + px(12), px(18), px(50)) }
        ic.addView(yazi(ad, 29f, KREM, true).apply { gravity = Gravity.CENTER })
        ic.addView(yazi(if (tik != null) "$yer  ›" else yer, 15f, 0xFFEAD9B5.toInt()).apply { gravity = Gravity.CENTER; setPadding(px(12), px(6), px(12), px(6)); compoundDrawablePadding = px(4)
            setCompoundDrawablesWithIntrinsicBounds(IgneSimge(0xFFE3BF78.toInt(), px(17).toFloat()), null, null, null); if (tik != null) setOnClickListener { tik() } }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        z.addView(ic, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)); zumUst = ic
        sayfaKutu.addView(z, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { marginStart = -px(18); marginEnd = -px(18) })
    }
    private fun zumKart() = LinearLayout(this).apply { background = sekil(0xFFFFFDF9.toInt(), 28, t.cerceve); elevation = px(5).toFloat(); if (Build.VERSION.SDK_INT >= 28) { outlineSpotShadowColor = 0x80806030.toInt(); outlineAmbientShadowColor = 0x40806030 } }
    private fun simge(id: Int, renk: Int = 0) = ImageView(this).apply { setImageResource(id); if (renk != 0) setColorFilter(renk) }
    private fun vakitSimge(i: Int, renk: Int) = object : View(this) { override fun onDraw(c: Canvas) = VakitIkon.ciz(c, i, width / 2f, height / 2f, minOf(width, height) * .46f, renk) }

    private fun zumMenu(): View = LinearLayout(this).apply {
        gravity = Gravity.TOP; setPadding(px(4), px(7), px(4), px(5)); elevation = px(14).toFloat(); isClickable = true
        background = GradientDrawable().apply { setColor(0xFFFFFBF4.toInt()); val r = px(24).toFloat(); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f); setStroke(maxOf(1, px(1)), t.cerceve) }
        val sec = when (sayfa) { 1 -> 1; 2, 5, 6 -> 2; 4, 20, in 11..16 -> 3; 3, 10, 19 -> 4; 17, 18 -> if (kazaGeri == 3) 4 else 0; else -> 0 }
        listOf(Triple(R.drawable.zi_ev, "Ana", 0), Triple(R.drawable.zi_gorsel, "Görseller", 1), Triple(R.drawable.zi_kitap, "Ayet/Hadis", 2), Triple(R.drawable.zi_vakit, "Vakitler", 4), Triple(R.drawable.zi_ayar, "Ayarlar", 3)).forEachIndexed { i, (ik, ad, h) ->
            val o = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setOnClickListener { if (sayfa != h) { sayfa = h; secimModu = false; isaretli.clear(); kur() } } }
            o.addView(simge(ik, if (i == sec) KREM else 0xFF6E7A70.toInt()).apply { setPadding(px(14), px(4), px(14), px(4)); if (i == sec) background = sekil(t.vurgu, 18) }, LinearLayout.LayoutParams(px(54), px(33)))
            o.addView(yazi(ad, 11.5f, if (i == sec) t.vurgu else t.soluk, i == sec).apply { gravity = Gravity.CENTER; setPadding(0, px(3), 0, 0); maxLines = 1 })
            addView(o, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) } }

    private fun git(h: Int) { sayfa = h; kur() }

    // ---------- İlk beş temanın kendi ana sayfaları (Temalar.kt) ----------
    private val ozelTema get() = st.uiTema in 0..4
    /** Vurgu renginin koyu zeminde yazı olarak okunan hâli. */
    private val vurguMetin get() = when (st.uiTema) { 0 -> 0xFFC9B8FF.toInt(); 1 -> TemaCizim.TURUNCU; 2 -> 0xFF9F8FFF.toInt(); 4 -> 0xFFF0CF7A.toInt(); else -> t.vurgu }
    private val yuzenMenu get() = st.uiTema == 0 || st.uiTema == 3
    private fun temaAna(sonSure: Int) {
        val (en, bo) = kibleKonum(); val zp = getSharedPreferences("zikir", MODE_PRIVATE)
        val ayetler = st.sozler().filter { it.kategori == "Ayet" && it.durum == "v" }
        val veri = TemaAna.Veri(Kible.aci(en, bo).toFloat(), "${zp.getInt("say_${zp.getInt("secili", 0)}", 0)} / ${zp.getInt("hedef", 33)}", Kuran.sureAdi(sonSure),
            ayet = { k, enCok -> ayetler.filter { it.metin.length in 20..enCok }.let { a -> if (a.isEmpty()) null else a[((k.timeInMillis + k.timeZone.getOffset(k.timeInMillis)) / 86_400_000L % a.size).toInt()] } },
            foto = { iv -> st.gorseller().getOrNull(st.gIndex)?.uri?.let { u -> arka.execute { val b = runCatching { Cizici.yukle(this, u, 720, 720) }.getOrNull(); if (b != null) runOnUiThread { iv.setImageBitmap(b) } } } },
            ustBosluk = ustBosluk, ekranBoy = ekranBoyu(this).second, ayetAc = { ayetAc(it) }, yenile = { yenile() }, kaza = Kaza.kisa(this))
        val ana = TemaAna(this, st.uiTema, veri) { h -> if (h == 17) { kazaAc(0); return@TemaAna }; if (h == 6) { kuranSure = sonSure; kuranBas = 0 }; git(h) }
        sayfaKutu.addView(ana.kur(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { marginStart = -px(18); marginEnd = -px(18) })
        sayac.postDelayed(object : Runnable { override fun run() { if (sayfa != 0) return; sayac.postDelayed(this, 1000); runCatching { ana.tik() } } }, 1000)
    }
    private fun zumAna(sonSure: Int) {
        // Tepe: başlık ve cami manzarası
        val ust = FrameLayout(this)
        ust.addView(simge(R.drawable.zumrut_cami).apply { scaleType = ImageView.ScaleType.FIT_XY }, FrameLayout.LayoutParams(MATCH_PARENT, resources.displayMetrics.widthPixels * 270 / 412, Gravity.BOTTOM))
        val bas = FrameLayout(this).apply { setPadding(px(18), ustBosluk + px(12), px(18), resources.displayMetrics.widthPixels * 270 / 412 - px(44)) }
        val orta = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        orta.addView(yazi("Huzur Vakti", 33f, t.vurgu, true).apply { gravity = Gravity.CENTER })
        orta.addView(yazi(Vakit.yerAdi(this), 14f, t.yazi).apply { compoundDrawablePadding = px(3); setPadding(px(10), px(3), px(12), px(3)); background = sekil(0xE6FFFBF4.toInt(), 14); setCompoundDrawablesWithIntrinsicBounds(IgneSimge(ALTIN, px(16).toFloat()), null, null, null); setOnClickListener { git(4) } }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        bas.addView(orta, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        bas.addView(simge(R.drawable.zi_ayar).apply { background = sekil(0xF2FFFDF9.toInt(), 22, t.cerceve); setPadding(px(9), px(9), px(9), px(9)); contentDescription = "Ayarlar"; setOnClickListener { git(3) } }, FrameLayout.LayoutParams(px(42), px(42), Gravity.END or Gravity.TOP))
        ust.addView(bas, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)); zumUst = bas
        sayfaKutu.addView(ust, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { marginStart = -px(18); marginEnd = -px(18) })

        // Sıradaki vakit, geri sayım halkası ve altı vakit
        val sn = Vakit.sonraki(this)
        val k = zumKart().apply { orientation = LinearLayout.VERTICAL; setPadding(px(18), px(16), px(18), px(12)); setOnClickListener { git(4) } }
        val r1 = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val sol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sol.addView(yazi("Sıradaki vakit", 14f, t.soluk)); val adY = yazi(sn.ad, 37f, t.vurgu, true); sol.addView(adY)
        val saatY = yazi(sn.saat, 19f, t.vurgu, true).apply { setPadding(px(14), px(3), px(14), px(3)); background = sekil(0xFFF6E7C6.toInt(), 20, 0xFFE3C68C.toInt()) }
        sol.addView(saatY, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = px(4) })
        r1.addView(sol, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val halka = HalkaView(this, 0xFFE9E2D0.toInt(), ALTIN, t.vurgu); r1.addView(halka, LinearLayout.LayoutParams(px(128), px(128))); k.addView(r1)
        k.addView(View(this).apply { setBackgroundColor(t.cerceve) }, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, px(1))).apply { topMargin = px(12); bottomMargin = px(8) })
        val alti = LinearLayout(this)
        for (i in 0 until 6) { val sec = i == sn.i; val h = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, px(7), 0, px(7)); if (sec) background = sekil(t.vurgu, 14) }
            h.addView(vakitSimge(i, if (sec) 0xFFE8C98A.toInt() else ALTIN), LinearLayout.LayoutParams(px(22), px(22)))
            h.addView(yazi(Vakit.ADLAR[i], 11.5f, if (sec) KREM else t.soluk).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, px(4), 0, 0) })
            h.addView(yazi(sn.gun.v[i], 13.5f, if (sec) Color.WHITE else t.yazi, true).apply { gravity = Gravity.CENTER; maxLines = 1 })
            alti.addView(h, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
        k.addView(alti, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { marginStart = -px(8); marginEnd = -px(8) })
        ekle(k, -26)
        sayac.post(object : Runnable { override fun run() { if (sayfa != 0 || !zumrut) return
            val simdi = Calendar.getInstance(); val s2 = Vakit.sonraki(this@MainActivity, simdi); if (s2.i != sn.i) { yenile(); return }
            val (oran, kalan) = WidgetCizim.sure(this@MainActivity, s2, simdi); val ks = kalan / 1000; halka.orta = "%02d:%02d:%02d".format(ks / 3600, ks / 60 % 60, ks % 60); halka.oran = oran; sayac.postDelayed(this, 1000) } })

        // Günün ayeti: hazır listedeki kısa ayetlerden her gün sıradaki, meal kaynaktaki gibi
        val ay = st.sozler().filter { it.kategori == "Ayet" && it.durum == "v" && it.metin.length in 20..170 }
        if (ay.isNotEmpty()) { val simdi = Calendar.getInstance(); val a = ay[((simdi.timeInMillis + simdi.timeZone.getOffset(simdi.timeInMillis)) / 86_400_000L % ay.size).toInt()]
            val z = yesilZemin(28, 150, false); val ic = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(16), px(20), px(16)) }
            ic.addView(yazi("Günün Ayeti", 15f, 0xFFE3BF78.toInt(), true))
            ic.addView(yazi("“${a.metin}”", 18.5f, KREM).apply { setPadding(0, px(8), 0, px(12)); setLineSpacing(0f, 1.12f) })
            val alt = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            alt.addView(yazi(a.kaynak, 13.5f, 0xFFD9CDAF.toInt()), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            alt.addView(yazi("Oku", 14.5f, t.vurgu, true).apply { gravity = Gravity.CENTER; setPadding(px(22), px(8), px(22), px(8)); background = sekil(KREM, 22, 0xFFE3BF78.toInt()); setOnClickListener { ayetAc(a.kaynak) } })
            ic.addView(alt); z.addView(ic, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)); ekle(z, 16) }

        bolum("Hızlı erişim")
        val tuslar = listOf<Triple<Int, String, () -> Unit>>(Triple(R.drawable.zi_kible, "Kıble", { git(7) }), Triple(R.drawable.zi_tesbih, "Zikirmatik", { git(8) }), Triple(R.drawable.zi_kitap, "Kur'an", { kuranSure = sonSure; kuranBas = 0; git(6) }),
            Triple(R.drawable.zi_vakit, "Vakitler", { git(4) }), Triple(R.drawable.zi_widget, "Widget", { git(9) }), Triple(R.drawable.zi_kilit, "Kilit ekranım", { git(1) }))
        for (s in 0 until 2) { val r = LinearLayout(this)
            for (j in 0 until 3) { val (ik, ad, f) = tuslar[s * 3 + j]
                val o = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(px(4), px(14), px(4), px(12)); background = sekil(0xFFFFFDF9.toInt(), 22, t.cerceve); setOnClickListener { f() } }
                o.addView(simge(ik), LinearLayout.LayoutParams(px(38), px(38))); o.addView(yazi(ad, 14.5f, t.yazi, true).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, px(7), 0, 0) })
                r.addView(o, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (j > 0) marginStart = px(10) }) }
            ekle(r, if (s == 0) 0 else 10) }
        Kaza.kisa(this)?.let { kz -> ekle(LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(px(20), px(12), px(20), px(12)); background = sekil(0xFFFFFDF9.toInt(), 22, t.cerceve); setOnClickListener { kazaAc(0) }
            addView(Simge.gorunum(context, Simge.KAZA, t.vurgu), LinearLayout.LayoutParams(px(34), px(34)).apply { marginEnd = px(12) }); addView(yazi("Kaza Namazı", 15.5f, t.yazi, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(yazi("$kz  ›", 14f, t.soluk)) }, 10) }
    }
    /** "Bakara Sûresi, 152. ayet" → Kur'an sayfasında o ayet. */
    private fun ayetAc(kaynak: String) {
        val n = Kuran.ADLAR.indexOf(kaynak.substringBefore(" Sûresi")) + 1; val a = Regex("(\\d+)").find(kaynak.substringAfter(","))?.value?.toInt() ?: 1
        if (n < 1) { git(5); return }
        kuranSure = n; kuranBas = maxOf(0, Kuran.sureler(this)[n]?.indexOfFirst { a in it.bas..it.son } ?: 0); git(6)
    }

    /** Vakitler sayfasının tepesi: alt alta altı vakit ve küçük Kıble kartı. */
    private fun zumVakit() {
        zumTepe("Namaz Vakitleri", Vakit.yerAdi(this)) { konumSec() }
        val sn = Vakit.sonraki(this); val k = zumKart().apply { orientation = LinearLayout.VERTICAL; setPadding(px(10), px(10), px(10), px(10)) }
        val hicri = Vakit.gun(this).hicri; if (hicri.isNotBlank()) k.addView(yazi(hicri, 13f, t.soluk).apply { gravity = Gravity.CENTER; setPadding(0, px(2), 0, px(4)) })
        for (i in 0 until 6) { val sec = i == sn.i
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(px(14), 0, px(16), 0); if (sec) background = sekil(0xFFFBF1DC.toInt(), 27, 0xFFE0BE7C.toInt()) }
            r.addView(vakitSimge(i, if (sec) t.vurgu else ALTIN), LinearLayout.LayoutParams(px(26), px(26)))
            r.addView(yazi(Vakit.ADLAR[i], 18f, if (sec) t.vurgu else t.yazi, sec), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = px(14) })
            if (sec) r.addView(yazi("${Vakit.kalanYazi(sn.kalanDk)} kaldı", 13f, 0xFF96691F.toInt(), true).apply { setPadding(0, 0, px(12), 0) })
            r.addView(yazi(sn.gun.v[i], 18.5f, if (sec) t.vurgu else t.yazi, true)); k.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, px(52)))
            if (i < 5 && !sec && i + 1 != sn.i) k.addView(View(this).apply { setBackgroundColor(0xFFF0E8D8.toInt()) }, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, px(1))).apply { marginStart = px(14); marginEnd = px(14) }) }
        ekle(k, -30)
        val (en, bo) = kibleKonum(); val aci = Kible.aci(en, bo).toFloat()
        val q = zumKart().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(px(20), px(12), px(12), px(12)); setOnClickListener { git(7) } }
        val yz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        yz.addView(yazi("Kıble pusulası", 19f, t.yazi, true)); yz.addView(yazi("Kuzeyden %.0f°".format(aci), 14f, t.soluk).apply { setPadding(0, px(2), 0, px(10)) })
        yz.addView(yazi("Pusulayı aç", 14f, KREM, true).apply { setPadding(px(18), px(9), px(18), px(9)); background = gradyan(t.vurgu2, t.vurgu, 22) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        q.addView(yz, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); q.addView(PusulaView(this, 0xFFF9F1E4.toInt(), t.vurgu, KREM, t.yazi, t.vurgu).apply { kible = aci }, LinearLayout.LayoutParams(px(140), px(140)))
        ekle(q, 14); ekle(View(this), 6, 1)
    }

    /** İl, sonra ilçe seçimi (Diyanet listesi). */
    private fun konumSec() {
        arka.execute {
            val iller = runCatching { Ilceler.iller(this) }.getOrNull()
            runOnUiThread {
                if (iller.isNullOrEmpty()) { Toast.makeText(this, "İl listesi açılamadı", Toast.LENGTH_LONG).show(); return@runOnUiThread }
                AlertDialog.Builder(this).setTitle("İl seçin").setItems(iller.map { Vakit.baslikHarf(it) }.toTypedArray()) { _, i ->
                    val ilAd = iller[i]
                    arka.execute {
                        val ilceler = runCatching { Ilceler.ilceler(this, ilAd) }.getOrNull()
                        runOnUiThread {
                            if (ilceler.isNullOrEmpty()) { Toast.makeText(this, "İlçeler alınamadı", Toast.LENGTH_LONG).show(); return@runOnUiThread }
                            // İl merkezi (ilçe adı il adıyla aynı olan) en üstte
                            val sirali = ilceler.sortedBy { if (it.first.equals(ilAd, true)) 0 else 1 }
                            AlertDialog.Builder(this).setTitle("İlçe seçin").setItems(sirali.map { Vakit.baslikHarf(it.first) }.toTypedArray()) { _, j ->
                                Konum.otomatikAyarla(this, false) // elle seçilen ilçe otomatik konumla ezilmesin
                                Vakit.yerKaydet(this, ilAd, sirali[j].second, sirali[j].first)
                                arka.execute { val ok = Vakit.cek(applicationContext); runOnUiThread {
                                    Toast.makeText(this, if (ok) "${Vakit.yerAdi(this)} vakitleri alındı" else "Kaydedildi; vakitler internet gelince alınacak", Toast.LENGTH_SHORT).show(); yenile(); yeniden() } }
                            }.show()
                        }
                    }
                }.show()
            }
        }
    }

    // ---------- Ayarlar ----------
    private fun ayarSayfa() {
        baslik("Ayarlar")
        bolum("Uygulama teması")
        val tk = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(8), px(12), px(8), px(10)) }
        UiTemalar.secilebilir.forEach { i -> val u = UiTemalar.liste[i]
            val sec = i == st.uiTema
            val k = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setOnClickListener { if (i != st.uiTema) { st.uiTema = i; VakitKart.temayaUy(this@MainActivity, i); kur(); yeniden(); runCatching { Widgetlar.guncelle(applicationContext) } } } }
            val on = FrameLayout(this).apply { background = GradientDrawable(GradientDrawable.Orientation.TL_BR, u.zemin).apply {
                cornerRadius = px(12).toFloat(); if (sec) setStroke(px(2), t.vurgu) else setStroke(maxOf(1, px(1)), t.cerceve) } }
            if (i < 5) { on.setPadding(px(2), px(2), px(2), px(2)); on.addView(MiniTema(this, i), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) } else {
            on.addView(View(this).apply { background = sekil(u.kart, 4, u.cerceve) }, FrameLayout.LayoutParams(MATCH_PARENT, px(16), Gravity.TOP).apply { setMargins(px(7), px(10), px(7), 0) })
            on.addView(View(this).apply { background = sekil(u.kart, 4, u.cerceve) }, FrameLayout.LayoutParams(MATCH_PARENT, px(10), Gravity.TOP).apply { setMargins(px(7), px(31), px(18), 0) })
            on.addView(View(this).apply { background = gradyan(u.vurgu, u.vurgu2, 8) }, FrameLayout.LayoutParams(MATCH_PARENT, px(11), Gravity.BOTTOM).apply { setMargins(px(9), 0, px(9), px(10)) }) }
            if (sec) on.addView(yazi("✓", 10f, t.vurguYazi, true).apply { gravity = Gravity.CENTER; background = gradyan(t.vurgu, t.vurgu2, 10) },
                FrameLayout.LayoutParams(px(18), px(18), Gravity.TOP or Gravity.START).apply { setMargins(px(4), px(4), 0, 0) })
            k.addView(on, LinearLayout.LayoutParams(MATCH_PARENT, px(84)))
            k.addView(yazi(u.ad, 11f, if (sec) t.yazi else t.soluk, sec).apply { gravity = Gravity.CENTER; setPadding(0, px(6), 0, 0) })
            tk.addView(k, LinearLayout.LayoutParams(px(76), WRAP_CONTENT).apply { marginStart = px(3); marginEnd = px(3) })
        }
        val tkKap = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; background = sekil(t.kart, t.yaricap, t.cerceve); addView(tk) }
        ekle(tkKap, 0)
        if (st.uiTema >= 5) tkKap.post { tkKap.scrollTo(px(82) * (UiTemalar.secilebilir.indexOf(st.uiTema) - 2), 0) }
        bolum("Yazı tipi")
        fun yaziKutu(i: Int): View { val sec = i == Yazi.secili(this); val no = if (i == Yazi.TEMANIN) Yazi.temaninki(this) else i
            return LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(16), px(12), px(16), px(12)); background = sekil(t.kart, t.yaricap, t.cerceve).apply { if (sec) setStroke(px(2), t.vurgu) }
                addView(yazi("Öğle 13:09", 20f, t.yazi).apply { typeface = Yazi.tf(this@MainActivity, 650, no = no) })
                addView(yazi(Yazi.AD[i] + if (sec) "  ✓" else "", 13f, if (sec) vurguMetin else t.soluk).apply { typeface = Yazi.tf(this@MainActivity, 500, no = no) })
                setOnClickListener { Yazi.ayarla(this@MainActivity, i); kur(); yeniden(); runCatching { Widgetlar.guncelle(applicationContext) } } } }
        yatay(yaziKutu(Yazi.TEMANIN)); for (s in 0..1) yatay(yaziKutu(s * 2), yaziKutu(s * 2 + 1))
        ekle(yazi("Uygulamada, vakit kartında, widget'larda ve kilit ekranındaki ayet/hadiste kullanılır.", 12f, t.soluk), 8)
        bolum("Ezan ve hatırlatmalar")
        kart().also { k -> satir(k, "🔔", "Ezan ve alarmlar", deger(alarmOzet())) { git(14) }
            satir(k, "❓", "Vakit bildirimi ve namaz sorusu", deger(listOfNotNull("Bildirim".takeIf { NamazSor.vakitBildir(this) }, "Soru".takeIf { NamazSor.acik(this) }).joinToString(" + ").ifEmpty { "Kapalı" }), true) { git(19) }; ekle(k, 0) }
        kazaAyarlari()
        bolum("Uygulama simgesi"); kart().also { k -> satir(k, "📌", "Basılı tutunca açılan kısayollar", deger("${Kisayollar.secili(this).size} seçili"), true) { kisayolSec() }; ekle(k, 0) }
        bolum("Değişim")
        val g1 = kart()
        satir(g1, "🔄", "Otomatik değiştir", anahtar(st.aktif) { st.aktif = it; Degistirici.zamanla(this) })
        satir(g1, "⏱️", "Sıklık", deger(SIKLIK_AD[SIKLIK.indexOf(st.aralikDk).let { if (it < 0) 2 else it }])) {
            secDialog("Değişim sıklığı", SIKLIK_AD, SIKLIK.indexOf(st.aralikDk)) { st.aralikDk = SIKLIK[it]; Degistirici.zamanla(this); yenile() } }
        satir(g1, "📱", "Nereye uygulansın", deger(HEDEF_AD[st.hedef.coerceIn(0, 2)])) {
            secDialog("Nereye uygulansın", HEDEF_AD, st.hedef) { st.hedef = it; yenile() } }
        satir(g1, "🧹", "Kilit ekranını bırak", deger(if (Degistirici.birakildi(this)) "Bırakıldı" else ""), true) { kilidiBirak() }
        ekle(g1, 0)
        bolum("Kilit ekranı görünümü")
        val lk = LinearLayout(this); temaKutu = lk
        ekle(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(lk) }, 0)
        kilitTemalari()
        val g2 = kart()
        satir(g2, "🕌", "Vakit kartının rengi ve görünümü", deger(VakitKart.STIL_AD[VakitKart.stil(this)])) { sayfa = 10; kur() }
        satir(g2, "🕰️", "Saat stili", deger(SAAT_AD[st.saatStili.coerceIn(0, 4)])) { secDialog("Saat stili", SAAT_AD, st.saatStili) { st.saatStili = it; yenile(); yeniden() } }
        val boyAd = listOf("Küçük", "Orta", "Büyük")
        satir(g2, "🔠", "Saat/takvim boyutu", deger(boyAd[st.saatBoyut.coerceIn(0, 2)])) { secDialog("Saat/takvim boyutu", boyAd, st.saatBoyut) { st.saatBoyut = it; yenile(); yeniden() } }
        satir(g2, "🔒", "Kilit ekranında uygulama saati", anahtar(st.kilitSaati) { st.kilitSaati = it; yeniden() })
        satir(g2, "📱", "Kilit ekranına resim bas (Xiaomi / HyperOS)", anahtar(Degistirici.kilitResimli(this)) { v -> getSharedPreferences("kilit", MODE_PRIVATE).edit().putBoolean("kilitResmi", v).apply(); uygula() })
        satir(g2, "🕘", "Xiaomi düzeni: saat telefonda, vakit kartı altında", anahtar(st.xiaomiDuzen) { st.xiaomiDuzen = it; yeniden(); uygula() })
        val telAd = listOf("Ortada büyük", "Sol üstte küçük", "Sol üstte dikey (saat, tarih, hava)")
        satir(g2, "📍", "Telefon saatinin yeri (kilit ekranı)", deger(telAd[st.telSaat.coerceIn(0, 2)])) {
            secDialog("Telefonunuzun kilit ekranı saati nerede?", telAd, st.telSaat.coerceIn(0, 2)) { st.telSaat = it; yeniden(); uygula(); yenile() } }
        satir(g2, "⏰", "Kilit resmi donarsa: bildirimli servis", anahtar(st.saatServisi) { st.saatServisi = it; SaatServisi.guncelle(this); kaydir.post { if (sayfa == 3) yenile() } })
        // Servis bildirimi Android kuralıdır; kanalı kullanıcı kapatınca servis bildirimsiz çalışmayı sürdürür
        if (SaatServisi.gerekli(this)) satir(g2, "🔕", "Sürekli duran bildirimi gizle", deger("Aç")) { runCatching { startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, SaatServisi.KANAL)) }
            Toast.makeText(this, "Açılan ekranda bildirimi kapatın; kilit ekranı çalışmaya devam eder.", Toast.LENGTH_LONG).show() }
        satir(g2, "🔋", "Pil kısıtlamasını kaldır (donmayı önler)", deger("")) { pilAyari() }
        satir(g2, "🚀", "Otomatik başlatmaya izin ver (Xiaomi)", deger("")) { otoBaslat() }
        satir(g2, "🖼️", "Hazır fotoğraflar tam ekran", anahtar(st.fotoTamEkran) { st.fotoTamEkran = it; yeniden() })
        satir(g2, "✅", "Yalnızca doğrulanmış sözler", anahtar(st.yalnizDogrulanmis) { st.yalnizDogrulanmis = it })
        satir(g2, "📖", "Kaynak satırını göster", anahtar(st.kaynakGoster) { st.kaynakGoster = it }, true)
        ekle(g2, 12)
        ekle(yazi("Kilit ekranında telefonun kendi saati her zaman görünür. Uygulamanın saati onunla üst üste binmesin diye kilit ekranında kapalıdır; isterseniz açabilirsiniz. Sabit duvar kâğıdına saat çizilmez, çünkü resimdeki saat ilerlemez (tarih çizilir). Dakika dakika ilerleyen saat parallax canlı duvar kâğıdında ve ekran koruyucuda görünür.", 12f, t.soluk).apply { setPadding(px(4), 0, px(4), 0) }, 8)
        bolum("Parallax (hareketli derinlik)")
        val gp = kart()
        satir(gp, "✨", "Parallax duvar kâğıdını kur", deger("")) { parallaxKur() }
        satir(gp, "🔓", "Kilit ekranında da parallax", anahtar(KilitParallax.etkin(this)) { v ->
            if (v) { if (!st.parallaxAcik) st.parallaxAcik = true; KilitParallax.kur(this) } else KilitParallax.ayarla(this, false)
            kaydir.post { yenile() } })
        if (KilitParallax.acik(this)) satir(gp, "🩺", "Kilit parallax durumu", deger(KilitParallax.durum(this))) { KilitParallax.kur(this); kaydir.post { yenile() } }
        if (KilitParallax.acik(this)) satir(gp, "🙂", "Önce yüz tanıma (hareketli kilit 1 sn sonra gelir)", anahtar(KilitParallax.yuzOnce(this)) { KilitParallax.yuzOnce(this, it) })
        satir(gp, "🌀", "Parallax hareketi (eğince kayma)", anahtar(st.parallaxAcik) { st.parallaxAcik = it; if (it && Degistirici.xiaomi && !KilitParallax.etkin(this)) KilitParallax.kur(this); sm?.unregisterListener(dinleyici); onizleme?.apply { translationX = 0f; translationY = 0f }; onizlemeUst?.apply { translationX = 0f; translationY = 0f }; yeniden() })
        satir(gp, "🧍", "3B derinlik (kendi fotoğraflarında kişi önde kayar)", anahtar(st.derinlik) { st.derinlik = it; yeniden() })
        satir(gp, "📐", "Hareket miktarı", deger(listOf("Az", "Orta", "Çok")[st.parallaxGuc.coerceIn(1, 3) - 1]), true) {
            secDialog("Hareket miktarı", listOf("Az", "Orta", "Çok"), st.parallaxGuc - 1) { st.parallaxGuc = it + 1; yenile() } }
        ekle(gp, 0)
        val canliMi = runCatching { WallpaperManager.getInstance(this).wallpaperInfo?.packageName == packageName }.getOrDefault(false)
        ekle(yazi((if (canliMi) "Durum: parallax duvar kâğıdı KURULU." else "Durum: parallax duvar kâğıdı kurulu DEĞİL. Hareket için yukarıdan kurun.") +
            " Hareket ana ekranda ve uygulamadaki önizlemede görünür. Eklediğiniz fotoğraflarda kişi otomatik ayrılır (internet gerekmez). " +
            (if (Degistirici.xiaomi) "Xiaomi/HyperOS kilit ekranı başka uygulamaların hareketli duvar kâğıdını göstermez; kilit ekranında resim sabit kalır." else ""), 12f, t.soluk).apply { setPadding(px(4), 0, px(4), 0) }, 8)
        bolum("Diğer")
        val g3 = kart()
        satir(g3, "🌙", "Ekran koruyucu (şarjdayken)", deger("")) { runCatching { startActivity(Intent(Settings.ACTION_DREAM_SETTINGS)) } }
        satir(g3, "ℹ️", "Sürüm", deger("1.0").apply { text = "v1.0 (derleme ${runCatching { packageManager.getPackageInfo(packageName, 0).versionCode - 100 }.getOrDefault(0)})" }, true)
        ekle(g3, 0)
    }

    private fun kilitTemalari() {
        val tk = temaKutu ?: return
        tk.removeAllViews()
        val g = st.gorseller().getOrNull(st.gIndex); val s = st.sozler().getOrNull(st.sIndex)
        Cizici.TEMA_ADLARI.forEachIndexed { i, ad ->
            val sec = i == st.tema
            val k = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(px(5), px(5), px(5), px(5))
                background = sekil(t.kart, 16, t.cerceve).apply { if (sec) setStroke(px(2), t.vurgu) }
                setOnClickListener { st.tema = i; st.saatStili = Cizici.TEMA_SAAT[i]; yenile(); yeniden() } }
            val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            yuvarlat(iv, 12)
            k.addView(iv, LinearLayout.LayoutParams(px(104), px(225)))
            k.addView(yazi(ad, 11.5f, if (sec) t.yazi else t.soluk, sec).apply { gravity = Gravity.CENTER; setPadding(0, px(6), 0, px(2)) }, LinearLayout.LayoutParams(px(104), WRAP_CONTENT))
            tk.addView(k, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = px(10); bottomMargin = px(12) })
            arka.execute { val b = if (Degistirici.kilitResimli(this) && st.xiaomiDuzen) Cizici.xiaomiKilit(this, 312, 676, g, s, st, true, i) // kilit ekranında görüneceği gibi
                else Cizici.ciz(this, 312, 676, g, s, st, temaOver = i, saatOver = Cizici.TEMA_SAAT[i])
                runOnUiThread { iv.setImageBitmap(b) } }
        }
    }

    /** Ayar değişince duvar kâğıdı daha önce uygulandıysa hemen yeniden uygulanır (parallax kendi kendini yeniler). */
    private fun yeniden() {
        arka.execute { if (st.uygulandi) runCatching { Degistirici.uygula(this, false) } }
        if (sayfa == 1) onizle()
    }
    /** Seçim değişince şu anki görsel seçili değilse ilk seçili görsele geçilir. */
    private fun ilkSecili(x: List<Gorsel>) { if (x.getOrNull(st.gIndex)?.acik != true) st.gIndex = x.indexOfFirst { it.acik } }

    /** Görsele özel saat/söz konumu ve saat stili; "Otomatik" görselin boş alanını kendisi bulur. */
    /** Elle düzenleme: saati/takvimi ve sözü parmakla sürükle, iki parmakla büyüt/küçült; eklenen fotoğrafta görünecek alanı kaydırıp yakınlaştır. */
    private fun duzenleyici(g: Gorsel) {
        val benim = g.uri != null && !g.uri.startsWith("asset:")
        val (ew, eh) = ekranBoyu(this); val bw = 540; val bh = (540f * eh / ew).toInt()
        val d = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val kok = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val alan = FrameLayout(this)
        val arkaIv = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
        val fotoIv = ImageView(this).apply { scaleType = ImageView.ScaleType.MATRIX; visibility = View.GONE }
        val adlar = listOf("saat", "soz")
        val ivler = adlar.associateWith { ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY; visibility = View.GONE } }
        alan.addView(arkaIv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); alan.addView(fotoIv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        adlar.forEach { alan.addView(ivler[it], FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        val dm = resources.displayMetrics
        // Çentik ve telefonun tuş çubuğu payı: altta kalan düğmelere dokunulamaz
        val pay = ViewCompat.getRootWindowInsets(window.decorView)?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()) ?: androidx.core.graphics.Insets.NONE
        val tamBoy = window.decorView.height.let { if (it > 0) it else dm.heightPixels }; kok.setPadding(pay.left, pay.top, pay.right, pay.bottom)
        val vh0 = (tamBoy - pay.top - pay.bottom - px(118)).coerceAtLeast(px(300)); val vw = (vh0 * bw / bh.toFloat()).toInt().coerceAtMost(dm.widthPixels - pay.left - pay.right); val vh = (vw * bh / bw.toFloat()).toInt()
        kok.addView(alan, FrameLayout.LayoutParams(vw, vh, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = px(40) })
        val ipucu = TextView(this).apply { setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER }
        kok.addView(ipucu, FrameLayout.LayoutParams(MATCH_PARENT, px(34), Gravity.TOP).apply { topMargin = px(4) })
        val alt = LinearLayout(this).apply { setPadding(px(10), px(8), px(10), px(16)) }
        kok.addView(alt, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        val oran = vw / bw.toFloat()
        var mod = 0; var secili = "saat"
        val merkez = HashMap<String, FloatArray>()
        val konum = HashMap<String, FloatArray>()
        val kayitli = mapOf("saat" to st.serbest(g.id), "soz" to st.serbestSoz(g.id))
        val kr = st.kirp(g.id)?.copyOf() ?: floatArrayOf(1f, .5f, .5f)
        var kaynak: Bitmap? = null
        // Seçili öğe kesik çizgili çerçeveyle gösterilir; dokunulan nokta hangi öğenin (takvim/saat ya da söz) içindeyse o seçilir.
        val kutu = HashMap<String, RectF>()
        val cizgi = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = px(2).toFloat(); color = Color.WHITE
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(px(7).toFloat(), px(5).toFloat()), 0f); setShadowLayer(px(2).toFloat(), 0f, 0f, Color.BLACK) }
        val secRect = RectF()
        val cerceveV = object : View(this) { override fun onDraw(cv: Canvas) { if (mod == 0 && !secRect.isEmpty) cv.drawRoundRect(secRect, px(6).toFloat(), px(6).toFloat(), cizgi) } }
        cerceveV.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        alan.addView(cerceveV, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        fun ekranKutu(a: String): RectF? { val k = kutu[a] ?: return null; val m = merkez[a] ?: return null; val p = konum[a] ?: return null
            val cx = p[0] * bw; val cy = p[1] * bh; val s = p[2]
            return RectF((cx + (k.left - m[0]) * s) * oran, (cy + (k.top - m[1]) * s) * oran, (cx + (k.right - m[0]) * s) * oran, (cy + (k.bottom - m[1]) * s) * oran) }
        fun cerceveGuncelle() { secRect.set(ekranKutu(secili)?.apply { inset(-px(5).toFloat(), -px(5).toFloat()) } ?: RectF()); cerceveV.invalidate() }
        fun goster(ad: String) { val iv = ivler[ad] ?: return; val m = merkez[ad] ?: return; val p = konum[ad] ?: return
            iv.pivotX = m[0] * oran; iv.pivotY = m[1] * oran
            iv.translationX = (p[0] * bw - m[0]) * oran; iv.translationY = (p[1] * bh - m[1]) * oran; iv.scaleX = p[2]; iv.scaleY = p[2]; if (ad == secili) cerceveGuncelle() }
        fun fotoGoster() { val b = kaynak ?: return
            val taban = max(vw / b.width.toFloat(), vh / b.height.toFloat()) * kr[0]; val dw = b.width * taban; val dh = b.height * taban
            val ox = (vw / 2f - kr[1] * dw).coerceIn(vw - dw, 0f); val oy = (vh / 2f - kr[2] * dh).coerceIn(vh - dh, 0f)
            kr[1] = (vw / 2f - ox) / dw; kr[2] = (vh / 2f - oy) / dh
            fotoIv.imageMatrix = android.graphics.Matrix().apply { setScale(taban, taban); postTranslate(ox, oy) }; fotoIv.invalidate() }
        fun modAyarla(m: Int) { mod = m
            fotoIv.visibility = if (m == 1) View.VISIBLE else View.GONE
            adlar.forEach { a -> ivler[a]?.alpha = if (m == 0) 1f else .45f }
            ipucu.text = if (m == 1) "Fotoğrafı parmakla kaydır, iki parmakla yakınlaştır" else if (merkez.isEmpty()) "Bu görünümde taşınacak öğe yok"
                else "Takvime/saate ya da söze dokunun (çerçevelenir) ve sürükleyin · iki parmakla boyutlandırın"
            cerceveV.invalidate() }
        arka.execute {
            val ss = st.sozler().getOrNull(st.sIndex)
            fun dene(saatli: Boolean): Triple<Bitmap?, Map<String, Bitmap>, Map<String, FloatArray>> {
                val bl = adlar.associateWith { Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888) }
                val mm = HashMap<String, FloatArray>()
                Cizici.ogeKatmani.set(bl.mapValues { Canvas(it.value) }); Cizici.ogeMerkezi.set(mm)
                val b = runCatching { if (Degistirici.kilitResimli(this) && st.xiaomiDuzen) Cizici.xiaomiKilit(this, bw, bh, g, ss, st, true)
                    else Cizici.ciz(this, bw, bh, g, ss, st, saatCiz = saatli, ibre = true, kilit = true) }.getOrNull()
                Cizici.ogeKatmani.set(null); Cizici.ogeMerkezi.set(null)
                return Triple(b, bl, mm)
            }
            fun doluKutu(b: Bitmap): RectF? { val w = b.width; val h = b.height; val pp = IntArray(w * h); b.getPixels(pp, 0, w, 0, 0, w, h)
                var l = w; var t = h; var rr = -1; var bb = -1
                for (y in 0 until h step 2) { val o = y * w; for (x in 0 until w step 2) if ((pp[o + x] ushr 24) > 24) { if (x < l) l = x; if (x > rr) rr = x; if (y < t) t = y; if (y > bb) bb = y } }
                return if (rr < 0) null else RectF(l.toFloat(), t.toFloat(), (rr + 2).toFloat(), (bb + 2).toFloat()) }
            var r = dene(st.kilitSaati); if ("saat" !in r.third) r = dene(true)
            val kutular = r.second.mapValues { (_, b) -> doluKutu(b) }
            if (benim) kaynak = Cizici.yukle(this, g.uri!!, bw, bh)
            runOnUiThread {
                arkaIv.setImageBitmap(r.first)
                kutular.forEach { (a, k) -> if (k != null) kutu[a] = k }
                if ("soz" in r.third && "saat" !in r.third) secili = "soz"
                r.third.forEach { (a, m) -> merkez[a] = m; konum[a] = kayitli[a]?.copyOf() ?: floatArrayOf(m[0] / bw, m[1] / bh, 1f)
                    ivler[a]?.apply { setImageBitmap(r.second[a]); visibility = View.VISIBLE }; goster(a) }
                kaynak?.let { fotoIv.setImageBitmap(it) }
                fotoGoster(); modAyarla(mod)
            }
        }
        val olcekDet = android.view.ScaleGestureDetector(this, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(det: android.view.ScaleGestureDetector): Boolean {
                if (mod == 0) konum[secili]?.let { p -> p[2] = (p[2] * det.scaleFactor).coerceIn(.35f, 2.5f); goster(secili) }
                else { kr[0] = (kr[0] * det.scaleFactor).coerceIn(1f, 5f); fotoGoster() }
                return true } })
        var sonX = 0f; var sonY = 0f; var tek = false
        alan.setOnTouchListener { _, e ->
            olcekDet.onTouchEvent(e)
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { sonX = e.x; sonY = e.y; tek = true
                    // Parmağa en yakın öğe seçilir (takvim/saat ya da söz)
                    if (mod == 0) {
                        val icinde = konum.keys.mapNotNull { a -> ekranKutu(a)?.let { k -> if (RectF(k).apply { inset(-px(14).toFloat(), -px(14).toFloat()) }.contains(e.x, e.y)) a to k.width() * k.height() else null } }.minByOrNull { it.second }?.first
                        secili = icinde ?: konum.minByOrNull { (_, p) -> val dx = p[0] * vw - e.x; val dy = p[1] * vh - e.y; dx * dx + dy * dy }?.key ?: secili
                        cerceveGuncelle() } }
                android.view.MotionEvent.ACTION_POINTER_DOWN -> tek = false
                android.view.MotionEvent.ACTION_MOVE -> if (tek && e.pointerCount == 1 && !olcekDet.isInProgress) {
                    val dx = e.x - sonX; val dy = e.y - sonY; sonX = e.x; sonY = e.y
                    if (mod == 0) konum[secili]?.let { p -> p[0] = (p[0] + dx / vw).coerceIn(.05f, .95f); p[1] = (p[1] + dy / vh).coerceIn(.04f, .96f); goster(secili) }
                    else kaynak?.let { b -> val taban = max(vw / b.width.toFloat(), vh / b.height.toFloat()) * kr[0]; kr[1] -= dx / (b.width * taban); kr[2] -= dy / (b.height * taban); fotoGoster() }
                }
            }
            true }
        fun dug(yaz: String, f: () -> Unit) = TextView(this).apply { text = yaz; setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER
            setPadding(px(4), px(12), px(4), px(12)); background = sekil(0x33FFFFFF, 30); setOnClickListener { f() } }
        val dl = mutableListOf(dug("Saat ve söz") { modAyarla(0) })
        if (benim) dl += dug("Fotoğraf") { modAyarla(1) }
        dl += dug("Sıfırla") { if (mod == 0) { merkez.forEach { (a, m) -> konum[a] = floatArrayOf(m[0] / bw, m[1] / bh, 1f); goster(a) } } else { kr[0] = 1f; kr[1] = .5f; kr[2] = .5f; fotoGoster() } }
        dl += dug("Vazgeç") { d.dismiss() }
        dl += dug("Kaydet") {
            fun ayni(a: String): Boolean { val m = merkez[a] ?: return true; val p = konum[a] ?: return true
                return abs(p[0] - m[0] / bw) < .003f && abs(p[1] - m[1] / bh) < .003f && abs(p[2] - 1f) < .01f }
            if (merkez.containsKey("saat")) st.kaydetSerbest(g.id, if (ayni("saat")) null else konum["saat"])
            if (merkez.containsKey("soz")) st.kaydetSerbestSoz(g.id, if (ayni("soz")) null else konum["soz"])
            if (benim && kaynak != null) st.kaydetKirp(g.id, if (kr[0] <= 1.001f && abs(kr[1] - .5f) < .003f && abs(kr[2] - .5f) < .003f) null else kr)
            d.dismiss(); yeniden(); Toast.makeText(this, "Kaydedildi", Toast.LENGTH_SHORT).show() }
        val kaydetDug = dl.last()
        dl += dug("Tümüne") { kaydetDug.performClick(); tumuneDialog(g) }
        dl.forEachIndexed { i, b -> alt.addView(b, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = px(6) }) }
        d.setContentView(kok)
        d.window?.let { wn -> WindowCompat.setDecorFitsSystemWindows(wn, false); wn.navigationBarColor = Color.BLACK; wn.setLayout(MATCH_PARENT, MATCH_PARENT); wn.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
            if (Build.VERSION.SDK_INT >= 28) wn.attributes = wn.attributes.apply { layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES } }
        d.show(); modAyarla(0)
    }

    private fun yerlesimDialog(g: Gorsel) {
        val y = st.yerlesim(g.id)
        val ops = arrayOf("✋ Elle düzenle (sürükle, büyüt/küçült)", "Saat konumu: ${Cizici.KONUM_AD[y[0].coerceIn(0, 3)]}", "Söz konumu: ${Cizici.KONUM_AD[y[1].coerceIn(0, 3)]}",
            "Saat stili: ${if (y[2] < 0) "Genel ayar" else SAAT_AD[y[2].coerceIn(0, 4)]}", "Otomatiğe döndür", "📋 Bu düzeni başka görsellere de uygula…")
        AlertDialog.Builder(this).setTitle(g.ad).setItems(ops) { _, w ->
            when (w - 1) {
                -1 -> duzenleyici(g)
                0 -> secDialog("Saat konumu", Cizici.KONUM_AD, y[0]) { y[0] = it; st.kaydetYerlesim(g.id, y); yeniden(); yerlesimDialog(g) }
                1 -> secDialog("Söz konumu", Cizici.KONUM_AD, y[1]) { y[1] = it; st.kaydetYerlesim(g.id, y); yeniden(); yerlesimDialog(g) }
                2 -> secDialog("Saat stili", listOf("Genel ayar") + SAAT_AD, y[2] + 1) { y[2] = it - 1; st.kaydetYerlesim(g.id, y); yeniden(); yerlesimDialog(g) }
                3 -> { st.kaydetYerlesim(g.id, intArrayOf(0, 0, -1)); st.kaydetSerbest(g.id, null); st.kaydetSerbestSoz(g.id, null); st.kaydetKirp(g.id, null); yeniden(); yerlesimDialog(g) }
                else -> tumuneDialog(g)
            } }
            .setPositiveButton("Önizle") { _, _ -> st.gIndex = st.gorseller().indexOfFirst { it.id == g.id }; sayfa = 1; kur() }
            .setNegativeButton("Kapat", null).show()
    }

    private val KOPYA_AD = listOf("Tüm görseller", "Yalnızca hazır fotoğraflar", "Yalnızca benim eklediğim görseller")
    /** Seçili görselin saat/takvim ve söz yerleşimini, konumlarını ve saat stilini başka görsellere kopyalar (fotoğraf kırpması görsele özel kalır). */
    private fun tumuneDialog(g: Gorsel) {
        secDialog("Bu düzen nereye uygulansın?", KOPYA_AD, -1) { w ->
            val n = duzeniKopyala(g, w); yeniden(); Toast.makeText(this, "Düzen $n görsele uygulandı", Toast.LENGTH_SHORT).show() }
    }
    private fun duzeniKopyala(g: Gorsel, kapsam: Int): Int {
        val y = st.yerlesim(g.id); val sb = st.serbest(g.id); val ss = st.serbestSoz(g.id)
        var n = 0
        st.gorseller().filter { it.id != g.id }.filter { x -> val hazir = x.uri?.startsWith("asset:") == true || x.uri == null
            when (kapsam) { 1 -> hazir; 2 -> !hazir; else -> true } }.forEach { x ->
            st.kaydetYerlesim(x.id, y.copyOf()); st.kaydetSerbest(x.id, sb?.copyOf()); st.kaydetSerbestSoz(x.id, ss?.copyOf()); n++ }
        return n
    }

    /** Test: widget'lar değişik boyutlarda uygulama içinde (ana ekrana eklenmiş gibi) gösterilir. */
    private fun widgetOnizle() {
        val sf = intent.getIntExtra("widgetSayfa", 0)
        val satirlar = when (sf) {
            1 -> listOf(listOf(70 to 80, 165 to 80), listOf(260 to 80), listOf(350 to 80), listOf(70 to 180, 165 to 180))
            2 -> listOf(listOf(70 to 280, 165 to 280), listOf(260 to 180), listOf(350 to 180))
            3 -> listOf(listOf(260 to 280), listOf(350 to 380))
            4 -> listOf(listOf(70 to 480, 260 to 480), listOf(75 to 120, 200 to 120))
            5 -> listOf(listOf(350 to 480), listOf(350 to 130))
            6 -> listOf(listOf(349 to 64), listOf(349 to 139), listOf(349 to 215), listOf(-349 to 139), listOf(165 to 80, 75 to 80))
            else -> listOf(listOf(350 to 180), listOf(165 to 170, 75 to 80), listOf(-350 to 180))
        }
        // Test: ana ekranın widget'ı bildirdiğinden farklı ölçekte çizmesi (HyperOS); yüzde
        val olcek = intent.getIntExtra("widgetOlcek", 100) / 100f
        // Test: yeni tasarımlardan biri ve günün başka bir saati
        val tas = intent.getIntExtra("widgetTasarim", 0); WidgetCizim.denemeDk = intent.getIntExtra("widgetDk", -1)
        val kok = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(16), px(40), px(16), px(16)); setBackgroundColor(0xFF6B7F93.toInt()) }
        var n = if (sf == 0) WidgetCizim.paletNo(this, 0) else sf * 3
        satirlar.forEach { sr -> val r = LinearLayout(this)
            sr.forEach { (w0, h) -> val w = abs(w0); val pl = n % WidgetCizim.PALETLER.size; if (sf > 0) n++
                val rr = if (tas > 0) WidgetCizim.renk(this, tas, -1) else WidgetCizim.PALETLER[pl]
                val rv = if (w0 < 0) Widgetlar.soz(this, w, h, tas, rr) else WidgetCizim.gorunum(this, w, h, altili = h < 70, tas = tas, r = rr)
                r.addView(rv.apply(applicationContext, r), LinearLayout.LayoutParams((w * olcek * dp).toInt(), (h * olcek * dp).toInt()).apply { marginEnd = px(10) }) }
            kok.addView(r, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = px(12) }) }
        setContentView(kok)
    }

    private companion object { var parallaxBekliyor = false }
    /** Parallax'ın ana ekranda ve kilit ekranında kurulu olup olmadığı; dokununca eksik olan kurulur. */
    private fun parallaxKarti() {
        val canli = runCatching { WallpaperManager.getInstance(this).wallpaperInfo?.packageName == packageName }.getOrDefault(false)
        val k = kart()
        satir(k, "🏠", "Ana ekranda parallax", deger(if (canli) "Açık" else "Kur")) { if (canli) Toast.makeText(this, "Ana ekranda parallax açık", Toast.LENGTH_SHORT).show() else parallaxKur() }
        satir(k, "🔒", "Kilit ekranında parallax", deger(KilitParallax.durum(this)), true) { if (!st.parallaxAcik) st.parallaxAcik = true; KilitParallax.kur(this); kaydir.post { yenile() } }
        ekle(k, 12)
    }
    private fun parallaxKur() {
        val canli = runCatching { WallpaperManager.getInstance(this).wallpaperInfo?.packageName == packageName }.getOrDefault(false)
        if (canli) { Toast.makeText(this, "Parallax zaten açık", Toast.LENGTH_SHORT).show(); return }
        val pr = getSharedPreferences("kilit", MODE_PRIVATE)
        parallaxBekliyor = true // ekran bu sırada yeniden kurulursa pencere kaybolmasın
        val ac = { parallaxBekliyor = false; val i = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, ParallaxDuvar::class.java))
            runCatching { startActivity(i) }.onFailure { runCatching { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) } } }
        // Bilgi penceresi yalnızca ilk seferde; sonra doğrudan kurulum ekranı açılır.
        if (pr.getBoolean("parallaxBilgi", false)) { ac(); return }
        AlertDialog.Builder(this).setTitle("Parallax canlı duvar kâğıdı")
            .setMessage("Telefonu eğdikçe arka plan hafifçe kayar; saat, tarih ve söz önde kalır.\n\nPil: hareket sensörü yalnızca ekran açıkken çalışır, ekran kapanınca durur. Yine de normal duvar kâğıdına göre biraz daha fazla pil kullanır.\n\nAçılan ekranda “Duvar kâğıdı olarak ayarla” deyin. Bazı telefonlar canlı duvar kâğıdını yalnızca ana ekrana uygulayabilir; kilit ekranı o durumda saatlik resimle devam eder.")
            .setNegativeButton("Vazgeç") { _, _ -> parallaxBekliyor = false }.setOnCancelListener { parallaxBekliyor = false }
            .setPositiveButton("Devam") { _, _ -> parallaxBekliyor = false; pr.edit().putBoolean("parallaxBilgi", true).apply()
                val i = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, ParallaxDuvar::class.java))
                runCatching { startActivity(i) }.onFailure { runCatching { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) } }
            }.show()
    }

    private fun secDialog(baslik: String, ops: List<String>, secili: Int, f: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(baslik).setSingleChoiceItems(ops.toTypedArray(), secili) { d, w -> d.dismiss(); f(w) }.show()
    }

    /** Test ve önizleme için: bir kilit ekranı temasını tam ekran gösterir. */
    private fun tamEkran(tema: Int) {
        val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.BLACK); setOnClickListener { finish() } }
        setContentView(iv)
        WindowCompat.getInsetsController(window, window.decorView).apply { hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        val dm = resources.displayMetrics
        val gl = st.gorseller(); val sl = st.sozler()
        val gi = intent.getIntExtra("gorsel", st.gIndex).let { if (it in gl.indices) it else 0 }
        val si = intent.getIntExtra("soz", st.sIndex).let { if (it in sl.indices) it else 0 }
        val tm = tema.coerceIn(0, Cizici.TEMA_ADLARI.size - 1)
        // Önizlemeye dokunulunca açılan tam ekran, önizleme ve kilit ekranıyla aynı çizimi kullanır.
        val onz = intent.getBooleanExtra("onizleme", false)
        arka.execute { val b = if (onz && Degistirici.kilitResimli(this) && st.xiaomiDuzen) { val (ew, eh) = ekranBoyu(this); Cizici.xiaomiKilit(this, ew, eh, gl.getOrNull(gi), sl.getOrNull(si), st, true) }
            else if (onz) Cizici.ciz(this, dm.widthPixels, dm.heightPixels, gl.getOrNull(gi), sl.getOrNull(si), st)
            else Cizici.ciz(this, dm.widthPixels, dm.heightPixels, gl.getOrNull(gi), sl.getOrNull(si), st, temaOver = tm, saatOver = intent.getIntExtra("saat", -1))
            runOnUiThread { iv.setImageBitmap(b) } }
    }

    // ---------- Tasarım yardımcıları ----------
    private fun px(v: Int) = (v * dp).toInt()
    private fun sekil(renk: Int, rDp: Int, cerceve: Int = 0) = GradientDrawable().apply { setColor(renk); cornerRadius = px(rDp).toFloat(); if (cerceve != 0) setStroke(maxOf(1, px(1)), cerceve) }
    private fun gradyan(a: Int, b: Int, rDp: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(a, b)).apply { cornerRadius = px(rDp).toFloat() }
    private fun parilt(v: View) { if (Build.VERSION.SDK_INT >= 28) { v.outlineSpotShadowColor = t.vurgu; v.outlineAmbientShadowColor = t.vurgu }; v.elevation = px(10).toFloat() }
    private fun yuvarlat(v: View, rDp: Int) { val r = px(rDp).toFloat()
        v.outlineProvider = object : ViewOutlineProvider() { override fun getOutline(w: View, o: Outline) { o.setRoundRect(0, 0, w.width, w.height, r) } }
        v.clipToOutline = true }
    private fun yazi(s: CharSequence, sp: Float, renk: Int = t.yazi, kalin: Boolean = false) = TextView(this).apply {
        text = s; textSize = sp * Yazi.carpan(this@MainActivity); setTextColor(renk)
        typeface = Yazi.tf(this@MainActivity, if (kalin) 650 else 450) }
    private fun ekle(v: View, ustDp: Int = 0, h: Int = WRAP_CONTENT) = sayfaKutu.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, h).apply { topMargin = px(ustDp) })
    private fun baslik(s: String) = ekle(yazi(s, 30f, t.yazi, true), 6)
    private fun altBaslik(s: String) = ekle(yazi(s, 13f, t.soluk), 4)
    private fun bolum(s: String) = ekle(yazi(s, 16f, t.yazi, true).apply { setPadding(px(2), 0, 0, px(8)) }, 22)
    private fun kart() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = sekil(t.kart, t.yaricap, t.cerceve) }
    private fun yatay(vararg v: View) { val r = LinearLayout(this); v.forEachIndexed { i, x -> r.addView(x, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = px(10) }) }; ekle(r, 12) }
    private fun hap(s: String, ana: Boolean, f: () -> Unit) = yazi(s, 14.5f, if (ana) t.vurguYazi else t.yazi, true).apply {
        gravity = Gravity.CENTER; setPadding(px(10), px(14), px(10), px(14))
        background = if (ana) gradyan(t.vurgu, t.vurgu2, 40) else sekil(t.kart, 40, t.cerceve)
        if (ana && t.parilti) parilt(this)
        setOnClickListener { f() } }
    private fun deger(s: String) = yazi(if (s.isEmpty()) "›" else "$s  ›", 13.5f, t.soluk)
    private fun anahtar(ilk: Boolean, f: (Boolean) -> Unit) = MaterialSwitch(this).apply {
        isChecked = ilk
        trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(t.vurgu, (t.soluk and 0x00FFFFFF) or 0x55000000))
        thumbTintList = ColorStateList.valueOf(Color.WHITE)
        trackDecorationTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        setOnCheckedChangeListener { _, c -> f(c) } }
    private fun satir(grup: LinearLayout, ikon: String, ad: String, sag: View?, son: Boolean = false, tik: (() -> Unit)? = null) {
        val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(px(14), px(12), px(14), px(12)); minimumHeight = px(54)
            if (tik != null) setOnClickListener { tik() } }
        r.addView(yazi(ikon, 16f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(px(30), WRAP_CONTENT))
        r.addView(yazi(ad, 15f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = px(10) })
        if (sag != null) r.addView(sag)
        grup.addView(r)
        if (!son) grup.addView(View(this).apply { setBackgroundColor(t.cerceve) }, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, px(1) / 2)).apply { marginStart = px(54) })
    }
}

/** "Kilit ekranını bırak" sonucu gösterilecek mi (sayfa yeniden kurulsa da). */
private var sonucGoster = false
