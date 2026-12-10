plugins {
    alias(libs.plugins.imagefeed.kmp.library)
    alias(libs.plugins.imagefeed.metro)
}

kotlin {
    android {
        namespace = "com.example.imagefeed"
    }

    // Configure frameworks for iOS targets
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.framework {
            baseName = "shared"
            isStatic = true
            export(dependencies.project(":core-model"))
            export(dependencies.project(":core-mvi"))
            export(dependencies.project(":feature-details"))
            export(dependencies.project(":feature-favorites"))
            export(dependencies.project(":feature-feed"))
            export(dependencies.project(":feature-search"))
            export(dependencies.project(":feature-collections"))
            export(dependencies.project(":feature-profile"))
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
