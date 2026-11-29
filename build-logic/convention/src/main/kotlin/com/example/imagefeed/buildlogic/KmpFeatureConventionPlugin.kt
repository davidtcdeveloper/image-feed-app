package com.example.imagefeed.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

class KmpFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("imagefeed.kmp.library")
            pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")
            pluginManager.apply("imagefeed.metro")

            val libs = extensions.getByType(VersionCatalogsExtension::class.java).named("libs")

            extensions.configure(KotlinMultiplatformExtension::class.java) { kmp ->
                kmp.sourceSets.named("commonMain").configure { commonMain ->
                    commonMain.dependencies {
                        api(project(":core-model"))
                        api(project(":core-mvi"))
                        implementation(project(":core-network"))
                        implementation(libs.findLibrary("androidx-lifecycle-viewmodel").orElseThrow())
                        implementation(libs.findLibrary("kotlinx-coroutines-core").orElseThrow())
                        implementation(libs.findBundle("ktor-common").orElseThrow())
                        implementation(libs.findLibrary("kotlin-serialization-json").orElseThrow())
                    }
                }
                kmp.sourceSets.named("commonTest").configure { commonTest ->
                    commonTest.dependencies {
                        implementation(kotlin("test"))
                        implementation(libs.findLibrary("kotlinx-coroutines-test").orElseThrow())
                        implementation(libs.findLibrary("ktor-client-mock").orElseThrow())
                    }
                }
            }
        }
    }
}
