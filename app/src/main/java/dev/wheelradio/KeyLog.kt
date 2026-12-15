package dev.wheelradio

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-app diagnostics: every key / wheel event from every route is logged here and shown on screen,
 * so we can see in the car which route BYD actually uses for each button.
 * Also mirrored to logcat with tag "WheelRadio".
 */
object KeyLog {
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val _entries = MutableStateFlow<List<String>>(emptyList())
    val entries: StateFlow<List<String>> = _entries

    fun add(source: String, message: String) {
        val line = "${fmt.format(Date())}  [$source] $message"
        Log.i("WheelRadio", line)
        _entries.value = (listOf(line) + _entries.value).take(400) // room for a Bluetooth diagnostics dump
    }

    /** What the log screen shows. Car test 0.5.6: wheel presses were lost among cover and diagnostics lines. */
    enum class Filter { ALL, KEYS, BLUETOOTH }

    /** Routes a wheel / media key takes, and the widget's buttons. */
    private val keyTags = setOf("Activity", "Session", "BYD", "BT session", "Widget")
    private val bluetoothTags = setOf("BT", "BT session", "Diag")
    private val tagPattern = Regex("""^\S+\s+\[([^\]]+)\]""")
    private val coverPattern = Regex("""\[BT] (cover for |no cover online|couldn't load cover)""")

    internal fun tagOf(line: String): String? = tagPattern.find(line)?.groupValues?.get(1)

    /** Online cover lookups; hidden unless asked for, they made up half of a car test's log. */
    internal fun isCoverLine(line: String) = coverPattern.containsMatchIn(line)

    fun shows(line: String, filter: Filter, covers: Boolean): Boolean {
        if (!covers && isCoverLine(line)) return false
        val tag = tagOf(line)
        return when (filter) {
            Filter.ALL -> true
            // Also what a press did: Bluetooth's "wheel NEXT -> Bluetooth" and the radio's station switch.
            Filter.KEYS -> tag in keyTags || "[BT] wheel " in line || "[Player] seekTo" in line
            Filter.BLUETOOTH -> tag in bluetoothTags
        }
    }
}
