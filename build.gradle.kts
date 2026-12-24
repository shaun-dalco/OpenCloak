// Top-level build file where you can add configuration options common to all sub-projects/modules.
buildscript {
    dependencies {
        // The Android plugin compiles Kotlin itself. This picks the Kotlin version it uses.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
