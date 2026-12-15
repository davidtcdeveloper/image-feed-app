package com.example.imagefeed.buildlogic

import io.gitlab.arturbosch.detekt.Detekt
import io.gitlab.arturbosch.detekt.extensions.DetektExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jlleitschuh.gradle.ktlint.KtlintExtension
import org.jlleitschuh.gradle.ktlint.tasks.BaseKtLintCheckTask

class QualityConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jlleitschuh.gradle.ktlint")
            pluginManager.apply("io.gitlab.arturbosch.detekt")

            extensions.configure(KtlintExtension::class.java) { ktlint ->
                ktlint.android.set(true)
                ktlint.outputToConsole.set(true)
                ktlint.ignoreFailures.set(false)
                ktlint.filter {
                    it.exclude("**/build/**")
                    it.exclude("**/BuildKonfig.kt")
                    it.exclude { element ->
                        element.file.path.contains("generated")
                    }
                }
            }

            tasks.withType(BaseKtLintCheckTask::class.java).configureEach { task ->
                task.exclude("**/build/**")
                task.exclude("**/BuildKonfig.kt")
                task.exclude { element ->
                    element.file.path.contains("generated")
                }
            }

            val detektConfig =
                isolated.rootProject.projectDirectory
                    .file("config/detekt/detekt.yml")
                    .asFile

            extensions.configure(DetektExtension::class.java) { detekt ->
                detekt.buildUponDefaultConfig = true
                if (detektConfig.exists()) {
                    detekt.config.setFrom(detektConfig)
                }
                detekt.ignoreFailures = false
                detekt.source.setFrom(
                    files(
                        "src/commonMain/kotlin",
                        "src/androidMain/kotlin",
                        "src/appleMain/kotlin",
                        "src/iosMain/kotlin",
                        "src/macosMain/kotlin",
                        "src/main/kotlin",
                        "src/main/java",
                    ),
                )
            }

            tasks.withType(Detekt::class.java).configureEach { task ->
                task.buildUponDefaultConfig = true
                if (detektConfig.exists()) {
                    task.config.setFrom(detektConfig)
                }
                task.ignoreFailures = false
                task.exclude("**/build/**")
                task.exclude("**/BuildKonfig.kt")
                task.reports { reports ->
                    reports.xml.required.set(true)
                    reports.html.required.set(true)
                    reports.sarif.required.set(true)
                }
            }

            tasks.matching { it.name == "check" }.configureEach { checkTask ->
                checkTask.dependsOn(tasks.matching { it.name == "detektMetadataCommonMain" })
            }
        }
    }
}
