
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
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    target {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

android {
    namespace = "com.sudiplun.notes"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    buildFeatures {
        buildConfig = true
    }
    defaultConfig {
        applicationId = "com.sudiplun.notes"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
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

dependencies {
    implementation(projects.composeApp)
    implementation(projects.shared.sync)
    implementation(libs.soundscape.recorder)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.activity.core)
}
