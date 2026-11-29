import com.example.imagefeed.buildlogic.GenerateBuildKonfigTask
import com.example.imagefeed.buildlogic.localPropertyProvider

plugins {
    alias(libs.plugins.imagefeed.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.imagefeed.metro)
}

val generateBuildKonfig =
    tasks.register<GenerateBuildKonfigTask>("generateBuildKonfig") {
        packageName.set("com.example.imagefeed.core.network")
        unsplashApiKey.set(localPropertyProvider("unsplash.api.key"))
        outputDir.set(layout.buildDirectory.dir("generated/source/buildkonfig/commonMain"))
    }

kotlin {
    android {
        namespace = "com.example.imagefeed.core.network"
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateBuildKonfig)
            dependencies {
                api(project(":core-model"))
                api(libs.ktor.client.core)
                implementation(libs.bundles.ktor.common)
                implementation(libs.kotlinx.coroutines.core)
            }
        }

        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }

        appleMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}
