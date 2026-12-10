@file:Suppress("UnstableApiUsage")

pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.google\\.android.*")
                includeGroupByRegex("com\\.google\\.testing\\.platform.*")
            }
        }
        gradlePluginPortal {
            content {
                includeGroupByRegex("org\\.jlleitschuh\\.gradle.*")
                includeGroupByRegex("io\\.gitlab\\.arturbosch\\.detekt.*")
                includeGroupByRegex("com\\.google\\.devtools\\.ksp.*")
            }
        }
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.google\\.android.*")
                includeGroupByRegex("com\\.google\\.testing\\.platform.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "image-feed-app"

include(":core-agent")
project(":core-agent").projectDir = file("core/agent")
include(":core-database")
project(":core-database").projectDir = file("core/database")
include(":core-model")
project(":core-model").projectDir = file("core/model")
include(":core-mvi")
project(":core-mvi").projectDir = file("core/mvi")
include(":core-network")
project(":core-network").projectDir = file("core/network")

include(":feature-details")
project(":feature-details").projectDir = file("feature/details")
include(":feature-favorites")
project(":feature-favorites").projectDir = file("feature/favorites")
include(":feature-feed")
project(":feature-feed").projectDir = file("feature/feed")
include(":feature-search")
project(":feature-search").projectDir = file("feature/search")
include(":feature-collections")
project(":feature-collections").projectDir = file("feature/collections")
include(":feature-profile")
project(":feature-profile").projectDir = file("feature/profile")

include(":shared")
include(":shared-widget")
include(":android-core-ui")
project(":android-core-ui").projectDir = file("android/core-ui")
include(":android-feature-details")
project(":android-feature-details").projectDir = file("android/feature-details")
include(":androidApp")
include(":benchmark")

