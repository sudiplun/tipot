plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinAndroid) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.sqldelight) apply false
}

// supabase-kt and the modules must agree on one Ktor version.
subprojects {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "io.ktor") {
                useVersion(libs.versions.ktor.get())
            }
        }
    }
}

tasks.register("testAll") {
    group = "verification"
    description = "Run all JVM unit tests across modules."
    dependsOn(
        ":shared:core:jvmTest",
        ":shared:crypto:jvmTest",
        ":shared:database:jvmTest",
        ":shared:sync:jvmTest",
        ":shared:auth:jvmTest",
    )
}
