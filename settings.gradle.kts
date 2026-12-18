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
        google()      // androidx / Google artifacts
        mavenCentral()
    }
}

rootProject.name = "Offka_Ai"

include(":app")
