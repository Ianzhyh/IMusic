// Top-level build file where you can add configuration options common to all sub-projects/modules.
//
// AGP 9 compiles Kotlin itself (built-in Kotlin), so `org.jetbrains.kotlin.android`
// must NOT be applied here anymore — see
// https://developer.android.com/build/migrate-to-built-in-kotlin
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.compose.compiler) apply false
  alias(libs.plugins.kotlin.serialization) apply false
  alias(libs.plugins.ksp) apply false
  alias(libs.plugins.hilt.android) apply false
}