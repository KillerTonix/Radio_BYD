package dev.wheelradio

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/**
 * The app's own folder browser. Car test 0.5.6: BYD answers Android's folder picker with "Multimedia system does
 * not support this operation", so the folder is now picked in the app and saved as a file:// URI.
 */
@RunWith(AndroidJUnit4::class)
class LocalMusicFolderTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun stick() = tmp.newFolder("USB").apply {
        resolve("Armenian").mkdirs()
        resolve("Armenian/02 Song.MP3").writeText("x")
        resolve("Armenian/01 Song.flac").writeText("x")
        resolve("Armenian/cover.jpg").writeText("x")
        resolve("Rock/Live").mkdirs()
        resolve("Rock/Live/track.m4a").writeText("x")
        resolve(".Trashes").mkdirs()
        resolve(".Trashes/deleted.mp3").writeText("x")
        resolve("readme.txt").writeText("x")
    }

    @Test fun lists_visible_subfolders_and_counts_audio_files() {
        val root = stick()
        assertThat(LocalMusic.subfolders(root).map { it.name }).containsExactly("Armenian", "Rock").inOrder()
        assertThat(LocalMusic.audioFilesIn(root.resolve("Armenian"))).isEqualTo(2)
        assertThat(LocalMusic.audioFilesIn(root)).isEqualTo(0)
    }

    @Test fun a_picked_folder_is_walked_through_its_file_uri() {
        val root = stick()
        val songs = LocalMusic.scanFolder(ApplicationProvider.getApplicationContext(), Uri.fromFile(root))
        assertThat(songs.map { it.name }).containsExactly("01 Song", "02 Song", "track").inOrder()
        assertThat(songs.all { it.local && it.url.startsWith("file://") }).isTrue()
        assertThat(songs.first().subtitle).isEqualTo("Folder · Armenian")
    }

    /** Emulator 0.5.7: picking a folder the media scanner had indexed listed each of its songs twice. */
    @Test fun a_song_in_both_the_folder_and_the_media_scanner_is_listed_once() {
        val root = stick()
        val folder = LocalMusic.scanFolder(ApplicationProvider.getApplicationContext(), Uri.fromFile(root))
        val indexed = Station(
            "local:content://media/external/audio/media/7", "Song Two", "content://media/external/audio/media/7",
            subtitle = "USB · Artist", local = true,
        )
        val merged = LocalMusic.merge(folder, listOf(indexed), setOf(root.resolve("Armenian/02 Song.MP3").path))
        assertThat(merged.map { it.name }).containsExactly("01 Song", "track", "Song Two").inOrder()
        // Nothing indexed: every folder song stays.
        assertThat(LocalMusic.merge(folder, emptyList(), emptySet())).hasSize(3)
    }
}
