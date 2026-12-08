import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Optional settings go in local.properties (not committed). GitHub builds write it from repository secrets:
//   UPDATE_TOKEN=...       read-only GitHub token, only needed while the repo is private (update check)
//   KEYSTORE_FILE=... KEYSTORE_PASSWORD=... KEY_ALIAS=... KEY_PASSWORD=...  override the key in signing/
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun prop(name: String, default: String = "") = localProps.getProperty(name, default)
fun quoted(name: String, default: String = "") = "\"${prop(name, default)}\""

// The version this branch builds, Aurora's X.Y.Z rule: X primary releases, Y user-visible changes
// and features, Z minor fixes and looks. Since v0.12.1 all work goes to main with no letter ("0.12.1");
// every merge to main is a full release, so bump this in each PR. Pick the next number
// from what the change is (Z for fixes and behind-the-scenes, Y for features users notice).
// CI reads this line, so keep it as one plain string.
val baseVersionName = "0.13.1"

// GitHub Actions' run number: always rising, across both branches.
val ciBuild: Int? = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()?.takeIf { it > 11 }

// Truckie's one permanent signing key lives in signing/ (private repo); local.properties can override it.
val signingProps = Properties().apply {
    val f = rootProject.file("signing/signing.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signProp(name: String): String = prop(name).ifBlank { signingProps.getProperty(name, "") }

android {
    namespace = "app.truckie"
    // Google Play requires new apps to target API 36 (Android 16) since 31 Aug 2026.
    compileSdk = 36

    defaultConfig {
        applicationId = "app.truckie"
        minSdk = 26
        targetSdk = 36
        // GitHub builds of experimental add their build counter ("0.5.3a+31"), and every GitHub build
        // uses it as versionCode, so each new APK installs over every older one on either channel.
        versionCode = ciBuild ?: 11
        versionName = if (baseVersionName.last() in "abce" && ciBuild != null) "$baseVersionName+$ciBuild" else baseVersionName
        buildConfigField("String", "UPDATE_REPO", "\"FaradayMicrosystems/truckie\"")
        // Public, releases-only copy that CI fills (needs the RELEASES_TOKEN secret). Read with no token,
        // so the update check keeps working even when UPDATE_TOKEN expires.
        buildConfigField("String", "PUBLIC_UPDATE_REPO", "\"FaradayMicrosystems/truckie-releases\"")
        // Never commit the token here: it comes from local.properties or the CI secret.
        buildConfigField("String", "UPDATE_TOKEN", quoted("UPDATE_TOKEN"))
        // true only in the Google Play build (see the "play" build type below).
        buildConfigField("boolean", "PLAY_BUILD", "false")
    }

    // One permanent key, committed in signing/ (private repo), so every build signs the same and
    // updates install over each other. local.properties can still point at another keystore.
    val keystore = signProp("KEYSTORE_FILE").takeIf { it.isNotBlank() }?.let { rootProject.file(it) }?.takeIf { it.exists() }
    defaultConfig {
        // Lets the app warn about "App not installed" if a build ever falls back to a throwaway key.
        buildConfigField("boolean", "SHARED_SIGNING_KEY", (keystore != null).toString())
    }

    signingConfigs {
        if (keystore != null) {
            create("shared") {
                storeFile = keystore
                storePassword = signProp("KEYSTORE_PASSWORD")
                keyAlias = signProp("KEY_ALIAS")
                keyPassword = signProp("KEY_PASSWORD")
            }
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    buildTypes {
        debug {
            if (keystore != null) signingConfig = signingConfigs.getByName("shared")
        }
        release {
            isMinifyEnabled = false
            if (keystore != null) signingConfig = signingConfigs.getByName("shared")
        }
        // Google Play build: ./gradlew :app:bundlePlay -> app/build/outputs/bundle/play/app-play.aab
        // Signed with the same permanent key, which Play uses as the UPLOAD key (Play re-signs installs
        // with its own app signing key). Differences from the GitHub builds, both required by Play policy:
        //  - no GitHub update check or self-install (Play apps may only update through Play), and
        //  - no REQUEST_INSTALL_PACKAGES permission (removed in src/play/AndroidManifest.xml).
        create("play") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            buildConfigField("boolean", "PLAY_BUILD", "true")
            // Never ship the GitHub token inside a Play download.
            buildConfigField("String", "UPDATE_TOKEN", "\"\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Hold-and-drag re-ordering in the stop list.
    implementation("sh.calvin.reorderable:reorderable:2.4.3")
    // v0.13.0 Map view: OpenStreetMap tiles, free and no API key.
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    // Android Auto screens (same library and version as pinnr).
    implementation("androidx.car.app:app:1.4.0")
    implementation("androidx.car.app:app-projected:1.4.0")
}
