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

rootProject.name = "StarAtlas"
include(
    ":app",
    ":core:model",
    ":core:network",
    ":core:data",
    ":core:designsystem",
    ":feature:onboarding",
    ":feature:feed",
    ":feature:detail",
    ":feature:download",
    ":feature:settings",
)
