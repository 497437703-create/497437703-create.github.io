import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/** Dev-only Tencent HY credentials from gitignored local.properties or env — never commit values. */
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun hyProp(key: String): String {
    val fromFile = localProps.getProperty(key)?.trim().orEmpty()
    if (fromFile.isNotEmpty()) return fromFile
    val envKey = key.uppercase().replace('.', '_')
    return System.getenv(envKey)?.trim().orEmpty()
}
fun escapeBuildConfig(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "com.aihuiji.meeting"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aihuiji.meeting"
        // 28 so the app installs on Android 9 boards; far-end AudioPlaybackCapture still needs 29+ (gated in AudioCaptureEngine).
        minSdk = 28
        targetSdk = 34
        // Single source of truth for versionName (vYYYYMMDD.XXX) and monotonic versionCode.
        // versionCode = (year-2020)*10_000_000 + month*100_000 + day*1_000 + serial
        val verYear = 2026
        val verMonth = 12
        val verDay = 8
        val verSerial = 1
        versionCode = (verYear - 2020) * 10_000_000 + verMonth * 100_000 + verDay * 1_000 + verSerial
        versionName = "v%04d%02d%02d.%03d".format(verYear, verMonth, verDay, verSerial)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Configurable OTA manifest URL (Pages JSON today; retarget later to admin platform).
        buildConfigField(
            "String",
            "UPDATE_MANIFEST_URL",
            "\"https://497437703-create.github.io/ota/android-latest.json\"",
        )
        // M1 default pairing admin base (not a secret). Override via local.properties pair.admin.baseUrl or Advanced.
        // Live Cloudflare temp-admin (2026-12-06 rotate); IT can override in 高级.
        val defaultPairAdmin = hyProp("pair.admin.baseUrl").ifBlank {
            "https://affiliate-consultants-viking-exists.trycloudflare.com"
        }
        buildConfigField("String", "DEFAULT_PAIR_ADMIN_BASE_URL", "\"${escapeBuildConfig(defaultPairAdmin)}\"")
        // Optional local seed for 公有云腾讯 HY (empty in CI / Release unless local.properties or env set).
        buildConfigField("String", "TENCENT_HY_APP_ID", "\"${escapeBuildConfig(hyProp("tencent.hy.appId"))}\"")
        buildConfigField("String", "TENCENT_HY_SECRET_ID", "\"${escapeBuildConfig(hyProp("tencent.hy.secretId"))}\"")
        buildConfigField("String", "TENCENT_HY_SECRET_KEY", "\"${escapeBuildConfig(hyProp("tencent.hy.secretKey"))}\"")
        buildConfigField("String", "TENCENT_HY_API_KEY", "\"${escapeBuildConfig(hyProp("tencent.hy.apiKey"))}\"")
        // 智擎集控 (com.zyd.player) release-cert SHA-256 whitelist — comma-separated, lowercase hex.
        // Fill at 联调 via local.properties / env; placeholders reject all callers until set.
        // Test → debug builds; Prod → release builds. Never commit real fingerprints if treated as sensitive ops data.
        val zhiqingTestCerts = hyProp("zhiqing.cert.sha256.test").ifBlank { "PLACEHOLDER_ZHIQING_TEST_CERT_SHA256" }
        val zhiqingProdCerts = hyProp("zhiqing.cert.sha256.prod").ifBlank { "PLACEHOLDER_ZHIQING_PROD_CERT_SHA256" }
        buildConfigField("String", "ZHIQING_CERT_SHA256_TEST", "\"${escapeBuildConfig(zhiqingTestCerts)}\"")
        buildConfigField("String", "ZHIQING_CERT_SHA256_PROD", "\"${escapeBuildConfig(zhiqingProdCerts)}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Until a release keystore is provisioned the release APK is signed with the debug key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
