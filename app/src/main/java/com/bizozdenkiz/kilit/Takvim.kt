package com.bizozdenkiz.kilit

import android.content.Context
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Calendar

/**
 * Dinî günler ve geceler: tarihler Diyanet İşleri Başkanlığı'nın yıllık listelerinden (assets/dini_gunler.txt, 2026-2035).
 * Kandiller ve Kadir Gecesi başladıkları akşamın tarihiyle durur. Açıklamalar bu uygulama için yazılmıştır; ayetler Kur'an sayfasındaki
 * Diyanet mealinden, değiştirilmeden gösterilir.
 */
object DiniGunler {
    /** [son]: birden çok süren günlerde (bayram) son gün. [tarih] geceyse o günün akşamı. */
    class Olay(val tarih: LocalDate, val son: LocalDate, val hg: Int, val hm: Int, val hy: Int, val tur: Char) {
        val bilgi get() = BILGI.getValue(tur)
        val ad get() = bilgi.ad
        val gece get() = bilgi.gece
        val bayram get() = tur == 'R' || tur == 'Q'
        val hicri get() = "$hg ${Vakit.HICRI_AYLAR[hm - 1]} $hy"
        fun kalan(bugun: LocalDate) = ChronoUnit.DAYS.between(bugun, tarih).toInt()
        fun kalanYazi(bugun: LocalDate): String { val g = kalan(bugun); return when {
            g > 1 -> "$g gün sonra"; g == 1 -> if (gece) "Yarın akşam" else "Yarın"
            g == 0 -> if (gece) "Bu gece" else "Bugün"
            !son.isBefore(bugun) -> "${1 - g}. gün"; else -> "Geçti" } }
    }
    class Bilgi(val ad: String, val gece: Boolean, val ozet: String, val metin: List<String>, val yap: List<String>, val ayet: Triple<Int, Int, Int>)

    private class Veri(val olaylar: List<Olay>, val aylar: List<Triple<LocalDate, Int, Int>>)
    @Volatile private var veri: Veri? = null
    private fun oku(ctx: Context): Veri = veri ?: synchronized(this) { veri ?: run {
        val ol = ArrayList<Olay>(); val ay = ArrayList<Triple<LocalDate, Int, Int>>()
        ctx.assets.open("dini_gunler.txt").bufferedReader(Charsets.UTF_8).forEachLine { s ->
            if (s.isBlank() || s[0] == '#') return@forEachLine
            val d = LocalDate.of(2000 + s.substring(0, 2).toInt(), s.substring(2, 4).toInt(), s.substring(4, 6).toInt()); val tur = s.last()
            val (hg, hm, hy) = s.substring(7, s.length - 1).split('.').map { it.toInt() }
            if (hg == 1 && ay.none { it.second == hm && it.third == 1400 + hy }) ay += Triple(d, hm, 1400 + hy)
            // Bayramın günleri tek kayıt olur
            if ((tur == 'R' && hg > 1) || (tur == 'Q' && hg > 10)) { ol.lastOrNull()?.takeIf { it.tur == tur }?.let { ol[ol.size - 1] = Olay(it.tarih, d, it.hg, it.hm, it.hy, tur) } }
            else if (tur != '-') ol += Olay(d, d, hg, hm, 1400 + hy, tur) }
        Veri(ol, ay) }.also { veri = it } }

    fun hepsi(ctx: Context): List<Olay> = oku(ctx).olaylar
    /** Bugün süren ya da bundan sonraki günler. */
    fun gelecek(ctx: Context, bugun: LocalDate = LocalDate.now()) = hepsi(ctx).filter { !it.son.isBefore(bugun) }
    fun gun(ctx: Context, d: LocalDate) = hepsi(ctx).filter { !d.isBefore(it.tarih) && !d.isAfter(it.son) }

    /** Diyanet'in ay başlarına göre hicrî gün, ay, yıl; liste dışındaki tarihlerde null. */
    fun hicri(ctx: Context, d: LocalDate): Triple<Int, Int, Int>? { val l = oku(ctx).aylar; val i = l.indexOfLast { !it.first.isAfter(d) }; if (i < 0) return null
        val g = ChronoUnit.DAYS.between(l[i].first, d).toInt() + 1; return if (g > 30) null else Triple(g, l[i].second, l[i].third) }

    /** Sıradaki (ya da süren) Ramazan'ın ilk ve son günü. */
    fun ramazan(ctx: Context, bugun: LocalDate = LocalDate.now()): Pair<LocalDate, LocalDate>? {
        val h = hepsi(ctx); val b = h.filter { it.tur == 'R' }
        return h.filter { it.tur == 'O' }.mapNotNull { o -> b.firstOrNull { it.tarih.isAfter(o.tarih) }?.let { o.tarih to it.tarih.minusDays(1) } }.firstOrNull { !it.second.isBefore(bugun) } }

