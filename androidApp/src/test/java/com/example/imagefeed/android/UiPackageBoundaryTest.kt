package com.example.imagefeed.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UiPackageBoundaryTest {
    private val androidMainRoot: File by lazy {
        val candidates =
            listOf(
                File("src/main/java/com/example/imagefeed/android"),
                File("androidApp/src/main/java/com/example/imagefeed/android"),
            )
        candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate androidApp main source root from ${File(".").absolutePath}")
    }

    private fun kotlinFilesUnder(relativeDir: String): List<File> {
        val dir = File(androidMainRoot, relativeDir)
        if (!dir.exists()) return emptyList()
        return dir
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .toList()
    }

    private fun extractImports(file: File): List<String> =
        file
            .readLines()
            .map { it.trim() }
            .filter { it.startsWith("import ") }
            .map { it.removePrefix("import ").substringBefore(" as ").trim() }

    @Test
    fun rootPackageContainsOnlyApplicationAndActivities() {
        val rootKotlinFiles =
            androidMainRoot
                .listFiles()
                ?.filter { it.isFile && it.extension == "kt" }
                ?.map { it.name }
                ?.sorted()
                .orEmpty()
        assertEquals(
            listOf("ImageFeedApplication.kt", "MainActivity.kt", "PhotoDetailActivity.kt"),
            rootKotlinFiles,
        )
    }

    @Test
    fun featuresHaveNoCrossFeatureImportsAndNoRouteOrDiLeakage() {
        val featuresDir = File(androidMainRoot, "features")
        assertTrue(featuresDir.isDirectory, "Expected features/ directory to exist")
        val featureDirs =
            featuresDir
                .listFiles()
                ?.filter { it.isDirectory }
                ?.sortedBy { it.name }
                .orEmpty()
        assertEquals(
            listOf("collections", "favorites", "feed", "profile", "search"),
            featureDirs.map { it.name },
        )

        val violations = mutableListOf<String>()
        for (dir in featureDirs) {
            for (file in kotlinFilesUnder("features/${dir.name}")) {
                violations += collectFeatureFileViolations(currentFeature = dir.name, file = file)
            }
        }
        assertTrue(violations.isEmpty(), "Feature boundary violations:\n${violations.joinToString("\n")}")
    }

    private fun collectFeatureFileViolations(
        currentFeature: String,
        file: File,
    ): List<String> {
        val violations = mutableListOf<String>()
        val featurePackagePrefix = "com.example.imagefeed.android.features."
        val content = file.readText()
        for (imp in extractImports(file)) {
            if (imp.startsWith(featurePackagePrefix)) {
                val importedFeature = imp.removePrefix(featurePackagePrefix).substringBefore('.')
                if (importedFeature != currentFeature) {
                    violations += "${file.name}: cross-feature import '$imp'"
                }
            }
            if (imp.startsWith("com.example.imagefeed.android.navigation")) {
                violations += "${file.name}: navigation import '$imp'"
            }
            if (imp == "androidx.navigation3.runtime.NavKey") {
                violations += "${file.name}: NavKey import '$imp'"
            }
            if (imp.startsWith("com.example.imagefeed.di.MetroHelper")) {
                violations += "${file.name}: MetroHelper import '$imp'"
            }
        }
        if (content.contains("MetroHelper")) {
            violations += "${file.name}: direct MetroHelper reference"
        }
        if (content.contains("AppRoute")) {
            violations += "${file.name}: direct AppRoute reference"
        }
        return violations
    }
}
