plugins {
    `java-gradle-plugin`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
}

group = "com.example.imagefeed.buildlogic"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

kotlin {
    jvmToolchain(21)
}

ktlint {
    outputToConsole.set(true)
    ignoreFailures.set(false)
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.kotlin.compose.gradlePlugin)
    compileOnly(libs.kotlin.serialization.gradlePlugin)
    compileOnly(libs.metro.gradlePlugin)
    compileOnly(libs.ktlint.gradlePlugin)
    compileOnly(libs.detekt.gradlePlugin)

    testImplementation(gradleTestKit())
    testImplementation(kotlin("test"))
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

@Suppress("UnstableApiUsage")
val testPluginClasspath =
    configurations.resolvable("testPluginClasspath") {
        extendsFrom(configurations.getByName(JavaPlugin.COMPILE_ONLY_CONFIGURATION_NAME))
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
            attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        }
    }

tasks.withType<org.gradle.plugin.devel.tasks.PluginUnderTestMetadata>().configureEach {
    pluginClasspath.from(testPluginClasspath)
}

gradlePlugin {
    plugins {
        register("quality") {
            id = "imagefeed.quality"
            implementationClass = "com.example.imagefeed.buildlogic.QualityConventionPlugin"
        }
        register("kmpLibrary") {
            id = "imagefeed.kmp.library"
            implementationClass = "com.example.imagefeed.buildlogic.KmpLibraryConventionPlugin"
        }
        register("kmpFeature") {
            id = "imagefeed.kmp.feature"
            implementationClass = "com.example.imagefeed.buildlogic.KmpFeatureConventionPlugin"
        }
        register("metro") {
            id = "imagefeed.metro"
            implementationClass = "com.example.imagefeed.buildlogic.MetroConventionPlugin"
        }
        register("androidApplication") {
            id = "imagefeed.android.application"
            implementationClass = "com.example.imagefeed.buildlogic.AndroidApplicationConventionPlugin"
        }
        register("androidComposeLibrary") {
            id = "imagefeed.android.compose.library"
            implementationClass = "com.example.imagefeed.buildlogic.AndroidComposeLibraryConventionPlugin"
        }
        register("androidTest") {
            id = "imagefeed.android.test"
            implementationClass = "com.example.imagefeed.buildlogic.AndroidTestConventionPlugin"
        }
    }
}
