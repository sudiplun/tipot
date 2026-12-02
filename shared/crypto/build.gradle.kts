plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidLibrary)
}

kotlin {
    jvm()
    androidTarget {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    sourceSets {
        val commonMain by getting
        val commonTest by getting
        val jvmMain by getting
        val jvmTest by getting
        val androidMain by getting

        // Shared by JVM and Android: both use the LazySodium API but ship
        // different native libsodium binaries (lazysodium-java vs -android).
        val jvmAndroidMain by creating {
            dependsOn(commonMain)
            dependencies {
                compileOnly(libs.lazysodium.java)
                compileOnly(libs.jna)
            }
        }
        jvmMain.dependsOn(jvmAndroidMain)
        androidMain.dependsOn(jvmAndroidMain)

        commonMain.dependencies {
            implementation(projects.shared.core)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        jvmMain.dependencies {
            runtimeOnly(libs.lazysodium.java)
        }
        androidMain.dependencies {
            implementation(libs.lazysodium.android)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.lazysodium.java)
            implementation(libs.kotlinx.serialization.json)
        }
    }
}

android {
    namespace = "com.sudiplun.notes.crypto"
    compileSdk = 36
    defaultConfig {
        minSdk = 24
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
