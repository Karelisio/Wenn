// Plugins déclarés une fois ici (versions dans gradle/libs.versions.toml),
// appliqués dans app/. Kotlin est intégré à AGP 9 (pas de plugin kotlin-android).
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.ksp) apply false
}
