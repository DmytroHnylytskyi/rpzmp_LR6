# Посібник підготовки до релізу «AeroGrid 6.0 • ВЕС» (ПЗ №27)

## 1. Ідентифікація та версіонування релізу

* **Назва застосунку:** AeroGrid 6.0 — Вітрова електростанція з моніторингом швидкості вітру
* **Application ID (prod):** `ua.kpi.windpower.lr6`
* **Application ID (demo):** `ua.kpi.windpower.lr6.demo`
* **Версія:** `versionCode = 6`, `versionName = "6.0.0"` (`"6.0.0-demo"` для flavor `demo`)
* **Сумісність Android:** `minSdk = 24` (Android 7.0), `targetSdk = 37`, `compileSdk = 37`

## 2. Генерація цифрового сертифіката (Keystore)

Для цифрового підпису релізних пакетів APK та Android App Bundle (`.aab`) створено сховище ключів PKCS12 (`keystore/aerogrid_release.jks`, виключено з Git через `.gitignore`):

```bash
keytool -genkeypair -v \
  -keystore keystore/aerogrid_release.jks \
  -storetype PKCS12 \
  -alias aerogrid_release \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -dname "CN=Dmytro Hnylytskyi, OU=IPZE TV-33, O=NTUU KPI Igor Sikorsky, L=Kyiv, ST=Kyiv, C=UA"
```

* **SHA-256 відбиток сертифіката:** `5F:7A:D4:59:AD:F6:04:D3:FE:CB:6B:6B:D1:42:7B:AD:F2:E0:55:8C:B3:86:2F:A3:E5:6D:F0:64:90:5F:85:CD`
* Параметри підпису підключаються у `app/build.gradle.kts` через файл `keystore.properties` (шаблон наведено у `keystore.properties.example`).

## 3. Build Flavors та оптимізація R8 / ProGuard

У `app/build.gradle.kts` налаштовано вимір `environment` із двома варіантами збірки:
1. **`demo`** — пісочниця (`sandbox.aerogrid.kpi.ua`), суфікс `.demo`, мітка `-demo`, окрема назва застосунку `AeroGrid 6.0 (Demo)` для паралельного встановлення з релізною версією.
2. **`prod`** — промислова SCADA-конфігурація (`scada.aerogrid.kpi.ua`), релізний пакет `ua.kpi.windpower.lr6`.

Для `buildTypes.release` увімкнено:
* `isMinifyEnabled = true` — мінімізація та захист байткоду від зворотного проєктування (R8);
* `isShrinkResources = true` — видалення невикористовуваних ресурсів;
* правила збереження моделей серіалізації та бібліотек у `app/src/main/keepRules/rules.keep` (Gson DTO, Retrofit2, Room, MPAndroidChart, osmdroid, WorkManager).

## 4. Команди збірки та перевірки підпису

```bash
# Модульні тести та звіт покриття
./gradlew testProdDebugUnitTest

# Інструментальні UI-тести Jetpack Compose (на емуляторі/пристрої)
./gradlew connectedProdDebugAndroidTest

# Підписані релізні APK (prod та demo)
./gradlew assembleProdRelease assembleDemoRelease

# Підписаний Android App Bundle для Google Play Console
./gradlew bundleProdRelease

# Верифікація цифрового підпису APK
apksigner verify --verbose --print-certs app/build/outputs/apk/prod/release/app-prod-release.apk
```

## 5. Метадані для публікації у Google Play Console

* **Категорія:** Інструменти / Продуктивність (Tools / Productivity)
* **Короткий опис (до 80 символів):**
  SCADA-моніторинг ВЕС: сенсори, CSV/JSON аналітика, PDF-звіти та контроль ресурсів.
* **Повний опис:**
  AeroGrid 6.0 — інженерний мобільний диспетчерський пульт для моніторингу вітрових електростанцій (ВЕС). Підтримує потокову SCADA-телеметрію, карту об'єктів OpenStreetMap із GPS, локальні інтерактивні сповіщення, графіки MPAndroidChart, динамічні Compose-анімації, імпорт/експорт аналітики у CSV і JSON, захищений медіа-архів фото та документів (JPEG, PNG, PDF, DOCX), генерацію багатосторінкових PDF-звітів і моніторинг системних ресурсів пристрою з адаптивними світлою й темною темами.
* **Конфіденційність і дозволи:**
  Локація (`ACCESS_FINE_LOCATION`), сповіщення (`POST_NOTIFICATIONS`) і камера (`CAMERA`) запитуються виключно під час використання відповідних функцій; усі аналітичні файли, фото та PDF-звіти зберігаються у приватному внутрішньому сховищі застосунку.
* **Рейтинг контенту:** PEGI 3 / Everyone (навчально-інженерний застосунок без реклами та покупок).
* **Етапи розгортання у Google Play Console:**
  1. **Internal testing** — перевірка підписаного `.aab` розробником та викладачем (до 100 тестувальників).
  2. **Closed testing** — тестування у групі ТВ-33 на різних версіях Android (API 24–37) і розмірах екранів.
  3. **Open testing / Production** — поетапне розгортання (staged rollout 20% → 50% → 100%) із моніторингом Android Vitals.