    private const val OZEL_NAMAZ = "Bu geceye özel, sahih kaynaklarla sabit bir namaz ya da sayısı belli bir ibadet yoktur. Kaza ve nâfile namaz kılmak, Kur'an okumak, tövbe ve dua etmek güzeldir."
    val BILGI: Map<Char, Bilgi> = mapOf(
        'U' to Bilgi("Üç Ayların Başlangıcı", false, "Recep ayının ilk günü",
            listOf("Recep, Şaban ve Ramazan ayları halk arasında üç aylar diye anılır. Recep, Kur'an'ın saygı gösterilmesini istediği dört haram aydan biridir; Şaban Ramazan'a hazırlık, Ramazan ise oruç ve Kur'an ayıdır.",
                "Bu dönem, ibadet düzenini gözden geçirmek ve Ramazan'a hazır girmek için iyi bir başlangıçtır. Üç ayın tamamını oruçlu geçirmek gerekli değildir; farz olan yalnız Ramazan orucudur."),
            listOf("Varsa kaza oruçlarını Ramazan gelmeden tutmaya başlamak", "Her gün az da olsa Kur'an okumak", "Kırgınlıkları gidermek"), Triple(9, 36, 36)),
        'G' to Bilgi("Regaib Kandili", true, "Recep ayının ilk cuma gecesi",
            listOf("Regaib, Arapçada rağbet edilen, çok istenen şeyler demektir. Recep ayının ilk perşembesini cumaya bağlayan gece bu adla anılır ve üç ayların habercisi sayılır.", OZEL_NAMAZ),
            listOf("Üç aylar için niyet ve plan yapmak", "Tövbe ve dua etmek", "Yakınları arayıp hatır sormak"), Triple(94, 7, 8)),
        'M' to Bilgi("Miraç Kandili", true, "Recep ayının 27. gecesi",
            listOf("Peygamberimizin bir gece Mescid-i Harâm'dan Mescid-i Aksâ'ya götürülmesine İsrâ, oradan yüce makamlara çıkarılmasına Miraç denir. İsrâ yolculuğu İsrâ sûresinin ilk ayetinde anlatılır.",
                "Beş vakit namaz Miraç'ta farz kılınmıştır (Buhârî, Salât, 1). Bu yüzden gecenin en belirgin hatırlatması namazdır.", OZEL_NAMAZ),
            listOf("Beş vakit namazı düzenli kılmaya niyet etmek", "İsrâ sûresini meâliyle okumak", "Mescid-i Aksâ ve bütün mazlumlar için dua etmek"), Triple(17, 1, 1)),
        'B' to Bilgi("Berat Kandili", true, "Şaban ayının 15. gecesi",
            listOf("Berat, borçtan ve suçtan kurtulmak, temize çıkmak demektir. Şaban ayının on dördünü on beşine bağlayan gece, Allah'tan af dilenen bir gece olarak anılır.",
                "Bu gecenin faziletine dair rivayetlerin bir kısmının senedi hadis âlimlerince tartışılmıştır. Peygamberimizin Şaban ayında çokça oruç tuttuğu ise sahih kaynaklarda geçer (Buhârî, Savm, 52).", OZEL_NAMAZ),
            listOf("Samimi bir tövbe etmek", "Kul hakkı varsa helalleşmek", "Ramazan'a hazırlık yapmak"), Triple(39, 53, 53)),
        'O' to Bilgi("Ramazan'ın Başlangıcı", false, "İlk oruç günü",
            listOf("Ramazan, Kur'an'ın indirilmeye başlandığı ve orucun farz kılındığı aydır. İlk teravih, bir önceki akşam yatsı namazından sonra kılınır; ilk sahura da o gece kalkılır.",
                "Oruç imsak vaktinde başlar, akşam ezanıyla açılır. Hasta ve yolcu olanlar tutamadıkları günleri sonra kaza eder. Fitre, bayram namazından önce verilmelidir."),
            listOf("İlk gece oruca niyet etmek ve sahura kalkmak", "Kur'an'ı baştan sona okumaya (hatim) başlamak", "Fitre ve zekâtı planlamak"), Triple(2, 185, 185)),
        'K' to Bilgi("Kadir Gecesi", true, "Ramazan ayının 27. gecesi",
            listOf("Kur'an'ın indirildiği gecedir ve bin aydan hayırlı olduğu Kadr sûresinde bildirilir. Kesin tarihi bildirilmemiştir; Peygamberimiz Ramazan'ın son on gününde aranmasını öğütlemiştir. Ülkemizde 26'sını 27'sine bağlayan gece ihya edilir.",
                "Peygamberimiz, inanarak ve karşılığını Allah'tan umarak bu geceyi ibadetle geçirenin geçmiş günahlarının bağışlanacağını haber vermiştir (Buhârî, Fazlü leyleti'l-kadr, 1)."),
            listOf("Kur'an okumak ve dinlemek", "Kaza ya da nâfile namaz kılmak", "Af dilemek ve bolca dua etmek"), Triple(97, 1, 5)),
        'A' to Bilgi("Ramazan Bayramı Arefesi", false, "Ramazan'ın son günü",
            listOf("Ramazan'ın son orucu tutulur, akşam ezanıyla bayram gecesi başlar.",
                "Fitresini henüz vermeyenler bayram namazına kadar vermelidir. Kabir ziyareti ve bayram hazırlığı bu günün yaygın gelenekleridir."),
            listOf("Fitreyi vermek", "Yakınların kabirlerini ziyaret etmek", "Bayram gecesini dua ile geçirmek"), Triple(2, 186, 186)),
        'R' to Bilgi("Ramazan Bayramı", false, "Üç gün sürer",
            listOf("Bir ay süren orucun ardından gelen sevinç günleridir. Bayram namazı ilk gün, güneş bir miktar yükselip kerahat vakti çıkınca cemaatle kılınır.",
                "Bayramın birinci günü oruç tutulmaz. Şevval ayı içinde altı gün oruç tutmak ise sünnettir (Müslim, Sıyâm, 204)."),
            listOf("Bayram namazından önce bir şey yemek", "Büyükleri, akrabayı ve komşuları ziyaret etmek", "Çocukları ve ihtiyaç sahiplerini sevindirmek"), Triple(87, 14, 15)),
        'C' to Bilgi("Kurban Bayramı Arefesi", false, "Zilhicce ayının 9. günü",
            listOf("Hacıların Arafat'ta vakfe yaptığı gündür. Peygamberimiz, hacda olmayanlar için bu gün tutulan orucun geçmiş ve gelecek birer yılın günahlarına kefaret olmasını umduğunu bildirmiştir (Müslim, Sıyâm, 196).",
                "Teşrik tekbirleri bu gün sabah namazında başlar, bayramın dördüncü günü ikindi namazına kadar her farz namazın ardından getirilir."),
            listOf("Hacda değilseniz oruç tutmak", "Sabah namazından itibaren teşrik tekbiri getirmek", "Kurban hazırlığını tamamlamak"), Triple(89, 1, 2)),
        'Q' to Bilgi("Kurban Bayramı", false, "Dört gün sürer",
            listOf("Hz. İbrâhim'in teslimiyetini hatırlatan, paylaşma günleridir. Bayram namazı ilk gün, güneş bir miktar yükselip kerahat vakti çıkınca cemaatle kılınır.",
                "Bayram namazı kılınan yerlerde kurban, namazdan sonra kesilir. Hanefî mezhebine göre kesim bayramın üçüncü günü akşamına, Şâfiî mezhebine göre dördüncü günün akşamına kadar yapılabilir. Bayram günlerinde oruç tutulmaz."),
            listOf("Kurban etini ihtiyaç sahipleriyle paylaşmak", "Dördüncü gün ikindiye kadar teşrik tekbirlerine devam etmek", "Akrabayı ve komşuları ziyaret etmek"), Triple(22, 37, 37)),
        'Y' to Bilgi("Hicrî Yılbaşı", false, "Muharrem ayının ilk günü",
            listOf("Hicrî takvim, Peygamberimizin 622'de Mekke'den Medine'ye hicret ettiği yılı başlangıç alır; Hz. Ömer döneminde kullanılmaya başlanmıştır. Ay'ın hareketine göre düzenlendiği için her yıl yaklaşık 11 gün öne gelir.",
                "Muharrem, dört haram aydan biridir. Peygamberimiz, Ramazan'dan sonra en faziletli orucun Muharrem'de tutulan oruç olduğunu bildirmiştir (Müslim, Sıyâm, 202)."),
            listOf("Geçen yılı muhasebe etmek", "Hicreti anlatan bir siyer bölümü okumak", "Muharrem'de nâfile oruç tutmak"), Triple(4, 100, 100)),
        'S' to Bilgi("Aşure Günü", false, "Muharrem ayının 10. günü",
            listOf("Hz. Mûsâ ile kavminin Firavun'dan kurtulduğu gündür; Peygamberimiz bu gün oruç tutmuş ve tutulmasını öğütlemiştir (Buhârî, Savm, 69). Hz. Hüseyin'in Kerbelâ'da şehit edilmesi de aynı güne rastlar ve hüzünle anılır.",
                "Orucun, bir önceki günle (9 Muharrem) birlikte tutulması tavsiye edilir (Müslim, Sıyâm, 134). Aşure pişirip dağıtmak dinî bir zorunluluk değil, paylaşmayı canlı tutan bir gelenektir."),
            listOf("9 ve 10 Muharrem'de ya da 10 ve 11'inde oruç tutmak", "Kerbelâ şehitlerini rahmetle anmak", "Aşureyi komşularla paylaşmak"), Triple(26, 65, 65)),
        'V' to Bilgi("Mevlid Kandili", true, "Rebiülevvel ayının 12. gecesi",
            listOf("Peygamberimiz Hz. Muhammed'in doğumunun anıldığı gecedir. Mevlid, doğum zamanı demektir.",
                "Peygamberimiz, pazartesi günü oruç tutmasının sebebi sorulduğunda o gün doğduğunu söylemiştir (Müslim, Sıyâm, 197). Gecenin en anlamlı yanı, onun ahlâkını tanımak ve yaşamaya çalışmaktır.", OZEL_NAMAZ),
            listOf("Salavat getirmek", "Peygamberimizin hayatından bir bölüm okumak", "Güzel ahlâk için bir alışkanlık seçmek"), Triple(21, 107, 107)))
}

