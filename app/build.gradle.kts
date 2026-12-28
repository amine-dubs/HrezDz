import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Public settings live in local.properties (never committed). Defaults are Google's published TEST ad ids.
val localProps = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
fun prop(name: String, default: String = "") =
    localProps.getProperty(name) ?: providers.gradleProperty(name).orNull ?: System.getenv(name) ?: default

val keystoreProps = Properties().apply { rootProject.file("owner-keys/keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

android {
    namespace = "dz.hrez.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.hrez"
        minSdk = 26
        targetSdk = 36  // Play requires 36 for new apps since 31 August 2026
        versionCode = 4
        versionName = "0.3.0"
        resourceConfigurations += listOf("en", "fr", "ar", "es", "pt", "de", "it", "tr", "ur", "hi", "bn", "fil", "in", "zh", "ru", "ja", "ko", "vi", "fa", "th", "pl", "nl", "sw")  // "in" is Indonesian

        // Public by design (a publishable key is safe in an app). No secret ever goes here.
        buildConfigField("String", "SUPABASE_URL", "\"${prop("SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_KEY", "\"${prop("SUPABASE_KEY")}\"")
        buildConfigField("String", "ADMOB_REWARDED", "\"${prop("ADMOB_REWARDED", "ca-app-pub-3940256099942544/5224354917")}\"")
        // Your own phone's AdMob test-device id (from the log line "setTestDeviceIds"), kept in local.properties only.
        // It goes into a build only with -PtestAds, so published APKs and bundles never carry it.
        buildConfigField("String", "ADMOB_TEST_DEVICE", "\"${if (providers.gradleProperty("testAds").isPresent) prop("ADMOB_TEST_DEVICE") else ""}\"")
        buildConfigField("String", "ADMOB_BANNER", "\"${prop("ADMOB_BANNER", "ca-app-pub-3940256099942544/9214589741")}\"")
        manifestPlaceholders["admobAppId"] = prop("ADMOB_APP_ID", "ca-app-pub-3940256099942544~3347511713")
    }

    flavorDimensions += "dist"
    productFlavors {
        create("play") { dimension = "dist" }
        create("direct") {
            dimension = "dist"
            buildConfigField("String", "CONTACT_WHATSAPP", "\"${prop("CONTACT_WHATSAPP")}\"")
        }
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without owner-keys/ the output stays unsigned, so it cannot be published by mistake under the debug key.
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // The language is chosen inside the app, so every language must be installed. Split by language,
    // Play would install only the phone's system languages and show English instead of the chosen one.
    bundle { language { enableSplit = false } }
    lint { abortOnError = false }
    testOptions { unitTests.isReturnDefaultValues = true }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.work.runtime)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation("androidx.compose.material:material-icons-core")
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation(libs.play.ads)
    implementation(libs.ump)
    "playImplementation"(libs.billing)
    testImplementation(libs.junit)
}
