package com.shilapi.xcertplay

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 出厂默认必须与实车调校一致，避免首装后重新逐项设置。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN")
class GalaxyBundledDefaultsTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun vehicleDefaultsFollowBundledTuning() {
        val main = GalaxyConfigurationFields.defaults(app).getValue("xcertplay_airplay")
        assertEquals(60, main["display_fps"])
        assertEquals(80, main["display_scale_percent"])
        assertEquals(true, main["hevc_enabled"])
        assertEquals(true, main["hevc_software_decoder"])
        assertEquals(true, main["adapt_pip_resolution"])
        assertEquals(false, main["audio_focus_enabled"])
        assertEquals("l7", GalaxyConfigurationFields.defaults(app).getValue("l7_audio_templates")["model"])
    }

    @Test fun quickTemplatesStillApplyTheirOwnModel() {
        val l6 = GalaxyConfigurationFields.factory(app, "l6").preferences.getValue("l7_audio_templates")
        assertEquals("l6", l6["mode_l6"])
        val custom = GalaxyConfigurationFields.factory(app, "custom").preferences.getValue("l7_audio_templates")
        assertEquals("custom", custom["mode"])
    }

    @Test fun firstRunSeedsPreferencesOutsideTheProfile() {
        GalaxyConfigurationFields.seedFirstRun(app)
        assertEquals(true, app.getSharedPreferences("diplay", 0).getBoolean("auto_connect", false))
        assertEquals(false, app.getSharedPreferences("l7_floating_navigation", 0).getBoolean("in_app", true))
        assertEquals(false, app.getSharedPreferences("l7_floating_navigation", 0).getBoolean("desktop", true))
        assertEquals(true, app.getSharedPreferences("xcertplay_airplay", 0).getBoolean("auto_start_on_boot", false))
    }

    @Test fun firstRunKeepsUserChoiceAlreadyStored() {
        app.getSharedPreferences("diplay", 0).edit().putBoolean("auto_connect", false).commit()
        GalaxyConfigurationFields.seedFirstRun(app)
        assertEquals(false, app.getSharedPreferences("diplay", 0).getBoolean("auto_connect", true))
    }
}
