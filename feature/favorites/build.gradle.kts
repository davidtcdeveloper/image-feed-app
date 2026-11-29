plugins {
    alias(libs.plugins.imagefeed.kmp.feature)
}

kotlin {
    android {
        namespace = "com.example.imagefeed.feature.favorites"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core-database"))
        }
    }
}
