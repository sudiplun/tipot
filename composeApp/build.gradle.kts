import org.jetbrains.compose.desktop.application.dsl.TargetFormat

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

val desktopConfigDir = layout.buildDirectory.dir("generated/desktopConfig/kotlin")

val generateDesktopBuildConfig by
    tasks.registering {
        val outDir = desktopConfigDir
        val url = envValue("SUPABASE_URL")
        val key = envValue("SUPABASE_KEY")
        inputs.property("supabaseUrl", url)
        inputs.property("supabaseKey", key)
        outputs.dir(outDir)
        doLast {
            val file = outDir.get().file("com/sudiplun/notes/DesktopBuildConfig.kt").asFile
            file.parentFile.mkdirs()
            file.writeText(
                """
                package com.sudiplun.notes

                internal object DesktopBuildConfig {
                    const val SUPABASE_URL: String = "${url.replace("\"", "\\\"")}"
                    const val SUPABASE_KEY: String = "${key.replace("\"", "\\\"")}"
                }
                """
                    .trimIndent() + "\n"
            )
        }
    }

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    jvm()
    android {
        namespace = "com.sudiplun.notes.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 31
        androidResources { enable = true }
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.shared.core)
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
            implementation(libs.compose.icons)

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.koin.core)

            implementation(libs.maplibre.compose)

            implementation(libs.soundscape.player)
            implementation(libs.soundscape.recorder)
            implementation(libs.soundscape.ui.compose)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.ui)
            implementation(compose.preview)
            runtimeOnly(libs.maplibre.runtime.opengl.android)
        }
        jvmMain {
            kotlin.srcDir(desktopConfigDir)
            kotlin.srcDir(
                layout.buildDirectory.dir(
                    "generated/compose/resourceGenerator/kotlin/jvmMainResourceAccessors"
                )
            )
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.kotlinx.serialization.json)
            }
        }
        commonTest.dependencies { implementation(libs.kotlin.test) }
    }
}

compose.desktop {
    application {
        mainClass = "com.sudiplun.notes.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Deb)
            packageName = "tipot"
            packageVersion = "1.0.0"
            modules("java.sql")
            linux {
                iconFile.set(project.file("src/jvmMain/composeResources/drawable/tipot_icon.png"))
            }
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "com.sudiplun.notes.resources"
    generateResClass = always
}

tasks.named("compileKotlinJvm") {
    dependsOn(generateDesktopBuildConfig, "generateResourceAccessorsForJvmMain")
}

val packageLinuxAppImage by
    tasks.registering {
        group = "compose desktop"
        description = "Package the Linux distributable into a single-file .AppImage."
        dependsOn("createDistributable")
        val appDir = layout.buildDirectory.dir("compose/binaries/main/appdir")
        val distDir = layout.buildDirectory.dir("compose/binaries/main/app/tipot")
        val outFile =
            layout.buildDirectory.file("compose/binaries/main/appimage/tipot-1.0.0-x86_64.AppImage")
        inputs.dir(distDir)
        outputs.file(outFile)
        doLast {
            val dir = appDir.get().asFile
            val src = distDir.get().asFile
            val out = outFile.get().asFile
            dir.deleteRecursively()
            dir.mkdirs()
            check(
                ProcessBuilder("cp", "-a", "${src.absolutePath}/.", dir.absolutePath)
                    .inheritIO()
                    .start()
                    .waitFor() == 0
            ) {
                "cp -a failed"
            }

            val appRun = dir.resolve("AppRun")
            appRun.writeText(
                """
                #!/bin/sh
                HERE="${'$'}(dirname "${'$'}(readlink -f "${'$'}0")")"
                exec "${'$'}HERE/bin/tipot" "${'$'}@"
                """
                    .trimIndent() + "\n"
            )
            appRun.setExecutable(true, false)

            dir.resolve("tipot.desktop")
                .writeText(
                    """
                    [Desktop Entry]
                    Type=Application
                    Name=Tipot
                    Exec=tipot
                    Icon=tipot
                    Categories=Utility;
                    """
                        .trimIndent() + "\n"
                )

            val icon = src.resolve("lib/tipot.png")
            if (icon.isFile) {
                icon.copyTo(dir.resolve("tipot.png"), overwrite = true)
            }

            out.parentFile.mkdirs()
            val proc =
                ProcessBuilder("appimagetool", dir.absolutePath, out.absolutePath)
                    .apply {
                        environment()["ARCH"] = "x86_64"
                        inheritIO()
                    }
                    .start()
            check(proc.waitFor() == 0) { "appimagetool failed" }
        }
    }
