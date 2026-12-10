package com.example.imagefeed.core.database

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppleDatabasePathTest {
    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun `appleDatabasePath honors non-blank IMAGEFEED_DATA_DIR override`() {
        val tempRoot = NSTemporaryDirectory().trimEnd('/') + "/imagefeed_db_path_test"
        val fileManager = NSFileManager.defaultManager
        fileManager.removeItemAtPath(tempRoot, error = null)

        val resolved = appleDatabasePath(bundleId = "com.example.imagefeed", dataDirOverride = "$tempRoot/")
        val expected = "$tempRoot/Library/Application Support/com.example.imagefeed/$FAVORITES_DB_NAME"

        assertEquals(expected, resolved)
        assertTrue(fileManager.fileExistsAtPath("$tempRoot/Library/Application Support/com.example.imagefeed"))
        fileManager.removeItemAtPath(tempRoot, error = null)
    }

    @Test
    fun `appleDatabasePath falls back to Application Support when override is blank`() {
        val resolved = appleDatabasePath(bundleId = "com.example.imagefeed", dataDirOverride = "   ")
        assertTrue(resolved.endsWith("/com.example.imagefeed/$FAVORITES_DB_NAME"))
    }
}
