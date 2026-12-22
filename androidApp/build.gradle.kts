import java.util.Properties

val dotEnv: Map<String, String> =
    listOf(rootProject.file(".env"), rootProject.file("../.env"))
        .firstOrNull { it.isFile }
        ?.readLines()
        ?.mapNotNull { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@mapNotNull null
            val index = trimmed.indexOf('=')
            if (index <= 0) null
            else trimmed.substring(0, index).trim() to trimmed.substring(index + 1).trim()
        }
        ?.toMap()
        .orEmpty()

fun envValue(name: String): String = System.getenv(name) ?: dotEnv[name] ?: ""

val keystoreProperties =
    Properties().apply {
        val file = file("keystore.properties")
        if (file.isFile) file.inputStream().use { load(it) }
    }

val secretAliases =
    mapOf(
        "storeFile" to listOf("storeFile", "STORE_FILE"),
        "storePassword" to listOf("storePassword", "STORE_PASSWORD", "KEYSTORE_PASSWORD"),
        "keyAlias" to listOf("keyAlias", "KEY_ALIAS"),
        "keyPassword" to listOf("keyPassword", "KEY_PASSWORD"),
    )

fun secret(name: String): String? {
    keystoreProperties
        .getProperty(name)
        ?.takeIf { it.isNotBlank() }
        ?.let {
            return it
        }
    for (alias in secretAliases[name].orEmpty()) {
        System.getenv(alias)
            ?.takeIf { it.isNotBlank() }
            ?.let {
                return it
            }
    }
    return null
}

val releaseStoreFile = secret("storeFile")?.let { file(it) }
val hasReleaseSigning =
    releaseStoreFile?.isFile == true &&
        secret("storePassword") != null &&
        secret("keyAlias") != null &&
        secret("keyPassword") != null

val versionNameValue = envValue("VERSION_NAME").ifBlank { "1.0.0" }

val versionCodeValue =
    envValue("VERSION_CODE").toIntOrNull()
        ?: versionNameValue
            .removePrefix("v")
            .split(".")
            .map { it.toIntOrNull() ?: 0 }
            .let { parts ->
                (parts.getOrElse(0) { 0 } * 10000) +
                    (parts.getOrElse(1) { 0 } * 100) +
                    parts.getOrElse(2) { 0 }
            }

val isReleaseBuild =
    gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }

if (isReleaseBuild && !hasReleaseSigning) {
    throw GradleException(
        "Release signing is not configured. Set androidApp/keystore.properties or " +
            "STORE_FILE, storePassword, keyAlias, and keyPassword."
    )
}

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    target { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
}

android {
    namespace = "com.sudiplun.tipot"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    buildFeatures { buildConfig = true }
    defaultConfig {
        applicationId = "com.sudiplun.tipot"
        minSdk = 31
        targetSdk = 36
        versionCode = versionCodeValue
        versionName = versionNameValue
        buildConfigField("String", "SUPABASE_URL", "\"${envValue("SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_KEY", "\"${envValue("SUPABASE_KEY")}\"")
        buildConfigField(
            "String",
            "GOOGLE_WEB_CLIENT_ID",
            "\"${envValue("GOOGLE_WEB_CLIENT_ID")}\"",
        )
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = secret("storePassword")
                keyAlias = secret("keyAlias")
                keyPassword = secret("keyPassword")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
            isShrinkResources = false
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }
}

dependencies {
    implementation(files("libs/tipotcore.aar"))
    implementation(enforcedPlatform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.6")
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.activity.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
}
