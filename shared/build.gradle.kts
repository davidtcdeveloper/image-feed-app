import org.jetbrains.kotlin.gradle.plugin.mpp.export.SwiftExportVisibility
import org.jetbrains.kotlin.gradle.swiftexport.ExperimentalSwiftExportDsl

plugins {
    alias(libs.plugins.imagefeed.kmp.library)
    alias(libs.plugins.imagefeed.metro)
}

kotlin {
    android {
        namespace = "com.example.imagefeed"
    }

    @OptIn(ExperimentalSwiftExportDsl::class)
    export {
        swift {
            moduleName = "Shared"
            rootPackage = "com.example.imagefeed.di"
            xcodeIntegration {
                configure(project(":core-model")) {
                    moduleName = "CoreModel"
                    rootPackage = "com.example.imagefeed.model"
                }
                configure(project(":core-mvi")) {
                    moduleName = "CoreMvi"
                    rootPackage = "com.example.imagefeed.presentation.mvi"
                }
                configure(project(":feature-feed")) {
                    moduleName = "FeatureFeed"
                    rootPackage = "com.example.imagefeed.presentation.feed"
                }
                configure(project(":feature-details")) {
                    moduleName = "FeatureDetails"
                    rootPackage = "com.example.imagefeed.presentation.details"
                }
                configure(project(":feature-favorites")) {
                    moduleName = "FeatureFavorites"
                    rootPackage = "com.example.imagefeed.presentation.favorites"
                }
                configure(project(":feature-search")) {
                    moduleName = "FeatureSearch"
                    rootPackage = "com.example.imagefeed.presentation.search"
                }
                configure(project(":feature-collections")) {
                    moduleName = "FeatureCollections"
                    rootPackage = "com.example.imagefeed.presentation.collections"
                }
                configure(project(":feature-profile")) {
                    moduleName = "FeatureProfile"
                    rootPackage = "com.example.imagefeed.presentation.profile"
                }
                configure(project(":core-agent"), SwiftExportVisibility.HIDDEN)
                configure(project(":core-database"), SwiftExportVisibility.HIDDEN)
                configure(project(":core-network"), SwiftExportVisibility.HIDDEN)
                configure(libs.ktor.client.core, SwiftExportVisibility.HIDDEN)
                configure(libs.androidx.lifecycle.viewmodel, SwiftExportVisibility.HIDDEN)
                configure(libs.kotlin.serialization.core, SwiftExportVisibility.HIDDEN)
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core-model"))
            api(project(":core-mvi"))
            implementation(project(":core-agent"))
            implementation(project(":core-database"))
            implementation(project(":core-network"))
            api(project(":feature-details"))
            api(project(":feature-favorites"))
            api(project(":feature-feed"))
            api(project(":feature-search"))
            api(project(":feature-collections"))
            api(project(":feature-profile"))

            // Lifecycle ViewModel (KMP)
            implementation(libs.androidx.lifecycle.viewmodel)

            // Coroutines, Serialization & HTTP
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlin.serialization.json)
            implementation(libs.ktor.client.core)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}
