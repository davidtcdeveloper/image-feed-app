package com.example.imagefeed.buildlogic

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

class AndroidComposeLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.library")
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
            pluginManager.apply("imagefeed.quality")

            val sdk = androidSdkConfig()

            extensions.configure(LibraryExtension::class.java) { android ->
                android.compileSdk {
                    configureFromCatalog(sdk)
                }
                android.defaultConfig {
                    minSdk = sdk.minSdk
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                }
                android.compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                android.buildFeatures {
                    compose = true
                }
            }

            extensions.configure(KotlinAndroidProjectExtension::class.java) { kotlin ->
                kotlin.jvmToolchain(17)
            }
        }
    }
}
