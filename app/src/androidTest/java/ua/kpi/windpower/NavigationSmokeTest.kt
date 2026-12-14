package ua.kpi.windpower

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Інструментальний smoke-тест навігації застосунку «AeroGrid 6.0» (ПЗ №25).
 *
 * Перевіряє коректність переходів між усіма ключовими розділами нижньої панелі
 * та верхньої панелі інструментів (Пульт, Динаміка, CSV/JSON, Медіа, Система, PDF).
 */
@RunWith(AndroidJUnit4::class)
class NavigationSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun navigationBarAndTopActions_openAllLab6Modules() {
        // 1. Динамічна візуалізація (ПЗ №21)
        composeRule.onNodeWithTag("nav_dynamic").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ДИНАМІЧНА ВІЗУАЛІЗАЦІЯ ВЕС").assertIsDisplayed()

        // 2. Файлова аналітика CSV/JSON (ПЗ №22)
        composeRule.onNodeWithTag("nav_analytics").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("АНАЛІТИКА ФАЙЛІВ CSV / JSON").assertIsDisplayed()

        // 3. Фото та документи ВЕС (ПЗ №23)
        composeRule.onNodeWithTag("nav_media").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ФОТО ТА ДОКУМЕНТИ ВЕС").assertIsDisplayed()

        // 4. Моніторинг ресурсів і тема UI (ПЗ №26–27)
        composeRule.onNodeWithTag("nav_resources").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("РЕСУРСИ ПРИСТРОЮ ТА ТЕМА UI").assertIsDisplayed()

        // 5. Генератор PDF-звітів із TopAppBar (ПЗ №24)
        composeRule.onNodeWithTag("topbar_pdf").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ГЕНЕРАТОР PDF-ЗВІТІВ ВЕС").assertIsDisplayed()
    }
}
