package com.bizozdenkiz.kilit

import android.content.Context
import android.graphics.Typeface

/**
 * Kur'ân-ı Kerîm'in tamamı (assets/kuran/kuran.tsv):
 * Arapça asıl metin: KFGQPC Hafs (Uthmani) metni, fawazahmed0/quran-api "ara-quranuthmanihaf".
 * Türkçe meal: Diyanet İşleri meali, tanzil.net (fawazahmed0/quran-api "tur-diyanetisleri").
 * Metinlerde hiçbir değişiklik yapılmaz. Mealde birlikte çevrilmiş ardışık ayetler tek satırda (ör. 2-3. ayetler) gösterilir.
 */
object Kuran {
    class Grup(val sure: Int, val bas: Int, val son: Int, val arapca: List<String>, val meal: String) {
        val ayetYazi get() = if (bas == son) "$bas" else "$bas-$son"
        val kaynak get() = "${sureAdi(sure)} Sûresi, " + if (bas == son) "$bas. ayet" else "$bas-$son. ayetler"
        val id get() = "k${sure}_$bas"
    }

    val ADLAR = arrayOf("Fâtiha", "Bakara", "Âl-i İmrân", "Nisâ", "Mâide", "En'âm", "A'râf", "Enfâl", "Tevbe", "Yûnus",
        "Hûd", "Yûsuf", "Ra'd", "İbrâhîm", "Hicr", "Nahl", "İsrâ", "Kehf", "Meryem", "Tâhâ",
        "Enbiyâ", "Hac", "Mü'minûn", "Nûr", "Furkân", "Şuarâ", "Neml", "Kasas", "Ankebût", "Rûm",
        "Lokmân", "Secde", "Ahzâb", "Sebe'", "Fâtır", "Yâsîn", "Sâffât", "Sâd", "Zümer", "Mü'min",
        "Fussilet", "Şûrâ", "Zuhruf", "Duhân", "Câsiye", "Ahkâf", "Muhammed", "Fetih", "Hucurât", "Kâf",
        "Zâriyât", "Tûr", "Necm", "Kamer", "Rahmân", "Vâkıa", "Hadîd", "Mücâdele", "Haşr", "Mümtehine",
        "Saf", "Cuma", "Münâfikûn", "Teğâbün", "Talâk", "Tahrîm", "Mülk", "Kalem", "Hâkka", "Meâric",
        "Nûh", "Cin", "Müzzemmil", "Müddessir", "Kıyâme", "İnsân", "Mürselât", "Nebe'", "Nâziât", "Abese",
        "Tekvîr", "İnfitâr", "Mutaffifîn", "İnşikâk", "Bürûc", "Târık", "A'lâ", "Gâşiye", "Fecr", "Beled",
        "Şems", "Leyl", "Duhâ", "İnşirâh", "Tîn", "Alak", "Kadr", "Beyyine", "Zilzâl", "Âdiyât",
        "Kâria", "Tekâsür", "Asr", "Hümeze", "Fîl", "Kureyş", "Mâûn", "Kevser", "Kâfirûn", "Nasr",
        "Tebbet", "İhlâs", "Felak", "Nâs")

    fun sureAdi(n: Int) = ADLAR.getOrElse(n - 1) { "$n" }

    @Volatile private var veri: Map<Int, List<Grup>>? = null
    @Volatile private var yazi: Typeface? = null

    fun sureler(ctx: Context): Map<Int, List<Grup>> = veri ?: synchronized(this) {
        veri ?: ctx.assets.open("kuran/kuran.tsv").bufferedReader(Charsets.UTF_8).useLines { sat ->
            sat.filter { it.isNotBlank() && !it.startsWith("#") }.map { val a = it.split('\t')
                Grup(a[0].toInt(), a[1].toInt(), a[2].toInt(), a[3].split('|'), a[4]) }.toList() }
            .groupBy { it.sure }.also { veri = it }
    }

    fun ayetSayisi(ctx: Context, sure: Int) = sureler(ctx)[sure]?.lastOrNull()?.son ?: 0

    /** Arapça metin yazı tipi: Amiri Quran (SIL Open Font License). */
    fun arapcaYazi(ctx: Context): Typeface = yazi ?: runCatching { Typeface.createFromAsset(ctx.assets, "kuran/AmiriQuran.ttf") }
        .getOrDefault(Typeface.SERIF).also { yazi = it }

    private fun arapRakam(n: Int) = n.toString().map { '\u0660' + (it - '0') }.joinToString("")

    /** Arapça ayetler, her ayetin sonunda ayet numarası (ayet sonu işareti ۝ ile). */
    fun arapcaMetin(g: Grup) = g.arapca.mapIndexed { i, a -> "$a \u06DD${arapRakam(g.bas + i)}" }.joinToString(" ")

    /** Sure başındaki besmele (Fâtiha'da 1. ayettir, Tevbe'de okunmaz). */
    fun besmele(ctx: Context): String? = sureler(ctx)[1]?.firstOrNull()?.arapca?.firstOrNull()

    /** Kilit ekranı sözü: meal kaynaktaki gibi, değiştirilmeden. */
    fun soz(g: Grup) = Soz(g.id, g.meal, "Kur'ân-ı Kerîm", g.kaynak, "v", true, "Ayet")
}
