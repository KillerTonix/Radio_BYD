package dev.wheelradio

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Radio tab with a fake directory instead of Radio Browser: the country grid, a country's list, the offline
 * grid and search. Hermetic: nothing here touches the network, and virtual time runs the 450 ms search delay.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AppModelDirectoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A directory that answers from fixed lists, or fails like a car without internet. */
    private class FakeDirectory : StationDirectory {
        var online = true
        var countries = listOf(Country("DE", "Germany", 5620), Country("AM", "Armenia", 12))
        val byCountry = HashMap<String, List<Station>>()
        val stations = listOf(
            station("rb:ep1", "Europa Plus"),
            station("rb:ep2", "Europa Plus Yerevan"),
            station("rb:av1", "Avtoradio Moscow"),
            station("rb:jz1", "Jazz FM"),
        )
        val searched = ArrayList<String>()

        private fun check() { if (!online) throw java.io.IOException("no internet") }
        override fun countries(home: String): List<Country> { check(); return RadioBrowser.sortCountries(countries, home) }
        override fun stationsByCountry(code: String): List<Station> { check(); return byCountry[code].orEmpty() }
        override fun search(name: String): List<Station> {
            check()
            searched += name
            return stations.filter { it.name.contains(name, ignoreCase = true) }
        }
    }

    private fun TestScope.model(directory: StationDirectory) =
        AppModel(context, this, directory, StandardTestDispatcher(testScheduler))

    @Before fun fresh() { context.getSharedPreferences("radio", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun grid_adds_the_apps_own_stations_to_the_directory_count() = runTest {
        val m = model(FakeDirectory())
        m.loadCountries()
        advanceUntilIdle()
        assertThat(m.countriesOffline).isFalse()
        assertThat(m.countries.first().code).isEqualTo("AM") // home country first
        val armenia = m.countries.first { it.code == "AM" }
        assertThat(armenia.stationCount).isEqualTo(12 + CuratedStations.forCountry(context, "AM").size)
    }

    /** QA bug "Country tile station count changes after opening the country". */
    @Test fun opening_a_country_keeps_its_tile_count_and_marks_a_capped_list() = runTest {
        val dir = FakeDirectory()
        // 300 asked for, fewer arrive: Radio Browser repeats names, and those are dropped (288 in the emulator run).
        dir.byCountry["DE"] = (1..288).map { station("rb:de$it", "German $it") }
        dir.byCountry["AM"] = listOf(station("rb:am1", "Yerevan Directory FM"))
        val m = model(dir)
        m.loadCountries()
        advanceUntilIdle()
        val before = m.countries.associate { it.code to it.stationCount }

        val germany = m.countries.first { it.code == "DE" }
        m.showCountry(germany)
        advanceUntilIdle()
        assertThat(m.countryStations).hasSize(288)
        assertThat(m.countryCapped).isTrue() // 5620 in the directory: the header says "the 288 most listened"

        val armenia = m.countries.first { it.code == "AM" }
        m.showCountry(armenia)
        advanceUntilIdle()
        assertThat(m.countryStations.first().id).isEqualTo(CuratedStations.forCountry(context, "AM").first().id)
        assertThat(m.countryStations.map { it.id }).contains("rb:am1")
        assertThat(m.countryCapped).isFalse()

        m.openCountry = null
        assertThat(m.countries.associate { it.code to it.stationCount }).isEqualTo(before)
    }

    @Test fun without_internet_the_grid_offers_the_apps_own_countries_until_the_network_is_back() = runTest {
        val dir = FakeDirectory().apply { online = false }
        val m = model(dir)
        m.loadCountries()
        advanceUntilIdle()
        assertThat(m.countriesOffline).isTrue()
        assertThat(m.countries.map { it.code }).contains("AM")
        assertThat(m.countries.map { it.code }).doesNotContain("DE")

        m.showCountry(m.countries.first { it.code == "AM" }) // the curated list still opens
        advanceUntilIdle()
        assertThat(m.countryError).isNull()
        assertThat(m.countryStations).hasSize(CuratedStations.forCountry(context, "AM").size)

        dir.online = true
        m.onNetworkBack()
        advanceUntilIdle()
        assertThat(m.countriesOffline).isFalse()
        assertThat(m.countries.map { it.code }).containsAtLeast("AM", "DE")
    }

    @Test fun search_matches_words_in_any_order_from_the_directory() = runTest {
        val dir = FakeDirectory()
        val m = model(dir)
        m.updateQuery("plus europa")
        advanceUntilIdle()
        assertThat(m.searching).isFalse()
        assertThat(dir.searched).contains("europa") // the longest word goes to the directory
        val names = m.searchResults.map { it.name }
        // The app's own Armenian Europa Plus comes first and replaces the directory's station of the same name.
        assertThat(names.first()).isEqualTo("Ռադիո EuropaPlus")
        assertThat(names).contains("Europa Plus Yerevan")
        assertThat(names).doesNotContain("Europa Plus")
        assertThat(names).doesNotContain("Jazz FM")
    }

    @Test fun search_finds_the_apps_own_stations_without_internet() = runTest {
        val m = model(FakeDirectory().apply { online = false })
        m.updateQuery("avtoradio")
        advanceUntilIdle()
        assertThat(m.searching).isFalse()
        assertThat(m.searchResults.map { it.name }).contains("Ավտոռադիո")
    }

    @Test fun a_newer_query_replaces_the_older_ones_results() = runTest {
        val m = model(FakeDirectory())
        m.updateQuery("europa")
        m.updateQuery("jazz fm") // typed before the first search ran
        advanceUntilIdle()
        assertThat(m.searchResults.map { it.name }).contains("Jazz FM")
        assertThat(m.searchResults.map { it.name }).containsNoneOf("Europa Plus Yerevan", "Ռադիո EuropaPlus")
    }

    private companion object {
        fun station(id: String, name: String) = Station(id, name, "http://127.0.0.1/$id.mp3")
    }
}
