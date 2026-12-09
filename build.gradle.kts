// AGP 9.x traz Kotlin integrado para o módulo Android; o KGP do classpath abaixo
// atende os módulos JVM (core e desktop) e mantém todos no mesmo compilador.
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
}

// Versão única do projeto (desktop e Android). Pode ser sobrescrita com -Paether.version=1.2.3
val aetherVersion: String = providers.gradleProperty("aether.version").orElse("0.1.0").get()
allprojects {
    extra["aetherVersion"] = aetherVersion
}
