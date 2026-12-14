# AeroGrid 6.0 — Вітрова електростанція з моніторингом швидкості вітру

Мобільний застосунок на Android для диспетчерського SCADA-моніторингу вітрової електростанції (Варіант №2), що є послідовним продовженням проєктів ЛР №1–5 та реалізує модулі практичної роботи №6 (ПЗ №21–27): динамічні Compose-анімації, аналітику CSV/JSON, роботу з фото й документами об'єктів, генерацію багатосторінкових PDF-звітів, Unit/UI-тестування, моніторинг ресурсів пристрою з адаптивними темами та підготовку підписаних релізних пакетів APK/AAB.

## Загальна інформація

* **Дисципліна:** Розробка програмного забезпечення мобільних пристроїв
* **Університет:** НТУУ «Київський політехнічний інститут імені Ігоря Сікорського»
* **Кафедра:** Кафедра інженерії програмного забезпечення в енергетиці
* **Виконав:** студент 4-го курсу групи ТВ-33, Гнилицький Дмитро Дмитрович
* **Практична робота:** №6 (практичні заняття №21–27)
* **Варіант:** №2 — «Вітрова електростанція з моніторингом швидкості вітру»

## Реалізований функціонал ЛР №6 (ПЗ №21–27)

* **ПЗ №21 (Анімації та динамічна візуалізація):** `DynamicVisualsScreen` + `DynamicWindCanvas` — `updateTransition` для синхронного переходу експлуатаційних режимів, `animateFloatAsState`/`animateColorAsState`/`animateDpAsState`, `Animatable`, `animateContentSize`, `rememberInfiniteTransition`, інтерактивний Canvas-індикатор потужності/вітру/нахилу та каскадні взаємопов'язані показники.
* **ПЗ №22 (Файли CSV та JSON):** `AnalyticsCodec` (RFC-4180 CSV + Gson JSON із версіонованою обгорткою), `AnalyticsFileRepository` (`Dispatchers.IO`, внутрішнє сховище + експорт/імпорт SAF), фільтри за періодом (`24 год`, `7 днів`, `30 днів`, `Усі`), сортування та графік `MPAndroidChart`.
* **ПЗ №23 (Фото та документи ВЕС):** `StationMediaRepository` + `MediaVaultScreen` — фото з камери (`TakePicture` + `FileProvider`) та галереї, документи PDF/DOCX (`OpenDocument`), перевірка MIME-типів, оптимізація зображень (`inSampleSize` + JPEG 85%), `LruCache` мініатюр, перемикання Галерея/Список, фільтрація, сортування, перейменування та внутрішній перегляд фото/PDF (`PdfRenderer`)/DOCX.
* **ПЗ №24 (Генерація PDF-звітів):** `WindPdfReportGenerator` + `PdfReportsScreen` — асинхронна генерація 3-сторінкового PDF на `PdfDocument` (KPI + динамічна таблиця, векторні графіки генерації та парку ВЕУ, журнал тривог, висновки, водяний знак, нумерація сторінок), багатосторінковий перегляд через `PdfRenderer`, поширення через `FileProvider` і прикріплення в медіа-архів.
* **ПЗ №25 (Unit- та UI-тестування):** 82 модульних й асинхронних тестів JUnit 4 + `kotlinx-coroutines-test` (включно з `Lab6AnalyticsAndReleaseTest`) та 6 інструментальних UI-тестів Jetpack Compose (`NavigationSmokeTest`, `Lab6UiInstrumentedTest`).
* **ПЗ №26 (Моніторинг ресурсів і теми UI):** `DeviceResourceMonitor` (`ActivityManager`, `BatteryManager`, `TrafficStats`, `StatFs`, `Process.getElapsedCpuTime`), Canvas-графік історії, перемикання темної/світлої теми та 4 акцентних палітр із збереженням у `SharedPreferences`.
* **ПЗ №27 (Підготовка до релізу):** build flavors `demo` і `prod`, цифровий підпис PKCS12 keystore (`keystore.properties`), оптимізація та захист коду через R8 (`isMinifyEnabled = true`, `isShrinkResources = true`, `keepRules/rules.keep`), зібрані й верифіковані `app-prod-release.apk` та `app-prod-release.aab`, документація у [`docs/RELEASE_GUIDE.md`](docs/RELEASE_GUIDE.md).

## Збірка та перевірка

```bash
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" ./gradlew testProdDebugUnitTest
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" ./gradlew connectedProdDebugAndroidTest
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" ./gradlew assembleProdRelease bundleProdRelease
```
