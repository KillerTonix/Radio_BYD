package dev.wheelradio

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/** Word search over station names. No network: the directory is a fake fetch function. */
@RunWith(AndroidJUnit4::class)
class StationSearchTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun st(id: String, name: String, subtitle: String = "") = Station(id, name, "http://example.test/$id", subtitle = subtitle)

    private fun names(local: List<Station>, query: String, directory: List<Station> = emptyList()) =
        StationSearch.rank(local, directory, query).map { it.name }

    private val europaPlus = st("rb:ep", "Europa Plus", "Russia · pop")
    private val europaFm = st("rb:efm", "Europa FM", "Spain · pop")
    private val avtoradioRu = st("rb:ar", "Авторадио", "Russia · pop")
    private val maximum = st("rb:mx", "Радио Максимум", "Russia · rock")
    private val radioJazzAm = st("am:16", "Ռադիո Ջազ", "Armenia")
    private val record = st("rb:rr", "Radio Record Trancehouse", "Russia · trance")

    // ---- the cases Radio Browser's own name search misses ----

    @Test fun words_match_in_any_order() {
        assertThat(names(listOf(europaPlus, europaFm), "plus europa")).containsExactly("Europa Plus")
    }

    @Test fun missing_spaces_and_case_are_ignored() {
        assertThat(names(listOf(europaPlus, europaFm), "EUROPAPLUS")).containsExactly("Europa Plus")
        assertThat(names(listOf(europaPlus), "europa-plus!")).containsExactly("Europa Plus")
    }

    @Test fun part_of_a_word_is_enough() {
        assertThat(names(listOf(record, europaPlus), "rec")).containsExactly("Radio Record Trancehouse")
        assertThat(names(listOf(record), "trance rec")).containsExactly("Radio Record Trancehouse")
    }

    @Test fun latin_finds_cyrillic_and_armenian_names() {
        assertThat(names(listOf(avtoradioRu, maximum), "avtoradio")).containsExactly("Авторадио")
        assertThat(names(listOf(avtoradioRu, maximum), "maximum")).containsExactly("Радио Максимум")
        assertThat(names(listOf(radioJazzAm, europaPlus), "radio jazz")).containsExactly("Ռադիո Ջազ")
    }

    @Test fun cyrillic_finds_latin_names() {
        assertThat(names(listOf(europaPlus, europaFm), "европа плюс")).containsExactly("Europa Plus")
    }

    @Test fun country_and_tags_count_as_words() {
        assertThat(names(listOf(radioJazzAm, europaPlus, record), "jazz armenia")).containsExactly("Ռադիո Ջազ")
    }

    @Test fun unrelated_words_do_not_match() {
        assertThat(names(listOf(europaPlus, europaFm, record), "europa moscow")).isEmpty()
        assertThat(names(listOf(europaPlus), "   ")).isEmpty()
    }

    // ---- folding ----

    @Test fun fold_makes_latin_words_and_keeps_digits() {
        assertThat(StationSearch.fold("Ավտոռադիո")).isEqualTo("avtoradio")
        assertThat(StationSearch.fold("Ուրախ")).isEqualTo("urah")
        assertThat(StationSearch.fold("Radio 100,1 FM")).isEqualTo("radio 100 1 fm")
        assertThat(StationSearch.fold("Café  Jazz")).isEqualTo("cafe jaz")
        assertThat(StationSearch.fold("Джаз")).isEqualTo("jaz")
    }

    // ---- ranking ----

    @Test fun name_matches_rank_above_tag_matches_and_name_starts_first() {
        val tagOnly = st("rb:t", "Smooth FM", "Spain · europa")
        val inside = st("rb:i", "Hits of Europa", "UK")
        val directory = listOf(tagOnly, inside, europaFm)
        assertThat(names(emptyList(), "europa", directory)).containsExactly("Europa FM", "Hits of Europa", "Smooth FM").inOrder()
    }

    @Test fun local_stations_come_first_at_equal_score_and_duplicates_are_dropped() {
        val dirJazz = Station("rb:dj", "Radio Jazz", "https://de.auroramedia.am/jazz.mp3")
        val curated = Station("am:16", "Ռադիո Ջազ", "https://de.auroramedia.am/jazz.mp3", subtitle = "Armenia")
        val result = StationSearch.rank(listOf(curated, curated), listOf(dirJazz), "radio jazz")
        assertThat(result.map { it.id }).containsExactly("am:16")
    }

    @Test fun own_station_beats_a_directory_station_with_a_slightly_better_name_match() {
        // Real case: the curated "Ռադիո EuropaPlus" replaces the directory's "Europa Plus" (same stream).
        val curated = st("am:ep", "Ռադիո EuropaPlus", "Armenia")
        val directory = listOf(st("rb:128", "Europa Plus (128 kbps)", "Russia"), st("rb:kg", "Europa Plus Kyrgyzstan"))
        assertThat(names(listOf(curated), "plus europa", directory).first()).isEqualTo("Ռադիո EuropaPlus")
    }

    // ---- directory requests ----

    @Test fun directory_is_asked_for_the_longest_word_in_the_users_script() {
        assertThat(StationSearch.directoryTerm("plus europa")).isEqualTo("europa")
        assertThat(StationSearch.directoryTerm("радио максимум")).isEqualTo("максимум")
        assertThat(StationSearch.directoryTerm("a")).isNull()
    }

    @Test fun a_long_word_is_also_asked_for_by_its_start() {
        // Real case: "europaplus" alone brings only "EuropaPplus …"; "europ" brings "Europa Plus".
        assertThat(StationSearch.directoryTerms("europaplus")).containsExactly("europaplus", "europ").inOrder()
        assertThat(StationSearch.directoryTerms("radio record")).containsExactly("record")
        assertThat(StationSearch.directoryTerms("x")).isEmpty()
        val prefixResults = listOf(europaFm, europaPlus)
        assertThat(names(emptyList(), "europaplus", prefixResults)).containsExactly("Europa Plus")
        // The directory's typo "EuropaPplus" doesn't outrank the real name.
        val typo = st("rb:pp", "EuropaPplus Party")
        assertThat(names(emptyList(), "europaplus", listOf(typo, europaPlus))).containsExactly("Europa Plus", "EuropaPplus Party").inOrder()
    }

    // ---- the app's own stations (real assets) ----

    @Test fun curated_armenian_stations_are_found_offline() {
        val local = CuratedStations.all(context)
        assertThat(local.map { it.id }).contains("am:01")
        assertThat(local.map { it.name }).contains("SomaFM Groove Salad") // the bundled default list too
        assertThat(names(local, "avtoradio")).contains("Ավտոռադիո")
        assertThat(names(local, "Ավտո")).contains("Ավտոռադիո")
        assertThat(names(local, "Arm").size).isAtLeast(40) // every curated station has subtitle "Armenia"
    }
}
