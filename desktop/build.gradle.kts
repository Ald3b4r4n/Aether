import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

val aetherVersion = rootProject.extra["aetherVersion"] as String

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.swing)
    // Reprodução de vídeo pelo VLC instalado no PC (libVLC).
    implementation(libs.vlcj)
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
}

// Gera a classe com a versão do app a partir do Gradle.
val generateVersion = tasks.register("generateVersion") {
    val out = layout.buildDirectory.dir("generated/version")
    val v = aetherVersion
    inputs.property("version", v)
    outputs.dir(out)
    doLast {
        val f = out.get().file("aether/desktop/BuildInfo.kt").asFile
        f.parentFile.mkdirs()
        f.writeText("package aether.desktop\n\nobject BuildInfo {\n    const val VERSION = \"$v\"\n}\n")
    }
}
sourceSets["main"].kotlin.srcDir(generateVersion)

tasks.test {
    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

compose.desktop {
    application {
        mainClass = "aether.desktop.MainKt"
        jvmArgs += listOf("-Xms64m", "-Xmx512m", "-Dfile.encoding=UTF-8", "-Dsun.stdout.encoding=UTF-8")

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Aether"
            packageVersion = aetherVersion
            // Só ASCII: o jpackage grava a descrição no .exe sem UTF-8 (aparece no aviso do firewall).
            description = "Aether"
            vendor = "Aether"
            copyright = "Copyright 2026 Antonio Rafael. GPL-3.0 License."
            licenseFile.set(rootProject.file("LICENSE"))
            modules("java.naming", "jdk.unsupported", "jdk.httpserver", "java.net.http", "java.xml", "java.prefs", "java.management")

            windows {
                iconFile.set(rootProject.file("art/aether.ico"))
                menuGroup = "Aether"
                menu = true
                shortcut = true
                dirChooser = true
                perUserInstall = true
                // Fixo para que novas versões atualizem a instalação existente.
                upgradeUuid = "b7c3e2a4-5d61-4f0e-9a8b-2c4d6e8f1a35"
            }
            linux {
                iconFile.set(rootProject.file("art/aether.png"))
            }
        }
    }
}
