import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI numbers each build so a newer APK always installs as an update of the older one.
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

// The release key never lives in the repo: CI decodes it from GitHub Actions secrets
// (see README) and passes its location and password through the environment.
val releaseKeystore: String? = System.getenv("SIGNING_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }

android {
    namespace = "com.nwx.expensetracker"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nwx.expensetracker"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        releaseKeystore?.let { path ->
            // trim(): a password pasted into GitHub Secrets easily picks up a trailing newline.
            val storePass = System.getenv("SIGNING_STORE_PASSWORD")?.trim()
            create("release") {
                storeFile = file(path)
                storePassword = storePass
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")?.trim() ?: "expense-tracker"
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")?.trim() ?: storePass
            }
        }
    }

    buildTypes {
        debug {
            // Installs beside the real app: a debug build, and the device tests that delete data,
            // never touch the data of the app people use.
            applicationIdSuffix = ".debug"
        }
        release {
            // Phones are ARM; leaving out the x86 builds of the native libraries (OCR, SQLCipher)
            // keeps the APK smaller. Debug builds keep them for the emulator of the device tests.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without the release key (local builds, or CI before the secrets are added) use the
            // machine's debug key so the APK still installs. Such an APK can't update, or be
            // updated by, one signed with the release key.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        // A trial build that installs beside the app people use, to try a new version without
        // touching it: its own package name, name, icon colour and (empty) data. Otherwise the same
        // as release: minified, not debuggable. gradle assemblePreview
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            // The release key stays for releases: this one is signed with the debug key of the
            // machine that builds it. One built elsewhere installs only after removing this one.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }

    // The device tests (src/androidTest: SQLCipher, the Keystore, encrypting an old database) run
    // on this emulator, which Gradle downloads and starts itself: gradle api34DebugAndroidTest
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1) }
        }
        managedDevices {
            localDevices {
                create("api34") {
                    device = "Pixel 6"
                    apiLevel = 34
                    systemImageSource = "aosp-atd"
                }
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Reading bank slips on the device: OCR (Thai + English traineddata in assets/tessdata) and the slip QR.
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    implementation("com.google.zxing:core:3.5.3")
    // The encrypted database. 4.17.0 is the newest release that doesn't need Kotlin 2.2 (see README).
    implementation("net.zetetic:sqlcipher-android:4.17.0")
    implementation("androidx.sqlite:sqlite:2.6.2")
    // App lock: fingerprint or face unlock.
    implementation("androidx.biometric:biometric:1.1.0")
    // BiometricPrompt needs a FragmentActivity; the fragment library biometric 1.1.0 brings is too
    // old for the activity-result API that the file pickers use.
    implementation("androidx.fragment:fragment:1.8.9")
    // App lock: the "app went to the background" signal that starts the lock timeout.
    implementation("androidx.lifecycle:lifecycle-process:2.8.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.3")

    testImplementation("junit:junit:4.13.2")
    // Runs the database code (migrations, plans) on the JVM in CI, without an emulator.
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.7.0")
    // The tests run the same database code on Android's own SQLite (SQLCipher only runs on a device).
    testImplementation("androidx.sqlite:sqlite-framework:2.6.2")
    // Tests that tap through the real screens, on the JVM as well (Robolectric).
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.sqlite:sqlite-framework:2.6.2")
}
