package com.example.imagefeed.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.io.File

@CacheableTask
abstract class GenerateBuildKonfigTask : DefaultTask() {
    init {
        group = "build"
        description = "Generates BuildKonfig Kotlin source from Gradle providers."
    }

    @get:Input
    abstract val packageName: Property<String>

    @get:Input
    abstract val unsplashApiKey: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val outRoot = outputDir.get().asFile
        outRoot.deleteRecursively()

        val pkg = packageName.get()
        val pkgDir = File(outRoot, pkg.replace('.', '/'))
        pkgDir.mkdirs()

        val escapedKey = escapeKotlinString(unsplashApiKey.get())
        val content =
            """
            package $pkg

            internal object BuildKonfig {
                val UNSPLASH_API_KEY: String = "$escapedKey"
            }
            """.trimIndent() + "\n"

        File(pkgDir, "BuildKonfig.kt").writeText(content)
    }

    private fun escapeKotlinString(value: String): String =
        buildString(value.length) {
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '$' -> append("\\$")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    '\b' -> append("\\b")
                    else ->
                        if (ch < ' ') {
                            append("\\u")
                            append(ch.code.toString(16).padStart(4, '0'))
                        } else {
                            append(ch)
                        }
                }
            }
        }
}
