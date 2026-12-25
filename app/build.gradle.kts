import com.android.build.api.dsl.ManagedVirtualDevice

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI numbers each build so a newer APK always installs as an update of the older one.
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

// The release key never lives in the repo: CI decodes it from GitHub Actions secrets
// (see README) and passes its location and password through the environment.
val releaseKeystore: String? = System.getenv("SIGNING_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }

android {
    namespace = "com.nwx.expensetracker"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.nwx.expensetracker"
        minSdk = 26
        targetSdk = 37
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

    lint {
        // Dependabot suggests new versions, and only once they have been out for a week.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
        // An app for phones, which are ARM: see abiFilters above.
        disable += "ChromeOsAbiSupport"
    }

    // The device tests (src/androidTest: SQLCipher, the Keystore, encrypting an old database, OCR)
    // run on these emulators, which Gradle downloads and starts itself: the oldest Android it can
    // run, one most phones have, and the newest. For one of them: gradle api34DebugAndroidTest
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
                // Robolectric downloads the Android that the tests run on by itself.
                it.systemProperty("robolectric.dependency.repo.url", providers.gradleProperty("mavenCentralMirror").get())
            }
        }
        managedDevices {
            localDevices {
                create("api27") {
                    device = "Pixel 2"
                    apiLevel = 27
                    systemImageSource = "aosp"
                }
                create("api34") {
                    device = "Pixel 6"
                    apiLevel = 34
                    systemImageSource = "aosp-atd"
                }
                create("api37") {
                    device = "Pixel 6"
                    apiLevel = 37
                    systemImageSource = "aosp-atd"
                    pageAlignment = ManagedVirtualDevice.PageAlignment.FORCE_4KB_PAGES // the only one there is
                }
            }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.20.0")
    // Android 12's splash screen on older versions as well, kept until the data is open.
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    // Keeps what a screen has read while another screen covers it.
    implementation("androidx.compose.runtime:runtime-retain")
    // Moving between screens, with a preview of the screen before while the back gesture is made.
    implementation("androidx.navigation3:navigation3-ui:1.2.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    // Reading bank slips on the device: OCR (Thai + English traineddata in assets/tessdata) and the slip QR.
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    implementation("com.google.zxing:core:3.5.4")
    // Which way up a photo of a slip is, on Android 8 (later versions decode it the right way up).
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    // The encrypted database.
    implementation("net.zetetic:sqlcipher-android:4.22.0")
    implementation("androidx.sqlite:sqlite:2.7.1")
    // App lock: fingerprint or face unlock.
    implementation("androidx.biometric:biometric:1.4.0")
    // BiometricPrompt needs a FragmentActivity.
    implementation("androidx.fragment:fragment:1.9.2")
    // App lock: the "app went to the background" signal that starts the lock timeout.
    implementation("androidx.lifecycle:lifecycle-process:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")

    testImplementation("junit:junit:4.13.2")
    // Runs the database code (migrations, plans) on the JVM in CI, without an emulator.
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.7.0")
    // The tests run the same database code on Android's own SQLite (SQLCipher only runs on a device).
    testImplementation("androidx.sqlite:sqlite-framework:2.7.1")
    // Tests that tap through the real screens, on the JVM as well (Robolectric).
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.sqlite:sqlite-framework:2.7.1")
}
