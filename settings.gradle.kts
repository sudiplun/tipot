pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ntsapp-kmp"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":androidApp")

include(":composeApp")

include(":shared:core")

include(":shared:crypto")

include(":shared:database")

include(":shared:sync")

include(":shared:auth")

include(":shared:presentation")
