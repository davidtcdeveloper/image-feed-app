plugins {
    alias(libs.plugins.imagefeed.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.imagefeed.metro)
}

kotlin {
    android {
        namespace = "com.example.imagefeed.widget"
    }

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.framework {
            baseName = "WidgetShared"
            isStatic = true
            export(dependencies.project(":core-model"))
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
