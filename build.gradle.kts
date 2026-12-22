plugins {
    id("com.android.application") version "9.5.3" apply false
    // Never applied: the Android plugin compiles Kotlin itself. This line is what picks the Kotlin version.
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
