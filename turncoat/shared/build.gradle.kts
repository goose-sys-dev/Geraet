import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// One version for every platform: turncoat/VERSION.
val appVersion: String = rootProject.file("VERSION").let { if (it.exists()) it.readText().trim() else "0.0.0" }
val versionDir = layout.buildDirectory.dir("generated/version/kotlin")
val generateVersion by tasks.registering {
    val v = appVersion
    val out = versionDir
    inputs.property("version", v)
    outputs.dir(out)
    doLast {
        val f = out.get().file("com/thequartzite/turncoat/Version.kt").asFile
        f.parentFile.mkdirs()
        f.writeText("package com.thequartzite.turncoat\n\nconst val APP_VERSION = \"$v\"\n")
    }
}

val ktor = "3.0.3"

kotlin {
    androidTarget { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    jvm("desktop") { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework { baseName = "Shared"; isStatic = true }
    }
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateVersion)
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(compose.components.resources)
                implementation("io.ktor:ktor-client-core:$ktor")
                implementation("io.ktor:ktor-client-websockets:$ktor")
                implementation("io.ktor:ktor-network:$ktor")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
                implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.1")
                implementation("com.squareup.okio:okio:3.9.1")
            }
        }
        androidMain.dependencies {
            implementation("io.ktor:ktor-client-okhttp:$ktor")
            implementation("androidx.activity:activity-compose:1.9.3")
            implementation("androidx.core:core-ktx:1.15.0")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
        }
        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation("io.ktor:ktor-client-okhttp:$ktor")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
            }
        }
        iosMain.dependencies {
            implementation("io.ktor:ktor-client-darwin:$ktor")
        }
        val androidUnitTest by getting {
            dependencies { implementation("junit:junit:4.13.2") }
        }
    }
}

android {
    namespace = "com.thequartzite.turncoat.shared"
    compileSdk = 35
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "com.thequartzite.turncoat.res"
    generateResClass = always
}

compose.desktop {
    application {
        mainClass = "com.thequartzite.turncoat.MainKt"
        nativeDistributions {
            // jpackage only builds for the OS it runs on; the AppImage is made on Linux (the Mac job builds the iPad app).
            if (System.getProperty("os.name").lowercase().contains("linux")) targetFormats(TargetFormat.AppImage)
            packageName = "Turncoat"
            packageVersion = appVersion
            description = "Turncoat: survival and transformations, drawn with NovelAI"
            vendor = "Amy Amethyst"
            includeAllModules = true
            linux { iconFile.set(project.file("icon.png")) }
        }
        buildTypes.release.proguard { isEnabled.set(false) }
    }
}
