import java.util.Properties
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Номер сборки — от времени сборки, не от git: только растёт (ветки, ребейзы, отсутствие git не дают
// меньшего номера — понижение версии заставило бы удалить приложение вместе с базой).
// versionCode — минуты с 2026-01-01T00:00Z; versionName — «0.ггММдд.ЧЧмм» по местному времени.
val buildInstant: Instant = Instant.now()
val buildVersionCode: Int =
    Duration.between(Instant.parse("2026-01-01T00:00:00Z"), buildInstant).toMinutes().toInt()
val buildVersionName: String =
    "0." + DateTimeFormatter.ofPattern("yyMMdd.HHmm").format(buildInstant.atZone(ZoneId.systemDefault()))

android {
    namespace = "com.olesya.intervalrun"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.derzhitemp"
        buildConfigField("boolean", "PERSONAL_SEED", "false")
        minSdk = 26
        targetSdk = 35
        versionCode = buildVersionCode
        versionName = buildVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }


    // Подпись выпуска: ключ и пароли лежат вне репозитория, в папке «подпись» рядом с android/ (файл
    // keystore.properties: storeFile, storePassword, keyAlias, keyPassword). Нет файла — release собирается неподписанным.
    val signingFile = rootProject.file("../подпись/keystore.properties")
    val signingProps = if (signingFile.exists()) {
        Properties().apply { signingFile.inputStream().use { load(it) } }
    } else {
        null
    }
    signingConfigs {
        if (signingProps != null) {
            create("release") {
                storeFile = signingFile.parentFile.resolve(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (signingProps != null) signingConfigs.getByName("release") else null
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.play.services.location)
    implementation(libs.osmdroid)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}

// PhrasesTest.allClipsExist читает manifest.json напрямую — без явного входа Gradle не перезапустит тест после смены клипов.
tasks.withType<Test>().configureEach {
    inputs.file(layout.projectDirectory.file("src/main/assets/voice/manifest.json"))
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("voiceManifest")
}
