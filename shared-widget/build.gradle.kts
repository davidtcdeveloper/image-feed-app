import org.jetbrains.kotlin.gradle.plugin.mpp.export.SwiftExportVisibility
import org.jetbrains.kotlin.gradle.swiftexport.ExperimentalSwiftExportDsl

plugins {
    alias(libs.plugins.imagefeed.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.imagefeed.metro)
}

kotlin {
    android {
        namespace = "com.example.imagefeed.widget"
    }

    @OptIn(ExperimentalSwiftExportDsl::class)
    export {
        swift {
            moduleName = "WidgetShared"
            rootPackage = "com.example.imagefeed.widget"
            xcodeIntegration {
                configure(project(":core-model")) {
                    moduleName = "CoreModel"
                    rootPackage = "com.example.imagefeed.model"
                }
                configure(project(":core-network"), SwiftExportVisibility.HIDDEN)
                configure(libs.kotlin.serialization.core, SwiftExportVisibility.HIDDEN)
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core-model"))
            implementation(project(":core-network"))
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlin.serialization.json)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}
