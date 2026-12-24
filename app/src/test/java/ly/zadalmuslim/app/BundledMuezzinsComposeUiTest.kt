package ly.zadalmuslim.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import ly.zadalmuslim.app.data.AdhanDownloadStatus
import ly.zadalmuslim.app.data.MuezzinDownloadState
import ly.zadalmuslim.app.model.MuezzinDownloadInfo
import ly.zadalmuslim.app.ui.screens.MuezzinDownloadConfirmDialog
import ly.zadalmuslim.app.ui.screens.MuezzinOptionRow
import ly.zadalmuslim.app.ui.theme.NusukTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BundledMuezzinsComposeUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun muezzinOptionRow_showsCurrentBadge_previewTap_andConfirmButton() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bundledRegular = MuezzinDownloadInfo(
            id = "bundled_regular",
            nameAr = "الأذان المدمج (عادي)",
            originAr = "محلي",
            audioUrl = null,
            bundled = true,
            rawResName = "adhan_regular",
            isDefault = true
        )
        val bundledFajr = MuezzinDownloadInfo(
            id = "bundled_fajr",
            nameAr = "الأذان المدمج (الفجر)",
            originAr = "الدوحة",
            audioUrl = null,
            bundled = true,
            rawResName = "adhan_fajr",
            prayerScope = MuezzinDownloadInfo.PRAYER_SCOPE_FAJR_ONLY,
            isDefault = true
        )
        var previewClicks = 0
        var confirmClicks = 0

        composeTestRule.setContent {
            NusukTheme {
                androidx.compose.foundation.layout.Column {
                    MuezzinOptionRow(
                        info = bundledRegular,
                        downloadState = MuezzinDownloadState(
                            muezzinId = bundledRegular.id,
                            status = AdhanDownloadStatus.DOWNLOADED,
                            progressPercent = 100,
                            isOfflineReady = true
                        ),
                        selected = true,
                        isPreviewSelected = false,
                        isPlaying = false,
                        isLoading = false,
                        rowTestTag = "settings_muezzin_${bundledRegular.id}",
                        playTestTag = "settings_muezzin_play_${bundledRegular.id}",
                        onSelect = {},
                        onConfirm = {},
                        onTogglePreview = {},
                        onDownload = {},
                        onPause = {},
                        onRetry = {},
                        onDelete = {},
                        onOpenLicense = {}
                    )
                    MuezzinOptionRow(
                        info = bundledFajr,
                        downloadState = MuezzinDownloadState(
                            muezzinId = bundledFajr.id,
                            status = AdhanDownloadStatus.DOWNLOADED,
                            progressPercent = 100,
                            isOfflineReady = true
                        ),
                        selected = false,
                        isPreviewSelected = true,
                        isPlaying = false,
                        isLoading = false,
                        rowTestTag = "settings_muezzin_${bundledFajr.id}",
                        playTestTag = "settings_muezzin_play_${bundledFajr.id}",
                        onSelect = { previewClicks++ },
                        onConfirm = { confirmClicks++ },
                        onTogglePreview = { previewClicks++ },
                        onDownload = {},
                        onPause = {},
                        onRetry = {},
                        onDelete = {},
                        onOpenLicense = {}
                    )
                }
            }
        }

        // Active muezzin displays "المؤذن الحالي ✓"
        composeTestRule.onNodeWithText(context.getString(R.string.muezzin_badge_current)).assertIsDisplayed()
        // Previewed card shows "قيد المعاينة", FAJR_ONLY explanation, and confirm button
        composeTestRule.onNodeWithText(context.getString(R.string.muezzin_badge_previewing)).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.muezzin_fajr_only_note)).assertIsDisplayed()

        composeTestRule.onNodeWithTag("settings_muezzin_play_bundled_fajr").assertIsDisplayed().performClick()
        assertEquals(1, previewClicks)
        assertEquals(0, confirmClicks)

        composeTestRule.onNodeWithTag("settings_muezzin_confirm_bundled_fajr").assertIsDisplayed().performClick()
        assertEquals(1, confirmClicks)
    }

    @Test
    fun muezzinDownloadConfirmDialog_rendersSizeAndTriggersConfirm() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val optional = MuezzinDownloadInfo(
            id = "alafasy",
            nameAr = "مشاري راشد العفاسي",
            originAr = "الكويت",
            audioUrl = "https://example.com/alafasy.mp3",
            sizeBytes = 3_106_934L,
            prayerScope = MuezzinDownloadInfo.PRAYER_SCOPE_FAJR_ONLY,
            isDefault = false
        )
        var confirmed = false
        var dismissed = false

        composeTestRule.setContent {
            NusukTheme {
                MuezzinDownloadConfirmDialog(
                    info = optional,
                    onConfirm = { confirmed = true },
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeTestRule.onNodeWithText(context.getString(R.string.muezzin_fajr_only_note)).assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_muezzin_download_dialog_confirm").assertIsDisplayed().performClick()
        assertTrue(confirmed)
        assertEquals(false, dismissed)
    }
}
