package ua.kpi.windpower

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Комплексний набір інструментальних UI-тестів Jetpack Compose для ЛР №6 (ПЗ №25).
 *
 * Перевіряє взаємодію користувача з інтерфейсом на пристрої або емуляторі:
 * - перемикання режимів вітру й фізики анімації (ПЗ №21);
 * - введення запису, збереження та перемикання формату CSV/JSON (ПЗ №22);
 * - фільтрацію та зміну режиму перегляду медіаархіву ВЕС (ПЗ №23);
 * - асинхронну генерацію багатосторінкового PDF-звіту та рендеринг прев'ю (ПЗ №24);
 * - перемикання світлої/темної теми та відображення паспорта релізної збірки (ПЗ №26–27).
 */
@RunWith(AndroidJUnit4::class)
class Lab6UiInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun dynamicVisuals_switchingStormAndOptimalPresetsUpdatesRegimeBanner() {
        composeRule.onNodeWithTag("nav_dynamic").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("preset_storm").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ШТОРМОВИЙ ЗАХИСТ").assertIsDisplayed()

        composeRule.onNodeWithTag("preset_peak").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ПІКОВЕ НАВАНТАЖЕННЯ").assertIsDisplayed()
    }

    @Test
    fun analyticsFiles_createsRecordAndSwitchesBetweenCsvAndJson() {
        composeRule.onNodeWithTag("nav_analytics").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("input_analytics_station").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("input_analytics_station").performTextInput("Тестова ВЕС UI")

        composeRule.onNodeWithTag("btn_save_analytics").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("format_chip_JSON").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("format_chip_JSON").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Зберегти запис у JSON").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun mediaVault_filtersDocumentsAndSwitchesListGalleryViews() {
        composeRule.onNodeWithTag("nav_media").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("media_view_LIST").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("media_filter_DOCUMENTS").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Технічний паспорт Приморська ВЕС").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("media_filter_ALL").performScrollTo().performClick()
        composeRule.onNodeWithTag("media_view_GALLERY").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun pdfReports_generatesMultiPageReportAndDisplaysPreviewCard() {
        composeRule.onNodeWithTag("topbar_pdf").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("input_pdf_points").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("input_pdf_points").performTextInput("10")

        composeRule.onNodeWithTag("btn_generate_pdf").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 12_000) {
            composeRule.onAllNodesWithTag("pdf_preview_card").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("pdf_page_indicator").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Стор. 1 / 3").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_pdf_next_page").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            try {
                composeRule.onNodeWithText("Стор. 2 / 3").assertIsDisplayed()
                true
            } catch (_: AssertionError) {
                false
            }
        }
    }

    @Test
    fun deviceResources_togglesLightDarkThemeAndDisplaysReleaseMetadata() {
        composeRule.onNodeWithTag("nav_resources").performClick()
        composeRule.waitForIdle()

        // Перевірка перемикання теми інтерфейсу у реальному часі
        composeRule.onNodeWithTag("switch_dark_theme").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("switch_dark_theme").performClick()
        composeRule.waitForIdle()

        // Перевірка наявності паспорта релізної збірки (ПЗ №27)
        composeRule.onNodeWithTag("release_metadata_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Параметри релізної збірки (ПЗ №27)").assertIsDisplayed()
    }
}
