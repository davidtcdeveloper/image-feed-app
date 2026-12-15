package com.example.imagefeed.buildlogic

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConventionPluginsTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `quality convention plugin wires ktlint and detekt with configuration cache`() {
        val projectDir = tempDir.resolve("quality-fixture")
        initRootFixture(
            projectDir = projectDir,
            includes = listOf(":lib"),
        )

        val libDir = projectDir.resolve("lib")
        Files.createDirectories(libDir.resolve("src/main/kotlin/com/example"))
        Files.writeString(
            libDir.resolve("build.gradle.kts"),
            """
            plugins {
                alias(libs.plugins.kotlin.jvm)
                id("imagefeed.quality")
            }
            """.trimIndent() + "\n",
        )
        Files.writeString(
            libDir.resolve("src/main/kotlin/com/example/Sample.kt"),
            """
            package com.example

            fun greet(name: String): String = "hello " + name
            """.trimIndent() + "\n",
        )

        val first =
            runner(projectDir, ":lib:ktlintCheck", ":lib:detekt", "--configuration-cache")
                .build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":lib:ktlintCheck")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":lib:detekt")?.outcome)

        val second =
            runner(projectDir, ":lib:ktlintCheck", ":lib:detekt", "--configuration-cache")
                .build()
        assertTrue(
            second.output.contains("Reusing configuration cache"),
            "Expected configuration cache reuse on second run, got:\n${second.output}",
        )
    }

    @Test
    fun `quality convention plugin scans commonMain with detekt and fails on violation`() {
        val projectDir = tempDir.resolve("detekt-kmp-fixture")
        initRootFixture(
            projectDir = projectDir,
            includes = listOf(":mod"),
            includeSdkLocalProperty = true,
        )

        writeMinimalKmpModule(
            moduleDir = projectDir.resolve("mod"),
            namespace = "com.example.mod",
            pluginId = "imagefeed.kmp.library",
            sourceSubdir = "com/example/mod",
            sourceFile = "Violation.kt",
            sourceContent =
                """
                package com.example.mod

                class Sample {
                    private fun unusedHelper(): Int = 42
                }
                """.trimIndent() + "\n",
        )

        val result =
            runner(projectDir, ":mod:detekt")
                .withEnvironment(withAndroidHomeEnv())
                .buildAndFail()
        assertTrue(
            result.output.contains("UnusedPrivateMember"),
            "Expected Detekt to scan commonMain and fail on UnusedPrivateMember, got:\n${result.output}",
        )
    }

    @Test
    fun `metro convention plugin applies metro with expected defaults`() {
        val projectDir = tempDir.resolve("metro-fixture")
        initRootFixture(
            projectDir = projectDir,
            includes = listOf(":mod"),
            includeSdkLocalProperty = true,
        )

        val modDir = projectDir.resolve("mod")
        Files.createDirectories(modDir.resolve("src/commonMain/kotlin/com/example"))
        Files.writeString(
            modDir.resolve("build.gradle.kts"),
            """
            import dev.zacsweers.metro.gradle.MetroPluginExtension

            plugins {
                id("imagefeed.kmp.library")
                id("imagefeed.metro")
            }

            kotlin {
                android {
                    namespace = "com.example.mod"
                }
            }

            val metroExt = extensions.getByType(MetroPluginExtension::class.java)
            tasks.register("verifyMetroDefaults") {
                group = "verification"
                description = "Prints Metro defaults"
                val enabledProvider = metroExt.enabled
                val debugProvider = metroExt.debug
                doLast {
                    println("METRO_ENABLED=${'$'}{enabledProvider.get()}")
                    println("METRO_DEBUG=${'$'}{debugProvider.get()}")
                }
            }
            """.trimIndent() + "\n",
        )

        val result = runner(projectDir, ":mod:verifyMetroDefaults").build()
        assertTrue(result.output.contains("METRO_ENABLED=true"), result.output)
        assertTrue(result.output.contains("METRO_DEBUG=false"), result.output)
    }

    @Test
    fun `kmp library and feature plugins wire dependencies and lazy buildkonfig task`() {
        val projectDir = tempDir.resolve("kmp-feature-fixture")
        initRootFixture(
            projectDir = projectDir,
            includes = listOf(":core-model", ":core-mvi", ":core-network", ":feature-sample"),
            includeSdkLocalProperty = false,
            extraLocalProperties = "unsplash.api.key=test-unsplash-key",
        )

        writeMinimalKmpModule(
            projectDir.resolve("core-model"),
            namespace = "com.example.imagefeed.core.model",
            pluginId = "imagefeed.kmp.library",
            sourceSubdir = "com/example/imagefeed/model",
            sourceFile = "ModelMarker.kt",
            sourceContent = "package com.example.imagefeed.model\n\nclass ModelMarker\n",
        )
        writeMinimalKmpModule(
            projectDir.resolve("core-mvi"),
            namespace = "com.example.imagefeed.core.mvi",
            pluginId = "imagefeed.kmp.library",
            sourceSubdir = "com/example/imagefeed/mvi",
            sourceFile = "MviMarker.kt",
            sourceContent = "package com.example.imagefeed.mvi\n\nclass MviMarker\n",
        )

        val networkDir = projectDir.resolve("core-network")
        Files.createDirectories(networkDir.resolve("src/commonMain/kotlin/com/example/imagefeed/core/network"))
        Files.writeString(
            networkDir.resolve("build.gradle.kts"),
            """
            import com.example.imagefeed.buildlogic.GenerateBuildKonfigTask
            import com.example.imagefeed.buildlogic.localPropertyProvider

            plugins {
                id("imagefeed.kmp.library")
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
                        }
                    }
                }
            }
            """.trimIndent() + "\n",
        )
        Files.writeString(
            networkDir.resolve("src/commonMain/kotlin/com/example/imagefeed/core/network/NetworkMarker.kt"),
            """
            package com.example.imagefeed.core.network

            fun readKey(): String = BuildKonfig.UNSPLASH_API_KEY
            """.trimIndent() + "\n",
        )

        val featureDir = projectDir.resolve("feature-sample")
        Files.createDirectories(featureDir.resolve("src/commonMain/kotlin/com/example/imagefeed/feature/sample"))
        Files.createDirectories(featureDir.resolve("src/commonTest/kotlin/com/example/imagefeed/feature/sample"))
        Files.writeString(
            featureDir.resolve("build.gradle.kts"),
            """
            plugins {
                id("imagefeed.kmp.feature")
            }

            kotlin {
                android {
                    namespace = "com.example.imagefeed.feature.sample"
                }
            }
            """.trimIndent() + "\n",
        )
        Files.writeString(
            featureDir.resolve("src/commonMain/kotlin/com/example/imagefeed/feature/sample/SampleFeature.kt"),
            """
            package com.example.imagefeed.feature.sample

            import androidx.lifecycle.ViewModel
            import com.example.imagefeed.core.network.readKey
            import com.example.imagefeed.model.ModelMarker
            import com.example.imagefeed.mvi.MviMarker
            import io.ktor.client.HttpClient
            import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
            import kotlinx.coroutines.flow.MutableStateFlow
            import kotlinx.serialization.Serializable

            @Serializable
            data class SampleState(val label: String)

            class SampleFeature(
                val model: ModelMarker,
                val mvi: MviMarker,
            ) : ViewModel() {
                val flow = MutableStateFlow(SampleState(readKey()))

                fun configureClient(client: HttpClient): HttpClient =
                    client.config {
                        install(ContentNegotiation)
                    }
            }
            """.trimIndent() + "\n",
        )
        Files.writeString(
            featureDir.resolve("src/commonTest/kotlin/com/example/imagefeed/feature/sample/SampleFeatureTest.kt"),
            """
            package com.example.imagefeed.feature.sample

            import com.example.imagefeed.model.ModelMarker
            import com.example.imagefeed.mvi.MviMarker
            import io.ktor.client.HttpClient
            import io.ktor.client.engine.mock.MockEngine
            import io.ktor.client.engine.mock.respondOk
            import kotlinx.coroutines.test.runTest
            import kotlin.test.Test
            import kotlin.test.assertEquals

            class SampleFeatureTest {
                @Test
                fun `feature wires commonMain and commonTest dependencies`() =
                    runTest {
                        val feature = SampleFeature(ModelMarker(), MviMarker())
                        assertEquals("test-unsplash-key", feature.flow.value.label)
                        val client = feature.configureClient(HttpClient(MockEngine { respondOk("ok") }))
                        client.close()
                    }
            }
            """.trimIndent() + "\n",
        )

        val env = withAndroidHomeEnv()
        val buildResult =
            runner(
                projectDir,
                ":core-network:generateBuildKonfig",
                ":feature-sample:testAndroidHostTest",
                "--configuration-cache",
            ).withEnvironment(env).build()

        assertEquals(TaskOutcome.SUCCESS, buildResult.task(":core-network:generateBuildKonfig")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, buildResult.task(":feature-sample:testAndroidHostTest")?.outcome)

        val cachedResult =
            runner(
                projectDir,
                ":core-network:generateBuildKonfig",
                ":feature-sample:testAndroidHostTest",
                "--configuration-cache",
            ).withEnvironment(env).build()
        assertTrue(
            cachedResult.output.contains("Reusing configuration cache"),
            "Expected configuration cache reuse with unchanged local.properties, got:\n${cachedResult.output}",
        )

        val generatedFile =
            networkDir.resolve(
                "build/generated/source/buildkonfig/commonMain/com/example/imagefeed/core/network/BuildKonfig.kt",
            )
        assertTrue(Files.exists(generatedFile), "Expected BuildKonfig.kt to be generated")
        val generatedText = Files.readString(generatedFile)
        assertTrue(generatedText.contains("val UNSPLASH_API_KEY: String = \"test-unsplash-key\""), generatedText)

        // Verify escaping of special characters in BuildKonfig string literal
        Files.writeString(
            projectDir.resolve("local.properties"),
            "unsplash.api.key=abc\\\\\"\\\$def\n",
        )
        val escapedResult =
            runner(projectDir, ":core-network:generateBuildKonfig", "--configuration-cache")
                .withEnvironment(env)
                .build()
        assertEquals(TaskOutcome.SUCCESS, escapedResult.task(":core-network:generateBuildKonfig")?.outcome)
        val escapedText = Files.readString(generatedFile)
        assertTrue(
            escapedText.contains("val UNSPLASH_API_KEY: String = \"abc\\\\\\\"\\\$def\""),
            "Expected escaped Kotlin string literal, got:\n$escapedText",
        )

        // Verify fallback to empty string when local.properties is deleted
        Files.deleteIfExists(projectDir.resolve("local.properties"))
        val fallbackResult =
            runner(projectDir, ":core-network:generateBuildKonfig", "--configuration-cache")
                .withEnvironment(env)
                .build()
        assertEquals(TaskOutcome.SUCCESS, fallbackResult.task(":core-network:generateBuildKonfig")?.outcome)
        val fallbackText = Files.readString(generatedFile)
        assertTrue(fallbackText.contains("val UNSPLASH_API_KEY: String = \"\""), fallbackText)
        assertFalse(fallbackText.contains("test-unsplash-key"), fallbackText)
    }

    @Test
    fun `android application and test convention plugins configure sdk and lazy manifest placeholders`() {
        val projectDir = tempDir.resolve("android-fixture")
        initRootFixture(
            projectDir = projectDir,
            includes = listOf(":androidApp", ":benchmark"),
            includeSdkLocalProperty = true,
            extraLocalProperties = "google.maps.api.key=test-maps-key",
        )

        val appDir = projectDir.resolve("androidApp")
        Files.createDirectories(appDir.resolve("src/main"))
        Files.writeString(
            appDir.resolve("src/main/AndroidManifest.xml"),
            """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application>
                    <meta-data
                        android:name="com.google.android.geo.API_KEY"
                        android:value="${'$'}{GOOGLE_MAPS_API_KEY}" />
                </application>
            </manifest>
            """.trimIndent() + "\n",
        )
        Files.writeString(
            appDir.resolve("build.gradle.kts"),
            """
            import com.android.build.api.dsl.ApplicationExtension
            import com.android.build.api.variant.ApplicationAndroidComponentsExtension
            import com.example.imagefeed.buildlogic.localPropertyProvider

            plugins {
                id("imagefeed.android.application")
            }

            val mapsKey = localPropertyProvider("google.maps.api.key")

            configure<ApplicationExtension> {
                namespace = "com.example.imagefeed.android"
                defaultConfig {
                    applicationId = "com.example.imagefeed.android"
                    versionCode = 1
                    versionName = "1.0"
                }
            }

            configure<ApplicationAndroidComponentsExtension> {
                onVariants { variant ->
                    variant.manifestPlaceholders.put("GOOGLE_MAPS_API_KEY", mapsKey)
                }
            }
            """.trimIndent() + "\n",
        )

        val benchmarkDir = projectDir.resolve("benchmark")
        Files.createDirectories(benchmarkDir.resolve("src/main"))
        Files.writeString(
            benchmarkDir.resolve("src/main/AndroidManifest.xml"),
            "<manifest />\n",
        )
        Files.writeString(
            benchmarkDir.resolve("build.gradle.kts"),
            """
            plugins {
                id("imagefeed.android.test")
            }

            android {
                namespace = "com.example.imagefeed.benchmark"
                targetProjectPath = ":androidApp"
            }
            """.trimIndent() + "\n",
        )

        val env = withAndroidHomeEnv()
        val result =
            runner(
                projectDir,
                ":androidApp:processDebugMainManifest",
                ":benchmark:processDebugManifest",
                ":benchmark:ktlintCheck",
                "--configuration-cache",
            ).withEnvironment(env).build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":androidApp:processDebugMainManifest")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":benchmark:processDebugManifest")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":benchmark:ktlintCheck")?.outcome)

        val mergedManifest =
            appDir.resolve("build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml")
        assertTrue(Files.exists(mergedManifest), "Expected merged AndroidManifest.xml")
        assertTrue(
            Files.readString(mergedManifest).contains("test-maps-key"),
            "Expected GOOGLE_MAPS_API_KEY placeholder to resolve from local.properties",
        )

        // Verify fallback when local.properties is absent
        Files.deleteIfExists(projectDir.resolve("local.properties"))
        val fallbackResult =
            runner(
                projectDir,
                ":androidApp:processDebugMainManifest",
                "--configuration-cache",
            ).withEnvironment(env).build()
        assertEquals(TaskOutcome.SUCCESS, fallbackResult.task(":androidApp:processDebugMainManifest")?.outcome)
        assertFalse(Files.readString(mergedManifest).contains("test-maps-key"))
    }

    @Test
    fun `android compose library convention plugin configures compose library with configuration cache`() {
        val projectDir = tempDir.resolve("android-compose-library-fixture")
        initRootFixture(
            projectDir = projectDir,
            includes = listOf(":android-core-ui"),
            includeSdkLocalProperty = true,
        )

        val libDir = projectDir.resolve("android-core-ui")
        Files.createDirectories(libDir.resolve("src/main/kotlin/com/example/coreui"))
        Files.writeString(
            libDir.resolve("build.gradle.kts"),
            """
            plugins {
                id("imagefeed.android.compose.library")
            }

            android {
                namespace = "com.example.imagefeed.android.core.ui"
            }

            dependencies {
                implementation(platform(libs.androidx.compose.bom))
                implementation(libs.androidx.compose.ui)
            }
            """.trimIndent() + "\n",
        )
        Files.writeString(
            libDir.resolve("src/main/kotlin/com/example/coreui/Greeting.kt"),
            """
            package com.example.coreui

            import androidx.compose.runtime.Composable

            @Composable
            fun greeting(value: Int): Int = value + 1
            """.trimIndent() + "\n",
        )

        val env = withAndroidHomeEnv()
        val first =
            runner(
                projectDir,
                ":android-core-ui:compileDebugKotlin",
                ":android-core-ui:ktlintCheck",
                ":android-core-ui:detekt",
                "--configuration-cache",
            ).withEnvironment(env).build()

        assertEquals(TaskOutcome.SUCCESS, first.task(":android-core-ui:compileDebugKotlin")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":android-core-ui:ktlintCheck")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, first.task(":android-core-ui:detekt")?.outcome)

        val second =
            runner(
                projectDir,
                ":android-core-ui:compileDebugKotlin",
                ":android-core-ui:ktlintCheck",
                ":android-core-ui:detekt",
                "--configuration-cache",
            ).withEnvironment(env).build()
        assertTrue(
            second.output.contains("Reusing configuration cache"),
            "Expected configuration cache reuse on second run, got:\n${second.output}",
        )
    }

    private fun initRootFixture(
        projectDir: Path,
        includes: List<String>,
        includeSdkLocalProperty: Boolean = false,
        extraLocalProperties: String? = null,
    ) {
        Files.createDirectories(projectDir.resolve("gradle"))
        Files.copy(findCatalogFile(), projectDir.resolve("gradle/libs.versions.toml"))

        val jdkPaths = findGradleJdkHomes()
        val jdkProperty =
            if (jdkPaths.isNotEmpty()) {
                "\norg.gradle.java.installations.paths=${jdkPaths.joinToString(",")}"
            } else {
                ""
            }
        Files.writeString(
            projectDir.resolve("gradle.properties"),
            """
            org.gradle.jvmargs=-Dfile.encoding=UTF-8
            org.gradle.configuration-cache=true
            android.useAndroidX=true
            android.newDsl=true
            android.builtInKotlin=true
            kotlin.mpp.applyDefaultHierarchyTemplate=true
            """.trimIndent() + jdkProperty + "\n",
        )

        val localPropsLines = mutableListOf<String>()
        if (includeSdkLocalProperty) {
            findAndroidSdkDir()?.let { sdk ->
                localPropsLines += "sdk.dir=${sdk.replace("\\", "\\\\")}"
            }
        }
        if (extraLocalProperties != null) {
            localPropsLines += extraLocalProperties
        }
        if (localPropsLines.isNotEmpty()) {
            Files.writeString(
                projectDir.resolve("local.properties"),
                localPropsLines.joinToString("\n") + "\n",
            )
        }

        val includeStatements = includes.joinToString("\n") { "include(\"$it\")" }
        Files.writeString(
            projectDir.resolve("settings.gradle.kts"),
            """
            pluginManagement {
                repositories {
                    google {
                        content {
                            includeGroupByRegex("com\\.android.*")
                            includeGroupByRegex("androidx.*")
                            includeGroupByRegex("com\\.google\\.android.*")
                            includeGroupByRegex("com\\.google\\.testing\\.platform.*")
                        }
                    }
                    gradlePluginPortal {
                        content {
                            includeGroupByRegex("org\\.jlleitschuh\\.gradle.*")
                            includeGroupByRegex("io\\.gitlab\\.arturbosch\\.detekt.*")
                        }
                    }
                    mavenCentral()
                }
            }

            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    google {
                        content {
                            includeGroupByRegex("com\\.android.*")
                            includeGroupByRegex("androidx.*")
                            includeGroupByRegex("com\\.google\\.android.*")
                            includeGroupByRegex("com\\.google\\.testing\\.platform.*")
                        }
                    }
                    mavenCentral()
                }
            }

            rootProject.name = "testkit-fixture"
            $includeStatements
            """.trimIndent() + "\n",
        )

        Files.writeString(
            projectDir.resolve("build.gradle.kts"),
            "// Plugins provided by GradleRunner.withPluginClasspath()\n",
        )
    }

    private fun writeMinimalKmpModule(
        moduleDir: Path,
        namespace: String,
        pluginId: String,
        sourceSubdir: String,
        sourceFile: String,
        sourceContent: String,
    ) {
        Files.createDirectories(moduleDir.resolve("src/commonMain/kotlin/$sourceSubdir"))
        Files.writeString(
            moduleDir.resolve("build.gradle.kts"),
            """
            plugins {
                id("$pluginId")
            }

            kotlin {
                android {
                    namespace = "$namespace"
                }
            }
            """.trimIndent() + "\n",
        )
        Files.writeString(
            moduleDir.resolve("src/commonMain/kotlin/$sourceSubdir/$sourceFile"),
            sourceContent,
        )
    }

    private fun runner(
        projectDir: Path,
        vararg args: String,
    ): GradleRunner =
        GradleRunner
            .create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath()
            .withArguments(*args)

    private fun findCatalogFile(): Path {
        var current: Path? = Path.of("").toAbsolutePath()
        while (current != null) {
            val candidate = current.resolve("gradle/libs.versions.toml")
            if (Files.exists(candidate)) return candidate
            current = current.parent
        }
        error("Could not locate gradle/libs.versions.toml from ${Path.of("").toAbsolutePath()}")
    }

    private fun findAndroidSdkDir(): String? {
        val fromEnv = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
        if (!fromEnv.isNullOrBlank() && File(fromEnv).isDirectory) return fromEnv
        val defaultMac = File(System.getProperty("user.home"), "Library/Android/sdk")
        return defaultMac.takeIf { it.isDirectory }?.absolutePath
    }

    private fun findGradleJdkHomes(): List<String> {
        val gradleUserHome =
            System.getenv("GRADLE_USER_HOME")?.let(Path::of)
                ?: Path.of(System.getProperty("user.home"), ".gradle")
        val jdksDir = gradleUserHome.resolve("jdks")
        if (!Files.isDirectory(jdksDir)) return emptyList()
        return Files.walk(jdksDir, 4).use { stream ->
            stream
                .filter { Files.isDirectory(it) && it.endsWith("Contents/Home") }
                .map { it.toAbsolutePath().toString() }
                .toList()
        }
    }

    private fun withAndroidHomeEnv(): Map<String, String> {
        val env = System.getenv().toMutableMap()
        findAndroidSdkDir()?.let { env["ANDROID_HOME"] = it }
        return env
    }
}
