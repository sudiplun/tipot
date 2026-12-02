plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinAndroid) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.sqldelight) apply false
}

// ktor 3.2.0 contains a method name with a space, which D8 rejects below DEX
// 040; 3.2.1+ fixed it. supabase-kt 3.2.0 still requests 3.2.0 transitively.
subprojects {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "io.ktor") {
                useVersion("3.2.4")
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
