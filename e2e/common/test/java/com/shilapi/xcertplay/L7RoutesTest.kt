package com.shilapi.xcertplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class L7RoutesTest {
    @Test fun everyTopLevelEntryIsItsOwnLandingPage() {
        listOf("settings", "settings-vehicle", "settings-connection", "settings-general", "settings-other").forEach {
            assertEquals("settings", L7Routes.navigation(it))
            assertEquals("home", L7Routes.back(it))
            assertTrue(L7Routes.topLevel(it))
            assertEquals(it, L7Routes.normalize(it))
        }
    }

    @Test fun railSelectsTheOwningTopLevelEntry() {
        assertEquals("preferences", L7Routes.navigationItem("settings-vehicle"))
        listOf("settings-connection", "settings-connection-wireless", "settings-connection-usb", "settings-auth").forEach {
            assertEquals("connection", L7Routes.navigationItem(it))
        }
        listOf("settings-general", "settings-display", "settings-audio").forEach {
            assertEquals("app-settings", L7Routes.navigationItem(it))
        }
        listOf("settings-other", "settings-permissions", "settings-logs", "settings-about", "settings-debug").forEach {
            assertEquals("other", L7Routes.navigationItem(it))
        }
        assertEquals("home", L7Routes.navigationItem("home"))
    }

    @Test fun otherCategoryChildrenReturnToTheOtherCategory() {
        listOf("settings-permissions", "settings-logs", "settings-about", "settings-debug").forEach {
            assertEquals("settings-other", L7Routes.back(it))
        }
    }

    @Test fun applicationChildrenReturnToApplicationSettings() {
        listOf("settings-display", "settings-audio").forEach { assertEquals("settings-general", L7Routes.back(it)) }
        assertEquals("settings-connection", L7Routes.back("settings-auth"))
    }

    @Test fun wirelessAndUsbHaveSeparateGuidesUnderConnectionSettings() {
        listOf("settings-connection-wireless", "settings-connection-usb").forEach {
            assertEquals(it, L7Routes.normalize(it))
            assertEquals("settings", L7Routes.navigation(it))
            assertEquals("settings-connection", L7Routes.back(it))
            assertEquals(it, L7Routes.destination("home", "settings", it))
        }
    }

    @Test fun legacyEntriesOpenSettingsChildrenAndUnknownDestinationsAreRejected() {
        assertEquals("settings-connection", L7Routes.normalize("connection"))
        assertEquals("settings-about", L7Routes.normalize("about"))
        assertEquals("settings-vehicle", L7Routes.normalize("preferences"))
        assertEquals("settings-general", L7Routes.normalize("app-settings"))
        assertEquals("settings-other", L7Routes.normalize("other"))
        listOf("connection", "about", "preferences", "app-settings", "other").forEach {
            assertEquals("settings", L7Routes.navigation(it))
        }
        assertEquals("home", L7Routes.normalize("settings-missing"))
    }

    @Test fun oldDiagnosticsAndRestoredPageResolveToSettingsDebug() {
        assertEquals("settings-debug", L7Routes.normalize("settings-diagnostics"))
        assertEquals("settings-debug", L7Routes.normalize("diagnostics"))
        assertEquals("settings", L7Routes.navigation("settings-debug"))
        assertEquals("settings-other", L7Routes.back("settings-debug"))
        assertEquals("settings-debug", L7Routes.destination("home", "settings", "settings-diagnostics"))
        listOf("settings-debug-results", "settings-debug-history", "settings-debug-steering", "settings-debug-voice", "settings-debug-codec", "settings-debug-media", "settings-debug-navigation", "settings-debug-performance").forEach {
            assertEquals("settings-debug", L7Routes.back(it))
            assertEquals("settings", L7Routes.navigation(it))
        }
    }

    @Test fun logsAreAnIndependentSettingsCategoryAndOldLogRoutesRemainReachable() {
        assertEquals("settings-logs", L7Routes.normalize("settings-debug-logs"))
        assertEquals("settings-logs", L7Routes.normalize("settings-logs"))
        assertEquals("settings-other", L7Routes.back("settings-logs"))
        assertEquals("settings-other", L7Routes.back("settings-debug-logs"))
        assertFalse(L7Routes.isDebug("settings-logs"))
        assertFalse(L7Routes.isDebug("settings-debug-logs"))
    }

    @Test fun tappingSettingsInsideItsChildReturnsToCategoriesAndOutsideRestoresChild() {
        assertEquals("settings", L7Routes.destination("settings-display", "settings", "settings-display"))
        assertEquals("settings-audio", L7Routes.destination("home", "settings", "settings-audio"))
        assertEquals("settings", L7Routes.destination("home", "settings", "missing"))
        assertEquals("settings-vehicle", L7Routes.destination("home", "preferences", "settings-display"))
        assertEquals("settings-other", L7Routes.destination("home", "other", "settings-display"))
    }
}
