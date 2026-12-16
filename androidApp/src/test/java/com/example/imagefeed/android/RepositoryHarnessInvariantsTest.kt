package com.example.imagefeed.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class RepositoryHarnessInvariantsTest {
    private val repoRoot: File by lazy {
        var current: File? = File(".").absoluteFile
        while (current != null) {
            if (File(current, "settings.gradle.kts").isFile) {
                return@lazy current
            }
            current = current.parentFile
        }
        error("Could not locate repository root from ${File(".").absolutePath}")
    }

    @Test
    fun coreModelTypesWithDescriptionExposeDescriptionText() {
        val modelRoot = File(repoRoot, "core/model/src/commonMain/kotlin")
        assertTrue(modelRoot.isDirectory, "Expected core/model source directory")

        val dataClassHeaderRegex = Regex("""data\s+class\s+([A-Za-z0-9_]+)\s*\(""")
        val descriptionParamRegex = Regex("""val\s+description\s*:\s*String\?""")
        val descriptionTextRegex = Regex("""val\s+descriptionText\s*:\s*String\?""")

        val violations = mutableListOf<String>()
        modelRoot
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                dataClassHeaderRegex.findAll(text).forEach { match ->
                    val className = match.groupValues[1]
                    var depth = 1
                    var idx = match.range.last + 1
                    while (idx < text.length && depth > 0) {
                        when (text[idx]) {
                            '(' -> depth++
                            ')' -> depth--
                        }
                        idx++
                    }
                    val constructorBody =
                        text.substring(
                            match.range.last + 1,
                            (idx - 1).coerceAtLeast(match.range.last + 1),
                        )
                    if (descriptionParamRegex.containsMatchIn(constructorBody)) {
                        val afterConstructor = text.substring(idx.coerceAtMost(text.length))
                        val bodySlice = afterConstructor.take(400)
                        if (!descriptionTextRegex.containsMatchIn(bodySlice)) {
                            violations +=
                                "${file.relativeTo(
                                    repoRoot,
                                ).path}: $className declares `val description: String?` without `val descriptionText: String?`"
                        }
                    }
                }
            }

        assertTrue(violations.isEmpty(), "Missing descriptionText parity:\n${violations.joinToString("\n")}")
    }

    @Test
    fun structuralSuppressAnnotationsStayWithinAllowlist() {
        val allowlist =
            setOf(
                "shared/src/commonMain/kotlin/com/example/imagefeed/di/Metro.kt",
                "core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/contract/AgentInputValidator.kt",
                "core/agent/src/commonMain/kotlin/com/example/imagefeed/core/agent/mcp/McpProtocolAdapter.kt",
            )
        val suppressRegex = Regex("""@Suppress\([^)]*(LargeClass|LongMethod|TooManyFunctions)""")
        val sourceRoots = listOf("core", "feature", "shared", "shared-widget", "android", "androidApp")

        val violations = mutableListOf<String>()
        for (rootName in sourceRoots) {
            val dir = File(repoRoot, rootName)
            if (!dir.isDirectory) continue
            dir
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" && !it.path.contains("/build/") }
                .forEach { file ->
                    val relPath = file.relativeTo(repoRoot).path
                    if (relPath !in allowlist && suppressRegex.containsMatchIn(file.readText())) {
                        violations += relPath
                    }
                }
        }

        assertTrue(violations.isEmpty(), "Disallowed structural @Suppress annotations:\n${violations.joinToString("\n")}")
    }

    @Test
    fun androidBaselineProfilesDoNotReferenceDeletedSymbols() {
        val profileFiles =
            listOf(
                File(repoRoot, "androidApp/src/main/baseline-prof.txt"),
                File(repoRoot, "androidApp/src/release/generated/baselineProfiles/baseline-prof.txt"),
                File(repoRoot, "androidApp/src/release/generated/baselineProfiles/startup-prof.txt"),
            )
        val bannedSymbols =
            listOf(
                "Lcom/example/imagefeed/presentation/mvi/CommonFlow",
                "TabRowKt",
                "Landroidx/compose/material3/TabRow",
                "Landroidx/compose/material3/TabKt",
                "Landroidx/compose/material3/TabPosition",
                "Landroidx/compose/material3/TabIndicator",
                "TabIndicatorScope",
                "PrimaryNavigationTabTokens",
            )

        val violations = mutableListOf<String>()
        for (file in profileFiles) {
            if (!file.isFile) continue
            file.readLines().forEachIndexed { idx, line ->
                for (symbol in bannedSymbols) {
                    if (line.contains(symbol)) {
                        violations += "${file.relativeTo(repoRoot).path}:${idx + 1} references deleted symbol '$symbol'"
                    }
                }
            }
        }

        assertTrue(violations.isEmpty(), "Stale baseline profile entries:\n${violations.joinToString("\n")}")
    }

    @Test
    fun coreAgentAndSharedWidgetPublicInternalFunctionsAvoidNullableApis() {
        val scopedRoots =
            listOf(
                File(repoRoot, "core/agent/src/commonMain/kotlin"),
                File(repoRoot, "shared-widget/src/commonMain/kotlin"),
            )
        val funSignatureRegex =
            Regex(
                """(?m)^\s*(?:(?:public|internal|override|suspend|open|inline|operator)\s+)*fun\s+([A-Za-z0-9_]+)\s*\(([^)]*)\)\s*(?::\s*([^={\n]+))?""",
            )
        val nullableTypeRegex = Regex("""[A-Za-z0-9_>]\?""")

        val violations = mutableListOf<String>()
        for (root in scopedRoots) {
            if (!root.isDirectory) continue
            root
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    val lines = file.readLines()
                    val text = lines.joinToString("\n")
                    funSignatureRegex.findAll(text).forEach { match ->
                        val lineText = match.groupValues[0].trimStart()
                        if (lineText.startsWith("private ") || lineText.contains(" private ")) return@forEach
                        val funName = match.groupValues[1]
                        val params = match.groupValues[2]
                        val returnType = match.groupValues[3]
                        if (nullableTypeRegex.containsMatchIn(params) || nullableTypeRegex.containsMatchIn(returnType)) {
                            violations += "${file.relativeTo(repoRoot).path}: fun $funName uses nullable parameter or return type"
                        }
                    }
                }
        }

        assertTrue(violations.isEmpty(), "Nullable API violations in :core-agent / :shared-widget:\n${violations.joinToString("\n")}")
    }
}
