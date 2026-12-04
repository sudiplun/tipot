import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    // `LocalAppLocale` is an expect object, the shape the resources guide
    // uses for the runtime locale; the feature is still marked Beta.
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    jvm()
    // AGP 9: a KMP module configures its Android target through the
    // Android-KMP library plugin; the application entry point lives in
    // `androidApp/`.
    android {
        namespace = "com.sudiplun.notes.shared"
        compileSdk {
            version = release(37) {
                minorApiLevel = 1
            }
        }
        minSdk = 24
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

            // The location picker's map (Android; the desktop fallback is a
            // coordinate form because MapLibre needs Java 25 on the JVM).
            implementation(libs.maplibre.compose)

            // Audio recording and the recording waveform UI.
            implementation(libs.soundscape.player)
            implementation(libs.soundscape.recorder)
            implementation(libs.soundscape.ui.compose)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            // `video_player` + `just_audio` equivalent: ExoPlayer with its
            // built-in transport controls for audio and video notes.
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.ui)
            implementation(compose.preview)
            // One MapLibre render backend for the map surface.
            runtimeOnly(libs.maplibre.runtime.opengl.android)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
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
