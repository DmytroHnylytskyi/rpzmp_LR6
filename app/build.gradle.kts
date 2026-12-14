import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    jacoco
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val hasReleaseKeystore = keystorePropertiesFile.exists() &&
    !keystoreProperties.getProperty("storeFile").isNullOrBlank() &&
    rootProject.file(keystoreProperties.getProperty("storeFile")).exists()

android {
    namespace = "ua.kpi.windpower"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "ua.kpi.windpower.lr6"
        minSdk = 24
        targetSdk = 37
        versionCode = 6
        versionName = "6.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "APP_EDITION", "\"AeroGrid 6.0\"")
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    flavorDimensions += "environment"
    productFlavors {
        create("demo") {
            dimension = "environment"
            applicationIdSuffix = ".demo"
            versionNameSuffix = "-demo"
            resValue("string", "app_name", "AeroGrid 6.0 (Demo)")
            buildConfigField("String", "ENVIRONMENT_NAME", "\"DEMO\"")
            buildConfigField("Boolean", "IS_DEMO_MODE", "true")
            buildConfigField("String", "API_ENDPOINT_LABEL", "\"sandbox.aerogrid.kpi.ua\"")
        }
        create("prod") {
            dimension = "environment"
            resValue("string", "app_name", "AeroGrid 6.0 (ЛР6)")
            buildConfigField("String", "ENVIRONMENT_NAME", "\"PROD\"")
            buildConfigField("Boolean", "IS_DEMO_MODE", "false")
            buildConfigField("String", "API_ENDPOINT_LABEL", "\"scada.aerogrid.kpi.ua\"")
        }
    }

    buildTypes {
        debug {
            enableUnitTestCoverage = true
            buildConfigField("Boolean", "R8_ENABLED", "false")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "src/main/keepRules/rules.keep"
            )
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            buildConfigField("Boolean", "R8_ENABLED", "true")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    // Room Database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Preferences DataStore (токен та сесія диспетчера)
    implementation(libs.androidx.datastore.preferences)

    // REST API: Retrofit2 + Gson + OkHttp3
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.gson)

    // Картографія: OpenStreetMap (osmdroid — без потреби у платному API-ключі)
    implementation(libs.osmdroid.android)

    // Локальні сповіщення та планування фонової перевірки телеметрії (ПЗ №18)
    implementation(libs.androidx.work.runtime.ktx)

    // Побудова графіків і діаграм (ПЗ №19, №22): MPAndroidChart через JitPack
    implementation(libs.mpandroidchart)

    // Модульне та асинхронне тестування (ПЗ №25)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // Інструментальні UI-тести Jetpack Compose та Espresso (ПЗ №25)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
