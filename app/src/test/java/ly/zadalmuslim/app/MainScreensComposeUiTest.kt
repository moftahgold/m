package ly.zadalmuslim.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ly.zadalmuslim.app.model.MushafEdition
import ly.zadalmuslim.app.model.MushafImageSources
import ly.zadalmuslim.app.model.NusukCatalog
import ly.zadalmuslim.app.model.PrayerKey
import ly.zadalmuslim.app.model.PrayerUiItem
import ly.zadalmuslim.app.ui.screens.MushafScreen
import ly.zadalmuslim.app.ui.screens.PrayerScreen
import ly.zadalmuslim.app.ui.screens.SettingsScreen
import ly.zadalmuslim.app.ui.theme.NusukTheme
import ly.zadalmuslim.app.viewmodel.NusukUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainScreensComposeUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleState(): NusukUiState = NusukUiState(
        prayerItems = listOf(
            PrayerUiItem(PrayerKey.FAJR, "05:10", "5:10 ص", "مضى", isNext = false, isPassed = true),
            PrayerUiItem(PrayerKey.DHUHR, "12:15", "12:15 م", "بعد 1 س", isNext = true, isPassed = false),
            PrayerUiItem(PrayerKey.ASR, "15:30", "3:30 م", "لاحقًا", isNext = false, isPassed = false),
            PrayerUiItem(PrayerKey.MAGHRIB, "18:00", "6:00 م", "لاحقًا", isNext = false, isPassed = false),
            PrayerUiItem(PrayerKey.ISHA, "19:20", "7:20 م", "لاحقًا", isNext = false, isPassed = false)
        ),
        nextPrayerNameAr = "الظهر",
        nextPrayerRemaining = "01:00:00",
        muezzinCatalog = NusukCatalog.muezzins
    )

    @Test
    fun prayerScreen_rendersAndRespondsToRefresh() {
        var refreshed = false
        composeTestRule.setContent {
            NusukTheme {
                PrayerScreen(
                    state = sampleState(),
                    onSelectCity = {},
                    onSearchLocationQuery = {},
                    onSelectCustomLocation = { _, _, _ -> },
                    onRequestGps = {},
                    onToggleTimeFormat = {},
                    onRefresh = { refreshed = true },
                    onToggleAdhanPreview = {},
                    onToggleMuezzinPreview = {},
                    onStopAdhanPreview = {},
                    onSelectMuezzin = {},
                    onTogglePrayerAdhan = { _, _ -> },
                    onOpenSurahAlKahf = {},
                    onOpenMushafPage = {},
                    onOpenKhatmah = {},
                    onOpenTasbih = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prayer_refresh_btn").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue(refreshed)
    }

    @Test
    fun settingsScreen_rendersDiagnosticAndRebootTestButtons() {
        var rebootTestClicked = false
        composeTestRule.setContent {
            NusukTheme {
                SettingsScreen(
                    state = sampleState(),
                    onOpenPermissionsDialog = {},
                    onSendPermissionGuides = {},
                    onTestOverlayBubble = {},
                    onTestFullScreenAdhan = {},
                    onTestAllAdhansWithRebootRestore = { rebootTestClicked = true },
                    onSelectThemePreset = {},
                    onSelectPatternStyle = {},
                    onSetDarkMode = {},
                    onSet24Hour = {},
                    onSetAutoAdhan = {},
                    onSetPrayerAdhanEnabled = { _, _ -> },
                    onSetPreReminderMinutes = {},
                    onSetFridayKahfReminder = {},
                    onSetAdhkarBubble = {},
                    onSelectMuezzin = {},
                    onToggleMuezzinPreview = {},
                    onSelectCalculationMethod = {},
                    onSelectAsrSchool = {},
                    onSetHijriOffsetDays = {},
                    onSelectMushafEdition = {},
                    onSelectQari = {},
                    onOpenBatteryOptimization = {},
                    onOpenOemAutoStart = {},
                    onAdjustPrayerOffset = { _, _ -> },
                    onResetSinglePrayerOffset = {},
                    onResetAllPrayerOffsets = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_test_all_adhans_reboot_btn")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(rebootTestClicked)
    }

    @Test
    fun mushafScreen_rendersAndUsesCommitPinnedCdnUrls() {
        val urls = MushafEdition.MADANI_ADAPTIVE.pageImageUrls(page = 1, isDark = false)
        assertTrue(urls.first().contains(MushafImageSources.MADANI_CDN_COMMIT))
        assertFalse(urls.any { it.contains("@main") })

        composeTestRule.setContent {
            NusukTheme {
                MushafScreen(
                    state = sampleState(),
                    onGoToPage = {},
                    onSaveBookmark = {},
                    onGoToBookmark = {},
                    onSearchQueryChange = {},
                    onTogglePageAudio = {},
                    onMarkPageRead = {},
                    onSetKhatmahTargetDays = {},
                    onResetKhatmah = {},
                    onToggleFullscreen = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mushaf_subtab_page").assertIsDisplayed()
    }
}
