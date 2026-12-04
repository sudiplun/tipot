plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidMultiplatformLibrary)
}

kotlin {
    jvm()
    android {
        namespace = "com.sudiplun.notes.crypto"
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
        val commonMain by getting
        val commonTest by getting
        val jvmMain by getting
        val jvmTest by getting
        val androidMain by getting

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
            implementation("com.goterl:lazysodium-android:${libs.versions.lazysodium.get()}") {
                exclude(group = "net.java.dev.jna", module = "jna")
            }
            implementation("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.lazysodium.java)
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