/** Güneşin 5 derece (bir mızrak boyu) yükselmesine dayanan bayram namazı ve kerahat vakitleri. */
object Kerahat {
    class Aralik(val ad: String, val bas: Int, val son: Int, val not: String)
    fun dk(s: String) = s.split(':').let { it[0].toInt() * 60 + it[1].toInt() }
    fun yaz(d: Int) = "%02d:%02d".format(d / 60, d % 60)

    /** Güneş merkezinin yüksekliği (derece): [ms] anında, verilen yerde. */
    private fun yukseklik(ms: Long, enlem: Double, boylam: Double): Double {
        val n = ms / 86_400_000.0 - 10957.5; fun rad(d: Double) = Math.toRadians(d)
        val g = rad((357.529 + .98560028 * n) % 360); val q = (280.459 + .98564736 * n) % 360
        val l = rad(q + 1.915 * Math.sin(g) + .02 * Math.sin(2 * g)); val e = rad(23.439 - .00000036 * n)
        val ra = Math.atan2(Math.cos(e) * Math.sin(l), Math.cos(l)); val d = Math.asin(Math.sin(e) * Math.sin(l))
        val yildiz = rad((280.46062 + 360.98564737 * n + boylam) % 360); val f = rad(enlem)
        return Math.toDegrees(Math.asin(Math.sin(f) * Math.sin(d) + Math.cos(f) * Math.cos(d) * Math.cos(yildiz - ra)))
    }

