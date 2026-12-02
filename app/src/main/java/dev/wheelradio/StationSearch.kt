package dev.wheelradio

import java.text.Normalizer

/**
 * Forgiving station search. Radio Browser only finds a name that contains the query as one exact
 * piece ("europa plus" works, "plus europa", "europaplus" and "avtoradio" for "Авторадио" don't),
 * so we ask it for one word and match the rest here:
 * - every query word must appear, in any order, in the name or the subtitle (country, tags);
 * - case, spaces, punctuation and accents are ignored, and "europaplus" matches "Europa Plus";
 * - Armenian and Cyrillic are compared as Latin ("avtoradio" finds "Ավտոռադիո" and "Авторадио");
 * - double letters and a few spelling variants are folded ("jazz" finds "Ռադիո Ջազ", "maximum" finds "Максимум").
 */
object StationSearch {
    /** Ranked results shown at most. */
    const val MAX_RESULTS = 100

    /** A word longer than this + 1 is also looked up by its first [PREFIX_LENGTH] letters. */
    private const val PREFIX_LENGTH = 5

    /** Ranks [local] (curated, bundled, favorites) and [directory] stations for [query]; non-matches are dropped. */
    fun rank(local: List<Station>, directory: List<Station>, query: String): List<Station> {
        val words = words(query)
        if (words.isEmpty()) return emptyList()
        // The app's own stations and favorites get a small bonus and come first at equal score;
        // the directory keeps its popularity order.
        val own = local.map { it.id }.toHashSet()
        return CuratedStations.merge(local.distinctBy { it.id }, directory)
            .map { it to score(it, words) }
            .filter { it.second > 0 }
            .map { (s, score) -> s to if (s.id in own) score + 1 else score }
            .sortedByDescending { it.second } // stable: ties keep the order above
            .take(MAX_RESULTS)
            .map { it.first }
    }

    /**
     * What to ask Radio Browser for (each one a name search, run in parallel): the longest word, and for a
     * long word also its first letters, so "europaplus" still brings "Europa Plus" for [rank] to match.
     */
    fun directoryTerms(query: String): List<String> {
        val term = directoryTerm(query) ?: return emptyList()
        return if (term.length > PREFIX_LENGTH + 1) listOf(term, term.take(PREFIX_LENGTH)) else listOf(term)
    }

    /** The word sent to Radio Browser: the longest one in the query, in the user's own script. */
    fun directoryTerm(query: String): String? =
        query.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 }.maxByOrNull { it.length }
            ?: query.trim().takeIf { it.length >= 2 }

    /** 0 = no match. Higher is better: the whole name, all words in the name, name starts with the query, words start name words. */
    fun score(station: Station, words: List<String>): Int {
        val name = fold(station.name)
        val nameCompact = name.replace(" ", "")
        val subtitle = fold(station.subtitle)
        val inName = words.map { name.contains(it) || nameCompact.contains(it) }
        if (words.indices.any { !inName[it] && !subtitle.contains(words[it]) }) return 0
        var score = 1
        if (inName.all { it }) score += 4
        val queryCompact = words.joinToString("")
        if (name.startsWith(words.first()) || nameCompact.startsWith(queryCompact)) score += 2
        if (nameCompact == queryCompact) score += 2 // the whole name, spelled any way
        // A query word may run across name words: "europaplus" starts a word in "Europa Plus (128 kbps)".
        val fromEachWord = name.split(' ').indices.map { i -> name.split(' ').drop(i).joinToString("") }
        if (words.all { w -> fromEachWord.any { it.startsWith(w) } }) score += 1
        return score
    }

    fun words(query: String): List<String> = fold(query).split(' ').filter { it.isNotEmpty() }

    /** Lower-case Latin letters and digits, words separated by one space. */
    fun fold(text: String): String {
        val lower = text.lowercase()
            .replace("ու", "u").replace("և", "ev") // Armenian digraph and ligature
        val latin = StringBuilder()
        for (ch in lower) latin.append(translit[ch] ?: ch.toString())
        val plain = Normalizer.normalize(latin, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        val spelled = plain
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .replace("dzh", "j").replace("ph", "f").replace("kh", "h").replace("x", "ks")
            .replace("w", "v").replace("eu", "ev")
        // Fold double letters ("jazz" = "jaz"), but never digits ("100" stays "100").
        return spelled.replace(Regex("(\\p{L})\\1+"), "$1").trim().replace(Regex(" +"), " ")
    }

    private val translit: Map<Char, String> = buildMap {
        val cyrillic = "а a б b в v г g д d е e ё e ж zh з z и i й y к k л l м m н n о o п p р r с s т t у u " +
            "ф f х kh ц ts ч ch ш sh щ sch ъ _ ы y ь _ э e ю u я ya і i ї yi є ye ґ g" // ю = u: "плюс" finds "Plus"
        val armenian = "ա a բ b գ g դ d ե e զ z է e ը y թ t ժ zh ի i լ l խ kh ծ ts կ k հ h ձ dz ղ gh ճ ch " +
            "մ m յ y ն n շ sh ո o չ ch պ p ջ j ռ r ս s վ v տ t ր r ց ts ւ v փ p ք k օ o ֆ f"
        for (table in listOf(cyrillic, armenian)) {
            table.split(' ').chunked(2).forEach { (c, l) -> put(c.single(), if (l == "_") "" else l) }
        }
    }
}
