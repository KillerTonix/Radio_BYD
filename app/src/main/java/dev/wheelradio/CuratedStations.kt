package dev.wheelradio

import android.content.Context
import java.util.Locale

/**
 * Hand-picked stations per country, shown first and merged with the Radio Browser directory.
 * Files: assets/stations_<code>.json (same format as stations.json). Armenia comes from a list the owner supplied.
 */
object CuratedStations {
    private val cache = HashMap<String, List<Station>>()

    fun forCountry(context: Context, code: String): List<Station> = cache.getOrPut(code.uppercase()) {
        runCatching {
            context.assets.open("stations_${code.lowercase()}.json").bufferedReader().use {
                Station.listFromJson(it.readText())
            }
        }.getOrDefault(emptyList())
    }

    /** Country codes (upper case) that have a curated list. */
    fun countryCodes(context: Context): List<String> =
        context.assets.list("").orEmpty()
            .filter { it.startsWith("stations_") && it.endsWith(".json") }
            .map { it.removePrefix("stations_").removeSuffix(".json").uppercase() }

    /**
     * The country grid without the directory (no internet): only countries with a curated list,
     * which play offline-ready lists of the app's own stations.
     */
    fun countries(context: Context, home: String): List<Country> {
        val all = countryCodes(context).mapNotNull { code ->
            val count = forCountry(context, code).size
            if (count == 0) null
            else Country(code, Locale("", code).getDisplayCountry(Locale.ENGLISH).ifBlank { code }, count)
        }
        return RadioBrowser.sortCountries(all, home)
    }

    /** Every station shipped with the app: the default list (stations.json) and each country's curated list. */
    fun all(context: Context): List<Station> {
        val curated = countryCodes(context).flatMap { forCountry(context, it) }
        val bundled = runCatching {
            context.assets.open("stations.json").bufferedReader().use { Station.listFromJson(it.readText()) }
        }.getOrDefault(emptyList())
        return curated + bundled
    }

    /** Curated stations first, then directory stations that aren't already in the curated list. */
    fun merge(curated: List<Station>, directory: List<Station>): List<Station> {
        if (curated.isEmpty()) return directory
        val urls = curated.map { normUrl(it.url) }.toHashSet()
        val names = curated.map { normName(it.name) }.toHashSet()
        return curated + directory.filter { normUrl(it.url) !in urls && normName(it.name) !in names }
    }

    private fun normUrl(u: String) = u.lowercase()
        .substringAfter("://").substringBefore('?').removeSuffix("/").removeSuffix(";stream.mp3").removeSuffix("/")

    private fun normName(n: String) = n.lowercase().filter { it.isLetterOrDigit() }
        .removePrefix("radio").removePrefix("ռադիո").removePrefix("радио")
}
