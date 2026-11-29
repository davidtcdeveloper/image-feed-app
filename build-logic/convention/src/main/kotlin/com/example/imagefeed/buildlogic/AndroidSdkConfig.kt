package com.example.imagefeed.buildlogic

import com.android.build.api.dsl.CompileSdkSpec
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import java.io.StringReader
import java.util.Properties

internal data class AndroidSdkConfig(
    val compileSdk: Int,
    val compileSdkMinor: Int?,
    val minSdk: Int,
    val targetSdk: Int,
)

internal fun Project.androidSdkConfig(): AndroidSdkConfig {
    val libs = extensions.getByType(VersionCatalogsExtension::class.java).named("libs")

    fun versionInt(alias: String): Int =
        libs
            .findVersion(alias)
            .orElseThrow()
            .requiredVersion
            .toInt()

    return AndroidSdkConfig(
        compileSdk = versionInt("android-compileSdk"),
        compileSdkMinor = versionInt("android-compileSdkMinor").takeIf { it > 0 },
        minSdk = versionInt("android-minSdk"),
        targetSdk = versionInt("android-targetSdk"),
    )
}

internal fun CompileSdkSpec.configureFromCatalog(sdk: AndroidSdkConfig) {
    version =
        release(sdk.compileSdk) {
            minorApiLevel = sdk.compileSdkMinor
        }
}

@Suppress("UnstableApiUsage")
fun Project.localPropertyProvider(key: String): Provider<String> =
    providers
        .fileContents(isolated.rootProject.projectDirectory.file("local.properties"))
        .asText
        .map { content ->
            val properties = Properties()
            properties.load(StringReader(content))
            properties.getProperty(key, "")
        }.orElse("")