    /**
     * Güneşin 5 dereceye yükseldiği saat (gece yarısından dakika): sabah kerahatinin sonu, bayram namazının vakti.
     * Diyanet'in 2026 bayram namazı saatleriyle (iki bayram, 51'er il) karşılaştırıldı: fark en çok 1 dakika.
     * İlçe farkı, ilçenin Diyanet güneş vaktiyle il merkezinin hesabı arasındaki farktan gelir.
     */
    fun sabahSonu(ctx: Context, k: Calendar): Int {
        val (en, boy) = Vakit.koordinat(ctx)
        val gb = (k.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        var a = 2 * 60.0; var b = 11 * 60.0
        repeat(30) { val o = (a + b) / 2; if (yukseklik(gb + (o * 60_000).toLong(), en, boy) < 5.0) a = o else b = o }
        val g = Vakit.gun(ctx, k); val fark = if (g.resmi) dk(g.v[1]) - dk(Vakit.hesapla(ctx, k).v[1]) else 0
        return Math.round(a + .2).toInt() + (if (kotlin.math.abs(fark) <= 30) fark else 0)
    }

    /** Hiçbir namazın kılınmadığı üç vakit (Diyanet: doğuştan sonra 40-50 dk, öğleye ~10 dk kala, akşama 40-50 dk kala). */
    fun bugun(ctx: Context, k: Calendar): List<Aralik> { val v = Vakit.gun(ctx, k).v.map { dk(it) }
        return listOf(Aralik("Güneş doğarken", v[1], sabahSonu(ctx, k), "Güneş doğunca başlar, bir mızrak boyu (5 derece) yükselince biter"),
            Aralik("Öğleden önce", v[2] - 10, v[2], "Güneş tepedeyken; öğle vakti girince biter"),
            Aralik("Güneş batarken", v[4] - 45, v[4], "Akşam vakti girince biter; yalnız o günün ikindi farzı kılınabilir")) }
}
