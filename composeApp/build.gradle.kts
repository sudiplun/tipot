import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Mirrors `flutter run --dart-define-from-file=.env`: the repo-root `.env` is
// read at configuration time, and an exported variable still wins.
val dotEnv: Map<String, String> = rootProject.file("../.env")
    .takeIf { it.isFile }
    ?.readLines()
    ?.mapNotNull { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@mapNotNull null
        val index = trimmed.indexOf('=')
        if (index <= 0) null else trimmed.substring(0, index).trim() to
            trimmed.substring(index + 1).trim()
    }
    ?.toMap()
    .orEmpty()

fun envValue(name: String): String = System.getenv(name) ?: dotEnv[name] ?: ""

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    jvm()
    androidTarget {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.core)
            implementation(projects.shared.presentation)
            implementation(projects.shared.sync)
            implementation(projects.shared.database)
            implementation(projects.shared.auth)
            implementation(projects.shared.crypto)

            implementation(libs.supabase.auth)
            implementation(libs.supabase.postgrest)
            implementation(libs.supabase.functions)

            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.koin.core)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            // `video_player` + `just_audio` equivalent: ExoPlayer with its
            // built-in transport controls for audio and video notes.
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.ui)
            implementation(compose.preview)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

android {
    namespace = "com.sudiplun.notes"
    compileSdk = 36
    buildFeatures {
        buildConfig = true
    }
    defaultConfig {
        applicationId = "com.sudiplun.notes"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        // Same keys the Flutter app reads through String.fromEnvironment.
        buildConfigField("String", "SUPABASE_URL", "\"${envValue("SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_KEY", "\"${envValue("SUPABASE_KEY")}\"")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.sudiplun.notes.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Deb)
            packageName = "notesafe"
            packageVersion = "1.0.0"
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "com.sudiplun.notes.resources"
    generateResClass = always
}
