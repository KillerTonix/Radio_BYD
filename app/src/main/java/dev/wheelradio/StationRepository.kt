package dev.wheelradio

import android.content.Context

/** Persistent app data: favorites, the current play queue, the chosen music folder. */
class StationRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("radio", Context.MODE_PRIVATE)

    /** Bundled starter stations, used until the user picks something. */
    fun defaults(): List<Station> {
        val json = context.assets.open("stations.json").bufferedReader().use { it.readText() }
        return Station.listFromJson(json)
    }

    var favorites: List<Station>
        get() = Station.listFromJson(prefs.getString("favorites", null))
        set(value) = prefs.edit().putString("favorites", Station.listToJson(value)).apply()

    /** The list that next / previous (and the wheel buttons) step through. */
    var queue: List<Station>
        get() = Station.listFromJson(prefs.getString("queue", null)).ifEmpty { defaults() }
        set(value) = prefs.edit().putString("queue", Station.listToJson(value)).apply()

    var lastIndex: Int
        get() = prefs.getInt("last_index", 0)
        set(value) = prefs.edit().putInt("last_index", value).apply()

    var shuffle: Boolean
        get() = prefs.getBoolean("shuffle", false)
        set(value) = prefs.edit().putBoolean("shuffle", value).apply()

    /** The tab that was open last (AppTab name), so the app reopens where the driver left it. */
    var lastTab: String?
        get() = prefs.getString("last_tab", null)
        set(value) = prefs.edit().putString("last_tab", value).apply()

    /**
     * Where a local / USB song was when it was last saved, so it carries on from there after a restart.
     * Radio streams are live and never resume.
     */
    fun savePosition(station: Station?, positionMs: Long) {
        val edit = prefs.edit()
        if (station?.local == true && positionMs > 0) edit.putString("position_id", station.id).putLong("position_ms", positionMs)
        else edit.remove("position_id").remove("position_ms")
        edit.apply()
    }

    /** The saved position of [station], or null when it has none (another song, a radio station, or 0:00). */
    fun resumePosition(station: Station?): Long? {
        if (station?.local != true || prefs.getString("position_id", null) != station.id) return null
        return prefs.getLong("position_ms", 0).takeIf { it > 0 }
    }

    var musicFolder: String?
        get() = prefs.getString("music_folder", null)
        set(value) = prefs.edit().putString("music_folder", value).apply()
}
