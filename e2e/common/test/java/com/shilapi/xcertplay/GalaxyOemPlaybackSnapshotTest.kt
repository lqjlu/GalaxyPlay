package com.shilapi.xcertplay

import android.app.PendingIntent
import android.net.Uri
import com.shilapi.xcertplay.media.CarPlayNowPlaying
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 30])
class GalaxyOemPlaybackSnapshotTest {
    class Getters {
        fun getTitle(): String? = null
        fun getDuration(): Long = 0
        fun getPlaybackStatus(): Int = 0
        fun getAppIcon(): String? = null
        fun getPackageName(): String? = null
        fun getLaunchIntent(): PendingIntent? = null
        fun getPlayerIntent(): PendingIntent? = null
        fun getArtwork(): Uri? = null
        fun getUuid(): String? = null
        fun getVip(): Int = -1
        fun getPlayingMediaListType(): Int = 0
        fun getCurrentLyricSentence(): String? = null
        fun getLyricContent(): String? = null
        fun getLyric(): Uri? = null
        fun isSupportCollect(): Boolean = true
        fun isSupportDownload(): Boolean = true
        fun isSupportLoopModeSwitch(): Boolean = true
        fun isSupportVrCtrlPlayStatus(): Boolean = true
    }
    private val app = RuntimeEnvironment.getApplication()
    private var active = true
    private var cover = Uri.parse("content://synthetic/current")
    private val value = CarPlayNowPlaying(title = "synthetic", durationMillis = 180123, playing = true, playbackKnown = true)
    private fun snapshot(control: Boolean = true, songTitle: String? = "synthetic song") = GalaxyOemPlaybackSnapshot(app, value, songTitle, 6, "track-one",
        { active }, { cover }, control)
    private fun get(snapshot: GalaxyOemPlaybackSnapshot, name: String) = snapshot.invoke(null, Getters::class.java.getMethod(name), null)

    @Test fun cardHasOwnIconAndImmutableReturnIntentAndOriginalMilliseconds() {
        app.applicationInfo.icon = 123
        val snapshot = snapshot()
        assertEquals("android.resource://${app.packageName}/123", get(snapshot, "getAppIcon"))
        assertEquals(app.packageName, get(snapshot, "getPackageName"))
        val intent = get(snapshot, "getLaunchIntent") as PendingIntent
        val player = get(snapshot, "getPlayerIntent") as PendingIntent
        assertNotEquals(intent, player)
        assertNull(shadowOf(intent).savedIntent.action)
        assertEquals(GalaxyMediaEntry.PLAYER_ACTION, shadowOf(player).savedIntent.action)
        // 小窗放大直连投屏窗口，不再经设置页中转。
        assertEquals(CarPlayHostActivity::class.java.name, shadowOf(player).savedIntent.component?.className)
        assertNull(shadowOf(player).savedIntent.getStringExtra("page"))
        assertTrue(shadowOf(player).flags and PendingIntent.FLAG_IMMUTABLE != 0)
        assertEquals(GalaxySettingsActivity::class.java.name, shadowOf(intent).savedIntent.component?.className)
        assertEquals("home", shadowOf(intent).savedIntent.getStringExtra("page"))
        assertTrue(shadowOf(intent).flags and PendingIntent.FLAG_IMMUTABLE != 0)
        assertEquals(180123L, get(snapshot, "getDuration"))
        assertEquals(1, get(snapshot, "getPlaybackStatus"))
        assertEquals(cover, get(snapshot, "getArtwork"))
    }
    @Test fun unprovidedPhoneCapabilitiesNeverInheritOemSubscriptionOrPlaylistDefaults() {
        val snapshot = snapshot(false)
        for (name in listOf("isSupportCollect", "isSupportDownload", "isSupportLoopModeSwitch", "isSupportVrCtrlPlayStatus"))
            assertEquals(false, get(snapshot, name))
        assertEquals(0, get(snapshot, "getVip"))
        assertEquals(-1, get(snapshot, "getPlayingMediaListType"))
        assertEquals("track-one", get(snapshot, "getUuid"))
        assertEquals(true, get(snapshot(), "isSupportVrCtrlPlayStatus"))
    }
    @Test fun invalidatedSnapshotCannotExposeArtworkOrReturnIntentOrControlCapabilities() {
        val snapshot = snapshot(); active = false
        for (name in listOf("getTitle", "getArtwork", "getLaunchIntent", "getPlayerIntent", "getAppIcon")) assertNull(get(snapshot, name))
        assertEquals(0L, get(snapshot, "getDuration"))
        assertEquals(false, get(snapshot, "isSupportVrCtrlPlayStatus"))
    }
    @Test fun titleShowsRememberedSongNameAndLyricSentenceCarriesCurrentText() {
        val snapshot = snapshot(songTitle = "歌名")
        assertEquals("歌名", get(snapshot, "getTitle"))
        assertEquals("synthetic", get(snapshot, "getCurrentLyricSentence"))
        assertEquals("synthetic", get(snapshot, "getLyricContent"))
        assertNull(get(snapshot, "getLyric"))
        // 未记忆歌名时标题位回退到当前 title，不落空。
        assertEquals("synthetic", get(snapshot(songTitle = null), "getTitle"))
    }
}
